"""Route beacons and the two independent pieces of the slewing arc sentry."""


def _edge(mesh, turn):
    """Work from the north edge. Each bay owns its clockwise neighbour's left post."""
    sides = ('front', 'right', 'back', 'left')
    rotate = {side: sides[(i + turn) % 4] for i, side in enumerate(sides)}

    def place(x, y, z, X, Y, Z, metal, **paint):
        for _ in range(turn):
            x, z, X, Z = 16 - Z, x, 16 - z, X
        mesh.box(x, y, z, X, Y, Z, metal, **{rotate.get(k, k): v for k, v in paint.items()})

    return place


def _stowed(b):
    # A flat folded aerial and an unlit latching tab.
    b(1, 10, 1, 3, 11, 3, 'graphite', top='lock', full=True)
    b(3, 10, 1, 13, 11, 3, 'alloy')
    b(4, 11, 1, 12, 12, 3, 'porcelain')
    b(6, 11, 0.5, 10, 12, 1, 'titan')


def _home(b):
    # A broad white roof over a single horizontal pilot light.
    b(0.5, 10, 0.5, 3, 11, 3, 'titan', top='grid')
    b(4, 10, 1, 12, 11, 3, 'alloy')
    b(5, 11, 1, 11, 13, 3, 'graphite', front='louvre')
    b(6, 11, 0.5, 10, 12, 1, 'arc', glow=6)
    b(4, 13, 0, 12, 14, 3, 'enamel')
    b(5, 14, 0, 11, 15, 3, 'ceramic')
    b(6, 15, 0, 10, 16, 3, 'porcelain')


def _front(b):
    # Upright perimeter masts make a deep open notch above each cargo tray.
    b(0.5, 10, 0.5, 3, 15, 3, 'ceramic')
    b(1, 11, 0, 2, 15, 0.5, 'arc', glow=7)
    b(0, 11, 1, 0.5, 15, 2, 'arc', glow=7)
    b(0, 15, 0, 3, 16, 3, 'enamel', top='titan')
    b(4, 10, 1, 12, 11, 3, 'graphite')
    b(5, 11, 1, 11, 12, 3, 'enamel')
    b(6, 12, 2, 10, 13, 4, 'porcelain')


def _raid(b):
    # Paired armoured shutters leave a warning notch in the middle of each edge.
    b(3, 10, 1, 13, 12, 3, 'graphite', front='hazard')
    for x in (3, 10):
        b(x, 12, 0, x + 3, 15, 3, 'enamel', front='copper', glow=9)
        b(x, 15, 0, x + 3, 16, 3, 'ceramic', top='titan')
    b(7, 12, 0, 9, 13, 3, 'enamel')


def relay(mesh, role):
    """All four horizontal faces retain the same low magazine and cargo opening."""
    if role not in (0, 1, 2, 3):
        raise ValueError(role)
    b = mesh.box
    b(2, 0, 0, 14, 2, 16, 'charcoal')
    for x in (0, 14):
        b(x, 0, 2, x + 2, 2, 14, 'charcoal')
    b(0, 2, 0, 16, 3, 16, 'titan')
    b(1, 3, 1, 15, 9, 15, 'graphite')
    b(0, 9, 0, 16, 10, 16, 'alloy', top='tread')
    aerial = (_stowed, _home, _front, _raid)[role]
    for turn in range(4):
        edge = _edge(mesh, turn)
        edge(0, 3, 0, 3, 9, 1, 'ceramic')
        edge(0, 3, 1, 1, 9, 3, 'ceramic')
        edge(4, 3, 0.5, 12, 8, 1, 'bronze', front='intake', full=True)
        edge(5, 8, 0, 11, 9, 1, 'enamel')
        aerial(edge)

    # Keep the moving projection fan clear. Its nominal foot is at y=15.52
    # and the server can suppress the projection independently of the role.
    b(4, 10, 4, 12, 12, 12, 'titan', top='grid')
    b(4.5, 12, 4.5, 11.5, 13, 11.5, 'porcelain')
    b(5, 13, 5, 11, 14, 11, 'graphite', top='copper')
    b(6, 14, 6, 10, 15, 10, 'bronze', top='iris', full=True)
    b(6.5, 15, 6.5, 9.5, 15.5, 9.5, ('graphite', 'ocean', 'ocean', 'enamel')[role],
      top=('glass', 'crystal', 'prism', 'copper')[role], full=True, glow=(0, 6, 7, 9)[role])


