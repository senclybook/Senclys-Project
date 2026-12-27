"""Bake the field kit into the core assets. Inventory models and optional art releases stay independent."""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/sencly"
sys.path.insert(0, str(ROOT / "tools/art/white_orange/frontier/gear"))
import equipment as gear


def terminal(p):
    """Rugged dispatch radio, recessed screen, two thumb keys and a stepped aerial."""
    b = p.box
    b(3, 3, 6.5, 13, 13, 9, "graphite", front="louvre", full=True)
    b(3.5, 3.5, 9, 12.5, 12.5, 9.5, "alloy")
    for x in (2.5, 12.5):
        b(x, 4, 6, x + 1, 12, 9.5, "tread")
        for y in (3, 11.5):
            b(x, y, 6, x + 1, y + 1.5, 10, "ceramic")
    b(4, 6, 9.5, 12, 12, 10, "charcoal")
    b(4.5, 6.5, 10, 11.5, 11.5, 10.5, "ocean", back="readout", full=True, glow=5)
    for x in (4, 7):
        b(x, 4, 9.5, x + 2, 5, 10, "titan")
        b(x, 5, 9.5, x + 2, 5.5, 10, "porcelain")
    b(10, 4, 9.5, 12, 5.5, 10, "enamel")
    b(4, 13, 7, 6.5, 13.5, 8.5, "copper")
    b(4.5, 13.5, 7, 6, 14, 8.5, "tread")
    b(10, 13, 6.5, 12, 14, 8.5, "alloy")
    b(10.5, 14, 7, 11.5, 17, 8, "charcoal")
    b(10.5, 17, 7, 11.5, 17.5, 8, "enamel")
    b(6, 2.5, 6.5, 10, 3, 8.5, "titan")
    return ([-4, 0, -6], [-.55, 2.7, -4], .70), ([54, 0, 0], [0, 2, .5], .74)


def blueprint(p):
    """A bound engineering ledger with a luminous line diagram on the drafting plate."""
    b = p.box
    b(3, 2.5, 7, 13.5, 14, 7.5, "graphite")
    b(4, 3, 7.5, 13, 13.5, 8.5, "porcelain")
    b(3, 2.5, 8.5, 13.5, 14, 9, "titan")
    b(2.5, 2.5, 6.5, 4, 14, 9.5, "alloy")
    for y in (3, 8, 12.5):
        b(2, y, 6.5, 4.5, y + 1, 10, "bronze")
    b(4.5, 4, 9, 12.5, 13, 9.5, "ocean", back="grid", full=True)
    b(5, 11.5, 9.5, 10, 12, 10, "porcelain")
    # Orthogonal routes between four raised stations.
    for x, y, X, Y in ((6, 6, 8.5, 6.5), (8, 6.5, 8.5, 10), (8.5, 9.5, 11, 10), (8.5, 7, 11, 7.5)):
        b(x, y, 9.5, X, Y, 10, "arc", glow=6)
    for x, y in ((5.5, 5.5), (7.5, 6.5), (10.5, 6.5), (10.5, 9)):
        b(x, y, 9.5, x + 1, y + 1, 10, "crystal", glow=7)
    b(12.5, 5, 7.5, 14, 6.5, 8.5, "enamel")
    b(10.5, 2.5, 9, 12.5, 3.5, 9.5, "copper")
    return ([-11, -1, -6], [-.7, 2.75, -4.4], .72), ([55, 0, -3], [0, 2, .5], .7)


