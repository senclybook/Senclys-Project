"""Stationary outpost equipment. Only the prism and the shield crystal emit light."""


def laser_turret(mesh):
    b = mesh.box
    # Low, ventilated power pack. Four ceramic feet meet the 9 px collision deck.
    b(0, 0, 0, 16, 1, 16, "graphite", top="titan")
    b(4, 1, 4, 12, 8, 12, "titan")
    for a, c in ((0.5, 4), (12, 15.5)):
        b(4, 1, a, 12, 6, c, "charcoal", front="louvre", back="louvre", full=True)
        b(a, 1, 4, c, 6, 12, "graphite", left="fin", right="fin", full=True)
        b(4, 6, a, 12, 8, c, "alloy")
        b(a, 6, 4, c, 8, 12, "alloy")
    b(6, 2, 0, 10, 5, 0.5, "bronze", front="lock", full=True)
    b(6, 2, 15.5, 10, 5, 16, "bronze", back="lock", full=True)
    for x in (0, 12):
        for z in (0, 12):
            b(x, 1, z, x+4, 6, z+4, "ceramic")
            b(x, 6, z, x+4, 7, z+4, "enamel")
            b(x+0.5, 7, z+0.5, x+3.5, 9, z+3.5, "porcelain", top="lock", full=True)

    # Two concentric, stepped azimuth bearings and a pair of forked trunnions.
    b(4, 8, 2, 12, 9, 14, "graphite")
    b(5, 9, 3, 11, 10, 13, "bronze", top="copper")
    b(5, 10, 5, 11, 11, 11, "titan")
    for x, u in ((2, 3), (12, 11)):
        b(x, 8, 4, x+2, 9, 12, "graphite")
        b(u, 9, 5, u+2, 10, 11, "bronze")
        b(u, 10, 5, u+2, 12, 11, "ceramic", left="motor", right="motor", full=True)
        for z in (5, 9):
            b(u, 12, z, u+2, 13, z+2, "enamel")
        b(u, 12, 7, u+2, 12.5, 9, "titan")

    # The horizontal beam originates at (8, 13.12, 8). All supports finish below it.
    b(6, 11, 6, 10, 12, 10, "copper")
    b(6.5, 12, 6, 9.5, 14.5, 10, "crystal", front="prism", back="prism", glow=6)
    for x in (6, 9.5):
        b(x, 12, 6.5, x+0.5, 14.5, 9.5, "arc", glow=6)
    b(6.5, 14.5, 6.5, 9.5, 15, 9.5, "ocean", top="iris", full=True)


def mortar_silo(mesh):
    b = mesh.box
    b(0, 0, 0, 16, 2, 16, "graphite")
    b(0, 2, 0, 16, 3, 16, "alloy", top="charcoal")

    # Continuous dark bore, 13 px deep. Corner lands leave an octagonal throat.
    for a in (4, 11):
        b(4, 3, a, 12, 16, a+1, "charcoal", top="titan")
        b(a, 3, 5, a+1, 16, 11, "charcoal", top="titan")
    for x in (5, 10):
        for z in (5, 10):
            b(x, 3, z, x+1, 16, z+1, "graphite")

    # Recessed feed gate, opposite breech lock, and four separate recoil shoes.
    b(4, 3, 1, 12, 10, 4, "titan")
    b(5, 3, 0, 11, 8, 1, "graphite", front="intake", full=True)
    b(4, 8, 0, 12, 9, 1, "enamel", front="hazard")
    b(4, 3, 12, 12, 10, 15, "titan", back="fin", full=True)
    b(6, 4, 15, 10, 8, 16, "bronze", back="lock", full=True)
    for x, end in ((0.5, 4), (12, 15.5)):
        b(x, 3, 4, end, 10, 12, "graphite", left="louvre", right="louvre", full=True)
    for x in (0, 12):
        for z in (0, 12):
            b(x, 3, z, x+4, 8, z+4, "ceramic")
            b(x, 8, z, x+4, 9, z+4, "enamel")
            b(x, 9, z, x+4, 10, z+4, "alloy", top="lock", full=True)

    # Set the split blast collar slightly below the mouth of the liner.
    for y, high, inset, finish in ((10, 11.5, 1, "graphite"), (11.5, 14, 2, "porcelain"),
                                   (14, 15, 1.5, "enamel"), (15, 15.5, 2, "alloy")):
        for low, end in ((inset, 4), (12, 16-inset)):
            b(4, y, low, 12, high, end, finish)
            b(low, y, 4, end, high, 12, finish)
    for x in (3, 12):
        for z in (3, 12):
            b(x, 10, z, x+1, 15, z+1, "bronze")


def shield_generator(mesh):
    b = mesh.box
    # A shallow coil bank under an open four-post containment cage.
    b(0, 0, 0, 16, 2, 16, "graphite", top="alloy")
    b(4, 2, 0.5, 12, 5, 15.5, "ocean", front="ceramic_coil", back="ceramic_coil", full=True)
    for start, end in ((0.5, 4), (12, 15.5)):
        b(start, 2, 4, end, 5, 12, "titan", left="fin", right="fin", full=True)
    for foot_x, x, sx in ((0, 1, 1), (12, 12, -1)):
        for foot_z, z, sz in ((0, 1, 1), (12, 12, -1)):
            b(foot_x, 2, foot_z, foot_x+4, 5, foot_z+4, "porcelain")
            b(x, 5, z, x+3, 6, z+3, "enamel")
            b(x, 6, z, x+3, 12, z+3, "ceramic")
            b(x, 12, z, x+3, 13, z+3, "copper")
            b(x+sx, 13, z+sz, x+sx+3, 15, z+sz+3, "porcelain")
            b(x+2*sx, 15, z+2*sz, x+2*sx+3, 16, z+2*sz+3, "ocean", top="alloy")
            # External vertical rails protect the porcelain from every approach.
            edge_x = x-0.5 if sx > 0 else x+3
            edge_z = z-0.5 if sz > 0 else z+3
            b(edge_x, 6, z+1, edge_x+0.5, 12, z+2, "titan")
            b(x+1, 6, edge_z, x+2, 12, edge_z+0.5, "titan")

    b(4, 5, 4, 12, 6, 12, "alloy", top="ocean")
    b(5, 6, 5, 11, 7, 11, "copper")
    b(6, 7, 6, 10, 8, 10, "graphite")
    b(6, 8, 6, 10, 10, 10, "prism", glow=7)
    b(5, 10, 5, 11, 13, 11, "crystal", glow=10)
    for a in (4.5, 11):
        b(6, 10, a, 10, 13, a+0.5, "arc", glow=10)
        b(a, 10, 6, a+0.5, 13, 10, "arc", glow=10)
    b(6, 13, 6, 10, 15, 10, "crystal", glow=9)
    b(7, 15, 7, 9, 16, 9, "arc", glow=10)
