"""Industrial workcells. Each faceplate shows the tool in the housing, also with the power off."""
import factory_models as fm
from factory_models import part, tile
from working_overlays import animation

# Controller, service lock, shell, shoulder or upper tool, trim, pixel engraving (11x11).
# A pair of hinges on a controller folds out when its hall is complete.
HALLS = {
    "casting_line": ("heat", "thermal", "belts", "gold", "3fe/202/104/0f8/020/020/42f/501/7ff/000/2aa"),
    "roller_mill": ("", "machine", "belts", "brass", "020/070/020/000/18c/252/294/252/18c/050/104"),
    "tunnel_kiln": ("heat", "thermal", "arch", "amber", "0f8/104/202/471/451/441/441/7ff/000/222/7ff"),
    "sorting_gallery": ("", "machine", "drum", "amber", "3fe/202/2da/2da/202/3fe/104/088/070/020/020"),
    "electrolysis_hall": ("flow", "chem", "bars", "aqua", "088/1dc/088/000/2aa/2aa/2aa/202/3fe/000/088"),
    "sequencing_line": ("lab", "clean", "rails", "blue", "700/500/77e/012/012/0fe/090/090/0be/002/00e"),
    "press_train": ("route", "machine", "ram", "amber", "7ff/104/104/1fc/1fc/020/070/020/000/3fe/7ff"),
    "vacuum_battery": ("heat", "thermal", "kiln", "brass", "020/030/070/0e4/0ee/1df/1bb/1b1/0c6/07c/038"),
    "well_cluster": ("flow", "chem", "column", "gold", "020/020/050/050/088/104/142/142/122/084/078"),
    "service_hangar": ("lab", "clean", "arch", "aqua", "10a/111/191/0fe/038/070/0e0/1c0/380/280/380"),
    "assembly_hall": ("route", "logistics", "belts", "violet", "3de/252/252/3de/000/3de/252/252/3de/000/3ff"),
}
CELLS = {
    "casting_pot": ("heat", "thermal", "bath", "amber", "300/1c0/07c/046/07c/00c/206/202/104/1fc/000"),
    "drum_washer": ("flow", "chem", "drum", "aqua", "0f8/104/222/252/28a/222/104/0f8/000/111/2aa"),
    "bench_reactor": ("flow", "chem", "manifold", "mint", "0f8/050/050/050/088/104/202/3fe/7bf/777/3fe"),
    "bench_still": ("flow", "chem", "column", "brass", "078/048/04e/048/078/048/0cc/084/1fe/102/1fe"),
    "pressure_kettle": ("flow", "chem", "gauge", "blue", "0f8/104/202/402/416/428/620/400/000/1fc/0f8"),
    "arc_crucible": ("heat", "thermal", "kiln", "amber", "030/060/0c0/1fe/00c/018/030/222/222/104/0f8"),
    "precision_cell": ("", "machine", "rails", "brass", "747/401/455/1fc/151/151/151/1fc/010/401/747"),
    "induction_pot": ("heat", "thermal", "ring", "brass", "222/222/0f8/104/1fc/104/1fc/104/1fc/020/020"),
    "mask_writer": ("lab", "clean", "scope", "blue", "1fc/088/070/020/020/0a8/124/222/000/3fe/1fc"),
    "orbital_bench": ("route", "logistics", "arch", "violet", "1fc/104/104/1fc/020/020/088/104/202/088/3fe"),
    "heavy_fixture": ("route", "dyson", "ram", "brass", "7ff/401/5fd/529/529/070/222/3fe/202/3fe/401"),
    "expedition_dock": ("route", "logistics", "arch", "blue", "020/070/070/0f8/1fc/1dc/36e/623/541/422/7ff"),
    "pulse_fusion": ("heat", "dyson", "ring", "gold", "020/1fc/202/555/471/7ff/471/555/202/1fc/020"),
    "leach_vat": ("flow", "chem", "bath", "mint", "030/060/060/030/000/401/511/6ab/555/401/7ff"),
    "crystal_puller": ("lab", "clean", "crystal", "aqua", "020/070/0a8/124/222/1fc/124/0a8/070/020/020"),
    "carbon_depositor": ("heat", "thermal", "bars", "gold", "088/154/222/222/154/088/154/222/222/154/088"),
    "reflux_skid": ("flow", "chem", "reflux", "aqua", "078/084/102/211/111/091/011/212/102/084/078"),
    "cryo_cavity": ("lab", "clean", "ring", "aqua", "020/222/124/0a8/070/7ff/070/0a8/124/222/020"),
    "flux_winder": ("", "dyson", "winder", "violet", "38e/28a/28a/38e/28a/28a/28a/292/222/104/0f8"),
    "composite_loom": ("route", "logistics", "loom", "blue", "222/115/088/155/222/511/088/155/222/511/088"),
}
DEVICES = HALLS | CELLS


