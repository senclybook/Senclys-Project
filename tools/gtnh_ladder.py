"""Generate the Sencly matrix-industrial component/material ladder (items, recipes, models, lang, 32x32 art).

Run from the repository root:
    python -B tools/gtnh_ladder.py          # Java registration + recipes + models + lang
    python -B tools/gtnh_ladder.py --art    # also redraw the 32x32 Sencly item textures

Design notes:
- Every tier is (mat, cable, control). Component recipes share one shape per family and swap
  materials by tier, exactly like Sencly electric motors / pumps / pistons / conveyors / robot arms.
- Existing early-game items (motor, coil, machine_frame, circuit, processor) are not renamed:
  they stay the Steam/early-Electromagnetic-tier legacy chain, while this file adds the Energy-tier..Universe-tier ladder.
- The script is idempotent and only owns the ids listed below; existing lang keys are preserved.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RECIPE_DIR = ROOT / "src/main/resources/data/sencly/recipe"
ITEM_MODEL_DIR = ROOT / "src/main/resources/assets/sencly/models/item"
ITEM_TEX_DIR = ROOT / "src/main/resources/assets/sencly/textures/item"
LANG_DIR = ROOT / "src/main/resources/assets/sencly/lang"
JAVA_OUT = ROOT / "src/main/java/plan/sencly/GtnhParts.java"

TIERS = [
    dict(key="lv", zh="电磁阶", en_tier="Electromagnetic-tier", mat="oritech:steel_ingot", mat_zh="钢锭", mat_en="Steel Ingot", gate=None,
         cable_zh="铜线", control_zh="基础电路板", cable_en="Copper Wire", control_en="Basic Circuit", mat_short="钢", cable_key="copper_wire", control_key=None),
    dict(key="mv", zh="能量阶", en_tier="Energy-tier", mat="oritech:electrum_ingot", mat_zh="琥珀金锭", mat_en="Electrum Ingot", gate="energy",
         cable_zh="退火铜线缆", control_zh="高级电路板", cable_en="Annealed Copper Cable", control_en="Advanced Circuit (Energy-tier)", mat_short="琥珀金", cable_key="cable_mv", control_key="circuit_mv"),
    dict(key="hv", zh="结构阶", en_tier="Structure-tier", mat="sencly:structure_substrate", mat_zh="晶构基片", mat_en="Structure Substrate", gate="structure",
         cable_zh="金线缆", control_zh="处理电路板", cable_en="Gold Cable", control_en="Processor Circuit (Structure-tier)", mat_short="晶构", cable_key="cable_hv", control_key="circuit_hv"),
    dict(key="ev", zh="信息阶", en_tier="Information-tier", mat="sencly_stellaris:titanium_alloy", mat_zh="钛合金板", mat_en="Titanium Alloy", gate="planetary_logistics",
         cable_zh="钛线缆", control_zh="纳米电路", cable_en="Titanium Cable", control_en="Nano Circuit (Information-tier)", mat_short="钛合金", cable_key="cable_ev", control_key="circuit_ev"),
    dict(key="iv", zh="引力阶", en_tier="Gravity-tier", mat="sencly:crystal_lattice", mat_zh="光晶格", mat_en="Crystal Lattice", gate="gravity_matrix",
         cable_zh="超导线缆", control_zh="量子电路", cable_en="Superconducting Cable", control_en="Quantum Circuit (Gravity-tier)", mat_short="光晶格", cable_key="cable_iv", control_key="circuit_iv"),
    dict(key="luv", zh="宇宙阶", en_tier="Universe-tier", mat="sencly:carbon_nanotube", mat_zh="碳纳米管", mat_en="Carbon Nanotube", gate="dyson_swarm",
         cable_zh="超导总线缆", control_zh="晶体电路", cable_en="Universe-tier Superconducting Bus", control_en="Crystal Circuit (Universe-tier)", mat_short="碳纳米管", cable_key="cable_luv", control_key="circuit_luv"),
]

# id -> (zh name, en name, zh tip 1, zh tip 2, en tip 1, en tip 2)
ITEMS: dict[str, tuple[str, str, str, str, str, str]] = {}

# ---------------------------------------------------------------- cables
CABLES = [
    dict(id="cable_mv", zh="退火铜线缆", en="Annealed Copper Cable", gate="energy",
         pattern=[" W ", "WGW", " W "], keys={"W": "sencly:copper_wire", "G": "minecraft:gold_ingot"}, count=4,
         tip1="4 根铜线在芯线上绞合退火，得到能量阶级导线。", tip2="用于高级电路板、能量阶电动部件与磁线圈之后的布线。",
         en1="Four copper wires twisted around a core: the Energy-tier-grade conductor.", en2="Used by Energy-tier circuits, motors and pumps."),
    dict(id="cable_hv", zh="金线缆", en="Gold Cable", gate="structure",
         pattern=[" C ", "CEC", " C "], keys={"C": "sencly:cable_mv", "E": "oritech:electrum_ingot"}, count=4,
         tip1="4 根退火铜线缆外镀琥珀金，耐压提升到结构阶。", tip2="用于处理电路板与结构阶级部件。",
         en1="Annealed copper cables sleeved in electrum for Structure-tier service.", en2="Used by processor circuits and Structure-tier components."),
    dict(id="cable_ev", zh="钛线缆", en="Titanium Cable", gate="planetary_logistics",
         pattern=[" C ", "CTC", " C "], keys={"C": "sencly:cable_hv", "T": "sencly_stellaris:titanium_ingot"}, count=4,
         tip1="金线缆外加异星钛铠装，可承载信息阶级功率。", tip2="用于纳米电路与信息阶级部件。",
         en1="Gold cable armored with off-world titanium for Information-tier power.", en2="Used by nano circuits and Information-tier components."),
    dict(id="cable_iv", zh="超导线缆", en="Superconducting Cable", gate="gravity_matrix",
         pattern=[" C ", "CGC", " C "], keys={"C": "sencly:cable_ev", "G": "sencly:graphene"}, count=4,
         tip1="钛线缆外覆石墨烯超导层，进入引力阶时代。", tip2="用于量子电路与引力阶级部件。",
         en1="Titanium cable clad in a graphene superconducting layer.", en2="Used by quantum circuits and Gravity-tier components."),
    dict(id="cable_luv", zh="超导总线缆", en="Universe-tier Superconducting Bus", gate="dyson_swarm",
         pattern=[" C ", "CNC", " C "], keys={"C": "sencly:cable_iv", "N": "sencly:carbon_nanotube"}, count=4,
         tip1="碳纳米管编织的超导总线，戴森工程专用。", tip2="用于晶体电路、宇宙阶级部件与戴森巨构。",
         en1="A carbon-nanotube superconducting bus for Dyson engineering.", en2="Used by crystal circuits and Universe-tier components."),
]

# ---------------------------------------------------------------- circuits
CIRCUITS = [
    dict(id="circuit_mv", zh="高级电路板（能量阶）", en="Advanced Circuit (Energy-tier)", gate="energy",
         pattern=["EWE", "WCW", "EWE"], keys={"E": "oritech:electrum_ingot", "W": "sencly:copper_wire", "C": "sencly:circuit"}, count=2,
         tip1="在基础电路板外压合铜线与琥珀金引脚，一次 2 块。", tip2="能量阶电动部件的控制核心，也是能量矩阵之后的电子基础。",
         en1="Presses electrum pins and copper wire onto basic circuits, 2 at a time.", en2="Control core of Energy-tier components."),
    dict(id="circuit_hv", zh="处理电路板（结构阶）", en="Processor Circuit (Structure-tier)", gate="structure",
         pattern=["EME", "MPM", "EME"], keys={"E": "oritech:electrum_ingot", "M": "sencly:circuit_mv", "P": "sencly:processor"}, count=2,
         tip1="把两块高级电路板与处理器叠进琥珀金载板，一次 2 块。", tip2="结构阶电动部件、化工厂主控与金线缆设备的控制核心。",
         en1="Stacks two advanced circuits and a processor onto an electrum carrier.", en2="Control core of Structure-tier machines."),
    dict(id="circuit_ev", zh="纳米电路（信息阶）", en="Nano Circuit (Information-tier)", gate="planetary_logistics",
         pattern=["TMT", "MHM", "TMT"], keys={"T": "sencly_stellaris:titanium_ingot", "M": "sencly:micro_crystal", "H": "sencly:circuit_hv"}, count=2,
         tip1="钛基板集成四块微晶与处理电路板，一次 2 块。", tip2="信息阶电动部件、物流塔与信息矩阵时代的中枢。",
         en1="A titanium board carrying four micro crystals and a processor circuit.", en2="Backbone of Information-tier components and logistics towers."),
    dict(id="circuit_iv", zh="量子电路（引力阶）", en="Quantum Circuit (Gravity-tier)", gate="gravity_matrix",
         pattern=["GMG", "MQM", "GMG"], keys={"G": "sencly:graphene", "M": "sencly:circuit_ev", "Q": "sencly:crystal_lattice"}, count=2,
         tip1="石墨烯载板 + 纳米电路 + 光晶格谐振腔，一次 2 块。", tip2="引力阶电动部件与戴森工程控制核心。",
         en1="Graphene carrier, nano circuits and a crystal lattice resonator.", en2="Control core of Gravity-tier components and Dyson works."),
    dict(id="circuit_luv", zh="晶体电路（宇宙阶）", en="Crystal Circuit (Universe-tier)", gate="dyson_swarm",
         pattern=["LCL", "CNC", "LCL"], keys={"L": "sencly:crystal_lattice", "C": "sencly:circuit_iv", "N": "sencly:carbon_nanotube"}, count=2,
         tip1="两块光晶格夹住量子电路，并用碳纳米管桥接，一次 2 块。", tip2="宇宙阶部件、戴森巨构与反物质产线的控制核心。",
         en1="Two crystal lattices sandwiching quantum circuits bridged by nanotubes.", en2="Control core of Universe-tier parts and antimatter works."),
]

# ---------------------------------------------------------------- hulls
HULLS = [
    dict(id="hull_mv", zh="能量阶机器外壳", en="Energy-tier Machine Hull", gate="energy",
         pattern=[" S ", "SFS", " S "], keys={"S": "oritech:steel_ingot", "F": "sencly:machine_frame"}, count=2,
         tip1="钢锭包覆标准机架，一次 2 个。", tip2="替代基础机架，用于能量矩阵之后的机器与高级多方块。",
         en1="Steel ingots around a standard frame, 2 at a time.", en2="Replaces basic frames in Energy-tier machines."),
    dict(id="hull_hv", zh="结构阶机器外壳", en="Structure-tier Machine Hull", gate="structure",
         pattern=[" S ", "SHS", " S "], keys={"S": "oritech:electrum_ingot", "H": "sencly:hull_mv"}, count=2,
         tip1="琥珀金包覆能量阶机壳，一次 2 个。", tip2="化工塔主控、能量枢纽与结构阶设备的结构底座。",
         en1="Electrum around an Energy-tier hull, 2 at a time.", en2="Structural base for Structure-tier machines."),
    dict(id="hull_ev", zh="信息阶机器外壳", en="Information-tier Machine Hull", gate="planetary_logistics",
         pattern=[" T ", "THT", " T "], keys={"T": "sencly_stellaris:titanium_ingot", "H": "sencly:hull_hv"}, count=2,
         tip1="异星钛锭包覆结构阶机壳，一次 2 个。", tip2="物流塔与信息阶设备的承力外壳。",
         en1="Off-world titanium around an Structure-tier hull, 2 at a time.", en2="Load-bearing shell for logistics towers."),
    dict(id="hull_iv", zh="引力阶机器外壳", en="Gravity-tier Machine Hull", gate="gravity_matrix",
         pattern=[" C ", "CHC", " C "], keys={"C": "sencly:crystal_lattice", "H": "sencly:hull_ev"}, count=2,
         tip1="光晶格包覆信息阶机壳，一次 2 个。", tip2="引力阶设备与戴森设备的结构底座。",
         en1="Crystal lattice around an Information-tier hull, 2 at a time.", en2="Structural base for Gravity-tier and Dyson equipment."),
    dict(id="hull_luv", zh="宇宙阶机器外壳", en="Universe-tier Machine Hull", gate="dyson_swarm",
         pattern=[" G ", "GHG", " G "], keys={"G": "sencly:carbon_nanotube", "H": "sencly:hull_iv"}, count=2,
         tip1="碳纳米管编织包覆引力阶机壳，一次 2 个。", tip2="人造恒星核心与终极机器的外壳。",
         en1="Carbon nanotube weave around an Gravity-tier hull, 2 at a time.", en2="Shell of the Artificial Star core."),
]

# ---------------------------------------------------------------- components
COMPONENTS = [
    dict(key="motor", zh="电动机", en="Electric Motor", pattern=[" A ", "ABA", " C "],
         use_zh="用于驱动装配台、化工厂、物流塔与各级多方块主控。", use_en="Drives assemblers, chemical works and multiblock controllers."),
    dict(key="pump", zh="电动泵", en="Electric Pump", pattern=[" A ", "ACA", " B "],
         use_zh="用于流体仓、化工厂盘管与冷却回路。", use_en="Moves fluids through chemical works and cooling loops."),
    dict(key="piston", zh="电动活塞", en="Electric Piston", pattern=["AAA", " B ", " C "],
         use_zh="用于机械臂和需要直线挤压的加工设备。", use_en="Moves robot arms and presses."),
    dict(key="conveyor", zh="传送带模块", en="Conveyor Module", pattern=[" A ", " B ", "ACA"],
         use_zh="用于物流塔、装配线与自动化进出料段。", use_en="Powers logistics towers and automated lines."),
    dict(key="robot_arm", zh="机械臂", en="Robot Arm", pattern=[" A ", " C ", "ABA"],
         use_zh="用于装配线、物流塔与高级多方块的分拣投料。", use_en="Feeds and sorts assembly lines and logistics towers."),
]

# Special items without shaped recipes from this script (made in ChemicalTower / MatrixManufacturer).
SPECIAL_ITEMS = {
    # matrix_white is intentionally NOT registered here: MatrixContent already registers the six coloured matrices.
    "graphene": ("石墨烯", "Graphene",
                 "化工塔：2 高纯石墨 + 1 硫酸插层剥离，反应 160 刻，产出 2。", "高级电路、超导线缆、碳纳米管与卡西米尔晶体的原料。",
                 "Chemical Tower: 2 graphite + 1 sulfuric acid, 160 ticks, yields 2.", "Feedstock for advanced circuits, cables and nanotubes."),
    "carbon_nanotube": ("碳纳米管", "Carbon Nanotube",
                        "化工塔：2 石墨烯 + 2 塑料片 + 1 钢锭催化，反应 200 刻，产出 1。", "宇宙阶部件、超导总线缆与湮灭约束球的结构材料。",
                        "Chemical Tower: 2 graphene + 2 plastic + 1 steel, 200 ticks.", "Structural material for Universe-tier parts and constraint spheres."),
    "organic_crystal": ("有机晶体", "Organic Crystal",
                        "化工塔：1 精炼燃油 + 2 塑料片 + 1 石英，反应 120 刻，产出 2。", "钛晶石的前体，也是信息矩阵时代的基础晶体。",
                        "Chemical Tower: refined fuel + plastic + quartz, 120 ticks.", "Precursor to titanium crystals."),
    "titanium_crystal": ("钛晶石", "Titanium Crystal",
                         "化工塔：1 钛锭 + 2 有机晶体 + 1 硫酸，反应 140 刻，产出 2。", "卡西米尔晶体与引力透镜产线的关键晶体。",
                         "Chemical Tower: titanium ingot + organic crystals + acid, 140 ticks.", "Key crystal for Casimir crystals and lenses."),
    "casimir_crystal": ("卡西米尔晶体", "Casimir Crystal",
                        "化工塔：2 石墨烯 + 2 钛晶石 + 1 粒子容器，反应 240 刻，产出 1。", "奇异物质、引力透镜与宇宙矩阵的关键中间体。",
                        "Chemical Tower: graphene + titanium crystals + particle container, 240 ticks.", "Key intermediate for strange matter."),
    "strange_matter": ("奇异物质", "Strange Matter",
                       "化工塔：2 粒子容器 + 1 卡西米尔晶体 + 2 钛合金板 + 1 硫酸，反应 320 刻，产出 1。", "反物质与湮灭约束球的前体。",
                       "Chemical Tower: particle containers + Casimir crystal + titanium alloy + acid, 320 ticks.", "Precursor to antimatter."),
    "antimatter": ("反物质", "Antimatter",
                   "化工塔：1 奇异物质 + 1 粒子容器 + 1 引力矩阵 + 1 硫酸，反应 400 刻，产出 1。", "反物质燃料棒与临界光子的核心原料。",
                   "Chemical Tower: strange matter + particle container + gravity matrix + acid, 400 ticks.", "Core fuel for antimatter fuel rods and critical photons."),
    "critical_photon": ("临界光子", "Critical Photon",
                        "化工塔：1 反物质 + 1 引力透镜 + 1 信息矩阵，反应 360 刻，产出 2。", "宇宙矩阵与戴森球终局的光子材料。",
                        "Chemical Tower: antimatter + graviton lens + information matrix, 360 ticks.", "Photon material for the white matrix."),
    "annihilation_sphere": ("湮灭约束球", "Annihilation Constraint Sphere",
                            "化工塔：2 奇异物质 + 2 碳纳米管 + 2 钛合金板，反应 300 刻，产出 2。", "把反物质稳定约束成燃料棒的外壳。",
                            "Chemical Tower: strange matter + nanotubes + titanium alloy, 300 ticks.", "Contains antimatter inside fuel rods."),
    "antimatter_fuel_rod": ("反物质燃料棒", "Antimatter Fuel Rod",
                            "化工塔：2 反物质 + 1 湮灭约束球 + 2 光晶格，反应 400 刻，产出 1。", "人造恒星的点火燃料，也是戴森球之后的新能源。",
                            "Chemical Tower: antimatter + constraint sphere + crystal lattice, 400 ticks.", "Ignition fuel for the Artificial Star."),
}


def add_component_items():
    for tier in TIERS:
        t = tier["zh"]
        ctrl = "sencly:" + (tier["control_key"] or "circuit")
        ctrl_zh = tier["control_zh"]
        cable = "sencly:" + tier["cable_key"]
        for comp in COMPONENTS:
            iid = f"{comp['key']}_{tier['key']}"
            ITEMS[iid] = (
                f"{t}{comp['zh']}", f"{tier['en_tier']} {comp['en']}",
                f"{tier['mat_zh']}×3 + {tier['cable_zh']} + {ctrl_zh} 合成。", comp["use_zh"],
                f"{tier['mat_en']} x3 + {tier['cable_en']} + {tier['control_en']} arranged in the pattern.", comp["use_en"],
            )
            comp.setdefault("recipes", []).append(dict(
                id=iid, result=f"sencly:{iid}", count=1, gate=tier["gate"],
                pattern=comp["pattern"],
                keys={"A": tier["mat"], "B": cable, "C": ctrl},
            ))


def add_simple_items():
    for c in CABLES + CIRCUITS + HULLS:
        ITEMS[c["id"]] = (c["zh"], c["en"], c["tip1"], c["tip2"], c["en1"], c["en2"])
    for iid, v in SPECIAL_ITEMS.items():
        ITEMS[iid] = v
    ITEMS["magnet"] = (
        "磁铁", "Magnet",
        "铁锭与红石粉在锻造台压合充磁，1 铁 + 1 红石 → 1 磁铁。", "磁线圈与电磁设备的基础；不是消耗品。",
        "Forge an iron ingot with redstone dust: 1 iron + 1 redstone -> 1 magnet.", "Base for magnetic coils.")
    ITEMS["magnetic_coil"] = (
        "磁线圈", "Magnetic Coil",
        "4 根铜线绕在 1 块磁铁外，一次 2 个。", "电动机、磁选与早期电磁设备的核心。",
        "Four copper wires around one magnet, 2 at a time.", "Core of motors and early electromagnetic devices.")
    ITEMS["artificial_star_core"] = (
        "人造恒星核心", "Artificial Star Core",
        "4 根反物质燃料棒 + 1 宇宙矩阵 + 2 晶体电路 + 1 宇宙阶机壳。", "戴森球之后的新能源核心，也是本工程的终局象征。",
        "Four antimatter fuel rods + white matrix + crystal circuits + Universe-tier hull.", "The endgame ignition core of the Artificial Star.")


def shaped_recipe(spec: dict) -> dict:
    data = {
        "type": "sencly:research_shaped" if spec.get("gate") else "minecraft:crafting_shaped",
        "category": "redstone" if spec.get("gate") else "misc",
        "pattern": spec["pattern"],
        "key": {k: {"item": v} for k, v in spec["keys"].items()},
        "result": {"id": spec.get("result", f"sencly:{spec['id']}"), "count": spec.get("count", 1)},
    }
    if spec.get("gate"):
        data["requires"] = spec["gate"]
    return data


def all_recipes():
    recipes = []
    recipes.append(dict(id="magnet", result="sencly:magnet", count=1, pattern=["R", "I"],
                        keys={"R": "minecraft:redstone", "I": "minecraft:iron_ingot"}))
    recipes.append(dict(id="magnetic_coil", result="sencly:magnetic_coil", count=2,
                        pattern=[" W ", "WMW", " W "], keys={"W": "sencly:copper_wire", "M": "sencly:magnet"}))
    for c in CABLES + CIRCUITS + HULLS:
        recipes.append(c)
    for comp in COMPONENTS:
        family = comp.get("recipes", [])
        recipes.extend(family)
        # Retooling uses both the old mechanism and the new tier's complete control set.
        # Two outputs make dismantling an obsolete line worthwhile without skipping research.
        for prev, current in zip(family, family[1:]):
            recipes.append(dict(id="refit_" + current["id"], result=current["result"],
                                count=2, gate=current["gate"], pattern=[" A ", "BXB", "ACA"],
                                keys={**current["keys"], "X": prev["result"]}))
    recipes.append(dict(id="artificial_star_core", result="sencly:artificial_star_core", count=1, gate="artificial_star",
                        pattern=["RWR", "CHC", "RWR"],
                        keys={"R": "sencly:antimatter_fuel_rod", "W": "sencly:matrix_white",
                              "C": "sencly:circuit_luv", "H": "sencly:hull_luv"}))
    return recipes


def java_field(iid: str) -> str:
    return iid.upper()


def write_java():
    lines = [
        "package plan.sencly;",
        "",
        "import net.minecraft.world.item.Item;",
        "import net.neoforged.neoforge.registries.DeferredItem;",
        "",
        "/** Sencly matrix-industrial Energy-tier..Universe-tier part ladder. IDs/naming generated by tools/gtnh_ladder.py. */",
        "final class GtnhParts {",
        "    private GtnhParts() {}",
        "",
        "    static final String[] ALL = {",
    ]
    for iid in ITEMS:
        lines.append(f'        "{iid}",')
    lines += ["    };", ""]
    for iid in ITEMS:
        lines.append(f'    static final DeferredItem<Item> {java_field(iid)} = Sencly.part("{iid}");')
    lines += ["", "    static void init() { /* triggers static registration before ITEMS.register */ }", "}", ""]
    JAVA_OUT.write_text("\n".join(lines), encoding="utf-8")


def write_recipes():
    RECIPE_DIR.mkdir(parents=True, exist_ok=True)
    for spec in all_recipes():
        path = RECIPE_DIR / f"{spec['id']}.json"
        path.write_text(json.dumps(shaped_recipe(spec), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def write_models():
    ITEM_MODEL_DIR.mkdir(parents=True, exist_ok=True)
    for iid in ITEMS:
        path = ITEM_MODEL_DIR / f"{iid}.json"
        if not path.exists():
            path.write_text(json.dumps({
                "parent": "minecraft:item/generated",
                "textures": {"layer0": f"sencly:item/{iid}"},
            }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def write_lang():
    for lang, idx in (("zh_cn.json", 0), ("en_us.json", 1)):
        path = LANG_DIR / lang
        data = json.loads(path.read_text(encoding="utf-8"))
        for iid, v in ITEMS.items():
            zh_name, en_name, zh1, zh2, en1, en2 = v
            if idx == 0:
                data[f"item.sencly.{iid}"] = zh_name
                data[f"tip.sencly.{iid}"] = zh1
                data[f"tip.sencly.{iid}.2"] = zh2
            else:
                data[f"item.sencly.{iid}"] = en_name
                data[f"tip.sencly.{iid}"] = en1
                data[f"tip.sencly.{iid}.2"] = en2
        path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def art_main_clean():
    """Draw the 32x32 Sencly item textures via tools/gtnh_ladder_art.py (Pillow)."""
    import subprocess
    script = Path(__file__).with_name("gtnh_ladder_art.py")
    subprocess.run([sys.executable, "-B", str(script)], cwd=str(ROOT), check=True)


def main():
    add_component_items()
    add_simple_items()
    write_java()
    write_recipes()
    write_models()
    write_lang()
    if "--art" in sys.argv:
        art_main_clean()
    print(f"gtnh_ladder: {len(ITEMS)} items, {len(all_recipes())} recipes")


if __name__ == "__main__":
    main()
