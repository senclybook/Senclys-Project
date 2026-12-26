package plan.sencly;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import static plan.sencly.Fixture.*;

/** No precharge. All input energy must be accounted for by fuel burnt by the real generator tickers. */
final class GeneratorProbe {
    private static final String[] BANK={"accumulator","plant_cell","grid_cell","transit_cell"};
    private static final String[] PLANT={"thermal_generator","gas_turbine","combined_cycle","stellar_generator"};
    private static final int[] POWER={180,2400,9600,48000};
    private static final int[] PERIOD={800,260,260,1200};
    private final PowerGrid.Bank[] sinks=new PowerGrid.Bank[4];
    private final List<Input> inputs=new ArrayList<>();
    private final ServerLevel w;
    private int ticks,startup;
    private record Input(int band,BlockPos at,IEnergyStorage source,IItemHandler fuel,int initial){}
    GeneratorProbe(ServerLevel world){
        w=world;
        for(int band=0;band<4;band++){
            var pos=new BlockPos(5,259,2+band*3);
            sinks[band]=(PowerGrid.Bank)place(w,pos,"sencly:"+BANK[band]);
            for(var dir:band==0?Direction.values():new Direction[]{Direction.EAST,Direction.WEST}){
                var point=pos.relative(dir);
                var engine=place(w,point,"sencly:"+PLANT[band]);
                ItemStack fuel;
                IItemHandler rack;
                if(band==0){
                    fuel=new ItemStack(Items.COAL_BLOCK,2);
                    rack=(IItemHandler)engine;
                }else{
                    var tag=saved(w,point);tag.putUUID("team",TEAM);
                    restore(w,point,tag);
                    fuel=band==3?stack("antimatter_fuel_rod",1):stack("fuel_pellet",5);
                    rack=((Substation.Unit)engine).fuel;
                }
                int n=fuel.getCount();
                require(rack.insertItem(0,fuel,false).isEmpty(),"fuel refused "+band);
                inputs.add(new Input(band,point,(IEnergyStorage)engine,rack,n));
            }
        }
    }
    void tick(){
        if(ticks>=1200)return;
        // The restored chunk may accept placements one tick before its block
        // entity list is ticking. Never skip a tick that burned any fuel.
        if(ticks==0&&inputs.stream().allMatch(i->i.fuel.getStackInSlot(0).getCount()==i.initial)){
            require(++startup<=20,"generator tickers never started "+details());
            return;
        }
        ticks++;
        for(int b=0;b<4;b++){
            int rated=GridPhysics.rating(b);
            int actual=sinks[b].extractEnergy(rated,false);
            if(actual!=rated||sinks[b].getEnergyStored()!=0)throw new AssertionError("supply "+actual+"/"+rated+" at "+ticks+" "+details());
        }
        if(ticks==1200){
            long[] balance=new long[4];
            for(var line:inputs){
                int b=line.band;
                int elapsed=PERIOD[b]*(line.initial-line.fuel.getStackInSlot(0).getCount())
                    -saved(w,line.at).getInt(b==0?"BurnTicks":"Burn");
                require(elapsed>0&&elapsed<=1200,"fuel ledger "+elapsed);
                balance[b]+=(long)elapsed*POWER[b]-line.source.getEnergyStored();
            }
            for(int b=0;b<4;b++)require(balance[b]==1200L*GridPhysics.rating(b),"energy balance "+Arrays.toString(balance));
            pass("Exactly 1200 ticks per grade. Twelve fueled generators, no initial charge, net FE "+Arrays.toString(balance));
        }
    }
    private String details(){
        return "time="+w.getGameTime()+" startup="+startup+" stock="
            +Arrays.stream(sinks).map(PowerGrid.Bank::getEnergyStored).toList()
            +" producers="+inputs.stream().map(i->i.source.getEnergyStored()+"/"+i.fuel.getStackInSlot(0).getCount()).toList();
    }
    boolean running(){return ticks>0;}
    boolean done(){return ticks==1200;}
}
