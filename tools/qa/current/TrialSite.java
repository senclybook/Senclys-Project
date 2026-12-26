package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.multiblock.MultiblockHost;
import static plan.sencly.Fixture.*;
import static plan.sencly.multiblock.MultiblockHost.*;

final class TrialSite {
    private TrialSite(){}
    static Pos world(BlockPos origin,Slot slot){return slot.place(toPos(origin),Facing.NORTH);}
    static BlockEntity draw(ServerLevel level,BlockPos pos,MultiblockBlueprint bp,int count,UUID team){
        for(var slot:bp.slotsForTiers(count)){
            if(!slot.solid())continue;
            var point=toBlockPos(world(pos,slot));
            require(level.getBlockState(point).isAir(),bp.path()+" QA collision at "+point);
            place(level,point,slot.preferredBlockId());
        }
        var controller=entity(level,pos);
        var host=(MultiblockHost)controller;
        var tag=saved(level,pos);
        tag.putUUID("Team",team);tag.putUUID("OwnerTeam",team);
        tag.putUUID("ResearchTeam",team);
        restore(level,pos,tag);
        stamp(host,MultiblockBlueprint.VERSION);
        require(team.equals(host.factoryTeam()),"ownership "+bp.id());
        var check=host.checkAndUpdate(level);
        require(check.formed()&&check.tiers()==count,bp.path()+" tier "+count+" "+check.mismatches().stream().limit(3).toList());
        return controller;
    }
}
