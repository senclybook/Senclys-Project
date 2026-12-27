"""Geometry for the shared factory kit. No pixel editing or external assets required."""
import json
from pathlib import Path

SOURCE = Path(__file__).resolve().parents[2] / "src/main/resources/assets/sencly"
ASSET = SOURCE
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
    # Neighboring opaque blocks hide faces that lie exactly on the unit boundary.
    for side, coord, boundary in zip(SIDES, (Y, y, z, Z, X, x), (16, 0, 0, 16, 16, 0), strict=True):
        if coord == boundary:
            result["faces"][side]["cullface"] = side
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


def tile(x, y, z, a, b, c, texture, light=0, sides=SIDES, **overrides):
    """Place an entire square decal or panel, regardless of the width of the model element."""
    element = part(x, y, z, a, b, c, texture, light, **overrides)
    element["faces"] = {d: element["faces"][d] | {"uv": [0, 0, 16, 16]} for d in sides}
    return element


def textured(name):
    return "sencly:block/workshop/" + name


def metal_skins():
    for key in ("louver", "mark", "rib", "perforated", "climb", "safety", "winding", "apron",
                "belt_rubber", "tube_0", "tube_1", "tube_2"):
        ALLOYS[key] = textured(key)
    for kind in ("machine", "chem", "logistics", "dyson", "clean", "thermal"):
        for prefix in ("panel_", "lid_"):
            ALLOYS[prefix + kind] = textured(prefix + kind)
    for signal in range(5):
        for prefix in ("state_", "display_"):
            ALLOYS[prefix + str(signal)] = textured(prefix + str(signal))


def deposits():
    for ore in ("iron", "copper", "coal", "redstone", "titanium", "auriferous", "ironsand",
                "sulfide", "prism", "oil", "banded", "meteoric"):
        path = ore + ("_ore" if ore == "meteoric" else "_deposit")
        side = textured("ore_" + ore + "_face")
        top = textured("ore_" + ore + "_cap")
        put("models/block/" + path, {
            "parent": "minecraft:block/cube_bottom_top",
            "textures": {"side": side, "top": top, "bottom": "minecraft:block/deepslate", "particle": side},
        })


def skin(name, kind, rail, trim, rear):
    cap, shell = "lid_" + kind, "panel_" + kind
    blocks = [
        tile(.3, 1, .3, 15.7, 15, 15.7, rail, north=shell, south=rear, west=shell, east=cap),
        part(0, 0, 0, 16, 1, 16, "carbon", down="louver"),
        part(0, 15, 0, 16, 16, 16, rail, up=cap),
        part(.15, 12, .15, 15.85, 13.1, 15.85, trim),
    ]
    for x in (0, 14.5):
        for z in (0, 14.5):
            blocks.append(part(x, 1, z, x+1.5, 15, z+1.5, rail))
    if kind == "logistics":
        blocks.extend([part(3, 3, 0, 13, 4.8, .3, "carbon"),
                       part(4, 3.5, 0, 9.7, 4, .55, "lamp", 5)])
    if kind == "dyson":
        blocks.extend([part(4, 1, 0, 5, 15, .29, "winding"),
                       part(11, 1, 0, 12, 15, .29, "winding")])
    if kind == "chem":
        blocks.extend([part(3, 2, 0, 13, 3, .45, "tube_0"), part(3, 2, 15.55, 13, 3, 16, "tube_0")])
    model(name, blocks, shell)


def ports():
    colors = ("brass", "blue", "aqua", "violet", "gold", "mint", "amber", "blue", "blue", "violet",
              "violet", "white", "amber")
    names = ("energy_hatch", "plant_power_inlet", "grid_power_inlet", "transit_power_inlet", "generator_bus",
             "input_bus", "output_bus", "liquid_inlet", "liquid_outlet", "gas_inlet", "gas_outlet",
             "item_hatch", "service_panel")
    for name, color in zip(names, colors, strict=True):
        frame = [part(0, 0, 0, 16, 1.5, 16, "carbon", down="decal"),
                 part(0, 14.5, 0, 16, 16, 16, "alloy", up="decal"),
                 tile(.25, 1.5, .25, 15.75, 14.5, 15.75, "decal"),
                 part(.1, 1.6, .1, 15.9, 2.4, 15.9, color)]
        for x in (0, 14):
            for z in (0, 14):
                frame.append(part(x, 1.5, z, x+2, 14.5, z+2, color))
        model(name, frame, "decal", decal=textured("port_" + name))


