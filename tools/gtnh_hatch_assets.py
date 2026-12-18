"""Generate assets, recipes and localisation for the tiered multiblock energy hatches.

Run from the repo root: python -B tools/gtnh_hatch_assets.py
Creates energy_hatch_mv / _hv / _ev block textures (32x32 GTNH pixel art), models,
blockstates, loot tables, pickaxe tag entries, research-gated upgrade recipes and
zh_cn/en_us lang keys. Existing energy_hatch (MK.I) asset files are kept intact.
"""
from __future__ import annotations

import json
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/sencly"
TEX = ASSETS / "textures/block"
RECIPE = ROOT / "src/main/resources/data/sencly/recipe"
LOOT = ROOT / "src/main/resources/data/sencly/loot_table/blocks"
PICKAXE = ROOT / "src/main/resources/data/minecraft/tags/block/mineable/pickaxe.json"
LANG = ASSETS / "lang"

TIERS = {
    "mv": dict(core=(214, 92, 62), light_core=(255, 170, 120), glow=(255, 226, 196), frame=(118, 70, 58)),
    "hv": dict(core=(224, 168, 48), light_core=(255, 228, 128), glow=(255, 248, 214), frame=(126, 104, 52)),
    "ev": dict(core=(166, 104, 232), light_core=(222, 170, 255), glow=(246, 228, 255), frame=(92, 66, 134)),
}


def draw_hatch(path: Path, pal: dict):
    im = Image.new("RGB", (32, 32), (20, 25, 29))
    d = ImageDraw.Draw(im)
    K, S, D, M, L, W = (20, 25, 29), (42, 51, 59), (72, 86, 95), (111, 129, 139), (170, 184, 188), (230, 239, 233)

    def rim(x, y, w, h, top, mid, bot):
        d.rectangle([x, y, x + w - 1, y + h - 1], fill=bot)
        d.rectangle([x, y, x + w - 2, y + h - 2], fill=top)
        d.rectangle([x + 1, y + 1, x + w - 3, y + h - 3], fill=mid)

    # brushed steel casing
    rim(0, 0, 32, 32, L, M, S)
    rim(2, 2, 28, 28, D, M, L)
    for y in range(4, 28, 3):
        d.line([3, y, 28, y], fill=(104, 121, 130) if y % 2 == 0 else (92, 108, 117))
    # corner bolts
    for x, y in ((2, 2), (27, 2), (2, 27), (27, 27)):
        d.rectangle([x, y, x + 2, y + 2], fill=S)
        d.rectangle([x, y, x + 1, y + 1], fill=D)
        d.point((x, y), fill=L)
    # dark recessed bezel + tier-coloured copper-ish frame
    rim(5, 5, 22, 22, K, S, L)
    rim(6, 6, 20, 20, pal["light_core"], pal["core"], pal["frame"])
    rim(8, 8, 16, 16, K, S, pal["core"])
    # inner glowing field
    d.rectangle([10, 10, 21, 21], fill=(14, 20, 26))
    d.rectangle([11, 11, 20, 20], fill=tuple(int(c * 0.38) for c in pal["core"]))
    # energy bolt / diamond emblem
    cx = 16
    for i, (w, col) in enumerate(((1, pal["glow"]), (2, pal["light_core"]), (4, pal["core"]), (2, pal["light_core"]), (1, pal["glow"]))):
        y = 11 + i * 2
        d.rectangle([cx - w, y, cx + w - 1, y + 1], fill=col)
    # side contact bars + top status LEDs
    d.rectangle([9, 15, 10, 16], fill=pal["light_core"]); d.rectangle([21, 15, 22, 16], fill=pal["light_core"])
    for x in (12, 16, 20):
        d.point((x, 7), fill=pal["glow"] if x == 16 else pal["core"])
    d.point((14, 24), fill=pal["glow"]); d.point((17, 24), fill=pal["core"])
    im.save(path)


