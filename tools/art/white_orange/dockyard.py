"""Build original NeoForge models in whole pixels. Recipe, collision, flight clearance and ports remain unchanged."""
import json, hashlib
from collections import defaultdict
from setup import CACHE
NAMESPACE='sencly_docks'
TEXTURES=set('charcoal alloy titan ceramic enamel glass panel lock louvre tread hazard hoist motor rating1 rating2 rating3 rating4 stator iris arc crystal readout'.split())
VANILLA=set((CACHE/'materials.txt').read_text().splitlines())
SITES=defaultdict(dict)
for line in (CACHE/'structure.txt').read_text(encoding='utf-8-sig').splitlines():
    n,t,x,y,z,r,k=line.split()
    SITES[n,int(t)][int(x),int(y),int(z)]=(r,k)
FAC=('north','east','south','west','up','down')
DELTA=((0,0,-1),(1,0,0),(0,0,1),(-1,0,0),(0,1,0),(0,-1,0))
PRESERVE=set("CONTROLLER ITEM_PORT INLET OUTLET POWER_PORT SERVICE LIQUID_IN LIQUID_OUT GAS_IN GAS_OUT GENERATOR".split())
COAL='charcoal';GRAY='alloy';WHITE='ceramic';TIN='titan';ORANGE='enamel';SKY='sea_lantern';GLOW='ochre_froglight_top'
VENT='louvre';DOOR='panel';BLACK='black_concrete';IRON='iron_block';DECK='tread';CYAN='stator';DARK='gray_concrete'
def side(x,z):
    return (0 if z<0 else 2) if abs(z)>=abs(x) else (1 if x>0 else 3)
def local(x,z,v):return (x,z,-x,-z)[v]
def sub(base,cutter):
    lo=base['from'][:];hi=base['to'][:]
    if any(lo[i]>=cutter['to'][i] or hi[i]<=cutter['from'][i] for i in range(3)):
        return [base]
    parts=[]
    for i in range(3):
        if lo[i]<cutter['from'][i]:
            end=hi[:];end[i]=cutter['from'][i]
            parts.append(dict(base,**{'from':lo[:],'to':end}))
            lo[i]=cutter['from'][i]
        if hi[i]>cutter['to'][i]:
            start=lo[:];start[i]=cutter['to'][i]
            parts.append(dict(base,**{'from':start,'to':hi[:]}))
            hi[i]=cutter['to'][i]
    return parts
class Shape:
    def __init__(self,rot=0):
        self.rot=rot
        self.e=[]
        self.normal=rot
        self.outside=False
    def box(self,a,b,c,d,e,f,tex,top=None,front=None,lit=0,full=False,rot=None):
        assert all(isinstance(k,int) for k in (a,b,c,d,e,f)) and 0<=a<d<=16 and 0<=b<e<=30 and -12<=c<f<=16,(a,b,c,d,e,f)
        if e>16:
            assert self.normal==4
            self.outside=True
        r=self.rot if rot is None else rot
        if c<0:
            assert r==self.rot
            self.outside=True
        for _ in range(r):a,c,d,f=16-f,a,16-c,d
        faces={}
        for name in FAC:
            t=top if name=='up' and top else front if name==FAC[r] and front else tex
            assert t in TEXTURES or t in VANILLA,t
            fdata={'texture':'#'+t}
            if full and name==FAC[r]:fdata['uv']=[0,0,16,16]
            faces[name]=fdata
        obj={'from':[a,b,c],'to':[d,e,f],'faces':faces}
        if lit:obj.update(light_emission=lit,shade=False)
        self.e=[piece for prev in self.e for piece in sub(prev,obj)]+[obj]
    def plate(self,b,e,m,top=None,lit=0):self.box(0,b,0,16,e,16,m,top,lit=lit)
    def paint(self,side,mat):
        for e in self.e:e['faces'][FAC[side]]={'texture':'#'+mat}
    def state(self,clamped=False):
        pieces=[]
        for e in self.e:
            lo,hi=e['from'][:],e['to'][:]
            if clamped:
                lo=[max(0,a) for a in lo];hi=[min(16,b) for b in hi]
                if any(a>=b for a,b in zip(lo,hi)):continue
            pieces.append(dict(e,**{'from':lo,'to':hi}))
        out=[];textures={}
        # Neighbouring faces are culled only at actual block faces. Strip opaque faces fully buried in another element.
        for e in pieces:
            lo,hi=e['from'],e['to']
            faces={}
            for idx,face in enumerate(FAC):
                axis=(2,0,2,0,1,1)[idx];pole=(0,1,1,0,1,0)[idx]
                plane=(lo,hi)[pole][axis]
                if any(other is not e and (other['to'],other['from'])[pole][axis]==plane
                    and all(other['from'][k]<=lo[k] and other['to'][k]>=hi[k] for k in range(3) if k!=axis)
                    and other['faces'][FAC[idx^2 if idx<4 else 9-idx]]['texture']!='#glass' for other in pieces):continue
                data=e['faces'][face].copy()
                t=data['texture'][1:]
                if t not in textures:
                    textures[t]= (NAMESPACE if t in TEXTURES else 'minecraft')+':block/'+t
                if any(l<0 for l in lo) or any(h>16 for h in hi):
                    if 'uv' not in data:
                        q,r=(0,1) if axis==2 else ((2,1) if axis==0 else (0,2))
                        data['uv']=[0,0,min(16,hi[q]-lo[q]),min(16,hi[r]-lo[r])]
                elif plane==16*pole:
                    data['cullface']=face
                faces[face]=data
            if faces:out.append(dict(e,faces=faces))
        assert out
        textures['particle']=NAMESPACE+':block/alloy'
        return {'parent':'minecraft:block/block','render_type':'minecraft:cutout_mipped','textures':textures,'elements':out}
