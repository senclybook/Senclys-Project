package plan.sencly.stellaris;

import java.util.HashSet;
import plan.sencly.PlanetSurface;
import plan.sencly.SectorAtlas;
import static plan.sencly.stellaris.LandingSurvey.*;
import static plan.sencly.stellaris.StarspaceMath.*;

/** No level or game bootstrap. The scanner sees the same bounded columns as the server adapter. */
public final class LandingSurveyTest {
    private static void check(boolean ok,String issue){if(!ok)throw new AssertionError(issue);}
    public static void main(String[] args){
        check(floor(70,true,false,false,true)==70,"dry surface");
        check(floor(70,false,false,false,true)==UNSAFE,"unstable");
        check(floor(70,true,true,false,true)==UNSAFE,"liquid");
        check(floor(70,true,false,true,true)==UNSAFE,"magma or corrosive block");
        check(floor(70,true,false,false,false)==UNSAFE,"obstruction");
        check(find(0,0,(x,z)->UNSAFE,s->true)==null,"ocean");
        check(find(0,0,(x,z)->x*2+50,s->true)==null,"steep relief");
        check(find(0,0,(x,z)->(x&1)+80,s->true).equals(new Site(0,82,0)),"slight slope");
        for(int hazard:new int[]{UNSAFE,-60,143}){
            Site safe=find(0,0,(x,z)->x==4&&z==4?hazard:80,s->true);
            check(safe!=null&&(Math.abs(safe.x()-4)>4||Math.abs(safe.z()-4)>4),"hazard at rim");
        }
        var visited=new HashSet<Long>();
        check(find(-17,31,(x,z)->{
            check(visited.add(((long)x<<32)^(z&0xffff_ffffL)),"duplicate height probe");return 64;
        },s->false)==null&&visited.size()<=41*41,"unavailable descent / probe cap");
        check(find(-16,-16,(x,z)->90,s->s.x()==-12&&s.z()==-16).equals(new Site(-12,91,-16)),"blocked route");
        check(find(0,0,(x,z)->Math.abs(x-1)<=4&&Math.abs(z+3)<=4?75:UNSAFE,s->true)
            .equals(new Site(1,76,-3)),"only safe site lies between even columns");
        int checked=0;
        for(long seed=0;seed<128;seed++)for(var planet:new SectorAtlas(seed).planets()){
            if(planet.home())continue;
            int x=PlanetSurface.LANDING_X,z=PlanetSurface.LANDING_Z;
            var site=find(x,z,(a,b)->PlanetSurface.height(planet,a,b),s->true);
            check(site.equals(new Site(x,PlanetSurface.LANDING_Y+1,z)),"moved generated apron");
            checked++;
        }
        double last=0;
        for(int gap=0;gap<=APPROACH_RANGE;gap++){
            double now=approachSpeed(gap);
            check(now>=last&&now>=.85,"discontinuous approach");
            check(braking(gap,-3)==0&&braking(gap,.6)==0,"blocked reverse or gentle input");
            last=now;
        }
        for(double speed:new double[]{1.85,5.6,8.5*1.35}){
            double gap=160;
            for(int tick=0;tick<200&&gap>0;tick++)gap-=speed-braking(gap,speed);
            check(gap<=0&&gap>=-.86,"overshoot or stalled entry");
        }
        float roll=bank(0,0,1);
        check(roll<0,"strafe did not bank");
        for(int i=0;i<24;i++)roll=Math.round(bank(roll,0,0)*10)/10f;
        check(roll==0,"quantized bank drift");
        check(arrivalSeconds(72,0,0)==-1&&arrivalSeconds(72,-1,20)==-1,"stationary or receding");
        check(arrivalSeconds(72,.5,20)==8&&arrivalSeconds(72,640,36)==2,"radial speed or interpolation jump");
        var captions=new java.util.ArrayList<Caption>();
        check(captionRow(captions,10,90,110,82,138)==110,"first bearing");
        check(captionRow(captions,18,80,113,82,138)==127,"second bearing");
        check(captionRow(captions,310,80,110,82,138)==110,"opposite edge");
        check(captionRow(captions,10,88,110,110,110)==-1,"crowded edge");
        captions.clear();
        for(int n=0;n<8;n++){
            int y=captionRow(captions,225+n,80,171,82,239);
            check(y>=82&&y<=239,"dense orbital targets lost");
            for(int k=0;k<n;k++)check(Math.abs(y-captions.get(k).y())>=13,"overlapping markers");
        }
        System.out.println("PASS: landing hazards, "+checked+" real planet aprons, descent fallback and radial damping");
    }
}
