package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import plan.sencly.multiblock.*;

@EventBusSubscriber(modid="sencly")
public final class R29Multi {
    static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    static ChemicalTower.ReactorBE build(ServerLevel level, BlockPos pos) {
        for (var s : MultiblockBlueprint.CHEMICAL_TOWER.slotsForTiers(1)) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(s.preferredBlockId()));
            level.setBlockAndUpdate(pos.offset(s.lx(),s.ly(),s.lz()), block.defaultBlockState());
        }
        return (ChemicalTower.ReactorBE)level.getBlockEntity(pos);
    }
    @SubscribeEvent public static void run(ServerStartedEvent e) {
        if (!Boolean.getBoolean("sencly.r29Multi") || !"audit-probe".equals(e.getServer().getWorldData().getLevelName())) return;
        try {
            var l=e.getServer().overworld();
            var spawn=l.getSharedSpawnPos();
            var p=new BlockPos((spawn.getX()&~15)+5,222,(spawn.getZ()&~15)+5);
            l.getChunkAt(p);
            var a=build(l,p);
            var b=build(l,p.east(2));
            var item=p.east().below();
            var energy=item.south();
            l.setBlockAndUpdate(item,MultiblockBlocks.ITEM_HATCH.get().defaultBlockState());
            l.setBlockAndUpdate(energy,MultiblockBlocks.ENERGY_HATCH.get().defaultBlockState());
            var left=a.checkAndUpdate(l);
            var right=b.checkAndUpdate(l);
            check(left.formed() && right.formed() && left.itemHatches().size()==1 && left.energyHatches().size()==1,"shared wall fixture");
            boolean stock=Boolean.getBoolean("sencly.r29Stock");
            check(right.itemHatches().size()==(stock?1:0) && right.energyHatches().size()==(stock?1:0),"false projection counts");
            check(MultiblockHost.ownsHatch(b,item,false)==stock && MultiblockHost.ownsHatch(b,energy,true)==stock,"false ownership");
            var port=l.getCapability(Capabilities.ItemHandler.BLOCK,item,Direction.DOWN);
            check(port!=null && port.insertItem(0,new ItemStack(Items.COAL,3),false).isEmpty() && a.getItem(0).getCount()==3 && b.getItem(0).isEmpty(),"wrong first destination");
            var wall=p.west();
            var old=l.getBlockState(wall);
            l.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
            check(!a.checkAndUpdate(l).formed() && port.getSlots()==0,"break did not release");
            right=b.checkAndUpdate(l);
            check(right.formed() && right.itemHatches().size()==1 && right.energyHatches().size()==1,"no takeover");
            l.setBlockAndUpdate(wall,old);
            left=a.checkAndUpdate(l);
            check(left.formed() && left.itemHatches().size()==(stock?1:0) && left.energyHatches().size()==(stock?1:0),"rebuild counts");
            check(port.insertItem(0,new ItemStack(Items.COAL,2),false).isEmpty() && b.getItem(0).getCount()==2 && a.getItem(0).getCount()==3,"wrong second destination");
            System.out.println("R29_MULTI_PASS stock="+stock+" nonowner item/energy="+left.itemHatches().size()+"/"+left.energyHatches().size()+" cargo A=3 B=2");
        } catch(Throwable t) { t.printStackTrace(); System.out.println("R29_MULTI_FAIL "+t); }
    }
}
