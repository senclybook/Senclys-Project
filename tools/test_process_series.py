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
        cls.tools = cls.catalog.tools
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
                        self.assertIn(work("vacuum_battery"), self.catalog.sites)
                    else:
                        self.assertIn(work(unit.source), self.catalog.sites)
                    self.assertIn(unit.inlet, self.catalog.buses.values())

    def test_one_cabinet_per_family(self):
        self.assertEqual({"casting_pot", "drum_washer", "bench_reactor", "precision_cell",
                          "mask_writer", "orbital_bench", "pulse_fusion"},
                         {c.key for c in self.cells.values() if c.inlet})
        self.assertEqual({"roller_mill", "vacuum_battery", "electrolysis_hall",
                          "sequencing_line", "press_train", "well_cluster"},
                         {c.key for c in self.cells.values() if not c.inlet})
        self.assertEqual(31, len(self.tools))
        self.assertEqual({"casting_pot", "crusher", "refiner", "mineral_separator", "electrolyzer", "sequencer",
                          "servo_press", "vacuum_furnace", "oil_derrick", "equipment_bench", "assembler"},
                         {c.source for c in self.tools.values() if not c.inlet})
        self.assertEqual({"oritech:foundry_block", "wash_plant", "chemical_reactor", "fractionator",
                          "reaction_plant", "blast_stack", "processing_array", "induction_furnace",
                          "lithography_array", "orbital_line", "shipyard", "fusion_station"},
                         {c.source for c in self.tools.values() if c.inlet})
        self.assertEqual(set(self.cells), {tool.host for tool in self.tools.values()})
        for host in self.cells:
            self.assertEqual(1, sum(S + host in ind.results(r) for r in self.jobs.values()))
            self.assertEqual(1, sum(t.key == t.host for t in self.catalog.family(host)))
        for tool in self.tools.values():
            host = self.cells[tool.host]
            self.assertEqual(bool(tool.inlet), bool(host.inlet))
            self.assertIn(tool.gate, self.catalog.topics)
            self.assertIn(tool, list(self.catalog.family(tool.host)))
            if tool.key != tool.host:
                self.assertNotIn(work(tool.key), self.catalog.sites)
            if tool.programs:
                self.assertCountEqual(tool.programs, [k.split(":", 1)[1] for k, job in self.jobs.items()
                                                      if tool.accepts(k, job)])

    def test_coverage_and_priority(self):
        labels = set()
        for k, job in self.jobs.items():
            routes = list(self.catalog.routes(k, job))
            self.assertEqual(len(routes), len({t.host for t in routes}), k)
            for tool in routes:
                base = self.cells[tool.host]
                self.assertFalse(tool.programs and base.accepts(k, job), k)
                if base.accepts(k, job):
                    self.assertEqual(base, tool, k)
            if routes or job.get("station") in self.cells:
                labels.add(k)
            if job["type"] in {S + "assembly", S + "process", S + "fabrication"}:
                if job.get("station") != "mining_field" and k != S + "mask_writer":
                    self.assertIn(k, labels)
        loops = {k for k in self.jobs if k.startswith(S + "process/loop_")}
        self.assertGreaterEqual(len(loops), 13)
        self.assertTrue(loops <= labels)
        self.assertFalse([k for k, _ in self.graph.missing(self.graph.solve())
                          if k.startswith(("alternative/cell/", "commission/"))
                          and not k.endswith("/sencly:process/acid_return")])

    def test_two_bay_halls_can_run_without_a_separate_one_bay_hall(self):
        for cell in self.cells.values():
            if cell.inlet:
                continue
            with self.subTest(hall=cell.key):
                first, second = work(cell.key), work(cell.key, 2)
                orders = {key for key, job in self.jobs.items()
                          if any(t.host == cell.key for t in self.catalog.routes(key, job))
                          or job.get("station") == cell.key}
                for stage, other in ((first, second), (second, first)):
                    available = {key for key in orders if any(
                        edge.name in (key, "alternative/cell/" + stage + "/" + key)
                        and other not in edge.needs for edge in self.graph.users[stage])}
                    self.assertTrue(available)
                    self.assertSetEqual(orders, available)

    def test_field_units_cannot_sign_their_own_proofs(self):
        edges = {e.name: e for e in self.graph.edges}
        seen = set()
        for key, job in self.jobs.items():
            for tool in self.catalog.routes(key, job):
                if not tool.programs and tool.key not in {"pulse_fusion", "shipbuilding", "heavy_assembly"}:
                    continue
                seen.add(tool.key)
                entry = edges["alternative/cell/" + work(tool.host) + "/" + key]
                self.assertIn("tech:" + tool.gate, entry.needs)
                if tool.programs:
                    proof = f"proof:commission_{tool.source}_{tool.stages}"
                    sources = self.graph.producers[proof]
                    self.assertTrue(sources)
                    for line in sources:
                        self.assertTrue(line.name.startswith("commission/"))
                        self.assertTrue(any(work(tool.source, n) in line.needs for n in range(tool.stages, 5)))
                        self.assertTrue(set(ind.costs(self.jobs[line.name.split("/", 3)[3]])) <= line.needs)
                elif tool.key == "heavy_assembly":
                    proof = "proof:prototype_" + ind.item_key(job["result"]).replace(":", "_")
                    self.assertNotEqual(work("orbital_line"), ind.station(job))
                    source, = self.graph.producers[proof]
                    self.assertIn(ind.station(job), source.needs)
                elif tool.key == "pulse_fusion":
                    proof = "proof:operate_fusion_station"
                    self.assertNotIn(proof, self.graph.solve({work("fusion_station")}))
                else:
                    proof = "proof:ground_test"
                self.assertIn(proof, entry.needs)
                self.assertNotIn(proof, entry.gives)
        self.assertEqual(seen, {u.key for u in self.tools.values() if u.programs}
                         | {"pulse_fusion", "shipbuilding", "heavy_assembly"})

    def test_owned_external_recipes(self):
        dry = {k for k, r in self.jobs.items() if r["type"] == "oritech:foundry"}
        self.assertGreaterEqual(len(dry), 10)
        for key in dry:
            self.assertEqual({"casting_pot", "vacuum_battery"},
                             {tool.host for tool in self.catalog.routes(key, self.jobs[key])})
        self.assertEqual({"minecraft:copper_ingot": 2}, dict(ind.costs(self.jobs[S + "saw_wire"])))
        press = self.jobs[S + "star_alloy"]
        self.assertTrue(self.cells["press_train"].accepts(S + "star_alloy", press))

    def test_hall_shells_and_lights(self):
        import json
        # Keep this check independent from the renderer and texture generator.
        root = ind.ROOT / "src/main/resources/assets/sencly"
        models = root / "models/block"
        dials = {p.stem[5:-8] for p in models.glob("dial_*_running.json")}
        self.assertSetEqual(dials, set(self.cells))
        for key, cell in self.cells.items():
            self.assertIn("text.sencly.alias.family_" + key, self.labels)
            self.assertTrue((root / "blockstates" / (key + ".json")).is_file())
            for suffix in ("", "_lit"):
                model = models / ("formed_" + key + suffix + ".json")
                self.assertEqual(not cell.inlet, model.is_file())
                if cell.inlet:
                    continue
                artifact = json.loads(model.read_text(encoding="utf8"))
                self.assertTrue(artifact["elements"])
                self.assertLessEqual(len(artifact["elements"]), 70)
                for box in artifact["elements"]:
                    self.assertTrue(all(-16 <= a < b <= 32 for a, b in zip(box["from"], box["to"])))
                    self.assertTrue(box["faces"])
                    self.assertEqual(bool(suffix), "neoforge_data" in box)
                    if suffix:
                        for face in box["faces"].values():
                            path = artifact["textures"][face["texture"][1:]].split(":")[1]
                            self.assertTrue((root / "textures" / (path + ".png.mcmeta")).is_file())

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
