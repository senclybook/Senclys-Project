"""Geometry for the shared factory kit. No pixel editing or external assets required."""
import json
from math import prod
from pathlib import Path

SOURCE = Path(__file__).resolve().parents[2] / "src/main/resources/assets/sencly"
ASSET = None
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
        # In 1.21.1 the block model deserializer reads ExtraFaceData on an element.
        # This is a lightmap floor for the aperture only. It never lights adjacent blocks.
        result.update(shade=False, neoforge_data={"block_light": glow, "sky_light": glow,
                                                 "ambient_occlusion": False})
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


def machined(name, parts, particle="alloy", **textures):
    """At export, discard faces buried by one or several abutting boxes."""
    edges = ((1, True), (1, False), (2, False), (2, True), (0, True), (0, False))
    for i, box in enumerate(parts):
        lo, hi = box["from"], box["to"]
        if not all(0 <= a < b <= 16 for a, b in zip(lo, hi)):
            raise ValueError((name, "invalid bounds", box))
        # Non-intersecting solids cannot cover the same area twice on one face.
        remaining = [prod(hi[k]-lo[k] for k in range(3) if k != axis) for axis, _ in edges]
        for j, other in enumerate(parts):
            if i == j:
                continue
            lower, upper = other["from"], other["to"]
            span = [min(hi[k], upper[k])-max(lo[k], lower[k]) for k in range(3)]
            if min(span) > 0:
                raise ValueError((name, "intersecting solids", i, j))
            if min(span) < 0:
                continue
            for face, (axis, positive) in enumerate(edges):
                if (hi if positive else lo)[axis] == (lower if positive else upper)[axis]:
                    remaining[face] -= prod(span[k] for k in range(3) if k != axis)
        for side, visible in zip(SIDES, remaining):
            if visible < 1e-6:
                box["faces"].pop(side, None)
    model(name, [box for box in parts if box["faces"]], particle, **textures)


def switch(name, generate, condition="working", rotate=True):
    variants = {}
    for active in (0, 1):
        stem = name + ("_active" if active else "")
        finish = console_paint() if name == "stellar_generator" else {}
        if name == "stellar_generator" and not active:
            finish["display_power_idle"] = paint("badge_stellar_generator")
        machined(stem, generate(bool(active)), **finish)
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
    # A new bus bar appears at each grade. The small tabs are passive contacts,
    # not a fictional state-of-charge display.
    accent = BANDS[band]
    blocks = [part(0, 0, 0, 16, 2, 16, "carbon"), part(0, 14, 0, 16, 16, 16, "shell", up="lid_dyson")]
    for x in (1, 6, 11):
        blocks += [part(x, 2, 1, x+4, 4, 15, "titan"), part(x, 4, 1, x+4, 12, 15, "shell"),
                   part(x, 12, 1, x+4, 14, 15, "titan")]
    for y in (4, 11):
        for z in (0, 15):
            blocks.append(part(1, y, z, 15, y+1, z+1, accent))
        for x in (0, 15):
            blocks.append(part(x, y, 1, x+1, y+1, 15, accent))
    blocks.append(part(3, 5, .5, 13, 11, 1, "carbon"))
    for i in range(band+1):
        x = 7.25-band+i*2
        blocks.append(part(x, 6, 0, x+1.5, 10, .5, "amber"))
    return blocks


