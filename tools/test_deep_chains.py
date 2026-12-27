"""Manual mid/late-game orders, closed material balances and optional ore routes."""
from collections import Counter
from fractions import Fraction
import json
import re
import unittest

import industry

S, SS = industry.S, industry.SS
PROCESS = S + "process/"
LOOP = PROCESS + "loop_"
RARE = {S + name for name in ("fire_ice", "optical_grating", "spiniform_crystal", "unipolar_magnet")}
ACID, COLD, HOT = S + "sulfuric_solution", S + "coolant", S + "hot_coolant"


def unique(pairs):
    obj = dict(pairs)
    if len(obj) != len(pairs):
        raise ValueError("Duplicate JSON key")
    return obj


def source(name):
    return (industry.CORE / (name + ".java")).read_text("utf-8")


def registered_items():
    # Inspect registrations, not occurrences in hints, other recipes or language files.
    parts = re.search(r"\bALL\s*=\s*\{([^}]+)}", source("ProductionParts"))[1]
    matrices = re.search(r"List\.of\(([^)]+)\)\s*\.forEach\(id -> Sencly\.ITEMS\.registerItem",
                         source("MatrixContent"))[1]
    items = {S + part for part in re.findall(r'"(\w+)"', parts + matrices)}
    for name in ("Sencly", "IndustrialWorks", "ChemicalTower", "DysonSwarm", "Equipment"):
        items.update(S + part for part in re.findall(r'\bpart\("(\w+)"\)', source(name)))
    module = industry.ROOT / "modules/stellaris/src/main/java/plan/sencly/stellaris/StellarisItems.java"
    items.update(SS + part for part in re.findall(r'\bpart\("(\w+)"\)', module.read_text("utf-8")))
    return items


def balance(*orders):
    """Count one normal-speed batch per argument. Keep deficits instead of truncating them at zero."""
    net = Counter()
    for job in orders:
        net.update(industry.results(job))
        net.subtract(industry.costs(job))
    return net


def possible_cycles(orders):
    """Drop any order whose deficit cannot be replaced by the remaining recipes."""
    while orders:
        supplies = {part for net in orders.values() for part, n in net.items() if n > 0}
        subset = {key: net for key, net in orders.items()
                  if all(n >= 0 or part in supplies for part, n in net.items())}
        if len(subset) == len(orders):
            break
        orders = subset
    return orders


