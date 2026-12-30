"""Offline declarative multi-module builder for a standalone PCL instance."""
from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import tomllib
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / ".build"
VERSION = "天书工程 · Sencly‘s Project 0.3.0"
CORE_VERSION = VERSION.rsplit(" ", 1)[1]
MOD = f"sencly-core-{CORE_VERSION}.jar"
ARRIVAL = f"sencly-arrival-{CORE_VERSION}.jar"
OUTPOST = f"sencly-outpost-{CORE_VERSION}.jar"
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


@dataclass(frozen=True)
class ModuleSpec:
    jar: str
    mod_id: str
    version: str
    rel_root: str
    entrypoint: str
    requires_core: bool = True
    run_art: bool = False


MODULES = (
    ModuleSpec(MOD, "sencly", CORE_VERSION, ".", "plan/sencly/Sencly.class", requires_core=False, run_art=True),
    ModuleSpec(ARRIVAL, "sencly_arrival", CORE_VERSION, "modules/arrival", "plan/sencly/arrival/SenclyArrival.class"),
    ModuleSpec(OUTPOST, "sencly_outpost", CORE_VERSION, "modules/outpost", "plan/sencly/outpost/SenclyOutpost.class"),
    ModuleSpec(STELLAR, "sencly_stellaris", STELLAR_VERSION, "modules/stellaris", "plan/sencly/stellaris/Stellaris.class"),
)
MODULE_BY_JAR = {m.jar: m for m in MODULES}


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
        jar = folder / (folder.name + ".jar")
        if not jar.is_file() or digest(jar, "sha1") != "30c73b1c5da787909b2f73340419fdf13b9def88":
            continue
        try:
            dependency_files(folder)
        except FileNotFoundError:
            continue
        p["id"] = VERSION
        return p, jar
    raise RuntimeError("缺少 1.21.1 / NeoForge 21.1.211 实例或指定依赖")


def libraries(p):
    out = {}
    for entry in p["libraries"]:
        artifact = entry["downloads"]["artifact"]
        f = LIB / artifact["path"]
        if "rules" in entry and not any(r.get("os", {}).get("name") == "windows" for r in entry["rules"]):
            continue
        if "natives-windows-" in f.name:
            continue
        if not f.is_file():
            raise FileNotFoundError(f)
        out[f] = None
    return list(out)


_PACK_STAGE_SCAN = (
    ("config/ftbquests/quests", ".snbt"),
    ("kubejs/startup_scripts", ".js"),
    ("kubejs/server_scripts", ".js"),
    ("kubejs/client_scripts", ".js"),
)


def check_pack_stage(folder):
    """Do not let an obsolete quest or script survive a reused build directory."""
    stale = []
    for base, extension in _PACK_STAGE_SCAN:
        target = folder / base
        for staged in target.rglob("*"):
            rel = staged.relative_to(folder)
            if staged.is_file() and staged.suffix.lower() == extension and not (PACK / rel).is_file():
                stale.append(rel.as_posix())
    if stale:
        raise ValueError(f"Back up extra quest/script files outside {folder} before rebuilding: {sorted(stale)}")


def install_pack_files(folder, options):
    check_pack_stage(folder)
    shutil.copytree(PACK / "config", folder / "config", dirs_exist_ok=True)
    shutil.copytree(PACK / "kubejs", folder / "kubejs", dirs_exist_ok=True)
    if (PACK / "shaderpacks").is_dir():
        shutil.copytree(PACK / "shaderpacks", folder / "shaderpacks", dirs_exist_ok=True)
    keys = (PACK / "keybindings.txt").read_text(encoding="utf8").strip()
    (folder / "options.txt").write_text(options.rstrip() + "\ntutorialStep:none\n" + keys + "\n", encoding="utf8")


def selected_modules():
    if os.getenv("SENCLY_CORE_ONLY") == "1":
        return (MOD,)
    picked = []
    for spec in MODULES:
        if not spec.requires_core or (ROOT / spec.rel_root).exists():
            picked.append(spec.jar)
    return tuple(picked)


def check_stage(folder, modules):
    # Never silently remove a previous release or an extra user mod.
    unexpected = [f.name for f in folder.iterdir()
                  if f.suffix.lower() == ".jar" and f.name not in (*DEPS, *modules)]
    if unexpected:
        raise ValueError(f"Move extra JARs outside {folder} before rebuilding: {unexpected}")


def validate_module(path):
    spec = MODULE_BY_JAR.get(path.name)
    if spec is None:
        raise ValueError(f"Unknown module JAR: {path.name}")
    with ZipFile(path) as jar:
        names = jar.namelist()
        forbidden = {"Smoke", "SentryTrial", "WarehouseFeed", "RelayOrderProbe", "FieldCamera", "SkyportTrial", "Showcase", "ShipProbe", "JeiProbe", "Fixture", "RunningBook",
                     "LegacyWrite", "UpgradeRead", "LiveRecipes", "ServerProbe", "FleetLoad", "TeamSeed"}
        for name in names:
            if name.startswith("plan/sencly/") and name.endswith(".class"):
                base = Path(name).stem.split("$")[0]
                if base in forbidden or base.endswith(("Probe", "Test")):
                    raise ValueError(f"Release contains {base}")
        meta = "META-INF/neoforge.mods.toml"
        if names.count(meta) != 1:
            raise ValueError(f"Invalid metadata: {path}")
        data = tomllib.loads(jar.read(meta).decode("utf8"))
        actual = [(m.get("modId"), m.get("version")) for m in data.get("mods", [])]
        if actual != [(spec.mod_id, spec.version)]:
            raise ValueError(f"Unexpected module/version: {actual}")
        for other in MODULES:
            expected_count = 1 if other.jar == spec.jar else 0
            if names.count(other.entrypoint) != expected_count:
                raise ValueError(f"Missing or duplicate module entrypoint: {other.entrypoint} in {path.name}")
        if not spec.requires_core:
            if any(n.endswith(".mixins.json") for n in names):
                raise ValueError(f"Core module must remain mixin-free: {path.name}")
            if any(n.startswith(("plan/sencly/arrival/", "plan/sencly/outpost/")) for n in names):
                raise ValueError(f"Core module leaked satellite classes: {path.name}")
        else:
            deps = data.get("dependencies", {}).get(spec.mod_id, [])
            if not any(d.get("modId") == "sencly" and d.get("type") == "required"
                       and d.get("versionRange") == "[0.3.0,0.4.0)" for d in deps):
                raise ValueError(f"{spec.mod_id} must require sencly")


