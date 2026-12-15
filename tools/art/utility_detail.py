"""Generate the fluid/buffer-only face textures; leaves shared assets untouched."""
from argparse import ArgumentParser
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/sencly/textures/block'
BLACK = '#182126'
SEAM = '#263137'
SHADOW = '#39484e'
STEEL = '#586970'
MID = '#788990'
EDGE = '#a3b0ae'
HIGHLIGHT = '#cad4ce'
BRONZE = '#684730'
COPPER = '#a16b43'
GOLD = '#d4a267'
WATER = '#3b8794'
GLASS = '#70b8bd'
DEEP = '#1c4c57'


def panel():
    return Image.new('RGB', (32, 32), BLACK)


def rect(image, x, y, w, h, color):
    ImageDraw.Draw(image).rectangle((x, y, x+w-1, y+h-1), fill=color)


def rim(f, x, y, w, h, bright, body, dark):
    rect(f, x, y, w, h, dark)
    rect(f, x, y, w-1, h-1, bright)
    rect(f, x+1, y+1, w-2, h-2, body)


def bolt(f, x, y):
    rect(f, x, y, 2, 2, SEAM)
    rect(f, x, y, 1, 1, EDGE)


def shell():
    f = panel()
    rim(f, 1, 1, 30, 30, EDGE, STEEL, SHADOW)
    rim(f, 4, 5, 24, 22, SEAM, SHADOW, MID)
    for x in (2, 28):
        for y in (2, 28):
            bolt(f, x, y)
    return f


def pipe():
    # Preserve the atlas rectangles: junction 0,0..12,12; end 2,2..10,10;
    # arm section 12,0..20,10. Flange rings are at both ends of the arm.
    f = panel()
    rim(f, 0, 0, 12, 12, EDGE, STEEL, SHADOW)
    rim(f, 2, 2, 8, 8, GOLD, COPPER, BRONZE)
    rim(f, 3, 3, 6, 6, BRONZE, DEEP, GOLD)
    rect(f, 4, 4, 4, 1, WATER)
    rect(f, 4, 5, 4, 3, SEAM)
    for i, col in enumerate((SEAM, STEEL, EDGE, MID, STEEL, STEEL, SHADOW, SEAM)):
        rect(f, 12+i, 0, 1, 10, col)
    for y in (0, 7):
        rim(f, 12, y, 8, 3, GOLD, COPPER, BRONZE)
    return f


def motor():
    f = shell()
    # Pressed motor cover, three deep cooling fins, and a restrained brass latch.
    rim(f, 6, 7, 20, 18, EDGE, STEEL, SEAM)
    rim(f, 8, 9, 16, 14, SEAM, SHADOW, MID)
    for y in (10, 14, 18):
        rect(f, 9, y, 14, 2, BLACK)
        rect(f, 10, y+2, 12, 1, MID)
    for x in (5, 25):
        rim(f, x, 10, 3, 12, GOLD, COPPER, BRONZE)
    for x in (7, 23):
        bolt(f, x, 7)
        bolt(f, x, 23)
    return f


def pump_face(inlet):
    f = shell()
    rim(f, 7, 6, 18, 19, MID, STEEL, SEAM)
    rim(f, 9, 8, 14, 15, GOLD, COPPER, BRONZE)
    rim(f, 11, 10, 10, 11, BRONZE, DEEP if inlet else SEAM, GOLD)
    rect(f, 12, 11, 8, 1, WATER if inlet else COPPER)
    # Inbound chevron points toward the collar, outbound away from it.
    for x, y in ((12, 16), (14, 18), (16, 18), (18, 16)) if inlet else (
            (12, 15), (14, 13), (16, 13), (18, 15)):
        rect(f, x, y, 2, 2, GLASS if inlet else GOLD)
    for x in (8, 22):
        for y in (7, 22):
            bolt(f, x, y)
    return f


def tank():
    f = shell()
    # Tank barrel, independent retaining rings, and a deep cyan sight tube.
    rim(f, 5, 3, 22, 26, EDGE, MID, SEAM)
    rect(f, 7, 7, 3, 18, EDGE)
    rect(f, 23, 7, 2, 18, SHADOW)
    for y in (3, 25):
        rim(f, 2, y, 28, 4, GOLD, COPPER, BRONZE)
        for x in (4, 26):
            bolt(f, x, y+1)
    rim(f, 11, 7, 12, 18, SEAM, BLACK, EDGE)
    rim(f, 13, 8, 6, 16, MID, DEEP, BLACK)
    rect(f, 14, 10, 3, 12, WATER)
    rect(f, 14, 10, 1, 12, GLASS)
    for y, width in ((10, 3), (13, 2), (16, 3), (19, 2), (22, 3)):
        rect(f, 19, y, width, 1, HIGHLIGHT)
    return f


def buffer():
    f = shell()
    # Side profile: separate steel cell housings, inset electrical warning.
    for x in (5, 13, 21):
        rim(f, x, 6, 6, 20, EDGE, STEEL, SEAM)
        rect(f, x+1, 7, 1, 17, MID)
        for y in (7, 23):
            rim(f, x, y, 6, 3, GOLD, COPPER, BRONZE)
    rim(f, 9, 10, 14, 12, SEAM, BLACK, EDGE)
    rim(f, 11, 11, 10, 10, GOLD, COPPER, BRONZE)
    for x, y, w in ((16, 12, 2), (15, 13, 3), (14, 14, 3), (13, 15, 6),
                    (15, 16, 3), (14, 17, 3), (14, 18, 2), (13, 19, 2)):
        rect(f, x, y, w, 1, BLACK)
    return f


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    images = {
        'fluid_pipe_detail': pipe(),
        'fluid_motor_detail': motor(),
        'fluid_in_detail': pump_face(True),
        'fluid_out_detail': pump_face(False),
        'fluid_tank_detail': tank(),
        'accumulator_detail': buffer(),
    }
    for name, img in images.items():
        path = ASSETS / (name + '.png')
        if args.check:
            with Image.open(path) as old:
                if (old.mode, old.size, old.tobytes()) != (img.mode, img.size, img.tobytes()):
                    raise SystemExit(f'texture differs from generator: {path}')
        else:
            img.save(path, optimize=True)


if __name__ == '__main__':
    main()
