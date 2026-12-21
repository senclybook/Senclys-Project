"""Standalone JDK 21 suites. 'verify.py' drives these alongside the live candidate checks."""
from __future__ import annotations

import os
from pathlib import Path
import re
import subprocess
import tempfile

from qa import harness as h


def suites():
    roots = [h.b.ROOT / "src/test/java", *sorted((h.b.ROOT / "modules").glob("*/src/test/java"))]
    for root in roots:
        for f in sorted(root.rglob("*.java")):
            source = f.read_text("utf-8")
            if re.search(r"\bpublic\s+static\s+void\s+main\s*\(", source):
                yield f, ".".join(f.relative_to(root).with_suffix("").parts), []
            elif f.name.endswith("Test.java") and "@EventBusSubscriber" not in source:
                raise ValueError(f"Unreachable test: {f}")
    yield h.HERE.parent / "QuestAudit.java", "QuestAudit", ["config/ftbquests/quests", "pack/config/ftbquests/quests"]


def run(log=None):
    if not (h.b.STAGE / "mods" / h.b.MOD).is_file():
        raise RuntimeError("Compile the release with tools/build.py first")
    tests = list(suites())
    cp = h.classpath()
    failed = []
    with tempfile.TemporaryDirectory(prefix="standalone-", dir=h.b.CACHE) as tmp:
        out = h.javac(Path(tmp), [f for f, _, _ in tests], cp, log)
        env = {**os.environ, "CLASSPATH": str(out) + os.pathsep + cp}
        for _, suite, args in tests:
            print("=== " + suite, file=log, flush=True)
            result = subprocess.run([h.JAVA, "-Dfile.encoding=UTF-8", "-ea", suite, *args],
                                    cwd=h.b.ROOT, env=env, stdout=log, stderr=subprocess.STDOUT, timeout=90)
            if result.returncode:
                failed.append(suite)
    if failed:
        raise RuntimeError("Offline Java failures: " + ", ".join(failed))
    print(f"Passed {len(tests)} Java suites", file=log, flush=True)
    return [suite for _, suite, _ in tests]


if __name__ == "__main__":
    run()
