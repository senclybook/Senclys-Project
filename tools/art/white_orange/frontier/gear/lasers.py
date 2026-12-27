"""Handheld mineral extractors. Positive Z is the operator's end of the tool."""


def _handle(b, tier):
    # Keep the grip fixed as the head grows. The removable cell has its own heel
    # and a charge window visible from the operator's side of the hand.
    trim = ('bronze', 'titan', 'ocean')[tier - 1]
    b(6.5, 3.5, 8.5, 9.5, 4, 11.5, 'charcoal')
    b(6, 4, 8, 10, 5.5, 12, ('enamel', 'ceramic', 'graphite')[tier - 1],
      back='reserve', full=True)
    b(6.5, 5.5, 8.5, 9.5, 6, 11.5, trim)
    b(7, 6, 9, 9, 9, 11, 'insulator')
    b(7, 6, 8.5, 9, 9, 9, 'charcoal')
    b(7, 6, 11, 9, 9, 11.5, 'tread')
    b(6, 9, 8, 10, 10, 12, 'alloy', back=trim, left='lock', right='lock')


def _wound(b):
    # Short winding spindle in a white ceramic head. The copper is deliberately
    # exposed between the two collars, with a pair of blunt measuring shoes.
    b(6, 10, 6, 10, 14, 13, 'alloy')
    b(6, 14, 7, 10, 14.5, 13, 'ceramic')
    b(7, 14.5, 9, 9, 15, 12, 'bronze', top='gauge', full=True)
    for x, X in ((5, 6), (10, 11)):
        b(x, 10, 7, X, 11, 12.5, 'enamel')
        b(x, 11, 7, X, 13.5, 12.5, 'ceramic', left='panel', right='panel')
        b(x, 13.5, 6.5, X, 14, 12.5, 'titan')
    b(5.5, 10, 13, 10.5, 14.5, 14, 'copper')
    b(6, 10.5, 14, 10, 14, 15.5, 'charcoal')
    b(6.5, 11, 15.5, 9.5, 13, 16, 'bronze', back='rating1', full=True)

    b(5.5, 10.5, 5, 10.5, 13.5, 6, 'bronze')
    b(6.5, 11, 4, 9.5, 13, 5, 'copper')
    b(6, 10.5, 3.5, 10, 13.5, 4, 'insulator')
    b(6.5, 11, 2, 9.5, 13, 3.5, 'ceramic_coil')
    b(6, 10.5, 1, 10, 13.5, 2, 'alloy')
    b(6.5, 11, 0.5, 9.5, 13, 1, 'copper', front='iris', full=True, glow=4)
    for x in (5.5, 9.5):
        b(x, 10, 0, x + 1, 14, 1, 'ceramic', front='bronze')


def _cooled(b):
    # Two recessed radiator cassettes. The long rails above and below are
    # structural parts of the casing, leaving the dark gaps between fins open.
    b(5.5, 10, 4, 10.5, 14.5, 13, 'alloy')
    b(6, 14.5, 6, 10, 15, 13, 'porcelain')
    b(7, 15, 8, 9, 15.5, 12, 'graphite', top='readout', full=True, glow=4)
    for x, X, face in ((4, 5.5, 4), (10.5, 12, 11)):
        b(x, 10, 4, X, 11, 13, 'titan')
        b(x, 13.5, 4, X, 14.5, 13, 'ceramic')
        b(x, 11, 4, X, 13.5, 5.5, 'enamel')
        b(x, 11, 10, X, 13.5, 13, 'ceramic', left='rating2', right='rating2', full=True)
        inner = 5 if x < 8 else 10.5
        b(inner, 11, 5.5, inner + 0.5, 13.5, 10, 'charcoal')
        for z in (5.5, 6.5, 7.5, 8.5, 9.5):
            b(face, 11, z, face + 1, 13.5, z + 0.5, 'fin', front='titan')

    # A broad pale service cover and two narrow coolant sight glasses.
    b(4.5, 10.5, 13, 11.5, 14, 14.5, 'titan')
    b(6, 10, 14.5, 10, 14.5, 15.5, 'ceramic')
    b(6.5, 11, 15.5, 9.5, 14, 16, 'enamel', back='gauge', full=True, glow=4)
    for x in (4.5, 10):
        b(x, 11, 14.5, x + 1.5, 13.5, 15.5, 'graphite', back='brine', full=True)

    # The paired porcelain braces surround an open heat exchanger. A cross tie
    # bridges the two rails just ahead of the winding.
    b(6.5, 11, 1, 9.5, 13.5, 4, 'ceramic_coil')
    for x in (4.5, 10):
        b(x, 11, 0, x + 1.5, 13.5, 4, 'ceramic')
    b(5, 13.5, 1, 11, 14, 2, 'alloy', top='grid')
    b(6, 10.5, 0, 10, 14, 1, 'bronze')
    b(4.5, 10, -1, 11.5, 14.5, 0, 'graphite')
    b(5.5, 10, -3, 10.5, 14.5, -1, 'porcelain')
    for x in (4.5, 10.5):
        b(x, 10.5, -2.5, x + 1, 14, -1, 'enamel', front='alloy')
    b(6, 10.5, -3.5, 10, 14, -3, 'titan')
    b(6.5, 11, -4, 9.5, 13.5, -3.5, 'ocean', front='iris', full=True, glow=6)


