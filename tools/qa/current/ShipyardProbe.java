package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import plan.sencly.research.Research;
import static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
import static plan.sencly.multiblock.MultiblockBlueprint.SHIPYARD;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;
import static plan.sencly.Fixture.*;

final class ShipyardProbe {
    static ItemStack assemble(ServerLevel world,BlockPos origin,UUID team){
        var yard=(ProcessPlant)TrialSite.draw(world,origin,SHIPYARD,1,team);
        require(yard.verify(world),"yard authentication");
        var holder=yard.jobs().stream().filter(h->h.id().getPath().equals("process/first_ship")).findFirst().orElseThrow();
        yard.work.selected=holder.id().toString();
        var job=holder.value();
        var parts=job.inputs();
        require(parts.size()==24&&job.feeds().size()==2,"yard manifest");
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
        ChemistryProbe.step(world,yard,job.ticks()/10+20);
        var result=yard.itemsPort.extractItem(PlantStock.OUTPUT,1,false);
        require(result.is(stack("sencly_stellaris:starship",1).getItem())&&yard.isEmpty()&&yard.fluids.empty(),"unsettled ship");
        require(Research.hasEvent(world,team,"ground_test"),"no signed ground test");
        pass("Shipyard 24 stations / "+pieces+" parts, propellant and hydrogen, loss of power, restart and acceptance under load");
        return result;
    }
}
