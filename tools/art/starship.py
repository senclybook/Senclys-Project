"""Farstar ceramic armour, cockpit panels and drive ports on the workshop's 16 px/m grid."""
from math import hypot
from random import Random
from struct import pack
import zlib

CELL, COLS, ROWS = 64, 5, 5
WHITE, BONE, SHADOW = 0xf4f4eb, 0xe4e4da, 0x111927
BLACK, SLATE, STEEL, RIM = 0x172230, 0x233040, 0x546679, 0x9baab3
ORANGE, SUN, RUST = 0xf27d21, 0xff9b32, 0xb84714
ICE, AQUA = 0xccfff8, 0x24e4ee


class Patch:
    def __init__(self, w, h, *field):
        self.w, self.h = w, h
        rng = Random(733 + field[0])
        self.pixels = [[rng.choice(field) for _ in range(w)] for _ in range(h)]

    def fill(self, x, y, w, h, ink):
        assert 0 <= x <= x+w <= self.w and 0 <= y <= y+h <= self.h
        for row in self.pixels[y:y+h]:
            row[x:x+w] = [ink]*w

    def rim(self, high, low, inset=0):
        n = inset
        w, h = self.w-2*n, self.h-2*n
        self.fill(n, n, w, 1, high)
        self.fill(n, n, 1, h, high)
        self.fill(n, n+h-1, w, 1, low)
        self.fill(n+w-1, n, 1, h, low)

    def sample(self, x, y):
        return self.pixels[y*self.h//CELL][x*self.w//CELL]


def patches():
    porcelain = (0xeae8dc, 0xeae8dc, 0xe4e4da, 0xecece1, 0xe9e9e0)
    ink = (BLACK, 0x1a2533, 0x141f2d, 0x1a2533)
    amber = (ORANGE, 0xfe892d, 0xf78220, 0xf58525)
    tiles = {
        0: Patch(64, 64, *porcelain), 1: Patch(64, 64, STEEL, 0x495c6d, 0x506273),
        2: Patch(64, 64, *ink), 3: Patch(64, 64, *amber),
        5: Patch(64, 64, 0xab672b, 0xce8237, 0xd99343, 0xe3a656),
        7: Patch(64, 64, RIM, 0x98a7b1, 0xa8b5bb), 15: Patch(1, 1, 0xffffff)
    }
    # Deep cooling vanes. Short pale rows give the recess a lip even in shade.
    for tile, w, h in ((4, 16, 16), (23, 24, 8)):
        p = tiles[tile] = Patch(w, h, SHADOW)
        p.rim(SHADOW, STEEL)
        for y in range(2, h-1, 3):
            p.fill(1, y, w-2, 1, STEEL)
            p.fill(1, y+1, w-2, 1, SLATE)

    p = tiles[6] = Patch(16, 12, 0x12334b)
    for y in range(12):
        p.fill(0, y, 16, 1, (0x091b31, 0x0c2942, 0x103754, 0x164e6a)[y//3])
        p.fill(9-y//2, y, 3, 1, (0x13334a, 0x194566, 0x226081, 0x277692)[y//3])
        p.fill(13-y//2, y, 1, 1, 0x1a4b6c)
    p.fill(0, 9, 16, 1, 0x3884a4)
    p.fill(0, 10, 16, 2, 0x102231)
    p.rim(SHADOW, BLACK)

    # The cargo lock and its two mechanical latches.
    p = tiles[8] = Patch(22, 20, *ink)
    p.rim(SHADOW, RIM)
    p.rim(STEEL, SLATE, 1)
    for x in (3, 12):
        p.fill(x, 3, 7, 13, 0x31465a)
        p.fill(x, 3, 7, 1, 0x638092)
        for y in (5, 9, 13):
            p.fill(x, y, 7, 1, SLATE)
        p.fill(x+1, 16, 5, 1, ORANGE)
    p.fill(8, 8, 6, 5, BLACK)
    p.fill(9, 9, 4, 3, STEEL)
    p.fill(10, 10, 2, 1, AQUA)

    p = tiles[9] = Patch(24, 16, *porcelain)
    p.rim(WHITE, RIM)
    for y, row in enumerate(("11110 11111","10010 00001","10010 00001","10010 00010",
                             "10010 00100","10010 01000","11110 01000")):
        for x, lit in enumerate(row):
            if lit == "1":
                p.fill(9+x, 4+y, 1, 1, SLATE)
    p.fill(2, 3, 3, 9, ORANGE)
    p.fill(6, 3, 1, 9, ORANGE)
    p.fill(9, 12, 11, 1, RIM)

    for tile, on in ((10, True), (19, False)):
        p = tiles[tile] = Patch(22, 16, SHADOW)
        for y in range(16):
            for x in range(22):
                u, v = min(x, 21-x), min(y, 15-y)
                k = min(u, v, u+v-3)
                if k >= 0:
                    palette = ((STEEL, 0x0c354f, 0x167aab, AQUA, 0x6cecff, ICE, 0xfaffff)
                               if on else (STEEL, BLACK, SHADOW, SLATE, 0x29495a, 0x316079, 0x3891af))
                    p.fill(x, y, 1, 1, palette[min(6,k)])
        for x in (5, 16):
            p.fill(x, 1, 1, 2, SHADOW)
            p.fill(x, 13, 1, 2, SHADOW)

    p = tiles[11] = Patch(32, 32, 0xffffff)
    for y in range(32):
        for x in range(32):
            r = hypot(x-15.5, y-15.5)/15.5
            p.pixels[y][x] |= round(max(0, 1-r)**2*255) << 24

    p = tiles[12] = Patch(48, 24, 0x071b26)
    p.rim(0x6799a3, 0x407583)
    for x in range(4, 46, 5):
        for y in range(2, 23, 2):
            p.fill(x, y, 1, 1, 0x154151)
    p.fill(3, 1, 9, 1, ORANGE)
    p.fill(34, 1, 9, 1, 0x318da4)

    p = tiles[13] = Patch(16, 4, *amber)
    for y in range(4):
        p.fill(1+y, y, 3, 1, BONE)
        p.fill(6+y, y, 3, 1, BONE)

    p = tiles[14] = Patch(12, 16, SHADOW)
    for x in (1, 5, 9):
        p.fill(x, 0, 2, 16, STEEL if x != 5 else RUST)
        p.fill(x, 0, 1, 16, RIM if x != 5 else SUN)
    for y in (2, 12):
        p.fill(0, y, 12, 2, SLATE)
        p.fill(0, y, 12, 1, STEEL)

    for tile, base, high, low in ((16, porcelain, WHITE, 0xa2afb3),
                                  (17, amber, SUN, RUST), (20, ink, 0x344355, SHADOW)):
        p = tiles[tile] = Patch(16, 16, *base)
        p.rim(high, low)
        for x, y in ((2, 2), (13, 13)):
            p.fill(x, y, 1, 1, low)
            p.fill(x, y+1, 1, 1, high)
    p = tiles[18] = Patch(24, 16, *amber)
    p.rim(SUN, RUST)
    for y in range(10):
        for x in (4, 10):
            p.fill(x+min(y, 9-y), 3+y, 3, 1, WHITE)
    p = tiles[21] = Patch(24, 8, *ink)
    for x in (2, 8, 14, 20):
        p.fill(x, 2, 3, 4, 0x1f5271)
        p.fill(x, 3, 3, 2, 0x82ddea)
        p.fill(x, 3, 1, 2, ICE)
    p = tiles[22] = Patch(16, 16, BLACK)
    for x in range(2, 15, 4):
        p.fill(x, 1, 2, 14, 0x43576c)
        p.fill(x, 1, 1, 14, STEEL)
    p.rim(0x718698, SHADOW)
    p = tiles[24] = Patch(14, 10, *ink)
    p.rim(STEEL, SHADOW)
    for x in (2, 5, 8, 11):
        p.fill(x, 2, 2, 6, 0x105972)
        p.fill(x, 3, 2, 2, AQUA)
        p.fill(x, 5, 2, 1, 0x318eaa)
    return tiles


def generate(destination):
    tiles = patches()
    raw = bytearray()
    for y in range(CELL*ROWS):
        raw.append(0)
        for x in range(CELL*COLS):
            tile = y//CELL*COLS + x//CELL
            c = tiles[tile].sample(x % CELL, y % CELL)
            raw.extend(((c >> 16) & 255, (c >> 8) & 255, c & 255, c >> 24 if tile == 11 else 255))

    def chunk(key, data):
        return pack(">I", len(data)) + key + data + pack(">I", zlib.crc32(key+data))

    header = pack(">IIBBBBB", CELL*COLS, CELL*ROWS, 8, 6, 0, 0, 0)
    output = destination / "textures/entity/starship_hull.png"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header)
                       + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