def arc_sentry(mesh):
    """Only the static base. The slewing bearing ends at the collision plane, y=9."""
    b = mesh.box
    for x in (0, 12):
        b(x, 0, 0, x + 4, 2, 16, 'charcoal', bottom='tread')
    b(4, 0.5, 1, 12, 2, 15, 'graphite')
    b(0, 2, 0, 16, 3, 16, 'titan', top='grid')
    b(1, 3, 1, 15, 6, 15, 'graphite', left='louvre', right='louvre')
    b(1, 6, 1, 15, 6.5, 15, 'alloy', top='tread')
    for turn in range(4):
        edge = _edge(mesh, turn)
        edge(0, 3, 0, 4, 6.5, 1, 'ceramic')
        edge(0, 3, 1, 1, 6.5, 4, 'ceramic')
        edge(0, 6.5, 0, 4, 7.5, 4, 'enamel')
        edge(1, 7.5, 1, 3, 8, 3, 'charcoal', top='lock', full=True)
        if turn % 2:
            for x in (5, 7.5, 10):
                edge(x, 3, 0.5, x + 1, 6, 1, 'fin')
        else:
            edge(5, 3, 0.5, 11, 6, 1, 'charcoal', front='intake', full=True)
            edge(6, 5, 0, 10, 6, 0.5, 'bronze')
    b(3, 6.5, 4, 13, 7, 12, 'charcoal')
    b(4, 6.5, 3, 12, 7, 4, 'charcoal')
    b(4, 6.5, 12, 12, 7, 13, 'charcoal')
    b(4, 7, 4, 12, 8, 12, 'titan', top='grid')
    b(4.5, 8, 4.5, 11.5, 8.5, 11.5, 'copper')
    b(5, 8.5, 5, 11, 9, 11, 'graphite', top='motor', full=True)


def sentry_head(mesh):
    """A compact receiver above the (8,13,8) pivot, with the rails open to -Z."""
    b = mesh.box
    # The stepped heel rolls into the fixed bearing as the carriage tilts up.
    # At rest only its narrow flat touches the plinth.
    b(6, 9, 5.5, 10, 10, 9, 'graphite')
    b(5, 10, 6, 11, 11, 9, 'titan')
    b(6, 9.5, 9, 10, 11, 10.5, 'graphite')
    b(6, 10.5, 10.5, 10, 11.5, 11.5, 'titan')
    b(6, 11.5, 10.5, 10, 14, 12, 'enamel', back='motor', full=True)
    b(6, 11, 6, 10, 15, 10, 'charcoal')
    b(6, 15, 6, 10, 16, 10, 'porcelain')
    b(6.5, 11.5, 5.5, 9.5, 14.5, 6, 'graphite', front='iris', full=True)
    b(7, 12, 5, 9, 14, 5.5, 'ocean', front='arc', full=True, glow=5)
    b(6.5, 11, 10, 9.5, 15, 10.5, 'titan', back='louvre', full=True)

    for mirror in (False, True):
        def rail(x, y, z, X, Y, Z, metal, **paint):
            if mirror:
                x, X = 16 - X, 16 - x
            b(x, y, z, X, Y, Z, metal, **paint)

        rail(2, 11, 6, 6, 14, 10, 'alloy', left='louvre', right='louvre')
        rail(2.5, 14, 6, 6, 15.5, 10, 'ceramic')
        rail(2.5, 11.5, 10, 6, 14, 10.5, 'graphite', back='fin')
        rail(2, 11, 5, 6, 15, 6, 'enamel')
        rail(3, 10.5, 5.5, 5, 11, 9.5, 'titan')
        # Inboard conductors leave a two-pixel clear channel around the renderer's
        # bolt, including its widest outer glow. Only the renderer applies recoil.
        rail(3, 11.5, 1, 5.5, 14.5, 5, 'charcoal')
        rail(5.5, 12, 1, 6.5, 14, 5, 'copper')
        rail(6.5, 12.5, 1, 7, 13.5, 5, 'arc', glow=6)
        for z in (2, 3, 4):
            rail(2.5, 12, z, 3, 14, z + 0.5, 'fin')
        rail(3.5, 14.5, 2, 5, 15, 5, 'titan')
        rail(3, 11.5, 0.5, 6.5, 14.5, 1, 'titan')
        rail(4, 12, 0, 6, 14, 0.5, 'ocean', front='iris', full=True, glow=5)
