package plan.sencly.multiblock;

import java.util.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;

/** Build-time adapter. The runtime jar has no linkage to the optional anchored() method. */
public final class ExportSites {
    public static void main(String[] args){
        int layouts=0;
        for (var bp:List.of(CHEMICAL_TOWER,ORBITAL_LINE,INDUCTION_FURNACE,LITHOGRAPHY_ARRAY,INTERSTELLAR_TOWER)){
            for(int n=2;n<=bp.maxTiers();n++){
                int count=bp==CHEMICAL_TOWER||bp==ORBITAL_LINE?n:1;
                for(int anchor=1;anchor<=count;anchor++){
                    var design=bp.anchored(anchor);
                    if(design.anchor()!=anchor)throw new AssertionError(bp.path()+" "+anchor);
                    layouts++;
                    var occupied=new HashSet<Pos>();
                    for(var s:design.slotsForTiers(n)){
                        if(!s.solid())continue;
                        if(!occupied.add(s.local()))throw new AssertionError("duplicate "+s);
                        System.out.println(bp.path()+"\t"+n+"\t"+anchor+"\t"+s.lx()+"\t"+s.ly()+"\t"
                                +s.lz()+"\t"+s.role().name()+"\t"+s.preferredBlockId());
                    }
                }
            }
        }
        if(layouts!=24)throw new AssertionError("Unexpected layout revision "+layouts);
    }
}
