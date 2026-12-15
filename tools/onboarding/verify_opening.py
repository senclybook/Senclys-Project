"""Exercise the new player's first production steps in a disposable NeoForge test instance."""
import argparse
import os
import re
import shutil
import subprocess
import time
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

SOURCE = Path(__file__).resolve().parent
VERSION = "21.1.211"


def prepare(server, libraries, run):
    if not re.search(r"^eula=true\s*$", (server / "eula.txt").read_text(), re.M):
        raise ValueError("Use a prepared disposable server that already accepted the EULA.")
    # A fresh directory only: never copy any saves or reuse a player instance.
    run.mkdir()
    for name in ("libraries", "mods", "config", "kubejs"):
        shutil.copytree(server / name, run / name)
    shutil.copyfile(server / "eula.txt", run / "eula.txt")
    (run / "server.properties").write_text(
        "server-ip=127.0.0.1\nserver-port=0\nlevel-name=onboarding-probe\n"
        "view-distance=3\nsimulation-distance=3\nenable-rcon=false\n",
        encoding="utf-8",
    )
    core, = (run / "mods").glob("sencly-core-*.jar")
    create, = (run / "mods").glob("create-1.21.1-6.0.6.jar")
    # Create already loads this nested JAR at runtime. Extract it solely to let
    # javac resolve the compile-time Depot superclass, not as a second mod.
    pondering = run / "compile-only-ponder.jar"
    with ZipFile(create) as z:
        member, = [name for name in z.namelist()
                   if name.startswith("META-INF/jarjar/Ponder-") and name.endswith(".jar")]
        pondering.write_bytes(z.read(member))
    cp = list((libraries / "net/neoforged/neoforge" / VERSION).glob("*.jar"))
    cp += list((libraries / "net/minecraft/client").rglob("*-srg.jar"))
    cp += [p for p in libraries.rglob("*.jar") if "-natives-" not in p.name and p not in cp]
    cp += list((run / "mods").glob("*.jar")) + [pondering]
    output = run / "probe-classes"
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-proc:none",
                    "-source", "21", "-target", "21", "-encoding", "UTF-8",
                    "-classpath", os.pathsep.join(map(str, cp)), "-d", str(output),
                    str(SOURCE / "EarlyLineProbe.java")], check=True)
    with ZipFile(core, "a", ZIP_DEFLATED) as z:
        for p in output.rglob("*.class"):
            name = p.relative_to(output).as_posix()
            if name in z.namelist():
                raise ValueError("Expected a production, uninstrumented core JAR.")
            z.write(p, name)


def verify(run):
    log = run / "opening.log"
    args = "win_args.txt" if os.name == "nt" else "unix_args.txt"
    cmd = ["java", "-Xms384M", "-Xmx2G", "-Dsencly.test.onboardingLine=true",
           f"@libraries/net/neoforged/neoforge/{VERSION}/{args}", "nogui"]
    with log.open("w") as out:
        proc = subprocess.Popen(cmd, cwd=run, stdin=subprocess.PIPE,
                                stdout=out, stderr=subprocess.STDOUT, text=True)
        try:
            end = time.monotonic() + 200
            while proc.poll() is None and time.monotonic() < end:
                if re.search(r"SENCLY_OPENING_(PASS|FAIL)", log.read_text(errors="replace")):
                    break
                time.sleep(0.5)
        finally:
            if proc.poll() is None:
                proc.stdin.write("stop\n")
                proc.stdin.flush()
                try:
                    proc.wait(timeout=45)
                except subprocess.TimeoutExpired:
                    proc.kill()
                    proc.wait()
    data = log.read_text(errors="replace")
    if proc.returncode or "SENCLY_OPENING_FAIL" in data or "SENCLY_OPENING_PASS" not in data:
        raise RuntimeError(f"Opening regression did not pass. Inspect {log}")
    print(next(x for x in data.splitlines() if "SENCLY_OPENING_PASS" in x))


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("server", type=Path, help="Prepared dedicated test server, not a player instance")
    cli.add_argument("libraries", type=Path, help="Client libraries used to compile the core mod")
    cli.add_argument("output", type=Path, help="New directory outside the server and library directories")
    a = cli.parse_args()
    server, libraries, run = (p.resolve() for p in (a.server, a.libraries, a.output))
    if run.is_relative_to(server) or run.is_relative_to(libraries):
        cli.error("Choose a fresh standalone output directory.")
    prepare(server, libraries, run)
    verify(run)
