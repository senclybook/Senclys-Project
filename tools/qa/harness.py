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
from qa import vm_usage

BASE = "9640e1086b3e4aa55d6ab14159d65b61fb50bcd3"
RUNTIME = Path(os.getenv("SENCLY_SERVER", b.CACHE / "server-21.1.211")).resolve()
OLD = b.CACHE / ("legacy-" + BASE[:7])
JAVA = b.JDK / "bin/java.exe"
JAVAC = b.JDK / "bin/javac.exe"
CLIENT_ONLY = {"sodium", "iris", "appleskin", "mousetweaks", "controlling", "searchables",
               "moreoverlays", "jecharacters", "jeresources", "findme",
               "athena", "modernui", "immediatelyfast", "entityculling", "wick"}
# The baseline predates the move to Sodium + Iris. Its server exclusions must
# follow that lock, even if the current set of client mods changes again.
LEGACY_CLIENT_ONLY = {"embeddium", "appleskin", "mousetweaks", "controlling", "searchables",
                      "moreoverlays", "jecharacters", "jeresources", "findme", "athena"}
MAX_LOG = 3800


def trial_root(report, cache=None):
    """Optionally separate diagnostic worlds from evidence, always inside this worktree's .build."""
    if cache is None:
        return report
    base = b.CACHE
    cache = Path(cache).absolute()
    if (report.parent != base or not report.name.startswith("qa-") or report.resolve() != report
            or cache.parent != base or cache.resolve() != cache or cache.is_symlink()
            or not re.fullmatch(r"worlds-[a-zA-Z0-9_-]+", cache.name)):
        raise ValueError("Use an unredirected .build/worlds-NAME directory for diagnostic worlds")
    dst = cache / report.name
    dst.mkdir(parents=True, exist_ok=False)
    return dst


def names():
    java = (b.ROOT / "src/main/java/plan/sencly/LegacyNames.java").read_text("utf-8")
    return "".join(f"{key}\t{value}\n" for key, value in sorted(re.findall(
        r'Map.entry\("([^"]+)", "([^"]+)"\)', java)))


# This is the lock file in the BASE commit, independent of the candidate's optional addons.
LEGACY_LOCK_SHA256 = "b4a5d1baf1b301eb49d1da8c1ee2857a3ec17e4f1bd83fb5d9009887cbca7583"


def legacy_lock():
    raw = (OLD / "mods.lock.json").read_bytes()
    if hashlib.sha256(raw).hexdigest() != LEGACY_LOCK_SHA256:
        raise RuntimeError(f"Wrong legacy dependency manifest for {BASE[:7]}")
    return json.loads(raw)


def legacy_dependency(entry, scratch=None):
    # A shared artifact is safe only if its *old* filename and full digest match.
    name = entry["file"]
    for root in (b.STAGE / "mods", b.ADDONS, b.ROOT / "mods"):
        source = root / name
        if source.is_file() and b.digest(source) == entry["sha256"]:
            return source
    if scratch is not None:
        # Removed dependencies can still be published blobs in the historical tree.
        # Stream into the throwaway directory and authenticate before staging.
        source = scratch / name
        with source.open("wb") as out:
            result = subprocess.run(["git", "cat-file", "blob", f"{BASE}:mods/{name}"],
                                    cwd=b.ROOT, stdout=out, stderr=subprocess.PIPE)
        if result.returncode == 0 and b.digest(source) == entry["sha256"]:
            return source
    raise RuntimeError(f"Missing or changed {BASE[:7]} dependency: {name}")


