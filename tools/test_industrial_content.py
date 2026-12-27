"""Progression invariants, with control mutations that must actually break the graph."""
import copy
import re
import unittest
from collections import defaultdict

import candidate_data
import evidence
import industry
import story

S, SS = industry.S, industry.SS
work = industry.machine


class Chain(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.data = industry.Catalog()
        cls.g = industry.ProductionGraph(cls.data)
        cls.chapters, cls.steps = story.log()
        cls.wave = candidate_data.playable(cls.g, cls.steps)

    def test_all_routes_and_research(self):
        g, wave = self.g, self.wave
        self.assertGreaterEqual(len(self.data.topics), 40)
        self.assertEqual(6, len(self.data.study))
        self.assertGreaterEqual(len({s.controller for s in self.data.sites.values()}), 18)
        self.assertTrue(all(any(t.costs[i] for t in self.data.topics.values()) for i in range(6)))
        self.assertFalse([k for k in self.data.topics if "tech:" + k not in wave])
        self.assertFalse([s for s in self.data.sites if s not in wave])
        self.assertFalse(candidate_data.unproven(g, self.steps, wave)[:10])
        self.assertFalse([k for k, missing in g.missing(wave)
                          if not k.startswith("alternative/") and not (
                              (k == "sencly:process/acid_return" or
                               k.startswith("commission/") and k.endswith("/sencly:process/acid_return"))
                              and set(missing) == {"sencly:sulfuric_acid"})], list(g.missing(wave))[:12])
        for name in ("recovery", "throughput"):
            self.assertIn("tech:parallel_fabrication", g.solve({"tech:" + name}))
        self.assertNotIn("tech:parallel_fabrication", g.solve({"tech:recovery", "tech:throughput"}))
        peace = g.solve({"proof:defense", "proof:stormbreak"})
        self.assertFalse([s.title for s in self.steps.values() if not s.optional and "quest:" + s.id not in peace])

    def test_first_ship_is_local_and_requires_the_yard(self):
        forbidden = {S + key for key in ("prism_deposit", "ironsand_deposit", "titanium_deposit", "space_warper",
                                        "warp_drive", "interstellar_tower", "maglev_belt", "routing_data")}
        forbidden.update({SS + "titanium_ingot", SS + "raw_titanium", SS + "titanium_alloy", "proof:alien_landing",
                          "proof:sample_return", "tech:titanium_metallurgy", "tech:planetary_logistics"})
        local = self.g.solve(forbidden)
        self.assertIn(SS + "starship", local)
        self.assertIn("proof:ground_test", local)
        self.assertIn(S + "propellant", local)
        self.assertNotIn("tech:gravity_matrix", local)
        for event in ("ground_test+starship", "orbit_departure"):
            self.assertIn("quest:" + next(s.id for s in self.steps.values() if s.proof == event), local)
        for link in (work("shipyard"), work("lithography_array"), "tech:interstellar_flight", S + "flight_computer"):
            with self.subTest(disabled=link):
                self.assertNotIn(SS + "starship", self.g.solve({link}))
        edges = self.g.producers[SS + "starship"]
        # Only the yard can issue a first ship. A field dock reuses its manifest
        # and consumes the yard's ground-test proof, even with all technologies known.
        first = [e for e in edges if "proof:ground_test" not in e.needs]
        repeat = [e for e in edges if "proof:ground_test" in e.needs]
        self.assertEqual(len(first), 1)
        self.assertEqual(len(repeat), 1)
        self.assertIn(work("shipyard"), first[0].needs)
        self.assertIn(work("orbital_bench"), repeat[0].needs)
        self.assertNotIn("proof:ground_test", repeat[0].gives)
        certificate, = self.g.producers["proof:ground_test"]
        self.assertIn("proof:order_process_first_ship", certificate.needs)
        self.assertNotIn("proof:ground_test", self.g.solve({work("shipyard")}))
        self.assertTrue(first[0].needs - {work("shipyard")} <= repeat[0].needs)
        ship = self.g.jobs[first[0].name]
        self.assertEqual(ship["station"], "shipyard")
        self.assertEqual(len(ship["inputs"]), 24)
        self.assertEqual(len(set(i["id"] for i in ship["inputs"])), 24)
        self.assertTrue({S + "hydrogen", S + "propellant"} <= set(industry.costs(ship)))

    def test_stages_and_no_unowned_gates(self):
        early = self.g.solve({"tech:energy"})
        for item in ("miner", "belt", "matrix_lab", "power_data"):
            self.assertIn(S + item, early)
        self.assertNotIn(S + "timing_belt", early)
        self.assertNotIn(S + "timing_belt", self.g.solve({"tech:mechanization"}))
        self.assertNotIn(S + "maglev_belt", self.g.solve({"tech:planetary_logistics"}))
        self.assertNotIn(S + "pair_loader", self.g.solve({"tech:throughput"}))
        for key, job in self.g.jobs.items():
            gate = job.get("requires")
            if gate:
                self.assertIn(gate, self.data.topics, key)
            for product in industry.results(job):
                required = self.data.products.get(product.replace("sencly:pallet_", "sencly:"))
                if not required:
                    continue
                self.assertIn(job["type"], {S + k for k in ("process", "fabrication", "assembly", "research_shaped")},
                              f"Unowned process {key} produces {product} ({required})")
                if job["type"] == S + "research_shaped":
                    self.assertTrue(gate, key)
        self.assertFalse([j for j in self.g.jobs.values() if j.get("station") in ("orbital_line", "lithography_array",
                         "shipyard", "fusion_station") and ("minecraft:iron_ingot" in industry.costs(j))])

    def test_fabrication_checks_peak_before_discount_and_caps_the_bus(self):
        line = self.data.sites[work("orbital_line")]
        buses = self.data.buses
        self.assertEqual(line.capacity(buses), 8000)
        self.assertIsNone(line.inlet_upgrade(buses, self.g.jobs[S + "grid_power_inlet"]))
        for key in (S + "interstellar_tower", SS + "logistics_vessel", S + "superconducting_ring"):
            with self.subTest(key=key):
                job = self.g.jobs[key]
                self.assertLessEqual(job["rate"], line.capacity(buses))
                self.assertEqual(line.inlet_upgrade(buses, job), S + "grid_power_inlet")
                self.assertIn(S + "grid_power_inlet", next(e.needs for e in self.g.edges if e.name == key))
        core = self.g.jobs[S + "artificial_star_core"]
        large = self.data.sites[industry.station(core)]
        self.assertEqual(large.tier, 4)
        self.assertEqual(large.inlet_upgrade(buses, core), S + "transit_power_inlet")
        # A full-rate port is still needed when the discounted total fits the default hatches.
        self.assertEqual(large.demand(dict(core, rate=5000)), 3800)
        self.assertEqual(large.inlet_upgrade(buses, dict(core, rate=5000)), S + "grid_power_inlet")
        self.assertEqual(large.inlet_upgrade(buses, core, 3), "unattainable power")

    def test_process_inlets_use_discounted_batch_demand_and_combined_rating(self):
        buses = self.data.buses
        for order, tier, single, full, extra in (
            ("nanotube_deposition", 3, 992, 2974, None),
            ("casimir_reflux", 4, 1125, 4500, S + "plant_power_inlet"),
        ):
            with self.subTest(order=order):
                key = S + "process/" + order
                recipe = self.g.jobs[key]
                tower = self.data.sites[work("chemical_reactor", tier)]
                self.assertEqual(tower.demand(recipe), single)
                self.assertEqual(tower.demand(recipe, tier), full)
                self.assertEqual(tower.inlet_upgrade(buses, recipe), extra)
                self.assertEqual(tower.inlet_upgrade(buses, recipe, 2), S + "plant_power_inlet")
                needs = next(e.needs for e in self.g.edges if e.name == key)
                self.assertEqual(needs.intersection(buses), {extra} if extra else set())
        warper = self.g.jobs[S + "process/warper_continuous"]
        array = self.data.sites[industry.station(warper)]
        self.assertEqual(array.capacity(buses), 32000)
        self.assertIsNone(array.inlet_upgrade(buses, warper, 4))
        self.assertIsNone(array.inlet_upgrade(buses, dict(warper, rate=32000)))
        self.assertEqual(array.inlet_upgrade(buses, warper, 8), S + "transit_power_inlet")
        reactor = self.g.jobs[S + "process/fusion"]
        self.assertIsNone(self.data.sites[industry.station(reactor)].inlet_upgrade(buses, reactor))

    def test_partial_orders_and_irreversible_material_flow(self):
        g = self.g
        uses = candidate_data.classifications(g)
        for key in sorted(candidate_data.component_ids()):
            with self.subTest(item=key):
                self.assertIn(key, self.wave)
                self.assertFalse(candidate_data.reciprocal_only(g, key, uses.get(key)), uses.get(key))
                if key.startswith("sencly:pallet_"):
                    part = key.removeprefix("sencly:pallet_")
                    self.assertEqual({S + part: 9}, industry.costs(g.jobs[key]))
                    reverse = g.jobs["sencly:unpack_" + part]
                    self.assertEqual({key: 1}, industry.costs(reverse))
                    self.assertEqual({S + part: 9}, industry.results(reverse))
        for name in ("feed_pump", "hydraulic_clamp", "roller_set", "guide_rail", "pick_head", "routing_chip"):
            self.assertTrue(uses[S + name])

    def test_not_a_count_only_check(self):
        jobs = copy.deepcopy(self.g.jobs)
        del jobs["sencly_stellaris:process/first_ship"]
        edited = industry.ProductionGraph(self.data, jobs)
        wave = candidate_data.playable(edited, self.steps)
        broken = candidate_data.unproven(edited, self.steps, wave)
        self.assertTrue(any(q["proof"] == "ground_test+starship" for q in broken))
        jobs = copy.deepcopy(self.g.jobs)
        jobs["sencly_stellaris:process/first_ship"]["requires"] = "titanium_metallurgy"
        self.assertNotIn(SS + "starship", industry.ProductionGraph(self.data, jobs).solve())

    def test_boat_and_sector_provenance(self):
        for name in ("field_titanium", "raw_titanium_sort", "titanium_pickling"):
            job = self.g.jobs[SS + "process/" + name]
            self.assertFalse(any(k.startswith("stellaris:") for k in industry.costs(job)))
        for product in (SS + "raw_titanium", SS + "titanium_alloy", S + "orbital_line"):
            self.assertNotIn(product, self.g.solve({"proof:alien_landing", S + "ironsand_deposit", S + "titanium_deposit"}))
        self.assertNotIn(S + "prism_schist", self.g.solve({S + "space_warper"}))
        self.assertNotIn("tech:remote_power", self.g.solve({S + "deep_space_data"}))

    def test_every_site_reaches_a_work_order_or_a_field_action(self):
        for key, site in self.data.sites.items():
            self.assertEqual(site.count, 1 + sum(site.parts.values()), key)
            self.assertIn(site.controller, self.wave)
            for part in site.parts:
                self.assertIn(part, self.wave)
            self.assertRegex(site.dimensions, r"^\d+×\d+×\d+$")
            if site.tier == 1:
                self.assertTrue(any(n in self.g.users for n, candidate in self.data.sites.items()
                                    if candidate.controller == site.controller), site.name)
        self.assertGreater(self.data.sites[work("interstellar_tower")].count, 2000)
        self.assertGreater(self.data.sites[work("planetary_tower")].count, 400)

    def test_all_book_links_issued_by_real_operations(self):
        grouped = defaultdict(set)
        for job_id, job in self.g.jobs.items():
            if job.get("type") == "sencly:process":
                event = "order_" + job_id.split(":")[1].replace("/", "_")
                grouped[event].add(job_id)
        for key, items in grouped.items():
            self.assertEqual(1, len(items), key)
        for s in self.steps.values():
            self.assertTrue(s.optional or s.proof != "-", s.title)
            for parent in s.parents:
                self.assertIn(parent, self.steps)
                self.assertTrue(s.optional or not self.steps[parent].optional, s.title)
            if s.proof == "-":
                continue
            for name in re.split("[+|]", s.proof):
                if name.startswith("tech."):
                    self.assertIn(name[5:], self.data.topics, s.title)
                else:
                    self.assertIn("proof:" + name, self.wave, s.title)
                    if name.startswith("order_process_"):
                        self.assertIn(name, grouped)
        self.assertEqual(len(list(evidence.routes())), len(dict(evidence.routes())))


if __name__ == "__main__":
    unittest.main()
