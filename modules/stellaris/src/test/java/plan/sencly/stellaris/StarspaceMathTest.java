package plan.sencly.stellaris;

import java.util.*;
import plan.sencly.SectorAtlas;
import plan.sencly.SectorAtlas.*;
import static plan.sencly.PlanetSurface.*;
import static plan.sencly.stellaris.StarspaceMath.*;

public final class StarspaceMathTest {
    static long seed;
    static void check(boolean ok,String issue){if(!ok)throw new AssertionError(seed+" "+issue);}
    private static void checkDrive(){
        check(CRUISE_MAX_SPEED==2.4 && PULSE_TICKS==12 && WARP_TICKS==40 && WAKE_TICKS==16,"drive staging");
        check(MIN_SPACE_Y==-360 && MAX_SPACE_Y==640 && FRICTION_SHELL==95,"flight envelope");
        check(interpolationSteps(0,3,false)==3 && interpolationSteps(65*65,3,false)==0,"local corrections");
        check(interpolationSteps(44*44,3,true)==2 && interpolationSteps(32768.0*32768,3,true)==0,"cruise vs warp");
        for (int request=1;request<=3;request++) for (int ticks=1;ticks<=5;ticks++) {
            double drift=pulseSpeed(true,true)*ticks;
            int steps=interpolationSteps(drift*drift,request,true);
            check(steps>=1 && steps<=4 && drift/steps<=34,"pulse camera discontinuity");
        }
        for(boolean gravity:List.of(false,true))for(boolean mod:List.of(false,true)){
            double top=pulseSpeed(gravity,mod);
            check(top>=14 && top<=22.000001 && gravityWellCap(0,top)==1.4,"engine tune");
            double last=gravityWellCap(-1,top);
            for(int step=0;step<=12010;step++){
                double gap=step/10.;
                double cap=gravityWellCap(gap,top);
                check(cap>=last && cap-last<.006,"non-monotone or abrupt gravity cap");
                check(braking(gap,-3,top)==0,"reverse thrust");
                last=cap;
            }
            check(Math.abs(last-top)<1e-7 && Math.abs(gravityWellCap(1200-.01,top)-top)<1e-7
                && gravityWellCap(.01,top)-1.4<1.e-6,"bounds of S curve");
        }
    }

