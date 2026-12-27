"""Compile or run the isolated warehouse and relay test deck. Never open a player's saves."""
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
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "frontier"))
from replay import b, check, h, OUTPUT, pcl, TEST

WORLD = "Sencly-Skyport"
ARCHIVE = WORLD + "-1.21.1.zip"
REQUIRED = {"sencly_route", "sencly_power_links", "sencly_team_tech"}
EXTRA = {"sencly_freight", "sencly_stellaris", "sencly_dyson_swarm"}
REGION = re.compile(r"(?:region|poi|entities)/r\.(?:-1|0)\.(?:-1|0)\.mca")
VIEWS = re.findall(r'new View\("([a-z0-9-]+)"', (HERE / "SkyportTrial.java").read_text("utf8"))


def allowed(name):
    return (name == "level.dat" or name in {"data/" + k + ".dat" for k in REQUIRED | EXTRA}
            or bool(REGION.fullmatch(name)))


def read_copy(archive):
    data = {}
    with ZipFile(archive) as z:
        check(len(z.infolist()) <= 24 and sum(i.file_size for i in z.infolist()) < 192 * 2**20,
              "Unexpected world size")
        for entry in z.infolist():
            name = entry.filename.removeprefix(WORLD + "/")
            check(entry.filename == WORLD + "/" + name and name not in data and allowed(name)
                  and 0 < entry.file_size <= 48 * 2**20, "Unexpected world entry " + entry.filename)
            data[name] = z.read(entry)
    expected = {"level.dat", *(f"data/{k}.dat" for k in REQUIRED),
                *(f"region/r.{x}.{z}.mca" for x in (-1, 0) for z in (-1, 0))}
    check(expected <= data.keys(), "Missing " + str(expected - data.keys()))
    return data


def pack(root, game, converter, cp):
    original = game / "saves/SkyportForge"
    clean = root / "level.dat"
    with (root / "convert.log").open("xb") as log:
        subprocess.run([h.JAVA, "-Xmx128M", "-Dfile.encoding=UTF-8", "SkyportSave", original / "level.dat", clean],
                       cwd=root, check=True, stdout=log, stderr=subprocess.STDOUT, timeout=60,
                       env={**os.environ, "CLASSPATH": str(converter) + os.pathsep + cp})
    archive = root / ARCHIVE
    files = {"level.dat": clean}
    for folder in ("data", "region", "entities", "poi"):
        for path in sorted((original / folder).glob("*")):
            name = path.relative_to(original).as_posix()
            if allowed(name):
                check(path.is_file() and path.resolve() == path, "Redirected save entry")
                files[name] = path
    with ZipFile(archive, "x") as z:
        for key, path in files.items():
            z.writestr(ZipInfo(WORLD + "/" + key), path.read_bytes(), compress_type=ZIP_DEFLATED)
    copy = read_copy(archive)
    check(all(copy[n] == p.read_bytes() for n, p in files.items()), "World copy changed")
    return archive


def build_probe(root):
    sources = [p for p in HERE.glob("*.java") if p.name != "SkyportSave.java"]
    sources.extend([TEST / "ExpansionScene.java", h.HERE / "current/TeamSeed.java"])
    cp = h.classpath(b.STAGE)
    with (root / "compile.log").open("xb") as log:
        probe = h.javac(root / "probe", sources, cp, log)
        converter = h.javac(root / "metadata", [HERE / "SkyportSave.java"], cp, log)
    return probe, converter, cp


