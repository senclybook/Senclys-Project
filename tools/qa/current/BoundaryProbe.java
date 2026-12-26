package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.*;
import static plan.sencly.Fixture.*;
import static plan.sencly.LogisticsMath.Mode.*;
import static plan.sencly.multiblock.MultiblockBlueprint.PLANETARY_TOWER;

/** A ticket can wait for a genuinely unloaded chunk without pinning or recreating it. */
final class BoundaryProbe {
    private static final BlockPos REMOTE=new BlockPos(647,230,3);
    private final FreightProbe site;
    private FreightAddress address;
    private long id;
    private int ticks;
    private boolean reloaded;
    BoundaryProbe(FreightProbe site){
        this.site=site;
        var w=site.w;
        w.setChunkForced(40,0,true);w.getChunkAt(REMOTE);
    }
    boolean tick(){
        var w=site.w;var book=site.book;
        require(++ticks<2200,"remote delivery timeout");
        if(address==null){
            if(!w.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(REMOTE)))return false;
            var end=(LogisticsTower.TowerBE)TrialSite.draw(w,REMOTE,PLANETARY_TOWER,1,TEAM);
            end.energy=end.maxEnergy();
            end.bays.rules[1].set(1,DEMAND.ordinal(),3,16,0,16,"far","minecraft:raw_gold",false);
            end.setChanged();address=end.address();
            site.sender.bays.rules[1].set(1,SUPPLY.ordinal(),4,64,0,16,"far","minecraft:raw_gold",false);
            site.sender.setItem(1,new ItemStack(Items.RAW_GOLD,16));
            book.advertise(end);book.advertise(site.sender);
            return false;
        }
        if(id==0){
            if(book.count()==0)return false;
            id=book.list(TEAM).iterator().next();
            require(book.pending(address,1)==16,"not reserved");
            w.setChunkForced(40,0,false);
            return false;
        }
        var ticket=book.ticket(id);
        if(!reloaded){
            require(ticket!=null&&ticket.load.amount()==16&&site.sender.getItem(1).isEmpty(),"departed stock");
            if(ticket.delay!=FreightTicket.Delay.UNLOADED||w.hasChunkAt(REMOTE))return false;
            require(book.pending(address,1)==16,"unloaded reservation lost");
            w.setChunkForced(40,0,true);w.getChunkAt(REMOTE);
            reloaded=true;return false;
        }
        if(ticket!=null)return false;
        var end=(LogisticsTower.TowerBE)address.resolve(w.getServer());
        require(end!=null&&end.getItem(1).getCount()==16&&site.sender.droneCount()==1
                &&book.pending(address,1)==0&&book.count()==0,"failed to settle after chunk unload");
        w.setChunkForced(40,0,false);
        pass("Unloaded a distant station in flight, restored its reservation and settled exactly once");
        return true;
    }
}
