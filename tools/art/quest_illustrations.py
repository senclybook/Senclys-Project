"""Generate crisp 3D isometric White-Orange Aerospace multiblock illustrations and section banners for FTB Quests."""
from __future__ import annotations

import json
import math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/sencly/textures/quests"

# White-Orange Aerospace palette (matching docs/ART_STYLE.md & GTL-level contrast)
CERAMIC = (242, 240, 234)
CERAMIC_L = (212, 214, 218)
CERAMIC_R = (176, 182, 190)

TITANIUM = (72, 82, 96)
TITANIUM_L = (52, 60, 72)
TITANIUM_R = (36, 42, 52)
DARK_CORE = (22, 27, 36)

ORANGE = (246, 134, 34)
ORANGE_L = (218, 102, 18)
ORANGE_R = (172, 74, 12)
AMBER_GLOW = (255, 196, 82)

CYAN = (66, 232, 242)
CYAN_L = (36, 188, 210)
CYAN_R = (20, 140, 170)
ICE_WHITE = (218, 252, 255)
GOLD = (255, 206, 84)
VIOLET = (146, 114, 248)
EMERALD = (74, 238, 174)

MCMETA = json.dumps({"texture": {"blur": True, "clamp": True}}, indent=2) + "\n"


def shade_triplet(base: tuple[int, int, int]) -> tuple[tuple[int, int, int], tuple[int, int, int], tuple[int, int, int]]:
    r, g, b = base
    top = (min(255, int(r * 1.04)), min(255, int(g * 1.04)), min(255, int(b * 1.04)))
    left = (int(r * 0.80), int(g * 0.82), int(b * 0.86))
    right = (int(r * 0.62), int(g * 0.65), int(b * 0.72))
    return top, left, right