def rating(p,tier):
    b=p.box
    b(0,0,3,16,16,16,GRAY)
    b(0,0,1,16,3,4,COAL);b(0,13,1,16,16,4,ORANGE)
    b(1,3,1,15,13,4,COAL)
    b(2,4,0,14,12,1,'rating'+str(tier),lit=7,full=True)
def foundation(p,u,y,tier,r):
    b=p.box;s=p.plate
    if y==0:
        b(0,0,0,16,4,16,COAL)
        b(0,4,2,16,14,16,GRAY)
        b(0,14,0,16,16,16,COAL,DECK)
        if abs(u)%3==1:
            b(1,5,1,15,13,3,VENT)
            for i in (1,13):b(i,4,0,i+2,14,2,TIN)
        else:
            b(1,4,0,15,14,2,TIN)
            b(3,6,0,13,12,1,GRAY)
            b(4,8,0,12,10,1,ORANGE if abs(u)%3==2 else COAL)
    else:
        b(0,0,1,16,16,16,COAL,DECK)
        b(0,1,0,16,4,1,GRAY)
        b(0,4,0,16,14,1,DOOR if u%2==0 else GRAY)
        b(0,13,0,16,15,1,ORANGE)
        if u==-1:
            b(1,4,0,15,13,1,'rating'+str(tier),full=True,lit=6)
        elif u%2:
            b(2,5,0,14,12,1,VENT)
    return p
def window(p,u,last,tier,bridge=False):
    b=p.box
    # Continuous recess and brow. Dark glass and one cyan reflection on each side of the control room.
    b(0,0,4,16,16,16,COAL)
    b(0,0,0,16,3,6,WHITE if bridge else TIN,GRAY)
    b(0,3,2,16,4,5,COAL)
    b(0,4,3,16,14,4,'glass')
    b(0,4,3,16,6,4,'cyan_terracotta')
    b(0,11,3,16,13,4,'cyan_concrete')
    b(0,13,2,16,14,5,SKY,lit=8)
    b(0,14,0,16,16,5,COAL)
    if abs(u)==last:
        i=0 if u<0 else 12
        b(i,0,0,i+4,16,6,GRAY)
        b(i,3,0,i+4,5,1,ORANGE)
    elif u%2:
        b(7,4,1,9,14,4,GRAY)
    if u==0:
        b(2,5,2,6,6,3,SKY,lit=6);b(7,5,2,9,6,3,ORANGE,lit=4)
        if tier==4:b(11,5,2,14,6,3,SKY,lit=8)
    return p
