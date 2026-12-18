"""Offline static integrity audit across all recipes, loot tables, tags, KubeJS scripts, tech nodes & mirrors."""
import json
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]


def registered_ids():
    """Extract all sencly:* and sencly_stellaris:* item/block IDs registered across Java sources."""
    sencly = set()
    stellaris = set()

    # Core sencly registrations (including local String ID constants & helper wrappers)
    for java in (ROOT / "src/main/java").rglob("*.java"):
        text = java.read_text(encoding="utf-8")
        consts = dict(re.findall(r'static\s+final\s+String\s+([A-Z0-9_]+)\s*=\s*"([a-z0-9_]+)"', text))
        for pat in (
            r'registerItem\(\s*"([a-z0-9_]+)"',
            r'registerBlock\(\s*"([a-z0-9_]+)"',
            r'\bpart\(\s*"([a-z0-9_]+)"',
            r'\bmachine\(\s*"([a-z0-9_]+)"',
            r'\bitem\(\s*"([a-z0-9_]+)"',
            r'\bmatrix\(\s*"([a-z0-9_]+)"',
            r'ITEMS\.register\(\s*"([a-z0-9_]+)"',
            r'BLOCKS\.register\(\s*"([a-z0-9_]+)"',
        ):
            for m in re.finditer(pat, text):
                sencly.add(m.group(1))
        for pat in (
            r'registerItem\(\s*([A-Z0-9_]+)\b',
            r'registerBlock\(\s*([A-Z0-9_]+)\b',
            r'ITEMS\.register\(\s*([A-Z0-9_]+)\b',
            r'BLOCKS\.register\(\s*([A-Z0-9_]+)\b',
        ):
            for m in re.finditer(pat, text):
                if m.group(1) in consts:
                    sencly.add(consts[m.group(1)])
        for m in re.finditer(r'List\.of\(([^)]+)\)\s*\.(?:stream\(\)\.map|forEach)\(\s*id\s*->\s*Sencly\.ITEMS\.registerItem', text):
            for lit in re.findall(r'"([a-z0-9_]+)"', m.group(1)):
                sencly.add(lit)
        for m in re.finditer(r'\bore\(\s*"([a-z0-9_]+)"', text):
            sencly.add(m.group(1) + "_deposit")

    # Stellaris module registrations
    for java in (ROOT / "modules/stellaris/src/main/java").rglob("*.java"):
        text = java.read_text(encoding="utf-8")
        for pat in (
            r'registerItem\(\s*"([a-z0-9_]+)"',
            r'registerBlock\(\s*"([a-z0-9_]+)"',
            r'\bpart\(\s*"([a-z0-9_]+)"',
        ):
            for m in re.finditer(pat, text):
                stellaris.add(m.group(1))

    return {f"sencly:{x}" for x in sencly} | {f"sencly_stellaris:{x}" for x in stellaris}


def research_nodes():
    text = (ROOT / "src/main/java/plan/sencly/research/ResearchTree.java").read_text(encoding="utf-8")
    return set(re.findall(r'new Node\(\s*"([a-z_]+)"', text))


def collect_json_ids(obj, out):
    if isinstance(obj, dict):
        for k, v in obj.items():
            if k in ("item", "id", "name") and isinstance(v, str) and ":" in v:
                out.append(v)
            else:
                collect_json_ids(v, out)
    elif isinstance(obj, list):
        for elem in obj:
            collect_json_ids(elem, out)


