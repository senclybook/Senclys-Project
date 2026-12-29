package plan.sencly.stellaris;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import plan.sencly.*;
import plan.sencly.research.Research;

/** Coordinate choice always comes from this ship's own beacons and the active server chart. */
final class FlightRoute {
    private final StarshipEntity ship;
    private int nextWarning;
    private int nextSurvey;
    private ServerLevel failedLanding;
    FlightRoute(StarshipEntity ship){this.ship=ship;}
    void warn(ServerPlayer p,String id,Object... args){
        if(ship.tickCount<nextWarning)return;
        nextWarning=ship.tickCount+60;
        FlightChart.tell(p,id,args);
    }
    void depart(ServerLevel from,ServerPlayer pilot){
        var origin=from.dimension().location();
        String dim=origin.toString();
        boolean emergency=!pilot.isCreative()&&!Stellaris.canDepart(pilot);
        if(emergency&&!Stellaris.canEvacuateToSpace(origin,StarshipEntity.STAR_SPACE_KEY.location())){
            ship.setDeltaMovement(0,-.45,0);warn(pilot,"need_flight");return;
        }
        var space=pilot.server.getLevel(StarshipEntity.STAR_SPACE_KEY);
        if(space==null){warn(pilot,"unavailable");return;}
        var bodies=StarshipNet.serverBodies(pilot.server);
        var atlas=WorldAtlas.get(pilot.server);
        if(atlas==null||bodies.isEmpty()){ship.setDeltaMovement(0,-.4,0);warn(pilot,"invalid");return;}
        var here=atlas.find(dim);
        boolean known=here.isPresent();
        boolean home=from.dimension()==Level.OVERWORLD;
        int cost=home&&!pilot.isCreative()?200:0;
        if(ship.getFuel()<cost){
            ship.setDeltaMovement(0,-.5,0);warn(pilot,"low_tank",cost);return;
        }
        int savedCourse=pilot.getPersistentData().contains("SenclyCourse")
            ?pilot.getPersistentData().getInt("SenclyCourse"):-1;
        boolean sameExoplanet=!emergency&&known&&!home
            &&(!atlas.active(savedCourse)||savedCourse==here.get().slot());
        int slot;
        if(emergency||!known){
            slot=0;
        }else if(sameExoplanet){
            int curSlot=here.get().slot(),curSys=here.get().system();
            slot=atlas.planets().stream()
                .filter(p->p.system()==curSys&&p.slot()!=curSlot&&FlightChart.exists(pilot,p))
                .mapToInt(SectorAtlas.Planet::slot)
                .findFirst()
                .orElse(0);
        }else{
            slot=FlightChart.target(pilot,atlas);
        }
        var destination=atlas.slot(slot);
        if(slot>0&&!FlightChart.exists(pilot,destination)){warn(pilot,"unavailable");return;}
        if(destination.system()>=1&&!pilot.isCreative()&&!Research.isUnlocked(pilot,Stellaris.TECH_GRAVITY)){
            warn(pilot,"warp_locked");return;
        }
        var spawn=StarspaceMath.exitSpawnPos(bodies,dim,ship.getYRot(),ship.getXRot());
        double[] old=known?ship.returnCoords.putIfAbsent(dim,new double[]{ship.getX(),ship.getZ()}):null;
        boolean left=false;
        try{
            left=ship.transferWithPilot(pilot,space,new Vec3(spawn.x(),spawn.y(),spawn.z()),
                spawn.yaw(),spawn.pitch(),ship.getFuel()-cost,0);
        }finally{
            if(known&&!left){
                if(old==null)ship.returnCoords.remove(dim);else ship.returnCoords.put(dim,old);
            }
        }
        if(left&&!sameExoplanet)FlightChart.active(pilot,slot);
        if(left)FlightChart.tell(pilot,!known||emergency?"evacuated":"launched",destination.code());
    }
    boolean recover(ServerPlayer pilot){
        if(pilot.getVehicle()!=ship||ship.getFirstPassenger()!=pilot||!(ship.level() instanceof ServerLevel from)
                ||!(ship.isInStarSpace()||Stellaris.canEvacuateToSpace(from.dimension().location(),StarshipEntity.STAR_SPACE_KEY.location())))
            return false;
        boolean legacy=Stellaris.EXTERNAL_MOD_ID.equals(from.dimension().location().getNamespace());
        boolean invalid=GalaxyData.usableFlightSeed(pilot.server).isEmpty();
        boolean far=WorldAtlas.system(from,ship.getX())>=1;
        boolean stranded=ship.getFuel()<220||far&&pilot.getInventory().countItem(Sencly.WARPER.get())==0;
        if(!legacy&&!invalid&&!stranded&&!pilot.isCreative())return false;
        var home=pilot.server.overworld();
        int before=ship.hold.integrity;
        boolean done=false;
        try{
            if(!legacy&&!invalid&&!pilot.isCreative()){ship.hold.integrity=Math.max(1,before-25);ship.syncHoldState();}
            done=descend(pilot,home,18);
            if(done&&pilot.getVehicle() instanceof StarshipEntity arrived)arrived.hold.cancelReceipt();
        }finally{if(!done){ship.hold.integrity=before;ship.syncHoldState();}}
        return done;
    }
    void spaceTick(ServerLevel space,ServerPlayer pilot){
        var bodies=StarshipNet.serverBodies(pilot.server);
        if(bodies.isEmpty()){warn(pilot,"invalid");return;}
        for(var body:bodies){
            if (!body.star() && !body.gasGiant()) continue;
            // A giant's deployRadius is a working orbit, not its cloud surface.
            double limit = body.star() ? body.atmoRadius() : body.radius() + 12;
            if (body.distanceTo(ship.getX(), ship.getY(), ship.getZ()) >= limit) continue;
            repel(body,2.2);
            if (body.star()) warn(pilot,"corona");
            return;
        }
        if(ship.tickCount%4==0)SpaceSites.nearby(space,ship,bodies);
        var target=StarspaceMath.reentryTarget(bodies,ship.getX(),ship.getY(),ship.getZ()).orElse(null);
        if(target==null)return;
        int slot=SectorAtlas.slot(target.dimensionId());
        if(slot>0&&!pilot.isCreative()){
            if(!Stellaris.canDepart(pilot)){repel(target,1.6);warn(pilot,"need_flight");return;}
            if(slot>=5&&!Research.isUnlocked(pilot,Stellaris.TECH_GRAVITY)){
                repel(target,1.6);warn(pilot,"warp_locked");return;
            }
        }
        var dest=pilot.server.getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(target.dimensionId())));
        if(dest==null){warn(pilot,"unavailable");repel(target,1.6);return;}
        if(descend(pilot,dest,16))FlightChart.tell(pilot,"enter",target.label());
        else if(pilot.getVehicle()==ship)repel(target,1.6);
    }
    private boolean descend(ServerPlayer pilot,ServerLevel dest,float pitch){
        if(dest==failedLanding&&ship.tickCount<nextSurvey)return false;
        var saved=ship.returnCoords.get(dest.dimension().location().toString());
        var pad=dest.dimension()==Level.OVERWORLD?dest.getSharedSpawnPos()
            :new BlockPos(PlanetSurface.LANDING_X,PlanetSurface.LANDING_Y,PlanetSurface.LANDING_Z);
        var preferred=saved==null?pad:BlockPos.containing(saved[0],0,saved[1]);
        var site=landing(dest,preferred);
        if(site==null&&(preferred.getX()!=pad.getX()||preferred.getZ()!=pad.getZ()))site=landing(dest,pad);
        if(site==null){
            failedLanding=dest;
            nextSurvey=ship.tickCount+60;
            if(ship.tickCount>=nextWarning){
                nextWarning=ship.tickCount+60;
                pilot.sendSystemMessage(NavText.text("unsafe"));
            }
            return false;
        }
        failedLanding=null;
        return ship.transferWithPilot(pilot,dest,new Vec3(site.x()+.5,StarspaceMath.REENTRY_ALTITUDE,site.z()+.5),
            ship.getYRot(),pitch,ship.getFuel(),90);
    }
    LandingSurvey.Site landing(ServerLevel dest,BlockPos pad){
        if(!dest.getWorldBorder().isWithinBounds(pad))return null;
        // Prime the requested footprint (at most four chunks). Prefer already loaded alternatives.
        for(int x=(pad.getX()-4)>>4;x<=((pad.getX()+4)>>4);x++)
            for(int z=(pad.getZ()-4)>>4;z<=((pad.getZ()+4)>>4);z++)dest.getChunk(x,z);
        var result=scan(dest,pad);
        if(result!=null)return result;
        // The generated pad is centered in a single chunk. With a blocked center no 9x9 area fits
        // inside that chunk. Open at most one adjoining chunk, without retaining a forced ticket.
        int step=(pad.getX()&15)<8?16:-16;
        int zStep=(pad.getZ()&15)<8?16:-16;
        for(int[] d:new int[][]{{step,0},{-step,0},{0,zStep},{0,-zStep}}){
            var side=pad.offset(d[0],0,d[1]);
            if(!dest.getWorldBorder().isWithinBounds(side)||dest.hasChunkAt(side))continue;
            dest.getChunkAt(side);
            var hit=scan(dest,pad);
            if(hit!=null)return hit;
        }
        return null;
    }
    private LandingSurvey.Site scan(ServerLevel dest,BlockPos pad){
        return LandingSurvey.find(pad.getX(),pad.getZ(),(x,z)->PlanetStructures.landingFloor(dest,x,z),
            site->ship.clearDescent(dest,site));
    }
    private void repel(StarspaceMath.Body target,double amount){
        var dir=ship.position().subtract(target.x(),target.y(),target.z());
        ship.setDeltaMovement(dir.lengthSqr()<1.e-4?new Vec3(0,0,amount):dir.normalize().scale(amount));
    }
    Vec3 approachLimit(ServerPlayer p,Vec3 motion){
        if(p.isCreative())return motion;
        int cur=StarspaceMath.systemOf(ship.getX());
        int next=StarspaceMath.systemOf(ship.getX()+motion.x);
        if(cur==next)return motion;
        warn(p,"boundary");
        return new Vec3(next>cur?-1.5:1.5,motion.y*.25,motion.z*.25);
    }
}
