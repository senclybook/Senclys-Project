package plan.sencly.multiblock;

import static plan.sencly.multiblock.CoreDetail.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;

/** Real blueprints own the sockets. A moved beacon or window must invalidate its client anchor. */
public final class CoreDetailTest {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static void anchor(MultiblockBlueprint bp,int y,int depth,Role expected){
        for(int tier=1;tier<=bp.maxTiers();tier++){
            var socket=bp.slotsForTiers(tier).stream()
                .filter(s->s.lx()==0&&s.ly()==y&&s.lz()==depth).findFirst().orElseThrow();
            check(socket.role()==expected,bp.id()+" tier "+tier+" "+expected);
        }
    }
    public static void main(String[] args){
        check(star(0)==NEAR&&star(24*24-1)==NEAR,"near");
        check(star(24*24)==MEDIUM&&star(56*56-1)==MEDIUM,"medium");
        check(star(56*56)==DISTANT&&star(96*96-1)==DISTANT,"distant");
        check(star(96*96)==HIDDEN&&star(Double.POSITIVE_INFINITY)==HIDDEN,"cull");
        check(NEAR.segments==24&&MEDIUM.segments==12&&DISTANT.segments==0&&HIDDEN.segments==0,"ring budgets");
        for(var lod:CoreDetail.values()){
            check(lod.x(lod.segments)==lod.x(0)&&lod.z(lod.segments)==lod.z(0),"ring seam");
            for(int i=0;i<lod.segments;i++){
                float x=lod.x(i),z=lod.z(i);
                check(Math.abs(x*x+z*z-1)<1e-6,"radius");
                check(x*lod.z(i+1)>z*lod.x(i+1),"winding");
            }
        }
        anchor(ARTIFICIAL_STAR,STAR_Y,STAR_DEPTH,AIR);
        anchor(ARTIFICIAL_STAR,STAR_Y,0,OPTICS);
        for(var lod:new CoreDetail[]{NEAR,MEDIUM}){
            double apothem=ORBIT_RADIUS*Math.cos(Math.PI/lod.segments)*Math.cos(Math.toRadians(ORBIT_TILT));
            for(var s:ARTIFICIAL_STAR.slotsForTiers(1))if(s.solid()&&Math.abs(s.ly()-STAR_Y)<=1){
                double corner=Math.hypot(Math.abs(s.lx())+.5,Math.abs(s.lz()-STAR_DEPTH)+.5);
                check(corner+.05<apothem,"field band intersects "+s);
            }
        }
        anchor(INTERSTELLAR_TOWER,PORT_Y,PORT_DEPTH,GUIDE);
        anchor(CHEMICAL_TOWER,-1,0,POWER_PORT);
        anchor(CHEMICAL_TOWER,WINDOW_Y,WINDOW_DEPTH,GLASS);
        System.out.println("PASS: core LOD, ring geometry and effect anchors on all blueprint tiers");
    }
}
