package plan.sencly;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;

/**
 * GTNH-style Multiblock Dyson Swarm & Sphere megastructure:
 *   - sencly:dyson_casing   (structural frame for Ejector 5x3x5, Receiver 5x5x4 & Silo 3x3x8)
 *   - sencly:rail_ejector   (EM-Rail Ejector: consumes Solar Sails + 12,000 FE to launch sails into star orbit)
 *   - sencly:ray_receiver   (Ray Receiver: converts orbiting Dyson Swarm energy into 176..6,400 FE/t, or 9,600 FE/t with Graviton Lens)
 *   - sencly:solar_sail     (Orbital photovoltaic sail projectile)
 *   - sencly:graviton_lens  (Focus catalyst for 1.5x Ray Receiver output & Green Gravity Matrix synthesis)
 */
public final class DysonSwarm {
    private DysonSwarm() {}

    private static boolean directSky(ServerLevel world, BlockPos pos) {
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        // Source-height data is updated synchronously by block placement; light
        // propagation can still report the old sky value for part of a tick.
        return chunk != null && pos.getY() >= chunk.getSkyLightSources()
            .getLowestSourceY(pos.getX() & 15, pos.getZ() & 15) && world.canSeeSky(pos);
    }

    private record Witness(BlockPos pos, Block type) {}
    private record FootprintChunk(int x, int z, Witness[] slots) {}
    private record ReceiverFootprint(FootprintChunk[] chunks) {
        static ReceiverFootprint capture(ServerLevel world, BlockPos origin, MultiblockBlueprint.CheckResult valid) {
            var grouped = new LinkedHashMap<net.minecraft.world.level.ChunkPos, List<Witness>>();
            for (var slot : MultiblockBlueprint.RAY_RECEIVER.slotsForTiers(valid.tiers())) {
                var pos = MultiblockHost.toBlockPos(valid.facing().toWorld(MultiblockHost.toPos(origin),
                    slot.lx(), slot.ly(), slot.lz()));
                var chunkPos = new net.minecraft.world.level.ChunkPos(pos);
                var chunk = world.getChunkSource().getChunkNow(chunkPos.x, chunkPos.z);
                if (chunk == null) return null;
                grouped.computeIfAbsent(chunkPos, key -> new ArrayList<>())
                    .add(new Witness(pos, chunk.getBlockState(pos).getBlock()));
            }
            var batches = new FootprintChunk[grouped.size()];
            int i = 0;
            for (var entry : grouped.entrySet()) {
                batches[i++] = new FootprintChunk(entry.getKey().x, entry.getKey().z,
                    entry.getValue().toArray(Witness[]::new));
            }
            return new ReceiverFootprint(batches);
        }

        boolean unchanged(ServerLevel world) {
            // Fixed resolved footprint; no rotation search, hatches or position
            // allocations during an ordinary generation tick.
            for (var group : chunks) {
                var chunk = world.getChunkSource().getChunkNow(group.x, group.z);
                if (chunk == null) return false;
                for (var slot : group.slots) {
                    if (chunk.getBlockState(slot.pos).getBlock() != slot.type) return false;
                }
            }
            return true;
        }
    }

