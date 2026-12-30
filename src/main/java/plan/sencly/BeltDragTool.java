package plan.sencly;

import java.util.*;
import java.util.function.Predicate;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.research.ProcessAccess;

/**
 * Smart Conveyor Belt Dragging Tool with L-bend routing, automatic obstacle bridge elevation,
 * server-authoritative validation, and isolated client holographic preview.
 *
 * Zero client class imports in the outer class so dedicated servers stay strictly dist-safe.
 */
public final class BeltDragTool {
    public static final int MAX_SPAN = 48;
    public static final double MAX_RANGE = 56.0;
    private static final int COL_CYAN = 0x3CE6F2;
    private static final int COL_AMBER = 0xFFCA58;
    private static final int COL_ROSE = 0xFF5A6B;

    public record BeltStep(BlockPos pos, Direction facing, boolean elevated, boolean blocked) {}

    public record PlaceLine(BlockPos start, BlockPos end, boolean xFirst, boolean autoBridge, int fallbackFacing2D)
            implements CustomPacketPayload {
        public static final Type<PlaceLine> TYPE = new Type<>(ResourceLocation.parse("sencly:belt_drag_place"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PlaceLine> CODEC = StreamCodec.ofMember(
            PlaceLine::write, PlaceLine::read);

        @Override public Type<PlaceLine> type() { return TYPE; }

        void write(RegistryFriendlyByteBuf buf) {
            buf.writeBlockPos(start);
            buf.writeBlockPos(end);
            buf.writeBoolean(xFirst);
            buf.writeBoolean(autoBridge);
            buf.writeByte(Math.floorMod(fallbackFacing2D, 4));
        }

        static PlaceLine read(RegistryFriendlyByteBuf buf) {
            return new PlaceLine(
                buf.readBlockPos(),
                buf.readBlockPos(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readUnsignedByte() & 3
            );
        }
    }

    private BeltDragTool() {}

    static void register(IEventBus bus) {
        bus.addListener(BeltDragTool::registerPayload);
    }

    private static void registerPayload(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(PlaceLine.TYPE, PlaceLine.CODEC, (msg, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) {
                handlePlaceLine(sp, msg);
            }
        });
    }

    static boolean isBeltBlock(Block block) {
        return block instanceof MachineBlock mb && mb.belt;
    }

    static boolean isBeltItem(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem bi && isBeltBlock(bi.getBlock());
    }

    /**
     * Pure-Java deterministic L-bend conveyor path planner with automatic y+1 obstacle bridging.
     * Clamps horizontal Manhattan span to {@link #MAX_SPAN} along the target ray.
     */
    public static List<BeltStep> planPath(
            BlockPos start, BlockPos end, boolean xFirst, boolean autoBridge,
            Predicate<BlockPos> isBlocked, Predicate<BlockPos> isAirOrReplaceable) {
        return planPath(start, end, xFirst, autoBridge, isBlocked, isAirOrReplaceable, Direction.NORTH);
    }

    /**
     * Overload accepting the player's horizontal facing for single-tile (start == end) placements.
     */
    public static List<BeltStep> planPath(
            BlockPos start, BlockPos end, boolean xFirst, boolean autoBridge,
            Predicate<BlockPos> isBlocked, Predicate<BlockPos> isAirOrReplaceable,
            Direction fallbackFacing) {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        Objects.requireNonNull(isBlocked, "isBlocked");
        Objects.requireNonNull(isAirOrReplaceable, "isAirOrReplaceable");

        Direction fallback = (fallbackFacing != null && fallbackFacing.getAxis().isHorizontal())
            ? fallbackFacing : Direction.NORTH;

        int sx = start.getX();
        int baseY = start.getY();
        int sz = start.getZ();
        int dx = end.getX() - sx;
        int dz = end.getZ() - sz;

        int manhattan = Math.abs(dx) + Math.abs(dz);
        if (manhattan > MAX_SPAN) {
            double scale = (double) MAX_SPAN / (double) manhattan;
            int cdx = (int) Math.round(dx * scale);
            int cdz = (int) Math.round(dz * scale);
            while (Math.abs(cdx) + Math.abs(cdz) > MAX_SPAN) {
                if (Math.abs(cdx) >= Math.abs(cdz) && cdx != 0) {
                    cdx -= Integer.signum(cdx);
                } else if (cdz != 0) {
                    cdz -= Integer.signum(cdz);
                }
            }
            dx = cdx;
            dz = cdz;
        }

        int ex = sx + dx;
        int ez = sz + dz;
        int count = Math.abs(dx) + Math.abs(dz) + 1;

        var basePositions = new ArrayList<BlockPos>(count);
        var facings = new ArrayList<Direction>(count);

        if (dx == 0 && dz == 0) {
            basePositions.add(new BlockPos(sx, baseY, sz));
            facings.add(fallback);
        } else if (dx == 0) {
            int stepZ = Integer.signum(dz);
            Direction dirZ = stepZ > 0 ? Direction.SOUTH : Direction.NORTH;
            for (int z = sz; z != ez + stepZ; z += stepZ) {
                basePositions.add(new BlockPos(sx, baseY, z));
                facings.add(dirZ);
            }
        } else if (dz == 0) {
            int stepX = Integer.signum(dx);
            Direction dirX = stepX > 0 ? Direction.EAST : Direction.WEST;
            for (int x = sx; x != ex + stepX; x += stepX) {
                basePositions.add(new BlockPos(x, baseY, sz));
                facings.add(dirX);
            }
        } else {
            int stepX = Integer.signum(dx);
            int stepZ = Integer.signum(dz);
            Direction dirX = stepX > 0 ? Direction.EAST : Direction.WEST;
            Direction dirZ = stepZ > 0 ? Direction.SOUTH : Direction.NORTH;
            if (xFirst) {
                for (int x = sx; x != ex; x += stepX) {
                    basePositions.add(new BlockPos(x, baseY, sz));
                    facings.add(dirX);
                }
                for (int z = sz; z != ez + stepZ; z += stepZ) {
                    basePositions.add(new BlockPos(ex, baseY, z));
                    facings.add(dirZ);
                }
            } else {
                for (int z = sz; z != ez; z += stepZ) {
                    basePositions.add(new BlockPos(sx, baseY, z));
                    facings.add(dirZ);
                }
                for (int x = sx; x != ex + stepX; x += stepX) {
                    basePositions.add(new BlockPos(x, baseY, ez));
                    facings.add(dirX);
                }
            }
        }

        var result = new ArrayList<BeltStep>(basePositions.size());
        int total = basePositions.size();
        for (int i = 0; i < total; i++) {
            BlockPos basePos = basePositions.get(i);
            Direction dir = facings.get(i);
            boolean interior = i > 0 && i < total - 1;
            boolean occupied = isBlocked.test(basePos);
            boolean clearBase = !occupied && isAirOrReplaceable.test(basePos);
            if (clearBase) {
                result.add(new BeltStep(basePos, dir, false, false));
            } else if (autoBridge && interior && occupied) {
                BlockPos upPos = basePos.above();
                if (!isBlocked.test(upPos) && isAirOrReplaceable.test(upPos)) {
                    result.add(new BeltStep(upPos, dir, true, false));
                } else {
                    result.add(new BeltStep(basePos, dir, false, true));
                }
            } else {
                result.add(new BeltStep(basePos, dir, false, true));
            }
        }
        return List.copyOf(result);
    }

    private static boolean isWorldObstacle(Level level, BlockPos pos) {
        if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) return false;
        BlockState st = level.getBlockState(pos);
        return !st.canBeReplaced() || st.hasBlockEntity();
    }

    private static boolean isWorldReplaceable(Level level, BlockPos pos, BlockState beltSample) {
        if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            return false;
        }
        BlockState st = level.getBlockState(pos);
        return st.canBeReplaced() && !st.hasBlockEntity()
            && level.isUnobstructed(beltSample, pos, CollisionContext.empty());
    }

