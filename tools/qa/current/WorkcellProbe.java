package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockBlueprint.Role;
import static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
import static plan.sencly.Fixture.*;
import static plan.sencly.multiblock.MultiblockHost.toBlockPos;
import plan.sencly.research.TeamSeed;
import plan.sencly.research.Research;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;

/** Exercise the real menu, IO, payments and save/load paths. No synthetic recipes or modified research rules. */
final class WorkcellProbe {
    private WorkcellProbe(){}

    static void inspect(ServerLevel world,ServerPlayer player){
        TeamSeed.prepare(world,NEW_TEAM);
        int views=0,buildings=0,runs=0,admissions=0;
        Set<String> loops=new HashSet<>();
        for(var model:ProcessSeries.ALL){
            var jobs=ProcessPlant.recipes(world,model.id());
            require(!jobs.isEmpty()&&jobs.stream().map(RecipeHolder::id).distinct().count()==jobs.size(),
                "empty or duplicate work orders "+model.id());
            views+=jobs.size();
            for(var h:jobs){
                var r=h.value();
                var tool=r.profile();
                require(r.station().equals(model.id())&&tool!=null&&tool.machine().equals(model.id())
                    &&tool.accepts(h.id().getPath(),r.stages()),"wrong device "+h.id());
                require(tool.hall()||r.rate()<=tool.inlet(),"unusable rate "+h.id());
                if(tool!=model)require(r.requiresSelection(),"merged order took over an automatic recipe "+h.id());
                if(h.id().getPath().startsWith("process/loop_")){
                    require(r.requiresSelection(),"unlocked "+h.id());
                    loops.add(h.id().getPath());
                }
            }
            for(int stage=1;stage<=(model.hall()?2:1);stage++){
                var pos=new BlockPos(24+(buildings%4)*16,302,4+(buildings/4)*16);
                buildings++;
                var plant=build(world,pos,model,stage);
                inspectOrders(world,plant,model,jobs);
                admissions+=jobs.size();
                // All original locked loop orders must run on a second real machine.
                var selected=new LinkedHashSet<RecipeHolder<ProcessRecipe>>();
                for(var tool:ProcessSeries.tools(model.id())){
                    var loopsHere=jobs.stream().filter(h->h.value().profile()==tool
                        &&h.id().getPath().startsWith("process/loop_")).toList();
                    if(loopsHere.isEmpty())selected.add(sample(tool,jobs));
                    else selected.addAll(loopsHere);
                }
                for(var h:selected){
                    if(h.value().needsProof())commission(world,player,plant,h);
                    run(world,player,plant,h);
                    runs++;
                }
                if(model.id().equals("press_train")){
                    var press=jobs.stream().filter(h->h.id().toString().equals("sencly:star_alloy")).findFirst().orElseThrow();
                    require(press.value().requiresSelection()&&press.value().products().getFirst().getCount()==12,"press yield");
                    run(world,player,plant,press);
                    runs++;
                }
                if(model.id().equals("vacuum_battery")){
                    var glass=jobs.stream().filter(h->h.id().getNamespace().equals("minecraft")
                        &&h.value().products().getFirst().is(Items.GLASS)).findFirst().orElseThrow();
                    require(glass.value().requiresSelection(),"unlocked furnace order");
                    run(world,player,plant,glass);
                    runs++;
                }
            }
        }
        require(loops.size()==13,"loop coverage "+loops);
        require(ProcessPlant.recipes(world,"sequencing_line").stream()
            .filter(h->h.value().profile().id().equals("assembly")).count()==world.getRecipeManager()
            .getAllRecipesFor(AssemblyRecipe.TYPE).size(),"missing powered assembly order");
        require(ProcessMachines.BLOCKS.size()==ProcessMachines.NAMES.size()+13,
            "only thirteen new machines should be registered");
        pass("Workcells "+ProcessSeries.ALL.size()+" devices, "+views+" live orders, "+buildings+
            " layouts, "+admissions+" IO checks, "+runs+" paid & restored runs, "+loops.size()+" optional loops");
    }