def generator(active, mode=0):
    signal = ("state_4" if mode == 3 else "state_heat") if active else "state_1"
    power = 15 if active else 0
    bed = [part(0, 0, 0, 16, 1.5, 16, "carbon"),
           tile(.5, 1.5, .5, 15.5, 4.5, 15.5, "alloy", west="louver", east="louver"),
           part(1, 4.5, 1, 15, 5, 15, BANDS[mode]),
           tile(4, 2, 0, 12, 4, .5, signal, power)]
    if not mode:
        # Split windings and ceramic bushings leave the tap selector visible.
        bed += [part(5, 5, .5, 11, 9, 15.5, "titan", north="hatch"),
                tile(5, 9, 3, 11, 10, 12, "shell", up="chevron"),
                part(7, 10, 4, 9, 11.5, 6, "amber")]
        for x in (1, 11):
            bed += [part(x, 5, 3, x+4, 6, 13, "shell"),
                    tile(x, 6, 3, x+4, 13, 13, "winding"),
                    part(x, 13, 3, x+4, 14.5, 13, "shell"),
                    part(x+.5, 14.5, 6, x+3.5, 16, 10, "titan")]
    elif mode == 3:
        # Stellar induction basket around a floating-looking (but supported) lens.
        bed += [tile(3, 5, 2, 13, 15, 14, "titan", south="panel_dyson"),
                tile(4, 6, 1.5, 12, 14, 2, "display_power" if active else "display_power_idle", power),
                tile(3, 15, 2, 13, 16, 14, "shell", up="lid_dyson")]
        for x in (0, 13):
            bed += [part(x, 5, 1, x+3, 8, 15, "shell"),
                    tile(x, 8, 1, x+3, 12, 15, "winding", north="tube_1"),
                    part(x, 12, 1, x+3, 15, 15, "shell"),
                    part(x+.5, 15, 2, x+2.5, 16, 14, "violet")]
    else:
        # A turbine intake and an additional jacket on the combined-cycle model.
        bed += [tile(2, 5, 1, 14, 14, 15, "titan", north="panel_thermal", south="louver"),
                tile(2, 14, 1, 14, 15, 15, "shell", up="lid_thermal")]
        for x in (.5, 14):
            bed += [part(x, 5, 2, x+1.5, 7, 14, "alloy"),
                    tile(x, 7, 2, x+1.5, 12, 14, "winding"),
                    part(x, 12, 2, x+1.5, 14, 14, "shell")]
        for y in (7, 11):
            bed.append(part(3, y, .25, 13, y+.75, 1, "titan"))
        if mode == 2:
            for z in (3, 7, 11):
                bed.append(part(1, 15, z, 15, 16, z+2, "tube_0", up="aqua"))
        else:
            bed.append(tile(4, 15, 3, 12, 16, 13, "titan", up="perforated"))
    return bed


def pipes(name, count, sleeve):
    # A single fluted core with individual jackets held by two recessed straps.
    pieces = [part(0, 0, 0, 16, 1.5, 16, INK, down="hull_louvre"),
              part(0, 1.5, 0, 16, 2.5, 16, ORANGE),
              part(1, 2.5, 1, 15, 13.5, 15, INK),
              part(0, 13.5, 0, 16, 16, 16, IVORY, up="hull_filter")]
    for i in range(count):
        x = 1 + i * 14 / count
        wrap(pieces, x+.375, 2.5, .25, x+14/count-.375, 13.5, 1, sleeve if i%2 == 0 else WHITE)
    for y in (4, 11):
        wrap(pieces, 1, y, 0, 15, y+1, .25, GREY)
    machined(name, pieces, IVORY)


def tile(x, y, z, a, b, c, texture, light=0, sides=SIDES, **overrides):
    """Place an entire square decal or panel, regardless of the width of the model element."""
    element = part(x, y, z, a, b, c, texture, light, **overrides)
    element["faces"] = {d: element["faces"][d] | {"uv": [0, 0, 16, 16]} for d in sides}
    return element


def textured(name):
    return "sencly:block/workshop/" + name


def metal_skins():
    for key in ("louver", "mark", "rib", "perforated", "climb", "safety", "winding", "apron",
                "belt_rubber", "tube_0", "tube_1", "tube_2", "state_heat", "display_heat"):
        ALLOYS[key] = textured(key)
    for kind in ("machine", "chem", "logistics", "dyson", "clean", "thermal"):
        for prefix in ("panel_", "lid_"):
            ALLOYS[prefix + kind] = textured(prefix + kind)
    # Keep reflected light on metal local to the kit instead of borrowing luminous vanilla blocks.
    ALLOYS.update(brass=textured("winding"), ceramic=ALLOYS["shell"], idle=textured("state_1"),
                  aqua=textured("tube_0"), mint=textured("tube_0"), gold=ALLOYS["amber"],
                  charge=ALLOYS["lamp"], violet=textured("tube_1"))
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


def wrap(parts, u, y, depth, U, Y, back, tex, outside=None):
    """A complete socket on each horizontal side of an unoriented structural block."""
    for side, limits in (
        ("north", (u, y, depth, U, Y, back)), ("south", (16-U, y, 16-back, 16-u, Y, 16-depth)),
        ("west", (depth, y, 16-U, back, Y, 16-u)), ("east", (16-back, y, u, 16-depth, Y, U))
    ):
        box = part(*limits, tex)
        if outside:
            box["faces"][side].update(texture="#" + outside, uv=[0, 0, 16, 16])
        parts.append(box)


def paint(name):
    return "sencly:block/industrial/" + name


def industrial_palette():
    # Local aliases only. Do not change material bindings on single-block
    # machines, conveyors or ordinary cables which use the factory kit too.
    for key in ("ceramic", "porcelain", "graphite", "charcoal", "titan", "alloy", "enamel", "arc",
                "cap", "lock", "filter", "panel", "guide", "mirror", "lens", "winding", "louvre",
                "glass", "tread", "fin", "marine", "bronze"):
        ALLOYS["hull_"+key] = paint(key)
    for kind in ("clean", "logistics", "machine", "dyson", "chem", "thermal", "cell"):
        ALLOYS["cover_"+kind] = paint("cover_"+kind)


