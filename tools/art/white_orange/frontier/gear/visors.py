"""Head-mounted scanners. The optical apertures are open, including on opaque layers."""


def _side(p, tier, mirror):
    def half(x0, y0, z0, x1, y1, z1, material, outer=None, **faces):
        if mirror:
            x0, x1 = 16 - x1, 16 - x0
        if outer:
            faces["right" if mirror else "left"] = outer
        p.box(x0, y0, z0, x1, y1, z1, material, **faces)

    # Carry both corners of the band around the outer skin layer.
    y = 9 if tier == 1 else 9.5
    half(-2, y, -2, -1, y + 3, 18, "charcoal")
    if tier == 1:
        half(-3, 7.5, -2, -2, 12.5, 2.5, "ceramic")
        half(-3.5, 8.5, -1, -3, 11.5, 2, "bronze", "lock", full=True)
        half(-2.5, 9.5, 2.5, -2, 11.5, 13, "enamel")
        half(-3, 9, 13, -2, 12, 15, "alloy", "tread")
        half(-2.5, 9.5, 15, -2, 11.5, 18, "enamel")
        half(-1, 9.5, 18, 5, 11.5, 18.5, "enamel")
        return

    # Twin optical carriers. The brow overlaps the band in height only.
    half(-1, 9.5, -2.5, 5.5, 12.5, -2, "ocean")
    half(-0.5, 10, -3, 5, 11.5, -2.5, "porcelain")
    half(0, 11.5, -3, 4.5, 12, -2.5, "arc", glow=5)
    half(0.5, 5.5, -3, 2, 8.5, -1.5, "titan")
    half(6, 5.5, -3, 6.5, 8.5, -1.5, "brine")
    half(2, 8, -3, 6, 8.5, -1.5, "ocean")
    half(1, 4.5, -3, 6.5, 5.5, -1.5, "graphite", bottom="alloy")
    # Keep the pupil visible between the two short illuminated fiducials.
    half(2, 7.5, -3, 4, 8, -2.5, "arc", glow=7)
    half(2, 5.5, -3, 2.5, 7.5, -2.5, "brine", glow=4)
    half(5, 5.5, -3, 6, 6, -2.5, "arc", glow=7)

    # Stepped temple pod with a round outboard sensor and a vent behind it.
    half(-3.5, 6, -2, -2, 13, 5, "titan")
    half(-3.5, 7, -2.5, -2, 12.5, -2, "porcelain", front="fin", full=True)
    half(-4, 6.5, -1.5, -3.5, 12.5, 4.5, "ceramic")
    half(-4.5, 7.5, -0.5, -4, 11.5, 3.5, "graphite", "iris", full=True)
    half(-3, 7.5, 5, -2, 12.5, 7, "ocean", "louvre", full=True)
    half(-2.5, 10, 7, -2, 12, 18, "porcelain")
    half(-2.5, 12, 7, -2, 12.5, 17, "brine")
    half(-1, 10, 18, 3, 12, 18.5, "porcelain")
    half(3, 8, 19.5, 5, 12.5, 20.5, "ceramic")


def build(p, tier):
    if tier not in (1, 2):
        raise ValueError(f"Unknown visor tier {tier}")
    box = p.box
    y = 9 if tier == 1 else 9.5
    box(-1, y, -2, 17, y + 3, -1, "charcoal")
    box(-1, y, 17, 17, y + 3, 18, "charcoal")
    for mirror in (False, True):
        _side(p, tier, mirror)

    if tier == 1:
        # Sliding monocular mount and the exposed orange safety strap.
        box(-1, 11.5, -2.5, 17, 12, -2, "ceramic")
        box(-1, 9.5, -2.5, 1, 11.5, -2, "enamel")
        box(1, 8.5, -2.5, 7, 11.5, -2, "ceramic")
        box(2, 9, -3, 4.5, 11, -2.5, "graphite", front="iris", full=True)
        box(4.5, 9.5, -3, 6, 10.5, -2.5, "arc", glow=5)
        box(7, 9.5, -2.5, 9.5, 11.5, -2, "enamel")
        box(9.5, 9.5, -2.5, 14, 11.5, -2, "porcelain")
        box(14, 9.5, -2.5, 17, 11.5, -2, "enamel")

        box(1, 8, -3, 6.5, 8.5, -1.5, "graphite")
        box(1, 5, -3, 2.5, 8, -1.5, "ceramic", left="copper")
        box(5.5, 5, -3, 6.5, 8, -1.5, "bronze")
        box(1.5, 4.5, -3, 6.5, 5, -1.5, "graphite")
        box(2.5, 7.5, -3, 3.5, 8, -2.5, "arc", glow=7)
        box(2.5, 6.5, -3, 3, 7.5, -2.5, "arc", glow=7)
        box(4.5, 5, -3, 5.5, 5.5, -2.5, "brine", glow=5)
        box(5, 5.5, -3, 5.5, 6.5, -2.5, "brine", glow=5)

        box(5, 9, 18, 11, 12, 18.5, "ceramic")
        box(6, 9.5, 18.5, 10, 11.5, 19, "graphite", back="lock", full=True)
    else:
        box(5.5, 9.5, -3, 10.5, 13, -2, "ceramic", front="trace", full=True)
        box(1, 8.5, -3, 15, 9.5, -1.5, "graphite")
        box(6.5, 8, -3, 9.5, 8.5, -1.5, "titan")
        # Battery sits high enough to leave the neck and chestplate clear.
        box(3, 7.5, 18, 13, 13, 19.5, "graphite")
        box(5, 8, 19.5, 11, 12.5, 20, "ocean", back="reserve", full=True)
        box(6, 12.5, 19.5, 10, 13, 20, "arc", glow=6)
        box(4, 13, 18, 12, 13.5, 19.5, "porcelain")
        box(5, 7, 18, 11, 7.5, 19.5, "alloy", bottom="louvre")
    return p
