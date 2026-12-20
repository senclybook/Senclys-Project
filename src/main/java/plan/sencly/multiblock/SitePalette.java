package plan.sencly.multiblock;

import java.util.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;

/**
 * Five exchangeable roles fit in 15 bits. Zero means local stock may choose;
 * all other values index the server's own list, never a block ID from a packet.
 */
public record SitePalette(int code) {
    public static final SitePalette AUTO=new SitePalette(0);
    private static final List<Role> FLEX=List.of(Role.POWER_PORT,Role.HEAT_COIL,Role.DUCT,Role.INLET,Role.OUTLET);

    public SitePalette {
        if((code & ~0x7fff)!=0)throw new IllegalArgumentException("Invalid material selection");
    }
    public boolean automatic(){return code==0;}
    public String pinned(Slot slot) {
        if(code==0)return null;
        int index=FLEX.indexOf(slot.role());
        if(index<0)return null;
        int n=(code>>>(3*index))&7;
        if(n==0)return null;
        var allowed=slot.options();
        if(n>allowed.size()||allowed.size()<2)throw new IllegalArgumentException("Invalid "+slot.role()+" selection");
        return allowed.get(n-1);
    }
    public SitePalette choose(Slot slot,String id) {
        int index=FLEX.indexOf(slot.role());
        if(index<0||slot.options().size()<2)throw new IllegalArgumentException("Fixed role");
        int value=id==null?0:slot.options().indexOf(id)+1;
        if(id!=null&&value==0)throw new IllegalArgumentException(id);
        int shift=index*3;
        return new SitePalette((code&~(7<<shift))|(value<<shift));
    }
    public SitePalette cycle(Slot slot,String shown){
        var choices=slot.options();
        return choose(slot,choices.get((choices.indexOf(shown)+1)%choices.size()));
    }
    public boolean valid(MultiblockBlueprint bp,int tiers){
        if(automatic())return true;
        if(bp.version()!=MultiblockBlueprint.VERSION||tiers<1||tiers>bp.maxTiers())return false;
        int used=0;
        for(var slot:bp.slotsForTiers(tiers)){
            int index=FLEX.indexOf(slot.role());
            if(index<0)continue;
            int n=(code>>>(3*index))&7;
            if(n==0)continue;
            var options=slot.options();
            if(options.size()<2||n>options.size())return false;
            used|=n<<(3*index);
        }
        return used==code;
    }
    public static SitePalette pin(MultiblockBlueprint bp,int tiers,Map<Role,String> preferred){
        var palette=AUTO;
        for(var slot:bp.slotsForTiers(tiers)){
            if(!FLEX.contains(slot.role())||slot.options().size()<2)continue;
            String id=preferred.getOrDefault(slot.role(),slot.preferredBlockId());
            palette=palette.choose(slot,id);
        }
        return palette;
    }
    public static Slot variant(Slot slot,String id){
        return slot.preferredBlockId().equals(id)?slot:new Slot(slot.lx(),slot.ly(),slot.lz(),slot.role(),id);
    }
}
