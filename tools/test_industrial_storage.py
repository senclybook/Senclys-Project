"""Offline storage contracts. Only new placements are audited, never old save readers."""
import ast
from itertools import combinations, product
import json
from pathlib import Path
import re
import struct
import sys
import unittest
from unittest.mock import patch


TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent
WAREHOUSE = 'sencly:warehouse'
STORAGE = (WAREHOUSE, 'sencly:construction_crate', 'sencly:handoff', 'sencly_outpost:relay')
RESOURCES = {'sencly': ROOT / 'src/main/resources',
             'sencly_outpost': ROOT / 'modules/outpost/src/main/resources'}
SIDES = ('west', 'east', 'down', 'up', 'north', 'south')


def read(path):
    return json.loads(path.read_bytes())


# Scan call arguments instead of lines. Block-state comparisons, item lookups,
# legacy imports and comments do not place anything in a visitor's world.
TOKEN = re.compile(r'//[^\n]*|/\*.*?\*/|""".*?"""|"(?:\\.|[^"\\])*"|\w+|\S', re.S)
WRITES = {'setBlock', 'setBlockState', 'setBlockAndUpdate', 'place', 'placeBlock',
          'put', 'fill', 'point', 'draw'}
COMMAND = re.compile(r'\b(?:setblock\s+(?:\S+\s+){3}|fill\s+(?:\S+\s+){6})minecraft:barrel\b')


def tokens(text):
    return [t for t in TOKEN.findall(text) if not t.startswith(('//', '/*'))]


def calls(parts):
    stack = []
    for i, token in enumerate(parts):
        if token == '(':
            stack.append(i)
        elif token == ')' and stack:
            start = stack.pop()
            if start:
                yield parts[start - 1], parts[start + 1:i]


def placements(text):
    parts = tokens(text)
    aliases = {'"minecraft:barrel"', 'BARREL'}
    for i, token in enumerate(parts[:-1]):
        if token == '=' and i and parts[i - 1].isidentifier():
            target = parts[i + 1:i + 4]
            if target[0] in aliases or target == ['Blocks', '.', 'BARREL']:
                aliases.add(parts[i - 1])
    for name, args in calls(parts):
        if name in WRITES and not aliases.isdisjoint(args):
            yield name
    for literal in parts:
        if literal.startswith('"') and COMMAND.search(literal):
            yield literal


def generated_tiles():
    # Art.java paints these directly into the build. Read the actual declarations
    # rather than requiring a local JVM, previously built jar or cached textures.
    code = (TOOLS / 'art/Art.java').read_text(encoding='utf-8')
    return {'sencly:block/' + json.loads(args[2]) for name, args in calls(tokens(code))
            if name in ('plate', 'metal') and len(args) > 3 and args[1] == ',' and args[2].startswith('"')}


def profile(elements, side):
    """Orthographic depth at pixel centres, independent of paint."""
    axis, positive = divmod(side, 2)
    boundary = 'to' if positive else 'from'
    p, q = [k for k in range(3) if k != axis]
    result = []
    for x, y in product(range(16), repeat=2):
        visible = [e for e in elements if e['from'][p] <= x + .5 < e['to'][p]
                   and e['from'][q] <= y + .5 < e['to'][q]]
        depth = (max if positive else min)((e[boundary][axis] for e in visible), default=None)
        if visible and not any(e[boundary][axis] == depth and SIDES[side] in e['faces'] for e in visible):
            raise AssertionError(('missing outer face', SIDES[side], x, y))
        result.append(depth)
    return result


