package plan.sencly.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.items.IItemHandler;
import plan.sencly.multiblock.MultiblockBlueprint.*;

/**
 * Implemented by any GTNH-style multiblock controller block entity (Matrix Lab today,
 * Chemical Reactors and Planetary/Interstellar Logistics Towers in future modules).
 */
public interface MultiblockHost {

    MultiblockBlueprint blueprint();

    Facing preferredFacing();

    CheckResult checkAndUpdate(ServerLevel level);

    /** Returns the controller's item handler exposed through linked Item Hatches, or null if none. */
    IItemHandler multiblockItems();

    /** Feeds FE from linked Energy Hatches into the controller. */
    int receiveMultiblockEnergy(int maxReceive, boolean simulate);

    /** True for power-generating multiblocks (e.g. Ray Receiver) whose Energy Hatches export FE. */
    default boolean isEnergyProducer() { return false; }

    /** Pulls FE from power-generating controllers through bound Energy Hatches. */
    default int extractMultiblockEnergy(int maxExtract, boolean simulate) { return 0; }

    /** Converts Minecraft BlockPos to pure blueprint Pos. */
    static Pos toPos(BlockPos p) { return new Pos(p.getX(), p.getY(), p.getZ()); }

    /** Converts pure blueprint Pos to Minecraft BlockPos. */
    static BlockPos toBlockPos(Pos p) { return new BlockPos(p.x(), p.y(), p.z()); }

    /** Returns the registry ID string of the block at wp, or minecraft:barrier if chunk is unloaded. */
    static String blockIdAt(ServerLevel level, BlockPos wp) {
        if (!level.hasChunkAt(wp)) return "minecraft:barrier";
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(wp).getBlock()).toString();
    }

    final class Active {
        private Active() {}
        private static final java.util.Map<MultiblockHost, CheckResult> MEMBERS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    }

    static boolean ownsHatch(MultiblockHost host, BlockPos hatch, boolean energy) {
        CheckResult result = Active.MEMBERS.get(host);
        return result != null && result.formed()
            && (energy ? result.energyHatches() : result.itemHatches()).contains(toPos(hatch));
    }

    /** Returns live world positions of all Energy Hatches currently bound to this formed host. */
    static java.util.List<BlockPos> boundEnergyHatches(MultiblockHost host) {
        CheckResult result = Active.MEMBERS.get(host);
        if (result == null || !result.formed() || result.energyHatches().isEmpty()) return java.util.List.of();
        var out = new java.util.ArrayList<BlockPos>(result.energyHatches().size());
        for (Pos p : result.energyHatches()) out.add(toBlockPos(p));
        return out;
    }

    /** Validates a multiblock in the live world and binds every discovered Energy/Item Hatch back to origin. */
    static CheckResult validateAndBind(ServerLevel level, BlockPos origin, MultiblockBlueprint bp, Facing pref) {
        CheckResult result = bp.validate(toPos(origin), pref, p -> blockIdAt(level, toBlockPos(p)));
        if (!(level.getBlockEntity(origin) instanceof MultiblockHost host)) return result;
        CheckResult previous = Active.MEMBERS.get(host);
        if (previous != null && previous.formed()) {
            for (Pos hp : previous.energyHatches()) {
                if (!result.formed() || !result.energyHatches().contains(hp)) {
                    BlockPos wp = toBlockPos(hp);
                    if (level.hasChunkAt(wp) && level.getBlockEntity(wp) instanceof MultiblockBlocks.EnergyHatchBE hatch) {
                        hatch.unbind(origin);
                    }
                }
            }
            for (Pos hp : previous.itemHatches()) {
                if (!result.formed() || !result.itemHatches().contains(hp)) {
                    BlockPos wp = toBlockPos(hp);
                    if (level.hasChunkAt(wp) && level.getBlockEntity(wp) instanceof MultiblockBlocks.ItemHatchBE hatch) {
                        hatch.unbind(origin);
                    }
                }
            }
        }
        if (result.formed()) {
            // Shared walls are valid, but a hatch can forward to just one controller.
            // Publish the ports actually bound, not every candidate in the footprint.
            var energy = new java.util.ArrayList<Pos>();
            var items = new java.util.ArrayList<Pos>();
            for (Pos hp : result.energyHatches()) {
                BlockPos wp = toBlockPos(hp);
                if (level.getBlockEntity(wp) instanceof MultiblockBlocks.EnergyHatchBE hatch) {
                    hatch.bind(origin);
                    if (origin.equals(hatch.controllerPos)) energy.add(hp);
                }
            }
            for (Pos hp : result.itemHatches()) {
                BlockPos wp = toBlockPos(hp);
                if (level.getBlockEntity(wp) instanceof MultiblockBlocks.ItemHatchBE hatch) {
                    hatch.bind(origin);
                    if (origin.equals(hatch.controllerPos)) items.add(hp);
                }
            }
            if (energy.size() != result.energyHatches().size() || items.size() != result.itemHatches().size()) {
                result = new CheckResult(true, result.facing(), result.tiers(), java.util.List.copyOf(energy),
                    java.util.List.copyOf(items), result.mismatches());
            }
        }
        Active.MEMBERS.put(host, result);
        return result;
    }
}
