package plan.sencly;

import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.Fixture.*;

/** This source is compiled against the unmodified 9640e10 jars only. */
@EventBusSubscriber(modid="sencly")
public final class LegacyWrite {
    @SubscribeEvent public static void start(ServerStartedEvent event){
        if(!"baseline".equals(PHASE))return;
        var server=event.getServer();
        try{
            guard(server);
            ServerLevel world=server.overworld();
            plan.sencly.research.TeamSeed.seed(server,TEAM,PILOT);
            var orbit=DysonSwarm.SwarmData.get(server);
            orbit.ledger.putLegacy(33,87,4,11);
            orbit.ledger.putTeam(TEAM,400,556,120,241);
            orbit.setDirty();
            for(int i=0;i<SITES.size();i++)site(world,i,i,false);
            site(world,10,1,true);
            var future=place(world,at(11),"sencly:matrix_lab");
            future.getPersistentData().putInt("SenclySiteVersion",99);
            future.getPersistentData().putString("Sentinel","opaque");future.setChanged();
            pass("10 existing designs, an incomplete chemical vessel and a future controller");
            inventory(world,server.getWorldPath(LevelResource.PLAYER_DATA_DIR));
            pass("54 old IDs, nested cargo, real player inventory and filters");
            finish(server,null);
        }catch(Throwable t){finish(server,t);}
    }

    private static void site(ServerLevel w,int index,int type,boolean incomplete){
        var bp=SITES.get(type);
        var p=at(index);var facing=facing(index);var pos=new Pos(p.getX(),p.getY(),p.getZ());
        var parts=bp.slotsForTiers(bp.maxTiers());
        boolean skip=incomplete;
        for(var slot:parts){
            if(slot.role()==Role.AIR)continue;
            if(skip&&slot.role()==Role.GLASS){skip=false;continue;}
            var q=facing.toWorld(pos,slot.lx(),slot.ly(),slot.lz());
            String id=slot.preferredBlockId();
            if(index==4&&slot.role()==Role.POWER_PORT)id="sencly:energy_hatch_hv";
            place(w,new BlockPos(q.x(),q.y(),q.z()),id);
        }
        var tag=saved(w,p);
        tag.putUUID("Team",TEAM);tag.putUUID("OwnerTeam",TEAM);tag.putUUID("ResearchTeam",TEAM);
        tag.putString("Front",facing.name());
        tag.putInt("Energy",6711);
        var stock=NonNullList.withSize(9,ItemStack.EMPTY);
        if(index==1){
            tag.putString("Running","coal_coking");tag.putInt("Progress",36);tag.putInt("ProgressCarry",1);
            stock.set(2,new ItemStack(Items.COAL,13));stock.set(7,stack("graphite",9));stock.set(8,stack("sulfur_dust",5));
        }
        if(index==3){
            tag.putInt("Mode",2);tag.putInt("Channel",13);tag.putBoolean("PublicChannel",true);
            tag.putBoolean("BulkOnly",true);tag.putInt("Trips",57);tag.putInt("TitaniumReceived",12);
            for(int i=0;i<6;i++)stock.set(i,stack("motor_mv",i+3));
            stock.set(6,stack("logistics_drone",2));stock.set(7,stack("logistics_vessel",3));
            stock.set(8,stack("motor_mv",1));
        }
        if(index==4){
            tag.putString("Recipe","sencly:steel_batch");tag.putString("Running","sencly:steel_batch");
            tag.putInt("Progress",45);tag.putInt("Batch",2);
            stock.set(0,new ItemStack(Items.IRON_INGOT,12));stock.set(8,stack("circuit_mv",8));
        }
        if(index==0){
            tag.putString("Running","sencly:matrix_blue");tag.putInt("Progress",19);
            tag.putBoolean("Manufacturing",false);
            stock.set(8,stack("matrix_purple",6));
        }
        if(index==7)stock.set(0,stack("solar_sail",6));
        if(index==8){
            stock.set(0,stack("graviton_lens",3));
            tag.putInt("LensTicks",77);
        }
        if(index==9)stock.set(0,stack("carrier_rocket",7));
        ContainerHelper.saveAllItems(tag,stock,w.registryAccess());
        restore(w,p,tag);
    }
    private static void inventory(ServerLevel w,Path dir)throws Exception{
        var names=aliases();
        require(names.size()==54,"mapping count");
        var player=player(w);
        for(int k=0;k<2;k++){
            var chest=(Container)place(w,storage(k),"sencly:warehouse");
            require(chest.getContainerSize()==54,"industrial migration depot");
            for(int i=0;i<27;i++){
                int j=k*27+i;
                var item=stack(names.get(j),1+j%7);
                chest.setItem(k*27+i,item.copy());
                if(j<30)player.getInventory().setItem(j,item);
            }
            chest.setChanged();
        }
        var shulker=new ItemStack(Items.PURPLE_SHULKER_BOX);
        shulker.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(List.of(stack("piston_iv",5),stack("matrix_white",7))));
        player.getInventory().setItem(32,shulker);
        var data=new CompoundTag();player.saveWithoutId(data);
        java.nio.file.Files.createDirectories(dir);
        NbtIo.writeCompressed(data,dir.resolve(PILOT+".dat"));
        place(w,storage(2),"sencly:sorter");
        var sorter=saved(w,storage(2));sorter.putString("filter","sencly:conveyor_hv");restore(w,storage(2),sorter);
        place(w,storage(3),"sencly:assembler");
        var machine=saved(w,storage(3));machine.putString("recipe","sencly:motor_mv");machine.putInt("assemblyFE",77);
        var input=new ListTag();input.add(stack("pump_mv",2).save(w.registryAccess()));machine.put("input",input);
        restore(w,storage(3),machine);
        for(int i=0;i<3;i++)place(w,storage(i+4),"sencly:energy_hatch_"+List.of("mv","hv","ev").get(i));
    }
}
