"""Exercise a prepared NeoForge dedicated candidate in a new disposable directory."""
import argparse
import os
import re
import shutil
import subprocess
import time
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

BASE = Path(__file__).resolve().parent
VERSION = "21.1.211"


def quests(pack):
    # Existing ids may move between chapters; moving must not create fresh ids.
    original = {f"52{era*100+n:014d}" for era, size in enumerate((19,5,5,5,5,8,6))
                for n in range(1,size+1)}
    original.update(f"62{n:014d}" for n in range(1,18))
    ids = []
    for file in (pack/"config/ftbquests/quests/chapters").glob("*.snbt"):
        ids.extend(re.findall(r'^\s*id:\s*"([56]2[0-9A-F]{14})"',file.read_text(encoding="utf-8"),re.M))
    if original - set(ids) or len(set(ids)) != len(ids):
        raise ValueError(f"Missing or duplicate quest ids: {sorted(original-set(ids))}, "
                         f"{sorted({i for i in ids if ids.count(i)>1})}")
    print("Preserved 70 baseline quest IDs",flush=True)


def prepare(src, libs, dst):
    if not re.search(r'^eula=true\s*$',(src/"eula.txt").read_text(),re.M):
        raise ValueError("Use an existing test server with an accepted EULA")
    quests(src)
    dst.mkdir()
    for folder in ("libraries","mods","config","kubejs"):
        shutil.copytree(src/folder,dst/folder)
    shutil.copyfile(src/"eula.txt",dst/"eula.txt")
    (dst/"server.properties").write_text("server-ip=127.0.0.1\nserver-port=0\nlevel-name=dsp-probe\n"
        "view-distance=3\nsimulation-distance=3\nenable-rcon=false\n")
    core, = (dst/"mods").glob("sencly-core-*.jar")
    cp = sorted((libs/"net/neoforged/neoforge"/VERSION).glob("*.jar"))
    cp += list((libs/"net/minecraft/client").rglob("*-srg.jar"))
    cp += [p for p in libs.rglob("*.jar") if "-natives-" not in p.name and p not in cp]
    cp += list((dst/"mods").glob("*.jar"))
    classes = dst/"probe-classes"
    subprocess.run(["java","-m","jdk.compiler/com.sun.tools.javac.Main","-proc:none",
        "-source","21","-target","21","-encoding","UTF-8","-classpath",os.pathsep.join(map(str,cp)),
        "-d",str(classes),str(BASE/"DspProbe.java")],check=True)
    with ZipFile(core,"a",ZIP_DEFLATED) as jar:
        for path in classes.rglob("*.class"):
            name = path.relative_to(classes).as_posix()
            if name in jar.namelist():
                raise ValueError("Expected an uninstrumented candidate jar")
            jar.write(path,name)


def run(dst,mode):
    log = dst/(mode+".log")
    args = "win_args.txt" if os.name=="nt" else "unix_args.txt"
    cmd = ["java","-Xms512M","-Xmx2G","-Dsencly.dspProbe="+mode,
           f"@libraries/net/neoforged/neoforge/{VERSION}/{args}","nogui"]
    with log.open("w") as out:
        p = subprocess.Popen(cmd,cwd=dst,stdin=subprocess.PIPE,stdout=out,stderr=subprocess.STDOUT,text=True)
        try:
            deadline = time.monotonic()+240
            while p.poll() is None and time.monotonic()<deadline:
                data = log.read_text(errors="replace")
                if "DSP_PROBE_" in data:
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
        if "DSP_" in line:
            print(line,flush=True)
    if (p.returncode or "DSP_PROBE_PASS "+mode not in data or "DSP_PROBE_FAIL" in data
            or not re.search(r"\b0 failed recipes\b",data)):
        raise RuntimeError(f"Probe failed: inspect {log}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("server",type=Path,help="Prepared dedicated server (not a player instance)")
    parser.add_argument("libraries",type=Path,help="NeoForge client libraries used to compile the mod")
    parser.add_argument("output",type=Path,help="New, nonexisting temporary server path")
    args = parser.parse_args()
    prepare(args.server.resolve(),args.libraries.resolve(),args.output.resolve())
    for mode in ("fresh","resume"):
        run(args.output.resolve(),mode)
