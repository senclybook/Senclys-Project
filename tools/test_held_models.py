"""The default kit must work without mounting an optional resource pack."""
import json
import re
import subprocess
import sys
import unittest
from zipfile import ZipFile

import build

ASSETS = build.ROOT / "src/main/resources/assets/sencly"
MODELS = ASSETS / "models/item/gear/physical"
HANDS = {f"{kind}person_{side}hand" for kind in ("first", "third") for side in ("left", "right")}


class HeldModelsTest(unittest.TestCase):
    def test_reproducible_meshes(self):
        # The mesh builder checks that there are no floating parts, overlapping boxes or invalid UVs.
        result = subprocess.run([sys.executable, "-B", "tools/held_models.py", "--check"],
                                cwd=build.ROOT, text=True, capture_output=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_default_kit(self):
        source = (build.ROOT / "src/main/java/plan/sencly/HeldGear.java").read_text(encoding="utf-8")
        fields = re.search(r"ITEMS\s*=\s*List\.of\((.*?)\);", source, re.S)[1]
        names = re.findall(r'"(\w+)"', fields)
        self.assertCountEqual(names, [p.stem for p in MODELS.glob("*.json")])
        self.assertTrue({"extractor", "extractor_mk2", "extractor_mk3", "wrench", "visor", "visor_mk2",
                         "line_probe", "structure_projector", "factory_blueprint", "wire_spool"} <= set(names))
        assets = set()
        shapes = set()
        for name in names:
            with self.subTest(item=name):
                path = MODELS / (name + ".json")
                model = json.loads(path.read_bytes())
                icon = ASSETS / "models/item" / path.name
                self.assertEqual(model["textures"]["particle"], json.loads(icon.read_bytes())["textures"]["layer0"])
                expected = HANDS | ({"head"} if name.startswith("visor") else set())
                self.assertEqual(set(model["display"]), expected)
                for view in expected:
                    self.assertTrue(all(0 < factor <= 1 for factor in model["display"][view]["scale"]))
                boxes = model["elements"]
                shape = tuple(tuple(el["from"] + el["to"]) for el in boxes)
                self.assertNotIn(shape, shapes, "duplicate physical geometry")
                shapes.add(shape)
                for i in range(3):
                    self.assertGreater(max(b["to"][i] for b in boxes) - min(b["from"][i] for b in boxes), 2)
                for box in boxes:
                    for face in box["faces"].values():
                        material = model["textures"][face["texture"].removeprefix("#")]
                        tile = ASSETS / "textures" / (material.removeprefix("sencly:") + ".png")
                        self.assertTrue(tile.is_file(), tile)
                        assets.add(tile)
                assets.update((path, icon))
        self.assertEqual(set((ASSETS / "textures/item/gear").glob("*.png")),
                         {p for p in assets if p.suffix == ".png"})
        # Standalone source checks are possible before a build. The offline gate builds first.
        jar = build.STAGE / "mods" / build.MOD
        if jar.is_file():
            with ZipFile(jar) as archive:
                for file in assets:
                    self.assertEqual(archive.read("assets/sencly/" + file.relative_to(ASSETS).as_posix()),
                                     file.read_bytes(), file.name)


if __name__ == "__main__":
    unittest.main()
