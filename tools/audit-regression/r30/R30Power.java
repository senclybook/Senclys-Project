package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid="sencly")
public final class R30Power {
    static void check(boolean ok,String msg) { if (!ok) throw new AssertionError(msg); }
    static void test(ServerLevel w,BlockPos p,boolean wind) {
        w.setBlockAndUpdate(p,wind ? TieredPower.WIND_BLOCK.get().defaultBlockState() : TieredPower.SOLAR_BLOCK.get().defaultBlockState());
        TieredPower.GeneratorBE g=(TieredPower.GeneratorBE)w.getBlockEntity(p);
        int rated=g.produce(w);
        check(rated>1,"no generation "+p);
        g.tickServer(w);
        check(g.stored==rated && g.lastOutput==rated,"normal");
        g.stored=g.capacity()-1;
        g.tickServer(w);
        CompoundTag jade=new CompoundTag();
        g.writeJade(jade);
        int out=jade.getInt("Out");
        System.out.println("R30_POWER_REPORT wind="+wind+" rated="+rated+" near-full gain="+(g.stored-g.capacity()+1)+" displayed="+out);
        check(g.stored==g.capacity() && out==(Boolean.getBoolean("sencly.r30Stock") ? rated : 1),"near-full");
        g.tickServer(w);
        check(g.lastOutput==0 && g.stored==g.capacity(),"full");
        g.stored=0;
        w.setBlockAndUpdate(p.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        g.tickServer(w);
        check(g.lastOutput==0 && g.stored==0,"paused");
        w.removeBlock(p.west(),false);
        w.removeBlock(p,false);
    }
    static void thermalControl(ServerLevel w,BlockPos p) {
        w.setBlockAndUpdate(p,TieredPower.THERMAL_BLOCK.get().defaultBlockState());
        var generator=(TieredPower.ThermalBE)w.getBlockEntity(p);
        var coal=new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL);
        check(generator.insertItem(0,coal,false).isEmpty(),"thermal load");
        generator.stored=generator.capacity()-1;
        generator.tickServer(w);
        check(generator.lastOutput==0 && generator.remaining==0 && generator.fuel.getCount()==1,
            "thermal must wait until one full output fits");
        generator.stored=generator.capacity()-TieredPower.THERMAL_RATE;
        generator.tickServer(w);
        check(generator.stored==generator.capacity() && generator.lastOutput==TieredPower.THERMAL_RATE
            && generator.fuel.isEmpty() && generator.remaining==79,"thermal boundary unchanged");
        System.out.println("R30_POWER_THERMAL_PASS waited before burning, then stored a full 180 FE tick");
        w.removeBlock(p,false);
    }
    @SubscribeEvent public static void start(ServerStartedEvent e) {
        if (!Boolean.getBoolean("sencly.r30Power")) return;
        try {
            check(e.getServer().getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"disposable only");
            var w=e.getServer().overworld();
            var s=w.getSharedSpawnPos();
            var p=new BlockPos((s.getX()&~15)+7,230,(s.getZ()&~15)+7);
            w.getChunkAt(p);
            test(w,p,true);
            if (w.isDay()) test(w,p.east(3),false);
            thermalControl(w,p.east(6));
            System.out.println("R30_POWER_PASS solarTested="+w.isDay());
        } catch(Throwable t) {
            t.printStackTrace();
            System.out.println("R30_POWER_FAIL "+t);
        }
    }
}
