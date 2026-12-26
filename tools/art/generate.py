"""Rebuild tracked workshop assets in isolation, checking the checkout unless --write is given."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

import factory_models


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
RESOURCES = ROOT / "src/main/resources"


def java():
    for folder in (ROOT / ".build/JAVA21", Path(os.environ.get("JAVA_HOME", "."))):
        for exe in ("java", "java.exe"):
            binary = folder / "bin" / exe
            if binary.is_file():
                return binary.resolve()
    binary = shutil.which("java")
    if binary:
        return Path(binary)
    raise SystemExit("Cannot find JDK 21. Set JAVA_HOME.")


def render(output, proof=None):
    for source in ("ProductArt", "FactorySurfaces"):
        args = [proof] if proof and source == "ProductArt" else []
        subprocess.run([java(), "-Dfile.encoding=UTF-8", "-Djava.awt.headless=true",
                        HERE / (source + ".java"), output, *args], cwd=output, check=True)
    factory_models.generate(output / "assets/sencly")


def content(path):
    if not path.exists():
        return None
    data = path.read_bytes()
    return data.replace(b"\r\n", b"\n") if path.suffix in {".json", ".mcmeta"} else data


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--write", action="store_true", help="Apply updates in src/main/resources")
    cli.add_argument("--sheet", type=Path, help="Optional contact sheet for stock items")
    args = cli.parse_args()
    with tempfile.TemporaryDirectory(prefix="sencly-factory-") as folder:
        staging = Path(folder)
        render(staging, args.sheet.resolve() if args.sheet else None)
        files = sorted(f.relative_to(staging) for f in staging.rglob("*") if f.is_file())
        changed = [path for path in files if content(staging / path) != content(RESOURCES / path)]
        if changed and not args.write:
            raise SystemExit("Outdated generated resources. Run python -B tools/art/generate.py --write\n"
                             + "\n".join(map(str, changed)))
        for path in changed:
            target = RESOURCES / path
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(staging / path, target)
        print(f"Workshop assets: {len(files)} generated, {len(changed)} updates.")


if __name__ == "__main__":
    main()
