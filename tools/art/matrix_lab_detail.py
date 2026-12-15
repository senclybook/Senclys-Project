"""Generate only the Matrix Lab's 32x32 static panels, after PowerArt.

Run from any directory: python -B tools/art/matrix_lab_detail.py [--check].
The working UV, scan sprite, light, model and collision are not changed.
"""
import argparse
import struct
import zlib

from working_overlays import GLASS, PALETTE, ROOT, chunk

N = 32
BLACK = 0x242B30
SHADOW = 0x384247
FRAME = 0x536164
METAL = 0x758480
EDGE = 0x9AA69C
POLISH = 0xB8C2B5
ENAMEL = 0x89938C
BRASS = 0xA4865E
BRASS_LIGHT = 0xC0AA7C


class Tile:
    def __init__(self):
        self.pixels = [[BLACK] * N for _ in range(N)]

    def rect(self, x, y, w, h, c):
        assert 0 <= x < x + w <= N and 0 <= y < y + h <= N
        for row in self.pixels[y:y + h]:
            row[x:x + w] = [c] * w

    def bevel(self, x, y, w, h, lift, fill, shade):
        self.rect(x, y, w, h, shade)
        self.rect(x, y, w - 1, h - 1, lift)
        self.rect(x + 1, y + 1, w - 2, h - 2, fill)

    def screw(self, x, y):
        self.rect(x, y, 2, 2, SHADOW)
        self.rect(x, y, 1, 1, POLISH)
        self.rect(x + 1, y, 1, 1, FRAME)

    def shell(self):
        self.bevel(1, 1, 30, 30, EDGE, FRAME, SHADOW)
        self.bevel(2, 2, 28, 28, POLISH, ENAMEL, BLACK)
        # Lighter falloff at the upper edge; no scattered decorative pixel noise.
        self.rect(4, 3, 24, 1, EDGE)
        self.rect(4, 28, 24, 1, METAL)
        for x in (3, 27):
            for y in (3, 27):
                self.screw(x, y)

    def png(self):
        scan = b''.join(b'\x00' + b''.join(c.to_bytes(3, 'big') for c in row)
                        for row in self.pixels)
        header = struct.pack('>IIBBBBB', N, N, 8, 2, 0, 0, 0)
        return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', header)
                + chunk(b'IDAT', zlib.compress(scan, 9)) + chunk(b'IEND', b''))


def side():
    t = Tile()
    t.shell()
    # Cast retaining frame, inner brass seats and the sealed glass chamber.
    t.bevel(5, 5, 22, 16, EDGE, FRAME, BLACK)
    t.bevel(6, 6, 20, 14, SHADOW, 0x253B44, METAL)
    t.rect(7, 6, 18, 1, 0x557681)
    t.rect(7, 7, 2, 10, 0x304D57)
    t.rect(23, 7, 1, 10, 0x192D36)
    t.rect(24, 7, 1, 10, 0x3A5660)
    t.rect(8, 7, 1, 5, 0x5F8288)
    for y, row in enumerate(GLASS, 7):
        for x, p in enumerate(row, 9):
            t.rect(x, y, 1, 1, PALETTE[ord(p) - ord('a')])
    # Lower chamber cradle and two clamp brackets stay outside the scan inset.
    t.rect(8, 17, 16, 1, 0x17292F)
    t.rect(9, 18, 14, 1, 0x56737A)
    for x in (9, 21):
        t.rect(x, 17, 2, 1, BRASS)
    t.rect(13, 17, 6, 1, 0x647D7D)
    for x in (3, 27):
        t.rect(x, 8, 2, 9, SHADOW)
        t.rect(x, 9, 1, 6, METAL)
        t.rect(x, 9, 2, 1, BRASS_LIGHT)
        t.rect(x, 15, 2, 1, BRASS)

    # Ceramic research cartridges and the lab's recessed sample drawer.
    t.bevel(5, 22, 22, 6, METAL, FRAME, BLACK)
    for x, color, highlight in ((6, 0x4F7990, 0x8EAFBF),
                                (11, 0x95604F, 0xC08770),
                                (16, 0x9B814C, 0xC6AE74)):
        t.bevel(x, 23, 4, 4, SHADOW, color, BLACK)
        t.rect(x + 1, 24, 2, 1, highlight)
    t.rect(21, 23, 5, 3, BLACK)
    t.rect(22, 24, 3, 1, BRASS)
    t.rect(21, 26, 5, 1, METAL)
    return t


def top():
    t = Tile()
    t.shell()
    # Recessed insulating deck, clamp channels and a glass inspection port.
    t.bevel(5, 5, 22, 22, EDGE, FRAME, BLACK)
    t.bevel(6, 6, 20, 20, SHADOW, 0x434F4F, METAL)
    for x in (8, 22):
        t.rect(x, 9, 2, 14, BLACK)
        t.rect(x, 9, 1, 14, METAL)
    for x in (7, 22):
        for y in (7, 22):
            t.bevel(x, y, 3, 3, BRASS_LIGHT, BRASS, SHADOW)
    for y in (8, 22):
        t.bevel(12, y, 8, 3, METAL, BLACK, FRAME)
        t.rect(14, y + 1, 4, 1, SHADOW)
    t.bevel(10, 10, 12, 12, POLISH, FRAME, BLACK)
    t.bevel(11, 11, 10, 10, BRASS_LIGHT, BRASS, 0x574932)
    t.bevel(12, 12, 8, 8, SHADOW, 0x3F6770, BRASS)
    t.rect(13, 13, 6, 1, 0x698A88)
    t.rect(13, 14, 1, 3, 0x698A88)
    t.rect(16, 16, 3, 3, 0x2B4751)
    t.rect(17, 17, 2, 1, 0x51737A)
    return t


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='compare committed faces')
    args = parser.parse_args()
    for name, face in (('matrix_lab', side()), ('matrix_lab_top', top())):
        path = ROOT / 'textures/block' / (name + '.png')
        if args.check:
            if not path.is_file() or path.read_bytes() != face.png():
                parser.exit(1, f'{path.name}: differs from generated face\n')
        else:
            path.write_bytes(face.png())


if __name__ == '__main__':
    main()
