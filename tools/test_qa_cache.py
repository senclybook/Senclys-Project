"""Keep repeat diagnostic worlds independent from staged jars and candidate evidence."""
import hashlib
import importlib.util
import json
from pathlib import Path
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch


class TrialRootTest(unittest.TestCase):
    def setUp(self):
        tools = Path(__file__).resolve().parent
        root = tools.parent / ".build"
        root.mkdir(exist_ok=True)
        work = Path(self.enterContext(tempfile.TemporaryDirectory(dir=root)))
        self.base = work / ".build"
        self.report = self.base / "qa-localrun"
        self.report.mkdir(parents=True)
        self.cache = self.base / "worlds-lab"
        build = SimpleNamespace(CACHE=self.base, JDK=work, STAGE=self.base / "stage")
        spec = importlib.util.spec_from_file_location("qa_test_harness", tools / "qa/harness.py")
        self.h = importlib.util.module_from_spec(spec)
        with patch.dict(sys.modules, build=build, candidate_data=SimpleNamespace()), patch.object(sys, "path", sys.path.copy()):
            spec.loader.exec_module(self.h)
            release = importlib.util.spec_from_file_location("qa_test_release", tools / "release_check.py")
            self.release = importlib.util.module_from_spec(release)
            release.loader.exec_module(self.release)

    def test_legacy_folder_uses_only_the_old_manifest(self):
        h = self.h
        h.b.MODULE_BY_JAR = {}
        h.b.LOCK = {"new": {"file": "new.jar"}}
        for path in ("pack/config", "pack/kubejs", "mods"):
            (h.OLD / path).mkdir(parents=True)
        (h.OLD / "mods/first.jar").write_bytes(b"legacy")
        (h.OLD / "mods/embeddium.jar").touch()
        lock = {"first": {"file": "first.jar"}, "embeddium": {"file": "embeddium.jar"}}
        raw = json.dumps(lock).encode()
        (h.OLD / "mods.lock.json").write_bytes(raw)
        with self.assertRaisesRegex(RuntimeError, "manifest"):
            h.legacy_lock()
        with patch.object(h, "LEGACY_LOCK_SHA256", hashlib.sha256(raw).hexdigest()), \
                patch.object(h, "names", return_value=""):
            folder = h.folder(self.report, "baseline", None, old=True)
        self.assertEqual([p.name for p in (folder / "mods").iterdir()], ["first.jar"])
        self.assertEqual((folder / "mods/first.jar").read_bytes(), b"legacy")

    def test_legacy_dependency_requires_original_digest(self):
        b = self.h.b
        b.ROOT, b.ADDONS = self.base, self.base / "addons"
        b.digest = lambda f: hashlib.sha256(f.read_bytes()).hexdigest()
        jar = b.STAGE / "mods/part.jar"
        jar.parent.mkdir(parents=True)
        original = {"file": jar.name, "sha256": hashlib.sha256(b"original").hexdigest()}
        jar.write_bytes(b"candidate")
        with self.assertRaisesRegex(RuntimeError, "dependency"):
            self.h.legacy_dependency(original)
        jar.write_bytes(b"original")
        self.assertEqual(self.h.legacy_dependency(original), jar)

    def test_removed_legacy_dependency_is_read_from_the_pinned_commit(self):
        h = self.h
        h.b.ROOT, h.b.ADDONS = self.base, self.base / "addons"
        h.b.digest = lambda f: hashlib.sha256(f.read_bytes()).hexdigest()
        old = {"file": "retired.jar", "sha256": hashlib.sha256(b"retired").hexdigest()}

        def blob(args, *, cwd, stdout, stderr):
            self.assertEqual(args, ["git", "cat-file", "blob", h.BASE + ":mods/retired.jar"])
            stdout.write(b"retired")
            return SimpleNamespace(returncode=0)

        with patch.object(h.subprocess, "run", side_effect=blob):
            self.assertEqual(h.legacy_dependency(old, self.base).read_bytes(), b"retired")
            with self.assertRaisesRegex(RuntimeError, "dependency"):
                h.legacy_dependency(dict(old, sha256="0" * 64), self.base)

    def test_client_only_addons_stay_out_of_server_folder(self):
        lock = Path(__file__).resolve().parents[1] / "mods.lock.json"
        b = self.h.b
        b.LOCK = json.loads(lock.read_text(encoding="utf8"))
        b.PACK, b.MODULE_BY_JAR = self.base / "pack", {}
        for directory in (b.PACK / "config", b.PACK / "kubejs", b.STAGE / "mods"):
            directory.mkdir(parents=True)
        for entry in b.LOCK.values():
            (b.STAGE / "mods" / entry["file"]).touch()
        with patch.object(self.h, "candidate_data"), patch.object(self.h, "names", return_value=""):
            server = self.h.folder(self.report, "runtime", None)
            client = self.h.folder(self.report, "client", None, server=False)
        for key, entry in b.LOCK.items():
            self.assertTrue((client / "mods" / entry["file"]).is_file(), key)
            if "side" in entry:
                self.assertEqual(entry["side"] == "client", key in self.h.CLIENT_ONLY, key)
                self.assertEqual(entry["side"] == "both", (server / "mods" / entry["file"]).is_file(), key)

    def test_accepts_report_directory_or_summary(self):
        proof = self.report / "summary.json"
        proof.write_text("{}", encoding="utf8")
        self.assertEqual(self.release.report_path(self.report), proof)
        self.assertEqual(self.release.report_path(proof), proof)

    def test_rejects_shared_or_redirected_reports(self):
        proof = self.report / "summary.json"
        for wrong in (self.base / "stage", self.report / "qa-nested", self.report / ".." / self.report.name):
            with self.subTest(path=wrong), self.assertRaises(ValueError):
                self.release.report_path(wrong)
        for link in (self.report, proof):
            with self.subTest(link=link), patch.object(Path, "is_symlink", lambda p: p == link), self.assertRaises(ValueError):
                self.release.report_path(self.report)
        # Exercise the link count on filesystems where creating hard links is restricted.
        proof.write_text("{}", encoding="utf8")
        original = Path.stat

        def shared(path, *args, **kwargs):
            info = original(path, *args, **kwargs)
            return SimpleNamespace(st_mode=info.st_mode, st_nlink=2) if path == proof else info

        with patch.object(Path, "stat", shared), self.assertRaises(ValueError):
            self.release.report_path(proof)

    def test_no_override_leaves_report_and_stage_unchanged(self):
        self.assertEqual(self.h.trial_root(self.report), self.report)
        self.assertEqual(self.h.b.STAGE, self.base / "stage")
        self.assertFalse(self.cache.exists())

    def test_diagnostics_do_not_reuse_a_previous_world(self):
        one = self.h.trial_root(self.report, self.cache)
        self.assertEqual(one, self.cache / self.report.name)
        (one / "trial").mkdir()
        with self.assertRaises(FileExistsError):
            self.h.trial_root(self.report, self.cache)
        another = self.base / "qa-other"
        another.mkdir()
        later = self.h.trial_root(another, self.cache)
        self.assertNotEqual(later, one)
        self.assertTrue((one / "trial").is_dir())
        self.assertFalse((later / "trial").exists())
        self.assertFalse((self.report / "trial").exists())

    def test_rejects_traversal_foreign_staging_and_report_locations(self):
        for wrong in (self.base.parent / "worlds-lab", self.base, self.base / "stage",
                      self.report, self.report / "worlds-nested", self.cache / ".." / "worlds-lab"):
            with self.subTest(path=wrong), self.assertRaises(ValueError):
                self.h.trial_root(self.report, wrong)
        self.assertFalse(self.cache.exists())
        with self.assertRaises(ValueError):
            self.h.trial_root(self.base / "stage", self.cache)

    def test_rejects_redirected_directory_without_link_permissions(self):
        old = Path.resolve
        def resolve(path, *args, **kwargs):
            if path == self.cache:
                return self.report
            return old(path, *args, **kwargs)
        with patch.object(Path, "resolve", resolve), self.assertRaises(ValueError):
            self.h.trial_root(self.report, self.cache)
        self.assertFalse(self.cache.exists())


if __name__ == "__main__":
    unittest.main()
