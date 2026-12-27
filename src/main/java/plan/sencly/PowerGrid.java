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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;


import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

/** Four distribution bands. Generators run first, storage makes up the shortfall at level tick end. */
final class PowerGrid {
    static final int RATE = 1_000, CAPACITY = 64_000;
    static final DeferredBlock<Cable> CABLE = Industry.BLOCKS.registerBlock("power_cable", Cable::new,
        Properties.of().strength(1.5F, 4).noOcclusion().sound(SoundType.METAL));
    static final DeferredBlock<Accumulator> ACCUMULATOR = Industry.BLOCKS.registerBlock("accumulator", Accumulator::new,
        Properties.of().strength(2.5F, 6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    static final DeferredItem<BlockItem> CABLE_ITEM = Sencly.ITEMS.registerItem("power_cable",
        p -> ItemHints.block(CABLE.get(), p, "power_cable"));
    static final DeferredItem<BlockItem> ACCUMULATOR_ITEM = Sencly.ITEMS.registerItem("accumulator",
        p -> ItemHints.block(ACCUMULATOR.get(), p, "accumulator"));
    static DeferredBlock<Cable> cable(String name, int tier) {
        var value=Industry.BLOCKS.registerBlock(name,p->new Cable(p,tier),
            Properties.of().strength(2,4).noOcclusion().sound(SoundType.METAL));
        Sencly.ITEMS.registerItem(name,p->ItemHints.block(value.get(),p,name));
        return value;
    }
    static DeferredBlock<Accumulator> bank(String name,int tier) {
        var value=Industry.BLOCKS.registerBlock(name,p->new Accumulator(p,tier),
            Properties.of().strength(3,6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
        Sencly.ITEMS.registerItem(name,p->ItemHints.block(value.get(),p,name));
        return value;
    }
    static final DeferredBlock<Cable> PLANT=cable("plant_cable",1),GRID=cable("grid_cable",2),
        TRANSIT=cable("transit_cable",3),SUPER=cable("superconducting_link",3);
    static final DeferredBlock<Accumulator> PLANT_CELL=bank("plant_cell",1),GRID_CELL=bank("grid_cell",2),
        TRANSIT_CELL=bank("transit_cell",3);

    static final Supplier<BlockEntityType<Bank>> TYPE = Industry.TYPES.register("accumulator",
        () -> BlockEntityType.Builder.of(Bank::new, ACCUMULATOR.get(),PLANT_CELL.get(),GRID_CELL.get(),TRANSIT_CELL.get()).build(null));

    static void register(IEventBus bus) {
        bus.addListener(PowerGrid::capabilities);
        Substation.register(bus);
        var game=net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        game.addListener(PowerGrid::dispatch);
        game.addListener((net.neoforged.neoforge.event.level.ChunkEvent.Load e)->GridRouter.changed(e));
        game.addListener((net.neoforged.neoforge.event.level.ChunkEvent.Unload e)->GridRouter.changed(e));
        game.addListener((net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e)->{
            if(!e.isCanceled() && e.getLevel() instanceof ServerLevel w) {
                if(e.getState().getBlock() instanceof Cable)GridRouter.invalidate(w,e.getPos());
                if(e.getState().hasBlockEntity())GridSettings.get(w).forget(e.getPos());
            }
        });
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, TYPE.get(), (bank, side) -> bank);
        event.registerBlock(Capabilities.EnergyStorage.BLOCK, (level, pos, state, be, side) ->
            side == null ? null : new Feed(level, pos.immutable(), side), CABLE.get(),PLANT.get(),GRID.get(),TRANSIT.get(),SUPER.get());
    }

    static final class Cable extends Block {
        private final Map<BlockState, VoxelShape> shapes;
        final int tier;
        Cable(Properties properties) {this(properties,0);}
        Cable(Properties properties,int tier) {
            super(properties);
            this.tier=tier;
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

        private boolean connectsTo(Level level, BlockState n, BlockPos neighbor, Direction faceOnNeighbor) {
            if (n.getBlock() instanceof Cable other) return other.tier == tier;
            if (n.getBlock() instanceof Substation.Plant p && p.generation == 0
                    && n.getValue(BlockStateProperties.HORIZONTAL_FACING) == faceOnNeighbor) return true;
            return level.getCapability(Capabilities.EnergyStorage.BLOCK, neighbor, faceOnNeighbor) != null;
        }

        private BlockState connect(BlockState state, Level level, Direction d, BlockPos neighbor) {
            if (!level.hasChunkAt(neighbor)) return state;
            boolean connected = connectsTo(level, level.getBlockState(neighbor), neighbor, d.getOpposite());
            return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), connected);
        }

        BlockState stateFor(Level level, BlockPos pos) {
            BlockState state = defaultBlockState();
            for (Direction d : Direction.values())
                state = connect(state, level, d, pos.relative(d));
            return state;
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return stateFor(ctx.getLevel(), ctx.getClickedPos());
        }

        @Override protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moved){
            super.onPlace(state,level,pos,old,moved);
            if(level instanceof ServerLevel world && !old.is(this))GridRouter.invalidate(world,pos);
        }
        @Override protected void onRemove(BlockState state,Level level,BlockPos pos,BlockState next,boolean moved){
            if(level instanceof ServerLevel world && !next.is(this)){
                GridRouter.invalidate(world,pos);
                GridSettings.get(world).forget(pos);
            }
            super.onRemove(state,level,pos,next,moved);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
            if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if(level instanceof ServerLevel world && player instanceof net.minecraft.server.level.ServerPlayer p)
                GridPanel.show(world,pos,p);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        @Override protected BlockState updateShape(BlockState state, Direction d, BlockState n,
                                                    LevelAccessor world, BlockPos pos, BlockPos neighbor) {
            if (!(world instanceof Level level) || !level.hasChunkAt(neighbor)) return state;
            boolean active = connectsTo(level, n, neighbor, d.getOpposite());
            if (level instanceof ServerLevel server && active != state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d))) {
                GridRouter.invalidate(server, pos);
            }
            return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), active);
        }
    }

    /** A feeder must push from a known face. No buffer, extraction, or guarantee of pull support. */
    private record Feed(Level level, BlockPos cable, Direction side) implements IEnergyStorage {
        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (!(level instanceof ServerLevel server) || amount <= 0 || !server.hasChunkAt(cable)
                    || !(server.getBlockState(cable).getBlock() instanceof Cable)) return 0;
            return GridRouter.distribute(server, cable.relative(side), cable, amount, simulate, false);
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return 0; }
        @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
        @Override public boolean canReceive() { return true; }
        @Override public boolean canExtract() { return false; }
    }

    static int distribute(ServerLevel level,BlockPos source,int available) {
        return GridRouter.distribute(level,source,null,available,false,false);
    }

    static final Map<ServerLevel,Set<BlockPos>> PENDING=new WeakHashMap<>();
    private static void dispatch(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if(!(event.getLevel() instanceof ServerLevel w))return;
        Set<BlockPos> banks=PENDING.remove(w);
        if(banks!=null) for(BlockPos pos:banks)
            if(w.hasChunkAt(pos) && w.getBlockEntity(pos) instanceof Bank bank)bank.push(w);
    }

    static final class Accumulator extends Block implements EntityBlock {
        final int tier;
        Accumulator(Properties p) { this(p,0); }
        Accumulator(Properties p,int tier) { super(p);this.tier=tier; }
        @Override public Bank newBlockEntity(BlockPos pos, BlockState state) { return new Bank(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState s, BlockEntityType<T> type) {
            if (level.isClientSide || type != TYPE.get()) return null;
            return (world,pos,state,be)->{if(((Bank)be).energy>0)PENDING.computeIfAbsent((ServerLevel)world,k->new LinkedHashSet<>()).add(pos.immutable());};
        }
        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
        @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
            return level.getBlockEntity(pos) instanceof Bank bank ? bank.signal() : 0;
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                              Player player, BlockHitResult hit) {
            if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (level instanceof ServerLevel world && player instanceof net.minecraft.server.level.ServerPlayer p
                    && level.getBlockEntity(pos) instanceof Bank bank){
                if(player.isShiftKeyDown() && plan.sencly.multiblock.MultiblockHost.editAllowed(p,pos)) {
                    bank.reserve=(bank.reserve+10)%100;bank.setChanged();
                }
                player.displayClientMessage(Component.translatable("grid.sencly.bank",bank.energy,
                    bank.getMaxEnergyStored(),bank.transferRate(),bank.reserve),true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** All faces share the same input budget and the same output budget, including automatic push. */
    static final class Bank extends BlockEntity implements IEnergyStorage {
        final int tier,capacity,rate;
        private int reserve,energy, received, sent;
        private long tick = Long.MIN_VALUE;
        private long checked=Long.MIN_VALUE,revision;
        private int grade;
        private boolean pushing;
        Bank(BlockPos pos, BlockState state) {
            super(TYPE.get(),pos,state);
            tier=((Accumulator)state.getBlock()).tier;
            rate=GridPhysics.rating(tier);
            capacity=tier==0?CAPACITY:rate*120;
        }

        private boolean ready() {
            return !isRemoved() && level instanceof ServerLevel && !pushing;
        }
        private int grade(){
            if(isRemoved()||!(level instanceof ServerLevel world)||!world.getServer().isSameThread())return 0;
            if(checked!=world.getGameTime()||revision!=GridRouter.revision(world)){
                grade=GridRouter.bankProtocol(world,worldPosition,tier);
                checked=world.getGameTime();
                revision=GridRouter.revision(world);
            }
            return grade;
        }
        private int transferRate(){return GridPhysics.scaled(rate,grade());}
        private int ceiling(){return GridPhysics.scaled(capacity,grade());}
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
        int signal() { return energy == 0 ? 0 : 1 + energy * 14 / getMaxEnergyStored(); }

        void writeJade(CompoundTag out) {
            out.putInt("FE", energy);
            out.putInt("Cap", getMaxEnergyStored());
            out.putInt("Rate", transferRate());
        }

        void push(ServerLevel server) {
            int offered = extractEnergy(transferRate(), true);
            if (offered <= 0) return;
            pushing = true;
            try {
                int moved = GridRouter.distribute(server, worldPosition, null, offered, false, true);
                if (moved > 0) change(-moved);
            } finally {
                pushing = false;
            }
        }

        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (amount <= 0 || !ready()) return 0;
            int budget = transferRate()-(tick == level.getGameTime() ? received : 0);
            int accepted = Math.max(0,Math.min(amount, Math.min(ceiling() - energy, budget)));
            if (accepted > 0 && !simulate) change(accepted);
            return accepted;
        }
        @Override public int extractEnergy(int amount, boolean simulate) {
            if (amount <= 0 || !ready()) return 0;
            int budget = transferRate()-(tick == level.getGameTime() ? sent : 0);
            int taken = Math.max(0,Math.min(amount, Math.min(energy-GridProtocol.reserve(ceiling(),reserve),budget)));
            if (taken > 0 && !simulate) change(-taken);
            return taken;
        }
        @Override public boolean canReceive() { return true; }
        @Override public boolean canExtract() { return true; }
        @Override public int getEnergyStored() { return energy; }
        // Removing a hub stops charging above the base ceiling. The paid surplus can still drain.
        @Override public int getMaxEnergyStored() { return Math.max(energy,ceiling()); }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("Energy",energy);
            tag.putInt("Reserve",reserve);
            tag.putLong("TransferTick", tick);
            tag.putInt("Received", received);
            tag.putInt("Sent", sent);
        }
        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            reserve=Math.clamp(tag.getInt("Reserve"),0,90);
            checked=Long.MIN_VALUE;
            energy = Math.clamp(tag.getInt("Energy"), 0, GridPhysics.scaled(capacity,3));
            tick = tag.getLong("TransferTick");
            received = Math.clamp(tag.getInt("Received"), 0, GridPhysics.scaled(rate,3));
            sent = Math.clamp(tag.getInt("Sent"), 0, GridPhysics.scaled(rate,3));
        }
    }
}
