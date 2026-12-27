"""Live shutters for the two early working-state machines. See generate.py for export."""
import json
import math
import struct
import zlib

import factory_models as fm

PX = 32
EPS = 1 / 32  # just ahead of the recessed steel; always inside the block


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
    path = fm.ASSET / "textures/block" / (name+".png")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', head) +
                     chunk(b'IDAT', zlib.compress(buf, 9)) + chunk(b'IEND', b''))
    if frames > 1:
        path.with_suffix(".png.mcmeta").write_text(json.dumps(
            {"animation": {"frametime": ticks, "interpolate": False}}) + "\n", encoding="utf-8")


def decal(face, start, end, material, uv=(0, 0, 16, 16), glow=0):
    element = fm.tile(*start, *end, material, glow, (face,))
    element["faces"][face]["uv"] = uv
    return element


def side_panels(x, y, w, h, material, light):
    """The cast fire doors occupy [1,15] on every side. Register UVs to that inset."""
    scale = 14/PX
    a, b = 1+x*scale, 1+(x+w)*scale
    lo, hi = 15-(y+h)*scale, 15-y*scale
    uv = [x/2, y/2, (x+w)/2, (y+h)/2]
    return [
        decal("north", [16-b, lo, 1-EPS], [16-a, hi, 1], material, uv, light),
        decal("south", [a, lo, 15], [b, hi, 15+EPS], material, uv, light),
        decal("west", [1-EPS, lo, a], [1, hi, b], material, uv, light),
        decal("east", [15, lo, 16-b], [15+EPS, hi, 16-a], material, uv, light),
    ]


def machine(name, parts, particle, rotates=False):
    materials = {spec["texture"][1:] for box in parts for spec in box["faces"].values()}
    fm.model(name+"_working", parts, particle,
             **{key: "sencly:block/"+key for key in materials | {particle} if key not in fm.ALLOYS})
    if rotates:
        layers = fm.layer(name) + fm.layer(name+"_working", working="true")
    else:
        layers = [{"apply": {"model": "sencly:block/"+name}},
                  {"when": {"working": "true"}, "apply": {"model": "sencly:block/"+name+"_working"}}]
    fm.put("blockstates/"+name, {"multipart": layers})


def roller(x, y, frame):
    # Opposite belt velocities on the two halves of one sprite. The repeating
    # pitch divides the strip height exactly, including the last -> first frame.
    row = (y + (frame if x < 16 else -frame)) % 16
    if x % 8 == 0:
        return 0x0a121d
    return (0x0a121d, 0xffe383, 0xf3a327, 0xbc6023, 0x75321a, 0x361e1c, 0x13212e, 0x25394c,
            0x41556a, 0xf4ffff, 0xadbfca, 0x829ba8, 0x3a5062, 0x1e3145, 0x142437, 0x0a121d)[row]


def crusher():
    animation("crusher_roller", 16, 2, roller)
    parts = []
    for idx, z in enumerate((4.5, 9.5)):
        u = idx * 8
        parts.append(decal("up", [4, 14.5, z], [12, 14.5+EPS, z+4],
                           "crusher_roller", [u, 0, u+8, 8]))
        parts.append(decal("north", [4, 10.5, z-EPS], [12, 14.5, z],
                           "crusher_roller", [8-u, 0, 16-u, 8]))
    parts.append(decal("north", [4, 5.5, .5-EPS], [12, 6.5, .5], "state_4", glow=15))
    machine("crusher", parts, "crusher_guard", rotates=True)


def flywheel(x, y, f):
    # Two brass weights follow the eight stations around the hub.
    dx, dy = x-23, y-24
    radius = dx*dx + dy*dy
    if radius > 8:
        return 0x07101a
    if radius > 5:
        return 0x552717
    if radius == 0:
        return 0xffdf74
    phase = (round(math.atan2(dy, dx) * 4 / math.pi) - f) % 4
    if radius > 2:
        return (0xffdf74, 0xea8c27, 0x743327, 0x93b3c7)[phase]
    return 0xea8c27 if phase == 0 else 0x172330


def ember(x, y, f):
    crest = (0, 1, 2, 3, 3, 2, 1, 0)[(f + x//3 + y//3) % 8]
    if y in (11, 14):
        return (0xffa528, 0xffce4c, 0xffec8a, 0xfffbd6)[crest]
    return (0xbd4218, 0xdb5d16, 0xff8b1a, 0xffb840)[crest]


def coal_generator():
    animation("coal_generator_flywheel", 4, 3, flywheel)
    animation("coal_generator_ember", 8, 4, ember)
    parts = side_panels(21, 22, 5, 5, "coal_generator_flywheel", 0)
    for y in (10, 13):
        parts.extend(side_panels(11, y, 10, 2, "coal_generator_ember", 15))
    for side, lo, hi in (
        ("north", [3, .25, 0], [13, .875, EPS]),
        ("south", [3, .25, 16-EPS], [13, .875, 16]),
        ("west", [0, .25, 3], [EPS, .875, 13]),
        ("east", [16-EPS, .25, 3], [16, .875, 13]),
    ):
        parts.append(decal(side, lo, hi, "state_heat", glow=15))
    machine("coal_generator", parts, "coal_generator")


def generate():
    coal_generator()
    crusher()
