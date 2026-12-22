package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import plan.sencly.research.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockHost.*;

/** Exercise the same construction transaction and FTB permissions as an equipped survival player. */
@EventBusSubscriber(modid="sencly")
public final class SiteProbe {
    private static BlockPos denied;
    private static boolean hit;
    private static ServerPlayer builder;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    @SubscribeEvent public static void denyLast(BlockEvent.EntityPlaceEvent event){
        if(denied!=null&&builder==event.getEntity()&&denied.equals(event.getPos())){
            event.setCanceled(true);hit=true;
        }
    }
    public static void verifyGate(ServerPlayer player,BlockPos point,MultiblockHost emptyLab){
        var req=new Construction.Options(VERSION,1,Facing.NORTH,0,true);
        var q=Construction.survey(player,point,emptyLab,req);
        check(!player.isCreative()&&!q.buildable()&&q.fault().equals("locked")&&!q.gate().isEmpty(),
            "missing research not enforced "+q.fault()+" "+q.gate());
    }
    public static Map<Role,String> option(){
        return Map.of(Role.POWER_PORT,"sencly:plant_power_inlet",Role.DUCT,"sencly:silencer");
    }
    public static Map<String,Integer> bill(){
        Map<String,Integer> stock=new LinkedHashMap<>();
        for(var slot:CHEMICAL_TOWER.slotsForTiers(3))if(slot.material())
            stock.merge(option().getOrDefault(slot.role(),slot.preferredBlockId()),1,Integer::sum);
        return stock;
    }
    private static void stock(ServerPlayer player,Map<String,Integer> requested){
        var inv=player.getInventory();
        inv.clearContent();
        inv.selected=0;
        inv.setItem(0,new ItemStack(MultiblockBlocks.PROJECTOR.get()));
        for(var entry:requested.entrySet()){
            var id=BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(entry.getKey())).orElseThrow();
            int n=entry.getValue();
            if(n==0)continue;
            check(inv.add(new ItemStack(id,n))&&inv.countItem(id)==n,"stock "+entry);
        }
        inv.setChanged();player.inventoryMenu.broadcastChanges();
    }
    private static void nothingPlaced(ServerPlayer player,Construction.Quote q){
        var level=player.serverLevel();
        for(var line:q.plan().changes())check(level.getBlockState(toBlockPos(line.pos())).isAir(),"partial build "+line);
        check(!level.captureBlockSnapshots&&!level.restoringBlockSnapshots&&level.capturedBlockSnapshots.isEmpty(),"dirty snapshot");
        check(q.supply().current(),"inventory changed");
    }
    public static void survey(ServerPlayer player,BlockPos point,MultiblockHost host){
        var choice=SitePalette.pin(CHEMICAL_TOWER,3,option());
        var request=new Construction.Options(VERSION,3,Facing.NORTH,0,true,choice);
        var cost=bill();var last=new LinkedHashMap<>(cost);
        last.merge("sencly:silencer",-1,Integer::sum);
        stock(player,last);
        var shortOne=Construction.survey(player,point,host,request);
        check(shortOne.plan().shortage().equals(Map.of("sencly:silencer",1))&&!shortOne.buildable(),
            "shortage "+shortOne.plan().shortage()+" "+shortOne.fault());
        check(!Construction.commit(player,point,host,shortOne),"short build accepted");
        nothingPlaced(player,shortOne);
        stock(player,cost);
        var quote=Construction.survey(player,point,host,request);
        check(quote.buildable()&&quote.plan().required().equals(cost),"quote "+quote.fault()+" "+quote.gate());
        stock(player,last);
        check(!Construction.commit(player,point,host,quote),"stale stock accepted");
        nothingPlaced(player,shortOne);
        stock(player,cost);
        builder=player;
        denied=toBlockPos(quote.plan().changes().getLast().pos());
        hit=false;
        try{
            check(!Construction.commit(player,point,host,quote),"ignored protection");
            check(hit,"did not consult last placement event");
        }finally{denied=null;builder=null;}
        nothingPlaced(player,quote);
        MultiblockNet.inspect(player,point,host,true);
    }
    public static boolean complete(ServerPlayer p,MultiblockHost host){
        var site=host.checkAndUpdate(p.serverLevel());
        if(!site.formed())return false;
        check(site.tiers()==3,"incorrect height");
        check(site.energyHatches().size()==1&&blockIdAt(p.serverLevel(),toBlockPos(site.energyHatches().getFirst()))
                .equals("sencly:plant_power_inlet"),"JEI pin not applied");
        for(var key:bill().keySet())check(p.getInventory().countItem(BuiltInRegistries.ITEM.get(ResourceLocation.parse(key)))==0,
                "unexpected stock "+key);
        check(!site.fluidHatches().isEmpty()&&!site.itemHatches().isEmpty(),"lost hatch");
        return true;
    }
}
