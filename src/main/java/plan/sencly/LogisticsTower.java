package plan.sencly;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import plan.sencly.LogisticsMath.Mode;
import plan.sencly.LogisticsMath.Vehicle;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.multiblock.TierBenefits;

/** Tower inventories and physical interfaces. All flights are committed by FreightNetwork on the server thread. */
public final class LogisticsTower {
    private LogisticsTower(){}
    static final int CARGO_SLOTS=12,SLOT_DRONES=12,SLOT_VESSELS=13,SLOT_WARP=14,SLOT_FILTER=15,SIZE=16;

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

    private static final net.neoforged.neoforge.registries.DeferredRegister<MenuType<?>> MENUS=
        net.neoforged.neoforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.MENU,"sencly");
    static final Supplier<MenuType<TowerMenu>> MENU=MENUS.register("freight",
        ()->new MenuType<>(TowerMenu::new,net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS));

    static void register(IEventBus bus){
        MENUS.register(bus);
        bus.addListener(LogisticsTower::capabilities);
        FreightNet.register(bus);
        CourierEntity.register(bus);
        NeoForge.EVENT_BUS.addListener(LogisticsTower::registerCommands);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e)->FreightNetwork.post(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e)->{
            if(e.getState().getBlock() instanceof TowerBlock && e.getLevel().getBlockEntity(e.getPos()) instanceof TowerBE t
                    && !t.bays.empty()){
                e.setCanceled(true);
                e.getPlayer().displayClientMessage(Component.translatable("plant.sencly.drain"),true);
            }
        });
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
            FreightNet.notice(operator,"aim");
            return 0;
        }
        var key=Research.teamId(representative);
        if (key==null) {
            FreightNet.notice(operator,"sync");
            return 0;
        }
        if (!tower.rebindTeam(key)) {
            FreightNet.notice(operator,"same_team");
            return 0;
        }
        FreightNet.notice(operator,"bound",Research.teamName(representative));
        return 1;
    }

    private static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TYPE.get(), (be, side) -> be.port);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.FluidHandler.BLOCK,TYPE.get(),(be,side)->be.bays.direct);
    }

    static final class TowerBlock extends Block implements EntityBlock {
        static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
        final boolean interstellar;
        TowerBlock(Properties p, boolean interstellar) {
            super(p);
            this.interstellar = interstellar;
            registerDefaultState(defaultBlockState().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(WorkshopVisual.FORMED, false).setValue(WorkshopVisual.WORKING,false));
        }

        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING);
            b.add(WorkshopVisual.FORMED,WorkshopVisual.WORKING);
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
            if (!l.isClientSide && !next.is(this)){
                if(l.getBlockEntity(pos) instanceof TowerBE t)t.bays.dropExtra(l,pos);
                Containers.dropContentsOnDestroy(s, next, l, pos);
            }
            super.onRemove(s, l, pos, next, moving);
        }

        private void interact(Player player,Level world,BlockPos pos,ItemStack held,BlockHitResult hit){
            if(!(player instanceof ServerPlayer sp)||player.isSpectator()||!player.mayBuild()||
                !MultiblockHost.editAllowed(sp,pos)||!(world.getBlockEntity(pos) instanceof TowerBE be))return;
            if(be.team==null&&sp.isShiftKeyDown()&&held.isEmpty())be.claim(sp);
            if(be.team==null||!be.team.equals(Research.teamId(sp))){
                sp.displayClientMessage(Component.translatable(be.team==null?"freight.sencly.claim":"freight.sencly.foreign"),true);
                return;
            }
            if(!held.isEmpty()&&net.neoforged.neoforge.fluids.FluidUtil.getFluidHandler(held.copyWithCount(1)).isPresent()){
                var target=sp.isShiftKeyDown()||!be.online()?be.bays.rescue:be.bays.direct;
                if(!net.neoforged.neoforge.fluids.FluidUtil.interactWithFluidHandler(sp,InteractionHand.MAIN_HAND,target))
                    sp.displayClientMessage(Component.translatable("freight.sencly.sealed"),true);
                return;
            }
            if(!be.refreshNow(sp.serverLevel()).formed()){
                MultiblockBlocks.ProjectorItem.inspect(sp.serverLevel(),sp,pos,be);return;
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
        private UUID team;
        final FreightSlots bays=new FreightSlots(this);
        long dispatch=Long.MIN_VALUE;
        private long receivedTick=Long.MIN_VALUE;
        private int received;
        private FreightAddress portId;
        int oldReceipt;
        private void claim(ServerPlayer player){if(team==null)rebindTeam(Research.teamId(player));}
        boolean rebindTeam(UUID key){
            if(key==null||key.equals(team))return false;
            disconnect();
            team=key;getPersistentData().remove("PortSeal");portId=null;
            oldReceipt=0;
            bays.clearReceipts();
            for(var policy:bays.rules){policy.publicLane=false;policy.steadySupply=false;policy.remainder=0;}
            setChanged();return true;
        }
        void freshAddress(){
            bays.clearReceipts();
            getPersistentData().remove("PortSeal");portId=null;
        }
        FreightAddress address(){
            if(portId==null&&team!=null&&level instanceof ServerLevel)portId=FreightAddress.of(this,team);
            return portId;
        }
        boolean online(){
            return formed&&team!=null&&!isRemoved()&&level instanceof ServerLevel server
                &&server.hasChunkAt(worldPosition)&&server.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(worldPosition))
                &&server.getBlockEntity(worldPosition)==this;
        }
        boolean access(ServerPlayer player){
            return online()&&stillValid(player)&&team.equals(Research.teamId(player))&&player.mayBuild()
                &&!player.isSpectator()&&MultiblockHost.editAllowed(player,worldPosition);
        }
        void disconnect(){
            if(level instanceof ServerLevel server&&portId!=null)FreightNetwork.disconnect(server.getServer(),portId,this);
            if(level instanceof ServerLevel server&&!beltPorts.isEmpty()){
                BeltFlow.ports(server,this,beltPorts,List.of());beltPorts=List.of();
            }
            Arrays.fill(bays.outbound,0);
            marketDirty=true;
        }
        int energy,orbital;
        private int freightTier=1,freightCells;
        private List<BlockPos> beltPorts=List.of();
        int freightTier(){return freightTier;}
        int transferLimit(){return freightTier>=3?64:freightTier==2?32:8;}
        private boolean marketDirty=true;
        int wakeAtEnergy=Integer.MAX_VALUE;
        private int routeAccess=-1;
        private long lastBatch=Long.MIN_VALUE;
        private int departures;

        int dispatchCost(Vehicle vehicle,FreightAddress target){
            return TierBenefits.cost(vehicle.fuel(address().distance(target)),freightTier);
        }
        /** Short-lived booking budget. Inventory, FE and carriers still move only on launch. */
        final class DispatchBatch {
            private int free=freightTier,fe=energy,drones=droneCount(),vessels=vesselCount();
            private int warps=getItem(SLOT_WARP).getCount()/2;
            boolean available(){return free>0&&fe>0&&(drones>0||vessels>0);}
            boolean fits(Vehicle v,FreightAddress to){
                return (v.vessel()?vessels>0:drones>0)&&(v!=Vehicle.WARP||warps>0)&&fe>=dispatchCost(v,to);
            }
            void reserve(Vehicle v,FreightAddress to){
                free--;fe-=dispatchCost(v,to);
                if(v.vessel())vessels--;else drones--;
                if(v==Vehicle.WARP)warps--;
            }
        }
        boolean canDepart(long now){
            return LogisticsMath.canDispatchAt(dispatch,now)
                ||now>=lastBatch&&now-lastBatch<=2&&departures<freightTier;
        }
        boolean depart(Vehicle vehicle,FreightAddress target,long now){
            boolean certified=debit(dispatchCost(vehicle,target),vehicle==Vehicle.WARP);
            boolean continuing=now>=lastBatch&&now-lastBatch<=2&&departures<freightTier;
            departures=continuing?departures+1:1;
            if(!continuing)lastBatch=now;
            dispatch=now;
            return certified;
        }
        @Override public void fromOrbit(UUID owner,int accepted){
            if(isInterstellar()&&formed&&owner!=null&&owner.equals(team)&&accepted>0){
                orbital=Math.min(energy,orbital+accepted);energyChanged();
            }
        }
        boolean debit(int cost,boolean interstellar){
            if(cost<0||cost>energy)throw new IllegalArgumentException("invalid dispatch debit");
            boolean certified=interstellar&&cost>0&&orbital>=cost;
            energy-=cost;
            orbital=certified?orbital-cost:Math.min(energy,orbital);
            energyChanged();
            return certified;
        }
        // Charging a buffer changes neither its supply nor its neighbours' inventories.
        // Only a newly affordable route needs to rejoin the exchange.
        private void energyChanged(){
            if(energy>=wakeAtEnergy)marketDirty=true;
            if(level!=null)level.blockEntityChanged(worldPosition);
        }
        int tripsTotal;
        private MultiblockBlueprint.Facing lastFacing = MultiblockBlueprint.Facing.NORTH;
        private long lastTick=Long.MIN_VALUE;
        TowerBE(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); lastFacing=MultiblockVisual.front(state); }

        boolean isInterstellar() {
            return getBlockState().getBlock() instanceof TowerBlock tb && tb.interstellar;
        }

        int maxEnergy() {
            return isInterstellar() ? LogisticsMath.ILS_CAPACITY : LogisticsMath.PLS_CAPACITY;
        }

        int maxInputRate() {
            return isInterstellar() ? TierBenefits.freightInput(LogisticsMath.ILS_MAX_IN,freightTier,freightCells) : LogisticsMath.PLS_MAX_IN;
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
            if(res.formed()&&(beltPorts.isEmpty()||lastFacing!=res.facing()||freightTier!=res.tiers())){
                var next=res.itemHatches().stream().map(MultiblockHost::toBlockPos).toList();
                BeltFlow.ports(server,this,beltPorts,next);
                beltPorts=next;
            }
            boolean changed = formed != res.formed() || missingCount != res.mismatches().size();
            formed = res.formed();
            missingCount = res.mismatches().size();
            lastFacing = res.facing();
            boolean port=formed&&isInterstellar()&&MultiblockHost.version(this)==MultiblockBlueprint.VERSION;
            int tier=port?res.tiers():1;
            if(tier!=freightTier)marketDirty=true;
            freightTier=tier;
            freightCells=port?TierBenefits.freightCells(MultiblockHost.toPos(worldPosition),lastFacing,
                pos->MultiblockHost.blockIdAt(server,MultiblockHost.toBlockPos(pos))):0;
            MultiblockVisual.setFormed(server, worldPosition, formed,lastFacing);
            if (changed) setChanged();
            return res;
        }

        @Override public net.neoforged.neoforge.fluids.capability.IFluidHandler multiblockFluids(
                MultiblockBlueprint.Role role){return online()?bays.face(role):null;}
        @Override public boolean canDismantle(){return bays.empty();}
        @Override public void onChunkUnloaded(){disconnect();super.onChunkUnloaded();}
        @Override public void setRemoved(){disconnect();super.setRemoved();}
        private void broadcastOffer(ServerLevel server){
            marketDirty=false;
            FreightNetwork.get(server.getServer()).advertise(this);
        }
        void tickServer(ServerLevel server){
            long tick=server.getGameTime();
            // Re-advertise after crossing the simulation-distance boundary, even without an unload.
            if(lastTick!=tick-1)marketDirty=true;
            boolean check=lastTick!=tick-1||Math.floorMod(tick+worldPosition.asLong(),20)==0;
            lastTick=tick;
            if(!check){
                if(marketDirty&&online())broadcastOffer(server);
                return;
            }
            checkAndUpdate(server);
            if(!online()){WorkshopVisual.set(server,worldPosition,false);disconnect();return;}
            long now=server.getServer().overworld().getGameTime();
            if(Math.floorMod(now+worldPosition.asLong(),20)==0&&FreightNetwork.get(server.getServer()).writable())
                bays.supply();
            WorkshopVisual.set(server,worldPosition,dispatch!=Long.MIN_VALUE&&now>=dispatch&&now-dispatch<40);
            // A research unlock can make a sleeping lane usable without an inventory change.
            int access=(Research.isTeamUnlocked(server,team,"expedition")?1:0)
                |(isInterstellar()&&Research.isTeamUnlocked(server,team,"gravity_matrix")?2:0)
                |(Research.isTeamUnlocked(server,team,"logistics_autonomy")?4:0);
            if(marketDirty||routeAccess!=access){routeAccess=access;broadcastOffer(server);}
            int pct=(int)Math.clamp(100L*energy/Math.max(1,maxEnergy()),0,100);
            String st="ok";
            if(pct<15) st="low_power";
            else {
                boolean anyFull=false, anyStarved=false;
                for(int i=0;i<bays.count();i++){
                    if(!bays.enabled(i))continue;
                    var rule=bays.rules[i];
                    var lot=bays.cargo(i);
                    if(rule.mode==Mode.SUPPLY&&bays.room(i,lot)<=0&&lot.amount()>0) anyFull=true;
                    if(rule.mode==Mode.DEMAND&&lot.amount()==0&&rule.target>0) anyStarved=true;
                }
                if(anyFull) st="full";
                else if(anyStarved) st="stalled";
            }
            FactoryTelemetry.station(server,team,worldPosition,isInterstellar(),st,pct);
            if(oldReceipt>=16&&server.dimension()==Level.OVERWORLD){
                Research.record(server,team,"legacy_home_delivery");
                oldReceipt=0;setChanged();
            }
        }
        void writeJade(CompoundTag data){
            data.putBoolean("Formed",formed);data.putInt("Missing",missingCount);
            data.putBoolean("ILS",isInterstellar());data.putInt("Energy",energy);
            data.putInt("FreightTier",freightTier);data.putInt("FreightCells",freightCells);
            data.putInt("Capacity",maxEnergy());data.putInt("Drones",droneCount());data.putInt("Vessels",vesselCount());
            int supply=0,demand=0;
            for(int i=0;i<FreightSlots.SLOTS;i++)if(bays.enabled(i)){
                if(bays.rules[i].mode==Mode.SUPPLY)supply++;
                if(bays.rules[i].mode==Mode.DEMAND)demand++;
            }
            data.putInt("Supply",supply);data.putInt("Demand",demand);data.putInt("Trips",tripsTotal);
        }
        @Override public int getContainerSize() { return SIZE; }
        void displayStack(int slot,ItemStack stack){items.set(slot,stack);}
        @Override public void setChanged(){
            marketDirty=true;
            if(bays!=null)bays.observe();
            super.setChanged();
            if(level instanceof ServerLevel server&&beltPorts!=null)
                for(var pos:beltPorts)BeltFlow.signal(server,pos);
        }
        @Override public void setItem(int slot,ItemStack stack){
            if(slot>=0&&slot<CARGO_SLOTS){
                if(!stack.isEmpty()&&!bays.compatible(slot,stack))return;
                if(bays.extra(slot)==0&&!ItemStack.isSameItemSameComponents(getItem(slot),stack))bays.forget(slot);
            }
            super.setItem(slot,stack);
        }
        @Override public ItemStack removeItemNoUpdate(int slot){
            var removed=super.removeItemNoUpdate(slot);
            if(!removed.isEmpty()){
                if(slot>=0&&slot<CARGO_SLOTS&&bays.extra(slot)>0)bays.observe();
                else bays.forget(slot);
                marketDirty=true;
            }
            return removed;
        }
        @Override public void clearContent(){
            bays.clearExtra();
            super.clearContent();
            bays.clearReceipts();marketDirty=true;
        }
        @Override protected NonNullList<ItemStack> getItems() { return items; }
        @Override protected void setItems(NonNullList<ItemStack> contents) { items = contents; }
        @Override protected Component getDefaultName(){return getBlockState().getBlock().getName();}
        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            if(slot>=0&&slot<CARGO_SLOTS)return bays.valid(slot,CargoLot.of(stack))&&bays.outbound[slot]==0
                &&bays.compatible(slot,stack)&&bays.stock(slot)<bays.rules[slot].target;
            if(slot==SLOT_DRONES)return stack.is(DRONE.get());
            if(slot==SLOT_VESSELS)return isInterstellar()&&stack.is(VESSEL.get());
            return slot==SLOT_WARP&&isInterstellar()&&stack.is(Sencly.WARPER.get());
        }
        private boolean cargoAccessible(int slot){return online()&&slot>=0&&slot<bays.count();}
        @Override public int[] getSlotsForFace(Direction d){return java.util.stream.IntStream.range(0,bays.count()).toArray();}
        @Override public boolean canPlaceItemThroughFace(int slot,ItemStack item,Direction side){
            return cargoAccessible(slot)&&bays.rules[slot].mode!=Mode.DEMAND&&canPlaceItem(slot,item);
        }
        @Override public boolean canTakeItemThroughFace(int slot,ItemStack item,Direction d){
            return cargoAccessible(slot)&&bays.available(slot)>=item.getCount();
        }
        private final IItemHandler fleet=new IItemHandler(){
            @Override public int getSlots(){return isInterstellar()?3:1;}
            @Override public int getSlotLimit(int i){
                return i==0?LogisticsMath.MAX_DRONES:i==1?LogisticsMath.MAX_VESSELS:64;
            }
            @Override public ItemStack getStackInSlot(int i){
                return online()&&i>=0&&i<getSlots()?getItem(SLOT_DRONES+i):ItemStack.EMPTY;
            }
            @Override public boolean isItemValid(int i,ItemStack stack){
                return online()&&i>=0&&i<getSlots()&&canPlaceItem(SLOT_DRONES+i,stack);
            }
            @Override public ItemStack insertItem(int i,ItemStack stack,boolean simulate){
                if(!isItemValid(i,stack))return stack;
                var old=getStackInSlot(i);
                if(!old.isEmpty()&&!ItemStack.isSameItemSameComponents(stack,old))return stack;
                int busy=i==2?0:FreightNetwork.get(((ServerLevel)level).getServer()).away(address(),i==1);
                int n=Math.min(stack.getCount(),getSlotLimit(i)-old.getCount()-busy);
                if(n<=0)return stack;
                if(!simulate)setItem(SLOT_DRONES+i,stack.copyWithCount(old.getCount()+n));
                return stack.copyWithCount(stack.getCount()-n);
            }
            @Override public ItemStack extractItem(int i,int n,boolean simulate){return ItemStack.EMPTY;}
        };
        @Override public IItemHandler serviceIntake(){return online()?fleet:null;}
        private final IItemHandler port = new IItemHandler() {
            @Override public int getSlots() { return bays.count(); }
            @Override public ItemStack getStackInSlot(int slot) { return cargoAccessible(slot) ? bays.cargo(slot).item() : ItemStack.EMPTY; }
            @Override public int getSlotLimit(int slot) { return slot>=0&&slot<getSlots()?bays.rules[slot].target:0; }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return canPlaceItemThroughFace(slot,stack,null); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                if(stack.isEmpty()||!isItemValid(slot,stack))return stack;
                var incoming=CargoLot.of(stack);
                int n=Math.min(Math.min(stack.getCount(),transferLimit()),bays.room(slot,incoming));
                if(n<=0||!simulate&&!bays.put(slot,incoming.count(n)))return stack;
                return stack.copyWithCount(stack.getCount()-n);
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                if(!cargoAccessible(slot)||amount<=0)return ItemStack.EMPTY;
                var stock=bays.cargo(slot);
                int n=Math.min(Math.min(amount,transferLimit()),Math.min(stock.limit(),bays.available(slot)));
                if(n<=0)return ItemStack.EMPTY;
                var taken=stock.count(n);
                return simulate||bays.take(slot,taken)?taken.item():ItemStack.EMPTY;
            }
        };

        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (!canReceive() || amount <= 0) return 0;
            long now=level.getGameTime();
            int used=receivedTick==now?received:0;
            int accepted=Math.clamp(Math.min(amount,maxInputRate()-used),0,maxEnergy()-energy);
            if(!simulate&&accepted>0){energy+=accepted;received=used+accepted;receivedTick=now;energyChanged();}
            return accepted;
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public boolean canReceive() { return !isRemoved()&&level!=null&&energy<maxEnergy(); }
        @Override public boolean canExtract() { return false; }
        @Override public int getEnergyStored() { return energy; }
        @Override public int getMaxEnergyStored() { return maxEnergy(); }

        @Override protected AbstractContainerMenu createMenu(int id,Inventory inv){return new TowerMenu(id,inv,this);}
        @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider reg){
            super.loadAdditional(tag,reg);
            marketDirty=true;routeAccess=-1;lastTick=Long.MIN_VALUE;wakeAtEnergy=Integer.MAX_VALUE;
            items=NonNullList.withSize(SIZE,ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag,items,reg);
            team=tag.hasUUID("Team")?tag.getUUID("Team"):null;portId=null;
            energy=Math.clamp(tag.getInt("Energy"),0,maxEnergy());
            orbital=Math.clamp(tag.getInt("OrbitalFE"),0,energy);
            tripsTotal=Math.max(0,tag.getInt("Trips"));
            oldReceipt=Math.clamp(tag.getInt("TitaniumReceived"),0,16);
            dispatch=tag.contains("LastDispatchTick")?tag.getLong("LastDispatchTick"):Long.MIN_VALUE;
            lastBatch=Long.MIN_VALUE;departures=0;
            if(!tag.contains("FreightSchema")){
                items.set(SLOT_DRONES,items.set(6,ItemStack.EMPTY));
                items.set(SLOT_VESSELS,items.set(7,ItemStack.EMPTY));
                items.set(SLOT_FILTER,items.set(8,ItemStack.EMPTY));
                bays.migrate(tag,items.get(SLOT_FILTER));
            }else bays.load(tag,reg);
        }
        @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider reg){
            super.saveAdditional(tag,reg);
            bays.observe();
            ContainerHelper.saveAllItems(tag,items,reg);
            tag.putInt("FreightSchema",2);
            if(team!=null)tag.putUUID("Team",team);
            tag.putInt("Energy",energy);tag.putInt("OrbitalFE",orbital);tag.putInt("Trips",tripsTotal);
            if(oldReceipt>0)tag.putInt("TitaniumReceived",oldReceipt);
            if(dispatch!=Long.MIN_VALUE)tag.putLong("LastDispatchTick",dispatch);
            bays.save(tag,reg);
        }
    }
}
