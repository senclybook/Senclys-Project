"""Generate AAA high-resolution seamless cosmic nebula, swirling ringed gas giant, and planetary ring textures."""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/sencly/textures/sky"

# Shared optical & 3D geometric constants synchronized with SkyEvolutionRenderer.java
RING_PITCH_DEG = 20.0
SPHERE_TEX_FRAC = 0.43      # Planet sphere radius = 0.43 * tex_size (0.86 of half-quad)
RING_TEX_FRAC = 0.49        # Ring outer edge r_tex=1.0 at 0.49 * tex_size (0.98 of half-quad)
RING_OUTER_RATIO = 2.40     # Outer ring mesh radius in planet-sphere radii
RING_INNER_RATIO = 1.15     # Inner ring mesh radius in planet-sphere radii

# Unit solar direction in rotated planet basis {+rAxis (right), +uAxis (up), +toCam (towards viewer)}
_LX, _LY, _LZ = 0.78, 0.16, 0.605
_LN = math.sqrt(_LX * _LX + _LY * _LY + _LZ * _LZ)
LIGHT_X, LIGHT_Y, LIGHT_Z = _LX / _LN, _LY / _LN, _LZ / _LN


def _smoothstep(edge0: float, edge1: float, x: np.ndarray) -> np.ndarray:
    t = np.clip((x - edge0) / (edge1 - edge0), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def fbm_periodic(
    h: int,
    w: int,
    octaves: int,
    seed: int,
    freq_x: int = 4,
    freq_y: int = 2,
    persistence: float = 0.52,
    ridged: bool = False,
) -> np.ndarray:
    """Fast vectorized 2D tileable FBM (strictly periodic in X for seamless 360-deg sky domes)."""
    rng = np.random.default_rng(seed)
    acc = np.zeros((h, w), dtype=np.float32)
    amp = 0.5
    norm = 0.0
    for o in range(octaves):
        gx = freq_x * (1 << o)
        gy = freq_y * (1 << o)
        grid = rng.random((gy + 1, gx), dtype=np.float32)
        ys = np.linspace(0.0, gy, h, endpoint=False, dtype=np.float32)
        xs = np.linspace(0.0, gx, w, endpoint=False, dtype=np.float32)
        iy = np.floor(ys).astype(np.int32)
        ix = np.floor(xs).astype(np.int32)
        fy = ys - iy
        fx = xs - ix
        # Quintic C2 interpolation
        sy = fy * fy * fy * (fy * (fy * 6.0 - 15.0) + 10.0)
        sx = fx * fx * fx * (fx * (fx * 6.0 - 15.0) + 10.0)
        ix1 = (ix + 1) % gx
        iy1 = np.minimum(iy + 1, gy)
        v00 = grid[iy[:, None], ix[None, :]]
        v10 = grid[iy[:, None], ix1[None, :]]
        v01 = grid[iy1[:, None], ix[None, :]]
        v11 = grid[iy1[:, None], ix1[None, :]]
        top = v00 + (v10 - v00) * sx[None, :]
        bot = v01 + (v11 - v01) * sx[None, :]
        val = top + (bot - top) * sy[:, None]
        if ridged:
            val = 1.0 - np.abs(val * 2.0 - 1.0)
            val = val * val
        acc += val * amp
        norm += amp
        amp *= persistence
    return acc / norm


def sample_bilinear_periodic_x(field: np.ndarray, u_norm: np.ndarray, v_norm: np.ndarray) -> np.ndarray:
    """Smooth bilinear sampling of a 2D array with seamless periodic X wrap and clamped Y."""
    h, w = field.shape
    fx = (u_norm % 1.0) * w
    fy = np.clip(v_norm, 0.0, 1.0) * (h - 1)
    x0 = np.floor(fx).astype(np.int32) % w
    y0 = np.floor(fy).astype(np.int32)
    x1 = (x0 + 1) % w
    y1 = np.minimum(y0 + 1, h - 1)
    tx = fx - np.floor(fx)
    ty = fy - y0
    v00 = field[y0, x0]
    v10 = field[y0, x1]
    v01 = field[y1, x0]
    v11 = field[y1, x1]
    return (v00 * (1.0 - tx) + v10 * tx) * (1.0 - ty) + (v01 * (1.0 - tx) + v11 * tx) * ty


def _ring_radial_profile(rho: np.ndarray) -> tuple[np.ndarray, np.ndarray, np.ndarray, np.ndarray]:
    """Shared physically-inspired planetary ring optical depth & straight RGB in planet-sphere radii."""
    alpha = np.zeros_like(rho, dtype=np.float32)
    cr = np.full_like(rho, 198.0, dtype=np.float32)
    cg = np.full_like(rho, 218.0, dtype=np.float32)
    cb = np.full_like(rho, 238.0, dtype=np.float32)

    # Multi-frequency fine concentric ringlets (high crisp detail at 1024x1024)
    r1 = 0.80 + 0.20 * np.sin(rho * 112.0 + 0.4) * np.cos(rho * 47.0 - 0.8)
    r2 = 0.88 + 0.12 * np.sin(rho * 245.0 + 1.3)
    r3 = 0.93 + 0.07 * np.cos(rho * 490.0 - 0.5)
    ringlets = r1 * r2 * r3

    # 1) Dusty inner C-ring (1.22 .. 1.47 R_p): smoky cool slate-indigo ice dust
    c_in = _smoothstep(1.22, 1.27, rho) * (1.0 - _smoothstep(1.45, 1.485, rho))
    c_alpha = c_in * (0.24 + 0.14 * _smoothstep(1.27, 1.45, rho)) * (0.82 + 0.18 * np.sin(rho * 165.0))
    c_r, c_g, c_b = 148.0, 168.0, 202.0

    # 2) Bright silver-cream & pale-ice B-ring (1.475 .. 1.915 R_p) with intricate ringlet bands
    b_in = _smoothstep(1.468, 1.495, rho) * (1.0 - _smoothstep(1.898, 1.922, rho))
    b_arch = np.maximum(0.0, np.sin(np.clip((rho - 1.475) / (1.915 - 1.475), 0.0, 1.0) * math.pi)) ** 0.32
    b_bands = 0.72 + 0.28 * np.sin(rho * 36.0 - 0.6)
    b_alpha = b_in * (0.60 + 0.36 * b_arch * b_bands) * ringlets
    warm = 0.5 + 0.5 * np.sin(rho * 29.0 + 0.7)
    b_r = 218.0 + 34.0 * warm
    b_g = 228.0 + 20.0 * warm
    b_b = 246.0 - 8.0 * warm

    # 3) Cassini Division (1.915 .. 2.012 R_p): crisp dark near-empty gap with faint Huygens ringlet
    huygens = np.exp(-((rho - 1.940) / 0.0060) ** 2) * 0.18
    cassini_gap = _smoothstep(1.908, 1.922, rho) * (1.0 - _smoothstep(2.000, 2.016, rho))

    # 4) Pale-cyan / ice-silver outer A-ring (2.005 .. 2.285 R_p) with crisp Encke & Keeler gaps
    a_in = _smoothstep(2.002, 2.022, rho) * (1.0 - _smoothstep(2.268, 2.290, rho))
    encke_cut = 1.0 - 0.96 * np.exp(-((rho - 2.192) / 0.0105) ** 2)
    keeler_cut = 1.0 - 0.80 * np.exp(-((rho - 2.262) / 0.0045) ** 2)
    a_alpha = a_in * (0.62 + 0.14 * np.sin(rho * 54.0)) * ringlets * encke_cut * keeler_cut
    a_cool = 0.5 + 0.5 * np.cos(rho * 42.0)
    a_r = 178.0 + 28.0 * a_cool
    a_g = 220.0 + 22.0 * a_cool
    a_b = 252.0

    # 5) Delicate outer F-ring filament at 2.348 R_p
    f_alpha = np.exp(-((rho - 2.348) / 0.0085) ** 2) * 0.52
    f_r, f_g, f_b = 185.0, 236.0, 255.0

    # Combine smoothly by optical weight
    total_w = c_alpha + b_alpha + huygens + a_alpha + f_alpha + 1e-6
    cr = (c_r * c_alpha + b_r * b_alpha + 205.0 * huygens + a_r * a_alpha + f_r * f_alpha) / total_w
    cg = (c_g * c_alpha + b_g * b_alpha + 220.0 * huygens + a_g * a_alpha + f_g * f_alpha) / total_w
    cb = (c_b * c_alpha + b_b * b_alpha + 240.0 * huygens + a_b * a_alpha + f_b * f_alpha) / total_w

    alpha = np.clip(c_alpha + b_alpha + huygens + a_alpha + f_alpha, 0.0, 0.95)
    # Keep Cassini division crisp and deep
    alpha = alpha * (1.0 - 0.94 * cassini_gap) + huygens * cassini_gap
    return np.clip(alpha, 0.0, 0.95), cr, cg, cb


def make_cosmic_nebula() -> Image.Image:
    """2048x1024 seamless deep-space nebula dome (saturated violet-magenta, sapphire, teal filaments,
    warm amber galactic knots, dark dust pillars & multi-tier diffraction-spike star clusters)."""
    w, h = 2048, 1024
    u = np.linspace(0.0, 1.0, w, endpoint=False, dtype=np.float32)
    v = np.linspace(0.0, 1.0, h, endpoint=False, dtype=np.float32)
    uu, vv = np.meshgrid(u, v)

    # Majestic tilted sinusoidal galactic plane sweeping across the upper hemisphere (v ~ 0.22..0.58)
    ridge = (
        0.39
        + 0.145 * np.sin(uu * math.tau + 0.65)
        + 0.042 * np.cos(uu * math.tau * 2.0 - 0.9)
        + 0.018 * np.sin(uu * math.tau * 3.0 + 1.4)
    )
    # Galactic core bulge around u ~ 0.38 (rich warm dusty-amber & orchid-magenta focal core)
    du_core = np.minimum(np.abs(uu - 0.38), 1.0 - np.abs(uu - 0.38))
    core_focus = np.exp(-((du_core / 0.18) ** 2 + ((vv - ridge) / 0.15) ** 2))

    # Secondary rich nebula knot region around u ~ 0.76 (sapphire, teal-cyan & warm star-forming pocket)
    du_knot2 = np.minimum(np.abs(uu - 0.76), 1.0 - np.abs(uu - 0.76))
    knot2_focus = np.exp(-((du_knot2 / 0.18) ** 2 + ((vv - (ridge - 0.03)) / 0.17) ** 2))

    dist_ridge = np.abs(vv - ridge)
    band_wide = np.exp(-((dist_ridge / 0.25) ** 2))
    band_tight = np.exp(-((dist_ridge / 0.125) ** 2))

    # Stage 1: Domain-warp vector fields (smoothly tapered near zenith v -> 0 to prevent polar pinch)
    pole_damp = _smoothstep(0.0, 0.10, vv)
    wx1 = fbm_periodic(h, w, 4, seed=104729, freq_x=4, freq_y=2) - 0.5
    wy1 = fbm_periodic(h, w, 4, seed=224737, freq_x=4, freq_y=2) - 0.5
    u_w1 = uu + wx1 * 0.085 * pole_damp
    v_w1 = np.clip(vv + wy1 * 0.115 * pole_damp, 0.0, 1.0)

    # Stage 2: High-detail periodic base FBM & ridged multifractal fields sampled through domain warp
    base_indigo = fbm_periodic(h, w, 6, seed=350377, freq_x=5, freq_y=3, persistence=0.53)
    base_violet = fbm_periodic(h, w, 6, seed=479909, freq_x=6, freq_y=3, persistence=0.54)
    base_ridge = fbm_periodic(h, w, 6, seed=611953, freq_x=6, freq_y=3, persistence=0.52, ridged=True)
    base_dust = fbm_periodic(h, w, 6, seed=746773, freq_x=8, freq_y=4, persistence=0.55)
    base_fine = fbm_periodic(h, w, 5, seed=882377, freq_x=14, freq_y=7, persistence=0.50, ridged=True)

    f_indigo = sample_bilinear_periodic_x(base_indigo, u_w1, v_w1)
    # Second-stage curly warp for crisp wispy plasma tendrils
    u_w2 = u_w1 + (f_indigo - 0.5) * 0.055 * pole_damp
    v_w2 = np.clip(v_w1 + (wx1 - wy1) * 0.065 * pole_damp, 0.0, 1.0)

    f_violet = sample_bilinear_periodic_x(base_violet, u_w2, v_w2)
    f_ridge = sample_bilinear_periodic_x(base_ridge, u_w2, v_w2)
    f_dust = sample_bilinear_periodic_x(base_dust, u_w2, v_w2)
    f_fine = sample_bilinear_periodic_x(base_fine, u_w2, v_w2)

    # Sculpted cosmic emission layers (keeping deep void spaces genuinely dark & transparent,
    # while weaving a continuous, sweeping galactic river of violet-magenta, sapphire, teal & warm core gold!)
    # 1. Deep royal sapphire / midnight indigo outer cosmic veil
    w_sapphire = (
        _smoothstep(0.28, 0.72, f_indigo)
        * (0.20 + 0.85 * band_wide)
        * (0.68 + 0.36 * f_fine)
    )

    # 2. Saturated cosmic violet & electric amethyst nebula bodies sweeping across the galactic plane
    w_violet = (
        _smoothstep(0.32, 0.74, f_violet * 0.75 + f_indigo * 0.25)
        * (0.14 + 0.92 * band_wide)
        * (0.72 + 0.48 * knot2_focus + 0.45 * core_focus)
    )

    # 3. Vivid orchid-magenta H-alpha emission ridges & bright glowing nebula hearts
    w_magenta = (
        _smoothstep(0.38, 0.76, f_violet * 0.56 + f_ridge * 0.44)
        * (0.12 + 0.96 * band_tight + 0.24 * band_wide)
        * (0.68 + 0.68 * core_focus + 0.50 * knot2_focus)
    )

    # 4. Luminous teal-cyan O-III wispy filaments (crisp ridged shock-front tendrils)
    filament_sharp = _smoothstep(0.35, 0.77, f_ridge) * (0.48 + 0.58 * f_fine)
    w_teal = (
        filament_sharp
        * _smoothstep(0.26, 0.68, 1.0 - f_violet * 0.46 + f_indigo * 0.54)
        * (0.16 + 0.90 * band_wide)
        * (0.78 + 0.58 * knot2_focus + 0.25 * core_focus)
    )

    # 5. Warm dusty-amber / rose-gold galactic core knots (glowing jewels inside the core & bright bends)
    amber_pocket = _smoothstep(0.32, 0.74, f_ridge * 0.55 + f_fine * 0.45)
    w_amber = (
        amber_pocket
        * (core_focus * 1.45 + knot2_focus * 0.72 * band_tight + band_tight * 0.28 * _smoothstep(0.54, 0.84, f_violet))
        * (0.55 + 0.45 * f_indigo)
    )

    # 6. Feathery dark absorption dust pillars (wispy Bok globules & Great Rift slicing across the band)
    rift_center = ridge + 0.036 * np.sin(uu * math.tau * 3.0 + f_indigo * 4.5)
    rift_env = np.exp(-(((vv - rift_center) / 0.085) ** 2))
    # Mix high-frequency ridged filaments into dust field so edges fray into organic cosmic tendrils!
    dust_field = f_dust * 0.66 + (1.0 - f_fine) * 0.22 + (1.0 - f_ridge) * 0.12
    dust_raw = _smoothstep(0.47, 0.80, dust_field) * (0.20 * band_wide + 0.90 * rift_env)
    dust_mask = np.clip(dust_raw * 1.08, 0.0, 0.88)

    # Luminous ionization rim hugging the frayed outer boundary of dark dust pillars (JWST / Carina look!)
    dust_rim = np.exp(-(((dust_raw - 0.30) / 0.13) ** 2)) * band_wide * (0.45 + 0.55 * f_fine)
    w_teal = np.clip(w_teal + dust_rim * 0.48, 0.0, 1.40)
    w_magenta = np.clip(w_magenta + dust_rim * 0.46 * (0.42 + 0.58 * core_focus), 0.0, 1.40)
    w_amber = np.clip(w_amber + dust_rim * 0.65 * (core_focus + 0.55 * knot2_focus), 0.0, 1.50)

    # Weighted chromatic blend in STRAIGHT RGB space (rich saturated hues, NEVER grey/white washout!)
    # Palette RGBs (vibrant, deeply saturated astrophotography pigments)
    #   Sapphire:  (24,  68, 212)
    #   Violet:    (128, 42, 242)
    #   Magenta:   (232, 54, 184)
    #   Teal-Cyan: (32, 216, 248)
    #   Amber:     (255, 162, 68)
    w_sum = (
        w_sapphire * 1.00
        + w_violet * 1.28
        + w_magenta * 1.45
        + w_teal * 1.28
        + w_amber * 2.15
        + 1e-5
    )
    er = (
        24.0 * w_sapphire * 1.00
        + 128.0 * w_violet * 1.28
        + 232.0 * w_magenta * 1.45
        + 32.0 * w_teal * 1.28
        + 255.0 * w_amber * 2.15
    ) / w_sum
    eg = (
        68.0 * w_sapphire * 1.00
        + 42.0 * w_violet * 1.28
        + 54.0 * w_magenta * 1.45
        + 216.0 * w_teal * 1.28
        + 162.0 * w_amber * 2.15
    ) / w_sum
    eb = (
        212.0 * w_sapphire * 1.00
        + 242.0 * w_violet * 1.28
        + 184.0 * w_magenta * 1.45
        + 248.0 * w_teal * 1.28
        + 68.0 * w_amber * 2.15
    ) / w_sum

    # Internal luminance lift along brightest emission cores while keeping deep chromatic purity
    core_lum = 0.88 + 0.36 * np.clip(w_magenta * 0.52 + w_teal * 0.50 + w_amber * 0.72, 0.0, 1.0)
    er = np.clip(er * core_lum, 0.0, 255.0)
    eg = np.clip(eg * core_lum, 0.0, 255.0)
    eb = np.clip(eb * core_lum, 0.0, 255.0)

    # Carve feathery dark cosmic dust pillars into the emission RGB (velvety obsidian-violet, NOT solid cutout!)
    dust_rgb_mix = _smoothstep(0.18, 0.84, dust_mask)
    r = er * (1.0 - 0.84 * dust_rgb_mix) + 8.0 * dust_rgb_mix
    g = eg * (1.0 - 0.88 * dust_rgb_mix) + 4.0 * dust_rgb_mix
    b = eb * (1.0 - 0.82 * dust_rgb_mix) + 20.0 * dust_rgb_mix

    # Beer-Lambert optical opacity: pitch-black transparent voids + rich luminous nebula + dark occluding dust
    emission_density = (
        w_sapphire * 0.52
        + w_violet * 0.74
        + w_magenta * 0.88
        + w_teal * 0.78
        + w_amber * 0.95
    )
    optical_depth = 1.0 - np.exp(-1.85 * emission_density)
    # Dark dust lanes also carry opacity over the galactic band so they genuinely darken the sky behind them
    nebula_alpha = np.maximum(optical_depth, dust_mask * 0.82 * band_wide)
    # Subtle quiet veil cutoff so empty deep space outside the galactic river stays crisp black
    nebula_alpha = np.clip((nebula_alpha - 0.045) / 0.955, 0.0, 0.94)

    # Smooth fade to transparent near the horizon (v > 0.78) and soft pole anti-pinch cap (v < 0.03)
    horizon_fade = 1.0 - _smoothstep(0.74, 0.93, vv)
    zenith_fade = _smoothstep(0.0, 0.035, vv)
    alpha = nebula_alpha * horizon_fade * zenith_fade * 255.0

    # ---- Multi-tier sharp twinkling star clusters (periodic in X!) ----
    rng = np.random.default_rng(202607919)
    star_palettes = [
        (188, 224, 255),  # Cool O/B blue-white
        (245, 250, 255),  # Pure A/F ice-white
        (255, 220, 162),  # Warm G/K gold-amber
        (228, 198, 255),  # Pale cosmic violet
        (158, 242, 255),  # Luminous cyan-white
    ]
    star_weights = [0.30, 0.27, 0.22, 0.13, 0.08]

    def _blend_star_pixel(px: int, py: int, sr: float, sg: float, sb: float, sa: float) -> None:
        if py < 2 or py >= h - 2 or sa <= 0.004:
            return
        px = px % w
        hf = float(horizon_fade[py, px])
        if hf <= 0.01:
            return
        sa = min(1.0, sa * hf)
        old_a = alpha[py, px] / 255.0
        new_a = sa + old_a * (1.0 - sa)
        if new_a > 1e-4:
            # Screen/over blend so bright stars shine crisp & pure atop nebula AND dark sky
            r[py, px] = min(255.0, (sr * sa + r[py, px] * old_a * (1.0 - sa * 0.7)) / new_a)
            g[py, px] = min(255.0, (sg * sa + g[py, px] * old_a * (1.0 - sa * 0.7)) / new_a)
            b[py, px] = min(255.0, (sb * sa + b[py, px] * old_a * (1.0 - sa * 0.7)) / new_a)
            alpha[py, px] = min(255.0, new_a * 255.0)

    # Tier 1: ~4600 razor-sharp pinpoint star-field & galactic cluster dust (occluded by dark dust pillars!)
    y_max_star = int(h * 0.87)
    for _ in range(7400):
        sx = int(rng.integers(0, w))
        sy = int(rng.integers(14, y_max_star))
        # Dark dust pillars block background stars; galactic band & knots concentrate clusters
        occ = float(dust_mask[sy, sx])
        if occ > 0.40 and rng.random() < occ * 0.92:
            continue
        cluster_prob = 0.22 + 0.68 * float(band_wide[sy, sx]) + 0.45 * float(core_focus[sy, sx])
        if rng.random() > min(0.96, cluster_prob):
            continue
        bright = float(rng.uniform(0.38, 1.0)) ** 1.65
        sr, sg, sb = star_palettes[int(rng.choice(len(star_palettes), p=star_weights))]
        _blend_star_pixel(sx, sy, sr, sg, sb, 0.42 + 0.58 * bright)

    # Tier 2: ~540 crisp medium stars with subtle 1px glowing chromatic halo
    for _ in range(820):
        sx = int(rng.integers(0, w))
        sy = int(rng.integers(24, int(h * 0.83)))
        if float(dust_mask[sy, sx]) > 0.52 and rng.random() < 0.75:
            continue
        if rng.random() > (0.30 + 0.70 * float(band_wide[sy, sx])):
            continue
        bright = float(rng.uniform(0.68, 1.0))
        sr, sg, sb = star_palettes[int(rng.choice(len(star_palettes), p=star_weights))]
        # Bright crisp white-tinted core
        _blend_star_pixel(sx, sy, 255.0 * 0.58 + sr * 0.42, 255.0 * 0.58 + sg * 0.42, 255.0 * 0.58 + sb * 0.42, bright)
        for dx, dy, w_h in ((-1, 0, 0.42), (1, 0, 0.42), (0, -1, 0.42), (0, 1, 0.42),
                            (-1, -1, 0.16), (1, -1, 0.16), (-1, 1, 0.16), (1, 1, 0.16)):
            _blend_star_pixel(sx + dx, sy + dy, sr, sg, sb, bright * w_h)

    # Tier 3: ~72 hero bright stars with delicate 4-point diffraction spikes & soft aura
    hero_placed = 0
    for _ in range(220):
        if hero_placed >= 72:
            break
        sx = int(rng.integers(0, w))
        sy = int(rng.integers(36, int(h * 0.78)))
        if float(dust_mask[sy, sx]) > 0.48:
            continue
        if rng.random() > (0.32 + 0.68 * float(band_wide[sy, sx])):
            continue
        hero_placed += 1
        sr, sg, sb = star_palettes[int(rng.choice(len(star_palettes), p=[0.32, 0.22, 0.26, 0.13, 0.07]))]
        spike_len = int(rng.integers(8, 17))
        halo_r = 4
        # Soft radial chromatic aura
        for dy in range(-halo_r, halo_r + 1):
            for dx in range(-halo_r, halo_r + 1):
                dist = math.hypot(dx, dy)
                if dist <= halo_r + 0.2:
                    fall = math.exp(-(dist * dist) / 3.4) * 0.62
                    core = math.exp(-(dist * dist) / 0.80)
                    cr_p = min(255.0, sr * (1.0 - core * 0.62) + 255.0 * core * 0.62)
                    cg_p = min(255.0, sg * (1.0 - core * 0.62) + 255.0 * core * 0.62)
                    cb_p = min(255.0, sb * (1.0 - core * 0.62) + 255.0 * core * 0.62)
                    _blend_star_pixel(sx + dx, sy + dy, cr_p, cg_p, cb_p, min(1.0, core + fall))
        # Slender 4-point diffraction spikes
        for d in range(1, spike_len + 1):
            t = d / spike_len
            sp_a = ((1.0 - t) ** 2.05) * 0.88
            sp_side = sp_a * 0.26
            _blend_star_pixel(sx + d, sy, sr * 0.7 + 76.0, sg * 0.7 + 76.0, sb * 0.7 + 76.0, sp_a)
            _blend_star_pixel(sx - d, sy, sr * 0.7 + 76.0, sg * 0.7 + 76.0, sb * 0.7 + 76.0, sp_a)
            _blend_star_pixel(sx, sy + d, sr * 0.7 + 76.0, sg * 0.7 + 76.0, sb * 0.7 + 76.0, sp_a)
            _blend_star_pixel(sx, sy - d, sr * 0.7 + 76.0, sg * 0.7 + 76.0, sb * 0.7 + 76.0, sp_a)
            if d <= spike_len // 2:
                _blend_star_pixel(sx + d, sy + 1, sr, sg, sb, sp_side)
                _blend_star_pixel(sx + d, sy - 1, sr, sg, sb, sp_side)
                _blend_star_pixel(sx - d, sy + 1, sr, sg, sb, sp_side)
                _blend_star_pixel(sx - d, sy - 1, sr, sg, sb, sp_side)
                _blend_star_pixel(sx + 1, sy + d, sr, sg, sb, sp_side)
                _blend_star_pixel(sx - 1, sy + d, sr, sg, sb, sp_side)
                _blend_star_pixel(sx + 1, sy - d, sr, sg, sb, sp_side)
                _blend_star_pixel(sx - 1, sy - d, sr, sg, sb, sp_side)

    # Premultiply optical opacity into RGB with alpha=255 for ADDITIVE_TRANSPARENCY sky dome rendering.
    # Avoids MC 1.21.1 position_tex_color shader's `if (color.a < 0.1) discard;` hard contour cutoff!
    a_frac = np.clip(alpha / 255.0, 0.0, 1.0)
    pr = np.clip(r * a_frac, 0.0, 255.0)
    pg = np.clip(g * a_frac, 0.0, 255.0)
    pb = np.clip(b * a_frac, 0.0, 255.0)
    pa = np.full_like(pr, 255.0)

    rgba = np.stack([pr, pg, pb, pa], axis=-1).astype(np.uint8)
    return Image.fromarray(rgba, mode="RGBA")


def make_ringed_giant() -> Image.Image:
    """1024x1024 ultra-crisp swirling sapphire/turquoise/ice-cream gas giant with layered turbulent
    zonal jet bands, Great Anticyclone spiral vortex, secondary eddies, physically-matched ring shadow,
    crisp sunlit terminator, and luminous cyan Rayleigh limb rim glow."""
    s = 1024
    y, x = np.mgrid[0:s, 0:s].astype(np.float32)
    # Image +x = +rAxis (right), image +y = -uAxis (down) -> ny_up = -ny
    nx = (x - (s - 1) * 0.5) / (s * SPHERE_TEX_FRAC)
    ny = (y - (s - 1) * 0.5) / (s * SPHERE_TEX_FRAC)
    ny_up = -ny
    r2 = nx * nx + ny_up * ny_up
    r = np.sqrt(np.maximum(r2, 1e-8))
    inside = r <= 1.005

    nz = np.sqrt(np.maximum(0.0, 1.0 - np.minimum(r2, 1.0)))

    # Pitch planet north pole toward camera by RING_PITCH_DEG so equatorial cloud bands align
    # 100% with the 3D tilted equatorial ring plane!
    pitch = math.radians(RING_PITCH_DEG)
    cp, sp = math.cos(pitch), math.sin(pitch)
    # Sphere-local coordinates where +Y_p is north pole (ring normal) and equator is Y_p = 0
    yp = ny_up * cp + nz * sp
    zp = -ny_up * sp + nz * cp
    xp = nx

    lat = np.arcsin(np.clip(yp, -1.0, 1.0))  # -pi/2 .. +pi/2
    lon = np.arctan2(xp, zp)                 # -pi .. +pi

    # High-resolution smooth periodic FBM textures sampled bilinearly (ZERO nearest-neighbor staircasing!)
    tex_s = 1024
    n_macro = fbm_periodic(tex_s, tex_s, 6, seed=99371, freq_x=4, freq_y=4, persistence=0.54)
    n_jet = fbm_periodic(tex_s, tex_s, 6, seed=55921, freq_x=8, freq_y=8, persistence=0.53)
    n_wisp = fbm_periodic(tex_s, tex_s, 5, seed=71317, freq_x=16, freq_y=12, persistence=0.50, ridged=True)

    su = (lon / math.tau + 0.5) % 1.0
    sv = np.clip(lat / math.pi + 0.5, 0.0, 1.0)

    # First-stage jet-stream zonal shear & Kelvin-Helmholtz wave eddies
    f_macro = sample_bilinear_periodic_x(n_macro, su, sv)
    f_jet0 = sample_bilinear_periodic_x(n_jet, (su + f_macro * 0.14) % 1.0, sv)

    # True rotational swirl flow for the Great Anticyclone (sunlit upper-right hemisphere!)
    # Plus 3 smaller secondary anticyclonic storm eddies
    storms = [
        # (lat_c, lon_c, rx_lon, ry_lat, spin_rad, dark_eye)
        (0.16, 0.34, 0.25, 0.125, 3.8, True),    # Hero Great Sapphire Anticyclone
        (-0.26, 0.62, 0.14, 0.072, -2.6, False), # Bright ice-cream southern oval
        (0.42, -0.18, 0.13, 0.068, 2.4, False),  # High-latitude cyan eddy
        (-0.08, -0.45, 0.12, 0.062, -2.2, False),
    ]
    lon_w = lon.copy()
    lat_w = lat.copy()
    hero_d = np.full_like(lat, 10.0)
    hero_ang = np.zeros_like(lat)
    secondary_ovals = np.zeros_like(lat)

    for idx, (slat, slon, rx, ry, spin, is_hero) in enumerate(storms):
        dlon = np.arctan2(np.sin(lon - slon), np.cos(lon - slon)) / rx
        dlat = (lat - slat) / ry
        d2 = dlon * dlon + dlat * dlat
        d = np.sqrt(d2 + 1e-6)
        falloff = np.exp(-d2 * 1.45)
        ang = spin * falloff
        ca, sa = np.cos(ang), np.sin(ang)
        # Differential spiral rotation in ellipse coordinates
        rdlon = dlon * ca - dlat * sa
        rdlat = dlon * sa + dlat * ca
        lon_w += (rdlon - dlon) * rx * 0.82
        lat_w += (rdlat - dlat) * ry * 0.82
        if is_hero:
            hero_d = d
            hero_ang = np.arctan2(dlat, dlon)
        else:
            secondary_ovals = np.maximum(secondary_ovals, np.exp(-d2 * 2.8))

    # Add turbulent Kelvin-Helmholtz billows along zonal jet boundaries, smoothly damped near poles (zero polar pinch!)
    polar_smooth = _smoothstep(1.50, 1.02, np.abs(lat))
    jet_wave = np.sin(lat_w * 22.0 + lon_w * 3.0) * 0.022 * polar_smooth
    lat_turb = lat_w + ((f_macro - 0.5) * 0.16 + (f_jet0 - 0.5) * 0.075) * polar_smooth + jet_wave
    su_w = (lon_w / math.tau + 0.5 + np.sin(lat_turb * 18.0) * 0.04 * polar_smooth) % 1.0
    sv_w = np.clip(lat_turb / math.pi + 0.5, 0.0, 1.0)

    f_detail = sample_bilinear_periodic_x(n_jet, su_w, sv_w) * polar_smooth + 0.5 * (1.0 - polar_smooth)
    f_wisp = sample_bilinear_periodic_x(n_wisp, (su_w * 1.5) % 1.0, sv_w) * polar_smooth + 0.35 * (1.0 - polar_smooth)

    # Rich multi-layered ice-giant zonal bands:
    # Deep abyssal cobalt troughs, royal sapphire belts, turquoise mid-decks, luminous silver-cream cirrus!
    q = lat_turb + (f_detail - 0.5) * 0.09 * polar_smooth
    z1 = 0.5 + 0.5 * np.sin(q * 11.5 + 0.4)
    z2 = 0.5 + 0.5 * np.cos(q * 23.0 - 0.9 + (f_detail - 0.5) * 2.8)
    z3 = 0.5 + 0.5 * np.sin(q * 41.0 + (f_wisp - 0.5) * 2.2)
    polar_cap = _smoothstep(0.96, 1.46, np.abs(lat))

    # Base deep cobalt -> royal sapphire -> vibrant turquoise -> pale ice-cream cirrus highlights
    band_mix = np.clip(0.45 * z1 + 0.35 * z2 + 0.20 * z3, 0.0, 1.0)
    # Piecewise multi-stop color ramp for rich contrast
    t_low = _smoothstep(0.08, 0.48, band_mix)
    t_mid = _smoothstep(0.42, 0.76, band_mix)
    t_hi = _smoothstep(0.68, 0.94, band_mix + (f_wisp - 0.45) * 0.35)

    # Stop 0: Deep midnight sapphire (14, 42, 108)
    # Stop 1: Vivid cerulean / ocean sapphire (28, 106, 186)
    # Stop 2: Luminous turquoise / aquamarine (58, 188, 218)
    # Stop 3: Silvery ice-cream high methane cirrus (212, 242, 250)
    ar = 14.0 + (28.0 - 14.0) * t_low + (58.0 - 28.0) * t_mid + (212.0 - 58.0) * t_hi * 0.85
    ag = 42.0 + (106.0 - 42.0) * t_low + (188.0 - 106.0) * t_mid + (242.0 - 188.0) * t_hi * 0.88
    ab = 108.0 + (186.0 - 108.0) * t_low + (218.0 - 186.0) * t_mid + (250.0 - 218.0) * t_hi * 0.90

    # Delicate bright methane cloud streaks & wispy filaments
    cirrus = _smoothstep(0.56, 0.88, f_wisp) * (0.35 + 0.65 * z2) * (1.0 - polar_cap * 0.75)
    ar = ar * (1.0 - 0.42 * cirrus) + 232.0 * (0.42 * cirrus)
    ag = ag * (1.0 - 0.42 * cirrus) + 248.0 * (0.42 * cirrus)
    ab = ab * (1.0 - 0.42 * cirrus) + 255.0 * (0.42 * cirrus)

    # Smooth concentric icy polar hood (like Saturn's polar vortex hood, zero radial pinch)
    polar_ring = 0.5 + 0.5 * np.sin((math.pi * 0.5 - np.abs(lat)) * 28.0)
    pr_hood = 32.0 + 38.0 * polar_ring
    pg_hood = 96.0 + 52.0 * polar_ring
    pb_hood = 172.0 + 46.0 * polar_ring
    ar = ar * (1.0 - 0.78 * polar_cap) + pr_hood * (0.78 * polar_cap)
    ag = ag * (1.0 - 0.78 * polar_cap) + pg_hood * (0.78 * polar_cap)
    ab = ab * (1.0 - 0.78 * polar_cap) + pb_hood * (0.78 * polar_cap)

    # Hero Great Anticyclone Vortex: sculpted spiral arms + deep sapphire eye + bright icy collar!
    spiral_arm = 0.5 + 0.5 * np.sin(hero_ang * 2.0 + hero_d * 5.8 + (f_detail - 0.5) * 2.2)
    eye_deep = np.exp(-((hero_d / 0.52) ** 2.4))
    eye_mid = np.exp(-(((hero_d - 0.64) / 0.30) ** 2))
    eye_collar = np.exp(-(((hero_d - 0.98) / 0.24) ** 2)) * (0.55 + 0.45 * spiral_arm)

    # Deep abyssal sapphire core with glowing cyan inner spiral wisps
    ar = ar * (1.0 - 0.78 * eye_deep) + (10.0 + 35.0 * spiral_arm * eye_mid) * eye_deep
    ag = ag * (1.0 - 0.68 * eye_deep) + (38.0 + 95.0 * spiral_arm * eye_mid) * eye_deep
    ab = ab * (1.0 - 0.38 * eye_deep) + (125.0 + 85.0 * spiral_arm * eye_mid) * eye_deep

    # Swirling turquoise mid-ring and crisp bright ice-cream outer collar
    ar = ar * (1.0 - 0.55 * eye_collar) + 215.0 * (0.55 * eye_collar)
    ag = ag * (1.0 - 0.55 * eye_collar) + 245.0 * (0.55 * eye_collar)
    ab = ab * (1.0 - 0.55 * eye_collar) + 255.0 * (0.55 * eye_collar)

    # Secondary pale ice-cream anticyclonic ovals
    ar = ar * (1.0 - 0.48 * secondary_ovals) + 218.0 * (0.48 * secondary_ovals)
    ag = ag * (1.0 - 0.48 * secondary_ovals) + 242.0 * (0.48 * secondary_ovals)
    ab = ab * (1.0 - 0.48 * secondary_ovals) + 252.0 * (0.48 * secondary_ovals)

    # ---- Physically-matched 3D Lighting, Terminator & Ring Shadow on Southern Hemisphere ----
    # Exact solar dot product in {+rAxis, +uAxis, +toCam}
    ndotl = nx * LIGHT_X + ny_up * LIGHT_Y + nz * LIGHT_Z

    # Raytrace ring shadow onto the planet sphere (ring normal = (0, cos(pitch), sin(pitch)))
    # Sun elevation above ring plane:
    l_dot_n = LIGHT_Y * cp + LIGHT_Z * sp
    p_dot_n = yp  # = ny_up * cp + nz * sp
    # Rays from southern hemisphere (p_dot_n < 0) travel upward to hit ring plane at t > 0
    t_hit = -p_dot_n / max(l_dot_n, 1e-5)
    qx = nx + t_hit * LIGHT_X
    qy = ny_up + t_hit * LIGHT_Y
    qz = nz + t_hit * LIGHT_Z
    q_rho = np.sqrt(qx * qx + qy * qy + qz * qz)
    ring_opt, _, _, _ = _ring_radial_profile(q_rho)
    # Soft penumbra & only apply where t_hit > 0 (southern hemisphere facing sun)
    ring_shadow_mask = np.where((t_hit > 0.0) & inside, ring_opt, 0.0)
    ring_trans = 1.0 - 0.42 * ring_shadow_mask

    # Crisp Lommel-Seeliger / Lambertian gas-giant shading with subtle limb darkening & smooth terminator
    diffuse = np.clip((ndotl + 0.09) / 1.09, 0.0, 1.0) ** 0.82
    limb_dark = 0.72 + 0.28 * np.power(np.clip(nz, 0.0, 1.0), 0.35)
    # Subtle deep blue twilight scatter along the terminator band
    twilight_band = np.exp(-(((ndotl - 0.02) / 0.16) ** 2))
    ambient = 0.028
    shade = ambient + (1.0 - ambient) * diffuse * limb_dark * ring_trans

    # Luminous cyan-ice Rayleigh Fresnel atmospheric limb glow on sunlit crescent
    fresnel = np.power(np.clip(1.0 - nz, 0.0, 1.0), 3.4)
    sun_limb = _smoothstep(-0.22, 0.55, ndotl)
    rim = fresnel * sun_limb

    pr = ar * shade + 12.0 * twilight_band * (1.0 - 0.5 * ring_shadow_mask) + 96.0 * rim
    pg = ag * shade + 34.0 * twilight_band * (1.0 - 0.5 * ring_shadow_mask) + 218.0 * rim
    pb = ab * shade + 72.0 * twilight_band * (1.0 - 0.5 * ring_shadow_mask) + 255.0 * rim

    # Razor-crisp anti-aliased sphere limb + delicate outer cyan Rayleigh atmospheric halo
    edge_aa = 1.0 - _smoothstep(0.994, 1.006, r)
    # Outer glow peaks right at r=1.0 and decays cleanly by r=1.12 (never touches inner ring at 1.15!)
    halo_sun = _smoothstep(-0.30, 0.65, ndotl)
    outer_halo = np.exp(-np.maximum(0.0, r - 0.996) / 0.026) * (0.06 + 0.68 * halo_sun) * (1.0 - _smoothstep(1.09, 1.135, r))

    out_r = np.where(r <= 1.004, pr, 88.0)
    out_g = np.where(r <= 1.004, pg, 212.0)
    out_b = np.where(r <= 1.004, pb, 255.0)
    out_a = np.where(r <= 1.004, np.maximum(edge_aa, outer_halo), outer_halo) * 255.0

    rgba = np.stack(
        [np.clip(out_r, 0, 255), np.clip(out_g, 0, 255), np.clip(out_b, 0, 255), np.clip(out_a, 0, 255)],
        axis=-1,
    ).astype(np.uint8)
    return Image.fromarray(rgba, mode="RGBA")


def make_giant_rings() -> Image.Image:
    """1024x1024 ultra-crisp concentric translucent planetary rings (C, B, Cassini, A, Encke, F)
    with exact 3D raytraced planet umbra/penumbra shadow aligned to ringed_giant.png & SkyEvolutionRenderer."""
    s = 1024
    y, x = np.mgrid[0:s, 0:s].astype(np.float32)
    # Exact polar mapping matching SkyEvolutionRenderer:
    # u = 0.5 + RING_TEX_FRAC * gx, v = 0.5 - RING_TEX_FRAC * gy
    # -> gx = (x/(s-1) - 0.5) / RING_TEX_FRAC, gy = (0.5 - y/(s-1)) / RING_TEX_FRAC
    gx = ((x / (s - 1)) - 0.5) / RING_TEX_FRAC
    gy = (0.5 - (y / (s - 1))) / RING_TEX_FRAC
    r_tex = np.sqrt(gx * gx + gy * gy)
    rho = r_tex * RING_OUTER_RATIO  # Physical radius in planet-sphere radii!

    alpha, cr, cg, cb = _ring_radial_profile(rho)

    # Subtle azimuthal ice-crystal backscatter sparkle & phase shading along the sunlit arcs
    theta = np.arctan2(gy, gx)
    az_shimmer = 0.94 + 0.06 * np.sin(theta * 3.0 + rho * 18.0)

    # Exact 3D point on the tilted equatorial ring plane in {+rAxis, +uAxis, +toCam} coordinates:
    # Far arc (gy > 0, theta in 0..pi) -> +uAxis*sin(pitch), -toCam*cos(pitch) (behind planet)
    # Near arc (gy < 0, theta in pi..2pi) -> -uAxis*sin(pitch), +toCam*cos(pitch) (in front of planet)
    pitch = math.radians(RING_PITCH_DEG)
    cp, sp = math.cos(pitch), math.sin(pitch)
    px = RING_OUTER_RATIO * gx
    py = RING_OUTER_RATIO * gy * sp
    pz = -RING_OUTER_RATIO * gy * cp

    # Exact 3D ray-sphere intersection from ring point P toward sun L:
    # Ray R(t) = P + t*L hits unit sphere if dot(P, L) < 0 and d_perp < 1.0
    p_dot_l = px * LIGHT_X + py * LIGHT_Y + pz * LIGHT_Z
    p_len2 = px * px + py * py + pz * pz
    d_perp = np.sqrt(np.maximum(0.0, p_len2 - p_dot_l * p_dot_l))

    # Crisp umbra with realistic soft solar-disc penumbra transition
    in_anti_sun = _smoothstep(0.04, -0.10, p_dot_l)
    penumbra = 1.0 - _smoothstep(0.965, 1.045, d_perp)
    shadow = in_anti_sun * penumbra

    # Subtle cyan atmospheric planetshine inside the umbra so shadowed rings remain faintly legible
    lit = 1.0 - 0.89 * shadow
    out_r = cr * az_shimmer * lit + 6.0 * shadow
    out_g = cg * az_shimmer * lit + 14.0 * shadow
    out_b = cb * az_shimmer * lit + 34.0 * shadow

    # Clean radial outer cutoff at r_tex = 1.0 and inner cutoff at RING_INNER_RATIO
    mask_bounds = _smoothstep(RING_INNER_RATIO - 0.02, RING_INNER_RATIO + 0.02, rho) * (
        1.0 - _smoothstep(RING_OUTER_RATIO - 0.02, RING_OUTER_RATIO, rho)
    )
    out_a = alpha * mask_bounds * 255.0

    rgba = np.stack(
        [np.clip(out_r, 0, 255), np.clip(out_g, 0, 255), np.clip(out_b, 0, 255), np.clip(out_a, 0, 255)],
        axis=-1,
    ).astype(np.uint8)
    return Image.fromarray(rgba, mode="RGBA")


def _alpha_over(dst: np.ndarray, src: np.ndarray, gain_alpha: float = 1.0) -> np.ndarray:
    """Exact straight-alpha GL_SRC_ALPHA / GL_ONE_MINUS_SRC_ALPHA composite onto RGB float canvas."""
    sa = np.clip((src[..., 3:4] / 255.0) * gain_alpha, 0.0, 1.0)
    return src[..., :3] * sa + dst * (1.0 - sa)


def _sample_rgba(img_arr: np.ndarray, u: np.ndarray, v: np.ndarray) -> np.ndarray:
    """Bilinear sample RGBA texture with clamped UV."""
    h, w, _ = img_arr.shape
    in_bounds = (u >= 0.0) & (u <= 1.0) & (v >= 0.0) & (v <= 1.0)
    fx = np.clip(u, 0.0, 1.0) * (w - 1)
    fy = np.clip(v, 0.0, 1.0) * (h - 1)
    x0 = np.floor(fx).astype(np.int32)
    y0 = np.floor(fy).astype(np.int32)
    x1 = np.minimum(x0 + 1, w - 1)
    y1 = np.minimum(y0 + 1, h - 1)
    tx = (fx - x0)[..., None]
    ty = (fy - y0)[..., None]
    c00 = img_arr[y0, x0]
    c10 = img_arr[y0, x1]
    c01 = img_arr[y1, x0]
    c11 = img_arr[y1, x1]
    out = (c00 * (1.0 - tx) + c10 * tx) * (1.0 - ty) + (c01 * (1.0 - tx) + c11 * tx) * ty
    out[..., 3] = np.where(in_bounds, out[..., 3], 0.0)
    return out


def render_dark_sky_preview(
    nebula_img: Image.Image,
    giant_img: Image.Image,
    rings_img: Image.Image,
    preview_path: Path,
) -> None:
    """Build a dark-sky composite verification sheet:
    - Top banner (1600x800): full nebula dome composited over pitch-black Minecraft night sky
      with the rolled (-24 deg) companion giant rendered using exact back-ring -> planet -> front-ring order!
    - Bottom-left (800x600): 1:1 zoomed close-up of the ringed gas giant + rings over the dark nebula.
    - Bottom-right (800x600): seam check across u=0.9..1.0 | 0.0..0.1 wrapped periodically."""
    neb = np.asarray(nebula_img, dtype=np.float32)
    gia = np.asarray(giant_img, dtype=np.float32)
    rng_tex = np.asarray(rings_img, dtype=np.float32)

    def composite_giant_onto(
        canvas: np.ndarray,
        cx: float,
        cy: float,
        planet_quad_r: float,
        roll_deg: float = -24.0,
        ring_gain: float = 0.94,
        planet_gain: float = 0.97,
    ) -> np.ndarray:
        ch, cw, _ = canvas.shape
        yy, xx = np.mgrid[0:ch, 0:cw].astype(np.float32)
        dx = xx - cx
        dy = cy - yy  # +up on screen
        roll = math.radians(roll_deg)
        cr, sr = math.cos(roll), math.sin(roll)
        # Rotate into rolled planet basis {rAxis, uAxis}
        rx = dx * cr + dy * sr
        uy = -dx * sr + dy * cr

        sphere_r = planet_quad_r * (SPHERE_TEX_FRAC / 0.5)
        ring_rx = sphere_r * RING_OUTER_RATIO
        ring_ry = ring_rx * math.sin(math.radians(RING_PITCH_DEG))

        # Polar coords on tilted ring plane
        gx = rx / ring_rx
        gy = uy / ring_ry
        r_tex = np.sqrt(gx * gx + gy * gy)
        u_ring = 0.5 + RING_TEX_FRAC * gx
        v_ring = 0.5 - RING_TEX_FRAC * gy
        ring_rgba = _sample_rgba(rng_tex, u_ring, v_ring)
        annulus = (r_tex >= (RING_INNER_RATIO / RING_OUTER_RATIO)) & (r_tex <= 1.0)

        # 1) Far arc (gy >= 0, theta in 0..pi) BEHIND planet
        far_ring = ring_rgba.copy()
        far_ring[..., 3] = np.where(annulus & (gy >= 0.0), far_ring[..., 3], 0.0)
        canvas = _alpha_over(canvas, far_ring, gain_alpha=ring_gain)

        # 2) Planet disc
        u_p = 0.5 + 0.5 * (rx / planet_quad_r)
        v_p = 0.5 - 0.5 * (uy / planet_quad_r)
        planet_rgba = _sample_rgba(gia, u_p, v_p)
        canvas = _alpha_over(canvas, planet_rgba, gain_alpha=planet_gain)

        # 3) Near arc (gy < 0, theta in pi..2*pi) IN FRONT of planet
        near_ring = ring_rgba.copy()
        near_ring[..., 3] = np.where(annulus & (gy < 0.0), near_ring[..., 3], 0.0)
        canvas = _alpha_over(canvas, near_ring, gain_alpha=ring_gain)
        return canvas

    # --- Panel A: Wide night sky view (1600x800) ---
    pw, ph = 1600, 800
    neb_resized = np.asarray(nebula_img.resize((pw, ph), Image.Resampling.LANCZOS), dtype=np.float32)
    # Pitch-black Minecraft night sky gradient (deepest black at zenith, very subtle navy at horizon)
    yv = np.linspace(0.0, 1.0, ph, dtype=np.float32)[:, None, None]
    night_bg = np.broadcast_to(
        np.array([2.0, 3.5, 10.0], dtype=np.float32) + yv * np.array([4.0, 7.0, 16.0], dtype=np.float32),
        (ph, pw, 3),
    ).copy()
    panel_top = _alpha_over(night_bg, neb_resized, gain_alpha=0.84)
    panel_top = composite_giant_onto(panel_top, cx=pw * 0.64, cy=ph * 0.42, planet_quad_r=118.0, roll_deg=-24.0)

    # --- Panel B (bottom-left 800x600): High-res 1:1 close-up of ringed giant over nebula ---
    bw, bh = 800, 600
    # Crop rich nebula patch from native 2048x1024
    neb_crop = neb[120 : 120 + bh, 980 : 980 + bw]
    bg_close = np.full((bh, bw, 3), [2.5, 4.0, 11.0], dtype=np.float32)
    panel_bl = _alpha_over(bg_close, neb_crop, gain_alpha=0.84)
    panel_bl = composite_giant_onto(panel_bl, cx=bw * 0.50, cy=bh * 0.50, planet_quad_r=182.0, roll_deg=-24.0)

    # --- Panel C (bottom-right 800x600): 360-deg wrap seam inspection (x = -400 .. +400) ---
    neb_rolled = np.roll(neb, shift=400, axis=1)
    seam_crop = neb_rolled[140 : 140 + bh, 0:bw]
    bg_seam = np.full((bh, bw, 3), [2.5, 4.0, 11.0], dtype=np.float32)
    panel_br = _alpha_over(bg_seam, seam_crop, gain_alpha=0.84)
    # Subtle 2px tick markers ONLY at very top & bottom edges (12px tall) indicating exact u=0/1 wrap column x=400
    panel_br[0:14, 399:401] = [80.0, 240.0, 255.0]
    panel_br[bh - 14 : bh, 399:401] = [80.0, 240.0, 255.0]

    sheet = np.zeros((ph + bh, pw, 3), dtype=np.uint8)
    sheet[0:ph, 0:pw] = np.clip(panel_top, 0, 255).astype(np.uint8)
    sheet[ph : ph + bh, 0:bw] = np.clip(panel_bl, 0, 255).astype(np.uint8)
    sheet[ph : ph + bh, bw:pw] = np.clip(panel_br, 0, 255).astype(np.uint8)
    # Thin 2px divider lines between panels
    sheet[ph - 1 : ph + 1, :] = [28, 42, 72]
    sheet[ph:, bw - 1 : bw + 1] = [28, 42, 72]

    preview_path.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(sheet, mode="RGB").save(preview_path, "PNG", optimize=True)


def _fbm_tile(s: int, octaves: int, seed: int, freq: int, persistence: float = 0.52, ridged: bool = False) -> np.ndarray:
    rng = np.random.default_rng(seed)
    acc = np.zeros((s, s), dtype=np.float32)
    amp, norm = 0.5, 0.0
    for o in range(octaves):
        g = freq * (1 << o)
        grid = rng.random((g, g), dtype=np.float32)
        coords = np.linspace(0, g, s, endpoint=False, dtype=np.float32)
        i0 = np.floor(coords).astype(np.int32)
        f = coords - i0
        sf = f * f * f * (f * (f * 6.0 - 15.0) + 10.0)
        i1 = (i0 + 1) % g
        v00 = grid[i0[:, None], i0[None, :]]
        v10 = grid[i0[:, None], i1[None, :]]
        v01 = grid[i1[:, None], i0[None, :]]
        v11 = grid[i1[:, None], i1[None, :]]
        top = v00 + (v10 - v00) * sf[None, :]
        bot = v01 + (v11 - v01) * sf[None, :]
        val = top + (bot - top) * sf[:, None]
        if ridged:
            val = 1.0 - np.abs(val * 2.0 - 1.0)
            val = val * val
        acc += val * amp
        norm += amp
        amp *= persistence
    out = acc / norm
    std = float(np.std(out)) + 1e-6
    return np.clip(0.5 + (out - float(np.mean(out))) / (std * 3.4), 0.0, 1.0)


def _worley_tile(s: int, cells: int, seed: int) -> np.ndarray:
    """Seamlessly tileable 2D inverted Worley (cellular billow) noise on an s x s grid (0..1)."""
    rng = np.random.default_rng(seed)
    px = rng.random((cells, cells), dtype=np.float32)
    py = rng.random((cells, cells), dtype=np.float32)
    coords = np.linspace(0.0, float(cells), s, endpoint=False, dtype=np.float32)
    ci = np.floor(coords).astype(np.int32)
    cf = coords - ci
    min_d2 = np.full((s, s), 9.0, dtype=np.float32)
    for dy in (-1, 0, 1):
        ny = (ci + dy) % cells
        for dx in (-1, 0, 1):
            nx = (ci + dx) % cells
            fx = px[ny[:, None], nx[None, :]] + dx - cf[None, :]
            fy = py[ny[:, None], nx[None, :]] + dy - cf[:, None]
            d2 = fx * fx + fy * fy
            np.minimum(min_d2, d2, out=min_d2)
    # Inverted Worley: bright rounded puffy billow domes (1 at cell core, 0 at ridges)
    d = np.sqrt(np.clip(min_d2, 0.0, 1.44))
    return np.clip(1.0 - d / 0.88, 0.0, 1.0)


def _sample_p(arr: np.ndarray, ux: np.ndarray, uy: np.ndarray) -> np.ndarray:
    s = arr.shape[0]
    fx = np.mod(ux, s)
    fy = np.mod(uy, s)
    x0 = np.floor(fx).astype(np.int32) % s
    y0 = np.floor(fy).astype(np.int32) % s
    x1 = (x0 + 1) % s
    y1 = (y0 + 1) % s
    tx = fx - np.floor(fx)
    ty = fy - np.floor(fy)
    return (
        arr[y0, x0] * (1.0 - tx) * (1.0 - ty)
        + arr[y0, x1] * tx * (1.0 - ty)
        + arr[y1, x0] * (1.0 - tx) * ty
        + arr[y1, x1] * tx * ty
    )


def make_cumulus_volume() -> Image.Image:
    """1024x1024 seamlessly tileable Perlin-Worley cauliflower billow cumulus texture (RGBA)."""
    s = 1024
    yy, xx = np.mgrid[0:s, 0:s].astype(np.float32)

    # Organic wind-sheared coordinate warp (periodic on 1024x1024 torus)
    wx = _fbm_tile(s, 4, seed=41117, freq=3)
    wy = _fbm_tile(s, 4, seed=71233, freq=3)
    sx = xx + (wx - 0.5) * 86.0
    sy = yy + (wy - 0.5) * 72.0

    # Balanced multi-cluster convective sky coverage (~34% scattered puffy banks, plenty of crisp blue sky!)
    macro = _sample_p(_fbm_tile(s, 4, seed=19381, freq=4, persistence=0.52), sx, sy)
    # Multi-octave inverted Worley cellular billow domes
    w_coarse = _sample_p(_worley_tile(s, 8, seed=31415), sx, sy)
    w_mid = _sample_p(_worley_tile(s, 16, seed=27182), sx + (wy - 0.5) * 24.0, sy - (wx - 0.5) * 24.0)
    w_fine = _sample_p(_worley_tile(s, 32, seed=16180), sx, sy)
    w_micro = _worley_tile(s, 64, seed=64231)

    worley_billow = w_coarse * 0.44 + w_mid * 0.32 + w_fine * 0.16 + w_micro * 0.08
    # Smooth Perlin-Worley density field with crisp cellular edge erosion (single smooth curve = zero contour rings!)
    density_field = macro * 0.58 + worley_billow * 0.42 - (1.0 - (w_mid * 0.50 + w_fine * 0.34 + w_micro * 0.16)) * 0.20
    alpha = _smoothstep(0.415, 0.625, density_field)
    # Preserve crisp puffy silhouettes while giving wisps delicate feathered transparency
    alpha = np.clip(np.power(alpha, 0.82) * 0.96, 0.0, 0.96)

    # Smooth 3D volumetric puff height for directional sunlight + subtle billow modeling (zero edge-ring artifacts)
    puff_height = alpha * (0.45 + 0.55 * worley_billow)
    gx = (np.roll(puff_height, -5, axis=1) - np.roll(puff_height, 5, axis=1)) * 0.55 + (
        np.roll(puff_height, -15, axis=1) - np.roll(puff_height, 15, axis=1)
    ) * 0.45
    gy = (np.roll(puff_height, -5, axis=0) - np.roll(puff_height, 5, axis=0)) * 0.55 + (
        np.roll(puff_height, -15, axis=0) - np.roll(puff_height, 15, axis=0)
    ) * 0.45

    # Sunward crest illumination + bright turret tops + soft thin-edge silver lining
    slope_lit = (gx * 0.68 - gy * 0.58) * 0.72
    turret_bright = _smoothstep(0.28, 0.88, worley_billow) * 0.16
    edge_glow = (1.0 - alpha) * _smoothstep(0.05, 0.38, alpha) * 0.18
    lit = np.clip(0.84 + slope_lit * 0.28 + turret_bright + edge_glow, 0.78, 1.0)

    # Crisp pure alabaster highlights with clean sky-blue shading inside puff valleys (never grey!)
    shadow = np.clip((0.96 - lit) / 0.18, 0.0, 1.0)
    r = np.clip((lit - shadow * 0.042) * 255.0, 0, 255)
    g = np.clip((lit - shadow * 0.014) * 255.0, 0, 255)
    b = np.clip((lit + shadow * 0.036) * 255.0, 0, 255)
    a = np.clip(alpha * 255.0, 0, 255)

    rgba = np.stack([r, g, b, a], axis=-1).astype(np.uint8)
    return Image.fromarray(rgba, mode="RGBA")


def make_cirrus_clouds() -> Image.Image:
    """1024x1024 seamlessly tileable high-altitude silky windswept ice-crystal cirrus ribbons (RGBA)."""
    s = 1024
    yy, xx = np.mgrid[0:s, 0:s].astype(np.float32)

    wx = _fbm_tile(s, 4, seed=51117, freq=3)
    wy = _fbm_tile(s, 4, seed=81233, freq=3)
    env_field = _fbm_tile(s, 4, seed=29381, freq=3, persistence=0.48)
    streak_a = _fbm_tile(s, 6, seed=88211, freq=6, persistence=0.55, ridged=True)
    streak_b = _fbm_tile(s, 5, seed=94231, freq=10, persistence=0.52, ridged=True)

    # Integer-periodic 3:1 wind shear for delicate parallel stratosphere cirrus feathers
    cx = xx + (wx - 0.5) * 140.0
    cy = 3.0 * yy - xx + (wy - 0.5) * 110.0
    s1 = _sample_p(streak_a, cx, cy)
    s2 = _sample_p(streak_b, cx + (wy - 0.5) * 45.0, cy - (wx - 0.5) * 45.0)
    env = _sample_p(env_field, xx + (wx - 0.5) * 80.0, yy + (wy - 0.5) * 80.0)

    wisps = _smoothstep(0.50, 0.86, s1 * 0.68 + s2 * 0.32) * _smoothstep(0.42, 0.76, env)
    alpha = np.clip(wisps * 0.72, 0.0, 0.76)

    # Ice-crystal cirrus stays luminous bright ivory-white
    lit = np.clip(0.92 + wisps * 0.08, 0.90, 1.0)
    r = np.clip(lit * 252.0, 0, 255)
    g = np.clip(lit * 254.0, 0, 255)
    b = np.clip(lit * 255.0, 0, 255)
    a = np.clip(alpha * 255.0, 0, 255)

    rgba = np.stack([r, g, b, a], axis=-1).astype(np.uint8)
    return Image.fromarray(rgba, mode="RGBA")


def generate(dest: Path = OUT, preview_path: Path | None = None) -> list[Path]:
    dest.mkdir(parents=True, exist_ok=True)
    nebula = make_cosmic_nebula()
    giant = make_ringed_giant()
    rings = make_giant_rings()
    cumulus = make_cumulus_volume()
    cirrus = make_cirrus_clouds()
    specs = [
        ("cosmic_nebula.png", nebula, {"texture": {"blur": True, "clamp": False}}),
        ("ringed_giant.png", giant, {"texture": {"blur": True, "clamp": True}}),
        ("giant_rings.png", rings, {"texture": {"blur": True, "clamp": True}}),
        ("cumulus_volume.png", cumulus, {"texture": {"blur": True, "clamp": False}}),
        ("cirrus_clouds.png", cirrus, {"texture": {"blur": True, "clamp": False}}),
    ]
    written = []
    for name, img, meta in specs:
        p = dest / name
        img.save(p, "PNG", optimize=True)
        p.with_name(p.name + ".mcmeta").write_text(json.dumps(meta, indent=2) + "\n", encoding="utf-8")
        written.append(p)
    if preview_path is not None:
        render_dark_sky_preview(nebula, giant, rings, preview_path)
    return written


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Generate AAA Sencly skybox & celestial textures.")
    parser.add_argument("--preview", type=Path, default=None, help="Optional path for temporary dark-sky composite preview.")
    args = parser.parse_args()
    files = generate(preview_path=args.preview)
    print(f"Generated {len(files)} AAA sky textures in {OUT}")
    if args.preview:
        print(f"Saved dark-sky composite preview to {args.preview}")
