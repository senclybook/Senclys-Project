package plan.sencly;

import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockHost;

/** The three orbital controllers keep their original registry keys and physical inventories. */
public final class DysonSwarm{
    private DysonSwarm(){}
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
        OrbitNet.register(bus);
    }

    private static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, EJECTOR_TYPE.get(), (be, side) -> be.port);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, EJECTOR_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, RECEIVER_TYPE.get(), (be, side) -> be.port);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, RECEIVER_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, SILO_TYPE.get(), (be, side) -> be.port);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SILO_TYPE.get(), (be, side) -> be);
    }


    abstract static class MachineBlock extends Block implements EntityBlock{
        static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING=HorizontalDirectionalBlock.FACING;
        private final Supplier<? extends BlockEntityType<? extends OrbitalUnit>> type;
        MachineBlock(Properties p,Supplier<? extends BlockEntityType<? extends OrbitalUnit>> type){
            super(p);this.type=type;
            registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH)
                .setValue(WorkshopVisual.FORMED,false).setValue(WorkshopVisual.WORKING,false));
        }
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx){
            return defaultBlockState().setValue(FACING,ctx.getHorizontalDirection().getOpposite());
        }
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block,BlockState> b){
            b.add(FACING,WorkshopVisual.FORMED,WorkshopVisual.WORKING);
        }
        @Override public void setPlacedBy(Level world,BlockPos pos,BlockState state,net.minecraft.world.entity.LivingEntity who,ItemStack stack){
            super.setPlacedBy(world,pos,state,who,stack);
            if(who instanceof ServerPlayer sp&&world.getBlockEntity(pos) instanceof OrbitalUnit unit)unit.bindTeam(sp);
        }
        @Override protected void onRemove(BlockState old,Level level,BlockPos pos,BlockState state,boolean moving){
            if(!level.isClientSide&&!state.is(this))Containers.dropContentsOnDestroy(old,state,level,pos);
            super.onRemove(old,level,pos,state,moving);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world,BlockState state,BlockEntityType<T> kind){
            return world.isClientSide||kind!=type.get()?null:(w,p,s,be)->((OrbitalUnit)be).tickServer((ServerLevel)w);
        }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level world,
                BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){
            if(stack.is(MultiblockBlocks.PROJECTOR.get())||hand!=InteractionHand.MAIN_HAND)
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if(player instanceof ServerPlayer p&&world.getBlockEntity(pos) instanceof OrbitalUnit be)
                interact(p,be,stack);
            return ItemInteractionResult.sidedSuccess(world.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
            if(player instanceof ServerPlayer p&&level.getBlockEntity(pos) instanceof OrbitalUnit be)
                interact(p,be,ItemStack.EMPTY);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        private void interact(ServerPlayer p,OrbitalUnit be,ItemStack stack){
            if(!MultiblockHost.editAllowed(p,be.getBlockPos()))return;
            if(be.awaitingClaim()){
                boolean ok=be.claimReceiver(p.serverLevel(),plan.sencly.research.Research.teamId(p),
                    p.isShiftKeyDown()&&stack.isEmpty()&&p.isAlive()&&be.stillValid(p));
                OrbitNet.tell(p,ok?"receiver_claimed":"receiver_claim");
                return;
            }
            be.bindTeam(p);
            if(!be.access(p)){OrbitNet.tell(p,"foreign");return;}
            boolean formed=be.checkAndUpdate(p.serverLevel()).formed();
            if(p.isShiftKeyDown()){p.openMenu(be);return;}
            if(!formed){MultiblockBlocks.ProjectorItem.inspect(p.serverLevel(),p,be.getBlockPos(),be);return;}
            if(be.canPlaceItem(0,stack)){
                int before=stack.getCount();
                var rest=net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(be.port,stack.copy(),false);
                if(!p.isCreative())stack.shrink(before-rest.getCount());
                OrbitNet.tell(p,"insert",before-rest.getCount(),be.countFuel());
            }else OrbitNet.open(p,be);
        }
    }
    public static final class EjectorBlock extends MachineBlock{
        EjectorBlock(Properties p){super(p,EJECTOR_TYPE);}
        @Override public EjectorBE newBlockEntity(BlockPos p,BlockState state){return new EjectorBE(p,state);}
    }
    public static final class ReceiverBlock extends MachineBlock{
        ReceiverBlock(Properties p){super(p,RECEIVER_TYPE);}
        @Override public ReceiverBE newBlockEntity(BlockPos p,BlockState state){return new ReceiverBE(p,state);}
    }
    public static final class SiloBlock extends MachineBlock{
        SiloBlock(Properties p){super(p,SILO_TYPE);}
        @Override public SiloBE newBlockEntity(BlockPos p,BlockState state){return new SiloBE(p,state);}
    }
    public static final class EjectorBE extends OrbitalUnit{
        public EjectorBE(BlockPos p,BlockState state){super(EJECTOR_TYPE.get(),p,state,Kind.EJECTOR);}
        public int countSails(){return countFuel();}
    }
    public static final class ReceiverBE extends OrbitalUnit{
        public ReceiverBE(BlockPos p,BlockState state){super(RECEIVER_TYPE.get(),p,state,Kind.RECEIVER);}
    }
    public static final class SiloBE extends OrbitalUnit{
        public SiloBE(BlockPos p,BlockState state){super(SILO_TYPE.get(),p,state,Kind.SILO);}
        public int countRockets(){return countFuel();}
    }
}
