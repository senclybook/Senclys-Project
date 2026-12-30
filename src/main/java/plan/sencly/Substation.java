package plan.sencly;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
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
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.registries.*;
import plan.sencly.multiblock.*;
import plan.sencly.research.*;

final class Substation {
    static final DeferredBlock<Plant> TRANSFORMER=plant("transformer",0),
        TURBINE=plant("gas_turbine",2_400), CYCLE=plant("combined_cycle",9_600),
        STAR=plant("stellar_generator",48_000);
    static final Supplier<BlockEntityType<Unit>> TYPE=Industry.TYPES.register("substation",()->
        BlockEntityType.Builder.of(Substation::createUnit,TRANSFORMER.get(),TURBINE.get(),CYCLE.get(),STAR.get()).build(null));

    private static Unit createUnit(BlockPos pos,BlockState state){
        return state.is(STAR.get())?new StarUnit(pos,state):new Unit(pos,state);
    }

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
            return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,
                generation==48_000?ctx.getHorizontalDirection().getOpposite():ctx.getHorizontalDirection());
        }
        @Override public void setPlacedBy(Level l,BlockPos p,BlockState state,LivingEntity owner,ItemStack stack) {
            if(owner instanceof ServerPlayer sp && l.getBlockEntity(p) instanceof Unit u)u.claim(sp);
        }
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return createUnit(pos,state);}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState state,BlockEntityType<T> type){
            return !l.isClientSide && type==TYPE.get()?(w,p,s,b)->((Unit)b).tick((ServerLevel)w):null;
        }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState state,Level l,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){
            if(stack.is(MultiblockBlocks.PROJECTOR.get()))return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if(generation==0||Unit.burnTime(stack,generation,false)==0)return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if(player instanceof ServerPlayer p && l.getBlockEntity(pos) instanceof Unit unit&&unit.claim(p)) {
                int used=stack.getCount()-unit.fuel.insertItem(0,stack.copy(),false).getCount();
                if(!p.isCreative())stack.shrink(used);
                unit.show(p);
            }
            return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level l,BlockPos pos,Player player,BlockHitResult hit) {
            if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if(player instanceof ServerPlayer p && l.getBlockEntity(pos) instanceof Unit unit){
                if(unit.transformer() && p.isShiftKeyDown() && unit.claim(p)) {
                    unit.mode=(unit.mode+1)%6;
                    unit.setChanged();
                    GridRouter.invalidate(p.serverLevel(),pos);
                } else if(unit instanceof StarUnit star && p.isShiftKeyDown() && unit.claim(p)) {
                    MultiblockBlocks.ProjectorItem.inspect(p.serverLevel(),p,pos,star);
                    return InteractionResult.sidedSuccess(l.isClientSide);
                }
                unit.show(p);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moved){
            super.onPlace(state,level,pos,old,moved);
            if(generation==0&&level instanceof ServerLevel server&&!old.is(this))GridRouter.invalidate(server,pos);
        }
        @Override protected void onRemove(BlockState old,Level l,BlockPos pos,BlockState next,boolean moved){
            if(generation==0&&l instanceof ServerLevel server&&!old.is(next.getBlock()))GridRouter.invalidate(server,pos);
            if(!l.isClientSide && !old.is(next.getBlock())&&l.getBlockEntity(pos) instanceof Unit u){
                var left=u.fuel.extractItem(0,64,false);
                if(!left.isEmpty())popResource(l,pos,left);
            }
            super.onRemove(old,l,pos,next,moved);
        }
    }

    static class Unit extends BlockEntity implements IEnergyStorage {
        private static final int CAP=1_280_000;
        final int generation;
        int energy,burn,mode,received,sent,remainder,lastSent;
        private long tick=Long.MIN_VALUE;
        UUID team;
        boolean dispatch;
        final ItemStackHandler fuel=new ItemStackHandler(1){
            @Override public boolean isItemValid(int slot,ItemStack stack){return !transformer() && burnTime(stack,generation,false)>0;}
            @Override protected void onContentsChanged(int slot){setChanged();}
        };
        Unit(BlockPos pos,BlockState state){
            super(TYPE.get(),pos,state);generation=((Plant)state.getBlock()).generation;
        }
        static int burnTime(ItemStack s,int generation){return burnTime(s,generation,false);}
        static int burnTime(ItemStack s,int generation,boolean reactor){
            if(s.isEmpty()||generation==0)return 0;
            if(generation==48000)return s.is(ProductionParts.item("antimatter_fuel_rod"))?(reactor?1800:1200):0;
            return switch(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()){
                case "sencly:refined_fuel"->100;
                case "sencly:fuel_pellet"->260;
                default->0;
            };
        }
        boolean claim(ServerPlayer p){
            if(!MultiblockHost.editAllowed(p,worldPosition))return false;
            UUID key=Research.teamId(p);
            if(key==null)return false;
            if(team==null){team=key;setChanged();}
            return team.equals(key);
        }
        void show(ServerPlayer player){
            MutableComponent msg = transformer()
                ? Component.translatable("grid.sencly.transformer",GridPhysics.voltage(inputTier()),GridPhysics.voltage(outputTier()),lastSent,Words.tr("dir."+out().getName()))
                : Component.translatable("grid.sencly.generation",effectiveGeneration(),lastSent,energy,fuel.getStackInSlot(0).getCount());
            if(transformer()){
                int grade=protocol(player.serverLevel());
                msg.append(" · ").append(grade>0?Component.translatable("grid.sencly.diag.link",grade):
                    Component.translatable("grid.sencly.diag.no_link"));
            }
            player.displayClientMessage(appendLockNotice(player, msg), true);
        }
        protected MutableComponent appendLockNotice(ServerPlayer player, MutableComponent msg){
            String blockId = BuiltInRegistries.BLOCK.getKey(getBlockState().getBlock()).toString();
            if(!ProcessAccess.allowed(player.serverLevel(),team,blockId,"")){
                String gate = ProcessAccess.minimum(blockId);
                msg = msg.append(" · ").append(gate.isEmpty()
                    ? Component.translatable("plant.sencly.state.locked")
                    : Component.translatable("message.sencly.gate", Component.translatable("research.sencly."+gate)));
            }
            return msg;
        }
        void writeJade(CompoundTag info){
            info.putBoolean("Transformer",transformer());
            if(transformer()){
                info.putInt("InV",GridPhysics.voltage(inputTier()));
                info.putInt("OutV",GridPhysics.voltage(outputTier()));
                info.putInt("Sent",lastSent);
                info.putString("Face",out().getName());
            }else{
                info.putInt("Gen",effectiveGeneration());
                info.putInt("Sent",lastSent);
                info.putInt("FE",energy);
                info.putInt("Cap",capacity());
                info.putInt("Fuel",fuel.getStackInSlot(0).getCount());
                info.putInt("Burn",burn);
                info.putBoolean("Star",generation==48000);
                info.putBoolean("Formed",reactorFormed());
            }
        }
        boolean transformer(){return generation==0;}
        Direction out(){return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);}
        int inputTier(){return transformer()?mode/2+mode%2:-1;}
        int outputTier(){return transformer()?mode/2+1-mode%2:((Plant)getBlockState().getBlock()).band();}
        /** Protocol level follows the owner's unlocked distribution equipment, independently of the ratio dial. */
        int protocol(ServerLevel world){
            if(!transformer()||isRemoved()||team==null)return 0;
            var back=worldPosition.relative(out().getOpposite());
            var front=worldPosition.relative(out());
            if(!world.hasChunkAt(back)||!world.hasChunkAt(front)
                    ||!(world.getBlockState(front).getBlock() instanceof PowerGrid.Cable output))return 0;
            int input;
            if(world.getBlockState(back).getBlock() instanceof PowerGrid.Cable wire)input=wire.tier;
            else {
                var feeder=world.getBlockEntity(back);
                if(feeder instanceof Unit other&&other.transformer()&&other.out()!=out())return 0;
                input=GridRouter.outputTier(feeder);
            }
            if(!Research.isTeamUnlocked(world,team,"grid_engineering"))return 0;
            int tech=Research.isTeamUnlocked(world,team,"gravity_matrix")?3:
                Research.isTeamUnlocked(world,team,"planetary_logistics")?2:1;
            return GridProtocol.link(inputTier(),outputTier(),input,output.tier,tech);
        }
        int effectiveGeneration(){return generation;}
        private int boost(){
            return transformer()&&level instanceof ServerLevel w&&w.getServer().isSameThread()?protocol(w):0;
        }
        int capacity(){return GridPhysics.scaled(CAP,boost());}
        int maxExport(){return GridPhysics.scaled(GridPhysics.rating(outputTier()),boost());}
        boolean reactorFormed(){return false;}
        private void refresh(){
            if(level!=null&&tick!=level.getGameTime()){tick=level.getGameTime();sent=received=0;}
        }
        void tick(ServerLevel server) {
            if(dispatch||isRemoved())return;
            if(!ProcessAccess.allowed(server,team,BuiltInRegistries.BLOCK.getKey(getBlockState().getBlock()).toString(),"")){
                lastSent=0;
                WorkshopVisual.set(server,worldPosition,false);return;
            }
            refresh();
            int gen=effectiveGeneration();
            int cap=capacity();
            boolean producing=false;
            if(!transformer()&&energy<=cap-gen&&!server.hasNeighborSignal(worldPosition)){
                if(burn==0) {
                    ItemStack stack=fuel.getStackInSlot(0);
                    burn=burnTime(stack,generation,reactorFormed());
                    if(burn>0){
                        Item consumed=stack.getItem();
                        fuel.extractItem(0,1,false);
                        FactoryTelemetry.consumed(server,team,consumed,1);
                    }
                }
                if(burn>0){
                    energy+=gen;burn--;producing=true;
                    if(this instanceof StarUnit star && star.formed){
                        star.reactorFE+=gen;
                        star.coreRunning=true;
                    }
                    FactoryTelemetry.power(server,team,gen,0);
                    setChanged();
                }
            }
            int available=Math.min(energy,maxExport()-sent);
            if(available>0)exportPower(server,available);
            lastSent=sent;
            WorkshopVisual.set(server,worldPosition,producing||lastSent>0);
        }
        final int push(ServerLevel server,BlockPos source,int offer){
            if(dispatch||offer<=0)return 0;
            dispatch=true;
            try{return Math.clamp(PowerGrid.distribute(server,source,offer),0,offer);}
            finally{dispatch=false;}
        }
        void exportPower(ServerLevel server,int available){
            int amount=push(server,worldPosition,available);
            if(amount>0)debit(server,amount);
        }
        // All output paths settle here. Only the display needs the cumulative tick total.
        private void debit(ServerLevel server,int amount){
            energy-=amount;sent+=amount;lastSent=sent;setChanged();
            Research.record(server,team,transformer()?"transformed":generation==2400?"gas_power":generation==9600?"cycle_power":"star_power");
            if(!transformer())FactoryTelemetry.power(server,team,0,amount);
            if(this instanceof StarUnit star)star.delivered(server,amount);
        }
        @Override public int receiveEnergy(int max,boolean simulate){
            if(!canReceive()||max<=0)return 0;
            refresh();
            int take=Math.min(Math.min(GridPhysics.rating(inputTier())-received,capacity()-energy),max);
            if(take<=0)return 0;
            if(!simulate){
                int work=take*GridPhysics.EFFICIENCY+remainder;
                energy+=work/GridPhysics.UNIT;remainder=work%GridPhysics.UNIT;
                received+=take;setChanged();
            }
            return take;
        }
        @Override public int extractEnergy(int max,boolean simulate){
            if(!canExtract()||max<=0||!(level instanceof ServerLevel server))return 0;
            refresh();
            int take=Math.min(Math.min(maxExport()-sent,energy),max);
            if(take>0&&!simulate)debit(server,take);
            return Math.max(0,take);
        }
        @Override public boolean canReceive(){return transformer() && !isRemoved() && !dispatch;}
        @Override public boolean canExtract(){return !transformer() && !isRemoved() && !dispatch;}
        @Override public int getEnergyStored(){return energy;}
        @Override public int getMaxEnergyStored(){return Math.max(energy,capacity());}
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
            // Chunks can restore the station before its wires. Retain surplus FE but do not refill it.
            energy=Math.clamp(tag.getInt("FE"),0,transformer()?GridPhysics.scaled(CAP,3):capacity());
            burn=Math.clamp(tag.getInt("Burn"),0,generation==48000?1800:260);
            mode=Math.clamp(tag.getInt("Mode"),0,5);remainder=Math.clamp(tag.getInt("Residue"),0,9999);
        }
    }

    /**
     * Artificial Star Reactor controller (sencly:stellar_generator).
     * Operates standalone at 48,000 FE/t for backward compatibility, and overclocks to 192,000 FE/t
     * with 1.5x fuel efficiency, 4x 64k FE/t generator buses, and a live 3D miniature star core
     * once the 9x9x9 MultiblockBlueprint.ARTIFICIAL_STAR containment sphere is formed.
     */
    static final class StarUnit extends Unit implements MultiblockHost {
        private int coolingLoops; // Derived on validation only. Never persisted as an installed upgrade.
        private static final int REACTOR_CAP = 4_000_000;
        private static final int REACTOR_EXPORT = 256_000;
        boolean formed;
        boolean clientActive;
        private boolean coreRunning;
        // Portion of the shared buffer generated in reactor mode. Drain this portion first.
        private int reactorFE;
        MultiblockBlueprint.Facing front = MultiblockBlueprint.Facing.NORTH;
        private long nextCheck = Long.MIN_VALUE;

        StarUnit(BlockPos pos, BlockState state) {
            super(pos, state);
            front = MultiblockVisual.front(state);
        }

        private final IItemHandler fuelInsertOnly = new IItemHandler() {
            @Override public int getSlots() { return fuel.getSlots(); }
            @Override public ItemStack getStackInSlot(int slot) { return fuel.getStackInSlot(slot); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return fuel.insertItem(slot, stack, simulate); }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
            @Override public int getSlotLimit(int slot) { return fuel.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return fuel.isItemValid(slot, stack); }
        };

        @Override public UUID factoryTeam() { return team; }
        @Override public MultiblockBlueprint blueprint() { return MultiblockBlueprint.ARTIFICIAL_STAR; }
        @Override public MultiblockBlueprint.Facing preferredFacing() { return front; }
        @Override public IItemHandler multiblockItems() { return formed && !isRemoved() ? fuelInsertOnly : null; }
        @Override public int receiveMultiblockEnergy(int maxReceive, boolean simulate) { return 0; }
        @Override public boolean isEnergyProducer() { return true; }
        @Override public int extractMultiblockEnergy(int maxExtract, boolean simulate) { return extractEnergy(maxExtract, simulate); }
        @Override boolean reactorFormed() { return formed; }
        @Override int effectiveGeneration() { return formed ? StarCooling.generation(coolingLoops) : generation; }
        @Override int capacity() { return formed ? REACTOR_CAP : super.capacity(); }
        @Override int maxExport() { return formed ? REACTOR_EXPORT : super.maxExport(); }

        private void delivered(ServerLevel server,int amount){
            if(reactorFE<=0)return;
            reactorFE=Math.max(0,reactorFE-amount);
            if(!formed||team==null||Research.hasEvent(server,team,"star_reactor"))return;
            // The periodic scan can still show a broken reactor as formed. Recheck for first credit.
            if(server.hasChunksAt(worldPosition.offset(-9,-4,-9),worldPosition.offset(9,10,9))
                    &&checkAndUpdate(server).formed())Research.record(server,team,"star_reactor");
        }

        @Override public MultiblockBlueprint.CheckResult checkAndUpdate(ServerLevel world) {
            if (!world.hasChunksAt(worldPosition.offset(-9, -4, -9), worldPosition.offset(9, 10, 9))) {
                coolingLoops = 0;
                nextCheck = world.getGameTime() + 20;
                return new MultiblockBlueprint.CheckResult(formed, front, 1, java.util.List.of(), java.util.List.of(), java.util.List.of());
            }
            boolean wasFormed = formed;
            var res = MultiblockHost.validateAndBind(world, worldPosition, MultiblockBlueprint.ARTIFICIAL_STAR, front);
            boolean changed = formed != res.formed() || front != res.facing();
            formed = res.formed();
            if (!formed) {
                reactorFE = 0;
                coreRunning = false;
            }
            front = res.facing();
            coolingLoops = formed ? StarCooling.count(MultiblockHost.toPos(worldPosition), front,
                pos -> MultiblockHost.blockIdAt(world, MultiblockHost.toBlockPos(pos))) : 0;
            nextCheck = world.getGameTime() + (formed ? 80 : 25);
            if (!wasFormed && formed) {
                var center = MultiblockHost.toBlockPos(front.toWorld(MultiblockHost.toPos(worldPosition), 0, 3, 4));
                world.playSound(null, center, net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.15f);
            }
            if (changed) {
                setChanged();
                world.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
            return res;
        }

        @Override void tick(ServerLevel server) {
            if (dispatch || isRemoved()) return;
            if (server.getGameTime() >= nextCheck) checkAndUpdate(server);
            boolean beforeActive = coreRunning;
            coreRunning = false;
            super.tick(server);
            if (formed && coreRunning) {
                var center = MultiblockHost.toBlockPos(front.toWorld(MultiblockHost.toPos(worldPosition), 0, 3, 4));
                UtilityFeedback.starReactor(server, worldPosition, center);
                if (server.getGameTime() % 6 == 0) {
                    server.sendParticles(ParticleTypes.END_ROD, center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5,
                        4, 0.55, 0.55, 0.55, 0.02);
                    server.sendParticles(ParticleTypes.FLAME, center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5,
                        3, 0.35, 0.35, 0.35, 0.015);
                }
            }
            if (beforeActive != coreRunning && formed) {
                server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
        }

        @Override void exportPower(ServerLevel server, int available) {
            if (formed) {
                for (BlockPos hatch : MultiblockHost.boundEnergyHatches(this)) {
                    if (available <= 0) break;
                    if (!server.hasChunkAt(hatch) || !(server.getBlockEntity(hatch) instanceof
                            MultiblockBlocks.EnergyHatchBE port)) continue;
                    // Share each bus's per-tick allowance with external consumers.
                    int used = push(server, hatch, port.extractEnergy(available, true));
                    if (used > 0) available -= port.extractEnergy(used, false);
                }
            }
            if (available > 0) super.exportPower(server, Math.min(available, GridPhysics.rating(3)));
        }

        @Override void show(ServerPlayer player) {
            if (formed) {
                player.displayClientMessage(appendLockNotice(player, Component.translatable("grid.sencly.star_reactor",
                    effectiveGeneration(), lastSent, energy, fuel.getStackInSlot(0).getCount())), true);
            } else {
                super.show(player);
            }
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider p) {
            super.saveAdditional(tag, p);
            tag.putBoolean("Formed", formed);
            if (reactorFE > 0) tag.putInt("ReactorFE", reactorFE);
            tag.putString("Front", front.name());
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider p) {
            coolingLoops = 0;
            nextCheck = Long.MIN_VALUE;
            coreRunning = false;
            formed = tag.getBoolean("Formed");
            try { front = MultiblockBlueprint.Facing.valueOf(tag.getString("Front")); }
            catch (IllegalArgumentException ignored) {}
            super.loadAdditional(tag, p);
            reactorFE = formed ? Math.clamp(tag.getInt("ReactorFE"), 0, energy) : 0;
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider p) {
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("Formed", formed);
            boolean client = level != null && level.isClientSide;
            tag.putBoolean("Active", formed && (client ? clientActive : coreRunning));
            if (client) tag.putBoolean("CoreGenerating", formed && clientActive);
            tag.putString("Front", front.name());
            return tag;
        }

        @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider p) {
            formed = tag.getBoolean("Formed");
            clientActive = tag.getBoolean("Active");
            try { front = MultiblockBlueprint.Facing.valueOf(tag.getString("Front")); }
            catch (IllegalArgumentException ignored) {}
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }

        @Override public void onDataPacket(net.minecraft.network.Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider lookup) {
            handleUpdateTag(pkt.getTag(), lookup);
        }
    }
}
