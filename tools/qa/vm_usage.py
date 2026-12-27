"""Memory budgets and Windows counters for temporary acceptance JVMs."""
from __future__ import annotations

import csv
import ctypes as ct
from functools import cache
import os
from pathlib import Path
import sys
import time

_WINDOWS = sys.platform == "win32"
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


def jvm_args(actor=None):
    """Select a fresh budget at every launch. A separate server uses the third column."""
    index = 2 if actor is None else actor
    memory = available()
    selected = profile(memory)
    heap = _HEAPS[selected][index]
    initial = {"default": 384, "compact": 256, "lean": 160}[selected]
    cpu = (5 if selected == "default" else 4) - (actor is not None)
    guard(memory, initial)
    if memory is not None:
        print(f"QA JVM {_ROLES[index]}: {selected} heap {heap} MiB, "
              f"RAM {memory[0]} MiB, commit {memory[1]} MiB available", flush=True)
    args = [f"-Xms{initial}M", f"-Xmx{heap}M", f"-XX:ActiveProcessorCount={cpu}"]
    if selected != "default":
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
