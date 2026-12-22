"""Summarize the measured duration, not configured targets. Keep raw timings alongside the result."""
import csv
import json
import math
from pathlib import Path
import os
import platform
import subprocess


def hardware():
    info = {"os": platform.platform(), "processor": platform.processor(), "threads": os.cpu_count()}
    if os.name == "nt":
        import ctypes
        import winreg
        with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, r"HARDWARE\DESCRIPTION\System\CentralProcessor\0") as key:
            info["processor"] = winreg.QueryValueEx(key, "ProcessorNameString")[0].strip()
        mem = (ctypes.c_uint64 * 8)()
        mem[0] = 64
        if ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(mem)):
            info["memory_GiB"] = round(mem[1] / 2**30, 2)
            info["available_GiB"] = round(mem[2] / 2**30, 2)
    try:
        gpu = subprocess.check_output(["nvidia-smi", "--query-gpu=name,memory.total,driver_version", "--format=csv,noheader"],
                                      text=True, timeout=5, stderr=subprocess.DEVNULL,
                                      creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        info["installed_gpu"] = gpu.strip()
    except (OSError, subprocess.SubprocessError):
        pass
    return info


def stats(samples):
    values = sorted(samples)
    if not values:
        raise ValueError("No timing samples")
    return {"n": len(values), "mean_ms": round(sum(values) / len(values), 3),
            **{f"p{q}_ms": values[math.ceil(q * len(values) / 100) - 1] for q in (50, 95, 99)},
            "max_ms": values[-1]}


def rows(path):
    with path.open(encoding="utf-8", newline="") as f:
        return [{k: (v if k == "stage" else int(v)) for k, v in line.items()} for line in csv.DictReader(f)]


def section(samples, frames):
    first, last = samples[0], samples[-1]
    delta = (last["unix_ms"] - first["unix_ms"]) / 1000
    data = {"server": stats(x["tick_us"] / 1000 for x in samples), "seconds": delta,
            "tps": round((len(samples) - 1) / delta, 3),
            "peak_heap_MiB": round(max(x["heap_bytes"] for x in samples) / 2**20, 2),
            "peak_flights": max(x["active"] for x in samples),
            "mean_flights": round(sum(x["active"] for x in samples) / len(samples), 2)}
    for side in ("received", "sent"):
        key = side + "_bytes"
        data[side + "_MiB"] = round((last[key] - first[key]) / 2**20, 3)
    for name, stream in frames.items():
        data[name] = stats(x["frame_us"] / 1000 for x in stream if first["unix_ms"] <= x["unix_ms"] <= last["unix_ms"])
    return data


def summarize(root, seconds):
    root = Path(root)
    ticks = rows(root / "fleet/ticks.csv")
    frames = {name: rows(root / name / "frames.csv") for name in ("helm", "wing")}
    check = dict(line.split("=", 1) for line in (root / "fleet/balance.properties").read_text().splitlines())
    balance = {k: int(v) for k, v in check.items()}
    report = {"requested_seconds": seconds, "rendered_clients": 2, "network_clients": 6, "parties": 4,
              "ports": 100, "belts": 5000, "cables": 5000, "balance": balance,
              "whole": section(ticks, frames)}
    for phase in ("idle", "full", "outage", "restart"):
        report[phase] = section([t for t in ticks if t["stage"] == phase], frames)
    (root / "metrics.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    errors = []
    if report["whole"]["seconds"] < seconds - .6:
        errors.append("time series too short")
    if report["whole"]["server"]["p95_ms"] > 50:
        errors.append(f'Server p95 {report["whole"]["server"]["p95_ms"]} ms')
    if min(report["whole"][side + "_MiB"] for side in ("received", "sent")) <= 0:
        errors.append("traffic meter unavailable")
    if any(balance[k] for k in ("ore_delta", "drone_delta", "fe_delta")):
        errors.append("balance discrepancy")
    if seconds >= 1800 and min(balance["peak"], balance["reconnected_peak"]) < 1000:
        errors.append("flight count below target")
    if errors:
        raise RuntimeError(", ".join(errors))
    return report
