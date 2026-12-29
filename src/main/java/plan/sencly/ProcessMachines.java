package plan.sencly;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.registries.*;
import plan.sencly.multiblock.*;
import plan.sencly.research.*;

final class ProcessMachines {
    private ProcessMachines(){}
    static final List<String> NAMES=List.of(
        "chemical_reactor","wash_plant","fractionator","reaction_plant","blast_stack","processing_array",
        "mining_field","shipyard","fusion_station","mineral_separator","electrolyzer","sequencer",
        "servo_press","vacuum_furnace","oil_derrick","equipment_bench");
    static final List<String> DEVICES=java.util.stream.Stream.concat(NAMES.stream(),
        ProcessSeries.ALL.stream().map(ProcessSeries.Model::id)).toList();
    static final Map<String,DeferredBlock<Controller>> BLOCKS=new LinkedHashMap<>();
    static{
        for(var name:DEVICES){
            var machine=Industry.BLOCKS.registerBlock(name,p->new Controller(p,name),
                BlockBehaviour.Properties.of().strength(4,9).sound(SoundType.METAL).requiresCorrectToolForDrops()
                    .pushReaction(PushReaction.BLOCK).lightLevel(s->s.getValue(WorkshopVisual.WORKING)?10:1));
            BLOCKS.put(name,machine);
            Sencly.ITEMS.registerItem(name,p->ItemHints.block(machine.get(),p,name));
        }
    }
    // Keep the serialized type of existing reactors. Old slot numbers are converted by ProcessPlant.loadAdditional.
    static final Supplier<BlockEntityType<ProcessPlant>> TYPE=Industry.TYPES.register("chemical_reactor",
        ()->BlockEntityType.Builder.of(ProcessMachines::create,BLOCKS.values().stream().map(DeferredBlock::get)
            .toArray(Block[]::new)).build(null));
    private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,"sencly");
    static final Supplier<MenuType<PlantMenu>> MENU=MENUS.register("plant",
        ()->new MenuType<>(PlantMenu::new,FeatureFlags.DEFAULT_FLAGS));

    private static ProcessPlant create(BlockPos pos,BlockState state){
        var machine=(Controller)state.getBlock();
        return machine.design==null?new ProcessPlant(pos,state):new ProcessPlant.Structure(pos,state);
    }
    static void register(IEventBus mod){
        MENUS.register(mod);
        mod.addListener(OrderSelection::register);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.OnDatapackSyncEvent e)->{
            if(e.getPlayer()==null){ProcessPlant.invalidateRecipes();Fabricator.invalidateRecipes();}
        });
        mod.addListener((RegisterCapabilitiesEvent e)->{
            e.registerBlockEntity(Capabilities.ItemHandler.BLOCK,TYPE.get(),(be,side)->be.direct()?be.itemsPort:null);
            e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,TYPE.get(),(be,side)->be.direct()?be:null);
            e.registerBlockEntity(Capabilities.FluidHandler.BLOCK,TYPE.get(),(be,side)->be.direct()?be.port(side):null);
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e)->{
            if(e.getState().getBlock() instanceof Controller&&e.getLevel().getBlockEntity(e.getPos()) instanceof ProcessPlant plant
                    &&(!plant.fluids.empty()||plant.generating())){
                e.setCanceled(true);
                e.getPlayer().displayClientMessage(Component.translatable(plant.generating()?"plant.sencly.finish":"plant.sencly.drain"),true);
            }
        });
    }

    static final class Controller extends Block implements EntityBlock {
        static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
        final MultiblockBlueprint design;
        final String name;
        Controller(Properties props,String id){
            super(props);name=id;design=MultiblockBlueprint.byId("sencly:"+id);
            registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(WorkshopVisual.WORKING,false)
                .setValue(WorkshopVisual.FORMED,false).setValue(WorkshopVisual.SIGNAL,0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
            b.add(FACING,WorkshopVisual.WORKING,WorkshopVisual.FORMED,WorkshopVisual.SIGNAL);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){
            return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());
        }
        @Override public ProcessPlant newBlockEntity(BlockPos pos,BlockState state){return create(pos,state);}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world,BlockState state,BlockEntityType<T> type){
            return !world.isClientSide&&type==TYPE.get()?(w,p,s,be)->((ProcessPlant)be).tick((ServerLevel)w):null;
        }
        @Override protected void onRemove(BlockState s,Level l,BlockPos p,BlockState next,boolean moving){
            if(!l.isClientSide&&!next.is(this))Containers.dropContentsOnDestroy(s,next,l,p);
            super.onRemove(s,l,p,next,moving);
        }
        @Override public void setPlacedBy(Level w,BlockPos p,BlockState s,LivingEntity owner,ItemStack stack){
            if(owner instanceof ServerPlayer sp&&w.getBlockEntity(p) instanceof ProcessPlant plant)plant.claim(sp);
        }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState s,Level l,BlockPos pos,Player player,
                InteractionHand hand,BlockHitResult hit){
            if(stack.isEmpty()||FluidUtil.getFluidHandler(stack.copyWithCount(1)).isEmpty())
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if(player instanceof ServerPlayer p&&l.getBlockEntity(pos) instanceof ProcessPlant plant&&plant.claim(p))
                plant.transfer(p,hand,stack);
            return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level world,BlockPos pos,Player p,BlockHitResult hit){
            if(p instanceof ServerPlayer player&&world.getBlockEntity(pos) instanceof ProcessPlant plant){
                if(plant.claim(player)){
                    if(plant instanceof ProcessPlant.Structure multi&&!multi.checkAndUpdate(player.serverLevel()).formed()
                            &&plant.fluids.empty())MultiblockBlocks.ProjectorItem.inspect(player.serverLevel(),player,pos,multi);
                    else player.openMenu(plant);
                }else player.displayClientMessage(Component.translatable("build.sencly.claim"),true);
            }
            return InteractionResult.sidedSuccess(world.isClientSide);
        }
    }
}