def _crystalline(b):
    # Heavy load frame with stepped white shoulders and a central optical meter.
    b(5, 10, 5, 11, 15, 12.5, 'graphite')
    b(5.5, 15, 5, 10.5, 15.5, 12.5, 'ceramic')
    b(6.5, 15.5, 6, 9.5, 16, 10, 'ocean', top='crystal', full=True, glow=6)
    for x, X, inner in ((3.5, 5, 4), (11, 12.5, 11)):
        b(x, 10, 5, X, 11.5, 12.5, 'charcoal', bottom='grid')
        b(x, 13.5, 5, X, 15, 12.5, 'ceramic')
        b(inner, 11.5, 5, inner + 1, 13.5, 8.5, 'ocean', left='trace', right='trace', glow=5)
        b(x, 11.5, 8.5, X, 13.5, 9, 'enamel')
        b(x, 11.5, 9, X, 13.5, 12.5, 'titan', left='rating3', right='rating3', full=True)
    b(4, 10, 12.5, 12, 15, 14, 'graphite')
    b(5.5, 10.5, 14, 10.5, 14.5, 15.5, 'ceramic')
    for x in (4, 10.5):
        b(x, 11, 14, x + 1.5, 14, 15.5, 'ocean', back='arc', full=True, glow=7)
    b(6.5, 11, 15.5, 9.5, 14, 16, 'charcoal', back='readout', full=True, glow=6)

    # Twin crystal stacks between a top and a bottom beam. Two collars support
    # each stack independently, leaving daylight above and below its segments.
    b(7, 11, -2, 9, 14, 5, 'graphite')
    b(5, 10, -2, 11, 11, 5, 'charcoal')
    b(5, 14, -2, 11, 15.5, 5, 'titan', top='grid')
    for x, clamp in ((4.5, 4), (9.5, 9)):
        for z, Z in ((-2, 0), (0.5, 3), (3.5, 5)):
            b(x, 11.5, z, x + 2, 13.5, Z, 'ocean',
              left='crystal', right='crystal', full=True, glow=8)
        for z in (0, 3):
            b(clamp, 11, z, clamp + 3, 14, z + 0.5, 'ceramic')

    # Four short measuring prongs stand proud of the recessed focusing prism.
    b(3.5, 10, -3, 12.5, 15, -2, 'graphite')
    b(5.5, 10.5, -5, 10.5, 14.5, -3, 'ocean')
    b(6, 10.5, -6, 10, 14.5, -5, 'titan', front='iris', full=True)
    b(6.5, 11, -6.5, 9.5, 14, -6, 'ocean', front='prism', full=True, glow=9)
    for x in (3.5, 10.5):
        b(x, 10.5, -5, x + 2, 14.5, -3, 'enamel')
        for y in (10, 13.5):
            b(x, y, -7, x + 2, y + 1.5, -5, 'ceramic', front='arc', full=True, glow=4)


def build(p, tier):
    """Build the first, second or third extraction tool around the same grip."""
    if tier not in (1, 2, 3):
        raise ValueError(tier)
    _handle(p.box, tier)
    (_wound, _cooled, _crystalline)[tier - 1](p.box)
    return p
