"""One disposable NeoForge client for all 34 camera positions. No PCL saves are read."""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
from zipfile import ZipFile

import rebuild
import pcl_art as pcl
from front_art import HERE, ROOT, check, sha, ALL, PACK
from rebuild import OUTPUT, PARTS, gear

sys.path.insert(0,str(ROOT / "tools/qa"))
import harness as h
b = h.b
TEST = HERE / "review"
VIEW = Path(pcl.VIEW).name
LAYOUT = "72c9d47940e78d992b76457d6d1a307565a8984acfb1d78a5bb0a57b0e25766c"


def views():
    text = (TEST / "ExpansionReview.java").read_text("utf8")
    keys = re.findall(r'new Camera\("([a-z0-9-]+)"',text)
    keys += re.findall(r'new Shot\("([a-z0-9-]+)"',(TEST / "EquipmentReview.java").read_text("utf8"))
    check(len(keys)==len(set(keys))==34, "Duplicate or missing review camera")
    return [name+".png" for name in keys]


def testdir():
    base = Path(os.getenv("SENCLY_QA_CACHE") or b.CACHE)
    check(base.is_absolute() and base==base.resolve() and base.name==".build", "Select a local .build directory")
    base.mkdir(parents=True,exist_ok=True)
    return Path(tempfile.mkdtemp(dir=base,prefix="qa-annex-"))


def module_sources(modules):
    return next((place for place in (ROOT,pcl.TARGET,b.STAGE) if all(
        (place / "mods" / name).is_file() and b.digest(place / "mods" / name)==value
        for name,value in modules.items())),None)


def prepare(folder, custom=False):
    lock = rebuild.layout()
    hashes = {name: b.digest(OUTPUT / name) for name in lock["outputs"]}
    check(custom or hashes==lock["outputs"],"Rebuild and verify the tested artwork first")
    with ZipFile(OUTPUT / pcl.PATCH) as z:
        check(sorted(z.namelist())==sorted((pcl.VIEW,pcl.RESOURCE)) and
              sha(z.read(pcl.VIEW))==hashes[VIEW] and sha(z.read(pcl.RESOURCE))==hashes[ALL],
              "Mixed build outputs")
    modules = lock["modules"]
    release = folder / "release"
    (release / "mods").mkdir(parents=True)
    base = module_sources(modules)
    check(base is not None, "Pinned main JARs unavailable")
    deps = module_sources({entry["file"]:entry["sha256"] for entry in b.LOCK.values()})
    check(deps is not None, "Missing NeoForge dependencies")
    for name,digest in modules.items():
        target = release / "mods" / name
        shutil.copyfile(base / "mods" / name,target)
        b.validate_module(target)
        check(b.digest(target)==digest,"Changed release "+name)
    core = release / "mods" / b.MOD
    with (folder / "compile.log").open("wb") as log:
        classes = h.javac(folder / "grid",[TEST / "ExportSites.java"], str(core),log)
        rows = subprocess.check_output([h.JAVA,"-Xmx96M","-cp", str(classes)+os.pathsep+str(core),
                                        "plan.sencly.multiblock.ExportSites"],cwd=folder).replace(b"\r",b"")
        check(sha(rows) == LAYOUT,"Changed expansion topology")
        with ZipFile(OUTPUT / VIEW) as viewer:
            check(viewer.read("extended-sites.tsv").replace(b"\r",b"")==rows,"Viewer grid differs")
            lines = viewer.read("docks.txt").decode().splitlines()[2:]
        sources = [TEST / f for f in ("ExpansionReview.java","ExpansionScene.java","EquipmentReview.java",
                                      "FrontierScene.java")]
        sources.append(ROOT / "tools/qa/current/TeamSeed.java")
        previous = b.STAGE
        try:
            b.STAGE = deps
            probe = h.javac(folder / "probe",sources,h.classpath(release),log)
            # Only create the new temporary game folder. The stage's dependency
            # copies and gameplay jars are neither instrumented nor launched.
            for entry in b.LOCK.values():
                name = entry["file"]
                shutil.copyfile(deps / "mods" / name,release / "mods" / name)
                check(b.digest(release / "mods" / name)==entry["sha256"], "Changed library "+name)
            b.STAGE = release
            client = h.folder(folder,"expansion",probe,server=False)
        finally:
            b.STAGE = previous
    for src,dest in ((VIEW,pcl.VIEW),(ALL,pcl.RESOURCE)):
        target = client / dest
        target.parent.mkdir(exist_ok=True)
        check(not target.exists(),dest)
        shutil.copyfile(OUTPUT / src,target)
        check(b.digest(target)==hashes[src],dest)
    (client / "display.tsv").write_text("".join(" ".join(s[:5])+"\t"+s[5]+"\n" for s in map(str.split,lines)),
                                        "utf8")
    result = dict(viewer=hashes[VIEW],equipment=hashes[gear.PACK],front=hashes[PACK],resources=hashes[ALL],
                  field=b.digest(PARTS / "fieldwork.zip"),patch=hashes[pcl.PATCH])
    return client,modules,result


