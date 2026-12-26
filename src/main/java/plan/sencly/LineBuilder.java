package plan.sencly;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.research.ProcessAccess;
import plan.sencly.research.Research;

/**
 * Two-point drag-laying (up to 32 blocks) and lossless single/whole-line in-place upgrades
 * for conveyor belts, power cables, and fluid/gas pipes.
 * Anchors are kept per-player (never in stack NBT) so items always stack cleanly to 64.
 */
final class LineBuilder {
    enum Kind { BELT, CABLE, FLUID_PIPE, GAS_PIPE }

    record Anchor(ResourceLocation dim, BlockPos pos, String itemId, int initialFacing2D, boolean flipCorner) {
        boolean matches(Level level, String heldId) {
            return dim.equals(level.dimension().location()) && itemId.equals(heldId);
        }
    }

    record AnchorSync(boolean active, ResourceLocation dim, BlockPos pos, String itemId,
                      int initialFacing2D, boolean flipCorner) implements CustomPacketPayload {
        static final Type<AnchorSync> TYPE = new Type<>(ResourceLocation.parse("sencly:line_anchor"));
        static final StreamCodec<RegistryFriendlyByteBuf, AnchorSync> CODEC = StreamCodec.ofMember(AnchorSync::write, AnchorSync::read);
        @Override public Type<AnchorSync> type() { return TYPE; }

        void write(RegistryFriendlyByteBuf b) {
            b.writeBoolean(active);
            if (!active) return;
            b.writeResourceLocation(dim);
            b.writeBlockPos(pos);
            b.writeUtf(itemId, 128);
            b.writeByte(initialFacing2D);
            b.writeBoolean(flipCorner);
        }

        static AnchorSync read(RegistryFriendlyByteBuf b) {
            if (!b.readBoolean()) return cleared();
            return new AnchorSync(true, b.readResourceLocation(), b.readBlockPos(),
                b.readUtf(128), b.readByte(), b.readBoolean());
        }

        static AnchorSync cleared() {
            return new AnchorSync(false, ResourceLocation.parse("minecraft:overworld"), BlockPos.ZERO, "", 0, false);
        }

        static AnchorSync of(Anchor a) {
            return new AnchorSync(true, a.dim(), a.pos(), a.itemId(), a.initialFacing2D(), a.flipCorner());
        }
    }

    private static final Map<UUID, Anchor> ANCHORS = new ConcurrentHashMap<>();
    static volatile Anchor clientAnchor;

    private LineBuilder() {}

    static void register(IEventBus bus) {
        bus.addListener(LineBuilder::registerPayload);
        var events = NeoForge.EVENT_BUS;
        events.addListener(LineBuilder::onRightClickBlock);
        events.addListener(LineBuilder::onRightClickItem);
        events.addListener(LineBuilder::onLogout);
        events.addListener(LineBuilder::onDimChange);
    }

    private static void registerPayload(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(AnchorSync.TYPE, AnchorSync.CODEC, (msg, ctx) -> {
            clientAnchor = msg.active()
                ? new Anchor(msg.dim(), msg.pos(), msg.itemId(), msg.initialFacing2D(), msg.flipCorner())
                : null;
        });
    }

    static Kind kindOf(Block block) {
        if (block instanceof MachineBlock mb && mb.belt) return Kind.BELT;
        if (block instanceof PowerGrid.Cable) return Kind.CABLE;
        if (block == LiquidPipes.PIPE.get()) return Kind.FLUID_PIPE;
        if (block == LiquidPipes.SEALED.get()) return Kind.GAS_PIPE;
        return null;
    }

    static Kind kindOf(Item item) {
        return item instanceof BlockItem bi ? kindOf(bi.getBlock()) : null;
    }

    static Block blockOf(Item item) {
        return item instanceof BlockItem bi ? bi.getBlock() : Blocks.AIR;
    }

