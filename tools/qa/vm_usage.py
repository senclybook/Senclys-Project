"""Memory budgets and Windows counters for temporary acceptance JVMs."""
from __future__ import annotations

import csv
import ctypes as ct
from functools import cache
import os
from pathlib import Path
import re
import shutil
import sys
import time

_WINDOWS = sys.platform == "win32"
_BUILD = Path(__file__).resolve().parents[2] / ".build"
_MIB = 1024 * 1024
_ROLES = ("helm", "wing", "fleet")
_HEAPS = {"default": (2560, 2304, 3456), "compact": (2048, 1792, 2048), "lean": (1216, 1152, 1472)}
_FIELDS = ("unix_ms", "stage", "physical_mib", "commit_mib",
           "helm_private", "helm_rss", "wing_private", "wing_rss", "fleet_private", "fleet_rss")


class _MemoryStatus(ct.Structure):
    _fields_ = [("length", ct.c_uint32), ("load", ct.c_uint32)] + [
        (name, ct.c_uint64) for name in ("total_ram", "free_ram", "total_commit", "free_commit",
                                        "total_virtual", "free_virtual", "extended_virtual")]


class _ProcessMemory(ct.Structure):
    _fields_ = [("size", ct.c_uint32), ("faults", ct.c_uint32)] + [
        (name, ct.c_size_t) for name in ("peak_rss", "rss", "peak_paged", "paged", "peak_nonpaged",
                                        "nonpaged", "pagefile", "peak_pagefile", "private")]


@cache
def _api(name, *types):
    fn = getattr(ct.WinDLL("kernel32.dll", use_last_error=True), name)
    fn.argtypes = types
    fn.restype = ct.c_int
    return fn


@cache
def _warn(message):
    try:
        print("QA memory warning:", message, file=sys.stderr, flush=True)
    except OSError:
        pass


def available():
    """Return available physical RAM and available commit in MiB, or None without counters."""
    if not _WINDOWS:
        return None
    try:
        data = _MemoryStatus(length=ct.sizeof(_MemoryStatus))
        read = _api("GlobalMemoryStatusEx", ct.POINTER(_MemoryStatus))
        if read(ct.byref(data)):
            return data.free_ram // _MIB, data.free_commit // _MIB
    except (AttributeError, OSError, ValueError):
        pass
    _warn("Windows counters unavailable. Continuing with configured heap sizes.")
    return None


def reserve_mib():
    return max(0, int(os.getenv("SENCLY_QA_RESERVE_MIB") or 0))


def profile(memory):
    setting = os.getenv("SENCLY_QA_COMPACT", "auto").strip().lower()
    if setting in ("1", "compact", "lean"):
        return "lean" if setting == "lean" else "compact"
    if setting not in ("", "auto") or memory is None:
        return "default"
    ram, commit = memory
    headroom = min(ram, commit - reserve_mib())
    if headroom < 3072:
        return "lean"
    return "compact" if headroom < 6144 else "default"


def guard(memory, extra=0):
    """Only an explicitly configured commit reserve can interrupt a run."""
    if memory is None:
        return
    ram, commit = memory
    reserve = reserve_mib()
    if reserve and commit < reserve + extra:
        raise RuntimeError(f"QA memory reserve: {commit} MiB commit available, "
                           f"need {reserve} MiB plus {extra} MiB for startup")
    if ram < 1536 or commit < 2048:
        _warn("Low Windows memory headroom. Check vm.csv before adding more JVMs.")


def mapped_clients():
    """Automatic low-memory selection never opts into writing heap files."""
    return (os.getenv("SENCLY_QA_COMPACT", "").strip().lower() == "lean"
            and os.getenv("SENCLY_QA_MAPPED_HEAP", "").strip().lower() == "clients")


def startup_budget():
    """Commit in MiB for the remaining launches, including native graphics allocations."""
    if mapped_clients():
        return 3450, 2340, 2220
    return (4550, 3060, 1750) if profile(None) == "lean" else (5620, 3740, 2350)


def wait_for_headroom(index, poll):
    """Keep checking existing children while Windows commit recovers between launches."""
    reserve = reserve_mib()
    if not reserve:
        return
    wait = max(0, int(os.getenv("SENCLY_QA_START_WAIT") or 0))
    if not wait and not mapped_clients():
        return  # Retain the regular per-JVM initial heap check.
    extra = startup_budget()[index] if wait else (1750, 1750, 1550)[index]
    deadline = time.monotonic() + wait
    note = 0
    while True:
        memory = available()
        if memory is None or memory[1] >= reserve + extra:
            return
        now = time.monotonic()
        if memory[1] < reserve or now >= deadline:
            guard(memory, extra)
        if now >= note:
            print(f"QA {_ROLES[index]} queued: {memory[1]} MiB commit available, "
                  f"need {reserve + extra} MiB", flush=True)
            note = now + 30
        poll()