def corner(p,u,y,tier):
    b=p.box
    # The paint only occupies the outside edge. The rest is recessed shadow steel and white armour.
    b(0,0,1,16,16,16,GRAY)
    i=0 if u<0 else 12
    b(i,0,0,i+4,16,16,ORANGE)
    b(i,1,4,i+4,15,15,COAL)
    b(i,2,5,i+4,14,14,VENT if tier==3 else TIN)
    if tier==4:
        for n in (3,7,11):b(i,n,6,i+4,n+2,13,'arc',lit=7)
    j=4 if u<0 else 0
    b(j,0,0,j+12,16,4,DOOR)
    if y%2:
        b(j+2,4,0,j+10,12,1,VENT)
        b(j+2,12,0,j+10,14,1,COAL)
    else:
        b(j+2,4,0,j+10,6,1,TIN);b(j+2,6,0,j+10,7,1,GRAY)
    return p
def pillar(p,u,h,high,tier):
    b=p.box
    # One bearing sits over another. Offset caps avoid a straight-sided plaster wall.
    left=u<0
    def rib(a,j,k,d,l,f,m,**kw):
        x1,x2=(a,d) if left else (16-d,16-a)
        b(x1,j,k,x2,l,f,m,**kw)
    rib(0,0,4,16,16,16,COAL)
    rib(2,0,2,15,16,5,GRAY)
    rib(0,0,1,4,16,16,TIN)
    depth= -6 if tier==3 else -9
    rib(1,0,depth+3,11,16,3,WHITE)
    rib(11,0,0,13,16,5,ORANGE)
    rib(13,0,2,15,16,4,IRON)
    if h==0 or h==high:
        flip=h==high
        def ab(a,j,k,d,l,f,m,**kw):rib(a,16-l if flip else j,k,d,16-j if flip else l,f,m,**kw)
        ab(0,0,depth,16,3,4,COAL)
        ab(0,3,depth-1,15,8,5,ORANGE)
        ab(0,8,depth,13,11,4,DOOR)
        ab(1,11,depth+1,12,14,4,WHITE)
        ab(3,4,depth-2,7,7,depth-1,TIN)
        ab(1,0,1,14,5,16,GRAY)
        if tier==4:ab(0,1,depth-1,14,2,depth,SKY,lit=9)
    else:
        if tier==3:
            rib(1,0,depth+1,10,16,depth+4,DOOR)
            rib(3,3,depth,9,5,depth+1,TIN)
            rib(3,6,depth,9,8,depth+1,GRAY)
            rib(3,9,depth,9,11,depth+1,GRAY)
        else:
            rib(0,0,depth+2,12,16,depth+4,COAL)
            rib(1,0,depth+1,4,16,depth+2,WHITE)
            rib(4,0,depth+1,10,16,depth+2,CYAN,lit=10)
            rib(10,0,depth+1,12,16,depth+2,TIN)
            for j in [0,12]:rib(0,j,depth,12,j+3,depth+3,WHITE)
    if tier==4:
        rib(0,0,-1,2,16,14,COAL)
        rib(0,3,-1,1,13,9,VENT)
    return p
def lift(p,h,high,tier):
    b=p.box
    b(0,0,6,16,16,16,COAL)
    for i in (0,12):
        b(i,0,2,i+4,16,9,GRAY)
        b(i+1,0,1,i+3,16,3,IRON)
    b(5,0,5,11,16,7,'polished_basalt_side')
    if h in [0,high]:
        k=0 if h==0 else 11
        b(0,k,0,16,k+5,8,COAL);b(1,k+1,0,15,k+4,1,'hazard')
        b(6,0,4,10,16,5,IRON if tier==3 else CYAN,lit=2 if tier==3 else 11)
    elif h==high//2:
        # The hoist's crate latch becomes a square magnetic chuck on the high-power pair.
        if tier==3:
            b(0,0,0,16,16,5,COAL)
            b(1,1,0,15,15,3,ORANGE)
            b(3,3,0,13,13,2,'hoist',full=True)
            for i in [0,13]:
                b(i,12,0,i+3,16,4,TIN);b(i,0,0,i+3,4,4,TIN)
        else:
            b(0,2,0,16,14,7,WHITE);b(2,0,0,14,16,7,WHITE)
            b(1,4,0,15,12,4,ORANGE);b(4,1,0,12,15,4,ORANGE)
            b(3,3,0,13,13,3,COAL)
            b(4,5,0,12,11,2,CYAN,lit=11);b(5,4,0,11,12,2,CYAN,lit=11)
            b(6,6,0,10,10,1,SKY,lit=15)
    else:
        b(5,0,3,11,16,5,SKY if tier==4 else TIN,lit=6 if tier==4 else 0)
        for j in [2,10]:b(4,j,1,12,j+3,4,GRAY)
    return p
