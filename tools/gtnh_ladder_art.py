"""32x32 GTNH-style pixel art for the MV..LuV component ladder (crisp, no anti-aliasing).

Run from the repository root: python -B tools/gtnh_ladder_art.py
Writes src/main/resources/assets/sencly/textures/item/<id>.png and a preview sheet under .build/.
"""
from __future__ import annotations

import math
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/assets/sencly/textures/item"
PREVIEW = ROOT / ".build/gtnh_ladder_preview.png"

PALS = {
    "lv": dict(out=(20, 28, 40), dk=(40, 60, 82), base=(64, 100, 138), light=(114, 156, 198), hi=(216, 236, 255), acc=(62, 166, 255), glow=(120, 220, 255)),
    "mv": dict(out=(36, 16, 22), dk=(86, 30, 40), base=(146, 50, 62), light=(198, 88, 96), hi=(255, 206, 186), acc=(255, 108, 94), glow=(255, 170, 124)),
    "hv": dict(out=(38, 28, 12), dk=(88, 64, 22), base=(155, 113, 37), light=(214, 165, 68), hi=(255, 240, 178), acc=(255, 210, 74), glow=(255, 238, 153)),
    "ev": dict(out=(26, 20, 44), dk=(56, 38, 94), base=(98, 68, 162), light=(156, 124, 214), hi=(234, 222, 255), acc=(192, 140, 255), glow=(222, 184, 255)),
    "iv": dict(out=(16, 36, 28), dk=(32, 78, 58), base=(48, 126, 92), light=(90, 186, 140), hi=(214, 255, 234), acc=(95, 242, 168), glow=(150, 255, 204)),
    "luv": dict(out=(30, 34, 41), dk=(76, 86, 98), base=(140, 152, 168), light=(204, 214, 226), hi=(255, 255, 255), acc=(236, 246, 255), glow=(255, 255, 255)),
}

TIERS = ["lv", "mv", "hv", "ev", "iv", "luv"]
COMPONENTS = ["motor", "pump", "piston", "conveyor", "robot_arm"]
SIMPLE = ["cable_mv", "cable_hv", "cable_ev", "cable_iv", "cable_luv",
          "circuit_mv", "circuit_hv", "circuit_ev", "circuit_iv", "circuit_luv",
          "hull_mv", "hull_hv", "hull_ev", "hull_iv", "hull_luv"]
SPECIAL = ["magnet", "magnetic_coil", "graphene", "carbon_nanotube", "organic_crystal", "titanium_crystal",
           "casimir_crystal", "strange_matter", "antimatter", "critical_photon", "annihilation_sphere",
           "antimatter_fuel_rod", "artificial_star_core", "matrix_white"]


def canvas():
    return Image.new("RGBA", (32, 32), (0, 0, 0, 0))


def px(im, x, y, c):
    if 0 <= x < 32 and 0 <= y < 32:
        im.putpixel((x, y), (c[0], c[1], c[2], 255))


def clear(im, x, y):
    if 0 <= x < 32 and 0 <= y < 32:
        im.putpixel((x, y), (0, 0, 0, 0))


def rect(im, x0, y0, x1, y1, c):
    for yy in range(y0, y1 + 1):
        for xx in range(x0, x1 + 1):
            px(im, xx, yy, c)


def poly(im, pts, c):
    ys = [p[1] for p in pts]
    for y in range(min(ys), max(ys) + 1):
        xs = []
        yc = y + 0.5
        for i in range(len(pts)):
            x1, y1 = pts[i]
            x2, y2 = pts[(i + 1) % len(pts)]
            if (y1 > yc) != (y2 > yc):
                xs.append(x1 + (x2 - x1) * (yc - y1) / (y2 - y1))
        xs.sort()
        for i in range(0, len(xs) - 1, 2):
            for x in range(int(round(xs[i])), int(round(xs[i + 1])) + 1):
                px(im, x, y, c)


