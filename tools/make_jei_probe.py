"""Launch the client once to screenshot JEI multiblock preview screens for visual verification."""
from build import *

def run():
    p, jar = profile()
    CACHE.mkdir(exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix="jeiprobe-", dir=CACHE))
    print("JeiProbe run dir:", run, flush=True)
    (run / "mods").mkdir(); (run / "natives").mkdir()
    install_pack_files(run, "version:3955\nlang:zh_cn\npauseOnLostFocus:false\nonboardAccessibility:false\n"
                           "renderDistance:5\nsimulationDistance:5\nsoundCategory_master:0.0\nmaxFps:60\nguiScale:2\n")
    for name, source in dependency_files(jar.parent).items(): shutil.copyfile(source, run / "mods" / name)
    compile_modules(p, run / "mods", selected_modules(), test=True)
    libs = libraries(p); local_jar = run / "test-1.21.1.jar"; shutil.copyfile(jar, local_jar)
    variables = {"natives_directory": run / "natives", "launcher_name": "SenclyJeiProbe", "launcher_version": "0.1",
                 "classpath": os.pathsep.join(map(str, libs + [local_jar])), "version_name": local_jar.stem,
                 "library_directory": LIB, "classpath_separator": os.pathsep}
    vm = ["-Xms512M", "-Xmx3072M", "-Dsencly.jeiprobe=true", "-Dfile.encoding=UTF-8", "-Duser.language=en"]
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
        try: code = client.wait(timeout=240)
        except subprocess.TimeoutExpired:
            client.terminate(); print(log_path.read_text(encoding="utf8", errors="replace")[-4000:]); raise SystemExit(1)
    print("Exit", code)
    outdir = ROOT.parent / ".research" / "jei_probe"
    outdir.mkdir(parents=True, exist_ok=True)
    shots = list((run / "screenshots").glob("jei_*.png")) if (run / "screenshots").is_dir() else list(run.glob("jei_*.png"))
    for s in shots:
        shutil.copyfile(s, outdir / s.name); print("Preview ->", outdir / s.name)
    if not shots:
        print(log_path.read_text(encoding="utf8", errors="replace")[-4000:]); raise SystemExit(1)
    if code: raise SystemExit(code)

if __name__ == "__main__":
    run()
