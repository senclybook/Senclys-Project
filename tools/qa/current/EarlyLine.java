package plan.sencly;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import plan.sencly.research.Research;
import static net.minecraft.core.Direction.*;
import static plan.sencly.Fixture.*;

/** A production line driven by the real block entity tickers, including a deliberate jam. */
final class EarlyLine {
    final List<Machine> line=new ArrayList<>();
    final List<OreCell> ore=new ArrayList<>();
    final ServerLevel level;
    final Warehouse.Stock east,south;
    final Machine turn;
    final BlockPos gap=pos(8,7);
    int diverted,loose,cut,first,steady;
    private static BlockPos pos(int x,int z){return new BlockPos(x,246,z);}
    private Machine add(int x,int z,Block block,Direction dir){
        var at=pos(x,z);
        require(level.setBlock(at,block.defaultBlockState().setValue(MachineBlock.FACING,dir),3),"machine "+at);
        var device=(Machine)entity(level,at);
        device.operator=TEAM;
        line.add(device);
        return device;
    }
    EarlyLine(ServerLevel world){
        level=world;
        require(Production.get(world).equals(Production.STANDARD),"unexpected defaults");
        for(int x:new int[]{2,6}){
            for(int z:new int[]{2,6}){
                var cell=(OreCell)place(world,pos(x,z).below(),"sencly:iron_deposit");
                long t=world.getGameTime();
                require(cell.take(Production.FREE,t,50000)&&cell.left(Production.STANDARD,t)==10000,"unlimited profile changed finite reserve");
                require(!cell.take(Production.STANDARD,t,10001),"negative ore");
                ore.add(cell);
                var d=z==2?SOUTH:NORTH;
                add(x,z,Industry.MINER.get(),d);
                add(x,z+d.getStepZ(),Industry.BELT.get(),d);
            }
            var d=x==2?EAST:WEST;
            add(x,4,Industry.SPLITTER.get(),d);
            add(x+d.getStepX(),4,Industry.BELT.get(),d);
        }
        add(4,4,Industry.SPLITTER.get(),SOUTH);
        for(int z=5;z<=6;z++)add(4,z,Industry.BELT.get(),SOUTH);
        for(int x=4;x<9;x++)add(x,7,Industry.BELT.get(),EAST);
        turn=add(9,7,Industry.BELT.get(),EAST);
        add(10,7,Industry.SPLITTER.get(),EAST);
        east=(Warehouse.Stock)place(world,pos(11,7),"sencly:warehouse");
        south=(Warehouse.Stock)place(world,pos(10,8),"sencly:warehouse");
        require(east.getContainerSize()==54 && south.getContainerSize()==54,"two industrial split destinations");
    }
    private int mined(){
        return ore.stream().mapToInt(cell->10000-cell.left(Production.STANDARD,level.getGameTime())).sum();
    }
    private int buffered(){
        return line.stream().mapToInt(c->c.cargo.getCount()+c.head.getCount()).sum();
    }
    private int delivered(){return east.countItem(Items.RAW_IRON)+south.countItem(Items.RAW_IRON);}
    boolean tick(int t){
        require(mined()==buffered()+delivered()+loose,"item imbalance at "+t+" "+mined()+" "+buffered()+" "+delivered()+" "+loose);
        if(delivered()>0&&first==0)first=t;
        // 10 belts, two half-block steps each, plus drill startup and splitter ticks.
        if(t==140){
            steady=delivered();
            require(first>=116&&first<=135&&mined()==28&&steady>0,"starter latency "+first+" / "+mined());
        }
        if(t==240){
            require(mined()==48&&delivered()-steady==20,"five seconds at line rate "+(delivered()-steady));
            level.setBlock(turn.getBlockPos(),turn.getBlockState().setValue(MachineBlock.FACING,NORTH),3);
            diverted=delivered();
        }
        if(t==300){
            require(turn.blocked&&delivered()<=diverted+2,"blocked exit lost back pressure");
            var belt=(Machine)entity(level,gap);
            int saved=belt.cargo.getCount()+belt.head.getCount();
            require(saved>0,"expected loaded belt at detachment");
            line.remove(belt);
            level.removeBlock(gap,false);
            for(var entity:level.getEntitiesOfClass(ItemEntity.class,new AABB(gap).inflate(1))){
                if(!entity.getItem().is(Items.RAW_IRON))continue;
                loose+=entity.getItem().getCount();
                entity.discard();
            }
            require(loose==saved,"detached belt lost cargo");
            add(8,7,Industry.BELT.get(),EAST);
            level.setBlock(turn.getBlockPos(),turn.getBlockState().setValue(MachineBlock.FACING,EAST),3);
        }
        if(t==380){
            cut=mined();
            require(cut==76,"four drills at one per second: "+cut);
            Route.get(level).production=Production.HARD;
        }
        if(t<660&&!(t>=420&&buffered()==0))return false;
        Route.get(level).production=Production.STANDARD;
        require(buffered()==0&&mined()==cut&&delivered()+loose==cut,"failed to drain after loss of power");
        require(Math.abs(east.countItem(Items.RAW_IRON)-south.countItem(Items.RAW_IRON))<=1,"uneven splitter");
        for(var key:List.of("mine_iron","belt_delivery","diverted"))
            require(Research.hasEvent(level,TEAM,key)&&!Research.hasEvent(level,OTHER,key),"receipt "+key);
        pass("Four drills, first at "+first+", 20 in 100 ticks, 76 raw iron, merger, elbow, jam, detach and recover "+loose+", shutoff, balanced split at tick "+t);
        return true;
    }
}
