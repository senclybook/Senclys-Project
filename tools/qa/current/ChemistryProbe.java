package plan.sencly;

import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.research.Research;
import static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.*;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;
import static plan.sencly.PlantStock.OUTPUT;
import static plan.sencly.PlantStock.SIZE;
import static plan.sencly.PlantWork.Status.*;
import static plan.sencly.Fixture.*;

final class ChemistryProbe {
    static FluidStack fluid(String id,int amount){
        var media=BuiltInRegistries.FLUID.getOptional(ResourceLocation.parse("sencly:"+id)).orElseThrow();
        return new FluidStack(media,amount);
    }
    static void step(ServerLevel w,ProcessPlant p,int count){
        for(int i=0;i<count;i++){
            // Same server tick. Force order admission past the idle polling interval in this isolated probe.
            if(p.work.running.isEmpty())p.work.state=WORKING;
            p.work.state=p.work.advance(w);
        }
    }
    static void inspect(ServerLevel w){
        var cell=(ProcessPlant)place(w,new BlockPos(2,281,4),"sencly:electrolyzer");
        cell.team=OTHER;
        require(!cell.verify(w)&&!cell.canReceive(),"unresearched electrolysis");
        cell.team=TEAM;
        require(cell.verify(w),"electrolyzer access");
        cell.work.selected="sencly:process/water_split";
        var water=new FluidStack(Fluids.WATER,1000);
        var intake=cell.fluids.face(LIQUID_IN);
        require(cell.fluids.face(GAS_IN).fill(water,EXECUTE)==0,"water in gas line");
        require(intake.fill(water,SIMULATE)==1000&&cell.fluids.empty(),"fluid simulation mutated tanks");
        require(intake.fill(water,EXECUTE)==1000,"water fill");
        require(intake.drain(1000,EXECUTE).isEmpty(),"automated feed siphon");
        cell.energy=8100;
        step(w,cell,60);
        require(cell.energy==0 && cell.work.progress>50000 && intake.getFluidInTank(0).getAmount()==1000,"interrupted split");
        var snapshot=saved(w,cell.getBlockPos());
        int work=cell.work.progress;
        restore(w,cell.getBlockPos(),snapshot);
        require(cell.verify(w)&&cell.work.progress==work,"electrolyzer resume");
        cell.energy=7900;
        step(w,cell,50);
        var gas=cell.fluids.face(GAS_OUT);
        require(cell.energy==0&&cell.fluids.face(LIQUID_OUT).drain(1000,EXECUTE).isEmpty(),"power total or gas leak");
        for(var product:new FluidStack[]{fluid("oxygen",500),fluid("hydrogen",1000)}){
            require(gas.drain(product,SIMULATE).getAmount()==product.getAmount(),"simulation "+product);
            require(gas.drain(product,EXECUTE).getAmount()==product.getAmount(),"output "+product);
        }
        require(cell.fluids.empty(),"remaining contents after electrolysis");

        var wash=(ProcessPlant)TrialSite.draw(w,new BlockPos(3,236,21),MultiblockBlueprint.WASH_PLANT,1,TEAM);
        require(wash.verify(w),"washer");
        wash.work.selected="sencly:process/iron_wash";
        require(wash.itemsPort.insertItem(0,new ItemStack(Items.RAW_IRON,8),false).isEmpty(),"iron feed");
        require(wash.fluids.face(LIQUID_IN).fill(water,EXECUTE)==1000,"wash water");
        wash.energy=22400;
        step(w,wash,70);
        require(wash.energy==0&&wash.getItem(0).isEmpty()&&wash.countItem(ProductionParts.item("iron_concentrate"))==12
            &&wash.countItem(ProductionParts.item("mixed_tailings"))==2,"parallel wash "+wash.work.state);
        require(wash.fluids.face(LIQUID_OUT).drain(fluid("spent_wash",1000),EXECUTE).getAmount()==700
            &&wash.fluids.empty(),"wastewater");
        var reactor=(ProcessPlant)TrialSite.draw(w,new BlockPos(24,236,21),MultiblockBlueprint.REACTION_PLANT,1,TEAM);
        require(reactor.verify(w),"reactor");
        reactor.work.selected="sencly:process/polymerization";
        var ethylene=fluid("ethylene",1000);
        var in=reactor.fluids.face(GAS_IN);
        require(in.fill(ethylene,EXECUTE)==1000,"ethylene");
        reactor.energy=500000;
        step(w,reactor,2);
        require(reactor.work.state==CATALYST&&reactor.energy==500000,"catalyst gate "+reactor.work.state);
        var tool=stack("polymer_catalyst",1);
        require(reactor.itemsPort.insertItem(PlantStock.CATALYST,tool,false).isEmpty(),"catalyst socket");
        reactor.work.heatSetting=1;
        step(w,reactor,1);
        require(reactor.work.state==OFFLINE&&reactor.work.progress==0,"unsafe temperature");
        reactor.work.heatSetting=0;
        step(w,reactor,45);
        require(reactor.work.progress>0&&reactor.work.kelvin>=345&&reactor.work.bar>=20,"automatic conditioning "+reactor.work.state);
        int paid=reactor.energy;
        reactor.setItem(PlantStock.CATALYST,ItemStack.EMPTY);
        step(w,reactor,5);
        require(reactor.work.state==CATALYST&&reactor.energy==paid,"unpaid catalyst");
        reactor.setItem(PlantStock.CATALYST,tool);
        for(int i=OUTPUT;i<SIZE;i++)reactor.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        step(w,reactor,120);
        require(reactor.work.state==PRODUCT&&in.getFluidInTank(0).getAmount()==1000,"product jam lost material");
        paid=reactor.energy;
        var pos=reactor.getBlockPos();
        var held=saved(w,pos);
        restore(w,pos,held);require(reactor.verify(w),"restart");
        reactor.setItem(OUTPUT,ItemStack.EMPTY);
        step(w,reactor,1);
        require(reactor.energy==paid&&in.getFluidInTank(0).isEmpty()&&reactor.getItem(OUTPUT).getCount()==10
            &&reactor.getItem(OUTPUT).is(ProductionParts.item("polyethylene")),"atomic settlement");
        require(saved(w,pos).getCompound("Catalysis").getInt("sencly:polymer_catalyst")==1,"wear");
        require(Research.hasEvent(w,TEAM,"order_process_polymerization")&&!Research.hasEvent(w,OTHER,"order_process_polymerization"),"reactor proof");
        pass("Electrolyzer 16000 FE, double wash, material and gas ports, polymerization temperature, pressure, catalyst, blocked product and paid-work restart");
    }
}
