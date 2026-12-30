package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.research.ProcessAccess;
import plan.sencly.research.Research;

/** Server-side paste. Keep the world journal until the entire footprint and inventory pass validation. */
final class BlueprintPlacement {
    private static final Set<ServerLevel> ACTIVE = new HashSet<>();
    private static final int QUIET = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_CLIENTS;
    private record Site(BlockPos pos, BlockState before, BlueprintData.Cell cell) {}
    private record Charge(int slot, ItemStack original, int amount) {}
    private final ServerLevel world;
    private final ServerPlayer player;
    private final UUID team;
    private final InteractionHand hand;
    private final ItemStack book;
    private final boolean creative;
    private final List<Site> sites = new ArrayList<>();
    private final Map<BlockPos, BlockState> expected = new LinkedHashMap<>();
    private final List<Charge> charges = new ArrayList<>();
    private final List<BlockSnapshot> journal = new ArrayList<>();

    private BlueprintPlacement(ServerPlayer player, InteractionHand hand) {
        this.player = player;
        this.hand = hand;
        book = player.getItemInHand(hand).copy();
        team = Research.teamId(player);
        world = player.serverLevel();
        creative = player.isCreative();
    }

    static void paste(ServerPlayer player, InteractionHand hand, BlockPos clicked, BlueprintData drawing, int rotation, int mirrorMode) {
        paste(player, hand, clicked, drawing.transformed(rotation, mirrorMode));
    }

    static void paste(ServerPlayer player, InteractionHand hand, BlockPos clicked, BlueprintData drawing) {
        var world = player.serverLevel();
        if (!world.getServer().isSameThread() || !player.getItemInHand(hand).is(BlueprintTool.ITEM.get())
                || world.restoringBlockSnapshots || world.captureBlockSnapshots
                || !world.capturedBlockSnapshots.isEmpty() || !ACTIVE.add(world)) return;
        try {
            var job = new BlueprintPlacement(player, hand);
            if (drawing.oreAnchor && !BlueprintTool.usableSeam(world, clicked)) {
                job.message("starter_ore");
                return;
            }
            var origin = BlueprintTool.origin(clicked, drawing);
            if (!job.prepare(drawing, origin) || !job.commit(drawing, clicked)) return;
            job.publish();
            Research.record(world, job.team, "blueprint_pasted");
            world.playSound(null, origin, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .5f, 1.5f);
            job.message("pasted", job.sites.size());
        } finally {
            ACTIVE.remove(world);
        }
    }

    private boolean message(String key, Object... args) {
        player.displayClientMessage(Component.translatable("blueprint.sencly." + key, args), true);
        return false;
    }

    // The HUD and the server enumerate the same slots. Named, energized or packed equipment stays intact.
    private static int slot(int index) {
        return index < Inventory.INVENTORY_SIZE ? index : Inventory.SLOT_OFFHAND;
    }

    static boolean plain(ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty();
    }

    static int available(Player player, Item item) {
        int count = 0;
        for (int i = 0; i <= Inventory.INVENTORY_SIZE; i++) {
            var stack = player.getInventory().getItem(slot(i));
            if (stack.is(item) && plain(stack)) count += stack.getCount();
        }
        return count;
    }

    private boolean prepare(BlueprintData drawing, BlockPos origin) {
        var bill = new LinkedHashMap<Item, Integer>();
        for (var cell : drawing.cells) {
            var at = origin.offset(cell.dx(), cell.dy(), cell.dz());
            if (!world.hasChunkAt(at) || !MultiblockHost.editAllowed(player, at)) return message("claim_blocked", at.toShortString());
            if (!ProcessAccess.authorized(player, cell.blockId())) return false;
            var state = BlueprintTool.placedState(cell);
            if (state == null || expected.containsKey(at)) return message("invalid");
            var old = world.getBlockState(at);
            if (BlueprintTool.matches(old, state)) {
                expected.put(at, old);
                continue;
            }
            if (!old.canBeReplaced() || old.hasBlockEntity() || !world.isUnobstructed(state, at, CollisionContext.empty()))
                return message("obstructed", at.toShortString());
            sites.add(new Site(at, old, cell));
            expected.put(at, state);
            bill.merge(state.getBlock().asItem(), 1, Integer::sum);
        }
        if (sites.isEmpty()) return message("nothing_to_place");
        if (creative) return true;
        for (int i = 0; i <= Inventory.INVENTORY_SIZE && !bill.isEmpty(); i++) {
            int slot = slot(i);
            var stack = player.getInventory().getItem(slot);
            if (!plain(stack)) continue;
            int remaining = bill.getOrDefault(stack.getItem(), 0);
            if (remaining == 0) continue;
            int amount = Math.min(remaining, stack.getCount());
            charges.add(new Charge(slot, stack.copy(), amount));
            if (remaining == amount) bill.remove(stack.getItem());
            else bill.put(stack.getItem(), remaining - amount);
        }
        if (bill.isEmpty()) return true;
        var first = bill.entrySet().iterator().next();
        return message("missing", first.getKey().getDescription(), first.getValue());
    }

    private static final class Canceled extends RuntimeException {}
    private static void check(boolean ok) { if (!ok) throw new Canceled(); }

