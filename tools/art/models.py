"""Generate the original Sencly block models. Coordinates are in sixteenths, output faces north."""
import json
from pathlib import Path

FACES = ("up", "down", "north", "east", "south", "west")


class Model:
    def __init__(self):
        self.textures = {"particle": "sencly:block/alloy"}
        self.parts = []

    def box(self, material, x, y, z, X, Y, Z, **surfaces):
        assert 0 <= x < X <= 16 and 0 <= y < Y <= 16 and 0 <= z < Z <= 16
        assert surfaces.keys() <= set(FACES)
        faces = {}
        for face in FACES:
            tex = surfaces.get(face, material)
            if not tex:
                continue
            self.textures[tex] = "sencly:block/" + tex
            # The full panel is mapped to the face. Keep stretched small trim pieces simple.
            faces[face] = {"texture": "#" + tex, "uv": [0, 0, 16, 16]}
        part = {"from": [x, y, z], "to": [X, Y, Z], "faces": faces}
        if material in ("lamp", "hot"):
            part["shade"] = False
            part["light_emission"] = 12
        self.parts.append(part)

    def write(self, root, name):
        dest = root / "assets/sencly/models/block" / (name + ".json")
        dest.parent.mkdir(exist_ok=True, parents=True)
        header = json.dumps({"parent": "minecraft:block/block", "textures": self.textures}, indent=2)
        parts = ",\n".join("    " + json.dumps(p, separators=(",", ":")) for p in self.parts)
        dest.write_text(header[:-2] + ',\n  "elements": [\n' + parts + '\n  ]\n}\n', encoding="utf8")


def chassis(m, accent):
    b = m.box
    b("carbon", 1, 0, 1, 15, 1.5, 15)
    b("alloy", 0, 1.5, 0, 16, 2.5, 16)
    b("carbon", 1, 2.5, 1, 15, 7, 15, east="vent", west="vent", south="hatch")
    b("alloy", 3, 2.5, 0, 13, 6.5, 1, north="hatch")
    b("lamp", 4, 6.5, 0.25, 12, 7, 1)
    for x in (0.25, 12.75):
        for z in (0.25, 12.75):
            b("shell", x, 2.5, z, x+3, 6.25, z+3)
            b(accent, x, 6.25, z, x+3, 7, z+3)
    b("alloy", 0.5, 7, 0.5, 15.5, 8, 15.5)
    b("carbon", 5, 8, 0, 11, 8.5, 4, up="chevron")


def spindle(m, x, z, r, y, h, material, light):
    # Stepped corners around the drill shaft give the housing a near-octagonal section.
    b = m.box
    b(material, x-r+1, y, z-r, x+r-1, h, z+r)
    for dx in (-r, r-1):
        b(material, x+dx, y, z-r+1, x+dx+1, h, z+r-1)
    b("carbon", x-r+1, h, z-r+1, x+r-1, h+.5, z+r-1)
    b(light, x-r+1.5, h+.5, z-r+1.5, x+r-1.5, h+1, z+r-1.5)
    b("hot" if light=="hot" and r==5 else "alloy", x-r+2, h+1, z-r+2, x+r-2, h+1.5, z+r-2)


def miner(m, twin):
    b = m.box
    accent = "titan" if twin else "amber"
    chassis(m, accent)
    for x in (1, 12):
        b("shell", x, 8, 1, x+3, 11, 15, up="vent")
        b("carbon", x+.25, 11, 11, x+2.75, 14, 14)
        b(accent, x, 14, 10.75, x+3, 15, 14.25)
        b("lamp", x+.5, 15, 11.5, x+2.5, 15.5, 13.5)
    if twin:
        for x in (4.5, 11.5):
            b("carbon", x-2, 8, 5.5, x+2, 12, 10.5)
            b("lamp", x-2.25, 11.25, 5.25, x+2.25, 12, 10.75)
            spindle(m, x, 8, 3.25, 12, 14.5, "shell", "lamp")
        b("titan", 5, 8, 11.5, 11, 12.5, 15, south="vent")
        for x in (6, 8.5):
            b("lamp", x, 12.5, 12, x+1.5, 13, 14.5)
    else:
        b("carbon", 4, 8, 5, 12, 10, 13)
        b("lamp", 4.25, 10, 5.25, 11.75, 10.75, 12.75)
        spindle(m, 8, 9, 4.5, 10.75, 14.5, "shell", "hot")
        b("amber", 6.5, 10.75, 4.25, 9.5, 14.5, 4.5)


def smelter(m):
    b = m.box
    chassis(m, "amber")
    b("carbon", 3, 8, 4.5, 13, 13, 14)
    for y in (9, 11):
        b("hot", 2.75, y, 4.25, 13.25, y+1, 14.25)
    for x in (1, 11.5):
        b("shell", x, 8, 1, x+3.5, 14, 5, up="vent")
        b("shell", x, 8, 12, x+3.5, 14, 15, up="vent")
        b("amber", x+.5, 8, 5, x+3, 9, 12)
    spindle(m, 8, 9, 5, 13, 14.5, "alloy", "hot")


