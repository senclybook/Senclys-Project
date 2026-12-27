package plan.sencly.stellaris;

import java.util.*;
import plan.sencly.SectorAtlas;
import plan.sencly.SectorAtlas.*;
import static plan.sencly.PlanetSurface.*;
import static plan.sencly.stellaris.StarspaceMath.*;

public final class StarspaceMathTest {
    static long seed;
    static void check(boolean ok,String issue){if(!ok)throw new AssertionError(seed+" "+issue);}
    public static void main(String[] args){
        for(int h=240;h<=2160;h++){
            int y=FlightInstruments.telemetryY(h,true);
            check(y>Math.clamp(h/6,46,72)+9&&y+33<=h/2-13,"beacon, controls or reticle overlap");
            check(FlightInstruments.telemetryY(h,false)==44,"Jade margin or space marker rows changed");
        }
        check(atmosphereFactor(100)==0&&atmosphereFactor(EXIT_ALTITUDE)==1,"fade");
        for(int y=100;y<=400;y++)check(atmosphereFactor(y)<=atmosphereFactor(y+1),"exit");
        var climates=EnumSet.noneOf(Landscape.class);
        var starClasses=EnumSet.noneOf(StarClass.class);
        var counts=new TreeSet<Integer>();
        for(int i=0;i<1024;i++){
            seed=i==0?0:SectorAtlas.mix(i*391339L);
            var atlas=new SectorAtlas(seed);
            var bodies=layout(atlas);
            check(bodies.equals(layout(new SectorAtlas(seed))),"unstable coordinates");
            check(atlas.stars().size()==SectorAtlas.SYSTEMS
                &&bodies.size()==atlas.planets().size()+atlas.stars().size()+atlas.gasGiants().size(),"active routes");
            check(SectorAtlas.cruiseCost(atlas.slot(0),new SectorAtlas(seed).slot(0))==0,"reloaded position");
            check(atlas.slot(0).home()&&!atlas.slot(0).titanium()&&atlas.slot(1).minerals().contains(Vein.TITANIUM),"bootstrap ore");
            check(atlas.active(1)&&atlas.active(2)&&atlas.active(5)&&atlas.active(6)&&atlas.active(9)&&atlas.active(10)&&atlas.active(12)&&atlas.active(13),"mandatory routes");
            check(!atlas.gasGiants().isEmpty(),"at least one gas giant");
            check(atlas.planets().stream().anyMatch(p->p.system()>=1&&p.minerals().contains(Vein.PRISM)),"outer prism guarantee");
            for(var st:atlas.stars()){
                check(st.luminosity()>=st.starClass().minLum&&st.luminosity()<=st.starClass().maxLum,"star luminosity bounds");
                if(st.index()>=1)starClasses.add(st.starClass());
            }
            counts.add(atlas.planets().size());
            check(reentryTarget(bodies,DECK_X,DECK_Y,DECK_Z).isEmpty(),"legacy dock");
            for(int k=0;k<=SectorAtlas.SLOTS;k++){
                Planet p=atlas.slot(k);
                check(SectorAtlas.slot(p.dimension())==k,"dimension");
                check(atlas.active(k)==findByDimension(bodies,p.dimension()).isPresent(),"hidden body");
                if(!atlas.active(k))continue;
                var body=findByDimension(bodies,p.dimension()).orElseThrow();
                var system=visible(bodies,p.system());
                check(system.contains(body)&&!visible(bodies,(p.system()+1)%SectorAtlas.SYSTEMS).contains(body),"foreign system");
                check(atlas.system(SectorAtlas.SPACE,p.x())==p.system(),"space system");
                check(reentryTarget(bodies,p.x(),p.y(),p.z()).orElseThrow().equals(body),"entry shell");
                check(p.surfaceLight()>=120&&p.surfaceLight()<=2400,"ambient light");
                var exit=exitSpawnPos(bodies,p.dimension());
                check(reentryTarget(bodies,exit.x(),exit.y(),exit.z()).isEmpty(),"immediate reentry");
                check(targetUnderReticle(system,exit.x(),exit.y(),exit.z(),p.x()-exit.x(),
                        p.y()-exit.y(),p.z()-exit.z(),.01).orElseThrow().equals(body),"reticle");
                for(var q:atlas.planets()){
                    if(q.slot()==k)continue;
                    check(q.distance(p)>q.entryRadius()+p.entryRadius()+100,"overlap");
                    check(SectorAtlas.cruiseCost(p,q)==SectorAtlas.cruiseCost(q,p),"asymmetric cruise");
                }
                if(p.home())continue;
                climates.add(p.landscape());
                if(p.system()==0)check(!p.minerals().contains(Vein.PRISM),"no home prism");
                for(int n=0;n<p.minerals().size();n++){
                    var mark=near(p,n);
                    check(vein(p,mark.x(),mark.z())==p.minerals().get(n),"unavailable local deposit");
                    check(height(p,mark.x(),mark.z())>SEA,"submerged reserve");
                }
                for(int x=LANDING_X-6;x<=LANDING_X+6;x++)for(int z=LANDING_Z-6;z<=LANDING_Z+6;z++)
                    check(height(p,x,z)==LANDING_Y&&vein(p,x,z)==null,"landing pad");
            }
            var clusters=asteroidClusters(seed,bodies);
            check(clusters.size()>=8&&clusters.equals(asteroidClusters(seed,bodies)),"belt");
            for(var cluster:clusters)for(var b:bodies)
                check(b.distanceTo(cluster.x(),cluster.y(),cluster.z())>=b.atmoRadius()+90,"unsafe asteroid");
        }
        check(counts.equals(Set.of(9,10,11,12,13,14,15))&&climates.size()==6&&starClasses.size()==StarClass.values().length,"planet & star variety");
        check(pulseThrust(true)>pulseThrust(false)&&PULSE_MAX_SPEED>CRUISE_MAX_SPEED,"upgrade");
    }
}