def support(p,u,tier,upper=False):
    b=p.box
    def h(a,j,k,d,l,f,m,**kw):b(a,16-l if upper else j,k,d,16-j if upper else l,f,m,**kw)
    h(0,0,0,16,3,16,COAL)
    h(0,3,0,16,5,16,ORANGE)
    h(0,5,1,16,11,16,GRAY)
    h(0,11,3,16,15,16,TIN)
    h(0,15,4,16,16,16,COAL)
    if u==0:
        h(0,5,0,16,14,5,VENT);h(0,14,0,16,16,6,COAL)
        h(2,6,-1,14,8,0,SKY if tier==4 else GLOW,lit=8)
    else:
        h(0,3,-2,16,7,2,WHITE)
        h(0,7,-1,16,11,3,DOOR)
        h(1,11,0,15,14,5,GRAY)
        h(3,7,-2,6,10,-1,TIN)
        h(10,7,-2,13,10,-1,TIN)
    return p
def deck(p,u,tier,light=False,tip=False):
    b=p.box
    b(0,0,2,16,4,16,COAL);b(0,4,1,16,13,16,DOOR)
    b(0,13,0,16,15,16,ORANGE)
    b(0,15,0,16,16,16,GRAY,DECK)
    if light:
        b(0,2,0,16,13,4,GRAY);b(1,3,0,15,12,1,COAL)
        b(3,5,0,13,10,1,SKY if tier==4 else GLOW,lit=14)
        b(4,15,1,12,16,14,WHITE)
    elif tip or abs(u)%4==2:
        b(0,2,0,16,13,4,ORANGE)
        b(3,3,0,13,12,1,COAL)
        b(4,4,0,12,11,1,VENT)
        b(0,15,0,16,16,4,'hazard')
    else:
        b(1,4,0,15,13,1,WHITE)
        b(3,5,0,13,7,1,TIN)
        if tier==4:
            b(0,0,1,16,2,3,GRAY);b(1,2,0,15,3,1,SKY,lit=9)
    return p
def beacon(p,tier,top):
    b=p.box;s=p.plate
    s(0,2,COAL);b(2,2,2,14,5,14,ORANGE)
    if tier==3:
        b(4,5,4,12,8,12,GRAY)
        b(3,8,3,13,14,13,GLOW if top else SKY,lit=13)
        b(3,14,3,13,16,13,COAL)
    else:
        b(3,5,3,13,8,13,WHITE)
        b(4,8,4,12,15,12,SKY,lit=14)
        for i in [1,12]:
            for j in [1,12]:b(i,5,j,i+3,16,j+3,ORANGE if top else GRAY)
    return p
def roof(p,u,tier,center,edge):
    b=p.box
    b(0,0,0,16,4,16,COAL);b(0,4,0,16,6,16,ORANGE)
    b(0,6,0,16,11,16,DOOR,WHITE)
    b(0,11,2,16,13,16,WHITE,WHITE)
    if center:b(0,13,0,16,16,16,GRAY,DECK)
    elif u==0:
        b(3,6,0,13,10,1,GRAY)
        b(4,7,0,12,9,1,SKY if tier==4 else COAL,lit=6 if tier==4 else 0)
        b(2,13,3,14,14,13,VENT,VENT)
    elif tier==4 and edge:
        b(3,13,1,13,15,15,COAL)
        b(5,15,3,11,16,13,SKY,lit=7)
    return p
