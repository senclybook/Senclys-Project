"""Processing machines. Coordinates are model units; output faces north before rotation."""
import factory_models as fm
from factory_models import part, tile, machined
from working_overlays import EPS
from crusher_detail import Panel, STEEL, EDGE, SHADOW, SEAM, BRASS, crusher


def art(name, kind, accent):
    p = Panel(SEAM)
    p.bevel(1,1,30,30,STEEL)
    p.bevel(4,4,24,24,SHADOW,SEAM,EDGE)
    for x in (3,28):
        for y in (3,28):
            p.bolt(x,y)
    dark = 0x142838
    if kind == 'jaw':
        for y in range(5,25,6):
            p.bevel(6,y,20,5,0x8da9b9)
            p.rect(8,y+2,3,2,accent)
            p.rect(20,y+2,4,2,SHADOW)
    if kind == 'servo':
        for x in (7,19):
            p.bevel(x,6,6,20,dark)
            p.bevel(x+1,8,4,16,accent)
            p.rect(x+2,7,2,17,EDGE)
            p.bevel(x-1,18,8,5,STEEL)
        p.rect(9,26,14,1,accent)
    if kind == 'brick':
        p.rect(5,5,22,22,0x2a1918)
        for i,y in enumerate((6,11,16,21)):
            if not i%2:
                spans = [(6,9),(16,10)]
            else:
                spans = [(6,5),(12,10),(23,3)]
            for x,w in spans:
                p.bevel(x,y,w,4,accent,0xffb556,0x5a241c)
    if kind == 'tube':
        for x in (6,22):
            p.bevel(x,6,4,20,accent)
        p.bevel(10,6,12,20,0x046981,0xb0ffff,0x052c43)
        p.rect(12,8,2,16,0x70f6ff)
        for y in (10,20):
            p.bevel(8,y,16,3,STEEL)
    if kind == 'dock':
        for x in (7,19):
            p.bevel(x,7,6,18,dark)
            for y in (9,14,19):
                p.bevel(x+1,y,4,3,accent,0xffeb83)
        p.rect(15,8,2,16,EDGE)
    if kind == 'drive':
        p.bevel(6,7,20,18,dark)
        p.bevel(7,11,18,10,accent)
        p.rect(11,13,10,6,SHADOW)
        p.rect(12,13,8,2,EDGE)
        for x in (8,23):
            p.bolt(x,16)
    p.save(name)


def bed(accent):
    """Low slotted outlet at belt height. Leave the 6-unit wide direction tab unobstructed."""
    body = [part(0, 0, 0, 16, 1.5, 16, "carbon"),
            part(.25, 1.5, .25, 15.75, 2.25, 15.75, accent),
            tile(1, 2.25, 1, 15, 7, 15, "louver", north="hatch"),
            tile(3, 2.25, 0, 13, 5.5, 1, "titan", north="hatch"),
            tile(4, 5.5, .5, 12, 6.5, 1, "state_1"),
            part(0, 7, 0, 16, 8, 16, "alloy", up="perforated"),
            tile(5, 8, 0, 11, 8.5, 4, "titan", up="chevron")]
    for x in (.5, 13):
        body.append(part(x, 2.25, 0, x+2.5, 7, 1, "shell"))
    for x in (0, 15):
        body.append(tile(x, 2.25, 1, x+1, 7, 15, "shell", east="access", west="access"))
    return body


def press():
    body = bed("aqua")
    body.extend([tile(4, 8, 5, 12, 9, 13, "titan", up="lid_clean"),
                 part(6.5, 9, 7, 9.5, 9.75, 10.5, "winding"),
                 part(4, 14, 6, 12, 15.5, 11, "titan", up="rib"),
                 part(5.5, 12.5, 6, 10.5, 14, 11, "shell", north="amber"),
                 part(6.5, 11, 7, 9.5, 12.5, 10, "alloy"),
                 part(7, 10.5, 7.5, 9, 11, 9.5, "aqua")])
    for x in (.5, 12):
        body.extend([part(x, 8, 2, x+3.5, 10, 15, "titan"),
                     tile(x, 10, 4.5, x+3.5, 14, 12.5, "shell", north="mechanics",
                          east="mechanics", west="mechanics"),
                     part(x, 14, 4, x+3.5, 16, 13, "shell", up="rib")])
    return body


def furnace():
    body = bed("amber")
    body.extend([tile(3.5, 8, 4, 12.5, 14, 14, "mechanics", north="panel_thermal"),
                 part(3.5, 14, 4, 12.5, 15, 14, "shell"),
                 tile(4, 15, 5, 12, 16, 13, "titan", up="perforated")])
    for x in (.5, 12.5):
        body.extend([part(x, 8, 2, x+3, 15, 5, "shell", north="vent"),
                     tile(x, 8, 5, x+3, 13, 14, "winding"),
                     part(x, 13, 5, x+3, 15, 14, "titan")])
    for y in (8.75, 12.5):
        body.append(part(4, y, 3.5, 12, y+1, 4, "brass"))
    return body


