"""Launch the local client once with ShipProbe: board a deployed starship, press real W/Space, screenshot & verify."""
from build import *
import sys

def run():
    p, jar = profile()
    CACHE.mkdir(exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix="shipprobe-", dir=CACHE))
    print("ShipProbe run dir:", run, flush=True)
    (run / "mods").mkdir(); (run / "natives").mkdir()
    install_pack_files(run, "version:3955\nlang:zh_cn\npauseOnLostFocus:false\nonboardAccessibility:false\n"
                           "renderDistance:6\nsimulationDistance:6\nsoundCategory_master:0.0\nmaxFps:60\nguiScale:2\n")
    for name, source in dependency_files(jar.parent).items():
        shutil.copyfile(source, run / "mods" / name)
    compile_modules(p, run / "mods", selected_modules(), test=True)
    libs = libraries(p)
    local_jar = run / "test-1.21.1.jar"
    shutil.copyfile(jar, local_jar)
    variables = {"natives_directory": run / "natives", "launcher_name": "SenclyShipProbe", "launcher_version": "0.1",
                 "classpath": os.pathsep.join(map(str, libs + [local_jar])), "version_name": local_jar.stem,
                 "library_directory": LIB, "classpath_separator": os.pathsep}
    vm = ["-Xms512M", "-Xmx3072M", "-Dsencly.shipprobe=true", "-Dfile.encoding=UTF-8", "-Duser.language=en"]
    for part in p["arguments"]["jvm"]:
        if not isinstance(part, str): continue
        for k, v in variables.items(): part = part.replace("$" + "{" + k + "}", str(v))
        vm.append(part)
    args = [p["mainClass"], "--version", local_jar.stem, "--gameDir", str(run), "--assetsDir", str(GAME / "assets"),
            "--assetIndex", p["assets"], "--username", "SenclyDev", "--accessToken", "0",
            "--width", "1280", "--height", "720"] + p["arguments"]["game"][-10:]
    log_path = run / "console.log"
    with log_path.open("wb") as log:
        client = subprocess.Popen([JDK / "bin/java.exe", *vm, *args], cwd=run, stdout=log, stderr=log)
        try: code = client.wait(timeout=300)
        except subprocess.TimeoutExpired:
            client.terminate(); print(log_path.read_text(encoding="utf8", errors="replace")[-4000:]); raise SystemExit(1)
    print("Exit", code)
    done_file = run / "SHIPPROBE_DONE"
    if not done_file.is_file():
        print(log_path.read_text(encoding="utf8", errors="replace")[-5000:]); raise SystemExit(1)
    print(done_file.read_text(encoding="utf8"))
    for shotname in ("shipprobe_view.png", "shipprobe_cockpit.png"):
        shot = run / "screenshots" / shotname
        if not shot.is_file(): shot = run / shotname
        if shot.is_file():
            out = ROOT.parent / ".research" / shotname
            shutil.copyfile(shot, out); print("Preview ->", out)
    if code: raise SystemExit(code)

if __name__ == "__main__":
    run()
