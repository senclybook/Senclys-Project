"""Select measured render frames only. No desktop capture, synthetic motion or sound."""
from __future__ import annotations

import argparse
from bisect import bisect_left
from dataclasses import dataclass
import hashlib
import json
import math
from pathlib import Path
import re
import shutil
import subprocess
from tempfile import TemporaryDirectory

PNG = b"\x89PNG\r\n\x1a\n"
DIMENSIONS = b"\0\0\x05\0\0\0\x02\xd0"
CLIPS = ("arrival", "line", "volley")
FPS = 24


def check(ok, why):
    if not ok:
        raise ValueError(why)


def sha(file):
    with file.open("rb") as reader:
        return hashlib.file_digest(reader,"sha256").hexdigest()


@dataclass(frozen=True)
class Frame:
    time_ms: int
    id: int


def timeline(text):
    takes={k:[] for k in CLIPS}
    roles=[]
    shots={}
    last=0
    count=0
    for row in text.splitlines():
        fields=row.split("\t")
        event=fields[0]
        when=int(fields[1])
        check(when>=last,"Unordered event times")
        last=when
        if event=="frame":
            count+=1
            take=fields[2]
            n,ms,role=map(int,fields[3:])
            check(n==count and n<=1100 and take in CLIPS,"Bad frame sequence")
            check((take=="arrival" and ms>=0 and role==-1) or
                  (ms<0 and role=={"line":2,"volley":3}.get(take)),"Wrong stage in photograph")
            frames=takes[take]
            check(not frames or when>frames[-1].time_ms,"Overlapping frames")
            frames.append(Frame(when,n))
        elif event=="role":
            check(len(fields)==4,"Malformed beacon event")
            value=int(fields[2])
            check(0<=value<=3,"Unexpected role")
            roles.append(value)
        elif event=="shot":
            check(len(fields)==7 and roles and roles[-1]==3, "Shot outside active raid")
            tower,tick=map(int,fields[2:4])
            aim=list(map(float,fields[4:]))
            check(0<=tower<=3 and tick>0 and (tower,tick) not in shots
                  and all(math.isfinite(n) for n in aim) and sum(n*n for n in aim)>0,"Invalid gun report")
            shots[tower,tick]=when
        else:
            raise ValueError("Unknown event")
    return takes,roles,shots


def path_for(folder,frame):
    return folder / f"{frame.id:05}.png"


def verify(root):
    check(root.resolve()==root and root.parent.name==".build" and
          re.fullmatch(r"qa-patrol-[a-z0-9_]{8}",root.name),"Invalid trial location")
    work=root / "opening"
    check(work.resolve()==work and (work / ".sencly-qa").read_text("utf8")=="opening"
          and not (work / "CLIENT-FAIL").exists(),"Incomplete or redirected game session")
    log=(work / "CLIENT-PASS").read_text("utf8")
    opening=re.search(r"Full cinematic on first save: (\d+) ms",log)
    fight=re.search(r"Five waves, four belt-fed turrets, (\d+) shots and verified reward, log and FE balance",log)
    check(opening and fight and "New terrain:" in log and "Reloaded the first terrain" in log
          and "Two relay inventories, route NBT" in log
          and "Terminal connected two relay sites 48 blocks apart" in log,
          "Missing client checks")
    inputs=json.loads((root / "inputs.json").read_bytes())
    for key,digest in inputs["modules"].items():
        check(re.fullmatch(r"sencly-[a-z0-9.-]+[.]jar",key) and
              sha(root / "release/mods" / key)==digest,"Changed uninstrumented module")
    for key,digest in inputs["viewer"].items():
        check(key in ("resourcepacks/Sencly-Industry-1.21.1.zip","mods/sencly-docks-white-orange.jar")
              and sha(work / key)==digest,"Wrong visual resources")
    check(len(inputs["modules"])==4 and len(inputs["viewer"])==2,"Incomplete build")
    film=work / "film"
    check(film.resolve()==film,"Redirected render frames")
    takes,roles,shots=timeline((film / "events.tsv").read_text("utf8"))
    check(any(roles[i:i+3]==[2,3,2] for i in range(len(roles)-2)),"Missing live 2→3→2 relay transition")
    total=int(fight[1])
    check(total>=26 and 16<=len(shots)<=total and len({t for t,_ in shots})>=2,
          "Insufficient observed turret updates")
    check(len(takes["arrival"])>=60 and len(takes["line"])>=25 and len(takes["volley"])>=60,
          "Too few hidden-HUD frames")
    a,b=takes["volley"][0],takes["volley"][-1]
    firing=sum(a.time_ms<=when<=b.time_ms for when in shots.values())
    check(firing>=2,"No combat was filmed")
    frames={}
    for take in takes.values():
        for frame in take:
            p=path_for(film,frame)
            check(p.resolve()==p,"Redirected footage")
            with p.open("rb") as f:
                header=f.read(24)
            check(header[:8]==PNG and header[16:24]==DIMENSIONS,"Bad image "+p.name)
            frames[p.name]=sha(p)
    check({f.name for f in film.glob("*.png")}==set(frames),"Unexpected render frames")
    return {"inputs":inputs,"checks":log.splitlines(),"opening_ms":int(opening[1]),"waves":5,
            "shots":total,"observed_shots":len(shots),"in_clip_window":firing,
            "turrets":len({t for t,_ in shots}),"roles":roles,
            "frames":{k:len(v) for k,v in takes.items()},"events":sha(film / "events.tsv"),
            "frame_manifest":hashlib.sha256(json.dumps(frames,sort_keys=True).encode()).hexdigest()}


