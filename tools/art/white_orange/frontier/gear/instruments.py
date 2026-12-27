"""Hand tools for the white and orange field kit. North is the working end."""


def _wrench(p):
    # The lanyard eye goes all the way through the heel.
    p.box(6.5, 1, 7, 9.5, 1.5, 9, "bronze")
    for x in (6.5, 8.5):
        p.box(x, 1.5, 7, x + 1, 2.5, 9, "bronze")
    p.box(6.5, 2.5, 6.5, 9.5, 3, 9.5, "alloy")
    p.box(7, 3, 7, 9, 9, 9, "charcoal")
    for x in (6.5, 9):
        p.box(x, 3, 7, x + .5, 9, 9, "tread")
    for y in (3.5, 5.5, 7.5):
        for z in (6.5, 9):
            p.box(6.5, y, z, 9.5, y + .5, z + .5, "graphite")

    p.box(6.5, 9, 6.5, 9.5, 9.5, 9.5, "copper")
    p.box(6.5, 9.5, 6.5, 9.5, 11.5, 9.5, "porcelain")
    # Raised orange outlet arrow, pointing toward the open end of the spanner.
    p.box(6.5, 10, 9.5, 8.5, 10.5, 10, "copper")
    p.box(8.5, 9.5, 9.5, 9, 11, 10, "copper")
    p.box(9, 10, 9.5, 9.5, 10.5, 10, "copper")
    p.box(5.5, 11.5, 6.5, 10.5, 12, 9.5, "bronze")

    # Mirror the jaws about Y=15. The stepped inner faces leave an open C.
    for upper in (False, True):
        def jaw(x0, y0, z0, x1, y1, z1, material, **faces):
            if upper:
                y0, y1 = 30 - y1, 30 - y0
            p.box(x0, y0, z0, x1, y1, z1, material, **faces)

        jaw(4.5, 12, 6.5, 12, 13, 9.5, "porcelain")
        jaw(4.5, 13, 6, 8.5, 13.5, 10, "ceramic")
        jaw(8.5, 13, 6.5, 12.5, 13.5, 9.5, "alloy",
            **({"bottom": "tread"} if upper else {"top": "tread"}))
        jaw(12, 12.5, 6.5, 13, 13, 9.5, "alloy")
        jaw(12.5, 13, 6.5, 13.5, 14, 9.5, "graphite")
        jaw(7.5, 13.5, 6.5, 9, 14, 9.5, "alloy")
    p.box(4, 13.5, 6, 7.5, 16.5, 10, "titan")
    p.box(7.5, 14, 6.5, 8.5, 16, 9.5, "alloy", right="tread")
    for plate, pin in ((5.5, 5), (10, 10.5)):
        p.box(4.5, 13.5, plate, 7.5, 16.5, plate + .5, "copper")
        p.box(5.5, 14.5, pin, 6.5, 15.5, pin + .5, "charcoal")


def _grip(p):
    # Shared battery shoe and ribbed grip. The centre of the palm is (8, 8, 8).
    p.box(6.5, 1.5, 6.5, 9.5, 2, 9.5, "graphite")
    p.box(6, 2, 6, 10, 3, 10, "ceramic", bottom="alloy")
    p.box(6.5, 3, 6.5, 9.5, 3.5, 9.5, "copper")
    p.box(6.5, 3.5, 6.5, 9.5, 9, 9.5, "charcoal", left="tread", right="tread")
    for z in (6, 9.5):
        for y in (4, 6):
            p.box(6.5, y, z, 9.5, y + .5, z + .5, "graphite")
    p.box(6, 9, 6, 10, 9.5, 10, "bronze")


def _line_probe(p):
    _grip(p)
    p.box(7, 8, 5.5, 9, 9, 6.5, "copper")
    p.box(5.5, 9.5, 5.5, 10.5, 10, 10.5, "alloy")
    p.box(5, 10, 5.5, 11, 14, 10.5, "porcelain")
    p.box(5.5, 14, 6, 10.5, 14.5, 10, "graphite", top="louvre", full=True)
    p.box(7, 14.5, 6.5, 9, 15, 7.5, "copper")
    for x in (4.5, 11):
        p.box(x, 10.5, 6, x + .5, 13.5, 9.5, "enamel", left="fin", right="fin", full=True)
    p.box(11.5, 11, 7, 12, 13, 8.5, "bronze")

    # Two contact tips flank the optical pickup on the conveyor side.
    p.box(5.5, 10, 4, 10.5, 13.5, 5.5, "graphite")
    p.box(6, 10.5, 3.5, 10, 13, 4, "copper")
    for x in (6, 8.5):
        p.box(x, 11, 2, x + 1.5, 12.5, 3.5, "alloy")
        p.box(x, 11, 1.5, x + 1.5, 12.5, 2, "titan")
    p.box(7.5, 11.5, 3, 8.5, 12, 3.5, "crystal", glow=3)

    # Glass and two physical keys only. Readings come from the in-game inspection.
    p.box(5.5, 10, 10.5, 10.5, 14, 11, "charcoal")
    p.box(6, 11, 11, 10, 13.5, 11.5, "ocean", back="glass", full=True)
    p.box(6, 10.5, 11, 7.5, 11, 11.5, "copper")
    p.box(8.5, 10.5, 11, 10, 11, 11.5, "alloy")


def _structure_projector(p):
    _grip(p)
    p.box(4, 9.5, 4, 12, 10, 12, "alloy")
    p.box(4, 10, 4, 12, 11.5, 12, "porcelain")
    for x in (3.5, 12):
        p.box(x, 10, 5, x + .5, 11.5, 11, "graphite", left="fin", right="fin", full=True)
    p.box(5, 10, 3.5, 11, 11.5, 4, "bronze")
    p.box(5, 10, 12, 11, 11.5, 12.5, "graphite")
    p.box(7, 10.5, 12.5, 9, 11, 13, "copper")
    p.box(5, 11.5, 5, 11, 12, 11, "charcoal", top="grid", full=True)
    for x in (4, 11):
        for z in (4, 11):
            p.box(x, 11.5, z, x + 1, 12.5, z + 1, "copper")
    p.box(6, 12, 6, 10, 13, 10, "brine", top="iris", full=True, glow=3)

    # A hollow voxel outline stands on the emitter. The corner posts stop at the rims.
    for y in (13, 16.5):
        for z in (6, 9.5):
            p.box(6, y, z, 10, y + .5, z + .5, "crystal", glow=8)
        for x in (6, 9.5):
            p.box(x, y, 6.5, x + .5, y + .5, 9.5, "crystal", glow=8)
    for x in (6, 9.5):
        for z in (6, 9.5):
            p.box(x, 13.5, z, x + .5, 16.5, z + .5, "brine", glow=6)
    p.box(7.5, 13, 7.5, 8.5, 14, 8.5, "crystal", glow=5)
    p.box(7, 14, 7, 9, 15.5, 9, "prism", glow=9)
    p.box(7.5, 15.5, 7.5, 8.5, 16, 8.5, "crystal", glow=7)


def build(p, name):
    builders = {"wrench": _wrench, "line_probe": _line_probe, "structure_projector": _structure_projector}
    builders[name](p)
    return p
