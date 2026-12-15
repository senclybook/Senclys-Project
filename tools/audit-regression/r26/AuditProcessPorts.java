package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;

/** Opt-in test only: run in a disposable audit-probe world with -Dsencly.auditProcessPorts=true. */
@EventBusSubscriber(modid="sencly")
public final class AuditProcessPorts {
    static void check(boolean b, String m) { if (!b) throw new AssertionError(m); }

    @SubscribeEvent public static void run(ServerStartedEvent e) {
        if (!Boolean.getBoolean("sencly.auditProcessPorts")) return;
        try {
            check(e.getServer().getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"), "disposable world required");
            var l = e.getServer().overworld();
            var spawn = l.getSharedSpawnPos();
            var p = new BlockPos((spawn.getX() & ~15)+7, 210, (spawn.getZ() & ~15)+7);
            l.getChunkAt(p);
            boolean lab = probe(l, p, true);
            boolean chem = probe(l, p.above(12), false);
            check(lab && chem, "stale process endpoint");
            System.out.println("R26_PROCESS_PORTS_PASS");
        } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("R26_PROCESS_PORTS_FAIL " + t);
        }
    }

    static boolean probe(ServerLevel l, BlockPos p, boolean lab) {
        var bp = lab ? MultiblockBlueprint.MATRIX_TOWER : MultiblockBlueprint.CHEMICAL_TOWER;
        for (var s : bp.slotsForTiers(1)) {
            var pos = MultiblockHost.toBlockPos(MultiblockBlueprint.Facing.NORTH.toWorld(MultiblockHost.toPos(p), s.lx(), s.ly(), s.lz()));
            l.setBlockAndUpdate(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse(s.preferredBlockId())).defaultBlockState());
        }
        var state = l.getBlockState(p);
        var old = l.getBlockEntity(p);
        var host = (MultiblockHost) old;
        check(host.checkAndUpdate(l).formed(), "formation");
        if (lab) ((MatrixManufacturer)old).toggle();
        var io = l.getCapability(Capabilities.ItemHandler.BLOCK, p, Direction.NORTH);
        var fe = l.getCapability(Capabilities.EnergyStorage.BLOCK, p, Direction.UP);
        var inventory = (WorldlyContainer)old;
        var input = lab ? Items.GLASS : Items.COAL;
        int out = lab ? 8 : 7;
        check(io != null && fe != null && io.insertItem(0,new ItemStack(input,2),false).isEmpty() && fe.receiveEnergy(100,false)==100, "old port before replacement");
        l.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        l.setBlockAndUpdate(p, state);
        var fresh = l.getBlockEntity(p);
        check(old.isRemoved() && fresh != old && ((MultiblockHost)fresh).checkAndUpdate(l).formed(), "new formation");
        if (lab) ((MatrixManufacturer)fresh).toggle();
        var current = l.getCapability(Capabilities.ItemHandler.BLOCK, p, Direction.NORTH);
        var power = l.getCapability(Capabilities.EnergyStorage.BLOCK, p, Direction.UP);
        int simItems = 3 - io.insertItem(0,new ItemStack(input,3),true).getCount();
        int accepted = 3 - io.insertItem(0,new ItemStack(input,3),false).getCount();
        int simPower = fe.receiveEnergy(25,true), charged = fe.receiveEnergy(25,false);
        check(current.getStackInSlot(0).isEmpty() && power.getEnergyStored()==0, "stale call leaked into new machine");
        // Removal drops contents. Seed a sentinel only on the detached instance to exercise read/extraction guards separately.
        inventory.setItem(out,new ItemStack(Items.IRON_INGOT,2));
        boolean staleRead = !io.getStackInSlot(out).isEmpty();
        int simOut = io.extractItem(out,1,true).getCount(), extracted = io.extractItem(out,1,false).getCount();
        boolean sided = inventory.canPlaceItemThroughFace(0,new ItemStack(input),Direction.UP) ||
            inventory.canTakeItemThroughFace(out,new ItemStack(Items.IRON_INGOT),Direction.DOWN);
        check(current.insertItem(0,new ItemStack(input,3),false).isEmpty() && current.getStackInSlot(0).getCount()==3 &&
            power.receiveEnergy(25,false)==25 && power.getEnergyStored()==25, "replacement blocked");
        ((WorldlyContainer)fresh).setItem(out,new ItemStack(Items.IRON_INGOT,2));
        check(current.extractItem(out,1,false).getCount()==1 && current.getStackInSlot(out).getCount()==1,"fresh extraction");
        System.out.printf("R26_PROCESS_PORTS %s old simulated=%d/%d actual=%d/%d sentinelRead=%s sentinelExtract=%d/%d sided=%s new=3/25%n",
            lab?"matrix":"chemical",simItems,simPower,accepted,charged,staleRead,simOut,extracted,sided);
        return simItems==0 && simPower==0 && accepted==0 && charged==0 && !staleRead && simOut==0 && extracted==0 &&
            !sided && !io.isItemValid(0,new ItemStack(input)) && !fe.canReceive() && fe.getEnergyStored()==0 &&
            host.multiblockItems()==null && host.receiveMultiblockEnergy(25,false)==0;
    }
}
