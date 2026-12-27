package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

class MachineBlock extends Block implements EntityBlock {
    static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    static final VoxelShape TRACK=Block.box(0,0,0,16,5,16);
    static final VoxelShape FORK=Block.box(0,0,0,16,10,16);
    final boolean belt;

    MachineBlock(Properties p,boolean belt) {
        super(p);
        this.belt=belt;
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING); }

    static final class Crusher extends MachineBlock {
        Crusher(Properties p) {
            super(p,false);
            registerDefaultState(defaultBlockState().setValue(WorkshopVisual.WORKING,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(WorkshopVisual.WORKING);
        }
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        var existing=ctx.getLevel().getBlockState(ctx.getClickedPos());
        if((this==Industry.SPLITTER.get() || this==Industry.PRIORITY_SPLITTER.get() || this==Industry.SORTER.get())
                && existing.getBlock() instanceof MachineBlock old && old.belt)
            return defaultBlockState().setValue(FACING,existing.getValue(FACING));
        if(belt && !ctx.isSecondaryUseActive() && ctx.getClickedFace().getAxis().isHorizontal()) {
            var neighbor=ctx.getLevel().getBlockState(ctx.getClickedPos().relative(ctx.getClickedFace().getOpposite()));
            if(neighbor.getBlock() instanceof MachineBlock other && other.belt
                    && neighbor.getValue(FACING).getAxis()==ctx.getClickedFace().getAxis())
                return defaultBlockState().setValue(FACING,neighbor.getValue(FACING));
        }
        return defaultBlockState().setValue(FACING,ctx.getHorizontalDirection());
    }
    @Override protected boolean canBeReplaced(BlockState state,BlockPlaceContext ctx) {
        // Use normal BlockItem placement checks, including permissions and collision.
        return (belt && (ctx.getItemInHand().is(Industry.SPLITTER.get().asItem())
            || ctx.getItemInHand().is(Industry.PRIORITY_SPLITTER.get().asItem())
            || ctx.getItemInHand().is(Industry.SORTER.get().asItem())))
            || super.canBeReplaced(state,ctx);
    }
    @Override protected BlockState rotate(BlockState state,Rotation rotation) {
        return state.setValue(FACING,rotation.rotate(state.getValue(FACING)));
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos pos,CollisionContext c) {
        return belt?TRACK:(s.is(Industry.SPLITTER.get()) || s.is(Industry.PRIORITY_SPLITTER.get()) || s.is(Industry.SORTER.get()))?FORK:super.getShape(s,l,pos,c);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,
                                      net.minecraft.world.entity.LivingEntity placer,ItemStack stack) {
        super.setPlacedBy(level,pos,state,placer,stack);
        if(placer instanceof net.minecraft.server.level.ServerPlayer p && level.getBlockEntity(pos) instanceof Machine m) {
            m.bind(p);
            if(belt && LineBuilder.isPullableContainer(level, pos.relative(state.getValue(FACING).getOpposite()))) {
                m.extract=true;
                m.sync();
            }
        }
        if(placer instanceof net.minecraft.server.level.ServerPlayer p && level.getBlockEntity(pos) instanceof Assembler a) {
            a.claimFor(p);
        }
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return Machine.create(pos,state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState state,BlockEntityType<T> type) {
        if(l.isClientSide || belt || type!=Industry.MACHINE.get()) return null;
        return (level,pos,s,be)->{
            BeltFlow.beforeMachines((net.minecraft.server.level.ServerLevel)level);
            ((Machine)be).tick();
        };
    }
    @Override public void onNeighborChange(BlockState state,net.minecraft.world.level.LevelReader level,BlockPos pos,BlockPos other){
        if(belt&&level instanceof net.minecraft.server.level.ServerLevel world)BeltFlow.signal(world,other);
    }
    @Override protected void neighborChanged(BlockState state,Level level,BlockPos pos,Block block,BlockPos other,boolean moving){
        super.neighborChanged(state,level,pos,block,other,moving);
        if(belt&&level instanceof net.minecraft.server.level.ServerLevel world)BeltFlow.signal(world,other);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
                                                       Player player,InteractionHand hand,BlockHitResult hit) {
        if(state.is(Industry.DOCK.get()) && (Dock.supports(stack) || Machine.isFuel(stack))) {
            if(!level.isClientSide && level.getBlockEntity(pos) instanceof Dock dock) {
                if(!player.isSpectator() && player.mayBuild() && dock.accept(stack) && !player.isCreative()) stack.shrink(1);
                dock.describe(player);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if(state.is(Industry.ASSEMBLER.get())) {
            if(level.getBlockEntity(pos) instanceof Assembler assembler && assembler.wants(stack)) {
                if(!level.isClientSide && !player.isSpectator() && player.mayBuild()) {
                    int moved=assembler.load(stack);
                    if(!player.isCreative()) stack.shrink(moved);
                    assembler.describe(player);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        if(state.is(Industry.REFINER.get()) && Refiner.ingredient(level,stack)) {
            if(!level.isClientSide && level.getBlockEntity(pos) instanceof Refiner refiner) {
                int count=refiner.loadStack(stack);
                if(!player.isCreative()) stack.shrink(count);
                refiner.describe(player);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if((state.is(Industry.SMELTER.get())||state.is(Industry.CRUSHER.get())) && Smelter.ingredient(stack,state.is(Industry.CRUSHER.get()))) {
            if(!level.isClientSide && level.getBlockEntity(pos) instanceof Smelter furnace) {
                int count=furnace.loadStack(stack);
                if(!player.isCreative()) stack.shrink(count);
                furnace.describe(player);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if((state.is(Industry.MINER.get())||state.is(Industry.MINER2.get())) && Machine.isFuel(stack) && Production.get(level).fuel()) {
            if(!level.isClientSide && level.getBlockEntity(pos) instanceof Machine machine) {
                int room=(Smelter.MAX_HAND_CHARGE-machine.charge)/Machine.PER_COAL;
                int take=Math.min(stack.getCount(),room);
                if(take>0) {
                    machine.charge+=take*Machine.PER_COAL;
                    if(!player.isCreative()) stack.shrink(take);
                    machine.sync();
                }
                machine.describe(player);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
        if(player instanceof net.minecraft.server.level.ServerPlayer p && level.getBlockEntity(pos) instanceof Machine m)m.bind(p);
        if(!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if(!level.isClientSide && level.getBlockEntity(pos) instanceof Machine machine) {
            if(player.isShiftKeyDown() && machine instanceof PrioritySplitter ps && !player.isSpectator() && player.mayBuild()) {
                ps.cycleOutputPriority();
                ps.describe(player);
            } else if(player.isShiftKeyDown() && machine instanceof Sorter sorter && player instanceof net.minecraft.server.level.ServerPlayer sp
                    && !sp.isSpectator() && sp.mayBuild() && plan.sencly.multiblock.MultiblockHost.editAllowed(sp, pos)) {
                sorter.configure(ItemStack.EMPTY);
                sorter.sync();
                sorter.describe(sp);
            } else if(machine instanceof Assembler asm && player instanceof net.minecraft.server.level.ServerPlayer sp
                    && !sp.isSpectator() && sp.mayBuild()) {
                if(sp.isShiftKeyDown()) {
                    if(!asm.cargo.isEmpty() || asm.buffered() > 0) asm.collect(player);
                    else AssemblyCatalog.open(sp, asm);
                } else if(asm.cargo.isEmpty()) {
                    AssemblyCatalog.open(sp, asm);
                } else {
                    asm.collect(player);
                }
            } else {
                machine.collect(player);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected void onRemove(BlockState state,Level level,BlockPos pos,BlockState next,boolean moving) {
        if(!next.is(this) && !level.isClientSide && level.getBlockEntity(pos) instanceof Machine m) {
            if(belt && (next.is(Industry.SPLITTER.get()) || next.is(Industry.PRIORITY_SPLITTER.get()) || next.is(Industry.SORTER.get()))) popResource(level,pos,new ItemStack(this));
            if(!m.cargo.isEmpty()) popResource(level,pos,m.cargo);
            if(!m.head.isEmpty()) popResource(level,pos,m.head);
            if(m instanceof Assembler assembler) {
                for(int i=0;i<Assembler.SLOTS;i++) {
                    if(assembler.input.get(i).isEmpty()) continue;
                    popResource(level,pos,assembler.input.get(i));
                    assembler.input.set(i,ItemStack.EMPTY);
                }
            }
            m.head=ItemStack.EMPTY;
            m.cargo=ItemStack.EMPTY;
        }
        super.onRemove(state,level,pos,next,moving);
    }
}
