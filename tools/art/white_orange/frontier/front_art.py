"""Bake the front-line resource pack. The native turret and beacon renderers stay in charge."""
from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
sys.path.insert(0, str(HERE / "gear" if (HERE / "gear/equipment.py").is_file() else HERE.parent / "gear"))
import equipment as gear

CACHE = ROOT / ".build/white-orange-frontier"
PACK = "Sencly-Frontier-1.21.1.zip"
ALL = "Sencly-Industry-1.21.1.zip"
PATCH = "Sencly-Main-Art-1.21.1.zip"
PREFIX = "assets/sencly_outpost/"
BLOCKS = ("relay", "arc_sentry", "laser_turret", "mortar_silo", "shield_generator")
ROLES = ("relay", "relay_home", "relay_front", "relay_alarm")
MODELS = (*ROLES, *BLOCKS[1:], "sentry_head")
STOCK = "sencly_outpost:block/"
FRONT = STOCK + "front/"
check, encode = gear.check, gear.canonical


def sha(blob):
    return sha256(blob).hexdigest()


def zip_data(files):
    with BytesIO() as dest:
        with ZipFile(dest, "w") as z:
            for name, payload in sorted(files.items()):
                check(all(a not in ("", ".", "..") for a in name.split("/")) and not any(s in name for s in ":\\"),
                      "Unsafe path " + name)
                z.writestr(ZipInfo(name), payload, compress_type=ZIP_DEFLATED)
        data = dest.getvalue()
    with ZipFile(BytesIO(data)) as z:
        check(sorted(files) == z.namelist() and all(z.read(n) == v for n, v in files.items()),
              "ZIP round-trip mismatch")
    return data


def save(directory, payload):
    check(directory.absolute() == directory.resolve(), directory)
    directory.mkdir(exist_ok=True, parents=True)
    with TemporaryDirectory(dir=directory) as tmp:
        stash = {}
        for name, data in payload.items():
            check(Path(name).name == name and name not in (".", "..") and ":" not in name, name)
            dest = directory / name
            check(dest.resolve() == dest and not dest.is_symlink()
                  and (not dest.exists() or dest.is_file() and dest.stat().st_nlink == 1), dest)
            draft = Path(tmp) / name
            draft.write_bytes(data)
            check(draft.read_bytes() == data, name)
            stash[dest] = draft
        for dest, draft in stash.items():
            draft.replace(dest)


def make(name):
    import beacons
    import turrets
    mesh = gear.Mesh(name)
    if name in ROLES:
        beacons.relay(mesh, ROLES.index(name))
    elif name in ("arc_sentry", "sentry_head"):
        getattr(beacons, name)(mesh)
    else:
        getattr(turrets, name)(mesh)
    # Mesh.bake checks that all solids are joined and rejects bad UVs and overdraw.
    model, used, counts = mesh.bake()
    for a, b, *_ in mesh.blocks:
        check(all(0 <= low < high <= 16 for low, high in zip(a, b)), ("Bounds", name, a, b))
        if name == "arc_sentry":
            check(b[1] <= 9, "Keep the rotating battery clear")
        if name == "sentry_head":
            check(a[1] >= 9, "Turret bites into its mount at rest")
    model.pop("display")
    model.update(parent="minecraft:block/block", ambientocclusion=True)
    model["textures"] = {t: FRONT + t for t in sorted(used)}
    model["textures"]["particle"] = FRONT + ("alloy" if "alloy" in used else sorted(used)[0])
    return name, model, used, dict(boxes=counts[0], elements=counts[1], faces=counts[2])


def render():
    meta = {"pack": {"pack_format": 34, "description": "天书工程 · 边境工事  |  航路基站与四座防御设施"}}
    files, required = {"pack.mcmeta": encode(meta)}, set()
    models, stats = {}, {}
    with ThreadPoolExecutor(max_workers=8, thread_name_prefix="front-art") as pool:
        for label, model, materials, count in pool.map(make, MODELS):
            files[PREFIX + "models/block/" + label + ".json"] = encode(model)
            models[label] = model
            stats[label] = count
            required.update(materials)
    # Each role must have a different silhouette even with identical-colour textures.
    shapes = {encode([(e["from"], e["to"]) for e in models[key]["elements"]]) for key in ROLES}
    check(len(shapes) == 4, "All relay states must be legible without colour")
    variants = {"role=" + str(role): {"model": STOCK + name} for role, name in enumerate(ROLES)}
    files[PREFIX + "blockstates/relay.json"] = encode(dict(variants=variants))
    for name in BLOCKS:
        held = {"parent": STOCK + name}
        if name == "arc_sentry":
            # Only the inventory model contains both parts. The in-world head is
            # rendered independently, using the game's real pitch, yaw and recoil.
            a, b = models[name], models["sentry_head"]
            held = {**a, "textures": {**b["textures"], **a["textures"]},
                    "elements": a["elements"] + b["elements"]}
        files[PREFIX + "models/item/" + name + ".json"] = encode(held)
    for name, png in gear.textures(sorted(required)).items():
        files[PREFIX + "textures/block/front/" + Path(name).name] = png
    return files, stats


def combine(parts):
    data = {"pack.mcmeta": encode({"pack": {"pack_format": 34,
           "description": "天书工程 · 白橙工业  |  车间、器材与边境工事"}})}
    for blob in parts:
        with ZipFile(BytesIO(blob)) as src:
            check(src.namelist().count("pack.mcmeta") == 1 and src.testzip() is None, "Bad resource input")
            for name in src.namelist():
                if name == "pack.mcmeta":
                    continue
                check(name.startswith(("assets/sencly/", "assets/sencly_outpost/"))
                      and name.endswith((".json", ".png", ".png.mcmeta"))
                      and name not in data, "Unexpected or overlapping asset " + name)
                data[name] = src.read(name)
    return zip_data(data)


def build():
    files, stats = render()
    payload = zip_data(files)
    report = dict(pack=PACK, sha256=sha(payload), models=stats, entries={n: sha(data) for n, data in files.items()})
    save(CACHE, {PACK: payload, "report.json": encode(report) + b"\n"})
    for name, row in stats.items():
        print(name, row)
    print(f"{len(files)} resources, {len(stats)} meshes, {sum(r['faces'] for r in stats.values())} faces", sha(payload))
    return report


if __name__ == "__main__":
    build()

