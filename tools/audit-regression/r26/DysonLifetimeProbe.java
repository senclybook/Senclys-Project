package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Test-only. Compile into a disposable Core and set -Dsencly.dysonProbe=true, level-name=audit-probe. */
@EventBusSubscriber(modid = "sencly")
public final class DysonLifetimeProbe {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    private static boolean inspect(ServerLevel level, BlockPos pos, boolean ejector) {
        var state = ejector ? DysonSwarm.RAIL_EJECTOR.get().defaultBlockState() : DysonSwarm.RAY_RECEIVER.get().defaultBlockState();
        var input = new ItemStack(ejector ? DysonSwarm.SOLAR_SAIL.get() : DysonSwarm.GRAVITON_LENS.get(), 3);
        level.setBlockAndUpdate(pos, state);
        var old = level.getBlockEntity(pos);
        var cargo = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.UP);
        var fe = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.WEST);
        check(old != null && cargo != null && fe != null, "missing live interfaces");
        check(cargo.insertItem(0, input.copy(), true).isEmpty() && cargo.getStackInSlot(0).isEmpty(), "live simulation");
        if (ejector) {
            check(fe.receiveEnergy(80, false) == 80, "load live ejector");
        } else {
            var nbt = old.saveWithoutMetadata(level.registryAccess());
            nbt.putInt("Energy", 80);
            old.loadWithComponents(nbt, level.registryAccess());
            check(fe.extractEnergy(5, true) == 5 && fe.getEnergyStored() == 80, "live receiver");
        }
        check(level.removeBlock(pos, false) && level.setBlockAndUpdate(pos, state), "replace");
        var next = level.getBlockEntity(pos);
        var fresh = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.UP);
        var newFE = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.WEST);
        check(old.isRemoved() && next != null && next != old && fresh != null && fresh != cargo && newFE != null && newFE != fe, "identity");
        boolean advertises = cargo.isItemValid(0, input) || fe.canReceive() || fe.canExtract();
        int seen = fe.getEnergyStored();
        int sim = 3 - cargo.insertItem(0, input.copy(), true).getCount();
        int real = 3 - cargo.insertItem(0, input.copy(), false).getCount();
        int simPower = ejector ? fe.receiveEnergy(25, true) : fe.extractEnergy(25, true);
        int power = ejector ? fe.receiveEnergy(25, false) : fe.extractEnergy(25, false);
        check(fresh.getStackInSlot(0).isEmpty() && newFE.getEnergyStored() == 0, "new device contaminated");
        check(fresh.insertItem(0, input.copy(), false).isEmpty() && fresh.getStackInSlot(0).getCount() == 3, "fresh items");
        if (ejector) {
            check(newFE.receiveEnergy(25, false) == 25 && newFE.getEnergyStored() == 25, "fresh ejector");
        } else {
            var nbt = next.saveWithoutMetadata(level.registryAccess());
            nbt.putInt("Energy", 80);
            next.loadWithComponents(nbt, level.registryAccess());
            check(newFE.extractEnergy(25, false) == 25 && newFE.getEnergyStored() == 55, "fresh receiver");
        }
        System.out.printf("R26_DYSON %s stale advertised=%s seenFE=%d simItems=%d items=%d simFE=%d FE=%d fresh=OK%n",
            ejector ? "ejector" : "receiver", advertises, seen, sim, real, simPower, power);
        return !advertises && seen == 0 && sim == 0 && real == 0 && simPower == 0 && power == 0 && cargo.getStackInSlot(0).isEmpty();
    }

    @SubscribeEvent public static void run(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.dysonProbe")) return;
        var server = event.getServer();
        if (!server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe")) return;
        try {
            ServerLevel l = server.overworld();
            BlockPos p = l.getSharedSpawnPos().atY(l.getMaxBuildHeight() - 12);
            check(inspect(l, p, true) & inspect(l, p.south(3), false), "removed interfaces remained active");
            System.out.println("R26_DYSON_PASS");
        } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("R26_DYSON_FAIL " + t);
        } finally {
            System.out.println("R26_DYSON_END");
        }
    }
}
