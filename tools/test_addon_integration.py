"""Guard factory-safe construction, the three extractor heads and the locked NeoForge configs."""
from collections import defaultdict
from functools import cache
import json
import re
import subprocess
import tomllib
import unittest
from zipfile import ZipFile

import build


ROOT = build.ROOT
DATA = ROOT / "src/main/resources/data"
CONFIG = ROOT / "pack/config"
BLOCK_TAGS = DATA / "sencly/tags/block"
NAMESPACES = {
    "sencly": ROOT,
    "sencly_outpost": ROOT / "modules/outpost",
    "sencly_stellaris": ROOT / "modules/stellaris",
}


def source(path):
    return path.read_text(encoding="utf8")


@cache
def registered_blocks():
    """Include factory methods and the role loop, not just literal registerBlock calls."""
    blocks = set()
    for namespace, module in NAMESPACES.items():
        for path in (module / "src/main/java").rglob("*.java"):
            text = re.sub(r"//[^\n]*|/\*.*?\*/", "", source(path), flags=re.S)
            ids = set(re.findall(r'\bBLOCKS\.register(?:Block|SimpleBlock)?\(\s*"(\w+)"', text))
            if re.search(r'\bBLOCKS\.registerBlock\(\s*ID\s*,', text):
                ids.add(re.search(r'\bString\s+ID\s*=\s*"(\w+)"', text)[1])
            if path.stem == "Industry":
                ids.update(re.findall(r'\bmachine\("(\w+)"', text))
                ids.update(x + "_deposit" for x in re.findall(r'\bore\("(\w+)"', text))
            if path.stem == "PowerGrid":
                ids.update(re.findall(r'\b(?:cable|bank)\("(\w+)"', text))
            if path.stem == "Substation":
                ids.update(re.findall(r'\bplant\("(\w+)"', text))
            if path.stem == "ProcessMachines":
                names = re.search(r'\bNAMES\s*=\s*List\.of\((.*?)\);', text, re.S)[1]
                ids.update(re.findall(r'"(\w+)"', names))
            if path.stem == "ProcessSeries":
                ids.update(re.findall(r'\b(?:cell|hall)\("(\w+)"', text))
            if path.stem == "MultiblockBlueprint":
                # MultiblockBlocks.KIT registers Role.BEAM through the end of the enum.
                roles = re.search(r'\bBEAM\(".*?;', text, re.S)[0]
                ids.update(re.findall(r'\("(\w+)"\)', roles))
            blocks.update(f"{namespace}:{key}" for key in ids)
    return blocks


def read_json(path):
    def unique(pairs):
        if len(dict(pairs)) != len(pairs):
            raise ValueError(f"Repeated key in {path}")
        return dict(pairs)

    return json.loads(source(path), object_pairs_hook=unique)


@cache
def jar(mod):
    name = build.LOCK[mod]["file"]
    for path in (build.STAGE / "mods" / name, build.ADDONS / name):
        if path.is_file() and build.digest(path) == build.LOCK[mod]["sha256"]:
            return path
    raise AssertionError(f"Build the locked pack first, missing {name}")


