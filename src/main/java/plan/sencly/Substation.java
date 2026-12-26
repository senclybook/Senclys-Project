package plan.sencly;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.registries.*;
import plan.sencly.research.*;

final class Substation {
    static final DeferredBlock<Plant> TRANSFORMER=plant("transformer",0),
        TURBINE=plant("gas_turbine",2_400), CYCLE=plant("combined_cycle",9_600),
        STAR=plant("stellar_generator",48_000);
    static final Supplier<BlockEntityType<Unit>> TYPE=Industry.TYPES.register("substation",()->
        BlockEntityType.Builder.of(Unit::new,TRANSFORMER.get(),TURBINE.get(),CYCLE.get(),STAR.get()).build(null));

    static DeferredBlock<Plant> plant(String id,int generation) {
        var value=Industry.BLOCKS.registerBlock(id,p->new Plant(p,generation),
            BlockBehaviour.Properties.of().strength(3,6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
        Sencly.ITEMS.registerItem(id,p->ItemHints.block(value.get(),p,id));
        return value;
    }
    static void register(IEventBus bus) {
        GridPanel.register();
        GridConsole.register(bus);
        bus.addListener((RegisterCapabilitiesEvent e)->{
            e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,TYPE.get(),(u,face)->
                !u.transformer()||face==u.out().getOpposite()?u:null);
            e.registerBlockEntity(Capabilities.ItemHandler.BLOCK,TYPE.get(),(u,face)->u.transformer()?null:u.fuel);
        });
    }
    static final class Plant extends Block implements EntityBlock {
        final int generation;
        int band(){return generation==2400?1:generation==9600?2:3;}
        Plant(Properties p,int generation) {
            super(p);
            this.generation=generation;
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH)
                .setValue(WorkshopVisual.WORKING,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
            b.add(BlockStateProperties.HORIZONTAL_FACING,WorkshopVisual.WORKING);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
            return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,ctx.getHorizontalDirection());
        }
        @Override public void setPlacedBy(Level l,BlockPos p,BlockState state,LivingEntity owner,ItemStack stack) {
            if(owner instanceof ServerPlayer sp && l.getBlockEntity(p) instanceof Unit u)u.claim(sp);
        }
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new Unit(pos,state);}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState state,BlockEntityType<T> type){
            return !l.isClientSide && type==TYPE.get()?(w,p,s,b)->((Unit)b).tick((ServerLevel)w):null;
        }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level l,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){
            if(generation==0||Unit.burnTime(stack,generation)==0)return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if(player instanceof ServerPlayer p && l.getBlockEntity(pos) instanceof Unit unit&&unit.claim(p)) {
                int used=stack.getCount()-unit.fuel.insertItem(0,stack.copy(),false).getCount();
                if(!p.isCreative())stack.shrink(used);
                unit.show(p);
            }
            return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level l,BlockPos pos,Player player,BlockHitResult hit) {
            if(player instanceof ServerPlayer p && l.getBlockEntity(pos) instanceof Unit unit){
                if(unit.transformer() && p.isShiftKeyDown() && unit.claim(p)) {
                    unit.mode=(unit.mode+1)%6;
                    unit.setChanged();
                    GridRouter.invalidate(p.serverLevel(),pos);
                }
                unit.show(p);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected void onRemove(BlockState old,Level l,BlockPos pos,BlockState next,boolean moved){
            if(!l.isClientSide && !old.is(next.getBlock())&&l.getBlockEntity(pos) instanceof Unit u){
                var left=u.fuel.extractItem(0,64,false);
                if(!left.isEmpty())popResource(l,pos,left);
            }
            super.onRemove(old,l,pos,next,moved);
        }
    }

    static final class Unit extends BlockEntity implements IEnergyStorage {
        private static final int CAP=1_280_000;
        private final int generation;
        private int energy,burn,mode,received,sent,remainder,lastSent;
        private long tick=Long.MIN_VALUE;
        private UUID team;
        private boolean dispatch;
        final ItemStackHandler fuel=new ItemStackHandler(1){
            @Override public boolean isItemValid(int slot,ItemStack stack){return !transformer() && burnTime(stack,generation)>0;}
            @Override protected void onContentsChanged(int slot){setChanged();}
        };
        Unit(BlockPos pos,BlockState state){
            super(TYPE.get(),pos,state);generation=((Plant)state.getBlock()).generation;
        }
        static int burnTime(ItemStack s,int generation){
            if(s.isEmpty()||generation==0)return 0;
            if(generation==48000)return s.is(ProductionParts.item("antimatter_fuel_rod"))?1200:0;
            return switch(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()){
                case "sencly:refined_fuel"->100;
                
                case "sencly:fuel_pellet"->260;
                default->0;
            };
        }
        private boolean claim(ServerPlayer p){
            if(!plan.sencly.multiblock.MultiblockHost.editAllowed(p,worldPosition))return false;
            UUID key=Research.teamId(p);
            if(key==null)return false;
            if(team==null){team=key;setChanged();}
            return team.equals(key);
        }
        private void show(ServerPlayer player){
            player.displayClientMessage(transformer()?
                Component.translatable("grid.sencly.transformer",GridPhysics.voltage(inputTier()),GridPhysics.voltage(outputTier()),lastSent,out().getName()):
                Component.translatable("grid.sencly.generation",generation,lastSent,energy,fuel.getStackInSlot(0).getCount()),true);
        }
        boolean transformer(){return generation==0;}
        Direction out(){return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);}
        int inputTier(){return transformer()?mode/2+mode%2:-1;}
        int outputTier(){return transformer()?mode/2+1-mode%2:((Plant)getBlockState().getBlock()).band();}
        private void refresh(){
            if(level!=null&&tick!=level.getGameTime()){tick=level.getGameTime();sent=received=0;}
        }
        void tick(ServerLevel server) {
            if(!ProcessAccess.allowed(server,team,BuiltInRegistries.BLOCK.getKey(getBlockState().getBlock()).toString(),"")){
                WorkshopVisual.set(server,worldPosition,false);return;
            }
            refresh();
            boolean producing=false;
            if(!transformer()&&energy<=CAP-generation&&!server.hasNeighborSignal(worldPosition)){
                if(burn==0) {
                    burn=burnTime(fuel.getStackInSlot(0),generation);
                    if(burn>0)fuel.extractItem(0,1,false);
                }
                if(burn>0){energy+=generation;burn--;producing=true;setChanged();}
            }
            int available=Math.min(energy,GridPhysics.rating(outputTier())-sent);
            lastSent=0;
            if(available>0){
                dispatch=true;
                try{ lastSent=PowerGrid.distribute(server,worldPosition,available); }
                finally{dispatch=false;}
                if(lastSent>0){
                    sent+=lastSent;energy-=lastSent;setChanged();
                    Research.record(server,team,transformer()?"transformed":generation==2400?"gas_power":generation==9600?"cycle_power":"star_power");
                }
            }
            WorkshopVisual.set(server,worldPosition,producing||lastSent>0);
        }
        @Override public int receiveEnergy(int max,boolean simulate){
            if(!canReceive()||max<=0)return 0;
            refresh();
            int take=Math.min(Math.min(GridPhysics.rating(inputTier())-received,CAP-energy),max);
            if(take<=0)return 0;
            if(!simulate){
                int work=take*GridPhysics.EFFICIENCY+remainder;
                energy+=work/GridPhysics.UNIT;remainder=work%GridPhysics.UNIT;
                received+=take;setChanged();
            }
            return take;
        }
        @Override public int extractEnergy(int max,boolean simulate){
            if(!canExtract()||max<=0)return 0;
            refresh();
            int take=Math.min(Math.min(GridPhysics.rating(outputTier())-sent,energy),max);
            if(take>0&&!simulate){sent+=take;energy-=take;setChanged();}
            return Math.max(0,take);
        }
        @Override public boolean canReceive(){return transformer() && !isRemoved() && !dispatch;}
        @Override public boolean canExtract(){return !transformer() && !isRemoved() && !dispatch;}
        @Override public int getEnergyStored(){return energy;}
        @Override public int getMaxEnergyStored(){return CAP;}
        @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider p){
            super.saveAdditional(tag,p);
            if(team!=null)tag.putUUID("team",team);
            tag.put("Fuel",fuel.serializeNBT(p));tag.putInt("Mode",mode);
            tag.putInt("FE",energy);tag.putInt("Burn",burn);tag.putInt("Residue",remainder);
        }
        @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider p){
            super.loadAdditional(tag,p);
            team=tag.hasUUID("team")?tag.getUUID("team"):null;
            if(tag.contains("Fuel"))fuel.deserializeNBT(p,tag.getCompound("Fuel"));
            energy=Math.clamp(tag.getInt("FE"),0,CAP);burn=Math.clamp(tag.getInt("Burn"),0,generation==48000?1200:260);
            mode=Math.clamp(tag.getInt("Mode"),0,5);remainder=Math.clamp(tag.getInt("Residue"),0,9999);
        }
    }
}
