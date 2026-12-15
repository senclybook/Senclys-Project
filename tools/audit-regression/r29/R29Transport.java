package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid="sencly")
public final class R29Transport {
    private static boolean ran;
    private static final Item[] types={Items.COPPER_INGOT,Items.GOLD_INGOT,Items.IRON_INGOT};
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}

    @SubscribeEvent public static void tick(ServerTickEvent.Post e){
        if(ran || !Boolean.getBoolean("sencly.r29Transport"))return;
        var level=e.getServer().overworld();
        var spawn=level.getSharedSpawnPos();
        var pos=new BlockPos((spawn.getX()&~15)+7,250,(spawn.getZ()&~15)+7);
        if(level.getGameTime()%Machine.STEP!=0 || !level.shouldTickBlocksAt(ChunkPos.asLong(pos)))return;
        ran=true;
        try{
            check(e.getServer().getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"temporary world only");
            for(int i=0;i<4;i++){
                test(level,pos.above(i),i);
            }
            System.out.println("R29_TRANSPORT_PASS four tick orders, splitter 12/12/12, jam recovery, merger 3x36, vanilla barrels");
        }catch(Throwable t){System.out.println("R29_TRANSPORT_FAIL "+t);t.printStackTrace();}
    }
    private static Machine put(ServerLevel l,BlockPos p,Direction d,boolean junction){
        var b=junction?Industry.SPLITTER.get():Industry.BELT.get();
        l.setBlock(p,b.defaultBlockState().setValue(MachineBlock.FACING,d),3);
        return (Machine)l.getBlockEntity(p);
    }
    private static void pulse(List<Machine> order,int n){
        // Drive the real scheduled tick on an eligible game tick, clearing only the once-per-pulse guard.
        for(int k=0;k<n;k++){
            for(var m:order)m.lastStep=Long.MIN_VALUE;
            for(var m:order)m.tick();
        }
    }
    private static void test(ServerLevel l,BlockPos p,int rotation){
        var dirs=new Direction[]{Direction.NORTH,Direction.EAST,Direction.WEST,Direction.SOUTH};
        var junction=put(l,p,Direction.from2DDataValue(rotation),true);
        var order=new ArrayList<Machine>();
        order.add(junction);
        var bins=new Container[4];
        var belts=new Machine[4];
        for(int i=0;i<4;i++){
            var d=dirs[i];
            var end=p.relative(d,2);
            l.setBlock(end,Blocks.BARREL.defaultBlockState(),3);
            bins[i]=(Container)l.getBlockEntity(end);
            belts[i]=put(l,p.relative(d),i==3?d.getOpposite():d,false);
            belts[i].extract=i==3;
            order.add(belts[i]);
        }
        Collections.rotate(order,rotation);
        var src=bins[3];
        src.setItem(0,new ItemStack(types[0],36));
        pulse(order,50);
        check(src.isEmpty(),"source not drained");
        for(int i=0;i<3;i++){
            check(bins[i].countItem(types[0])==12,"split "+rotation+" bin "+i+" count "+bins[i].countItem(types[0]));
            bins[i].clearContent();
        }
        for(int j=0;j<bins[0].getContainerSize();j++)bins[0].setItem(j,new ItemStack(Items.STONE,64));
        src.setItem(0,new ItemStack(types[1],36));
        pulse(order,50);
        check(src.isEmpty()&&bins[0].countItem(types[1])==0&&bins[1].countItem(types[1])==17&&bins[2].countItem(types[1])==17,"blocked lane bypass");
        bins[0].clearContent();
        pulse(order,6);
        check(bins[0].countItem(types[1])==2,"waiting pair not recovered");
        for(int i=0;i<4;i++){
            var d=dirs[i];
            bins[i].clearContent();
            if(i<3)bins[i].setItem(0,new ItemStack(types[i],36));
            l.setBlock(p.relative(d),belts[i].getBlockState().setValue(MachineBlock.FACING,i==3?d:d.getOpposite()),3);
            check(l.getBlockEntity(p.relative(d))==belts[i],"rotation replaced belt");
            belts[i].extract=i<3;
        }
        pulse(order,36);
        int[] n=Arrays.stream(types).mapToInt(src::countItem).sorted().toArray();
        check(n[0]>0&&n[2]-n[0]<=1,"merge fairness "+rotation+" "+Arrays.toString(n));
        pulse(order,110);
        for(int i=0;i<3;i++)check(src.countItem(types[i])==36&&bins[i].isEmpty(),"merge loss "+i);
        for(var m:order)check(m.head.isEmpty()&&m.cargo.isEmpty(),"undrained belt");
    }
}
