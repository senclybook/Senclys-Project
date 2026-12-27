package plan.sencly;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.multiblock.TierBenefits;

/** The three production halls share their transport protocol, not their recipes. */
final class IndustrialWorks {
    private IndustrialWorks() {}

    static int lanes(Fabricator hall,int ports){
        return MultiblockHost.version(hall)==1?Math.min(2,ports):TierBenefits.lanes(hall.sections);
    }
    static int cost(Fabricator hall,int rate,int quoted){
        return MultiblockHost.version(hall)==1?rate:TierBenefits.workCost(rate,hall.sections,quoted);
    }

    private static Properties panel() {
        return Properties.of().strength(3.5F,10F).sound(SoundType.METAL)
            .requiresCorrectToolForDrops().noOcclusion().pushReaction(PushReaction.BLOCK);
    }

    private static Properties controller() {
        return panel().lightLevel(state -> state.getValue(WorkshopVisual.WORKING) ? 12 : 4);
    }

    static final DeferredBlock<Controller> INDUCTION_FURNACE = Industry.BLOCKS.registerBlock("induction_furnace",
        p -> new Controller(p, MultiblockBlueprint.INDUCTION_FURNACE), controller());
    static final DeferredBlock<Controller> LITHOGRAPHY_ARRAY = Industry.BLOCKS.registerBlock("lithography_array",
        p -> new Controller(p, MultiblockBlueprint.LITHOGRAPHY_ARRAY), controller());
    static final DeferredBlock<Controller> ORBITAL_LINE = Industry.BLOCKS.registerBlock("orbital_line",
        p -> new Controller(p, MultiblockBlueprint.ORBITAL_LINE), controller());
    static final DeferredBlock<Block> INDUCTION_COIL = Industry.BLOCKS.registerBlock("induction_coil",
        Block::new, panel().lightLevel(s -> 4));
    static final DeferredBlock<Block> PHASE_COIL = Industry.BLOCKS.registerBlock("phase_coil",
        Block::new, panel().lightLevel(s -> 7));
    static final DeferredBlock<Block> CLEAN_FILTER = Industry.BLOCKS.registerBlock("clean_filter",
        Block::new, panel());
    static final DeferredBlock<Block> FOCUS_ARRAY = Industry.BLOCKS.registerBlock("focus_array",
        Block::new, panel());
    static final DeferredBlock<Block> LINE_RAIL = Industry.BLOCKS.registerBlock("line_rail",
        Block::new, panel());
    static final DeferredBlock<Block> LINE_ARM = Industry.BLOCKS.registerBlock("line_arm",
        Block::new, panel());
    static final DeferredBlock<Block> EJECTOR_RAIL = Industry.BLOCKS.registerBlock("ejector_rail",
        Block::new, panel());
    static final DeferredBlock<Block> RECEIVER_MIRROR = Industry.BLOCKS.registerBlock("receiver_mirror",
        Block::new, panel());
    static final DeferredBlock<Block> SILO_BRACE = Industry.BLOCKS.registerBlock("silo_brace",
        Block::new, panel());
    static final DeferredBlock<Block> CLEAN_CASING = Industry.BLOCKS.registerBlock("clean_casing",
        Block::new, panel());