def heap_args(folder: Path, phase: str):
    """File-backed heaps are restricted to newly created, marked fleet client directories."""
    if phase != "fleet" or not mapped_clients() or folder.name == "fleet":
        return []
    trial = folder.parent
    base = trial.parent
    if re.fullmatch(r"worlds-[a-zA-Z0-9_-]+", base.name):
        # trial_root keeps the evidence directory beside this optional diagnostic cache.
        base = base.parent
        report = base / trial.name
        if not report.is_dir() or report.resolve() != report:
            raise ValueError("Missing fleet report for diagnostic world cache")
    marker = folder / ".sencly-qa"
    if (folder.name not in _ROLES[:2] or not folder.is_absolute() or folder.resolve() != folder
            or base != _BUILD or not re.fullmatch(r"qa-[a-z0-9_]{8}", trial.name)
            or not marker.is_file() or marker.is_symlink() or marker.read_text("utf8").strip() != phase):
        raise ValueError("Mapped heaps require a dedicated fleet client directory")
    # Leave two GiB for worlds and logs, in addition to both clients that still need to start.
    needed = sum(_HEAPS["lean"][_ROLES.index(folder.name):2]) + 2048
    if shutil.disk_usage(folder).free < needed * _MIB:
        raise RuntimeError(f"Mapped fleet trial needs at least {needed} MiB free on its test drive")
    scratch = folder / "heap"
    scratch.mkdir(exist_ok=False)
    return [f"-XX:AllocateHeapAt={scratch}", f"-Djava.io.tmpdir={scratch}",
            "-Xlog:gc+heap=info:file=heap.log:uptime:filesize=512K,filecount=2"]


def jvm_args(actor=None, *, phase=None):
    """Select a fresh budget at every launch. A separate server uses the third column."""
    index = 2 if actor is None else actor
    memory = available()
    selected = profile(memory)
    heap = _HEAPS[selected][index]
    mapped = phase == "fleet" and mapped_clients()
    initial = 384 if mapped and actor is None else {"default": 384, "compact": 256, "lean": 160}[selected]
    cpu = (5 if selected == "default" else 4) - (actor is not None)
    guard(memory, initial)
    if memory is not None:
        print(f"QA JVM {_ROLES[index]}: {selected} heap {heap} MiB, "
              f"RAM {memory[0]} MiB, commit {memory[1]} MiB available", flush=True)
    args = [f"-Xms{initial}M", f"-Xmx{heap}M", f"-XX:ActiveProcessorCount={cpu}"]
    if mapped:
        args.extend(["-Dsencly.qa.lean=true", "-Xlog:gc:file=gc.log:uptime"])
        if actor is None:
            # Keep the server on a regular G1 heap. Log loader errors locally during shutdown.
            return [*args, "-XX:+UseG1GC", "-Xlog:exceptions=info:file=exceptions.log:time,level:filecount=3,filesize=2M"]
        args.extend(["-XX:MinHeapFreeRatio=6", "-XX:MaxHeapFreeRatio=14", "-XX:ReservedCodeCacheSize=112M",
                     "-Dorg.lwjgl.system.allocator=system", "-Djava.util.concurrent.ForkJoinPool.common.parallelism=2",
                     "-XX:TieredStopAtLevel=1"])
    elif selected != "default":
        args.extend(["-XX:MinHeapFreeRatio=15", "-XX:MaxHeapFreeRatio=35"])
    if selected == "lean":
        args.extend(["-XX:CICompilerCount=2", "-Djdk.nio.maxCachedBufferSize=262144",
                     "-Dio.netty.allocator.maxOrder=7", "-Dio.netty.allocator.numDirectArenas=2",
                     "-Dio.netty.allocator.numHeapArenas=2", "-Dio.netty.eventLoopThreads=2"])
        if actor is None:
            args.extend(["-XX:+UseG1GC", "-XX:G1PeriodicGCInterval=12000", "-XX:+UseStringDeduplication"])
        else:
            args.extend(["-XX:+UseSerialGC", "-XX:NewRatio=7", "-XX:-ShrinkHeapInSteps"])
    return args


def _process(proc):
    """Borrow the Popen handle only while this particular JVM is running."""
    if proc is None or proc.poll() is not None:
        return "", ""
    try:
        data = _ProcessMemory(size=ct.sizeof(_ProcessMemory))
        read = _api("K32GetProcessMemoryInfo", ct.c_void_p, ct.POINTER(_ProcessMemory), ct.c_uint32)
        ok = read(int(proc._handle), ct.byref(data), data.size)
        if proc.poll() is not None:
            return "", ""
        if ok:
            return data.private // _MIB, data.rss // _MIB
    except (AttributeError, OSError, ValueError):
        pass
    _warn("Some JVM counters unavailable. Missing samples left blank.")
    return "", ""


def record(root: Path, active, milestone):
    """Sample only the three children managed by this fleet, once per polling cycle."""
    memory = available()
    if memory is None:
        return
    guard(memory)
    row = [time.time_ns() // 1_000_000, milestone, *memory]
    for role in _ROLES:
        row.extend(_process(active.get(root / role)))
    try:
        with (root / "vm.csv").open("a", encoding="utf-8", newline="") as stream:
            writer = csv.writer(stream)
            if stream.tell() == 0:
                writer.writerow(_FIELDS)
            writer.writerow(row)
    except OSError:
        _warn("Cannot save vm.csv. Continuing the trial.")
