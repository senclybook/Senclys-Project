package plan.sencly;

import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.research.Research;
import static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
import static plan.sencly.Fixture.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;
import static plan.sencly.multiblock.MultiblockHost.toBlockPos;

/** Run the server-side JEI request and operator controls on real, assembled machines. */
final class WorkshopProbe {
    static void inspect(ServerLevel world){
        var teams=(TeamManagerImpl)FTBTeamsAPI.api().getManager();
        teams.playerLoggedIn(null,TEAM,"LineOperator");
        var player=new ServerPlayer(world.getServer(),world,new GameProfile(TEAM,"LineOperator"),
            ClientInformation.createDefault());
        player.getInventory().setItem(0,new ItemStack(Items.COPPER_INGOT,11));
        line(world,player);
        process(world,player,new BlockPos(24,280,4),CHEMICAL_TOWER,3,"nanotube_deposition",992);
        process(world,player,new BlockPos(40,280,4),CHEMICAL_TOWER,4,"casimir_reflux",1125);
        process(world,player,new BlockPos(56,280,4),PROCESSING_ARRAY,4,"warper_continuous",8000);
        WorkcellProbe.inspect(world,player);
        require(player.getInventory().countItem(Items.COPPER_INGOT)==11,"order selection moved player items");
        pass("Three locked processes: automatic selection excluded, discounted tower 992 / 1125 FE per tick, array 8000, products and discharges checked");
    }

    private static void upgrade(ServerLevel world,BlockPos origin,MultiblockBlueprint design,int tier,String id){
        var inlet=design.slotsForTiers(tier).stream().filter(s->s.role()==POWER_PORT).findFirst().orElseThrow();
        place(world,toBlockPos(TrialSite.world(origin,inlet)),id);
    }

    private static void line(ServerLevel world,ServerPlayer player){
        var pos=new BlockPos(8,282,3);
        var line=(Fabricator)TrialSite.draw(world,pos,ORBITAL_LINE,1,TEAM);
        var id=ResourceLocation.parse("sencly:superconducting_ring");
        var ring=Fabricator.recipes(world,line.station).stream().filter(h->h.id().equals(id)).findFirst().orElseThrow().value();
        var menu=new WorksMenu(7,player.getInventory(),line);
        player.containerMenu=menu;
        player.setPos(pos.north(16).getCenter());
        var pin=new OrderSelection(menu.containerId,id);
        require(!pin.apply(player)&&!menu.clickMenuButton(player,5),"remote line control");
        player.setPos(pos.north().getCenter());
        require(!new OrderSelection(6,id).apply(player)&&pin.apply(player)&&line.isEmpty(),"menu binding");
        for(int i=0;i<ring.inputs().size();i++)line.setItem(i,ring.inputs().get(i).copy());
        int rate=ring.rate();
        line.energy=rate;
        line.tick(world);
        require(line.maxPort==4000&&line.limit==8000&&rate==4400&&line.energy==rate
            &&line.status==Fabricator.Status.UNDERVOLTAGE,"combined ports waived single-inlet rating");
        upgrade(world,pos,ORBITAL_LINE,1,"sencly:grid_power_inlet");
        require(line.refreshNow(world).formed()&&line.maxPort==16000&&line.limit==20000,"upgraded inlet");
        line.energy=rate/2;
        line.tick(world);
        require(menu.paid()&&menu.progress()==0&&!pin.apply(player)&&!menu.clickMenuButton(player,4),
            "fractional payment did not lock the order");
        require(menu.clickMenuButton(player,5),"pause");
        var paused=saved(world,pos);
        restore(world,pos,paused);
        line.energy=rate;
        line.tick(world);
        require(menu.held()&&menu.paid()&&line.energy==rate&&line.actual==0,"paused reload lost credit or drew FE");
        require(menu.clickMenuButton(player,4)&&!menu.clickMenuButton(player,4),"cancel once while held");
        line.tick(world);
        require(!menu.paid()&&menu.held()&&line.energy==rate&&paused.get("Items").equals(saved(world,pos).get("Items")),
            "cancellation changed materials, refunded FE or restarted");
        var stop=pos.north();
        require(world.isEmptyBlock(stop)&&world.setBlockAndUpdate(stop,Blocks.REDSTONE_BLOCK.defaultBlockState()),"brake");
        require(menu.clickMenuButton(player,6),"resume");
        line.tick(world);
        require(!menu.held()&&line.status==Fabricator.Status.PAUSED&&line.energy==rate,"resume bypassed redstone");
        require(world.removeBlock(stop,false),"release brake");
        for(int i=0;i<ring.ticks();i++){
            line.energy=rate;
            line.tick(world);
            require(line.energy==0,"ring payment at tick "+i+" state "+line.status);
        }
        require(ItemStack.matches(line.getItem(Fabricator.OUTPUT),ring.result()),"missing ring");
        pass("Orbital line: 2 x Mk.II rejected 4400 FE/t, one Mk.III allowed it, fractional pause, reload, cancellation and redstone interlock");
    }

