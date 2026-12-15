"""Rebuild the crusher-only 32px cast steel textures after PowerArt.

Usage: python tools/art/crusher_detail.py [--check]
"""
import argparse
from working_overlays import ROOT, animation, files, PX

STEEL = 0x616969
EDGE = 0xaab2af
SHADOW = 0x343b3c
SEAM = 0x23292b
BOLT = 0x848e89
BRASS = 0xa5875d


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
        files.pop(f'textures/block/{name}.png.mcmeta')


def guard():
    p = Panel(SEAM)
    p.bevel(1, 1, 30, 30, STEEL)
    p.rect(3, 3, 26, 2, 0x7e8782)
    p.rect(2, 26, 28, 3, SHADOW)
    p.rect(4, 27, 24, 1, 0x50595a)
    # Cast ribs divide the recessed, blackened screen over the moving parts.
    p.bevel(3, 6, 26, 19, 0x121819, SHADOW, EDGE)
    for y in range(8, 23, 4):
        p.bevel(5, y, 22, 3, 0x394345, 0x66736e, 0x272d2f)
    # Twin machined journal mounts. Corners chamfered at the native pixel grid.
    for x in (8, 23):
        p.rect(x-4, 10, 9, 10, SEAM)
        p.rect(x-3, 8, 7, 14, SEAM)
        p.rect(x-3, 10, 7, 10, STEEL)
        p.rect(x-2, 9, 5, 12, STEEL)
        p.rect(x-2, 9, 5, 1, EDGE)
        p.rect(x+2, 10, 1, 9, SHADOW)
        p.bevel(x-2, 12, 5, 6, 0x424d4e, BOLT, SEAM)
        p.bevel(x-1, 13, 3, 4, BRASS, 0xc9b08a, SHADOW)
        p.rect(x, 14, 1, 2, SEAM)
    for x in (4, 27):
        for y in (4, 27):
            p.bolt(x, y)
    p.save('crusher_guard')


def rail():
    p = Panel(SEAM)
    p.bevel(1, 1, 30, 30, 0x646d6a)
    p.rect(4, 2, 2, 28, 0xa9b2aa)
    p.rect(7, 2, 1, 28, 0x77847e)
    p.rect(25, 2, 3, 28, SHADOW)
    for y in (4, 14, 24):
        p.bevel(7, y, 18, 5, 0x54605e)
        p.bevel(9, y+1, 14, 3, 0x434e4d, SHADOW, BOLT)
    for y in (3, 28):
        p.bolt(10, y)
        p.bolt(21, y)
    # The band marks only the tool-side lip instead of painting the whole steel lid.
    p.rect(27, 5, 2, 22, 0x8b714d)
    for y in (5, 10, 15, 20, 25):
        p.rect(27, y, 2, 2, 0xb79b63)
    p.save('crusher_rail')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    guard()
    rail()
    for path, content in files.items():
        if args.check:
            if (ROOT / path).read_bytes() != content:
                raise SystemExit(f'Out of date: {path}')
        else:
            (ROOT / path).write_bytes(content)
    print(f'{"Checked" if args.check else "Generated"} {len(files)} cast steel panels')
