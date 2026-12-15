"""Regenerate only the three working-state overlays. No dependencies beyond Python 3.

Run from the repository root: python tools/art/working_overlays.py [--check]
The underlying models and inventory sprites remain entirely static.
"""
import argparse
import json
import math
from pathlib import Path
import struct
import zlib

ROOT = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/sencly'
PX = 32
EPS = 1 / 32  # model units: roughly 2 mm, so a decal never shares a depth plane
files = {}


def document(path, obj):
    files[path] = (json.dumps(obj, indent=2) + '\n').encode()


def chunk(tag, buf):
    return struct.pack('>I', len(buf)) + tag + buf + struct.pack('>I', zlib.crc32(tag + buf))


def animation(name, frames, ticks, pixel):
    """Vertical RGB strip. Every overlay is an opaque, precisely cropped patch."""
    buf = bytearray()
    for f in range(frames):
        for y in range(PX):
            buf.append(0)  # PNG filter: None
            for x in range(PX):
                buf.extend(pixel(x, y, f).to_bytes(3, 'big'))
    head = struct.pack('>IIBBBBB', PX, PX * frames, 8, 2, 0, 0, 0)
    path = f'textures/block/{name}.png'
    files[path] = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', head) +
                   chunk(b'IDAT', zlib.compress(buf, 9)) + chunk(b'IEND', b''))
    document(path + '.mcmeta', {'animation': {'frametime': ticks, 'interpolate': False}})


def decal(face, start, end, material, uv, cull=False):
    surface = {'texture': '#' + material, 'uv': uv}
    if cull:
        surface['cullface'] = face
    return {'from': start, 'to': end, 'faces': {face: surface}}


def side_panels(x, y, w, h, material):
    """Map a rectangle in the 32px base side texture to its exact 4 visible positions."""
    a, b = x / 2, (x + w) / 2
    lo, hi = (PX - y - h) / 2, (PX - y) / 2
    uv = [a, y / 2, b, (y + h) / 2]
    return [
        decal('north', [16-b, lo, -EPS], [16-a, hi, 0], material, uv, True),
        decal('south', [a, lo, 16], [b, hi, 16+EPS], material, uv, True),
        decal('west', [-EPS, lo, a], [0, hi, b], material, uv, True),
        decal('east', [16, lo, 16-b], [16+EPS, hi, 16-a], material, uv, True),
    ]


def machine(name, parts, particle, rotates=False):
    panels = {face['texture'][1:] for p in parts for face in p['faces'].values()}
    tex = {'particle': 'sencly:block/' + particle}
    for part in sorted(panels):
        tex[part] = 'sencly:block/' + part
    document(f'models/block/{name}_working.json', {
        'parent': 'minecraft:block/block', 'textures': tex, 'elements': parts,
    })
    layers = []
    for facing in (['north', 'east', 'south', 'west'] if rotates else [None]):
        base = {'model': 'sencly:block/' + name}
        when = {}
        if facing:
            when['facing'] = facing
            base['y'] = {'north': 0, 'east': 90, 'south': 180, 'west': 270}[facing]
        layers.append({'when': when, 'apply': base} if when else {'apply': base})
        layers.append({'when': dict(when, working='true'),
                       'apply': dict(base, model=base['model'] + '_working')})
    document(f'blockstates/{name}.json', {'multipart': layers})


def roller(x, y, frame):
    # Two counter-rotating drums, steel leading teeth and a copper strike band.
    shift = frame if x < 16 else -frame
    row = (y - shift) % 12
    colors = (0x393732, 0x554334, 0xba7741, 0xdda35c, 0x885330, 0x463c35,
              0x414345, 0x62686a, 0x9da3a1, 0xbbbdaf, 0x73797b, 0x434749)
    return colors[row]


