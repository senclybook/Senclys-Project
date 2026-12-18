# -*- coding: utf-8 -*-
"""Generate formed-state controller textures, models and blockstates (GTNH-style formed visual change)."""
import json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/sencly"
TEX = ASSETS / "textures/block"
MODELS = ASSETS / "models/block"
BLOCKSTATES = ASSETS / "blockstates"

ACCEPTS = {
    "chemical": (80, 255, 200),
    "planetary": (255, 196, 84),
    "interstellar": (255, 214, 120),
    "rail": (120, 220, 255),
    "receiver": (170, 235, 255),
    "silo": (190, 150, 255),
    "matrix": (110, 235, 255),
}


def scale(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


def mix(a, b, t):
    return tuple(int(a[i] * (1 - t) + b[i] * t) for i in range(3))


def formed_texture(src, dst, accent):
    im = Image.open(TEX / src).convert("RGB")
    w, h = im.size
    px = im.load()
    # 1) energised base: lift brightness & pull gently toward the family accent
    for y in range(h):
        for x in range(w):
            r, g, b = px[x, y]
            c = scale((r, g, b), 1.18)
            c = mix(c, accent, 0.10)
            px[x, y] = c
    # 2) glowing outer trim (2px frame with dark outline outside)
    dark = scale(accent, 0.30)
    for i in range(w):
        for t in (0, 1, h - 2, h - 1):
            px[i, t] = dark if t in (0, h - 1) else accent
        for t in (0, 1):
            px[t, i] = scale(accent, 0.80)
            px[w - 1 - t, i] = scale(accent, 0.80)
    # 3) central reactor core: dark frame, bright inner cells, white-hot center cross
    x0, x1 = w // 2 - 5, w // 2 + 4
    y0, y1 = h // 2 - 5, h // 2 + 4
    rim = scale(accent, 0.22)
    glow = mix(accent, (255, 255, 255), 0.25)
    hot = (240, 255, 255)
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            edge = x in (x0, x1) or y in (y0, y1)
            inner = x in (x0 + 2, x1 - 2) or y in (y0 + 2, y1 - 2)
            px[x, y] = rim if edge else (hot if inner else glow)
    # 4) corner status lamps
    for cx, cy in ((4, 4), (w - 5, 4), (4, h - 5), (w - 5, h - 5)):
        px[cx, cy] = hot
        px[cx + 1, cy] = accent
        px[cx, cy + 1] = accent
    im.save(TEX / dst)


def write_json(path, obj):
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def model_formed(name, front, side, top, bottom):
    write_json(MODELS / f"{name}_formed.json", {
        "parent": "minecraft:block/orientable_with_bottom",
        "textures": {"front": f"sencly:block/{front}", "side": f"sencly:block/{side}",
                     "top": f"sencly:block/{top}", "bottom": f"sencly:block/{bottom}"},
    })


def blockstate_formed(name, base_model=None):
    base_model = base_model or name
    variants = {}
    for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for formed in ("false", "true"):
            entry = {"model": f"sencly:block/{base_model}{'_formed' if formed == 'true' else ''}"}
            if y:
                entry["y"] = y
            variants[f"facing={facing},formed={formed}"] = entry
    write_json(BLOCKSTATES / f"{name}.json", {"variants": variants})


def main():
    specs = [
        # name, front src, front dst, accent key, side, top, bottom
        ("chemical_reactor", "chemical_reactor.png", "chemical_reactor_formed.png", "chemical", "chem_casing", "chemical_reactor_top", "power_base"),
        ("planetary_tower", "planetary_tower_front.png", "planetary_tower_front_formed.png", "planetary", "logistics_casing", "logistics_tower_top", "logistics_casing"),
        ("interstellar_tower", "interstellar_tower_front.png", "interstellar_tower_front_formed.png", "interstellar", "logistics_casing", "logistics_tower_top", "logistics_casing"),
        ("rail_ejector", "rail_ejector_front.png", "rail_ejector_front_formed.png", "rail", "dyson_casing", "dyson_top", "dyson_casing"),
        ("ray_receiver", "ray_receiver_front.png", "ray_receiver_front_formed.png", "receiver", "dyson_casing", "dyson_top", "dyson_casing"),
        ("vertical_silo", "vertical_silo_front.png", "vertical_silo_front_formed.png", "silo", "dyson_casing", "dyson_top", "dyson_casing"),
    ]
    for name, src, dst, accent_key, side, top, bottom in specs:
        formed_texture(src, dst, ACCEPTS[accent_key])
        model_formed(name, dst[:-4], side, top, bottom)
        blockstate_formed(name)
    # Matrix Lab: cube_bottom_top with formed side/top variants
    formed_texture("matrix_lab.png", "matrix_lab_formed_side.png", ACCEPTS["matrix"])
    formed_texture("matrix_lab_top.png", "matrix_lab_formed_top.png", ACCEPTS["matrix"])
    write_json(MODELS / "matrix_lab_formed.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {"top": "sencly:block/matrix_lab_formed_top", "side": "sencly:block/matrix_lab_formed_side",
                     "bottom": "minecraft:block/smooth_stone"},
    })
    write_json(BLOCKSTATES / "matrix_lab.json", {
        "multipart": [
            {"when": {"formed": "false"}, "apply": {"model": "sencly:block/matrix_lab"}},
            {"when": {"formed": "true"}, "apply": {"model": "sencly:block/matrix_lab_formed"}},
            {"when": {"working": "true"}, "apply": {"model": "sencly:block/matrix_lab_working"}},
        ]
    })
    print("formed variants generated")


if __name__ == "__main__":
    main()