def depots():
    """Warehouse drawer banks and a top-loading field crate. All sides are usable."""
    common = dict(paint="minecraft:block/orange_concrete", snow="minecraft:block/white_concrete",
                  rail="minecraft:block/polished_andesite", rotor="sencly:block/warehouse_bottom",
                  lid="sencly:block/warehouse_top", seal="minecraft:block/light_blue_concrete")

    def save(name, boxes):
        # Remove fully buried faces. Keep the actual exterior at the 16-pixel
        # boundary so tiled banks share their silhouette without a light gap.
        edges = ((1, 1), (1, 0), (2, 0), (2, 1), (0, 1), (0, 0))
        contact = [set() for _ in boxes]
        for i, box in enumerate(boxes):
            lo, hi = box["from"], box["to"]
            assert all(0 <= a < b <= 16 for a, b in zip(lo, hi)), (name, box)
            for j, other in enumerate(boxes):
                if i == j:
                    continue
                left, right = other["from"], other["to"]
                assert any(hi[k] <= left[k] or right[k] <= lo[k] for k in range(3)), (name, i, j)
                for side, (axis, positive) in zip(SIDES, edges):
                    if (hi if positive else lo)[axis] != (left if positive else right)[axis]:
                        continue
                    plane = [k for k in range(3) if k != axis]
                    if all(left[k] < hi[k] and right[k] > lo[k] for k in plane):
                        contact[i].add(j)
                    if all(left[k] <= lo[k] and right[k] >= hi[k] for k in plane):
                        box["faces"].pop(side, None)
        reached, todo = set(), [0]
        while todo:
            index = todo.pop()
            reached.add(index)
            todo.extend(contact[index] - reached)
        assert len(reached) == len(boxes), name
        model(name, [b for b in boxes if b["faces"]], "rail", **common)

    def post(y, top, tex):
        for x in (0, 13.5):
            for z in (0, 13.5):
                body.append(part(x, y, z, x+2.5, top, z+2.5, tex))

    def wrap(u, v, d, U, V, D, paint, glow=0):
        # Identical marking on all four loading faces. Depth inwards from the edge.
        for a,b in [(d,D),(16-D,16-d)]:
            body.append(part(u,v,a,U,V,b,paint,glow))
            body.append(part(a,v,u,b,V,U,paint,glow))

    for field in (False, True):
        body = [part(0,0,0,16,1,16,"carbon",down="rotor"),
                part(0,1,0,16,2,16,"rail"),
                part(2.5,2,2.5,13.5,14,13.5,"titan")]
        post(2, 3, "carbon")
        post(3, 11, "paint" if field else "snow")
        post(11, 13, "snow" if field else "paint")
        post(13, 14, "carbon")
        wrap(2.5,2,1.5,13.5,14,2.5,"carbon")
        if field:
            # Recessed wall, two side clasps and a square blue locator.
            wrap(3,3,1,13,10,1.5,"rail")
            wrap(2.5,10,.5,13.5,11,1.5,"paint")
            wrap(3,11,1,13,13.5,1.5,"snow")
            for a in (3.5, 10.5):
                wrap(a,5,.5,a+2,10,1,"carbon")
                wrap(a,6,0,a+2,8,.5,"snow")
            wrap(6,4,.5,10,8.5,1,"titan")
            wrap(7,5,0,9,7.5,.5,"seal",5)
            body.append(part(0,14,0,16,15,16,"snow",up="lid_logistics"))
            # Separate clamp bars continue over the lid with matching end caps.
            for x in (1,12):
                body.append(part(x,15,0,x+3,16,16,"paint"))
                for z in (1,13):
                    body.append(part(x+3 if x==1 else x-1,15,z,
                                     x+4 if x==1 else x,16,z+2,"carbon"))
            body.append(part(6,15,5,10,15.5,11,"carbon"))
            body.append(part(7,15.5,6,9,16,10,"seal",5))
            save("construction_crate", body)
        else:
            for y in (2.5, 6, 9.5):
                wrap(3,y,.5,13,y+3,1.5,"titan")
                wrap(5.5,y+1,0,10.5,y+2,.5,"snow")
            wrap(3,12.5,1,13,13.5,1.5,"alloy")
            wrap(6.5,12.5,.5,9.5,13.5,1,"seal",3)
            body.append(part(0,14,0,16,15,16,"snow",up="lid"))
            for x in (0,13):
                body.append(part(x,15,0,x+3,16,16,"rail"))
                for z in (0,13):
                    body.append(part(3 if x==0 else 11,15,z,5 if x==0 else 13,16,z+3,"paint"))
            save("warehouse", body)