WHITE, IVORY, INK, GREY = "hull_porcelain", "hull_ceramic", "hull_charcoal", "hull_titan"
ORANGE, ICE, FRAME, CAP = "hull_enamel", "hull_arc", "hull_alloy", "hull_cap"


def skin(name, kind):
    # Each unlatched panel has its own mounting shoe, folded lip, face plate
    # and two orange keyed clips. Nothing reaches into a neighbouring cell.
    shell = "cover_" + kind
    parts = [part(0, 0, 0, 16, 1.25, 16, INK, down="hull_louvre"),
             part(0, 1.25, 0, 16, 2.25, 16, FRAME),
             tile(.5, 2.25, .5, 15.5, 13.5, 15.5, shell),
             part(0, 13.5, 0, 16, 15.25, 16, WHITE),
             part(0, 15.25, 0, 16, 16, 16, GREY, up=CAP)]
    wrap(parts, 1.5, 12, 0, 14.5, 13.5, .5, ORANGE)
    for x in (1, 13):
        wrap(parts, x, 3, 0, x+2, 12, .5, IVORY if kind != "dyson" else GREY)
    machined(name, parts, shell)


def ports():
    # Commissioned sockets latch in the four free corner channels of each
    # frame. Keep every component behind the connection plane.
    clips = []
    for x in (.0625, 15):
        for z in (.0625, 15):
            for low, high, coat, glow in ((1.25, 3.5, FRAME, 0), (3.5, 5, ORANGE, 0),
                                         (5, 11, ICE, 9), (11, 13, INK, 0), (13, 14.75, WHITE, 0)):
                clips.append(part(x, low, z, x+.9375, high, z+.9375, coat, glow))
    machined("socket_clips", clips, IVORY)
    names = ("energy_hatch", "plant_power_inlet", "grid_power_inlet", "transit_power_inlet", "generator_bus",
             "input_bus", "output_bus", "liquid_inlet", "liquid_outlet", "gas_inlet", "gas_outlet",
             "item_hatch", "service_panel")
    for index, name in enumerate(names):
        # The same fitting can be connected from any side. The whole socket
        # decal, including its flow arrow, also appears on the top and underside.
        frame = [part(0, 0, 0, 16, 1.25, 16, INK, down="decal"),
                 part(0, 14.75, 0, 16, 16, 16, IVORY, up="decal"),
                 tile(1, 1.25, 1, 15, 14.75, 15, "decal")]
        if index < 5:
            wrap(frame, 2, 13.5, 0, 14, 14.75, 1, ORANGE)
            for x in (1, 13.5):
                wrap(frame, x, 2, .25, x+1.5, 13.5, 1, WHITE)
                wrap(frame, x, 5, 0, x+1.5, 10, .25, FRAME)
        elif 7 <= index <= 10:
            for y in (1.25, 13.5):
                wrap(frame, 4, y, 0, 12, y+1.25, 1, ORANGE if y > 10 else FRAME)
            for x in (1, 13.5):
                wrap(frame, x, 4, 0, x+1.5, 12, 1, WHITE)
        else:
            for x in (1, 13.5):
                wrap(frame, x, 1.25, .25, x+1.5, 14.75, 1, WHITE)
            if name == "service_panel":
                wrap(frame, 5, 5, 0, 11, 6, 1, ORANGE)
            else:
                wrap(frame, 3, 13, 0, 13, 14.75, 1, ORANGE)
                wrap(frame, 3, 1.25, .5, 13, 2.5, 1, FRAME)
        machined(name, frame, "decal", decal=textured("port_" + name))