    static int countBeltItems(Player player, Item item) {
        int total = 0;
        for (ItemStack s : player.getInventory().items) {
            if (s.is(item)) total += s.getCount();
        }
        for (ItemStack s : player.getInventory().offhand) {
            if (s.is(item)) total += s.getCount();
        }
        return total;
    }

    private static void consumeBeltItems(ServerPlayer player, Item item, int amount) {
        int left = amount;
        // Consume from selected main-hand slot first for natural hotbar feel
        ItemStack main = player.getMainHandItem();
        if (left > 0 && main.is(item)) {
            int n = Math.min(main.getCount(), left);
            main.shrink(n);
            left -= n;
        }
        for (ItemStack s : player.getInventory().items) {
            if (left <= 0) break;
            if (!s.is(item) || s.isEmpty()) continue;
            int n = Math.min(s.getCount(), left);
            s.shrink(n);
            left -= n;
        }
        for (ItemStack s : player.getInventory().offhand) {
            if (left <= 0) break;
            if (!s.is(item) || s.isEmpty()) continue;
            int n = Math.min(s.getCount(), left);
            s.shrink(n);
            left -= n;
        }
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
    }

    private static boolean inRange(ServerPlayer player, BlockPos pos) {
        return pos.distToCenterSqr(player.position()) <= MAX_RANGE * MAX_RANGE;
    }