def trusses():
    for name, pillar, center, cap in [
        ("load_beam", "alloy", "rib", "titan"), ("lift_shaft", "titan", "climb", "apron"),
        ("freight_trunk", "shell", "belt_rubber", "mark"), ("power_spine", "winding", "tube_2", "titan"),
        ("silo_brace", "titan", "safety", "carbon"), ("keel_clamp", "titan", "winding", "safety"),
        ("work_cell", "titan", "panel_machine", "apron"),
    ]:
        parts = [part(0, 0, 0, 16, 1.4, 16, "carbon", down="louver"),
                 part(0, 14.6, 0, 16, 16, 16, "alloy", up=cap),
                 tile(1, 1.4, 1, 15, 14.6, 15, center)]
        for x in [0, 13]:
            for z in [0, 13]:
                parts.append(part(x, 1.4, z, x+3, 14.6, z+3, pillar))
        if name in ("lift_shaft", "power_spine", "work_cell"):
            parts.append(part(6, 5, 0, 10, 6, 16, "lamp", 6))
        if name in ("load_beam", "keel_clamp", "silo_brace"):
            parts.append(part(.25, 6, .25, 15.75, 10, 15.75, "louver"))
        model(name, parts)
    for name, accent, count, vertical in [
        ("pipe_rack", "tube_0", 4, False), ("cooling_loop", "aqua", 4, True),
        ("field_coil", "winding", 5, False), ("exhaust_duct", "louver", 2, True),
    ]:
        pipes(name, accent, count, vertical)
    model("berth_deck", [part(0, 0, 0, 16, 12, 16, "rib", down="perforated"),
                         part(0, 12, 0, 16, 14, 16, "safety"),
                         part(0, 14, 0, 16, 16, 16, "alloy", up="apron")])
    model("guidance_beacon", [part(0, 0, 0, 16, 9, 16, "carbon"),
                              part(.2, 9, .2, 15.8, 14, 15.8, "lamp", 12),
                              part(0, 14, 0, 16, 16, 16, "alloy", up="chevron")])
    model("reaction_tray", [part(4, 0, 4, 12, 16, 12, "winding")]+[
        part(.25, y, .25, 15.75, y+2, 15.75, "titan", up="perforated") for y in (0, 4, 9, 14)])
    for name, lid, edge, center in [
        ("silencer", "perforated", "blue", "louver"),
        ("handoff", "mark", "aqua", "hatch"),
    ]:
        body = [tile(.5, .5, .5, 15.5, 15.5, 15.5, center, up=lid, down="carbon"),
                part(0, 0, 0, 16, 2, 16, "carbon")]
        for x in [2, 12.5]:
            body.append(part(x, 1, 0, x+1.5, 16, 16, edge))
        if name == "handoff":
            for z in [2, 13]:
                body.append(part(1, 14, z, 15, 15.8, z+1, "lamp", 7))
        model(name, body)
    for path in sorted((SOURCE/"models/item").glob("pallet_*.json")):
        n = path.stem.removeprefix("pallet_")
        root = SOURCE if n == "research_glass" else ASSET
        unit = json.loads((root/"models/block"/(n+".json")).read_text(encoding="utf-8"))
        case = [part(0, 0, 0, 16, 2, 16, "carbon"), part(1, 2, 1, 15, 15, 15, "payload")]
        for x in (3, 11):
            case.append(part(x, 1, .5, x+2, 16, 15.5, "amber"))
        model(path.stem, case, payload=unit["textures"].get("particle", unit["textures"].get("all", "sencly:block/shell")))


