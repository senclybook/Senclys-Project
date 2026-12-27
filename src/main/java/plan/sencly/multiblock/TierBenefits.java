package plan.sencly.multiblock;

import java.util.List;
import plan.sencly.multiblock.MultiblockBlueprint.*;

/** The same stage numbers drive the controller, projection and offline accounting checks. */
public final class TierBenefits {
    private TierBenefits(){}
    public static int lanes(int tier){return Math.clamp(tier,1,4);}
    public static int saving(int tier){return (lanes(tier)-1)*8;}
    public static int cost(int rate,int tier){
        if(rate<0)throw new IllegalArgumentException("Negative FE");
        return (int)Math.ceilDiv((long)rate*(100-saving(tier)),100L);
    }

    /** A partially paid order keeps its quoted price across an expansion and save/reload.
     * A different recipe price still triggers the machine's existing invalidation checks. */
    public static int workCost(int rate,int tier,int quoted){
        if(quoted>0)for(int i=1;i<=4;i++)if(quoted==cost(rate,i))return quoted;
        return cost(rate,tier);
    }

    // Work cells flank the two front corners. They never occupy a pipe face or a landing pad.
    public static final List<Pos> FREIGHT_SOCKETS=List.of(new Pos(-5,0,0),new Pos(5,0,0));
    public static int freightCells(Pos origin,Facing facing,BlockProbe blocks){
        int cells=0;
        for(var slot:FREIGHT_SOCKETS){
            var at=facing.toWorld(origin,slot.x(),slot.y(),slot.z());
            if(Role.WORK_CELL.material.equals(blocks.blockAt(at)))cells++;
        }
        return cells;
    }
    public static int freightInput(int base,int tier,int cells){
        return base*Math.clamp(tier,1,3)+base/4*Math.clamp(cells,0,2);
    }
}