class DeepChains(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.catalog = industry.Catalog()
        cls.jobs = industry.read_jobs()
        cls.loops = {key[len(LOOP):]: job for key, job in cls.jobs.items() if key.startswith(LOOP)}
        cls.assets = industry.MODULES[0]
        cls.labels = json.loads((cls.assets / "assets/sencly/lang/zh_cn.json").read_text("utf-8"),
                                object_pairs_hook=unique)

    def test_manual_orders_and_registrations(self):
        items = registered_items()
        fluids = {"minecraft:water"} | {S + f for f in re.findall(r'new Medium\("(\w+)"', source("ProcessFluids"))}
        names = re.search(r"\bNAMES\s*=\s*List\.of\(([^)]+)\)", source("ProcessMachines"))[1]
        stations = set(re.findall(r'"(\w+)"', names))
        topics = set(re.findall(r'new Node\("(\w+)"', source("research/ResearchTree")))
        self.assertTrue(10 <= len(self.loops) <= 14)
        for name, job in self.loops.items():
            with self.subTest(order=name):
                path = self.assets / ("data/sencly/recipe/process/loop_" + name + ".json")
                self.assertEqual(job, json.loads(path.read_text("utf-8"), object_pairs_hook=unique))
                self.assertEqual(job["type"], S + "process")
                self.assertIs(job["requires_selection"], True)
                self.assertIn(job["station"], stations)
                self.assertIn(job["requires"], topics & self.catalog.topics.keys())
                self.assertNotIn("deposit", job)
                self.assertNotEqual(job["station"], "fusion_station")
                self.assertNotIn("neoforge:conditions", job)
                self.assertTrue(industry.costs(job) and industry.results(job))
                label = self.labels["process.sencly.loop_" + name]
                self.assertRegex(label, r"[\u4e00-\u9fff]")
                self.assertEqual(label, self.labels["process.sencly.process_loop_" + name])
                for field, limit in (("ticks", 24000), ("rate", 64000), ("stages", 4)):
                    value = job.get(field, 1) if field == "stages" else job[field]
                    self.assertIs(type(value), int)
                    self.assertTrue(1 <= value <= limit, field)
                w = job["window"]
                for unit, limit in (("k", 20000), ("bar", 500)):
                    self.assertTrue(1 <= w["min_" + unit] <= w["max_" + unit] <= limit)
                for group, slots in (("inputs", 8), ("products", 4), ("feeds", 4), ("discharges", 4)):
                    parts = job.get(group, [])
                    self.assertLessEqual(len(parts), slots)
                    self.assertEqual(len(parts), len({p["id"] for p in parts}))
                    liquid = group in ("feeds", "discharges")
                    for p in parts:
                        self.assertIn(p["id"], fluids if liquid else items)
                        q = p["amount" if liquid else "count"]
                        self.assertIs(type(q), int)
                        self.assertTrue(1 <= q <= (16000 if liquid else 64))
                if "catalyst" in job or "life" in job:
                    cat = job["catalyst"]
                    self.assertIn(cat["id"], items)
                    self.assertNotIn(cat["id"], industry.costs(job))
                    self.assertEqual(cat["count"], 1)
                    self.assertTrue(1 <= job["life"] <= 10000)

    def test_real_stages_inlets_and_parallel_tanks(self):
        for name, job in self.loops.items():
            with self.subTest(order=name):
                station = job["station"]
                tier = job.get("stages", 1)
                if station == "electrolyzer":
                    self.assertEqual(tier, 1)
                    self.assertLessEqual(job["rate"], 4000)
                else:
                    site = self.catalog.sites[industry.station(job)]
                    upgrade = site.inlet_upgrade(self.catalog.buses, job)
                    if upgrade:
                        self.assertIn(upgrade, self.catalog.buses)
                # ProcessPlant can run eight array orders or four reactor orders after expansion.
                lanes = {"processing_array": 8, "chemical_reactor": 4, "wash_plant": 2}.get(station, 1)
                for f in job.get("feeds", []) + job.get("discharges", []):
                    boost = 50 if f["id"] in (COLD, HOT) else 0
                    self.assertLessEqual((f["amount"] + boost) * lanes, 16000)
                self.assertLessEqual(sum((p["count"] * lanes + 63) // 64 for p in job.get("inputs", [])), 8)
                stacks = sum((p["count"] * lanes + 63) // 64 for p in job.get("products", []))
                self.assertLessEqual(stacks + bool(job.get("life")), 4)  # spent catalyst uses a slot

    def test_titanium_reflux(self):
        wash, leach, regen, blast = (self.loops[k] for k in (
            "titanium_counterwash", "titanium_acid_leach", "acid_regeneration", "alloy_reflux_smelt"))
        feed = 2 * industry.costs(leach)[ACID]
        self.assertEqual(Fraction(industry.results(regen)[ACID], feed), Fraction(4, 5))
        self.assertEqual(industry.costs(regen)[S + "spent_wash"], 1800)
        self.assertEqual(leach["catalyst"]["id"], S + "nickel_mesh")
        self.assertEqual(leach["life"], 24)
        # The 2:2:1:1 run returns its full wash-water charge and needs 200 mB of new acid.
        net = balance(wash, wash, leach, leach, regen, blast)
        self.assertEqual(net, Counter({
            S + "titaniferous_sand": -16, S + "nickel_sulfide": -4, ACID: -200,
            S + "graphite": -4, S + "graphene": -2, S + "oxygen": -1500, S + "hydrogen": -250,
            SS + "titanium_dust": 24, S + "alloy_steel": 32, S + "synthesis_gas": 1500,
            COLD: -500, HOT: 500,
        }))
        base = self.jobs[PROCESS + "steel_blast"]
        self.assertEqual(net[S + "alloy_steel"], 2 * industry.results(base)[S + "alloy_steel"])
        self.assertGreater(blast["rate"], self.catalog.buses[S + "plant_power_inlet"])

    def test_no_acid_or_coolant_amplification(self):
        # Potential in mB of acid. Copper/nickel plating returns 350 from a 500 mB leach;
        # the residue can therefore carry at most 150. Ordinary wash water carries zero.
        # Account for residue -> nickel concentrate -> SO2 -> SO3 -> acid as well.
        acid_value = {
            ACID: 1, S + "sulfuric_acid": 500, S + "leach_residue": 150,
            S + "nickel_solution": Fraction(350, 1000), S + "copper_solution": Fraction(350, 1000),
            S + "sulfur_dioxide": 2, S + "sulfur_trioxide": 2, S + "sulfur_dust": 500,
            S + "nickel_concentrate": 750, S + "nickel_sulfide": 750,
        }
        # Additive bounds hold for *any* mixture of old and new processes and batch sizes.
        candidates = {}
        for key, job in self.jobs.items():
            net = balance(job)
            if job.get("life"):
                # Include long-run wear and the extra spent item emitted by PlantStock.
                wear = Fraction(1, job["life"])
                net[job["catalyst"]["id"]] -= wear
                net[S + "spent_catalyst"] += wear
            acid_gain = sum(net[k] * v for k, v in acid_value.items())
            if key == PROCESS + "field_sulfide":
                self.assertEqual(job["deposit"], S + "sulfide_deposit")
            else:
                self.assertLessEqual(acid_gain, 0, key)
                if acid_gain == 0 and not job.get("deposit"):
                    candidates[key] = net
            if key == PROCESS + "coolant":  # fresh fluid made from external distillate
                self.assertLess(net[S + "distillate"], 0)
                self.assertFalse({COLD, HOT} & industry.costs(job).keys())
            else:
                self.assertLessEqual(net[COLD] + net[HOT], 0, key)
            if key.startswith(LOOP):
                self.assertEqual(net[COLD] + net[HOT], 0, key)

        # With no fresh ore, any closed material farm must have zero acid loss. Prune
        # missing supplies, then apply the same argument to water and its carriers.
        balanced = {}
        for key, net in possible_cycles(candidates).items():
            water_gain = net["minecraft:water"] + net[S + "spent_wash"] + net[S + "hydrogen"]
            self.assertLessEqual(water_gain, 0, key)
            if water_gain == 0:
                balanced[key] = net
        self.assertFalse([k for k in possible_cycles(balanced) if k.startswith(LOOP)])

    def test_two_lens_batches_share_one_photon_cycle(self):
        lens, pair, chill = (self.loops[k] for k in ("cryo_graviton", "cryo_antimatter", "closed_chiller"))
        old = self.jobs[SS + "process/fabricate_lens"]
        self.assertEqual(industry.costs({"inputs": lens["inputs"]}), industry.costs({"inputs": old["inputs"]}))
        self.assertEqual(balance(lens)[S + "graviton_lens"], 2 * balance(old)[S + "graviton_lens"])
        loads = balance(lens, lens, pair)
        self.assertEqual((loads[HOT], loads[COLD], loads[S + "hydrogen"]), (4000, -4000, 0))
        self.assertEqual((loads[S + "critical_photon"], loads[S + "antimatter"]), (-8, 6))
        self.assertEqual(balance(chill), Counter({HOT: -4000, COLD: 4000, "minecraft:water": -250}))
        for job in (lens, pair):
            self.assertGreater(balance(job)[HOT], 0)
            self.assertLess(balance(job)[COLD], 0)

    def test_rare_yields_and_shared_returns(self):
        routes = {
            "fire_ice_reforming": ("fire_ice", {"graphene": 12, "hydrogen": 2000}),
            "optical_lamination": ("optical_grating", {"casimir_crystal": 8, "photonic_core": 4}),
            "spiniform_braiding": ("spiniform_crystal", {"carbon_nanotube": 16, "pressure_frame": 3}),
            "unipolar_container": ("unipolar_magnet", {"particle_container": 8}),
            "unipolar_ring": ("unipolar_magnet", {"superconducting_ring": 8}),
            "unipolar_warper": ("unipolar_magnet", {"space_warper": 18}),
        }
        for name, job in self.loops.items():
            minerals = RARE & industry.costs(job).keys()
            if name not in routes:
                self.assertFalse(minerals, name)
                continue
            ore, products = routes[name]
            self.assertEqual(minerals, {S + ore}, name)
            net = balance(job)
            self.assertEqual(net[S + ore], -4, name)
            for part, q in products.items():
                self.assertEqual(net[S + part], q, name)
        net = balance(*(self.loops[k] for k in routes), self.loops["cryo_graviton"], self.loops["closed_chiller"])
        for k in ("hydrogen", "pressure_frame", "graviton_lens", "hot_coolant", "coolant"):
            self.assertEqual(net[S + k], 0, k)

    def test_regular_game_without_ores_or_locked_orders(self):
        # Removing the shortcuts before solving rules out indirect dependencies and circular recipes.
        ordinary = {k: j for k, j in self.jobs.items() if not j.get("requires_selection")
                    and not (industry.costs(j).keys() & RARE)}
        graph = industry.ProductionGraph(self.catalog, ordinary)
        reached = graph.solve(RARE).keys()
        self.assertFalse({"tech:" + k for k in self.catalog.topics} - reached)
        for name, job in self.loops.items():
            with self.subTest(order=name):
                self.assertFalse(industry.costs(job).keys() - RARE - reached)
                self.assertIn(industry.station(job), reached)
                self.assertIn("tech:" + job["requires"], reached)
                if "catalyst" in job:
                    self.assertIn(job["catalyst"]["id"], reached)
                for output in industry.results(job):
                    self.assertIn(output, reached)
                    self.assertTrue(any(edge.name in ordinary and edge.needs <= reached
                                        and balance(ordinary[edge.name])[output] > 0
                                        for edge in graph.producers[output]), output)


if __name__ == "__main__":
    unittest.main()
