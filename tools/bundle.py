"""Build source and upgrade archives without copying the launcher or third-party binaries."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

from build import MODULES, ROOT, MOD, PACK, VERSION, build, digest, selected_modules, validate_module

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


def bundle():
    # A matching version does not prove that dist contains the current sources.
    build()
    modules = selected_modules()
    for name in modules:
        validate_module(DIST / name)

    files = [ROOT / n for n in ("README.md", "mods.lock.json", ".gitignore",
                                  "tools/QuestAudit.java", "tools/build.py", "tools/Art.java", "tools/models.py", "tools/smoke.py", "tools/bundle.py", "tools/test_bundle.py", "tools/fetch_locked_addons.py",
                                  "docs/scan.png", "docs/dock.png", "docs/technology.png", "docs/factory.png", "docs/arrival-a.png", "docs/arrival-b.png",
                                  "docs/freighter.png", "docs/wreck.png", "docs/belt.png", "docs/line.png", "docs/foundry.png",
                                  "docs/quests.png", "docs/settings.png", "docs/oritech-electric-handoff.md", "docs/sencly-modules.md", "stellaris/README.md", f"docs/{RELEASE}-test.txt")]
    source_folders = [
        (ROOT / spec.rel_root / "src") if spec.rel_root != "." else (ROOT / "src")
        for spec in MODULES
    ]
    for folder in (*source_folders, PACK):
        if not folder.exists():
            continue
        for path in sorted(folder.rglob("*")):
            if path.is_file() and path.suffix in {".java", ".mcmeta", ".toml", ".json", ".snbt", ".txt", ".js"}:
                files.append(path)
    archive("source", [(path, path.relative_to(ROOT).as_posix()) for path in files])

    patch = [(DIST / name, "mods/" + name) for name in modules]
    for path in sorted((PACK / "config/ftbquests/quests").rglob("*.snbt")):
        patch.append((path, path.relative_to(PACK).as_posix()))
    for script in sorted((PACK / "kubejs").rglob("*.js")):
        patch.append((script, script.relative_to(PACK).as_posix()))
    patch.append((ROOT / "mods.lock.json", "mods.lock.json"))
    patch.append((ROOT / "README.md", "README-0.3.0.md"))
    archive("update-from-0.2.0", patch)


if __name__ == "__main__":
    bundle()
