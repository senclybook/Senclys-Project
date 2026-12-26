"""Exercise updates in scratch directories. Never open the launcher or its profiles."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import deploy as d


class DeployTest(unittest.TestCase):
    def setUp(self):
        scratch = TemporaryDirectory()
        self.addCleanup(scratch.cleanup)
        tmp = Path(scratch.name).resolve()
        save = patch.object(d, "BACKUPS", tmp / "backups")
        save.start()
        self.addCleanup(save.stop)
        self.target = tmp / "test-profile"
        self.target.mkdir()
        self.added = next(iter(d.ADDITIONS))
        (self.target / self.added).parent.mkdir(parents=True)
        self.control = self.target / "options.txt"
        self.control.write_bytes(b"original")
        self.items = [d.Change("options.txt", b"original", b"new"),
                      d.Change(self.added, None, b"new chapter")]

    def test_atomic_restore(self):
        path = d.backup(self.target, self.items)
        d.write_all(self.target, self.items)
        self.assertEqual((self.target / self.added).read_bytes(), b"new chapter")
        self.assertEqual(self.control.read_bytes(), b"new")
        tasks = d.restore_plan(self.target, path)
        d.write_all(self.target, tasks)
        self.assertFalse((self.target / self.added).exists())
        self.assertEqual(self.control.read_bytes(), b"original")
        self.assertEqual(d.restore_plan(self.target, path), [])

    def test_reject_concurrent_change_and_undo(self):
        (self.target / self.added).write_bytes(b"custom")
        with self.assertRaisesRegex(ValueError, "changed during"):
            d.write_all(self.target, self.items)
        self.assertEqual((self.target / self.added).read_bytes(), b"custom")
        self.assertEqual(self.control.read_bytes(), b"original")

    def test_preserve_post_upgrade_changes(self):
        path = d.backup(self.target, self.items)
        d.write_all(self.target, self.items)
        self.control.write_bytes(b"custom")
        with self.assertRaisesRegex(ValueError, "Changed since"):
            d.restore_plan(self.target, path)
        self.assertEqual(self.control.read_bytes(), b"custom")

    def test_scope(self):
        for name in ["saves/world/level.dat", "mods/../options.txt", "../manifest.json", *d.PRESERVE]:
            with self.assertRaisesRegex(ValueError, "Unmanaged"):
                d.checked_path(self.target, name)

    def test_only_match_two_old_defaults_and_free_key(self):
        drive = b"key_key.sencly_stellaris.pulse_drive:key.keyboard.g"
        augment = b"key_key.oritech.augment_screen:key.keyboard.g"
        content = b"fullscreen:false\r\n" + drive + b"\r\n" + augment + b"\r\n"
        self.assertEqual(d.options(content), content.replace(drive, drive[:-1]+b"z"))
        for data in [drive, content.replace(drive, drive[:-1]+b"k"), content+b"key_key.test:key.keyboard.z\n"]:
            self.assertEqual(d.options(data), data)


if __name__ == "__main__":
    unittest.main()
