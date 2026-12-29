"""Generate high-resolution seamless cosmic nebula, swirling ringed gas giant, and planetary ring textures."""
from __future__ import annotations

import json
import math
from pathlib import Path
import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/sencly/textures/sky"


def fbm_periodic(h: int, w: int, octaves: int, seed: int, freq_x: int = 4, freq_y: int = 2) -> np.ndarray:
    """Fast vectorized tileable 2D value-noise FBM (periodic in X so 360-deg sky domes have zero seam)."""
    rng = np.random.default_rng(seed)
    acc = np.zeros((h, w), dtype=np.float32)
    amp = 0.5
    norm = 0.0
    for o in range(octaves):
        gx = freq_x * (1 << o)
        gy = freq_y * (1 << o)
        grid = rng.random((gy + 1, gx), dtype=np.float32)
        ys = np.linspace(0, gy, h, endpoint=False, dtype=np.float32)
        xs = np.linspace(0, gx, w, endpoint=False, dtype=np.float32)
        iy = np.floor(ys).astype(np.int32)
        ix = np.floor(xs).astype(np.int32)
        fy = ys - iy
        fx = xs - ix
        # Smoothstep quintic
        sy = fy * fy * fy * (fy * (fy * 6 - 15) + 10)
        sx = fx * fx * fx * (fx * (fx * 6 - 15) + 10)
        ix1 = (ix + 1) % gx
        iy1 = np.minimum(iy + 1, gy)
        v00 = grid[iy[:, None], ix[None, :]]
        v10 = grid[iy[:, None], ix1[None, :]]
        v01 = grid[iy1[:, None], ix[None, :]]
        v11 = grid[iy1[:, None], ix1[None, :]]
        top = v00 + (v10 - v00) * sx[None, :]
        bot = v01 + (v11 - v01) * sx[None, :]
        acc += (top + (bot - top) * sy[:, None]) * amp
        norm += amp
        amp *= 0.52
    return acc / norm


def make_cosmic_nebula() -> Image.Image:
    """1024x512 seamless deep-space indigo/violet/sapphire nebula sky dome with galactic dust band."""
    w, h = 1024, 512
    u = np.linspace(0.0, 1.0, w, endpoint=False, dtype=np.float32)
    v = np.linspace(0.0, 1.0, h, endpoint=False, dtype=np.float32)
    uu, vv = np.meshgrid(u, v)

    # Tilted galactic plane sinusoidal ridge across the upper dome
    ridge = 0.36 + 0.14 * np.sin(uu * math.tau + 0.8) + 0.04 * np.cos(uu * math.tau * 2.0 - 0.5)
    dist_ridge = np.abs(vv - ridge)
    band = np.exp(-(dist_ridge / 0.22) ** 2)

    # Multi-layered FBM clouds with domain warping
    n1 = fbm_periodic(h, w, 5, seed=104729, freq_x=4, freq_y=2)
    n2 = fbm_periodic(h, w, 5, seed=224737, freq_x=6, freq_y=3)
    n3 = fbm_periodic(h, w, 4, seed=350377, freq_x=10, freq_y=5)
    dust = np.clip((n3 - 0.44) * 2.8, 0.0, 1.0) * band

    # Rich deep-space cosmic palette: vivid violet-indigo nebula + royal sapphire + warm amber-rose galactic dust
    cloud_purple = np.clip((n1 - 0.28) * 2.4, 0.0, 1.0) * (0.42 + 0.58 * band)
    cloud_cyan = np.clip((n2 - 0.36) * 2.6, 0.0, 1.0) * (0.32 + 0.68 * band)
    cloud_warm = np.clip((n1 * n2 - 0.22) * 4.2, 0.0, 1.0) * band

    r = 26.0 * cloud_cyan + 168.0 * cloud_purple + 255.0 * cloud_warm * 0.68
    g = 112.0 * cloud_cyan + 76.0 * cloud_purple + 172.0 * cloud_warm * 0.56
    b = 228.0 * cloud_cyan + 245.0 * cloud_purple + 188.0 * cloud_warm * 0.42

    # Carve dark cosmic dust lanes through the bright galactic ridge for dramatic depth
    absorb = 1.0 - 0.54 * np.clip((dust - 0.30) * 2.4, 0.0, 1.0)
    r *= absorb
    g *= absorb
    b *= absorb

    # Smooth fade near horizon (vv > 0.72) and zenith pole
    horizon_fade = np.clip((0.86 - vv) / 0.26, 0.0, 1.0)
    alpha = np.clip((cloud_purple * 0.68 + cloud_cyan * 0.52 + cloud_warm * 0.46) * 220.0, 0.0, 210.0) * horizon_fade

    # Crisp pinpoint star clusters sparkling inside the nebula
    rng = np.random.default_rng(7919)
    for _ in range(1400):
        sx = int(rng.integers(0, w))
        sy = int(rng.integers(10, int(h * 0.76)))
        prob = 0.25 + 0.75 * float(band[sy, sx])
        if rng.random() > prob:
            continue
        bright = float(rng.uniform(0.55, 1.0)) ** 1.6
        tint = rng.choice(3)
        sr, sg, sb = ((210, 235, 255), (255, 232, 200), (225, 212, 255))[tint]
        r[sy, sx] = min(255.0, r[sy, sx] + sr * bright)
        g[sy, sx] = min(255.0, g[sy, sx] + sg * bright)
        b[sy, sx] = min(255.0, b[sy, sx] + sb * bright)
        alpha[sy, sx] = min(255.0, max(alpha[sy, sx], 230.0 * bright))

    rgba = np.stack(
        [np.clip(r, 0, 255), np.clip(g, 0, 255), np.clip(b, 0, 255), np.clip(alpha, 0, 255)],
        axis=-1,
    ).astype(np.uint8)
    return Image.fromarray(rgba, mode="RGBA")


