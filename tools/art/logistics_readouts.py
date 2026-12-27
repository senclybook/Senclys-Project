"""Recessed readouts and physical guide rails. Multi-way transfers have no fixed flow arrow."""
from crusher_detail import Panel, STEEL, EDGE, SHADOW, SEAM, BRASS
from factory_models import part, tile, machined


def readout(filtered):
    p = Panel(SEAM)
    p.bevel(1, 1, 30, 30, STEEL)
    p.bevel(3, 3, 26, 26, SEAM, SHADOW, EDGE)
    for x in (3, 28):
        for y in (3, 28):
            p.bolt(x, y)
    if filtered:
        for x in (7, 11, 15, 19, 23):
            p.rect(x, 11, 2, 11, 0xc8752a)
        for y in (11, 16, 21):
            p.rect(7, y, 18, 2, BRASS)
        p.bevel(12, 5, 8, 6, 0xffe785)
        p.rect(11, 24, 10, 2, EDGE)
    else:
        p.rect(14, 6, 4, 20, 0x26edf1)
        p.rect(6, 14, 20, 4, 0x26edf1)
        for x, y in ((16, 7), (16, 25), (7, 16), (25, 16)):
            p.bevel(x-3, y-2, 6, 5, 0x088698)
        p.bevel(12, 12, 8, 8, 0xc5ffff)
    p.save("sorter_readout" if filtered else "junction_readout")


def generate():
    readout(False)
    readout(True)
    for name in ("splitter", "priority_splitter", "sorter"):
        priority = name == "priority_splitter"
        filtered = name == "sorter"
        hardware = "winding" if filtered else "titan"
        body = [part(0, 0, 0, 16, 2, 16, "carbon"),
                tile(1, 2, 1, 15, 6, 15, "hatch"),
                part(0, 6, 0, 16, 7.5, 16, "shell"),
                part(.5, 7.5, .5, 15.5, 8, 15.5, hardware),
                tile(2, 8, 2, 14, 10, 14, "carbon", up="readout"),
                part(3, 8, .25, 13, 9.5, 1.75, "lamp", 4),
                part(14.25, 8, 3, 15.75, 9.5, 13, "amber")]
        for x in (0, 15):
            for z in (0, 15):
                body.append(part(x, 2, z, x+1, 6, z+1, hardware))
        if priority:
            body.append(part(.25, 8, 3, 1.75, 9.5, 13, "lamp", 4))
        if filtered:
            for x in (3, 6.5, 10):
                body.append(part(x, 8, 14, x+3, 10, 15.5, "amber"))
        # BeltRenderer draws its filter sample relative to the shared 10/16 lid.
        face = "fork" if priority else "sorter_readout" if filtered else "junction_readout"
        machined(name, body, readout="sencly:block/"+face)
