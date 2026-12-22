package plan.sencly;

import static plan.sencly.Fixture.*;
import static plan.sencly.GridPhysics.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.capabilities.Capabilities;

final class GridProbe {
    private static final String[] LINES={"power_cable","plant_cable","grid_cable","transit_cable"};
    private static final String[] CELLS={"accumulator","plant_cell","grid_cell","transit_cell"};
    static void inspect(ServerLevel w){
        int span=80;
        int losses=0;
        for(int band=0;band<4;band++){
            int amount=rating(band);
            BlockPos source=new BlockPos(2,274,2+band*3);
            String cable="sencly:"+LINES[band];
            for(int i=1;i<=span;i++)place(w,source.east(i),cable);
            var sink=(PowerGrid.Bank)place(w,source.east(span+1),"sencly:"+CELLS[band]);
            var feed=w.getCapability(Capabilities.EnergyStorage.BLOCK,source.east(),Direction.WEST);
            require(feed!=null,"cable has no input "+band);
            var c=GridRouter.network(w,source.east());
            require(c.nodes.size()==span&&c.tier==band,"span "+band);
            int quote=feed.receiveEnergy(amount*2,true);
            require(sink.getEnergyStored()==0&&c.meter.used==0,"simulation was not pure");
            int paid=feed.receiveEnergy(amount*2,false);
            require(paid==quote&&paid==amount,"circuit limit "+band+" "+paid+" != "+quote);
            int delivered=sink.getEnergyStored();
            require(delivered==deliver(amount,efficiency(span,band,false))
                &&delivered+c.meter.loss==paid&&c.meter.used==paid,"loss mismatch "+band);
            losses+=c.meter.loss;
            require(feed.receiveEnergy(amount,false)==0,"second debit at full load");
            var joint=source.east(45);
            w.removeBlock(joint,false);
            require(!c.live&&feed.receiveEnergy(amount,false)==0,"stale circuit");
            place(w,joint,cable);
            require(GridRouter.network(w,source.east()).nodes.size()==span,"reconnect");
            var data=saved(w,sink.getBlockPos());
            data.putInt("Reserve",50);
            restore(w,sink.getBlockPos(),data);
            require(sink.extractEnergy(amount,false)==0&&sink.getEnergyStored()==delivered,"bank reserve");
        }
        var p=new BlockPos(6,267,6);
        var step=(Substation.Unit)place(w,p,"sencly:transformer");
        var nbt=saved(w,p);
        nbt.putUUID("team",TEAM);restore(w,p,nbt);
        var in=w.getCapability(Capabilities.EnergyStorage.BLOCK,p,step.out().getOpposite());
        require(in!=null&&w.getCapability(Capabilities.EnergyStorage.BLOCK,p,step.out())==null,"transformer direction");
        var storage=(PowerGrid.Bank)place(w,p.relative(step.out()),"sencly:plant_cell");
        for(int j=0;j<1000;j++)require(in.receiveEnergy(1,false)==1,"small debit");
        require(in.receiveEnergy(10,true)==0&&step.getEnergyStored()==960,"converter rounding");
        step.tick(w);
        require(storage.getEnergyStored()==960&&step.getEnergyStored()==0,"step-up");
        var start=p.above(3);
        place(w,start.east(),"sencly:power_cable");
        var wrong=(PowerGrid.Bank)place(w,start.east(2),"sencly:grid_cell");
        require(GridRouter.distribute(w,start,start.east(),1000,false,false)==0&&wrong.getEnergyStored()==0
            &&GridRouter.network(w,start.east()).meter.mismatch,"voltage rejection");
        var plant=p.above(5);
        var miner=(Machine)place(w,plant.east(),"sencly:miner");
        var spare=(PowerGrid.Bank)place(w,plant.west(),"sencly:accumulator");
        int debit=GridRouter.distribute(w,plant,null,250,false,false);
        require(miner.drive.getEnergyStored()==250&&debit==250&&spare.getEnergyStored()==0,"battery before drill");
        pass("Four 80-segment circuits, loss accounted "+losses+" FE, buffer reserve, disconnect, 96% conversion and load priority");
    }
}
