package plan.sencly;

import java.util.*;

public final class DispatchProofTest {
    public static void main(String[] args){
        var proof=DispatchProof.read("tech.energy+delivery+defense|field_supply");
        for(int mask=0;mask<16;mask++){
            var events=new HashSet<String>();
            if((mask&1)>0)events.add("delivery");
            if((mask&2)>0)events.add("defense");
            if((mask&4)>0)events.add("field_supply");
            var tech=(mask&8)>0?Set.of("energy"):Set.<String>of();
            if(proof.complete(events::contains,tech::contains)!=((mask&9)==9&&(mask&6)!=0))throw new AssertionError(mask);
        }
        for(String malformed:List.of("","a++b","tech.","unlocked|","typo!"," x","A","a".repeat(257)))
            if(DispatchProof.read(malformed).complete(x->true,x->true))throw new AssertionError(malformed);
        if(DispatchProof.read("tech.energy").complete("tech.energy"::equals,k->false))throw new AssertionError();
    }
}
