"""Check saved FTB identifiers, mandatory on-site receipts and both locales."""
import unittest

import candidate_data as cd
import story


class FlightContracts(unittest.TestCase):
    def setUp(self):
        self.chapters, self.steps = story.log()

    def test_existing_progress_and_reward_ids_survive(self):
        given = cd.manifest()["quests"]
        for record in cd.records(cd.HISTORIC):
            with self.subTest(quest=record["quest"]):
                q = given[record["quest"]]
                self.assertEqual(q["task"], record["task"])
                self.assertEqual(sorted(q["rewards"]), sorted(record["rewards"].split()))
        for step in self.steps.values():
            self.assertFalse(not step.optional and step.proof == "-")

    def test_same_actor_goes_to_space_and_returns(self):
        def get(proof):
            return next(s for s in self.steps.values() if s.proof == proof and not s.optional)
        chain = ["survey", "tech.shipbuilding", "shipyard", "keel_section", "propellant_tank", "avionics_bay",
                 "ground_test+starship", "orbit_departure", "alien_landing", "sample_return", "sample_stored|titanium_alloy",
                 "titanium_alloy", "operate_orbital_line+planetary_tower", "drone_handover", "freight_return",
                 "freight_processed", "second_system", "stellar_delivery", "tech.remote_power", "solar_trade"]
        previous = get("black_box").id
        for proof in chain:
            entry = get(proof)
            pending = list(entry.parents)
            seen = set()
            while pending:
                q = pending.pop()
                if q in seen:
                    continue
                seen.add(q)
                pending.extend(self.steps[q].parents)
            self.assertIn(previous, seen, (entry.id, previous))
            previous = entry.id

    def test_locales_and_chapter_files_match_the_approved_source(self):
        expected = story.render()
        for name, text in expected.items():
            for root in (story.ROOT, story.ROOT / "pack"):
                file = root / story.DEST / name
                self.assertEqual(file.read_text(encoding="utf-8"), text, name)
        for s in self.steps.values():
            for line in (*s.title, *s.body):
                self.assertTrue(line.strip())
                self.assertNotIn("\ufffd", line)
            self.assertNotRegex(s.title[1] + s.body[1], "[\u4e00-\u9fff]")
            self.assertNotRegex(" ".join(s.body), r"(?i)\b(?:moon|desh|mars|mercury|venus)\b|月球|火星|戴斯")
            self.assertNotRegex(s.body[0], "合成格|[上下左右]各放|合成表如下|九宫格")


if __name__ == "__main__":
    unittest.main()