def archive():
    """Recreate the published pack, including its exact binaries, from the pinned Git tree."""
    OLD.mkdir(exist_ok=True, parents=True)
    if OLD.resolve() != OLD:
        raise ValueError("Legacy QA must stay inside this worktree")
    modules = ["mods/" + name for name in b.MODULE_BY_JAR]
    # Do not trust an earlier candidate's extracted pack, probes or compiled classes.
    with tempfile.TemporaryDirectory(dir=OLD) as temp:
        path = Path(temp) / "source.zip"
        subprocess.run(["git", "archive", "--format=zip", "--output=" + str(path),
                        BASE, "--", "mods.lock.json", "pack", *modules], cwd=b.ROOT, check=True)
        with ZipFile(path) as z:
            if z.comment != BASE.encode():
                raise RuntimeError("Unexpected legacy commit")
            z.extract("mods.lock.json", OLD)
            dependencies = legacy_lock()
            for name in modules:
                b.validate_module(Path(z.extract(name, OLD)))
            for name in z.namelist():
                if name.startswith("pack/") and not name.endswith("/"):
                    z.extract(name, OLD)
        for entry in dependencies.values():
            shutil.copyfile(legacy_dependency(entry, Path(temp)), OLD / "mods" / entry["file"])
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
    lock = legacy_lock() if target == OLD else b.LOCK
    libs.extend(target / "mods" / dep["file"] for dep in lock.values())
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
    source = OLD if old else b.STAGE
    lock = legacy_lock() if old else b.LOCK
    client_only = LEGACY_CLIENT_ONLY if old else CLIENT_ONLY
    for key, entry in lock.items():
        if not server or key not in client_only:
            shutil.copyfile(source / "mods" / entry["file"], mods / entry["file"])
    for name in b.MODULE_BY_JAR:
        shutil.copyfile(source / "mods" / name, mods / name)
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