    private static void handlePlaceLine(ServerPlayer player, PlaceLine msg) {
        ServerLevel level = player.serverLevel();
        if (!level.getServer().isSameThread() || !player.isAlive() || player.isSpectator() || !player.mayBuild()) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!isBeltItem(held)) return;

        Item beltItem = held.getItem();
        Block beltBlock = ((BlockItem) beltItem).getBlock();
        String beltId = BuiltInRegistries.BLOCK.getKey(beltBlock).toString();
        if (!player.isCreative() && !ProcessAccess.authorized(player, beltId)) return;

        if (!inRange(player, msg.start()) || !inRange(player, msg.end())) {
            player.displayClientMessage(Component.literal("目标超出智能拉带施工范围（最远 56 格）").withColor(COL_ROSE), true);
            return;
        }

        BlockState sampleState = beltBlock.defaultBlockState();
        Direction fallback = Direction.from2DDataValue(Math.floorMod(msg.fallbackFacing2D(), 4));
        List<BeltStep> planned = planPath(
            msg.start(), msg.end(), msg.xFirst(), msg.autoBridge(),
            p -> isWorldObstacle(level, p),
            p -> isWorldReplaceable(level, p, sampleState),
            fallback
        );

        var validSteps = new ArrayList<BeltStep>(planned.size());
        for (BeltStep step : planned) {
            if (step.blocked()) continue;
            BlockPos pos = step.pos();
            if (!inRange(player, pos)) continue;
            if (!level.hasChunkAt(pos) || !level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) continue;
            if (!level.mayInteract(player, pos) || !MultiblockHost.editAllowed(player, pos)) continue;
            BlockState targetState = beltBlock.defaultBlockState().setValue(MachineBlock.FACING, step.facing());
            if (!isWorldReplaceable(level, pos, targetState)) continue;
            validSteps.add(step);
        }

        if (validSteps.isEmpty()) {
            player.displayClientMessage(Component.literal("路径受阻或无权施工，未能铺设传送带").withColor(COL_ROSE), true);
            return;
        }

        boolean creative = player.isCreative();
        int available = creative ? validSteps.size() : countBeltItems(player, beltItem);
        int budget = Math.min(validSteps.size(), available);
        if (budget <= 0) {
            player.displayClientMessage(Component.literal("背包中缺少该型号传送带，无法铺设").withColor(COL_AMBER), true);
            return;
        }