def sample(frames, start=None, length=None):
    """Place the nearest actual screenshot on a constant presentation clock."""
    check(bool(frames),"Empty take")
    start=max(frames[0].time_ms,start if start is not None else frames[0].time_ms)
    limit=frames[-1].time_ms+1000/FPS
    if length is not None:
        limit=min(limit,start+length)
    check(limit>start,"Empty time span")
    times=[frame.time_ms for frame in frames]
    selected=[]
    for i in range(max(1,round((limit-start)*FPS/1000))):
        ms=start+i*1000/FPS
        at=bisect_left(times,ms)
        if at==len(times) or at and ms-times[at-1]<=times[at]-ms:
            at-=1
        selected.append(frames[at])
    return selected


def cut(takes, shots):
    line=takes["line"]
    # Let the relocated player's view settle, while there are still rounds on the conveyors.
    start=line[0].time_ms+min(800,(line[-1].time_ms-line[0].time_ms)//4)
    resupply=sample(line,start,3150)
    raid=takes["volley"]
    first,last=raid[0].time_ms,raid[-1].time_ms
    length=min(9000,last-first)
    starts=[first,last-length]+[max(first,min(last-length,t-550)) for t in shots.values() if first<=t<=last]
    best=max(starts,key=lambda s:sum(s<=v<=s+length for v in shots.values()))
    return {"arrival":sample(takes["arrival"]),"patrol":resupply+sample(raid,best,length)}


def encode(folder,dest,frames):
    """Send PNG files to ffmpeg directly. Game UI, microphone and desktop streams are never inputs."""
    tool=shutil.which("ffmpeg")
    inspect=shutil.which("ffprobe")
    check(tool and inspect,"Install ffmpeg and ffprobe to encode the optional film")
    args=[tool,"-nostdin","-hide_banner","-loglevel","error","-n","-threads","2",
          "-f","image2pipe","-c:v","png","-framerate",str(FPS),"-i","pipe:0","-map","0:v:0","-an",
          "-c:v","libx264","-preset","medium","-crf","16","-pix_fmt","yuv420p","-threads","3",
          "-movflags","+faststart",str(dest)]
    with subprocess.Popen(args,stdin=subprocess.PIPE) as encoder:
        for f in frames:
            encoder.stdin.write(path_for(folder,f).read_bytes())
        encoder.stdin.close()
        check(encoder.wait(timeout=150)==0,"Video encode failed")
    data=json.loads(subprocess.check_output([inspect,"-v","error","-of","json","-show_streams",str(dest)]))
    stream,=data["streams"]
    check(stream["codec_name"]=="h264" and stream["codec_type"]=="video"
          and stream["width"]==1280 and stream["height"]==720 and int(stream["nb_frames"])==len(frames)
          and stream["avg_frame_rate"]==str(FPS)+"/1","Unexpected film output")
    subprocess.run([tool,"-v","error","-xerror","-threads","2","-i",str(dest),"-f","null","-"],check=True)
    return dict(file=dest.name,sha256=sha(dest),frames=len(frames),seconds=round(len(frames)/FPS,3),
                unique_source_frames=len({f.id for f in frames}))


def export(root,doc):
    folder=root / "opening/film"
    takes,roles,shots=timeline((folder / "events.tsv").read_text("utf8"))
    clips=cut(takes,shots)
    out=root / "export"
    check(not out.exists(),"Preserving existing film")
    with TemporaryDirectory(dir=root) as tmp:
        temp=Path(tmp)/"export"
        temp.mkdir()
        products={}
        for name,frames in clips.items():
            products[name]=encode(folder,temp / (name+".mp4"),frames)
        # Save the actual source frames nearest one of the visible salvos.
        burst=[t for t in shots.values() if takes["volley"][0].time_ms<=t<=takes["volley"][-1].time_ms]
        when=max(burst,key=lambda t:sum(abs(t-p)<=180 for p in burst))
        target=min(takes["volley"],key=lambda f:abs(f.time_ms-when-80))
        for name,frame in (("salvo",target),("supply",clips["patrol"][0])):
            pic=path_for(folder,frame)
            shutil.copyfile(pic,temp / (name+".png"))
            products[name]={"file":name+".png","source":pic.name,"sha256":sha(pic)}
        (temp / "checks.json").write_text(json.dumps({**doc,"outputs":products},
                                         ensure_ascii=False,indent=2)+"\n","utf8")
        (temp / "SHA256SUMS.txt").write_text("".join(
            f'{v["sha256"]}  {v["file"]}\n' for v in products.values()),"utf8")
        temp.rename(out)
    print(out, products)


if __name__=="__main__":
    args=argparse.ArgumentParser(description=__doc__)
    args.add_argument("session",type=Path)
    opts=args.parse_args()
    root=opts.session.absolute()
    export(root,verify(root))