def launch(dst, args, *, background=False):
    print(f"\nStarting {dst.name} ({dst})", flush=True)
    startup = None
    if background and sys.platform == "win32":
        startup = subprocess.STARTUPINFO()
        startup.dwFlags |= subprocess.STARTF_USESHOWWINDOW
        startup.wShowWindow = 7  # SW_SHOWMINNOACTIVE: leave the user's foreground window alone.
    with (dst / "console.log").open("wb") as output:
        return subprocess.Popen(args, cwd=dst, stdout=output, stderr=output, stdin=subprocess.DEVNULL,
                                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0), startupinfo=startup)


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
    return launch(dst, [JAVA, *vm_usage.jvm_args(phase=phase),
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


def check_console(dst):
    """A probe can write PASS before the final server shutdown has actually succeeded."""
    fleet_server = dst.name == "fleet"
    stopping = saved = False
    with (dst / "console.log").open(encoding="utf-8", errors="replace") as log:
        for line in log:
            if ("/ERROR]" in line and "KubeJS" in line) or re.search(r"with [1-9]\d* failed recipes", line):
                raise RuntimeError(f"{dst.name} KubeJS failure: {line[:320].strip()}")
            if not fleet_server:
                continue
            if line.rstrip().endswith("Stopping server"):
                stopping, saved = True, False
            if stopping and line.rstrip().endswith("All dimensions are saved"):
                saved = True
            if (re.search(r"\bException stopping (?:the )?server\b", line) or "java.lang.NoClassDefFoundError:" in line
                    or 'Exception in thread "Netty Server IO' in line
                    or stopping and re.search(r"/(?:ERROR|FATAL)\]|\bException in thread\b|"
                                              r"[\w.$]+(?:Exception|Error)\b|[Ff]ailed to (?:save|stop|close)", line)):
                raise RuntimeError(f"Server did not shut down cleanly: {line[:420].strip()}")
    if fleet_server and not saved:
        raise RuntimeError(f"Missing final all-dimensions save after Stopping server\n{tail(dst)}")


def verdict(dst, process, limit=260, marker="SERVER"):
    try:
        result = process.wait(timeout=limit)
    except subprocess.TimeoutExpired:
        stop(process)
        raise RuntimeError(f"{dst.name} timeout\n{tail(dst)}") from None
    record = dst / (marker + "-PASS")
    problem = dst / (marker + "-FAIL")
    if result or not record.is_file() or problem.exists():
        reason = problem.read_text("utf-8")[-MAX_LOG:] if problem.exists() else tail(dst)
        raise RuntimeError(f"{dst.name} exited with {result}\n{reason}")
    if dst.name != "baseline":
        check_console(dst)
    summary = record.read_text("utf-8").strip()
    if not summary:
        raise RuntimeError(f"empty result for {dst}")
    print(summary, flush=True)
    return summary


def fingerprint(world):
    return {f.relative_to(world).as_posix(): b.digest(f) for f in sorted(world.rglob("*")) if f.is_file()}


def queue_rollback(root):
    """Let the actual previous main read, change and rewrite the candidate's research NBT."""
    revision = "0c7982ef6bb7e954b496e178569b09047637c0a1"
    current = b.STAGE / "mods" / b.MOD
    previous = root / "v4-core.jar"
    previous.write_bytes(subprocess.check_output(
        ["git", "show", revision + ":mods/sencly-core-0.3.0.jar"], cwd=b.ROOT))
    cp = classpath()
    if cp.split(os.pathsep).count(str(current)) != 1:
        raise RuntimeError("Unexpected core classpath")
    out = javac(root / "rollback-probe", [HERE / "compat/QueueRollback.java"], cp)
    for phase, jar in (("seed", current), ("old", previous), ("restore", current)):
        entries = [str(jar) if part == str(current) else part for part in cp.split(os.pathsep)]
        env = {**os.environ, "CLASSPATH": os.pathsep.join([str(out), *entries])}
        subprocess.run([JAVA, "-ea", "plan.sencly.research.QueueRollback",
                        phase, jar, root / "queue-roundtrip.dat"], cwd=root, env=env, check=True, timeout=90)
    return f"Team NBT: candidate -> {revision[:7]} -> candidate, live and paused research intact"


def upgrade(root, current, old):
    rollback = queue_rollback(root)
    print(rollback, flush=True)
    first = folder(root, "baseline", old, old=True)
    report = [rollback, verdict(first, dedicated(first, "baseline"))]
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


def client(dst, actor, port, opening):
    """Use the local PCL libraries, a fresh profile and no account credentials."""
    phase = (dst / ".sencly-qa").read_text("utf-8").strip()
    fleet_client = phase == "fleet"
    heap = vm_usage.heap_args(dst, phase)
    profile, original = b.profile()
    local = dst / "trial-1.21.1.jar"
    shutil.copyfile(original, local)
    (dst / "natives").mkdir()
    width, height, scale = (1120, 684, 2) if actor == 0 else (1440, 900, 3)
    options = ("version:3955\nlang:zh_cn\npauseOnLostFocus:false\nonboardAccessibility:false\n"
               "renderDistance:5\nsimulationDistance:5\nsoundCategory_master:0.0\n"
               f"maxFps:45\nguiScale:{scale}\nenableVsync:false\nfullscreen:false\n")
    if heap:
        options += "mipmapLevels:0\nclouds:false\ngraphicsMode:0\n"
    b.install_pack_files(dst, options)
    if fleet_client:
        # Keep the early loader window from consuming the background startup request.
        fml = dst / "config/fml.toml"
        if not fml.exists():
            fml.write_text("earlyWindowControl = false\n", encoding="utf8")
    if heap:
        renderer = dst / "config/sodium-options.json"
        if not renderer.exists():
            renderer.write_text(json.dumps({"advanced": {"enable_memory_tracing": False,
                                                          "cpu_render_ahead_limit": 1},
                                            "performance": {"chunk_builder_threads": 1}}), encoding="utf8")
        (dst / "config/iris.properties").write_text("enableShaders=false\nshaderPack=\n", encoding="utf8")
    user = ("Freighter", "Navigator")[actor]
    variables = {"natives_directory": dst / "natives", "launcher_name": "LocalTrial", "launcher_version": "1",
                 "classpath": os.pathsep.join(map(str, b.libraries(profile) + [local])), "version_name": local.stem,
                 "library_directory": b.LIB, "classpath_separator": os.pathsep}
    # The console trial reuses the live JEI probe, but has no fleet actor or rendezvous.
    probe_actor = -1 if phase == "console" else actor
    vm = [*vm_usage.jvm_args(actor, phase=phase), *heap,
          "-Dfile.encoding=UTF-8", "-Dsencly.qa=" + phase, f"-Dsencly.port={port}", f"-Dsencly.actor={probe_actor}",
          "-Dsencly.opening=" + str(opening).lower()]
    if fleet_client:
        vm.extend([f"-Dsencly.window.width={width}", f"-Dsencly.window.height={height}"])
    for argument in profile["arguments"]["jvm"]:
        if isinstance(argument, str):
            for name, value in variables.items():
                argument = argument.replace("$" + "{" + name + "}", str(value))
            vm.append(argument)
    args = [profile["mainClass"], "--version", local.stem, "--gameDir", dst, "--assetsDir", b.GAME / "assets",
            "--assetIndex", profile["assets"], "--username", user, "--accessToken", "0",
            "--width", str(width), "--height", str(height), *profile["arguments"]["game"][-10:]]
    command = [JAVA, *vm, *args]
    # Camera probes still provide a two-argument launch callback.
    return launch(dst, command, background=True) if fleet_client or phase == "console" else launch(dst, command)


def opening_trial(root, current):
    (root / "signals").mkdir()
    dst = folder(root, "opening", current, server=False)
    return verdict(dst, client(dst, 0, 0, True), 750, "CLIENT")


def fleet(root, current, seconds=1800, opening=True):
    """Stagger startup. Check milestones so a failed process never leaves other clients waiting."""
    box = root / "signals"
    box.mkdir()
    port = local_port()
    active = {}
    seen = set()
    start = time.monotonic()
    last = start
    milestone = "starting"

    def poll():
        nonlocal last, milestone
        for mark in box.iterdir():
            if mark.name not in seen:
                seen.add(mark.name)
                milestone = mark.name
                last = time.monotonic()
                print(f"{int(last - start)}s - {mark.name}", flush=True)
        vm_usage.record(root, active, milestone)
        for loc, proc in active.items():
            for code in ("CLIENT", "SERVER"):
                if (loc / (code + "-FAIL")).is_file():
                    raise RuntimeError(f"{loc.name} failed\n" + (loc / (code + "-FAIL")).read_text("utf-8")[-MAX_LOG:])
            if proc.poll() is not None and (proc.returncode or not any(loc.glob("*-PASS"))):
                raise RuntimeError(f"{loc.name} exited unexpectedly with {proc.returncode}\n{tail(loc)}")
        now = time.monotonic()
        silence = seconds + 300 if "soak" in seen and "drain" not in seen else 840
        if "empty-server" in seen:
            silence = 90
        if now - last > silence or now - start > seconds + 2600:
            raise RuntimeError("QA timeout at " + str(sorted(seen)) + "\n" + "\n".join(tail(loc)[-1300:] for loc in active))
        time.sleep(1)

    try:
        for actor, label in enumerate(("helm", "wing")):
            vm_usage.wait_for_headroom(actor, poll)
            dst = folder(root, "fleet", current, server=False, label=label)
            active[dst] = client(dst, actor, port, actor == 0 and opening)
            while f"title.{actor}" not in seen:
                poll()
        vm_usage.wait_for_headroom(2, poll)
        srv = folder(root, "fleet", current)
        active[srv] = dedicated(srv, "fleet", port, (f"-Dsencly.port={port}", f"-Dsencly.soak={seconds}"))
        while any(p.poll() is None for p in active.values()):
            poll()
        return {loc.name: verdict(loc, proc, 5, "SERVER" if loc == srv else "CLIENT") for loc, proc in active.items()}
    finally:
        for proc in active.values():
            stop(proc)
