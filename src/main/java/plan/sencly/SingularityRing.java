package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import plan.sencly.multiblock.LandmarkShapes;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import static plan.sencly.multiblock.LandmarkModules.*;

/** A powered idle field, or up to three independent catalyst lanes inside the same field. */
public final class SingularityRing extends LandmarkController {
    private static final int PHOTON = 0, MATTER = 1, PRODUCT = 2;
    private final int[] progress = new int[3];
    private int running;

    public SingularityRing(BlockPos pos, BlockState state) {
        super(MultiblockBlocks.RING_TYPE.get(), pos, state, 3);
    }

    public static Block controller(BlockBehaviour.Properties properties) { return new Head(properties, true); }
    @Override public MultiblockBlueprint blueprint() { return MultiblockBlueprint.SINGULARITY_RING; }
    @Override public int getMaxEnergyStored() { return 8_192_000; }
    @Override boolean output(int slot) { return slot == PRODUCT; }
    @Override boolean accepts(int slot, ItemStack stack) {
        return slot == PHOTON && stack.is(ProductionParts.item("critical_photon"))
            || slot == MATTER && stack.is(ProductionParts.item("strange_matter"));
    }

    private int anchors() { return Integer.bitCount(modules); }

    /** A read-only resonance value, in thousandths of an unassisted powered field. */
    public int singularityStability() { return operating() ? 1000 * lanes(anchors()) : 0; }

    private int availableLanes() {
        var out = stock.get(PRODUCT);
        if (!accepts(PHOTON, stock.get(PHOTON)) || !accepts(MATTER, stock.get(MATTER))) return 0;
        if (!out.isEmpty() && (!out.is(ProductionParts.item("antimatter")) || !out.getComponentsPatch().isEmpty())) return 0;
        int pairs = Math.min(stock.get(PHOTON).getCount(), stock.get(MATTER).getCount());
        int space = (ProductionParts.item("antimatter").getDefaultMaxStackSize() - out.getCount()) / 2;
        return Math.clamp(Math.min(pairs, space), 0, lanes(anchors()));
    }

    @Override boolean operate(ServerLevel world) {
        running = availableLanes();
        int drain = cost(running == 0 ? FIELD_COST : CATALYSIS_COST, anchors());
        if (energy < drain) return false;
        energy -= drain;
        // Inputs cannot be extracted by the output bus. Recheck both stock and space every tick.
        // Removing an anchor freezes its paid lane; it cannot finish work on another lane.
        int completed = 0;
        for (int i = 0; i < running; i++) {
            if (++progress[i] == REACTION_TICKS) {
                progress[i] = 0;
                completed++;
            }
        }
        if (completed > 0) {
            for (int i : new int[]{PHOTON, MATTER}) {
                var input = stock.get(i);
                FactoryTelemetry.consumed(world, owner, input.getItem(), completed);
                input.shrink(completed);
            }
            var result = ProductionParts.item("antimatter");
            int amount = 2 * completed;
            if (stock.get(PRODUCT).isEmpty()) stock.set(PRODUCT, new ItemStack(result, amount));
            else stock.get(PRODUCT).grow(amount);
            FactoryTelemetry.produced(world, owner, result, amount);
        }
        var front = getBlockState().getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.NORTH);
        var center = worldPosition.relative(front.getOpposite(), LandmarkShapes.RING_DEPTH).above(LandmarkShapes.RING_Y);
        UtilityFeedback.singularity(world, worldPosition, center, running > 0);
        setChanged();
        return true;
    }

    @Override Component readout() {
        return note("ring_status", singularityStability(), operating() ? running : 0, lanes(anchors()),
            discount(anchors()), cost(availableLanes() == 0 ? FIELD_COST : CATALYSIS_COST, anchors()));
    }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putIntArray("Catalysis", progress.clone());
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        int[] paid = tag.getIntArray("Catalysis");
        for (int i = 0; i < progress.length; i++)
            progress[i] = i < paid.length ? Math.clamp(paid[i], 0, REACTION_TICKS - 1) : 0;
    }
}