    // Check one batch of every live order in every bay configuration, including the
    // tag-based furnace and assembly recipes. No fabricated stock may leak into a paid run.
    private static void inspectOrders(ServerLevel world,ProcessPlant p,ProcessSeries.Model model,
                                      List<RecipeHolder<ProcessRecipe>> jobs){
        var ports=EnumSet.noneOf(Role.class);
        if(model.hall())for(var slot:p.design.slotsForTiers(p.tiers))ports.add(slot.role());
        var empty=new FluidStack[2*ProcessTanks.CHANNELS];
        Arrays.fill(empty,FluidStack.EMPTY);
        for(var h:jobs){
            var r=h.value();
            String key=p.station+"/"+p.tiers+" "+h.id();
            require(p.isEmpty()&&p.fluids.empty()&&p.work.selected.isEmpty(),"stale trial "+key);
            require(r.stages()<=p.tiers&&r.rate()<=p.gridLimit,"cannot power one batch "+key);
            if(!r.needsProof())require(p.allowed(world,r),"gated on fully researched team "+key);
            if(model.hall()){
                require(ports.contains(POWER_PORT),"missing power port "+key);
                if(!r.inputs().isEmpty()||!r.catalyst().isEmpty())require(ports.contains(INLET),"missing item inlet "+key);
                if(!r.products().isEmpty()||r.life()>0)require(ports.contains(OUTLET),"missing item outlet "+key);
                for(var feed:r.feeds())require(ports.contains(ProcessFluids.gas(feed)?GAS_IN:LIQUID_IN),"missing fluid inlet "+key);
                for(var out:r.discharges())require(ports.contains(ProcessFluids.gas(out)?GAS_OUT:LIQUID_OUT),"missing fluid outlet "+key);
            }
            // Physical fit is separate from the team commissioning tests below.
            p.work.selected=h.id().toString();
            for(int i=0;i<r.inputs().size();i++){
                var stack=r.inputs().get(i).copy();
                if(i==0&&WorkshopGear.service(r))stack.setDamageValue(1);
                insert(p,i,stack);
            }
            if(!r.catalyst().isEmpty())insert(p,PlantStock.CATALYST,r.catalyst().copy());
            for(var feed:r.feeds())require(p.fluids.face(ProcessFluids.gas(feed)?GAS_IN:LIQUID_IN)
                .fill(feed.copy(),EXECUTE)==feed.getAmount(),"feed refused "+key);
            require(p.itemsPort.quote(r,1,0)!=null&&p.fluids.simulate(r,1,false)!=null,"unusable order "+key);
            p.work.selected="";
            p.clearContent();
            p.fluids.commit(empty);
        }
    }

    private static ProcessPlant build(ServerLevel w,BlockPos pos,ProcessSeries.Model m,int stage){
        w.getChunkAt(pos);
        if(m.source().equals("oil_derrick"))place(w,pos.below(),"sencly:oil_deposit");
        var bp=MultiblockBlueprint.byId("sencly:"+m.id());
        require(m.hall()==(bp!=null),"controller mismatch "+m.id());
        var p=(ProcessPlant)(bp==null?place(w,pos,"sencly:"+m.id()):TrialSite.draw(w,pos,bp,stage,TEAM));
        if(bp==null)p.team=TEAM;
        require(p.verify(w)&&p.formed&&p.channels==(m.hall()?stage*2:1),"invalid workcell "+m.id());
        if(m.hall()){
            var tag=p.getUpdateTag(w.registryAccess());
            require(tag.getByte("Bays")==stage&&!tag.getBoolean("RearDrive"),"incorrect idle bay count "+m.id());
        }
        return p;
    }

    private static RecipeHolder<ProcessRecipe> sample(ProcessSeries.Model model,List<RecipeHolder<ProcessRecipe>> jobs){
        String name=switch(model.id()){
            case "casting_pot","casting" -> "saw_wire";
            case "heavy_assembly" -> "transit_cell";
            case "shipbuilding" -> "first_ship";
            case "pulse_fusion" -> "fusion";
            case "roller_mill" -> "mill_iron";
            case "smelting" -> "kiln_crushed_iron";
            case "separation" -> "banded_dry";
            case "sequencing_line" -> "binder";
            case "press_train" -> "cabin_frame";
            case "vacuum_battery" -> "carbon";
            case "well_cluster" -> "well";
            case "repair" -> "repair_extractor";
            case "assembly" -> "paper_assembly";
            case "bench_reactor" -> "graphene";
            case "distillation" -> "fractional_crude";
            case "synthesis" -> "deuterium";
            case "precision_cell" -> "bulk_wafer";
            case "induction" -> "stellar_alloy";
            case "mask_writer" -> "logic_die";
            case "orbital_bench" -> "superconducting_ring";
            default -> throw new AssertionError("no trial "+model.id());
        };
        return jobs.stream().filter(h->h.id().getPath().equals("process/"+name)||h.id().getPath().equals(name))
            .findFirst().orElseThrow(()->new AssertionError("no workcell recipe "+name));
    }

