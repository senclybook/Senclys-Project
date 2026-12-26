package plan.sencly;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import plan.sencly.multiblock.*;
import static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;
import static plan.sencly.Fixture.*;
import static plan.sencly.ChemistryProbe.*;

/** Pipe the feedstocks on real ticks, then meter the batches between external process ports. */
final class FluidLine {
    private static final BlockPos RIG=new BlockPos(6,297,12), SPLIT=new BlockPos(7,297,4);
    private final ServerLevel w;
    private final ProcessPlant rig,cell;
    private final IFluidHandler crude,gas;
    private int counter;
    private boolean complete;
    FluidLine(ServerLevel world){
        w=world;
        place(w,RIG.below(),"sencly:oil_deposit");
        rig=machine(RIG,"oil_derrick","well");
        rig.energy=16*20*80;
        place(w,RIG.north(),"sencly:fluid_pump");
        place(w,RIG.north(2),"sencly:fluid_pipe");
        place(w,RIG.north(3),"sencly:fluid_tank");
        crude=port(RIG.north(3));
        cell=machine(SPLIT,"electrolyzer","water_split");
        require(cell.fluids.face(LIQUID_IN).fill(new FluidStack(Fluids.WATER,3000),EXECUTE)==3000,"water entry");
        cell.energy=48000;
        var compressor=SPLIT.east();
        place(w,compressor,"sencly:gas_pump");
        w.setBlock(compressor,w.getBlockState(compressor).setValue(LiquidPipes.FACING,Direction.EAST),18);
        var tag=saved(w,compressor);
        tag.put("Filter",fluid("hydrogen",1).save(w.registryAccess()));
        restore(w,compressor,tag);
        place(w,SPLIT.east(2),"sencly:gas_pipe");
        place(w,SPLIT.east(3),"sencly:gas_holder");
        place(w,compressor.south(),"minecraft:redstone_block");
        gas=port(SPLIT.east(3));
        require(gas.fill(fluid("crude_oil",1),SIMULATE)==0&&crude.fill(fluid("hydrogen",1),SIMULATE)==0,"crossed media");
    }
    ProcessPlant machine(BlockPos at,String name,String job){
        var cell=(ProcessPlant)place(w,at,"sencly:"+name);
        cell.team=TEAM;cell.work.selected="sencly:process/"+job;
        require(cell.verify(w),name+" research");
        return cell;
    }
    IFluidHandler port(BlockPos at){
        for(var d:Direction.values()){
            var h=w.getCapability(Capabilities.FluidHandler.BLOCK,at,d);
            if(h!=null)return h;
        }
        throw new AssertionError("no fluid face "+at);
    }
    IFluidHandler port(ProcessPlant plant,Role role){
        for(var slot:plant.design.slotsForTiers(plant.tiers))if(slot.role()==role)
            return port(MultiblockHost.toBlockPos(TrialSite.world(plant.getBlockPos(),slot)));
        throw new AssertionError("missing "+role+" in "+plant.station);
    }
    void transfer(IFluidHandler from,IFluidHandler to,String medium,int count){
        var lot=fluid(medium,count);
        require(from.drain(lot,SIMULATE).getAmount()==count&&to.fill(lot,SIMULATE)==count,"dry run "+medium);
        var withdrawn=from.drain(lot,EXECUTE);
        require(withdrawn.getAmount()==count&&to.fill(withdrawn,EXECUTE)==count,"lost fluid "+medium);
    }
    void tick(){
        if(complete)return;
        counter++;
        if(counter==80){
            require(rig.fluids.face(LIQUID_OUT).drain(250,SIMULATE).getAmount()==250&&crude.drain(1,SIMULATE).isEmpty(),"unpowered pump");
            w.removeBlock(RIG.north(2),false);
            place(w,RIG.north().east(),"minecraft:redstone_block");
        }
        if(counter==120){
            require(crude.drain(1,SIMULATE).isEmpty(),"broken pipe");
            place(w,RIG.north(2),"sencly:fluid_pipe");
        }
        if(counter!=580)return;
        require(rig.energy==0&&cell.energy==0&&rig.fluids.empty(),"production balances");
        require(cell.fluids.face(GAS_OUT).drain(fluid("oxygen",2000),SIMULATE).getAmount()==1500,"oxygen lost");
        var tank=RIG.north(3);
        restore(w,tank,saved(w,tank));
        var cut=(ProcessPlant)TrialSite.draw(w,new BlockPos(40,198,3),FRACTIONATOR,2,TEAM);
        require(cut.verify(w),"reflux column");
        cut.work.selected="sencly:process/fractional_second";
        transfer(crude,port(cut,LIQUID_IN),"crude_oil",4000);
        cut.energy=1000000;step(w,cut,260);
        var out=port(cut,LIQUID_OUT);
        var synth=(ProcessPlant)TrialSite.draw(w,new BlockPos(56,198,3),REACTION_PLANT,1,TEAM);
        require(synth.verify(w),"fuel reactor");
        synth.work.selected="sencly:process/propellant_reflux";
        transfer(out,port(synth,LIQUID_IN),"light_fraction",1500);
        transfer(out,port(synth,LIQUID_IN),"distillate",1500);
        transfer(gas,port(synth,GAS_IN),"hydrogen",2000);
        require(out.drain(fluid("heavy_oil",1000),SIMULATE).getAmount()==800
            &&out.drain(fluid("distillate",1000),SIMULATE).getAmount()==200,"lost fractions");
        require(synth.itemsPort.insertItem(PlantStock.CATALYST,stack("nickel_mesh",1),false).isEmpty(),"catalyst");
        synth.energy=1000000;step(w,synth,260);
        var yard=(ProcessPlant)TrialSite.draw(w,new BlockPos(75,198,3),SHIPYARD,1,TEAM);
        require(yard.verify(w),"dry dock");
        yard.work.selected="sencly_stellaris:process/first_ship";
        transfer(port(synth,LIQUID_OUT),port(yard,LIQUID_IN),"propellant",4000);
        transfer(gas,port(yard,GAS_IN),"hydrogen",1000);
        require(gas.drain(1,SIMULATE).isEmpty()&&crude.drain(1,SIMULATE).isEmpty()
            &&yard.fluids.supplied(yard.jobs().stream().filter(h->h.id().toString().equals(yard.work.selected)).findFirst().orElseThrow().value(),1),
            "fuel manifold");
        pass("Pumped crude and hydrogen, no flow with broken pipe or power off, two-stage fractionation, reflux and external dry-dock inlets");
        complete=true;
    }
    boolean done(){return complete;}
}
