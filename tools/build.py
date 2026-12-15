"""Offline builder for a standalone PCL instance. Reads only the listed game files."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import tomllib
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".build"
VERSION = "天书工程 · Sencly‘s Project 0.3.0"
CORE_VERSION = VERSION.rsplit(" ", 1)[1]
MOD = f"sencly-core-{CORE_VERSION}.jar"
STELLAR_VERSION = "0.1.0"
STELLAR = f"sencly-stellaris-{STELLAR_VERSION}.jar"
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
ADDONS = Path(os.environ.get("SENCLY_ADDONS", ROOT / ".build/oritech-addons"))
PACK = ROOT / "pack"
STAGE = CACHE / VERSION

def digest(path, alg="sha256"):
    with path.open("rb") as fp:
        return hashlib.file_digest(fp, alg).hexdigest()

def dependency_files(folder):
    """Find and hash-check every dependency without modifying the profile."""
    paths = {}
    for item in LOCK.values():
        name = item["file"]
        candidates = [folder / "mods" / name]
        if "url" in item:
            candidates.append(ADDONS / name)
        for path in candidates:
            if path.is_file() and digest(path) == item["sha256"]:
                paths[name] = path
                break
        else:
            raise FileNotFoundError(f"找不到 SHA-256 匹配的依赖：{name}")
    return paths


def profile():
    for folder in (GAME / "versions").iterdir():
        if not folder.is_dir():
            continue
        meta = folder / (folder.name + ".json")
        if not meta.is_file():
            continue
        p = json.loads(meta.read_text(encoding="utf-8-sig"))
        if p.get("clientVersion") != "1.21.1" or "21.1.211" not in p["arguments"]["game"]:
            continue
        jar = folder / (folder.name+".jar")
        if not jar.is_file() or digest(jar,"sha1")!="30c73b1c5da787909b2f73340419fdf13b9def88":
            continue
        try:
            dependency_files(folder)
        except FileNotFoundError:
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
    (folder/"options.txt").write_text(options.rstrip()+"\ntutorialStep:none"+"\n"+keys+"\n",encoding="utf8")

def selected_modules():
    if os.getenv("SENCLY_CORE_ONLY") == "1" or not (ROOT/"stellaris").exists():
        return (MOD,)
    return MOD, STELLAR


def check_stage(folder, modules):
    # Never silently remove a previous release or an extra user mod.
    unexpected = [f.name for f in folder.iterdir()
                  if f.suffix.lower() == ".jar" and f.name not in (*DEPS, *modules)]
    if unexpected:
        raise ValueError(f"Move extra JARs outside {folder} before rebuilding: {unexpected}")


def validate_module(path, test=False):
    with ZipFile(path) as jar:
        names = jar.namelist()
        if not test and any(n.endswith(("/Smoke.class", "/GalaxyTest.class")) for n in names):
            raise ValueError("Release contains Smoke or GalaxyTest")
        meta = "META-INF/neoforge.mods.toml"
        if names.count(meta) != 1:
            raise ValueError(f"Invalid metadata: {path}")
        data = tomllib.loads(jar.read(meta).decode("utf8"))
        expected = {MOD: ("sencly", CORE_VERSION), STELLAR: ("sencly_stellaris", STELLAR_VERSION)}
        actual = [(m.get("modId"), m.get("version")) for m in data.get("mods", [])]
        if actual != [expected[path.name]]:
            raise ValueError(f"Unexpected module/version: {actual}")
        core = "plan/sencly/Sencly.class"
        stellar = "plan/sencly/stellaris/Stellaris.class"
        if (names.count(core), names.count(stellar)) != ((1, 0) if path.name == MOD else (0, 1)):
            raise ValueError("Missing or duplicate module entrypoint")
        if path.name == STELLAR:
            deps = data.get("dependencies", {}).get("sencly_stellaris", [])
            if not any(d.get("modId") == "sencly" and d.get("type") == "required"
                       and d.get("versionRange") == "[0.3.0,0.4.0)" for d in deps):
                raise ValueError("Stellaris must require sencly")


def compile_modules(p, folder, modules, test=False):
    for name in modules:
        compile_mod(p, folder/name, test=test and name == MOD)
        validate_module(folder/name, test=test and name == MOD)


def compile_mod(p, dest, test=False):
    classpath = libraries(p) + list((LIB/"net/neoforged/neoforge/21.1.211").glob("*.jar")) + list(
        (LIB/"net/minecraft/client/1.21.1-20240808.144430").glob("*-srg.jar"))
    stellar = dest.name == STELLAR
    root = ROOT/"stellaris" if stellar else ROOT
    if stellar:
        classpath.append(dest.parent/MOD)
    sources = list((root/"src/main/java").rglob("*.java"))
    classpath += [dest.parent/LOCK[k]["file"] for k in ("jade","ftbteams","ftblibrary","architectury","jei")]
    if test:
        sources += list((ROOT/"src/test/java").rglob("*.java"))
        classpath += [dest.parent/LOCK[k]["file"] for k in ("ftbquests",)]
    with tempfile.TemporaryDirectory(dir=CACHE, ignore_cleanup_errors=True) as tmp:
        output = Path(tmp)
        shutil.copytree(root/"src/main/resources",output,dirs_exist_ok=True)
        subprocess.run([JDK/"bin/javac.exe", "-proc:none", "-encoding","UTF-8","--release","21",
                        "-classpath",os.pathsep.join(map(str,classpath)), "-d",output, *sources],check=True)
        if not stellar:
            subprocess.run([JDK/"bin/java.exe","-Dfile.encoding=UTF-8",ROOT/"tools/Art.java",output],check=True)
        if not test and not stellar:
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
    modules = selected_modules()
    check_stage(STAGE/"mods", modules)
    (STAGE/(VERSION+".json")).write_text(json.dumps(p,ensure_ascii=False,indent=2), encoding="utf8")
    shutil.copyfile(jar, STAGE/(VERSION+".jar"))
    for name, source in dependency_files(jar.parent).items():
        shutil.copyfile(source,STAGE/"mods"/name)
    (STAGE/"PCL/Setup.ini").write_text(
        "VersionArgumentIndie:1\nVersionArgumentIndieV2:True\nLogo:PCL\\Logo.png\nLogoCustom:True\n"
        "CustomInfo:Sencly | I 采运设置 · J 任务 | 1.21.1 NeoForge\n",encoding="utf8")
    install_pack_files(STAGE,"version:3955\nlang:zh_cn\nrenderDistance:10\nsimulationDistance:8\n")
    compile_modules(p, STAGE/"mods", modules)
    dist=ROOT/"dist"
    dist.mkdir(exist_ok=True)
    for name in modules:
        shutil.copyfile(STAGE/"mods"/name, dist/name)
    for f in sorted((STAGE/"mods").iterdir()):
        print(f.name,digest(f))
    print("Built",STAGE)

if __name__=="__main__":
    build()