def liquids():
    for name, index in (("fluid", 0), ("gas", 1)):
        sleeve = "tube_" + str(index)
        accent = "blue" if not index else "violet"
        collar = "alloy" if not index else "shell"
        stem = name + "_pipe"
        join = [part(4, 4, 4, 12, 12, 12, "carbon"),
                part(3.95, 6, 3.95, 12.05, 10, 12.05, accent),
                part(6, 3.95, 6, 10, 12.05, 10, accent)]
        arm = [part(5, 5, 0, 11, 11, 4, sleeve), part(4.5, 4.5, 1, 11.5, 11.5, 2, collar)]
        model(stem, join, sleeve)
        model(stem+"_arm", arm, sleeve)
        model(stem+"_inventory", join+arm+[part(5, 5, 12, 11, 11, 16, sleeve),
                                           part(4.5, 4.5, 14, 11.5, 11.5, 15, collar)], sleeve)
        put("models/item/"+stem, {"parent": "sencly:block/"+stem+"_inventory"})
        tank = [part(0, 0, 0, 16, 2, 16, "carbon", down="port"), part(0, 14, 0, 16, 16, 16, collar, up="port")]
        if index:
            for x in (1, 8.5):
                for z in (1, 8.5):
                    tank.extend([part(x, 2, z, x+6.5, 14, z+6.5, "tube_1"),
                                 part(x-.3, 4, z-.3, x+6.8, 5, z+6.8, accent),
                                 part(x-.3, 11, z-.3, x+6.8, 12, z+6.8, accent)])
        else:
            tank.append(tile(1, 2, 1, 15, 14, 15, "level"))
            for x in (0, 14):
                for z in (0, 14):
                    tank.append(part(x, 2, z, x+2, 14, z+2, collar))
        model("gas_holder" if index else "fluid_tank", tank, sleeve, port="sencly:block/fluid_port",
              level="sencly:block/fluid_tank_detail")
        pump = [part(0, 0, 0, 16, 3, 16, "carbon"), part(.5, 3, 2, 15.5, 13, 14, "rib"),
                tile(2, 2, 0, 14, 14, 16, sleeve, north="exit", south="entry"),
                tile(1, 13, 1, 15, 16, 15, accent, up="arrow")]
        for z in (2, 12):
            pump.append(part(0, 4, z, 16, 12, z+2, accent))
        model(name+"_pump", pump, sleeve, exit=textured("port_"+("gas" if index else "liquid")+"_outlet"),
              entry=textured("port_"+("gas" if index else "liquid")+"_inlet"), arrow="sencly:block/fluid_arrow")


# A model family carries the machine's silhouette. The colored panel carries its state.
# Formation and activity are independent, so switching modes never replaces a complete chassis.
LINES = {
    "chemical_reactor": ("column", "mint"),
    "wash_plant": ("drum", "blue"),
    "fractionator": ("column", "gold"),
    "reaction_plant": ("manifold", "aqua"),
    "blast_stack": ("kiln", "amber"),
    "processing_array": ("rack", "aqua"),
    "mining_field": ("press", "amber"),
    "shipyard": ("dock", "amber"),
    "fusion_station": ("ring", "violet"),
    "mineral_separator": ("drum", "amber"),
    "electrolyzer": ("manifold", "blue"),
    "sequencer": ("rack", "brass"),
    "servo_press": ("press", "brass"),
    "vacuum_furnace": ("kiln", "brass"),
    "oil_derrick": ("column", "amber"),
    "equipment_bench": ("dock", "aqua"),
    "induction_furnace": ("kiln", "gold"),
    "lithography_array": ("rack", "blue"),
    "orbital_line": ("dock", "violet"),
    "matrix_lab": ("column", "aqua"),
    "planetary_tower": ("terminal", "amber"),
    "interstellar_tower": ("terminal", "violet"),
    "rail_ejector": ("press", "aqua"),
    "vertical_silo": ("terminal", "gold"),
    "ray_receiver": ("ring", "gold"),
}
BASIC = {"mineral_separator", "electrolyzer", "sequencer", "servo_press", "vacuum_furnace",
         "oil_derrick", "equipment_bench"}
