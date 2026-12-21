"""Local-only NeoForge QA. Probes are injected into throwaway copies of the release jars."""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import time
from zipfile import ZipFile, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
import build as b
import candidate_data

BASE = "9640e1086b3e4aa55d6ab14159d65b61fb50bcd3"
RUNTIME = Path(os.getenv("SENCLY_SERVER", b.CACHE / "server-21.1.211")).resolve()
OLD = b.CACHE / ("legacy-" + BASE[:7])
JAVA = b.JDK / "bin/java.exe"
JAVAC = b.JDK / "bin/javac.exe"
CLIENT_ONLY = {"embeddium", "appleskin", "invtweaks", "mousetweaks", "controlling", "searchables",
               "moreoverlays", "jecharacters", "jeresources", "findme"}
MAX_LOG = 3800


def names():
    java = (b.ROOT / "src/main/java/plan/sencly/LegacyNames.java").read_text("utf-8")
    return "".join(f"{key}\t{value}\n" for key, value in sorted(re.findall(
        r'Map.entry\("([^"]+)", "([^"]+)"\)', java)))


def archive():
    """Use the pinned local history. Never open the user's save or back up a modified instance in its place."""
    OLD.mkdir(exist_ok=True, parents=True)
    path = OLD / "source.zip"
    if not path.exists():
        subprocess.run(["git", "archive", BASE, "--format=zip", "--output=" + str(path)], cwd=b.ROOT, check=True)
    with ZipFile(path) as z:
        if z.comment != BASE.encode():
            raise RuntimeError("unexpected baseline in " + str(path))
        if json.loads(z.read("mods.lock.json")) != b.LOCK:
            raise RuntimeError("legacy fixtures require the pinned 9640e10 dependencies")
        if not (OLD / "pack/keybindings.txt").is_file():
            for f in z.namelist():
                if f.startswith("pack/") and not f.endswith("/"):
                    z.extract(f, OLD)
        if not all((OLD / "mods" / n).is_file() for n in b.MODULE_BY_JAR):
            source = Path(tempfile.mkdtemp(prefix="legacy-source-", dir=OLD))
            for f in z.namelist():
                if f.startswith(("pack/", "src/", "tools/", "modules/")) or f == "mods.lock.json":
                    z.extract(f, source)
            subprocess.run([sys.executable, "-B", "tools/build.py"], cwd=source, check=True,
                           env={**os.environ, "JAVA_HOME": str(b.JDK), "PYTHONUTF8": "1"})
            (OLD / "mods").mkdir(exist_ok=True)
            for n in b.MODULE_BY_JAR:
                shutil.copyfile(source / "dist" / n, OLD / "mods" / n)
    return OLD


def classpath(target=b.STAGE, development=False):
    p, _ = b.profile()
    libs = b.libraries(p)
    libs += sorted((b.LIB / "net/neoforged/neoforge/21.1.211").glob("*.jar"))
    libs += sorted((b.LIB / "net/minecraft/client/1.21.1-20240808.144430").glob("*-srg.jar"))
    if development:
        libs.append(b.CACHE / "industrial-classes")
    else:
        libs.extend(target / "mods" / n for n in b.MODULE_BY_JAR)
    libs.extend(b.STAGE / "mods" / n for n in b.DEPS)
    return os.pathsep.join(map(str, libs))


def javac(out, files, cp, log=None):
    out.mkdir(exist_ok=True, parents=True)
    files = sorted(map(str, files))
    args = [JAVAC, "-J-Duser.language=en", "-J-Dfile.encoding=UTF-8", "-proc:none", "--release", "21",
            "-encoding", "UTF-8", "-d", out, *files]
    result = subprocess.run(args, cwd=b.ROOT, env={**os.environ, "CLASSPATH": cp},
                            stdout=log, stderr=subprocess.STDOUT)
    if result.returncode:
        raise RuntimeError(f"javac failed for {out}")
    return out


def compile_probes(root, legacy=False, development=False, log=None):
    current = archive() if legacy else b.STAGE
    paths = [HERE / "shared", HERE / ("legacy" if legacy else "current")]
    files = [f for p in paths for f in p.rglob("*.java")]
    if not legacy:
        files.extend(f for f in (b.ROOT / "src/test/java").rglob("*Test.java")
                     if "@EventBusSubscriber" in f.read_text("utf-8"))
    return javac(root / ("old-probe" if legacy else "probe"), files, classpath(current, development), log)


def inject(mods, classes):
    prefix = {"stellaris": b.STELLAR, "arrival": b.ARRIVAL, "outpost": b.OUTPOST}
    for file in sorted(classes.rglob("*.class")):
        name = file.relative_to(classes).as_posix()
        if not name.startswith("plan/sencly/"):
            raise ValueError(name)
        jar = mods / prefix.get(name.split("/")[2], b.MOD)
        with ZipFile(jar, "a", compression=ZIP_DEFLATED) as z:
            if name in z.namelist():
                raise ValueError(f"test attempted to replace a class {name}")
            z.write(file, name)