def crusher():
    animation('crusher_roller', 12, 2, roller)
    parts = []
    for idx, z in enumerate((5, 10)):
        for i, x in enumerate((4.25, 6.25, 8.25, 10.25)):
            u, v = idx * 8 + 1, 1 + (i % 2) * 3
            parts.append(decal('up', [x, 14.5, z + .65], [x + 1.5, 14.5 + EPS, z + 3.35],
                               'crusher_roller', [u, v, u + 3, v + 5]))
            if idx == 0:
                # Visible front faces of the first drum: texture flows upward.
                parts.append(decal('north', [x, 11, z - .25 - EPS], [x + 1.5, 14, z - .25],
                                   'crusher_roller', [u + 8, v, u + 11, v + 6]))
    machine('crusher', parts, 'crusher_guard', rotates=True)


# The 14x10 window inset of PowerArt.matrixFaces, under the moving optical bar.
GLASS = (
    'aaaaaabcaaaaaa',
    'aaaabbdeccaaaa',
    'aabbdddeeeccaa',
    'aaffdddeeeggaa',
    'aaddffdeggeeaa',
    'aaddddhgeeeeaa',
    'aaiiddhaeejjaa',
    'aaddiihajjeeaa',
    'aaaaaahjaaaaaa',
    'aaaaaaaaaaaaaa',
)
PALETTE = (0x1e3441, 0x9bcfcb, 0x689eb1, 0x3d8596, 0x245573,
           0xc1e5d9, 0x5b9aad, 0x87c3c4, 0x488c99, 0x305e77)


def scanner(x, y, f):
    if not (9 <= x <= 22 and 7 <= y <= 16):
        return PALETTE[0]
    sample = GLASS[y-7][x-9]
    if y == 7 + min(f, 18-f):
        if x in (9, 22):
            return 0xeda95c
        return 0x68c4c1 if sample == 'a' else 0xbaf8e2
    return PALETTE[ord(sample) - ord('a')]


def matrix_lab():
    animation('matrix_lab_scan', 18, 2, scanner)
    machine('matrix_lab', side_panels(9, 7, 14, 10, 'matrix_lab_scan'), 'matrix_lab')


def flywheel(x, y, f):
    # Two brass weights follow the eight stations around the hub.
    dx, dy = x-23, y-24
    radius = dx*dx + dy*dy
    if radius > 8:
        return 0x211f21
    if radius > 5:
        return 0x553927
    if radius == 0:
        return 0xeac182
    phase = (round(math.atan2(dy, dx) * 4 / math.pi) - f) % 4
    if radius > 2:
        return (0xeac182, 0xb67c48, 0x765132, 0x919b9c)[phase]
    return 0xb67c48 if phase == 0 else 0x253035


def ember(x, y, f):
    heat = (0, 1, 2, 1, 0, 1, 1, 0)[(f + x//3 + y//3) % 8]
    if y in (11, 14):
        return (0xdd6928, 0xf08b32, 0xffae47)[heat]
    return (0x82351c, 0x9f401b, 0xb64f22)[heat]


def coal_generator():
    animation('coal_generator_flywheel', 4, 3, flywheel)
    animation('coal_generator_ember', 8, 5, ember)
    parts = side_panels(21, 22, 5, 5, 'coal_generator_flywheel')
    for y in (10, 13):
        parts.extend(side_panels(11, y, 10, 2, 'coal_generator_ember'))
    machine('coal_generator', parts, 'coal_generator')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='verify outputs without writing')
    args = parser.parse_args()
    crusher()
    matrix_lab()
    coal_generator()
    for path, data in files.items():
        target = ROOT / path
        if args.check:
            actual = target.read_bytes() if target.is_file() else b''
            if target.suffix != '.png':
                actual = actual.replace(b'\r\n', b'\n')
            if actual != data:
                raise SystemExit('Missing or outdated: ' + path)
        else:
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
    print('Checked' if args.check else 'Generated', len(files), 'machine overlay resources')


if __name__ == '__main__':
    main()