def run(root, probe, archive=None):
    visit = archive is not None
    phase = "skyport_guest" if visit else "expansion"
    game = h.folder(root, phase, probe, server=False)
    lock = pcl.pinned()["outputs"]
    for relative in (pcl.VIEW, pcl.RESOURCE):
        path = game / relative
        path.parent.mkdir(exist_ok=True)
        check(not path.exists(), "Unexpected overlay " + relative)
        shutil.copyfile(OUTPUT / path.name, path)
        check(b.digest(path) == lock[path.name], "Mismatched art " + relative)
    if visit:
        for name, blob in read_copy(archive).items():
            dest = game / "saves" / WORLD / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            with dest.open("xb") as f:
                f.write(blob)
    launch = h.launch

    def camera(work, args):
        check(work == game and (work / "saves").exists() == visit, "Unexpected test client")
        args[args.index("-Dsencly.actor=0")] = "-Dsencly.actor=-1"
        args.insert(1, "-Dsencly.skyport=true")
        args[args.index("--username")+1] = "CloudVisitor" if visit else "CloudWelder"
        if visit:
            args[args.index("--width")+1], args[args.index("--height")+1] = "1920", "1080"
        options = game / "options.txt"
        data = options.read_text("utf8").replace("renderDistance:5", "renderDistance:10" if visit else "renderDistance:6")
        packs = json.dumps(["vanilla", "mod_resources", pcl.KEY], separators=(",", ":"))
        options.write_text(data.replace("simulationDistance:5", "simulationDistance:8") +
                           f"\nbobView:false\nclouds:false\ngamma:0.6\nresourcePacks:{packs}\n", "utf8")
        config = game / "config/fml.toml"
        if not config.exists():
            config.write_text("earlyWindowControl = false\n", "utf8")
        return launch(work, args)

    h.launch = camera
    try:
        proof = h.verdict(game, h.client(game, 0, 0, False), 780, "CLIENT")
    finally:
        h.launch = launch
    check("Received " in proof and "Released all temporary chunks" in proof, "Unconfirmed production")
    log = (game / "console.log").read_text("utf8", errors="replace")
    errors = [s[-320:] for s in log.splitlines() if any(key in s for key in ("sencly:", "sencly_docks:", "sencly_outpost:"))
              and any(t in s for t in ("Missing texture", "Unable to load model", "Unable to bake", "missing model"))]
    check(not errors, str(errors[:4]))
    return game, proof.splitlines()


def trial(release, compile_only, source):
    check(len(VIEWS) == len(set(VIEWS)) > 0, "Camera list missing or repeated")
    base = Path(os.environ.get("SENCLY_QA_CACHE") or b.CACHE)
    check(base.is_absolute() and base.resolve() == base and base.name == ".build", "Select a local .build directory")
    base.mkdir(exist_ok=True, parents=True)
    root = Path(tempfile.mkdtemp(prefix="qa-skyport-", dir=base))
    print("Skyport", root, flush=True)
    b.STAGE = release.resolve(strict=True)
    for name in b.MODULE_BY_JAR:
        b.validate_module(b.STAGE / "mods" / name)
    modules = {name: b.digest(b.STAGE / "mods" / name) for name in b.MODULE_BY_JAR}
    for dep in b.LOCK.values():
        check(b.digest(b.STAGE / "mods" / dep["file"]) == dep["sha256"], "Changed " + dep["file"])
    for name in ("guide.snbt", "zh_cn.snbt"):
        folder = "chapters" if name == "guide.snbt" else "lang"
        path = Path("config/ftbquests/quests") / folder / name
        check(b.digest(b.STAGE / path) == b.digest(b.PACK / path), "Unmatched quest book")
    probe, converter, cp = build_probe(root)
    if compile_only:
        print("Compiled the deck, map exporter and guest checks")
        return
    if source:
        prior = source.resolve(strict=True)
        check(prior.parent == base and re.fullmatch("qa-skyport-[a-z0-9_]{8}", prior.name), "Select a Skyport build")
        recorded = json.loads((prior / "builder.json").read_text("utf8"))
        check(recorded["modules"] == modules and recorded["world"] == b.digest(prior / ARCHIVE), "Different build")
        archive = root / ARCHIVE
        shutil.copyfile(prior / ARCHIVE, archive)
        check(b.digest(archive) == recorded["world"], "World changed")
    else:
        builder, proof = run(root, probe)
        archive = pack(root, builder, converter, cp)
        recorded = dict(modules=modules, world=b.digest(archive), builder=proof)
    (root / "builder.json").write_text(json.dumps(recorded, indent=2), "utf8")
    game, proof = run(root, probe, archive)
    check(any("Claimed one industrial warehouse" in s for s in proof)
          and any("completed five waves" in s for s in proof), "Missing guest confirmation")
    photos = {}
    for key in VIEWS:
        file = game / "screenshots" / (key + ".png")
        with file.open("rb") as f:
            header = f.read(24)
        check(header[:8] == b"\x89PNG\r\n\x1a\n" and header[16:] == b"\0\0\7\x80\0\0\4\x38", key)
        photos[file.name] = b.digest(file)
    check(len(set(photos.values())) == len(VIEWS), "Duplicate captures")
    recorded.update(guest=proof, photos=photos)
    (root / "checks.json").write_text(json.dumps(recorded, indent=2, ensure_ascii=False) + "\n", "utf8")
    print("Verified", archive, flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--release", type=Path, default=b.STAGE)
    parser.add_argument("--visit", type=Path, help="Reopen an unmodified build in another disposable client")
    options = parser.parse_args()
    trial(options.release, options.compile_only, options.visit)