def folder(root, phase, classes, old=False, server=True, label=None):
    dst = root / (label or phase)
    dst.mkdir()
    mods = dst / "mods"
    mods.mkdir()
    pack = OLD / "pack" if old else b.PACK
    for d in ("config", "kubejs"):
        shutil.copytree(pack / d, dst / d)
    for key, entry in b.LOCK.items():
        if not server or key not in CLIENT_ONLY:
            shutil.copyfile(b.STAGE / "mods" / entry["file"], mods / entry["file"])
    for name in b.MODULE_BY_JAR:
        shutil.copyfile((OLD if old else b.STAGE) / "mods" / name, mods / name)
    if classes:
        inject(mods, classes)
    if not old:
        jobs = candidate_data.external_jobs(mods / b.LOCK["oritech"]["file"])
        candidate_data.write(dst / "expected.json", external=jobs)
    (dst / "names.tsv").write_text(names(), encoding="utf-8")
    (dst / ".sencly-qa").write_text(phase, encoding="utf-8")
    return dst


def server_available():
    eula = RUNTIME / "eula.txt"
    return ((RUNTIME / "libraries/net/neoforged/neoforge/21.1.211/win_args.txt").is_file()
            and eula.is_file() and bool(re.search(r"^eula=true\s*$", eula.read_text("utf-8-sig"), re.M)))


def launch(dst, args):
    print(f"\nStarting {dst.name} ({dst})", flush=True)
    with (dst / "console.log").open("wb") as output:
        return subprocess.Popen(args, cwd=dst, stdout=output, stderr=output, stdin=subprocess.DEVNULL,
                                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))


def local_port():
    with socket.socket() as test:
        test.bind(("127.0.0.1", 0))
        return test.getsockname()[1]


def dedicated(dst, phase, port=0, extra=()):
    if not server_available():
        raise RuntimeError("A separate NeoForge 21.1.211 server and an accepted EULA are required (SENCLY_SERVER)")
    shutil.copyfile(RUNTIME / "eula.txt", dst / "eula.txt")
    shutil.copytree(RUNTIME / "libraries", dst / "libraries")
    (dst / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nlevel-name=trial\nlevel-seed=8173261\n"
        "online-mode=false\nenforce-secure-profile=false\nallow-flight=true\nserver-name=IsolatedQA\n"
        "enable-status=false\nenable-query=false\nenable-rcon=false\nspawn-protection=0\n"
        "motd=Isolated candidate\nmax-players=12\nview-distance=5\nsimulation-distance=5\n"
        "sync-chunk-writes=true\ndifficulty=peaceful\nmax-tick-time=120000\n"
        "generate-structures=false\n", encoding="ascii")
    return launch(dst, [JAVA, "-Xms384M", "-Xmx3456M", "-XX:ActiveProcessorCount=5",
                        "-Dfile.encoding=UTF-8", "-Duser.language=en", "-Dsencly.qa=" + phase, *extra,
                        "@libraries/net/neoforged/neoforge/21.1.211/win_args.txt", "nogui"])


def tail(dst):
    log = dst / "console.log"
    return log.read_text("utf-8", errors="replace")[-MAX_LOG:] if log.exists() else "(no console)"


def stop(process):
    if process.poll() is not None:
        return
    process.terminate()
    try:
        process.wait(timeout=15)
    except subprocess.TimeoutExpired:
        process.kill()
        process.wait(timeout=20)


def verdict(dst, process, limit=260, marker="SERVER"):
    try:
        result = process.wait(timeout=limit)
    except subprocess.TimeoutExpired:
        stop(process)
        raise RuntimeError(f"{dst.name} timeout\n{tail(dst)}") from None
    record = dst / (marker + "-PASS")
    if result or not record.is_file() or (dst / (marker + "-FAIL")).exists():
        raise RuntimeError(f"{dst.name} exited with {result}\n{tail(dst)}")
    summary = record.read_text("utf-8").strip()
    if not summary:
        raise RuntimeError(f"empty result for {dst}")
    print(summary, flush=True)
    return summary


def fingerprint(world):
    return {f.relative_to(world).as_posix(): b.digest(f) for f in sorted(world.rglob("*")) if f.is_file()}


def upgrade(root, current, old):
    first = folder(root, "baseline", old, old=True)
    report = [verdict(first, dedicated(first, "baseline"))]
    original = first / "trial"
    before = fingerprint(original)
    src = original
    for name in ["upgrade", "reopen"]:
        dst = folder(root, name, current)
        shutil.copytree(src, dst / "trial")
        report.append(verdict(dst, dedicated(dst, name)))
        src = dst / "trial"
    if before != fingerprint(original):
        raise RuntimeError("the upgrade touched the baseline directory")
    (root / "upgrade.json").write_text(json.dumps({"source": BASE, "digest": before, "passes": report},
                                                   indent=2), encoding="utf-8")
    return report
