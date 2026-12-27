"""One batch for build, offline checks, dedicated world, upgrade, clients and load."""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time
import traceback

from qa import harness as h, metrics, vm_usage
import candidate_data
import catalog

from release_check import CHECKS
import release_check

b = h.b
PASSED, FAILED, SKIPPED, PENDING = "通过", "失败", "跳过", "未运行"


class Report:
    def __init__(self, mode, seconds, world_cache=None):
        b.CACHE.mkdir(exist_ok=True)
        self.root = Path(tempfile.mkdtemp(prefix="qa-", dir=b.CACHE))
        self.trials = h.trial_root(self.root, world_cache)
        memory = vm_usage.available()
        self.data = {"mode": mode, "seconds": seconds, "minecraft": "1.21.1", "neoforge": "21.1.211",
                     "locale": "zh_cn", "hardware": metrics.hardware(),
                     "test_jvm": {"initial_profile": vm_usage.profile(memory),
                                  "reserve_mib": vm_usage.reserve_mib(),
                                  "available_ram_mib": memory[0] if memory else None,
                                  "available_commit_mib": memory[1] if memory else None},
                     "checks": {k: {"state": PENDING} for k in CHECKS}}
        if self.trials != self.root:
            self.data["diagnostic_worlds"] = self.trials.relative_to(b.CACHE).as_posix()
        self.checks = self.data["checks"]
        print(self.root, flush=True)
        self.save()

    def save(self):
        target = self.root / "summary.json"
        temp = self.root / "summary.new"
        temp.write_text(json.dumps(self.data, ensure_ascii=False, indent=2, default=str), encoding="utf-8")
        temp.replace(target)

    def ok(self, *names):
        return all(self.checks[name]["state"] == PASSED for name in names)

    def mark(self, name, state, detail):
        self.checks[name].update(state=state, detail=detail)
        print(name, state, flush=True)
        self.save()

    def step(self, name, fn):
        print(f"\n=== {name}", flush=True)
        start = time.monotonic()
        try:
            detail = fn()
        except Exception as exc:
            trace = traceback.format_exc()
            (self.root / (name + ".error.log")).write_text(trace, encoding="utf-8")
            print(trace[-3800:], flush=True)
            self.mark(name, FAILED, str(exc)[-2200:])
            return None
        finally:
            self.checks[name]["elapsed_s"] = round(time.monotonic() - start, 2)
        self.mark(name, PASSED, detail if not isinstance(detail, Path) else detail.name)
        return detail

    def command(self, name, args):
        def run():
            log = self.root / (name + ".log")
            with log.open("wb") as output:
                code = subprocess.run([sys.executable, "-B", *args], cwd=b.ROOT, stdout=output, stderr=subprocess.STDOUT,
                                      env={**os.environ, "PYTHONUTF8": "1", "JAVA_HOME": str(b.JDK)}, timeout=600).returncode
            tail = log.read_text("utf-8", errors="replace")[-2600:]
            if code:
                raise RuntimeError(f"{name} exited with {code}\n" + tail)
            if name == "build":
                return {jar: b.digest(b.STAGE / "mods" / jar) for jar in b.MODULE_BY_JAR}
            return tail[-300:]
        return self.step(name, run)

    def compile(self, legacy=False):
        with (self.root / ("compile-legacy.log" if legacy else "compile.log")).open("wb") as log:
            return h.compile_probes(self.root, legacy=legacy, log=log)

    def live(self, current, resume=False):
        phase = "resume" if resume else "runtime"
        dst = h.folder(self.trials, phase, current)
        if resume:
            source = self.checks["runtime"].get("origin", self.root.name)
            prior = self.trials if source == self.root.name else release_check.report_path(b.CACHE / source).parent
            shutil.copytree(prior / "runtime/trial", dst / "trial")
        args = () if resume else ("-Dsencly.test.personal=true", "-Dsencly.test.research=true")
        messages = h.verdict(dst, h.dedicated(dst, phase, extra=args), limit=330)
        if not resume:
            log = (dst / "console.log").read_text("utf-8", errors="replace")
            for key in ("SENCLY_PERSONAL_PASS", "SENCLY_TEAM_PROGRESS_PASS"):
                if key not in log:
                    raise RuntimeError(f"Absent test marker {key}")
            live = candidate_data.validate_runtime_index(dst / "runtime.json")
            catalog.capture(live, dst)
            return {"world": messages, "counts": {k: len(v) for k, v in live.items() if isinstance(v, (list, dict))}}
        return messages