    static String itemIdOf(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    static boolean isPullableContainer(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        var be = level.getBlockEntity(pos);
        return be instanceof AbstractFurnaceBlockEntity
            || be instanceof MatrixManufacturer
            || be instanceof ChestBlockEntity
            || be instanceof BarrelBlockEntity
            || be instanceof LogisticsTower.TowerBE
            || be instanceof ProcessPlant
            || be instanceof OrbitalUnit
            || be instanceof TieredPower.ExchangerBE
            || be instanceof MultiblockBlocks.ItemHatchBE
            || be instanceof Warehouse.Stock;
    }

    static BlockPos placementPos(Level level, BlockPos clicked, Direction face) {
        return level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(face);
    }

    static List<LinePath.Step> routeFor(Kind kind, Anchor anchor, BlockPos endPos) {
        return kind == Kind.BELT
            ? LinePath.beltRoute(anchor.pos().getX(), anchor.pos().getY(), anchor.pos().getZ(),
                endPos.getX(), endPos.getZ(), anchor.initialFacing2D(), anchor.flipCorner())
            : LinePath.conduitRoute(anchor.pos().getX(), anchor.pos().getY(), anchor.pos().getZ(),
                endPos.getX(), endPos.getY(), endPos.getZ(), anchor.flipCorner());
    }

    private static void syncAnchor(ServerPlayer sp, Anchor a) {
        if (a == null) {
            ANCHORS.remove(sp.getUUID());
            PacketDistributor.sendToPlayer(sp, AnchorSync.cleared());
        } else {
            ANCHORS.put(sp.getUUID(), a);
            PacketDistributor.sendToPlayer(sp, AnchorSync.of(a));
        }
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        ANCHORS.remove(e.getEntity().getUUID());
    }

    private static void onDimChange(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) syncAnchor(sp, null);
    }

