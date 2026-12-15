from pathlib import Path
import re
import unittest

ROOT=Path(__file__).resolve().parents[1]
CHAPTER=Path("config/ftbquests/quests/chapters/research.snbt")
LOCALE=Path("config/ftbquests/quests/lang/zh_cn.snbt")

class FlightQuestContractTests(unittest.TestCase):
    def test_existing_save_ids_keep_their_nonconsuming_inventory_checks(self):
        text=(ROOT/CHAPTER).read_text(encoding="utf-8")
        for suffix,item,deps in (
            ("0816","orbital_thruster",("0808","0815")),
            ("0817","raw_titanium",("0816",)),
            ("0818","titanium_alloy",("0817",)),
        ):
            with self.subTest(suffix=suffix):
                quest_id=f"520000000000{suffix}"
                m=re.search(r'\bid: "'+quest_id+r'"(?P<body>.*?)(?=\n    \{|\n  \])',text,re.S)
                self.assertIsNotNone(m)
                body=m["body"]
                self.assertIn(f'id: "530000000000{suffix}"',body)
                self.assertIn(f'item: {{ count: 1, id: "sencly_stellaris:{item}" }}',body)
                self.assertIn('type: "item"',body)
                self.assertIn("consume_items: false",body)
                self.assertIn("dependencies: ["+", ".join(f'"520000000000{d}"' for d in deps)+"]",body)

    def test_flight_quest_and_translation_mirrors_are_identical(self):
        for path in (CHAPTER,LOCALE):
            self.assertEqual((ROOT/path).read_bytes(),(ROOT/"pack"/path).read_bytes())
