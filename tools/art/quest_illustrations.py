"""Generate real-texture 3D isometric Minecraft multiblock illustrations, chapter banners, and inline branch dividers for FTB Quests."""
from __future__ import annotations

import json
import math
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path
from typing import Iterable

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[2]
TEX_DIR = ROOT / "src/main/resources/assets/sencly/textures/block"
OUT = ROOT / "src/main/resources/assets/sencly/textures/quests"

MCMETA = json.dumps({"texture": {"blur": True, "clamp": True}}, indent=2) + "\n"

# White-Orange Aerospace accent colors (docs/ART_STYLE.md)
ORANGE = (246, 134, 34)
CYAN = (56, 228, 242)
GOLD = (255, 206, 84)
EMERALD = (74, 232, 168)
AMBER_GLOW = (255, 192, 72)
ICE_WHITE = (218, 252, 255)
VIOLET = (156, 128, 250)

COS30 = math.sqrt(3.0) * 0.5
SIN30 = 0.5

# Directional sunlight face shading (Top = 1.05x, Left/+Z = 0.80x, Right/+X = 0.62x)
SHADE_TOP = np.array([1.06, 1.05, 1.02], dtype=np.float32)
SHADE_LEFT = np.array([0.80, 0.81, 0.83], dtype=np.float32)
SHADE_RIGHT = np.array([0.60, 0.63, 0.67], dtype=np.float32)

# Smooth Minecraft-style vertex ambient occlusion curve (0..3 occluding neighbors)
AO_CURVE = (1.00, 0.81, 0.65, 0.49)