def wing(p,y):
    # Raised twin navigation fins occupy the existing off-axis marker positions. The landing lanes stay empty.
    b=p.box
    p.normal=4
    b(0,0,0,16,5,16,COAL,GRAY)
    b(0,5,1,16,10,15,ORANGE)
    b(1,10,2,15,16,14,DOOR)
    b(3,5,0,13,11,2,COAL)
    b(4,6,0,12,9,1,SKY,lit=13)
    b(2,16,3,14,20,14,GRAY)
    b(3,20,5,13,24,14,WHITE)
    b(4,24,7,12,26,14,ORANGE)
    b(5,13,1,11,17,4,COAL)
    b(5,17,2,11,20,4,'arc',lit=9)
    b(5,20,4,11,23,5,'arc',lit=9)
    return p
def shoulder(p,tier,y):
    # A corner pod closes the open L in the pier. Everything beyond the beam retracts next to a placed block.
    b=p.box
    b(0,0,0,16,16,16,COAL,DECK)
    b(1,0,-8,15,16,1,GRAY)
    if y!=6:
        flip=y==7
        def layer(x,j,z,d,e,f,m,lit=0):b(x,16-e if flip else j,z,d,16-j if flip else e,f,m,lit=lit)
        layer(0,0,-12,16,4,16,COAL)
        layer(0,4,-12,16,7,16,ORANGE)
        layer(0,7,-11,16,12,16,WHITE)
        layer(1,12,-10,15,16,15,TIN)
        layer(2,7,-12,14,11,-11,GRAY)
        layer(5,8,-12,11,10,-11,SKY,lit=7)
    else:
        b(1,0,-9,15,16,13,COAL)
        b(0,0,-10,3,16,14,DOOR);b(13,0,-10,16,16,14,DOOR)
        for j in (1,6,11):
            b(2,j,-11,14,j+3,-7,GRAY,IRON)
            b(3,j,-12,13,j+1,-11,'arc',lit=10)
        for i in (0,15):b(i,1,-6,i+1,15,11,VENT)
        b(0,0,11,16,16,16,TIN)
    return p
def riser(p,h,high):
    b=p.box
    # The upper and lower knuckles splay into a cradle for the magnetic carriage.
    if h==0 or h==high:
        flip=h==high
        def knuckle(i,j,z,d,l,f,m,lit=0):b(i,16-l if flip else j,z,d,16-j if flip else l,f,m,lit=lit)
        knuckle(0,0,-5,16,3,7,COAL)
        knuckle(0,3,-4,3,14,4,TIN)
        knuckle(13,3,-4,16,14,4,TIN)
        knuckle(4,2,-3,12,12,5,COAL)
        knuckle(6,3,-4,10,11,-3,'arc',lit=9)
        knuckle(3,11,-6,13,14,5,WHITE)
        knuckle(1,14,-8,15,16,6,WHITE)
        knuckle(4,14,-9,12,16,-8,ORANGE)
    elif h==high//2:
        b(0,0,-6,16,16,7,COAL)
        b(0,0,-8,16,16,-5,WHITE)
        b(2,1,-9,14,15,-8,ORANGE)
        b(1,3,-9,15,13,-8,ORANGE)
        b(2,2,-10,14,14,-9,COAL)
        b(3,3,-11,13,13,-10,'iris',lit=12,full=True)
        for i in [0,13]:
            b(i,0,-9,i+3,2,-8,GRAY)
            b(i,14,-9,i+3,16,-8,GRAY)
    return p
def guard(p,u,upper):
    b=p.box
    def shelf(i,j,z,d,l,f,m,lit=0):b(i,16-l if upper else j,z,d,16-j if upper else l,f,m,lit=lit)
    if abs(u)==1:
        shelf(0,0,-10,16,3,5,COAL)
        shelf(0,3,-9,16,6,2,ORANGE)
        shelf(0,6,-8,16,11,3,DOOR)
        shelf(1,11,-7,15,15,2,WHITE)
        shelf(2,7,-9,14,10,-8,GRAY)
        shelf(4,7,-10,12,9,-9,'arc',lit=10)
    elif abs(u)==2:
        shelf(0,0,-6,16,4,2,GRAY)
        shelf(0,4,-6,16,6,2,ORANGE)
        shelf(1,6,-5,15,12,3,WHITE)
        shelf(2,12,-3,14,15,2,TIN)
        shelf(4,6,-6,12,11,-5,VENT)
    elif u==0:
        shelf(0,0,-9,16,4,3,COAL)
        shelf(0,4,-8,16,7,1,GRAY)
        shelf(0,7,-7,16,12,1,VENT)
        shelf(0,12,-6,16,16,2,COAL)
        shelf(2,4,-9,14,6,-8,SKY,lit=9)
    return p
