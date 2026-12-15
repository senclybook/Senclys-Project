"""Build processing-machine textures and map them onto the original geometry."""
import argparse
import json
import tempfile
from pathlib import Path

import models
from crusher_detail import Panel, STEEL, EDGE, SHADOW, SEAM, BRASS
from working_overlays import ROOT, files


def art(name, kind, accent):
    p = Panel(SEAM)
    p.bevel(1,1,30,30,STEEL)
    p.bevel(4,4,24,24,SHADOW,SEAM,EDGE)
    for x in (3,28):
        for y in (3,28):
            p.bolt(x,y)
    dark = 0x252a2a
    if kind == 'jaw':
        for y in range(5,25,6):
            p.bevel(6,y,20,5,0x79807b)
            p.rect(8,y+2,3,2,accent)
            p.rect(20,y+2,4,2,0x424846)
    if kind == 'servo':
        for x in (7,19):
            p.bevel(x,6,6,20,dark)
            p.bevel(x+1,8,4,16,accent)
            p.rect(x+2,7,2,17,EDGE)
            p.bevel(x-1,18,8,5,STEEL)
        p.rect(9,26,14,1,accent)
    if kind == 'brick':
        p.rect(5,5,22,22,0x403631)
        for i,y in enumerate((6,11,16,21)):
            if not i%2:
                spans = [(6,9),(16,10)]
            else:
                spans = [(6,5),(12,10),(23,3)]
            for x,w in spans:
                p.bevel(x,y,w,4,accent,0xb88b75,0x62473d)
    if kind == 'tube':
        for x in (6,22):
            p.bevel(x,6,4,20,accent)
        p.bevel(10,6,12,20,0x4d6a64,0x97aaa2,0x334945)
        p.rect(12,8,2,16,0x80948b)
        for y in (10,20):
            p.bevel(8,y,16,3,STEEL)
    if kind == 'dock':
        for x in (7,19):
            p.bevel(x,7,6,18,dark)
            for y in (9,14,19):
                p.bevel(x+1,y,4,3,accent,0xb29968)
        p.rect(15,8,2,16,EDGE)
    if kind == 'drive':
        p.bevel(6,7,20,18,dark)
        p.bevel(7,11,18,10,accent)
        p.rect(11,13,10,6,SHADOW)
        p.rect(12,13,8,2,EDGE)
        for x in (8,23):
            p.bolt(x,16)
    p.save(name)


specs = {
    'crusher': ('jaw', BRASS, lambda m: models.crusher(m),
                lambda a,b: a[0] in (4.25,6.25,8.25,10.25) and a[1]==14, ('up','east','west')),
    'assembler': ('servo', 0x608582, models.assembler,
                  lambda a,b: a[0] in (1,12) and a[1]==10.5, ('east','west','south')),
    'smelter': ('brick', 0x936452, models.smelter,
                lambda a,b: a[0]==3 and a[1]==8 and a[2]==4.5, ('east','west','north','south','up')),
    'refiner': ('tube', 0x8a7766, models.refiner,
                lambda a,b: a[0] in (4,7,10) and a[2]==5.5, ('east','west','north','up')),
    'charging_dock': ('dock', BRASS, models.charging_dock,
                      lambda a,b: a==[3.5,10.5,4.75], ('up',)),
    'miner': ('drive', 0x938163, lambda m: models.miner(m,False),
              lambda a,b: a[1]==10.75 and b[1]==14.5, ('east','west','south')),
    'miner_mk2': ('drive', 0x6b858c, lambda m: models.miner(m,True),
                  lambda a,b: a[1]==12 and b[1]==14.5, ('east','west','south')),
}


def generate():
    with tempfile.TemporaryDirectory() as tmp:
        for name, (kind, accent, base, select, directions) in specs.items():
            material = name+'_mechanics'
            art(material,kind,accent)
            m=models.Model()
            base(m)
            m.textures[material]='sencly:block/'+material
            count=0
            for part in m.parts:
                if not select(part['from'],part['to']):
                    continue
                for face in directions:
                    part['faces'][face]['texture']='#'+material
                    count+=1
            assert count, name
            m.write(Path(tmp),name)
            path='models/block/'+name+'.json'
            files[path]=(Path(tmp)/'assets/sencly'/path).read_bytes()


if __name__ == '__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check',action='store_true')
    args=parser.parse_args()
    generate()
    for path, data in files.items():
        target=ROOT/path
        if args.check:
            actual=target.read_bytes()
            if target.suffix=='.json':
                actual=actual.replace(b'\r\n',b'\n')
            if actual!=data:
                raise SystemExit('Out of date: '+path)
        else:
            target.write_bytes(data)
    print('Checked' if args.check else 'Generated',len(files),'processing machine resources')