    private static void onRightClickItem(PlayerInteractEvent.RightClickItem e) {
        if (e.isCanceled() || e.getHand() != InteractionHand.MAIN_HAND) return;
        Player player = e.getEntity();
        if (player.isSpectator()) return;
        ItemStack held = e.getItemStack();
        if (held.isEmpty() || kindOf(held.getItem()) == null) return;
        String heldId = itemIdOf(held.getItem());
        Level level = e.getLevel();

        if (level.isClientSide) {
            Anchor a = clientAnchor;
            if (a != null && a.matches(level, heldId)) {
                e.setCancellationResult(InteractionResult.SUCCESS);
                e.setCanceled(true);
            }
            return;
        }
        if (!(player instanceof ServerPlayer sp)) return;
        Anchor a = ANCHORS.get(sp.getUUID());
        if (a == null || !a.matches(level, heldId)) return;

        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
        if (sp.isShiftKeyDown()) {
            Anchor flipped = new Anchor(a.dim(), a.pos(), a.itemId(), a.initialFacing2D(), !a.flipCorner());
            syncAnchor(sp, flipped);
            sp.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.55f, 1.3f);
            sp.displayClientMessage(Component.translatable("line.sencly.flipped"), true);
        } else {
            syncAnchor(sp, null);
            sp.displayClientMessage(Component.translatable("line.sencly.cancelled"), true);
        }
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock e) {
        if (e.isCanceled() || e.getHand() != InteractionHand.MAIN_HAND) return;
        Player player = e.getEntity();
        if (player.isSpectator() || !player.mayBuild()) return;
        ItemStack held = e.getItemStack();
        if (held.isEmpty()) return;
        Kind heldKind = kindOf(held.getItem());
        if (heldKind == null) return;

        Level level = e.getLevel();
        BlockPos pos = e.getPos();
        Block heldBlock = blockOf(held.getItem());
        BlockState targetState = level.getBlockState(pos);
        Block targetBlock = targetState.getBlock();
        Kind targetKind = kindOf(targetBlock);

        // Case A: Non-sneak single-block lossless upgrade on a different-tier belt or cable
        if (!player.isShiftKeyDown()) {
            if ((heldKind == Kind.BELT || heldKind == Kind.CABLE)
                    && targetKind == heldKind && targetBlock != heldBlock) {
                e.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
                e.setCanceled(true);
                if (!level.isClientSide && player instanceof ServerPlayer sp) {
                    upgradeSingle((ServerLevel) level, sp, pos, held.getItem(), heldBlock, heldKind);
                }
            }
            return;
        }

        // Case B: Sneak + Right-Click — cancel vanilla single placement on both sides to prevent ghost flicker
        e.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        e.setCanceled(true);
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return;

        ServerLevel server = (ServerLevel) level;
        String heldId = itemIdOf(held.getItem());
        Anchor active = ANCHORS.get(sp.getUUID());
        boolean hasMatchingAnchor = active != null && active.matches(server, heldId);

        // Subcase B1: Whole-line lossless upgrade when no matching drag anchor is active
        if (!hasMatchingAnchor && (heldKind == Kind.BELT || heldKind == Kind.CABLE)
                && targetKind == heldKind && targetBlock != heldBlock) {
            upgradeLine(server, sp, pos, held.getItem(), heldBlock, heldKind);
            return;
        }

        BlockPos placePos = placementPos(server, pos, e.getFace());
        if (!hasMatchingAnchor) {
            // Subcase B2: Set drag-lay start anchor
            Anchor fresh = new Anchor(server.dimension().location(), placePos.immutable(), heldId,
                sp.getDirection().get2DDataValue(), false);
            syncAnchor(sp, fresh);
            sp.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.6f, 1.15f);
            sp.displayClientMessage(Component.translatable("line.sencly.anchor_set", placePos.toShortString()), true);
            return;
        }

        // Subcase B3: Commit drag-lay from active anchor to placePos
        commitRoute(server, sp, active, placePos, held.getItem(), heldBlock, heldKind);
    }

    private static void upgradeSingle(ServerLevel level, ServerPlayer sp, BlockPos pos,
                                      Item heldItem, Block heldBlock, Kind kind) {
        if (!MultiblockHost.editAllowed(sp, pos)) return;
        String heldId = itemIdOf(heldItem);
        if (!sp.isCreative() && !ProcessAccess.authorized(sp, heldId)) return;
        if (!sp.isCreative() && countItem(sp, heldItem) < 1) return;

        Block oldBlock = level.getBlockState(pos).getBlock();
        if (kind == Kind.BELT) {
            upgradeBeltCell(level, sp, pos, heldBlock);
        } else {
            BlockState next = ((PowerGrid.Cable) heldBlock).stateFor(level, pos);
            level.setBlock(pos, next, Block.UPDATE_ALL);
            GridRouter.invalidate(level, pos);
        }
        if (!sp.isCreative()) {
            takeItem(sp, heldItem, 1);
            Sencly.give(sp, new ItemStack(oldBlock));
        }
        level.playSound(null, pos, SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.BLOCKS, 0.65f, 1.3f);
        sp.displayClientMessage(Component.translatable("line.sencly.upgraded_one", heldBlock.getName()), true);
    }

    private static void upgradeLine(ServerLevel level, ServerPlayer sp, BlockPos start,
                                    Item heldItem, Block heldBlock, Kind kind) {
        String heldId = itemIdOf(heldItem);
        if (!sp.isCreative() && !ProcessAccess.authorized(sp, heldId)) return;
        Block oldBlock = level.getBlockState(start).getBlock();
        List<BlockPos> chain = kind == Kind.BELT
            ? collectBeltChain(level, sp, start, oldBlock, LinePath.MAX_UPGRADE)
            : collectCableChain(level, sp, start, oldBlock, LinePath.MAX_UPGRADE);
        if (chain.isEmpty()) return;

        int limit = sp.isCreative() ? chain.size() : Math.min(chain.size(), countItem(sp, heldItem));
        if (limit <= 0) {
            sp.displayClientMessage(Component.translatable("line.sencly.short", heldBlock.getName(), 1), true);
            return;
        }
        List<BlockPos> batch = chain.subList(0, limit);
        if (kind == Kind.BELT) {
            for (BlockPos p : batch) upgradeBeltCell(level, sp, p, heldBlock);
        } else {
            // Two-pass cable upgrade so newly upgraded neighbors connect to each other immediately
            for (BlockPos p : batch) level.setBlock(p, heldBlock.defaultBlockState(), Block.UPDATE_CLIENTS);
            PowerGrid.Cable cable = (PowerGrid.Cable) heldBlock;
            for (BlockPos p : batch) {
                level.setBlock(p, cable.stateFor(level, p), Block.UPDATE_ALL);
                GridRouter.invalidate(level, p);
            }
        }
        if (!sp.isCreative()) {
            takeItem(sp, heldItem, limit);
            int remaining = limit;
            while (remaining > 0) {
                int give = Math.min(64, remaining);
                Sencly.give(sp, new ItemStack(oldBlock, give));
                remaining -= give;
            }
        }
        syncAnchor(sp, null);
        level.playSound(null, start, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.5f, 1.45f);
        sp.displayClientMessage(Component.translatable("line.sencly.upgraded_line", limit, heldBlock.getName()), true);
    }

    private static void upgradeBeltCell(ServerLevel level, ServerPlayer sp, BlockPos pos, Block newBlock) {
        BlockState oldState = level.getBlockState(pos);
        Direction facing = oldState.getValue(MachineBlock.FACING);
        ItemStack savedCargo = ItemStack.EMPTY, savedHead = ItemStack.EMPTY;
        boolean savedExtract = false;
        Direction savedEntry = facing;
        UUID savedOp = null;
        if (level.getBlockEntity(pos) instanceof Machine oldM) {
            savedCargo = oldM.cargo.copy();
            savedHead = oldM.head.copy();
            savedExtract = oldM.extract;
            savedEntry = oldM.entry;
            savedOp = oldM.operator;
            // Clear BEFORE setBlock so MachineBlock.onRemove never drops duplicate items
            oldM.cargo = ItemStack.EMPTY;
            oldM.head = ItemStack.EMPTY;
        }
        level.setBlock(pos, newBlock.defaultBlockState().setValue(MachineBlock.FACING, facing), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof Machine newM) {
            newM.cargo = savedCargo;
            newM.head = savedHead;
            newM.extract = savedExtract;
            newM.entry = savedEntry;
            newM.operator = savedOp != null ? savedOp : Research.teamId(sp);
            newM.sync();
        }
    }

    private static List<BlockPos> collectBeltChain(ServerLevel level, ServerPlayer sp, BlockPos start,
                                                   Block targetBlock, int max) {
        var result = new ArrayList<BlockPos>();
        var visited = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(start.immutable());
        visited.add(start.immutable());
        while (!queue.isEmpty() && result.size() < max) {
            BlockPos cur = queue.poll();
            if (!level.hasChunkAt(cur) || !MultiblockHost.editAllowed(sp, cur)) continue;
            BlockState st = level.getBlockState(cur);
            if (!st.is(targetBlock)) continue;
            result.add(cur);
            Direction curFacing = st.getValue(MachineBlock.FACING);
            // Follow downstream
            BlockPos down = cur.relative(curFacing);
            if (visited.add(down) && level.hasChunkAt(down) && level.getBlockState(down).is(targetBlock)) {
                queue.add(down);
            }
            // Follow upstream belts feeding directly into cur
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos nb = cur.relative(d);
                if (!level.hasChunkAt(nb) || visited.contains(nb)) continue;
                BlockState nbs = level.getBlockState(nb);
                if (nbs.is(targetBlock) && nbs.getValue(MachineBlock.FACING) == d.getOpposite()) {
                    visited.add(nb);
                    queue.add(nb);
                }
            }
        }
        return result;
    }

    private static List<BlockPos> collectCableChain(ServerLevel level, ServerPlayer sp, BlockPos start,
                                                    Block targetBlock, int max) {
        var result = new ArrayList<BlockPos>();
        var visited = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(start.immutable());
        visited.add(start.immutable());
        while (!queue.isEmpty() && result.size() < max) {
            BlockPos cur = queue.poll();
            if (!level.hasChunkAt(cur) || !MultiblockHost.editAllowed(sp, cur)) continue;
            if (!level.getBlockState(cur).is(targetBlock)) continue;
            result.add(cur);
            for (Direction d : Direction.values()) {
                BlockPos nb = cur.relative(d);
                if (visited.add(nb) && level.hasChunkAt(nb) && level.getBlockState(nb).is(targetBlock)) {
                    queue.add(nb);
                }
            }
        }
        return result;
    }

    private static void commitRoute(ServerLevel level, ServerPlayer sp, Anchor anchor, BlockPos endPos,
                                    Item heldItem, Block heldBlock, Kind kind) {
        List<LinePath.Step> route = routeFor(kind, anchor, endPos);
        if (route.isEmpty()) {
            sp.displayClientMessage(Component.translatable("line.sencly.too_long", LinePath.MAX_LENGTH), true);
            return;
        }
        String heldId = itemIdOf(heldItem);
        if (!sp.isCreative() && !ProcessAccess.authorized(sp, heldId)) return;

        var toPlace = new ArrayList<LinePath.Step>(route.size());
        for (var step : route) {
            BlockPos p = new BlockPos(step.x(), step.y(), step.z());
            if (!level.hasChunkAt(p) || !MultiblockHost.editAllowed(sp, p)) {
                sp.displayClientMessage(Component.translatable("line.sencly.blocked", p.toShortString()), true);
                return;
            }
            BlockState existing = level.getBlockState(p);
            if (existing.is(heldBlock)) continue; // Already matching block
            if (!existing.canBeReplaced()) {
                sp.displayClientMessage(Component.translatable("line.sencly.blocked", p.toShortString()), true);
                return;
            }
            toPlace.add(step);
        }

        if (toPlace.isEmpty()) {
            syncAnchor(sp, null);
            sp.displayClientMessage(Component.translatable("line.sencly.cancelled"), true);
            return;
        }

        if (!sp.isCreative()) {
            int have = countItem(sp, heldItem);
            if (have < toPlace.size()) {
                sp.displayClientMessage(Component.translatable("line.sencly.short",
                    heldBlock.getName(), toPlace.size() - have), true);
                return;
            }
            takeItem(sp, heldItem, toPlace.size());
        }

        boolean autoExtract = false;
        if (kind == Kind.BELT) {
            BlockPos firstRoutePos = new BlockPos(route.getFirst().x(), route.getFirst().y(), route.getFirst().z());
            for (var step : toPlace) {
                BlockPos p = new BlockPos(step.x(), step.y(), step.z());
                Direction dir = Direction.from2DDataValue(step.facing2D());
                level.setBlock(p, heldBlock.defaultBlockState().setValue(MachineBlock.FACING, dir), Block.UPDATE_ALL);
                if (level.getBlockEntity(p) instanceof Machine m) {
                    m.bind(sp);
                    if (p.equals(firstRoutePos) && isPullableContainer(level, p.relative(dir.getOpposite()))) {
                        m.extract = true;
                        autoExtract = true;
                    }
                    m.sync();
                }
            }
        } else if (kind == Kind.CABLE) {
            PowerGrid.Cable cable = (PowerGrid.Cable) heldBlock;
            for (var step : toPlace) {
                BlockPos p = new BlockPos(step.x(), step.y(), step.z());
                level.setBlock(p, heldBlock.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            for (var step : toPlace) {
                BlockPos p = new BlockPos(step.x(), step.y(), step.z());
                level.setBlock(p, cable.stateFor(level, p), Block.UPDATE_ALL);
                GridRouter.invalidate(level, p);
            }
        } else {
            LiquidPipes.Pipe pipe = (LiquidPipes.Pipe) heldBlock;
            for (var step : toPlace) {
                BlockPos p = new BlockPos(step.x(), step.y(), step.z());
                level.setBlock(p, heldBlock.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            for (var step : toPlace) {
                BlockPos p = new BlockPos(step.x(), step.y(), step.z());
                level.setBlock(p, pipe.stateFor(level, p), Block.UPDATE_ALL);
            }
        }

        syncAnchor(sp, null);
        level.playSound(null, endPos, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.8f, 1.15f);
        sp.displayClientMessage(Component.translatable(
            autoExtract ? "line.sencly.placed_extract" : "line.sencly.placed",
            toPlace.size(), heldBlock.getName()), true);
    }

    static int countItem(Player player, Item item) {
        int total = 0;
        for (ItemStack s : player.getInventory().items) if (s.is(item)) total += s.getCount();
        for (ItemStack s : player.getInventory().offhand) if (s.is(item)) total += s.getCount();
        return total;
    }

    private static void takeItem(ServerPlayer sp, Item item, int amount) {
        int left = amount;
        for (ItemStack s : sp.getInventory().items) {
            if (left <= 0) break;
            if (!s.is(item)) continue;
            int n = Math.min(s.getCount(), left);
            s.shrink(n);
            left -= n;
        }
        for (ItemStack s : sp.getInventory().offhand) {
            if (left <= 0) break;
            if (!s.is(item)) continue;
            int n = Math.min(s.getCount(), left);
            s.shrink(n);
            left -= n;
        }
        sp.getInventory().setChanged();
        sp.containerMenu.broadcastChanges();
    }
}
