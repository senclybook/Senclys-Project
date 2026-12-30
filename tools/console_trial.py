"""Exercise the real Chinese console stack in a new, disposable single-player world.

Build with verify.py --only offline first. No PCL settings, production jars or
shared worlds are changed. All extra classes go into the temporary instance.
"""
import argparse
from collections import Counter
import json
import os
from pathlib import Path
import re
import tempfile

from qa import harness as h


def diagnostics(log):
    """Count stable error, mixin and resource diagnostics independent of time, thread and load order."""
    pattern = re.compile(r"/(?:ERROR|FATAL)\]|/WARN\] \[(?:mixin/|wick/|minecraft/"
                         r"(?:ModelManager|ModelBakery|Texture|BlockState|Font|Language|Atlas|Util))")
    with log.open(encoding="utf8", errors="replace") as lines:
        return Counter(line.split("] ", 2)[-1].strip() for line in lines if pattern.search(line))


def run(compile_only=False, baseline=None, research=False):
    before = diagnostics(baseline) if baseline else None
    root = Path(tempfile.mkdtemp(prefix="qa-console-", dir=h.b.CACHE))
    print(root, flush=True)
    classes = h.compile_probes(root)
    # Reuse the same live JEI, quest and schematic checks as the multiplayer suite.
    h.javac(classes, (h.HERE / "console").glob("*.java"), str(classes) + os.pathsep + h.classpath())
    if compile_only:
        return
    hashes = {}
    for file in [*h.b.MODULE_BY_JAR, *h.b.DEPS]:
        hashes[file] = h.b.digest(h.b.STAGE / "mods" / file)
    for dep in h.b.LOCK.values():
        if hashes[dep["file"]] != dep["sha256"]:
            raise RuntimeError("Unexpected client dependency " + dep["file"])
    (root / "artifacts.json").write_text(json.dumps(hashes, indent=2), encoding="utf8")
    dst = h.folder(root, "console", classes, server=False)
    if research:
        (dst / ".research-trial").touch()
    h.verdict(dst, h.client(dst, 0, 0, False), 570, "CLIENT")
    current = diagnostics(dst / "console.log")
    added = current - before if before is not None else Counter()
    report = {"observed": current.total(), "baseline": before.total() if before is not None else None,
              "added": added, "removed": before - current if before is not None else {}}
    (root / "diagnostics.json").write_text(json.dumps(report, indent=2), encoding="utf8")
    if added:
        raise RuntimeError(f"New client diagnostics, see {root / 'diagnostics.json'}")
    if before is not None:
        print(f"Compared {current.total()} diagnostics with {before.total()} in the baseline, no additions")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--baseline", type=Path, help="Optional prior console.log from the same pack and scenario")
    parser.add_argument("--research", action="store_true", help="Play the single-station science introduction")
    args = parser.parse_args()
    run(args.compile_only, args.baseline, args.research)