class SafetyTags(unittest.TestCase):
    def tag(self, path):
        data = read_json(path)
        self.assertEqual(set(data), {"values", "replace"})
        self.assertIs(data["replace"], False)
        self.assertIsInstance(data["values"], list)
        values = set()
        for entry in data["values"]:
            key = entry if isinstance(entry, str) else entry["id"]
            self.assertRegex(key, r"^#?[a-z0-9_]+:[a-z0-9_/]+$")
            # Broken core references must fail loudly. Satellites can be absent.
            if key.lstrip("#").split(":")[0] in {"sencly", "minecraft"}:
                self.assertEqual(entry, key)
            else:
                self.assertEqual(set(entry), {"id", "required"})
                self.assertIs(entry["required"], False)
            self.assertNotIn(key, values, path)
            values.add(key)
        return values

    def test_registered_blocks(self):
        blocks = registered_blocks()
        self.assertEqual(self.tag(BLOCK_TAGS / "industrial_blocks.json"), blocks)
        # A new registration helper must not silently escape the source scan.
        states = {f"{ns}:{p.stem}" for ns, root in NAMESPACES.items()
                  for p in (root / "src/main/resources/assets" / ns / "blockstates").glob("*.json")}
        self.assertEqual(blocks, states)

    def test_terrain_allowlist(self):
        terrain = self.tag(BLOCK_TAGS / "laser_terrain.json")
        self.assertTrue({"minecraft:stone", "minecraft:dirt", "minecraft:grass_block"} <= terrain)
        self.assertTrue(terrain.isdisjoint(registered_blocks()))
        self.assertFalse({"minecraft:chest", "minecraft:iron_ore", "minecraft:oak_log",
                          "minecraft:water", "minecraft:bedrock", "minecraft:stone_bricks"} & terrain)
        with ZipFile(build.STAGE / (build.VERSION + ".jar")) as game:
            for key in terrain:
                self.assertTrue(key.startswith("minecraft:"))
                self.assertIn("assets/minecraft/blockstates/" + key.partition(":")[2] + ".json", game.namelist())

    def test_stick_replacement_fallback(self):
        # ActionReplace bypasses isTEAllowed. The final placeBlock call still checks NON_PLACABLE.
        blocked = self.tag(DATA / "constructionstick/tags/block/non_placable.json")
        self.assertIn("#sencly:industrial_blocks", blocked)
        foreign = defaultdict(set)
        for key in blocked - {"#sencly:industrial_blocks"}:
            ns, block = key.split(":")
            foreign[ns].add(block)
        # Server registry snapshot of hasBlockEntity() for the pinned dependencies.
        self.assertEqual({ns: len(names) for ns, names in foreign.items()}, {
            "minecraft": 166, "create": 214, "oritech": 93, "elevatorid": 16, "ftbquests": 9, "stellaris": 37,
        })
        for ns, names in foreign.items():
            archive = (build.STAGE / (build.VERSION + ".jar") if ns == "minecraft"
                       else jar("elevatormod" if ns == "elevatorid" else ns))
            with ZipFile(archive) as z:
                self.assertFalse({f"assets/{ns}/blockstates/{n}.json" for n in names} - set(z.namelist()))
        self.assertTrue({"minecraft:chest", "minecraft:hopper", "create:depot"} <= blocked)
        self.assertFalse({"minecraft:white_concrete", "minecraft:stone", "minecraft:iron_block"} & blocked)
        with ZipFile(jar("constructionsticks")) as z:
            tags = json.loads(z.read("data/constructionstick/tags/block/non_replaceable.json"))
            self.assertIn("#constructionstick:non_placable", tags["values"])


def javap(mod, *classes):
    """Read the locked jar, including nested spec builders, without a network or a game launch."""
    command = [build.JDK / "bin/javap.exe", "-p", "-c", "-constants", "-classpath", jar(mod), *classes]
    return subprocess.check_output(command, encoding="utf8", errors="replace")


def config_keys(bytecode):
    """Match literal names to their sections in the NeoForge config builders."""
    keys = defaultdict(set)
    group = literal = None
    for line in bytecode.splitlines():
        if "// String " in line:
            literal = line.split("// String ", 1)[1]
        elif "Builder.push:" in line:
            group = literal  # None for sections named from the stick's registered item ID
        elif "ModConfigSpec$Builder.define" in line:
            keys[group].add(literal)
    return dict(keys)