def depots():
    """Warehouse drawer banks and a top-loading field crate. All sides are usable."""
    common = dict(paint=ALLOYS["amber"], snow=ALLOYS["shell"],
                  rail=ALLOYS["alloy"], rotor="sencly:block/warehouse_bottom",
                  lid="sencly:block/warehouse_top", seal=ALLOYS["lamp"])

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
    for name, column, core, cap in [
        ("load_beam", IVORY, "hull_fin", CAP), ("lift_shaft", WHITE, "hull_guide", CAP),
        ("freight_trunk", GREY, "belt_rubber", "apron"), ("power_spine", WHITE, "tube_2", "hull_guide"),
        ("silo_brace", IVORY, "hull_panel", CAP), ("keel_clamp", GREY, "hull_filter", "hull_lock"),
        ("work_cell", WHITE, "cover_cell", CAP),
    ]:
        parts = [part(0, 0, 0, 16, 1.5, 16, INK, down="hull_louvre"),
                 part(0, 1.5, 0, 16, 2.5, 16, FRAME),
                 part(0, 13, 0, 16, 14.5, 16, ORANGE),
                 part(0, 14.5, 0, 16, 16, 16, IVORY, up=cap),
                 tile(2, 2.5, 2, 14, 13, 14, core)]
        for x in (0, 14):
            for z in (0, 14):
                parts.append(part(x, 2.5, z, x+2, 13, z+2, column))
        if name in ("load_beam", "keel_clamp", "silo_brace"):
            for x in (2, 12.5):
                wrap(parts, x, 2.5, 0, x+1.5, 13, 2, IVORY)
            if name == "silo_brace":
                wrap(parts, 3.5, 6, .5, 12.5, 9, 2, FRAME)
                wrap(parts, 6, 6.5, 0, 10, 8.5, .5, ORANGE)
            elif name == "keel_clamp":
                for y in (2.5, 10.5):
                    wrap(parts, 3.5, y, .25, 12.5, y+2.5, 2, WHITE)
        else:
            for x in (2, 12.5):
                wrap(parts, x, 2.5, .5, x+1.5, 13, 2, IVORY)
            if name == "freight_trunk":
                for y in (4, 7, 10):
                    wrap(parts, 3.5, y, 1, 12.5, y+1.5, 2, GREY)
        machined(name, parts, core)

    pipes("pipe_rack", 3, GREY)
    pipes("cooling_loop", 4, "hull_marine")
    for name in ("field_coil", "induction_coil", "phase_coil"):
        phase = name == "phase_coil"
        parts = [part(0, 0, 0, 16, 2, 16, INK, down=CAP),
                 part(0, 2, 0, 16, 3, 16, ORANGE),
                 part(1.5, 3, 1.5, 14.5, 13, 14.5, "hull_guide" if phase else "hull_winding"),
                 part(0, 13, 0, 16, 16, 16, WHITE, up="hull_lens" if phase else CAP)]
        for x in (1.5, 11.5):
            wrap(parts, x, 3, 0, x+3, 13, 1.5, IVORY)
        for y in ((4, 7.5, 11) if name == "field_coil" else (5, 10)):
            wrap(parts, 4.5, y, .5, 11.5, y+1, 1.5, "hull_bronze" if phase else GREY)
        machined(name, parts, IVORY)

    for name, vanes, grille in [
        ("exhaust_duct", (4, 10), "hull_louvre"), ("silencer", (3, 6, 9, 12), "hull_filter"),
        ("clean_filter", (4, 7.5, 11), "perforated")
    ]:
        fins = [part(0, 0, 0, 16, 2, 16, INK, down=grille),
                tile(1.5, 2, 1.5, 14.5, 13.5, 14.5, grille),
                part(0, 13.5, 0, 16, 14.5, 16, ORANGE),
                part(0, 14.5, 0, 16, 16, 16, WHITE, up=grille)]
        for y in vanes:
            wrap(fins, 1.5, y, 0, 14.5, y+1.25, 1.5, WHITE if name != "exhaust_duct" else GREY)
        machined(name, fins, grille)

    machined("berth_deck", [part(0, 0, 0, 16, 2, 16, INK, down="hull_tread"),
                             part(.25, 2, .25, 15.75, 10, 15.75, "hull_louvre"),
                             part(0, 10, 0, 16, 12, 16, ORANGE),
                             part(0, 12, 0, 16, 16, 16, IVORY, up="apron")], "apron")
    machined("guidance_beacon", [part(0, 0, 0, 16, 2, 16, INK),
                                  part(0, 2, 0, 16, 7, 16, WHITE),
                                  part(0, 7, 0, 16, 9, 16, ORANGE),
                                  part(1, 9, 1, 15, 14, 15, ICE, 12),
                                  part(0, 14, 0, 16, 16, 16, GREY, up="hull_lens")], ICE)
    tray = [part(0, 0, 0, 16, 2, 16, INK), part(0, 2, 0, 16, 3, 16, ORANGE),
            part(0, 14, 0, 16, 16, 16, WHITE, up="perforated")]
    for y, high in ((3, 5), (7, 10), (12, 14)):
        tray.append(part(3, y, 3, 13, high, 13, "hull_fin"))
    for y in (5, 10):
        tray.append(part(.5, y, .5, 15.5, y+2, 15.5, IVORY, up="perforated"))
    machined("reaction_tray", tray, IVORY)

    throat = [part(0, 0, 0, 16, 2, 16, "carbon"),
              tile(1, 2, 1, 15, 13, 15, "hatch"),
              part(0, 13, 0, 16, 14, 16, "safety"),
              part(0, 14, 0, 16, 16, 16, "titan", up="mark")]
    for x in (1, 13):
        wrap(throat, x, 2, 0, x+2, 13, 1, "shell")
    machined("handoff", throat)
    for path in sorted((SOURCE/"models/item").glob("pallet_*.json")):
        n = path.stem.removeprefix("pallet_")
        root = SOURCE if n == "research_glass" else ASSET
        unit = json.loads((root/"models/block"/(n+".json")).read_text(encoding="utf-8"))
        case = [part(0, 0, 0, 16, 2, 16, "carbon"), part(1, 2, 1, 15, 15, 15, "payload")]
        for x in (3, 11):
            case.append(part(x, 1, .5, x+2, 16, 15.5, "amber"))
        model(path.stem, case, payload=unit["textures"].get("particle", unit["textures"].get("all", "sencly:block/shell")))