def make_ringed_giant() -> Image.Image:
    """512x512 swirling sapphire-ice gas giant with Great Storm vortex, Rayleigh limb glow & sunlit terminator."""
    s = 512
    y, x = np.mgrid[0:s, 0:s].astype(np.float32)
    nx = (x - (s - 1) * 0.5) / (s * 0.43)
    ny = (y - (s - 1) * 0.5) / (s * 0.43)
    r2 = nx * nx + ny * ny
    r = np.sqrt(np.maximum(r2, 1e-8))
    inside = r <= 1.0

    nz = np.sqrt(np.maximum(0.0, 1.0 - np.minimum(r2, 1.0)))
    # Sphere coordinates tilted 16 deg for dynamic perspective
    tilt = math.radians(16.0)
    ct, st = math.cos(tilt), math.sin(tilt)
    rx = nx * ct - ny * st
    ry = nx * st + ny * ct
    rz = nz

    lat = np.arcsin(np.clip(ry, -1.0, 1.0))  # -pi/2..pi/2
    lon = np.arctan2(rx, rz)

    # Procedural turbulence noise for zonal jet bands
    n_large = fbm_periodic(s, s, 5, seed=99371, freq_x=4, freq_y=4)
    n_fine = fbm_periodic(s, s, 5, seed=55921, freq_x=10, freq_y=10)
    # Sample noise in sphere-mapped coordinates
    su = ((lon / math.tau + 0.5) % 1.0 * (s - 1)).astype(np.int32)
    sv = ((lat / math.pi + 0.5) * (s - 1)).astype(np.int32)
    turb = (n_large[sv, su] - 0.5) * 0.24 + (n_fine[sv, su] - 0.5) * 0.09

    # Great Anticyclone storm eye (offset to upper-right hemisphere like an authentic ice giant)
    eye_lat, eye_lon = -0.18, 0.36
    dlat = (lat - eye_lat) / 0.14
    dlon = (lon - eye_lon) / 0.24
    ed2 = dlat * dlat + dlon * dlon
    swirl_angle = np.exp(-ed2 * 1.6) * 2.2
    lat_swirled = lat + turb + 0.11 * np.sin(swirl_angle) * np.exp(-ed2 * 0.9)

    # Zonal cloud bands (rich Neptune/ice-giant sapphire, teal, silver-cream & deep cobalt troughs)
    b1 = 0.5 + 0.5 * np.sin(lat_swirled * 14.0 + turb * 8.0)
    b2 = 0.5 + 0.5 * np.cos(lat_swirled * 27.0 - turb * 12.0)
    b3 = np.clip(0.5 + 0.5 * np.sin(lat_swirled * 6.5 + 0.7), 0.0, 1.0)
    wisp = np.clip((n_fine[sv, su] - 0.42) * 2.5, 0.0, 1.0) * (0.4 + 0.6 * b2)

    # Base ice-giant albedo
    ar = 28.0 + 48.0 * b3 + 108.0 * b1 * b2 + 78.0 * wisp
    ag = 78.0 + 72.0 * b3 + 96.0 * b1 * 0.85 + 62.0 * wisp
    ab = 132.0 + 68.0 * b3 + 64.0 * b1 * 0.75 + 42.0 * wisp

    # Dark cobalt-teal storm eye vortex with pale icy rim
    eye_core = np.exp(-ed2 * 3.5)
    eye_rim = np.exp(-((np.sqrt(ed2) - 0.82) / 0.28) ** 2) * 0.65
    ar = ar * (1.0 - 0.68 * eye_core) + 195.0 * eye_rim * 0.35
    ag = ag * (1.0 - 0.58 * eye_core) + 230.0 * eye_rim * 0.42
    ab = ab * (1.0 - 0.35 * eye_core) + 255.0 * eye_rim * 0.45

    # Realistic directional solar lighting (sun from upper-right-front) + soft terminator + ambient night scatter
    lx, ly, lz = 0.58, -0.34, 0.74
    ndotl = nx * lx + ny * ly + nz * lz
    diffuse = np.clip((ndotl + 0.14) / 1.14, 0.0, 1.0) ** 0.88
    ambient = 0.075
    shade = ambient + (1.0 - ambient) * diffuse

    # Rayleigh atmospheric Fresnel limb glow on sunlit hemisphere
    fresnel = np.power(np.clip(1.0 - nz, 0.0, 1.0), 2.8)
    sun_limb = np.clip(ndotl + 0.35, 0.0, 1.0)
    rim_strength = fresnel * sun_limb

    pr = ar * shade + 115.0 * rim_strength
    pg = ag * shade + 215.0 * rim_strength
    pb = ab * shade + 255.0 * rim_strength

    # Outer atmospheric halo just beyond radius 1.0 (smooth Rayleigh glow)
    halo = np.exp(-np.maximum(0.0, r - 0.985) / 0.048) * np.clip(ndotl + 0.45, 0.12, 1.0) * 0.62
    edge_aa = np.clip((1.005 - r) / 0.014, 0.0, 1.0)

    out_r = np.where(inside, pr, 110.0)
    out_g = np.where(inside, pg, 205.0)
    out_b = np.where(inside, pb, 255.0)
    out_a = np.where(inside, np.maximum(edge_aa, halo) * 255.0, np.where(r < 1.16, halo * 215.0, 0.0))

    rgba = np.stack(
        [np.clip(out_r, 0, 255), np.clip(out_g, 0, 255), np.clip(out_b, 0, 255), np.clip(out_a, 0, 255)],
        axis=-1,
    ).astype(np.uint8)
    return Image.fromarray(rgba, mode="RGBA")


