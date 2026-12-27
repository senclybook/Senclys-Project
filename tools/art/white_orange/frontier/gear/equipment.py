"""Eight physical instruments. Original sprites stay in slots, on belts, and in JEI."""
from __future__ import annotations
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4] if HERE.parent.name == "frontier" else HERE.parents[3]
CACHE = ROOT / ".build/white-orange-gear"
OUT = ROOT / "dist/workshop"
PACK = "Sencly-Tools-1.21.1.zip"
GADGETS = ("extractor", "extractor_mk2", "extractor_mk3", "visor", "visor_mk2", "wrench",
           "line_probe", "structure_projector")
FACES = ("west","east","down","up","north","south")
KEYS = ("left","right","bottom","top","front","back")
STAMP = "assets/sencly/"
MATERIALS = set(("alloy arc brine bronze ceramic ceramic_coil charcoal copper crystal diamond drum "
                 "enamel fin gauge glass graphite grid hazard hoist insulator intake iris lock louvre "
                 "motor ocean panel plasma porcelain prism rating1 rating2 rating3 rating4 readout "
                 "reserve rollers silica titan trace tread").split())


def check(ok, why):
    if not ok:
        raise ValueError(why)


def canonical(data):
    return json.dumps(data, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode()


def encode(v):
    return int(v) if int(v) == v else v


def difference(block, lo, hi):
    """Subtract a solid in at most six boxes. Overlaid screws do not leave coplanar skins."""
    a,b,paint,glow = block
    if any(a[k]>=hi[k] or b[k]<=lo[k] for k in range(3)):
        yield block
        return
    a,b = list(a),list(b)
    for k in range(3):
        if a[k] < lo[k]:
            end = b[:]
            end[k] = lo[k]
            yield a[:], end, paint, glow
            a[k] = lo[k]
        if b[k] > hi[k]:
            start = a[:]
            start[k] = hi[k]
            yield start, b[:], paint, glow
            b[k] = hi[k]


def limits(box, side):
    lo,hi = box[:2]
    axis = side//2
    p,q = ((2,1),(0,2),(0,1))[axis]
    return lo[p],lo[q],hi[p],hi[q]


def joins(a, b, side):
    axis = side//2
    return a[side%2][axis] == b[1-side%2][axis] and all(
        a[0][k] < b[1][k] and b[0][k] < a[1][k] for k in range(3) if k != axis)


def visible(box, side, others):
    if not others:
        return True
    x,y,X,Y = limits(box,side)
    rects = [limits(t, side) for t in others]
    if any(a<=x and b<=y and c>=X and d>=Y for a,b,c,d in rects):
        return False
    # Every cut falls on an exact half-pixel boundary.
    for i in range(int(x*2),int(X*2)):
        parts = sorted((b,d) for a,b,c,d in rects if a<=i/2<c)
        top = y
        for b,d in parts:
            if b <= top:
                top = max(top,d)
        if top < Y:
            return True
    return False


class Mesh:
    def __init__(self, name):
        self.name = name
        self.blocks = []
        self.n = 0

    def box(self,x0,y0,z0,x1,y1,z1,material,*,glow=0,full=False,**faces):
        lo = [encode(i) for i in (x0,y0,z0)]
        hi = [encode(i) for i in (x1,y1,z1)]
        check(all(-16 <= a < b <= 32 for a,b in zip(lo,hi)) and all(int(i*2)==i*2 for i in lo+hi),
              (self.name,"dimensions",lo,hi))
        check(set(faces)<=set(KEYS) and all(f in MATERIALS for f in [material,*faces.values()])
              and isinstance(glow,int) and 0<=glow<=12,(self.name,material,glow,faces))
        painted = [(faces.get(key,material), bool(full and key in faces)) for key in KEYS]
        self.blocks = [part for old in self.blocks for part in difference(old,lo,hi)]
        self.blocks.append((lo,hi,painted,glow))
        self.n += 1

    def bake(self):
        elements, surfaces, used = [], 0, set()
        graph = [set() for _ in self.blocks]
        for i,block in enumerate(self.blocks):
            a,b,paints,glow = block
            el = {"from":a, "to":b, "faces":{}}
            for j in range(i):
                c,d = self.blocks[j][:2]
                check(any(a[k] >= d[k] or b[k] <= c[k] for k in range(3)),(self.name,i,j,"overlap"))
            for side,face in enumerate(FACES):
                peers = [k for k,other in enumerate(self.blocks) if i!=k and joins(block,other,side)]
                graph[i].update(peers)
                if not visible(block,side,[self.blocks[k] for k in peers]):
                    continue
                tex,full = paints[side]
                used.add(tex)
                x,y,X,Y = limits(block,side)
                width,height = (min(16,X-x),min(16,Y-y)) if not full else (16,16)
                u,v = max(0,min(16-width,x)),max(0,min(16-height,16-Y))
                if face in ("north","east"):
                    u = 16-u-width
                if face=="up":
                    v = max(0,min(16-height,y))
                uv = list(map(encode,(u,v,u+width,v+height)))
                check(0<=uv[0]<uv[2]<=16 and 0<=uv[1]<uv[3]<=16,uv)
                spec = {"texture":"#"+tex,"uv":uv}
                if glow:
                    spec["neoforge_data"]={"block_light":glow,"sky_light":glow,"ambient_occlusion":False}
                el["faces"][face] = spec
                surfaces += 1
            if el["faces"]:
                elements.append(el)
        check(elements and surfaces<=430,(self.name,"empty or excessive",surfaces))
        visited, todo = set(),[0]
        while todo:
            i = todo.pop()
            if i in visited:
                continue
            visited.add(i)
            todo.extend(graph[i]-visited)
        islands = [self.blocks[i][:2] for i in range(len(graph)) if i not in visited]
        check(not islands,(self.name,"floating detail",islands[:3]))
        textures = {m:"sencly:item/gear/"+m for m in sorted(used)}
        textures["particle"] = "sencly:item/"+self.name
        return {"textures":textures,"elements":elements,"gui_light":"side","ambientocclusion":False,
                "display":transforms(self.name)}, used, (self.n,len(elements),surfaces)


def pose(rotate,offset,scale):
    return {"rotation":rotate, "translation":offset, "scale":[scale]*3}


def transforms(name):
    if name.startswith("extractor"):
        grade = GADGETS.index(name)
        hand = pose([3,17,-6],[-.55,.8,-4.1],[.79,.74,.69][grade])
        arm = pose([86,0,0],[0,1.75,1.5],[.87,.82,.77][grade])
    elif name.startswith("visor"):
        hand = pose([12,150,-8],[-1,1.5,-1.75],.56)
        arm = pose([76,0,0],[0,2,-.25],.5)
    elif name == "wrench":
        hand = pose([8,-21,-10],[-1.65,2.45,-3.8],.83)
        arm = pose([12,0,0],[0,2,0],.96)
    elif name == "line_probe":
        hand = pose([-9,14,-10],[-.6,2.5,-2.6],.86)
        arm = pose([38,0,0],[0,1.75,0],.91)
    else:
        hand = pose([21,17,0],[-.65,2.35,-3.05],.74)
        arm = pose([88,0,0],[0,1.65,1.1],.76)
    out = {}
    for which in ("left","right"):
        out["firstperson_"+which+"hand"] = hand
        out["thirdperson_"+which+"hand"] = arm
    if name.startswith("visor"):
        out["head"] = pose([0,0,0],[0,0,0],.8)
    return out


def make(name):
    import instruments,visors,lasers
    p = Mesh(name)
    if name.startswith("extractor"):
        lasers.build(p, 1+GADGETS.index(name))
    elif name.startswith("visor"):
        visors.build(p, 1+(name=="visor_mk2"))
    else:
        instruments.build(p,name)
    model, used, counts = p.bake()
    src = ROOT / ("src/main/resources/"+STAMP+"models/item/"+name+".json")
    icon = json.loads(src.read_bytes())
    check(icon["textures"] == {"layer0":"sencly:item/"+name}, "Unexpected sprite "+name)
    physical = {"parent":"sencly:item/gear/physical/"+name}
    flat = {"parent":"sencly:item/gear/stock/"+name}
    loader = {"loader":"neoforge:separate_transforms", "gui_light":"front",
              "textures":{"particle":"sencly:item/"+name}, "base":flat,
              "perspectives":{key:physical for key in model["display"]}}
    return name, {STAMP+"models/item/"+name+".json":canonical(loader),
                  STAMP+"models/item/gear/physical/"+name+".json":canonical(model),
                  STAMP+"models/item/gear/stock/"+name+".json":canonical(icon)}, used, counts


def textures(required):
    if HERE.parent.name == "frontier":
        jar = (HERE.parent / "parts/hulls.zip").read_bytes()
    else:
        proof = json.loads((OUT / "checks.json").read_bytes())
        name = "sencly-docks-white-orange.jar"
        with ZipFile(OUT / "Sencly-Workshop-Art-1.21.1.zip") as archive:
            jar = archive.read("mods/"+name)
        check(sha256(jar).hexdigest()==proof["art"][name], "Appearance mismatch")
    result = {}
    with ZipFile(BytesIO(jar)) as src:
        for t in required:
            entry = "assets/sencly_docks/textures/block/"+t+".png"
            payload = src.read(entry)
            check(entry+".mcmeta" not in src.namelist() and payload[:8]==b"\x89PNG\r\n\x1a\n"
                  and payload[16:24]==b"\0\0\0\x10\0\0\0\x10","Not a static 16px tile: "+t)
            result[STAMP+"textures/item/gear/"+t+".png"] = payload
    return result


def build():
    CACHE.mkdir(parents=True,exist_ok=True)
    meta = {"pack":{"pack_format":34,"description":"天书工程 · 随身器材  |  三档开采器、两档目镜与三件工具"}}
    files,required = {"pack.mcmeta":canonical(meta)},set()
    dimensions = {}
    with ThreadPoolExecutor(max_workers=8,thread_name_prefix="instrument") as workers:
        for name,items,used,counts in workers.map(make,GADGETS):
            print(name, counts)
            check(not set(files)&items.keys(),"Item collision")
            files.update(items)
            required.update(used)
            dimensions[name] = dict(boxes=counts[0],elements=counts[1],faces=counts[2])
    files.update(textures(sorted(required)))
    with TemporaryDirectory(dir=CACHE) as scratch:
        tmp = Path(scratch) / PACK
        with ZipFile(tmp, "x") as output:
            for key,data in sorted(files.items()):
                output.writestr(ZipInfo(key),data,compress_type=ZIP_DEFLATED)
        with ZipFile(tmp) as verify:
            check({k:verify.read(k) for k in verify.namelist()} == files and not verify.testzip(),"Archive mismatch")
        manifest = dict(pack=PACK, sha256=sha256(tmp.read_bytes()).hexdigest(), materials=sorted(required), models=dimensions)
        for file in (CACHE / PACK, CACHE / "report.json"):
            check(file.resolve()==file.absolute() and not file.is_symlink() and
                  (not file.exists() or file.is_file() and file.stat().st_nlink==1), file)
        tmp.replace(CACHE / PACK)
        (CACHE / "report.json").write_text(json.dumps(manifest,indent=2)+"\n","utf8")
        print(len(required),"original tiles,",manifest["sha256"])
    return manifest


if __name__=="__main__":
    build()