def ellipse(im, x0, y0, x1, y1, c):
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    rx, ry = (x1 - x0) / 2, (y1 - y0) / 2
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if rx > 0 and ry > 0 and ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 <= 1.0:
                px(im, x, y, c)


def line(im, x0, y0, x1, y1, c, thick=1):
    steps = max(abs(x1 - x0), abs(y1 - y0), 1)
    for i in range(steps + 1):
        x = round(x0 + (x1 - x0) * i / steps)
        y = round(y0 + (y1 - y0) * i / steps)
        if thick <= 1:
            px(im, x, y, c)
        else:
            rect(im, x - thick // 2, y - thick // 2, x + thick // 2, y + thick // 2, c)


# ------------------------------------------------------------------ component sprites
def motor(p):
    im = canvas()
    rect(im, 23, 13, 28, 18, p["out"]); rect(im, 24, 14, 28, 17, p["dk"]); rect(im, 24, 14, 27, 14, p["light"])
    rect(im, 4, 8, 23, 23, p["out"]); rect(im, 5, 9, 22, 22, p["base"])
    rect(im, 5, 9, 22, 10, p["light"]); rect(im, 6, 9, 21, 9, p["hi"]); rect(im, 5, 21, 22, 22, p["dk"])
    for x in (8, 11, 16, 19):
        rect(im, x, 11, x, 20, p["dk"]); rect(im, x + 1, 11, x + 1, 20, p["light"] if x not in (16, 19) else p["base"])
    rect(im, 4, 11, 4, 20, p["dk"]); rect(im, 5, 12, 5, 19, p["light"])
    rect(im, 12, 13, 15, 18, p["out"]); rect(im, 13, 14, 14, 17, p["acc"]); rect(im, 13, 14, 13, 15, p["glow"])
    px(im, 21, 11, p["hi"]); px(im, 6, 20, p["dk"])
    return im


def pump(p):
    im = canvas()
    rect(im, 21, 6, 28, 10, p["out"]); rect(im, 22, 7, 28, 9, p["base"]); rect(im, 22, 7, 27, 7, p["light"])
    rect(im, 3, 22, 10, 27, p["out"]); rect(im, 4, 23, 9, 26, p["dk"]); rect(im, 4, 23, 8, 23, p["light"])
    ellipse(im, 5, 4, 24, 23, p["out"]); ellipse(im, 6, 5, 23, 22, p["dk"]); ellipse(im, 7, 6, 22, 21, p["base"])
    ellipse(im, 9, 8, 17, 15, p["light"]); ellipse(im, 10, 9, 15, 13, p["base"])
    for dx, dy in ((0, -1), (1, 0), (0, 1), (-1, 0)):
        for k in range(4, 8):
            px(im, 15 + dx * k + (1 if dx == 0 else 0), 14 + dy * k + (1 if dy == 0 else 0), p["hi"])
            px(im, 14 + dx * k + (1 if dx == 0 else 0), 14 + dy * k + (1 if dy == 0 else 0), p["acc"])
    ellipse(im, 13, 12, 17, 16, p["out"]); ellipse(im, 14, 13, 16, 15, p["acc"]); px(im, 15, 13, p["glow"])
    px(im, 8, 9, p["hi"]); px(im, 9, 8, p["hi"])
    return im


def piston(p):
    im = canvas()
    rect(im, 6, 4, 26, 9, p["out"]); rect(im, 7, 5, 25, 8, p["base"])
    rect(im, 7, 5, 25, 5, p["light"]); rect(im, 8, 5, 23, 5, p["hi"]); rect(im, 7, 8, 25, 8, p["dk"])
    rect(im, 10, 6, 22, 7, p["acc"])
    rect(im, 14, 9, 18, 21, p["out"]); rect(im, 15, 9, 17, 21, p["base"])
    rect(im, 15, 9, 15, 21, p["light"]); rect(im, 17, 9, 17, 21, p["dk"])
    rect(im, 5, 20, 27, 28, p["out"]); rect(im, 6, 21, 26, 27, p["base"])
    rect(im, 6, 21, 26, 21, p["light"]); rect(im, 6, 26, 26, 27, p["dk"])
    rect(im, 12, 23, 20, 26, p["out"]); rect(im, 13, 24, 19, 25, p["acc"]); rect(im, 14, 24, 15, 24, p["glow"])
    px(im, 8, 24, p["hi"]); px(im, 23, 24, p["hi"])
    return im


def conveyor(p):
    im = canvas()
    rect(im, 4, 8, 27, 24, p["out"])
    rect(im, 5, 9, 26, 23, p["dk"])
    rect(im, 6, 10, 25, 12, p["base"]); rect(im, 7, 10, 24, 10, p["light"])
    rect(im, 6, 19, 25, 21, p["base"]); rect(im, 7, 21, 24, 21, p["dk"])
    ellipse(im, 6, 12, 13, 20, p["out"]); ellipse(im, 7, 13, 12, 19, p["light"]); ellipse(im, 8, 14, 11, 18, p["dk"]); ellipse(im, 9, 15, 10, 17, p["acc"])
    ellipse(im, 18, 12, 25, 20, p["out"]); ellipse(im, 19, 13, 24, 19, p["light"]); ellipse(im, 20, 14, 23, 18, p["dk"]); ellipse(im, 21, 15, 22, 17, p["acc"])
    for x in (14, 17):
        px(im, x, 11, p["hi"]); px(im, x + 1, 11, p["hi"]); px(im, x, 20, p["hi"]); px(im, x + 1, 20, p["hi"])
    px(im, 5, 11, p["acc"]); px(im, 26, 11, p["acc"]); px(im, 5, 20, p["acc"]); px(im, 26, 20, p["acc"])
    return im


def robot_arm(p):
    im = canvas()
    rect(im, 4, 22, 13, 28, p["out"]); rect(im, 5, 23, 12, 27, p["base"]); rect(im, 5, 23, 12, 23, p["light"])
    rect(im, 7, 25, 10, 26, p["acc"]); px(im, 8, 25, p["glow"])
    line(im, 9, 22, 14, 15, p["out"], 5); line(im, 9, 22, 14, 15, p["base"], 3); line(im, 8, 21, 13, 14, p["light"], 1)
    ellipse(im, 11, 10, 19, 18, p["out"]); ellipse(im, 12, 11, 18, 17, p["base"]); ellipse(im, 14, 13, 16, 15, p["acc"]); px(im, 15, 13, p["glow"])
    line(im, 17, 12, 23, 7, p["out"], 5); line(im, 17, 12, 23, 7, p["base"], 3); line(im, 17, 11, 22, 6, p["light"], 1)
    rect(im, 21, 4, 28, 6, p["out"]); rect(im, 22, 4, 27, 5, p["base"]); rect(im, 23, 5, 26, 5, p["hi"])
    rect(im, 21, 6, 23, 10, p["out"]); rect(im, 22, 7, 22, 9, p["light"])
    rect(im, 26, 6, 28, 10, p["out"]); rect(im, 27, 7, 27, 9, p["light"])
    rect(im, 24, 6, 25, 7, p["acc"])
    return im


def circuit(p):
    im = canvas()
    rect(im, 3, 5, 28, 26, p["out"])
    board = (p["dk"][0] + 8, p["dk"][1] + 10, p["dk"][2] + 8)
    rect(im, 4, 6, 27, 25, board)
    rect(im, 5, 7, 26, 8, p["base"])
    for x in range(6, 27, 4):
        px(im, x, 9, p["acc"]); px(im, x, 10, p["acc"]); px(im, x, 11, p["acc"])
    rect(im, 10, 11, 21, 21, p["out"]); rect(im, 11, 12, 20, 20, p["dk"]); rect(im, 12, 13, 19, 19, p["base"])
    rect(im, 13, 14, 18, 18, p["light"]); rect(im, 14, 15, 17, 17, p["acc"]); rect(im, 15, 15, 16, 16, p["glow"])
    for y in (13, 16, 19):
        px(im, 8, y, p["hi"]); px(im, 9, y, p["hi"]); px(im, 22, y, p["hi"]); px(im, 23, y, p["hi"])
    for (x, y) in ((6, 17), (25, 17), (9, 23), (22, 23), (6, 10), (25, 10)):
        rect(im, x - 1, y - 1, x + 1, y + 1, p["out"]); rect(im, x, y, x, y + 1, p["acc"])
    rect(im, 24, 22, 26, 24, p["hi"]); px(im, 25, 23, p["out"])
    return im


def cable(p):
    im = canvas()
    ellipse(im, 4, 4, 27, 27, p["out"]); ellipse(im, 5, 5, 26, 26, p["base"])
    ellipse(im, 9, 9, 22, 22, p["out"]); ellipse(im, 10, 10, 21, 21, p["dk"])
    for k in range(0, 8):
        px(im, 7 + k, 8 + (k % 3), p["light"]); px(im, 24 - k, 23 - (k % 3), p["dk"])
        px(im, 7 + k, 23 - (k % 3), p["light"]); px(im, 24 - k, 8 + (k % 3), p["dk"])
    ellipse(im, 12, 12, 19, 19, p["base"]); ellipse(im, 14, 14, 17, 17, p["out"])
    rect(im, 21, 3, 27, 7, p["out"]); rect(im, 22, 4, 26, 6, p["base"]); rect(im, 23, 5, 25, 5, p["acc"])
    px(im, 8, 7, p["hi"]); px(im, 9, 6, p["hi"]); px(im, 10, 5, p["hi"])
    return im


def hull_block(p):
    im = canvas()
    poly(im, [(4, 9), (10, 4), (27, 4), (21, 9), (21, 25), (5, 25), (4, 23)], p["out"])
    poly(im, [(6, 9), (11, 5), (25, 5), (19, 9)], p["light"])
    poly(im, [(8, 8), (12, 6), (23, 6), (18, 8)], p["hi"])
    poly(im, [(5, 10), (19, 10), (19, 24), (6, 24), (5, 22)], p["base"])
    poly(im, [(6, 10), (7, 10), (7, 23), (6, 22)], p["light"])
    poly(im, [(6, 22), (19, 22), (19, 24), (6, 24)], p["dk"])
    poly(im, [(20, 10), (26, 5), (26, 19), (20, 24)], p["dk"])
    poly(im, [(21, 11), (25, 7), (25, 12), (21, 16)], p["base"])
    poly(im, [(11, 12), (17, 12), (17, 15), (11, 15)], p["out"])
    poly(im, [(12, 13), (16, 13), (16, 14), (12, 14)], p["acc"])
    for y in (17, 19):
        rect(im, 10, y, 16, y, p["dk"]); rect(im, 11, y, 15, y, p["out"])
    for (x, y) in ((7, 12), (18, 12), (7, 20), (18, 20)):
        px(im, x, y, p["hi"])
    px(im, 22, 6, p["hi"]); px(im, 8, 6, p["hi"])
    return im


# ------------------------------------------------------------------ material sprites
def draw_gem(im, pal, cx=16, top=4, bottom=28, half=9):
    pts = [(cx, top), (cx + half, top + 8), (cx + half - 2, bottom - 6), (cx, bottom), (cx - half + 2, bottom - 6), (cx - half, top + 8)]
    poly(im, [(x + 1, y + 1) for x, y in pts], (10, 12, 16))
    poly(im, pts, pal["out"])
    poly(im, [(cx, top + 1), (cx + half - 1, top + 8), (cx, top + 10), (cx - half + 1, top + 8)], pal["light"])
    poly(im, [(cx, top + 1), (cx, top + 10), (cx - half + 1, top + 8)], pal["hi"])
    poly(im, [(cx, top + 10), (cx + half - 1, top + 8), (cx + half - 2, bottom - 7), (cx + 1, bottom - 1)], pal["base"])
    poly(im, [(cx, top + 10), (cx + 1, bottom - 1), (cx - half + 2, bottom - 7), (cx - half + 1, top + 8)], pal["dk"])
    line(im, cx, top + 11, cx, bottom - 3, pal["light"])
    line(im, cx - half + 3, top + 9, cx - 1, bottom - 8, pal["acc"])


def material(iid):
    im = canvas()
    if iid == "magnet":
        red, redL, redD, out, silver, silverL, silverD = (170, 52, 46), (224, 92, 76), (110, 30, 34), (36, 18, 22), (190, 196, 204), (240, 244, 248), (110, 118, 130)
        rect(im, 7, 5, 25, 25, out)
        rect(im, 8, 6, 12, 24, red); rect(im, 20, 6, 24, 24, red)
        rect(im, 8, 19, 24, 24, red)
        for yy in range(20, 24):
            for xx in range(13, 20):
                clear(im, xx, yy)
        rect(im, 8, 6, 12, 11, silver); rect(im, 20, 6, 24, 11, silver)
        rect(im, 8, 6, 9, 11, silverL); rect(im, 20, 6, 21, 11, silverL)
        rect(im, 8, 11, 12, 11, silverD); rect(im, 20, 11, 24, 11, silverD)
        rect(im, 9, 13, 9, 17, redL); rect(im, 21, 13, 21, 17, redL)
        rect(im, 10, 23, 14, 23, redL)
        px(im, 10, 7, silverL); px(im, 22, 7, silverL)
    elif iid == "magnetic_coil":
        out, copper, copperD, copperL, hi = (42, 24, 16), (188, 118, 62), (120, 68, 36), (238, 170, 100), (255, 230, 178)
        ellipse(im, 4, 6, 27, 25, out); ellipse(im, 5, 7, 26, 24, copper)
        ellipse(im, 10, 11, 21, 21, out)
        for yy in range(11, 22):
            for xx in range(10, 22):
                if ((xx - 15.5) / 4.6) ** 2 + ((yy - 15.5) / 4.6) ** 2 <= 1:
                    clear(im, xx, yy)
        for x in range(7, 25, 3):
            px(im, x, 8, copperD); px(im, x, 23, copperD)
        for x in range(8, 24, 3):
            px(im, x, 7, copperL); px(im, x, 9, copperL)
        rect(im, 23, 3, 28, 6, out); rect(im, 24, 4, 27, 5, copperL)
        rect(im, 3, 23, 8, 28, out); rect(im, 4, 24, 7, 27, copperL)
        rect(im, 12, 6, 19, 7, hi)
        px(im, 7, 9, hi); px(im, 24, 22, copperD)
    elif iid == "graphene":
        out, c1, c2, c3 = (22, 30, 40), (78, 102, 124), (142, 174, 198), (226, 244, 255)

        def hexagon(cx, cy, r, col):
            pts = [(cx + round(r * 1.0 * dx), cy + round(r * 0.58 * dy)) for dx, dy in ((1, 0), (0.5, 1), (-0.5, 1), (-1, 0), (-0.5, -1), (0.5, -1))]
            for i in range(6):
                line(im, *pts[i], *pts[(i + 1) % 6], col, 1)

        for (cx, cy) in ((16, 7), (10, 11), (22, 11), (16, 15), (10, 19), (22, 19), (16, 23)):
            hexagon(cx, cy, 5, out)
            hexagon(cx, cy, 4, c2 if (cx + cy) % 3 == 0 else c1)
        for (cx, cy) in ((16, 7), (10, 19), (22, 19)):
            ellipse(im, cx - 1, cy - 1, cx + 1, cy + 1, c3)
        px(im, 15, 4, c3); px(im, 25, 20, c3)
    elif iid == "carbon_nanotube":
        out, dk, base, light, hi = (18, 26, 32), (44, 64, 74), (78, 112, 126), (142, 190, 204), (228, 250, 255)
        rect(im, 9, 4, 22, 27, out)
        rect(im, 10, 5, 21, 26, dk)
        rect(im, 11, 5, 12, 26, base); rect(im, 11, 5, 11, 26, light)
        rect(im, 19, 5, 21, 26, base); rect(im, 21, 5, 21, 26, dk)
        for y in (8, 12, 16, 20, 24):
            rect(im, 11, y, 21, y, out); rect(im, 12, y + 1, 20, y + 1, base)
            px(im, 13, y, hi); px(im, 18, y, hi)
        ellipse(im, 10, 3, 21, 7, out); ellipse(im, 11, 4, 20, 6, dk)
        px(im, 13, 10, hi); px(im, 17, 14, hi); px(im, 15, 18, base)
    elif iid == "organic_crystal":
        pal = dict(out=(18, 44, 26), dk=(40, 110, 58), base=(78, 170, 78), light=(146, 226, 118), hi=(230, 255, 192), acc=(255, 232, 128))
        draw_gem(im, pal)
        px(im, 22, 7, pal["hi"]); px(im, 25, 12, pal["hi"]); px(im, 7, 16, pal["acc"])
    elif iid == "titanium_crystal":
        pal = dict(out=(24, 32, 50), dk=(64, 88, 124), base=(116, 150, 190), light=(172, 204, 234), hi=(238, 250, 255), acc=(120, 230, 255))
        draw_gem(im, pal)
        px(im, 23, 6, pal["hi"]); px(im, 8, 18, pal["acc"]); px(im, 19, 25, pal["acc"])
    elif iid == "casimir_crystal":
        pal = dict(out=(34, 18, 50), dk=(88, 44, 132), base=(146, 84, 204), light=(202, 150, 246), hi=(248, 232, 255), acc=(255, 132, 232))
        draw_gem(im, pal, half=8)
        for i in range(12):
            a = i * 0.52
            px(im, int(16 + 12 * math.cos(a)), int(16 + 4.6 * math.sin(a)), pal["acc"])
            px(im, int(16 + 12 * math.cos(a + 0.25)), int(16 + 4.6 * math.sin(a + 0.25)), pal["light"])
        rect(im, 15, 14, 16, 16, pal["hi"])
    elif iid == "strange_matter":
        out, dk, base, light, acc, glow = (22, 14, 38), (54, 30, 88), (96, 52, 148), (158, 98, 218), (255, 110, 240), (255, 200, 255)
        ellipse(im, 5, 5, 26, 26, out); ellipse(im, 6, 6, 25, 25, dk); ellipse(im, 8, 8, 23, 23, base)
        ellipse(im, 11, 10, 22, 21, dk); ellipse(im, 12, 11, 19, 18, light)
        for (x, y, c) in ((14, 12, acc), (15, 11, glow), (16, 11, acc), (17, 12, acc), (18, 13, acc), (19, 15, acc), (18, 17, glow), (17, 18, acc), (15, 19, acc), (13, 18, acc), (12, 17, light), (11, 15, acc), (12, 13, light)):
            px(im, x, y, c)
        px(im, 9, 9, glow); px(im, 22, 22, acc); px(im, 20, 23, light)
    elif iid == "antimatter":
        out, dk, base, light, acc, glow = (26, 12, 36), (72, 24, 96), (136, 44, 168), (206, 92, 240), (255, 92, 222), (255, 224, 255)
        ellipse(im, 4, 4, 27, 27, out); ellipse(im, 5, 5, 26, 26, dk); ellipse(im, 8, 8, 23, 23, base)
        ellipse(im, 11, 11, 20, 20, out); ellipse(im, 12, 12, 19, 19, acc); ellipse(im, 14, 13, 17, 16, glow)
        for (x, y) in ((5, 15), (6, 12), (8, 8), (12, 5), (16, 4), (21, 6), (24, 9), (26, 14), (26, 18), (23, 22), (20, 25), (15, 27), (10, 26), (6, 22)):
            px(im, x, y, light if (x + y) % 2 else acc)
        px(im, 15, 15, (255, 255, 255)); px(im, 13, 10, glow); px(im, 22, 21, acc)
    elif iid == "critical_photon":
        out, gold, yellow, white, core = (46, 40, 18), (206, 170, 66), (255, 228, 128), (255, 252, 228), (120, 236, 255)
        for (dx, dy, ln) in ((1, 0, 11), (-1, 0, 11), (0, 1, 11), (0, -1, 11), (1, 1, 8), (-1, 1, 8), (1, -1, 8), (-1, -1, 8)):
            for k in range(4, ln):
                px(im, 16 + dx * k, 16 + dy * k, yellow if k % 2 else white)
                if dx and dy:
                    px(im, 16 + dx * k + 1, 16 + dy * k, gold)
        ellipse(im, 9, 9, 22, 22, out); ellipse(im, 10, 10, 21, 21, gold); ellipse(im, 11, 11, 20, 20, yellow)
        ellipse(im, 13, 13, 18, 18, white); ellipse(im, 14, 14, 17, 17, core); rect(im, 15, 15, 16, 16, (255, 255, 255))
        px(im, 8, 8, white); px(im, 24, 24, white); px(im, 24, 8, yellow); px(im, 8, 24, yellow)
    elif iid == "annihilation_sphere":
        out, dk, base = (16, 20, 32), (40, 52, 74), (78, 98, 128)
        ellipse(im, 6, 6, 25, 25, out); ellipse(im, 7, 7, 24, 24, dk); ellipse(im, 9, 9, 22, 22, base)
        ellipse(im, 11, 11, 20, 20, dk); ellipse(im, 12, 12, 19, 19, (255, 120, 220))
        ring1 = [(5, 13), (7, 10), (11, 8), (16, 7), (21, 8), (25, 10), (27, 13), (25, 16), (21, 18), (16, 19), (11, 18), (7, 16), (5, 15)]
        for (x, y) in ring1:
            px(im, x, y, (120, 240, 255)); px(im, 31 - x, 32 - y, (255, 214, 110))
        for (x, y) in ((12, 5), (15, 6), (18, 8), (20, 12), (20, 18), (18, 24), (15, 26), (12, 27), (9, 26), (7, 23), (6, 19), (8, 14), (9, 9)):
            px(im, x, y, (180, 250, 255))
        ellipse(im, 14, 14, 17, 17, (255, 236, 255))
        px(im, 10, 10, (255, 255, 255))
    elif iid == "antimatter_fuel_rod":
        out, dk, base, light, hi, acc, glow = (22, 16, 34), (56, 48, 78), (98, 94, 132), (164, 166, 200), (236, 240, 255), (255, 82, 214), (255, 210, 255)
        rect(im, 9, 4, 22, 27, out)
        rect(im, 11, 3, 20, 28, out); rect(im, 12, 4, 19, 27, base); rect(im, 12, 4, 19, 7, light); rect(im, 12, 24, 19, 27, dk)
        rect(im, 13, 8, 18, 23, out); rect(im, 14, 9, 17, 22, acc); rect(im, 15, 10, 16, 21, glow)
        rect(im, 13, 13, 18, 14, hi); rect(im, 13, 17, 18, 17, hi)
        rect(im, 14, 4, 15, 7, hi); rect(im, 14, 24, 15, 27, base)
        rect(im, 7, 9, 8, 22, out); rect(im, 23, 9, 24, 22, out)
        rect(im, 12, 2, 19, 3, out); rect(im, 12, 28, 19, 28, out)
        px(im, 15, 11, (255, 255, 255)); px(im, 15, 19, (255, 255, 255))
    elif iid == "artificial_star_core":
        out, dk, gold, light, acc, glow, white = (34, 28, 18), (78, 64, 38), (176, 144, 74), (232, 204, 122), (255, 216, 92), (255, 246, 196), (255, 255, 255)
        rect(im, 4, 9, 27, 24, out); rect(im, 5, 10, 26, 23, dk)
        rect(im, 4, 13, 6, 20, out); rect(im, 25, 13, 27, 20, out)
        rect(im, 5, 13, 6, 20, gold); rect(im, 25, 13, 26, 20, gold)
        rect(im, 10, 4, 21, 6, out); rect(im, 11, 5, 20, 5, light)
        rect(im, 10, 26, 21, 28, out); rect(im, 11, 27, 20, 27, light)
        ellipse(im, 8, 8, 23, 23, out); ellipse(im, 9, 9, 22, 22, (60, 42, 26)); ellipse(im, 11, 11, 20, 20, acc)
        ellipse(im, 13, 12, 18, 17, glow); ellipse(im, 14, 13, 17, 16, white); rect(im, 15, 14, 16, 15, (255, 255, 255))
        for (x, y) in ((16, 9), (16, 22), (9, 16), (22, 16)):
            px(im, x, y, white)
        px(im, 7, 11, light); px(im, 24, 22, light); px(im, 20, 6, glow)
    elif iid == "matrix_white":
        pal = dict(out=(28, 32, 40), dk=(96, 108, 124), base=(160, 172, 190), light=(220, 230, 242), hi=(255, 255, 255), acc=(150, 226, 255))
        draw_gem(im, pal, top=3, bottom=29, half=9)
        for (dx, dy, c) in ((-5, 0, (80, 160, 255)), (5, 0, (255, 100, 90)), (0, -4, (255, 214, 90)), (-3, 4, (190, 130, 255)), (3, 4, (100, 240, 170))):
            ellipse(im, 15 + dx, 13 + dy, 17 + dx, 15 + dy, c)
        ellipse(im, 15, 14, 17, 16, (255, 255, 255))
    return im


def validate(im, name):
    # crisp alpha only; at least 2px clear margin on all sides
    for y in range(32):
        for x in range(32):
            a = im.getpixel((x, y))[3]
            if a not in (0, 255):
                raise AssertionError(f"{name}: semi-transparent pixel at {x},{y}")
            if a == 255 and min(x, 31 - x, y, 31 - y) < 2:
                raise AssertionError(f"{name}: violates 2px safe margin at {x},{y}")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    images = {}
    for tier in TIERS:
        p = PALS[tier]
        for comp in COMPONENTS:
            iid = f"{comp}_{tier}"
            im = {"motor": motor, "pump": pump, "piston": piston, "conveyor": conveyor, "robot_arm": robot_arm}[comp](p)
            validate(im, iid)
            im.save(OUT / f"{iid}.png")
            images[iid] = im
    for iid in SIMPLE:
        tier = iid.split("_")[1]
        p = PALS[tier]
        kind = iid.split("_")[0]
        im = {"cable": cable, "circuit": circuit, "hull": hull_block}[kind](p)
        validate(im, iid)
        im.save(OUT / f"{iid}.png")
        images[iid] = im
    for iid in SPECIAL:
        im = material(iid)
        validate(im, iid)
        im.save(OUT / f"{iid}.png")
        images[iid] = im
    # contact sheet for visual review (not shipped in the jar)
    PREVIEW.parent.mkdir(parents=True, exist_ok=True)
    names = list(images)
    cols = 10
    rows = (len(names) + cols - 1) // cols
    sheet = Image.new("RGBA", (cols * 72, rows * 88), (36, 42, 52, 255))
    draw = ImageDraw.Draw(sheet)
    for i, name in enumerate(names):
        cx, cy = (i % cols) * 72, (i // cols) * 88
        big = images[name].resize((64, 64), Image.NEAREST)
        sheet.alpha_composite(big, (cx + 4, cy + 4))
        draw.text((cx + 4, cy + 70), name[:11], fill=(220, 230, 240, 255))
    sheet.save(PREVIEW)
    print(f"gtnh_ladder_art: wrote {len(images)} textures, preview -> {PREVIEW}")


if __name__ == "__main__":
    main()