def compile_modules(p, folder, modules):
    # Probes are compiled separately against these exact binaries, never into the stage.
    for name in modules:
        compile_mod(p, folder / name)
        validate_module(folder / name)


def compile_mod(p, dest):
    spec = MODULE_BY_JAR[dest.name]
    classpath = libraries(p) + list((LIB / "net/neoforged/neoforge/21.1.211").glob("*.jar")) + list(
        (LIB / "net/minecraft/client/1.21.1-20240808.144430").glob("*-srg.jar"))
    root = ROOT if spec.rel_root == "." else ROOT / spec.rel_root
    if spec.requires_core:
        classpath.append(dest.parent / MOD)
    sources = sorted((root / "src/main/java").rglob("*.java"))
    classpath += [dest.parent / LOCK[k]["file"] for k in ("jade", "ftbteams", "ftblibrary", "ftbchunks", "architectury", "jei")]
    if spec.rel_root == ".":
        classpath.append(dest.parent / LOCK["ftbquests"]["file"])
    CACHE.mkdir(exist_ok=True, parents=True)
    with tempfile.TemporaryDirectory(dir=CACHE, ignore_cleanup_errors=True) as tmp:
        output = Path(tmp)
        shutil.copytree(root / "src/main/resources", output, dirs_exist_ok=True)
        # Absolute source paths plus the NeoForge classpath exceed Windows' process limit
        # in nested worktrees. Keep the source list in a javac argument file outside the jar.
        with tempfile.TemporaryDirectory(dir=CACHE) as args:
            files = Path(args) / "sources.txt"
            files.write_text("".join(f'"{p.relative_to(root).as_posix()}"\n' for p in sources), encoding="utf8")
            subprocess.run([JDK / "bin/javac.exe", "-J-Dfile.encoding=UTF-8", "-proc:none",
                            "-encoding", "UTF-8", "--release", "21", "-d", output, "@" + str(files)],
                           cwd=root, env={**os.environ, "CLASSPATH": os.pathsep.join(map(str, classpath))},
                           check=True)
        if spec.run_art:
            subprocess.run([JDK / "bin/java.exe", "-Dfile.encoding=UTF-8", ROOT / "tools/art/Art.java", output], check=True)
            (STAGE / "PCL").mkdir(exist_ok=True, parents=True)
            shutil.copyfile(output / "sencly.png", STAGE / "PCL/Logo.png")
        with ZipFile(dest, "w", compression=ZIP_DEFLATED) as z:
            for f in sorted(output.rglob("*")):
                if f.is_file():
                    if f.suffix in (".json", ".mcmeta"):
                        json.loads(f.read_text(encoding="utf8"))
                    # Repacking the same classes should not change the tested artifact.
                    info = ZipInfo(f.relative_to(output).as_posix())
                    info.create_system = 0
                    info.external_attr = 0x20
                    z.writestr(info, f.read_bytes(), compress_type=ZIP_DEFLATED)


def build():
    check_pack_stage(STAGE)
    p, jar = profile()
    for folder in ("mods", "PCL"):
        (STAGE / folder).mkdir(exist_ok=True, parents=True)
    modules = selected_modules()
    check_stage(STAGE / "mods", modules)
    (STAGE / (VERSION + ".json")).write_text(json.dumps(p, ensure_ascii=False, indent=2), encoding="utf8")
    shutil.copyfile(jar, STAGE / (VERSION + ".jar"))
    for name, source in dependency_files(jar.parent).items():
        shutil.copyfile(source, STAGE / "mods" / name)
    (STAGE / "PCL/Setup.ini").write_text(
        "VersionArgumentIndie:1\nVersionArgumentIndieV2:True\nLogo:PCL\\Logo.png\nLogoCustom:True\n"
        "CustomInfo:Sencly | T 科技树 · I 采运 · J 任务 | 1.21.1 NeoForge\n", encoding="utf8")
    install_pack_files(STAGE, "version:3955\nlang:zh_cn\nrenderDistance:10\nsimulationDistance:8\n")
    compile_modules(p, STAGE / "mods", modules)
    dist = ROOT / "dist"
    dist.mkdir(exist_ok=True)
    for name in modules:
        shutil.copyfile(STAGE / "mods" / name, dist / name)
    for f in sorted((STAGE / "mods").iterdir()):
        print(f.name, digest(f))
    print("Built", STAGE)


if __name__ == "__main__":
    build()
