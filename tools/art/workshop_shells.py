"""Platework on the six assembled production halls.

The coordinates below are block sixteenths, with the centre of the controller's
bottom face at the origin. Positive z goes into the hall, as in WorkshopShapes.
Export at 1:4 so even the tall pump fits a vanilla baked model. All the faces
use native block-atlas materials and there are no world blocks in the shell.
"""
import factory_models as fm
from working_overlays import animation


def materials():
    def paint(name, pixel, steps=1):
        key = "bay_" + name
        fm.ALLOYS[key] = "sencly:block/" + key
        animation(key, steps, 3, pixel)

    def plate(name, hi, body, bevel, shade, pin):
        def pixel(x, y, _):
            if x == 0 or y == 0:
                return hi
            if x == 31 or y == 31:
                return shade
            if x == 30 or y == 30 or (x >= 25 and y >= 26 and x + y > 55):
                return bevel
            if x in (3, 4, 27, 28) and y in (3, 4, 27, 28):
                return pin if y in (3, 27) else bevel
            if x in (2, 29) and 12 <= y <= 19:
                return bevel
            if y == 2 and 8 <= x < 24:
                return hi
            return body
        paint(name, pixel)

    plate("ivory", 0xfafaf2, 0xf4f4eb, 0xe4e4da, 0x9baab3, 0x546679)
    plate("steel", 0x9baab3, 0x546679, 0x36485b, 0x233040, 0x172230)
    plate("keel", 0x546679, 0x233040, 0x172230, 0x111927, 0x9baab3)
    plate("brass", 0xffc06a, 0xf27d21, 0xe07122, 0x8c3c12, 0x6b2c0d)
    plate("blue", 0x63e4f7, 0x1e6078, 0x163d52, 0x111927, 0x0e2a3b)
    plate("copper", 0xff9b32, 0xe07122, 0xb54f16, 0x682a0e, 0x4c1d0a)

    def vent(x, y, _):
        if min(x, y, 31-x, 31-y) < 2:
            return 0x172230
        if x <= 3 or x >= 28:
            return 0x36485b
        return (0x111927, 0x9baab3, 0x546679, 0x36485b, 0x233040, 0x172230, 0x111927)[(y-2) % 7]
    paint("gill", vent)

    def trim(x, y, _):
        if y < 3 or y > 28:
            return 0x111927
        if y in (3, 28):
            return 0x233040
        if x in (0, 31) or (x in (15, 16) and 8 <= y <= 23):
            return 0x172230
        if 4 <= y <= 12:
            return 0xf4f4eb if y < 11 else 0xe4e4da
        if 13 <= y <= 14:
            return 0x233040
        if 15 <= y <= 25:
            return 0xfe892d if y == 15 else (0xe07122 if y == 25 else 0xf27d21)
        return 0x36485b
    paint("stripe", trim)
    paint("shade", lambda x, y, _: 0x0b131d if y < 20 else 0x111927)
    paint("lens", lambda x, y, _: 0x172230 if min(x, y, 31-x, 31-y) < 3 else
          (0x45768a if (x+y) % 32 in (9, 10, 11, 15) else (0x233040 if y < 18 else 0x1a2736)))

    # Only thin light guides and the furnace aperture pulse. White panelling never glows.
    def guide(name, colour, halo, edge):
        def pixel(x, y, f):
            if min(x, y, 31-x, 31-y) <= 1:
                return edge
            if y < 6 or y > 25:
                return colour
            return 0xccfff8 if (x-4*f) % 32 < 4 else halo
        paint(name, pixel, 8)
    guide("cyan", 0x24e4ee, 0x63e4f7, 0x105d78)
    guide("amber", 0xf27d21, 0xffae38, 0xa54212)

    def hearth(x, y, f):
        d = min(x, 31-x, y, 31-y)
        if d < 2:
            return 0x752211
        ripple = (x//3 + f) % 8
        if y < 14 + min(ripple, 7-ripple):
            return 0xd85216 if d > 4 else 0xa2350e
        if y < 17 + min(ripple, 7-ripple):
            return 0xffde66
        return 0xff9532 if y < 27 else 0xda511c
    paint("bath", hearth, 8)


class Bay:
    """A stationary shell and a separately switched, very small illuminated layer."""
    def __init__(self):
        self.shell = []
        self.live = []

    def box(self, x, y, z, X, Y, Z, material="keel", *, glow=False, omit="", **faces):
        # Explicit full-tile UVs avoid wrapping on oversized model elements. The
        # dispatcher draws standalone models, so never attach world cullface tags.
        lo, hi = [x/4+8, y/4-8, z/4], [X/4+8, Y/4-8, Z/4]
        if not all(-16 <= a < b <= 32 for a, b in zip(lo, hi)):
            raise ValueError((lo, hi))
        box = fm.part(*lo, *hi, "bay_"+material, 14 if glow else 0)
        for side in fm.SIDES:
            if side in omit.split():
                del box["faces"][side]
            else:
                box["faces"][side] = {"texture": "#bay_"+faces.get(side, material), "uv": [0, 0, 16, 16]}
        (self.live if glow else self.shell).append(box)

    def twin(self, x, y, z, X, Y, Z, material="keel", **kwargs):
        self.box(x, y, z, X, Y, Z, material, **kwargs)
        self.box(-X, y, z, -x, Y, Z, material, **kwargs)

    def front(self, x, y, z, X, Y, thick, metal="ivory", *, pair=False, face=None):
        (self.twin if pair else self.box)(x, y, z-thick, X, Y, z, metal, omit="south", north=face or metal)

    def flank(self, x, y, z, Y, Z, thick, metal="ivory", *, face=None):
        self.box(x, y, z, x+thick, Y, Z, metal, omit="west", east=face or metal)
        self.box(-x-thick, y, z, -x, Y, Z, metal, omit="east", west=face or metal)

    def light(self, x, y, z, X, Y, colour="cyan", *, pair=False, off="lens"):
        draw = self.twin if pair else self.box
        draw(x, y, z-1, X, Y, z, "keel", north=off, omit="south")
        draw(x, y, z-1.125, X, Y, z-1, colour, glow=True, omit="up down east west south")

    def rail(self, x, y, z, Y, Z, colour="cyan"):
        self.flank(x, y, z, Y, Z, 1, "keel", face="lens")
        for sign in (-1, 1):
            a, b = sign*(x+1), sign*(x+1.125)
            self.box(min(a,b), y, z, max(a,b), Y, Z, colour, glow=True, omit="up down north south")

    def save(self, name, live=True):
        fm.model("formed_"+name, self.shell, particle="bay_keel")
        if live:
            if not self.live:
                raise ValueError(name)
            fm.model("formed_"+name+"_lit", self.live, particle="bay_keel")


def press():
    p = Bay()
    # Front crosshead, relieved underneath so the ram stays visible at bottom dead centre.
    p.front(-40, 64, 24, 40, 80, 4, "keel")
    p.front(-37, 67, 20, 37, 79, 3)
    p.front(-22, 63, 17, 22, 76, 2, "keel")
    p.front(-18, 69, 15, 18, 74, 1, "brass", face="stripe")
    p.light(3, 65, 15, 18, 67, "amber", pair=True)
    p.front(-3, 63, 15, 3, 69, 2, "steel")
    p.twin(8, 80, 25, 37, 83, 69, "steel", up="ivory", omit="down")
    p.box(-10, 80, 37, 10, 95, 56, "keel", north="gill", up="steel")
    p.front(-8, 80, 37, 8, 86, 3, "brass")
    # Pairs of tall guides, a retracted piston and a low load bed.
    p.front(24, 1, 24, 40, 65, 3, "keel", pair=True)
    p.front(26, 25, 21, 39, 62, 3, pair=True)
    p.front(27, 30, 18, 31, 59, 1, "steel", pair=True)
    p.light(27.5, 32, 17, 30.5, 57, "amber", pair=True)
    p.front(24, 12, 21, 40, 26, 4, "brass", pair=True)
    p.front(24, 1, 21, 40, 12, 3, "keel", pair=True, face="gill")
    p.front(-24, 16, 24, 24, 32, 2, "steel")
    p.front(-23, 21, 22, 23, 29, 2, "keel")
    p.front(8, 22, 20, 22, 28, 1, "brass", pair=True, face="stripe")
    p.flank(40, 33, 24, 79, 72, 2, "keel")
    p.flank(42, 35, 26, 76, 38, 2)
    p.flank(42, 35, 58, 76, 70, 2)
    p.flank(42, 54, 38, 76, 58, 1, "steel", face="gill")
    p.rail(42, 49, 39, 52, 57, "amber")
    p.flank(56, 16, 24, 32, 72, 2, "steel")
    p.flank(58, 19, 26, 30, 54, 1)
    p.twin(41, 32, 24, 55, 34, 39, "brass", omit="down")
    p.twin(41, 32, 57, 55, 34, 72, "brass", omit="down")
    p.save("press_train")


def furnace():
    p = Bay()
    # A stepped refractory collar, with a dark annulus around the sight glass.
    p.front(-24, 1, 8, 24, 63, 2, "keel")
    p.front(24, 16, 8, 40, 48, 2, "keel", pair=True)
    p.front(-20, 50, 6, 20, 63, 3)
    p.front(20, 45, 6, 30, 55, 3, pair=True)
    p.front(30, 19, 6, 40, 45, 3, pair=True)
    p.front(20, 10, 6, 30, 20, 3, pair=True)
    p.front(-20, 5, 6, 20, 14, 3, "steel")
    p.front(-18, 44, 6, 18, 50, 4, "copper")
    p.front(18, 20, 6, 25, 44, 4, "copper", pair=True)
    p.front(-18, 14, 6, 18, 20, 4, "copper")
    p.front(-18, 20, 6, 18, 44, 2, "keel", face="gill")
    p.front(-14, 21, 4, 14, 39, 2, "keel")
    p.light(-12, 23, 2, 12, 37, "bath", off="shade")
    p.light(32, 24, 3, 37, 40, "amber", pair=True)
    p.front(-10, 54, 3, 10, 60, 1, "keel", face="gill")
    p.twin(10, 64, 9, 23, 67, 71, "keel", up="steel", omit="down")
    for z in (9, 57):
        p.flank(40, 16, z, 48, z+14, 3, "ivory")
        p.twin(24, 48, z, 41, 51, z+14, "copper", omit="down")
    p.flank(40, 33, 24, 47, 56, 1, "keel", face="gill")
    p.flank(56, 1, 24, 32, 56, 2, "keel")
    p.flank(58, 4, 25, 23, 55, 1, "steel", face="gill")
    p.rail(58, 25, 26, 29, 54, "amber")
    p.save("vacuum_battery")


def mill():
    p = Bay()
    # Twin geared drives frame the centre feed. Leave the upper throat open.
    p.front(-24, 1, 8, 24, 16, 3, "steel")
    p.front(-24, 16, 8, 24, 48, 2, "keel")
    p.front(1, 39, 6, 24, 48, 3, "brass", pair=True)
    p.front(-8, 19, 6, 8, 37, 1, "steel", face="gill")
    p.front(24, 1, 24, 40, 48, 3, "keel", pair=True)
    p.front(25, 12, 21, 39, 43, 3, pair=True)
    p.front(26, 2, 21, 38, 11, 2, "steel", pair=True, face="gill")
    p.light(28, 16, 18, 31, 38, "amber", pair=True)
    p.light(-11, 10, 5, 11, 13, "amber")
    p.front(8, 48, 24, 24, 64, 2, "steel", pair=True, face="stripe")
    p.twin(8, 64, 23, 24, 67, 56, "ivory", omit="down")
    p.twin(24, 48, 23, 40, 51, 56, "ivory", omit="down")
    p.flank(40, 1, 24, 48, 56, 2, "keel")
    p.flank(42, 24, 26, 46, 54, 2)
    p.flank(42, 3, 26, 18, 54, 1, "steel", face="gill")
    p.rail(42, 19, 25, 22, 55, "amber")
    p.save("roller_mill")
    # The same stepped hub is instanced twice and rotated around its own axle.
    h = Bay()
    h.box(-7, -9, -1, 7, 9, 1, "keel")
    h.box(-9, -7, -1, -7, 7, 1, "keel")
    h.box(7, -7, -1, 9, 7, 1, "keel")
    h.box(-6, -6, -2, 6, 6, -1, "steel")
    h.box(-3, -3, -3, 3, 3, -2, "brass")
    h.twin(5, -2, -2.25, 10, 2, 1.25, "ivory")
    for y in (-10, 5):
        h.box(-2, y, -2.25, 2, y+5, 1.25, "ivory")
    h.save("mill_hub", live=False)


def electrolyser():
    p = Bay()
    # Isolated cathode/anode columns and two broad inspection gauges.
    p.front(-40, 1, 8, 40, 16, 3, "keel")
    p.front(9, 3, 5, 38, 13, 2, pair=True)
    p.front(-8, 16, 8, 8, 48, 4, "keel", face="gill")
    p.front(8, 16, 8, 40, 32, 2, "blue", pair=True)
    p.front(8, 32, 8, 24, 48, 2, "steel", pair=True)
    p.front(12, 12, 6, 29, 44, 2, "keel", pair=True)
    p.front(14, 14, 4, 27, 42, 1, "blue", pair=True, face="lens")
    p.light(17, 16, 3, 23, 39, "cyan")
    p.light(-23, 16, 3, -17, 39, "amber")
    for y in (19, 25, 31, 37):
        p.front(22, y, 1.75, 27, y+1, 1, "ivory", pair=True)
    p.front(30, 16, 6, 40, 31, 2, pair=True)
    p.front(40, 17, 24, 56, 48, 3, "keel", pair=True)
    p.front(41, 21, 21, 55, 44, 2, pair=True)
    p.front(40, 45, 21, 56, 51, 2, "copper", pair=True)
    p.flank(56, 17, 24, 48, 56, 3, "keel")
    p.flank(59, 20, 25, 40, 55, 2, "ivory")
    p.rail(59, 42, 25, 46, 55)
    p.twin(40, 48, 24, 56, 51, 56, "blue", omit="down")
    p.twin(39, 61, 23, 57, 65, 41, "steel", up="gill")
    p.twin(8, 48, 8, 24, 51, 72, "blue", up="copper", omit="down")
    p.box(-7, 48, 9, 7, 50, 71, "ivory", omit="down")
    p.save("electrolysis_hall")


def assembly():
    p = Bay()
    # Rounded white cheek plates around a wide dark inspection visor. The
    # travelling pickup above the bench is free to cross the whole opening.
    p.front(-24, 0, 8, 24, 16, 2, "keel")
    p.front(2, 2, 6, 23, 13, 2, pair=True)
    p.front(-24, 16, 8, 24, 32, 1, "shade")
    p.light(-19, 18, 7, 19, 20)
    p.front(-17, 21, 7, 17, 31, 1, "blue", face="lens")
    p.front(-20, 32, 8, 20, 40, 3, "ivory")
    p.front(-8, 40, 8, 8, 48, 3, "steel", face="gill")
    p.front(19, 12, 8, 25, 36, 4, "blue", pair=True)
    p.front(24, 1, 24, 40, 32, 2, "keel", pair=True)
    p.front(25, 4, 22, 39, 29, 2, pair=True)
    p.light(27, 20, 20, 36, 23, pair=True)
    p.flank(40, 17, 24, 32, 56, 2, "blue", face="lens")
    p.rail(42, 23, 26, 26, 54)
    p.twin(24, 32, 24, 42, 36, 56, "ivory", omit="down")
    p.flank(24, 32, 24, 48, 56, 2, "keel")
    p.flank(26, 35, 26, 46, 54, 2, "ivory")
    p.twin(8, 48, 24, 24, 51, 56, "ivory", omit="down")
    p.box(-8, 64, 24, 8, 66, 56, "keel", up="gill", omit="down")
    p.front(-8, 51, 24, 8, 63, 2, "blue")
    p.light(-5, 56, 22, 5, 59)
    p.save("sequencing_line")
    h = Bay()
    h.box(-5, -2, -5, 5, 3, 5, "steel", north="ivory")
    h.box(-3, -4, -4, 3, -2, 4, "keel")
    h.twin(2, -6, -3, 3, -4, 3, "brass")
    h.box(-2, 0, -6, 2, 2, -5, "blue")
    h.save("assembly_head", live=False)


def well():
    p = Bay()
    # Two enclosed pump barrels at the feet, with an exposed walking beam above.
    p.front(24, 16, 24, 40, 48, 3, "keel", pair=True)
    p.front(25, 19, 21, 39, 44, 2, pair=True)
    p.light(30, 24, 19, 34, 40, "amber", pair=True)
    p.front(8, 17, 24, 24, 31, 2, "steel", pair=True, face="gill")
    p.front(40, 17, 24, 56, 31, 2, "steel", pair=True, face="gill")
    p.flank(56, 32, 40, 48, 56, 2, "blue", face="lens")
    p.flank(56, 17, 24, 32, 39, 2, "steel")
    p.flank(56, 17, 57, 32, 72, 2, "steel")
    p.front(24, 48, 40, 40, 80, 2, "keel", pair=True)
    p.front(25, 50, 38, 39, 70, 3, pair=True)
    p.front(24, 71, 38, 40, 80, 3, "brass", pair=True)
    p.flank(40, 48, 40, 80, 56, 2, "ivory")
    p.front(-8, 38, 40, 8, 89, 3, "keel", face="gill")
    p.front(8, 67, 40, 24, 112, 2, "brass", pair=True)
    p.front(12, 69, 38, 20, 108, 2, "keel", pair=True)
    p.light(14, 70, 36, 17, 87, "amber", pair=True)
    p.front(-24, 112, 40, 24, 128, 3, "keel")
    p.front(-23, 115, 37, 23, 126, 2)
    p.front(-9, 115, 35, 9, 126, 1, "brass", face="stripe")
    p.flank(24, 112, 40, 128, 56, 2, "ivory")
    p.rail(26, 117, 41, 120, 55, "amber")
    p.box(-9, 128, 39, 9, 143, 57, "keel", north="gill", up="steel")
    p.save("well_cluster")
    h = Bay()
    h.box(-36, -3, -2, 36, 3, 2, "keel", up="brass")
    h.twin(5, -2, -3, 27, 2, -2, "ivory")
    h.twin(27, -5, -4, 35, 5, 2, "brass")
    h.twin(29, -2, -5, 33, 2, -4, "steel")
    h.box(-4, -4, -4, 4, 4, 2, "steel")
    h.box(-2, -2, -5, 2, 2, -4, "keel")
    h.save("well_beam", live=False)


def generate():
    materials()
    press()
    furnace()
    mill()
    electrolyser()
    assembly()
    well()