        int placed = 0;
        int elevatedPlaced = 0;
        BlockPos lastPlaced = validSteps.getFirst().pos();
        for (int i = 0; i < budget; i++) {
            BeltStep step = validSteps.get(i);
            BlockPos pos = step.pos();
            if (!level.hasChunkAt(pos) || !level.isInWorldBounds(pos)
                    || !level.mayInteract(player, pos) || !MultiblockHost.editAllowed(player, pos)) {
                continue;
            }
            BlockState old = level.getBlockState(pos);
            BlockState next = beltBlock.defaultBlockState().setValue(MachineBlock.FACING, step.facing());
            if (!old.canBeReplaced() || old.hasBlockEntity() || !level.isUnobstructed(next, pos, CollisionContext.empty())) {
                continue;
            }
            if (!old.isAir() && NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, old, player)).isCanceled()) {
                continue;
            }
            BlockSnapshot snap = BlockSnapshot.create(level.dimension(), level, pos);
            if (!level.setBlock(pos, next, Block.UPDATE_ALL)) {
                continue;
            }
            if (EventHooks.onBlockPlace(player, snap, Direction.UP)) {
                snap.restore(Block.UPDATE_ALL);
                continue;
            }
            beltBlock.setPlacedBy(level, pos, next, player, new ItemStack(beltItem));
            placed++;
            if (step.elevated()) elevatedPlaced++;
            lastPlaced = pos;
        }

        if (placed <= 0) {
            player.displayClientMessage(Component.literal("路径受阻或被领地规则拦截，未能铺设").withColor(COL_ROSE), true);
            return;
        }

        if (!creative) {
            consumeBeltItems(player, beltItem, placed);
        }
        level.playSound(null, lastPlaced, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.8f, 1.18f);

        String feedback;
        int color;
        if (!creative && placed < validSteps.size()) {
            feedback = "已智能铺设 " + placed + " 格传送带（背包材料耗尽，剩余 " + (validSteps.size() - placed) + " 格未铺）";
            color = COL_AMBER;
        } else if (elevatedPlaced > 0) {
            feedback = "已智能铺设 " + placed + " 格传送带（含 " + elevatedPlaced + " 格自动跨带桥）";
            color = COL_CYAN;
        } else {
            feedback = "已智能铺设 " + placed + " 格传送带";
            color = COL_CYAN;
        }
        player.displayClientMessage(Component.literal(feedback).withColor(color), true);
    }

    /**
     * Strictly client-only input handler, 3D holographic preview, and Aerospace Glass HUD pill.
     */
    @EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
    public static final class Client {
        private static BlockPos anchor;
        private static net.minecraft.resources.ResourceKey<Level> anchorDim;
        private static Item anchorItem;
        private static boolean xFirst = true;
        private static boolean autoBridge = true;
        private static Direction startFacing = Direction.NORTH;

        private static List<BeltStep> cachedSteps = List.of();
        private static BlockPos cachedEnd;
        private static long cachedTick = Long.MIN_VALUE;

        private Client() {}

        private static void clear() {
            anchor = null;
            anchorDim = null;
            anchorItem = null;
            cachedSteps = List.of();
            cachedEnd = null;
            cachedTick = Long.MIN_VALUE;
        }

        private static boolean inWorld(net.minecraft.client.Minecraft mc) {
            return mc.player != null && mc.level != null && mc.player.isAlive()
                && !mc.player.isSpectator() && mc.screen == null && !SenclyHooks.isCutsceneActive();
        }

        private static boolean activeForHeld(net.minecraft.client.Minecraft mc) {
            if (anchor == null || !inWorld(mc)) return false;
            ItemStack held = mc.player.getMainHandItem();
            return isBeltItem(held) && held.getItem() == anchorItem && mc.level.dimension() == anchorDim;
        }

        private static BlockPos placementPos(Level level, BlockPos clicked, Direction face) {
            if (!level.hasChunkAt(clicked)) return clicked.relative(face);
            return level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(face);
        }

        private static BlockPos aimedTarget(net.minecraft.client.Minecraft mc) {
            if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                    && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                return placementPos(mc.level, hit.getBlockPos(), hit.getDirection());
            }
            return null;
        }

        private static List<BeltStep> currentPreview(net.minecraft.client.Minecraft mc) {
            if (!activeForHeld(mc)) return List.of();
            BlockPos target = aimedTarget(mc);
            if (target == null) target = anchor;
            long tick = mc.level.getGameTime();
            if (tick == cachedTick && Objects.equals(target, cachedEnd) && !cachedSteps.isEmpty()) {
                return cachedSteps;
            }
            Block beltBlock = ((BlockItem) anchorItem).getBlock();
            BlockState sample = beltBlock.defaultBlockState();
            cachedSteps = planPath(
                anchor, target, xFirst, autoBridge,
                p -> isWorldObstacle(mc.level, p),
                p -> isWorldReplaceable(mc.level, p, sample),
                startFacing
            );
            cachedEnd = target;
            cachedTick = tick;
            return cachedSteps;
        }

        @SubscribeEvent
        public static void onLogout(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
            clear();
        }

        @SubscribeEvent
        public static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
            if (anchor == null) return;
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.player == null || mc.level == null || !mc.player.isAlive() || mc.player.isSpectator()
                    || mc.level.dimension() != anchorDim) {
                clear();
                return;
            }
            ItemStack held = mc.player.getMainHandItem();
            if (!isBeltItem(held) || held.getItem() != anchorItem) {
                clear();
            }
        }

        @SubscribeEvent
        public static void onScreenOpen(net.neoforged.neoforge.client.event.ScreenEvent.Opening event) {
            if (anchor == null) return;
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (event.getNewScreen() instanceof net.minecraft.client.gui.screens.PauseScreen && mc.screen == null) {
                clear();
                FxSounds.Client.click();
                if (mc.player != null) {
                    mc.player.displayClientMessage(
                        Component.literal("已取消智能拉带预览").withColor(ControlDeck.FAINT & 0xFFFFFF), true);
                }
                event.setCanceled(true);
            } else if (event.getNewScreen() != null) {
                clear();
            }
        }

        @SubscribeEvent
        public static void onInteraction(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (!inWorld(mc)) return;
            ItemStack held = mc.player.getMainHandItem();
            if (!isBeltItem(held)) return;
            Block heldBlock = ((BlockItem) held.getItem()).getBlock();

            if (anchor == null) {
                // Sneak + Right-click a block sets smart belt drag anchor (preserve LineBuilder upgrade on different-tier belts)
                if (event.isUseItem() && event.getHand() == InteractionHand.MAIN_HAND && mc.player.isShiftKeyDown()) {
                    if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                            && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                        BlockPos hitPos = hit.getBlockPos();
                        if (!mc.level.hasChunkAt(hitPos)) return;
                        BlockState clicked = mc.level.getBlockState(hitPos);
                        if (isBeltBlock(clicked.getBlock()) && clicked.getBlock() != heldBlock) {
                            return; // Allow LineBuilder lossless whole-line tier upgrade
                        }
                        BlockPos startPos = placementPos(mc.level, hitPos, hit.getDirection()).immutable();
                        anchor = startPos;
                        anchorDim = mc.level.dimension();
                        anchorItem = held.getItem();
                        startFacing = mc.player.getDirection();
                        xFirst = (startFacing == Direction.EAST || startFacing == Direction.WEST);
                        autoBridge = true;
                        cachedTick = Long.MIN_VALUE;
                        FxSounds.Client.click();
                        mc.player.displayClientMessage(
                            Component.literal("智能拉带起点已锁定 · 瞄准终点右键批量铺设 · 滚轮/Shift+左键切换拐向与跨带 · ESC/切手取消")
                                .withColor(ControlDeck.AERO_CYAN & 0xFFFFFF), true);
                        event.setCanceled(true);
                        event.setSwingHand(false);
                    }
                }
                return;
            }

            if (!activeForHeld(mc)) {
                clear();
                return;
            }

            if (event.isUseItem()) {
                event.setCanceled(true);
                if (event.getHand() != InteractionHand.MAIN_HAND) {
                    event.setSwingHand(false);
                    return;
                }
                BlockPos endPos = aimedTarget(mc);
                if (endPos == null) {
                    event.setSwingHand(false);
                    mc.player.displayClientMessage(
                        Component.literal("请瞄准目标方块右键确认铺设终点（ESC 或切手取消）")
                            .withColor(ControlDeck.AMBER & 0xFFFFFF), true);
                    return;
                }
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new PlaceLine(anchor, endPos.immutable(), xFirst, autoBridge, startFacing.get2DDataValue()));
                FxSounds.Client.click();
                clear();
                event.setSwingHand(true);
                return;
            }

            if (event.isAttack() && mc.player.isShiftKeyDown()) {
                event.setCanceled(true);
                event.setSwingHand(false);
                toggleBend(mc);
                return;
            }

            if (event.isPickBlock()) {
                event.setCanceled(true);
                event.setSwingHand(false);
                toggleBridge(mc);
            }
        }

        @SubscribeEvent
        public static void onScroll(net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent event) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (!activeForHeld(mc) || !mc.player.isShiftKeyDown() || event.getScrollDeltaY() == 0) return;
            event.setCanceled(true);
            toggleBend(mc);
        }

        @SubscribeEvent
        public static void onKey(net.neoforged.neoforge.client.event.InputEvent.Key event) {
            if (event.getAction() != org.lwjgl.glfw.GLFW.GLFW_PRESS) return;
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (!activeForHeld(mc)) return;
            int key = event.getKey();
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_R
                    || key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT
                    || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT) {
                toggleBridge(mc);
            }
        }

        private static void toggleBend(net.minecraft.client.Minecraft mc) {
            xFirst = !xFirst;
            cachedTick = Long.MIN_VALUE;
            FxSounds.Client.click();
            if (mc.player != null) {
                mc.player.displayClientMessage(
                    Component.literal("智能拉带拐向：[" + (xFirst ? "X→Z" : "Z→X") + "]")
                        .withColor(ControlDeck.AERO_CYAN & 0xFFFFFF), true);
            }
        }

        private static void toggleBridge(net.minecraft.client.Minecraft mc) {
            autoBridge = !autoBridge;
            cachedTick = Long.MIN_VALUE;
            FxSounds.Client.click();
            if (mc.player != null) {
                mc.player.displayClientMessage(
                    Component.literal("智能拉带自动跨带：[" + (autoBridge ? "开" : "关") + "]")
                        .withColor(ControlDeck.AERO_ORANGE & 0xFFFFFF), true);
            }
        }

        private static final class BeltGhost extends net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper {
            int style; // 0 = cyan ready, 1 = orange bridge, 2 = gold short, 3 = rose blocked
            BeltGhost(com.mojang.blaze3d.vertex.VertexConsumer out) { super(out); }
            @Override public com.mojang.blaze3d.vertex.VertexConsumer setColor(int red, int green, int blue, int alpha) {
                int r, g, b, a;
                switch (style) {
                    case 1 -> { // Luminous Amber-Orange bridge (#FF9B32)
                        r = Math.min(255, 130 + red / 2);
                        g = Math.min(255, 68 + green / 2);
                        b = Math.min(255, 16 + blue / 4);
                        a = alpha * 168 / 255;
                    }
                    case 2 -> { // Amber Gold shortfall (#FFCA58)
                        r = Math.min(255, 118 + red / 2);
                        g = Math.min(255, 86 + green / 2);
                        b = Math.min(255, 24 + blue / 4);
                        a = alpha * 140 / 255;
                    }
                    case 3 -> { // Rose Red obstructed (#FF5A6B)
                        r = Math.min(255, 136 + red / 2);
                        g = Math.min(255, 20 + green / 4);
                        b = Math.min(255, 28 + blue / 4);
                        a = alpha * 135 / 255;
                    }
                    default -> { // Plasma Cyan (#3CE6F2)
                        r = Math.min(255, 22 + red / 3);
                        g = Math.min(255, 96 + green * 3 / 5);
                        b = Math.min(255, 108 + blue * 3 / 5);
                        a = alpha * 162 / 255;
                    }
                }
                parent.setColor(r, g, b, a);
                return this;
            }
        }

        @SubscribeEvent
        public static void renderWorld(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
            if (event.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.options.hideGui) return;
            List<BeltStep> steps = currentPreview(mc);
            if (steps.isEmpty()) return;

            Block beltBlock = ((BlockItem) anchorItem).getBlock();
            boolean creative = mc.player.isCreative();
            int available = creative ? Integer.MAX_VALUE : countBeltItems(mc.player, anchorItem);

            var pose = event.getPoseStack();
            var cam = event.getCamera().getPosition();
            var buffer = mc.renderBuffers().bufferSource();
            float pulse = (float) ((mc.level.getGameTime() % 20) / 20.0);

            pose.pushPose();
            try {
                pose.translate(-cam.x, -cam.y, -cam.z);

                // Pass 1: Translucent holographic belt silhouettes (Sodium + Iris friendly)
                var layer = net.minecraft.client.renderer.RenderType.entityTranslucentCull(
                    net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
                var ghost = new BeltGhost(buffer.getBuffer(layer));
                int validSeen = 0;
                for (BeltStep step : steps) {
                    if (step.blocked()) continue;
                    boolean shortItem = !creative && (++validSeen > available);
                    ghost.style = step.elevated() ? 1 : shortItem ? 2 : 0;
                    BlockState state = beltBlock.defaultBlockState().setValue(MachineBlock.FACING, step.facing());
                    pose.pushPose();
                    try {
                        pose.translate(step.pos().getX() + 0.03, step.pos().getY() + 0.01, step.pos().getZ() + 0.03);
                        pose.scale(0.94f, 0.94f, 0.94f);
                        mc.getBlockRenderer().renderSingleBlock(
                            state, pose, ignored -> ghost,
                            net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,
                            net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
                    } finally {
                        pose.popPose();
                    }
                }
                buffer.endBatch(layer);

                // Pass 2: Crisp glowing wireframes, directional flow chevrons, and amber bridge risers
                var lines = buffer.getBuffer(net.minecraft.client.renderer.RenderType.lines());
                validSeen = 0;
                for (int i = 0; i < steps.size(); i++) {
                    BeltStep step = steps.get(i);
                    BlockPos p = step.pos();
                    boolean shortItem = false;
                    if (!step.blocked()) {
                        shortItem = !creative && (++validSeen > available);
                    }
                    float r, g, b, a;
                    if (step.blocked()) {
                        r = 1.000f; g = 0.353f; b = 0.420f; a = 0.98f; // Rose Red (#FF5A6B)
                    } else if (step.elevated()) {
                        r = 1.000f; g = 0.608f; b = 0.196f; a = 0.98f; // Luminous Amber-Orange (#FF9B32)
                    } else if (shortItem) {
                        r = 1.000f; g = 0.792f; b = 0.345f; a = 0.92f; // Amber Gold (#FFCA58)
                    } else {
                        r = 0.235f; g = 0.902f; b = 0.949f; a = 0.92f; // Plasma Cyan (#3CE6F2)
                    }

                    var box = new net.minecraft.world.phys.AABB(
                        p.getX() + 0.03, p.getY() + 0.02, p.getZ() + 0.03,
                        p.getX() + 0.97, p.getY() + 0.34, p.getZ() + 0.97);
                    net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, lines, box, r, g, b, a);

                    if (step.blocked()) {
                        // Diagonal X obstruction mark on top face
                        float y = p.getY() + 0.35f;
                        drawSegment(pose, lines, p.getX() + 0.16f, y, p.getZ() + 0.16f, p.getX() + 0.84f, y, p.getZ() + 0.84f, r, g, b, 1.0f);
                        drawSegment(pose, lines, p.getX() + 0.84f, y, p.getZ() + 0.16f, p.getX() + 0.16f, y, p.getZ() + 0.84f, r, g, b, 1.0f);
                    } else {
                        // Animated directional flow chevron (>)
                        float phase = ((pulse + (i % 4) * 0.25f) % 1.0f) * 0.12f - 0.06f;
                        float cr = step.elevated() ? 1.00f : shortItem ? 1.00f : 0.62f;
                        float cg = step.elevated() ? 0.87f : shortItem ? 0.90f : 1.00f;
                        float cb = step.elevated() ? 0.45f : shortItem ? 0.56f : 1.00f;
                        drawChevron(pose, lines, p, step.facing(), phase, cr, cg, cb, 0.98f);
                    }

                    if (step.elevated()) {
                        // Luminous Amber-Orange bridge riser struts down to base level y - 1
                        float yLow = p.getY() - 0.96f;
                        float yHigh = p.getY() + 0.02f;
                        float[][] corners = {{0.10f, 0.10f}, {0.90f, 0.10f}, {0.10f, 0.90f}, {0.90f, 0.90f}};
                        for (float[] c : corners) {
                            drawSegment(pose, lines,
                                p.getX() + c[0], yLow, p.getZ() + c[1],
                                p.getX() + c[0], yHigh, p.getZ() + c[1],
                                0.95f, 0.52f, 0.14f, 0.88f);
                        }
                    }
                }

                // Highlight anchor tile with bright solar halo
                var anchorBox = new net.minecraft.world.phys.AABB(
                    anchor.getX() + 0.01, anchor.getY() + 0.01, anchor.getZ() + 0.01,
                    anchor.getX() + 0.99, anchor.getY() + 0.37, anchor.getZ() + 0.99);
                net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, lines, anchorBox, 1.00f, 0.85f, 0.35f, 0.98f);

                buffer.endBatch(net.minecraft.client.renderer.RenderType.lines());
            } finally {
                pose.popPose();
            }
        }

        private static void drawChevron(
                com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer lines,
                BlockPos p, Direction dir, float forwardShift, float r, float g, float b, float a) {
            float fx = dir.getStepX(), fz = dir.getStepZ();
            Direction right = dir.getClockWise();
            float rx = right.getStepX(), rz = right.getStepZ();
            float cx = p.getX() + 0.5f + fx * forwardShift;
            float cz = p.getZ() + 0.5f + fz * forwardShift;
            float y = p.getY() + 0.36f;
            float tipX = cx + fx * 0.24f, tipZ = cz + fz * 0.24f;
            float baseX = cx - fx * 0.14f, baseZ = cz - fz * 0.14f;
            drawSegment(pose, lines, baseX - rx * 0.24f, y, baseZ - rz * 0.24f, tipX, y, tipZ, r, g, b, a);
            drawSegment(pose, lines, baseX + rx * 0.24f, y, baseZ + rz * 0.24f, tipX, y, tipZ, r, g, b, a);
        }

        private static void drawSegment(
                com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer lines,
                float x1, float y1, float z1, float x2, float y2, float z2,
                float r, float g, float b, float a) {
            var last = pose.last();
            float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float nx = len > 1e-4f ? dx / len : 0f;
            float ny = len > 1e-4f ? dy / len : 1f;
            float nz = len > 1e-4f ? dz / len : 0f;
            lines.addVertex(last, x1, y1, z1).setColor(r, g, b, a).setNormal(last, nx, ny, nz);
            lines.addVertex(last, x2, y2, z2).setColor(r, g, b, a).setNormal(last, nx, ny, nz);
        }

        @SubscribeEvent
        public static void renderHud(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.options.hideGui || !activeForHeld(mc)) return;
            List<BeltStep> steps = currentPreview(mc);
            if (steps.isEmpty()) return;

            boolean creative = mc.player.isCreative();
            int have = creative ? 999 : countBeltItems(mc.player, anchorItem);
            int total = steps.size();
            int valid = 0, elevated = 0, blocked = 0;
            for (BeltStep s : steps) {
                if (s.blocked()) blocked++;
                else {
                    valid++;
                    if (s.elevated()) elevated++;
                }
            }

            String availText = creative ? "∞" : String.valueOf(have);
            String bendText = xFirst ? "X→Z" : "Z→X";
            String bridgeText = autoBridge ? "开" : "关";
            String primary = "智能拉带 · 共 " + total + " 格 (背包可用 " + availText + ") · [" + bendText + "] · [自动跨带: " + bridgeText + "]";

            var sub = new StringBuilder();
            if (elevated > 0) sub.append("跨桥 ").append(elevated).append(" 格 · ");
            if (blocked > 0) sub.append("受阻 ").append(blocked).append(" 格 · ");
            sub.append("右键铺设 · 滚轮/Shift+左键换向 · R/中键跨带 · ESC 取消");
            String secondary = sub.toString();

            int accent = blocked > 0 ? 0xFFFF5A6B
                : (!creative && have < valid) ? 0xFFFFCA58
                : elevated > 0 ? ControlDeck.AERO_ORANGE
                : ControlDeck.AERO_CYAN;

            var gg = event.getGuiGraphics();
            var font = mc.font;
            int screenW = gg.guiWidth();
            int screenH = gg.guiHeight();
            int maxW = Math.max(180, screenW - 24);
            int w = Math.min(maxW, Math.max(font.width(primary), font.width(secondary)) + 20);
            int h = 30;
            int x = (screenW - w) / 2;
            int y = Math.max(8, screenH - 76);

            // Aerospace Glass pill backdrop & crisp frame
            gg.fill(x, y, x + w, y + h, 0xD80B1420);
            gg.fill(x, y, x + w, y + 2, accent);
            gg.fill(x, y + h - 1, x + w, y + h, 0x882B4157);
            gg.fill(x, y + 2, x + 1, y + h - 1, 0x772B4157);
            gg.fill(x + w - 1, y + 2, x + w, y + h - 1, 0x772B4157);

            String pTrim = trim(font, primary, w - 12);
            String sTrim = trim(font, secondary, w - 12);
            gg.drawCenteredString(font, pTrim, x + w / 2, y + 6, accent);
            gg.drawCenteredString(font, sTrim, x + w / 2, y + 18, 0xFFAEC4D6);
        }

        private static String trim(net.minecraft.client.gui.Font font, String text, int maxW) {
            if (font.width(text) <= maxW) return text;
            int ell = font.width("…");
            return maxW <= ell ? "" : font.plainSubstrByWidth(text, maxW - ell) + "…";
        }
    }
}