def optics_and_rails():
    lenses = [part(1.5, 1.5, 1.5, 14.5, 14.5, 14.5, INK),
              part(0, 0, 0, 16, 1.5, 16, FRAME, down=CAP),
              part(0, 14.5, 0, 16, 16, 16, WHITE, up="hull_lens")]
    wrap(lenses, 1.5, 1.5, .5, 14.5, 14.5, 1.5, IVORY, "hull_lens")
    for x in (0, 14.5):
        for z in (0, 14.5):
            lenses.append(part(x, 1.5, z, x+1.5, 14.5, z+1.5, WHITE))
    machined("focus_array", lenses, "hull_lens")
    mirror = [part(2, 0, 2, 14, 2, 14, INK), part(4, 2, 4, 12, 6, 12, GREY),
              part(1, 6, 1, 15, 8, 15, ORANGE), part(0, 8, 0, 16, 10, 16, WHITE),
              tile(1, 10, 1, 15, 15, 15, INK, up="hull_mirror")]
    for x in (0, 15):
        mirror.append(part(x, 10, 0, x+1, 16, 16, WHITE))
        mirror.append(part(1, 10, x, 15, 16, x+1, GREY))
    machined("receiver_mirror", mirror, "hull_mirror")

    for name in ("line_rail", "ejector_rail"):
        magnetic = name == "ejector_rail"
        rails = [part(0, 0, 0, 16, 2, 16, INK, down="hull_tread"),
                 part(0, 2, 0, 16, 5, 16, WHITE), part(0, 5, 0, 16, 6, 16, ORANGE),
                 part(5, 6, 0, 11, 7, 16, "hull_guide" if magnetic else "hull_fin")]
        for x in (0, 11):
            rails.extend([part(x, 6, 0, x+5, 10, 16, FRAME),
                          part(x+.5, 10, 0, x+4.5, 12, 16, ORANGE if magnetic else GREY),
                          part(x, 12, 0, x+5, 14, 16, WHITE),
                          part(x+1, 14, 0, x+4, 15, 16, ICE if magnetic else FRAME)])
        machined(name, rails, IVORY)
    arm = [part(1, 0, 1, 15, 2, 15, INK, down=CAP),
           part(2, 2, 2, 14, 4, 14, IVORY), part(3, 4, 3, 13, 6, 13, ORANGE),
           part(4, 6, 6, 12, 12, 11, WHITE), part(6, 7, 5, 10, 11, 6, "hull_guide"),
           part(3, 12, 4, 13, 15, 12, FRAME), part(4, 15, 4, 12, 16, 11, WHITE)]
    for x in (3, 10):
        arm.extend([part(x, 11, 1, x+3, 15, 4, ORANGE), part(x, 9, 1, x+3, 11, 3, INK)])
    machined("line_arm", arm, WHITE)