    private static void run(ServerLevel w,ServerPlayer player,ProcessPlant p,RecipeHolder<ProcessRecipe> h){
        var key=h.id().toString();
        var pos=p.getBlockPos();
        var r=h.value();
        if(r.requiresSelection())require(!p.listed(h),"automatic selection "+key);
        if(key.equals("sencly:saw_wire"))require(p.jobs().stream()
            .filter(job->job.value().profile()==r.profile()).count()==10&&r.requiresSelection()
            &&r.inputs().size()==1&&r.inputs().getFirst().is(Items.COPPER_INGOT)&&r.inputs().getFirst().getCount()==2
            &&r.products().getFirst().getCount()==12,"lossy foundry conversion");
        player.setPos(pos.north().getCenter());
        var menu=new PlantMenu(8,player.getInventory(),p);
        player.containerMenu=menu;
        var request=new OrderSelection(8,h.id());
        require(menu.station().equals(p.station)&&request.apply(player)&&p.listed(h)&&p.isEmpty(),"pin "+key);
        if(p.station.equals("orbital_bench"))require(menu.wideDeck()==r.dock()&&p.workSlots()==(r.dock()?24:8),
            "wrong deck for "+h.id());
        if(p.station.equals("orbital_bench")&&r.dock()){
            // Leave a part in the last row. Switching to a small job must not strand it
            // or allow automation to keep filling bays that no longer belong to the order.
            int last=PlantStock.BUILD-1;
            var part=r.inputs().get(last).copy();
            insert(p,last,part.copy());
            var small=sample(ProcessSeries.get("orbital_bench"),p.jobs());
            require(new OrderSelection(8,small.id()).apply(player)&&p.workSlots()==8,"narrow deck");
            require(menu.wideDeck()&&menu.getSlot(last).isActive()&&!menu.getSlot(last).mayPlace(part),
                "inaccessible or writable extra bay");
            require(ItemStack.matches(menu.getSlot(last).remove(64),part)&&!menu.wideDeck(),"unload extra bay");
            require(request.apply(player)&&menu.wideDeck()&&p.isEmpty(),"return to ship order");
        }
        int batch=WorkshopGear.individual(r)||!p.work.parallel?1:p.channels;
        int rate=r.rate()*batch;
        require(rate<=p.gridLimit,"insufficient ports "+key+" "+rate+"/"+p.gridLimit);
        var hot=r.discharges().stream().filter(f->f.is(ChemistryProbe.fluid("hot_coolant",1).getFluid())).findFirst();
        if(hot.isPresent()){
            var tanks=new FluidStack[8];
            Arrays.fill(tanks,FluidStack.EMPTY);
            tanks[4]=hot.get().copyWithAmount(16000);
            p.fluids.commit(tanks);
        }
        int startMined=r.deposit().isEmpty()?0:((OreCell)entity(w,pos.below())).mined;
        if(!r.catalyst().isEmpty())insert(p,PlantStock.CATALYST,r.catalyst().copy());
        if(key.equals("sencly:paper_assembly")){
            insert(p,0,new ItemStack(Items.OAK_PLANKS,batch));
            insert(p,1,new ItemStack(Items.BIRCH_PLANKS,batch));
            insert(p,2,new ItemStack(Items.JUNGLE_LOG,batch));
            insert(p,3,new ItemStack(Items.STICK,batch));
        }else{
            for(int i=0;i<r.inputs().size();i++){
                var req=r.inputs().get(i);
                var offered=req.copyWithCount(req.getCount()*batch);
                if(i==0&&WorkshopGear.service(r)){
                    offered.setDamageValue(9);
                    offered.set(DataComponents.CUSTOM_NAME,Component.literal("field-17"));
                    new FieldKit.Battery(offered).set(2718);
                }
                insert(p,i,offered);
            }
        }
        for(var feed:r.feeds()){
            var port=p.fluids.face(ProcessFluids.gas(feed)?GAS_IN:LIQUID_IN);
            int amount=feed.getAmount()*batch;
            require(port.fill(feed.copyWithAmount(amount),EXECUTE)==amount,"fill "+key);
        }
        if(hot.isPresent()){
            p.energy=rate;
            ChemistryProbe.step(w,p,1);
            require(p.work.state==PlantWork.Status.DRAIN&&!p.work.paid()&&p.energy==rate
                &&p.itemsPort.supplied(r,batch)&&p.fluids.supplied(r,batch),"backpressure "+key+" "+p.work.state);
            require(p.fluids.face(LIQUID_OUT).drain(hot.get().copyWithAmount(16000),EXECUTE).getAmount()==16000,"unblock "+key);
        }
        // Separate process electricity from the existing temperature/pressure ramp.
        p.work.kelvin=r.window().aimK();
        p.work.bar=r.window().aimBar();
        if(r.generator())power(w,p,r);
        else for(int i=0;i<r.ticks();i++){
            p.energy=rate;
            ChemistryProbe.step(w,p,1);
            require(p.energy==0,"wrong charge "+key+" "+i+" "+p.work.state);
            if(i==r.ticks()/2){
                require(p.work.paid()&&p.work.batch==batch&&!request.apply(player),"unpaid/replaced "+key);
                int progress=p.work.progress;
                restore(w,pos,saved(w,pos));
                require(p.verify(w)&&p.listed(h)&&p.work.progress==progress&&p.work.batch==batch,"lost work "+key);
            }
        }
        if(!r.generator())require(p.work.running.isEmpty()&&p.work.state==PlantWork.Status.WORKING,"completion "+key);
        int slot=PlantStock.OUTPUT;
        for(var product:r.products()){
            var got=p.itemsPort.extractItem(slot++,64,false);
            if(WorkshopGear.service(r)){
                require(got.is(product.getItem())&&got.getCount()==1&&!got.isDamaged()
                    &&got.getHoverName().getString().equals("field-17")&&new FieldKit.Battery(got).getEnergyStored()==2718,
                    "lost service data "+got);
            }else require(ItemStack.matches(got,product.copyWithCount(product.getCount()*batch)),"output "+key+" "+got);
        }
        for(var f:r.discharges()){
            var port=p.fluids.face(ProcessFluids.gas(f)?GAS_OUT:LIQUID_OUT);
            int amount=f.getAmount()*batch;
            require(port.drain(f.copyWithAmount(amount),EXECUTE).getAmount()==amount,"drain "+key);
        }
        if(!r.deposit().isEmpty()&&!Production.get(w).infinite())
            require(((OreCell)entity(w,pos.below())).mined==startMined+batch,"well extraction "+batch);
        if(!r.catalyst().isEmpty()){
            require(p.itemsPort.tool(r)&&p.work.displayedWear()==(r.life()>0?batch:0),"tool wear "+key);
            p.removeItemNoUpdate(PlantStock.CATALYST);
        }
        require(p.isEmpty()&&p.fluids.empty(),"residue "+key);
    }

