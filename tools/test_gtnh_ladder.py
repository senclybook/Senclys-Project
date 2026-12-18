"""Semantic guard for the GTNH-style MV..LuV ladder and DSP endgame materials.

Unlike test_pack_integrity.py (which guards ids/models/lang), this test guards the *progression
logic*: advanced recipes must use tier-appropriate parts, the endgame chain must stay wired,
and preflight's KubeJS hash must track the actual script.
"""
import hashlib
import json
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
RECIPE_DIRS = [
    ROOT / "src/main/resources/data/sencly/recipe",
    ROOT / "modules/stellaris/src/main/resources/data/sencly_stellaris/recipe",
]

TIERS = [
    ("lv", None, "oritech:steel_ingot", "sencly:copper_wire", "sencly:circuit"),
    ("mv", "energy", "oritech:electrum_ingot", "sencly:cable_mv", "sencly:circuit_mv"),
    ("hv", "structure", "sencly:structure_substrate", "sencly:cable_hv", "sencly:circuit_hv"),
    ("ev", "planetary_logistics", "sencly_stellaris:titanium_alloy", "sencly:cable_ev", "sencly:circuit_ev"),
    ("iv", "gravity_matrix", "sencly:crystal_lattice", "sencly:cable_iv", "sencly:circuit_iv"),
    ("luv", "dyson_swarm", "sencly:carbon_nanotube", "sencly:cable_luv", "sencly:circuit_luv"),
]

# The early "iron + copper + redstone" generation. It stays valid for Steam/early-LV machines
# and for raw-material recipes (e.g. cable_mv is made from copper_wire), but must never appear
# in a late-tier machine or part recipe again.
LEGACY = {
    "sencly:machine_frame", "sencly:coil", "sencly:copper_wire", "sencly:motor",
    "sencly:circuit", "sencly:processor", "sencly:vacuum_tube", "sencly:machine_casing",
    "sencly:turbine", "sencly:energy_substrate",
}
LATE = {
    "planetary_logistics", "interstellar_logistics", "information_matrix", "gravity_matrix",
    "dyson_swarm", "antimatter_engineering", "annihilation_containment", "universe_matrix",
    "artificial_star",
}


def recipe_items(path: Path):
    d = json.loads(path.read_text(encoding="utf-8"))
    items = []
    for v in d.get("key", {}).values():
        if isinstance(v, dict) and "item" in v:
            items.append(v["item"])
    for v in d.get("ingredients", []):
        if isinstance(v, dict) and "item" in v:
            items.append(v["item"])
    for v in d.get("results", []):
        if isinstance(v, dict) and "id" in v:
            items.append(v["id"])
    return d, items


def all_recipes():
    out = {}
    for folder in RECIPE_DIRS:
        for path in sorted(folder.glob("*.json")):
            out[path.stem] = (path, *recipe_items(path))
    return out