def make_giant_rings() -> Image.Image:
    """512x512 concentric translucent multi-band planetary ring disc (inner C, bright B, Cassini gap, outer A)."""
    s = 512
    y, x = np.mgrid[0:s, 0:s].astype(np.float32)
    nx = (x - (s - 1) * 0.5) / (s * 0.48)
    ny = (y - (s - 1) * 0.5) / (s * 0.48)
    r = np.sqrt(nx * nx + ny * ny)

    # Ring radial band structure (0.46 = inner C edge, 1.0 = outer A edge)
    alpha = np.zeros_like(r)
    cr = np.full_like(r, 215.0)
    cg = np.full_like(r, 224.0)
    cb = np.full_like(r, 236.0)

    # Fine radial ringlets
    ringlets = 0.78 + 0.22 * np.sin(r * 165.0) * np.cos(r * 73.0 + 0.9)
    fine = 0.88 + 0.12 * np.sin(r * 340.0)

    # Inner dusty C-ring (0.48 .. 0.58)
    c_mask = (r >= 0.48) & (r < 0.58)
    alpha = np.where(c_mask, 0.26 * ringlets * np.clip((r - 0.48) / 0.03, 0, 1), alpha)
    cr = np.where(c_mask, 165.0, cr)
    cg = np.where(c_mask, 178.0, cg)
    cb = np.where(c_mask, 198.0, cb)

    # Bright silver-ice & warm-cream B-ring (0.585 .. 0.775)
    b_mask = (r >= 0.585) & (r < 0.775)
    b_prof = np.maximum(0.0, np.sin(((r - 0.585) / 0.19) * math.pi)) ** 0.35
    alpha = np.where(b_mask, (0.52 + 0.36 * b_prof) * ringlets * fine, alpha)
    warm = 0.5 + 0.5 * np.sin(r * 62.0)
    cr = np.where(b_mask, 218.0 + 28.0 * warm, cr)
    cg = np.where(b_mask, 226.0 + 18.0 * warm, cg)
    cb = np.where(b_mask, 240.0 + 8.0 * (1.0 - warm), cb)

    # Cassini Division (0.775 .. 0.818) -> near-empty crisp dark gap
    cassini = (r >= 0.775) & (r < 0.818)
    alpha = np.where(cassini, 0.045, alpha)

    # Outer pale-cyan A-ring (0.818 .. 0.965) with Encke gap at 0.915..0.927
    a_mask = (r >= 0.818) & (r < 0.965)
    encke = (r >= 0.915) & (r < 0.927)
    a_edge = np.clip((0.965 - r) / 0.025, 0, 1) * np.clip((r - 0.818) / 0.015, 0, 1)
    alpha = np.where(a_mask, 0.62 * a_edge * ringlets * fine, alpha)
    alpha = np.where(encke, 0.05, alpha)
    cr = np.where(a_mask, 192.0, cr)
    cg = np.where(a_mask, 218.0, cg)
    cb = np.where(a_mask, 244.0, cb)

    # Subtle outer F-ring filament at 0.985
    f_ring = np.exp(-((r - 0.984) / 0.006) ** 2) * 0.42
    alpha = np.maximum(alpha, f_ring)

    # Planet shadow cast onto the far-left night sector of the ring
    # Light comes from (+0.58, -0.34); shadow stretches toward (-0.58, +0.34)
    lx, ly = 0.58, -0.34
    along = nx * (-lx) + ny * (-ly)
    perp = np.abs(nx * (-ly) - ny * (-lx))
    in_shadow = (along > 0.15) & (perp < 0.41)
    shadow_soft = np.clip((0.42 - perp) / 0.06, 0.0, 1.0) * np.clip((along - 0.12) / 0.12, 0.0, 1.0)
    lit = 1.0 - 0.82 * shadow_soft

    rgba = np.stack(
        [
            np.clip(cr * lit, 0, 255),
            np.clip(cg * lit, 0, 255),
            np.clip(cb * lit, 0, 255),
            np.clip(alpha * 255.0, 0, 255),
        ],
        axis=-1,
    ).astype(np.uint8)
    return Image.fromarray(rgba, mode="RGBA")


def generate(dest: Path = OUT) -> list[Path]:
    dest.mkdir(parents=True, exist_ok=True)
    specs = [
        ("cosmic_nebula.png", make_cosmic_nebula(), {"texture": {"blur": True, "clamp": False}}),
        ("ringed_giant.png", make_ringed_giant(), {"texture": {"blur": True, "clamp": True}}),
        ("giant_rings.png", make_giant_rings(), {"texture": {"blur": True, "clamp": True}}),
    ]
    written = []
    for name, img, meta in specs:
        p = dest / name
        img.save(p, "PNG", optimize=True)
        p.with_name(p.name + ".mcmeta").write_text(json.dumps(meta, indent=2) + "\n", encoding="utf-8")
        written.append(p)
    return written


if __name__ == "__main__":
    files = generate()
    print(f"Generated {len(files)} high-res sky textures in {OUT}")