def liquids():
    for name, index in (("fluid", 0), ("gas", 1)):
        sleeve = "tube_" + str(index)
        accent = "aqua" if not index else "violet"
        collar = "alloy" if not index else "shell"
        stem = name + "_pipe"
        hub = [part(4, 4, 4, 12, 6, 12, "carbon", down=accent),
               part(4, 6, 4, 12, 10, 12, accent),
               part(4, 10, 4, 12, 12, 12, "carbon", up=accent)]
        arm = [part(5, 5, 0, 11, 11, 1, sleeve), part(4.5, 4.5, 1, 11.5, 11.5, 2, collar),
               part(5, 5, 2, 11, 11, 4, sleeve)]
        machined(stem, hub, sleeve)
        machined(stem+"_arm", arm, sleeve)
        machined(stem+"_inventory", hub+arm+[part(5, 5, 12, 11, 11, 14, sleeve),
                                              part(4.5, 4.5, 14, 11.5, 11.5, 15, collar),
                                              part(5, 5, 15, 11, 11, 16, sleeve)], sleeve)
        put("models/item/"+stem, {"parent": "sencly:block/"+stem+"_inventory"})
        tank = [part(0, 0, 0, 16, 2, 16, "carbon", down="port"), part(0, 14, 0, 16, 16, 16, collar, up="port")]
        if index:
            for x in (1, 8.5):
                for z in (1, 8.5):
                    tank.append(tile(x, 2, z, x+6.5, 14, z+6.5, "tube_1"))
            for y in (4, 11):
                wrap(tank, 1, y, .25, 15, y+1, 1, "alloy")
        else:
            tank.append(tile(1, 2, 1, 15, 14, 15, "level"))
            for x in (1, 14):
                wrap(tank, x, 2, 0, x+1, 14, 1, collar)
        machined("gas_holder" if index else "fluid_tank", tank, sleeve, port=textured("fluid_port"),
                 level=textured("fluid_tank_detail"))
        pump = [part(0, 0, 0, 16, 2, 16, "carbon"),
                tile(1, 2, 2, 15, 14, 14, "rib", west="panel_chem", east="panel_chem"),
                tile(2, 2, 0, 14, 14, 2, "titan", north="exit"),
                tile(2, 2, 14, 14, 14, 16, "titan", south="entry"),
                tile(1, 14, 1, 15, 16, 15, "shell", up="arrow")]
        for x in (0, 15):
            for z in (2, 12):
                pump.append(part(x, 3, z, x+1, 13, z+2, accent))
        port = "port_"+("gas" if index else "liquid")
        machined(name+"_pump", pump, sleeve, exit=textured(port+"_outlet"), entry=textured(port+"_inlet"),
                 arrow=textured("fluid_arrow"))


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


def console_paint():
    # Keep the actual display, fault overlays, animation pivot and lock volumes.
    # Refinish just the industrial controllers and their deployed locking arms.
    palette = {k: paint("enamel") for k in ("amber", "gold", "blue", "brass", "safety", "mint", "aqua", "violet")}
    palette.update(shell=paint("porcelain"), carbon=paint("charcoal"), titan=paint("alloy"), lamp=paint("arc"),
                   alloy=paint("titan"), tube_0=paint("guide"), tube_1=paint("enamel"),
                   rib=paint("fin"), winding=paint("winding"), louver=paint("louvre"),
                   climb=paint("filter"), perforated=paint("filter"))
    for kind in ("machine", "logistics", "chem", "thermal", "clean", "dyson"):
        palette["lid_"+kind] = paint("cap")
        if kind != "dyson":
            palette["panel_"+kind] = paint("cover_"+kind)
    return palette


