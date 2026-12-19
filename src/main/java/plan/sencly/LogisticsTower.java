package plan.sencly;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import plan.sencly.research.Research;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import plan.sencly.LogisticsMath.Mode;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;

/**
 * Post-Titanium GTNH Multiblock Logistics Towers:
 * - Planetary Logistics Tower (PLS, orbital compact 3x3 spire: no pedestal, hub + shaft + 3x3 dish deck + 1x1 mast): intra-planet drone shipping across 16 channels (requires planetary_logistics)
 * - Interstellar Logistics Tower (ILS, 7x7x8 starport): cross-dimension orbital vessel shipping (Overworld <-> Moon <-> Mars)
 *   including charged sencly:energy_cell transport with full component/NBT preservation (requires interstellar_logistics).
 */
public final class LogisticsTower {
    private LogisticsTower() {}

    static final int CARGO_SLOTS = 6;
    static final int SLOT_DRONES = 6;
    static final int SLOT_VESSELS = 7;
    static final int SLOT_FILTER = 8;
    static final int SIZE = 9;

    static final DeferredBlock<Block> CASING = Industry.BLOCKS.registerBlock("logistics_casing", Block::new,
        Properties.of().strength(4.0F, 12.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    static final DeferredBlock<TowerBlock> PLANETARY = Industry.BLOCKS.registerBlock("planetary_tower",
        p -> new TowerBlock(p, false),
        Properties.of().strength(4.0F, 12.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().lightLevel(s -> 8).pushReaction(PushReaction.BLOCK));

    static final DeferredBlock<TowerBlock> INTERSTELLAR = Industry.BLOCKS.registerBlock("interstellar_tower",
        p -> new TowerBlock(p, true),
        Properties.of().strength(4.5F, 14.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().lightLevel(s -> 11).pushReaction(PushReaction.BLOCK));

    static final DeferredItem<BlockItem> CASING_ITEM = Sencly.ITEMS.registerItem("logistics_casing",
        p -> ItemHints.block(CASING.get(), p, "logistics_casing"));
    static final DeferredItem<BlockItem> PLANETARY_ITEM = Sencly.ITEMS.registerItem("planetary_tower",
        p -> ItemHints.block(PLANETARY.get(), p, "planetary_tower"));
    static final DeferredItem<BlockItem> INTERSTELLAR_ITEM = Sencly.ITEMS.registerItem("interstellar_tower",
        p -> ItemHints.block(INTERSTELLAR.get(), p, "interstellar_tower"));

    public static final DeferredItem<Item> DRONE = Sencly.part("logistics_drone");
    public static final DeferredItem<Item> VESSEL = Sencly.part("logistics_vessel");

    static final Supplier<BlockEntityType<TowerBE>> TYPE = Industry.TYPES.register("logistics_tower",
        () -> BlockEntityType.Builder.of(TowerBE::new, PLANETARY.get(), INTERSTELLAR.get()).build(null));

    // Per-server registry of active loaded towers (auto-cleaned on unload/removal, zero leaks).
    private static final Map<MinecraftServer, Set<TowerBE>> REGISTRY = new WeakHashMap<>();

    static void register(IEventBus bus) {
        bus.addListener(LogisticsTower::capabilities);
        NeoForge.EVENT_BUS.addListener(LogisticsTower::dispatchOnTick);
        NeoForge.EVENT_BUS.addListener(LogisticsTower::registerCommands);
    }

    private static void registerCommands(net.neoforged.neoforge.event.RegisterCommandsEvent event) {
        var dispatcher=event.getDispatcher();
        dispatcher.register(net.minecraft.commands.Commands.literal("sencly")
            .then(net.minecraft.commands.Commands.literal("logistics")
                .then(net.minecraft.commands.Commands.literal("rebind_tower")
                    .requires(src -> src.hasPermission(2))
                    .executes(ctx -> {
                        var operator=ctx.getSource().getPlayerOrException();
                        return rebindTargetTower(operator,operator);
                    })
                    .then(net.minecraft.commands.Commands.argument("player",net.minecraft.commands.arguments.EntityArgument.player())
                        .executes(ctx -> rebindTargetTower(ctx.getSource().getPlayerOrException(),
                            net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx,"player")))))));
    }

    private static int rebindTargetTower(ServerPlayer operator, ServerPlayer representative) {
        if (!operator.hasPermissions(2)) return 0;
        var target=operator.pick(5.0,0.0f,false);
        if (!(target instanceof BlockHitResult hit) || hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK
                || !(operator.serverLevel().getBlockEntity(hit.getBlockPos()) instanceof TowerBE tower)) {
            Sencly.tell(operator,"请在 5 格内瞄准要重新绑定的物流塔主控。");
            return 0;
        }
        var key=Research.teamId(representative);
        if (key==null) {
            Sencly.tell(operator,"目标玩家的队伍尚未同步，未修改物流塔。");
            return 0;
        }
        if (!tower.rebindTeam(key)) {
            Sencly.tell(operator,"物流塔已属于目标队伍，未做变更。");
            return 0;
        }
        Sencly.tell(operator,"物流塔已归入 "+Research.teamName(representative)+"，保留库存和电量，公共频道已关闭。");
        return 1;
    }

    private static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TYPE.get(), (be, side) -> be.port);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, TYPE.get(), (be, side) -> be);
    }

