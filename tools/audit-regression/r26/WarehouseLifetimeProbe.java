package plan.sencly;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** Inject only in a disposable audit-probe world. -Dsencly.warehouseLifetime=stock or fixed. */
@EventBusSubscriber(modid="sencly")
public final class WarehouseLifetimeProbe {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent e) {
        String mode = System.getProperty("sencly.warehouseLifetime", "");
        if (mode.isEmpty()) return;
        try {
            var server = e.getServer();
            check(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"), "test world only");
            var level = server.overworld();
            var pos = level.getSharedSpawnPos().atY(level.getMaxBuildHeight() - 20).offset(12, 0, 12);
            level.getChunkAt(pos);
            var block = Warehouse.BLOCK.get();
            check(level.isEmptyBlock(pos) && level.setBlockAndUpdate(pos, block.defaultBlockState()), "fresh warehouse");
            var old = (Warehouse.Stock)level.getBlockEntity(pos);
            var retained = (IItemHandlerModifiable)level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
            check(retained != null && retained.getSlots() == 54, "54 slots");
            for (var side : Direction.values()) {
                var h = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, side);
                check(h == retained && h.insertItem(53, new ItemStack(Items.IRON_INGOT), false).isEmpty(), "insert " + side);
            }
            check(level.destroyBlock(pos, true) && old.isRemoved(), "destroy old");
            int dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).stream()
                .map(ItemEntity::getItem).filter(s -> s.is(Items.IRON_INGOT)).mapToInt(ItemStack::getCount).sum();
            check(dropped == 6, "drop exactly once");
            check(level.setBlockAndUpdate(pos, block.defaultBlockState()), "replacement");
            var current = (IItemHandlerModifiable)level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
            check(current != null && current != retained && current.getStackInSlot(53).isEmpty(), "independent replacement");
            var copper = new ItemStack(Items.COPPER_INGOT, 7);
            boolean valid = retained.isItemValid(0, copper);
            int sim = retained.insertItem(0, copper.copy(), true).getCount();
            int back = retained.insertItem(0, copper.copy(), false).getCount();
            int visible = retained.getStackInSlot(0).getCount();
            int pulledSim = retained.extractItem(0, 7, true).getCount();
            int pulled = retained.extractItem(0, 7, false).getCount();
            retained.setStackInSlot(1, copper.copy());
            int written = old.getItem(1).getCount();
            check(current.getStackInSlot(0).isEmpty() && current.getStackInSlot(1).isEmpty(), "new inventory independent");
            current.setStackInSlot(0, copper.copy());
            check(current.isItemValid(0, copper) && current.insertItem(0, copper.copy(), true).isEmpty()
                && current.getStackInSlot(0).getCount() == 7 && current.insertItem(0, copper.copy(), false).isEmpty()
                && current.extractItem(0, 14, false).getCount() == 14, "live transfers");
            System.out.println("WAREHOUSE_LIFETIME_DATA " + mode + " drop=" + dropped + " valid=" + valid
                + " simRemainder=" + sim + " remainder=" + back + " visible=" + visible
                + " extractSim=" + pulledSim + " extracted=" + pulled + " written=" + written + " live=14");
            if (mode.equals("stock")) {
                check(valid && sim == 0 && back == 0 && visible == 7 && pulledSim == 7 && pulled == 7 && written == 7, "baseline");
            } else {
                check(mode.equals("fixed") && !valid && sim == 7 && back == 7 && visible == 0
                    && pulledSim == 0 && pulled == 0 && written == 0, "stale access");
            }
            System.out.println("WAREHOUSE_LIFETIME_PASS " + mode);
        } catch (Throwable t) {
            System.out.println("WAREHOUSE_LIFETIME_FAIL " + t);
            t.printStackTrace();
        }
    }
}
