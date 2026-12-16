package plan.sencly;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;

import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;


import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

/** Stateless cable mesh. Each feed explores up to LIMIT loaded segments, not one tick per cable. */
final class PowerGrid {
    static final int RATE = 120, LIMIT = 32, CAPACITY = 64_000;
    static final DeferredBlock<Cable> CABLE = Industry.BLOCKS.registerBlock("power_cable", Cable::new,
        Properties.of().strength(1.5F, 4).noOcclusion().sound(SoundType.METAL));
    static final DeferredBlock<Accumulator> ACCUMULATOR = Industry.BLOCKS.registerBlock("accumulator", Accumulator::new,
        Properties.of().strength(2.5F, 6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    static final DeferredItem<BlockItem> CABLE_ITEM = Sencly.ITEMS.registerItem("power_cable",
        p -> ItemHints.block(CABLE.get(), p, "power_cable"));
    static final DeferredItem<BlockItem> ACCUMULATOR_ITEM = Sencly.ITEMS.registerItem("accumulator",
        p -> ItemHints.block(ACCUMULATOR.get(), p, "accumulator"));
    static final Supplier<BlockEntityType<Bank>> TYPE = Industry.TYPES.register("accumulator",
        () -> BlockEntityType.Builder.of(Bank::new, ACCUMULATOR.get()).build(null));

    static void register(IEventBus bus) {
        bus.addListener(PowerGrid::tab);
        bus.addListener(PowerGrid::capabilities);
    }

    private static void tab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().location().toString().equals("minecraft:redstone_blocks")) {
            event.accept(CABLE_ITEM.get());
            event.accept(ACCUMULATOR_ITEM.get());
        }
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, TYPE.get(), (bank, side) -> bank);
        event.registerBlock(Capabilities.EnergyStorage.BLOCK, (level, pos, state, be, side) ->
            side == null ? null : new Feed(level, pos.immutable(), side), CABLE.get());
    }

    static final class Cable extends Block {
        private final Map<BlockState, VoxelShape> shapes;
        Cable(Properties properties) {
            super(properties);
            BlockState state = defaultBlockState();
            for (var property : PipeBlock.PROPERTY_BY_DIRECTION.values()) state = state.setValue(property, false);
            registerDefaultState(state);
            shapes = getShapeForEachState(s -> {
                VoxelShape result = box(5, 5, 5, 11, 11, 11);
                for (Direction d : Direction.values()) {
                    if (!s.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d))) continue;
                    int x = d.getStepX(), y = d.getStepY(), z = d.getStepZ();
                    result = Shapes.or(result, box(6 + Math.min(0, x * 6), 6 + Math.min(0, y * 6),
                        6 + Math.min(0, z * 6), 10 + Math.max(0, x * 6), 10 + Math.max(0, y * 6),
                        10 + Math.max(0, z * 6)));
                }
                return result;
            });
        }

        @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return shapes.get(s);
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(p -> b.add(p));
        }

        private BlockState connect(BlockState state, Level level, Direction d, BlockPos neighbor) {
            if (!level.hasChunkAt(neighbor)) return state;
            BlockState n = level.getBlockState(neighbor);
            boolean connected = n.is(this)
                || level.getCapability(Capabilities.EnergyStorage.BLOCK, neighbor, d.getOpposite()) != null;
            return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), connected);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            BlockState state = defaultBlockState();
            for (Direction d : Direction.values())
                state = connect(state, ctx.getLevel(), d, ctx.getClickedPos().relative(d));
            return state;
        }

        @Override protected BlockState updateShape(BlockState state, Direction d, BlockState n,
                                                    LevelAccessor world, BlockPos pos, BlockPos neighbor) {
            return world instanceof Level level ? connect(state, level, d, neighbor) : state;
        }
    }

    /** A feeder must push from a known face. No buffer, extraction, or guarantee of pull support. */
    private record Feed(Level level, BlockPos cable, Direction side) implements IEnergyStorage {
        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (!(level instanceof ServerLevel server) || amount <= 0 || !server.hasChunkAt(cable)
                    || !server.getBlockState(cable).is(CABLE.get())) return 0;
            return route(server, cable.relative(side), cable, amount, simulate, false);
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return 0; }
        @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
        @Override public boolean canReceive() { return true; }
        @Override public boolean canExtract() { return false; }
    }

    // External FE routers can call back into a different cable; never re-enter a transfer.
    private static final ThreadLocal<Boolean> ROUTING = new ThreadLocal<>();

    static int distribute(ServerLevel level, BlockPos source, int available) {
        return route(level, source, null, available, false, false);
    }

    private static int route(ServerLevel level, BlockPos source, BlockPos feeder, int amount,
                             boolean simulate, boolean fromBank) {
        if (amount <= 0 || ROUTING.get() != null) return 0;
        ROUTING.set(true);
        try {
            Set<BlockPos> wires = new HashSet<>();
            Queue<BlockPos> pending = new ArrayDeque<>();
            pending.add(feeder == null ? source : feeder);
            if (feeder != null) wires.add(feeder);
            Map<BlockPos, IEnergyStorage> ports = new LinkedHashMap<>();
            while (!pending.isEmpty()) {
                BlockPos current = pending.remove();
                for (Direction d : Direction.values()) {
                    BlockPos next = current.relative(d);
                    if (next.equals(source) || wires.contains(next) || ports.containsKey(next)
                            || !level.hasChunkAt(next)) continue;
                    BlockState state = level.getBlockState(next);
                    if (state.is(CABLE.get())) {
                        if (wires.size() < LIMIT && wires.add(next)) pending.add(next);
                        continue;
                    }
                    if (state.isAir() || (fromBank && state.is(ACCUMULATOR.get()))) continue;
                    IEnergyStorage sink = level.getCapability(Capabilities.EnergyStorage.BLOCK, next, d.getOpposite());
                    if (sink != null && sink.canReceive() && sink.receiveEnergy(amount, true) > 0)
                        ports.put(next, sink);
                }
            }
            // Airborne user-bound links share the source's budget with adjacent cables.
            for (BlockPos next : PowerLinks.reachable(level, source)) {
                if (next.equals(source) || ports.containsKey(next) || !level.hasChunkAt(next)) continue;
                BlockState state = level.getBlockState(next);
                if (state.isAir() || state.is(CABLE.get()) || (fromBank && state.is(ACCUMULATOR.get()))) continue;
                IEnergyStorage sink = level.getCapability(Capabilities.EnergyStorage.BLOCK, next, null);
                if (sink == null || !sink.canReceive() || sink.receiveEnergy(amount, true) <= 0) {
                    sink = null;
                    for (Direction side : Direction.values()) {
                        IEnergyStorage candidate = level.getCapability(Capabilities.EnergyStorage.BLOCK, next, side);
                        if (candidate != null && candidate.canReceive() && candidate.receiveEnergy(amount, true) > 0) {
                            sink = candidate;
                            break;
                        }
                    }
                }
                if (sink != null) ports.put(next, sink);
            }
            if (ports.isEmpty()) return 0;
            List<IEnergyStorage> sinks = new ArrayList<>(ports.values());
            Collections.rotate(sinks, Math.floorMod(level.getGameTime(), sinks.size()));
            int[] caps = new int[sinks.size()];
            for (int i = 0; i < caps.length; i++) caps[i] = Math.clamp(sinks.get(i).receiveEnergy(amount, true), 0, amount);
            int[] allocations = PowerMath.allocateEnergy(amount, caps);
            int moved = 0;
            for (int i = 0; i < allocations.length; i++) {
                int share = allocations[i];
                if (share > 0) moved += Math.clamp(sinks.get(i).receiveEnergy(share, simulate), 0, share);
            }
            return moved;
        } finally {
            ROUTING.remove();
        }
    }

    static final class Accumulator extends Block implements EntityBlock {
        Accumulator(Properties p) { super(p); }
        @Override public Bank newBlockEntity(BlockPos pos, BlockState state) { return new Bank(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState s, BlockEntityType<T> type) {
            if (level.isClientSide || type != TYPE.get()) return null;
            return (world, pos, state, be) -> ((Bank) be).push((ServerLevel) world);
        }
        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
        @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
            return level.getBlockEntity(pos) instanceof Bank bank ? bank.signal() : 0;
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                              Player player, BlockHitResult hit) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof Bank bank)
                player.displayClientMessage(Component.translatable("message.sencly.accumulator.status", bank.energy, CAPACITY), true);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** All faces share the same input budget and the same output budget, including automatic push. */
    static final class Bank extends BlockEntity implements IEnergyStorage {
        private int energy, received, sent;
        private long tick = Long.MIN_VALUE;
        private boolean pushing;
        Bank(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }

        private boolean ready() {
            return !isRemoved() && level instanceof ServerLevel && !pushing;
        }
        private void change(int delta) {
            if (tick != level.getGameTime()) {
                tick = level.getGameTime();
                sent = received = 0;
            }
            if (delta > 0) received += delta;
            else sent -= delta;
            energy += delta;
            setChanged();
        }
        int signal() { return energy == 0 ? 0 : 1 + energy * 14 / CAPACITY; }

        void writeJade(CompoundTag out) {
            out.putInt("FE", energy);
            out.putInt("Cap", CAPACITY);
            out.putInt("Rate", RATE);
        }

        void push(ServerLevel server) {
            int offered = extractEnergy(RATE, true);
            if (offered <= 0) return;
            pushing = true;
            try {
                int moved = route(server, worldPosition, null, offered, false, true);
                if (moved > 0) change(-moved);
            } finally {
                pushing = false;
            }
        }

        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (amount <= 0 || !ready()) return 0;
            int budget = tick == level.getGameTime() ? RATE - received : RATE;
            int accepted = Math.min(amount, Math.min(CAPACITY - energy, budget));
            if (accepted > 0 && !simulate) change(accepted);
            return accepted;
        }
        @Override public int extractEnergy(int amount, boolean simulate) {
            if (amount <= 0 || !ready()) return 0;
            int budget = tick == level.getGameTime() ? RATE - sent : RATE;
            int taken = Math.min(amount, Math.min(energy, budget));
            if (taken > 0 && !simulate) change(-taken);
            return taken;
        }
        @Override public boolean canReceive() { return true; }
        @Override public boolean canExtract() { return true; }
        @Override public int getEnergyStored() { return energy; }
        @Override public int getMaxEnergyStored() { return CAPACITY; }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("Energy", energy);
            tag.putLong("TransferTick", tick);
            tag.putInt("Received", received);
            tag.putInt("Sent", sent);
        }
        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            energy = Math.clamp(tag.getInt("Energy"), 0, CAPACITY);
            tick = tag.getLong("TransferTick");
            received = Math.clamp(tag.getInt("Received"), 0, RATE);
            sent = Math.clamp(tag.getInt("Sent"), 0, RATE);
        }
    }
}