class GtnhLadderTests(unittest.TestCase):
    def test_component_recipes_switch_material_per_tier(self):
        recipes = all_recipes()
        families = {"motor": [" A ", "ABA", " C "], "pump": [" A ", "ACA", " B "],
                    "piston": ["AAA", " B ", " C "], "conveyor": [" A ", " B ", "ACA"],
                    "robot_arm": [" A ", " C ", "ABA"]}
        for key, gate, mat, cable, circuit in TIERS:
            for family, pattern in families.items():
                rid = f"{family}_{key}"
                self.assertIn(rid, recipes, f"missing tier recipe {rid}")
                _, data, _items = recipes[rid]
                self.assertEqual(data.get("requires"), gate, rid)
                self.assertEqual(data.get("type"), "minecraft:crafting_shaped" if gate is None else "sencly:research_shaped", rid)
                self.assertEqual(data["pattern"], pattern, rid)
                got = {k: v["item"] for k, v in data["key"].items()}
                self.assertEqual(got, {"A": mat, "B": cable, "C": circuit}, rid)

    def test_refit_costs_preserve_tiers_and_no_component_is_stranded(self):
        recipes = all_recipes()
        for family in ("motor", "pump", "piston", "conveyor", "robot_arm"):
            for prev, target in zip(TIERS, TIERS[1:]):
                rid = family + "_" + target[0]
                _, spec, _ = recipes["refit_" + rid]
                self.assertEqual(spec["requires"], target[1])
                self.assertEqual(spec["result"], {"id": "sencly:" + rid, "count": 2})
                self.assertEqual(spec["key"]["X"]["item"], "sencly:" + family + "_" + prev[0])
                for k in "ABC":
                    self.assertEqual(spec["key"][k], recipes[rid][1]["key"][k])
            self.assertTrue(any("sencly:" + family + "_luv" in items for _, _, items in recipes.values()))

    def test_cables_circuits_hulls_are_strictly_tiered(self):
        recipes = all_recipes()
        for key, gate, mat, cable, circuit in TIERS:
            if key == "lv":
                continue
            for family, expected_gate in (("cable", gate), ("circuit", gate), ("hull", gate)):
                rid = f"{family}_{key}"
                self.assertIn(rid, recipes, f"missing {rid}")
                self.assertEqual(recipes[rid][1].get("requires"), expected_gate, rid)
        # cable ladder feeds the next tier from the previous tier's cable
        for prev, nxt in zip(["cable_mv", "cable_hv", "cable_ev", "cable_iv"],
                             ["cable_hv", "cable_ev", "cable_iv", "cable_luv"]):
            _, _data, items = recipes[nxt]
            self.assertIn("sencly:" + prev, items, f"{nxt} must consume {prev}")
        # circuit ladder feeds the next tier from the previous tier's circuit
        for prev, nxt in zip(["circuit_mv", "circuit_hv", "circuit_ev", "circuit_iv"],
                             ["circuit_hv", "circuit_ev", "circuit_iv", "circuit_luv"]):
            _, _data, items = recipes[nxt]
            self.assertIn("sencly:" + prev, items, f"{nxt} must consume {prev}")

    def test_late_recipes_never_fall_back_to_legacy_parts(self):
        offenders = []
        for rid, (path, data, items) in all_recipes().items():
            if data.get("requires") not in LATE:
                continue
            bad = sorted(set(items) & LEGACY)
            if bad:
                offenders.append(f"{rid}: {bad}")
        self.assertEqual([], offenders, "late recipes still use legacy parts: " + "; ".join(offenders))

    def test_endgame_items_and_research_chain_are_wired(self):
        recipes = all_recipes()
        self.assertIn("artificial_star_core", recipes)
        self.assertEqual(recipes["artificial_star_core"][1].get("requires"), "artificial_star")
        gen = (ROOT / "src/main/java/plan/sencly/GtnhParts.java").read_text(encoding="utf-8")
        for iid in ("annihilation_sphere", "antimatter_fuel_rod", "critical_photon"):
            self.assertIn(f'Sencly.part("{iid}")', gen, iid)
        # matrix_white is registered once in MatrixContent (the six coloured matrices); GtnhParts must NOT duplicate it.
        self.assertNotIn("matrix_white", gen)
        self.assertIn("\"matrix_white\"", (ROOT / "src/main/java/plan/sencly/MatrixContent.java").read_text(encoding="utf-8"))
        chem = (ROOT / "src/main/java/plan/sencly/ChemicalTower.java").read_text(encoding="utf-8")
        for rid in ("graphene_exfoliation", "carbon_nanotube", "organic_crystal", "titanium_crystal",
                    "casimir_crystal", "strange_matter", "antimatter", "critical_photon",
                    "annihilation_sphere", "antimatter_fuel_rod"):
            self.assertIn(f'new Reaction("{rid}"', chem, f"missing ChemicalTower reaction {rid}")
        tree = (ROOT / "src/main/java/plan/sencly/research/ResearchTree.java").read_text(encoding="utf-8")
        for node in ("antimatter_engineering", "annihilation_containment", "universe_matrix", "artificial_star"):
            self.assertIn(f'new Node("{node}"', tree, f"missing research node {node}")
        mill = (ROOT / "src/main/java/plan/sencly/MatrixManufacturer.java").read_text(encoding="utf-8")
        self.assertIn('new Batch("sencly:matrix_white"', mill)
        self.assertIn('case "sencly:matrix_white" -> "universe_matrix"', mill)
        # all 59 generated items must be registered through part("...") so integrity can see them
        self.assertEqual(58, gen.count("Sencly.part("))  # matrix_white is owned by MatrixContent

    def test_particle_container_uses_tier_parts_and_preflight_hash_matches(self):
        for rel in ("kubejs/server_scripts/sencly_industry.js", "pack/kubejs/server_scripts/sencly_industry.js"):
            text = (ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("s('hull_hv')", text)
            self.assertNotIn("{T:s('turbine'), F:frame, C:copper}", text)
        actual = hashlib.sha256((ROOT / "kubejs/server_scripts/sencly_industry.js").read_text(encoding="utf-8-sig").strip().encode("utf-8")).hexdigest()
        preflight = (ROOT / "tools/onboarding/preflight.py").read_text(encoding="utf-8")
        self.assertIn(actual, preflight, "preflight.py ASSEMBLY_SCRIPTS hash is stale")

    def test_quest_chapter_covers_endgame_and_mirrors(self):
        for rel in ("config/ftbquests/quests/chapters/stage_ladder.snbt",
                    "pack/config/ftbquests/quests/chapters/stage_ladder.snbt"):
            text = (ROOT / rel).read_text(encoding="utf-8")
            self.assertIn("sencly:matrix_white", text)
            self.assertIn("sencly:antimatter_fuel_rod", text)
            self.assertEqual(31, text.count("optional: true"))

    def test_tiered_energy_hatches_upgrade_chain(self):
        recipes = all_recipes()
        expected = {
            "energy_hatch_mv": ("energy", "energy_hatch"),
            "energy_hatch_hv": ("structure", "energy_hatch_mv"),
            "energy_hatch_ev": ("planetary_logistics", "energy_hatch_hv"),
        }
        for hatch, (gate, previous) in expected.items():
            self.assertIn(hatch, recipes, hatch)
            data, items = recipes[hatch][1], recipes[hatch][2]
            self.assertEqual(data.get("requires"), gate, hatch)
            self.assertIn("sencly:" + previous, items, f"{hatch} must upgrade from {previous}")
            tier = hatch.rsplit("_", 1)[1]
            for prefix in ("hull_", "cable_", "circuit_"):
                self.assertIn("sencly:" + prefix + tier, items, f"{hatch} must use {prefix}{tier}")
        blocks = (ROOT / "src/main/java/plan/sencly/multiblock/MultiblockBlocks.java").read_text(encoding="utf-8")
        for block in ("ENERGY_HATCH_MV", "ENERGY_HATCH_HV", "ENERGY_HATCH_EV"):
            self.assertIn(f'registerBlock("energy_hatch_{block.split("_")[-1].lower()}"', blocks)
            self.assertIn(f"{block}.get()", blocks)
        self.assertIn("TIER_CAPACITY = {64_000, 256_000, 1_024_000, 4_096_000}", blocks)
        self.assertIn("TIER_RATE = {1_000, 4_000, 16_000, 64_000}", blocks)
        bp = (ROOT / "src/main/java/plan/sencly/multiblock/MultiblockBlueprint.java").read_text(encoding="utf-8")
        self.assertIn('case "sencly:energy_hatch", "sencly:energy_hatch_mv", "sencly:energy_hatch_hv", "sencly:energy_hatch_ev" -> true;', bp)


if __name__ == "__main__":
    unittest.main()
