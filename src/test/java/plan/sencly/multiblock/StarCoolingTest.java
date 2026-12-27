package plan.sencly.multiblock;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.StarCooling.*;

public final class StarCoolingTest {
    private static void check(boolean ok,String hint){
        if(!ok)throw new AssertionError(hint);
    }
    public static void main(String[] args){
        var origin=new Pos(-17,73,31);
        check(generation(Integer.MAX_VALUE)==224000&&generation(-1)==192000,"rate clamp");
        for(var facing:Facing.values()){
            var world=new HashMap<Pos,String>();
            for(var s:ARTIFICIAL_STAR.slotsForTiers(1))world.put(s.place(origin,facing),s.preferredBlockId());
            var left=facing.toWorld(origin,-5,0,4);
            var right=facing.toWorld(origin,5,0,4);
            check(!world.containsKey(left)&&!world.containsKey(right),"optional loops overlap shell");
            var reads=new HashSet<Pos>();
            BlockProbe probe=p->{
                check(reads.add(p),"duplicate probe");
                return world.getOrDefault(p,"minecraft:air");
            };
            world.put(facing.toWorld(origin,5,1,4),Role.CHILLER.material);
            for(int mask:new int[]{0,1,3,2,0}){
                reads.clear();
                world.put(left,(mask&1)==0?"sencly:pipe_rack":"sencly:cooling_loop");
                world.put(right,(mask&2)==0?"minecraft:barrier":"sencly:cooling_loop");
                int loops=count(origin,facing,probe);
                check(reads.equals(Set.of(left,right)),"unexpected reads");
                check(loops==Integer.bitCount(mask),"wrong optional sockets");
                check(generation(loops)==192000+16000*Integer.bitCount(mask),"wrong generation");
            }
        }
        System.out.println("PASS: artificial star cooling, all facings, removal, missing chunk marker and cap");
    }
}
