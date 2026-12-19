"""Geometry for the shared factory kit. No pixel editing or external assets required."""
import json
from pathlib import Path

ASSET = Path(__file__).resolve().parents[2] / "src/main/resources/assets/sencly"
SIDES = ("up", "down", "north", "south", "east", "west")
ALLOYS = {
    name: "sencly:block/" + name for name in
    ("alloy", "carbon", "lamp", "shell", "vent", "hatch", "titan", "amber", "chevron", "hot", "track")
}
ALLOYS.update({
    "brass": "minecraft:block/cut_copper",
    "dark": "minecraft:block/polished_deepslate",
    "glass": "minecraft:block/tinted_glass",
    "charge": "minecraft:block/sea_lantern",
    "ceramic": "minecraft:block/quartz_pillar",
    "idle": "minecraft:block/gray_concrete",
    "red": "minecraft:block/red_concrete",
    "blue": "minecraft:block/blue_concrete",
    "gold": "minecraft:block/gold_block",
    "aqua": "minecraft:block/cyan_concrete",
    "violet": "minecraft:block/purple_concrete",
    "mint": "minecraft:block/oxidized_copper",
    "white": "minecraft:block/white_concrete",
})
BANDS = ["brass", "blue", "aqua", "violet", "charge"]


def put(path, obj):
    dest = ASSET / (path + ".json")
    dest.parent.mkdir(exist_ok=True, parents=True)
    dest.write_text(json.dumps(obj, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")


def part(x, y, z, X, Y, Z, tex="shell", glow=0, **faces):
    result = {"from": [x, y, z], "to": [X, Y, Z],
              "faces": {side: {"texture": "#" + faces.get(side, tex)} for side in SIDES}}
    if glow:
        result.update(shade=False, light_emission=glow)
    return result


def model(name, parts, particle="alloy", **extra):
    used = {face["texture"][1:] for box in parts for face in box["faces"].values()}
    all_tex = ALLOYS | extra
    textures = {k: all_tex[k] for k in sorted(used)}
    textures["particle"] = all_tex[particle]
    put("models/block/" + name, {"parent": "minecraft:block/block", "textures": textures, "elements": parts})


def switch(name, generate, condition="working", rotate=True):
    variants = {}
    for active in (0, 1):
        stem = name + ("_active" if active else "")
        model(stem, generate(bool(active)))
        for rot, direction in enumerate(("north", "east", "south", "west") if rotate else (None,)):
            prefix = "facing=" + direction + "," if rotate else ""
            variants[prefix + condition + "=" + str(bool(active)).lower()] = {
                "model": "sencly:block/" + stem, "y": rot * 90}
    put("blockstates/" + name, {"variants": variants})


def cable(name, band):
    sleeve = BANDS[band]
    model(name, [
        part(5, 5, 5, 11, 11, 11, "carbon"),
        part(4.9, 6.75, 4.9, 11.1, 9.25, 11.1, sleeve),
        part(6.75, 4.9, 6.75, 9.25, 11.1, 9.25, sleeve)
    ])
    model(name + "_arm", [
        part(6, 6, 0, 10, 10, 5, "carbon"),
        part(5.8, 5.8, 0.4, 10.2, 10.2, 1.8, sleeve),
        part(7.3, 5.95, 1.8, 8.7, 10.05, 5, sleeve)
    ])


def bank(band):
    accent = BANDS[band]
    blocks = [part(0, 0, 0, 16, 2, 16, "carbon"), part(0, 14, 0, 16, 16, 16, "shell", up="hatch")]
    for x in (1, 6, 11):
        for z in (1, 6, 11):
            blocks += [part(x, 2, z, x+4, 14, z+4, "alloy"), part(x-.25, 3, z-.25, x+4.25, 5, z+4.25, accent),
                       part(x-.25, 11, z-.25, x+4.25, 13, z+4.25, accent)]
    for i in range(band+1):
        blocks.append(part(5+i*2, 6, 0, 6+i*2, 10, 1, "lamp", 6))
    return blocks


def generator(active, mode=0):
    signal = "lamp" if active else "idle"
    bed = [part(0, 0, 0, 16, 1.5, 16, "carbon"), part(.5, 1.5, .5, 15.5, 4.5, 15.5, "alloy"),
           part(1, 4.5, 1, 15, 5, 15, BANDS[mode]),
           part(4, 2, 0, 12, 4, .5, signal, 8 if active else 0)]
    if not mode:
        bed += [part(5, 5, .3, 11, 9, 15.7, "carbon", north="chevron"),
                part(5, 9, 4, 11, 10, 12, "chevron"), part(7, 10, 1, 9, 11, 4, "amber")]
        for x in (1, 11):
            bed += [part(x, 5, 4, x+4, 15, 12, "ceramic"), part(x+.5, 15, 6, x+3.5, 16, 10, "carbon")]
            for y in (6, 8, 10, 12):
                bed.append(part(x-.5, y, 3.5, x+4.5, y+1, 12.5, "brass"))
    else:
        bed += [part(2, 5, 1, 14, 15, 15, "titan", north="vent", south="vent"),
                part(3, 6, .5, 13, 14, 1, "vent"), part(6.5, 8, 0, 9.5, 12, .5, signal, active*8)]
        for z in (2, 7, 12):
            bed += [part(1, 5, z, 15, 15.5, z+1, BANDS[mode])]
        for side in (.1, 14.5):
            bed += [part(side, 6, 1, side+1.4, 7.5, 15, "brass")]
            if mode > 1:
                bed.append(part(side, 11, 2, side+1.4, 13, 14, "ceramic"))
    return bed


def wall(name, skin, strip, cap, panel):
    frame = [
        part(.3, .3, .3, 15.7, 15.7, 15.7, skin, north=panel, south=panel, up=cap, down="carbon"),
        part(0, 0, 0, 16, 1.5, 16, "carbon"),
        part(0, 14.5, 0, 16, 16, 16, "alloy", up=cap),
        part(.15, 11.5, .15, 15.85, 13, 15.85, strip),
    ]
    for x in [0, 14]:
        for z in [0, 14]:
            frame.append(part(x, 1.5, z, x+2, 14.5, z+2, "shell" if strip != "brass" else "titan"))
    if name == "logistics_casing":
        frame += [part(3, 4, 0, 13, 9, .3, "carbon"), part(4, 6, -.1, 12, 7, .1, "lamp", 5)]
    elif name == "dyson_casing":
        frame += [part(6, 1.5, 0, 10, 14.5, 16, "brass")]
    model(name, frame)


def pipes(name, accent, count, upright):
    pieces = []
    for d in (1, 12):
        if upright:
            pieces.append(part(0, d, 0, 16, d+3, 16, "alloy", up="hatch", down="carbon"))
        else:
            pieces.append(part(0, 0, d, 16, 16, d+3, "alloy", up="hatch", down="carbon"))
    for i in range(count):
        start = i*14/count+1.4
        end = (i+1)*14/count+.6
        tex = "ceramic" if i % 2 else accent
        if upright:
            pieces.extend([part(start, 0, 1, end, 16, 15, tex), part(start, 6, .8, end, 8, 15.2, "carbon")])
        else:
            pieces.extend([part(start, 1, 0, end, 15, 16, tex), part(start, .8, 6, end, 15.2, 8, "carbon")])
    model(name, pieces)


def flange(name, accent, is_input):
    shell = [part(1, 1, 1, 15, 15, 15, "carbon"), part(2, 0, 2, 14, 16, 14, "titan", up="hatch")]
    for x in (0, 14):
        shell.append(part(x, 2, 2, x+2, 14, 14, "alloy"))
        shell.append(part(2, 2, x, 14, 14, x+2, "alloy"))
    shell.extend([part(-.03, 3, 3, 16.03, 13, 13, accent), part(3, 3, -.03, 13, 13, 16.03, accent),
                  part(4, 4, -.08, 12, 12, 16.08, "carbon"), part(-.08, 4, 4, 16.08, 12, 12, "carbon")])
    for i in range(3):
        y = 5+i*2 if is_input else 10-i*2
        shell.append(part(7-i, y, -.13, 9+i, y+1, 16.13, accent, 6))
        shell.append(part(-.13, y, 7-i, 16.13, y+1, 9+i, accent, 6))
    shell.append(part(1, .2, 1, 15, 2, 15, accent))
    shell.append(part(1, 14, 1, 15, 15.8, 15, accent))
    model(name, shell)


def structures():
    for name, texture, accent, top, front in [
        ("machine_casing", "shell", "brass", "hatch", "vent"),
        ("logistics_casing", "titan", "aqua", "alloy", "shell"),
        ("chem_casing", "ceramic", "mint", "hatch", "alloy"),
        ("dyson_casing", "carbon", "amber", "brass", "titan"),
        ("clean_casing", "white", "blue", "vent", "ceramic"),
        ("refractory_lining", "dark", "red", "dark", "vent"),
        ("work_cell", "titan", "aqua", "hatch", "vent"),
        ("service_panel", "alloy", "amber", "vent", "hatch"),
        ("construction_crate", "carbon", "amber", "hatch", "chevron"),
        ("silencer", "carbon", "blue", "vent", "vent"),
    ]:
        wall(name, texture, accent, top, front)
    for name, accent, count, vertical in [
        ("lift_shaft", "aqua", 3, True), ("freight_trunk", "titan", 2, False),
        ("pipe_rack", "mint", 4, False), ("power_spine", "brass", 3, True),
        ("cooling_loop", "aqua", 4, True), ("field_coil", "gold", 5, False),
        ("exhaust_duct", "dark", 2, True), ("keel_clamp", "amber", 2, True),
    ]:
        pipes(name, accent, count, vertical)
    for name, accent, inlet in [
        ("input_bus", "mint", True), ("output_bus", "gold", False), ("liquid_inlet", "blue", True),
        ("liquid_outlet", "aqua", False), ("gas_inlet", "violet", True), ("gas_outlet", "white", False),
        ("generator_bus", "amber", False),
    ]:
        flange(name, accent, inlet)
    truss = [part(0, 0, 0, 16, 2, 16, "titan"), part(0, 14, 0, 16, 16, 16, "alloy"),
             part(2, 2, 2, 14, 14, 14, "carbon"), part(0, 6, 0, 16, 10, 16, "vent")]
    for x in [0, 13]:
        for z in [0, 13]:
            truss.append(part(x, 2, z, x+3, 14, z+3, "alloy"))
    model("load_beam", truss)
    model("berth_deck", [part(0, 0, 0, 16, 13, 16, "carbon", down="vent"),
                         part(0, 13, 0, 16, 15, 16, "amber"),
                         part(0, 15, 0, 16, 16, 16, "alloy", up="titan"),
                         part(2, 16, .1, 3, 16.03, 15.9, "shell")])
    model("guidance_beacon", [part(0, 0, 0, 16, 10, 16, "carbon"),
                              part(0, 10, 0, 16, 14, 16, "lamp", 12),
                              part(0, 14, 0, 16, 16, 16, "alloy", up="chevron")])
    model("reaction_tray", [part(4, 0, 4, 12, 16, 12, "brass")]+[
        part(.25, y, .25, 15.75, y+2, 15.75, "titan", up="vent") for y in (0, 4, 9, 14)])
    for path in sorted((ASSET/"models/item").glob("pallet_*.json")):
        n = path.stem.removeprefix("pallet_")
        body = json.loads((ASSET/"models/block"/(n+".json")).read_text(encoding="utf-8"))
        case = [part(0, 0, 0, 16, 2, 16, "carbon"), part(1, 2, 1, 15, 15, 15, "payload")]
        for x in (3, 11):
            case.append(part(x, 1, .5, x+2, 16, 15.5, "amber"))
        model(path.stem, case, payload=body["textures"].get("particle", body["textures"].get("all", "sencly:block/shell")))


def generate():
    structures()
    for band, name in enumerate(("power_cable", "plant_cable", "grid_cable", "transit_cable", "superconducting_link")):
        cable(name, band)
    for band, name in enumerate(("plant_cell", "grid_cell", "transit_cell"), 1):
        model(name, bank(band))
    for mode, name in enumerate(("transformer", "gas_turbine", "combined_cycle")):
        switch(name, lambda on: generator(on, mode))


if __name__ == "__main__":
    generate()