    private static Set<TowerBE> pool(MinecraftServer server) {
        return REGISTRY.computeIfAbsent(server, s -> Collections.newSetFromMap(new WeakHashMap<>()));
    }

    private static void dispatchOnTick(ServerTickEvent.Post event) {
        dispatchWaitingTowers(event.getServer());
    }

    static void dispatchWaitingTowers(MinecraftServer server) {
        if (server.overworld().getGameTime() % 20 != 0) return;
        List<TowerBE> waiting = new ArrayList<>(pool(server));
        waiting.removeIf(t -> t.isRemoved() || t.mode != Mode.DEMAND || t.team == null
            || !(t.getLevel() instanceof ServerLevel l) || !l.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(t.getBlockPos())));
        // One server-wide pass makes recipient priority independent of dimension/block tick order.
        waiting.sort(Comparator.comparingLong((TowerBE t) -> t.lastArrivalTick)
            .thenComparing(t -> t.getLevel().dimension().location().toString())
            .thenComparingLong(t -> t.getBlockPos().asLong()));
        for (TowerBE target : waiting) {
            ServerLevel level = (ServerLevel) target.getLevel();
            if (target.checkAndUpdate(level).formed()) target.runDemandDispatch(level);
        }
    }

    static final class TowerBlock extends Block implements EntityBlock {
        static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
        final boolean interstellar;
        TowerBlock(Properties p, boolean interstellar) {
            super(p);
            this.interstellar = interstellar;
            registerDefaultState(defaultBlockState().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(WorkshopVisual.FORMED, false));
        }

        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING);
            b.add(WorkshopVisual.FORMED);
        }

        @Override public TowerBE newBlockEntity(BlockPos pos, BlockState state) { return new TowerBE(pos, state); }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != TYPE.get() ? null : (w, p, st, be) -> ((TowerBE) be).tickServer((ServerLevel) w);
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof TowerBE tower) {
                tower.claim(player);
            }
        }

        @Override protected void onRemove(BlockState s, Level l, BlockPos pos, BlockState next, boolean moving) {
            if (!l.isClientSide && !next.is(this)) Containers.dropContentsOnDestroy(s, next, l, pos);
            super.onRemove(s, l, pos, next, moving);
        }

        private void interact(Player player, Level level, BlockPos pos, ItemStack held, BlockHitResult hit) {
            if (!(player instanceof ServerPlayer sp) || sp.isSpectator()) return;
            if (!(level.getBlockEntity(pos) instanceof TowerBE be)) return;
            if (be.team == null) {
                if (sp.isShiftKeyDown() && held.isEmpty() && sp.mayBuild() && level.mayInteract(sp, pos)) {
                    be.claim(sp);
                    Sencly.tell(sp, "已将旧物流塔归入你的队伍，默认仅队内运输。");
                } else {
                    Sencly.tell(sp, "此物流塔尚未绑定队伍。空手潜行右键认领后才会运输。");
                }
                return;
            }
            if (!be.team.equals(Research.teamId(sp))) {
                Sencly.tell(sp, "只有所属队伍可打开或设置这座物流塔。");
                return;
            }
            // Public toggle is a separate surface gesture from mode cycling.
            if (sp.isShiftKeyDown() && held.isEmpty() && hit.getDirection().getAxis().isHorizontal()
                    && hit.getLocation().y - pos.getY() < 0.25) {
                be.publicChannel = !be.publicChannel;
                be.setChanged();
                Sencly.tell(sp, be.publicChannel ? "已开放公共频道；仅与同频道且也已开放的塔跨队运输。" : "已关闭公共频道；仅队内运输。");
                return;
            }
            var res = be.checkAndUpdate((ServerLevel) level);
            if (!res.formed()) {
                MultiblockBlocks.ProjectorItem.inspect((ServerLevel) level, sp, pos, be);
                return;
            }
            if (held.is(Sencly.TERMINAL.get()) && be.isInterstellar()) {
                if (be.mode != Mode.DEMAND) {
                    Sencly.tell(sp, "在需求端设置跨星起运量。空手潜行右键主控中部切换模式。");
                    return;
                }
                be.bulkOnly = !be.bulkOnly;
                be.setChanged();
                Sencly.tell(sp, be.bulkOnly ? "跨星集货 · 同一供应塔凑足 16 件、本站有足够空位后起运"
                    : "跨星直送 · 有货即发。每趟消耗 12,000 FE。");
                return;
            }
            if (held.is(FieldKit.WRENCH.get())) {
                be.channel = LogisticsMath.clampChannel(be.channel + (sp.isShiftKeyDown() ? -1 : 1));
                be.setChanged();
                level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.5f, 1.3f);
                Sencly.tell(sp, be.towerTitle() + "已切换至物流频道 #" + be.channel + "（当前模式：" + be.mode.label + "）");
                return;
            }
            if (sp.isShiftKeyDown() && held.isEmpty()) {
                be.mode = be.mode.next();
                be.setChanged();
                level.playSound(null, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.6f, 1.15f);
                Sencly.tell(sp, be.towerTitle() + "模式已切换为【" + be.mode.label + "】 · 频道 #" + be.channel);
                return;
            }
            if (be.isInterstellar() && be.mode == Mode.DEMAND && level.dimension() == Level.OVERWORLD
                    && be.titaniumReceived >= LogisticsMath.VESSEL_BATCH
                    && net.neoforged.fml.ModList.get().isLoaded("ftbquests")) {
                FreightReceipt.sign(sp, be.team);
            }
            sp.openMenu(be);
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos pos,
                Player p, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (stack.is(MultiblockBlocks.PROJECTOR.get())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            interact(p, l, pos, stack, hit);
            return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }

        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
            interact(p, l, pos, ItemStack.EMPTY, hit);
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    static final class TowerBE extends BaseContainerBlockEntity implements IEnergyStorage, WorldlyContainer, MultiblockHost {
        private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        boolean formed;
        int missingCount;
        Mode mode = Mode.STORAGE;
        int channel = 1;
        private UUID team;
        private boolean publicChannel;
        boolean bulkOnly;
        int titaniumReceived;

        private void claim(ServerPlayer player) {
            if (team == null) rebindTeam(Research.teamId(player));
        }

        boolean rebindTeam(UUID key) {
            if (key == null || key.equals(team)) return false;
            team = key;
            // A new owner must explicitly consent before this tower serves the public network again.
            publicChannel = false;
            titaniumReceived = 0;
            bulkOnly = false;
            setChanged();
            return true;
        }
        int energy;
        int tripsTotal;
        private MultiblockBlueprint.Facing lastFacing = MultiblockBlueprint.Facing.NORTH;
        private int tickCounter;
        // A source's fleet carries at most one trip per second, shared by all demand towers.
        private long lastDispatchTick = Long.MIN_VALUE;
        private long lastArrivalTick = Long.MIN_VALUE;

        TowerBE(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }

        boolean isInterstellar() {
            return getBlockState().getBlock() instanceof TowerBlock tb && tb.interstellar;
        }

        String towerTitle() {
            return isInterstellar() ? "星际物流塔 ILS" : "行星物流塔 PLS";
        }

        int maxEnergy() {
            return isInterstellar() ? LogisticsMath.ILS_CAPACITY : LogisticsMath.PLS_CAPACITY;
        }

        int maxInputRate() {
            return isInterstellar() ? LogisticsMath.ILS_MAX_IN : LogisticsMath.PLS_MAX_IN;
        }

        int droneCount() {
            ItemStack st = items.get(SLOT_DRONES);
            return st.is(DRONE.get()) ? Math.min(LogisticsMath.MAX_DRONES, st.getCount()) : 0;
        }

        int vesselCount() {
            if (!isInterstellar()) return 0;
            ItemStack st = items.get(SLOT_VESSELS);
            return st.is(VESSEL.get()) ? Math.min(LogisticsMath.MAX_VESSELS, st.getCount()) : 0;
        }

        @Override public UUID factoryTeam() { return team; }
    @Override public MultiblockBlueprint blueprint() {
            return isInterstellar() ? MultiblockBlueprint.INTERSTELLAR_TOWER : MultiblockBlueprint.PLANETARY_TOWER;
        }
        @Override public MultiblockBlueprint.Facing preferredFacing() { return lastFacing; }
        @Override public IItemHandler multiblockItems() { return formed && !isRemoved() ? port : null; }
        @Override public int receiveMultiblockEnergy(int maxReceive, boolean simulate) { return receiveEnergy(maxReceive, simulate); }

        @Override public MultiblockBlueprint.CheckResult checkAndUpdate(ServerLevel server) {
            var res = MultiblockHost.validateAndBind(server, worldPosition, blueprint(), lastFacing);
            boolean changed = formed != res.formed() || missingCount != res.mismatches().size();
            formed = res.formed();
            missingCount = res.mismatches().size();
            lastFacing = res.facing();
            MultiblockVisual.setFormed(server, worldPosition, formed);
            if (changed) setChanged();
            return res;
        }

        @Override public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel sl) pool(sl.getServer()).add(this);
        }

        @Override public void setRemoved() {
            super.setRemoved();
            if (level instanceof ServerLevel sl) pool(sl.getServer()).remove(this);
        }

        void tickServer(ServerLevel server) {
            pool(server.getServer()).add(this);
            if (tickCounter++ % 20 != 0) return;
            checkAndUpdate(server);
        }

        private void runDemandDispatch(ServerLevel destLevel) {
            String myDim = destLevel.dimension().location().toString();
            ItemStack filter = items.get(SLOT_FILTER);
            // Check if demand cargo buffer has any space
            boolean hasRoom = false;
            for (int i = 0; i < CARGO_SLOTS; i++) {
                ItemStack s = items.get(i);
                if (s.isEmpty() || s.getCount() < s.getMaxStackSize()) { hasRoom = true; break; }
            }
            if (!hasRoom) return;

            long now = destLevel.getServer().overworld().getGameTime();
            List<TowerBE> peers = new ArrayList<>(pool(destLevel.getServer()));
            peers.removeIf(peer -> peer.level == null);
            // Least recently used first; stable ordering for peers that have never dispatched.
            peers.sort(Comparator.comparingLong((TowerBE peer) -> peer.lastDispatchTick)
                .thenComparing(peer -> peer.level.dimension().location().toString())
                .thenComparingLong(peer -> peer.worldPosition.asLong()));
            for (TowerBE src : peers) {
                if (src == this || src.isRemoved() || !(src.level instanceof ServerLevel srcLevel)
                        || !LogisticsMath.canDispatchAt(src.lastDispatchTick, now)) continue;
                if (!srcLevel.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(src.worldPosition))) continue;
                if (!LogisticsMath.sharesNetwork(src.team, src.publicChannel, team, publicChannel)) continue;
                String srcDim = srcLevel.dimension().location().toString();
                boolean sameDim = myDim.equals(srcDim);
                int drones = Math.max(droneCount(), src.droneCount());
                int vessels = Math.max(vesselCount(), src.vesselCount());
                if (!LogisticsMath.canRoute(
                        src.formed, src.mode, src.channel, src.isInterstellar(), srcDim,
                        formed, mode, channel, isInterstellar(), myDim, drones, vessels)) {
                    continue;
                }
                double dist = sameDim ? Math.sqrt(worldPosition.distSqr(src.worldPosition)) : 0.0;
                int feCost = LogisticsMath.dispatchEnergyCost(sameDim, dist);
                // Prefer charging the demand tower, fallback to supply tower if supply has energy
                TowerBE payer = energy >= feCost ? this : (src.energy >= feCost ? src : null);
                if (payer == null) continue;

                int maxMove = LogisticsMath.batchSize(sameDim, drones, vessels);
                // The controller can still tick when its structure crosses a chunk edge.
                // A cached formation must not authorize shipment after a casing breaks or unloads.
                if (!src.checkAndUpdate(srcLevel).formed()) continue;
                int moved = transferCargo(src, this, filter, maxMove, srcDim, myDim);
                if (moved > 0) {
                    payer.energy -= feCost;
                    payer.setChanged();
                    src.lastDispatchTick = now;
                    lastArrivalTick = now;
                    tripsTotal++;
                    src.tripsTotal++;
                    setChanged();
                    src.setChanged();
                    spawnLaunchPlume(srcLevel, src, sameDim);
                    spawnLaunchPlume(destLevel, this, sameDim);
                    return; // one clean dispatch per second per demand tower
                }
            }
        }

        private static boolean matchesFilter(ItemStack candidate, ItemStack filter) {
            if (filter.isEmpty()) return true;
            if (!ItemStack.isSameItem(candidate, filter)) return false;
            // Smart Energy Cell discrimination: a full cell sample only ships >=90% charged cells,
            // while an empty cell sample only ships <=10% discharged cells (zero cross-planet mixups!).
            if (filter.is(TieredPower.ENERGY_CELL.get())) {
                int fFe = TieredPower.getCellEnergy(filter);
                int cFe = TieredPower.getCellEnergy(candidate);
                if (fFe >= TieredPower.CELL_CAP * 9 / 10) return cFe >= TieredPower.CELL_CAP * 9 / 10;
                if (fFe <= TieredPower.CELL_CAP / 10) return cFe <= TieredPower.CELL_CAP / 10;
            }
            return true;
        }

        private static int transferCargo(TowerBE src, TowerBE dst, ItemStack demandFilter, int maxCount,
                                         String fromDimension, String toDimension) {
            // Plan against a snapshot of the six cargo slots. Refuse a short load before mutating
            // either tower, including when multiple source stacks compete for the last free slot.
            boolean bulk = dst.bulkOnly && !fromDimension.equals(toDimension);
            List<ItemStack> arrival = new ArrayList<>(CARGO_SLOTS);
            for (int i = 0; i < CARGO_SLOTS; i++) arrival.add(dst.items.get(i).copy());
            int[] taken = new int[CARGO_SLOTS];
            int titanium = 0;
            ItemStack supplyFilter = src.items.get(SLOT_FILTER);
            int moved = 0;
            for (int si = 0; si < CARGO_SLOTS && moved < maxCount; si++) {
                ItemStack from = src.items.get(si);
                if (from.isEmpty()) continue;
                if (!matchesFilter(from, supplyFilter) || !matchesFilter(from, demandFilter)) continue;
                int want = Math.min(from.getCount(), maxCount - moved);
                taken[si] = insertCargo(arrival, from, want);
                moved += taken[si];
                if (Industry.RAW_TITANIUM.equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(from.getItem())))
                    titanium += taken[si];
            }
            if (moved == 0 || (bulk && moved < LogisticsMath.VESSEL_BATCH)) return 0;
            for (int i = 0; i < CARGO_SLOTS; i++) {
                if (taken[i] > 0) {
                    ItemStack from = src.items.get(i);
                    from.shrink(taken[i]);
                    if (from.isEmpty()) src.items.set(i, ItemStack.EMPTY);
                }
                dst.items.set(i, arrival.get(i));
            }
            dst.titaniumReceived = LogisticsMath.recordTitanium(dst.titaniumReceived, titanium,
                src.team, dst.team, fromDimension, toDimension);
            return moved;
        }

        private static int insertCargo(List<ItemStack> arrival, ItemStack proto, int count) {
            int remaining = count;
            // First stack onto matching slots (preserving components/NBT for charged Energy Cells!)
            for (int di = 0; di < CARGO_SLOTS && remaining > 0; di++) {
                ItemStack cur = arrival.get(di);
                if (!cur.isEmpty() && ItemStack.isSameItemSameComponents(cur, proto)) {
                    int space = Math.min(remaining, cur.getMaxStackSize() - cur.getCount());
                    if (space > 0) {
                        cur.grow(space);
                        remaining -= space;
                    }
                }
            }
            // Then occupy empty cargo slots
            for (int di = 0; di < CARGO_SLOTS && remaining > 0; di++) {
                if (arrival.get(di).isEmpty()) {
                    int take = Math.min(remaining, proto.getMaxStackSize());
                    arrival.set(di, proto.copyWithCount(take));
                    remaining -= take;
                }
            }
            return count - remaining;
        }

        private static void spawnLaunchPlume(ServerLevel level, TowerBE tower, boolean planetary) {
            var center = tower.lastFacing.toWorld(MultiblockHost.toPos(tower.worldPosition), 0,
                tower.isInterstellar() ? 7 : 5, tower.isInterstellar() ? 3 : 1);
            double x = center.x() + 0.5, y = center.y() + 0.5, z = center.z() + 0.5;
            if (planetary) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 10, 0.5, 1.2, 0.5, 0.08);
            } else {
                level.sendParticles(ParticleTypes.END_ROD, x, y + 0.5, z, 18, 0.6, 2.5, 0.6, 0.14);
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y, z, 10, 0.4, 0.6, 0.4, 0.06);
            }
        }

        void writeJade(CompoundTag data) {
            int matchedPeers = 0;
            if (level instanceof ServerLevel sl) {
                checkAndUpdate(sl);
                String myDim = sl.dimension().location().toString();
                for (TowerBE peer : pool(sl.getServer())) {
                    if (peer == this || peer.isRemoved() || !peer.formed || peer.channel != channel) continue;
                    if (!(peer.level instanceof ServerLevel pLevel)
                            || !LogisticsMath.sharesNetwork(peer.team, peer.publicChannel, team, publicChannel)) continue;
                    if (!pLevel.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(peer.worldPosition))) continue;
                    TowerBE supply = mode == Mode.SUPPLY ? this : peer;
                    TowerBE demand = mode == Mode.DEMAND ? this : peer;
                    if (supply == demand) continue;
                    String otherDim = pLevel.dimension().location().toString();
                    if (LogisticsMath.canRoute(
                            supply.formed, supply.mode, supply.channel, supply.isInterstellar(), supply == this ? myDim : otherDim,
                            demand.formed, demand.mode, demand.channel, demand.isInterstellar(), demand == this ? myDim : otherDim,
                            Math.max(droneCount(), peer.droneCount()), Math.max(vesselCount(), peer.vesselCount()))) {
                        matchedPeers++;
                    }
                }
            }
            data.putBoolean("Formed", formed);
            data.putInt("Missing", missingCount);
            data.putBoolean("ILS", isInterstellar());
            data.putString("Mode", mode.label);
            data.putInt("Channel", channel);
            data.putBoolean("Claimed", team != null);
            data.putBoolean("Public", publicChannel);
            data.putInt("FE", energy);
            data.putInt("Cap", maxEnergy());
            data.putInt("Drones", droneCount());
            data.putInt("Vessels", vesselCount());
            data.putInt("Trips", tripsTotal);
            if (isInterstellar() && mode == Mode.DEMAND) {
                data.putBoolean("BulkOnly", bulkOnly);
                if (level != null && level.dimension() == Level.OVERWORLD)
                    data.putInt("TitaniumReceived", titaniumReceived);
            }
            data.putInt("Peers", matchedPeers);
            ItemStack f = items.get(SLOT_FILTER);
            if (!f.isEmpty()) data.putString("Filter", f.getHoverName().getString());
        }

        @Override public int getContainerSize() { return SIZE; }
        @Override protected NonNullList<ItemStack> getItems() { return items; }
        @Override protected void setItems(NonNullList<ItemStack> contents) { items = contents; }
        @Override protected Component getDefaultName() {
            return Component.literal((isInterstellar() ? "ILS #" : "PLS #") + channel + " " + mode.label
                + (isInterstellar() ? " · 7机 8船 9滤" : " · 7机 9滤"));
        }

        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            if (slot < CARGO_SLOTS) return true;
            if (slot == SLOT_DRONES) return stack.is(DRONE.get());
            if (slot == SLOT_VESSELS) return isInterstellar() && stack.is(VESSEL.get());
            return slot == SLOT_FILTER;
        }

        // A neighbor may retain the old handler after this controller is unloaded or replaced.
        private boolean cargoAccessible(int slot) {
            return !isRemoved() && formed && slot >= 0 && slot < CARGO_SLOTS;
        }

        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0, 1, 2, 3, 4, 5}; }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
            return cargoAccessible(slot);
        }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
            return cargoAccessible(slot);
        }

        private final IItemHandler port = new IItemHandler() {
            private final InvWrapper inv = new InvWrapper(TowerBE.this);
            @Override public int getSlots() { return CARGO_SLOTS; }
            @Override public ItemStack getStackInSlot(int slot) { return cargoAccessible(slot) ? getItem(slot) : ItemStack.EMPTY; }
            @Override public int getSlotLimit(int slot) { return getMaxStackSize(); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return cargoAccessible(slot); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return cargoAccessible(slot) ? inv.insertItem(slot, stack, simulate) : stack;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return (cargoAccessible(slot) && amount > 0) ? inv.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
            }
        };

        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (!canReceive() || amount <= 0) return 0;
            int accepted = Math.min(Math.min(amount, maxInputRate()), maxEnergy() - energy);
            if (!simulate && accepted > 0) { energy += accepted; setChanged(); }
            return accepted;
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public boolean canReceive() { return !isRemoved() && energy < maxEnergy(); }
        @Override public boolean canExtract() { return false; }
        @Override public int getEnergyStored() { return energy; }
        @Override public int getMaxEnergyStored() { return maxEnergy(); }

        @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) {
            return new AbstractContainerMenu(MenuType.GENERIC_9x1, id) {
                @Override public boolean stillValid(Player p) {
                    return formed && p instanceof ServerPlayer sp && team != null
                        && team.equals(Research.teamId(sp)) && TowerBE.this.stillValid(p);
                }
                @Override public ItemStack quickMoveStack(Player p, int index) {
                    if (!stillValid(p) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
                    Slot src = slots.get(index);
                    if (!src.hasItem()) return ItemStack.EMPTY;
                    ItemStack stack = src.getItem(), before = stack.copy();
                    if (index < SIZE) {
                        if (!moveItemStackTo(stack, SIZE, slots.size(), true)) return ItemStack.EMPTY;
                    } else if (stack.is(DRONE.get())) {
                        if (!moveItemStackTo(stack, SLOT_DRONES, SLOT_DRONES + 1, false)) return ItemStack.EMPTY;
                    } else if (isInterstellar() && stack.is(VESSEL.get())) {
                        if (!moveItemStackTo(stack, SLOT_VESSELS, SLOT_VESSELS + 1, false)) return ItemStack.EMPTY;
                    } else {
                        if (!moveItemStackTo(stack, 0, CARGO_SLOTS, false)) return ItemStack.EMPTY;
                    }
                    if (stack.isEmpty()) src.setByPlayer(ItemStack.EMPTY);
                    else src.setChanged();
                    src.onTake(p, stack);
                    return before;
                }
                {
                    for (int i = 0; i < SIZE; i++) {
                        final int slotIdx = i;
                        addSlot(new Slot(TowerBE.this, i, 8 + 18 * i, 18) {
                            @Override public boolean mayPlace(ItemStack stack) { return canPlaceItem(slotIdx, stack); }
                            @Override public int getMaxStackSize() {
                                if (slotIdx == SLOT_DRONES) return LogisticsMath.MAX_DRONES;
                                if (slotIdx == SLOT_VESSELS) return LogisticsMath.MAX_VESSELS;
                                if (slotIdx == SLOT_FILTER) return 1;
                                return super.getMaxStackSize();
                            }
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
            mode = Mode.byOrdinal(tag.getInt("Mode"));
            team = tag.hasUUID("Team") ? tag.getUUID("Team") : null;
            publicChannel = team != null && tag.getBoolean("PublicChannel");
            channel = LogisticsMath.clampChannel(tag.contains("Channel") ? tag.getInt("Channel") : 1);
            energy = Math.clamp(tag.getInt("Energy"), 0, maxEnergy());
            tripsTotal = Math.max(0, tag.getInt("Trips"));
            bulkOnly = isInterstellar() && tag.getBoolean("BulkOnly");
            titaniumReceived = team == null ? 0 : Math.clamp(tag.getInt("TitaniumReceived"), 0, LogisticsMath.VESSEL_BATCH);
            // World gameTime survives save/restart and is shared by all logistics dimensions.
            lastDispatchTick = readTripTick(tag, "LastDispatchTick");
            lastArrivalTick = readTripTick(tag, "LastArrivalTick");
        }

        private static long readTripTick(CompoundTag tag, String name) {
            if (!tag.contains(name, net.minecraft.nbt.Tag.TAG_LONG)) return Long.MIN_VALUE;
            long tick = tag.getLong(name);
            return tick >= 0 ? tick : Long.MIN_VALUE;
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            ContainerHelper.saveAllItems(tag, items, reg);
            tag.putInt("Mode", mode.ordinal());
            if (team != null) tag.putUUID("Team", team);
            tag.putBoolean("PublicChannel", publicChannel);
            tag.putInt("Channel", channel);
            tag.putInt("Energy", energy);
            tag.putInt("Trips", tripsTotal);
            if (bulkOnly) tag.putBoolean("BulkOnly", true);
            if (titaniumReceived > 0) tag.putInt("TitaniumReceived", titaniumReceived);
            if (lastDispatchTick != Long.MIN_VALUE) tag.putLong("LastDispatchTick", lastDispatchTick);
            if (lastArrivalTick != Long.MIN_VALUE) tag.putLong("LastArrivalTick", lastArrivalTick);
        }
    }
}