def battery(p, industrial):
    """A portable cell with a charge strip, or a rack cartridge with an open top handle."""
    b = p.box
    lo, hi = (3, 13) if industrial else (4, 12)
    b(lo, 3.5, 5, hi, 12, 10.5, "graphite", front="louvre", full=True)
    for y in (3, 11.5):
        b(lo - .5, y, 4.5, hi + .5, y + 1, 11, "titan" if industrial else "ceramic")
    for x in (lo, hi - 1):
        b(x, 4, 4.5, x + 1, 11.5, 11, "alloy" if industrial else "porcelain")
        for y in (4.5, 10):
            b(x, y, 11, x + 1, y + .5, 11.5, "copper")
    b(lo + 1, 4, 10.5, hi - 1, 11.5, 11, "charcoal")
    if industrial:
        for y in (5, 6.5, 8, 9.5):
            b(5, y, 11, 11, y + 1, 11.5, "brine", back="arc", full=True, glow=5)
            for x in (2.5, 13):
                b(x, y, 5, x + .5, y + 1, 10.5, "fin")
        for x in (4.5, 10.5):
            b(x, 12.5, 7, x + 1, 14, 9, "copper")
        b(4.5, 14, 7, 11.5, 15, 9, "insulator")
        b(5.5, 12.5, 5, 10.5, 13, 6, "enamel")
    else:
        b(5.5, 5, 11, 10.5, 10.5, 11.5, "enamel", back="reserve", full=True)
        b(6, 4, 11, 10, 4.5, 11.5, "arc", glow=5)
        for x, metal in ((5, "copper"), (9, "titan")):
            b(x, 12.5, 6.5, x + 2, 13, 9, "charcoal")
            b(x + .5, 13, 7, x + 1.5, 14, 8.5, metal)
    size = .60 if industrial else .63
    return ([1, 1, 3], [-.55, 2.15, -4.25], size), ([65, 0, 0], [0, 2.25, 1], size)


def reel(p):
    """Copper turns between chamfered flanges, axle and a latched free end."""
    b = p.box
    b(4, 4, 4, 12, 12, 12, "bronze")
    for y in (4, 6, 8, 10):
        b(3.5, y, 3.5, 12.5, y + 1.5, 12.5, "copper")
        b(4, y, 12.5, 7.5, y + .5, 13, "enamel")
    for y in (3, 12):
        b(2, y, 3.5, 14, y + 1, 12.5, "graphite")
        for z in (2.5, 12.5):
            b(3.5, y, z, 12.5, y + 1, z + 1, "alloy")
        b(4, y, 13.5, 12, y + .5, 14, "titan")
    for x in (6, 9):
        b(x, 13, 6, x + 1, 14, 10, "titan")
    for z in (6, 9):
        b(7, 13, z, 9, 14, z + 1, "titan")
    b(10.5, 6, 12.5, 13, 10, 13.5, "insulator")
    b(11, 7.5, 13.5, 15, 9, 14.5, "copper")
    b(14, 7, 13, 15.5, 9.5, 15, "titan")
    return ([8, 4, -6], [-.6, 2.4, -4.8], .59), ([66, 0, 0], [0, 2.4, 1], .61)


def canister(p, gas):
    """Pressure bottle with a guarded valve, or a broad stackable liquid canister."""
    b = p.box
    x, z, top = (4, 5, 12) if gas else (2.5, 3.5, 13.5)
    accent = "ocean" if gas else "brine"
    b(x, 2.5, z, 16 - x, top, 16 - z, "alloy")
    for y in (2, top - 1):
        b(x - .5, y, z - .5, 16.5 - x, y + 1, 16.5 - z, "graphite")
        b(x + .5, y, z - 1.5, 15.5 - x, y + 1, 17.5 - z, accent)
        b(x + 1, y + .5, 17.5 - z, 15 - x, y + 1, 18 - z, "titan")
    b(x + 1, 3, z - 1, 15 - x, top - 1, 17 - z, "charcoal")
    for edge in (x, 15 - x):
        b(edge, 3, 16 - z, edge + 1, top - 1, 16.5 - z, "titan")
    if gas:
        b(5, top, 5.5, 11, top + 1, 10.5, "titan")
        b(7, 13, 7, 9, 15, 9, "bronze")
        b(6.5, 14.5, 6.5, 9.5, 15.5, 9.5, "copper")
        b(8.5, 13, 7, 11, 14, 9, "insulator")
        for edge in (4, 11):
            b(edge, 12, 6.5, edge + 1, 16, 9.5, "graphite")
        b(4, 16, 6.5, 12, 17, 9.5, "alloy")
        b(6, 8, 12, 10, 11, 12.5, "alloy", back="gauge", full=True)
        for y in (4, 5.5, 7):
            b(6, y, 12, 10, y + .5, 12.5, "arc", glow=4)
    else:
        b(4, 13.5, 5, 7, 14, 8, "bronze", top="lock", full=True)
        b(5, 4, 13.5, 11, 11.5, 14, "ocean")
        for y, width in ((5, 3), (6, 4), (7, 3), (8, 2), (9, 1)):
            b(8 - width / 2, y, 14, 8 + width / 2, y + 1, 14.5, "arc", glow=4)
    return ([3, 6, 3], [-.5, 2.3, -4.5], .65 if gas else .59), ([64, 0, 0], [0, 2.5, 1], .62)


