package plan.sencly;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import static net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.*;

/** Pipes carry no inventory. Each powered pump owns one bounded, server-only transfer. */
final class LiquidPipes {
    static final int RATE = 250, LIMIT = 512, CAPACITY = 1000;
    static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final DeferredBlock<Pipe> PIPE = Industry.BLOCKS.registerBlock("fluid_pipe", Pipe::new,
        Properties.of().strength(1.5F, 4).noOcclusion().sound(SoundType.METAL));
    static final DeferredBlock<Pump> PUMP = Industry.BLOCKS.registerBlock("fluid_pump", Pump::new,
        Properties.of().strength(2.5F, 6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    static final DeferredItem<BlockItem> PIPE_ITEM = Sencly.ITEMS.registerItem("fluid_pipe",
        p -> ItemHints.block(PIPE.get(), p, "fluid_pipe"));
    static final DeferredItem<BlockItem> PUMP_ITEM = Sencly.ITEMS.registerItem("fluid_pump",
        p -> ItemHints.block(PUMP.get(), p, "fluid_pump"));
    static final DeferredBlock<Pipe> SEALED=Industry.BLOCKS.registerBlock("gas_pipe",Pipe::new,
        Properties.of().strength(2,6).noOcclusion().sound(SoundType.METAL));
    static final DeferredBlock<Pump> COMPRESSOR=Industry.BLOCKS.registerBlock("gas_pump",Pump::new,
        Properties.of().strength(3,6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    static final DeferredItem<BlockItem> GAS_PIPE_ITEM=Sencly.ITEMS.registerItem("gas_pipe",p->ItemHints.block(SEALED.get(),p,"gas_pipe"));
    static final DeferredItem<BlockItem> GAS_PUMP_ITEM=Sencly.ITEMS.registerItem("gas_pump",p->ItemHints.block(COMPRESSOR.get(),p,"gas_pump"));
    static final Supplier<BlockEntityType<Motor>> TYPE = Industry.TYPES.register("fluid_pump",
        () -> BlockEntityType.Builder.of(Motor::new, PUMP.get(),COMPRESSOR.get()).build(null));

    // Load this class before the shared deferred registries are registered on the bus.
    static void register() {}

    private static IFluidHandler port(Level level, BlockPos pos, Direction side) {
        if (!level.hasChunkAt(pos)) return null;
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof Pipe || state.getBlock() instanceof Pump || state.getBlock() instanceof LiquidBlock)
            return null;
        return level.getCapability(Capabilities.FluidHandler.BLOCK, pos, side);
    }

    static final class Pipe extends Block {
        private final Map<BlockState, VoxelShape> shapes;
        Pipe(Properties properties) {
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
            boolean connected = n.is(this) || (n.is(this==SEALED.get()?COMPRESSOR.get():PUMP.get()) && n.getValue(FACING) == d.getOpposite())
                || port(level, neighbor, d.getOpposite()) != null;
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

        @Override protected BlockState updateShape(BlockState state, Direction d, BlockState n,
                                                    LevelAccessor world, BlockPos pos, BlockPos neighbor) {
            return world instanceof Level level ? connect(state, level, d, neighbor) : state;
        }
    }

    static final class Pump extends Block implements EntityBlock {
        Pump(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
        }

        @Override protected BlockState rotate(BlockState s, Rotation rotation) {
            return s.setValue(FACING, rotation.rotate(s.getValue(FACING)));
        }

        @Override protected BlockState mirror(BlockState s, Mirror mirror) {
            return rotate(s, mirror.getRotation(s.getValue(FACING)));
        }

        @Override public Motor newBlockEntity(BlockPos pos, BlockState state) { return new Motor(pos, state); }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState s, BlockEntityType<T> type) {
            if (level.isClientSide || type != TYPE.get()) return null;
            return (world, pos, state, be) -> {
                if (world.getGameTime() % 10 == 0) ((Motor) be).pulse(world, pos, state.getValue(FACING));
            };
        }

        @Override public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(world, pos, state, placer, stack);
            var data = stack.get(DataComponents.CUSTOM_DATA);
            if (!world.isClientSide && data != null && world.getBlockEntity(pos) instanceof Motor motor) {
                motor.restore(data.copyTag().getCompound("SenclyPumpBuffer"), world.registryAccess());
                motor.setChanged();
            }
        }

        @Override protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level world,
                BlockPos pos,Player player,net.minecraft.world.InteractionHand hand,BlockHitResult hit){
            var medium=net.neoforged.neoforge.fluids.FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
            if(medium.isEmpty())return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if(!world.isClientSide&&player.mayBuild()&&world.mayInteract(player,pos)&&world.getBlockEntity(pos) instanceof Motor motor){
                if(ProcessFluids.gas(medium)!=state.is(COMPRESSOR.get())){
                    player.displayClientMessage(Component.translatable("port.sencly.mismatch"),true);
                }else{
                    motor.selected=medium.copyWithAmount(1);motor.setChanged();
                    player.displayClientMessage(Component.translatable("media.sencly.filter",medium.getHoverName()),true);
                }
            }
            return net.minecraft.world.ItemInteractionResult.sidedSuccess(world.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos,
                                                              Player player, BlockHitResult hit) {
            if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if(!world.isClientSide&&world.getBlockEntity(pos) instanceof Motor motor){
                if(player.isShiftKeyDown()&&player.mayBuild()&&world.mayInteract(player,pos)){
                    motor.selected=FluidStack.EMPTY;
                    motor.lastFluid=FluidStack.EMPTY;
                    motor.setChanged();
                    player.displayClientMessage(Component.translatable("pump.sencly.cleared"),true);
                    return InteractionResult.sidedSuccess(world.isClientSide);
                }
                var medium=motor.buffer.isEmpty()?motor.selected.isEmpty()?motor.lastFluid:motor.selected:motor.buffer;
                var msg=Component.translatable("media.sencly.flow",
                    medium.isEmpty()?"—":medium.getHoverName(),
                    Component.translatable("direction.sencly."+state.getValue(FACING).getName()),
                    world.getGameTime()-motor.lastTransfer>20?0:motor.lastVolume*2,motor.buffer.getAmount());
                if(!motor.selected.isEmpty()){
                    msg=msg.append(" · ").append(Component.translatable("pump.sencly.filter_active",motor.selected.getHoverName()));
                }
                if(!world.hasNeighborSignal(pos)){
                    msg=msg.append(" · ").append(Component.translatable("pump.sencly.unpowered"));
                }
                player.displayClientMessage(msg,true);
            }
            return InteractionResult.sidedSuccess(world.isClientSide);
        }
    }

    private record Outlet(BlockPos pos, Direction side) {}

    // Directional faces matter: different sides of a machine can have distinct tanks.
    private static List<Outlet> outlets(Level world, BlockPos pump, Direction facing, BlockPos source) {
        BlockPos first = pump.relative(facing);
        if (!world.hasChunkAt(first)) return List.of();
        var line=world.getBlockState(pump).is(COMPRESSOR.get())?SEALED.get():PIPE.get();
        if (!world.getBlockState(first).is(line)) return List.of(new Outlet(first, facing.getOpposite()));
        List<Outlet> result = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        seen.add(first);
        queue.add(first);
        while (!queue.isEmpty()) {
            BlockPos pipe = queue.remove();
            for (Direction d : Direction.values()) {
                BlockPos next = pipe.relative(d);
                if (next.equals(pump) || next.equals(source) || seen.contains(next) || !world.hasChunkAt(next)) continue;
                BlockState neighbor = world.getBlockState(next);
                if (neighbor.is(line)) {
                    if (seen.size() < LIMIT && seen.add(next)) queue.add(next);
                } else if (!neighbor.isAir()) result.add(new Outlet(next, d.getOpposite()));
            }
        }
        return result;
    }

    /** Try the default drain first, then other independently drainable fluid variants. */
    static void tryDrainOffers(IFluidHandler input, java.util.function.Predicate<FluidStack> attempt) {
        if (input == null) return;
        List<FluidStack> tried = new ArrayList<>();
        FluidStack first = input.drain(RATE, SIMULATE).copy();
        if (!first.isEmpty()) {
            if (first.getAmount() > RATE) first.setAmount(RATE);
            if (attempt.test(first)) return;
            tried.add(first);
        }
        for (int tank = 0; tank < input.getTanks(); tank++) {
            FluidStack kind = input.getFluidInTank(tank);
            if (kind.isEmpty() || tried.stream().anyMatch(f -> FluidStack.isSameFluidSameComponents(f, kind))) continue;
            tried.add(kind.copy());
            FluidStack amount = input.drain(kind.copyWithAmount(RATE), SIMULATE).copy();
            if (amount.isEmpty() || !FluidStack.isSameFluidSameComponents(kind, amount)) continue;
            if (amount.getAmount() > RATE) amount.setAmount(RATE);
            if (attempt.test(amount)) return;
        }
    }

    static final class Motor extends BlockEntity {
        private FluidStack buffer = FluidStack.EMPTY;
        private int cursor,lastVolume;
        private FluidStack selected=FluidStack.EMPTY,lastFluid=FluidStack.EMPTY;
        private static IFluidHandler water(Level level,BlockPos at){
            if(!level.hasChunkAt(at)||!level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.WATER)
                    ||!level.getFluidState(at).isSource())return null;
            int adjacent=0;
            for(Direction d:Direction.Plane.HORIZONTAL){
                BlockPos next=at.relative(d);
                if(level.hasChunkAt(next)&&level.getFluidState(next).isSourceOfType(net.minecraft.world.level.material.Fluids.WATER))adjacent++;
            }
            if(adjacent<2||!level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_WATER_SOURCE_CONVERSION))return null;
            var feed=new net.neoforged.neoforge.fluids.capability.templates.FluidTank(RATE);
            feed.setFluid(new FluidStack(net.minecraft.world.level.material.Fluids.WATER,RATE));
            return feed;
        }

        Motor(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }

        void writeJade(CompoundTag out) {
            boolean powered = level != null && level.hasNeighborSignal(worldPosition);
            out.putBoolean("Powered", powered);
            Direction facing = getBlockState().hasProperty(FACING) ? getBlockState().getValue(FACING) : Direction.NORTH;
            out.putString("Dir", facing.getName());
            out.putInt("Amount", buffer.getAmount());
            if (!buffer.isEmpty()) out.putString("Fluid", buffer.getFluid().getFluidType().getDescriptionId(buffer));
        }

        private void restore(CompoundTag tag, HolderLookup.Provider registries) {
            buffer = FluidStack.parseOptional(registries, tag);
            if (buffer.getAmount() > CAPACITY) buffer = buffer.copyWithAmount(CAPACITY);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            restore(tag.getCompound("Buffer"), registries);
            cursor = Math.max(0, tag.getInt("NextOutlet"));
            selected=FluidStack.parseOptional(registries,tag.getCompound("Filter"));
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (!buffer.isEmpty()) tag.put("Buffer", buffer.save(registries));
            tag.putInt("NextOutlet", cursor);
            if(!selected.isEmpty())tag.put("Filter",selected.save(registries));
        }

        // Cosmetic timers are local to the loaded pump, never saved or synced.
        private long lastTransfer = -100, nextPuff;

        private void pulse(Level world, BlockPos pos, Direction facing) {
            // Vanilla redstone may inspect a conductor's neighbours; keep those reads loaded too.
            if (!world.hasChunksAt(pos.offset(-2, 0, -2), pos.offset(2, 0, 2)) || !world.hasNeighborSignal(pos)) return;
            BlockPos source = pos.relative(facing.getOpposite());
            IFluidHandler existing=port(world,source,facing);
            IFluidHandler input=existing==null&&getBlockState().is(PUMP.get())?water(world,source):existing;
            if (buffer.isEmpty() && input == null) return;
            List<Outlet> targets = outlets(world, pos, facing, source);
            if (targets.isEmpty()) return;
            if (!buffer.isEmpty()) {
                attemptOffer(world, pos, facing, input, targets, buffer.copyWithAmount(Math.min(RATE, buffer.getAmount())), true);
            } else {
                tryDrainOffers(input, offer -> attemptOffer(world, pos, facing, input, targets, offer, false));
            }
        }

        /** True means no other variant may execute this pulse, even if a handler changed mid-transfer. */
        private boolean attemptOffer(Level world, BlockPos pos, Direction facing, IFluidHandler input,
                                     List<Outlet> targets, FluidStack offer, boolean buffered) {
            if(ProcessFluids.gas(offer)!=getBlockState().is(COMPRESSOR.get()))return false;
            if(!buffered&&!selected.isEmpty()&&!FluidStack.isSameFluidSameComponents(offer,selected))return false;
            for (int i = 0; i < targets.size(); i++) {
                int index = (cursor % targets.size() + i) % targets.size();
                Outlet target = targets.get(index);
                IFluidHandler sink = port(world, target.pos(), target.side());
                if (sink == null || sink == input) continue;
                int room = Math.min(offer.getAmount(), sink.fill(offer.copy(), SIMULATE));
                if (room <= 0) continue;
                if (!buffered) {
                    // Claim only the type and volume for which we already have a willing sink.
                    FluidStack actual = input.drain(offer.copyWithAmount(room), EXECUTE);
                    if (actual.isEmpty()) return true;
                    buffer = actual.copy();
                    setChanged();
                    if (!FluidStack.isSameFluidSameComponents(offer, buffer)) return true;
                }
                cursor = (index + 1) % targets.size();
                // Reacquire after extraction in case a capability changed during the callback.
                sink = port(world, target.pos(), target.side());
                int amount = Math.min(room, buffer.getAmount());
                if (sink != null && sink != input) {
                    int filled = sink.fill(buffer.copyWithAmount(amount), EXECUTE);
                    buffer.shrink(Math.clamp(filled, 0, amount));
                    if (buffer.isEmpty()) buffer = FluidStack.EMPTY;
                    if (filled > 0 && amount > 0 && world instanceof net.minecraft.server.level.ServerLevel server) {
                        long tick = server.getGameTime();
                        boolean start = tick - lastTransfer > 20;
                        lastTransfer = tick;lastVolume=Math.min(amount,filled);lastFluid=offer.copyWithAmount(1);
                        if (start || tick >= nextPuff) {
                            nextPuff = tick + 60;
                            UtilityFeedback.pump(server, pos, facing, start);
                        }
                    }
                }
                setChanged();
                return true;
            }
            return false;
        }
    }
}
