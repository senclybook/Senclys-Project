package plan.sencly;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import plan.sencly.research.Research;

/** All dimensions submit during block ticks. A single server phase divides each stellar ring once. */
final class OrbitDispatch{
    private record Intake(ServerLevel world,OrbitalUnit unit,DysonMath.Path path,int request){}
    private final Map<DysonLedger.Ring,Map<OrbitalUnit,Intake>> incoming=new IdentityHashMap<>();
    private long settled=Long.MIN_VALUE;
    void submit(ServerLevel world,DysonLedger.Ring ring,OrbitalUnit unit){
        var body=WorldAtlas.planet(world).orElse(null);
        boolean space=world.dimension().location().toString().equals(SectorAtlas.SPACE);
        double sun=space?1:Math.cos(world.getSunAngle(1));
        boolean relay=Research.isTeamUnlocked(world,unit.ownerTeam,"remote_power");
        var path=DysonMath.optics(unit.skyClear,sun,body==null?900:body.orbit(),body==null?0:body.atmosphere(),
                unit.continuity,unit.lens(),relay,world.isRaining(),world.isThundering());
        unit.path=path;
        int request=path.request(DysonMath.RECEIVER_CAPACITY-unit.energy);
        if(request<=0){unit.stopped();return;}
        incoming.computeIfAbsent(ring,k->new LinkedHashMap<>()).put(unit,new Intake(world,unit,path,request));
    }
    void settle(OrbitData store,long tick){
        if(settled==tick)return;
        settled=tick;
        for(var group:incoming.entrySet()){
            var ring=group.getKey();
            var requests=group.getValue().values();
            var ask=new int[requests.size()];int i=0;
            for(var row:requests)ask[i++]=row.request;
            int[] share=DysonMath.split(ring.power(),ask,tick);
            int total=0;i=0;
            for(var row:requests){
                if(row.unit.project(row.world,store,false)!=ring){i++;continue;}
                total+=row.unit.credit(row.world,ring,row.path,share[i++],ask.length);
            }
            if(total>0&&!ring.nodes.isEmpty()){ring.used();store.setDirty();}
        }
        incoming.clear();
    }
}
