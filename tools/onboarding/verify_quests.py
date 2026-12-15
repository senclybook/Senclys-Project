"""Audit the checkout, then boot a new isolated peaceful world with old and updated FTB files.

Requires Git history including 722de3b, a Java 21 JDK, client libraries and an EULA-accepted
test server. Never deploy the output: its copied core contains a test-only subscriber.
Synthetic non-item progress tests FTB gates, not the underlying gameplay triggers.
"""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import time
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
QUESTS = Path("config/ftbquests/quests")
BASE = "722de3b140c9cde810af8ab0664275b924c915cf"
VERSION = "21.1.211"


def compile_tests(src, libs, dst):
    cp = sorted((libs/"net/neoforged/neoforge"/VERSION).glob("*.jar"))
    cp += list((libs/"net/minecraft/client").rglob("*-srg.jar"))
    cp += [p for p in libs.rglob("*.jar") if "-natives-" not in p.name and p not in cp]
    cp += list((src/"mods").glob("*.jar"))
    classes = dst/"classes"
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-proc:none",
                    "-source", "21", "-target", "21", "-encoding", "UTF-8",
                    "-classpath", os.pathsep.join(map(str, cp)), "-d", str(classes),
                    str(HERE/"QuestUpgradeProbe.java"), str(HERE.parent/"QuestAudit.java")], check=True)
    return ["java", "-cp", os.pathsep.join(map(str, [classes, *cp])), "QuestAudit"]


def audit_quests(cmd, root, dst):
    # Run in a scratch folder: log4j and generated logs must not touch the checkout.
    cases = [
        ("motors", "workshop", "count: 3L", "count: 1L", "first generator needs three motors"),
        ("cycle", "guide", 'dependencies: ["5200000000000001"]',
         'dependencies: ["5200000000000101"]', "invalid link"),
        ("renumber", "guide", '"5300000000000105"', '"5300000000000999"', "lost task binding"),
        ("claim", "guide", '"5400000000000102"', '"5400000000000999"', "lost reward binding"),
        ("free", "guide", 'id: "sencly:miner" }, count: 1', 'id: "sencly:miner" }, count: 4',
         "free objective 5200000000000301"),
        ("defense", "stage_starcore", 'dependencies: ["5200000000000304"]',
         'dependencies: ["5200000000000304", "5200000000000006"]', "peaceful launch requires defense"),
        ("optional", "guide", 'id: "5200000000000007"\r\n      optional: true',
         'id: "5200000000000007"\r\n      optional: false', "wrong optional flag"),
        ("mirror", "guide", '"5300000000000105"', '"5300000000000999"', "quest mirror differs"),
        ("extra", "", "", "", "quest mirror file set differs"),
    ]
    with tempfile.TemporaryDirectory(dir=dst) as temp:
        cwd = Path(temp)
        for folder in (QUESTS, "pack"/QUESTS):
            shutil.copytree(root/folder, cwd/folder)
        subprocess.run(cmd, cwd=cwd, check=True)
        for label, chapter, old, new, expected in cases:
            if label == "extra":
                (cwd/QUESTS/"extra.snbt").write_bytes(b"{}")
            else:
                path = QUESTS/"chapters"/(chapter+".snbt")
                for folder in ("config", "pack"):
                    if label == "mirror" and folder == "pack":
                        continue
                    file = cwd/path if folder == "config" else cwd/"pack"/path
                    raw = file.read_bytes()
                    if b"\r\n" not in raw:
                        old, new = old.replace("\r\n", "\n"), new.replace("\r\n", "\n")
                    if raw.count(old.encode()) != 1:
                        raise ValueError(f"{label}: expected one mutation site in {file}")
                    file.write_bytes(raw.replace(old.encode(), new.encode()))
            proc = subprocess.run(cmd, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                  encoding="utf-8", errors="replace")
            if not proc.returncode or expected not in proc.stdout:
                raise ValueError(f"Failed control {label} ({expected}): {proc.stdout}")
            print("Rejected", label, ":", expected, flush=True)
            if label != "extra":
                for prefix in (Path(), Path("pack")):
                    shutil.copyfile(root/prefix/path, cwd/prefix/path)


def prepare(src, dst):
    if not re.search(r"^eula=true\s*$", (src/"eula.txt").read_text(), re.M):
        raise ValueError("Provide a prepared test server with an accepted EULA")
    for folder in ("libraries", "mods", "config", "kubejs"):
        shutil.copytree(src/folder, dst/folder)
    shutil.copyfile(src/"eula.txt", dst/"eula.txt")
    (dst/"server.properties").write_text("server-ip=127.0.0.1\nserver-port=0\nlevel-name=quest-probe\n"
        "difficulty=peaceful\nview-distance=3\nsimulation-distance=3\nenable-rcon=false\n")
    core, = (dst/"mods").glob("sencly-core-*.jar")
    with ZipFile(core, "a", ZIP_DEFLATED) as jar:
        for file in (dst/"classes/plan").rglob("*.class"):
            name = file.relative_to(dst/"classes").as_posix()
            if name in jar.namelist():
                raise ValueError("Expected an uninstrumented candidate jar")
            jar.write(file, name)


def boot(dst, mode):
    log = dst/(mode+".log")
    args = "win_args.txt" if os.name == "nt" else "unix_args.txt"
    cmd = ["java", "-Xms384M", "-Xmx2G", "-Dsencly.questProbe="+mode,
           f"@libraries/net/neoforged/neoforge/{VERSION}/{args}", "nogui"]
    with log.open("w") as out:
        p = subprocess.Popen(cmd, cwd=dst, stdin=subprocess.PIPE, stdout=out, stderr=subprocess.STDOUT, text=True)
        try:
            deadline = time.monotonic()+240
            while p.poll() is None and time.monotonic() < deadline:
                if "QUEST_PROBE_" in log.read_text(errors="replace"):
                    break
                time.sleep(.5)
        finally:
            if p.poll() is None:
                p.stdin.write("stop\n")
                p.stdin.flush()
                try:
                    p.wait(timeout=60)
                except subprocess.TimeoutExpired:
                    p.kill()
                    p.wait()
    data = log.read_text(errors="replace")
    for line in data.splitlines():
        if "QUEST_" in line:
            print(line, flush=True)
    if (p.returncode or "QUEST_PROBE_PASS "+mode not in data or "QUEST_PROBE_FAIL" in data
            or not re.search(r"\b0 failed recipes\b", data)):
        raise RuntimeError(f"Probe failed: inspect {log}")


def baseline(dst):
    def git(*cmd):
        return subprocess.check_output(["git", *cmd], cwd=ROOT)
    for f in git("ls-tree", "-r", "--name-only", BASE, QUESTS.as_posix()).decode().splitlines():
        path = dst/"legacy"/f
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(git("show", BASE+":"+f))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("server", type=Path, help="Prepared dedicated candidate (not a player instance)")
    parser.add_argument("libraries", type=Path, help="Client libraries used to compile the mod")
    parser.add_argument("output", type=Path, help="New, nonexisting temporary server path")
    args = parser.parse_args()
    dst = args.output.resolve()
    dst.mkdir()
    audit = compile_tests(args.server.resolve(), args.libraries.resolve(), dst)
    audit_quests(audit, ROOT, dst)
    baseline(dst)
    prepare(args.server.resolve(), dst)
    for mode, source in (("legacy", dst/"legacy"), ("upgrade", ROOT)):
        shutil.rmtree(dst/QUESTS)
        shutil.copytree(source/QUESTS, dst/QUESTS)
        boot(dst, mode)
