"""Progression and IO contracts of the compact machines and their full-scale counterparts."""
import unittest

import catalog
import industry as ind

S = ind.S
work = ind.machine


class ProcessSeries(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.catalog = ind.Catalog()
        cls.cells = cls.catalog.cells
        cls.graph = ind.ProductionGraph(cls.catalog)
        cls.jobs = cls.graph.jobs
        cls.labels = catalog.local_names()

    def test_reachable_without_exotics(self):
        normal = self.graph.solve({S + k for k in (
            "fire_ice", "optical_grating", "spiniform_crystal", "unipolar_magnet")})
        for unit in self.cells.values():
            with self.subTest(device=unit.key):
                key = S + unit.key
                self.assertIn(key, normal)
                self.assertIn(work(key), normal)
                self.assertIn(self.catalog.products[key], self.catalog.topics)
                self.assertTrue(self.labels["block.sencly." + unit.key])
                self.assertTrue(self.labels["tip.sencly." + unit.key])
                self.assertTrue(self.labels["tip.sencly." + unit.key + ".2"])
                if not unit.inlet:
                    self.assertIn(work(key, 2), normal)
                    short, long = (self.catalog.sites[work(key, n)] for n in (1, 2))
                    self.assertGreater(long.count, short.count)
                    self.assertEqual(short.gate, long.gate)
                    self.assertGreaterEqual(long.capacity(self.catalog.buses), short.capacity(self.catalog.buses))
                else:
                    self.assertNotIn(work(key), self.catalog.sites)
                    if unit.key == "casting_pot":
                        self.assertEqual(unit.source, "oritech:foundry_block")
                        self.assertIn(work("casting_line"), self.catalog.sites)
                    else:
                        self.assertIn(work(unit.source), self.catalog.sites)
                    self.assertIn(unit.inlet, self.catalog.buses.values())

    def test_pairs_and_calibration(self):
        self.assertEqual({"casting_pot", "crusher", "refiner", "mineral_separator", "electrolyzer", "sequencer",
                          "servo_press", "vacuum_furnace", "oil_derrick", "equipment_bench", "assembler"},
                         {c.source for c in self.cells.values() if not c.inlet})
        self.assertEqual({"oritech:foundry_block", "wash_plant", "chemical_reactor", "fractionator", "reaction_plant", "blast_stack",
                          "processing_array", "induction_furnace", "lithography_array", "orbital_line",
                          "shipyard", "fusion_station"}, {c.source for c in self.cells.values() if c.inlet})
        labels = set()
        for unit in self.cells.values():
            jobs = {k: j for k, j in self.jobs.items() if unit.accepts(k, j) or j.get("station") == unit.key}
            self.assertTrue(jobs, unit.key)
            labels.update(jobs)
            if not unit.programs:
                continue
            self.assertCountEqual(unit.programs, [key.split(":", 1)[1] for key in jobs])
            self.assertIn(f"{unit.stages} 段", self.labels["tip.sencly." + unit.key + ".2"])
            recipe = self.jobs[S + "process/calibrate_" + unit.key]
            self.assertIs(recipe["requires_selection"], True)
            self.assertEqual(work(unit.source, unit.stages), ind.station(recipe))
            self.assertEqual({S + unit.key: 1}, dict(ind.results(recipe)))
            self.assertFalse(any(c.accepts(S + "process/calibrate_" + unit.key, recipe) for c in self.cells.values()))
        for key, job in self.jobs.items():
            if job["type"] not in {S + "assembly", S + "process", S + "fabrication"}:
                continue
            # Field extraction already has portable miners. A specialist cannot commission itself.
            if job.get("station") == "mining_field" or key.startswith(S + "process/calibrate_"):
                continue
            if key in {S + "heavy_fixture", S + "mask_writer"}:
                continue
            self.assertIn(key, labels)
        loops = {k for k in self.jobs if k.startswith(S + "process/loop_")}
        self.assertGreaterEqual(len(loops), 13)
        self.assertTrue(loops <= labels)
        self.assertFalse([k for k, _ in self.graph.missing(self.graph.solve())
                          if k.startswith("alternative/cell/") and not k.endswith("/sencly:process/acid_return")])

    def test_two_bay_halls_can_run_without_a_separate_one_bay_hall(self):
        for cell in self.cells.values():
            if cell.inlet:
                continue
            with self.subTest(hall=cell.key):
                first, second = work(cell.key), work(cell.key, 2)
                orders = {key for key, job in self.jobs.items()
                          if cell.accepts(key, job) or job.get("station") == cell.key}
                for stage, other in ((first, second), (second, first)):
                    available = {key for key in orders if any(
                        edge.name in (key, "alternative/cell/" + stage + "/" + key)
                        and other not in edge.needs for edge in self.graph.users[stage])}
                    self.assertTrue(available)
                    self.assertSetEqual(orders, available)

    def test_field_units_cannot_sign_their_own_proofs(self):
        for unit in ("pulse_fusion", "expedition_dock", "heavy_fixture"):
            edges = [e for e in self.graph.edges if e.name.startswith("alternative/cell/" + work(unit) + "/")]
            self.assertTrue(edges, unit)
            for edge in edges:
                proofs = {p for p in edge.needs if p.startswith("proof:")}
                self.assertEqual(1, len(proofs))
                self.assertTrue(proofs.isdisjoint(edge.gives))
                proof, = proofs
                if unit == "heavy_fixture":
                    job = self.jobs[edge.name.split("/1/", 1)[1]]
                    self.assertEqual("proof:prototype_" + ind.item_key(job["result"]).replace(":", "_"), proof)
                    self.assertNotEqual(work("orbital_line"), ind.station(job))
                    source, = self.graph.producers[proof]
                    self.assertIn(ind.station(job), source.needs)
                elif unit == "pulse_fusion":
                    self.assertEqual("proof:operate_fusion_station", proof)
                    self.assertNotIn(proof, self.graph.solve({work("fusion_station")}))
                else:
                    self.assertEqual("proof:ground_test", proof)

    def test_owned_external_recipes(self):
        dry = {k for k, r in self.jobs.items() if r["type"] == "oritech:foundry"}
        self.assertGreaterEqual(len(dry), 10)
        for key in ("casting_pot", "casting_line"):
            self.assertEqual(dry, {k for k, r in self.jobs.items() if self.cells[key].accepts(k, r)})
        self.assertEqual({"minecraft:copper_ingot": 2}, dict(ind.costs(self.jobs[S + "saw_wire"])))
        press = self.jobs[S + "star_alloy"]
        self.assertTrue(self.cells["press_train"].accepts(S + "star_alloy", press))

    def test_native_metal_yields(self):
        for metal in ("iron", "copper", "gold"):
            raw, crushed = "minecraft:raw_" + metal, "create:crushed_raw_" + metal
            mill = self.jobs[S + "process/mill_" + metal]
            self.assertEqual({raw: 1}, dict(ind.costs(mill)))
            self.assertEqual({crushed: 2}, dict(ind.results(mill)))
            for form, ingredient in (("raw", raw), ("crushed", crushed)):
                kiln = self.jobs[S + "process/kiln_" + form + "_" + metal]
                self.assertEqual({ingredient: 1}, dict(ind.costs(kiln)))
                self.assertEqual({"minecraft:" + metal + "_ingot": 1}, dict(ind.results(kiln)))


if __name__ == "__main__":
    unittest.main()