def freight(p):
    """Two separate cargo cases under one tension strap."""
    b = p.box
    for y in (3, 8):
        b(2, y, 4, 14, y + 4.5, 12, "titan", back="panel", full=True)
        b(2, y, 4, 14, y + .5, 12.5, "graphite")
        for x in (2, 12.5):
            b(x, y + .5, 12, x + 1.5, y + 4.5, 12.5, "ceramic")
        b(8, y + 1.5, 12, 11.5, y + 3, 12.5, "porcelain")
    for z in (3.5, 12):
        b(5, 3, z, 6.5, 12.5, z + .5, "enamel")
    for y in (2.5, 12.5):
        b(5, y, 3.5, 6.5, y + .5, 12.5, "copper")
    b(4.5, 6.5, 12.5, 7, 9, 13, "graphite", back="lock", full=True)
    return ([7, 4, -6], [-.65, 2.45, -4], .64), ([60, 0, 0], [0, 2, 1], .66)


def thrusters(p, vector):
    """A twin tank pack or a larger vectored unit with gimbals and split vanes."""
    b = p.box
    b(4, 4, 4.5, 12, 12, 6.5, "charcoal", front="tread", full=True)
    b(6, 5, 6.5, 10, 12, 11, "alloy", back="louvre", full=True)
    b(6, 11.5, 6, 10, 13.5, 11, "porcelain" if vector else "graphite")
    b(7, 12, 11, 9, 13, 11.5, "arc", glow=6)
    b(7, 4, 7, 9, 5, 10, "bronze")
    for x in (4, 12):
        b(x - 1, 5, 3.5, x + 1, 11, 4.5, "insulator")
        b(x - 2, 4, 6.5, x + 2, 13, 11.5, "alloy")
        b(x - 1.5, 4.5, 11.5, x + 1.5, 13, 12, "ocean" if vector else "graphite")
        b(x - 1, 5, 12, x + 1, 10, 12.5, "brine", back="trace", full=True)
        b(x - 2, 11, 6, x + 2, 12, 12.5, "enamel")
        b(x - 1.5, 13, 7, x + 1.5, 14, 11, "ceramic")
        b(x - 2, 3, 7, x + 2, 4, 11, "graphite")
        b(x - 1.5, 2, 7.5, x + 1.5, 3, 10.5, "titan")
        b(x - 1, 1.5, 8, x + 1, 2, 10, "arc", glow=6)
        if vector:
            edge = 0 if x == 4 else 14
            b(edge, 5.5, 7.5, edge + 2, 12, 10.5, "porcelain")
            b(edge, 9, 10.5, edge + 2, 12, 11, "ceramic")
            b(edge, 5, 8, edge + 2, 6, 11.5, "ocean")
            b(x - 2, 14, 8, x + 2, 15, 10.5, "titan")
            b(x - 1.5, 3.5, 11.5, x + 1.5, 5, 12, "ceramic", back="motor", full=True)
        else:
            for y in (6, 9):
                b(x - 2, y, 11.5, x + 2, y + .5, 12.5, "titan")
    size = .56 if vector else .60
    return ([5, -4, -5], [-.45, 2.7, -4.75], size), ([70, 0, 0], [0, 2, 1], .60)


