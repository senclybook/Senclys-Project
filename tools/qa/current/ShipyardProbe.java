package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import plan.sencly.stellaris.StarshipEntity;
import plan.sencly.research.Research;
import static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
import static plan.sencly.multiblock.MultiblockBlueprint.SHIPYARD;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;
import static plan.sencly.Fixture.*;

public final class ShipyardProbe {
    static final BlockPos SITE=new BlockPos(48,236,21);
    private boolean vetoed;
    @SubscribeEvent public void veto(EntityJoinLevelEvent event){
        if(event.getEntity() instanceof StarshipEntity){vetoed=true;event.setCanceled(true);}
    }
    static void resumed(ServerLevel world,UUID team){
        require(world.getBlockEntity(SITE) instanceof ProcessPlant,"lost yard");
        var yard=(ProcessPlant)world.getBlockEntity(SITE);
        var pad=Shipyard.berth(yard);
        var ships=world.getEntitiesOfClass(StarshipEntity.class,new AABB(pad).inflate(5));
        require(ships.size()==1,"expected one parked vessel after restart, saw "+ships.size());
        var ship=ships.getFirst();
        var tag=ship.saveWithoutId(new CompoundTag());
        require(tag.hasUUID("ShipTeam")&&team.equals(tag.getUUID("ShipTeam"))&&ship.blockPosition().equals(pad)
                &&yard.getItem(PlantStock.OUTPUT).isEmpty()&&yard.work.progress==0,"lost berth or owner on reload");
        require(Shipyard.moored(world,yard),"missing boarding indication on reload");
        pass("Shipyard restart: one moored team vessel, no item or duplicate");
    }

    static StarshipEntity assemble(ServerLevel world,BlockPos origin,UUID team){
        var yard=(ProcessPlant)TrialSite.draw(world,origin,SHIPYARD,1,team);
        require(yard.verify(world),"yard authentication");
        var holder=yard.jobs().stream().filter(h->h.id().getPath().equals("process/first_ship")).findFirst().orElseThrow();
        yard.work.selected=holder.id().toString();
        var job=holder.value();
        var parts=job.inputs();
        require(parts.size()==24&&job.feeds().size()==2,"yard manifest");
        var id=ResourceLocation.parse(job.launch());
        require(BuiltInRegistries.ENTITY_TYPE.containsKey(id)&&!BuiltInRegistries.ITEM.containsKey(id)
                &&job.products().isEmpty()&&job.getResultItem(world.registryAccess()).isEmpty(),"portable ship");
        var pad=Shipyard.berth(yard);
        int pieces=0;
        for(int i=0;i<parts.size();i++){
            var part=parts.get(i).copy();
            require(!yard.itemsPort.isItemValid((i+1)%24,part),"wrong ship station accepted "+part);
            require(yard.itemsPort.insertItem(i,part,false).isEmpty(),"yard slot "+i+" "+part);
            pieces+=part.getCount();
        }
        for(var f:job.feeds()) {
            var port=yard.fluids.face(ProcessFluids.gas(f)?GAS_IN:LIQUID_IN);
            require(port.fill(f.copy(),EXECUTE)==f.getAmount(),"ship feed "+f);
        }
        int half=job.rate()*job.ticks()/2;
        yard.energy=half;
        ChemistryProbe.step(world,yard,3);
        require(yard.work.state==PlantWork.Status.CATALYST&&yard.energy==half,"missing test rig ignored");
        require(yard.itemsPort.insertItem(PlantStock.CATALYST,job.catalyst().copy(),false).isEmpty(),"rig");
        ChemistryProbe.step(world,yard,job.ticks()/2+25);
        require(yard.work.progress>0&&yard.energy==0&&yard.getItem(PlantStock.OUTPUT).isEmpty(),"yard power interruption "+yard.work.state);
        var tag=saved(world,origin);
        restore(world,origin,tag);
        require(yard.verify(world)&&yard.work.progress==tag.getInt("Work"),"yard reload");
        yard.energy=half+1000;
        ChemistryProbe.step(world,yard,job.ticks()*2/5+3);
        require(yard.work.state==PlantWork.Status.TEST&&yard.getItem(PlantStock.OUTPUT).isEmpty(),"missing ground test "+yard.work.state);
        var held=yard.removeItemNoUpdate(23);
        int before=yard.energy;
        ChemistryProbe.step(world,yard,12);
        require(yard.energy==before&&yard.work.state==PlantWork.Status.INPUT,"incomplete ship");
        yard.setItem(23,held);
        var roof=pad.above(5);
        require(world.isEmptyBlock(roof),"unexpected roof");
        world.setBlock(roof,Blocks.STONE.defaultBlockState(),18);
        ChemistryProbe.step(world,yard,job.ticks()/10+20);
        require(yard.work.state==PlantWork.Status.SHAFT&&yard.work.progress>=job.ticks()*1000
                &&yard.itemsPort.supplied(job,1)&&yard.fluids.supplied(job,1),"obstructed launch "+yard.work.state);
        world.removeBlock(roof,false);
        int paid=yard.energy;
        var veto=new ShipyardProbe();
        NeoForge.EVENT_BUS.register(veto);
        try{ChemistryProbe.step(world,yard,22);}
        finally{NeoForge.EVENT_BUS.unregister(veto);}
        require(veto.vetoed&&yard.work.state==PlantWork.Status.LAUNCH&&paid==yard.energy
                &&yard.itemsPort.supplied(job,1)&&yard.fluids.supplied(job,1),"launch veto lost materials");
        ChemistryProbe.step(world,yard,44);
        var ships=world.getEntitiesOfClass(StarshipEntity.class,new AABB(pad).inflate(5));
        require(ships.size()==1,"commissioned "+ships.size()+" ships, state "+yard.work.state);
        var result=ships.getFirst();
        require(yard.work.state==PlantWork.Status.MOORED,"false missing-parts alarm after launch "+yard.work.state);
        require(pad.equals(result.blockPosition())&&Shipyard.clearance(world,yard)==PlantWork.Status.BERTH,
                "launch did not occupy berth");
        require(yard.itemsPort.extractItem(PlantStock.OUTPUT,1,false).isEmpty()&&yard.fluids.empty()
                &&yard.itemsPort.tool(job)&&yard.work.progress==0&&paid==yard.energy,"launch settlement");
        for(int i=0;i<24;i++)require(yard.getItem(i).isEmpty(),"debit "+i);
        var receipt=result.saveWithoutId(new CompoundTag());
        require(receipt.hasUUID("ShipTeam")&&team.equals(receipt.getUUID("ShipTeam")),"commissioning ownership");
        require(Research.hasEvent(world,team,"ground_test")&&Research.hasEvent(world,team,"starship"),"no signed ground test");
        pass("Shipyard 24 stations / "+pieces+" parts, reusable rig, outage, reload, obstructed and vetoed launch, one team vessel, no item");
        return result;
    }
}