def chassis(name, family, accent):
    """Shared 2-unit service recess. Only glass, lock bars and lamps are state layers."""
    science = name in ("matrix_lab", "lithography_array", "sequencer")
    wet = family in ("column", "manifold", "drum") and not science
    dock = family in ("dock", "terminal")
    skin = ("clean" if science else "chem" if wet else "thermal" if family == "kiln" else
            "logistics" if dock else "dyson" if family == "ring" else "machine")
    billet = "winding" if family in ("kiln", "ring") else "safety" if dock else accent
    grille = "perforated" if wet or science else "louver"
    core = [
        part(0, 0, 0, 16, 1.5, 16, "carbon", down="perforated"),
        part(.5, 1.5, .5, 15.5, 2.25, 15.5, accent),
        tile(.25, 2.25, .5, 15.75, 4.5, 15.5, "titan", north=grille, south=grille),
        part(0, 4.5, .25, 16, 5, 15.75, "alloy"),
        # Shadow well, inset screen and cast surround. The idle plate recedes behind
        # the screen when active. All status geometry is in the first 1.5 units.
        part(3.5, 5, 1.5, 12.5, 13.5, 4, "carbon"),
        tile(4.5, 6.5, 1.375, 11.5, 12.5, 1.5, "display_0", sides=("north",)),
        part(4, 12.5, .5, 12, 13.5, 1.5, "shell"),
        part(4, 5, .75, 12, 6.5, 1.5, "titan"),
        tile(4.75, 5.25, .6875, 11.25, 6.25, .75, "state_0", sides=("north",)),
        tile(4, 5, 4, 12, 13.5, 15, "rib", south="panel_"+skin),
        tile(.5, 13.5, 1, 15.5, 15, 15.5, "shell", up="lid_"+skin),
    ]
    for x in (0, 12.5):
        core.extend([part(x, 5, 1, x+3.5, 13.5, 4, "shell"),
                     part(x+.5, 6, .75, x+3, 12.75, 1, "titan", north=billet),
                     part(x+.5, 2.25, 0, x+3, 4.5, .5, "shell")])
    if science:
        # The laboratory is a light well between two folded optical spines.
        for x in (.5, 12):
            core.extend([tile(x, 5, 4, x+3.5, 13.5, 15, "panel_clean"),
                         part(x+.5, 15, 2, x+3, 16, 14 if name in AUXILIARY else 8.5, "titan", up="tube_0")])
        if name == "matrix_lab":
            core.extend([tile(4.25, 15, 4.5, 11.75, 15.5, 12, "titan", up="lid_clean"),
                         part(6, 15.5, 6.25, 10, 16, 10.25, "aqua", up="lamp")])
    elif family in ("column", "manifold"):
        count = 2 if family == "column" else 3
        for x in (.5, 12):
            for i in range(count):
                z = 4.5+i*(10/count)
                core.append(tile(x, 5, z, x+3.5, 13.5, z+10/count-.25,
                                 "tube_1" if i == 1 and count == 3 else "tube_0"))
        for x in (0, 15.5):
            for y in (6, 11):
                core.append(part(x, y, 4.5, x+.5, y+1, 14.25, "shell"))
        core.append(part(10, 15, 3, 13, 16, 14, "tube_0", up="tube_0"))
    elif family in ("kiln", "rack", "ring"):
        for x in (.5, 12):
            core.append(tile(x, 5, 4, x+3.5, 13.5, 15, "panel_"+skin, south=grille))
        for x in (0, 15.5):
            for y in (5.5, 8.75, 12):
                core.append(part(x, y, 5, x+.5, y+1.25, 14, billet))
        if family == "ring":
            for z in (2, 13.5):
                core.append(part(2, 15, z, 14, 16, z+1.25, "winding"))
        else:
            core.append(tile(9, 15, 4, 14.5, 16, 14, "titan", up=grille))
    elif family == "drum":
        for x in (.25, 12):
            for j, mat in enumerate(("alloy", "perforated", accent)):
                core.append(part(x, 5, (4, 6, 12)[j], x+3.75, 13.5, (6, 12, 15)[j], mat))
        core.append(part(10, 15, 4, 13, 16, 14, "alloy"))
    elif dock:
        for x in (.5, 12):
            core.append(tile(x, 5, 4, x+3.5, 13.5, 15, "panel_logistics", south="climb"))
        for x in (1, 12):
            core.append(part(x, 15, 1.25, x+3, 16, 14 if name in AUXILIARY else 8.5, "titan", up=accent))
        if family == "terminal":
            core.extend([part(4, 15, 1.25, 12, 16, 3, "safety"),
                         tile(3, 5, 15, 13, 13.5, 16, "titan", south="climb")])
    else:
        for x in (.5, 12):
            core.extend([part(x, 5, 4, x+3.5, 8, 15, "titan"),
                         tile(x, 8, 4.5, x+3.5, 12, 14.5, "winding"),
                         part(x, 12, 4, x+3.5, 13.5, 15, "alloy")])
        core.append(part(1, 15, 2, 15, 16, 5, "safety"))
    if name not in AUXILIARY:
        # Bearing below FactoryMotion's moving vanes, centered at (4.8, 11).
        core.append(tile(2.5, 15, 8.5, 7.25, 16, 13.5, "carbon", up="perforated"))
    return core


def layer(path, **conditions):
    return [{"when": {"facing": face, **conditions},
             "apply": {"model": "sencly:block/"+path, "y": i*90}} for i, face in enumerate(FACES)]


def instrument(status, tint, strength, suffix=""):
    stem = "instrument_"+status+suffix
    glass = "display_"+status+suffix
    ALLOYS[glass] = textured(glass)
    strip = "state_"+tint
    overlay = [
        tile(4.5, 6.5, 1.25, 11.5, 12.5, 1.375, glass, strength, ("north",)),
        tile(4.75, 5.25, .625, 11.25, 6.25, .6875, strip, strength, ("north",)),
        # The upper light pipe can also be seen at grazing angles and from above.
        tile(5, 13.5, .25, 11, 14.75, 1, strip, strength, ("up", "north", "east", "west")),
    ]
    model(stem, overlay)


def loose_alarm(status, strength):
    # Keep the job glyph exposed until the clamps deploy. Both the signal
    # colour and the pause/cross shape survive on a separate top telltale.
    strip, display = "state_"+status, "display_"+status
    north = ("north",)
    parts = [tile(4.75, 5.25, .625, 11.25, 6.25, .6875, strip, strength, north),
             tile(7, 12.625, .25, 9, 14.625, .5, display, strength, north)]
    for x in (4.75, 9.25):
        parts.append(tile(x, 13.5, .25, x+2, 14.75, 1, strip, strength, ("north", "up")))
    model("instrument_loose_"+status, parts)