    private static void checkSpace(SectorAtlas atlas,List<Body> bodies){
        check(SectorAtlas.SYSTEM_GAP==32768 && Math.abs(atlas.slot(0).orbit()-3200)<.001,"system scale");
        var belt=asteroidClusters(seed,bodies);
        check(belt.equals(asteroidClusters(seed,layout(new SectorAtlas(seed)))),"unstable orbits");
        var ids=new HashSet<Integer>();
        for(var cluster:belt){
            check(ids.add(cluster.index()) && cluster.index()>=3000,"duplicate or legacy placement");
            check(clearance(bodies,cluster.x(),cluster.y(),cluster.z())>=155,"unsafe asteroid belt");
            for(var other:belt)if(cluster.index()<other.index())
                check(Math.hypot(cluster.x()-other.x(),cluster.z()-other.z())>=54,"overlapping asteroid footprint");
        }
        for(var st:atlas.stars()){
            int sys=st.index();
            var local=visible(bodies,sys);
            var sun=local.getFirst();
            check(sun.star()&&sun.radius()>=135&&sun.radius()<=190,"stellar radius");
            long n=belt.stream().filter(c->systemOf(c.x())==sys).count();
            check(n>=24&&n<=32,"belt population");
            check(clearance(local,st.x()+DECK_X,DECK_Y,DECK_Z)>155,"deck safety");
            // Before the scale change these anchors were stamped into existing star_space chunks.
            // They can now lie in a different system, so compare against the complete atlas.
            check(clearance(bodies,sys*12288.0,114,-613)>155,"legacy deck "+sys);
            for(var w:derelicts(sys))check(clearance(local,w[0],w[1],w[2])>155,"wreck safety");
            for(int i=1;i<local.size();i++){
                Body b=local.get(i);
                check(b.y()>=-40 && b.y()<=340,"inclination");
                double orbit=Math.hypot(b.x()-sun.x(),b.z()-sun.z());
                check(orbit>=2099.999 && orbit<=(sys==0?11200.001:9600.001),"orbit band");
                if(sys==0&&b.gasGiant())check(orbit>=9799.999,"home giant orbit");
                for(int j=0;j<i;j++){
                    Body other=local.get(j);
                    check(other.distanceTo(b.x(),b.y(),b.z())>b.atmoRadius()+other.atmoRadius()+190,"shell collision");
                    check(Math.abs(orbit-Math.hypot(other.x()-sun.x(),other.z()-sun.z()))>
                        b.atmoRadius()+other.atmoRadius(),"orbits cross");
                }
                var start=orbitPoint(sun,b,0);
                var quarter=orbitPoint(sun,b,Math.PI/2);
                check(b.distanceTo(start.x(),start.y(),start.z())<1e-6,"planet off track");
                check(Math.abs(sun.distanceTo(quarter.x(),quarter.y(),quarter.z())-sun.distanceTo(b.x(),b.y(),b.z()))<1e-6,
                    "inclined orbit length");
                if (b.landable()) {
                    var pose=exitSpawnPos(bodies,b.dimensionId(),123,-4);
                    check(pose.y()<MAX_SPACE_Y && pose.yaw()==123 && pose.pitch()<0,"launch heading");
                    check(Math.abs(b.distanceTo(pose.x(),pose.y(),pose.z())-b.atmoRadius()-EXIT_CLEARANCE)<1e-6,"exit altitude");
                    check(clearance(bodies,pose.x(),pose.y(),pose.z())>47.999,"exit clearance");
                }
                if (sys==0 && (b.id().equals("first") || b.gasGiant())) {
                    var home=local.get(1);
                    double startFraction=(home.atmoRadius()+EXIT_CLEARANCE)/home.distanceTo(b.x(),b.y(),b.z());
                    int ticks=pulseTicks(local,b,home.x()+(b.x()-home.x())*startFraction,
                        home.y()+(b.y()-home.y())*startFraction,home.z()+(b.z()-home.z())*startFraction,
                        0,pulseSpeed(false,false),pulseThrust(false),PULSE_TICKS);
                    check(b.gasGiant()?ticks>=560 && ticks<=800:ticks>=240 && ticks<=520,"transfer time");
                    // Leaving along the tangent keeps a ship in the home gravity well for longer.
                    float yaw=(float)Math.toDegrees(Math.atan2(home.x()-b.x(),b.z()-home.z()));
                    var launch=exitSpawnPos(local,home.dimensionId(),yaw,0);
                    int fromOrbit=pulseTicks(local,b,launch.x(),launch.y(),launch.z(),0,
                        pulseSpeed(false,false),pulseThrust(false),PULSE_TICKS);
                    check(b.gasGiant()?fromOrbit>=560 && fromOrbit<=800:fromOrbit>=240 && fromOrbit<=520,
                        "tangential transfer time "+fromOrbit);
                    int upgraded=pulseTicks(local,b,launch.x(),launch.y(),launch.z(),0,
                        pulseSpeed(true,true),pulseThrust(true),PULSE_TICKS);
                    check(upgraded<fromOrbit && upgraded>240,"upgrade did not reduce travel time");
                }
            }
        }
    }
    public static void main(String[] args){
        for(int h=240;h<=2160;h++){
            int y=FlightInstruments.telemetryY(h,true);
            check(y>Math.clamp(h/6,46,72)+9&&y+33<=h/2-13,"beacon, controls or reticle overlap");
            check(FlightInstruments.telemetryY(h,false)==44,"Jade margin or space marker rows changed");
        }
        checkDrive();
        check(atmosphereFactor(100)==0&&atmosphereFactor(EXIT_ALTITUDE)==1,"fade");
        for(int y=100;y<=400;y++)check(atmosphereFactor(y)<=atmosphereFactor(y+1),"exit");
        var climates=EnumSet.noneOf(Landscape.class);
        var starClasses=EnumSet.noneOf(StarClass.class);
        var counts=new TreeSet<Integer>();
        for(int i=0;i<1024;i++){
            seed=i==0?0:SectorAtlas.mix(i*391339L);
            var atlas=new SectorAtlas(seed);
            var bodies=layout(atlas);
            checkSpace(atlas,bodies);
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
                check(exit.equals(exitSpawnPos(bodies,p.dimension(),SectorAtlas.dimension(1))),"legacy course forced heading");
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
        System.out.println("PASS: 1024 charts, all four belts, tangents, orbital separation and pulse trajectories");
        check(pulseThrust(true)>pulseThrust(false)&&PULSE_MAX_SPEED>CRUISE_MAX_SPEED,"upgrade");
    }
}
