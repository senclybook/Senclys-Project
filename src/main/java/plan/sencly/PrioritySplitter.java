package plan.sencly;

import static plan.sencly.Words.tr;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Smart Priority Splitter & Filter Merger (sencly:priority_splitter).
 * Supports configurable input priority (0=balanced, 1=front, 2=right, 3=back, 4=left),
 * output priority (0=balanced, 1=front, 2=right, 3=back, 4=left), and optional item filter
 * that strictly routes matching items to the prioritized output (or right port if balanced)
 * while spilling non-matching items to other exits.
 */
final class PrioritySplitter extends Machine {
    int outputPriority; // 0=balanced, 1..4 -> port(0..3)
    int inputPriority;  // 0=balanced, 1..4 -> port(0..3)
    Item filter = Items.AIR;
    private int inputNext, outputNext;

    PrioritySplitter(BlockPos pos, BlockState state) { super(pos, state); }

    private Direction port(int index) {
        Direction front = direction();
        return switch (index & 3) {
            case 0 -> front;
            case 1 -> front.getClockWise();
            case 2 -> front.getOpposite();
            default -> front.getCounterClockWise();
        };
    }

    void cycleOutputPriority() {
        outputPriority = (outputPriority + 1) % 5;
        blocked = false;
        sync();
    }

    void configure(ItemStack offhand) {
        if (!offhand.isEmpty()) {
            Item next = offhand.getItem();
            filter = (filter == next) ? Items.AIR : next;
        } else {
            inputPriority = (inputPriority + 1) % 5;
        }
        blocked = false;
        sync();
    }

    boolean receive(Machine source, Direction from, ItemStack item) {
        if (!head.isEmpty() && !cargo.isEmpty()) return false;
        if (source instanceof Splitter || source instanceof PrioritySplitter) {
            if (from == port(0) || from == port(1)) return false;
        }
        if (!source.belt) return accept(item);
        // If an input priority side is configured and has a ready belt pushing into us, yield to it first!
        if (inputPriority > 0) {
            Direction pref = port(inputPriority - 1);
            if (from == pref) return accept(item);
            if (beltReadyOn(pref)) return false;
        }
        for (int i = 0; i < 4; i++) {
            int index = (inputNext + i) & 3;
            Direction side = port(index);
            if (side == from) {
                inputNext = (index + 1) & 3;
                return accept(item);
            }
            if (beltReadyOn(side)) return false;
        }
        return false;
    }

    private boolean beltReadyOn(Direction side) {
        BlockPos pos = worldPosition.relative(side);
        return level.hasChunkAt(pos) && ((ServerLevel) level).shouldTickBlocksAt(ChunkPos.asLong(pos))
            && level.getBlockEntity(pos) instanceof Machine m && m.belt
            && m.direction() == side.getOpposite()
            && TransportClock.due(level.getGameTime(), m.rate)
            && m.authorized() && !m.head.isEmpty();
    }

    @Override
    boolean accept(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (head.isEmpty()) head = stack.copyWithCount(1);
        else if (cargo.isEmpty()) cargo = stack.copyWithCount(1);
        else return false;
        sync();
        return true;
    }

    private boolean canPushIndex(int index, Direction out) {
        if (index < 2 || (outputPriority > 0 && index == outputPriority - 1)) return true;
        BlockPos pos = worldPosition.relative(out);
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof Machine m && m.belt;
    }

    @Override
    void process(long time) {
        if (head.isEmpty()) {
            if (cargo.isEmpty()) return;
            head = cargo;
            cargo = ItemStack.EMPTY;
            sync();
        }
        int preferredIndex = outputPriority > 0 ? outputPriority - 1 : (filter != Items.AIR ? 1 : -1);
        if (filter != Items.AIR) {
            boolean matches = head.is(filter) || (head.is(BundleStation.PAIR.get()) && BundleStation.contents(head).is(filter));
            if (matches) {
                Direction out = port(preferredIndex);
                if (canPushIndex(preferredIndex, out) && push(head, time, out)) {
                    completeRoute(true);
                    return;
                }
                setBlocked();
                return;
            }
            // Non-matching item skips the dedicated filter port and distributes across remaining exits
            for (int i = 0; i < 4; i++) {
                int index = (outputNext + i) & 3;
                if (index == preferredIndex) continue;
                Direction out = port(index);
                if (!canPushIndex(index, out)) continue;
                if (push(head, time, out)) {
                    outputNext = (index + 1) & 3;
                    completeRoute(true);
                    return;
                }
            }
            setBlocked();
            return;
        }
        // Pure priority mode (no filter): always attempt preferred exit first, then overflow to remaining exits
        if (preferredIndex >= 0) {
            Direction pref = port(preferredIndex);
            if (canPushIndex(preferredIndex, pref) && push(head, time, pref)) {
                completeRoute(true);
                return;
            }
            for (int i = 0; i < 4; i++) {
                int index = (outputNext + i) & 3;
                if (index == preferredIndex) continue;
                Direction out = port(index);
                if (!canPushIndex(index, out)) continue;
                if (push(head, time, out)) {
                    outputNext = (index + 1) & 3;
                    completeRoute(true);
                    return;
                }
            }
            setBlocked();
            return;
        }
        // Balanced fallback
        for (int i = 0; i < 4; i++) {
            int index = (outputNext + i) & 3;
            Direction out = port(index);
            if (!canPushIndex(index, out)) continue;
            if (push(head, time, out)) {
                outputNext = (index + 1) & 3;
                completeRoute(false);
                return;
            }
        }
        setBlocked();
    }

    private void completeRoute(boolean prioritized) {
        milestone("diverted");
        if (prioritized) milestone("priority_routed");
        head = cargo;
        cargo = ItemStack.EMPTY;
        blocked = false;
        sync();
    }

    private void setBlocked() {
        if (!blocked) {
            blocked = true;
            sync();
        }
    }

    private static Component prioLabel(int code) {
        return Component.translatable("priority.sencly.mode." + Math.clamp(code, 0, 4));
    }

    Component mode() {
        Component flt = filter == Items.AIR ? tr("sorter.empty") : filter.getDescription();
        return Component.translatable("priority.sencly.status",
            prioLabel(outputPriority), prioLabel(inputPriority), flt);
    }

    @Override
    void describe(Player p) {
        p.displayClientMessage(mode(), true);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        tag.putInt("outPrio", outputPriority);
        tag.putInt("inPrio", inputPriority);
        tag.putInt("inputNext", inputNext);
        tag.putInt("outputNext", outputNext);
        if (filter != Items.AIR) tag.putString("filter", BuiltInRegistries.ITEM.getKey(filter).toString());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        outputPriority = Math.clamp(tag.getInt("outPrio"), 0, 4);
        inputPriority = Math.clamp(tag.getInt("inPrio"), 0, 4);
        inputNext = tag.getInt("inputNext") & 3;
        outputNext = tag.getInt("outputNext") & 3;
        var key = ResourceLocation.tryParse(LegacyNames.canonical(tag.getString("filter")));
        filter = key == null ? Items.AIR : BuiltInRegistries.ITEM.get(key);
    }
}
