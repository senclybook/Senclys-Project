import java.util.*;
import plan.sencly.multiblock.MultiblockBlueprint;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
class Export {
    public static void main(String[] args) {
        for (var bp : MultiblockBlueprint.ALL) for(int count=1;count<=bp.maxTiers();count++){
            var cells = bp.slotsForTiers(count);
            System.err.println(bp.path()+"  "+bp.dimensions(count)+"  "+cells.stream().filter(s->s.solid()).count());
            for (var s : cells) if(s.solid()) System.out.println(bp.path()+" "+count+" "+s.lx()+" "+(s.ly()+1)+" "+s.lz()+" "+s.role().name()+" "+s.preferredBlockId());
        }
    }
}