def face(name, glyph, trim):
    rows = [int(row, 16) for row in glyph.split("/")]
    assert len(rows) == 11 and max(rows) < 2048
    warm = trim in ("amber", "brass", "gold")
    bright, low = ((0xffd469, 0xb05218) if warm else (0x79f5fa, 0x117c97))
    # A cold, unlit engraving is still identifiable while the line waits for inputs.
    idle = {
        "blue": (0x9cc6eb, 0x6489b1), "violet": (0xc7afe6, 0x927db1),
        "mint": (0x91d4bf, 0x599686), "brass": (0xe5c791, 0xa78654),
    }.get(trim, (0xe6ae78, 0xab6942) if warm else (0x94cddd, 0x5b95a2))
    if trim == "violet":
        bright, low = 0xdda5ff, 0x9755e9

    def pixel(x, y, frame, live):
        if min(x, y, 31-x, 31-y) < 2:
            return 0x030a10
        if (x in (2, 29) and 3 <= y < 29) or (y in (2, 29) and 3 <= x < 29):
            return 0x385062 if live else 0x203540
        if x in (3, 4, 27, 28) and y in (3, 4, 27, 28):
            return bright if live else 0x8b9b9a
        if 5 <= x < 27 and 5 <= y < 27:
            cell = (y-5)//2
            if rows[cell] & (1 << (10-(x-5)//2)):
                if not live:
                    return idle[0 if y % 2 else 1]
                return 0xfaffff if (cell - 2*frame) % 12 < 2 else bright
            if live and cell == frame*2:
                return 0x462616 if warm else 0x103b4c
        if x == 3 and 10 <= y <= 21:
            return low if live and y > 20-2*frame else 0x24374a
        return 0x0a1c26 if y % 4 else 0x0e2530

    for active in (False, True):
        key = "dial_" + name + ("_running" if active else "")
        fm.ALLOYS[key] = "sencly:block/" + key
        animation(key, 6 if active else 1, 3, lambda x, y, frame: pixel(x, y, frame, active))


def side_tool(tool, skin, trim, right):
    """One guarded tool in a 3.5 px bay. Its working face stays legible with the dial hidden."""
    pieces = []

    def shape(x, y, z, a, b, c, metal, **faces):
        if right:
            x, a = 16-a, 16-x
        pieces.append(tile(x, y, z, a, b, c, metal, **faces))

    def cover(x, y, z, a, b, c, material):
        shape(x, y, z, a, b, c, "titan", **{"east" if right else "west": material})

    accent = "tube_2" if trim == "blue" else trim
    shell = "panel_" + skin
    # Structural inner cheek behind all housings and the two feet in front of the drive.
    shape(2.75, 4.5, 1.5, 3.5, 13.5, 15, "carbon")
    shape(.5, 1.5, 0, 3, 3.75, .5, "alloy")
    if tool in ("ring", "winder", "drum"):
        # Octagonal drum, raised end flange and square axle. The broad band belongs to the rotor.
        band = "perforated" if tool == "drum" else "winding" if skin != "clean" else "tube_0"
        shape(.75, 6, 4, 2.75, 12, 14.5, band)
        for lo, hi in ((4.5, 6), (12, 13.5)):
            shape(.75, lo, 5.5, 2.75, hi, 13, "shell")
        cover(.25, 6.5, 5.25, .75, 11.5, 13.25, shell)
        cover(.25, 5.25, 6.5, .75, 6.5, 12, accent)
        cover(.25, 11.5, 6.5, .75, 12.75, 12, accent)
        cover(0, 7.5, 7.5, .25, 10.5, 11, "hatch" if tool == "drum" else accent)
        for lo, hi in ((4.5, 7.25), (10.75, 13.5)):
            shape(.25, lo, .5, 2.75, hi, 4, "shell", north="rib")
        shape(.75, 7.25, 1, 2.75, 10.75, 4, "titan", north=accent)
        shape(.5, 13.5, 5, 2, 14.5, 13, "titan", up=accent)
    elif tool in ("column", "reflux", "manifold", "gauge", "bath") and skin == "chem":
        # Separated inlet and outlet risers. A split column has its return pipe on the rear shoulder.
        pipes = (("tube_0", "winding") if tool == "column" else
                 ("tube_1", "tube_0") if tool == "reflux" else ("tube_0", "panel_chem"))
        shape(.25, 4.5, 1, 2.75, 6, 15, "titan", north="louver")
        shape(.5, 6, .7, 2.75, 12, 3.75, "shell", north=accent)
        shape(.25, 12, 1, 2.75, 13.5, 15, "shell")
        for i, (z, end) in enumerate(((4.25, 8.75), (9.75, 14.5))):
            cover(.5, 6, z, 2.75, 12, end, pipes[i])
            shape(0, 7.25+2*i, z, .5, 8.25+2*i, end, "alloy")
            height = 16 if tool in ("column", "reflux") and (i == 1 or tool == "column") else 14.5
            shape(.25, 13.5, z, 2, height, end, "titan", up="louver")
        if tool in ("bath", "gauge"):
            shape(0, 7.75, 0, 2.75, 10.5, .7, "alloy", north="hatch")
        else:
            shape(.25, 6, .25, 2.5, 7, .7, "titan")
            shape(.25, 11, .25, 2.5, 12, .7, "titan")
    elif skin == "thermal":
        # Broad ceramic bands retain the heating jacket. The vented cheeks are recessed.
        shape(.75, 4.5, 4, 2.75, 13.5, 15, "winding")
        for lo, hi in ((4.5, 6), (8.25, 9.5), (12, 13.5)):
            shape(0, lo, 3.75, .75, hi, 15.25, "titan")
        shape(.75, 4.5, 1.25, 2.75, 13.5, 4, "carbon", north="winding")
        for lo in (4.5, 10.75):
            shape(.25, lo, .25, 2.75, lo+2.75, 1.25, "shell", north="louver")
        shape(.25, 7.25, .75, 2.75, 10.75, 1.25, "alloy", north=accent)
        shape(.5, 13.5, 6, 2, 16, 13.5, "carbon", up="perforated")
    elif tool in ("crystal", "scope"):
        # White optical enclosure around a recessed aperture and a narrow sapphire reference pane.
        shape(.25, 4.5, 1, 2.75, 6.75, 15, "shell")
        shape(.25, 11.25, 1, 2.75, 13.5, 15, "shell")
        shape(.75, 6.75, 2, 2.75, 11.25, 14, "carbon", north="tube_0")
        cover(.25, 7.25, 5, .75, 10.75, 12.5, "tube_0" if tool == "crystal" else "panel_clean")
        for z in (4.25, 12.5):
            shape(0, 6.75, z, .75, 11.25, z+.75, "alloy")
        shape(.5, 7.5, .5, 2.75, 10.5, 2, "titan", north=accent)
        shape(.25, 13.5, 7.5, 2, 15.5, 14, "shell", up="rib")
    else:
        # Open portal frames and running rails on the fabrication tooling.
        shape(1.25, 4.5, 1, 2.75, 13.5, 15, "titan", north="climb")
        cover(.75, 6, 3.75, 1.25, 12, 13.5, shell)
        for z in (1, 13.5):
            shape(0, 4.5, z, 1.25, 13.5, z+1.5, "shell")
        shape(0, 5, 0, 2.75, 7.25, 1, "carbon", north="safety")
        shape(0, 11.5, 0, 2.75, 13.5, 1, "shell", north=accent)
        for lo in ((6.5, 8.5, 10.5) if tool == "loom" else (7.25, 10.25)):
            shape(0, lo, 3, .75, lo+1, 13.25, "alloy" if tool == "ram" else accent)
        shape(.25, 13.5, 1, 2, 15.5, 15, "titan", up="belt_rubber" if tool == "loom" else "rib")
    return pieces


def housing(name, skin, tool, trim):
    # A standard 7 x 6 instrument fits the plant's input, low-power and service overlays.
    hall = name in HALLS
    panels = "panel_" + skin
    parts = [
        part(0, 0, 0, 16, 1.5, 16, "carbon", down="perforated"),
        tile(.5, 1.5, .5, 15.5, 3.75, 15.5, "titan", north="louver", south="perforated"),
        part(0, 3.75, .25, 16, 4.5, 15.75, trim),
        tile(3.5, 4.5, 4, 12.5, 13.5, 15, "rib", south=panels),
        part(3.5, 4.5, 1.5, 12.5, 13.5, 4, "carbon"),
        tile(4.5, 6.5, 1.375, 11.5, 12.5, 1.5, "dial_"+name, sides=("north",)),
        part(4, 12.5, .5, 12, 13.5, 1.5, "shell"),
        part(4, 5, .75, 12, 6.5, 1.5, "titan"),
        tile(4.75, 5.25, .6875, 11.25, 6.25, .75, "state_0", sides=("north",)),
        tile(2, 13.5, 1, 14, 15, 15.5, "shell", up="lid_"+skin),
        tile(2.5, 15, 8.5, 7.25, 16, 13.5, "carbon", up="perforated"),
    ]
    for x in (0, 12.5):
        if not hall:
            parts.extend(side_tool(tool, skin, trim, x > 0))
            continue
        parts += [
            part(x, 4.5, 1, x+3.5, 13.5, 4, "shell"),
            part(x+.5, 6, .75, x+3, 12.75, 1, "titan", north="safety" if hall else trim),
            part(x+.5, 1.5, 0, x+3, 3.75, .5, "alloy"),
        ]
        if skin in ("chem", "thermal"):
            # Cylinders are split into guarded lengths. Two collars cross each thermal winding.
            metal = "winding" if skin == "thermal" else "tube_0"
            for a, b in ((4, 9), (9.5, 15)):
                parts += [tile(x+.5, 4.5, a, x+3, 13.5, b, metal),
                          part(x, 6, a, x+.5, 7, b, "titan"),
                          part(x+3, 10.5, a, x+3.5, 11.5, b, "alloy")]
            parts.append(part(0, 13.5, 4, 2, 14.5, 14, "titan")
                         if x == 0 else part(14, 13.5, 4, 16, 14.5, 14, "titan"))
        else:
            parts.append(tile(x+.25, 4.5, 4, x+3.25, 13.5, 15, panels, south="louver"))
            side = x if x == 0 else x+3.25
            for z in (5, 11.5):
                parts.append(part(side, 5.75, z, side+.25, 12.75, z+2, trim))
    parts.extend(tool_head(tool, trim))
    return parts


def tool_head(tool, trim):
    # Offset the workshop head to clear the moving impeller toward the back left.
    if tool in ("drum", "ring", "winder"):
        metal = "winding" if tool != "drum" else "perforated"
        return [part(8, 15, 5, 10, 16, 13, "titan"), part(13, 15, 5, 15, 16, 13, "titan"),
                tile(10, 15, 6, 13, 16, 12, metal), part(10, 15, 5, 13, 16, 6, trim),
                part(10, 15, 12, 13, 16, 13, "alloy" if tool != "winder" else trim)]
    if tool in ("bars", "rails", "belts", "loom"):
        lines = []
        for i in range(3 if tool in ("bars", "loom") else 2):
            x = 8.5+i*(2 if tool in ("bars", "loom") else 3.75)
            lines.append(part(x, 15, 2, x+1.5, 16, 14, "carbon",
                              up=trim if tool in ("rails", "loom") else "belt_rubber" if tool == "belts" else "winding"))
        return lines
    if tool in ("manifold", "column", "bath", "reflux"):
        return [tile(8, 15, 3, 14, 16, 5, "titan"),
                tile(8, 15, 12, 14, 16, 14, "titan"),
                part(8.5, 15, 5, 10.5, 16, 12, "tube_0" if tool != "column" else "winding"),
                part(11.5, 15, 5, 13.5, 16, 12, "tube_1" if tool == "reflux" else trim)]
    if tool in ("crystal", "gauge", "scope"):
        return [part(8, 15, 5, 14, 15.5, 11, "carbon"), tile(9, 15.5, 6, 13, 16, 10, trim),
                part(11, 15, 11, 12, 16, 14, "alloy")]
    if tool in ("ram", "arch", "kiln"):
        return [part(2, 15, 2, 14, 16, 4, "safety" if tool != "kiln" else "winding"),
                part(9, 15, 4, 13, 16, 13, "titan", up="louver" if tool != "ram" else trim)]
    raise ValueError(tool)


def warning_lamps():
    # Empty automatic lines wait for input nearly all the time. Keep the engraving
    # exposed, with two short amber markers for waiting and one long red bar for a fault.
    for state, texture, level, spans in (
        ("waiting", "state_2", 8, ((5, 6.75), (9.25, 11))),
        ("fault", "state_3", 11, ((5, 11),)),
    ):
        lamps = []
        for lo, hi in spans:
            lamps.append(tile(lo, 5.25, .625, hi, 6.25, .6875, texture, level, ("north",)))
            lamps.append(tile(lo, 13.5, .25, hi, 14.5, 1, texture, level, ("north", "up", "west", "east")))
        fm.model("workcell_" + state, lamps)


def generate():
    warning_lamps()
    for name, (lock, skin, tool, trim, engraving) in DEVICES.items():
        face(name, engraving, trim)
        fm.machined(name, housing(name, skin, tool, trim))
        live = "dial_" + name + "_running"
        strip = "state_heat" if trim in ("amber", "gold", "brass") else "state_4"
        fm.model(live, [
            tile(4.5, 6.5, 1.25, 11.5, 12.5, 1.375, live, 15, ("north",)),
            tile(4.75, 5.25, .625, 11.25, 6.25, .6875, strip, 15, ("north",)),
            tile(5, 13.5, .25, 11, 14.75, 1, strip, 15, ("up", "north", "west", "east")),
        ])
        stack = fm.layer(name)
        if name in HALLS:
            stack += fm.layer("controller_seal" + ("_" + lock if lock else ""), formed="true")
        stack += fm.layer(live, working="true")
        stack += fm.layer("workcell_waiting", working="false", signal="1")
        stack += fm.layer("workcell_fault", working="false", signal="2")
        fm.put("blockstates/"+name, {"multipart": stack})
        fm.put("models/item/"+name, {"parent": "sencly:block/"+name})