    private static final UUID NEW_TEAM=UUID.fromString("13637852-0ff7-4791-9eae-1176d53abff4");

    private static void commission(ServerLevel w,ServerPlayer player,ProcessPlant plant,RecipeHolder<ProcessRecipe> order){
        var r=order.value();
        plant.team=NEW_TEAM;
        require(plant.verify(w)&&plant.gate(w,r)==ProcessPlant.Gate.PROOF,"unproved team used "+plant.station);
        plant.team=TEAM;
        require(plant.verify(w),"team restore");
        var profile=r.profile();
        if(profile.requiresLine()){
            if(!plant.allowed(w,r))startLine(w,player,profile);
        }else if(profile.id().equals("heavy_assembly")){
            require(!plant.allowed(w,r),"premature frame approval");
            var bp=MultiblockBlueprint.ORBITAL_LINE;
            var pos=new BlockPos(24,260,70);
            var line=(Fabricator)TrialSite.draw(w,pos,bp,2,TEAM);
            var port=bp.slotsForTiers(2).stream().filter(s->s.role()==POWER_PORT).findFirst().orElseThrow();
            place(w,toBlockPos(TrialSite.world(pos,port)),"sencly:grid_power_inlet");
            require(line.refreshNow(w).formed(),"prototype line");
            player.setPos(pos.north().getCenter());
            player.containerMenu=new WorksMenu(9,player.getInventory(),line);
            require(new OrderSelection(9,order.id()).apply(player),"pin prototype");
            for(int i=0;i<r.inputs().size();i++)line.setItem(i,r.inputs().get(i).copy());
            for(int i=0;i<r.ticks()&&line.getItem(Fabricator.OUTPUT).isEmpty();i++){
                line.energy=16000;
                line.tick(w);
            }
            require(ItemStack.matches(line.getItem(Fabricator.OUTPUT),r.products().getFirst()),"prototype "+line.status);
            var other=plant.jobs().stream().filter(h->h.value().profile()==profile&&!h.id().equals(order.id())).findFirst().orElseThrow();
            require(!plant.allowed(w,other.value()),"one prototype unlocked another product");
        }else if(profile.id().equals("pulse_fusion")){
            var pos=new BlockPos(56,258,68);
            var reactor=(ProcessPlant)TrialSite.draw(w,pos,MultiblockBlueprint.FUSION_STATION,1,TEAM);
            require(reactor.verify(w),"fusion structure");
            var fuel=reactor.jobs().getFirst().value();
            for(int i=0;i<fuel.inputs().size();i++)insert(reactor,i,fuel.inputs().get(i).copy());
            for(var feed:fuel.feeds())require(reactor.fluids.face(ProcessFluids.gas(feed)?GAS_IN:LIQUID_IN)
                .fill(feed.copy(),EXECUTE)==feed.getAmount(),"fusion feed");
            reactor.work.kelvin=fuel.window().aimK();
            reactor.work.bar=fuel.window().aimBar();
            ChemistryProbe.step(w,reactor,1);
            require(reactor.energy==36000&&reactor.generating(),"fusion ignition "+reactor.work.state);
            require(r.rate()==4000&&r.ticks()==3000&&r.rate()*r.ticks()<fuel.rate()*fuel.ticks(),"field yield");
        }
        require(plant.allowed(w,r),"missing real prototype proof "+plant.station);
    }

