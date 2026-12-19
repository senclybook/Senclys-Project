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
        self.fixed = "event.custom({ item: item, count: count, time: time })\n"
        self.old = self.fixed.replace("item: item", "item").replace("count: count", "count").replace("time: time", "time")
        for name, text in (("FIXED_JS", self.fixed), ("OLD_JS", self.old)):
            mock = patch.object(pf, name, hashlib.sha256(text.strip().encode()).hexdigest())
            mock.start()
            self.addCleanup(mock.stop)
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

    def test_tech_key_advisory_read_only(self):
        self.quests(pf.CURRENT)
        self.jar("a", "sencly", classes=[pf.RESEARCH, pf.GUIDE])
        self.jar("star", "sencly_stellaris", "0.1.0")
        options = self.root / "options.txt"
        staged = (Path(__file__).resolve().parents[2] / "pack/keybindings.txt").read_text(encoding="utf-8")
        chat, tech = "key_key.chat:key.keyboard.", "key_key.sencly.tech_tree:key.keyboard."
        for raw, conflict in (
            (None, True), (chat+"t", True), (chat+"t\n"+tech+"t", True),
            (chat+"h\n"+tech+"h", True), (chat+"h\n"+tech+"k", False),
            (chat+"h:SHIFT\n"+tech+"h:SHIFT", True), (chat+"h:SHIFT\n"+tech+"h", False),
            (chat+"unknown\n"+tech+"unknown", False), (tech+"unknown", False),
            (chat+"t\n"+staged, False), (staged+"\n"+chat+"t", True),
        ):
            with self.subTest(raw=raw), patch("sys.stderr", new_callable=io.StringIO) as stderr:
                if raw is not None:
                    original = raw.replace("\n", "\r\n").encode("utf-8-sig")
                    options.write_bytes(original)
                self.assertIn("96", pf.check(self.root))
                self.assertEqual("聊天与科技树按键相同" in stderr.getvalue(), conflict)
                if raw is None:
                    self.assertFalse(options.exists())
                else:
                    self.assertEqual(options.read_bytes(), original)

    def test_industry_script(self):
        for text, reason in ((self.old, "f80c7cf"), (self.fixed + "// custom", "自定义"), (None, "缺失")):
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

    def test_updated_assembly_scripts_and_core_must_match(self):
        self.quests(pf.CURRENT)
        self.jar("a", "sencly", classes=[pf.RESEARCH, pf.GUIDE, pf.ASSEMBLY])
        self.jar("star", "sencly_stellaris", "0.1.0")
        # Historical script fixtures use the original digests. Keep current scripts exclusive to 150.
        source = Path(__file__).resolve().parent / "fixtures" / "freight"
        self.assertEqual(len(pf.ASSEMBLY_SCRIPTS), 3)
        for rel in pf.ASSEMBLY_SCRIPTS:
            (self.root / rel).write_bytes((source / rel).read_bytes())
        self.assertIn("96 任务 · 装配整理版", pf.check(self.root))
        self.jar("a", "sencly", classes=[pf.RESEARCH, pf.GUIDE])
        with self.assertRaisesRegex(ValueError, "不要混装"):
            pf.check(self.root)
        self.jar("a", "sencly", classes=[pf.RESEARCH, pf.GUIDE, pf.ASSEMBLY])
        for rel in pf.ASSEMBLY_SCRIPTS:
            path = self.root / rel
            original = path.read_bytes()
            path.write_bytes(original + b"\n// inconsistent file")
            with self.assertRaisesRegex(ValueError, "不要混装"):
                pf.check(self.root)
            path.write_bytes(original)
        self.quests(pf.NEW)
        with self.assertRaisesRegex(ValueError, "不要混装"):
            pf.check(self.root)

    def test_freight_requires_matching_modules_and_scripts(self):
        self.quests(pf.FREIGHT)
        # Historical script fixtures use the original digests. Keep current scripts exclusive to 150.
        source = Path(__file__).resolve().parent / "fixtures" / "freight"
        for rel in pf.ASSEMBLY_SCRIPTS:
            (self.root / rel).write_bytes((source / rel).read_bytes())
        base = [pf.RESEARCH, pf.GUIDE, pf.ASSEMBLY]
        self.jar("a", "sencly", classes=base)
        self.jar("star", "sencly_stellaris", "0.1.0")
        with self.assertRaisesRegex(ValueError, "异星采运版 sencly"):
            pf.check(self.root)
        self.jar("a", "sencly", classes=base + [pf.RECEIPT])
        with self.assertRaisesRegex(ValueError, "异星采运版 sencly_stellaris"):
            pf.check(self.root)
        self.jar("star", "sencly_stellaris", "0.1.0", [pf.OUTCROP])
        self.assertEqual("100 任务 · 异星采运版", pf.check(self.root))
        self.quests(pf.DEFENSE)
        with self.assertRaisesRegex(ValueError, "缺少模组：sencly_outpost"):
            pf.check(self.root)
        self.jar("tower", "sencly_outpost")
        with self.assertRaisesRegex(ValueError, "支持航路基站"):
            pf.check(self.root)
        self.jar("a", "sencly", classes=base + [pf.RECEIPT, pf.STATION])
        for subset in ([], [pf.SENTRY], [pf.SENTRY, pf.RELAY]):
            self.jar("tower", "sencly_outpost", classes=subset)
            with self.assertRaisesRegex(ValueError, "星潮防线版 sencly_outpost"):
                pf.check(self.root)
        self.jar("tower", "sencly_outpost", classes=[pf.SENTRY, pf.RELAY, pf.CONSOLE])
        self.assertEqual("103 任务 · 星潮防线版", pf.check(self.root))
        self.script.write_text("changed", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "不要混装"):
            pf.check(self.root)

    def test_industry_profile_requires_both_branches_and_matching_scripts(self):
        self.quests(pf.INDUSTRY)
        source = Path(__file__).resolve().parents[2] / "pack"
        for path in pf.ASSEMBLY_SCRIPTS:
            (self.root / path).write_bytes((source / path).read_bytes())
        self.jar("star", "sencly_stellaris", "0.1.0", [pf.OUTCROP])
        self.jar("tower", "sencly_outpost", classes=[pf.SENTRY, pf.RELAY, pf.CONSOLE])
        base = [pf.RESEARCH, pf.GUIDE, pf.ASSEMBLY, pf.RECEIPT, pf.STATION]
        for name in ["Fabricator", "ProductionParts"]:
            self.jar("a", "sencly", classes=base + [f"plan/sencly/{name}.class"])
            with self.assertRaisesRegex(ValueError, "150 任务"):
                pf.check(self.root)
        self.jar("a", "sencly", classes=base + ["plan/sencly/Fabricator.class", "plan/sencly/ProductionParts.class"])
        self.assertEqual("150 任务 · 六阶工业与星潮防线", pf.check(self.root))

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

    def test_96_client_lock_rejects_missing_duplicate_wrong_or_modified_addons(self):
        self.quests(pf.CURRENT)
        self.jar("a", "sencly", classes=[pf.RESEARCH, pf.GUIDE])
        self.jar("star-module-renamed", "sencly_stellaris", "0.1.0")
        team = {"ftbteams": "2101.1.4", "ftbquests": "2101.1.16",
                "ftblibrary": "2101.1.21", "architectury": "13.0.8"}
        extra = {"athena": "4.0.6", "geckolib": "4.9.6",
                 "potentials": "0.7.1", "stellaris": "1.4.25"}
        for key, version in {**team, **extra}.items():
            self.jar(key, key, version)
        lock = self.root / "mods.lock.json"
        hashes = {k: {"sha256": hashlib.sha256((self.mods / (k + ".jar")).read_bytes()).hexdigest()}
                  for k in (*pf.VERSIONS, *team, *extra)}
        lock.write_text(json.dumps(hashes), encoding="utf-8")
        with patch.object(pf, "TEAM_LOCK", {k: hashes[k]["sha256"] for k in team}):
            self.assertIn("96", pf.check(self.root, lock))
            for key, version in extra.items():
                with self.subTest(mod=key):
                    path = self.mods / (key + ".jar")
                    original = path.read_bytes()
                    path.unlink()
                    with self.assertRaisesRegex(ValueError, "缺少模组.*" + key):
                        pf.check(self.root, lock)
                    self.jar(key, key, "old")
                    with self.assertRaisesRegex(ValueError, key + " 应为"):
                        pf.check(self.root, lock)
                    self.jar(key, key, version, ["changed"])
                    with self.assertRaisesRegex(ValueError, key + " SHA-256"):
                        pf.check(self.root, lock)
                    path.write_bytes(original)
                    self.jar("duplicate", key, version)
                    with self.assertRaisesRegex(ValueError, key + " 重复"):
                        pf.check(self.root, lock)
                    (self.mods / "duplicate.jar").unlink()
            with patch.object(pf, "tomllib", None):
                self.assertIn("96", pf.check(self.root, lock))
            self.quests(pf.NEW)
            for key in extra:
                (self.mods / (key + ".jar")).unlink()
            self.assertIn("78", pf.check(self.root, lock))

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