class AddonConfigs(unittest.TestCase):
    def test_extractor_progression(self):
        self.assertNotIn("ftbultimine", build.LOCK)
        self.assertFalse(any((build.STAGE / "mods").glob("*ultimine*.jar")))
        self.assertFalse(any(CONFIG.glob("*ultimine*")))
        with ZipFile(build.STAGE / "mods" / build.MOD) as core:
            self.assertFalse(any(k.startswith("data/ftbultimine/") for k in core.namelist()))
            for upgrade, src, dst, gate in (
                ("laser_upgrade", "extractor", "extractor_mk2", "flight_gear"),
                ("pulse_upgrade", "extractor_mk2", "extractor_mk3", "titanium_metallurgy"),
            ):
                job = json.loads(core.read(f"data/sencly/recipe/process/{upgrade}.json"))
                self.assertEqual(job["station"], "equipment_bench")
                self.assertEqual(job["requires"], gate)
                self.assertEqual(job["inputs"][0], {"id": "sencly:" + src, "count": 1})
                self.assertEqual(job["products"], [{"id": "sencly:" + dst, "count": 1}])

    def test_sticks(self):
        mod = "constructionsticks"
        entry = javap(mod, "mrbysco.constructionstick.ConstructionStick")
        self.assertIn("ModConfig$Type.STARTUP:", entry)
        self.assertIn('MOD_ID = "constructionstick"', entry)
        cls = "mrbysco.constructionstick.config.ConstructionConfig"
        spec = config_keys(javap(mod, cls))
        per_tier = config_keys(javap(mod, cls + "$StickProperties"))[None]
        tiers = re.findall(r"// String (\w+_stick)\s*$", javap(mod, "mrbysco.constructionstick.registry.ModItems"), re.M)
        self.assertEqual(len(tiers), 5)
        spec.update({tier: per_tier for tier in tiers})
        data = tomllib.loads(source(CONFIG / "constructionstick-startup.toml"))
        self.assertEqual({name: set(entries) for name, entries in data.items()}, spec)
        self.assertIs(data["blockentity"]["BEWhitelist"], True)
        self.assertEqual(data["blockentity"]["BEList"], [])
        for tier in tiers:
            self.assertEqual(data[tier]["destruction"], 0)
            self.assertGreater(data[tier]["limit"], 0)

    def test_elevator(self):
        entry = javap("elevatormod", "com.vsngarcia.ElevatorMod", "com.vsngarcia.neoforge.ElevatorModNeoForge")
        self.assertIn('ID = "elevatorid"', entry)
        self.assertIn("ModConfig$Type.SERVER:", entry)
        spec = config_keys(javap("elevatormod", "com.vsngarcia.Config$CommonGeneral"))
        data = tomllib.loads(source(CONFIG / "elevatorid-server.toml"))
        self.assertEqual({name: set(entries) for name, entries in data.items()}, spec)
        self.assertIs(data["General"]["useXP"], False)
        self.assertEqual(data["General"]["range"], 64)
        self.assertIs(data["General"]["precisionTarget"], True)

    def test_keybindings(self):
        pairs = [line.split(":") for line in source(ROOT / "pack/keybindings.txt").splitlines() if line]
        keys = dict(pairs)
        self.assertEqual(len(keys), len(pairs), "duplicate key name")
        self.assertEqual(len(set(keys.values())), len(pairs), "duplicate binding")
        expected = {
            "key.sencly.extractor_mode": "grave.accent",
            "key.ftbquests.quests": "j", "key.sencly.tech_tree": "t",
            "key.swapOffhand": "f", "key.sencly_stellaris.chart": "h", "key.sencly_stellaris.pulse_drive": "z",
            "key.sencly_stellaris.warp_jump": "b", "key.jei.showRecipe": "r", "key.jei.showUses": "u",
            "ponder.keyinfo.ponder": "f6", "key.invtweaks_sort_inventory.desc": "apostrophe",
            "key.jei.bookmark": "insert", "key.jei.focusSearch": "home",
            "key.modernui.openCenter": "f10", "key.modernui.zoom": "period",
        }
        for name, key in expected.items():
            self.assertEqual(keys["key_" + name], "key.keyboard." + key, name)
        self.assertFalse(any("ultimine" in name for name in keys))
        stick = javap("constructionsticks", "mrbysco.constructionstick.client.KeybindHandler")
        self.assertEqual(stick.split("static {};")[-1].count("iconst_m1"), 7, "review newly bound stick controls")


if __name__ == "__main__":
    unittest.main()