def helmet(p):
    """Recessed visor and a filtered respirator. This mesh is carried, never equipped."""
    b = p.box
    b(2.5, 3, 3, 13.5, 13, 12, "graphite", front="louvre", full=True)
    b(3, 13, 4, 13, 14, 11, "ceramic")
    b(4, 14, 5, 12, 14.5, 10, "titan")
    b(3, 11.5, 12, 13, 13, 13.5, "porcelain")
    b(3.5, 7, 12, 12.5, 11.5, 13, "ocean", back="glass", full=True, glow=4)
    b(4, 10.5, 13, 7.5, 11, 13.5, "arc", glow=5)
    b(3, 6, 12, 13, 7, 13.5, "titan")
    b(4.5, 3, 12, 11.5, 6, 14, "alloy", back="intake", full=True)
    for x, edge in ((2, 1), (12.5, 13.5)):
        b(x, 5, 12, x + 1.5, 12, 13.5, "charcoal")
        b(x, 7.5, 13.5, x + 1.5, 11, 14, "enamel")
        b(edge, 6, 6, edge + 1.5, 12, 11, "ceramic")
        b(edge, 7, 7, edge + 1.5, 10, 10, "copper")
    return ([4, -2, -5], [-.4, 2.55, -5.25], .58), ([66, 0, 0], [0, 2.25, 1.5], .63)


def cuirass(p):
    """Open neck and arm sockets framed by two shoulder plates."""
    b = p.box
    b(3, 2, 4, 13, 12, 6, "graphite", front="tread", full=True)
    b(3, 2, 10, 13, 11, 12, "charcoal", back="panel", full=True)
    for x in (3, 11):
        b(x, 2, 6, x + 2, 6, 10, "insulator")
        b(x, 10, 6, x + 2, 13, 10, "titan")
        b(x, 12, 5, x + 2, 13, 11, "ceramic")
        b(x, 3, 12, x + 2, 6, 13, "alloy")
        edge = 1 if x == 3 else 10
        b(edge, 9, 10, edge + 5, 12, 13, "porcelain")
        b(edge, 9, 13, edge + 5, 10, 13.5, "enamel")
        b(edge, 8, 11, edge + 5, 9, 12.5, "titan")
        b(edge, 9, 5, edge + 5, 10, 10, "alloy")
    b(6, 5, 12, 10, 11, 13, "alloy")
    b(6.5, 8, 13, 9.5, 10.5, 13.5, "ocean", back="readout", glow=4, full=True)
    b(6, 2, 12, 10, 4, 12.5, "bronze", back="lock", full=True)
    return ([8, -2, -5], [-.6, 2.15, -4.75], .65), ([66, 0, 0], [0, 2.25, 1], .66)


def lower_suit(p, boots):
    """Folded gaiters or a matched pair of boots clipped together for transport."""
    b = p.box
    if boots:
        b(7, 7, 7, 9, 9, 9, "graphite")
    else:
        b(2, 11, 5, 14, 13, 11, "titan")
        b(6.5, 11, 11, 9.5, 13, 12, "copper", back="lock", full=True)
    for x in (2.5, 8.5):
        b(x, 3, 5.5, x + 5, 11, 10.5, "alloy")
        b(x, 9.5, 5, x + 5, 11, 11, "enamel" if boots else "charcoal")
        b(x + .5, 5.5, 10.5, x + 4.5, 9.5, 11, "ceramic")
        if boots:
            b(x, 3, 10.5, x + 5, 5.5, 13.5, "titan")
            b(x, 2, 5, x + 5, 3, 13.5, "charcoal", bottom="tread", full=True)
            b(x + .5, 3.5, 13.5, x + 4.5, 4.5, 14, "arc", glow=4)
            b(x + .5, 11, 5.5, x + 4.5, 11.5, 10.5, "graphite")
        else:
            b(x, 4.5, 10.5, x + 5, 6.5, 12, "titan")
            b(x + .5, 5, 12, x + 4.5, 6, 12.5, "enamel")
            b(x, 2, 5, x + 5, 3, 11, "insulator")
    return ([8, 0, 4], [-.6, 2.4, -4.75], .69), ([66, 0, 0], [0, 2.25, 1], .66)


