"""Compile the project's approved white-orange models into shared, north-facing quads.

The archived pack is read-only design input. No add-on, metadata, block states or
copy of the blueprints is installed. Each binding only identifies an exterior
decoration and its expected block. The client consults the real site definition.
"""
from collections import defaultdict
import json
from pathlib import Path
from struct import pack
from zipfile import ZipFile

SOURCE = Path(__file__).parent / "white_orange/frontier/parts/hulls.zip"
DIRECTIONS = ("down", "up", "north", "south", "west", "east")


def variant(site, code):
    # Translate only the historical *art* IDs. The game uses (stage, original
    # roof/bay, fitting) independently; a stronger socket is never another floor.
    if site == "artificial_star":
        return (1, 1, 0) if code == 91 else None
    if code >= 100:
        return code // 10 % 10, code // 100, code % 10
    if site in ("orbital_line", "chemical_tower") and code > 1:
        return None  # superseded by the numbered roof/bay variants
    if site in ("planetary_tower", "interstellar_tower", "blast_stack", "induction_furnace"):
        return 1, 1, code
    return code, 1, 0


def material(ref, element, side):
    # Replace the six borrowed vanilla surfaces and the old striped safety
    # trim. Small instruments retain the original manufacturer's iconography.
    name = ref.split("/")[-1]
    # Ceramic fairings on broad exterior planes. Narrow rails, undersides
    # and shadow reveals keep the blue-grey metal beneath the coating.
    if name == "alloy" and side != "down":
        x, y, z = (b-a for a, b in zip(element["from"], element["to"]))
        w, h = (x, z) if side == "up" else (x if side in ("north", "south") else z, y)
        if min(w, h) >= 2 and w*h >= 22:
            return "satin"
    return {"cyan_concrete": "marine", "cyan_terracotta": "titan",
            "sea_lantern": "arc_light", "ochre_froglight_top": "reactor",
            "polished_basalt_side": "fin", "iron_block": "porcelain",
            "hazard": "enamel"}.get(name, name)


def face_key(element, side, face, sprite):
    direction = DIRECTIONS.index(side)
    axis = (1, 2, 0)[direction // 2]
    lower, upper = element["from"], element["to"]
    plane = (upper if direction & 1 else lower)[axis]
    # The thickness behind a face doesn't affect its vertices or default UVs.
    spans = [p[i] for p in (lower, upper) for i in range(3) if i != axis]
    light = element.get("neoforge_data", {}).get("block_light", 0)
    if face.get("cullface", side) != side or face.get("rotation", 0) % 90:
        raise ValueError(face)
    flags = direction | (8 if "cullface" in face else 0) | (face.get("rotation", 0) // 90 << 4)
    uv = face.get("uv", [-1]*4)
    if "uv" in face and not all(0 <= n <= 16 for n in uv):
        raise ValueError(face)
    return pack(">BBB9b", flags, sprite, light, plane, *spans, *uv)


def string(text):
    raw = text.encode("ascii")
    return pack(">H", len(raw)) + raw


def generate(destination):
    palettes, parts, faces, models = {}, {}, {}, {}
    layouts = defaultdict(dict)

    def index(table, value):
        return table.setdefault(value, len(table))

    with ZipFile(SOURCE) as art:
        count, motion, *bindings = art.read("docks.txt").decode("ascii").splitlines()
        motion = list(map(int, motion.split()))
        if len(motion) != int(count):
            raise ValueError("Incomplete work states")
        for row in bindings:
            site, code, x, y, z, block, normal, full, flush, *_ = row.split()
            key = variant(site, int(code))
            if key is None:
                continue
            pos = int(x), int(y), int(z)
            exterior = layouts[site, *key]
            if pos in exterior or not block.startswith("sencly:"):
                raise ValueError(row)
            full, flush = int(full), int(flush)
            poses = [index(models, n) for n in (full, flush, motion[full], motion[flush])]
            exterior[pos] = pack(">bbbBB4H", *pos, index(parts, block), int(normal), *poses)

        meshes = []
        for n in models:
            model = json.loads(art.read(f"assets/sencly_docks/models/block/dock/p{n}.json"))
            refs = []
            for element in model["elements"]:
                for side, spec in element["faces"].items():
                    sprite = material(model["textures"][spec["texture"].removeprefix("#")], element, side)
                    refs.append(index(faces, face_key(element, side, spec, index(palettes, sprite))))
            meshes.append(pack(f">H{len(refs)}H", len(refs), *refs))

        # The large architectural surfaces come from FactorySurfaces at 64px.
        # Copy only the original small indicators and their frame timing.
        textures = destination / "textures/block/industrial"
        for name in palettes:
            if (textures / f"{name}.png").exists():
                continue
            path = "assets/sencly_docks/textures/block/" + name + ".png"
            (textures / (name + ".png")).write_bytes(art.read(path))
            if path + ".mcmeta" in art.namelist():
                (textures / (name + ".png.mcmeta")).write_bytes(art.read(path + ".mcmeta"))

    target = destination / "industrial/shells.bin"
    target.parent.mkdir(parents=True, exist_ok=True)
    with target.open("wb") as out:
        out.write(b"SFC1")
        for table in (palettes, parts):
            out.write(pack(">H", len(table)))
            out.writelines(map(string, table))
        for table in (faces, meshes):
            out.write(pack(">H", len(table)))
            out.writelines(table)
        out.write(pack(">H", len(layouts)))
        for (site, tier, anchor, fitting), entries in sorted(layouts.items()):
            out.write(string(site) + pack(">BBBH", tier, anchor, fitting, len(entries)))
            out.writelines(entries.values())
    print(f"Industrial kit: {len(layouts)} fitted exteriors, {len(meshes)} meshes, {len(faces)} shared faces")
