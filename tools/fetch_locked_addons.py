"""Stage the URL-locked add-ons without modifying a game instance."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import stat
import sys
import tempfile
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

LOCK = Path(__file__).resolve().parents[1] / "mods.lock.json"
JAR_NAME = r"[A-Za-z0-9][A-Za-z0-9._+-]*\.jar"
CDN_PATHS = {
    "cdn.modrinth.com": r"/data/[A-Za-z0-9]+/versions/[A-Za-z0-9]+/" + JAR_NAME,
    "mediafilez.forgecdn.net": r"/files/[0-9]+/[0-9]+/" + JAR_NAME,
    "maven.ftb.dev": r"/releases/dev/ftb/mods/[a-z0-9-]+/[0-9.]+/" + JAR_NAME,
}


def valid_url(url):
    parts = urlsplit(url)
    pattern = CDN_PATHS.get(parts.netloc)
    return (parts.scheme == "https" and not parts.query and not parts.fragment
            and pattern is not None and re.fullmatch(pattern, parts.path) is not None)


class LockedCDNRedirects(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not valid_url(newurl) or newurl != req.full_url:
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
        if not re.fullmatch(JAR_NAME, filename):
            raise ValueError(f"Invalid JAR filename: {filename}")
        if filename.casefold() in seen:
            raise ValueError(f"Duplicate JAR filename: {filename}")
        seen.add(filename.casefold())
        if not valid_url(url) or urlsplit(url).path.rsplit("/", 1)[-1] != filename:
            raise ValueError(f"Invalid locked CDN download URL for {filename}")
        if not re.fullmatch(r"[a-f0-9]{64}", sha):
            raise ValueError(f"Invalid SHA-256 for {filename}")
        yield filename, url, sha


def check(path, expected):
    if path.is_symlink() or not path.is_file() or digest(path) != expected:
        raise ValueError(f"Invalid file or SHA-256 mismatch (not overwritten): {path}")


def check_staging_directory(directory):
    absolute = directory.absolute()
    if absolute.name.casefold() == "mods":
        raise ValueError("Choose a separate staging directory, not a game mods directory")
    for path in (absolute, *absolute.parents):
        try:
            info = path.lstat()
        except FileNotFoundError:
            continue
        if (stat.S_ISLNK(info.st_mode)
                or getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT):
            raise ValueError(f"Staging path contains a symbolic link or junction: {path}")


def stage(directory, verify_only):
    check_staging_directory(directory)
    locked = list(entries())
    if not locked:
        raise ValueError("No downloadable entries in mods.lock.json")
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
    opener = build_opener(LockedCDNRedirects())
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
