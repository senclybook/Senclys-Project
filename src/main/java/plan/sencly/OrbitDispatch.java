package plan.sencly;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import plan.sencly.research.Research;

/** All dimensions submit during block ticks. A single server phase divides each stellar ring once. */
final class OrbitDispatch{
    private record Intake(ServerLevel world,BlockEntity unit,DysonMath.Path path,int request){}
    private final Map<DysonLedger.Ring,Map<BlockEntity,Intake>> incoming=new IdentityHashMap<>();
    private long settled=Long.MIN_VALUE;
    void submit(ServerLevel world,DysonLedger.Ring ring,OrbitalUnit unit){
        var body=WorldAtlas.planet(world).orElse(null);
        boolean space=world.dimension().location().toString().equals(SectorAtlas.SPACE);
        double sun=space?1:Math.cos(world.getSunAngle(1));
        boolean relay=Research.isTeamUnlocked(world,unit.ownerTeam,"remote_power");
        var path=DysonMath.optics(unit.skyClear,sun,body==null?900:body.orbit(),body==null?0:body.atmosphere(),
                unit.continuity,unit.lens(),relay,world.isRaining(),world.isThundering());
        unit.path=path;
        int request=path.request(unit.receiverRoom(world));
        if(request<=0){unit.stopped();return;}
        incoming.computeIfAbsent(ring,k->new LinkedHashMap<>()).put(unit,new Intake(world,unit,path,request));
    }
    void submit(ServerLevel world,DysonLedger.Ring ring,SpaceElevator lift,int request){
        if(request>0)incoming.computeIfAbsent(ring,k->new LinkedHashMap<>()).put(lift,new Intake(world,lift,null,request));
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
                int watts=share[i++];
                if(row.unit instanceof SpaceElevator lift)total+=lift.credit(row.world,store,ring,watts);
                else if(row.unit instanceof OrbitalUnit receiver && receiver.project(row.world,store,false)==ring)
                    total+=receiver.credit(row.world,ring,row.path,watts,ask.length);
            }
            if(total>0&&!ring.nodes.isEmpty()){ring.used();store.setDirty();}
        }
        incoming.clear();
    }
}