    public static final DeferredBlock<Block> DYSON_CASING = Industry.BLOCKS.registerBlock("dyson_casing", Block::new,
        Properties.of().strength(3.5F, 10.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<EjectorBlock> RAIL_EJECTOR = Industry.BLOCKS.registerBlock("rail_ejector", EjectorBlock::new,
        Properties.of().strength(3.5F, 10.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()
            .lightLevel(s -> 9).pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<ReceiverBlock> RAY_RECEIVER = Industry.BLOCKS.registerBlock("ray_receiver", ReceiverBlock::new,
        Properties.of().strength(3.5F, 10.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()
            .lightLevel(s -> 11).pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<SiloBlock> VERTICAL_SILO = Industry.BLOCKS.registerBlock("vertical_silo", SiloBlock::new,
        Properties.of().strength(4.0F, 12.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()
            .lightLevel(s -> 10).pushReaction(PushReaction.BLOCK));

    public static final DeferredItem<BlockItem> DYSON_CASING_ITEM = Sencly.ITEMS.registerItem("dyson_casing",
        p -> ItemHints.block(DYSON_CASING.get(), p, "dyson_casing"));
    public static final DeferredItem<BlockItem> RAIL_EJECTOR_ITEM = Sencly.ITEMS.registerItem("rail_ejector",
        p -> ItemHints.block(RAIL_EJECTOR.get(), p, "rail_ejector"));
    public static final DeferredItem<BlockItem> RAY_RECEIVER_ITEM = Sencly.ITEMS.registerItem("ray_receiver",
        p -> ItemHints.block(RAY_RECEIVER.get(), p, "ray_receiver"));
    public static final DeferredItem<BlockItem> VERTICAL_SILO_ITEM = Sencly.ITEMS.registerItem("vertical_silo",
        p -> ItemHints.block(VERTICAL_SILO.get(), p, "vertical_silo"));

    public static final DeferredItem<Item> SOLAR_SAIL = Sencly.part("solar_sail");
    public static final DeferredItem<Item> GRAVITON_LENS = Sencly.part("graviton_lens");
    public static final DeferredItem<Item> CARRIER_ROCKET = Sencly.part("carrier_rocket");

    public static final Supplier<BlockEntityType<EjectorBE>> EJECTOR_TYPE = Industry.TYPES.register("rail_ejector",
        () -> BlockEntityType.Builder.of(EjectorBE::new, RAIL_EJECTOR.get()).build(null));
    public static final Supplier<BlockEntityType<ReceiverBE>> RECEIVER_TYPE = Industry.TYPES.register("ray_receiver",
        () -> BlockEntityType.Builder.of(ReceiverBE::new, RAY_RECEIVER.get()).build(null));
    public static final Supplier<BlockEntityType<SiloBE>> SILO_TYPE = Industry.TYPES.register("vertical_silo",
        () -> BlockEntityType.Builder.of(SiloBE::new, VERTICAL_SILO.get()).build(null));

    static void register(IEventBus bus) {
        bus.addListener(DysonSwarm::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, EJECTOR_TYPE.get(), (be, side) -> be.port);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, EJECTOR_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, RECEIVER_TYPE.get(), (be, side) -> be.port);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, RECEIVER_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SILO_TYPE.get(), (be, side) -> be.port);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SILO_TYPE.get(), (be, side) -> be);
    }

    // ==================== Persistent Per-Team Dyson Swarm & Sphere State ====================
    public static final class SwarmData extends SavedData {
        private static final String KEY = "sencly_dyson_swarm";
        final DysonLedger ledger = new DysonLedger();

        static SwarmData get(MinecraftServer server) {
            if (server == null || !server.isSameThread()) return new SwarmData();
            return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(SwarmData::new, SwarmData::load), KEY);
        }

        private static SwarmData load(CompoundTag tag, HolderLookup.Provider reg) {
            SwarmData d = new SwarmData();
            d.ledger.putLegacy(
                Math.clamp(tag.getInt("ActiveSails"), 0, DysonMath.MAX_SWARM_SAILS),
                Math.max(0, tag.getInt("TotalLaunched")),
                Math.clamp(tag.getInt("ActiveNodes"), 0, DysonMath.MAX_SHELL_NODES),
                Math.max(0, tag.getInt("TotalRockets")));
            ListTag list = tag.getList("Teams", 10);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag ct = (CompoundTag) list.get(i);
                if (!ct.contains("Id")) continue;
                d.ledger.putTeam(ct.getUUID("Id"),
                    Math.clamp(ct.getInt("ActiveSails"), 0, DysonMath.MAX_SWARM_SAILS),
                    Math.max(0, ct.getInt("TotalLaunched")),
                    Math.clamp(ct.getInt("ActiveNodes"), 0, DysonMath.MAX_SHELL_NODES),
                    Math.max(0, ct.getInt("TotalRockets")));
            }
            return d;
        }

        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            DysonLedger.Counters legacy = ledger.legacy();
            tag.putInt("ActiveSails", legacy.activeSails);
            tag.putInt("TotalLaunched", legacy.totalLaunched);
            tag.putInt("ActiveNodes", legacy.activeNodes);
            tag.putInt("TotalRockets", legacy.totalRockets);
            ListTag list = new ListTag();
            for (var e : ledger.teams().entrySet()) {
                CompoundTag ct = new CompoundTag();
                ct.putUUID("Id", e.getKey());
                ct.putInt("ActiveSails", e.getValue().activeSails);
                ct.putInt("TotalLaunched", e.getValue().totalLaunched);
                ct.putInt("ActiveNodes", e.getValue().activeNodes);
                ct.putInt("TotalRockets", e.getValue().totalRockets);
                list.add(ct);
            }
            tag.put("Teams", list);
            return tag;
        }
    }

    /** Global sails across every team (used by the shared 3D megastructure renderer and legacy callers). */
    public static int getActiveSails(MinecraftServer server) {
        return server == null ? 0 : SwarmData.get(server).ledger.globalSails();
    }

    /** Sails owned by one team; old pre-team saves are visible until the first team claims them. */
    public static int getActiveSails(MinecraftServer server, UUID team) {
        if (server == null) return 0;
        return team == null ? getActiveSails(server) : SwarmData.get(server).ledger.sails(team);
    }

    public static int getActiveNodes(MinecraftServer server) {
        return server == null ? 0 : SwarmData.get(server).ledger.globalNodes();
    }

    public static int getActiveNodes(MinecraftServer server, UUID team) {
        if (server == null) return 0;
        return team == null ? getActiveNodes(server) : SwarmData.get(server).ledger.nodes(team);
    }

    /** Legacy/untracked launch (tools, tests, unclaimed blocks); counts only toward the shared global sky. */
    public static int launchSail(MinecraftServer server, int count) { return launchSail(server, null, count); }

    /** Launches one or more Solar Sails into the owning team's swarm. */
    public static int launchSail(MinecraftServer server, UUID team, int count) {
        if (server == null || count <= 0) return 0;
        SwarmData data = SwarmData.get(server);
        int after = data.ledger.launchSails(team, count, DysonMath.MAX_SWARM_SAILS);
        data.setDirty();
        return after;
    }

    public static int launchRocket(MinecraftServer server, int count) { return launchRocket(server, null, count); }

    /** Launches one or more Carrier Rockets into the owning team's Dyson Sphere shell. */
    public static int launchRocket(MinecraftServer server, UUID team, int count) {
        if (server == null || count <= 0) return 0;
        SwarmData data = SwarmData.get(server);
        int after = data.ledger.launchRockets(team, count, DysonMath.MAX_SHELL_NODES);
        data.setDirty();
        return after;
    }

    // ==================== 5x3x5 Multiblock EM-Rail Ejector ====================
    public static final class EjectorBlock extends Block implements EntityBlock {
        static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
        EjectorBlock(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(WorkshopVisual.FORMED, false));
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            if (!level.isClientSide && placer instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof EjectorBE be) be.bindTeam(sp);
        }

        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING);
            b.add(WorkshopVisual.FORMED);
        }

        @Override public EjectorBE newBlockEntity(BlockPos pos, BlockState state) { return new EjectorBE(pos, state); }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != EJECTOR_TYPE.get() ? null
                : (w, p, st, be) -> ((EjectorBE) be).tickServer((ServerLevel) w);
        }

        @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            if (!level.isClientSide) Containers.dropContentsOnDestroy(state, next, level, pos);
            super.onRemove(state, level, pos, next, moving);
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || stack.isEmpty())
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (stack.is(MultiblockBlocks.PROJECTOR.get()))
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)
                    || !(level.getBlockEntity(pos) instanceof EjectorBE be))
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            be.bindTeam(sp);
            if (stack.is(SOLAR_SAIL.get())) {
                ItemStack rem = be.insertSails(stack.copy());
                int moved = stack.getCount() - rem.getCount();
                if (moved > 0) {
                    if (!sp.isCreative()) stack.shrink(moved);
                    sp.displayClientMessage(Component.literal("§b已装填太阳帆 ×" + moved
                        + " · 弹射器余量 " + be.countSails()), true);
                    return ItemInteractionResult.SUCCESS;
                }
            }
            openOrInspect(sl, sp, pos, be);
            return ItemInteractionResult.SUCCESS;
        }

        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer sp && level instanceof ServerLevel sl
                    && level.getBlockEntity(pos) instanceof EjectorBE be) {
                openOrInspect(sl, sp, pos, be);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        private static void openOrInspect(ServerLevel sl, ServerPlayer sp, BlockPos pos, EjectorBE be) {
            be.bindTeam(sp);
            var res = be.checkAndUpdate(sl);
            if (!res.formed()) {
                MultiblockBlocks.ProjectorItem.inspect(sl, sp, pos, be);
            } else {
                sp.openMenu(be);
            }
        }
    }

    public static final class EjectorBE extends BaseContainerBlockEntity
            implements IEnergyStorage, WorldlyContainer, MultiblockHost {
        private static final int SIZE = 9;
        private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        boolean formed;
        boolean skyClear;
        int missingCount;
        private MultiblockBlueprint.Facing lastFacing = MultiblockBlueprint.Facing.NORTH;
        private int energy, progress, checkTicks;
        UUID ownerTeam;

        void bindTeam(ServerPlayer sp) {
            if (ownerTeam != null || sp == null) return;
            UUID id = plan.sencly.research.Research.teamId(sp);
            if (id != null) { ownerTeam = id; setChanged(); }
        }

        public EjectorBE(BlockPos pos, BlockState state) { super(EJECTOR_TYPE.get(), pos, state); }

        @Override public MultiblockBlueprint blueprint() { return MultiblockBlueprint.RAIL_EJECTOR; }
        @Override public MultiblockBlueprint.Facing preferredFacing() { return lastFacing; }
        @Override public IItemHandler multiblockItems() { return !isRemoved() && formed ? port : null; }
        @Override public int receiveMultiblockEnergy(int maxReceive, boolean simulate) { return receiveEnergy(maxReceive, simulate); }

        @Override public MultiblockBlueprint.CheckResult checkAndUpdate(ServerLevel server) {
            var res = MultiblockHost.validateAndBind(server, worldPosition, MultiblockBlueprint.RAIL_EJECTOR, lastFacing);
            boolean sky = directSky(server, muzzleTop(res.facing()));
            boolean changed = formed != res.formed() || skyClear != sky || missingCount != res.mismatches().size();
            formed = res.formed();
            MultiblockVisual.setFormed(server, worldPosition, formed);
            skyClear = sky;
            missingCount = res.mismatches().size();
            lastFacing = res.facing();
            if (changed) setChanged();
            return res;
        }

        private BlockPos muzzleTop(MultiblockBlueprint.Facing f) {
            return MultiblockHost.toBlockPos(f.toWorld(MultiblockHost.toPos(worldPosition), 0, 4, 1));
        }

        public int countSails() {
            int total = 0;
            for (ItemStack s : items) if (s.is(SOLAR_SAIL.get())) total += s.getCount();
            return total;
        }

        ItemStack insertSails(ItemStack stack) {
            if (!stack.is(SOLAR_SAIL.get())) return stack;
            ItemStack rem = stack.copy();
            for (int i = 0; i < SIZE && !rem.isEmpty(); i++) {
                ItemStack cur = items.get(i);
                if (cur.isEmpty()) {
                    int take = Math.min(rem.getCount(), rem.getMaxStackSize());
                    items.set(i, rem.split(take));
                } else if (ItemStack.isSameItemSameComponents(cur, rem) && cur.getCount() < cur.getMaxStackSize()) {
                    int take = Math.min(rem.getCount(), cur.getMaxStackSize() - cur.getCount());
                    cur.grow(take);
                    rem.shrink(take);
                }
            }
            if (rem.getCount() != stack.getCount()) setChanged();
            return rem;
        }

        private boolean consumeOneSail() {
            for (int i = 0; i < SIZE; i++) {
                ItemStack s = items.get(i);
                if (s.is(SOLAR_SAIL.get())) {
                    s.shrink(1);
                    if (s.isEmpty()) items.set(i, ItemStack.EMPTY);
                    return true;
                }
            }
            return false;
        }

        void tickServer(ServerLevel server) {
            if (checkTicks++ % 20 == 0) checkAndUpdate(server);
            if (!formed || !skyClear) return;
            int currentSails = getActiveSails(server.getServer(), ownerTeam);
            if (currentSails >= DysonMath.MAX_SWARM_SAILS) return;
            if (countSails() <= 0 || energy < DysonMath.EJECTOR_RATE) return;

            // Commit a sail only after verifying the same tick's muzzle and frame.
            if (progress + 1 >= DysonMath.EJECTOR_CYCLE_TICKS
                    && (!checkAndUpdate(server).formed() || !skyClear)) return;
            energy -= DysonMath.EJECTOR_RATE;
            progress++;
            if (progress % 5 == 0) {
                BlockPos m = muzzleTop(lastFacing);
                server.sendParticles(ParticleTypes.ELECTRIC_SPARK, m.getX() + 0.5, m.getY() - 0.5, m.getZ() + 0.5,
                    3, 0.2, 0.4, 0.2, 0.04);
            }
            if (progress >= DysonMath.EJECTOR_CYCLE_TICKS) {
                if (consumeOneSail()) {
                    int after = launchSail(server.getServer(), ownerTeam, 1);
                    BlockPos m = muzzleTop(lastFacing);
                    for (int dy = 0; dy < 18; dy++) {
                        server.sendParticles(ParticleTypes.END_ROD, m.getX() + 0.5, m.getY() + dy * 0.9, m.getZ() + 0.5,
                            2, 0.08, 0.1, 0.08, 0.02);
                    }
                    server.sendParticles(ParticleTypes.FLAME, m.getX() + 0.5, m.getY() + 0.5, m.getZ() + 0.5,
                        12, 0.25, 0.25, 0.25, 0.08);
                    if (!FactoryMute.muted(server, worldPosition))
                        server.playSound(null, m, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.65f, 1.45f);
                    if (after == 1 || after == 50 || after == 100 || after == 200 || after == DysonMath.MAX_SWARM_SAILS) {
                        var msg = Component.literal("§6☀ 戴森云轨道更新：§f在轨太阳帆 §e" + after + " / "
                            + DysonMath.MAX_SWARM_SAILS + "§f（射线接收站单台出力 §b"
                            + DysonMath.rayReceiverOutput(after, true) + " FE/t§f）");
                        for (ServerPlayer sp : server.getServer().getPlayerList().getPlayers()) {
                            sp.sendSystemMessage(msg);
                        }
                    }
                }
                progress = 0;
            }
            setChanged();
        }

        void writeJade(CompoundTag tag) {
            if (level instanceof ServerLevel sl) {
                checkAndUpdate(sl);
                tag.putInt("Swarm", getActiveSails(sl.getServer(), ownerTeam));
            }
            tag.putString("Kind", "ejector");
            tag.putBoolean("Formed", formed);
            tag.putBoolean("Sky", skyClear);
            tag.putInt("Missing", missingCount);
            tag.putInt("FE", energy);
            tag.putInt("Cap", DysonMath.EJECTOR_CAPACITY);
            tag.putInt("Sails", countSails());
            tag.putInt("Progress", progress * 100 / DysonMath.EJECTOR_CYCLE_TICKS);
        }

        @Override public int getContainerSize() { return SIZE; }
        @Override protected NonNullList<ItemStack> getItems() { return items; }
        @Override protected void setItems(NonNullList<ItemStack> contents) { items = contents; }
        @Override protected Component getDefaultName() { return Component.literal("轨道弹射器 · 放入太阳帆"); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return !isRemoved() && stack.is(SOLAR_SAIL.get()); }
        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0,1,2,3,4,5,6,7,8}; }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) { return canPlaceItem(slot, stack); }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return false; }

        private final IItemHandler port = new IItemHandler() {
            private final InvWrapper inv = new InvWrapper(EjectorBE.this);
            @Override public int getSlots() { return SIZE; }
            @Override public ItemStack getStackInSlot(int slot) { return isRemoved() ? ItemStack.EMPTY : getItem(slot); }
            @Override public int getSlotLimit(int slot) { return getMaxStackSize(); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return canPlaceItem(slot, stack); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return canPlaceItem(slot, stack) ? inv.insertItem(slot, stack, simulate) : stack;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        };

        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (amount <= 0 || !canReceive()) return 0;
            int accepted = Math.min(amount, DysonMath.EJECTOR_CAPACITY - energy);
            if (!simulate && accepted > 0) { energy += accepted; setChanged(); }
            return accepted;
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return isRemoved() ? 0 : energy; }
        @Override public int getMaxEnergyStored() { return DysonMath.EJECTOR_CAPACITY; }
        @Override public boolean canReceive() { return !isRemoved() && energy < DysonMath.EJECTOR_CAPACITY; }
        @Override public boolean canExtract() { return false; }

        @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) {
            return new AbstractContainerMenu(MenuType.GENERIC_9x1, id) {
                @Override public boolean stillValid(Player player) { return EjectorBE.this.stillValid(player); }
                @Override public ItemStack quickMoveStack(Player player, int index) {
                    if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
                    Slot src = slots.get(index);
                    if (!src.hasItem()) return ItemStack.EMPTY;
                    ItemStack st = src.getItem(), before = st.copy();
                    if (index < SIZE ? !moveItemStackTo(st, SIZE, slots.size(), true)
                            : !canPlaceItem(0, st) || !moveItemStackTo(st, 0, SIZE, false)) return ItemStack.EMPTY;
                    if (st.isEmpty()) src.setByPlayer(ItemStack.EMPTY); else src.setChanged();
                    src.onTake(player, st);
                    return before;
                }
                {
                    for (int i = 0; i < SIZE; i++) {
                        addSlot(new Slot(EjectorBE.this, i, 8 + 18 * i, 18) {
                            @Override public boolean mayPlace(ItemStack s) { return canPlaceItem(getContainerSlot(), s); }
                        });
                    }
                    for (int i = 0; i < 27; i++) addSlot(new Slot(inv, i + 9, 8 + 18 * (i % 9), 49 + 18 * (i / 9)));
                    for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, 8 + 18 * i, 107));
                }
            };
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, items, reg);
            energy = Math.clamp(tag.getInt("Energy"), 0, DysonMath.EJECTOR_CAPACITY);
            progress = Math.clamp(tag.getInt("Progress"), 0, DysonMath.EJECTOR_CYCLE_TICKS - 1);
            ownerTeam = tag.contains("OwnerTeam") ? tag.getUUID("OwnerTeam") : null;
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            ContainerHelper.saveAllItems(tag, items, reg);
            tag.putInt("Energy", energy);
            tag.putInt("Progress", progress);
            if (ownerTeam != null) tag.putUUID("OwnerTeam", ownerTeam);
        }
    }

    // ==================== 5x5x4 Multiblock Ray Receiver ====================
    public static final class ReceiverBlock extends Block implements EntityBlock {
        static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
        ReceiverBlock(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, net.minecraft.core.Direction.NORTH));
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            if (!level.isClientSide && placer instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof ReceiverBE be) be.bindTeam(sp);
        }

        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING);
            b.add(WorkshopVisual.FORMED);
        }

        @Override public ReceiverBE newBlockEntity(BlockPos pos, BlockState state) { return new ReceiverBE(pos, state); }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != RECEIVER_TYPE.get() ? null
                : (w, p, st, be) -> ((ReceiverBE) be).tickServer((ServerLevel) w);
        }

        @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            if (!level.isClientSide) Containers.dropContentsOnDestroy(state, next, level, pos);
            super.onRemove(state, level, pos, next, moving);
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || stack.isEmpty())
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (stack.is(MultiblockBlocks.PROJECTOR.get()))
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)
                    || !(level.getBlockEntity(pos) instanceof ReceiverBE be))
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            be.bindTeam(sp);
            if (stack.is(GRAVITON_LENS.get())) {
                ItemStack remaining = be.port.insertItem(0, stack.copy(), false);
                int take = stack.getCount() - remaining.getCount();
                if (take > 0) {
                    if (!sp.isCreative()) stack.shrink(take);
                    sp.displayClientMessage(Component.literal("§d已装入引力透镜 ×" + take
                        + "（1.5x 聚能增幅，库存 " + be.items.get(0).getCount() + "）"), true);
                    return ItemInteractionResult.SUCCESS;
                }
            }
            inspectOrReport(sl, sp, pos, be);
            return ItemInteractionResult.SUCCESS;
        }

        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer sp && level instanceof ServerLevel sl
                    && level.getBlockEntity(pos) instanceof ReceiverBE be) {
                be.bindTeam(sp);
                if (sp.isShiftKeyDown() && !be.items.get(0).isEmpty()) {
                    Sencly.give(sp, be.items.get(0).copy());
                    be.items.set(0, ItemStack.EMPTY);
                    be.setChanged();
                    sp.displayClientMessage(Component.literal("§d已取出备用引力透镜"), true);
                } else {
                    inspectOrReport(sl, sp, pos, be);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        private static void inspectOrReport(ServerLevel sl, ServerPlayer sp, BlockPos pos, ReceiverBE be) {
            be.bindTeam(sp);
            var res = be.checkAndUpdate(sl);
            if (!res.formed()) {
                MultiblockBlocks.ProjectorItem.inspect(sl, sp, pos, be);
            } else {
                int sails = getActiveSails(sl.getServer(), be.ownerTeam);
                int nodes = getActiveNodes(sl.getServer(), be.ownerTeam);
                sp.displayClientMessage(Component.literal(String.format(
                    "§6☀ 射线接收站：§b%d FE/t §7| 太阳帆 %d/%d · 球体结构 %d/%d | 存电 %d/%d FE%s",
                    be.lastOutput, sails, DysonMath.MAX_SWARM_SAILS, nodes, DysonMath.MAX_SHELL_NODES,
                    be.energy, DysonMath.RECEIVER_CAPACITY,
                    be.lensTicks > 0 ? " | §d引力透镜聚能中" : "")), true);
            }
        }
    }

    public static final class ReceiverBE extends BaseContainerBlockEntity
            implements IEnergyStorage, WorldlyContainer, MultiblockHost {
        private NonNullList<ItemStack> items = NonNullList.withSize(1, ItemStack.EMPTY);
        boolean formed;
        boolean skyClear;
        int missingCount;
        int lastOutput;
        int lensTicks;
        private MultiblockBlueprint.Facing lastFacing = MultiblockBlueprint.Facing.NORTH;
        private int energy, checkTicks;
        private ReceiverFootprint footprint;
        UUID ownerTeam;

        void bindTeam(ServerPlayer sp) {
            if (ownerTeam != null || sp == null) return;
            UUID id = plan.sencly.research.Research.teamId(sp);
            if (id != null) { ownerTeam = id; setChanged(); }
        }

        public ReceiverBE(BlockPos pos, BlockState state) { super(RECEIVER_TYPE.get(), pos, state); }

        @Override public MultiblockBlueprint blueprint() { return MultiblockBlueprint.RAY_RECEIVER; }
        @Override public MultiblockBlueprint.Facing preferredFacing() { return lastFacing; }
        @Override public IItemHandler multiblockItems() { return !isRemoved() && formed ? port : null; }
        @Override public int receiveMultiblockEnergy(int maxReceive, boolean simulate) { return 0; }
        @Override public boolean isEnergyProducer() { return true; }
        @Override public int extractMultiblockEnergy(int maxExtract, boolean simulate) {
            return formed ? extractEnergy(maxExtract, simulate) : 0;
        }

        @Override public MultiblockBlueprint.CheckResult checkAndUpdate(ServerLevel server) {
            var res = MultiblockHost.validateAndBind(server, worldPosition, MultiblockBlueprint.RAY_RECEIVER, lastFacing);
            boolean sky = directSky(server, collectorTop(res.facing()));
            footprint = res.formed() ? ReceiverFootprint.capture(server, worldPosition, res) : null;
            boolean changed = formed != res.formed() || skyClear != sky || missingCount != res.mismatches().size();
            formed = res.formed();
            MultiblockVisual.setFormed(server, worldPosition, formed);
            skyClear = sky;
            missingCount = res.mismatches().size();
            lastFacing = res.facing();
            if (changed) setChanged();
            return res;
        }

        private BlockPos collectorTop(MultiblockBlueprint.Facing f) {
            // 5x5x4 dish: the focal casing feed sits at local (0, 2, 2); sky is read one block above it.
            return MultiblockHost.toBlockPos(f.toWorld(MultiblockHost.toPos(worldPosition), 0, 3, 2));
        }

        private boolean readyToGenerate(ServerLevel world) {
            if (!formed) return false;
            if (!directSky(world, collectorTop(lastFacing))) {
                skyClear = false;
                return false;
            }
            if (footprint == null || !footprint.unchanged(world)) {
                checkAndUpdate(world);
                return formed && footprint != null && skyClear;
            }
            skyClear = true;
            return true;
        }

        void tickServer(ServerLevel server) {
            if (checkTicks++ % 20 == 0) checkAndUpdate(server);
            int sails = getActiveSails(server.getServer(), ownerTeam);
            int nodes = getActiveNodes(server.getServer(), ownerTeam);
            if ((sails > 0 || nodes > 0) && energy < DysonMath.RECEIVER_CAPACITY && readyToGenerate(server)) {
                if (lensTicks <= 0 && items.get(0).is(GRAVITON_LENS.get())) {
                    items.get(0).shrink(1);
                    if (items.get(0).isEmpty()) items.set(0, ItemStack.EMPTY);
                    lensTicks = DysonMath.LENS_DURATION_TICKS;
                }
                boolean boosted = lensTicks > 0;
                if (boosted) lensTicks--;
                int out = DysonMath.rayReceiverOutput(sails, nodes, true, boosted);
                lastOutput = Math.min(out, DysonMath.RECEIVER_CAPACITY - energy);
                if (lastOutput > 0) {
                    energy += lastOutput;
                    if (checkTicks % 6 == 0) {
                        BlockPos top = collectorTop(lastFacing);
                        server.sendParticles(boosted ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.END_ROD,
                            top.getX() + 0.5, top.getY() + 3.5, top.getZ() + 0.5,
                            2, 0.18, 1.5, 0.18, 0.01);
                    }
                    setChanged();
                }
            } else {
                lastOutput = 0;
            }
            if (energy > 0) {
                int budget = Math.min(energy, DysonMath.RECEIVER_SPHERE_MAX_BOOSTED);
                int moved = PowerGrid.distribute(server, worldPosition, budget);
                if (moved > 0) {
                    energy -= moved;
                    budget -= moved;
                    setChanged();
                }
                if (formed && energy > 0 && budget > 0) {
                    for (BlockPos hatchPos : MultiblockHost.boundEnergyHatches(this)) {
                        if (energy <= 0 || budget <= 0) break;
                        int viaHatch = PowerGrid.distribute(server, hatchPos, Math.min(energy, budget));
                        if (viaHatch > 0) {
                            energy -= viaHatch;
                            budget -= viaHatch;
                            setChanged();
                        }
                    }
                }
            }
        }

        void writeJade(CompoundTag tag) {
            if (level instanceof ServerLevel sl) {
                checkAndUpdate(sl);
                tag.putInt("Swarm", getActiveSails(sl.getServer(), ownerTeam));
                tag.putInt("Nodes", getActiveNodes(sl.getServer(), ownerTeam));
            }
            tag.putString("Kind", "receiver");
            tag.putBoolean("Formed", formed);
            tag.putBoolean("Sky", skyClear);
            tag.putInt("Missing", missingCount);
            tag.putInt("FE", energy);
            tag.putInt("Cap", DysonMath.RECEIVER_CAPACITY);
            tag.putInt("Out", lastOutput);
            tag.putInt("LensTicks", lensTicks);
            if (ownerTeam != null) tag.putUUID("OwnerTeam", ownerTeam);
            tag.putInt("LensReserve", items.get(0).getCount());
        }

        @Override public int getContainerSize() { return 1; }
        @Override protected NonNullList<ItemStack> getItems() { return items; }
        @Override protected void setItems(NonNullList<ItemStack> contents) { items = contents; }
        @Override protected Component getDefaultName() { return Component.translatable("block.sencly.ray_receiver"); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return !isRemoved() && slot == 0 && stack.is(GRAVITON_LENS.get()); }
        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0}; }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) { return canPlaceItem(slot, stack); }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return false; }

        private final IItemHandler port = new IItemHandler() {
            private final InvWrapper inv = new InvWrapper(ReceiverBE.this);
            @Override public int getSlots() { return 1; }
            @Override public ItemStack getStackInSlot(int slot) { return isRemoved() ? ItemStack.EMPTY : getItem(slot); }
            @Override public int getSlotLimit(int slot) { return getMaxStackSize(); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return canPlaceItem(slot, stack); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return canPlaceItem(slot, stack) ? inv.insertItem(slot, stack, simulate) : stack;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        };

        @Override public int receiveEnergy(int amount, boolean simulate) { return 0; }
        @Override public int extractEnergy(int amount, boolean simulate) {
            if (amount <= 0 || !canExtract()) return 0;
            int taken = Math.min(amount, Math.min(energy, DysonMath.RECEIVER_SPHERE_MAX_BOOSTED));
            if (!simulate && taken > 0) { energy -= taken; setChanged(); }
            return taken;
        }
        @Override public int getEnergyStored() { return isRemoved() ? 0 : energy; }
        @Override public int getMaxEnergyStored() { return DysonMath.RECEIVER_CAPACITY; }
        @Override public boolean canReceive() { return false; }
        @Override public boolean canExtract() { return !isRemoved() && energy > 0; }

        @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) { return null; }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            items = NonNullList.withSize(1, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, items, reg);
            energy = Math.clamp(tag.getInt("Energy"), 0, DysonMath.RECEIVER_CAPACITY);
            lensTicks = Math.max(0, tag.getInt("LensTicks"));
            ownerTeam = tag.contains("OwnerTeam") ? tag.getUUID("OwnerTeam") : null;
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            ContainerHelper.saveAllItems(tag, items, reg);
            tag.putInt("Energy", energy);
            tag.putInt("LensTicks", lensTicks);
        }
    }

    // ==================== 3x3x8 Multiblock Vertical Launching Silo (Dyson Sphere Shell) ====================
    public static final class SiloBlock extends Block implements EntityBlock {
        static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
        SiloBlock(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, net.minecraft.core.Direction.NORTH));
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            if (!level.isClientSide && placer instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof SiloBE be) be.bindTeam(sp);
        }

        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING);
            b.add(WorkshopVisual.FORMED);
        }

        @Override public SiloBE newBlockEntity(BlockPos pos, BlockState state) { return new SiloBE(pos, state); }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != SILO_TYPE.get() ? null
                : (w, p, st, be) -> ((SiloBE) be).tickServer((ServerLevel) w);
        }

        @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            if (!level.isClientSide) Containers.dropContentsOnDestroy(state, next, level, pos);
            super.onRemove(state, level, pos, next, moving);
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || stack.isEmpty())
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (stack.is(MultiblockBlocks.PROJECTOR.get()))
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel sl)
                    || !(level.getBlockEntity(pos) instanceof SiloBE be))
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            be.bindTeam(sp);
            if (stack.is(CARRIER_ROCKET.get())) {
                ItemStack rem = be.insertRockets(stack.copy());
                int moved = stack.getCount() - rem.getCount();
                if (moved > 0) {
                    if (!sp.isCreative()) stack.shrink(moved);
                    sp.displayClientMessage(Component.literal("§6已装填小型运载火箭 ×" + moved
                        + " · 发射井余量 " + be.countRockets()), true);
                    return ItemInteractionResult.SUCCESS;
                }
            }
            openOrInspect(sl, sp, pos, be);
            return ItemInteractionResult.SUCCESS;
        }

        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer sp && level instanceof ServerLevel sl
                    && level.getBlockEntity(pos) instanceof SiloBE be) {
                openOrInspect(sl, sp, pos, be);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        private static void openOrInspect(ServerLevel sl, ServerPlayer sp, BlockPos pos, SiloBE be) {
            be.bindTeam(sp);
            var res = be.checkAndUpdate(sl);
            if (!res.formed()) {
                MultiblockBlocks.ProjectorItem.inspect(sl, sp, pos, be);
            } else {
                sp.openMenu(be);
            }
        }
    }

    public static final class SiloBE extends BaseContainerBlockEntity
            implements IEnergyStorage, WorldlyContainer, MultiblockHost {
        private static final int SIZE = 9;
        private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        boolean formed;
        boolean skyClear;
        int missingCount;
        private MultiblockBlueprint.Facing lastFacing = MultiblockBlueprint.Facing.NORTH;
        private int energy, progress, checkTicks;
        UUID ownerTeam;

        void bindTeam(ServerPlayer sp) {
            if (ownerTeam != null || sp == null) return;
            UUID id = plan.sencly.research.Research.teamId(sp);
            if (id != null) { ownerTeam = id; setChanged(); }
        }

        public SiloBE(BlockPos pos, BlockState state) { super(SILO_TYPE.get(), pos, state); }

        @Override public MultiblockBlueprint blueprint() { return MultiblockBlueprint.VERTICAL_SILO; }
        @Override public MultiblockBlueprint.Facing preferredFacing() { return lastFacing; }
        @Override public IItemHandler multiblockItems() { return !isRemoved() && formed ? port : null; }
        @Override public int receiveMultiblockEnergy(int maxReceive, boolean simulate) { return receiveEnergy(maxReceive, simulate); }

        @Override public MultiblockBlueprint.CheckResult checkAndUpdate(ServerLevel server) {
            var res = MultiblockHost.validateAndBind(server, worldPosition, MultiblockBlueprint.VERTICAL_SILO, lastFacing);
            boolean sky = directSky(server, muzzleTop(res.facing()));
            boolean changed = formed != res.formed() || skyClear != sky || missingCount != res.mismatches().size();
            formed = res.formed();
            MultiblockVisual.setFormed(server, worldPosition, formed);
            skyClear = sky;
            missingCount = res.mismatches().size();
            lastFacing = res.facing();
            if (changed) setChanged();
            return res;
        }

        private BlockPos muzzleTop(MultiblockBlueprint.Facing f) {
            // 3x3x8 silo: local top collar is layer 6, so the launch/exhaust column starts at layer 7.
            return MultiblockHost.toBlockPos(f.toWorld(MultiblockHost.toPos(worldPosition), 0, 7, 1));
        }

        public int countRockets() {
            int total = 0;
            for (ItemStack s : items) if (s.is(CARRIER_ROCKET.get())) total += s.getCount();
            return total;
        }

        ItemStack insertRockets(ItemStack stack) {
            if (!stack.is(CARRIER_ROCKET.get())) return stack;
            ItemStack rem = stack.copy();
            for (int i = 0; i < SIZE && !rem.isEmpty(); i++) {
                ItemStack cur = items.get(i);
                if (cur.isEmpty()) {
                    int take = Math.min(rem.getCount(), rem.getMaxStackSize());
                    items.set(i, rem.split(take));
                } else if (ItemStack.isSameItemSameComponents(cur, rem) && cur.getCount() < cur.getMaxStackSize()) {
                    int take = Math.min(rem.getCount(), cur.getMaxStackSize() - cur.getCount());
                    cur.grow(take);
                    rem.shrink(take);
                }
            }
            if (rem.getCount() != stack.getCount()) setChanged();
            return rem;
        }

        private boolean consumeOneRocket() {
            for (int i = 0; i < SIZE; i++) {
                ItemStack s = items.get(i);
                if (s.is(CARRIER_ROCKET.get())) {
                    s.shrink(1);
                    if (s.isEmpty()) items.set(i, ItemStack.EMPTY);
                    return true;
                }
            }
            return false;
        }

        void tickServer(ServerLevel server) {
            if (checkTicks++ % 20 == 0) checkAndUpdate(server);
            if (!formed || !skyClear) return;
            if (getActiveNodes(server.getServer(), ownerTeam) >= DysonMath.MAX_SHELL_NODES) return;
            if (countRockets() <= 0 || energy < DysonMath.SILO_RATE) return;

            if (progress + 1 >= DysonMath.SILO_CYCLE_TICKS
                    && (!checkAndUpdate(server).formed() || !skyClear)) return;
            energy -= DysonMath.SILO_RATE;
            progress++;
            if (progress % 4 == 0) {
                BlockPos m = muzzleTop(lastFacing);
                server.sendParticles(ParticleTypes.FLAME, m.getX() + 0.5, m.getY() - 0.8, m.getZ() + 0.5,
                    4, 0.25, 0.35, 0.25, 0.04);
                server.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, m.getX() + 0.5, m.getY() - 0.5, m.getZ() + 0.5,
                    2, 0.2, 0.2, 0.2, 0.02);
            }
            if (progress >= DysonMath.SILO_CYCLE_TICKS) {
                if (consumeOneRocket()) {
                    int after = launchRocket(server.getServer(), ownerTeam, 1);
                    int sails = getActiveSails(server.getServer(), ownerTeam);
                    BlockPos m = muzzleTop(lastFacing);
                    for (int dy = 0; dy < 26; dy++) {
                        server.sendParticles(ParticleTypes.FLAME, m.getX() + 0.5, m.getY() + dy * 1.0, m.getZ() + 0.5,
                            3, 0.14, 0.2, 0.14, 0.03);
                        if (dy % 2 == 0) {
                            server.sendParticles(ParticleTypes.END_ROD, m.getX() + 0.5, m.getY() + dy * 1.1, m.getZ() + 0.5,
                                2, 0.12, 0.12, 0.12, 0.04);
                        }
                    }
                    server.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, m.getX() + 0.5, m.getY() + 0.6, m.getZ() + 0.5,
                        14, 0.45, 0.4, 0.45, 0.05);
                    if (!FactoryMute.muted(server, worldPosition)) {
                        server.playSound(null, m, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 1.0f, 0.72f);
                        server.playSound(null, m, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.55f, 1.25f);
                    }
                    if (after == 1 || after == 15 || after == 30 || after == 60 || after == 90 || after == DysonMath.MAX_SHELL_NODES) {
                        String stage = after <= DysonMath.SHELL_FRAME_NODES ? "主体经纬骨架搭建中" : "太阳能壳板铺设中";
                        var msg = Component.literal("§6✦ 戴森球巨构更新（" + stage + "）：§f节点 §e" + after + " / "
                            + DysonMath.MAX_SHELL_NODES + "§f（" + DysonMath.shellProgressPercent(after)
                            + "% · 射线接收站单台出力 §b" + DysonMath.rayReceiverOutput(sails, after, true, false) + " FE/t§f）");
                        for (ServerPlayer sp : server.getServer().getPlayerList().getPlayers()) {
                            sp.sendSystemMessage(msg);
                        }
                    }
                }
                progress = 0;
            }
            setChanged();
        }

        void writeJade(CompoundTag tag) {
            if (level instanceof ServerLevel sl) {
                checkAndUpdate(sl);
                tag.putInt("Nodes", getActiveNodes(sl.getServer(), ownerTeam));
            }
            tag.putString("Kind", "silo");
            tag.putBoolean("Formed", formed);
            tag.putBoolean("Sky", skyClear);
            tag.putInt("Missing", missingCount);
            tag.putInt("FE", energy);
            tag.putInt("Cap", DysonMath.SILO_CAPACITY);
            tag.putInt("Rockets", countRockets());
            tag.putInt("Progress", progress * 100 / DysonMath.SILO_CYCLE_TICKS);
        }

        @Override public int getContainerSize() { return SIZE; }
        @Override protected NonNullList<ItemStack> getItems() { return items; }
        @Override protected void setItems(NonNullList<ItemStack> contents) { items = contents; }
        @Override protected Component getDefaultName() { return Component.literal("垂直发射井 · 装填运载火箭"); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return !isRemoved() && stack.is(CARRIER_ROCKET.get()); }
        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0,1,2,3,4,5,6,7,8}; }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) { return canPlaceItem(slot, stack); }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return false; }

        private final IItemHandler port = new IItemHandler() {
            private final InvWrapper inv = new InvWrapper(SiloBE.this);
            @Override public int getSlots() { return SIZE; }
            @Override public ItemStack getStackInSlot(int slot) { return isRemoved() ? ItemStack.EMPTY : getItem(slot); }
            @Override public int getSlotLimit(int slot) { return getMaxStackSize(); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return canPlaceItem(slot, stack); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return canPlaceItem(slot, stack) ? inv.insertItem(slot, stack, simulate) : stack;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        };

        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (amount <= 0 || !canReceive()) return 0;
            int accepted = Math.min(amount, DysonMath.SILO_CAPACITY - energy);
            if (!simulate && accepted > 0) { energy += accepted; setChanged(); }
            return accepted;
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return isRemoved() ? 0 : energy; }
        @Override public int getMaxEnergyStored() { return DysonMath.SILO_CAPACITY; }
        @Override public boolean canReceive() { return !isRemoved() && energy < DysonMath.SILO_CAPACITY; }
        @Override public boolean canExtract() { return false; }

        @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) {
            return new AbstractContainerMenu(MenuType.GENERIC_9x1, id) {
                @Override public boolean stillValid(Player player) { return SiloBE.this.stillValid(player); }
                @Override public ItemStack quickMoveStack(Player player, int index) {
                    if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
                    Slot src = slots.get(index);
                    if (!src.hasItem()) return ItemStack.EMPTY;
                    ItemStack st = src.getItem(), before = st.copy();
                    if (index < SIZE ? !moveItemStackTo(st, SIZE, slots.size(), true)
                            : !canPlaceItem(0, st) || !moveItemStackTo(st, 0, SIZE, false)) return ItemStack.EMPTY;
                    if (st.isEmpty()) src.setByPlayer(ItemStack.EMPTY); else src.setChanged();
                    src.onTake(player, st);
                    return before;
                }
                {
                    for (int i = 0; i < SIZE; i++) {
                        addSlot(new Slot(SiloBE.this, i, 8 + 18 * i, 18) {
                            @Override public boolean mayPlace(ItemStack s) { return canPlaceItem(getContainerSlot(), s); }
                        });
                    }
                    for (int i = 0; i < 27; i++) addSlot(new Slot(inv, i + 9, 8 + 18 * (i % 9), 49 + 18 * (i / 9)));
                    for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, 8 + 18 * i, 107));
                }
            };
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, items, reg);
            energy = Math.clamp(tag.getInt("Energy"), 0, DysonMath.SILO_CAPACITY);
            progress = Math.clamp(tag.getInt("Progress"), 0, DysonMath.SILO_CYCLE_TICKS - 1);
            ownerTeam = tag.contains("OwnerTeam") ? tag.getUUID("OwnerTeam") : null;
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            ContainerHelper.saveAllItems(tag, items, reg);
            tag.putInt("Energy", energy);
            tag.putInt("Progress", progress);
            if (ownerTeam != null) tag.putUUID("OwnerTeam", ownerTeam);
        }
    }
}
