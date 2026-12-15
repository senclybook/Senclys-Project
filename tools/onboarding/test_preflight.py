"""Run: python -B tools/onboarding/test_preflight.py"""
import hashlib
import io
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile

import preflight as pf


class Check(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.mods = self.root / "mods"
        self.mods.mkdir()
        self.chapters = self.root / "config/ftbquests/quests/chapters"
        self.chapters.mkdir(parents=True)
        self.quests(pf.BASE)
        self.script = self.root / pf.SCRIPT
        self.script.parent.mkdir(parents=True)
        verified = Path(__file__).resolve().parents[2] / "pack" / pf.SCRIPT
        self.fixed = verified.read_text(encoding="utf-8-sig")
        self.script.write_bytes(b"\xef\xbb\xbf" + self.fixed.replace("\n", "\r\n").encode())
        self.jar("a", "sencly", classes=[pf.RESEARCH])
        for key, version in pf.VERSIONS.items():
            self.jar(key, key, version)

    def quests(self, ids):
        (self.chapters / "all.snbt").write_text(
            "\n".join(f'  id: "{i}"' for i in sorted(ids)), encoding="utf-8")

    def jar(self, name, key, version="0.3.0", classes=()):
        with ZipFile(self.mods / (name + ".jar"), "w") as z:
            z.writestr(pf.META, f'[[mods]]\nmodId="{key}"\nversion="{version}"\n'
                       '[[dependencies.example]]\nmodId="sencly"\n')
            for path in classes:
                z.writestr(path, b"")

    def test_known_versions(self):
        self.assertIn("70", pf.check(self.root))
        self.quests(pf.NEW)
        self.jar("a", "sencly", classes=[pf.RESEARCH, pf.GUIDE])
        self.assertIn("78", pf.check(self.root))
        self.quests(pf.CURRENT)
        with self.assertRaisesRegex(ValueError, "缺少模组.*sencly_stellaris"):
            pf.check(self.root)
        self.jar("star-module-renamed", "sencly_stellaris", "0.1.0")
        self.assertIn("96", pf.check(self.root))
        with patch.object(pf, "tomllib", None):
            self.assertIn("96", pf.check(self.root))

    def test_industry_script(self):
        old = (self.fixed.replace("item: item", "item").replace("count: count", "count")
               .replace("time: time", "time").replace("}, s('belt'))", "})")
               .replace("}, s('splitter'))", "})"))
        for text, reason in ((old, "f80c7cf"), (self.fixed + "// custom", "自定义"), (None, "缺失")):
            if text is None:
                self.script.unlink()
            else:
                self.script.write_text(text, encoding="utf-8")
            self.quests(pf.BASE)
            self.jar("a", "sencly", classes=[pf.RESEARCH])
            with patch("sys.stderr", new_callable=io.StringIO) as stderr:
                self.assertIn("70", pf.check(self.root))
                self.assertIn(reason, stderr.getvalue())
            self.quests(pf.NEW)
            self.jar("a", "sencly", classes=[pf.RESEARCH, pf.GUIDE])
            with self.assertRaisesRegex(ValueError, reason):
                pf.check(self.root)

    def test_missing_duplicate(self):
        self.jar("renamed", "sencly")
        with self.assertRaisesRegex(ValueError, "重复"):
            pf.check(self.root)
        self.jar("a", "sencly_stellaris")
        self.jar("renamed", "other")
        with self.assertRaisesRegex(ValueError, "缺少模组.*sencly"):
            pf.check(self.root)

    def test_mixed_versions(self):
        self.quests(pf.NEW)
        with self.assertRaisesRegex(ValueError, "不匹配"):
            pf.check(self.root)
        self.quests(pf.BASE)
        for markers in ([], [pf.RESEARCH, pf.GUIDE]):
            self.jar("a", "sencly", classes=markers)
            with self.assertRaisesRegex(ValueError, "不匹配"):
                pf.check(self.root)

    def test_no_writes_to_flight_or_mixed(self):
        self.quests(sorted(pf.NEW)[:75])
        with self.assertRaisesRegex(ValueError, "75"):
            pf.check(self.root)
        self.quests(pf.NEW)
        (self.chapters / "first_flight.snbt").write_bytes(b"{}")
        def snapshot():
            return {p: (p.stat().st_mtime_ns, p.read_bytes()) for p in self.root.rglob("*") if p.is_file()}
        before = snapshot()
        with self.assertRaisesRegex(ValueError, "first_flight"):
            pf.check(self.root)
        self.assertEqual(before, snapshot())

    def test_version_and_hash(self):
        lock = self.root / "mods.lock.json"
        with self.assertRaisesRegex(ValueError, "缺少模组.*ftbteams"):
            pf.check(self.root, lock)
        for key, version in {'ftbteams': '2101.1.4', 'ftbquests': '2101.1.16', 'ftblibrary': '2101.1.21', 'architectury': '13.0.8'}.items():
            self.jar(key, key, version)
        hashes = {k: {"sha256": hashlib.sha256((self.mods / (k + ".jar")).read_bytes()).hexdigest()}
                  for k in (*pf.VERSIONS, *pf.TEAM_LOCK)}
        lock.write_text(json.dumps(hashes), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "锁文件"):
            pf.check(self.root, lock)
        with patch.object(pf, "TEAM_LOCK", {k: hashes[k]["sha256"] for k in pf.TEAM_LOCK}):
            self.assertIn("70", pf.check(self.root, lock))
        self.jar("rhino", "rhino", pf.VERSIONS["rhino"], ["changed"])
        with self.assertRaisesRegex(ValueError, "SHA-256"):
            pf.check(self.root, lock)
        self.jar("rhino", "rhino", "old")
        with self.assertRaisesRegex(ValueError, "rhino"):
            pf.check(self.root)


if __name__ == "__main__":
    unittest.main()
