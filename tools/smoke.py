"""Launch the local NeoForge client for integration testing in a fresh, disposable directory."""
from build import *

import sys

def run():
    defense = "--defense" in sys.argv
    fast = "--fast" in sys.argv or defense
    p, jar = profile()
    CACHE.mkdir(exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix="smoke-", dir=CACHE))
    print("Test game:",run,flush=True)
    (run/"mods").mkdir()
    (run/"natives").mkdir()
    install_pack_files(run,"version:3955\nlang:zh_cn\npauseOnLostFocus:false\nonboardAccessibility:false\n"
                           "renderDistance:5\nsimulationDistance:6\nsoundCategory_master:0.0\nmaxFps:40\nguiScale:2\n")
    for name, source in dependency_files(jar.parent).items():
        shutil.copyfile(source,run/"mods"/name)
    compile_modules(p, run/"mods", selected_modules(), test=True)
    libs=libraries(p)
    local_jar = run/"test-1.21.1.jar"
    shutil.copyfile(jar,local_jar)
    variables={"natives_directory":run/"natives","launcher_name":"SenclyTest","launcher_version":"0.1",
        "classpath":os.pathsep.join(map(str,libs+[local_jar])),"version_name":local_jar.stem,
        "library_directory":LIB,"classpath_separator":os.pathsep}
    vm=["-Xms512M","-Xmx3072M","-Dsencly.test=true","-Dfile.encoding=UTF-8","-Duser.language=en"]
    if defense:
        vm.append("-Dsencly.defenseTrial=true")
    if fast:
        vm.append("-Dsencly.fastFrameworkSmoke=true")
    if os.getenv("SENCLY_CAPTURE")=="1":
        vm.append("-Dsencly.capture=true")
    for part in p["arguments"]["jvm"]:
        if not isinstance(part,str):
            continue
        for k,v in variables.items():
            part=part.replace("$"+"{"+k+"}",str(v))
        vm.append(part)
    args=[p["mainClass"],"--version",local_jar.stem,"--gameDir",str(run),"--assetsDir",str(GAME/"assets"),
        "--assetIndex",p["assets"],"--username","SenclyTest","--accessToken","0","--width","1060","--height","630"]
    args+=p["arguments"]["game"][-10:]
    with (run/"console.log").open("wb") as log:
        client=subprocess.Popen([JDK/"bin/java.exe",*vm,*args],cwd=run,stdout=log,stderr=log)
        try:
            code=client.wait(timeout=350)
        except subprocess.TimeoutExpired:
            client.terminate()
            raise
    print("Exit",code)
    if not (run/"PASS").is_file():
        print((run/"console.log").read_text(encoding="utf8",errors="replace")[-3000:])
        raise SystemExit(1)
    print((run/"PASS").read_text(encoding="utf8"))
    if code: raise SystemExit(code)

if __name__=="__main__":
    run()