    static final Supplier<BlockEntityType<Fabricator>> TYPE = Industry.TYPES.register("fabricator",
        () -> BlockEntityType.Builder.of(Fabricator::new, INDUCTION_FURNACE.get(),
            LITHOGRAPHY_ARRAY.get(), ORBITAL_LINE.get()).build(null));
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU,"sencly");
    static final Supplier<MenuType<WorksMenu>> MENU = MENUS.register("fabrication",
        () -> new MenuType<>(WorksMenu::new, FeatureFlags.DEFAULT_FLAGS));

    static void register(IEventBus bus) {
        MENUS.register(bus);
        Sencly.part("steel_gear");
        Sencly.part("reinforced_frame");
        Sencly.part("servo_motor");
        Sencly.part("relay_board");
        Sencly.part("alloy_steel");
        Sencly.part("silicon_boule");
        Sencly.part("photoresist");
        Sencly.part("sealed_frame");
        Sencly.part("focus_lens");
        Sencly.part("logic_die");
        Sencly.part("flight_computer");
        Sencly.part("vector_motor");
        Sencly.part("titanium_frame");
        Sencly.part("maglev_motor");
        Sencly.part("photonic_core");
        Sencly.part("warp_drive");
        Sencly.part("superconducting_ring");
        Sencly.part("quantum_core");
        Sencly.part("stellar_alloy");
        Sencly.part("stellar_frame");
        Sencly.part("photon_film");
        Sencly.ITEMS.registerItem("induction_furnace", p -> ItemHints.block(INDUCTION_FURNACE.get(), p, "induction_furnace"));
        Sencly.ITEMS.registerItem("lithography_array", p -> ItemHints.block(LITHOGRAPHY_ARRAY.get(), p, "lithography_array"));
        Sencly.ITEMS.registerItem("orbital_line", p -> ItemHints.block(ORBITAL_LINE.get(), p, "orbital_line"));
        Sencly.ITEMS.registerItem("induction_coil", p -> ItemHints.block(INDUCTION_COIL.get(), p, "induction_coil"));
        Sencly.ITEMS.registerItem("phase_coil", p -> ItemHints.block(PHASE_COIL.get(), p, "phase_coil"));
        Sencly.ITEMS.registerItem("clean_filter", p -> ItemHints.block(CLEAN_FILTER.get(), p, "clean_filter"));
        Sencly.ITEMS.registerItem("focus_array", p -> ItemHints.block(FOCUS_ARRAY.get(), p, "focus_array"));
        Sencly.ITEMS.registerItem("line_rail", p -> ItemHints.block(LINE_RAIL.get(), p, "line_rail"));
        Sencly.ITEMS.registerItem("line_arm", p -> ItemHints.block(LINE_ARM.get(), p, "line_arm"));
        Sencly.ITEMS.registerItem("ejector_rail", p -> ItemHints.block(EJECTOR_RAIL.get(), p, "ejector_rail"));
        Sencly.ITEMS.registerItem("receiver_mirror", p -> ItemHints.block(RECEIVER_MIRROR.get(), p, "receiver_mirror"));
        Sencly.ITEMS.registerItem("silo_brace", p -> ItemHints.block(SILO_BRACE.get(), p, "silo_brace"));
        Sencly.ITEMS.registerItem("clean_casing", p -> ItemHints.block(CLEAN_CASING.get(), p, "clean_casing"));
    }

    static final class Controller extends Block implements EntityBlock {
        final MultiblockBlueprint blueprint;
        Controller(Properties properties, MultiblockBlueprint blueprint) {
            super(properties);
            this.blueprint = blueprint;
            registerDefaultState(defaultBlockState().setValue(WorkshopVisual.WORKING, false)
                .setValue(WorkshopVisual.FORMED,false).setValue(WorkshopVisual.SIGNAL,0).setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            b.add(WorkshopVisual.WORKING,WorkshopVisual.FORMED,BlockStateProperties.HORIZONTAL_FACING,WorkshopVisual.SIGNAL);
        }
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c){
            return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,c.getHorizontalDirection().getOpposite());
        }
        @Override public Fabricator newBlockEntity(BlockPos p, BlockState state) { return new Fabricator(p,state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState state, BlockEntityType<T> t) {
            return l.isClientSide || t != TYPE.get() ? null : (w,p,s,be) -> ((Fabricator) be).tick((ServerLevel)w);
        }
        @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState next, boolean moving) {
            if (!l.isClientSide && !next.is(this)) Containers.dropContentsOnDestroy(s,next,l,p);
            super.onRemove(s,l,p,next,moving);
        }
        @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack) {
            super.setPlacedBy(level,pos,state,placer,stack);
            if (placer instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof Fabricator be) be.placed(p);
        }
        private void open(Level world,BlockPos pos,Player player) {
            if (!(player instanceof ServerPlayer p) || p.isSpectator() || !(world instanceof ServerLevel server)
                    || !(world.getBlockEntity(pos) instanceof Fabricator be)) return;
            if(!p.mayBuild()||!server.mayInteract(p,pos))return;
            be.bindIfNeeded(p);
            if(!be.stillValid(p)){p.displayClientMessage(net.minecraft.network.chat.Component.translatable("build.sencly.claim"),true);return;}
            if (!be.refreshNow(server).formed() && be.isEmpty()) {
                MultiblockBlocks.ProjectorItem.inspect(server,p,pos,be);
            } else p.openMenu(be);
        }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level l,BlockPos pos,
                Player p,InteractionHand hand,BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            open(l,pos,p);
            return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level l,BlockPos pos,Player p,BlockHitResult hit) {
            open(l,pos,p);
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }
}