class PackIntegrityTests(unittest.TestCase):
    def test_outpost_recipes_models_and_evidence(self):
        base = ROOT / "modules/outpost/src/main/resources"
        assets = base / "assets/sencly_outpost"
        data = base / "data/sencly_outpost"

        def load(path):
            return json.loads(path.read_text(encoding="utf-8"))

        locales = [load(assets / f"lang/{name}.json") for name in ("zh_cn", "en_us")]
        self.assertEqual(locales[0].keys(), locales[1].keys())
        stock = registered_ids()
        tags = load(base / "data/minecraft/tags/block/mineable/pickaxe.json")["values"]
        for name in ("arc_sentry", "relay", "coil_round"):
            ident = f"sencly_outpost:{name}"
            recipe = load(data / f"recipe/{name}.json")
            self.assertEqual(recipe["result"]["id"], ident)
            refs = []
            collect_json_ids(recipe, refs)
            self.assertFalse(set(refs) - {ident} - stock - {r for r in refs if r.startswith("minecraft:")})
            self.assertTrue(load(assets / f"models/item/{name}.json"))
            if name == "coil_round":
                self.assertIn("item.sencly_outpost.coil_round", locales[0])
                self.assertEqual(recipe["result"]["count"], 16)
                self.assertEqual((assets / "textures/item/coil_round.png").read_bytes()[16:24],
                                 bytes.fromhex("00000020 00000020"))
                continue
            self.assertIn("block.sencly_outpost." + name, locales[0])
            self.assertIn(ident, tags)
            self.assertEqual(load(data / f"loot_table/blocks/{name}.json")["pools"][0]["entries"][0]["name"], ident)
            self.assertEqual(load(assets / f"blockstates/{name}.json")["variants"][""]["model"],
                             "sencly_outpost:block/" + name)
        gate = load(data / "recipe/arc_sentry.json")
        self.assertEqual(gate["type"], "sencly:research_shaped")
        self.assertIn(gate["requires"], research_nodes())
        for model in ("arc_sentry", "sentry_head", "relay"):
            raw = load(assets / f"models/block/{model}.json")
            self.assertTrue(raw["elements"])
            for part in raw["elements"]:
                self.assertTrue(all(0 <= a < b <= 16 for a, b in zip(part["from"], part["to"])))
                for face in part["faces"].values():
                    self.assertIn(face["texture"].removeprefix("#"), raw["textures"])
        proof = load(data / "advancement/stormbreak.json")
        self.assertEqual(proof["criteria"]["held"]["trigger"], "minecraft:impossible")

    def test_all_recipes_reference_valid_ids_and_research_nodes(self):
        valid_ids = registered_ids()
        nodes = research_nodes()
        self.assertGreaterEqual(len(nodes), 12)
        recipe_dirs = [
            ROOT / "src/main/resources/data/sencly/recipe",
            ROOT / "modules/stellaris/src/main/resources/data/sencly_stellaris/recipe",
        ]
        count = 0
        for rdir in recipe_dirs:
            for path in sorted(rdir.rglob("*.json")):
                count += 1
                data = json.loads(path.read_text(encoding="utf-8"))
                if data.get("type") == "sencly:research_shaped":
                    self.assertNotIn("research", data, f"{path.relative_to(ROOT)} uses invalid 'research' key (must be 'requires')")
                    req = data.get("requires", "")
                    self.assertIn(req, nodes, f"{path.relative_to(ROOT)} references unknown research node '{req}'")
                refs = []
                collect_json_ids(data, refs)
                for ref in refs:
                    if ref.startswith(("sencly:", "sencly_stellaris:")):
                        self.assertIn(ref, valid_ids, f"{path.relative_to(ROOT)} references unregistered id '{ref}'")
        self.assertGreaterEqual(count, 69)

    def test_all_loot_tables_and_block_tags_reference_valid_ids(self):
        valid_ids = registered_ids()
        for path in sorted((ROOT / "src/main/resources/data/sencly/loot_table/blocks").glob("*.json")):
            data = json.loads(path.read_text(encoding="utf-8"))
            refs = []
            collect_json_ids(data, refs)
            for ref in refs:
                if ref.startswith(("sencly:", "sencly_stellaris:")):
                    self.assertIn(ref, valid_ids, f"{path.relative_to(ROOT)} references unregistered id '{ref}'")

        pickaxe = json.loads(
            (ROOT / "src/main/resources/data/minecraft/tags/block/mineable/pickaxe.json").read_text(encoding="utf-8"))
        for val in pickaxe["values"]:
            if val.startswith(("sencly:", "sencly_stellaris:")):
                self.assertIn(val, valid_ids, f"pickaxe tag references unregistered block '{val}'")

    def test_kubejs_stellaris_compat_references_valid_ids(self):
        valid_ids = registered_ids()
        for rel in (
            "pack/kubejs/server_scripts/sencly_stellaris_compat.js",
            "pack/kubejs/server_scripts/sencly_early_parts.js",
        ):
            script = (ROOT / rel).read_text(encoding="utf-8")
            # Strip .id(s('...')) and helper call recipe-id first args so we only check real item/block IDs!
            cleaned = re.sub(r"\.id\(\s*s\('[^']+'\)\s*\)", "", script)
            cleaned = re.sub(r"\b(?:foundry|assemble|powered|make)\(\s*'[^']+'", "fn(''", cleaned)
            for m in re.finditer(r"\bs\('([a-z0-9_]+)'\)", cleaned):
                full = "sencly:" + m.group(1)
                self.assertIn(full, valid_ids, f"{rel} references unregistered item '{full}'")
            for m in re.finditer(r"\bss\('([a-z0-9_]+)'\)", cleaned):
                full = "sencly_stellaris:" + m.group(1)
                self.assertIn(full, valid_ids, f"{rel} references unregistered item '{full}'")

    def test_pack_and_root_mirrors_are_byte_identical(self):
        for rel_dir in ("kubejs/server_scripts", "config/ftbquests/quests"):
            pack_dir = ROOT / "pack" / rel_dir
            root_dir = ROOT / rel_dir
            for src in sorted(pack_dir.rglob("*")):
                if src.is_dir():
                    continue
                rel = src.relative_to(pack_dir)
                dst = root_dir / rel
                self.assertTrue(dst.is_file(), f"Missing mirror file: {dst.relative_to(ROOT)}")
                self.assertEqual(src.read_bytes(), dst.read_bytes(),
                                 f"Mirror out of sync: {rel_dir}/{rel.as_posix()}")

    def test_all_multiblock_blueprints_and_chem_reactions_reference_valid_ids(self):
        valid_ids = registered_ids()
        for rel in (
            "src/main/java/plan/sencly/multiblock/MultiblockBlueprint.java",
            "src/main/java/plan/sencly/ChemicalTower.java",
            "modules/stellaris/src/main/java/plan/sencly/stellaris/Stellaris.java",
        ):
            text = (ROOT / rel).read_text(encoding="utf-8")
            for m in re.finditer(r'"((?:sencly|sencly_stellaris):[a-z0-9_]+)"', text):
                ref = m.group(1)
                if ref in ("sencly:matrix_tower", "sencly:chemical_tower",
                           "sencly_stellaris:star_space", "sencly_stellaris:starship_input",
                           "sencly_stellaris:star_system_sync"):
                    continue
                self.assertIn(ref, valid_ids, f"{rel} references unregistered id '{ref}'")

    def test_all_registered_blocks_have_loot_tables_and_pickaxe_tag(self):
        sencly_blocks = set()
        for java in (ROOT / "src/main/java").rglob("*.java"):
            text = java.read_text(encoding="utf-8")
            consts = dict(re.findall(r'static\s+final\s+String\s+([A-Z0-9_]+)\s*=\s*"([a-z0-9_]+)"', text))
            for pat in (r'registerBlock\(\s*"([a-z0-9_]+)"', r'BLOCKS\.register\(\s*"([a-z0-9_]+)"', r'\bmachine\(\s*"([a-z0-9_]+)"'):
                for m in re.finditer(pat, text):
                    sencly_blocks.add(m.group(1))
            for pat in (r'registerBlock\(\s*([A-Z0-9_]+)\b', r'BLOCKS\.register\(\s*([A-Z0-9_]+)\b'):
                for m in re.finditer(pat, text):
                    if m.group(1) in consts:
                        sencly_blocks.add(consts[m.group(1)])
            for m in re.finditer(r'\bore\(\s*"([a-z0-9_]+)"', text):
                sencly_blocks.add(m.group(1) + "_deposit")

        loot = {p.stem for p in (ROOT / "src/main/resources/data/sencly/loot_table/blocks").glob("*.json")}
        self.assertEqual([], sorted(b for b in sencly_blocks if b not in loot), "Blocks missing loot tables")

        pickaxe = set(json.loads(
            (ROOT / "src/main/resources/data/minecraft/tags/block/mineable/pickaxe.json").read_text(encoding="utf-8")
        )["values"])
        self.assertEqual([], sorted(b for b in sencly_blocks if f"sencly:{b}" not in pickaxe),
                         "Blocks missing mineable/pickaxe tag")

    def test_lang_parity_and_jade_uids_complete(self):
        for res_root in (
            ROOT / "src/main/resources/assets/sencly/lang",
            ROOT / "modules/stellaris/src/main/resources/assets/sencly_stellaris/lang",
        ):
            zh = json.loads((res_root / "zh_cn.json").read_text(encoding="utf-8"))
            en = json.loads((res_root / "en_us.json").read_text(encoding="utf-8"))
            self.assertEqual([], sorted(set(zh) - set(en)), f"{res_root.relative_to(ROOT)} missing in en_us.json")
            self.assertEqual([], sorted(set(en) - set(zh)), f"{res_root.relative_to(ROOT)} missing in zh_cn.json")

        zh_core = json.loads((ROOT / "src/main/resources/assets/sencly/lang/zh_cn.json").read_text(encoding="utf-8"))
        en_core = json.loads((ROOT / "src/main/resources/assets/sencly/lang/en_us.json").read_text(encoding="utf-8"))
        jade_src = (ROOT / "src/main/java/plan/sencly/SenclyJade.java").read_text(encoding="utf-8")
        uids = re.findall(r'fromNamespaceAndPath\("sencly",\s*"([a-z0-9_]+)"\)', jade_src)
        uids += re.findall(r'new Readout\("([a-z0-9_]+)"\)', jade_src)
        for uid in uids:
            key = f"config.jade.plugin_sencly.{uid}"
            self.assertIn(key, zh_core, f"Missing zh_cn Jade config key: {key}")
            self.assertIn(key, en_core, f"Missing en_us Jade config key: {key}")

    def test_no_unused_textures_and_all_item_textures_32x32(self):
        import struct
        java_text = "\n".join(
            p.read_text(encoding="utf-8")
            for p in list((ROOT / "src/main/java").rglob("*.java")) + list((ROOT / "modules").rglob("*.java"))
        )
        for mod, base in (
            ("sencly", ROOT / "src/main/resources/assets/sencly"),
            ("sencly_stellaris", ROOT / "modules/stellaris/src/main/resources/assets/sencly_stellaris"),
        ):
            model_text = "\n".join(p.read_text(encoding="utf-8") for p in (base / "models").rglob("*.json"))
            for png in sorted((base / "textures").rglob("*.png")):
                rel = png.relative_to(base / "textures").with_suffix("").as_posix()
                self.assertTrue(rel in model_text or rel in java_text,
                                f"Unused texture in {mod}: {png.relative_to(ROOT)}")
                if png.parent.name == "item":
                    w, h = struct.unpack(">II", png.read_bytes()[16:24])
                    self.assertEqual((32, 32), (w, h), f"Item texture must be 32x32 GTNH: {png.relative_to(ROOT)}")

    def test_all_registered_items_and_blocks_have_models_and_lang(self):
        valid_ids = registered_ids()
        sencly_blocks = set()
        for java in (ROOT / "src/main/java").rglob("*.java"):
            text = java.read_text(encoding="utf-8")
            consts = dict(re.findall(r'static\s+final\s+String\s+([A-Z0-9_]+)\s*=\s*"([a-z0-9_]+)"', text))
            for pat in (r'registerBlock\(\s*"([a-z0-9_]+)"', r'BLOCKS\.register\(\s*"([a-z0-9_]+)"', r'\bmachine\(\s*"([a-z0-9_]+)"'):
                for m in re.finditer(pat, text):
                    sencly_blocks.add("sencly:" + m.group(1))
            for pat in (r'registerBlock\(\s*([A-Z0-9_]+)\b', r'BLOCKS\.register\(\s*([A-Z0-9_]+)\b'):
                for m in re.finditer(pat, text):
                    if m.group(1) in consts:
                        sencly_blocks.add("sencly:" + consts[m.group(1)])
            for m in re.finditer(r'\bore\(\s*"([a-z0-9_]+)"', text):
                sencly_blocks.add("sencly:" + m.group(1) + "_deposit")

        lang = {
            "sencly": json.loads((ROOT / "src/main/resources/assets/sencly/lang/zh_cn.json").read_text(encoding="utf-8")),
            "sencly_stellaris": json.loads((ROOT / "modules/stellaris/src/main/resources/assets/sencly_stellaris/lang/zh_cn.json").read_text(encoding="utf-8")),
        }
        res = {
            "sencly": ROOT / "src/main/resources/assets/sencly",
            "sencly_stellaris": ROOT / "modules/stellaris/src/main/resources/assets/sencly_stellaris",
        }
        for full in sorted(valid_ids):
            mod, name = full.split(":")
            self.assertTrue((res[mod] / "models/item" / f"{name}.json").is_file(),
                            f"Missing item model JSON for {full}")
            if full in sencly_blocks:
                self.assertTrue((res[mod] / "blockstates" / f"{name}.json").is_file(),
                                f"Missing blockstate JSON for {full}")
            self.assertTrue(f"item.{mod}.{name}" in lang[mod] or f"block.{mod}.{name}" in lang[mod],
                            f"Missing translation key for {full}")

    def test_quest_chapters_have_zero_edge_crossings_and_safe_spacing(self):
        import math
        def ccw(a, b, c):
            return (c[1] - a[1]) * (b[0] - a[0]) > (b[1] - a[1]) * (c[0] - a[0])

        def crosses(p1, p2, p3, p4):
            if p1 in (p3, p4) or p2 in (p3, p4):
                return False
            return ccw(p1, p3, p4) != ccw(p2, p3, p4) and ccw(p1, p2, p3) != ccw(p1, p2, p4)

        chapters = sorted((ROOT / "pack/config/ftbquests/quests/chapters").glob("*.snbt"))
        self.assertEqual(11, len(chapters))
        for ch in chapters:
            text = ch.read_text(encoding="utf-8")
            coords = {}
            edges = []
            for block in re.split(r"\n    \{", text)[1:]:
                qid = re.search(r'\bid:\s*"([0-9A-Fa-f]+)"', block)
                xm = re.search(r'\bx:\s*(-?[0-9.]+)d', block)
                ym = re.search(r'\by:\s*(-?[0-9.]+)d', block)
                if not (qid and xm and ym):
                    continue
                coords[qid.group(1)] = (float(xm.group(1)), float(ym.group(1)))
                dep_m = re.search(r'dependencies:\s*\[([^\]]*)\]', block)
                if dep_m:
                    for dep in re.findall(r'"([0-9A-Fa-f]+)"', dep_m.group(1)):
                        edges.append((dep, qid.group(1)))
            ids = list(coords)
            for i in range(len(ids)):
                for j in range(i + 1, len(ids)):
                    d = math.hypot(coords[ids[i]][0] - coords[ids[j]][0], coords[ids[i]][1] - coords[ids[j]][1])
                    self.assertGreaterEqual(d, 1.4, f"Quests overlap in {ch.name}: {ids[i]} vs {ids[j]} (dist={d:.2f})")
            local_edges = [(a, b) for a, b in edges if a in coords and b in coords]
            for i in range(len(local_edges)):
                a1, b1 = local_edges[i]
                for j in range(i + 1, len(local_edges)):
                    a2, b2 = local_edges[j]
                    self.assertFalse(crosses(coords[a1], coords[b1], coords[a2], coords[b2]),
                                     f"Crossing dependency edges in {ch.name}: {a1}->{b1} crosses {a2}->{b2}")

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
