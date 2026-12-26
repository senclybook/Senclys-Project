package plan.sencly;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import static plan.sencly.Fixture.*;

/** One 50-segment moving loop and one 50-segment feeder per district. */
final class FieldLine {
    private static final String[] WIRES={"power_cable","plant_cable","grid_cable","transit_cable"};
    private static final String[] LIMITS={"accumulator","plant_cell","grid_cell","transit_cell"};
    private final Machine[] loop=new Machine[50];
    private final ServerLevel w;
    private final BlockPos source,cut;
    private final String wire;
    private final int rating;
    private final PowerGrid.Bank target;
    long supply,use,loss;
    int copper=-1;
    FieldLine(ServerLevel world,BlockPos start,UUID team,int index){
        w=world;
        var p=start.offset(1,0,1);
        int count=0;
        var id=switch(index%3){case 1->Industry.TIMING;case 2->Industry.MAGLEV;default->Industry.BELT;};
        for(Direction out:List.of(Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.NORTH)){
            for(int step=0;step<(out.getAxis()==Direction.Axis.X?13:12);step++){
                require(w.getBlockState(p).isAir(),"belt obstacle "+p);
                w.setBlock(p,id.get().defaultBlockState().setValue(MachineBlock.FACING,out),18);
                var belt=(Machine)entity(w,p);
                belt.operator=team;belt.setChanged();loop[count++]=belt;
                p=p.relative(out);
            }
        }
        require(count==50&&p.equals(start.offset(1,0,1)),"loop layout");
        int band=index%4;
        source=start.offset(0,-5,1);
        wire="sencly:"+WIRES[band];rating=GridPhysics.rating(band);
        var route=new ArrayList<BlockPos>();
        p=source;
        for(int row=0;row<4;row++){
            if(row!=0){route.add(p=p.south());route.add(p=p.south());}
            for(int n=0;n<(row==0?14:row==3?4:13);n++)route.add(p=p.relative(row%2==0?Direction.EAST:Direction.WEST));
        }
        require(route.size()==50,"wire layout "+route.size());
        cut=route.get(25);
        for(var at:route)place(w,at,wire);
        target=(PowerGrid.Bank)place(w,p.west(),"sencly:"+LIMITS[band]);
        require(GridRouter.network(w,source.east()).nodes.size()==50,"grid setup");
    }
    void load(){
        for(int i=0;i<loop.length;i++){
            var belt=loop[i];
            belt.cargo=new ItemStack(i==0?Items.RAW_COPPER:Items.RAW_IRON);
            if(i%5!=0)belt.head=new ItemStack(Items.RAW_IRON);
            belt.entry=loop[(i+49)%50].direction();
            belt.sync();
        }
    }
    void connect(boolean live){
        if(live)place(w,cut,wire);
        else require(w.removeBlock(cut,false),"line stayed connected");
    }
    void power(boolean connected){
        int paid=GridRouter.distribute(w,source,source.east(),rating,false,false);
        int work=target.extractEnergy(rating,false);
        var c=GridRouter.network(w,source.east());
        if(!connected){
            require(paid==0&&work==0&&c.nodes.size()<50,"power crossed the break");
            return;
        }
        if(c.nodes.size()!=50||paid!=rating||work<=0||work+c.meter.loss!=paid)
            throw new AssertionError("line "+source+" "+paid+" "+work+" "+c.meter.loss+" "+c.nodes.size());
        supply+=paid;loss+=c.meter.loss;use+=work;
    }
    void verify(boolean checkMotion){
        int n=0,marker=0,old=copper;
        for(int i=0;i<100;i++){
            var stack=i%2==0?loop[i/2].cargo:loop[i/2].head;
            if(stack.isEmpty())continue;
            if(stack.is(Items.RAW_COPPER)){marker++;copper=i;}
            else require(stack.is(Items.RAW_IRON),"wrong cargo");
            n+=stack.getCount();
        }
        require(n==90&&marker==1,"belt conservation");
        require(!checkMotion||old!=copper,"loop stalled "+source+" @"+old);
        require(supply==use+loss&&target.getEnergyStored()==0,"FE held at sink");
    }
}
