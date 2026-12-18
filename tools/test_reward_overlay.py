"""Run with python tools/test_reward_overlay.py after applying the route and rewards."""
from pathlib import Path
import shutil
import tempfile
import unittest

import reward_overlay as overlay


class RewardTest(unittest.TestCase):
    def setUp(self):
        scratch = tempfile.TemporaryDirectory()
        self.addCleanup(scratch.cleanup)
        self.root = Path(scratch.name)
        for folder in (overlay.CHAPTERS, Path('pack') / overlay.CHAPTERS):
            shutil.copytree(overlay.ROOT / folder, self.root / folder)
        self.csv = self.root / 'docs/data/quest-rewards.csv'
        self.csv.parent.mkdir(parents=True)
        shutil.copyfile(overlay.ROOT / 'docs/data/quest-rewards.csv', self.csv)

    def test_claim_and_idempotency(self):
        self.assertEqual(overlay.plan(self.root), ({}, 79, 83))
        # Simulate the old barrel quest; only reward lines should change.
        expected = {}
        for prefix in ('pack', '.'):
            p = self.root / prefix / overlay.CHAPTERS / 'guide.snbt'
            expected[p] = p.read_bytes()
            text = p.read_text(encoding='utf-8')
            old = next(s for s in overlay.REWARDS.findall(text) if 'sencly:miner' in s)
            p.write_bytes(text.replace(old, '      rewards: [{ id: "5400000000000102", type: "xp", xp: 10 }]\n')
                          .replace('\n', '\r\n' if b'\r\n' in expected[p] else '\n').encode())
        self.assertEqual(overlay.plan(self.root)[0], expected)

    def test_refuse_moved_claim(self):
        self.csv.write_bytes(self.csv.read_bytes().replace(b'5400000000000102', b'5400000000009999'))
        with self.assertRaisesRegex(ValueError, 'lose or move'):
            overlay.plan(self.root)

    def test_reject_cumulative_gate_bypass(self):
        self.csv.write_bytes(self.csv.read_bytes().replace(b'minecraft:coal,6,', b'minecraft:coal,16,'))
        with self.assertRaisesRegex(ValueError, 'meet gate'):
            overlay.plan(self.root)

    def test_refuse_mirror_drift(self):
        p = self.root / overlay.CHAPTERS / 'guide.snbt'
        p.write_bytes(p.read_bytes() + b'\n')
        with self.assertRaisesRegex(ValueError, 'mirror differs'):
            overlay.plan(self.root)


if __name__ == '__main__':
    unittest.main()