class IndustrialStorage(unittest.TestCase):
    def test_craftable_before_research_from_one_warehouse(self):
        # Use the shipped graph with its ordinary home-world inputs. A starter
        # gift must not be the only way to replace a lost warehouse.
        with patch.object(sys, 'path', [str(TOOLS), *sys.path]):
            import industry
            graph = industry.ProductionGraph(industry.Catalog())
        excluded = {'minecraft:barrel', 'minecraft:chest', 'tech:energy', 'proof:alien_landing'}
        # The production graph treats all vanilla IDs as seeds, including typos
        # and late-game materials. Limit the basic storage line to local inputs.
        early_vanilla = {'minecraft:' + name for name in (
            'iron_ingot', 'iron_nugget', 'copper_ingot', 'glass', 'redstone', 'stone_slab')}
        early = graph.solve(excluded)
        no_stock = graph.solve(excluded | {WAREHOUSE})
        for key in STORAGE:
            with self.subTest(product=key):
                self.assertIn(key, early)
                self.assertNotIn(key, no_stock)
                job = graph.jobs[key]
                self.assertEqual(job['type'], 'minecraft:crafting_shaped')
                self.assertEqual(industry.results(job), {key: 1})
                rows = job['pattern']
                self.assertTrue(1 <= len(rows) <= 3 and 1 <= len(rows[0]) <= 3)
                self.assertTrue(all(len(row) == len(rows[0]) for row in rows))
                self.assertEqual(set(''.join(rows)) - {' '}, job['key'].keys())
                self.assertTrue(all(set(entry) == {'item'} for entry in job['key'].values()))
                costs = industry.costs(job)
                self.assertFalse(excluded.intersection(costs))
                self.assertLessEqual({i for i in costs if i.startswith('minecraft:')}, early_vanilla)
                self.assertTrue(all(item in early and early[item] < early[key] for item in costs))
                if key == WAREHOUSE:
                    self.assertIn('minecraft:iron_ingot', costs)
                    self.assertIn('minecraft:copper_ingot', costs)
                else:
                    self.assertEqual(costs[WAREHOUSE], 1)
                    self.assertGreater(len(costs), 1)

    def test_models_icons_drops_and_materials(self):
        generated = generated_tiles()
        shapes = {}
        for key in STORAGE:
            namespace, name = key.split(':')
            root = RESOURCES[namespace]
            assets = root / 'assets' / namespace
            model_id = f'{namespace}:block/{name}'
            variants = read(assets / 'blockstates' / (name + '.json'))['variants']
            self.assertIn(model_id, {v['model'] for v in variants.values()}, key)
            icon = read(assets / 'models/item' / (name + '.json'))
            self.assertEqual(icon['parent'], model_id)
            loot = read(root / 'data' / namespace / 'loot_table/blocks' / (name + '.json'))
            drops = [e['name'] for pool in loot['pools'] for e in pool['entries'] if e['type'] == 'minecraft:item']
            self.assertEqual(drops, [key])
            model = read(assets / 'models/block' / (name + '.json'))
            textures = model['textures']
            self.assertIn('particle', textures)
            for ref in set(textures.values()):
                if ref in generated:
                    continue
                ns, path = ref.split(':')
                if ns == 'minecraft':
                    self.assertIn(path, {'block/' + material for material in
                                        ('white_concrete', 'orange_concrete', 'light_blue_concrete',
                                         'cyan_concrete', 'polished_andesite')})
                    continue
                png = RESOURCES[ns] / 'assets' / ns / 'textures' / (path + '.png')
                self.assertTrue(png.is_file(), (key, ref))
                data = png.read_bytes()
                self.assertEqual(data[:8], b'\x89PNG\r\n\x1a\n')
                w, h = struct.unpack_from('>II', data, 16)
                self.assertTrue(w == h and w >= 16, (key, ref, w, h))
            elements = model['elements']
            self.check_elements(key, elements, textures)
            shapes[key] = [profile(elements, side) for side in range(6)]
        for a, b in combinations(STORAGE, 2):
            # A paint swap or single badge cannot stand in for a distinct housing.
            differences = [sum(u != v for u, v in zip(x, y)) for x, y in zip(shapes[a], shapes[b])]
            self.assertGreaterEqual(max(differences), 16, (a, b, differences))

    def check_elements(self, key, elements, textures):
        self.assertTrue(elements, key)
        neighbours = [set() for _ in elements]
        for i, part in enumerate(elements):
            self.assertEqual((len(part['from']), len(part['to'])), (3, 3))
            self.assertTrue(all(0 <= a < b <= 16 for a, b in zip(part['from'], part['to'])), (key, i))
            for j, other in enumerate(elements[:i]):
                span = [min(part['to'][k], other['to'][k]) - max(part['from'][k], other['from'][k])
                        for k in range(3)]
                if key in (WAREHOUSE, 'sencly:construction_crate'):
                    self.assertLessEqual(min(span), 0, (key, i, j, 'overlap'))
                if min(span) >= 0 and span.count(0) <= 1:
                    neighbours[i].add(j)
                    neighbours[j].add(i)
            self.assertTrue(part['faces'], (key, i))
            for face, spec in part['faces'].items():
                side = SIDES.index(face)
                self.assertIn(spec['texture'], {'#' + k for k in textures}, (key, i, face))
                if 'cullface' in spec:
                    self.assertEqual(spec['cullface'], face)
                    edge = part['to' if side % 2 else 'from'][side // 2]
                    self.assertEqual(edge, 16 * (side % 2))
                if 'uv' in spec:
                    u, v, U, V = spec['uv']
                    self.assertTrue(u != U and v != V and all(0 <= n <= 16 for n in spec['uv']))
        seen, todo = {0}, [0]
        while todo:
            for child in neighbours[todo.pop()] - seen:
                seen.add(child)
                todo.append(child)
        self.assertEqual(len(seen), len(elements), (key, 'disconnected geometry'))

    def test_demo_and_test_placements(self):
        for folder in ('qa/current', 'qa/legacy', 'art/white_orange'):
            root = TOOLS / folder
            sources = list(root.rglob('*.java'))
            self.assertTrue(sources, folder)
            for path in sources:
                self.assertEqual(list(placements(path.read_text(encoding='utf-8-sig'))), [], path)
            for path in root.rglob('*.py'):
                tree = ast.parse(path.read_text(encoding='utf-8-sig'))
                commands = [n.value for n in ast.walk(tree) if isinstance(n, ast.Constant)
                            and isinstance(n.value, str) and COMMAND.search(n.value)]
                self.assertEqual(commands, [], path)

    def test_reader_and_placement_distinction(self):
        legacy = '''// world.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
            if (old.is(Blocks.BARREL) && be instanceof BarrelBlockEntity store)
                move(store, "minecraft:barrel");
            world.setBlockAndUpdate(pos, Warehouse.BLOCK.get().defaultBlockState());'''
        self.assertFalse(list(placements(legacy)))
        for call in ('world.setBlock(pos,\n Blocks . BARREL.defaultBlockState(), flags);',
                     'Block legacy = Blocks.BARREL; point(world, 3, 0, 2, legacy);',
                     'place(world, pos(2, 3), "minecraft:barrel");',
                     'command("setblock ~ ~-1 ~ minecraft:barrel");'):
            self.assertTrue(list(placements(call)), call)


if __name__ == '__main__':
    unittest.main()