@lru_cache(maxsize=256)
def load_tex(
    rel_path: str,
    frame: int = 0,
    rot90: int = 0,
    alpha_scale: float = 1.0,
    tint: tuple[float, float, float] | None = None,
) -> np.ndarray:
    """Load an in-game Sencly block texture as float32 RGBA in [0, 1], cropping animated strips to a single square frame."""
    p = TEX_DIR / rel_path
    if not p.is_file():
        raise FileNotFoundError(f"Missing Sencly block texture: {p}")
    im = Image.open(p).convert("RGBA")
    w, h = im.size
    if h > w:
        n_frames = max(1, h // w)
        f = frame % n_frames
        im = im.crop((0, f * w, w, (f + 1) * w))
    arr = np.asarray(im, dtype=np.float32) / 255.0
    if rot90:
        arr = np.rot90(arr, k=rot90)
    if tint is not None:
        arr = arr.copy()
        arr[..., 0] = np.clip(arr[..., 0] * tint[0], 0.0, 1.0)
        arr[..., 1] = np.clip(arr[..., 1] * tint[1], 0.0, 1.0)
        arr[..., 2] = np.clip(arr[..., 2] * tint[2], 0.0, 1.0)
    if alpha_scale != 1.0:
        arr = arr.copy()
        arr[..., 3] = np.clip(arr[..., 3] * alpha_scale, 0.0, 1.0)
    return arr


@dataclass(frozen=True)
class MatSpec:
    top: str
    left: str
    right: str
    translucent: bool = False
    emissive: bool = False
    bloom: float = 0.0
    bloom_color: tuple[float, float, float] | None = None
    frame: int = 0
    alpha_scale: float = 1.0
    tint: tuple[float, float, float] | None = None
    cull_group: str = ""


def _m(
    top: str,
    side: str | None = None,
    right: str | None = None,
    *,
    translucent: bool = False,
    emissive: bool = False,
    bloom: float = 0.0,
    bloom_color: tuple[float, float, float] | None = None,
    frame: int = 0,
    alpha_scale: float = 1.0,
    tint: tuple[float, float, float] | None = None,
    cull_group: str = "",
) -> MatSpec:
    s = side or top
    r = right or s
    return MatSpec(top, s, r, translucent, emissive, bloom, bloom_color, frame, alpha_scale, tint, cull_group)


# Authentic in-game Sencly block texture catalog (100% real textures from assets/sencly/textures/block/)
MATERIALS: dict[str, MatSpec] = {
    # Primary White-Orange Aerospace casings
    "clean_casing": _m("industrial/cap.png", "industrial/cover_clean.png"),
    "clean_panel": _m("industrial/cap.png", "workshop/panel_clean.png"),
    "clean_lid": _m("workshop/lid_clean.png", "industrial/cover_clean.png"),
    "machine_casing": _m("industrial/cap.png", "industrial/cover_machine.png"),
    "machine_panel": _m("workshop/lid_machine.png", "workshop/panel_machine.png"),
    "chem_casing": _m("workshop/lid_chem.png", "industrial/cover_chem.png"),
    "chem_panel": _m("workshop/lid_chem.png", "workshop/panel_chem.png"),
    "thermal_casing": _m("workshop/lid_thermal.png", "industrial/cover_thermal.png"),
    "thermal_panel": _m("workshop/lid_thermal.png", "workshop/panel_thermal.png"),
    "logistics_casing": _m("industrial/cap.png", "industrial/cover_logistics.png"),
    "logistics_panel": _m("workshop/lid_logistics.png", "workshop/panel_logistics.png"),
    "dyson_casing": _m("workshop/lid_dyson.png", "industrial/cover_dyson.png"),
    "dyson_panel": _m("workshop/lid_dyson.png", "workshop/panel_dyson.png"),
    "work_cell": _m("industrial/cap.png", "industrial/cover_cell.png"),

    # Structural titanium frames, decks, hulls, aerospace livery
    "load_beam": _m("bay_keel.png", "industrial/louvre.png"),
    "steel_frame": _m("bay_steel.png", "workshop/rib.png"),
    "berth_deck": _m("industrial/tread.png", "bay_keel.png"),
    "ceramic_hull": _m("bay_ivory.png", "bay_ivory.png"),
    "panel_white": _m("industrial/panel.png", "industrial/panel.png"),
    "orange_stripe": _m("industrial/cap.png", "bay_stripe.png"),
    "orange_trim": _m("industrial/enamel.png", "industrial/lock.png"),
    "dark_hull": _m("industrial/charcoal.png", "bay_keel.png"),

    # Coils, filters, cooling, ducts, pipes, mirrors
    "induction_coil": _m("industrial/cap.png", "industrial/winding.png", bloom=0.22, bloom_color=(1.0, 0.55, 0.14)),
    "heat_coil_lit": _m("industrial/cap.png", "industrial/incandescent.png", emissive=True, bloom=0.48, bloom_color=(1.0, 0.58, 0.12), frame=2),
    "field_coil": _m("workshop/lid_dyson.png", "industrial/plasma.png", bloom=0.28, bloom_color=(0.22, 0.88, 0.96)),
    "field_coil_lit": _m("workshop/lid_dyson.png", "industrial/stator.png", emissive=True, bloom=0.46, bloom_color=(0.24, 0.92, 1.0), frame=1),
    "clean_filter": _m("industrial/filter.png", "industrial/cover_clean.png"),
    "cooling_loop": _m("industrial/fin.png", "workshop/rib.png"),
    "radiator_glow": _m("industrial/fin.png", "industrial/stream.png", emissive=True, bloom=0.44, bloom_color=(0.25, 0.90, 0.98)),
    "exhaust_duct": _m("industrial/intake.png", "industrial/louvre.png"),
    "pipe_rack": _m("fluid_port.png", "industrial/chase.png"),
    "power_spine": _m("industrial/grid.png", "industrial/trace.png"),
    "receiver_mirror": _m("industrial/mirror.png", "industrial/cover_dyson.png"),
    "focus_array": _m("workshop/lid_dyson.png", "industrial/lens.png", emissive=True, bloom=0.48, bloom_color=(0.28, 0.92, 1.0)),
    "focus_gold": _m("industrial/reactor.png", "industrial/lens.png", emissive=True, bloom=0.68, bloom_color=(1.0, 0.76, 0.20)),
    "guidance_beacon": _m("industrial/iris.png", "industrial/guide.png", emissive=True, bloom=0.52, bloom_color=(0.30, 0.94, 1.0)),

    # Translucent glass & luminous cores
    "research_glass": _m("research_glass.png", "research_glass.png", translucent=True, cull_group="glass"),
    "cyan_glass": _m("industrial/glass.png", "industrial/glass.png", translucent=True, alpha_scale=0.58, cull_group="cglass"),
    "reaction_column": _m("industrial/bubbles.png", "industrial/bubbles.png", emissive=True, bloom=0.48, bloom_color=(0.22, 0.90, 0.96)),
    "plasma_core": _m("industrial/ignition.png", "industrial/ignition.png", emissive=True, bloom=0.72, bloom_color=(0.22, 0.92, 1.0), frame=3),
    "cyan_lamp": _m("bay_cyan.png", "bay_cyan.png", emissive=True, bloom=0.62, bloom_color=(0.24, 0.94, 1.0)),
    "star_core": _m("industrial/incandescent.png", "industrial/incandescent.png", emissive=True, bloom=0.76, bloom_color=(1.0, 0.72, 0.16), frame=1),
    "amber_lamp": _m("bay_amber.png", "bay_amber.png", emissive=True, bloom=0.68, bloom_color=(1.0, 0.66, 0.16)),
    "emerald_core": _m("industrial/current.png", "industrial/current.png", emissive=True, bloom=0.55, bloom_color=(0.30, 0.94, 0.72), tint=(0.65, 1.15, 0.82)),

    # Real Port & Hatch faces (front = +Z left-front face)
    "energy_hatch": _m("industrial/cap.png", "workshop/port_energy_hatch.png", "industrial/cover_machine.png"),
    "transit_power": _m("workshop/lid_dyson.png", "workshop/port_transit_power_inlet.png", "industrial/cover_dyson.png"),
    "generator_bus": _m("workshop/lid_dyson.png", "workshop/port_generator_bus.png", "industrial/cover_dyson.png"),
    "input_bus": _m("industrial/cap.png", "workshop/port_input_bus.png", "industrial/cover_machine.png"),
    "output_bus": _m("industrial/cap.png", "workshop/port_output_bus.png", "industrial/cover_machine.png"),
    "service_panel": _m("industrial/cap.png", "workshop/port_service_panel.png", "industrial/cover_machine.png"),
    "liquid_in": _m("workshop/lid_chem.png", "workshop/port_liquid_inlet.png", "industrial/cover_chem.png"),
    "liquid_out": _m("workshop/lid_chem.png", "workshop/port_liquid_outlet.png", "industrial/cover_chem.png"),
    "gas_in": _m("workshop/lid_chem.png", "workshop/port_gas_inlet.png", "industrial/cover_chem.png"),
    "gas_out": _m("workshop/lid_chem.png", "workshop/port_gas_outlet.png", "industrial/cover_chem.png"),

    # Real Controller Front Blocks (actual in-game badge_*.png on front +Z face!)
    "ctrl_induction_furnace": _m("workshop/lid_thermal.png", "industrial/badge_induction_furnace.png", "industrial/cover_thermal.png", bloom=0.25, bloom_color=(1.0, 0.56, 0.16)),
    "ctrl_chemical_reactor": _m("workshop/lid_chem.png", "industrial/badge_chemical_reactor.png", "industrial/cover_chem.png", bloom=0.25, bloom_color=(0.24, 0.90, 0.96)),
    "ctrl_lithography_array": _m("workshop/lid_clean.png", "industrial/badge_lithography_array.png", "industrial/cover_clean.png", bloom=0.25, bloom_color=(0.24, 0.90, 0.96)),
    "ctrl_shipyard": _m("workshop/lid_logistics.png", "industrial/badge_shipyard.png", "industrial/cover_logistics.png", bloom=0.25, bloom_color=(0.28, 0.90, 1.0)),
    "ctrl_interstellar_tower": _m("workshop/lid_logistics.png", "industrial/badge_interstellar_tower.png", "industrial/cover_logistics.png", bloom=0.28, bloom_color=(1.0, 0.62, 0.18)),
    "ctrl_fusion_station": _m("workshop/lid_dyson.png", "industrial/badge_fusion_station.png", "industrial/cover_dyson.png", bloom=0.30, bloom_color=(1.0, 0.62, 0.18)),
    "ctrl_ray_receiver": _m("workshop/lid_dyson.png", "industrial/badge_ray_receiver.png", "industrial/cover_dyson.png", bloom=0.28, bloom_color=(1.0, 0.72, 0.24)),
    "ctrl_rail_ejector": _m("workshop/lid_dyson.png", "industrial/badge_rail_ejector.png", "industrial/cover_dyson.png", bloom=0.25, bloom_color=(1.0, 0.60, 0.16)),
    "ctrl_stellar_generator": _m("workshop/lid_dyson.png", "industrial/badge_stellar_generator.png", "industrial/cover_dyson.png", bloom=0.35, bloom_color=(1.0, 0.68, 0.22)),
    "ctrl_wash_plant": _m("workshop/lid_chem.png", "industrial/badge_wash_plant.png", "industrial/cover_chem.png", bloom=0.25, bloom_color=(0.24, 0.92, 0.98)),
    "ctrl_orbital_line": _m("workshop/lid_logistics.png", "industrial/badge_orbital_line.png", "industrial/cover_logistics.png", bloom=0.25, bloom_color=(0.26, 0.90, 0.98)),
    "ctrl_processing_array": _m("workshop/lid_machine.png", "industrial/badge_processing_array.png", "industrial/cover_machine.png", bloom=0.25, bloom_color=(0.26, 0.90, 0.98)),
    "ctrl_matrix_lab": _m("workshop/lid_clean.png", "industrial/badge_matrix_lab.png", "industrial/cover_clean.png", bloom=0.30, bloom_color=(0.26, 0.94, 1.0)),

    # Single-block machines, belts, deposits, power & outpost defense
    "warehouse": _m("warehouse_top.png", "warehouse_side.png", "warehouse_side.png"),
    "miner": _m("industrial/cap.png", "miner_mechanics.png", "industrial/cover_machine.png"),
    "miner_mk2": _m("industrial/cap.png", "miner_mk2_mechanics.png", "industrial/cover_machine.png"),
    "belt": _m("track.png", "workshop/apron.png", "bay_keel.png"),
    "timed_belt": _m("timed_track.png", "workshop/apron.png", "bay_keel.png"),
    "maglev_belt": _m("magnetic_track.png", "industrial/trace.png", "bay_keel.png", bloom=0.32, bloom_color=(0.45, 0.72, 1.0)),
    "display_lab": _m("workshop/lid_clean.png", "workshop/display_lab.png", "industrial/cover_clean.png", bloom=0.35, bloom_color=(0.25, 0.95, 1.0)),
    "display_power": _m("workshop/lid_machine.png", "workshop/display_power.png", "industrial/cover_machine.png", bloom=0.30, bloom_color=(1.0, 0.76, 0.24)),
    "display_route": _m("workshop/lid_logistics.png", "workshop/display_route.png", "industrial/cover_logistics.png", bloom=0.28, bloom_color=(1.0, 0.65, 0.18)),
    "display_flow": _m("workshop/lid_chem.png", "workshop/display_flow.png", "industrial/cover_chem.png", bloom=0.35, bloom_color=(0.24, 0.94, 1.0)),
    "geothermal": _m("geothermal_generator_top.png", "geothermal_generator.png", "geothermal_generator.png", bloom=0.45, bloom_color=(1.0, 0.56, 0.16)),
    "coal_gen": _m("coal_generator_top.png", "coal_generator.png", "industrial/cover_thermal.png"),
    "solar_panel": _m("solar_panel_top.png", "bay_keel.png", "bay_keel.png"),
    "energy_exchanger": _m("energy_exchanger_top.png", "energy_exchanger.png", "energy_exchanger.png", bloom=0.32, bloom_color=(0.28, 0.90, 1.0)),
    "wind_turbine": _m("wind_turbine_top.png", "wind_turbine.png", "industrial/cover_clean.png"),
    "power_pole": _m("industrial/grid.png", "power_pole.png", "power_pole.png"),
    "ore_copper": _m("workshop/ore_copper_cap.png", "workshop/ore_copper_face.png", "workshop/ore_copper_face.png"),
    "ore_banded": _m("workshop/ore_banded_cap.png", "workshop/ore_banded_face.png", "workshop/ore_banded_face.png"),
    "ore_titanium": _m("workshop/ore_titanium_cap.png", "workshop/ore_titanium_face.png", "workshop/ore_titanium_face.png"),
    "shield_gen": _m("industrial/iris.png", "workshop/panel_dyson.png", "industrial/cover_dyson.png", bloom=0.50, bloom_color=(0.26, 0.92, 1.0)),
    "turret_hull": _m("shell.png", "hatch.png", "vent.png"),
    "turret_dark": _m("carbon.png", "alloy.png", "carbon.png"),
}


@dataclass
class Voxel:
    x: int
    y: int
    z: int
    mat: str
    box: tuple[float, float, float, float, float, float] = (0.0, 0.0, 0.0, 1.0, 1.0, 1.0)
    rot_top: int = 0
    left_override: str | None = None
    right_override: str | None = None
    top_override: str | None = None

    @property
    def is_full(self) -> bool:
        return self.box == (0.0, 0.0, 0.0, 1.0, 1.0, 1.0)


@dataclass
class Ring3D:
    center: tuple[float, float, float]
    radius: float
    color: tuple[int, int, int]
    width: float = 3.5
    alpha: float = 0.85
    tilt_x: float = 0.0  # radians around X
    tilt_z: float = 0.0  # radians around Z
    segments: int = 72


@dataclass
class Beam3D:
    p0: tuple[float, float, float]
    p1: tuple[float, float, float]
    color: tuple[int, int, int]
    width: float = 5.5
    alpha: float = 0.90


@dataclass
class Orb3D:
    pos: tuple[float, float, float]
    radius_blocks: float
    color: tuple[int, int, int]
    alpha: float = 0.78
    hot_core: bool = True


def _rot_vec(v: tuple[float, float, float], tilt_x: float, tilt_z: float) -> tuple[float, float, float]:
    x, y, z = v
    if tilt_x:
        cx, sx = math.cos(tilt_x), math.sin(tilt_x)
        y, z = y * cx - z * sx, y * sx + z * cx
    if tilt_z:
        cz, sz = math.cos(tilt_z), math.sin(tilt_z)
        x, y = x * cz - y * sz, x * sz + y * cz
    return x, y, z


class VoxelScene:
    """Vectorized numpy/PIL real-texture isometric Minecraft voxel renderer with AO and emissive bloom."""

    def __init__(self, size: int = 512, margin: float = 34.0):
        self.size = size
        self.margin = margin
        self.voxels: dict[tuple[int, int, int], Voxel] = {}
        self.rings: list[Ring3D] = []
        self.beams: list[Beam3D] = []
        self.orbs: list[Orb3D] = []

    def set(
        self,
        x: int,
        y: int,
        z: int,
        mat: str,
        *,
        box: tuple[float, float, float, float, float, float] = (0.0, 0.0, 0.0, 1.0, 1.0, 1.0),
        rot_top: int = 0,
        left_override: str | None = None,
        right_override: str | None = None,
        top_override: str | None = None,
    ):
        self.voxels[(x, y, z)] = Voxel(x, y, z, mat, box, rot_top, left_override, right_override, top_override)

    def clear(self, x: int, y: int, z: int):
        self.voxels.pop((x, y, z), None)

    def fill(
        self,
        x0: int,
        y0: int,
        z0: int,
        x1: int,
        y1: int,
        z1: int,
        mat: str,
        *,
        box: tuple[float, float, float, float, float, float] = (0.0, 0.0, 0.0, 1.0, 1.0, 1.0),
    ):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                for z in range(z0, z1 + 1):
                    self.set(x, y, z, mat, box=box)

    def hollow_box(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int, mat: str):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                for z in range(z0, z1 + 1):
                    if x in (x0, x1) or y in (y0, y1) or z in (z0, z1):
                        self.set(x, y, z, mat)

    def disc(
        self,
        cx: int,
        y: int,
        cz: int,
        radius: int,
        cut: int,
        wall: str,
        core: str | None = None,
    ):
        """Chamfered octagonal disc matching Sencly's FactoryShapes.Plan.disc()."""
        for i in range(-radius, radius + 1):
            for j in range(-radius, radius + 1):
                s = abs(i) + abs(j)
                m = max(abs(i), abs(j))
                if s > 2 * radius - cut:
                    continue
                rim = (m == radius) or (s == 2 * radius - cut)
                if rim:
                    self.set(cx + i, y, cz + j, wall)
                elif core is not None:
                    if core == "AIR":
                        self.clear(cx + i, y, cz + j)
                    else:
                        self.set(cx + i, y, cz + j, core)

    def ring(
        self,
        center: tuple[float, float, float],
        radius: float,
        color: tuple[int, int, int],
        width: float = 3.5,
        alpha: float = 0.85,
        tilt_x: float = 0.0,
        tilt_z: float = 0.0,
    ):
        self.rings.append(Ring3D(center, radius, color, width, alpha, tilt_x, tilt_z))

    def beam(
        self,
        p0: tuple[float, float, float],
        p1: tuple[float, float, float],
        color: tuple[int, int, int],
        width: float = 5.5,
        alpha: float = 0.90,
    ):
        self.beams.append(Beam3D(p0, p1, color, width, alpha))

    def orb(
        self,
        pos: tuple[float, float, float],
        radius_blocks: float,
        color: tuple[int, int, int],
        alpha: float = 0.78,
        hot_core: bool = True,
    ):
        self.orbs.append(Orb3D(pos, radius_blocks, color, alpha, hot_core))

    def _is_opaque_full(self, x: int, y: int, z: int) -> bool:
        v = self.voxels.get((x, y, z))
        if v is None or not v.is_full:
            return False
        return not MATERIALS[v.mat].translucent

    def _culls_neighbor(self, cur: Voxel, nx: int, ny: int, nz: int) -> bool:
        if not cur.is_full:
            return False
        nb = self.voxels.get((nx, ny, nz))
        if nb is None or not nb.is_full:
            return False
        m_cur = MATERIALS[cur.mat]
        m_nb = MATERIALS[nb.mat]
        if not m_nb.translucent:
            return True
        if m_cur.translucent and m_cur.cull_group and m_cur.cull_group == m_nb.cull_group:
            return True
        return False

    @staticmethod
    def _raw_proj(x: float, y: float, z: float) -> tuple[float, float]:
        return (x - z) * COS30, (x + z) * SIN30 - y

    def _compute_framing(self, w: int) -> tuple[float, float, float]:
        xs: list[float] = []
        ys: list[float] = []
        for v in self.voxels.values():
            x0, y0, z0, x1, y1, z1 = v.box
            for dx in (x0, x1):
                for dy in (y0, y1):
                    for dz in (z0, z1):
                        rx, ry = self._raw_proj(v.x + dx, v.y + dy, v.z + dz)
                        xs.append(rx)
                        ys.append(ry)
        for r in self.rings:
            cx, cy, cz = r.center
            for k in range(16):
                a = k * math.tau / 16
                vx, vy, vz = _rot_vec((math.cos(a) * r.radius, 0.0, math.sin(a) * r.radius), r.tilt_x, r.tilt_z)
                rx, ry = self._raw_proj(cx + vx, cy + vy, cz + vz)
                xs.append(rx)
                ys.append(ry)
        for b in self.beams:
            for p in (b.p0, b.p1):
                rx, ry = self._raw_proj(*p)
                xs.append(rx)
                ys.append(ry)
        min_x, max_x = min(xs), max(xs)
        min_y, max_y = min(ys), max(ys)
        span_x = max(1e-3, max_x - min_x)
        span_y = max(1e-3, max_y - min_y)
        pad = self.margin * (w / self.size)
        avail_w = w - 2.0 * pad
        avail_h = w - 2.0 * pad - 10.0 * (w / self.size)  # slight bottom breath for contact shadow
        scale = min(avail_w / span_x, avail_h / span_y)
        cx = w * 0.5 - (min_x + max_x) * 0.5 * scale
        cy = (w - 8.0 * (w / self.size)) * 0.5 - (min_y + max_y) * 0.5 * scale
        return scale, cx, cy

    def _vertex_ao(self, s1: bool, s2: bool, c: bool) -> float:
        occ = 3 if (s1 and s2) else (int(s1) + int(s2) + int(c))
        return AO_CURVE[occ]

    def _raster_face(
        self,
        canvas: np.ndarray,
        emissive_buf: np.ndarray,
        p00: tuple[float, float],
        p10: tuple[float, float],
        p01: tuple[float, float],
        tex: np.ndarray,
        shade: np.ndarray,
        ao4: tuple[float, float, float, float],
        emissive: bool,
        bloom: float,
        bloom_color: tuple[float, float, float] | None,
    ):
        """Vectorized exact affine nearest-neighbor face rasterizer with smooth corner AO."""
        H, W, _ = canvas.shape
        x00, y00 = p00
        e1x, e1y = p10[0] - x00, p10[1] - y00
        e2x, e2y = p01[0] - x00, p01[1] - y00
        det = e1x * e2y - e1y * e2x
        if abs(det) < 1e-6:
            return
        inv_det = 1.0 / det

        p11x, p11y = p10[0] + e2x, p10[1] + e2y
        xmin = max(0, int(math.floor(min(x00, p10[0], p01[0], p11x))) - 1)
        xmax = min(W - 1, int(math.ceil(max(x00, p10[0], p01[0], p11x))) + 1)
        ymin = max(0, int(math.floor(min(y00, p10[1], p01[1], p11y))) - 1)
        ymax = min(H - 1, int(math.ceil(max(y00, p10[1], p01[1], p11y))) + 1)
        if xmin > xmax or ymin > ymax:
            return

        gx = np.arange(xmin, xmax + 1, dtype=np.float32) + 0.5 - x00
        gy = np.arange(ymin, ymax + 1, dtype=np.float32) + 0.5 - y00
        dx = gx[None, :]
        dy = gy[:, None]

        u = (dx * e2y - dy * e2x) * inv_det
        v = (-dx * e1y + dy * e1x) * inv_det

        # Slight 0.008 tolerance prevents 1px subpixel gaps between abutting faces
        eps = 0.008
        mask = (u >= -eps) & (u <= 1.0 + eps) & (v >= -eps) & (v <= 1.0 + eps)
        if not np.any(mask):
            return

        uc = np.clip(u[mask], 0.0, 0.99999)
        vc = np.clip(v[mask], 0.0, 0.99999)
        th, tw, _ = tex.shape
        tx = (uc * tw).astype(np.int32)
        ty = (vc * th).astype(np.int32)
        src = tex[ty, tx]  # (N, 4)

        sa = src[:, 3]
        if np.max(sa) < 1e-4:
            return

        if emissive:
            rgb = np.clip(src[:, :3] * 1.08, 0.0, 1.0)
        else:
            ao00, ao10, ao01, ao11 = ao4
            ao = (
                ao00 * (1.0 - uc) * (1.0 - vc)
                + ao10 * uc * (1.0 - vc)
                + ao01 * (1.0 - uc) * vc
                + ao11 * uc * vc
            )
            rgb = np.clip(src[:, :3] * shade[None, :] * ao[:, None], 0.0, 1.0)

        sub = canvas[ymin : ymax + 1, xmin : xmax + 1]
        dst = sub[mask]
        da = dst[:, 3]
        inv_sa = 1.0 - sa
        out_a = sa + da * inv_sa
        safe_a = np.maximum(out_a, 1e-6)
        out_rgb = (rgb * sa[:, None] + dst[:, :3] * (da * inv_sa)[:, None]) / safe_a[:, None]
        dst[:, :3] = out_rgb
        dst[:, 3] = out_a
        sub[mask] = dst

        if bloom > 0.0:
            eb = emissive_buf[ymin : ymax + 1, xmin : xmax + 1]
            edst = eb[mask]
            # Weight bloom by pixel luminance/saturation so only luminous glyphs & coils glow, not dark frames!
            lum = 0.299 * src[:, 0] + 0.587 * src[:, 1] + 0.114 * src[:, 2]
            sat = np.max(src[:, :3], axis=1) - np.min(src[:, :3], axis=1)
            glow_mask = np.clip((lum - 0.36) * 1.9 + sat * 0.65, 0.0, 1.0) if not emissive else np.clip(lum * 1.25, 0.0, 1.0)
            ea = np.clip(sa * bloom * glow_mask, 0.0, 1.0)
            if bloom_color is not None:
                bc = np.array(bloom_color, dtype=np.float32)
                ergb = np.clip(src[:, :3] * 0.45 + bc[None, :] * 0.55, 0.0, 1.0)
            else:
                ergb = src[:, :3]
            edst[:, :3] = np.clip(edst[:, :3] + ergb * ea[:, None], 0.0, 1.0)
            edst[:, 3] = np.clip(edst[:, 3] + ea, 0.0, 1.0)
            eb[mask] = edst

    def render(self) -> Image.Image:
        ss = 2
        W = self.size * ss
        scale, cx, cy = self._compute_framing(W)

        def proj(x: float, y: float, z: float) -> tuple[float, float]:
            rx, ry = self._raw_proj(x, y, z)
            return cx + rx * scale, cy + ry * scale

        canvas = np.zeros((W, W, 4), dtype=np.float32)
        emissive_buf = np.zeros((W, W, 4), dtype=np.float32)

        # Ground contact shadow underneath footprint
        foot_xs: list[float] = []
        foot_ys: list[float] = []
        min_vy = min(v.y for v in self.voxels.values())
        for v in self.voxels.values():
            sx, sy = proj(v.x + 0.5, min_vy, v.z + 0.5)
            foot_xs.append(sx)
            foot_ys.append(sy)
        sh_im = Image.new("RGBA", (W, W), (0, 0, 0, 0))
        sh_draw = ImageDraw.Draw(sh_im, "RGBA")
        scx = (min(foot_xs) + max(foot_xs)) * 0.5
        scy = (min(foot_ys) + max(foot_ys)) * 0.5 + 8 * ss
        srx = max(60 * ss, (max(foot_xs) - min(foot_xs)) * 0.56)
        sry = max(24 * ss, (max(foot_ys) - min(foot_ys)) * 0.52)
        sh_draw.ellipse((scx - srx, scy - sry, scx + srx, scy + sry), fill=(6, 10, 18, 128))
        sh_im = sh_im.filter(ImageFilter.GaussianBlur(18 * ss))
        canvas[:] = np.asarray(sh_im, dtype=np.float32) / 255.0

        # Build unified depth-sorted draw queue: voxels + 3D ring segments + 3D beams + 3D orbs
        # Exact isometric painter's depth for axis-aligned voxels is (x + y + z).
        draw_items: list[tuple[float, int, str, object]] = []
        for v in self.voxels.values():
            # Tie-breaker: solid/opaque before translucent at same depth; lower y before higher y
            m = MATERIALS[v.mat]
            prio = 2 if m.translucent else 1
            depth = (v.x + 0.5) + (v.y + 0.5) + (v.z + 0.5)
            draw_items.append((depth, prio, "voxel", v))

        for r in self.rings:
            rcx, rcy, rcz = r.center
            pts = []
            for k in range(r.segments + 1):
                a = k * math.tau / r.segments
                vx, vy, vz = _rot_vec((math.cos(a) * r.radius, 0.0, math.sin(a) * r.radius), r.tilt_x, r.tilt_z)
                pts.append((rcx + vx, rcy + vy, rcz + vz))
            for k in range(r.segments):
                p0, p1 = pts[k], pts[k + 1]
                mx, my, mz = (p0[0] + p1[0]) * 0.5, (p0[1] + p1[1]) * 0.5, (p0[2] + p1[2]) * 0.5
                draw_items.append((mx + my + mz, 3, "seg", (p0, p1, r.color, r.width, r.alpha)))

        for b in self.beams:
            mx = (b.p0[0] + b.p1[0]) * 0.5
            my = (b.p0[1] + b.p1[1]) * 0.5
            mz = (b.p0[2] + b.p1[2]) * 0.5
            draw_items.append((mx + my + mz + 0.2, 3, "beam", b))

        for o in self.orbs:
            draw_items.append((o.pos[0] + o.pos[1] + o.pos[2] + 0.05, 3, "orb", o))

        draw_items.sort(key=lambda item: (item[0], item[1]))

        # Helper to flush vector overlay strokes cleanly onto numpy buffers in depth order
        def composite_pil(pil_img: Image.Image, target: np.ndarray, additive: bool = False):
            arr = np.asarray(pil_img, dtype=np.float32) / 255.0
            a = arr[..., 3:4]
            if not np.any(a > 1e-4):
                return
            if additive:
                target[..., :3] = np.clip(target[..., :3] + arr[..., :3] * a, 0.0, 1.0)
                target[..., 3:4] = np.clip(target[..., 3:4] + a, 0.0, 1.0)
            else:
                da = target[..., 3:4]
                inv = 1.0 - a
                oa = a + da * inv
                target[..., :3] = (arr[..., :3] * a + target[..., :3] * da * inv) / np.maximum(oa, 1e-6)
                target[..., 3:4] = oa

        pending_crisp = Image.new("RGBA", (W, W), (0, 0, 0, 0))
        pending_glow = Image.new("RGBA", (W, W), (0, 0, 0, 0))
        cdraw = ImageDraw.Draw(pending_crisp, "RGBA")
        gdraw = ImageDraw.Draw(pending_glow, "RGBA")
        has_pending = False

        def flush_overlays():
            nonlocal pending_crisp, pending_glow, cdraw, gdraw, has_pending
            if not has_pending:
                return
            composite_pil(pending_crisp, canvas, additive=False)
            composite_pil(pending_glow, emissive_buf, additive=True)
            pending_crisp = Image.new("RGBA", (W, W), (0, 0, 0, 0))
            pending_glow = Image.new("RGBA", (W, W), (0, 0, 0, 0))
            cdraw = ImageDraw.Draw(pending_crisp, "RGBA")
            gdraw = ImageDraw.Draw(pending_glow, "RGBA")
            has_pending = False

        for _, _, kind, data in draw_items:
            if kind == "voxel":
                flush_overlays()
                v: Voxel = data  # type: ignore[assignment]
                mat = MATERIALS[v.mat]
                x, y, z = v.x, v.y, v.z
                x0, y0, z0, x1, y1, z1 = v.box
                full = v.is_full
                use_ao = full and (not mat.emissive) and (not mat.translucent)

                # Visible faces: +Z (Left-front), +X (Right-front), +Y (Top)
                # 1) +Z Left-front face
                if not self._culls_neighbor(v, x, y, z + 1):
                    t_left = load_tex(v.left_override or mat.left, frame=mat.frame, alpha_scale=mat.alpha_scale, tint=mat.tint)
                    if use_ao:
                        ao00 = self._vertex_ao(self._is_opaque_full(x - 1, y, z + 1), self._is_opaque_full(x, y + 1, z + 1), self._is_opaque_full(x - 1, y + 1, z + 1))
                        ao10 = self._vertex_ao(self._is_opaque_full(x + 1, y, z + 1), self._is_opaque_full(x, y + 1, z + 1), self._is_opaque_full(x + 1, y + 1, z + 1))
                        ao01 = self._vertex_ao(self._is_opaque_full(x - 1, y, z + 1), self._is_opaque_full(x, y - 1, z + 1), self._is_opaque_full(x - 1, y - 1, z + 1))
                        ao11 = self._vertex_ao(self._is_opaque_full(x + 1, y, z + 1), self._is_opaque_full(x, y - 1, z + 1), self._is_opaque_full(x + 1, y - 1, z + 1))
                    else:
                        ao00 = ao10 = ao01 = ao11 = 1.0
                    self._raster_face(
                        canvas, emissive_buf,
                        proj(x + x0, y + y1, z + z1),
                        proj(x + x1, y + y1, z + z1),
                        proj(x + x0, y + y0, z + z1),
                        t_left, SHADE_LEFT, (ao00, ao10, ao01, ao11),
                        mat.emissive, mat.bloom, mat.bloom_color,
                    )

                # 2) +X Right-front face
                if not self._culls_neighbor(v, x + 1, y, z):
                    t_right = load_tex(v.right_override or mat.right, frame=mat.frame, alpha_scale=mat.alpha_scale, tint=mat.tint)
                    if use_ao:
                        ao00 = self._vertex_ao(self._is_opaque_full(x + 1, y, z + 1), self._is_opaque_full(x + 1, y + 1, z), self._is_opaque_full(x + 1, y + 1, z + 1))
                        ao10 = self._vertex_ao(self._is_opaque_full(x + 1, y, z - 1), self._is_opaque_full(x + 1, y + 1, z), self._is_opaque_full(x + 1, y + 1, z - 1))
                        ao01 = self._vertex_ao(self._is_opaque_full(x + 1, y, z + 1), self._is_opaque_full(x + 1, y - 1, z), self._is_opaque_full(x + 1, y - 1, z + 1))
                        ao11 = self._vertex_ao(self._is_opaque_full(x + 1, y, z - 1), self._is_opaque_full(x + 1, y - 1, z), self._is_opaque_full(x + 1, y - 1, z - 1))
                    else:
                        ao00 = ao10 = ao01 = ao11 = 1.0
                    self._raster_face(
                        canvas, emissive_buf,
                        proj(x + x1, y + y1, z + z1),
                        proj(x + x1, y + y1, z + z0),
                        proj(x + x1, y + y0, z + z1),
                        t_right, SHADE_RIGHT, (ao00, ao10, ao01, ao11),
                        mat.emissive, mat.bloom, mat.bloom_color,
                    )

                # 3) +Y Top face
                if not self._culls_neighbor(v, x, y + 1, z):
                    t_top = load_tex(v.top_override or mat.top, frame=mat.frame, rot90=v.rot_top, alpha_scale=mat.alpha_scale, tint=mat.tint)
                    if use_ao:
                        ao00 = self._vertex_ao(self._is_opaque_full(x - 1, y + 1, z), self._is_opaque_full(x, y + 1, z - 1), self._is_opaque_full(x - 1, y + 1, z - 1))
                        ao10 = self._vertex_ao(self._is_opaque_full(x + 1, y + 1, z), self._is_opaque_full(x, y + 1, z - 1), self._is_opaque_full(x + 1, y + 1, z - 1))
                        ao01 = self._vertex_ao(self._is_opaque_full(x - 1, y + 1, z), self._is_opaque_full(x, y + 1, z + 1), self._is_opaque_full(x - 1, y + 1, z + 1))
                        ao11 = self._vertex_ao(self._is_opaque_full(x + 1, y + 1, z), self._is_opaque_full(x, y + 1, z + 1), self._is_opaque_full(x + 1, y + 1, z + 1))
                    else:
                        ao00 = ao10 = ao01 = ao11 = 1.0
                    self._raster_face(
                        canvas, emissive_buf,
                        proj(x + x0, y + y1, z + z0),
                        proj(x + x1, y + y1, z + z0),
                        proj(x + x0, y + y1, z + z1),
                        t_top, SHADE_TOP, (ao00, ao10, ao01, ao11),
                        mat.emissive, mat.bloom, mat.bloom_color,
                    )

            elif kind == "seg":
                p0, p1, col, wd, alp = data  # type: ignore[misc]
                a = proj(*p0)
                b = proj(*p1)
                w_crisp = max(2, int(round(wd * ss * 0.72)))
                w_glow = max(4, int(round((wd + 2.5) * ss)))
                cdraw.line((a[0], a[1], b[0], b[1]), fill=(*col, int(255 * alp)), width=w_crisp)
                gdraw.line((a[0], a[1], b[0], b[1]), fill=(*col, int(215 * alp)), width=w_glow)
                has_pending = True

            elif kind == "beam":
                b: Beam3D = data  # type: ignore[assignment]
                a = proj(*b.p0)
                c = proj(*b.p1)
                gdraw.line((a[0], a[1], c[0], c[1]), fill=(*b.color, int(235 * b.alpha)), width=max(6, int((b.width + 5) * ss)))
                cdraw.line((a[0], a[1], c[0], c[1]), fill=(*b.color, int(220 * b.alpha)), width=max(4, int(b.width * ss)))
                cdraw.line((a[0], a[1], c[0], c[1]), fill=(255, 252, 240, int(245 * b.alpha)), width=max(2, int(b.width * ss * 0.42)))
                has_pending = True

            elif kind == "orb":
                o: Orb3D = data  # type: ignore[assignment]
                px, py = proj(*o.pos)
                rad = o.radius_blocks * scale
                gdraw.ellipse((px - rad, py - rad, px + rad, py + rad), fill=(*o.color, int(235 * o.alpha)))
                if o.hot_core:
                    r2 = rad * 0.48
                    cdraw.ellipse((px - r2, py - r2, px + r2, py + r2), fill=(255, 250, 228, int(235 * o.alpha)))
                has_pending = True

        flush_overlays()

        # Subtle dual-radius emissive bloom composited via screen/additive-alpha so sharp pixels stay crisp
        em_u8 = np.clip(emissive_buf * 255.0, 0, 255).astype(np.uint8)
        em_img = Image.fromarray(em_u8, "RGBA")
        bloom_tight = np.asarray(em_img.filter(ImageFilter.GaussianBlur(3.5 * ss)), dtype=np.float32) / 255.0
        bloom_wide = np.asarray(em_img.filter(ImageFilter.GaussianBlur(13.0 * ss)), dtype=np.float32) / 255.0
        bloom_rgb = bloom_tight[..., :3] * 0.42 + bloom_wide[..., :3] * 0.34
        bloom_a = np.clip(bloom_tight[..., 3:4] * 0.48 + bloom_wide[..., 3:4] * 0.38, 0.0, 0.85)

        # Additive glow on RGB, union on alpha (for smooth glow extending into transparent margin)
        out_rgb = np.clip(canvas[..., :3] * canvas[..., 3:4] + bloom_rgb, 0.0, 1.0)
        out_a = np.clip(canvas[..., 3:4] + bloom_a * (1.0 - canvas[..., 3:4]), 0.0, 1.0)
        final = np.zeros_like(canvas)
        final[..., :3] = np.clip(out_rgb / np.maximum(out_a, 1e-6), 0.0, 1.0)
        final[..., 3:4] = out_a

        img = Image.fromarray(np.clip(final * 255.0, 0, 255).astype(np.uint8), "RGBA")
        return img.resize((self.size, self.size), Image.Resampling.LANCZOS)


# ==============================================================================
# 13 REAL-TEXTURE VOXEL MULTIBLOCK MODELS (100% original Sencly structures!)
# ==============================================================================

def make_guide() -> Image.Image:
    """Ⅰ-A: White-Orange Drop Pod + Copper Ore Vein + Ore Drill + Belt + Industrial Warehouse Mk.I + Matrix Lab."""
    s = VoxelScene()
    # Grounded starter pad + embedded copper ore deposit on front-left
    s.fill(-3, 0, -2, 3, 0, 3, "berth_deck")
    for x in (-3, 3):
        for z in range(-2, 4):
            s.set(x, 0, z, "load_beam")
    s.fill(-2, 0, 1, -1, 0, 2, "ore_copper")

    # White-Orange Emergency Drop Pod (back-left)
    s.fill(-3, 1, -2, -1, 3, 0, "ceramic_hull")
    for x in range(-3, 0):
        s.set(x, 2, 0, "orange_stripe")
        s.set(x, 2, -2, "orange_stripe")
    s.set(-1, 2, -1, "orange_stripe")
    s.set(-2, 2, 0, "research_glass")
    s.set(-2, 2, -1, "cyan_lamp")
    s.set(-2, 1, 0, "service_panel")
    s.set(-2, 4, -1, "guidance_beacon", box=(0.25, 0.0, 0.25, 0.75, 0.75, 0.75))

    # Ore Drill sitting directly over copper vein
    s.set(-2, 1, 2, "miner")
    s.set(-2, 2, 2, "machine_casing", box=(0.1, 0.0, 0.1, 0.9, 0.65, 0.9))

    # Conveyor Belt feeding right into Industrial Warehouse Mk.I
    for bx in (-1, 0, 1):
        s.set(bx, 1, 2, "belt", box=(0.0, 0.0, 0.12, 1.0, 0.42, 0.88), rot_top=1)

    # Industrial Warehouse Mk.I (2x2 front-right)
    s.fill(2, 1, 1, 3, 2, 2, "warehouse")
    s.set(2, 1, 2, "warehouse")
    s.set(3, 1, 2, "input_bus")

    # Matrix Lab Mk.I behind warehouse (glowing cyan research unit)
    s.fill(1, 1, -2, 2, 1, -1, "clean_casing")
    s.set(1, 2, -1, "ctrl_matrix_lab")
    s.set(2, 2, -1, "display_lab")
    s.set(1, 2, -2, "research_glass")
    s.set(2, 2, -2, "research_glass")
    s.set(1, 3, -1, "clean_filter", box=(0.05, 0.0, 0.05, 0.95, 0.45, 0.95))
    return s.render()


def make_sencly() -> Image.Image:
    """Ⅰ-B: Real 3x5x3 Induction Furnace + 3x6x3 Chemical Tower pair linked by pipe bridge."""
    s = VoxelScene()
    # Shared factory floor
    s.fill(-4, 0, -2, 4, 0, 2, "berth_deck")
    for x in range(-4, 5):
        s.set(x, 0, 2, "load_beam")
        s.set(x, 0, -2, "load_beam")

    # --- LEFT: 3x5x3 Induction Furnace (x=-4..-2, z=-1..1) ---
    s.fill(-4, 1, -1, -2, 1, 1, "thermal_casing")
    s.set(-3, 0, 1, "energy_hatch")
    s.set(-4, 0, 1, "service_panel")
    s.set(-2, 0, 1, "power_spine")
    s.set(-3, 1, 1, "ctrl_induction_furnace")
    s.set(-4, 1, 1, "input_bus")
    s.set(-2, 1, 1, "output_bus")
    # Glowing induction coil ring (y=2)
    s.fill(-4, 2, -1, -2, 2, 1, "heat_coil_lit")
    s.set(-3, 2, 0, "star_core")
    # Upper refractory + front viewing glass (y=3)
    s.fill(-4, 3, -1, -2, 3, 1, "thermal_casing")
    s.set(-3, 3, 1, "research_glass")
    s.set(-2, 3, 0, "research_glass")
    s.set(-3, 3, 0, "amber_lamp")
    # Exhaust & chiller cap (y=4)
    s.fill(-4, 4, -1, -2, 4, 1, "cooling_loop")
    s.set(-3, 4, 0, "exhaust_duct")
    s.set(-3, 5, 0, "exhaust_duct", box=(0.15, 0.0, 0.15, 0.85, 0.65, 0.85))

    # --- RIGHT: 3x6x3 Chemical Tower (x=1..3, z=-1..1) ---
    s.fill(1, 1, -1, 3, 1, 1, "chem_casing")
    s.set(2, 0, 1, "energy_hatch")
    s.set(1, 0, 1, "liquid_in")
    s.set(3, 0, 1, "liquid_out")
    s.set(2, 1, 1, "ctrl_chemical_reactor")
    s.set(1, 1, 1, "gas_in")
    s.set(3, 1, 1, "gas_out")
    # Reaction glass chamber (y=2)
    s.fill(1, 2, -1, 3, 2, 1, "research_glass")
    for cx in (1, 3):
        for cz in (-1, 1):
            s.set(cx, 2, cz, "chem_casing")
    s.set(2, 2, 0, "reaction_column")
    # Mid structural collar (y=3)
    s.fill(1, 3, -1, 3, 3, 1, "load_beam")
    s.set(2, 3, 1, "orange_stripe")
    s.set(3, 3, 0, "orange_stripe")
    s.set(2, 3, 0, "reaction_column")
    # Upper reflux section (y=4)
    s.fill(1, 4, -1, 3, 4, 1, "research_glass")
    for cx in (1, 3):
        for cz in (-1, 1):
            s.set(cx, 4, cz, "chem_panel")
    s.set(2, 4, 0, "reaction_column")
    # Side vertical pipe racks anchored cleanly to base + chiller crown (y=5)
    for y in range(1, 5):
        s.set(4, y, 0, "pipe_rack", box=(0.15, 0.0, 0.25, 0.65, 1.0, 0.75))
    s.fill(1, 5, -1, 3, 5, 1, "cooling_loop")
    s.set(2, 5, 0, "exhaust_duct")
    s.set(2, 6, 0, "exhaust_duct", box=(0.2, 0.0, 0.2, 0.8, 0.6, 0.8))

    # Overhead pipe bridge connecting Induction Furnace & Chemical Tower
    for px in (-1, 0):
        s.set(px, 3, 0, "pipe_rack", box=(0.0, 0.25, 0.25, 1.0, 0.75, 0.75))
        s.set(px, 1, 0, "belt", box=(0.0, 0.0, 0.2, 1.0, 0.42, 0.8), rot_top=1)
    return s.render()


def make_workshop() -> Image.Image:
    """Ⅰ-C: 5x5x5 Lithography Cleanroom (FactoryShapes.optics) with real research_glass, focus_array, and HEPA filter roof."""
    s = VoxelScene()
    # y=0: Cleanroom ceramic plinth + front ports
    s.fill(-2, 0, -2, 2, 0, 2, "clean_casing")
    s.set(0, 0, 2, "energy_hatch")
    s.set(-1, 0, 2, "service_panel")
    s.set(1, 0, 2, "power_spine")
    for z in (-1, 0, 1):
        s.set(0, 0, z, "power_spine")

    # y=1: Lower cleanroom wall + controller & buses
    s.disc(0, 1, 0, 2, 1, "clean_panel", "AIR")
    s.set(0, 1, 2, "ctrl_lithography_array")
    s.set(-1, 1, 2, "input_bus")
    s.set(1, 1, 2, "output_bus")
    s.set(-2, 1, 0, "focus_array")
    s.set(2, 1, 0, "focus_array")
    # Glowing wafer stage inside cleanroom!
    s.set(0, 1, 0, "display_lab", box=(0.1, 0.0, 0.1, 0.9, 0.7, 0.9))

    # y=2: Wide wrap-around research_glass cleanroom windows + flanking focus_array optics
    s.disc(0, 2, 0, 2, 1, "research_glass", "AIR")
    for cx in (-2, 2):
        for cz in (-1, 1):
            s.set(cx, 2, cz, "clean_casing")
    for cx in (-1, 1):
        for cz in (-2, 2):
            s.set(cx, 2, cz, "research_glass")
    s.set(-2, 2, 0, "focus_array")
    s.set(2, 2, 0, "focus_array")
    s.set(0, 2, -2, "orange_stripe")

    # y=3: HEPA Clean Filter ceiling framed by clean_casing + orange aerospace fascia
    s.disc(0, 3, 0, 2, 1, "clean_casing", "clean_filter")
    s.set(0, 3, 2, "orange_stripe")
    s.set(2, 3, 0, "orange_stripe")

    # y=4: Top air-handling chiller crown
    s.fill(-1, 4, -1, 1, 4, 1, "clean_filter")
    for z in (-1, 0, 1):
        s.set(0, 4, z, "cooling_loop")
    s.set(0, 4, 1, "guidance_beacon")

    # Precision optical lithography laser inside the glass chamber
    s.beam((0.5, 3.6, 0.5), (0.5, 1.5, 0.5), CYAN, width=4.5, alpha=0.92)
    s.orb((0.5, 1.75, 0.5), 0.7, CYAN, alpha=0.55)
    return s.render()


def make_research() -> Image.Image:
    """Ⅰ-D: Orbital Drydock Gantry + Farstar White-Orange Starship suspended in assembly bay."""
    s = VoxelScene()
    # Berth deck foundation (9x7)
    s.fill(-4, 0, -3, 4, 0, 3, "berth_deck")
    for x in range(-4, 5):
        s.set(x, 0, 3, "load_beam")
        s.set(x, 0, -3, "load_beam")
    for z in range(-2, 3):
        s.set(-3, 0, z, "power_spine")
        s.set(3, 0, z, "power_spine")

    # Front shipyard controller & propellant/hydrogen manifolds (+Z)
    s.set(0, 1, 3, "ctrl_shipyard")
    s.set(-1, 1, 3, "input_bus")
    s.set(1, 1, 3, "output_bus")
    s.set(-2, 1, 3, "liquid_in")
    s.set(2, 1, 3, "gas_in")
    s.set(0, 0, 3, "energy_hatch")

    # Twin open white-orange gantry portal arches at x=-3 and x=+3 (keeping starship silhouette unobstructed!)
    for gx in (-3, 3):
        for gz in (-3, 3):
            for y in range(1, 6):
                s.set(gx, y, gz, "load_beam" if y in (1, 5) else "logistics_casing",
                      box=(0.1, 0.0, 0.1, 0.9, 1.0, 0.9))
            s.set(gx, 6, gz, "guidance_beacon", box=(0.22, 0.0, 0.22, 0.78, 0.68, 0.78))
        # Sleek overhead crane crossbeam
        for gz in range(-2, 3):
            s.set(gx, 5, gz, "orange_trim" if gz in (-2, 2) else "load_beam",
                  box=(0.2, 0.3, 0.0, 0.8, 0.85, 1.0))

    # Keel support cradles on deck
    for kx in (-1, 1):
        s.set(kx, 1, 0, "load_beam", box=(0.2, 0.0, 0.15, 0.8, 1.0, 0.85))

    # Farstar White-Orange Starship suspended cleanly at y=2..3 along X axis (nose pointing +X front-right!)
    s.fill(-2, 2, -1, 2, 3, 1, "ceramic_hull")
    for x in range(-2, 3):
        s.set(x, 2, 1, "orange_stripe")
        s.set(x, 2, -1, "orange_stripe")
    # Tapered aerospace nose cone (+X)
    s.set(3, 2, 0, "ceramic_hull")
    s.set(4, 2, 0, "orange_trim", box=(0.0, 0.18, 0.18, 0.92, 0.82, 0.82))
    # Glowing cyan cockpit canopy & bridge spine
    s.set(2, 3, 0, "research_glass")
    s.set(3, 3, 0, "research_glass", box=(0.0, 0.0, 0.14, 0.85, 0.72, 0.86))
    s.set(1, 3, 0, "cyan_lamp", box=(0.12, 0.0, 0.18, 0.88, 0.62, 0.82))
    s.set(-1, 3, 0, "orange_stripe")
    # Swept delta wings & twin titanium thruster nacelles
    for wz in (-2, 2):
        s.fill(-2, 2, wz, 1, 2, wz, "ceramic_hull", box=(0.0, 0.32, 0.0, 1.0, 0.72, 1.0))
        s.set(1, 2, wz, "orange_trim", box=(0.0, 0.32, 0.0, 1.0, 0.72, 1.0))
        s.fill(-3, 2, wz, -2, 2, wz, "dyson_casing")
        s.set(-4, 2, wz, "plasma_core", box=(0.35, 0.18, 0.18, 1.0, 0.82, 0.82))
        s.orb((-3.9, 2.5, wz + 0.5), 0.72, CYAN, alpha=0.65)
    # Main tail thruster core
    s.set(-3, 2, 0, "dyson_casing")
    s.set(-4, 2, 0, "plasma_core", box=(0.25, 0.12, 0.12, 1.0, 0.88, 0.88))
    s.orb((-4.0, 2.5, 0.5), 0.90, CYAN, alpha=0.70)
    return s.render()


def make_routes() -> Image.Image:
    """Ⅱ: Interstellar Logistics Tower (PortShapes.station) with twin cantilevered docking pads & crown beacon."""
    s = VoxelScene()
    # y=0: Octagonal landing plinth
    s.disc(0, 0, 0, 3, 1, "load_beam", "berth_deck")
    s.set(0, 0, 3, "transit_power")

    # y=1..2: Ground freight hub + controller & ports
    s.disc(0, 1, 0, 3, 1, "logistics_casing", "logistics_casing")
    s.set(0, 1, 3, "ctrl_interstellar_tower")
    s.set(-1, 1, 3, "input_bus")
    s.set(1, 1, 3, "output_bus")
    s.set(3, 1, 1, "liquid_in")
    s.set(3, 1, -1, "gas_out")
    s.set(2, 1, 2, "service_panel")
    s.disc(0, 2, 0, 2, 1, "logistics_panel", "logistics_casing")
    s.set(0, 2, 2, "research_glass")
    s.set(2, 2, 0, "research_glass")

    # y=3..6: Central white-orange logistics shaft with glass lift & orange collars
    for y in range(3, 7):
        s.disc(0, y, 0, 1, 0, "logistics_casing", "power_spine")
        if y in (3, 5):
            s.set(0, y, 1, "research_glass")
            s.set(1, y, 0, "research_glass")
        else:
            s.set(0, y, 1, "orange_stripe")
            s.set(1, y, 0, "orange_stripe")
            s.set(-1, y, 0, "orange_stripe")
            s.set(0, y, -1, "orange_stripe")

    # Twin cantilevered Starship Docking Pads at y=5 along X (extended cleanly so BOTH pads show clearly!)
    for side in (-1, 1):
        s.set(side * 2, 4, 0, "load_beam")
        s.set(side * 3, 4, 0, "load_beam", box=(0.0, 0.45, 0.15, 1.0, 1.0, 0.85))
        s.fill(side * 2, 5, -1, side * 5, 5, 1, "berth_deck")
        for dz in (-1, 1):
            s.set(side * 5, 5, dz, "load_beam")
            s.set(side * 5, 6, dz, "guidance_beacon", box=(0.25, 0.0, 0.25, 0.75, 0.55, 0.75))
        s.set(side * 3, 5, 0, "display_route")
        s.set(side * 4, 5, 0, "berth_deck")

    # y=7..9: Sleek upper ATC control crown (compact so both docking pads stay prominently visible!)
    s.disc(0, 7, 0, 1, 0, "load_beam", "logistics_casing")
    s.disc(0, 8, 0, 1, 0, "research_glass", "cyan_lamp")
    for cx in (-1, 1):
        for cz in (-1, 1):
            s.set(cx, 8, cz, "logistics_casing")
    s.set(0, 9, 0, "dyson_casing")
    s.set(0, 10, 0, "guidance_beacon", box=(0.22, 0.0, 0.22, 0.78, 0.95, 0.78))

    # Orbital logistics beacon ring around crown
    s.ring((0.5, 9.8, 0.5), 2.5, CYAN, width=3.2, alpha=0.85, tilt_x=0.14)
    s.orb((0.5, 10.6, 0.5), 0.72, CYAN, alpha=0.70)
    return s.render()


def make_gravity() -> Image.Image:
    """Ⅲ: Ring Fusion Station (FactoryShapes.fusion) — true open toroidal magnet ring with blazing cyan plasma torus."""
    s = VoxelScene()
    # y=0: Heavy octagonal reactor base plinth
    s.disc(0, 0, 0, 4, 2, "load_beam", "berth_deck")
    s.set(0, 0, 4, "generator_bus")
    s.set(4, 0, 0, "generator_bus")
    s.set(-4, 0, 0, "generator_bus")

    # y=1: Lower magnet torus floor + front controller & coolant/gas hatches
    s.disc(0, 1, 0, 4, 2, "dyson_casing", "cooling_loop")
    s.disc(0, 1, 0, 2, 1, "field_coil", "berth_deck")
    s.set(0, 1, 4, "ctrl_fusion_station")
    s.set(-1, 1, 4, "input_bus")
    s.set(1, 1, 4, "output_bus")
    s.set(-2, 1, 4, "liquid_in")
    s.set(2, 1, 4, "liquid_out")
    s.set(4, 1, 1, "gas_in")
    s.set(4, 1, -1, "gas_out")

    # y=2..3: TRUE HOLLOW TOROIDAL PLASMA RING!
    # Luminous plasma ring inside radius 3, enclosed by outer clean_casing/orange_stripe coil ribs & research_glass ports!
    s.disc(0, 2, 0, 3, 1, "plasma_core", "AIR")
    s.disc(0, 2, 0, 4, 2, "field_coil_lit", None)
    s.disc(0, 3, 0, 3, 1, "research_glass", "AIR")
    s.disc(0, 3, 0, 4, 2, "clean_casing", None)
    # Carve central hollow donut shaft (r <= 1) so the toroidal ring silhouette reads unmistakably from above!
    for y in (2, 3):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                s.clear(dx, y, dz)

    # 8 radial white-orange toroidal D-coil magnet clamps bridging over the torus at y=2..4!
    for dx, dz in [(-3, -2), (-3, 2), (3, -2), (3, 2), (-2, -3), (2, -3), (-2, 3), (2, 3)]:
        s.set(dx, 2, dz, "orange_stripe")
        s.set(dx, 3, dz, "clean_casing")
        s.set(dx, 4, dz, "field_coil")
    # Open cardinal viewing windows looking directly into the blazing cyan plasma torus
    for dx, dz in [(0, 4), (4, 0), (-4, 0), (0, -4)]:
        s.set(dx, 2, dz, "research_glass")
        s.set(dx, 3, dz, "research_glass")
        s.set(dx, 4, dz, "cooling_loop", box=(0.0, 0.0, 0.0, 1.0, 0.55, 1.0))

    # Central slender magnetic solenoid column rising out of the open torus core!
    for y in (1, 2, 3, 4):
        s.set(0, y, 0, "power_spine" if y in (1, 4) else "plasma_core",
              box=(0.15, 0.0, 0.15, 0.85, 1.0, 0.85))
    s.set(0, 5, 0, "guidance_beacon", box=(0.22, 0.0, 0.22, 0.78, 0.85, 0.78))

    # Twin luminous cyan & solar-gold magnetic confinement rings hovering around the plasma torus!
    s.ring((0.5, 3.2, 0.5), 4.75, CYAN, width=3.8, alpha=0.88)
    s.ring((0.5, 3.5, 0.5), 3.15, AMBER_GLOW, width=3.2, alpha=0.84, tilt_x=0.14)
    s.orb((0.5, 3.3, 0.5), 1.05, CYAN, alpha=0.60)
    return s.render()


def make_dyson() -> Image.Image:
    """Ⅳ: Ray Receiver parabolic mirror dish (FactoryShapes.receiver) + flanking Rail Ejector catching golden Dyson Swarm beam."""
    s = VoxelScene()
    # Base plinth
    s.disc(1, 0, 0, 3, 2, "load_beam", "dyson_casing")
    s.set(1, 0, 3, "generator_bus")
    s.set(0, 0, 3, "service_panel")
    s.set(2, 0, 3, "power_spine")

    # y=1: Lower Dyson receiver body + controller
    s.disc(1, 1, 0, 3, 2, "dyson_casing", "power_spine")
    s.set(1, 1, 3, "ctrl_ray_receiver")
    s.set(0, 1, 3, "input_bus")
    s.set(2, 1, 3, "output_bus")

    # y=2: Structural support ring + chiller core
    s.disc(1, 2, 0, 2, 1, "load_beam", "cooling_loop")
    s.set(1, 2, 2, "orange_stripe")
    s.set(3, 2, 0, "orange_stripe")

    # y=3..5: Stepped parabolic optical collector dish using REAL industrial/mirror.png!
    s.disc(1, 3, 0, 2, 1, "receiver_mirror", "receiver_mirror")
    s.disc(1, 4, 0, 3, 2, "receiver_mirror", None)
    s.disc(1, 5, 0, 4, 2, "receiver_mirror", None)
    # Crisp orange corner accents on outer dish tips
    for dx, dz in [(-3, 0), (5, 0), (1, -4), (1, 4)]:
        s.set(dx, 5, dz, "orange_trim", box=(0.1, 0.0, 0.1, 0.9, 0.75, 0.9))

    # Central focal spire & golden optical focus_array collector
    for y in range(3, 7):
        s.set(1, y, 0, "power_spine", box=(0.2, 0.0, 0.2, 0.8, 1.0, 0.8))
    s.set(1, 7, 0, "focus_gold")

    # Miniature inclined Rail Ejector on front-left flank (x=-4..-3, z=1..4)
    s.fill(-4, 0, 1, -2, 0, 4, "load_beam")
    s.set(-3, 1, 4, "ctrl_rail_ejector")
    for step, z in enumerate((3, 2, 1)):
        top_y = 1 + step
        s.fill(-4, 1, z, -2, top_y, z, "dyson_casing")
        s.set(-4, top_y + 1, z, "orange_trim", box=(0.2, 0.0, 0.0, 0.85, 0.65, 1.0))
        s.set(-2, top_y + 1, z, "orange_trim", box=(0.15, 0.0, 0.0, 0.8, 0.65, 1.0))
        s.set(-3, top_y, z, "clean_casing")

    # Overhead golden Dyson Swarm rings + solar energy beam pouring into receiver!
    s.ring((1.5, 9.6, 0.5), 4.2, GOLD, width=4.2, alpha=0.90, tilt_x=0.14)
    s.ring((1.5, 9.6, 0.5), 3.1, CYAN, width=2.8, alpha=0.80, tilt_x=-0.12)
    s.beam((1.5, 9.7, 0.5), (1.5, 7.6, 0.5), GOLD, width=7.0, alpha=0.95)
    s.orb((1.5, 7.55, 0.5), 1.05, GOLD, alpha=0.85)
    # Solar sail launch streak from the flanking Rail Ejector
    s.beam((-2.5, 3.6, 1.5), (-2.5, 8.8, -1.8), CYAN, width=3.0, alpha=0.72)
    return s.render()


def make_stellar() -> Image.Image:
    """Ⅴ: OUR ORIGINAL 9x9x9 Artificial Star Reactor (FactoryShapes.artificialStar) + Twin Side Radiator Rings (StarCooling)."""
    s = VoxelScene(margin=28.0)

    # --- MAIN 9x9x9 ARTIFICIAL STAR REACTOR (centered at x=0, z=0, y=0..8) ---
    # y=0: Chamfered 9x9 octagonal base + 4 cardinal high-voltage generator buses
    s.disc(0, 0, 0, 4, 2, "load_beam", "dyson_casing")
    for gx, gz in [(0, 4), (0, -4), (-4, 0), (4, 0)]:
        s.set(gx, 0, gz, "generator_bus")

    # y=1: Lower field collar + front control face
    s.disc(0, 1, 0, 4, 2, "field_coil", "cooling_loop")
    s.disc(0, 1, 0, 2, 1, "dyson_casing", "power_spine")
    s.set(0, 1, 4, "ctrl_stellar_generator")
    s.set(-1, 1, 4, "input_bus")
    s.set(1, 1, 4, "output_bus")
    s.set(-2, 1, 4, "service_panel")
    s.set(2, 1, 4, "transit_power")

    # y=2 & y=6: Magnetic transition rings + corner clean/titanium ribs + 4 cardinal optical injectors
    for y in (2, 6):
        s.disc(0, y, 0, 3, 1, "field_coil_lit" if y == 2 else "field_coil", "AIR")
        if y == 6:
            s.disc(0, y, 0, 2, 1, "research_glass", "AIR")
        for cx in (-3, 3):
            for cz in (-2, 2):
                s.set(cx, y, cz, "clean_casing")
        for cx in (-2, 2):
            for cz in (-3, 3):
                s.set(cx, y, cz, "orange_stripe")
        for ox, oz in [(0, -3), (0, 3), (-3, 0), (3, 0)]:
            s.set(ox, y, oz, "focus_array")

    # y=3..5: Equatorial open viewing chamber with real translucent research_glass windows!
    for y in (3, 4, 5):
        s.disc(0, y, 0, 3, 1, "research_glass", "AIR")
        for cx in (-3, 3):
            for cz in (-2, 2):
                s.set(cx, y, cz, "clean_casing" if y != 4 else "orange_stripe")
        for cx in (-2, 2):
            for cz in (-3, 3):
                s.set(cx, y, cz, "load_beam" if y != 4 else "clean_casing")
        if y != 4:
            for ox, oz in [(0, -3), (0, 3), (-3, 0), (3, 0)]:
                s.set(ox, y, oz, "cooling_loop")
    # Equatorial cardinal optical injectors mounted cleanly at outer ring edges (leaving center windows unobstructed!)
    for ox, oz in [(0, -4), (0, 4), (-4, 0), (4, 0)]:
        s.set(ox, 4, oz, "focus_array", box=(0.12, 0.12, 0.12, 0.88, 0.88, 0.88))

    # y=7..8: Upper magnetic crown cap + guidance beacon spire
    s.disc(0, 7, 0, 2, 1, "field_coil", "cooling_loop")
    s.disc(0, 8, 0, 1, 0, "clean_casing", "guidance_beacon")
    s.set(0, 8, 1, "orange_stripe")
    s.set(1, 8, 0, "orange_stripe")

    # Central blazing miniature star photosphere suspended inside the 3x3x3 glass chamber (0, 4, 0)!
    s.set(0, 4, 0, "star_core")
    s.orb((0.5, 4.5, 0.5), 1.35, AMBER_GLOW, alpha=0.84, hot_core=True)

    # --- TWIN COMPANION SIDE RADIATOR RINGS (StarCooling.SOCKETS at x = -6 and x = +6) ---
    for sx in (-6, 6):
        # Ground bridge & cooling conduit connecting radiator ring to reactor base
        s.set(sx - (1 if sx > 0 else -1), 0, 0, "pipe_rack")
        for z in (-2, -1, 0, 1, 2):
            s.set(sx, 0, z, "load_beam")
            s.set(sx, 5, z, "clean_casing" if abs(z) == 2 else "orange_stripe")
        for y in range(1, 5):
            s.set(sx, y, -2, "clean_casing")
            s.set(sx, y, 2, "clean_casing")
            if y in (1, 4):
                s.set(sx, y, -1, "cooling_loop")
                s.set(sx, y, 0, "cooling_loop")
                s.set(sx, y, 1, "cooling_loop")
            else:
                # Open glowing radiator ring fin frame!
                s.set(sx, y, -1, "radiator_glow")
                s.set(sx, y, 1, "radiator_glow")

    # Twin tilted cyan & solar-gold magnetic confinement rings orbiting the photosphere!
    s.ring((0.5, 4.5, 0.5), 4.85, CYAN, width=3.8, alpha=0.88, tilt_x=0.22, tilt_z=-0.16)
    s.ring((0.5, 4.5, 0.5), 4.15, GOLD, width=3.2, alpha=0.85, tilt_x=-0.26, tilt_z=0.24)
    return s.render()


def make_materials() -> Image.Image:
    """专项 · 电网: Power Substation + High-Voltage Bus Pylons + Geothermal Station + Solar Array."""
    s = VoxelScene()
    s.fill(-3, 0, -2, 3, 0, 3, "berth_deck")
    for x in range(-3, 4):
        s.set(x, 0, 3, "load_beam")
        s.set(x, 0, -2, "load_beam")

    # Central Substation Transformer Hall (x=-2..2, z=-1..1)
    s.fill(-2, 1, -1, 2, 2, 1, "machine_casing")
    s.set(0, 1, 1, "display_power")
    s.set(-1, 1, 1, "energy_exchanger")
    s.set(1, 1, 1, "energy_hatch")
    for x in range(-2, 3):
        s.set(x, 2, 1, "orange_stripe")
    s.set(2, 2, 0, "orange_stripe")

    # 3 High-Voltage Insulator Pylons on substation roof (100% physically anchored, zero floating gap!)
    for px in (-2, 0, 2):
        s.set(px, 3, 0, "power_spine", box=(0.2, 0.0, 0.2, 0.8, 1.0, 0.8))
        s.set(px, 4, 0, "orange_stripe", box=(0.15, 0.0, 0.15, 0.85, 1.0, 0.85))
        s.set(px, 5, 0, "guidance_beacon", box=(0.25, 0.0, 0.25, 0.75, 0.75, 0.75))
    s.beam((-1.5, 5.45, 0.5), (2.5, 5.45, 0.5), CYAN, width=4.2, alpha=0.92)

    # Front-left Geothermal Power Station glowing warm amber
    s.set(-3, 1, 2, "geothermal")
    s.set(-3, 2, 2, "cooling_loop", box=(0.15, 0.0, 0.15, 0.85, 0.55, 0.85))

    # Front-right Solar Panel array + Coal Generator black-start unit
    for sx in (0, 1, 2):
        s.set(sx, 1, 2, "solar_panel", box=(0.0, 0.0, 0.0, 1.0, 0.35, 1.0))
    s.set(3, 1, 1, "coal_gen")
    s.set(3, 2, -1, "wind_turbine")
    s.set(3, 1, -1, "clean_casing")
    return s.render()


def make_logistics() -> Image.Image:
    """专项 · 物流: Maglev Conveyor Trunk + Priority Splitter + Timed Belt Branch + Industrial Warehouse Mk.I."""
    s = VoxelScene()
    s.fill(-4, 0, -2, 4, 0, 3, "berth_deck")
    for x in range(-4, 5):
        s.set(x, 0, 3, "load_beam")
        s.set(x, 0, -2, "load_beam")

    # Main glowing Maglev Belt trunk along X (z=0)
    for x in range(-4, 5):
        s.set(x, 1, 0, "maglev_belt", box=(0.0, 0.0, 0.1, 1.0, 0.44, 0.9), rot_top=1)

    # Central White-Orange Priority Splitter / Hub (x=-1..1, z=-1..1)
    s.fill(-1, 1, -1, 1, 2, 1, "logistics_casing")
    s.set(0, 1, 1, "display_route")
    s.set(-1, 1, 1, "input_bus")
    s.set(1, 1, 1, "output_bus")
    for x in (-1, 0, 1):
        s.set(x, 2, 1, "orange_stripe")
    s.set(1, 2, 0, "orange_stripe")
    s.set(0, 3, 0, "guidance_beacon", box=(0.2, 0.0, 0.2, 0.8, 0.55, 0.8))

    # Branch Timed Belt leading forward (+Z)
    for bz in (2, 3):
        s.set(0, 1, bz, "timed_belt", box=(0.12, 0.0, 0.0, 0.88, 0.42, 1.0), rot_top=2)

    # Twin Industrial Warehouse Mk.I stacks at right end
    s.fill(2, 1, -2, 3, 2, -1, "warehouse")
    s.set(2, 1, 2, "warehouse")
    s.set(3, 1, 2, "warehouse")
    s.set(-3, 1, 2, "miner_mk2")
    s.set(-2, 1, 2, "belt", box=(0.0, 0.0, 0.15, 1.0, 0.40, 0.85), rot_top=1)
    s.set(-1, 1, 2, "belt", box=(0.0, 0.0, 0.15, 1.0, 0.40, 0.85), rot_top=1)
    return s.render()


def make_starcore() -> Image.Image:
    """专项 · 选矿: Mineral Wash Plant (FactoryShapes.washer) + Electrolysis Acid Loop + Ore Deposits."""
    s = VoxelScene()
    s.fill(-3, 0, -2, 3, 0, 2, "berth_deck")
    for x in range(-3, 4):
        s.set(x, 0, 2, "load_beam")
        s.set(x, 0, -2, "load_beam")
    s.set(0, 0, 2, "energy_hatch")

    # Front controller & fluid manifolds
    s.set(0, 1, 2, "ctrl_wash_plant")
    s.set(-1, 1, 2, "input_bus")
    s.set(1, 1, 2, "output_bus")
    s.set(-3, 1, 0, "liquid_in")
    s.set(3, 1, 0, "liquid_out")
    s.set(-3, 1, 1, "gas_in")
    s.set(3, 1, 1, "gas_out")

    # Left & Right 3x3 cylindrical wash/electrolysis columns
    for side, core_mat in ((-2, "reaction_column"), (2, "emerald_core")):
        s.fill(side - 1, 1, -1, side + 1, 1, 1, "chem_casing")
        s.fill(side - 1, 2, -1, side + 1, 3, 1, "research_glass")
        for dx in (-1, 1):
            for dz in (-1, 1):
                s.set(side + dx, 2, dz, "chem_panel")
                s.set(side + dx, 3, dz, "orange_stripe" if side < 0 else "load_beam")
        s.set(side, 2, 0, core_mat)
        s.set(side, 3, 0, core_mat)
        s.fill(side - 1, 4, -1, side + 1, 4, 1, "cooling_loop")
        s.set(side, 4, 0, "exhaust_duct")

    # Central vertical & overhead pipe recirculation bridge
    for y in range(1, 5):
        s.set(0, y, 0, "pipe_rack", box=(0.2, 0.0, 0.2, 0.8, 1.0, 0.8))
    for px in (-1, 0, 1):
        s.set(px, 5, 0, "pipe_rack", box=(0.0, 0.2, 0.25, 1.0, 0.75, 0.75))

    # Sample titanium & banded ore blocks on front apron
    s.set(-3, 1, 2, "ore_banded")
    s.set(3, 1, 2, "ore_titanium")
    return s.render()


def make_expedition() -> Image.Image:
    """专项 · 防务与探索: Planetary Shield Generator + Thermal Laser Turret + Heavy Mortar Silo + Geodesic Shield Dome."""
    s = VoxelScene()
    s.disc(0, 0, 0, 4, 2, "load_beam", "berth_deck")

    # Center: Planetary Shield Generator (3x3x3)
    s.fill(-1, 1, -1, 1, 2, 1, "dyson_casing")
    s.set(0, 1, 1, "shield_gen")
    s.set(-1, 1, 1, "transit_power")
    s.set(1, 1, 1, "service_panel")
    for dx in (-1, 0, 1):
        s.set(dx, 2, 1, "orange_stripe")
    s.set(1, 2, 0, "orange_stripe")
    s.set(0, 3, 0, "focus_array")
    s.set(0, 4, 0, "guidance_beacon", box=(0.25, 0.0, 0.25, 0.75, 0.9, 0.75))

    # Front-left: Thermal Laser Turret (using real shell/hatch/vent/amber/focus_array!)
    s.fill(-3, 1, 1, -2, 1, 2, "turret_hull")
    s.set(-3, 2, 2, "orange_trim", box=(0.1, 0.0, 0.1, 0.9, 0.55, 0.9))
    s.set(-2, 2, 2, "focus_array", box=(0.1, 0.1, 0.1, 0.9, 0.85, 0.9))
    s.beam((-1.5, 2.5, 2.5), (-3.8, 3.6, 4.4), ORANGE, width=4.0, alpha=0.88)

    # Back-right: Heavy Mortar Silo
    s.fill(2, 1, -2, 3, 2, -1, "clean_casing")
    s.set(2, 2, -1, "orange_stripe")
    s.set(3, 2, -1, "orange_stripe")
    s.set(2, 3, -2, "turret_dark", box=(0.15, 0.0, 0.15, 0.85, 0.95, 0.85))
    s.set(3, 3, -2, "turret_dark", box=(0.15, 0.0, 0.15, 0.85, 0.75, 0.85))

    # Geodesic cyan Planetary Shield Dome arcs!
    s.ring((0.5, 2.6, 0.5), 4.35, CYAN, width=3.6, alpha=0.86)
    s.ring((0.5, 2.8, 0.5), 4.25, CYAN, width=2.8, alpha=0.72, tilt_x=1.22)
    s.ring((0.5, 2.8, 0.5), 4.25, ICE_WHITE, width=2.4, alpha=0.62, tilt_z=1.22)
    s.orb((0.5, 4.6, 0.5), 0.95, CYAN, alpha=0.78)
    return s.render()


def make_ladder() -> Image.Image:
    """专项 · 车间改造: Orbital Precision Line & Processing Array (FactoryShapes.line) with paired robotic work cells."""
    s = VoxelScene()
    # Long twin-rail assembly deck (9x5)
    s.fill(-4, 0, -2, 4, 0, 2, "logistics_casing")
    for x in range(-4, 5):
        s.set(x, 0, 2, "load_beam")
        s.set(x, 0, -2, "load_beam")
    s.set(0, 0, 2, "energy_hatch")

    # Central glowing maglev assembly rail along X
    for x in range(-4, 5):
        s.set(x, 1, 0, "maglev_belt", box=(0.0, 0.0, 0.1, 1.0, 0.45, 0.9), rot_top=1)

    # 3 Paired Work-Cell Gantry Bays at x = -3, 0, +3
    for bx in (-3, 0, 3):
        for gz in (-2, 2):
            s.set(bx, 1, gz, "work_cell")
            s.set(bx, 2, gz, "research_glass")
            s.set(bx, 3, gz, "orange_stripe")
            s.set(bx, 4, gz, "load_beam")
        # Overhead precision bridge & chiller crown
        for gz in (-1, 0, 1):
            s.set(bx, 4, gz, "cooling_loop" if gz == 0 else "clean_casing")
        s.set(bx, 3, -1, "display_lab" if bx != 0 else "display_power", box=(0.15, 0.15, 0.15, 0.85, 0.85, 0.85))
        s.set(bx, 3, 1, "work_cell", box=(0.15, 0.15, 0.15, 0.85, 0.85, 0.85))

    # Front controllers & buses along +Z
    s.set(0, 1, 2, "ctrl_orbital_line")
    s.set(-1, 1, 2, "input_bus")
    s.set(1, 1, 2, "output_bus")
    s.set(-2, 1, 2, "service_panel")
    s.set(2, 1, 2, "ctrl_processing_array")
    for x in (-2, -1, 1, 2):
        s.set(x, 1, -2, "logistics_panel")
        s.set(x, 2, -2, "research_glass")

    # Overhead rail bar connecting all 3 gantry bays
    for x in range(-3, 4):
        s.set(x, 5, 0, "load_beam", box=(0.0, 0.0, 0.25, 1.0, 0.55, 0.75))
    s.set(0, 5, 0, "orange_trim", box=(0.1, 0.0, 0.15, 0.9, 0.8, 0.85))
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


# ==============================================================================
# CHAPTER HEADER BANNERS (512x64) & INLINE BRANCH DIVIDERS (384x48)
# ==============================================================================

def _font(size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    for candidate in (
        Path(r"C:\Windows\Fonts\msyhbd.ttc"),
        Path(r"C:\Windows\Fonts\msyh.ttc"),
        Path(r"C:\Windows\Fonts\simhei.ttf"),
    ):
        if candidate.is_file():
            return ImageFont.truetype(str(candidate), size)
    return ImageFont.load_default()


def make_banner(label: str, accent: tuple[int, int, int] = ORANGE) -> Image.Image:
    """Crisp 512x64 transparent Chinese chapter header banner rendered at 2x supersampling."""
    ss = 2
    w, h = 512 * ss, 64 * ss
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img, "RGBA")
    font = _font(27 * ss)

    bbox = draw.textbbox((0, 0), label, font=font)
    tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    tx = (w - tw) // 2 - bbox[0]
    ty = (h - th) // 2 - bbox[1]

    cy = h // 2
    pad_x = 18 * ss
    pill_l = max(24 * ss, (w - tw) // 2 - pad_x)
    pill_r = min(w - 24 * ss, (w + tw) // 2 + pad_x)

    # Tapered sleek engineering hairline rules on left & right
    gap = 10 * ss
    if pill_l - gap > 14 * ss:
        draw.rectangle((14 * ss, cy - ss, pill_l - gap, cy + ss), fill=(192, 208, 228, 175))
        draw.rectangle((pill_l - gap - 8 * ss, cy - 3 * ss, pill_l - gap, cy + 3 * ss), fill=(*accent, 240))
    if pill_r + gap < w - 14 * ss:
        draw.rectangle((pill_r + gap, cy - ss, w - 14 * ss, cy + ss), fill=(192, 208, 228, 175))
        draw.rectangle((pill_r + gap, cy - 3 * ss, pill_r + gap + 8 * ss, cy + 3 * ss), fill=(*accent, 240))

    # Dark aerospace glass pill with accent border
    draw.rounded_rectangle(
        (pill_l, 8 * ss, pill_r, h - 8 * ss),
        radius=9 * ss,
        fill=(14, 21, 32, 205),
        outline=(*accent, 185),
        width=2 * ss,
    )
    # Subtle inner top sheen
    draw.line((pill_l + 10 * ss, 10 * ss, pill_r - 10 * ss, 10 * ss), fill=(255, 255, 255, 38), width=ss)

    draw.text((tx + ss, ty + 2 * ss), label, font=font, fill=(0, 0, 0, 200))
    draw.text((tx, ty), label, font=font, fill=(244, 247, 252, 255))
    return img.resize((512, 64), Image.Resampling.LANCZOS)


def make_divider(label: str, accent: tuple[int, int, int] = ORANGE) -> Image.Image:
    """Compact, sleek 384x48 inline branch divider badge (GTL-style `— 节段标题 —`) rendered at 2x supersampling."""
    ss = 2
    w, h = 384 * ss, 48 * ss
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img, "RGBA")
    font = _font(21 * ss)

    bbox = draw.textbbox((0, 0), label, font=font)
    tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    tx = (w - tw) // 2 - bbox[0]
    ty = (h - th) // 2 - bbox[1]

    cy = h // 2
    pad_x = 14 * ss
    pill_l = max(36 * ss, (w - tw) // 2 - pad_x)
    pill_r = min(w - 36 * ss, (w + tw) // 2 + pad_x)

    # Crisp horizontal rule dashes flanking the label (`— Label —`)
    rule_margin = 10 * ss
    rule_gap = 8 * ss
    draw.rectangle((rule_margin, cy - ss, pill_l - rule_gap, cy + ss), fill=(182, 200, 222, 165))
    draw.rectangle((pill_r + rule_gap, cy - ss, w - rule_margin, cy + ss), fill=(182, 200, 222, 165))
    # Tiny accent end-ticks
    draw.rectangle((pill_l - rule_gap - 5 * ss, cy - 3 * ss, pill_l - rule_gap, cy + 3 * ss), fill=(*accent, 235))
    draw.rectangle((pill_r + rule_gap, cy - 3 * ss, pill_r + rule_gap + 5 * ss, cy + 3 * ss), fill=(*accent, 235))

    # Translucent dark pill for crisp readability over FTB canvas grid
    draw.rounded_rectangle(
        (pill_l, 7 * ss, pill_r, h - 7 * ss),
        radius=7 * ss,
        fill=(13, 20, 30, 185),
        outline=(*accent, 150),
        width=max(2, int(1.5 * ss)),
    )
    draw.text((tx + ss, ty + ss), label, font=font, fill=(0, 0, 0, 195))
    draw.text((tx, ty), label, font=font, fill=(238, 244, 252, 255))
    return img.resize((384, 48), Image.Resampling.LANCZOS)


BANNERS: dict[str, tuple[str, tuple[int, int, int]]] = {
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

# Inline branch section dividers (placed right beside/above each chapter's actual branch rows!)
DIVIDERS: dict[str, tuple[str, tuple[int, int, int]]] = {
    # Ⅰ-A guide
    "div_guide_starter": ("随身补给与巡检", EMERALD),
    "div_guide_landing": ("迫降寻矿与首炉", ORANGE),
    "div_guide_shuttle": ("短驳班车与电磁矩阵", CYAN),
    # Ⅰ-B sencly
    "div_sencly_aux": ("太阳能与夜班研究", EMERALD),
    "div_sencly_metal": ("研究塔与感应冶金", ORANGE),
    "div_sencly_chem": ("化工回流与舱门合拢", CYAN),
    # Ⅰ-C workshop
    "div_workshop_lab": ("晶构基片与多层研究", EMERALD),
    "div_workshop_wafer": ("电解提纯与硅晶圆", CYAN),
    "div_workshop_litho": ("洁净光刻与飞控封装", ORANGE),
    # Ⅰ-D research
    "div_research_survey": ("星图测绘与选星", CYAN),
    "div_research_hull": ("船坞总装与推进试车", ORANGE),
    "div_research_flight": ("首航登陆与满载归港", GOLD),
    # Ⅱ routes
    "div_routes_outpost": ("蓝图防堵与前哨防务", EMERALD),
    "div_routes_planet": ("钛合金与行星货站", ORANGE),
    "div_routes_interstellar": ("星际港与自动返航", CYAN),
    "div_routes_upgrade": ("装备升级与稳态直供", GOLD),
    # Ⅲ gravity
    "div_gravity_chem": ("纳米复材与轨道采集", CYAN),
    "div_gravity_fusion": ("聚变点火与母星基荷", ORANGE),
    "div_gravity_warp": ("跨星系探索与星钢", GOLD),
    "div_gravity_exotic": ("珍奇矿捷径与防务", EMERALD),
    # Ⅳ dyson
    "div_dyson_fleet": ("火箭检修与高阶整备", CYAN),
    "div_dyson_swarm": ("戴森云发射与采光", GOLD),
    "div_dyson_antimatter": ("反物质与宇宙矩阵", ORANGE),
    "div_dyson_landmark": ("轨道签收与白橙地标", GOLD),
    "div_dyson_network": ("磁轨兆瓦与全星图", EMERALD),
    # Ⅴ stellar
    "div_stellar_dyson": ("戴森壳合拢与光子洪流", GOLD),
    "div_stellar_reactor": ("人造恒星与无尽纪元", CYAN),
    "div_stellar_mega": ("散热环与奇点巨构", ORANGE),
    "div_stellar_infinite": ("无尽超频与星海留名", EMERALD),
    # 专项: materials
    "div_mat_crank": ("手摇压板与绕组", ORANGE),
    "div_mat_grid": ("黑启动与电网巡检", CYAN),
    "div_mat_aux": ("外接供电与备用席", EMERALD),
    "div_mat_hv": ("变压输配与异星地热", GOLD),
    # 专项: logistics
    "div_log_sort": ("分流筛选与堵料告警", ORANGE),
    "div_log_maglev": ("电动采矿与磁轨拆包", CYAN),
    "div_log_shuttle": ("短驳冶炼与循环货单", GOLD),
    "div_log_fluid": ("液气专运与双向满载", EMERALD),
    # 专项: starcore
    "div_ore_dry": ("破碎精炼与干选尾矿", ORANGE),
    "div_ore_acid": ("湿法洗选与焙烧制酸", EMERALD),
    "div_ore_loop": ("电解回收与洗液再生", CYAN),
    "div_ore_pit": ("异星钛砂与露天矿场", GOLD),
    # 专项: expedition
    "div_exp_gear": ("野外勘探与矢量装备", CYAN),
    "div_exp_defense": ("行星立体防务与星潮", ORANGE),
    "div_exp_desk": ("货单调度与改线演练", EMERALD),
    "div_exp_deep": ("深空奇遇与气态巨星", GOLD),
    # 专项: ladder
    "div_lad_parts": ("零件标准化与备件", ORANGE),
    "div_lad_proj": ("蓝图投影与精密器件", CYAN),
    "div_lad_petro": ("石化裂解与乙烯聚合", GOLD),
    "div_lad_recycle": ("副产闭环与深冷再生", EMERALD),
    "div_lad_endgame": ("反物质封装与看板", CYAN),
}


def generate(dest: Path = OUT) -> list[Path]:
    dest.mkdir(parents=True, exist_ok=True)
    written: list[Path] = []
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
    for name, (label, accent) in DIVIDERS.items():
        path = dest / f"{name}.png"
        make_divider(label, accent).save(path, "PNG", optimize=True)
        path.with_name(path.name + ".mcmeta").write_text(MCMETA, encoding="utf-8")
        written.append(path)
    return written


if __name__ == "__main__":
    files = generate()
    print(f"Generated {len(files)} real-texture quest renders, banners, and branch dividers in {OUT}")
