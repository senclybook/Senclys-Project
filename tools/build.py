"""Offline builder for a standalone PCL instance. Reads only the listed game files."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".build"
VERSION = "天书工程 · Sencly‘s Project 0.3.0"
MOD = "sencly-0.3.0.jar"
GAME = Path(os.environ.get("SENCLY_MC", "D:/.minecraft"))
LIB = GAME / "libraries"
JDK = CACHE / "JAVA21"
if not (JDK / "bin/javac.exe").exists():
    JDK = Path(os.environ.get("JAVA_HOME", ""))
if not (JDK / "bin/javac.exe").exists():
    JDK = Path(os.environ.get("APPDATA", "")) / ".minecraft/runtime/java-runtime-delta"
if not (JDK / "bin/javac.exe").exists():
    raise RuntimeError("缺少 JDK 21：设置 JAVA_HOME，或放到 .build/JAVA21，或保留 Mojang 的 java-runtime-delta")
LOCK = json.loads((ROOT / "mods.lock.json").read_text(encoding="utf8"))
DEPS = [entry["file"] for entry in LOCK.values()]
PACK = ROOT / "pack"
STAGE = CACHE / VERSION

def digest(path, alg="sha256"):
    with path.open("rb") as fp:
        return hashlib.file_digest(fp, alg).hexdigest()

def profile():
    for folder in (GAME / "versions").iterdir():
        if not folder.is_dir():
            continue
        meta = folder / (folder.name + ".json")
        if not meta.is_file() or not all((folder/"mods"/d).is_file() for d in DEPS):
            continue
        p = json.loads(meta.read_text(encoding="utf-8-sig"))
        if p.get("clientVersion") != "1.21.1" or "21.1.211" not in p["arguments"]["game"]:
            continue
        jar = folder / (folder.name+".jar")
        if digest(jar,"sha1")!="30c73b1c5da787909b2f73340419fdf13b9def88":
            continue
        if not all(digest(folder/"mods"/item["file"])==item["sha256"] for item in LOCK.values()):
            continue
        p["id"]=VERSION
        return p,jar
    raise RuntimeError("缺少 1.21.1 / NeoForge 21.1.211 实例或指定依赖")

def libraries(p):
    out = {}
    for entry in p["libraries"]:
        artifact = entry["downloads"]["artifact"]
        f = LIB / artifact["path"]
        if "rules" in entry and not any(r.get("os",{}).get("name")=="windows" for r in entry["rules"]):
            continue
        if "natives-windows-" in f.name:
            continue
        if not f.is_file():
            raise FileNotFoundError(f)
        out[f] = None
    return list(out)

def install_pack_files(folder, options):
    shutil.copytree(PACK/"config",folder/"config",dirs_exist_ok=True)
    shutil.copytree(PACK/"kubejs",folder/"kubejs",dirs_exist_ok=True)
    keys = (PACK/"keybindings.txt").read_text(encoding="utf8").strip()
    (folder/"options.txt").write_text(options.rstrip()+"\n"+keys+"\n",encoding="utf8")

def compile_mod(p, dest, test=False):
    classpath = libraries(p) + list((LIB/"net/neoforged/neoforge/21.1.211").glob("*.jar")) + list(
        (LIB/"net/minecraft/client/1.21.1-20240808.144430").glob("*-srg.jar"))
    sources = list((ROOT/"src/main/java").rglob("*.java"))
    classpath.append(dest.parent/LOCK["jade"]["file"])
    if test:
        sources += list((ROOT/"src/test/java").rglob("*.java"))
        classpath += [dest.parent/LOCK[k]["file"] for k in ("ftbquests","ftblibrary","ftbteams","architectury","jei")]
    with tempfile.TemporaryDirectory(dir=CACHE, ignore_cleanup_errors=True) as tmp:
        output = Path(tmp)
        shutil.copytree(ROOT/"src/main/resources",output,dirs_exist_ok=True)
        subprocess.run([JDK/"bin/javac.exe", "-proc:none", "-encoding","UTF-8","--release","21",
                        "-classpath",os.pathsep.join(map(str,classpath)), "-d",output, *sources],check=True)
        subprocess.run([JDK/"bin/java.exe","-Dfile.encoding=UTF-8",ROOT/"tools/Art.java",output],check=True)
        if not test:
            shutil.copyfile(output/"sencly.png",STAGE/"PCL/Logo.png")
        with ZipFile(dest,"w",compression=ZIP_DEFLATED) as z:
            for f in sorted(output.rglob("*")):
                if f.is_file():
                    if f.suffix in (".json",".mcmeta"):
                        json.loads(f.read_text(encoding="utf8"))
                    z.write(f,f.relative_to(output).as_posix())

def build():
    p, jar = profile()
    for folder in ("mods","PCL"):
        (STAGE/folder).mkdir(exist_ok=True, parents=True)
    (STAGE/(VERSION+".json")).write_text(json.dumps(p,ensure_ascii=False,indent=2), encoding="utf8")
    shutil.copyfile(jar, STAGE/(VERSION+".jar"))
    for d in DEPS:
        shutil.copyfile(jar.parent/"mods"/d,STAGE/"mods"/d)
    (STAGE/"PCL/Setup.ini").write_text(
        "VersionArgumentIndie:1\nVersionArgumentIndieV2:True\nLogo:PCL\\Logo.png\nLogoCustom:True\n"
        "CustomInfo:Sencly | I 采运设置 · J 任务 | 1.21.1 NeoForge\n",encoding="utf8")
    install_pack_files(STAGE,"version:3955\nlang:zh_cn\nrenderDistance:10\nsimulationDistance:8\n")
    compile_mod(p,STAGE/"mods"/MOD)
    dist=ROOT/"dist"
    dist.mkdir(exist_ok=True)
    shutil.copyfile(STAGE/"mods"/MOD,dist/MOD)
    for f in sorted((STAGE/"mods").iterdir()):
        print(f.name,digest(f))
    print("Built",STAGE)

if __name__=="__main__":
    build()