def locks(style):
    """Clamps deploy forward from the jamb. The window and its pilot stay unobstructed."""
    hardware = []
    for x in (.25, 12.75):
        if style == "flow":
            hardware += [part(x, 5, 0, x+3, 6.75, .75, "alloy"),
                         tile(x+.25, 6.75, .125, x+2.75, 12.5, .75, "tube_0"),
                         part(x, 12.5, 0, x+3, 14.5, .75, "shell")]
        elif style == "heat":
            hardware.append(part(x, 5, .25, x+3, 13, .75, "carbon", north="winding"))
            for y in (5, 8.5, 12):
                hardware.append(part(x, y, 0, x+3, y+1, .25, "alloy"))
        elif style == "route":
            hardware += [part(x, 5, 0, x+3, 8, .75, "titan", north="safety"),
                         part(x+.375, 8, .125, x+2.625, 13, .75, "shell"),
                         part(x, 13, 0, x+3, 15, .75, "amber")]
        elif style == "lab":
            hardware += [part(x, 5, .25, x+3, 12.75, .75, "shell"),
                         part(x+.875, 6, 0, x+2.125, 12.75, .25, "aqua"),
                         part(x, 12.75, 0, x+3, 15, 1, "shell")]
        else:
            hardware += [part(x, 5, 0, x+3, 6, 1, "alloy"),
                         part(x, 6, .125, x+3, 12.75, .75, "shell"),
                         part(x+.75, 7, 0, x+2.25, 12, .125, "titan", north="rib"),
                         part(x, 12.75, 0, x+3, 15, 1, "titan")]
    if style in ("route", "heat"):
        hardware.append(part(3.25, 14.75, 0, 12.75, 15.5, 1, "safety" if style == "route" else "brass"))
    else:
        for x in (3.25, 11.5):
            hardware.append(part(x, 13.5, 0, x+1.25, 15, 1, "shell"))
    machined("controller_seal" + ("_"+style if style else ""), hardware, **console_paint())


def consoles():
    for status, strength in (("1", 0), ("2", 7), ("3", 9), ("4", 15), ("heat", 15)):
        instrument(status, status, strength)
    loose_alarm("2", 7)
    loose_alarm("3", 9)
    instrument("heat", "1", 0, "_idle")
    for kind in ("flow", "route", "power", "lab"):
        instrument(kind, "heat" if kind in ("route", "power") else "4", 15)
        instrument(kind, "1", 0, "_idle")
    for kind in ("", "heat", "flow", "lab", "route"):
        locks(kind)
    for name, (family, accent) in LINES.items():
        materials = {} if name in BASIC else console_paint() | {"display_0": paint("badge_"+name)}
        machined(name, chassis(name, family, accent), **materials)
        if name in ("matrix_lab", "lithography_array", "sequencer"):
            kind = "lab"
        elif family in ("column", "drum", "manifold"):
            kind = "flow"
        elif family in ("dock", "terminal"):
            kind = "route"
        elif family == "ring":
            kind = "power"
        else:
            kind = "heat" if family == "kiln" else "4"
        standby = "instrument_1" if kind == "4" else "instrument_"+kind+"_idle"
        stack = layer(name)
        if name not in BASIC:
            lock = "" if kind in ("power", "4") else "_"+kind
            stack += layer("controller_seal"+lock, formed="true")
        stack += layer("instrument_"+kind, working="true")
        if name in AUXILIARY:
            stack += layer(standby, working="false", formed="true")
        else:
            for flag, status in (("1", "2"), ("2", "3")):
                gate = {} if name in BASIC else {"formed": "true"}
                stack += layer("instrument_"+status, working="false", signal=flag, **gate)
                if name not in BASIC:
                    stack += layer("instrument_loose_"+status, working="false", signal=flag, formed="false")
            stack += layer(standby, working="false", signal="0",
                           **({} if name in BASIC else {"formed": "true"}))
        put("blockstates/"+name, {"multipart": stack})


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


def generate(destination):
    global ASSET
    if destination.resolve().is_relative_to(SOURCE.resolve()):
        raise ValueError("Pass a staging directory to generate(); use generate.py --write to publish")
    ASSET = destination
    metal_skins()
    deposits()
    industrial_palette()
    for name, kind in (("machine_casing", "machine"), ("logistics_casing", "logistics"),
                       ("chem_casing", "chem"), ("dyson_casing", "dyson"),
                       ("clean_casing", "clean"), ("refractory_lining", "thermal")):
        skin(name, kind)
    optics_and_rails()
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
        machined(name, bank(band))
    for mode, name in enumerate(("transformer", "gas_turbine", "combined_cycle", "stellar_generator")):
        switch(name, lambda on: generator(on, mode))