def crusher(m):
    b = m.box
    chassis(m, "amber")
    b("carbon", 3, 8, 4, 13, 10, 15)
    for x in (1, 12):
        b("shell", x, 8, 2, x+3, 14.5, 15, west="crusher_guard", east="crusher_guard")
        b("amber", x, 14.5, 2, x+3, 15.5, 15, up="crusher_rail")
        b("lamp", x+.5, 12, 1.75, x+2.5, 13, 2)
    for z in (5, 10):
        b("alloy", 4, 10, z, 12, 13, z+4)
        for x in (4.25, 6.25, 8.25, 10.25):
            b("carbon", x, 11, z-.25, x+1.5, 14, z+4.25)
            b("alloy", x, 14, z+.65, x+1.5, 14.5, z+3.35)
    b("shell", 4, 8, 14, 12, 15, 15, south="vent")


def assembler(m):
    b = m.box
    chassis(m, "titan")
    b("lamp", 4, 8, 5, 12, 8.5, 13)
    b("alloy", 4.5, 8.5, 5.5, 11.5, 9, 12.5)
    b("hot", 6.5, 9, 7.5, 9.5, 9.5, 10.5)
    for x in (1, 12):
        b("shell", x, 8, 2, x+3, 10.5, 15, up="vent")
        b("titan", x, 10.5, 5, x+3, 14.5, 10)
        b("lamp", x+.5, 11.5, 4.75, x+2.5, 14, 5)
        b("shell", x, 14.5, 4.5, x+3, 16, 10.5)
    b("alloy", 4, 14, 6.5, 12, 15, 10)
    b("shell", 6, 13, 6, 10, 16, 10.5)
    b("amber", 6, 14, 5.75, 10, 15, 6)
    b("carbon", 6.5, 11.5, 6.5, 9.5, 13, 10)
    b("lamp", 7, 11, 7, 9, 11.5, 9.5)


def logistics(m, split):
    b = m.box
    b("carbon", 0, 0, 0, 16, 2, 16)
    if split:
        b("alloy", .5, 2, .5, 15.5, 6, 15.5, north="hatch", east="hatch", south="hatch", west="hatch")
        b("shell", 0, 6, 0, 16, 8, 16)
        b("carbon", 2, 8, 2, 14, 10, 14, up="fork")
        b("lamp", 4, 8, .25, 12, 9, 1.75)
        b("amber", 14.25, 8, 5, 15.75, 9, 13)
        for x in (0, 13):
            for z in (0, 13):
                b("alloy", x, 2, z, x+3, 6, z+3)
    else:
        b("carbon", 1.5, 2, 0, 14.5, 4, 16, up="track")
        for x in (0, 14.5):
            b("alloy", x, 2, 0, x+1.5, 4, 16)
            b("shell", x, 4, 0, x+1.5, 5, 6)
            b("lamp", x, 4, 6, x+1.5, 4.75, 10)
            b("shell", x, 4, 10, x+1.5, 5, 16)


def charging_dock(m):
    b = m.box
    chassis(m, "titan")
    b("carbon", 2, 8, 4, 14, 10, 15)
    b("lamp", 3, 10, 4.25, 13, 10.5, 14.25)
    b("alloy", 3.5, 10.5, 4.75, 12.5, 11, 13.75)
    for x in (1, 12.5):
        b("shell", x, 8, 2, x+2.5, 12, 14.5, up="vent")
        b("amber", x, 12, 2, x+2.5, 13, 4)
        b("titan", x, 12, 11, x+2.5, 15, 14.5)
        b("lamp", x+.25, 15, 11.25, x+2.25, 15.5, 14.25)
    b("shell", 4, 10, 14.25, 12, 14, 15.5)
    b("carbon", 4.5, 11, 14, 11.5, 13.5, 14.25)
    for x in (5, 7.25, 9.5):
        b("lamp", x, 11.5, 13.85, x+1.5, 13, 14)


def refiner(m):
    b = m.box
    chassis(m, "amber")
    # 三条并排的精炼管，比冶炼炉矮一截，机顶留排气口。
    for x in (4.0, 7.0, 10.0):
        b("alloy", x, 8, 5.5, x+2.0, 12, 13.0, north="hatch")
        b("hot", x+.25, 12, 5.75, x+1.75, 12.5, 12.75)
        b("lamp", x+.5, 8.5, 5.25, x+1.5, 11.5, 5.6)
    b("shell", 3.25, 8, 12.75, 12.75, 12.5, 14, south="vent")
    b("amber", 3.25, 8, 5.25, 4.0, 12.5, 14.0)


def generate(root):
    for name, builder in {
        "belt": lambda m: logistics(m, False), "splitter": lambda m: logistics(m, True),
        "miner": lambda m: miner(m, False), "miner_mk2": lambda m: miner(m, True),
        "charging_dock": charging_dock, "crusher": crusher, "smelter": smelter, "assembler": assembler,
        "refiner": refiner,
    }.items():
        model = Model()
        builder(model)
        model.write(root, name)


if __name__ == "__main__":
    generate(Path(__file__).resolve().parents[2] / "src/main/resources")
