"""One-command runner for all standalone Java unit suites, QuestAudit, and offline audit-regression probes."""
import os
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
import build  # noqa: E402

JAVA_SUITES = [
    ("plan.sencly.AssemblerMatchingTest", []),
    ("plan.sencly.BeamShapeTest", []),
    ("plan.sencly.BeltSurveyTest", []),
    ("plan.sencly.DysonMathTest", []),
    ("plan.sencly.DysonLedgerTest", []),
    ("plan.sencly.LogisticsMathTest", []),
    ("plan.sencly.PowerMathTest", []),
    ("plan.sencly.multiblock.MultiblockBlueprintTest", []),
    ("plan.sencly.stellaris.GalaxyTest", []),
    ("plan.sencly.stellaris.StarspaceMathTest", []),
    ("plan.sencly.research.ResearchTreeTest", []),
    ("QuestAudit", ["pack/config/ftbquests/quests"]),
    ("QuestAudit", ["config/ftbquests/quests"]),
    ("plan.sencly.stellaris.AuditFixCockpitProbe", []),
    ("plan.sencly.stellaris.GalaxyNbtAudit", []),
]

EXTRA_PROBE_SOURCES = [
    ROOT / "tools/QuestAudit.java",
    ROOT / "tools/audit-regression/AuditFixCockpitProbe.java",
    ROOT / "tools/audit-regression/r22/GalaxyNbtAudit.java",
]


def main():
    p, _ = build.profile()
    stage = build.STAGE
    if not (stage / "mods" / build.MOD).is_file():
        raise RuntimeError(f"Built stage not found at {stage}. Run `python -B tools/build.py` first.")

    cp = [str(x) for x in build.libraries(p)]
    cp += [str(x) for x in (build.LIB / "net/neoforged/neoforge/21.1.211").glob("*.jar")]
    cp += [str(x) for x in (build.LIB / "net/minecraft/client/1.21.1-20240808.144430").glob("*-srg.jar")]
    cp += [str(j) for j in (stage / "mods").glob("*.jar")]

    out = build.CACHE / "java_tests"
    shutil.rmtree(out, ignore_errors=True)
    out.mkdir(parents=True, exist_ok=True)
    env = os.environ.copy()
    env["PATH"] = str(build.JDK / "bin") + os.pathsep + env.get("PATH", "")
    env["CLASSPATH"] = os.pathsep.join(cp + [str(out)])

    try:
        # 1. Offline Python audit-regression checks
        for py in (
            ROOT / "tools/audit-regression/first-landing/reserve_contract.py",
            ROOT / "tools/audit-regression/r25/check_survey.py",
        ):
            print(f"=== {py.relative_to(ROOT)} ===", flush=True)
            subprocess.run([sys.executable, "-B", str(py)], cwd=ROOT, env=env, check=True)

        # 2. Compile & run all standalone Java unit suites + QuestAudit + offline Java probes
        srcs = [str(s) for s in (ROOT / "src/test/java").rglob("*.java") if s.name not in ("Smoke.java", "SentryTrial.java")]
        srcs += [str(s) for s in (ROOT / "modules/stellaris/src/test/java").rglob("*.java")]
        srcs += [str(s) for s in EXTRA_PROBE_SOURCES]
        subprocess.run(
            [str(build.JDK / "bin/javac.exe"), "-proc:none", "-encoding", "UTF-8", "-d", str(out), *srcs],
            cwd=ROOT, env=env, check=True,
        )
        for cls, args in JAVA_SUITES:
            print(f"=== {cls} {' '.join(args)} ===".strip(), flush=True)
            subprocess.run(
                [str(build.JDK / "bin/java.exe"), "-Dfile.encoding=UTF-8", cls, *args],
                cwd=ROOT, env=env, check=True,
            )
        print(f"ALL {len(JAVA_SUITES) + 2} JAVA & AUDIT-REGRESSION SUITES PASSED!", flush=True)
    finally:
        shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    main()