def verify(args):
    resumed = release_check.verify(args.resume, complete=False) if args.resume else None
    mode = "candidate" if args.candidate or resumed else args.only or "daily"
    seconds = args.seconds
    report = Report(mode, seconds, getattr(args, "world_cache", None))
    root = report.root
    trials = report.trials
    wanted = set(CHECKS)
    if mode != "candidate":
        wanted = {
            "daily": set(CHECKS[:8]),
            "offline": set(CHECKS[:7]),
            "server": {"probes", "runtime", "resume"},
            "upgrade": {"probes", "upgrade"},
            "opening": {"probes", "opening"},
            "fleet": {"probes", "clients", "metrics"},
        }[mode]
    for key in CHECKS:
        if key not in wanted:
            report.mark(key, SKIPPED, mode)

    def batch():
        if "build" in wanted:
            if resumed:
                report.mark("build", PASSED, resumed["checks"]["build"]["detail"])
                report.data["release"] = resumed["release"]
                previous = release_check.report_path(args.resume).parent
                for group in (("runtime",), ("resume",), ("upgrade",), ("opening",)):
                    if all(resumed["checks"][name]["state"] == PASSED for name in group):
                        for name in group:
                            old = resumed["checks"][name]
                            origin = old.get("origin", previous.name)
                            if not release_check.report_path(b.CACHE / origin).is_file():
                                raise RuntimeError(f"Missing evidence {origin}")
                            report.checks[name].update(origin=origin)
                            report.mark(name, PASSED, old["detail"])
            else:
                source = release_check.inputs()
                report.command("build", ["tools/build.py"])
                if report.ok("build"):
                    report.data["release"] = release_check.signature()
                    if source != report.data["release"]["source"]:
                        raise RuntimeError("Release inputs changed during build")
                    report.save()
            report.command("python", ["-m", "unittest", "discover", "-v", "-s", "tools", "-p", "test_*.py"])
            report.command("industry", ["tools/industry.py"])
            report.command("story", ["tools/story.py"])
            report.command("art", ["tools/art/generate.py"])
            if not report.ok("build"):
                return
            report.command("java", ["tools/run_java_tests.py"])
        current = report.step("probes", report.compile)
        if current is None or "build" in wanted and not report.ok(*CHECKS[:7]):
            return
        if any(task in wanted for task in ("runtime", "upgrade", "clients")) and not h.server_available():
            print("独立服务端或本次隔离目录的 EULA 记录不可用，相关项目保持未运行", flush=True)
            return
        if "runtime" in wanted and not report.ok("runtime", "resume"):
            if not report.ok("runtime"):
                report.step("runtime", lambda: report.live(current))
            if "resume" in wanted and report.ok("runtime"):
                report.step("resume", lambda: report.live(current, True))
        if "upgrade" in wanted and not report.ok("upgrade"):
            report.step("upgrade", lambda: h.upgrade(trials, current, report.compile(legacy=True)))
        if "clients" in wanted:
            if mode == "candidate" and not report.ok("runtime", "resume", "upgrade"):
                return
            do_intro = mode == "candidate" and not report.ok("opening")
            try:
                report.step("clients", lambda: h.fleet(trials, current, seconds, opening=do_intro))
            finally:
                if do_intro and (trials / "signals/title.0").exists():
                    report.mark("opening", PASSED, "helm/screenshots")
                elif do_intro and (trials / "helm/CLIENT-FAIL").exists():
                    report.mark("opening", FAILED, "helm/CLIENT-FAIL")
            if report.ok("clients"):
                report.step("metrics", lambda: metrics.summarize(trials, seconds))
        elif "opening" in wanted:
            report.step("opening", lambda: h.opening_trial(trials, current))

    batch()
    report.save()
    if mode == "candidate" and report.ok(*wanted):
        release_check.verify(root)
    print("Report", root / "summary.json", flush=True)
    return 0 if report.ok(*wanted) else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--candidate", action="store_true", help="Additional upgrade, restart, two clients and 30-minute run")
    modes.add_argument("--resume", type=Path, help="Retry an unchanged candidate from an existing QA report")
    modes.add_argument("--only", choices=["offline", "server", "upgrade", "opening", "fleet"],
                       help="Targeted diagnostics. Server and client diagnostics reuse the last staged build")
    parser.add_argument("--seconds", type=int, default=1800, help="Shorter diagnostics only with --only fleet")
    parser.add_argument("--world-cache", type=Path, help="Optional .build/worlds-NAME for isolated live diagnostics")
    args = parser.parse_args()
    if args.world_cache is not None and args.only not in {"server", "upgrade", "opening", "fleet"}:
        parser.error("--world-cache is available only for targeted live diagnostics")
    if args.seconds < 90 or (args.only != "fleet" and args.seconds != 1800):
        parser.error("Only fleet diagnostics allow a shorter run (at least 90 seconds)")
    if os.getenv("SENCLY_CORE_ONLY") == "1":
        parser.error("A full release build is required")
    return verify(args)


if __name__ == "__main__":
    sys.exit(main())
