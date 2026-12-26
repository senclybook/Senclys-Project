"""The player reference and alias table must match the production data in the same commit."""
import unittest

import catalog
import industry


class Reference(unittest.TestCase):
    def test_reference(self):
        for rel, text in catalog.render().items():
            with self.subTest(path=rel):
                self.assertEqual((industry.ROOT / "docs" / rel).read_text("utf-8"), text,
                                 "Regenerate the player reference with tools/catalog.py --write")
