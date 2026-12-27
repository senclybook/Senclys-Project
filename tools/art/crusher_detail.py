"""High-contrast, 32 px jaw guards and twin counter-rotating cutter drums."""
from working_overlays import animation, PX
from factory_models import machined, part, tile

STEEL = 0x849fad
EDGE = 0xf8ffff
SHADOW = 0x263949
SEAM = 0x08111b
BOLT = 0x647d8e
BRASS = 0xffb020


class Panel:
    def __init__(self, fill):
        self.pixels = [[fill] * PX for _ in range(PX)]

    def rect(self, x, y, w, h, c):
        for row in self.pixels[y:y+h]:
            row[x:x+w] = [c] * w

    def bevel(self, x, y, w, h, face, top=EDGE, bottom=SHADOW):
        self.rect(x, y, w, h, bottom)
        self.rect(x, y, w-1, h-1, top)
        self.rect(x+1, y+1, w-2, h-2, face)

    def bolt(self, x, y):
        self.bevel(x-1, y-1, 3, 3, BOLT, EDGE, SEAM)
        self.rect(x, y, 1, 1, SHADOW)

    def save(self, name):
        animation(name, 1, 1, lambda x,y,f: self.pixels[y][x])


def guard():
    p = Panel(SEAM)
    p.bevel(1, 1, 30, 30, STEEL)
    p.rect(3, 3, 26, 2, 0xd5e6e9)
    p.rect(2, 26, 28, 3, SHADOW)
    p.rect(4, 27, 24, 1, 0x647a8a)
    # Cast ribs divide the recessed, blackened screen over the moving parts.
    p.bevel(3, 6, 26, 19, SEAM, SHADOW, EDGE)
    for y in range(8, 23, 4):
        p.bevel(5, y, 22, 3, 0x354b60, 0x819ea9, SEAM)
    # Twin machined journal mounts. Corners chamfered at the native pixel grid.
    for x in (8, 23):
        p.rect(x-4, 10, 9, 10, SEAM)
        p.rect(x-3, 8, 7, 14, SEAM)
        p.rect(x-3, 10, 7, 10, STEEL)
        p.rect(x-2, 9, 5, 12, STEEL)
        p.rect(x-2, 9, 5, 1, EDGE)
        p.rect(x+2, 10, 1, 9, SHADOW)
        p.bevel(x-2, 12, 5, 6, 0x253543, BOLT, SEAM)
        p.bevel(x-1, 13, 3, 4, BRASS, 0xffed94, SHADOW)
        p.rect(x, 14, 1, 2, SEAM)
    for x in (4, 27):
        for y in (4, 27):
            p.bolt(x, y)
    p.save('crusher_guard')


def rail():
    p = Panel(SEAM)
    p.bevel(1, 1, 30, 30, 0xc3d4dd)
    p.rect(4, 2, 2, 28, 0xfdffff)
    p.rect(7, 2, 1, 28, 0x475e74)
    p.rect(25, 2, 3, 28, SHADOW)
    for y in (4, 14, 24):
        p.bevel(7, y, 18, 5, 0x334b60)
        p.bevel(9, y+1, 14, 3, SEAM, SHADOW, BOLT)
    for y in (3, 28):
        p.bolt(10, y)
        p.bolt(21, y)
    # The band marks only the tool-side lip instead of painting the whole steel lid.
    p.rect(27, 5, 2, 22, 0x823519)
    for y in (5, 10, 15, 20, 25):
        p.rect(27, y, 2, 2, BRASS)
    p.save('crusher_rail')


def crusher(base):
    guard()
    rail()
    body = base("amber")
    body.append(tile(4, 8, 4, 12, 10.5, 14, "titan", up="perforated"))
    for x in (.5, 12):
        body.extend([tile(x, 8, 2.5, x+3.5, 14.5, 15.5, "shell", east="guard", west="guard"),
                     tile(x, 14.5, 2, x+3.5, 16, 16, "carbon", up="rail", north="safety"),
                     part(x+.5, 9, 2, x+3, 13.5, 2.5, "titan", north="winding")])
    # Exactly coplanar with the still roller mapping. The live surfaces sit 1/32
    # unit above the top and towards the player; no duplicate full drum geometry.
    for z in (4.5, 9.5):
        body.append(tile(4, 10.5, z, 12, 14.5, z+4, "mechanics"))
    machined("crusher", body, guard="sencly:block/crusher_guard", rail="sencly:block/crusher_rail",
             mechanics="sencly:block/crusher_mechanics")
