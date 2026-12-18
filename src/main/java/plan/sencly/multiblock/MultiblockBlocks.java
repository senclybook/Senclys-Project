package plan.sencly.multiblock;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.registries.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.research.Research;

/**
 * GTNH-style Multiblock structural components:
 *   - sencly:machine_casing       (Standard Industrial Machine Casing)
 *   - sencly:research_glass       (Translucent Research Glass)
 *   - sencly:energy_hatch         (Multiblock Energy Input Hatch, feeds controller)
 *   - sencly:item_hatch           (Multiblock Item Input/Output Hatch, proxies controller inventory)
 *   - sencly:structure_projector  (GTNH Hologram Structure Projector + Shift-Right-Click Auto-Build)
 */
public final class MultiblockBlocks {
    private MultiblockBlocks() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("sencly");
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("sencly");
    static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "sencly");

    public static final DeferredBlock<Block> MACHINE_CASING = BLOCKS.registerBlock("machine_casing", Block::new,
        Properties.of().strength(3.0F, 8.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<ResearchGlassBlock> RESEARCH_GLASS = BLOCKS.registerBlock("research_glass", ResearchGlassBlock::new,
        Properties.of().strength(1.5F, 4.0F).sound(SoundType.GLASS).noOcclusion().lightLevel(s -> 5)
            .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false).isValidSpawn((s, l, p, e) -> false));

    public static final DeferredBlock<EnergyHatchBlock> ENERGY_HATCH = BLOCKS.registerBlock("energy_hatch", EnergyHatchBlock::new,
        Properties.of().strength(3.0F, 8.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    /** Tiered energy hatches: same block entity class, capacity/rate chosen from the placed block. */
    public static final DeferredBlock<EnergyHatchBlock> ENERGY_HATCH_MV = BLOCKS.registerBlock("energy_hatch_mv", EnergyHatchBlock::new,
        Properties.of().strength(3.5F, 9.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<EnergyHatchBlock> ENERGY_HATCH_HV = BLOCKS.registerBlock("energy_hatch_hv", EnergyHatchBlock::new,
        Properties.of().strength(4.0F, 10.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<EnergyHatchBlock> ENERGY_HATCH_EV = BLOCKS.registerBlock("energy_hatch_ev", EnergyHatchBlock::new,
        Properties.of().strength(4.5F, 12.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<ItemHatchBlock> ITEM_HATCH = BLOCKS.registerBlock("item_hatch", ItemHatchBlock::new,
        Properties.of().strength(3.0F, 8.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    public static final DeferredItem<BlockItem> CASING_ITEM = ITEMS.registerItem("machine_casing", p -> tipBlock(MACHINE_CASING.get(), p, "machine_casing"));
    public static final DeferredItem<BlockItem> GLASS_ITEM = ITEMS.registerItem("research_glass", p -> tipBlock(RESEARCH_GLASS.get(), p, "research_glass"));
    public static final DeferredItem<BlockItem> ENERGY_HATCH_ITEM = ITEMS.registerItem("energy_hatch", p -> tipBlock(ENERGY_HATCH.get(), p, "energy_hatch"));
    public static final DeferredItem<BlockItem> ENERGY_HATCH_MV_ITEM = ITEMS.registerItem("energy_hatch_mv", p -> tipBlock(ENERGY_HATCH_MV.get(), p, "energy_hatch_mv"));
    public static final DeferredItem<BlockItem> ENERGY_HATCH_HV_ITEM = ITEMS.registerItem("energy_hatch_hv", p -> tipBlock(ENERGY_HATCH_HV.get(), p, "energy_hatch_hv"));
    public static final DeferredItem<BlockItem> ENERGY_HATCH_EV_ITEM = ITEMS.registerItem("energy_hatch_ev", p -> tipBlock(ENERGY_HATCH_EV.get(), p, "energy_hatch_ev"));
    public static final DeferredItem<BlockItem> ITEM_HATCH_ITEM = ITEMS.registerItem("item_hatch", p -> tipBlock(ITEM_HATCH.get(), p, "item_hatch"));
    public static final DeferredItem<ProjectorItem> PROJECTOR = ITEMS.registerItem("structure_projector",
        p -> new ProjectorItem(p.stacksTo(1)));

    public static final Supplier<BlockEntityType<EnergyHatchBE>> ENERGY_HATCH_TYPE = TYPES.register("energy_hatch",
        () -> BlockEntityType.Builder.of(EnergyHatchBE::new, ENERGY_HATCH.get(), ENERGY_HATCH_MV.get(),
            ENERGY_HATCH_HV.get(), ENERGY_HATCH_EV.get()).build(null));
    public static final Supplier<BlockEntityType<ItemHatchBE>> ITEM_HATCH_TYPE = TYPES.register("item_hatch",
        () -> BlockEntityType.Builder.of(ItemHatchBE::new, ITEM_HATCH.get()).build(null));

    private static BlockItem tipBlock(Block b, Item.Properties p, String id) {
        return new BlockItem(b, p) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
                super.appendHoverText(stack, ctx, out, flag);
                out.add(Component.translatable("tip.sencly." + id).withStyle(ChatFormatting.AQUA));
                out.add(Component.translatable("tip.sencly." + id + ".2").withStyle(ChatFormatting.GRAY));
            }
        };
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
        bus.addListener(MultiblockBlocks::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ENERGY_HATCH_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ITEM_HATCH_TYPE.get(), (be, side) -> be.proxy());
    }

    // ==================== Research Glass ====================
    public static final class ResearchGlassBlock extends TransparentBlock {
        public ResearchGlassBlock(Properties p) { super(p); }
        @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1.0F; }
    }

    // ==================== Energy Hatch ====================
    public static final class EnergyHatchBlock extends Block implements EntityBlock {
        public EnergyHatchBlock(Properties p) { super(p); }
        @Override public EnergyHatchBE newBlockEntity(BlockPos pos, BlockState state) { return new EnergyHatchBE(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != ENERGY_HATCH_TYPE.get() ? null : (w, p, st, be) -> ((EnergyHatchBE) be).tickServer((ServerLevel) w);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
            if (!l.isClientSide && l.getBlockEntity(pos) instanceof EnergyHatchBE be) {
                MultiblockHost host = be.linkedHost();
                if (host != null && host.isEnergyProducer()) {
                    p.displayClientMessage(Component.literal(String.format(
                        "§6多方块能源输出仓 · 主控存电 %d / %d FE · 绑定主控 %s",
                        be.getEnergyStored(), be.getMaxEnergyStored(), be.controllerPos.toShortString())), true);
                } else {
                    p.displayClientMessage(Component.translatable("message.sencly.energy_hatch.status",
                        be.stored, be.capacity, be.controllerPos == null ? "未绑定主控" : be.controllerPos.toShortString()), true);
                }
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    public static final class EnergyHatchBE extends BlockEntity implements IEnergyStorage {
        static final int[] TIER_CAPACITY = {64_000, 256_000, 1_024_000, 4_096_000};
        static final int[] TIER_RATE = {1_000, 4_000, 16_000, 64_000};
        private int stored;
        BlockPos controllerPos;
        final int tier, capacity, rate;

        public EnergyHatchBE(BlockPos pos, BlockState state) {
            super(ENERGY_HATCH_TYPE.get(), pos, state);
            Block block = state.getBlock();
            tier = block == ENERGY_HATCH_MV.get() ? 1 : block == ENERGY_HATCH_HV.get() ? 2 : block == ENERGY_HATCH_EV.get() ? 3 : 0;
            capacity = TIER_CAPACITY[tier];
            rate = TIER_RATE[tier];
        }

        public void bind(BlockPos controller) {
            if (Objects.equals(controllerPos, controller)) return;
            if (controllerPos != null && level != null && level.hasChunkAt(controllerPos)
                    && level.getBlockEntity(controllerPos) instanceof MultiblockHost old
                    && MultiblockHost.ownsHatch(old, worldPosition, true)) return;
            controllerPos = controller.immutable();
            setChanged();
        }

        void unbind(BlockPos controller) {
            if (!Objects.equals(controllerPos, controller)) return;
            controllerPos = null;
            setChanged();
        }

        private MultiblockHost linkedHost() {
            if (isRemoved() || level == null || controllerPos == null || !level.hasChunkAt(controllerPos)) return null;
            return level.getBlockEntity(controllerPos) instanceof MultiblockHost host
                && MultiblockHost.ownsHatch(host, worldPosition, true) ? host : null;
        }

        private boolean isOutputMode() {
            MultiblockHost host = linkedHost();
            return host != null && host.isEnergyProducer();
        }

        void tickServer(ServerLevel level) {
            if (isRemoved() || stored <= 0) return;
            MultiblockHost host = linkedHost();
            if (host != null && !host.isEnergyProducer()) {
                int offer = Math.min(rate, stored);
                int moved = host.receiveMultiblockEnergy(offer, false);
                if (moved > 0) {
                    stored -= moved;
                    setChanged();
                }
            }
        }

        @Override public int receiveEnergy(int maxReceive, boolean simulate) {
            if (isRemoved() || maxReceive <= 0 || isOutputMode()) return 0;
            int accepted = Math.min(maxReceive, Math.min(capacity - stored, rate));
            if (accepted > 0 && !simulate) { stored += accepted; setChanged(); }
            return accepted;
        }
        @Override public int extractEnergy(int maxExtract, boolean simulate) {
            if (isRemoved() || maxExtract <= 0) return 0;
            MultiblockHost host = linkedHost();
            return host != null && host.isEnergyProducer() ? host.extractMultiblockEnergy(maxExtract, simulate) : 0;
        }
        @Override public int getEnergyStored() {
            if (isRemoved()) return 0;
            MultiblockHost host = linkedHost();
            if (host != null && host.isEnergyProducer() && host instanceof IEnergyStorage es) return es.getEnergyStored();
            return stored;
        }
        @Override public int getMaxEnergyStored() {
            MultiblockHost host = linkedHost();
            if (host != null && host.isEnergyProducer() && host instanceof IEnergyStorage es) return es.getMaxEnergyStored();
            return capacity;
        }
        @Override public boolean canExtract() { return !isRemoved() && isOutputMode(); }
        @Override public boolean canReceive() { return !isRemoved() && !isOutputMode(); }

        public void writeJade(CompoundTag out) {
            out.putString("Kind", "energy");
            MultiblockHost host = linkedHost();
            boolean linked = host != null;
            boolean output = linked && host.isEnergyProducer();
            out.putBoolean("Linked", linked);
            out.putBoolean("Output", output);
            out.putInt("FE", getEnergyStored());
            out.putInt("Cap", getMaxEnergyStored());
            if (linked && controllerPos != null) out.putString("Ctrl", controllerPos.toShortString());
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            tag.putInt("Energy", stored);
            if (controllerPos != null) tag.putLong("Controller", controllerPos.asLong());
        }
        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            stored = Math.clamp(tag.getInt("Energy"), 0, capacity);
            controllerPos = tag.contains("Controller") ? BlockPos.of(tag.getLong("Controller")) : null;
        }
    }

    // ==================== Item Hatch ====================
    public static final class ItemHatchBlock extends Block implements EntityBlock {
        public ItemHatchBlock(Properties p) { super(p); }
        @Override public ItemHatchBE newBlockEntity(BlockPos pos, BlockState state) { return new ItemHatchBE(pos, state); }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
            if (!l.isClientSide && l.getBlockEntity(pos) instanceof ItemHatchBE be) {
                p.displayClientMessage(Component.translatable("message.sencly.item_hatch.status",
                    be.controllerPos == null ? "未绑定主控" : be.controllerPos.toShortString()), true);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    public static final class ItemHatchBE extends BlockEntity {
        BlockPos controllerPos;

        public ItemHatchBE(BlockPos pos, BlockState state) { super(ITEM_HATCH_TYPE.get(), pos, state); }

        public void bind(BlockPos controller) {
            if (Objects.equals(controllerPos, controller)) return;
            if (controllerPos != null && level != null && level.hasChunkAt(controllerPos)
                    && level.getBlockEntity(controllerPos) instanceof MultiblockHost old
                    && MultiblockHost.ownsHatch(old, worldPosition, false)) return;
            controllerPos = controller.immutable();
            setChanged();
        }

        void unbind(BlockPos controller) {
            if (!Objects.equals(controllerPos, controller)) return;
            controllerPos = null;
            setChanged();
        }

        private IItemHandler delegate() {
            if (isRemoved() || level == null || controllerPos == null || !level.hasChunkAt(controllerPos)) return null;
            return level.getBlockEntity(controllerPos) instanceof MultiblockHost host
                && MultiblockHost.ownsHatch(host, worldPosition, false) ? host.multiblockItems() : null;
        }

        // Keep one forwarding facade; cached capabilities never retain an obsolete host.
        private final IItemHandler forwarding = new IItemHandler() {
            @Override public int getSlots() { var h = delegate(); return h == null ? 0 : h.getSlots(); }
            @Override public int getSlotLimit(int slot) { var h = delegate(); return h == null || slot < 0 || slot >= h.getSlots() ? 0 : h.getSlotLimit(slot); }
            @Override public ItemStack getStackInSlot(int slot) { var h = delegate(); return h == null || slot < 0 || slot >= h.getSlots() ? ItemStack.EMPTY : h.getStackInSlot(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { var h = delegate(); return h != null && slot >= 0 && slot < h.getSlots() && h.isItemValid(slot, stack); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { var h = delegate(); return h == null || slot < 0 || slot >= h.getSlots() ? stack : h.insertItem(slot, stack, simulate); }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { var h = delegate(); return h == null || slot < 0 || slot >= h.getSlots() ? ItemStack.EMPTY : h.extractItem(slot, amount, simulate); }
        };

        IItemHandler proxy() { return forwarding; }

        public void writeJade(CompoundTag out) {
            out.putString("Kind", "item");
            IItemHandler h = delegate();
            out.putBoolean("Linked", h != null);
            if (h != null && controllerPos != null) {
                out.putString("Ctrl", controllerPos.toShortString());
                int slots = h.getSlots(), used = 0;
                for (int i = 0; i < slots; i++) if (!h.getStackInSlot(i).isEmpty()) used++;
                out.putInt("Used", used);
                out.putInt("Slots", slots);
            }
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            if (controllerPos != null) tag.putLong("Controller", controllerPos.asLong());
        }
        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            controllerPos = tag.contains("Controller") ? BlockPos.of(tag.getLong("Controller")) : null;
        }
    }

    // ==================== GTNH Structure Hologram Projector ====================
    public static final class ProjectorItem extends Item {
        public ProjectorItem(Properties p) { super(p); }

        @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
            out.add(Component.translatable("tip.sencly.structure_projector").withStyle(ChatFormatting.AQUA));
            out.add(Component.translatable("tip.sencly.structure_projector.2").withStyle(ChatFormatting.GRAY));
        }

        @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext ctx) {
            Level level = ctx.getLevel();
            BlockPos pos = ctx.getClickedPos();
            if (!(level.getBlockEntity(pos) instanceof MultiblockHost host)) return InteractionResult.PASS;
            if (!(ctx.getPlayer() instanceof ServerPlayer player) || !(level instanceof ServerLevel server)) {
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (player.isShiftKeyDown()) {
                autoBuild(server, player, pos, host);
            } else {
                inspect(server, player, pos, host);
            }
            return InteractionResult.SUCCESS;
        }

        public static void inspect(ServerLevel server, ServerPlayer player, BlockPos pos, MultiblockHost host) {
            CheckResult res = host.checkAndUpdate(server);
            MultiblockNet.sendPreview(player, pos, res, host.blueprint());
            if (res.formed()) {
                if (host.blueprint().maxTiers() <= 1) {
                    player.sendSystemMessage(Component.literal(String.format(
                        "§b✓ 多方块结构已成型！§f规格 %s · 能源仓 %d / 物料仓 %d",
                        host.blueprint().dimensionsLabel(), res.energyHatches().size(), res.itemHatches().size())));
                } else {
                    double speed = MultiblockBlueprint.speedNumerator(res.tiers()) / 2.0;
                    player.sendSystemMessage(Component.literal(String.format(
                        "§b✓ 多方块结构已成型！§f当前 §e%d 层§f（速度 §b%.1fx§f）· 能源仓 %d / 物料仓 %d%s",
                        res.tiers(), speed, res.energyHatches().size(), res.itemHatches().size(),
                        res.tiers() < host.blueprint().maxTiers() ? " · 已投影下一层加高蓝图" : "")));
                }
            } else {
                Mismatch first = res.mismatches().getFirst();
                String summary = summarizeMissing(res.mismatches());
                player.sendSystemMessage(Component.literal(String.format(
                    "§e⚠ 多方块未成型（共 %d 处）· 已开启 20 秒全息投影", res.mismatches().size())));
                player.sendSystemMessage(Component.literal(String.format(
                    "§7首处：%s @ (%d, %d, %d)%s · 待补：%s",
                    first.expected().label, first.pos().x(), first.pos().y(), first.pos().z(),
                    first.occupied() ? "（需先清理杂物）" : "", summary)));
            }
        }

        private static void autoBuild(ServerLevel server, ServerPlayer player, BlockPos pos, MultiblockHost host) {
            if (!player.mayBuild() || player.isSpectator()) return;
            String required = requiredResearch(host);
            if (required != null && !player.isCreative() && !Research.isUnlocked(player, required)) {
                player.sendSystemMessage(Component.literal(
                    "§c该多方块需要先在科技树解锁研究节点「" + required + "」。投影仪不会替你跳过阶段。"));
                inspect(server, player, pos, host);
                return;
            }
            CheckResult before = host.checkAndUpdate(server);
            if (before.formed()) {
                if (before.tiers() < host.blueprint().maxTiers()) {
                    autoUpgradeTier(server, player, pos, host, before);
                } else {
                    inspect(server, player, pos, host);
                }
                return;
            }
            // Build bottom-up cleanly using blocks from inventory (or creative mode).
            List<Mismatch> ordered = new ArrayList<>(before.mismatches());
            ordered.sort(Comparator.comparingInt(m -> m.pos().y()));
            int placed = 0;
            for (Mismatch m : ordered) {
                if (m.expected() == Role.AIR || m.expected() == Role.CONTROLLER || m.occupied()) continue;
                BlockPos target = MultiblockHost.toBlockPos(m.pos());
                if (!server.isInWorldBounds(target) || !server.getWorldBorder().isWithinBounds(target)
                        || !server.mayInteract(player, target)) continue;
                if (!server.getBlockState(target).canBeReplaced()) continue;
                Block block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(m.preferredBlockId())).orElse(null);
                if (block == null || block == Blocks.AIR) continue;
                Item item = block.asItem();
                if (!player.isCreative() && !consumeOne(player, item)) continue;
                server.setBlockAndUpdate(target, block.defaultBlockState());
                placed++;
            }
            if (placed > 0) {
                server.playSound(null, pos, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.5f, 1.35f);
                player.getInventory().setChanged();
                player.containerMenu.broadcastChanges();
            }
            CheckResult after = host.checkAndUpdate(server);
            MultiblockNet.sendPreview(player, pos, after, host.blueprint());
            if (after.formed()) {
                player.sendSystemMessage(Component.literal("§b★ 全息自动搭建完成：放置 " + placed + " 块，多方块结构已成型！"));
            } else {
                player.sendSystemMessage(Component.literal("§e已自动放置 " + placed + " 块，仍缺："
                    + summarizeMissing(after.mismatches()) + "（已更新全息蓝图投影）"));
            }
        }

        /** GTNH-style tech gate for the convenience auto-build, keyed by controller id. */
        private static String requiredResearch(MultiblockHost host) {
            return switch (host.blueprint().controllerId()) {
                case "sencly:chemical_reactor" -> "chemistry";
                case "sencly:planetary_tower" -> "planetary_logistics";
                case "sencly:interstellar_tower" -> "interstellar_logistics";
                case "sencly:rail_ejector", "sencly:ray_receiver", "sencly:vertical_silo" -> "dyson_swarm";
                default -> null;
            };
        }

        private static void autoUpgradeTier(ServerLevel server, ServerPlayer player, BlockPos pos,
                                            MultiblockHost host, CheckResult before) {
            TierUpgradePlan plan = host.blueprint().planTierUpgrade(
                MultiblockHost.toPos(pos), before.facing(), before.tiers(),
                p -> MultiblockHost.blockIdAt(server, MultiblockHost.toBlockPos(p)));
            if (!plan.blockedAbove().isEmpty()) {
                Pos first = plan.blockedAbove().getFirst();
                player.sendSystemMessage(Component.literal(String.format(
                    "§e⚠ 无法加高至第 %d 层：顶部上方 (%d, %d, %d) 等 %d 处有阻挡，请先清理上方空间。",
                    plan.targetTier(), first.x(), first.y(), first.z(), plan.blockedAbove().size())));
                inspect(server, player, pos, host);
                return;
            }
            if (!plan.possible()) {
                inspect(server, player, pos, host);
                return;
            }
            // Verify world bounds & permissions for every touched block BEFORE mutating anything.
            for (Pos p : plan.liftUpByOne()) {
                BlockPos bp = MultiblockHost.toBlockPos(p);
                BlockPos up = bp.above();
                if (!canEdit(server, player, bp) || !canEdit(server, player, up)
                        || !server.getBlockState(up).canBeReplaced()) {
                    player.sendSystemMessage(Component.literal("§e⚠ 顶部上方空间受保护或超出建筑高度，无法自动加高。"));
                    return;
                }
            }
            for (Pos p : plan.placeBlocks().keySet()) {
                BlockPos bp = MultiblockHost.toBlockPos(p);
                if (!canEdit(server, player, bp)) {
                    player.sendSystemMessage(Component.literal("§e⚠ 目标位置受保护或超出建筑高度，无法自动加高。"));
                    return;
                }
            }
            // Verify full inventory stock before mutating (100% atomic upgrade!).
            if (!player.isCreative()) {
                List<String> missing = new ArrayList<>();
                for (var e : plan.neededItems().entrySet()) {
                    Block blk = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(e.getKey())).orElse(null);
                    if (blk == null || blk == Blocks.AIR) return;
                    int have = countItem(player, blk.asItem());
                    if (have < e.getValue()) {
                        missing.add(blk.getName().getString() + "×" + (e.getValue() - have));
                    }
                }
                if (!missing.isEmpty()) {
                    player.sendSystemMessage(Component.literal(
                        "§e加高至第 " + plan.targetTier() + " 层还缺：" + String.join("、", missing)));
                    inspect(server, player, pos, host);
                    return;
                }
                for (var e : plan.neededItems().entrySet()) {
                    Block blk = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(e.getKey())).orElseThrow();
                    for (int i = 0; i < e.getValue(); i++) consumeOne(player, blk.asItem());
                }
            }
            // 1. Lift reusable old-cap blocks up by +1 cleanly.
            for (Pos p : plan.liftUpByOne()) {
                BlockPos bp = MultiblockHost.toBlockPos(p);
                BlockState oldState = server.getBlockState(bp);
                server.setBlockAndUpdate(bp.above(), oldState);
            }
            // 2. Clear hollow core slots left behind.
            for (Pos p : plan.clearToAir()) {
                server.setBlockAndUpdate(MultiblockHost.toBlockPos(p), Blocks.AIR.defaultBlockState());
            }
            // 3. Place newly consumed ring + new-cap corner blocks.
            for (var e : plan.placeBlocks().entrySet()) {
                Block blk = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(e.getValue())).orElse(null);
                if (blk != null && blk != Blocks.AIR) {
                    server.setBlockAndUpdate(MultiblockHost.toBlockPos(e.getKey()), blk.defaultBlockState());
                }
            }
            server.playSound(null, pos, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.55f, 1.45f);
            player.getInventory().setChanged();
            player.containerMenu.broadcastChanges();
            CheckResult after = host.checkAndUpdate(server);
            MultiblockNet.sendPreview(player, pos, after, host.blueprint());
            double speed = MultiblockBlueprint.speedNumerator(after.tiers()) / 2.0;
            player.sendSystemMessage(Component.literal(String.format(
                "§b★ 多方块已自动加高至 §e%d 层§b（速度 §f%.1fx§b）！", after.tiers(), speed)));
        }

        private static boolean canEdit(ServerLevel server, ServerPlayer player, BlockPos target) {
            return server.isInWorldBounds(target) && server.getWorldBorder().isWithinBounds(target)
                && server.mayInteract(player, target);
        }

        private static int countItem(ServerPlayer player, Item item) {
            int total = 0;
            for (ItemStack s : player.getInventory().items) {
                if (!s.isEmpty() && s.is(item)) total += s.getCount();
            }
            return total;
        }

        private static boolean consumeOne(ServerPlayer player, Item item) {
            var inv = player.getInventory();
            for (ItemStack s : inv.items) {
                if (!s.isEmpty() && s.is(item)) {
                    s.shrink(1);
                    return true;
                }
            }
            return false;
        }

        private static String summarizeMissing(List<Mismatch> mismatches) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (Mismatch m : mismatches) {
                String label = m.expected() == Role.AIR ? "清空中心空气" : m.expected().label;
                counts.merge(label, 1, Integer::sum);
            }
            List<String> parts = new ArrayList<>();
            counts.forEach((k, v) -> parts.add(k + "×" + v));
            return String.join("、", parts);
        }
    }
}