AUXILIARY = {"planetary_tower", "interstellar_tower", "matrix_lab", "rail_ejector",
             "vertical_silo", "ray_receiver"}
FACES = ("north", "east", "south", "west")


def chassis(name, family, accent):
    front = "perforated" if family in ("drum", "manifold") else "louver"
    core = [
        part(0, 0, 0, 16, 1.6, 16, "carbon", down="louver"),
        part(.15, 1.6, .15, 15.85, 2.4, 15.85, accent),
        tile(.5, 2.4, .6, 15.5, 5, 15.5, "alloy", north=front, south="perforated"),
        tile(3, 5, 3, 13, 14, 14, "rib", down="carbon", south=front),
        part(3.3, 4.7, .45, 12.7, 13, 3.2, "carbon"),
        part(4, 5, .23, 12, 12.7, 1.4, "alloy"),
        tile(4.5, 6.3, .19, 11.5, 12.1, .28, "display_0", sides=("north",)),
        part(4.35, 12.7, .4, 11.65, 13.5, 3.25, "shell"),
    ]
    for x in (.5, 12.5):
        core.append(part(x, 4.9, 1.3, x+3, 13, 4.1, "titan"))
        core.append(part(x+.2, 8, .68, x+2.8, 12, 1.5, accent))
    if family == "column":
        for x in [1, 12]:
            core.extend([part(x, 4.8, 5, x+3, 14, 14, "ceramic"),
                         part(x-.6, 5.8, 4.5, x+3.6, 7, 14.5, "carbon"),
                         part(x-.6, 10, 4.5, x+3.6, 11.3, 14.5, accent)])
        core.extend([part(3, 13.5, 2.5, 13, 15.5, 15, "shell", up="lid_chem"),
                     part(10, 15.5, 5, 12, 16, 13, "tube_0")])
    elif family == "drum":
        core.extend([part(.5, 5, 5, 15.5, 13, 14, "perforated"),
                     part(1.5, 13, 6, 14.5, 14, 13, "shell")])
        for x in [1, 6.8, 12.6]:
            core.append(part(x, 4.8, 4.8, x+2.4, 14.7, 14.2, accent))
            core.append(part(x+.2, 6, 14.2, x+2.2, 11, 15.7, "rib"))
    elif family == "manifold":
        for x in [.5, 12.5]:
            for z in [5, 8.5, 12]:
                core.extend([part(x, 5, z, x+3, 14, z+3, "tube_0" if z!=8.5 else "tube_1"),
                             part(x-.25, 11, z-.25, x+3.25, 12.2, z+3.25, "shell")])
        core.extend([part(.5, 14, 5, 15.5, 15, 15, "titan", up="lid_chem"),
                     part(4, 15, 6, 14, 16, 7.5, accent)])
    elif family == "kiln":
        core.extend([part(.65, 5, 4, 15.35, 14, 15, "panel_thermal"),
                     part(.25, 13.5, 3, 15.75, 15.4, 15.5, "alloy", up="perforated")])
        for y in (6, 9, 12):
            core.append(part(0, y, 3.9, 16, y+1.1, 15.1, "winding"))
        core.append(part(9.5, 15.4, 5, 14, 16, 14, "louver"))
    elif family == "rack":
        for y in [5, 8, 11]:
            core.extend([part(.4, y, 4.2, 15.6, y+2.8, 15, "louver"),
                         part(.1, y+.4, 5, 15.9, y+1, 13, accent)])
        core.append(part(0, 13.8, 2, 16, 15.5, 16, "shell", up="lid_clean"))
    elif family == "press":
        for x in [1, 12]:
            core.append(part(x, 4.7, 6, x+3, 15.8, 13, "winding"))
            core.append(part(x-.5, 8, 5, x+3.5, 11, 14, "carbon"))
        core.extend([part(.25, 13, 3, 15.75, 15, 15.5, "titan", up="apron"),
                     part(1, 15, 3, 15, 16, 6, "safety")])
    elif family == "ring":
        for x in [.5, 12.5]:
            core.extend([part(x, 5, 4, x+3, 14.5, 15, "winding"),
                         part(x-.5, 7.5, 5, x+3.5, 11.5, 14, accent)])
        core.append(part(.25, 14, 3, 15.75, 15.5, 15.5, "alloy", up="lid_dyson"))
        for z in [4, 14]:
            core.append(part(2.5, 15.5, z, 13.5, 16, z+1, "brass"))
    elif family == "terminal":
        core.extend([part(.5, 5, 5, 15.5, 15, 14, "panel_logistics"),
                     part(1, 14, .1, 15, 15.4, 15, "rib", up="apron")])
        core.extend([part(1, 15.4, 1, 15, 16, 3, accent), part(3, 5, 14, 13, 14, 16, "climb")])
        for x in (1, 13):
            core.append(part(x, 6, 1.1, x+2, 14, 15.5, "shell"))
    else:
        core.extend([part(.5, 5, 4.5, 15.5, 11, 15.5, "louver"),
                     part(0, 11, 4, 16, 12.5, 16, "titan"),
                     part(.2, 12.5, 4, 15.8, 14.4, 15.8, "alloy", up="apron")])
        for x in (1, 13):
            core.append(part(x, 14, 4.5, x+2, 16, 15.6, accent))
            core.append(part(x-.25, 13, 8, x+2.25, 16, 11, "carbon"))
    if name not in AUXILIARY:
        core.append(part(2.6, 13.9, 8.7, 7.2, 15.85, 13.3, "carbon", up="perforated"))
    return core