def tierCrown(p,center,u):
    b=p.box
    if not center and abs(u)==1:
        p.normal=4
        b(0,10,0,16,14,16,ORANGE)
        b(1,14,1,15,18,15,WHITE)
        b(2,18,3,14,22,14,GRAY)
        b(4,22,5,12,24,13,ORANGE)
        b(4,14,0,12,18,1,COAL)
        b(5,15,0,11,17,1,'arc',lit=11)
    return p
def port(pos,r,tier):
    x,y,k=pos;z=k-4
    v=side(x,z);u=local(x,z,v);m=max(abs(x),abs(z));a=abs(u)
    p=Shape(v);b=p.box;s=p.plate
    if r in PRESERVE:return
    if y<=1:
        if m<3:return
        return foundation(p,u,y,tier,r)
    if y==2:
        if m<3:return
        if r=='CONVEYOR':
            b(0,0,1,16,16,16,COAL)
            b(0,0,0,16,4,2,TIN);b(0,11,0,16,15,2,ORANGE)
            b(2,4,0,14,11,2,VENT)
            return p
        if a==2:return corner(p,u,y,tier)
        if u==0:return ratingCell(p,tier)
        s(0,2,COAL);s(2,5,ORANGE);s(5,14,DOOR);s(14,16,GRAY)
        b(1,8,0,15,12,1,VENT)
        return p
    if y==3:
        if r=='GLASS':return window(p,u,1,tier)
        if m==3:return corner(p,u,y,tier)
        return
    if y==4:
        if m==3:
            support(p,u,tier);return guard(p,u,False) if tier==4 else p
        if m>=2:s(0,14,GRAY);s(14,16,COAL,DECK);return p
        return
    if 5<=y<=7:
        if m==3:
            lift(p,y-5,2,tier);return riser(p,y-5,2) if tier==4 else p
        if m==2 and a==1 and tier==4 and abs(x)==2:return shoulder(Shape(0 if z<0 else 2),tier,y)
        if m==2 and a==1:return pillar(p,u,y-5,2,tier)
        if m==2:s(0,16,COAL);return p
        return
    if y==8:
        if m==3:
            support(p,u,tier,True);return guard(p,u,True) if tier==4 else p
        if m==2:
            s(0,3,COAL);s(3,6,ORANGE);s(6,14,GRAY);s(14,16,COAL);return p
        return
    if y==9:
        if m==4 or a+m>=6:return deck(p,u,tier,r=='GUIDE')
        s(0,12,COAL);s(12,15,GRAY);s(15,16,TIN,DECK)
        if a==0:b(5,15,1,11,16,15,ORANGE)
        elif a==1 and m==3:b(5,15,3,11,16,12,WHITE)
        return p
    if y==10:
        if r=='GUIDE':return wing(p,y) if tier==4 else beacon(p,tier,False)
        if r=='GLASS':return window(p,u,1,tier,True)
        s(0,16,COAL);return p
    if y==11:
        roof(p,u,tier,m==0,m==1)
        return tierCrown(p,m==0,u) if tier==4 else p
    if y==12:return beacon(p,tier,True)
def ratingCell(p,tier):
    rating(p,tier);return p
