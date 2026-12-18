"""Launch the local NeoForge client once, build the Sencly all-content showcase world, and install the save into PCL.

Usage: python -B tools/make_showcase_world.py
Outputs: <PCL version>/saves/Sencly全内容测试场 and .research/showcase_preview.png (if screenshot captured).
"""
from build import *
import sys

WORLD_NAME = "Sencly全内容测试场"

def pcl_version_dir():
    for folder in (GAME / "versions").iterdir():
        if folder.is_dir() and folder.name.startswith("天书工程") and (folder / (folder.name + ".jar")).is_file():
            return folder
    raise RuntimeError("找不到天书工程 PCL 版本目录")

def run():
    p, jar = profile()
    CACHE.mkdir(exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix="showcase-", dir=CACHE))
    print("Showcase run dir:", run, flush=True)
    (run / "mods").mkdir()
    (run / "natives").mkdir()
    install_pack_files(run, "version:3955\nlang:zh_cn\npauseOnLostFocus:false\nonboardAccessibility:false\n"
                           "renderDistance:8\nsimulationDistance:8\nsoundCategory_master:0.0\nmaxFps:60\nguiScale:2\n")
    for name, source in dependency_files(jar.parent).items():
        shutil.copyfile(source, run / "mods" / name)
    compile_modules(p, run / "mods", selected_modules(), test=True)
    libs = libraries(p)
    local_jar = run / "test-1.21.1.jar"
    shutil.copyfile(jar, local_jar)
    variables = {"natives_directory": run / "natives", "launcher_name": "SenclyShowcase", "launcher_version": "0.1",
                 "classpath": os.pathsep.join(map(str, libs + [local_jar])), "version_name": local_jar.stem,
                 "library_directory": LIB, "classpath_separator": os.pathsep}
    vm = ["-Xms512M", "-Xmx3072M", "-Dsencly.showcase=true", "-Dfile.encoding=UTF-8", "-Duser.language=en"]
    for part in p["arguments"]["jvm"]:
        if not isinstance(part, str):
            continue
        for k, v in variables.items():
            part = part.replace("$" + "{" + k + "}", str(v))
        vm.append(part)
    args = [p["mainClass"], "--version", local_jar.stem, "--gameDir", str(run), "--assetsDir", str(GAME / "assets"),
            "--assetIndex", p["assets"], "--username", "SenclyDev", "--accessToken", "0",
            "--width", "1280", "--height", "720"]
    args += p["arguments"]["game"][-10:]
    log_path = run / "console.log"
    with log_path.open("wb") as log:
        client = subprocess.Popen([JDK / "bin/java.exe", *vm, *args], cwd=run, stdout=log, stderr=log)
        try:
            code = client.wait(timeout=480)
        except subprocess.TimeoutExpired:
            client.terminate()
            print("TIMEOUT after 480s; log tail:")
            print(log_path.read_text(encoding="utf8", errors="replace")[-4000:])
            raise SystemExit(1)
    done_file = run / "SHOWCASE_DONE"
    print("Exit", code)
    if not done_file.is_file():
        print((log_path).read_text(encoding="utf8", errors="replace")[-5000:])
        raise SystemExit(1)
    report = done_file.read_text(encoding="utf8")
    print(report)
    save = run / "saves" / WORLD_NAME
    if "FAIL=" in report or not (save / "level.dat").is_file():
        print("Showcase failed or missing save:", save)
        raise SystemExit(1)
    # Install into PCL instance saves without touching other worlds.
    dest_root = pcl_version_dir() / "saves"
    dest_root.mkdir(exist_ok=True)
    dest = dest_root / WORLD_NAME
    if dest.exists():
        shutil.rmtree(dest)
    shutil.copytree(save, dest)
    print("Installed showcase save ->", dest)
    shot = run / "showcase.png"
    if shot.is_file():
        out = ROOT.parent / ".research" / "showcase_preview.png"
        out.parent.mkdir(exist_ok=True)
        shutil.copyfile(shot, out)
        print("Preview ->", out)
    if code:
        raise SystemExit(code)

if __name__ == "__main__":
    run()