def layer(path, **conditions):
    return [{"when": {"facing": face, **conditions},
             "apply": {"model": "sencly:block/"+path, "y": i*90}} for i, face in enumerate(FACES)]


def consoles():
    for status in range(1, 5):
        strength = [0, 3, 6, 8, 12][status]
        overlay = [
            tile(4.5, 6.3, .13, 11.5, 12.1, .19, "display_"+str(status), strength, ("north",)),
            tile(4.8, 5, .15, 11.2, 5.8, .22, "state_"+str(status), strength, ("north",)),
        ]
        # The alarm patterns differ in shape as well as color.
        if status == 2:
            overlay.append(part(7, 13.48, 1, 9, 14.1, 2, "amber", 7))
        if status == 3:
            overlay += [part(x, 13.48, 1, x+1.5, 14.3, 2.5, "red", 7) for x in (5, 9.5)]
        model("instrument_"+str(status),overlay)
    seals = [part(.3, 4, .2, 3.55, 5, 3.7, "titan"), part(12.45, 4, .2, 15.7, 5, 3.7, "titan")]
    for x in (1, 13):
        seals.extend([part(x, 5, .25, x+2, 13.7, .62, "shell"),
                      part(x+.5, 6, .125, x+1.5, 12.6, .25, "lamp", 5)])
    model("controller_seal",seals)
    for name,(family,accent) in LINES.items():
        model(name,chassis(name,family,accent))
        stack=layer(name)
        if name not in BASIC:
            stack += layer("controller_seal",formed="true")
        stack += layer("instrument_4",working="true")
        if name in AUXILIARY:
            stack += layer("instrument_1",working="false",formed="true")
        else:
            stack += layer("instrument_2",working="false",signal="1")
            stack += layer("instrument_3",working="false",signal="2")
            if name in BASIC:
                stack += layer("instrument_1",working="false",signal="0")
            else:
                stack += layer("instrument_1",working="false",signal="0",formed="true")
        put("blockstates/"+name, {"multipart":stack})