class IsoScene:
    """Painter's-algorithm isometric 3D box & ring renderer with glow passes."""

    def __init__(self, size: int = 512, scale: float = 28.0, cx: float = 256.0, cy: float = 340.0):
        self.size = size
        self.scale = scale
        self.cx = cx
        self.cy = cy
        self.boxes: list[tuple[float, tuple, tuple, tuple, tuple, tuple, bool]] = []
        self.glows: list[tuple[float, str, tuple]] = []

    def proj(self, x: float, y: float, z: float) -> tuple[float, float]:
        sx = self.cx + (x - z) * 0.8660254 * self.scale
        sy = self.cy + (x + z) * 0.5 * self.scale - y * self.scale
        return sx, sy

    def box(
        self,
        x0: float, y0: float, z0: float,
        x1: float, y1: float, z1: float,
        color: tuple[int, int, int] = CERAMIC,
        emissive: bool = False,
        outline: tuple[int, int, int, int] | None = (24, 30, 40, 210),
    ):
        top, left, right = (color, color, color) if emissive else shade_triplet(color)
        depth = (x0 + x1) * 0.5 + (z0 + z1) * 0.5 + (y0 + y1) * 0.5 * 0.01
        # Standard painter's sort key for isometric (+x right-down, +z left-down, +y up)
        sort_key = (x0 + x1) + (z0 + z1) + (y0 + y1) * 0.85
        self.boxes.append((sort_key, (x0, y0, z0, x1, y1, z1), top, left, right, outline, emissive))

    def pillar(self, x: float, y0: float, z: float, w: float, h: float, color=CERAMIC, emissive=False):
        hw = w * 0.5
        self.box(x - hw, y0, z - hw, x + hw, y0 + h, z + hw, color, emissive=emissive)

    def halo(self, x: float, y: float, z: float, radius_px: float, color: tuple[int, int, int], alpha: int = 160):
        px, py = self.proj(x, y, z)
        self.glows.append((x + z + y * 0.5, "orb", (px, py, radius_px, color, alpha)))

    def ring_glow(self, cx: float, cy: float, cz: float, rx: float, ry: float, color: tuple[int, int, int], alpha: int = 180, width: int = 4, tilt: float = 0.0):
        px, py = self.proj(cx, cy, cz)
        self.glows.append((cx + cz + cy * 0.5, "ring", (px, py, rx * self.scale, ry * self.scale, color, alpha, width, tilt)))

    def beam(self, p0: tuple[float, float, float], p1: tuple[float, float, float], color: tuple[int, int, int], width: int = 8, alpha: int = 210):
        a = self.proj(*p0)
        b = self.proj(*p1)
        self.glows.append((p0[0] + p0[2] + p1[0] + p1[2], "beam", (a, b, color, width, alpha)))

    def render(self) -> Image.Image:
        # Render at 2x supersampling for crisp anti-aliased edges
        ss = 2
        w = self.size * ss
        base = Image.new("RGBA", (w, w), (0, 0, 0, 0))
        glow_layer = Image.new("RGBA", (w, w), (0, 0, 0, 0))
        draw = ImageDraw.Draw(base, "RGBA")
        gdraw = ImageDraw.Draw(glow_layer, "RGBA")

        def pt(x, y, z):
            sx, sy = self.proj(x, y, z)
            return sx * ss, sy * ss

        # Subtle ground shadow disc
        sx0, sy0 = self.cx * ss, (self.cy + 18) * ss
        shadow = Image.new("RGBA", (w, w), (0, 0, 0, 0))
        sdraw = ImageDraw.Draw(shadow, "RGBA")
        sdraw.ellipse((sx0 - 185 * ss, sy0 - 75 * ss, sx0 + 185 * ss, sy0 + 75 * ss), fill=(8, 12, 22, 105))
        shadow = shadow.filter(ImageFilter.GaussianBlur(18 * ss))
        base.alpha_composite(shadow)

        # Back glows
        for _, kind, data in self.glows:
            if kind == "ring":
                px, py, rx, ry, col, alp, wd, _ = data
                gdraw.ellipse((px * ss - rx * ss, py * ss - ry * ss, px * ss + rx * ss, py * ss + ry * ss),
                              outline=(*col, alp), width=wd * ss)

        # Painter-sorted 3D boxes (top, +z left-front face, +x right-front face)
        for _, (x0, y0, z0, x1, y1, z1), top, left, right, outline, emissive in sorted(self.boxes, key=lambda b: b[0]):
            # Visible faces in standard isometric view (+x right-down, +z left-down, +y up):
            # Top: y = y1
            p_top = [pt(x0, y1, z0), pt(x1, y1, z0), pt(x1, y1, z1), pt(x0, y1, z1)]
            # Left-front (+z): z = z1
            p_left = [pt(x0, y1, z1), pt(x1, y1, z1), pt(x1, y0, z1), pt(x0, y0, z1)]
            # Right-front (+x): x = x1
            p_right = [pt(x1, y1, z0), pt(x1, y1, z1), pt(x1, y0, z1), pt(x1, y0, z0)]

            draw.polygon(p_left, fill=(*left, 255))
            draw.polygon(p_right, fill=(*right, 255))
            draw.polygon(p_top, fill=(*top, 255))
            if outline:
                ow = ss
                draw.line(p_left + [p_left[0]], fill=outline, width=ow)
                draw.line(p_right + [p_right[0]], fill=outline, width=ow)
                draw.line(p_top + [p_top[0]], fill=outline, width=ow)
            if emissive:
                gdraw.polygon(p_top, fill=(*top, 160))
                gdraw.polygon(p_left, fill=(*left, 130))
                gdraw.polygon(p_right, fill=(*right, 130))

        # Foreground soft additive-style glows, beams & crisp orbital rings
        fg_soft = Image.new("RGBA", (w, w), (0, 0, 0, 0))
        fg_crisp = Image.new("RGBA", (w, w), (0, 0, 0, 0))
        fdraw = ImageDraw.Draw(fg_soft, "RGBA")
        cdraw = ImageDraw.Draw(fg_crisp, "RGBA")
        for _, kind, data in self.glows:
            if kind == "orb":
                px, py, rad, col, alp = data
                r = rad * ss * 1.05
                fdraw.ellipse((px * ss - r, py * ss - r, px * ss + r, py * ss + r), fill=(*col, int(alp * 0.78)))
                r2 = r * 0.36
                fdraw.ellipse((px * ss - r2, py * ss - r2, px * ss + r2, py * ss + r2), fill=(255, 250, 236, min(255, int(alp * 0.9))))
            elif kind == "ring":
                px, py, rx, ry, col, alp, wd, _ = data
                box_r = (px * ss - rx * ss, py * ss - ry * ss, px * ss + rx * ss, py * ss + ry * ss)
                fdraw.ellipse(box_r, outline=(*col, int(alp * 0.72)), width=(wd + 3) * ss)
                cdraw.ellipse(box_r, outline=(*col, min(255, alp)), width=max(2, wd * ss // 2))
            elif kind == "beam":
                a, b, col, wd, alp = data
                fdraw.line((a[0] * ss, a[1] * ss, b[0] * ss, b[1] * ss), fill=(*col, int(alp * 0.75)), width=(wd + 4) * ss)
                cdraw.line((a[0] * ss, a[1] * ss, b[0] * ss, b[1] * ss), fill=(255, 255, 255, min(255, alp)), width=max(2, wd * ss // 3))

        glow_blur = glow_layer.filter(ImageFilter.GaussianBlur(8 * ss))
        fg_blur = fg_soft.filter(ImageFilter.GaussianBlur(14 * ss))
        base.alpha_composite(glow_blur)
        base.alpha_composite(fg_blur)
        base.alpha_composite(fg_crisp)
        return base.resize((self.size, self.size), Image.Resampling.LANCZOS)


def make_guide() -> Image.Image:
    s = IsoScene(scale=30, cy=345)
    # Landing pad & drop pod + ore drill + conveyor
    s.box(-3.5, 0, -3.5, 3.5, 0.35, 3.5, TITANIUM)
    s.box(-3.2, 0.35, -3.2, 3.2, 0.5, 3.2, CERAMIC)
    # Emergency white-orange drop pod on left
    s.box(-2.6, 0.5, -1.8, -0.4, 2.9, 0.4, CERAMIC)
    s.box(-2.7, 1.3, -1.9, -0.3, 1.7, 0.5, ORANGE)
    s.box(-2.2, 2.9, -1.4, -0.8, 3.4, 0.0, TITANIUM)
    s.box(-2.4, 1.9, 0.35, -0.6, 2.55, 0.52, CYAN, emissive=True)
    # Conveyor belt to warehouse
    s.box(-0.3, 0.5, -0.4, 2.4, 0.95, 0.4, TITANIUM)
    for i in range(4):
        s.box(-0.1 + i * 0.6, 0.95, -0.25, 0.25 + i * 0.6, 1.05, 0.25, ORANGE)
    # Industrial warehouse Mk.I on right
    s.box(1.1, 0.5, -2.4, 3.1, 2.6, -0.4, CERAMIC)
    s.box(1.05, 2.2, -2.45, 3.15, 2.65, -0.35, TITANIUM)
    s.box(1.2, 1.4, -0.42, 3.0, 1.75, -0.32, ORANGE)
    s.box(2.0, 0.8, -0.42, 2.9, 1.25, -0.32, CYAN, emissive=True)
    s.halo(-1.5, 2.2, 0.5, 22, CYAN, 110)
    return s.render()


def make_sencly() -> Image.Image:
    s = IsoScene(scale=28, cy=355)
    # Twin Induction Furnace + Chemical Tower
    s.box(-3.8, 0, -2.5, 3.8, 0.4, 2.5, TITANIUM)
    # Left: Induction Furnace (3x3x4 white-orange with glowing molten core)
    s.box(-3.3, 0.4, -1.8, -0.5, 4.0, 1.2, CERAMIC)
    for y in (1.1, 2.2, 3.3):
        s.box(-3.45, y, -1.95, -0.35, y + 0.32, 1.35, ORANGE)
    s.box(-2.6, 1.3, 1.15, -1.2, 3.1, 1.32, AMBER_GLOW, emissive=True)
    s.box(-3.1, 4.0, -1.6, -0.7, 4.5, 1.0, TITANIUM)
    # Right: Chemical Tower (tall white-orange with cyan reaction glass)
    s.box(0.6, 0.4, -1.6, 3.2, 5.4, 1.2, CERAMIC)
    s.box(0.5, 0.4, -1.7, 3.3, 1.0, 1.3, TITANIUM)
    s.box(0.5, 4.9, -1.7, 3.3, 5.5, 1.3, TITANIUM)
    s.box(1.1, 1.4, 1.12, 2.7, 4.5, 1.28, CYAN, emissive=True)
    s.box(0.45, 2.8, -1.75, 3.35, 3.15, 1.35, ORANGE)
    # Bridge pipe
    s.box(-0.5, 2.4, -0.3, 0.6, 2.8, 0.3, ORANGE)
    s.halo(-1.9, 2.2, 1.3, 28, AMBER_GLOW, 130)
    s.halo(1.9, 3.0, 1.3, 30, CYAN, 130)
    return s.render()


def make_workshop() -> Image.Image:
    s = IsoScene(scale=29, cy=350)
    # Lithography Cleanroom
    s.box(-3.4, 0, -3.0, 3.4, 0.45, 3.0, TITANIUM)
    s.box(-3.0, 0.45, -2.5, 3.0, 4.2, 2.5, CERAMIC)
    # Clean air filter roof
    s.box(-3.1, 4.2, -2.6, 3.1, 4.8, 2.6, TITANIUM)
    s.box(-2.4, 4.8, -1.8, 2.4, 5.1, 1.8, CERAMIC)
    s.box(-2.6, 4.35, 2.45, 2.6, 4.65, 2.68, ORANGE)
    # Glowing cleanroom window & silicon wafer table inside
    s.box(-2.2, 1.0, 2.42, 2.2, 3.4, 2.58, DARK_CORE)
    s.box(-1.9, 1.3, 2.48, 1.9, 3.1, 2.62, CYAN, emissive=True)
    # Precision optical projector arm
    s.box(2.9, 1.1, -1.4, 3.3, 3.3, 1.4, ORANGE)
    s.beam((0, 4.5, 0), (0, 1.5, 1.8), CYAN, width=7, alpha=200)
    s.halo(0, 2.2, 2.6, 36, CYAN, 125)
    return s.render()


def make_research() -> Image.Image:
    s = IsoScene(scale=27, cy=350)
    # Orbital Shipyard Gantry + Farstar White-Orange Starship
    s.box(-4.0, 0, -2.8, 4.0, 0.45, 2.8, TITANIUM)
    # Gantry portal arches
    for gx in (-2.8, 2.6):
        s.box(gx, 0.45, -2.4, gx + 0.65, 5.2, -1.75, CERAMIC)
        s.box(gx, 0.45, 1.75, gx + 0.65, 5.2, 2.4, CERAMIC)
        s.box(gx - 0.1, 4.7, -2.5, gx + 0.75, 5.3, 2.5, ORANGE)
    # Farstar Starship suspended in center
    s.box(-2.1, 1.7, -0.95, 2.2, 3.15, 0.95, CERAMIC)
    s.box(2.2, 1.95, -0.65, 3.3, 2.85, 0.65, CERAMIC)
    s.box(1.5, 2.85, -0.65, 2.6, 3.2, 0.65, CYAN, emissive=True)
    s.box(-1.8, 2.15, -1.05, 1.8, 2.55, 1.05, ORANGE)
    # Twin side nacelles + thruster glow
    for gz in (-1.55, 1.05):
        s.box(-2.5, 1.8, gz, 0.4, 2.6, gz + 0.5, TITANIUM)
        s.box(-2.7, 1.9, gz + 0.08, -2.45, 2.5, gz + 0.42, CYAN, emissive=True)
    s.halo(-2.7, 2.2, -1.2, 22, CYAN, 150)
    s.halo(-2.7, 2.2, 1.2, 22, CYAN, 150)
    return s.render()


def make_routes() -> Image.Image:
    s = IsoScene(scale=26, cy=360)
    # Interstellar Logistics Tower
    s.box(-3.6, 0, -3.6, 3.6, 0.5, 3.6, TITANIUM)
    s.box(-2.2, 0.5, -2.2, 2.2, 1.4, 2.2, CERAMIC)
    s.box(-1.3, 1.4, -1.3, 1.3, 6.2, 1.3, CERAMIC)
    for y in (2.2, 3.8, 5.4):
        s.box(-1.45, y, -1.45, 1.45, y + 0.35, 1.45, ORANGE)
    # Twin docking platforms
    s.box(-4.1, 3.3, -1.2, -1.3, 3.7, 1.2, TITANIUM)
    s.box(1.3, 3.3, -1.2, 4.1, 3.7, 1.2, TITANIUM)
    # Crown beacon
    s.box(-1.7, 6.2, -1.7, 1.7, 6.7, 1.7, TITANIUM)
    s.box(-0.5, 6.7, -0.5, 0.5, 7.6, 0.5, CYAN, emissive=True)
    s.ring_glow(0, 7.1, 0, 2.1, 0.9, CYAN, 180, width=4)
    s.halo(0, 7.2, 0, 26, CYAN, 145)
    return s.render()


def make_gravity() -> Image.Image:
    s = IsoScene(scale=26, cy=340)
    # Ring Fusion Station (toroidal white-orange magnet coils + blazing plasma core)
    s.box(-3.8, 0, -3.8, 3.8, 0.5, 3.8, TITANIUM)
    # 8 radial magnet coil blocks arranged in a ring
    r = 2.6
    for i in range(8):
        a = i * math.tau / 8
        cx, cz = math.cos(a) * r, math.sin(a) * r
        s.pillar(cx, 0.5, cz, 1.05, 3.4, CERAMIC if i % 2 == 0 else TITANIUM)
        s.pillar(cx, 1.7, cz, 1.18, 0.45, ORANGE)
        s.pillar(cx, 3.6, cz, 0.85, 0.35, CYAN, emissive=True)
    # Central plasma containment core
    s.pillar(0, 0.6, 0, 1.5, 3.0, TITANIUM)
    s.pillar(0, 1.3, 0, 1.65, 1.4, CYAN, emissive=True)
    s.ring_glow(0, 2.2, 0, 2.9, 1.35, CYAN, 220, width=5)
    s.ring_glow(0, 2.2, 0, 2.2, 1.05, AMBER_GLOW, 200, width=4)
    s.halo(0, 2.2, 0, 42, CYAN, 140)
    return s.render()


def make_dyson() -> Image.Image:
    s = IsoScene(scale=26, cy=355)
    # Ray Receiver + Dyson Swarm Golden Arc overhead
    s.box(-3.4, 0, -3.4, 3.4, 0.5, 3.4, TITANIUM)
    s.box(-2.5, 0.5, -2.5, 2.5, 2.0, 2.5, CERAMIC)
    s.box(-2.65, 1.4, -2.65, 2.65, 1.75, 2.65, ORANGE)
    # Parabolic collector dish petals
    for dx, dz in [(-2, 0), (2, 0), (0, -2), (0, 2)]:
        s.box(dx - 0.7, 2.0, dz - 0.7, dx + 0.7, 3.2, dz + 0.7, CERAMIC)
        s.box(dx - 0.5, 3.0, dz - 0.5, dx + 0.5, 3.3, dz + 0.5, ORANGE)
    s.pillar(0, 2.0, 0, 1.1, 2.4, TITANIUM)
    s.pillar(0, 4.3, 0, 0.85, 0.85, GOLD, emissive=True)
    # Overhead Dyson ring & solar beam
    s.beam((0, 7.6, 0), (0, 4.6, 0), GOLD, width=9, alpha=220)
    s.ring_glow(0, 7.2, 0, 3.8, 1.2, GOLD, 220, width=5)
    s.ring_glow(0, 7.2, 0, 2.8, 0.9, CYAN, 190, width=3)
    s.halo(0, 4.7, 0, 32, GOLD, 150)
    return s.render()


def make_stellar() -> Image.Image:
    """Original 9x9x9 Artificial Star Reactor with twin side radiator wings and tilted containment rings."""
    s = IsoScene(scale=24, cy=352)
    # Main foundation & twin flanking cooling radiator bases
    s.box(-5.2, 0, -2.8, 5.2, 0.45, 2.8, TITANIUM)
    # Twin side radiator rings (Sencly original companion cooling wings)
    for sx in (-4.4, 3.6):
        s.box(sx, 0.45, -1.5, sx + 0.85, 4.4, 1.5, TITANIUM)
        for ry in (1.1, 2.2, 3.3):
            s.box(sx - 0.1, ry, -1.6, sx + 0.95, ry + 0.32, 1.6, ORANGE)
        s.box(sx + 0.15, 1.4, 1.45, sx + 0.7, 3.6, 1.62, CYAN, emissive=True)
    # 9x9x9 Artificial Star open-window white-orange containment frame (4 corner pillars + top/bottom crowns)
    s.box(-2.5, 0.45, -2.5, 2.5, 1.35, 2.5, CERAMIC)
    s.box(-2.6, 0.95, -2.6, 2.6, 1.25, 2.6, ORANGE)
    for cx in (-2.2, 1.4):
        for cz in (-2.2, 1.4):
            s.box(cx, 1.35, cz, cx + 0.8, 5.45, cz + 0.8, CERAMIC)
            s.box(cx - 0.06, 3.1, cz - 0.06, cx + 0.86, 3.5, cz + 0.86, ORANGE)
    # Top containment crown & optical injector cap
    s.box(-2.5, 5.45, -2.5, 2.5, 6.25, 2.5, CERAMIC)
    s.box(-2.65, 5.8, -2.65, 2.65, 6.1, 2.65, TITANIUM)
    s.box(-1.1, 6.25, -1.1, 1.1, 6.75, 1.1, ORANGE)
    # Central blazing miniature star photosphere suspended inside the 4 viewing ports
    s.box(-0.95, 2.45, -0.95, 0.95, 4.35, 0.95, AMBER_GLOW, emissive=True)
    # Tilted cyan & gold magnetic containment bands
    s.ring_glow(0, 3.4, 0, 3.3, 1.45, CYAN, 220, width=4)
    s.ring_glow(0, 3.4, 0, 2.45, 2.1, GOLD, 200, width=3)
    s.halo(0, 3.4, 0.2, 46, AMBER_GLOW, 175)
    return s.render()


def make_materials() -> Image.Image:
    s = IsoScene(scale=29, cy=350)
    # Power Grid: Substation Transformer + Geothermal + High-voltage bus
    s.box(-3.4, 0, -2.8, 3.4, 0.45, 2.8, TITANIUM)
    s.box(-2.4, 0.45, -1.8, 2.4, 2.9, 1.8, CERAMIC)
    s.box(-2.55, 1.8, -1.95, 2.55, 2.2, 1.95, ORANGE)
    for tx in (-1.5, 0.0, 1.5):
        s.pillar(tx, 2.9, 0, 0.65, 2.2, TITANIUM)
        s.pillar(tx, 3.6, 0, 0.82, 0.25, ORANGE)
        s.pillar(tx, 4.9, 0, 0.55, 0.45, CYAN, emissive=True)
    s.beam((-1.5, 5.1, 0), (1.5, 5.1, 0), CYAN, width=6, alpha=210)
    s.halo(0, 5.1, 0, 28, CYAN, 130)
    return s.render()


def make_logistics() -> Image.Image:
    s = IsoScene(scale=29, cy=345)
    # Maglev Belt + Priority Splitter + Warehouse
    s.box(-3.6, 0, -3.0, 3.6, 0.4, 3.0, TITANIUM)
    # Main maglev trunk
    s.box(-3.4, 0.4, -0.65, 3.4, 1.05, 0.65, TITANIUM)
    s.box(-3.3, 1.05, -0.22, 3.3, 1.18, 0.22, CYAN, emissive=True)
    # Central priority splitter block
    s.box(-1.1, 0.4, -1.6, 1.1, 2.4, 1.6, CERAMIC)
    s.box(-1.2, 1.5, -1.7, 1.2, 1.9, 1.7, ORANGE)
    s.box(-0.6, 2.4, -0.6, 0.6, 2.75, 0.6, CYAN, emissive=True)
    # Branch maglev conveyor
    s.box(-0.6, 0.4, 1.6, 0.6, 1.05, 3.0, TITANIUM)
    s.box(-0.2, 1.05, 1.6, 0.2, 1.18, 2.9, ORANGE, emissive=True)
    s.halo(0, 2.6, 0, 24, CYAN, 120)
    return s.render()


def make_starcore() -> Image.Image:
    s = IsoScene(scale=28, cy=350)
    # Mineral Wash Plant + Electrolyzer tanks
    s.box(-3.6, 0, -2.6, 3.6, 0.45, 2.6, TITANIUM)
    # Wash basin
    s.box(-3.0, 0.45, -1.8, 0.2, 2.6, 1.8, CERAMIC)
    s.box(-2.6, 2.45, -1.4, -0.2, 2.7, 1.4, CYAN, emissive=True)
    s.box(-3.1, 1.3, -1.9, 0.3, 1.65, 1.9, ORANGE)
    # Twin gas/acid separators
    for gz in (-1.1, 1.0):
        s.pillar(2.0, 0.45, gz, 1.5, 4.4, CERAMIC)
        s.pillar(2.0, 2.3, gz, 1.65, 0.35, ORANGE)
        s.pillar(2.0, 4.5, gz, 0.9, 0.5, EMERALD if gz < 0 else CYAN, emissive=True)
    s.halo(-1.4, 2.7, 0, 28, CYAN, 125)
    return s.render()


def make_expedition() -> Image.Image:
    s = IsoScene(scale=28, cy=355)
    # Outpost Planetary Shield Generator + Laser Turret + Mortar Silo
    s.box(-3.6, 0, -3.2, 3.6, 0.45, 3.2, TITANIUM)
    # Center Shield Generator
    s.box(-1.3, 0.45, -1.3, 1.3, 2.8, 1.3, CERAMIC)
    s.box(-1.45, 1.5, -1.45, 1.45, 1.85, 1.45, ORANGE)
    s.pillar(0, 2.8, 0, 0.9, 1.6, CYAN, emissive=True)
    # Left Laser Turret
    s.box(-3.2, 0.45, 0.6, -1.8, 2.1, 2.0, CERAMIC)
    s.box(-2.8, 2.1, 0.9, -2.2, 2.8, 2.7, ORANGE)
    # Right Mortar Silo
    s.box(1.8, 0.45, -2.0, 3.2, 2.5, -0.6, CERAMIC)
    s.box(1.7, 1.8, -2.1, 3.3, 2.15, -0.5, ORANGE)
    # Energy Shield Dome arcs
    s.ring_glow(0, 2.6, 0, 4.0, 3.1, CYAN, 200, width=4)
    s.ring_glow(0, 2.6, 0, 3.2, 1.4, ICE_WHITE, 160, width=3)
    s.halo(0, 3.6, 0, 34, CYAN, 150)
    return s.render()


def make_ladder() -> Image.Image:
    s = IsoScene(scale=27, cy=345)
    # Orbital Precision Line + Processing Array
    s.box(-4.2, 0, -2.2, 4.2, 0.45, 2.2, TITANIUM)
    # 3 paired workcell bays
    for bx in (-2.6, 0.0, 2.6):
        s.box(bx - 1.0, 0.45, -1.5, bx + 1.0, 3.1, 1.5, CERAMIC)
        s.box(bx - 1.1, 2.3, -1.6, bx + 1.1, 2.65, 1.6, ORANGE)
        s.box(bx - 0.5, 1.0, 1.45, bx + 0.5, 2.0, 1.62, CYAN if bx != 0 else AMBER_GLOW, emissive=True)
    # Overhead rail & robotic carriage
    s.box(-3.8, 3.3, -0.35, 3.8, 3.75, 0.35, TITANIUM)
    s.box(-0.6, 3.1, -0.65, 0.6, 4.1, 0.65, ORANGE)
    s.halo(0, 1.6, 1.6, 26, AMBER_GLOW, 130)
    return s.render()


HERO_BUILDERS = {
    "iso_guide": make_guide,
    "iso_sencly": make_sencly,
    "iso_workshop": make_workshop,
    "iso_research": make_research,
    "iso_routes": make_routes,
    "iso_gravity": make_gravity,
    "iso_dyson": make_dyson,
    "iso_stellar": make_stellar,
    "iso_materials": make_materials,
    "iso_logistics": make_logistics,
    "iso_starcore": make_starcore,
    "iso_expedition": make_expedition,
    "iso_ladder": make_ladder,
}


def make_banner(label: str, accent: tuple[int, int, int] = ORANGE) -> Image.Image:
    """Crisp 512x64 transparent Chinese engineering section divider banner (Image 4 style)."""
    w, h = 512, 64
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img, "RGBA")

    font_path = Path(r"C:\Windows\Fonts\msyhbd.ttc")
    font = ImageFont.truetype(str(font_path), 28) if font_path.is_file() else ImageFont.load_default()

    bbox = draw.textbbox((0, 0), label, font=font)
    tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    tx = (w - tw) // 2
    ty = (h - th) // 2 - 4

    # Left & right sleek horizontal lines with glowing ticks
    cy = h // 2
    gap = 22
    left_end = max(24, tx - gap)
    right_start = min(w - 24, tx + tw + gap)
    draw.rectangle((20, cy - 1, left_end, cy + 1), fill=(190, 206, 224, 175))
    draw.rectangle((right_start, cy - 1, w - 20, cy + 1), fill=(190, 206, 224, 175))
    # Accent diamond markers
    draw.rectangle((left_end - 8, cy - 3, left_end, cy + 3), fill=(*accent, 235))
    draw.rectangle((right_start, cy - 3, right_start + 8, cy + 3), fill=(*accent, 235))
    # Subtle dark pill behind text for high readability over FTB dark grid
    pad_x = 14
    draw.rounded_rectangle(
        (tx - pad_x, 10, tx + tw + pad_x, h - 10),
        radius=8,
        fill=(18, 24, 34, 185),
        outline=(*accent, 140),
        width=2,
    )
    # Crisp shadow + white text
    draw.text((tx + 1, ty + 2), label, font=font, fill=(0, 0, 0, 190))
    draw.text((tx, ty), label, font=font, fill=(242, 246, 252, 255))
    return img


BANNERS = {
    "banner_guide": ("Ⅰ-A · 降落起线与短驳物流", ORANGE),
    "banner_sencly": ("Ⅰ-B · 感应冶金与化工双轨", ORANGE),
    "banner_workshop": ("Ⅰ-C · 硅晶圆光刻与飞控", CYAN),
    "banner_research": ("Ⅰ-D · 船坞总装与首航归来", ORANGE),
    "banner_routes": ("Ⅱ · 行星货站与跨星系自动航网", CYAN),
    "banner_gravity": ("Ⅲ · 聚变点火与另一颗恒星", GOLD),
    "banner_dyson": ("Ⅳ · 戴森云采光与反物质", GOLD),
    "banner_stellar": ("Ⅴ · 人造恒星与无尽深空纪元", CYAN),
    "banner_materials": ("专项 · 从手摇曲柄到兆瓦电网", ORANGE),
    "banner_logistics": ("专项 · 高速磁轨与双向满载", CYAN),
    "banner_starcore": ("专项 · 湿法选矿与闭环制酸", EMERALD),
    "banner_expedition": ("专项 · 野外装备与行星防务", ORANGE),
    "banner_ladder": ("专项 · 车间改造与副产闭环", GOLD),
}


def generate(dest: Path = OUT) -> list[Path]:
    dest.mkdir(parents=True, exist_ok=True)
    written = []
    for name, fn in HERO_BUILDERS.items():
        path = dest / f"{name}.png"
        fn().save(path, "PNG", optimize=True)
        path.with_name(path.name + ".mcmeta").write_text(MCMETA, encoding="utf-8")
        written.append(path)
    for name, (label, accent) in BANNERS.items():
        path = dest / f"{name}.png"
        make_banner(label, accent).save(path, "PNG", optimize=True)
        path.with_name(path.name + ".mcmeta").write_text(MCMETA, encoding="utf-8")
        written.append(path)
    return written


if __name__ == "__main__":
    files = generate()
    print(f"Generated {len(files)} quest illustrations and banners in {OUT}")