def harbor(pos,r,tier):
    x,y,k=pos;z=k-7;a=abs(x);e=abs(z)
    v=side(x,z);u=local(x,z,v);m=max(a,e);q=abs(u)
    p=Shape(v);b=p.box;s=p.plate
    if r in PRESERVE:return
    if y<=1:
        if m<5:return
        if y==1 and z==-7 and x==-1:return ratingCell(p,tier)
        return foundation(p,u,y,tier,r)
    if y==2:
        if r=='GLASS' and q<=3:return window(p,u,3,tier)
        if m<5:return
        s(0,3,COAL);s(3,5,ORANGE);s(5,14,DOOR);s(14,16,GRAY,DECK)
        if q%2==0:b(2,7,0,14,11,1,VENT)
        return p
    if 3<=y<=5:
        if m<4:return
        if r=='GLASS':return window(p,u,2,tier)
        if q>=3 or (a==5 and e>=4):
            b(0,0,1,16,16,16,COAL);b(1,0,0,15,16,2,DOOR)
            if y==4:
                b(2,0,0,14,16,1,ORANGE);b(3,3,0,13,13,1,GRAY)
                b(4,4,0,12,12,1,'motor',full=True)
            else:
                b(1,0,0,4,16,2,TIN);b(12,0,0,15,16,2,TIN)
                b(5,2,0,11,14,1,VENT)
            return p
        s(0,3,GRAY);s(3,13,WHITE);s(13,16,COAL)
        if y==5:
            b(0,10,0,16,14,1,ORANGE)
            if q==0:b(1,3,0,15,9,1,'rating'+str(tier),full=True,lit=6)
            else:b(2,4,0,14,7,1,GRAY)
        if y==3 and q==0:
            b(1,4,0,15,11,1,COAL);b(3,5,0,13,8,1,SKY,lit=7)
        return p
    if y==6:
        if m<3:return
        s(0,4,COAL);s(4,10,GRAY);s(10,14,TIN);s(14,16,COAL,DECK)
        if q%3==1:b(1,5,0,15,10,1,VENT)
        if q>=2:b(0,9,0,16,12,1,ORANGE)
        return p
    if 7<=y<=11:
        if m==3 and q==0 and e==3:
            lift(p,y-7,4,tier);return riser(p,y-7,4) if tier==4 else p
        if e==3 and a==1 and y<11:return pillar(p,u,y-7,3,tier)
        if a>=3 and e>=1:
            # Stair-step paired hull girders support the two 13-block-wide berths.
            v=0 if z<0 else 2
            p=Shape(v);s=p.plate;b=p.box
            if y==11:
                s(0,3,COAL);s(3,6,ORANGE);s(6,14,DOOR);s(14,16,GRAY)
                if a%4 in (0,1):b(0,6,0,16,14,2,VENT)
                if a%4==2:b(1,8,0,15,11,2,SKY,lit=8)
            elif a>=6+2*(y-7):
                s(0,4,COAL);s(4,8,ORANGE);s(8,14,WHITE);s(14,16,TIN)
            else:
                s(0,3,GRAY);s(3,14,COAL);s(14,16,GRAY)
                if a%3==0:
                    b(2,0,0,14,16,6,DOOR)
                    b(5,3,0,11,13,1,CYAN if tier==4 else VENT,lit=5 if tier==4 else 0)
                else:
                    b(0,6,0,16,10,1,TIN if tier==3 else 'cyan_concrete')
                    b(0,7,0,16,8,1,ORANGE if tier==3 else SKY,lit=7)
            return p
        if m>=2:
            s(0,16,GRAY)
            if r=='GLASS':return window(p,u,1,tier)
            return p
        return
    if y==12:
        if e==0 and a<=14 or e==1 and a<=14:return
        p=Shape(0 if z<0 else 2);s=p.plate;b=p.box
        s(0,3,COAL);s(3,12,GRAY);s(12,16,TIN,DECK)
        if a%4==0:b(1,4,0,15,11,1,VENT)
        if a%4==1:b(2,7,0,14,9,1,SKY,lit=8)
        return p
    if y==13 and a>=2:
        ex=abs(a-11)
        edge=(ex==6 or e==7 or ex+e==11)
        if edge:
            if e>=ex:v=0 if z<0 else 2
            else:v=1 if (a>11)==(x>0) else 3
            return deck(Shape(v),a if e>=ex else e,tier,r=='GUIDE',ex+e==11)
        s(0,12,COAL);s(12,15,GRAY);s(15,16,GRAY,DECK)
        # White corner brackets and orange docking threshold on a dark antiskid apron.
        if max(ex,e)==4 and min(ex,e)>=2:b(0,15,0,16,16,16,WHITE)
        if e==5 and ex<=2:b(1,15,1,15,16,15,ORANGE)
        if a==11 and e==0:b(0,15,0,16,16,16,WHITE)
        if a in [10,12] and e<=2:b(0,15,0,16,16,16,WHITE)
        if tier==4 and e==3 and ex<=2:b(0,15,3,16,16,13,'arc',lit=8)
        if ex==5 and e in [1,4]:b(2,15,2,14,16,14,SKY,lit=12)
        return p
    if r=='GUIDE':
        if y==14 and tier==4:return wing(p,y)
        return beacon(p,tier,y==22)
    if y<=16:
        if m==2 and q==0:
            lift(p,y-13,3,tier);return riser(p,y-13,3) if tier==4 else p
        if m==2 and q==1 and e==2:return pillar(p,u,y-13,3,tier)
        s(0,16,COAL);return p
    if y==17:
        if m==3:
            support(p,u,tier,True);return guard(p,u,True) if tier==4 else p
        s(0,6,COAL);s(6,10,ORANGE);s(10,16,TIN);return p
    if y==18:
        if m>=3:return deck(p,u,tier,q==0)
        s(0,16,COAL);return p
    if y==19:
        if m>=3:return window(p,u,2,tier,True)
        return
    if y==20:
        roof(p,u,tier,m<=1,True)
        return tierCrown(p,m<2,u) if tier==4 else p
    if y==21:
        s(0,3,ORANGE);s(3,14,VENT);s(14,16,COAL,DECK)
        if q==0:b(2,4,0,14,13,1,'rating'+str(tier),lit=9,full=True)
        return p

