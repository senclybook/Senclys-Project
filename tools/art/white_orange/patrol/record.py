"""One additional client session with the real shared five-wave and opening tests."""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
from tempfile import mkdtemp
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "frontier"))
import replay
from replay import h, b, check, sha, pcl, rebuild, OUTPUT, TEST
from film import verify, export


def prepare(root, release=None):
    lock = rebuild.layout()
    source = (release or b.STAGE).resolve()
    check(all((source / "mods" / name).is_file() for name in lock["modules"]),
          "Build the current modules with tools/build.py or supply --release")
    with ZipFile(source / "mods" / b.MOD) as core:
        check(b"WRECK_SALVAGE" in core.read("plan/sencly/Sencly.class"),
              "This probe requires a build with the industrial salvage crate")
    wanted = {entry["file"]:entry["sha256"] for entry in b.LOCK.values()}
    deps = source if all((source / "mods" / key).is_file() for key in wanted) else replay.module_sources(wanted)
    check(deps is not None, "Install the pinned dependencies first")
    stage = root / "release"
    (stage / "mods").mkdir(parents=True)
    current = {}
    for name in lock["modules"]:
        jar = stage / "mods" / name
        shutil.copyfile(source / "mods" / name, jar)
        b.validate_module(jar)
        current[name] = b.digest(jar)
    for entry in b.LOCK.values():
        jar = stage / "mods" / entry["file"]
        shutil.copyfile(deps / "mods" / jar.name,jar)
        check(b.digest(jar)==entry["sha256"],"Dependency changed: " + jar.name)
    with (root / "compile.log").open("wb") as log:
        original = b.STAGE
        try:
            b.STAGE = stage
            core = stage / "mods" / b.MOD
            exp = h.javac(root / "grid",[TEST / "ExportSites.java"],str(core),log)
            grid = subprocess.check_output([h.JAVA,"-Xmx96M","-cp",str(exp)+os.pathsep+str(core),
                                            "plan.sencly.multiblock.ExportSites"],cwd=root)
            grid = grid.replace(b"\r", b"")
            check(sha(grid)==replay.LAYOUT,"Changed machine geometry")
            classes = h.compile_probes(root,log=log)
            camera = h.javac(root / "camera",[HERE / "FieldCamera.java"],h.classpath(stage),log)
            (root / "signals").mkdir()
            game = h.folder(root,"opening",classes,server=False)
            h.inject(game / "mods",camera)
        finally:
            b.STAGE = original
    files={}
    for name in (pcl.VIEW,pcl.RESOURCE):
        target = game / name
        target.parent.mkdir(exist_ok=True)
        check(not target.exists(), "Preexisting artwork in trial")
        shutil.copyfile(OUTPUT / target.name, target)
        files[name]=b.digest(target)
        check(files[name]==lock["outputs"][target.name],"Rebuild pinned artwork with rebuild.py --check")
    with ZipFile(game / pcl.VIEW) as z:
        check(z.read("extended-sites.tsv").replace(b"\r",b"")==grid,"Incompatible viewer")
    inputs = {"modules":current,"viewer":files,"layout":sha(grid),"camera":b.digest(HERE / "FieldCamera.java"),
              "trial":b.digest(b.ROOT / "tools/qa/current/SentryTrial.java"),
              "arrival":b.digest(b.ROOT / "tools/qa/current/Smoke.java")}
    (root / "inputs.json").write_text(json.dumps(inputs,indent=2)+"\n","utf8")
    return game


def client(game):
    original = h.launch
    def launch(dst,args):
        check(dst==game and not (game / "saves").exists(),"Only fresh test worlds may be filmed")
        args.insert(1,"-Dsencly.film=true")
        args[args.index("--width")+1]="1280"
        args[args.index("--height")+1]="720"
        options=game / "options.txt"
        selection=json.dumps(["vanilla","mod_resources",pcl.KEY],separators=(",",":"))
        opts=options.read_text("utf8").replace("maxFps:45","maxFps:60")
        opts=opts.replace("renderDistance:5","renderDistance:8")
        options.write_text(opts+f"\nbobView:false\nclouds:false\ngamma:0.65\nresourcePacks:{selection}\n","utf8")
        early=game / "config/fml.toml"
        if not early.exists():
            early.write_text("earlyWindowControl = false\n","utf8")
        return original(dst,args)
    h.launch=launch
    try:
        h.verdict(game,h.client(game,0,0,True),800,"CLIENT")
    finally:
        h.launch=original


def trial(release, compile_only):
    cache=Path(os.environ.get("SENCLY_QA_CACHE") or b.CACHE)
    check(cache.is_absolute() and cache.resolve()==cache and cache.name==".build","Use a private .build directory")
    cache.mkdir(exist_ok=True,parents=True)
    check(shutil.disk_usage(cache).free>4*1024**3 or compile_only,"Select a test disk with at least 4 GiB free")
    root=Path(mkdtemp(prefix="qa-patrol-",dir=cache))
    print("Field trial",root,flush=True)
    game=prepare(root,release)
    print("Compiled observation probe and checked live geometry",flush=True)
    if compile_only:return
    client(game)
    doc=verify(root)
    print("Observed",doc["observed_shots"],"of",doc["shots"],"shots, alert",doc["roles"],doc["frames"],flush=True)
    export(root,doc)


if __name__=="__main__":
    args=argparse.ArgumentParser(description=__doc__)
    args.add_argument("--release",type=Path,help="Test another local stage's four modules, recording their exact digests")
    args.add_argument("--compile-only",action="store_true")
    opts=args.parse_args()
    trial(opts.release,opts.compile_only)

