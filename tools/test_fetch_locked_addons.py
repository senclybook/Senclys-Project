import hashlib
from io import BytesIO
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from urllib.request import Request

import fetch_locked_addons as fetch


class LockedAddonsTest(unittest.TestCase):
    def test_locked_sources(self):
        items = list(fetch.entries())
        self.assertEqual(len(items), 16)
        for name, url, expected, sha512 in items:
            self.assertTrue(fetch.valid_url(url))
            self.assertEqual(len(expected), 64)
            self.assertTrue(url.replace("%2B", "+").endswith("/" + name))
            if sha512 is not None:
                self.assertEqual(len(sha512), 128)

    def test_dynamic_light_client_lock(self):
        entry = json.loads(fetch.LOCK.read_text(encoding="utf8"))["wick"]
        self.assertEqual(entry["side"], "client")
        self.assertIn("/g0DJOFN8/versions/RTmMcL3b/", entry["url"])
        self.assertEqual(len(entry["sha512"]), 128)
        self.assertTrue(fetch.valid_url(entry["url"]))
        for escape in ("%2F", "%5C", "%252B", "%2E", "%00"):
            self.assertFalse(fetch.valid_url(entry["url"].replace("%2B", escape)))

    def test_sodium_and_iris_client_lock(self):
        lock = json.loads(fetch.LOCK.read_text(encoding="utf8"))
        self.assertNotIn("embeddium", lock)
        for key, project in (("sodium", "/AANobbMI/"), ("iris", "/YL57xq9U/")):
            entry = lock[key]
            self.assertEqual(entry["side"], "client")
            self.assertIn(project, entry["url"])
            self.assertEqual(len(entry["sha512"]), 128)
            self.assertTrue(fetch.valid_url(entry["url"]))

    def test_reject_invalid_sha512_and_mismatched_modrinth_names(self):
        entry = json.loads(fetch.LOCK.read_text(encoding="utf8"))["wick"]
        with TemporaryDirectory() as td, patch.object(fetch, "LOCK", Path(td) / "mods.lock.json"):
            for invalid in (None, 0, "f" * 127, "g" * 128):
                with self.subTest(invalid=invalid):
                    fetch.LOCK.write_text(json.dumps({"light": dict(entry, sha512=invalid)}), encoding="utf8")
                    with self.assertRaisesRegex(ValueError, "Invalid SHA-512"):
                        list(fetch.entries())
            changed = dict(entry, file=entry["file"].replace("+", "-"))
            fetch.LOCK.write_text(json.dumps({"light": changed}), encoding="utf8")
            with self.assertRaisesRegex(ValueError, "Invalid locked CDN"):
                list(fetch.entries())

    def test_sha512_checked_in_cache_and_before_publish(self):
        name, url, _, _ = next(fetch.entries())
        data = b"fixture"
        sha = hashlib.sha256(data).hexdigest()
        with TemporaryDirectory() as td:
            base = Path(td)
            target = base / name
            with patch.object(fetch, "entries", return_value=[(name, url, sha, "0" * 128)]):
                with patch.object(fetch, "build_opener") as opener:
                    opener.return_value.open.return_value = BytesIO(data)
                    with self.assertRaisesRegex(ValueError, "SHA-512 mismatch"):
                        fetch.stage(base, False)
                self.assertFalse(target.exists())
                target.write_bytes(data)
                for verify_only in (True, False):
                    with self.assertRaisesRegex(ValueError, "SHA-512 mismatch"):
                        fetch.stage(base, verify_only)
                    self.assertEqual(target.read_bytes(), data)
            fetch.check(target, sha, hashlib.sha512(data).hexdigest())

    def test_only_locked_cdn_url_shapes(self):
        _, url, _, _ = next(fetch.entries())
        for foreign in (url.replace("https://", "http://"), url + "?a=1",
                        url.replace("cdn.modrinth.com", "cdn.modrinth.com.example.org"),
                        "https://mediafilez.forgecdn.net/other/2/4/rhino.jar",
                        "https://mediafilez.forgecdn.net/files/2/4/%2E%2E.jar"):
            with self.subTest(foreign=foreign):
                self.assertFalse(fetch.valid_url(foreign))

    def test_reject_changed_redirect_even_when_same_filename(self):
        _, url, _, _ = next(fetch.entries())
        changed = url.replace("/versions/", "/versions/A", 1)
        self.assertTrue(fetch.valid_url(changed))
        with self.assertRaisesRegex(ValueError, "Unexpected redirect"):
            fetch.LockedCDNRedirects().redirect_request(Request(url), None, 302, "", {}, changed)

    def test_no_overwrite_and_no_network_when_present(self):
        name, url, _, _ = next(fetch.entries())
        with TemporaryDirectory() as td:
            base = Path(td)
            path = base / name
            path.write_bytes(b"fixture")
            expected = hashlib.sha256(b"fixture").hexdigest()
            with patch.object(fetch, "entries", return_value=[(name, url, expected, None)]):
                with patch.object(fetch, "build_opener") as opener:
                    fetch.stage(base, True)
                    fetch.stage(base, False)
                    opener.return_value.open.assert_not_called()
                    path.write_bytes(b"corrupted")
                    for verify_only in (True, False):
                        with self.assertRaisesRegex(ValueError, "not overwritten"):
                            fetch.stage(base, verify_only)
                    self.assertEqual(path.read_bytes(), b"corrupted")

    def test_no_game_mods_destination(self):
        with TemporaryDirectory() as td:
            root = Path(td)
            with self.assertRaisesRegex(ValueError, "not a game mods directory"):
                fetch.stage(root / "mods", False)
            self.assertFalse((root / "mods").exists())


if __name__ == "__main__":
    unittest.main()