    private static void startLine(ServerLevel w,ServerPlayer player,ProcessSeries.Model tool){
        int stage=tool.stages();
        String source=tool.source();
        int x=switch(source){case "chemical_reactor" -> 24;case "fractionator" -> 44;default -> 64;};
        var pos=new BlockPos(x,189+stage*20,72);
        var bp=MultiblockBlueprint.byId("sencly:"+source);
        var line=(ProcessPlant)TrialSite.draw(w,pos,bp,stage,TEAM);
        for(var slot:bp.slotsForTiers(stage))if(slot.role()==POWER_PORT
                &&!slot.preferredBlockId().equals("sencly:grid_power_inlet"))
            place(w,toBlockPos(TrialSite.world(pos,slot)),"sencly:grid_power_inlet");
        require(line.verify(w)&&line.tiers==stage,"commissioning line "+source);
        line.work.parallel=false;
        var h=sample(ProcessSeries.PROFILES.stream().filter(t->t.source().equals(source)&&t.stages()==1)
            .findFirst().orElseThrow(),line.jobs());
        require(!Research.hasEvent(w,TEAM,tool.proof("")),"unpaid commissioning "+source);
        run(w,player,line,h);
        for(int n=2;n<=stage;n++)require(Research.hasEvent(w,TEAM,ProcessSeries.commissioned(source,n)),
            "missing lower stage "+source+"/"+n);
        require(!Research.hasEvent(w,TEAM,ProcessSeries.commissioned(source,stage+1)),
            "over-certified "+source);
    }

    private static void power(ServerLevel w,ProcessPlant plant,ProcessRecipe r){
        int total=0;
        plant.energy=0;
        for(int tick=0;tick<r.ticks();tick++){
            ChemistryProbe.step(w,plant,1);
            require(plant.energy==r.rate()&&!plant.canReceive()&&plant.canExtract(),"pulse output "+tick);
            if(tick==0){
                require(plant.extractEnergy(5000,true)==4000&&plant.extractEnergy(3000,false)==3000
                    &&plant.extractEnergy(5000,false)==1000&&plant.energy==0,"partial extraction");
            }else if(tick==1)require(plant.extractEnergy(5000,true)==0,"exceeded shared output limit");
            total+=r.rate();
            // As in the other probes, all advances are inside one test tick. Empty the meter directly.
            plant.energy=0;
            if(tick==r.ticks()/2){
                var pos=plant.getBlockPos();
                restore(w,pos,saved(w,pos));
                require(plant.verify(w)&&plant.work.burn==r.ticks()-1-tick,"pulse save");
            }
        }
        require(!plant.generating()&&total==12000000&&plant.isEmpty(),"wrong pulse yield "+total);
        ChemistryProbe.step(w,plant,1);
        require(plant.energy==0,"spent fuel restarted");
    }

    private static void insert(ProcessPlant plant,int slot,ItemStack stack){
        require(plant.itemsPort.insertItem(slot,stack,false).isEmpty(),"refused "+stack+" in "+plant.station);
    }
}
