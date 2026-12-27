import hashlib
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from urllib.request import Request

import fetch_locked_addons as fetch


class LockedAddonsTest(unittest.TestCase):
    def test_locked_sources(self):
        items = list(fetch.entries())
        self.assertEqual(len(items), 13)
        for name, url, expected in items:
            self.assertTrue(fetch.valid_url(url))
            self.assertEqual(len(expected), 64)
            self.assertTrue(url.endswith("/" + name))

    def test_only_locked_cdn_url_shapes(self):
        _, url, _ = next(fetch.entries())
        for foreign in (url.replace("https://", "http://"), url + "?a=1",
                        url.replace("cdn.modrinth.com", "cdn.modrinth.com.example.org"),
                        "https://mediafilez.forgecdn.net/other/2/4/rhino.jar",
                        "https://mediafilez.forgecdn.net/files/2/4/%2E%2E.jar"):
            with self.subTest(foreign=foreign):
                self.assertFalse(fetch.valid_url(foreign))

    def test_reject_changed_redirect_even_when_same_filename(self):
        _, url, _ = next(fetch.entries())
        changed = url.replace("/versions/", "/versions/A", 1)
        self.assertTrue(fetch.valid_url(changed))
        with self.assertRaisesRegex(ValueError, "Unexpected redirect"):
            fetch.LockedCDNRedirects().redirect_request(Request(url), None, 302, "", {}, changed)

    def test_no_overwrite_and_no_network_when_present(self):
        name, url, _ = next(fetch.entries())
        with TemporaryDirectory() as td:
            base = Path(td)
            path = base / name
            path.write_bytes(b"fixture")
            expected = hashlib.sha256(b"fixture").hexdigest()
            with patch.object(fetch, "entries", return_value=[(name, url, expected)]):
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