def main():
    TEX.mkdir(parents=True, exist_ok=True)
    for suffix, pal in TIERS.items():
        name = f"energy_hatch_{suffix}"
        draw_hatch(TEX / f"{name}.png", pal)
        # blockstate + block model + item model
        (ASSETS / "blockstates" / f"{name}.json").write_text(json.dumps(
            {"variants": {"": {"model": f"sencly:block/{name}"}}}, indent=2) + "\n", encoding="utf-8")
        (ASSETS / "models/block" / f"{name}.json").write_text(json.dumps(
            {"parent": "minecraft:block/cube_all", "textures": {"all": f"sencly:block/{name}"}}, indent=2) + "\n", encoding="utf-8")
        (ASSETS / "models/item" / f"{name}.json").write_text(json.dumps(
            {"parent": f"sencly:block/{name}"}, indent=2) + "\n", encoding="utf-8")
        # loot table
        loot = {
            "type": "minecraft:block",
            "pools": [{
                "rolls": 1,
                "entries": [{"type": "minecraft:item", "name": f"sencly:{name}"}],
                "conditions": [{"condition": "minecraft:survives_explosion"}],
            }],
        }
        (LOOT / f"{name}.json").write_text(json.dumps(loot, indent=2) + "\n", encoding="utf-8")

    pick = json.loads(PICKAXE.read_text(encoding="utf-8"))
    for suffix in TIERS:
        iid = f"sencly:energy_hatch_{suffix}"
        if iid not in pick["values"]:
            # keep energy_hatch variants grouped right after the base hatch
            idx = pick["values"].index("sencly:energy_hatch") + 1
            pick["values"].insert(idx, iid)
    PICKAXE.write_text(json.dumps(pick, indent=2) + "\n", encoding="utf-8")

    # upgrade recipes: previous hatch + tier hull + tier cable + tier circuit
    gates = {"mv": "energy", "hv": "structure", "ev": "planetary_logistics"}
    prev = {"mv": "sencly:energy_hatch", "hv": "sencly:energy_hatch_mv", "ev": "sencly:energy_hatch_hv"}
    for suffix in TIERS:
        rid = f"energy_hatch_{suffix}"
        d = {
            "type": "sencly:research_shaped",
            "requires": gates[suffix],
            "category": "redstone",
            "pattern": [" B ", "CHC", " A "],
            "key": {
                "A": {"item": f"sencly:hull_{suffix}"},
                "B": {"item": f"sencly:cable_{suffix}"},
                "C": {"item": f"sencly:circuit_{suffix}"},
                "H": {"item": prev[suffix]},
            },
            "result": {"id": f"sencly:{rid}", "count": 1},
        }
        (RECIPE / f"{rid}.json").write_text(json.dumps(d, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    zh = {
        "block.sencly.energy_hatch": "多方块能源仓 Mk.I（LV）",
        "tip.sencly.energy_hatch": "可替换大型多方块底层的任意机械方块，接入动力电缆或架空电线杆为主控供电。",
        "tip.sencly.energy_hatch.2": "内置 64,000 FE 缓存，单仓输入最高 1,000 FE/t。进阶版可由本仓升级，不必拆塔。",
        "block.sencly.energy_hatch_mv": "多方块能源仓 Mk.II（MV）",
        "tip.sencly.energy_hatch_mv": "MV 级能源仓：MV 机壳 + 退火铜线缆 + 高级电路板 + 原 MK.I 能源仓升级。",
        "tip.sencly.energy_hatch_mv.2": "内置 256,000 FE 缓存，单仓最高 4,000 FE/t；替换底层任意机壳即可原位换仓。",
        "block.sencly.energy_hatch_hv": "多方块能源仓 Mk.III（HV）",
        "tip.sencly.energy_hatch_hv": "HV 级能源仓：HV 机壳 + 金线缆 + 处理电路板 + 原 MK.II 能源仓升级。",
        "tip.sencly.energy_hatch_hv.2": "内置 1,024,000 FE 缓存，单仓最高 16,000 FE/t；给化工厂与戴森设备准备的工业级仓室。",
        "block.sencly.energy_hatch_ev": "多方块能源仓 Mk.IV（EV）",
        "tip.sencly.energy_hatch_ev": "EV 级能源仓：EV 机壳 + 钛线缆 + 纳米电路 + 原 MK.III 能源仓升级。",
        "tip.sencly.energy_hatch_ev.2": "内置 4,096,000 FE 缓存，单仓最高 64,000 FE/t；一颗就够喂饱戴森射线接收站。",
    }
    en = {
        "block.sencly.energy_hatch": "Multiblock Energy Hatch Mk.I (LV)",
        "tip.sencly.energy_hatch": "Replaces any base-layer casing on a multiblock to feed FE from cables or overhead poles.",
        "tip.sencly.energy_hatch.2": "64,000 FE buffer, up to 1,000 FE/t. Upgrade it in place instead of rebuilding the tower.",
        "block.sencly.energy_hatch_mv": "Multiblock Energy Hatch Mk.II (MV)",
        "tip.sencly.energy_hatch_mv": "MV hatch: MV hull + annealed copper cable + advanced circuit + previous MK.I hatch.",
        "tip.sencly.energy_hatch_mv.2": "256,000 FE buffer, up to 4,000 FE/t; swaps into any base-layer casing slot.",
        "block.sencly.energy_hatch_hv": "Multiblock Energy Hatch Mk.III (HV)",
        "tip.sencly.energy_hatch_hv": "HV hatch: HV hull + gold cable + processor circuit + previous MK.II hatch.",
        "tip.sencly.energy_hatch_hv.2": "1,024,000 FE buffer, up to 16,000 FE/t for chemical works and Dyson equipment.",
        "block.sencly.energy_hatch_ev": "Multiblock Energy Hatch Mk.IV (EV)",
        "tip.sencly.energy_hatch_ev": "EV hatch: EV hull + titanium cable + nano circuit + previous MK.III hatch.",
        "tip.sencly.energy_hatch_ev.2": "4,096,000 FE buffer, up to 64,000 FE/t; one hatch feeds a whole Dyson ray receiver.",
    }
    for fname, extra in (("zh_cn.json", zh), ("en_us.json", en)):
        path = LANG / fname
        data = json.loads(path.read_text(encoding="utf-8"))
        data.update(extra)
        path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("gtnh_hatch_assets: wrote 3 hatch tiers, recipes, loot, models, lang")


if __name__ == "__main__":
    main()
