"""Offline checks: python -B tools/test_bundle.py (no game or JDK required)."""
import json
import os
from pathlib import Path
import struct
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import call, patch
from zipfile import ZipFile

# Only the Python art checks run in subprocesses. No compiler or game starts.
with TemporaryDirectory() as home, patch.dict(os.environ, JAVA_HOME=home):
    javac = Path(home) / "bin/javac.exe"
    javac.parent.mkdir()
    javac.touch()
    import bundle
    import build as builder


class ReleaseTests(unittest.TestCase):
    def check_art_export(self, source, art):
        """The published sources must build the resource packs without local dist or PCL."""
        icons = "src/main/resources/assets/sencly/models/item/"
        with TemporaryDirectory() as tmp:
            root = Path(tmp).resolve()
            for name in source.namelist():
                if name.startswith(art) or (name.startswith(icons) and name.endswith(".json")):
                    source.extract(name, root)
            for archive in ("fieldwork.zip", "hulls.zip"):
                with ZipFile(root / art / "parts" / archive) as data:
                    self.assertIsNone(data.testzip())
                    self.assertFalse(any(n.lower().endswith((".jar", ".class", ".exe", ".dll"))
                                         for n in data.namelist()))
            for args in (["test_frontier.py"], ["rebuild.py", "--resources-only", "--check"]):
                result = subprocess.run([sys.executable, "-B", root / art / args[0], *args[1:]],
                                        cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=90)
                self.assertEqual(result.returncode, 0, result.stdout.decode("utf-8", errors="replace"))
            self.assertFalse((root / "dist").exists())
            self.assertEqual(len(list((root / ".build/frontier-release").glob("*.zip"))), 3)

    @patch.dict(os.environ, SENCLY_CORE_ONLY="1")
    def test_core_only_bundle_rejected_before_build(self):
        with patch.object(bundle, "build") as build, patch.object(bundle, "archive") as archive:
            with self.assertRaisesRegex(ValueError, "full quest bundle requires"):
                bundle.bundle()
            build.assert_not_called()
            archive.assert_not_called()

    @patch.object(bundle, "selected_modules", return_value=(builder.MOD, builder.OUTPOST, builder.STELLAR))
    def test_bundle(self, _selection):
        with TemporaryDirectory(dir=bundle.ROOT) as tmp, patch.object(bundle, "DIST", Path(tmp)):
            jar = bundle.DIST / bundle.MOD
            for satellite in builder.MODULES:
                if satellite.jar not in (builder.OUTPOST, builder.STELLAR):
                    continue
                with ZipFile(bundle.DIST / satellite.jar, "w") as z:
                    z.writestr("META-INF/neoforge.mods.toml",
                               f'[[mods]]\nmodId="{satellite.mod_id}"\nversion="{satellite.version}"\n'
                               f'[[dependencies.{satellite.mod_id}]]\nmodId="sencly"\ntype="required"\n'
                               'versionRange="[0.3.0,0.4.0)"')
                    z.writestr(satellite.entrypoint, b"")

            def write_jar(content, smoke=False, mixin=False):
                with ZipFile(jar, "w") as z:
                    z.writestr("META-INF/neoforge.mods.toml", f'[[mods]]\nmodId="sencly"\nversion="{bundle.RELEASE}"')
                    z.writestr("plan/sencly/Sencly.class", b"")
                    z.writestr("marker", content)
                    if smoke:
                        z.writestr("plan/sencly/Smoke.class", b"")
                    if mixin:
                        z.writestr("sencly.client.mixins.json", "{}")

            write_jar("stale")
            with patch.object(bundle, "archive") as archive, patch.object(bundle, "build") as build:
                build.side_effect = RuntimeError("compile failed")
                with self.assertRaisesRegex(RuntimeError, "compile failed"):
                    bundle.bundle()
                archive.assert_not_called()
                build.side_effect = lambda: write_jar("test", smoke=True)
                with self.assertRaisesRegex(ValueError, "Smoke"):
                    bundle.bundle()
                archive.assert_not_called()
                build.side_effect = lambda: write_jar("test", mixin=True)
                with self.assertRaisesRegex(ValueError, "mixin-free"):
                    bundle.bundle()
                archive.assert_not_called()

            with patch.object(bundle, "build", side_effect=lambda: write_jar("fresh")):
                bundle.bundle()
            textures = sorted((bundle.ROOT / "src/main/resources/assets/sencly/textures").rglob("*.png"))
            with ZipFile(next(bundle.DIST.glob("*-source.zip"))) as source:
                for texture in textures:
                    self.assertEqual(source.read(texture.relative_to(bundle.ROOT).as_posix()),
                                     texture.read_bytes())
                self.assertIn("docs/qa/acceptance.md", source.namelist())
                art = "tools/art/white_orange/frontier/"
                self.assertEqual({n for n in source.namelist() if n.startswith(art+"parts/")},
                                 {art+"parts/"+n for n in ("revision.json", "hulls.zip", "fieldwork.zip")})
                for name in ("rebuild.py", "viewer/FreightFinish.java", "gear/equipment.py",
                             "parts/revision.json", "parts/hulls.zip", "parts/fieldwork.zip"):
                    self.assertEqual(source.read(art+name), (bundle.ROOT/art/name).read_bytes())
                self.check_art_export(source, art)
                for mirror in ("config/ftbquests/quests", "kubejs/server_scripts"):
                    for path in sorted((bundle.PACK / mirror).rglob("*")):
                        if not path.is_file():
                            continue
                        member = path.relative_to(bundle.PACK).as_posix()
                        self.assertEqual(source.read(member), source.read("pack/" + member))
                fixtures = bundle.ROOT / "tools/audit-regression/factory-recipes"
                paths = sorted(fixtures.rglob("*.json")) + [fixtures / "pack.mcmeta"]
                self.assertGreaterEqual(len(paths), 3)
                for fixture in paths:
                    self.assertEqual(source.read(fixture.relative_to(bundle.ROOT).as_posix()),
                                     fixture.read_bytes())
            with ZipFile(next(bundle.DIST.glob("*-update-*.zip"))) as update:
                self.assertFalse(any(n.startswith(art) or n.endswith(".zip") for n in update.namelist()))
                self.assertEqual([n for n in update.namelist() if n.endswith(".jar")],
                                 ["mods/" + bundle.MOD, "mods/" + builder.OUTPOST, "mods/" + builder.STELLAR])
                self.assertEqual(update.read("mods/" + bundle.MOD), jar.read_bytes())
                with ZipFile(jar) as built:
                    self.assertEqual(built.read("marker"), b"fresh")

    def test_staging_and_selection(self):
        with TemporaryDirectory() as tmp, patch.object(builder, "ROOT", Path(tmp)):
            folder = Path(tmp)
            (folder / "modules/arrival").mkdir(parents=True)
            (folder / "modules/outpost").mkdir(parents=True)
            (folder / "modules/stellaris").mkdir(parents=True)
            with patch.dict(os.environ, SENCLY_CORE_ONLY="0"):
                self.assertEqual(builder.selected_modules(), (builder.MOD, builder.ARRIVAL, builder.OUTPOST, builder.STELLAR))
            with patch.dict(os.environ, SENCLY_CORE_ONLY="1"):
                self.assertEqual(builder.selected_modules(), (builder.MOD,))
            stale = folder / "sencly-0.3.0.jar"
            stale.touch()
            with self.assertRaisesRegex(ValueError, "extra JARs"):
                builder.check_stage(folder, (builder.MOD, builder.ARRIVAL, builder.OUTPOST, builder.STELLAR))
            self.assertTrue(stale.exists())

    def test_reused_pack_stage_rejects_stale_active_files_without_deleting(self):
        with TemporaryDirectory() as tmp:
            stage = Path(tmp)
            # Known pack input can be replaced; unrelated runtime/user files survive.
            good = stage / "config/ftbquests/quests/chapters/guide.snbt"
            good.parent.mkdir(parents=True)
            good.write_text("an older copy at the current path")
            kept = {
                "config/ftbquests/quests/chapters/old.snbt.bak": b"archive",
                "kubejs/server_scripts/renamed.js.disabled": b"disabled",
                "kubejs/README.txt": b"generated help",
                "saves/manual-copy/level.dat": b"world",
            }
            for rel, value in kept.items():
                item = stage / rel
                item.parent.mkdir(parents=True, exist_ok=True)
                item.write_bytes(value)

            paths = ["config/ftbquests/quests/chapters/old.snbt",
                     "kubejs/server_scripts/removed.js", "kubejs/startup_scripts/old.js",
                     "kubejs/client_scripts/old.js"]
            for rel in paths:
                item = stage / rel
                item.parent.mkdir(parents=True, exist_ok=True)
                item.write_bytes(b"stale")
            with self.assertRaisesRegex(ValueError, "extra quest/script files") as raised:
                builder.install_pack_files(stage, "version:3955")
            for rel in paths:
                self.assertIn(rel, str(raised.exception))
                self.assertEqual((stage / rel).read_bytes(), b"stale")
                with self.subTest(rel=rel):
                    (stage / rel).rename(stage / (Path(rel).stem + "-" + Path(rel).parent.name + ".backup"))
            self.assertEqual(good.read_text(), "an older copy at the current path")
            self.assertFalse((stage / "options.txt").exists())
            builder.install_pack_files(stage, "version:3955")
            self.assertEqual(good.read_bytes(), (builder.PACK / good.relative_to(stage)).read_bytes())
            for rel, value in kept.items():
                self.assertEqual((stage / rel).read_bytes(), value)

    def test_satellite_modules(self):
        with TemporaryDirectory() as tmp:
            for spec in builder.MODULES:
                if not spec.requires_core:
                    continue
                jar = Path(tmp) / spec.jar

                def write(version=spec.version, dep="required", duplicate=False):
                    with ZipFile(jar, "w") as z:
                        z.writestr("META-INF/neoforge.mods.toml",
                                   f'[[mods]]\nmodId="{spec.mod_id}"\nversion="{version}"\n'
                                   f'[[dependencies.{spec.mod_id}]]\nmodId="sencly"\ntype="{dep}"\n'
                                   'versionRange="[0.3.0,0.4.0)"')
                        z.writestr(spec.entrypoint, b"")
                        if duplicate:
                            z.writestr("plan/sencly/Sencly.class", b"")

                write()
                builder.validate_module(jar)
                for kwargs in (dict(version="9.9.9"), dict(dep="optional"), dict(duplicate=True)):
                    write(**kwargs)
                    with self.assertRaises(ValueError):
                        builder.validate_module(jar)

    def test_release_modules_are_compiled_once(self):
        folder = Path("mods")
        mods = (builder.MOD, builder.ARRIVAL, builder.OUTPOST, builder.STELLAR)
        with patch.object(builder, "compile_mod") as compile_one, patch.object(builder, "validate_module") as validate:
            builder.compile_modules({}, folder, mods)
            self.assertEqual(compile_one.call_args_list, [call({}, folder / mod) for mod in mods])
            self.assertEqual(validate.call_args_list, [call(folder / mod) for mod in mods])

    def test_refiner(self):
        recipe = json.loads((bundle.ROOT / "src/main/resources/data/sencly/recipe/refiner.json")
                            .read_text(encoding="utf8"))
        self.assertEqual(recipe["pattern"], [" C ", "CFC", " C "])
        self.assertEqual(recipe["key"]["C"]["item"], "minecraft:copper_ingot")
        self.assertEqual(recipe["key"]["F"]["item"], "minecraft:furnace")
        lang = Path("config/ftbquests/quests/lang/zh_cn.snbt")
        text = (bundle.PACK / lang).read_text(encoding="utf8")
        self.assertNotIn("熔炉放中间", text)
        self.assertIn('proof: "refined"', (bundle.PACK / "config/ftbquests/quests/chapters/stage_starcore.snbt").read_text(encoding="utf8"))
        if (bundle.ROOT / lang).exists():
            self.assertEqual(text, (bundle.ROOT / lang).read_text(encoding="utf8"))

    def test_component_item_textures(self):
        """Check original components and the new detailed equipment, including animated strips."""
        roots = [bundle.ROOT / "src/main/resources/assets"]
        roots.extend((bundle.ROOT / "modules").glob("*/src/main/resources/assets"))
        item_pngs = []
        for base in roots:
            if base.exists():
                item_pngs.extend(sorted(base.glob("*/textures/item/*.png")))
        self.assertGreaterEqual(len(item_pngs), 52)
        for png in item_pngs:
            data = png.read_bytes()
            self.assertEqual(data[:8], b"\x89PNG\r\n\x1a\n", png.as_posix())
            w, h = struct.unpack(">II", data[16:24])
            self.assertIn(w, (32, 64), str(png))
            self.assertEqual(h % w, 0, str(png))
            if h != w:
                self.assertIn("animation", json.loads(Path(str(png)+".mcmeta").read_text("utf8")))
        self.assertFalse((bundle.ROOT / "docs/gtnh-materials").exists(),
                         "Obsolete GTNH resourcepack directory should not exist once built-in default")


if __name__ == "__main__":
    unittest.main()
