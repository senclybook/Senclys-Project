"""Make a disconnected QA clone and reset only the initialized flag in its two level records."""
import argparse
import gzip
import shutil
from pathlib import Path


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--disposable-qa-only", action="store_true", required=True)
    p.add_argument("source", type=Path, help="Existing offline, disposable test world only")
    p.add_argument("destination", type=Path, help="New disposable copy, outside the source")
    a = p.parse_args()
    source, dest = a.source.absolute(), a.destination.absolute()
    if source.resolve() != source or dest.resolve() != dest or not source.is_dir():
        p.error("Use canonical non-symlink paths, with an existing source directory.")
    if dest.exists() or dest == source or source in dest.parents:
        p.error("Choose an unused destination outside the source.")
    if any(item.is_symlink() for item in source.rglob("*")):
        p.error("A disposable test input must not contain symlinks.")
    if (source / "sencly-first-moon-v1").exists():
        p.error("Choose an unmarked test world.")
    names = ("level.dat", "level.dat_old")
    tag = b"\x01\x00\x0binitialized"
    original, new = {}, {}
    for name in names:
        original[name] = (source / name).read_bytes()
        raw = gzip.decompress(original[name])
        if raw.count(tag) != 1 or raw.count(tag + b"\x01") != 1:
            p.error(f"{name}: expected a single boolean initialized=true tag.")
        new[name] = raw.replace(tag + b"\x01", tag + b"\x00")
    shutil.copytree(source, dest, ignore=lambda where, _: {"session.lock"} if Path(where) == source else set())
    for name in names:
        (dest / name).write_bytes(gzip.compress(new[name], mtime=0))
        got = gzip.decompress((dest / name).read_bytes())
        if got.count(tag + b"\x00") != 1 or got.replace(tag + b"\x00", tag + b"\x01") != gzip.decompress(original[name]):
            raise ValueError(f"{name}: fixture bytes changed outside initialized.")
        if (source / name).read_bytes() != original[name]:
            raise ValueError(f"{name}: source changed during copy. Use an offline disposable world.")
        print(f"{name}: initialized=false; all other uncompressed bytes and source unchanged")
    if (dest / "session.lock").exists():
        raise ValueError("Copied session lock unexpectedly.")


if __name__ == "__main__":
    main()
