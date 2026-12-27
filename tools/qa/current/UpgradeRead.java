package plan.sencly;

import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import plan.sencly.multiblock.*;
import plan.sencly.research.Research;
import static plan.sencly.Fixture.*;
import static plan.sencly.LogisticsTower.*;

@EventBusSubscriber(modid="sencly")
public final class UpgradeRead {
    @SubscribeEvent public static void start(ServerStartedEvent event){
        if(!Set.of("upgrade","reopen").contains(PHASE))return;
        var server=event.getServer();
        try{
            guard(server);
            var world=server.overworld();
            for(int k=-2;k<=4;k++)for(int m=-2;m<=4;m++)world.getChunk(k,m);
            inventory(world);
            pass("All old registered stacks, nested cargo, player inventory, filters, assembly plan and three port states");
            buildings(world);
            pass("10 legacy shapes, nine saved owners and one explicit receiver recovery, damaged and future structures do not self-build");
            operating(world);
            pass("Progress refunded once, item and output positions, energy, policies and cargo retained");
            require(Research.isTeamUnlocked(world,TEAM,"dyson_swarm"),"lost team research");
            require(Research.isTeamUnlocked(world,TEAM,"recovery"),"specialization prerequisite");
            require(!Research.isTeamUnlocked(world,OTHER,"energy"),"team isolation");
            verifyOrbit(world);
            pass("Whole research import, team segregation and exactly one legacy adoption");
            finish(server,null);
        }catch(Throwable t){finish(server,t);}
    }
    static void item(ItemStack got,String name,int count){
        var id=LegacyNames.canonical(name);
        String actual=BuiltInRegistries.ITEM.getKey(got.getItem()).toString();
        require(actual.equals("sencly:"+id)&&got.getCount()==count,name+" -> "+id+" x"+count+", got "+got);
    }
    static void inventory(ServerLevel w)throws Exception{
        var names=aliases();
        var dir=w.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR);
        var file=dir.resolve(PILOT+".dat");
        CompoundTag data=NbtIo.readCompressed(file,NbtAccounter.create(4_194_304));
        var player=player(w);
        player.getInventory().load(data.getList("Inventory",Tag.TAG_COMPOUND));
        for(int k=0;k<2;k++){
            var chest=(Warehouse.Stock)entity(w,storage(k));
            require(chest.getContainerSize()==54,"warehouse retained both banks");
            for(int i=0;i<27;i++){
                int j=k*27+i;var name=names.get(j);
                item(chest.getItem(j),name,1+j%7);
                require(chest.getItem((1-k)*27+i).isEmpty(),"no duplicate migrated stack");
                if(j<30)item(player.getInventory().getItem(j),name,1+j%7);
            }
            chest.setChanged();
        }
        var cargo=player.getInventory().getItem(32).get(DataComponents.CONTAINER);
        require(cargo!=null,"nested container gone");
        var inside=cargo.stream().toList();
        item(inside.getFirst(),"hydraulic_clamp",5);item(inside.get(1),"deep_space_data",7);
        data.put("Inventory",player.getInventory().save(new ListTag()));NbtIo.writeCompressed(data,file);
        require(saved(w,storage(2)).getString("filter").equals("sencly:timing_tensioner"),"sorter filter");
        var a=saved(w,storage(3));
        require(a.getString("recipe").equals("sencly:servo_motor")&&a.getInt("assemblyFE")==77,"assembly plan");
        item(ItemStack.parseOptional(w.registryAccess(),a.getList("input",Tag.TAG_COMPOUND).getCompound(0)),"feed_pump",2);
        for(int i=0;i<3;i++){
            String name=List.of("plant","grid","transit").get(i)+"_power_inlet";
            item(new ItemStack(w.getBlockState(storage(i+4)).getBlock()),name,1);
            require(entity(w,storage(i+4)) instanceof MultiblockBlocks.EnergyHatchBE,"energy port");
        }
    }
    static void buildings(ServerLevel w){
        for(int i=0;i<10;i++){
            var host=(MultiblockHost)entity(w,at(i));var bp=SITES.get(i).historic();
            require(bp!=null&&host.blueprint()==SITES.get(i),"blueprint mismatch "+i);
            if(i==8){
                var receiver=(OrbitalUnit)host;
                if(PHASE.equals("upgrade")){
                    require(receiver.awaitingClaim()&&receiver.factoryTeam()==null,"invented legacy owner");
                    receiver.checkAndUpdate(w);
                    require(!receiver.canExtract()&&!receiver.claimReceiver(w,TEAM,false)
                        &&!receiver.claimReceiver(w,OTHER,true),"claim without consent or research");
                    restore(w,at(i),saved(w,at(i)));
                    require(receiver.awaitingClaim()&&receiver.claimReceiver(w,TEAM,true),"receiver recovery");
                }
                require(!receiver.awaitingClaim()&&!receiver.claimReceiver(w,OTHER,true),"duplicate claim");
                require(receiver.energy==6711&&receiver.lensTicks==77,"receiver credit");
                item(receiver.getItem(0),"graviton_lens",3);
            }
            require(TEAM.equals(host.factoryTeam()),"owner missing "+i);
            var check=host.checkAndUpdate(w);
            require(check.formed()&&check.tiers()==bp.maxTiers()&&MultiblockHost.version(host)==1,
                "site "+i+" "+check+" v"+MultiblockHost.version(host));
            require(bp.checkOrientation(MultiblockHost.toPos(at(i)),facing(i),bp.maxTiers(),
                p->MultiblockHost.blockIdAt(w,MultiblockHost.toBlockPos(p))).formed(),"legacy rotation "+i);
        }
        var incomplete=(MultiblockHost)entity(w,at(10));
        require(!incomplete.checkAndUpdate(w).formed()&&MultiblockHost.version(incomplete)==1,"half-built detection");
        var locked=(MultiblockHost)entity(w,at(11));
        require(!locked.checkAndUpdate(w).formed()&&MultiblockHost.version(locked)==99
            &&"opaque".equals(entity(w,at(11)).getPersistentData().getString("Sentinel")),"future rev");
    }
    static void operating(ServerLevel w){
        var lab=saved(w,at(0));
        require(lab.getString("Running").equals("sencly:power_data")&&lab.getInt("Progress")==19,"lab order");
        item(((Container)entity(w,at(0))).getItem(8),"routing_data",6);
        var plant=(ProcessPlant)entity(w,at(1));
        require(plant.work.progress==0&&plant.energy==7611,"reaction credit "+plant.energy);
        require(plant.getItem(2).is(Items.COAL)&&plant.getItem(2).getCount()==13&&plant.getItem(7).isEmpty(),"feed");
        item(plant.getItem(PlantStock.OUTPUT),"graphite",9);
        item(plant.getItem(PlantStock.OUTPUT+1),"sulfur_dust",5);
        var factory=(Fabricator)entity(w,at(4));
        require(factory.progress==0&&factory.energy==8183,"fabricator credit "+factory.energy);
        item(factory.getItem(8),"relay_board",8);
        require("sencly:steel_batch".equals(saved(w,at(4)).getString("Recipe")),"recipe selection");
        var port=(TowerBE)entity(w,at(3));
        for(int i=0;i<6;i++){
            item(port.getItem(i),"servo_motor",3+i);
            var rule=port.bays.rules[i];
            require(rule.minimum==16&&rule.mode==LogisticsMath.Mode.DEMAND&&rule.publicLane&&rule.lane.equals("13")
                &&rule.filter.equals("sencly:servo_motor"),"bay policy "+i);
        }
        for(int i=6;i<12;i++)require(port.getItem(i).isEmpty(),"port duplicated");
        item(port.getItem(SLOT_DRONES),"logistics_drone",2);item(port.getItem(SLOT_VESSELS),"logistics_vessel",3);
        item(port.getItem(SLOT_FILTER),"servo_motor",1);
        require(port.oldReceipt==12&&saved(w,at(3)).getInt("Trips")==57,"receipt");
        item(((Container)entity(w,at(7))).getItem(0),"solar_sail",6);
        item(((Container)entity(w,at(9))).getItem(0),"carrier_rocket",7);
    }
    static void verifyOrbit(ServerLevel w){
        var state=OrbitData.get(w.getServer());
        var db=state.ledger;var sun=OrbitData.star(w,0);
        require(state.writable()&&sun!=null,"orbital ledger");
        require(db.get(TEAM,0,0).sails()==400,"old sails");
        int n=0;
        for(int i=0;i<sun.orbits();i++)if(db.get(TEAM,0,i)!=null)n+=db.get(TEAM,0,i).built();
        require(n==120,"old frame nodes "+n);
        if(PHASE.equals("upgrade")){
            require(db.get(OTHER,0,0)==null,"premature global import");
            require(db.adopt(OTHER,sun,w.getGameTime()),"explicit adoption");state.setDirty();
        }
        require(!db.adopt(UUID.randomUUID(),sun,w.getGameTime())&&db.get(OTHER,0,0).sails()==33
            &&db.get(OTHER,0,0).built()==4,"duplicate adoption");
    }
}