# Keep the grip outside the hotbar while exposing the lens, display and buttons at rest.
HAND_POSES = {
    "extractor": ([2, 15, -6], [-.55, .9, -4.7], .75),
    "extractor_mk2": ([2, 15, -6], [-.55, .9, -4.7], .70),
    "extractor_mk3": ([2, 15, -6], [-.55, .9, -4.7], .66),
    "visor": ([3, 146, -7], [-.45, 2.75, -5.1], .425),
    "visor_mk2": ([3, 146, -7], [-.45, 2.75, -5.1], .405),
    "wrench": ([8, -10, -10], [-1.65, 2.45, -3.8], .80),
}
ARM_POSES = {
    "wrench": ([66, 0, 7], [0, 2.6, 2.5], .91),
    "line_probe": ([65, 0, 0], [0, 2.2, 2], .85),
}


EXTRA = {
    "jetpack": lambda p: thrusters(p, False), "vector_jetpack": lambda p: thrusters(p, True),
    "eva_helmet": helmet, "eva_chest": cuirass,
    "eva_legs": lambda p: lower_suit(p, False), "eva_boots": lambda p: lower_suit(p, True),
    "wire_spool": reel, "freight_pair": freight,
    "liquid_drum": lambda p: canister(p, False), "gas_cylinder": lambda p: canister(p, True),
    "terminal": terminal, "factory_blueprint": blueprint,
    "power_cell": lambda p: battery(p, False), "energy_cell": lambda p: battery(p, True),
}


def bake():
    models, materials = {}, set()
    for name in (*gear.GADGETS, *EXTRA):
        base = ASSETS / f"models/item/{name}.json"
        if not base.is_file():
            raise ValueError(f"Missing inventory icon: {name}")
        if name in EXTRA:
            mesh = gear.Mesh(name)
            hand, arm = EXTRA[name](mesh)
            model, used, counts = mesh.bake()
            model["textures"]["particle"] = json.loads(base.read_bytes())["textures"]["layer0"]
            model["display"] = {
                f"{view}person_{side}hand": gear.pose(*pose)
                for view, pose in (("first", hand), ("third", arm)) for side in ("left", "right")
            }
        else:
            _, entries, used, counts = gear.make(name)
            model = json.loads(entries[f"assets/sencly/models/item/gear/physical/{name}.json"])
        for kind, choices in (("first", HAND_POSES), ("third", ARM_POSES)):
            if name in choices:
                for side in ("left", "right"):
                    model["display"][f"{kind}person_{side}hand"] = gear.pose(*choices[name])
        # One element per line keeps geometry changes reviewable without thousands of lines of UVs.
        elements = model.pop("elements")
        header = json.dumps(model, sort_keys=True, separators=(",", ":"))[:-1]
        body = ",\n".join("  " + gear.canonical(el).decode() for el in elements)
        models[ASSETS / f"models/item/gear/physical/{name}.json"] = (
            header + ',"elements":[\n' + body + '\n]}\n').encode()
        materials.update(used)
        print(f"{name}: {counts[1]} elements, {counts[2]} faces")
    for path, payload in gear.textures(sorted(materials)).items():
        models[ROOT / "src/main/resources" / path] = payload
    return models


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    check = parser.parse_args().check
    for path, data in bake().items():
        if check:
            stored = path.read_bytes() if path.is_file() else b""
            if path.suffix == ".json":
                stored = stored.replace(b"\r\n", b"\n")
            if stored != data:
                raise ValueError(f"Regenerate {path.relative_to(ROOT)} with python tools/held_models.py")
        else:
            path.parent.mkdir(exist_ok=True, parents=True)
            path.write_bytes(data)


if __name__ == "__main__":
    main()