def compile_models():
    shapes={};layout=[]
    def key(p,clamped):
        data=json.dumps(p.state(clamped),sort_keys=True,separators=(',',':'))
        token=hashlib.sha256(data.encode()).hexdigest()[:16]
        assert token not in shapes or data==shapes[token]
        shapes[token]=data
        return token
    for name,generate,rx,rz in [('planetary_tower',port,4,4),('interstellar_tower',harbor,17,7)]:
        cells=SITES[name,1]
        assert len(cells)==(489 if name=='planetary_tower' else 2827)
        for grade in (3,4):
            count=0
            for xyz,(role,id) in cells.items():
                x,y,z=xyz
                if role in PRESERVE:continue
                if all((x+i,y+j,z+k) in cells for i,j,k in DELTA):continue
                p=generate(xyz,role,grade)
                if p is None:continue
                assert p.e
                # Optional edge trim never extends into a structural cell, outside the footprint or into flight clearance.
                if p.outside:
                    i,j,k=DELTA[p.normal]
                    adj=x+i,y+j,z+k
                    if adj in cells or abs(x+i)>rx or not 0<=z+k<=2*rz or (y+j>=(13 if rx==4 else 23)) or (10<=y+j<=11 and abs(x+i)>=3 and abs(z+k-4)<=1 if rx==4 else 14<=y+j<=20 and abs(x+i)>=6 and abs(z+k-rz)<=5):
                        p.outside=False
                        main=key(p,True)
                    else:main=key(p,False)
                else:main=key(p,False)
                safe=key(p,True) if p.outside else main
                layout.append(' '.join(map(str,(name,grade,x,y-1,z,id,main,safe,p.normal))))
                count+=1
            print(name,grade,count,'exterior cells')
    from research_tower import matrix
    for (name,tier),cells in SITES.items():
        if name!='matrix_tower':continue
        count=0
        for xyz,(role,block_id) in cells.items():
            x,y,z=xyz
            if role in PRESERVE:continue
            if all((x+i,y+j,z+k) in cells for i,j,k in DELTA):continue
            p=matrix(xyz,role,tier)
            if p is None:continue
            if p.outside:
                i,j,k=DELTA[p.normal]
                assert (x+i,y+j,z+k) not in cells
                assert abs(x+i)<=2 and 0<=z+k<=4 and y+j<=3+2*tier
            main=key(p,False)
            safe=key(p,True) if p.outside else main
            layout.append(' '.join(map(str,(name,tier,x,y-1,z,block_id,main,safe,p.normal))))
            count+=1
        print(name,tier,count,'exterior cells')
    return shapes,'\n'.join(layout)+'\n'
if __name__=='__main__':
    models,table=compile_models()
    print(len(models),'models',sum(len(js) for js in models.values())//1024,'KiB')