def run_client(client):
    launch = h.launch
    def camera(work,args):
        check(work==client and not (work / "saves").exists(),"Unexpected game directory")
        args[args.index("-Dsencly.actor=0")] = "-Dsencly.actor=-1"
        args[args.index("--width")+1],args[args.index("--height")+1] = "1920","1080"
        args[args.index("--username")+1] = "AnnexVisitor"
        args.insert(1,"-Dsencly.front.art=true")
        options = work / "options.txt"
        text=options.read_text("utf8").replace("renderDistance:5","renderDistance:10")
        text=text.replace("simulationDistance:5","simulationDistance:8")
        packs=json.dumps(["vanilla","mod_resources",pcl.KEY],separators=(",",":"))
        options.write_text(text+f"\nbobView:false\nclouds:false\ngamma:0.6\nresourcePacks:{packs}\n","utf8")
        early = work / "config/fml.toml"
        if not early.exists():
            early.write_text("earlyWindowControl = false\n","utf8")
        return launch(work,args)
    h.launch = camera
    try:
        return h.verdict(client,h.client(client,0,0,False),860,"CLIENT")
    finally:
        h.launch = launch


def trial(compile_only=False, custom=False):
    root = testdir()
    print("Art client",root,flush=True)
    expected = views()
    client,modules,art = prepare(root,custom)
    print("Checked official core, expanded structure anchors and camera inputs",flush=True)
    if compile_only:
        return
    proof = run_client(client)
    logs = (client / "console.log").read_text("utf8",errors="replace")
    rows = re.findall(r"\[Expansion\] verified \d+ machines at \d+ ticks, extracted \d+ FE, tower received \d+ FE, produced \d+ nanotubes",logs)
    check(len(rows)>=2 and "Four distinct relay meshes." in proof and "200000 FE and redstone stop" in proof,
          "Unconfirmed state transition")
    warnings = [s[-500:] for s in logs.splitlines() if any(x in s for x in ("sencly:", "sencly_outpost:",
                "sencly_docks:")) and any(k in s for k in ("Missing texture", "Unable to load model", "Unable to bake",
                "Exception loading blockstate", "missing model"))]
    check(not warnings,warnings[:3])
    pics = client / "screenshots"
    check({p.name for p in pics.glob("*.png")}==set(expected),"Incomplete album")
    screenshots = {}
    for name in expected:
        image = (pics / name).read_bytes()
        check(image[:8] == b"\x89PNG\r\n\x1a\n" and image[16:24] == b"\0\0\7\x80\0\0\4\x38",name)
        screenshots[name] = sha(image)
    data = dict(main=pcl.REV,modules=modules,art=art,layout=LAYOUT,checks=proof.splitlines(),energy=rows,
                screenshots=screenshots)
    result = root / ("custom.json" if custom else "main.json")
    result.write_text(json.dumps(data,ensure_ascii=False,indent=2)+"\n","utf8")
    print("Validated",result,flush=True)


if __name__ == "__main__":
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("--compile-only",action="store_true")
    args.add_argument("--custom",action="store_true",help="Check a changed build without certifying it as the release")
    opt=args.parse_args()
    trial(opt.compile_only,opt.custom)

