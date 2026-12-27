"""Rebuild the main-line art from editable models, four Java sources and two data archives."""
from __future__ import annotations

import argparse
from io import BytesIO
import json
from pathlib import Path
import re
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

import front_art as art
from front_art import HERE, ROOT, check, sha, gear
import pcl_art as pcl

PARTS = HERE / "parts"
OUTPUT = ROOT / ".build/frontier-release"


def layout():
    lock = json.loads((PARTS / "revision.json").read_bytes())
    check(lock["revision"] == pcl.REV and set(lock["modules"]) == set(pcl.MODS), "Wrong reference")
    return lock


def resources(staging):
    # These operations use the same public 16x16 source tiles as the building models.
    old = gear.CACHE
    gear.CACHE = staging / "tools"
    try:
        report = gear.build()
        instruments = (gear.CACHE / gear.PACK).read_bytes()
        check(sha(instruments) == report["sha256"], "Equipment file changed during export")
    finally:
        gear.CACHE = old
    defense, counts = art.render()
    outpost = art.zip_data(defense)
    field = (PARTS / "fieldwork.zip").read_bytes()
    all_items = art.combine((field, instruments, outpost))
    print(f"Frontier: {len(counts)} meshes, {sum(x['faces'] for x in counts.values())} faces")
    return {gear.PACK: instruments, art.PACK: outpost, art.ALL: all_items}


def compile_viewer(work, lock):
    # The main checkout supplies the existing Minecraft and NeoForge build helpers.
    # Only read the pinned mod files. Compiled classes never enter the game directory.
    sys.path.insert(0, str(ROOT / "tools/qa"))
    import harness as h
    candidates = (ROOT, pcl.TARGET, h.b.STAGE)
    release = next((p for p in candidates if all((p / "mods" / n).is_file()
                   and h.b.digest(p / "mods" / n) == digest for n, digest in lock["modules"].items())), None)
    check(release is not None, "Missing matching main modules. Use the 55ed56b checkout or local PCL version.")
    deps = next((p for p in candidates if all((p / "mods" / n).is_file()
                and h.b.digest(p / "mods" / n) == entry["sha256"]
                for entry in h.b.LOCK.values() for n in (entry["file"],))), None)
    check(deps is not None, "Install the dependencies in mods.lock.json before rebuilding")
    files = [HERE / "viewer" / name for name in ("FreightFinish.java", "SentrySupport.java",
                                                 "SiteReadout.java", "WorkLights.java")]
    previous = h.b.STAGE
    try:
        h.b.STAGE = deps
        classes = h.javac(work / "classes",files,h.classpath(release))
    finally:
        h.b.STAGE = previous
    files = {f.relative_to(classes).as_posix():f.read_bytes() for f in classes.rglob("*.class")}
    check(all(re.fullmatch(r"plan/senclydocks/[A-Za-z0-9_$]+\.class", name) for name in files), "Unknown package")
    return files


def assemble(classes, lock):
    # Preserve the slot order of the deployed model catalog for reproducible ZIPs.
    with ZipFile(PARTS / "hulls.zip") as data:
        slots = data.namelist()
        check(len(slots) == len(set(slots)) and all(
              (s.startswith("assets/sencly_docks/") and s.endswith((".json", ".png", ".png.mcmeta"))
               or s in ("META-INF/neoforge.mods.toml", "extended-sites.tsv", "docks.txt"))
              and not any(v in s for v in ("..",":","\\")) for s in slots),"Unknown hull entry")
        ordered = [(int(k),v) for k,v in lock["class_order"].items() if v in classes]
        for index, name in sorted(ordered):
            slots.insert(index,name)
        # New helper classes from deliberate edits may not have a baseline index.
        slots.extend(sorted(set(classes) - set(slots)))
        check(len(slots) == len(set(slots)), "Duplicate viewer class")
        with BytesIO() as result:
            with ZipFile(result,"w") as z:
                for name in slots:
                    entry = ZipInfo(name)
                    entry.create_system = 0
                    entry.external_attr = 0x20
                    z.writestr(entry,classes[name] if name in classes else data.read(name),compress_type=ZIP_DEFLATED)
            return result.getvalue()


def run(assets_only=False, verify=False):
    lock = layout()
    check(OUTPUT.resolve()==OUTPUT, "Redirected output")
    OUTPUT.mkdir(exist_ok=True,parents=True)
    with TemporaryDirectory(dir=OUTPUT) as tmp:
        files = resources(Path(tmp))
        if not assets_only:
            viewer = assemble(compile_viewer(Path(tmp),lock),lock)
            files[pcl.VIEW.split("/")[-1]] = viewer
            files[art.PATCH] = art.zip_data({pcl.VIEW: viewer, pcl.RESOURCE: files[art.ALL]})
        matches = True
        for name,blob in files.items():
            match = sha(blob)==lock["outputs"][name]
            matches &= match
            print(name,sha(blob),"matches tested release" if match else "custom build")
        check(matches or not verify, "Build differs from the photographed release")
        # Never replace the published, photographed package with an untested customization.
        art.save(OUTPUT,files)
        print(OUTPUT)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--resources-only",action="store_true",help="Build only the resource packs without Java")
    parser.add_argument("--check",action="store_true",help="Require the original checksums")
    options=parser.parse_args()
    run(options.resources_only, options.check)