    private static void process(ServerLevel world,ServerPlayer player,BlockPos pos,MultiblockBlueprint design,
                                int tier,String name,int rate){
        var plant=(ProcessPlant)TrialSite.draw(world,pos,design,tier,TEAM);
        var id=ResourceLocation.parse("sencly:process/"+name);
        var entry=plant.jobs().stream().filter(h->h.id().equals(id)).findFirst().orElseThrow();
        var job=entry.value();
        require(plant.verify(world)&&job.requiresSelection()&&!plant.listed(entry),"automatic "+name);
        player.setPos(pos.north().getCenter());
        player.containerMenu=new PlantMenu(8,player.getInventory(),plant);
        require(new OrderSelection(8,id).apply(player)&&plant.listed(entry)&&plant.isEmpty(),"lock "+name);
        for(int i=0;i<job.inputs().size();i++)
            require(plant.itemsPort.insertItem(i,job.inputs().get(i).copy(),false).isEmpty(),"input "+name);
        if(!job.catalyst().isEmpty())
            require(plant.itemsPort.insertItem(PlantStock.CATALYST,job.catalyst().copy(),false).isEmpty(),"catalyst");
        for(var feed:job.feeds()){
            var port=plant.fluids.face(ProcessFluids.gas(feed)?GAS_IN:LIQUID_IN);
            require(port.fill(feed.copy(),EXECUTE)==feed.getAmount(),"feed "+name);
        }
        if(rate>plant.gridLimit){
            ChemistryProbe.step(world,plant,1);
            require(plant.work.state==PlantWork.Status.UNDERVOLTAGE,"inlet should block "+name);
            upgrade(world,pos,design,tier,"sencly:plant_power_inlet");
            require(plant.verify(world)&&plant.gridLimit==4000,"upgrade "+name);
        }
        // Isolate process work from the warm-up energy budget.
        plant.work.kelvin=job.window().aimK();
        plant.work.bar=job.window().aimBar();
        for(int i=0;i<job.ticks();i++){
            plant.energy=rate;
            ChemistryProbe.step(world,plant,1);
            require(plant.energy==0,name+" payment at tick "+i+" state "+plant.work.state);
        }
        require(Research.hasEvent(world,TEAM,"order_process_"+name)&&plant.work.running.isEmpty(),"receipt "+name);
        for(int i=0;i<job.products().size();i++){
            var made=plant.itemsPort.extractItem(PlantStock.OUTPUT+i,64,false);
            require(ItemStack.matches(made,job.products().get(i)),"output "+name);
        }
        for(var medium:job.discharges()){
            var port=plant.fluids.face(ProcessFluids.gas(medium)?GAS_OUT:LIQUID_OUT);
            require(port.drain(medium,EXECUTE).getAmount()==medium.getAmount(),"discharge "+name);
        }
        if(!job.catalyst().isEmpty()){
            if(job.life()>0)require(saved(world,pos).getCompound("Catalysis")
                .getInt(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(job.catalyst().getItem()).toString())==1,"catalyst wear");
            plant.removeItem(PlantStock.CATALYST,1);
        }
        require(plant.isEmpty()&&plant.fluids.empty(),"unspent stock "+name);
    }
}
