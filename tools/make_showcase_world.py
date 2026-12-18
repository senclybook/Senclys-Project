"""Build a fresh showcase in .build. Pass --install to add a new PCL save without overwriting any existing world."""
from build import *
import sys

WORLD_NAME = "Sencly全内容测试场"

def pcl_version_dir():
    folder = GAME / "versions" / VERSION
    if not (folder / (VERSION + ".jar")).is_file():
        raise RuntimeError(f"找不到当前 PCL 版本 {folder}")
    return folder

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
    # Keep all existing worlds. Only explicitly requested installations leave the build folder.
    if code or "multiblocks_formed=12/12" not in report:
        raise SystemExit(code or 1)
    if "--install" in sys.argv:
        dest_root = pcl_version_dir() / "saves"
        dest_root.mkdir(exist_ok=True)
        dest = dest_root / WORLD_NAME
        serial = 1
        while dest.exists():
            serial += 1
            dest = dest_root / f"{WORLD_NAME}-{serial}"
        shutil.copytree(save, dest)
        print("Installed showcase save ->", dest)
    else:
        print("Verified test world ->", save)

if __name__ == "__main__":
    run()