    private void stage() {
        for (var site : sites) {
            if (!site.before.isAir())
                check(!NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(world, site.pos, site.before, player)).isCanceled());
        }
        world.captureBlockSnapshots = true;
        try {
            for (var site : sites) {
                var at = site.pos;
                var next = expected.get(at);
                check(MultiblockHost.editAllowed(player, at) && world.getBlockState(at) == site.before);
                check(world.setBlock(at, next, QUIET) && world.getBlockState(at) == next);
            }
            check(world.capturedBlockSnapshots.size() == sites.size());
            // Resolve all six connections only after the whole line, including endpoint BEs, exists.
            // These extra state changes belong to the undo journal, never to the bill or place events.
            for (var site : sites) {
                var at = site.pos;
                var state = expected.get(at);
                BlockState connected;
                if (state.getBlock() instanceof PowerGrid.Cable cable) connected = cable.stateFor(world, at);
                else if (state.getBlock() instanceof LiquidPipes.Pipe pipe) connected = pipe.stateFor(world, at);
                else continue;
                if (connected != state) {
                    check(world.setBlock(at, connected, QUIET) && world.getBlockState(at) == connected);
                    expected.put(at, connected);
                }
            }
        } finally {
            world.captureBlockSnapshots = false;
            journal.addAll(world.capturedBlockSnapshots);
            world.capturedBlockSnapshots.clear();
        }
        var placements = List.copyOf(journal.subList(0, sites.size()));
        for (var snapshot : placements) check(!EventHooks.onBlockPlace(player, snapshot, Direction.UP));
        if (placements.size() > 1) check(!EventHooks.onMultiBlockPlace(player, placements, Direction.UP));
    }

    private void validateMount(BlockPos pos, BlockState state) {
        if (!state.is(FactoryMute.BUTTON.get())) return;
        var face = BlockStateProperties.FACING;
        var support = pos.relative(state.getValue(face).getOpposite());
        check(MultiblockHost.editAllowed(player, support));
        for (var side : Direction.values()) {
            var other = support.relative(side);
            if (other.equals(pos)) continue;
            check(world.hasChunkAt(other));
            var neighbor = world.getBlockState(other);
            check(!neighbor.is(state.getBlock()) || neighbor.getValue(face) != side);
        }
    }

    private void validate(BlueprintData plan, BlockPos clicked) {
        // Handlers may have changed the player, the terrain, or the reserved slots.
        check(player.serverLevel() == world && creative == player.isCreative() && Objects.equals(team, Research.teamId(player))
            && ItemStack.matches(book, player.getItemInHand(hand)));
        if (plan.oreAnchor) check(BlueprintTool.usableSeam(world, clicked));
        for (var e : expected.entrySet())
            check(MultiblockHost.editAllowed(player, e.getKey()) && world.getBlockState(e.getKey()) == e.getValue());
        for (var site : sites) {
            var state = expected.get(site.pos);
            check(creative || ProcessAccess.allowed(world, team, site.cell.blockId(), ""));
            validateMount(site.pos, state);
            check(state.canSurvive(world, site.pos) && world.isUnobstructed(state, site.pos, CollisionContext.empty()));
            var be = world.getBlockEntity(site.pos);
            check(!state.hasBlockEntity() || be != null);
            if (be instanceof Assembler assembler && !site.cell.filter().isEmpty())
                check(assembler.claimFor(player) && assembler.choose(ResourceLocation.parse(site.cell.filter())));
        }
        for (var charge : charges)
            check(ItemStack.matches(charge.original, player.getInventory().getItem(charge.slot)));
    }

    private void updateInventory(boolean refund) {
        if (charges.isEmpty()) return;
        var inv = player.getInventory();
        for (var charge : charges) {
            int count = charge.original.getCount() - (refund ? 0 : charge.amount);
            inv.setItem(charge.slot, charge.original.copyWithCount(count));
        }
        inv.setChanged();
        player.containerMenu.broadcastChanges();
    }

    private boolean commit(BlueprintData plan, BlockPos clicked) {
        boolean debiting = false;
        try {
            check(creative || team != null);
            stage();
            validate(plan, clicked);
            debiting = true;
            updateInventory(false);
            return true;
        } catch (RuntimeException ex) {
            world.restoringBlockSnapshots = true;
            try {
                for (var snapshot : journal.reversed()) {
                    if (!snapshot.restore(QUIET) && world.getBlockState(snapshot.getPos()) != snapshot.getState())
                        throw new IllegalStateException("Cannot restore blueprint at " + snapshot.getPos(), ex);
                }
            } finally {
                world.restoringBlockSnapshots = false;
                if (debiting) updateInventory(true);
            }
            if (!(ex instanceof Canceled)) com.mojang.logging.LogUtils.getLogger().warn("Canceled blueprint at {}", clicked, ex);
            player.displayClientMessage(Component.translatable("build.sencly.rollback"), true);
            return false;
        }
    }

    // Use normal block hooks for ownership and warehouse registration only after all veto points.
    private void publish() {
        for (var site : sites) {
            var at = site.pos;
            var state = expected.get(at);
            state.onPlace(world, at, site.before, false);
            state.getBlock().setPlacedBy(world, at, state, player, new ItemStack(state.getBlock()));
            if (world.getBlockEntity(at) instanceof Machine machine) {
                machine.extract = site.cell.extract();
                if (machine instanceof PrioritySplitter splitter) {
                    splitter.outputPriority = site.cell.priorityOut();
                    splitter.inputPriority = site.cell.priorityIn();
                }
                if (!site.cell.filter().isEmpty() && !(machine instanceof Assembler)) {
                    var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(site.cell.filter()));
                    if (machine instanceof Sorter sorter) sorter.filter = item;
                    if (machine instanceof PrioritySplitter splitter) splitter.filter = item;
                }
                machine.sync();
            } else if (world.getBlockEntity(at) instanceof ProcessPlant plant) plant.claim(player);
            world.markAndNotifyBlock(at, world.getChunkAt(at), site.before, state, Block.UPDATE_ALL, 512);
        }
    }
}
