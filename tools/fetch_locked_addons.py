"""Stage the URL-locked add-ons without modifying a game instance."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import sys
import tempfile
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

LOCK = Path(__file__).resolve().parents[1] / "mods.lock.json"


def valid_url(url):
    parts = urlsplit(url)
    return parts.scheme == "https" and parts.netloc == "cdn.modrinth.com"


class ModrinthRedirects(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not valid_url(newurl):
            raise ValueError(f"Unexpected redirect: {newurl}")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def digest(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def entries():
    lock = json.loads(LOCK.read_text(encoding="utf-8"))
    seen = set()
    for entry in lock.values():
        if "url" not in entry:
            continue
        filename, url, sha = (entry[k] for k in ("file", "url", "sha256"))
        if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._+-]*\.jar", filename):
            raise ValueError(f"Invalid JAR filename: {filename}")
        if filename.casefold() in seen:
            raise ValueError(f"Duplicate JAR filename: {filename}")
        seen.add(filename.casefold())
        if not valid_url(url) or urlsplit(url).path.rsplit("/", 1)[-1] != filename:
            raise ValueError(f"Invalid Modrinth download URL for {filename}")
        if not re.fullmatch(r"[a-f0-9]{64}", sha):
            raise ValueError(f"Invalid SHA-256 for {filename}")
        yield filename, url, sha


def check(path, expected):
    if path.is_symlink() or not path.is_file() or digest(path) != expected:
        raise ValueError(f"Invalid file or SHA-256 mismatch (not overwritten): {path}")


def stage(directory, verify_only):
    locked = list(entries())
    if not locked:
        raise ValueError("No downloadable entries in mods.lock.json")
    if directory.is_symlink():
        raise ValueError("Staging directory must not be a symbolic link")
    if not verify_only:
        directory.mkdir(parents=True, exist_ok=True)
    missing = []
    for filename, url, sha in locked:
        target = directory / filename
        if target.exists() or target.is_symlink() or verify_only:
            check(target, sha)
            print(f"Verified {target.name}")
        else:
            missing.append((target, url, sha))
    opener = build_opener(ModrinthRedirects())
    for target, url, sha in missing:
        with tempfile.TemporaryDirectory(prefix=".addon-", dir=directory) as tmp:
            part = Path(tmp) / "download.part"
            request = Request(url, headers={"User-Agent": "Sencly-locked-addons/1.0"})
            with opener.open(request, timeout=45) as response, part.open("xb") as out:
                shutil.copyfileobj(response, out)
            check(part, sha)
            # Publish atomically; unlike replace(), hard-link creation never overwrites.
            try:
                os.link(part, target)
            except FileExistsError:
                check(target, sha)
            print(f"Verified {target.name}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path, help="Explicit staging directory, outside the game instance")
    parser.add_argument("--verify-only", action="store_true", help="Do not download or write any files")
    args = parser.parse_args()
    try:
        stage(args.directory, args.verify_only)
    except (OSError, ValueError, KeyError) as exc:
        print(exc, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
