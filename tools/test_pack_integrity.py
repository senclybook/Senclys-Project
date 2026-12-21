"""Check all shipped data, including the graph of resource references and the two locales."""
from collections import defaultdict
import json
from pathlib import Path
import re
import struct
import unittest
from functools import cache
from zipfile import ZipFile

import candidate_data
import industry

ROOT = industry.ROOT


def descendants(value, field=None):
    if isinstance(value, dict):
        for k, v in value.items():
            yield from descendants(v, k)
    elif isinstance(value, list):
        for v in value:
            yield from descendants(v, field)
    elif isinstance(value, str):
        yield field, value


def placeholders(text):
    indexes = []
    count = 0
    for m in re.finditer(r"%(?:(\d+)\$)?([dsf])", text.replace("%%", "")):
        if m[1]:
            index = int(m[1])
        else:
            count += 1
            index = count
        indexes.append((index, m[2]))
    return set(indexes)


@cache
def archive_members(path):
    with ZipFile(path) as jar:
        return set(jar.namelist())


class Pack(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.resources = defaultdict(set)
        cls.languages = {"zh_cn": {}, "en_us": {}}
        cls.paths = []
        for r in industry.MODULES:
            for ns in sorted((r / "assets").glob("sencly*")):
                for loc, keys in cls.languages.items():
                    p = ns / "lang" / (loc + ".json")
                    if p.exists():
                        for k, v in industry.read_json(p).items():
                            if k in keys and keys[k] != v:
                                raise AssertionError(f"conflicting language key {k}")
                            keys[k] = v
                for branch, ext in (("models", ".json"), ("blockstates", ".json"), ("textures", ".png")):
                    base = ns / branch
                    for f in base.rglob("*" + ext):
                        key = ns.name + ":" + f.relative_to(base).with_suffix("").as_posix()
                        cls.resources[branch].add(key)
                        cls.paths.append((key, branch, f))
        cls.item_ids = {k.replace(":item/", ":") for k in cls.resources["models"] if ":item/" in k and k.count("/") == 1}
        cls.blocks = cls.resources["blockstates"]
        cls.data = industry.Catalog()

    def test_models_lang_and_translation_parameters(self):
        en, zh = self.languages["en_us"], self.languages["zh_cn"]
        self.assertSetEqual(set(en), set(zh))
        for k in sorted(en):
            self.assertEqual(placeholders(en[k]), placeholders(zh[k]), f"{k}: {en[k]} | {zh[k]}")
            self.assertTrue(en[k].strip() and zh[k].strip(), k)
            self.assertNotRegex(en[k], r"[\u4e00-\u9fff]", k)
            self.assertNotIn("\ufffd", en[k] + zh[k], k)
        for key in self.item_ids | self.blocks:
            name = key.replace(":", ".")
            self.assertTrue("item." + name in en or "block." + name in en, key)
        for key in self.data.topics:
            self.assertIn("research.sencly." + key, en)
            self.assertIn("research.sencly." + key + ".detail", en)
        for file in (ROOT / "src/main/java", *ROOT.glob("modules/*/src/main/java")):
            for p in file.rglob("*.java"):
                code = p.read_text("utf-8")
                for line, text in enumerate(code.splitlines(), 1):
                    if not text.lstrip().startswith(("//", "*", "/*")):
                        self.assertNotRegex(text, r'"[^"\n]*[\u4e00-\u9fff]', f"{p}:{line}")

    def test_asset_references(self):
        for key, branch, file in self.paths:
            if branch == "textures":
                data = file.read_bytes()
                self.assertTrue(data.startswith(b"\x89PNG\r\n\x1a\n"), file)
                w, h = struct.unpack(">II", data[16:24])
                self.assertTrue(w > 0 and h > 0, file)
                continue
            doc = industry.read_json(file)
            for field, value in descendants(doc):
                if not industry.own(value):
                    continue
                if field in ("model", "parent"):
                    self.assertIn(value, self.resources["models"], str(file))
            for resource in doc.get("textures", {}).values():
                if isinstance(resource, str) and industry.own(resource) and resource not in self.resources["textures"]:
                    # Art.java writes the roller surfaces and belts during the clean build.
                    from build import STAGE, MODULE_BY_JAR
                    ns, src = resource.split(":")
                    target = f"assets/{ns}/textures/{src}.png"
                    self.assertTrue(any(target in z for jar in MODULE_BY_JAR if (STAGE / "mods" / jar).exists()
                                        for z in [archive_members(STAGE / "mods" / jar)]), f"{file} -> {resource}")

    def test_recipe_and_construction_ids(self):
        for site in self.data.sites.values():
            self.assertFalse(({site.controller} | set(site.parts)) - self.blocks, site.name)
            self.assertTrue(site.gate in self.data.topics or not site.gate)
        for k in self.data.study:
            self.assertIn(k, self.item_ids)
            self.assertFalse({p for p in self.data.study[k].parts if industry.own(p)} - self.item_ids)
        for key, job in industry.read_jobs().items():
            for part in [*job.get("products", ()), *job.get("inputs", ()), *job.get("results", ()),
                         *job.get("ingredients", ()), *job.get("key", {}).values(),
                         *(job[k] for k in ("ingredient", "result", "catalyst") if k in job)]:
                name = industry.item_key(part)
                if industry.own(name):
                    self.assertIn(name, self.item_ids, key)
            if "deposit" in job:
                self.assertIn(job["deposit"], self.blocks)
            if job["type"] == "sencly:process":
                self.assertIn("process.sencly." + key.split(":")[1].replace("/", "_"), self.languages["en_us"])
        for old, target in candidate_data.mappings().items():
            self.assertIn("sencly:" + target, self.item_ids)
            self.assertNotIn("sencly:" + old, self.item_ids)
            if target.endswith("_power_inlet"):
                self.assertIn("sencly:" + target, self.blocks)

    def test_all_blocks_have_pickaxe_tags_and_loot(self):
        tables, mineable = set(), set()
        for base in industry.MODULES:
            for f in base.glob("data/sencly*/loot_table/blocks/*.json"):
                key = f.parents[2].name + ":" + f.stem
                tables.add(key)
                for field, value in descendants(industry.read_json(f)):
                    if field in ("name", "item") and industry.own(value):
                        self.assertIn(value, self.item_ids, key)
            file = base / "data/minecraft/tags/block/mineable/pickaxe.json"
            if file.exists():
                for k in industry.read_json(file)["values"]:
                    mineable.add(k if isinstance(k, str) else k["id"])
        self.assertFalse(self.blocks - tables, self.blocks - tables)
        self.assertFalse(self.blocks - mineable, self.blocks - mineable)
        self.assertFalse({k for k in mineable if industry.own(k)} - self.blocks)

    def test_pack_and_root_mirrors_are_byte_identical(self):
        for rel in ["config/ftbquests/quests", "kubejs/server_scripts"]:
            def files(base):
                return {p.relative_to(base): p.read_bytes() for p in base.rglob("*") if p.is_file()}
            src, dst = files(ROOT / rel), files(ROOT / "pack" / rel)
            self.assertEqual(set(src), set(dst), rel)
            for key, data in src.items():
                self.assertEqual(data, dst[key], str(key))

    def test_namespaces_and_legacy_quarantine(self):
        pattern = re.compile(r"\b(?:" + "|".join(map(re.escape, candidate_data.mappings())) + r")\b")
        for base in [*(m.parent for m in industry.MODULES), ROOT / "kubejs", ROOT / "config/ftbquests"]:
            for f in base.rglob("*"):
                if f.suffix not in {".snbt", ".js", ".java", ".json", ".toml"} or f.name == "LegacyNames.java":
                    continue
                t = f.read_text("utf-8")
                self.assertNotRegex(t, pattern, str(f))
                self.assertNotRegex(t.lower(), r"gtnh[- ]style|dsp[- ]inspired", str(f))
                self.assertNotIn("\ufffd", t, str(f))
        for name in ("gtnh_ladder.py", "test_gtnh_ladder.py"):
            self.assertFalse((ROOT / "tools" / name).exists())
        self.assertFalse((industry.CORE / "GtnhParts.java").exists())

    def test_core_zero_mixins_and_client_logout_hygiene(self):
        core_mixins = list((ROOT / "src/main/resources").rglob("*.mixins.json"))
        self.assertEqual([], core_mixins, f"sencly-core must remain 100% Mixin-free: {core_mixins}")
        for rel in (
            "src/main/java/plan/sencly/PowerWireHud.java",
            "src/main/java/plan/sencly/multiblock/MultiblockPreviewRenderer.java",
            "modules/stellaris/src/main/java/plan/sencly/stellaris/StarshipClient.java",
            "modules/arrival/src/main/java/plan/sencly/arrival/Opening.java",
        ):
            src = (ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("ClientPlayerNetworkEvent.LoggingOut", src,
                          f"{rel} holds client session state and must clear it on LoggingOut")


    def test_hd_title_plate_and_bilinear_mcmeta(self):
        import struct
        plate = ROOT / "modules/arrival/src/main/resources/assets/sencly_arrival/textures/gui/title_orbit.png"
        meta = plate.with_name(plate.name + ".mcmeta")
        self.assertTrue(plate.is_file(), "Missing title_orbit.png")
        self.assertTrue(meta.is_file(), "Missing title_orbit.png.mcmeta for smooth bilinear filtering")
        data = plate.read_bytes()
        self.assertEqual(data[:8], b"\x89PNG\r\n\x1a\n")
        w, h = struct.unpack(">II", data[16:24])
        self.assertGreaterEqual(w, 1920, f"title_orbit.png width must be >= 1920 HD, got {w}x{h}")
        self.assertGreaterEqual(h, 1080, f"title_orbit.png height must be >= 1080 HD, got {w}x{h}")
        tex = json.loads(meta.read_text(encoding="utf-8")).get("texture", {})
        self.assertTrue(tex.get("blur"), "title_orbit.png.mcmeta must enable blur=true")
        self.assertTrue(tex.get("clamp"), "title_orbit.png.mcmeta must enable clamp=true")


if __name__ == "__main__":
    unittest.main()
