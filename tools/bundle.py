"""Build source and upgrade archives without copying the launcher or third-party binaries."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

from build import MODULES, ROOT, MOD, OUTPOST, PACK, STELLAR, VERSION, build, digest, selected_modules, validate_module

DIST = ROOT / "dist"
RELEASE = VERSION.rsplit(" ", 1)[1]


def archive(name, entries):
    dest = DIST / f"Sencly-Project-{RELEASE}-{name}.zip"
    with ZipFile(dest, "w", compression=ZIP_DEFLATED) as z:
        for path, member in entries:
            if not path.resolve().is_relative_to(ROOT) or path.is_symlink():
                raise ValueError(path)
            z.write(path, member)
    with ZipFile(dest) as z:
        if z.testzip() is not None:
            raise ValueError(dest)
        print(dest.name, len(z.namelist()), digest(dest))


def bundle(verified=None):
    # A matching version does not prove that dist contains the current sources.
    modules = selected_modules()
    if STELLAR not in modules or OUTPOST not in modules:
        raise ValueError("The full quest bundle requires the Sencly Stellaris and Outpost modules. Core-only development: use tools/build.py, not tools/bundle.py.")
    if verified is None:
        build()
    else:
        import release_check
        report = release_check.verify(verified)
    for name in modules:
        validate_module(DIST / name)

    files = [ROOT / n for n in ("README.md", "mods.lock.json", ".gitignore", "modules/stellaris/README.md")]
    # The optional client artwork has two editable data archives. Only include
    # these named inputs in source, never locally built mods or player packs.
    parts = ROOT / "tools/art/white_orange/frontier/parts"
    files.extend(parts / name for name in ("fieldwork.zip", "hulls.zip", "revision.json"))
    for folder in (ROOT / "tools", ROOT / "docs"):
        for path in sorted(folder.rglob("*")):
            if "__pycache__" in path.parts or not path.is_file():
                continue
            recipe_fixture = path.suffix in {".json", ".mcmeta"} and path.is_relative_to(
                ROOT / "tools/audit-regression/factory-recipes")
            if recipe_fixture or path.suffix in {".py", ".java", ".md", ".txt", ".csv", ".tsv", ".png", ".patch", ".cjs"}:
                files.append(path)
    source_folders = [
        (ROOT / spec.rel_root / "src") if spec.rel_root != "." else (ROOT / "src")
        for spec in MODULES
    ]
    # Preserve repository-root mirrors used by the shipped integrity tests.
    mirrors = (ROOT / "config/ftbquests/quests", ROOT / "kubejs/server_scripts")
    for folder in (*source_folders, PACK, *mirrors):
        if not folder.exists():
            continue
        for path in sorted(folder.rglob("*")):
            if path.is_file() and path.suffix in {
                ".java", ".mcmeta", ".toml", ".json", ".snbt", ".txt", ".js", ".png", ".ogg",
                ".properties", ".fsh", ".vsh", ".glsl", ".lang", ".md",
            }:
                files.append(path)
    archive("source", [(path, path.relative_to(ROOT).as_posix()) for path in files])

    patch = [(DIST / name, "mods/" + name) for name in modules]
    for path in sorted((PACK / "config/ftbquests/quests").rglob("*.snbt")):
        patch.append((path, path.relative_to(PACK).as_posix()))
    for script in sorted((PACK / "kubejs").rglob("*.js")):
        patch.append((script, script.relative_to(PACK).as_posix()))
    patch.append((ROOT / "mods.lock.json", "mods.lock.json"))
    patch.append((ROOT / "README.md", "README.md"))
    patch.append((ROOT / "docs/qa/upgrade.md", "升级与回退.md"))
    patch.append((ROOT / "docs/data/rename.tsv", "旧件对照.tsv"))
    if verified is not None:
        # Generate the per-side file list from what actually joined the local server.
        import build as b
        from qa import harness
        proof = release_check.report_path(verified).parent
        server = {path.name for path in (proof / "fleet/mods").glob("*.jar")}
        expected = {entry["file"] for k, entry in b.LOCK.items() if k not in harness.CLIENT_ONLY}
        if server != expected | set(modules):
            raise ValueError("Server dependencies do not match the tested installation")
        manifest = DIST / f"Sencly-Project-{RELEASE}-files.tsv"
        lines = ["安装位置\t文件\tSHA-256"]
        for key, entry in sorted(b.LOCK.items()):
            side = "双端" if key not in harness.CLIENT_ONLY else "客户端"
            lines.append(f"{side}\tmods/{entry['file']}\t{entry['sha256']}")
        for name, checksum in report["release"]["files"].items():
            lines.append(f"双端\t{name}\t{checksum}")
        manifest.write_text("\n".join(lines)+"\n", encoding="utf-8-sig")
        patch.append((manifest, "双端文件清单.tsv"))
    archive("update-from-9640e10", patch)


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--verified", type=Path, help="Package the exact accepted build without recompiling")
    bundle(parser.parse_args().verified)