def conveyor_machines():
    # North is the outlet of all belt-driven equipment.
    for packed, name in enumerate(("pair_loader", "pair_unloader")):
        body = [part(0, 0, 0, 16, 2, 16, "carbon"),
                part(.5, 2, 0, 15.5, 4, 16, "alloy", up="belt_rubber"),
                tile(4, 2, 0, 12, 4, 1, "hatch", sides=("north",)),
                part(2, 4, 0, 14, 5, 16, "belt_rubber")]
        accent = "amber" if not packed else "aqua"
        for x in [0, 13]:
            body.extend([part(x, 3, .5, x+3, 8, 15.5, "shell"),
                         part(x, 8, 3, x+3, 14, 13, "alloy", north=accent, south=accent),
                         part(x+.5, 14, 3, x+2.5, 15.5, 13, accent),
                         part(x+.6, 5.7, 0, x+2.4, 7, .5, "lamp", 6)])
        for z in ((2, 4) if packed else (10, 12)):
            body.append(part(2, 9, z, 14, 10.6, z+1, accent))
        body.extend([part(1, 12.5, 5, 15, 14, 11, "titan"),
                     tile(4, 14, 4, 12, 15.5, 12, "carbon", up="chevron")])
        model(name,body)
    body = [part(0, 0, 0, 16, 2, 16, "carbon"),
            part(1, 2, .5, 15, 4, 15.5, "alloy"),
            part(3, 4, 1.5, 13, 8, 14.5, "louver"),
            tile(3, 2, 0, 13, 6, .6, "hatch"),
            part(6, 7, 6, 10, 15, 10, "winding"),
            tile(4, 14.5, 4, 12, 16, 12, "carbon", up="chevron")]
    for x in (.25, 11.75):
        for z in (1.5, 10.5):
            body.extend([part(x, 3, z, x+4, 12, z+4, "titan"),
                         part(x, 12, z, x+4, 13.5, z+4, "violet"),
                         part(x+.5, 13.5, z+.5, x+3.5, 15, z+3.5, "shell")])
    for y in (9.5, 12):
        body.append(part(.25, y, 6, 15.75, y+.8, 10, "alloy"))
    body.append(part(4, 6.5, .5, 12, 7.5, 2, "lamp", 5))
    model("miner_mk3",body)


def generate(destination=SOURCE):
    global ASSET
    ASSET = destination
    metal_skins()
    deposits()
    for args in [
        ("machine_casing", "machine", "alloy", "brass", "louver"),
        ("logistics_casing", "logistics", "shell", "amber", "apron"),
        ("chem_casing", "chem", "titan", "mint", "tube_0"),
        ("dyson_casing", "dyson", "titan", "gold", "rib"),
        ("clean_casing", "clean", "ceramic", "blue", "perforated"),
        ("refractory_lining", "thermal", "carbon", "brass", "panel_thermal"),
    ]:
        skin(*args)
    trusses()
    depots()
    ports()
    liquids()
    consoles()
    conveyor_machines()
    for band, name in enumerate(("power_cable", "plant_cable", "grid_cable", "transit_cable", "superconducting_link")):
        cable(name, band)
        face = BANDS[band]
        model(name+"_inventory", [part(5, 0, 5, 11, 16, 11, "carbon"),
                                  part(4, 1, 4, 12, 4, 12, face),
                                  part(4, 12, 4, 12, 15, 12, face),
                                  part(6.5, 4, 4.95, 9.5, 12, 11.05, face)])
        put("models/item/"+name, {"parent": "sencly:block/"+name+"_inventory"})
    for band, name in enumerate(("accumulator", "plant_cell", "grid_cell", "transit_cell")):
        model(name, bank(band))
    for mode, name in enumerate(("transformer", "gas_turbine", "combined_cycle", "stellar_generator")):
        switch(name, lambda on: generator(on, mode))


if __name__ == "__main__":
    generate()
