"""One raised crystal cell per research deck. Keep the controller, service panels and all sockets unobstructed."""
from dockyard import (Shape,side,local,foundation,COAL,GRAY,TIN,WHITE,DOOR,ORANGE,
                      DECK,VENT,SKY,GLOW,CYAN)


def crystal_bay(p,u,n,stage):
    b=p.box
    b(0,0,9,16,16,16,COAL)
    b(0,0,1,16,2,10,GRAY,DECK)
    b(0,2,2,16,3,10,TIN)
    b(0,13,3,16,16,10,COAL)
    b(0,14,1,16,16,5,GRAY)
    b(0,3,8,16,13,9,'glass')
    if u==0:
        # The inset socket and its projector clear the protective cheeks by two pixels.
        b(1,2,4,15,14,9,GRAY)
        b(2,2,2,14,14,6,COAL)
        b(3,3,1,13,13,3,'crystal',lit=5,full=True)
        b(4,1,0,12,3,4,ORANGE)
        b(5,13,1,11,14,3,GLOW if stage<3 else 'arc',lit=8)
        for i in (0,14):b(i,6,3,i+2,10,6,TIN)
    else:
        # Left/right halves of a continuous gantry.
        def h(x,y,z,X,Y,Z,m,**kw):
            b(16-X if u<0 else x,y,z,16-x if u<0 else X,Y,Z,m,**kw)
        h(0,4,6,9,12,9,'readout',lit=4,full=True)
        h(0,12,5,10,13,9,'arc' if stage>=3 else SKY,lit=7)
        h(9,0,2,16,16,9,COAL)
        h(10,1,1,16,15,6,WHITE)
        h(10,9,0,16,14,2,'lock')
        h(12,3,0,15,8,2,GRAY)
        if stage==4:h(13,3,0,14,8,1,'arc',lit=7)
    return p


def stack_side(p,n,stage):
    b=p.box
    b(0,0,3,16,16,16,COAL)
    b(1,0,1,15,16,4,GRAY)
    b(3,0,0,13,16,3,WHITE)
    b(4,1,0,12,15,2,VENT)
    b(5,2,0,11,14,1,CYAN if stage>=3 else 'readout',lit=5)
    for i in (0,13):b(i,1,0,i+3,4,3,ORANGE)
    return p


def belt(p,u,n,stage):
    b=p.box
    b(0,0,1,16,16,16,COAL,DECK)
    b(0,0,0,16,2,3,TIN)
    b(0,2,0,16,4,4,ORANGE if n==stage or stage<3 else GRAY)
    b(0,4,0,16,13,3,DOOR)
    b(0,13,0,16,15,3,GRAY,DECK)
    if u:
        i=0 if u>0 else 4
        b(i,6,0,i+12,8,1,TIN)
        b(i,7,0,i+8,8,1,GRAY)
    else:
        b(0,4,0,16,13,4,COAL)
        b(1,4,0,15,13,2,'rating'+str(n),lit=7,full=True)
    return p


def endcap(p,n,stage,corner):
    # A wide corner clevis is carried by the side beam. It retracts when a neighbouring block is placed.
    b=p.box
    depth=(2,5,8,11)[stage-1]
    if stage>=3 and n not in (1,stage):depth-=3
    b(0,0,0,16,16,16,COAL,DECK)
    b(0,2,0,16,14,16,DOOR)
    b(0,2,-depth+1,16,14,3,GRAY,DECK)
    b(1,2,-depth,15,14,1,'lock')
    b(3,4,-depth,13,12,1,COAL)
    b(4,5,-depth,12,11,-depth+1,VENT)
    if stage==4:b(4,7,-depth,12,9,1,'arc',lit=7)
    b(0,14,-depth+1,16,15,4,TIN,DECK)
    b(0,0,-depth+1,16,2,4,COAL)
    # Mirror the end's visible front plate on the north/south facade.
    outward=0 if corner<0 else 2
    b(0,3,0,16,12,1,DOOR,rot=outward)
    b(0,12,0,16,14,1,ORANGE,rot=outward)
    b(3,6,0,13,8,1,TIN,rot=outward)
    return p


def shoulder(p,u,stage):
    b=p.box
    depth=(0,4,8,12)[stage-1]
    b(0,0,0,16,6,16,COAL,DECK)
    b(0,6,1,16,13,16,WHITE,TIN)
    b(0,13,3,16,15,16,GRAY,DECK)
    b(0,3,-depth,16,7,5,'lock')
    b(1,7,1-depth,15,13,6,DOOR)
    b(2,8,1-depth,14,12,4,COAL)
    b(4,9,1-depth,12,11,2,GLOW if stage<3 else 'arc',lit=8)
    if stage>=3:
        for i in (1,12):b(i,12,2-depth,i+3,15,10,ORANGE)
    return p


def fork(p,stage):
    b=p.box;p.normal=4
    b(0,0,0,16,3,16,GRAY)
    b(1,3,0,16,13,16,DOOR)
    b(2,13,0,16,15,16,ORANGE,DECK)
    b(0,5,0,16,12,2,VENT)
    b(2,15,2,15,16,14,TIN,DECK)
    if stage==1:return p
    top=(0,18,23,29)[stage-1]
    b(2,15,2,14,top,14,COAL,DECK)
    b(2,top-3,1,14,top,15,ORANGE)
    if stage>=3:
        b(4,16,4,12,top-2,12,'arc',lit=9)
        for i in (1,12):b(i,13,1,i+3,top,15,WHITE)
        b(4,top-2,3,12,top+1,13,GRAY,DECK)
        b(5,top-1,4,11,top+1,12,SKY,lit=10)
        if stage==4:
            b(3,16,1,13,19,14,GRAY)
            b(5,20,1,11,25,3,'readout',lit=8)
    return p


def lantern(p,stage):
    b=p.box;s=p.plate
    s(0,2,COAL,DECK)
    b(1,2,1,15,4,15,TIN)
    b(2,4,2,14,6,14,ORANGE)
    hi=(10,12,14,15)[stage-1]
    b(3,6,3,13,hi,13,GLOW if stage<=2 else 'arc',lit=13)
    b(2,hi,2,14,hi+1,14,COAL,DECK)
    for i in (2,12):
        for k in (2,12):b(i,5,k,i+2,hi+1,k+2,GRAY)
    if stage==4:
        for j in (0,2):
            b(0,7,0,16,9,3,TIN,rot=j)
            b(2,8,0,14,10,2,WHITE,rot=j)
    return p


def matrix(pos,role,stage):
    x,y,z=pos
    z-=2
    v=side(x,z);u=local(x,z,v)
    a=abs(x);c=abs(z);p=Shape(v)
    roof=2*stage+2
    if y<2:
        if y==1 and c==2 and x==0:
            return stack_side(p,1,stage)
        return foundation(p,u,y,stage,role)
    if y==roof+1:return lantern(p,stage)
    if y==roof:
        if c==0 and a==1:return fork(p,stage)
        if a==c==0:
            p.plate(0,16,COAL,DECK)
            return p
        return shoulder(p,u,stage)
    if max(a,c)<2:
        p.plate(0,16,COAL,DECK)
        return p
    n=y//2
    if y%2:
        if c==2 and a==1:return endcap(Shape(1 if x>0 else 3),n,stage,z)
        return belt(p,u,n,stage)
    if role in ('BEAM','BUS'):return stack_side(p,n,stage)
    return crystal_bay(p,u,n,stage)