def dock():
    body = bed("brass")
    body.extend([tile(4, 8, 4.5, 12, 10.5, 14, "titan", up="mechanics"),
                 part(3, 8, 14, 13, 13.5, 15.5, "shell"),
                 tile(4, 11, 13.5, 12, 13, 14, "titan", north="state_1")])
    for x in (1, 12):
        body.extend([part(x, 8, 1.5, x+3, 11.5, 14, "shell", north="winding"),
                     part(x, 11.5, 10, x+3, 15.5, 14, "titan", up="amber"),
                     part(x+.5, 11.5, 3, x+2.5, 12.25, 9, "brass")])
    return body


def drill(advanced):
    color = "aqua" if advanced else "amber"
    body = bed(color)
    body.extend([part(4, 8, 5, 12, 10, 13, "winding"),
                 tile(4, 10, 4.5, 12, 14, 13.5, "shell", north="mechanics", east="rib", west="rib"),
                 part(4, 14, 5, 12, 14.75, 13, "carbon"),
                 tile(5, 14.75, 6, 11, 15.75, 12, "alloy", up="lid_machine")])
    for x in (.5, 12):
        body.append(part(x, 8, 1, x+3.5, 10.5, 15, "shell", north="vent"))
        for z in ((2, 10.5) if advanced else (10.5,)):
            body.extend([part(x+.25, 10.5, z, x+3.25, 14, z+4, "titan", north="winding"),
                         part(x, 14, z-.25, x+3.5, 15, z+4.25, color),
                         part(x+.5, 15, z+.5, x+3, 15.75, z+3.5, "shell")])
    return body


def alternator(name):
    # Cast, inset doors. This also establishes the coordinate frame used by the boiler overlays.
    # Reserve the outer 1/32 unit for the working pilot. Sharing the z=0
    # surface with the plinth causes the strip to flicker at grazing angles.
    lip = EPS if name == "coal_generator" else 0
    body = [part(lip, 0, lip, 16-lip, 1, 16-lip, "carbon", down="base"),
            tile(1, 1, 1, 15, 15, 15, "face"),
            part(0, 15, 0, 16, 16, 16, "titan", up="cap")]
    for x in (0, 15):
        for z in (0, 15):
            body.append(part(x, 1, z, x+1, 15, z+1, "alloy"))
    fm.wrap(body, 1, 13.75, .25, 15, 15, 1, "shell")
    fm.wrap(body, 3, 1, .5, 13, 1.75, 1, "winding")
    machined(name, body, "face", face="sencly:block/"+name,
             cap="sencly:block/"+name+"_top", base="sencly:block/power_base")


def access_cover():
    """32 x 32 UVs for a shallow, wide service cover below the work table."""
    cover = Panel(SEAM)
    cover.bevel(0, 1, 32, 30, 0xdbe8ec)
    cover.rect(1, 22, 30, 6, 0xa6bcc9)
    cover.rect(1, 27, 30, 2, STEEL)
    for x in (2, 29):
        cover.rect(x, 5, 1, 3, SHADOW)
        cover.rect(x, 21, 1, 3, SHADOW)
    cover.rect(5, 6, 16, 17, SHADOW)
    for y in (6, 12, 18):
        cover.rect(5, y, 16, 3, SEAM)
        cover.rect(5, y+3, 16, 2, STEEL)
    cover.rect(23, 9, 4, 9, SEAM)
    cover.rect(23, 10, 4, 6, BRASS)
    cover.save("access_cover")
    fm.ALLOYS["access"] = "sencly:block/access_cover"


def generate():
    access_cover()
    for name, kind, color in (
        ("crusher", "jaw", BRASS), ("assembler", "servo", 0x1cd2d6),
        ("smelter", "brick", 0xa5502b), ("refiner", "tube", 0x22dae3),
        ("charging_dock", "dock", BRASS), ("miner", "drive", BRASS),
        ("miner_mk2", "drive", 0x1cd2d6),
    ):
        art(name+"_mechanics", kind, color)
    crusher(bed)
    for name, pieces in (("assembler", press()), ("smelter", furnace()), ("charging_dock", dock()),
                         ("miner", drill(False)), ("miner_mk2", drill(True))):
        machined(name, pieces, mechanics="sencly:block/"+name+"_mechanics")
    for name in ("coal_generator", "thermal_generator", "geothermal_generator", "energy_exchanger"):
        alternator(name)
