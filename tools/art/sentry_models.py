"""Build the sentry's fixed plinth, separately animated gun head and complete inventory model."""
from pathlib import Path
import json
from models import Model, spindle

ROOT = Path(__file__).resolve().parents[2] / "modules/outpost/src/main/resources/assets/sencly_outpost"


def plinth(m):
    b = m.box
    b("carbon", 1, 0, 1, 15, 2, 15)
    b("alloy", 0, 2, 0, 16, 3, 16)
    b("carbon", 1, 3, 1, 15, 6, 15, east="vent", west="vent", north="hatch", south="hatch")
    for x in (0, 12):
        for z in (0, 12):
            b("shell", x, 0, z, x+4, 5, z+4)
            b("amber", x, 5, z, x+4, 6, z+4)
            b("carbon", x+.5, 6, z+.5, x+3.5, 6.75, z+3.5)
            b("lamp", x+1, 6.75, z+1, x+3, 7.25, z+3)
    b("alloy", 3, 6, 3, 13, 7, 13)
    b("titan", 4, 7, 4, 12, 8, 12)
    b("lamp", 4.5, 8, 4.5, 11.5, 8.5, 11.5)
    b("carbon", 4, 8.5, 4, 12, 9, 12)


def head(m):
    b = m.box
    b("carbon", 4.5, 9, 5, 11.5, 11, 12)
    b("alloy", 3, 11, 6, 13, 15, 13, south="vent")
    b("shell", 4, 15, 6, 12, 16, 12)
    b("amber", 7, 15, 5.75, 9, 15.95, 6)
    b("carbon", 6.25, 12, 5.5, 9.75, 15, 6)
    b("lamp", 6.75, 12.75, 5.25, 9.25, 14.25, 5.5)
    for x in (2, 10):
        b("titan", x, 10, 6.25, x+4, 14.5, 12, south="vent")
        b("amber", x, 10.25, 5, x+4, 14.75, 6.25)
        b("carbon", x+.5, 11, 1, x+3.5, 14, 5)
        b("lamp", x+1.5, 14, 1, x+2.5, 14.3, 5)
        b("alloy", x+.25, 10.75, .25, x+3.75, 14.25, 1.25, north="carbon")
        b("lamp", x+1, 11.5, 0, x+3, 13.5, .25)


def relay(m):
    # Cross-shaped docks, four tall ceramic antennae and a sunken rotating projector.
    b=m.box
    b("carbon", .5, 0, .5, 15.5, 1.5, 15.5)
    b("alloy", 0, 1.5, 0, 16, 2.75, 16)
    b("titan", .5, 2.75, .5, 15.5, 10.5, 15.5)
    for x in (0,12.5):
        for z in (0,12.5):
            b("carbon", x, 2.75, z, x+3.5, 5, z+3.5)
            b("shell", x, 5, z, x+3.5, 11, z+3.5)
            b("amber", x,11,z,x+3.5,12.5,z+3.5)
            b("alloy", x+.25,12.5,z+.25,x+3.25,14,z+3.25)
            b("carbon", x+.5,14,z+.5,x+3,15.5,z+3)
            b("lamp", x+.75,15.5,z+.75,x+2.75,16,z+2.75)
    for i in (0,15.25):
        b("carbon", 4,3.25,i,12,8.5,i+.75,north="hatch",south="hatch")
        b("carbon", i,3.25,4,i+.75,8.5,12,east="vent",west="vent")
        b("lamp",4.5,8.5,i,11.5,9,i+.75)
        b("lamp",i,8.5,4.5,i+.75,9,11.5)
        b("shell",4,9,i,12,10.5,i+.75)
        b("shell",i,9,4,i+.75,10.5,12)
    b("carbon",.75,10.5,.75,15.25,11,15.25)
    b("alloy",3.5,11,.5,12.5,12,15.5)
    b("alloy",.5,11,3.5,3.5,12,12.5)
    b("alloy",12.5,11,3.5,15.5,12,12.5)
    spindle(m,8,8,5,12,13,"titan","lamp")
    b("carbon",6,14.5,6,10,15,10)
    b("lamp",6.5,15,6.5,9.5,15.5,9.5)


def generate():
    for name,builders in (("block/arc_sentry",[plinth]),("block/sentry_head",[head]),("item/arc_sentry",[plinth,head]),
                          ("block/relay",[relay])):
        m=Model()
        for draw in builders:
            draw(m)
        dst=ROOT/"models"/(name+".json")
        dst.parent.mkdir(exist_ok=True,parents=True)
        header=json.dumps({"parent":"minecraft:block/block","textures":m.textures},indent=2)
        parts=",\n".join("    "+json.dumps(p,separators=(",",":")) for p in m.parts)
        dst.write_text(header[:-2]+',\n  "elements": [\n'+parts+'\n  ]\n}\n',encoding="utf8",newline="\n")


if __name__ == "__main__":
    generate()
