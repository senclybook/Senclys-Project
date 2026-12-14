"""Build source and upgrade archives without copying the launcher or third-party binaries."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

from build import ROOT, MOD, PACK, VERSION, digest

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
    DIST.mkdir(exist_ok=True)
    files = [ROOT / n for n in ("README.md", "mods.lock.json", ".gitignore",
                                  "tools/QuestAudit.java", "tools/build.py", "tools/Art.java", "tools/models.py", "tools/smoke.py", "tools/bundle.py",
                                  "docs/scan.png", "docs/dock.png", "docs/technology.png", "docs/factory.png", "docs/arrival-a.png", "docs/arrival-b.png",
                                  "docs/freighter.png", "docs/wreck.png", "docs/belt.png", "docs/line.png", "docs/foundry.png",
                                  "docs/quests.png", "docs/settings.png", f"docs/{RELEASE}-test.txt")]
    for folder in (ROOT / "src", PACK):
        for path in sorted(folder.rglob("*")):
            if path.is_file() and path.suffix in {".java", ".mcmeta", ".toml", ".json", ".snbt", ".txt", ".js"}:
                files.append(path)
    archive("source", [(path, path.relative_to(ROOT).as_posix()) for path in files])

    with ZipFile(DIST / MOD) as jar:
        if (f'version="{RELEASE}"' not in jar.read("META-INF/neoforge.mods.toml").decode()
                or "plan/sencly/Smoke.class" in jar.namelist()):
            raise ValueError("Build the release jar before packaging")
    patch = [(DIST / MOD, "mods/" + MOD)]
    for path in sorted((PACK / "config/ftbquests/quests").rglob("*.snbt")):
        patch.append((path, path.relative_to(PACK).as_posix()))
    for script in sorted((PACK / "kubejs").rglob("*.js")):
        patch.append((script, script.relative_to(PACK).as_posix()))
    patch.append((ROOT / "mods.lock.json", "mods.lock.json"))
    patch.append((ROOT / "README.md", "README-0.3.0.md"))
    archive("update-from-0.2.0", patch)


if __name__ == "__main__":
    bundle()
