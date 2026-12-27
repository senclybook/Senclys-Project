"""Check the pack's FTB chapter maps, not the player's save or client files.

QuestAudit owns SNBT semantics. Here we inspect the canonical chapter layout
in quest units (centre lines and nominal icon radii, not a screen capture).
"""
from itertools import combinations
from math import dist
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
CHAPTERS = Path("config/ftbquests/quests/chapters")


def point_to_segment(p, a, b):
    dx, dy = b[0] - a[0], b[1] - a[1]
    length2 = dx * dx + dy * dy
    if not length2:
        return dist(p, a)
    t = ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / length2
    t = max(0, min(1, t))
    return dist(p, (a[0] + t * dx, a[1] + t * dy))


def side(a, b, p):
    return (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0])


class ChapterLayout(unittest.TestCase):
    def test_routes_stay_together(self):
        # Keep the job and the steps needed to finish it on the same page.
        routes = {
            "guide": (105, 7, 8, 9, 102, 103, 104, 1, 2, 3, 10, 13, 14),
            "sencly": (1302, 1204, 1206, 1004, 1303, 812),
            "workshop": (807, 1210, 1213),
            "stage_materials": (201, 202, 203, 205),
            "research": (1123, 815, 814, 1310, 1318, 1319, 1320, 817, 819),
            "routes": (818, 820, 821, 822, 1325),
            "gravity": (1102, 1330, 1332, 1219, 1333, 606, 1336),
            "dyson": (1125, 1104),
            "stellar": (1403, 1404, 1405),
            "stage_logistics": (15, 18, 302, 305, 1390, 1391),
            "stage_expedition": (604, 605, 911, 912, 913),
        }
        for name, suffixes in routes.items():
            chapter = (ROOT / CHAPTERS / (name + ".snbt")).read_text(encoding="utf-8")
            for n in suffixes:
                self.assertIn(f'id: "520000000000{n:04d}"', chapter, name)
        factory = (ROOT / CHAPTERS / "stage_starcore.snbt").read_text(encoding="utf-8")
        for n in (8, 9):
            self.assertIn(f'id: "6200000000000{n:03d}"', factory)

    def test_readable_edges(self):
        files = sorted((ROOT / CHAPTERS).glob("*.snbt"))
        self.assertTrue(files)
        language = (ROOT / CHAPTERS.parent / "lang/zh_cn.snbt").read_text(encoding="utf-8")
        titles = dict(re.findall(r'^  quest\.(\w+)\.title: "(.*)"$', language, re.M))
        subtitles = dict(re.findall(r'^  quest\.(\w+)\.quest_subtitle: "(.*)"$', language, re.M))
        joins = set()
        for file in files:
            with self.subTest(chapter=file.stem):
                self.assertEqual(file.read_bytes(), (ROOT / "pack" / CHAPTERS / file.name).read_bytes())
                centres, radii, deps = {}, {}, []
                rows = re.findall(r"^    \{\n(.*?)^    \}$", file.read_text(encoding="utf-8"), re.M | re.S)
                self.assertTrue(rows)
                for row in rows:
                    fields = dict(re.findall(r"^      (id|x|y|size|dependencies): (.+)$", row, re.M))
                    key = fields["id"].strip('"')
                    self.assertNotIn(key, centres)
                    centres[key] = tuple(float(fields[k].rstrip("d")) for k in ("x", "y"))
                    radii[key] = float(fields.get("size", "1").rstrip("d")) / 2
                    parents = re.findall(r'"([0-9A-F]{16})"', fields.get("dependencies", ""))
                    deps.extend((parent, key) for parent in parents)
                    if len(parents) > 1:
                        joins.add(key)
                        self.assertEqual(len(set(parents)), 2)
                        self.assertIn('dependency_requirement: "all_completed"', row)
                        self.assertNotIn("min_required_dependencies:", row)
                        for parent in parents:
                            self.assertIn(titles[parent], subtitles[key])

                edges = [(a, b) for a, b in deps if a in centres]
                for key in joins.intersection(centres):
                    local = [centres[a] for a, b in edges if b == key]
                    if len(local) == 2:
                        # Local branches meet at a right angle. Cross-page links have no line.
                        x, y = centres[key]
                        self.assertEqual(sum(a == x for a, b in local), 1, key)
                        self.assertEqual(sum(b == y for a, b in local), 1, key)
                for a, b in combinations(centres, 2):
                    self.assertGreaterEqual(dist(centres[a], centres[b]), radii[a] + radii[b] + .5, (a, b))
                for a, b in edges:
                    for k in centres.keys() - {a, b}:
                        d = point_to_segment(centres[k], centres[a], centres[b])
                        self.assertGreaterEqual(d, radii[k] + .2, f"{a} -> {b} passes through {k}")
                for (i, j), (k, m) in combinations(edges, 2):
                    if len({i, j, k, m}) < 4:
                        continue
                    a, b, c, d = (centres[q] for q in (i, j, k, m))
                    crosses = side(a, b, c) * side(a, b, d) < 0 and side(c, d, a) * side(c, d, b) < 0
                    self.assertFalse(crosses, f"crossed lines: {i} -> {j}, {k} -> {m}")
        self.assertEqual(joins, {f"520000000000{n:04d}" for n in (812, 814, 1333, 1125)})


if __name__ == "__main__":
    unittest.main()
