"""Offline checks: python -B tools/test_bundle.py (no game or JDK required)."""
import json
import os
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile

# Satisfy build.py's import-time JDK check; no subprocess runs in these tests.
with TemporaryDirectory() as home, patch.dict(os.environ, JAVA_HOME=home):
    javac = Path(home) / "bin/javac.exe"
    javac.parent.mkdir()
    javac.touch()
    import bundle
    import build as builder
    import smoke


class ReleaseTests(unittest.TestCase):
    @patch.dict(os.environ, SENCLY_CORE_ONLY="1")
    def test_bundle(self):
        with TemporaryDirectory(dir=bundle.ROOT) as tmp, patch.object(bundle, "DIST", Path(tmp)):
            jar = bundle.DIST / bundle.MOD

            def write_jar(content, smoke=False):
                with ZipFile(jar, "w") as z:
                    z.writestr("META-INF/neoforge.mods.toml", f'[[mods]]\nmodId="sencly"\nversion="{bundle.RELEASE}"')
                    z.writestr("plan/sencly/Sencly.class", b"")
                    z.writestr("marker", content)
                    if smoke:
                        z.writestr("plan/sencly/Smoke.class", b"")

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

            with patch.object(bundle, "build", side_effect=lambda: write_jar("fresh")):
                bundle.bundle()
            textures = sorted((bundle.ROOT / "src/main/resources/assets/sencly/textures").rglob("*.png"))
            with ZipFile(next(bundle.DIST.glob("*-source.zip"))) as source:
                for texture in textures:
                    self.assertEqual(source.read(texture.relative_to(bundle.ROOT).as_posix()),
                                     texture.read_bytes())
                self.assertIn("docs/dsp-stage-checklist.md", source.namelist())
            with ZipFile(next(bundle.DIST.glob("*-update-*.zip"))) as update:
                self.assertEqual([n for n in update.namelist() if n.endswith(".jar")],
                                 ["mods/" + bundle.MOD])
                self.assertEqual(update.read("mods/" + bundle.MOD), jar.read_bytes())
                with ZipFile(jar) as built:
                    self.assertEqual(built.read("marker"), b"fresh")

    def test_staging_and_selection(self):
        with TemporaryDirectory() as tmp, patch.object(builder, "ROOT", Path(tmp)):
            folder = Path(tmp)
            (folder/"stellaris").mkdir()
            with patch.dict(os.environ, SENCLY_CORE_ONLY="0"):
                self.assertEqual(builder.selected_modules(), (builder.MOD, builder.STELLAR))
            with patch.dict(os.environ, SENCLY_CORE_ONLY="1"):
                self.assertEqual(builder.selected_modules(), (builder.MOD,))
            stale = folder/"sencly-0.3.0.jar"
            stale.touch()
            with self.assertRaisesRegex(ValueError, "extra JARs"):
                builder.check_stage(folder, (builder.MOD, builder.STELLAR))
            self.assertTrue(stale.exists())

    def test_stellaris(self):
        with TemporaryDirectory() as tmp:
            jar = Path(tmp)/builder.STELLAR
            def write(version="0.1.0", dep="required", duplicate=False):
                with ZipFile(jar, "w") as z:
                    z.writestr("META-INF/neoforge.mods.toml",
                               f'[[mods]]\nmodId="sencly_stellaris"\nversion="{version}"\n'
                               f'[[dependencies.sencly_stellaris]]\nmodId="sencly"\ntype="{dep}"\n'
                               'versionRange="[0.3.0,0.4.0)"')
                    z.writestr("plan/sencly/stellaris/Stellaris.class", b"")
                    if duplicate:
                        z.writestr("plan/sencly/Sencly.class", b"")
            write()
            builder.validate_module(jar)
            for kwargs in (dict(version="1"), dict(dep="optional"), dict(duplicate=True)):
                write(**kwargs)
                with self.assertRaises(ValueError):
                    builder.validate_module(jar)

    def test_smoke_modules(self):
        from unittest.mock import call
        folder = Path("mods")
        with patch.object(builder, "compile_mod") as compile_one, patch.object(builder, "validate_module"):
            smoke.compile_modules({}, folder, (builder.MOD, builder.STELLAR), test=True)
            self.assertEqual(compile_one.call_args_list, [
                call({}, folder/builder.MOD, test=True), call({}, folder/builder.STELLAR, test=False)])

    def test_refiner(self):
        recipe = json.loads((bundle.ROOT / "src/main/resources/data/sencly/recipe/refiner.json")
                            .read_text(encoding="utf8"))
        self.assertEqual(recipe["pattern"], [" C ", "CFC", " C "])
        self.assertEqual(recipe["key"]["C"]["item"], "minecraft:copper_ingot")
        self.assertEqual(recipe["key"]["F"]["item"], "minecraft:furnace")
        lang = Path("config/ftbquests/quests/lang/zh_cn.snbt")
        text = (bundle.PACK / lang).read_text(encoding="utf8")
        self.assertIn("熔炉放中间，上、下、左、右各放一个铜锭", text)
        if (bundle.ROOT / lang).exists():
            self.assertEqual(text, (bundle.ROOT / lang).read_text(encoding="utf8"))


if __name__ == "__main__":
    unittest.main()
