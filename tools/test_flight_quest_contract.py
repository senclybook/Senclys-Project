"""Check saved FTB identifiers, production receipts and the published route."""
from collections import Counter
from dataclasses import replace
from graphlib import CycleError, TopologicalSorter
import json
import re
import unittest

import candidate_data as cd
from guides import quest_routes
import industry
import story


def quest(number):
    return story.code(str(number))


class FlightContracts(unittest.TestCase):
    def setUp(self):
        self.chapters, self.steps = story.log()

    def ancestors(self, key):
        pending = list(self.steps[key].parents)
        seen = set()
        while pending:
            parent = pending.pop()
            if parent not in seen:
                seen.add(parent)
                pending.extend(self.steps[parent].parents)
        return seen

    def test_research_quests_name_the_actual_selectable_topics(self):
        lang = json.loads((story.ROOT / "src/main/resources/assets/sencly/lang/zh_cn.json").read_text("utf8"))
        proofs = set()
        for step in self.steps.values():
            topics = re.findall(r"tech\.([a-z_]+)", step.proof)
            if not topics:
                continue
            proofs.add(step.proof)
            key = step.proof.replace("|", ".or.").replace("+", ".and.")
            hint = lang["quest.sencly.hint." + key]
            for topic in topics:
                title = "「" + lang["research.sencly." + topic] + "」"
                with self.subTest(proof=step.proof, title=title):
                    self.assertIn(title, step.body[0])
                    self.assertIn(title, hint)
        self.assertGreaterEqual(len(proofs), 12)
        first = self.steps[quest(1121)].body[0]
        for phrase in (lang["text.sencly.tech.action_start"], "研究模式", "16 枚电磁矩阵", "供电"):
            self.assertIn(phrase, first)

    def test_main_route_reaches_ending_without_side_jobs(self):
        graph = {q: step.parents for q, step in self.steps.items()}
        self.assertEqual(set(TopologicalSorter(graph).static_order()), set(graph))
        ending = quest(1405)
        self.assertEqual(self.ancestors(ending) | {ending},
                         {q for q, step in self.steps.items() if not step.optional})
        self.assertTrue(self.steps[quest(305)].optional)
        self.assertEqual(self.steps[quest(1124)].proof, "tech.recovery|tech.throughput")
        for start, anchor in ((1004, 1302), (1123, 807), (1219, 1102), (606, 1219)):
            self.assertEqual(graph[quest(start)], (quest(anchor),))

    def test_each_branch_can_finish_first_and_both_receipts_are_required(self):
        graph = industry.ProductionGraph(industry.Catalog())
        complete = cd.playable(graph, self.steps)
        self.assertFalse([q for q in self.steps if "quest:" + q not in complete])
        # For each branch identify the first physical input and the final quest receipt.
        for joint, left, right in (
            (812, (1204, 1206), (1004, 1303)),
            (814, (1210, 1213), (1123, 815)),
            (1333, (1330, 1332), (1219, 1219)),
            (1125, (1333, 1333), (606, 1336)),
        ):
            entry = self.steps[quest(joint)]
            self.assertCountEqual(entry.parents, [quest(left[1]), quest(right[1])])
            output = "quest:" + entry.id
            receipt = ("tech:" + entry.proof[5:] if entry.proof.startswith("tech.") else "proof:" + entry.proof)
            for (start, last), (_, other) in ((left, right), (right, left)):
                with self.subTest(joint=joint, blocked=last):
                    ready = "quest:" + quest(other)
                    delayed = "quest:" + quest(last)
                    stopped = graph.solve({self.steps[quest(start)].focus})
                    self.assertIn(ready, stopped)
                    self.assertNotIn(output, stopped)
                    # Consuming stock does not erase its production record. Test that
                    # record separately, including the superconducting ring at 1219.
                    record = self.steps[quest(last)].proof
                    unrecorded = graph.solve({"proof:" + record})
                    self.assertIn(ready, unrecorded)
                    self.assertNotIn(delayed, unrecorded)
                    self.assertNotIn(output, unrecorded)
                    # Pre-recorded research or production cannot bypass either book entry.
                    pending = graph.solve({delayed})
                    self.assertIn(ready, pending)
                    self.assertIn(receipt, pending)
                    self.assertNotIn(output, pending)

    def test_reactor_signoff_reuses_team_receipts(self):
        reactor = self.steps[quest(1404)]
        self.assertEqual(reactor.proof, "star_reactor+orbital_grid+stellar_delivery")
        for parent in (quest(1341), quest(1336)):
            self.assertIn(parent, self.ancestors(reactor.id))
            self.assertIn(self.steps[parent].proof, reactor.proof.split("+"))

    def test_optional_warehouse_start(self):
        for number, item in ((102, "sencly:handoff"), (103, "sencly:warehouse")):
            step = self.steps[quest(number)]
            self.assertTrue(step.optional)
            self.assertEqual((step.chapter, step.focus, step.proof), ("guide", item, "-"))
            self.assertIn("54 格工业仓库 Mk.I", step.body[0])
            task = story.step_text(step, 0, 0)
            self.assertIn(f'id: "{story.code(str(number), "3")}"', task)
            self.assertIn(f'item: {{ count: 1, id: "{item}" }}', task)
            self.assertIn("count: 1L", task)
            self.assertIn("consume_items: false", task)
        for parent, child in ((1, 103), (103, 105), (105, 101), (101, 102)):
            self.assertEqual(self.steps[quest(child)].parents, (quest(parent),))
        self.assertIn("舱灯下的应急物资箱", self.steps[quest(1)].body[0])
        self.assertIn(self.steps[quest(103)].title[0], self.steps[quest(3)].body[0])
        self.assertIn("短驳货台", self.steps[quest(102)].body[0])
        for s in self.steps.values():
            if s.chapter == "guide":
                self.assertNotRegex(s.body[0], "木桶|木箱|应急桶|临时货箱")
        self.assertNotIn("采运手册", story.SOURCE.read_text(encoding="utf-8"))

    def test_existing_progress_and_reward_ids_survive(self):
        given = cd.manifest()["quests"]
        historic = cd.records(cd.HISTORIC)
        rewards = [r for record in historic for r in record["rewards"].split()]
        self.assertEqual(len(set(rewards)), 83)
        self.assertCountEqual(rewards, [r for step in given.values() for r in step["rewards"]])
        for record in historic:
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
            self.assertIn(previous, self.ancestors(entry.id), (entry.id, previous))
            previous = entry.id

    def test_guide_follows_real_chains_and_cross_chapter_links(self):
        start, end, paths = quest_routes.routes(self.steps)
        self.assertEqual((start, end), (quest(1), quest(1405)))
        seen = Counter()
        for chapter, chains in paths.items():
            for chain in chains:
                seen.update(chain)
                self.assertTrue(all(self.steps[key].chapter == chapter for key in chain))
                for parent, child in zip(chain, chain[1:]):
                    self.assertEqual(self.steps[child].parents, (parent,))
        self.assertEqual(seen, Counter(k for k, s in self.steps.items() if not s.optional))
        text = quest_routes.render(self.chapters, self.steps)
        self.assertEqual(quest_routes.GUIDE.read_text(encoding="utf-8"), text)
        self.assertIn("**锁定含钛邻星 ＋ Ⅰ-C 飞控封装** → 船台开工令", text)
        self.assertIn("**Ⅲ 跨星系签收 ＋ Ⅲ 母星点火** → 恒星采光许可", text)

    def test_guide_rejects_ambiguous_or_unreachable_routes(self):
        for number, parents, error in (
            (1405, ("missing",), ValueError),
            (1405, (quest(305),), ValueError),
            (1405, (), ValueError),
            (1, (quest(1405),), CycleError),
        ):
            key = quest(number)
            changed = replace(self.steps[key], parents=parents)
            with self.subTest(key=key, parents=parents), self.assertRaises(error):
                quest_routes.routes({**self.steps, key: changed})

    def test_locales_and_chapter_files_match_the_approved_source(self):
        expected = story.render()
        for name, text in expected.items():
            for root in (story.ROOT, story.ROOT / "pack"):
                file = root / story.DEST / name
                self.assertEqual(file.read_text(encoding="utf-8"), text, name)
        for s in self.steps.values():
            for line in (s.title[0], s.body[0]):
                self.assertTrue(line.strip())
                self.assertNotIn("\ufffd", line)
            for line in (s.title[1], s.body[1]):
                self.assertNotIn("\ufffd", line)
            self.assertNotRegex(s.title[1] + s.body[1], "[\u4e00-\u9fff]")
            self.assertNotRegex(" ".join(s.body), r"(?i)\b(?:moon|desh|mars|mercury|venus)\b|月球|火星|戴斯")
            self.assertNotRegex(s.body[0], "合成格|[上下左右]各放|合成表如下|九宫格")


if __name__ == "__main__":
    unittest.main()
