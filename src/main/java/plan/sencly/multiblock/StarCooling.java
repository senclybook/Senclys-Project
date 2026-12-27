package plan.sencly.multiblock;

import java.util.List;
import plan.sencly.multiblock.MultiblockBlueprint.*;

/** Optional cooling loops sit outside the shell. Neither one is part of the formation bill. */
public final class StarCooling {
    private StarCooling(){}
    public static final int BASE=192_000, PER_LOOP=16_000;
    public static final List<Pos> SOCKETS=List.of(new Pos(-5,0,4),new Pos(5,0,4));

    public static int count(Pos origin,Facing facing,BlockProbe blocks){
        int loops=0;
        for(var slot:SOCKETS){
            var at=facing.toWorld(origin,slot.x(),slot.y(),slot.z());
            if(Role.CHILLER.material.equals(blocks.blockAt(at)))loops++;
        }
        return loops;
    }

    public static int generation(int loops){
        return BASE+PER_LOOP*Math.clamp(loops,0,SOCKETS.size());
    }
}
