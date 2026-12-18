"""Original voxel kits and 32px component sprites for the production halls."""
import json
from pathlib import Path
from PIL import Image, ImageDraw
from models import Model

ROOT=Path(__file__).resolve().parents[2]/"src/main/resources"
A=ROOT/"assets/sencly"
NAMES=['induction_furnace', 'lithography_array', 'orbital_line', 'induction_coil', 'phase_coil', 'clean_filter', 'focus_array', 'line_rail', 'line_arm', 'ejector_rail', 'receiver_mirror', 'silo_brace', 'clean_casing']
ITEMS=['steel_gear', 'reinforced_frame', 'servo_motor', 'relay_board', 'alloy_steel', 'silicon_boule', 'photoresist', 'sealed_frame', 'focus_lens', 'logic_die', 'flight_computer', 'vector_motor', 'titanium_frame', 'maglev_motor', 'photonic_core', 'warp_drive', 'superconducting_ring', 'quantum_core', 'stellar_alloy', 'stellar_frame', 'photon_film']
def emit(p,d):
    p.write_text(json.dumps(d,indent=2)+"\n",encoding='utf8')

def panel(i,name,active=False):
    m=Model()
    b=m.box
    led="lamp" if active else "vent"
    if i<3:
        trim=["amber","lamp","titan"][i]
        b("carbon",1,1,1,15,15,15)
        for y in [0,14]:
            b("alloy",0,y,0,16,y+2,16,up="hatch")
        for x in [0,13]:
            for z in [0,13]:
                b("titan",x,2,z,x+3,14,z+3)
                b(trim,x,4,z,x+3,5,z+3)
        for z in [0,15]:
            for n in range(i+1):
                b(led,4+n*3,7,z,6+n*3,10+n%2*2,z+1)
            b(trim,4,3,z,12,4,z+1)
            b("shell",3,12,z,13,14,z+1)
        for x in [0,15]:
            b("vent",x,5,4,x+1,11,12)
            b(led,x,11,4,x+1,12,12)
    elif i in [3,4]:
        b("carbon",1,0,1,15,16,15)
        for y in [0,14]: b("titan",0,y,0,16,y+2,16,up="vent")
        for y in range(2,14,3):
            b("amber" if i==3 else "lamp",0,y,0,16,y+2,16)
        for x in [1,13]:
            for z in [0,15]: b("alloy",x,1,z,x+2,15,z+1)
    elif i==5:
        b("alloy",0,1,0,16,15,16,up="vent",down="vent")
        for x in range(0,16,3): b("shell",x,0,0,x+1,16,16)
    elif i==6:
        b("carbon",1,1,1,15,15,15)
        for r,mat in [(6,"alloy"),(4,"titan"),(3,"lamp"),(1,"shell")]:
            for z in [0,15]:
                b(mat,8-r,8-r,z,8+r,8+r,z+1)
                b(mat,z,8-r,8-r,z+1,8+r,8+r)
        # Give the concentric bezels separate depths.
        for n,box in enumerate(m.parts[1:]):
            axis=2 if n%2==0 else 0
            box["from"][axis]+=(3-n//4)*(.1 if n%4<2 else -.1)
            box["to"][axis]+=(3-n//4)*(.1 if n%4<2 else -.1)
    elif i in [7,9]:
        b("carbon",0,0,0,16,6,16,up="vent")
        for x in [1,11]:
            b("alloy",x,6,0,x+4,12,16)
            b("lamp" if i==9 else "amber",x,12,0,x+4,13,16)
            b("titan",x,13,0,x+4,16,16)
        for z in [1,6,11]: b("titan",5,6,z,11,8,z+2)
    elif i==8:
        b("titan",1,0,1,15,3,15)
        b("carbon",3,3,3,13,6,13)
        b("amber",4,6,5,10,14,11)
        b("alloy",3,11,3,13,16,13,north="hatch",south="hatch")
        for z in [2,12]: b("lamp",5,12,z,11,14,z+2)
    elif i==10:
        b("carbon",4,0,4,12,5,12)
        b("alloy",1,5,1,15,8,15)
        b("titan",0,8,0,16,10,16)
        for x in [0,8]:
            for z in [0,8]: b("lamp",x+.3,10,z+.3,x+7.7,11,z+7.7,up="solar_panel_top")
    elif i==11:
        for x in [1,11]:
            for z in [1,11]: b("titan",x,0,z,x+4,16,z+4)
        for y in [0,13]: b("alloy",0,y,0,16,y+3,16)
        for n in range(5):
            for z in [2,12]: b("amber",3+n*2,3+n*2,z,6+n*2,5+n*2,z+2)
    else:
        b("shell",0,0,0,16,16,16,up="hatch",down="carbon")
        for y in [1,13]:
            for z in [0,15]: b("titan",0,y,z,16,y+1,z+1)
    m.write(ROOT,name+("_on" if active else ""))

for i,name in enumerate(NAMES):
    panel(i,name)
    path="sencly:block/"+name
    variants={"":{"model":path}}
    if i<3:
        panel(i,name,True)
        variants={"working=false":{"model":path},"working=true":{"model":path+"_on"}}
    emit(A/f"blockstates/{name}.json",{"variants":variants})
    emit(A/f"models/item/{name}.json",{"parent":path})

def sprite(i,name):
    im=Image.new("RGBA",(32,32))
    d=ImageDraw.Draw(im)
    dark="#112234"
    edge="#40566e"
    pale="#e5f9ff"
    color=["#f59d49","#64dfc1","#6acaff","#de9bff","#ffd568"][min(i//5,4)]
    def box(x,y,u,v,c): d.rectangle((x,y,u,v),fill=c)
    def rim(x,y,u,v,c):
        box(x-1,y-1,u+1,v+1,dark)
        box(x,y,u,v,edge)
        box(x,y,u-1,v-2,c)
        box(x+1,y,max(x+1,u-2),y,pale)
    def ring(r,c):
        d.ellipse((16-r,16-r,16+r,16+r),fill=c,outline=dark,width=2)
    if i in (1,7,12,19):
        for n in (0,5):
            for x in (3,20):rim(x+n,9-n,x+n+3,27-n,color)
            for y in (9,24):rim(3+n,y-n,23+n,y+3-n,color)
        for x in [3,21]:
            for y in [9,24]:d.line((x,y,x+5,y-5),fill=pale,width=2)
        if i in (7,19):rim(6,15,20,19,color)
    elif i in (0,8,16):
        if i==0:
            for x in (4,14,24):
                for y in (4,14,24):rim(x,y,x+4,y+4,edge)
        ring(13,edge);ring(10,color);ring(6,pale if i==8 else dark)
        if i!=8:d.ellipse((12,12,20,20),fill=(0,0,0,0))
        d.line((8,12,12,8,17,7),pale,2)
    elif i in (2,5,11,13,15):
        rim(2,14,29,18,pale)
        rim(7,7,23,25,edge)
        for x in range(8,24,4):rim(x,9,x+2,23,color)
        rim(20,6,25,26,edge)
        if i in (13,15):rim(9,5,17,8,pale)
        if i==5:rim(7,6,22,23,"#7696e6")
    elif i in (4,18,20):
        for y in (19,12,5):
            d.polygon([(3,y+4),(9,y),(28,y),(28,y+5),(21,y+9),(3,y+9)],fill=edge,outline=dark)
            d.polygon([(4,y+4),(10,y+1),(27,y+1),(21,y+4)],fill=color)
            box(6,y+4,15,y+4,pale)
    elif i==6:
        rim(12,3,20,11,edge);rim(9,3,23,6,color);rim(6,11,26,28,pale)
        rim(8,15,24,26,"#cb5366");box(10,17,12,23,pale)
    else:
        for x in range(6,27,4):
            box(x,2,x+1,29,"#efb74e");box(2,x,29,x+1,"#efb74e")
        rim(5,5,26,26,edge);rim(7,7,24,24,color)
        rim(10,10,21,21,dark)
        if i in (14,17):ring(6,color);ring(3,pale)
        else:
            for x in range(11,22,4):box(x,12,x+1,19,color)
    im.save(A/f"textures/item/{name}.png")

for i,name in enumerate(ITEMS):sprite(i,name)
