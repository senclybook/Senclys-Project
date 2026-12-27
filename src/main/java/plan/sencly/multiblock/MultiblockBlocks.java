package plan.sencly.multiblock;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.ItemInteractionResult;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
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
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.registries.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.research.Research;
import plan.sencly.SpaceElevator;
import plan.sencly.SingularityRing;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

/** Structural modules, commissioned buses and survey tools. */
public final class MultiblockBlocks {
    private MultiblockBlocks() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("sencly");
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("sencly");
    static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "sencly");

    private static Properties landmarkProperties() {
        return Properties.of().strength(5, 24).sound(SoundType.METAL).requiresCorrectToolForDrops()
            .pushReaction(PushReaction.BLOCK).noOcclusion().lightLevel(state -> 6);
    }

    public static final DeferredBlock<Block> SPACE_ELEVATOR =
        BLOCKS.registerBlock("space_elevator", SpaceElevator::controller, landmarkProperties());
    public static final DeferredBlock<Block> SINGULARITY_RING =
        BLOCKS.registerBlock("singularity_ring", SingularityRing::controller, landmarkProperties());
    public static final DeferredBlock<Block> LANDMARK_ANCHOR =
        BLOCKS.registerBlock("landmark_anchor", Block::new, landmarkProperties());
    public static final Supplier<BlockEntityType<SpaceElevator>> ELEVATOR_TYPE =
        TYPES.register("space_elevator", () -> BlockEntityType.Builder.of(SpaceElevator::new, SPACE_ELEVATOR.get()).build(null));
    public static final Supplier<BlockEntityType<SingularityRing>> RING_TYPE =
        TYPES.register("singularity_ring", () -> BlockEntityType.Builder.of(SingularityRing::new, SINGULARITY_RING.get()).build(null));

    static {
        for (var block : List.of(SPACE_ELEVATOR, SINGULARITY_RING, LANDMARK_ANCHOR)) {
            String name = block.getId().getPath();
            ITEMS.registerItem(name, props -> new BlockItem(block.get(), props) {
                @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
                    lines.add(Component.translatable("megahub.sencly." + name + ".tip").withStyle(ChatFormatting.AQUA));
                    lines.add(Component.translatable("megahub.sencly." + name + ".use").withStyle(ChatFormatting.GRAY));
                }
            });
        }
    }

    public static void landmarks(BuildCreativeModeTabContentsEvent event) {
        if (!event.getTabKey().location().equals(ResourceLocation.fromNamespaceAndPath("sencly", "factory"))) return;
        event.accept(SPACE_ELEVATOR.get());
        event.accept(SINGULARITY_RING.get());
        event.accept(LANDMARK_ANCHOR.get());
    }

    public static final DeferredBlock<Block> MACHINE_CASING = BLOCKS.registerBlock("machine_casing", Block::new,
        Properties.of().strength(3.0F, 8.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<ResearchGlassBlock> RESEARCH_GLASS = BLOCKS.registerBlock("research_glass", ResearchGlassBlock::new,
        Properties.of().strength(1.5F, 4.0F).sound(SoundType.GLASS).noOcclusion().lightLevel(s -> 5)
            .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false).isValidSpawn((s, l, p, e) -> false));

    public static final DeferredBlock<EnergyHatchBlock> ENERGY_HATCH = BLOCKS.registerBlock("energy_hatch", EnergyHatchBlock::new,
        Properties.of().strength(3.0F, 8.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    /** Tiered energy hatches: same block entity class, capacity/rate chosen from the placed block. */
    public static final DeferredBlock<EnergyHatchBlock> PLANT_POWER_INLET = BLOCKS.registerBlock("plant_power_inlet", EnergyHatchBlock::new,
        Properties.of().strength(3.5F, 9.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<EnergyHatchBlock> GRID_POWER_INLET = BLOCKS.registerBlock("grid_power_inlet", EnergyHatchBlock::new,
        Properties.of().strength(4.0F, 10.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<EnergyHatchBlock> TRANSIT_POWER_INLET = BLOCKS.registerBlock("transit_power_inlet", EnergyHatchBlock::new,
        Properties.of().strength(4.5F, 12.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    public static final DeferredBlock<ItemHatchBlock> ITEM_HATCH = BLOCKS.registerBlock("item_hatch", ItemHatchBlock::new,
        Properties.of().strength(3.0F, 8.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    public static final DeferredItem<BlockItem> CASING_ITEM = ITEMS.registerItem("machine_casing", p -> tipBlock(MACHINE_CASING.get(), p, "machine_casing"));
    public static final DeferredItem<BlockItem> GLASS_ITEM = ITEMS.registerItem("research_glass", p -> tipBlock(RESEARCH_GLASS.get(), p, "research_glass"));
    public static final DeferredItem<BlockItem> ENERGY_HATCH_ITEM = ITEMS.registerItem("energy_hatch", p -> tipBlock(ENERGY_HATCH.get(), p, "energy_hatch"));
    public static final DeferredItem<BlockItem> PLANT_POWER_INLET_ITEM = ITEMS.registerItem("plant_power_inlet", p -> tipBlock(PLANT_POWER_INLET.get(), p, "plant_power_inlet"));
    public static final DeferredItem<BlockItem> GRID_POWER_INLET_ITEM = ITEMS.registerItem("grid_power_inlet", p -> tipBlock(GRID_POWER_INLET.get(), p, "grid_power_inlet"));
    public static final DeferredItem<BlockItem> TRANSIT_POWER_INLET_ITEM = ITEMS.registerItem("transit_power_inlet", p -> tipBlock(TRANSIT_POWER_INLET.get(), p, "transit_power_inlet"));
    public static final DeferredItem<BlockItem> ITEM_HATCH_ITEM = ITEMS.registerItem("item_hatch", p -> tipBlock(ITEM_HATCH.get(), p, "item_hatch"));
    public static final DeferredItem<ProjectorItem> PROJECTOR = ITEMS.registerItem("structure_projector",
        p -> new ProjectorItem(p.stacksTo(1)));

    public static final Map<Role,DeferredBlock<? extends Block>> KIT=new EnumMap<>(Role.class);
    static {
        for(Role role:Role.values()){
            if(role.ordinal()<Role.BEAM.ordinal())continue;
            String path=role.material.substring(7);
            var properties=Properties.of().strength(3.5F,9).requiresCorrectToolForDrops()
                .sound(SoundType.METAL).pushReaction(PushReaction.BLOCK);
            if(role==Role.GUIDE)properties.lightLevel(s->12);
            DeferredBlock<? extends Block> block;
            if(role==Role.GENERATOR)block=BLOCKS.registerBlock(path,EnergyHatchBlock::new,properties);
            else if(role.port())block=BLOCKS.registerBlock(path,ItemHatchBlock::new,properties);
            else block=BLOCKS.registerBlock(path,Block::new,properties);
            KIT.put(role,block);
            ITEMS.registerItem(path,p->tipBlock(block.get(),p,path));
        }
    }
    private static Block[] ports(){
        List<Block> blocks=new ArrayList<>();blocks.add(ITEM_HATCH.get());
        KIT.forEach((r,b)->{if(r.port()&&r!=Role.GENERATOR)blocks.add(b.get());});
        return blocks.toArray(Block[]::new);
    }
    public static final Supplier<BlockEntityType<EnergyHatchBE>> ENERGY_HATCH_TYPE = TYPES.register("energy_hatch",
        () -> BlockEntityType.Builder.of(EnergyHatchBE::new, ENERGY_HATCH.get(), PLANT_POWER_INLET.get(),
            GRID_POWER_INLET.get(), TRANSIT_POWER_INLET.get(), KIT.get(Role.GENERATOR).get()).build(null));
    public static final Supplier<BlockEntityType<ItemHatchBE>> ITEM_HATCH_TYPE = TYPES.register("item_hatch",
        () -> BlockEntityType.Builder.of(ItemHatchBE::new, ports()).build(null));

    private static BlockItem tipBlock(Block b, Item.Properties p, String id) {
        return new BlockItem(b, p) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
                super.appendHoverText(stack, ctx, out, flag);
                out.add(Component.translatable("tip.sencly." + id).withStyle(ChatFormatting.AQUA));
                out.add(Component.translatable("tip.sencly." + id + ".2").withStyle(ChatFormatting.GRAY));
            }
        };
    }

    public static void register(IEventBus bus) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(MultiblockBlocks::useTool);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
        bus.addListener(MultiblockBlocks::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ENERGY_HATCH_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ITEM_HATCH_TYPE.get(), (be, side) -> be.access(side) && (be.item()||be.wired==Role.SERVICE&&be.delegate()!=null) ? be.proxy():null);
        e.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ITEM_HATCH_TYPE.get(),
            (be,side)->be.access(side)&&be.wired.pipe()?be.fluids:null);
    }

    // ==================== Research Glass ====================
    public static final class ResearchGlassBlock extends TransparentBlock {
        public ResearchGlassBlock(Properties p) { super(p); }
        @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1.0F; }
    }

    // ==================== Energy Hatch ====================
    public static final class EnergyHatchBlock extends Block implements EntityBlock {
        public EnergyHatchBlock(Properties p) { super(p); }
        @Override public EnergyHatchBE newBlockEntity(BlockPos pos, BlockState state) { return new EnergyHatchBE(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != ENERGY_HATCH_TYPE.get() ? null : (w, p, st, be) -> ((EnergyHatchBE) be).tickServer((ServerLevel) w);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
            if (!p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (!l.isClientSide && l.getBlockEntity(pos) instanceof EnergyHatchBE be) {
                MultiblockHost host = be.linkedHost();
                if (be.output(host)) {
                    p.displayClientMessage(Component.translatable("port.sencly.supply",
                         be.getEnergyStored(),be.getMaxEnergyStored(),be.controllerPos.toShortString()),true);
                } else {
                    p.displayClientMessage(Component.translatable("message.sencly.energy_hatch.status",
                        be.stored, be.capacity, host == null ? Component.translatable("port.sencly.unbound") : be.controllerPos.toShortString()), true);
                }
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    public static final class EnergyHatchBE extends BlockEntity implements IEnergyStorage {
        static final int[] TIER_CAPACITY = {64_000, 256_000, 1_024_000, 4_096_000};
        static final int[] TIER_RATE = {1_000, 4_000, 16_000, 64_000};
        private int stored,orbital;
        private UUID collector;
        public UUID collectorTeam(){
            var owner=linkedHost();
            return owner==null?null:owner.collectorTeam();
        }
        public void fromOrbit(UUID owner,int accepted){
            var machine=linkedHost();
            if(owner==null||machine==null||accepted<=0||!owner.equals(machine.factoryTeam()))return;
            if(!owner.equals(collector)){collector=owner;orbital=0;}
            orbital=Math.min(stored,orbital+accepted);
            setChanged();
        }
        BlockPos controllerPos;
        final int tier, capacity, rate;
        public int powerTier(){return tier;}
        boolean emptyForMove(){return stored==0;}
        private long ioTick=Long.MIN_VALUE;
        private int received, sent;
        private void refresh(){
            if(level!=null&&ioTick!=level.getGameTime()){ioTick=level.getGameTime();received=sent=0;}
        }

        public EnergyHatchBE(BlockPos pos, BlockState state) {
            super(ENERGY_HATCH_TYPE.get(), pos, state);
            Block block = state.getBlock();
            tier = block == PLANT_POWER_INLET.get() ? 1 : block == GRID_POWER_INLET.get() ? 2 : (block == TRANSIT_POWER_INLET.get()||block==KIT.get(Role.GENERATOR).get()) ? 3 : 0;
            capacity = TIER_CAPACITY[tier];
            rate = TIER_RATE[tier];
        }

        boolean available(BlockPos controller){
            if(controllerPos==null||controller.equals(controllerPos))return true;
            if(level==null||!level.hasChunkAt(controllerPos))return false;
            return !(level.getBlockEntity(controllerPos) instanceof MultiblockHost old)
                || MultiblockHost.active(old)!=null&&!MultiblockHost.ownsHatch(old,worldPosition,true);
        }
        public void bind(BlockPos controller) {
            if (Objects.equals(controllerPos, controller)) return;
            if (controllerPos != null && level != null && level.hasChunkAt(controllerPos)
                    && level.getBlockEntity(controllerPos) instanceof MultiblockHost old
                    && MultiblockHost.ownsHatch(old, worldPosition, true)) return;
            controllerPos = controller.immutable();
            setChanged();
        }

        void unbind(BlockPos controller) {
            if (!Objects.equals(controllerPos, controller)) return;
            controllerPos = null;
            setChanged();
        }

        private MultiblockHost linkedHost() {
            if (isRemoved() || level == null || controllerPos == null || !level.hasChunkAt(controllerPos)) return null;
            return level.getBlockEntity(controllerPos) instanceof MultiblockHost host
                && MultiblockHost.ownsHatch(host, worldPosition, true) ? host : null;
        }

        // The elevator has separate wired inputs and one dedicated orbital export bus.
        private boolean output(MultiblockHost host) {
            return host != null && (host.isEnergyProducer()
                || host instanceof SpaceElevator && getBlockState().is(KIT.get(Role.GENERATOR).get()));
        }

        private boolean isOutputMode(MultiblockHost host) {
            return getBlockState().is(KIT.get(Role.GENERATOR).get()) || host != null && host.isEnergyProducer();
        }

        void tickServer(ServerLevel level) {
            if (isRemoved() || stored <= 0) return;
            MultiblockHost host = linkedHost();
            if (host != null && !output(host)) {
                int offer = Math.min(rate, stored);
                int moved = host.receiveMultiblockEnergy(offer, false);
                if (moved > 0) {
                    int marked=Math.min(moved,orbital);
                    if(marked>0)host.fromOrbit(collector,marked);
                    orbital-=marked;
                    stored -= moved;
                    setChanged();
                }
            }
        }

        @Override public int receiveEnergy(int maxReceive, boolean simulate) {
            if (maxReceive <= 0 || !canReceive()) return 0;
            refresh();
            int accepted = Math.min(maxReceive, Math.min(capacity - stored, rate-received));
            if (accepted > 0 && !simulate) { stored += accepted; received+=accepted;setChanged(); }
            return accepted;
        }
        @Override public int extractEnergy(int maxExtract, boolean simulate) {
            if (isRemoved() || maxExtract <= 0) return 0;
            MultiblockHost host = linkedHost();
            refresh();
            int limit=Math.min(rate-sent,maxExtract);
            int actual=output(host) && limit>0 ? host.extractMultiblockEnergy(limit,simulate) : 0;
            if(!simulate)sent+=actual;
            return actual;
        }
        @Override public int getEnergyStored() {
            if (isRemoved()) return 0;
            MultiblockHost host = linkedHost();
            if (output(host) && host instanceof IEnergyStorage es) return es.getEnergyStored();
            return stored;
        }
        @Override public int getMaxEnergyStored() {
            MultiblockHost host = linkedHost();
            if (output(host) && host instanceof IEnergyStorage es) return es.getMaxEnergyStored();
            return capacity;
        }
        @Override public boolean canExtract() { return !isRemoved() && isOutputMode(linkedHost()); }
        @Override public boolean canReceive() {
            if (isRemoved()) return false;
            var host = linkedHost();
            return !isOutputMode(host) && !(host instanceof SpaceElevator lift && lift.exporting());
        }

        public void writeJade(CompoundTag out) {
            out.putString("Kind", "energy");
            MultiblockHost host = linkedHost();
            boolean linked = host != null;
            boolean output = output(host);
            out.putBoolean("Linked", linked);
            out.putBoolean("Output", output);
            out.putInt("FE", getEnergyStored());
            out.putInt("Cap", getMaxEnergyStored());
            out.putInt("Rate",rate);
            if (linked && controllerPos != null) out.putString("Ctrl", controllerPos.toShortString());
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            tag.putInt("Energy", stored);
            if(collector!=null&&orbital>0){tag.putUUID("Collector",collector);tag.putInt("OrbitalFE",orbital);}
            if (controllerPos != null) tag.putLong("Controller", controllerPos.asLong());
        }
        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            stored = Math.clamp(tag.getInt("Energy"), 0, capacity);
            collector=tag.hasUUID("Collector")?tag.getUUID("Collector"):null;
            orbital=collector==null?0:Math.clamp(tag.getInt("OrbitalFE"),0,stored);
            controllerPos = tag.contains("Controller") ? BlockPos.of(tag.getLong("Controller")) : null;
        }
    }

    // ==================== Item Hatch ====================
    public static final class ItemHatchBlock extends Block implements EntityBlock {
        public ItemHatchBlock(Properties p) { super(p); }
        @Override public ItemHatchBE newBlockEntity(BlockPos pos, BlockState state) { return new ItemHatchBE(pos, state); }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState st,Level level,BlockPos pos,
                Player player,net.minecraft.world.InteractionHand hand,BlockHitResult hit){
            if(stack.isEmpty()||stack.getItem() instanceof BlockItem)return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if(!(level.getBlockEntity(pos) instanceof ItemHatchBE bus))return ItemInteractionResult.FAIL;
            if(player instanceof ServerPlayer p&&bus.editable(p)){
                if(bus.wired.pipe()){
                    net.neoforged.neoforge.fluids.FluidUtil.interactWithFluidHandler(p,hand,bus.fluids);
                    bus.setChanged();
                }else if(bus.wired==Role.SERVICE&&bus.delegate()!=null){
                    var proxy=bus.proxy();
                    ItemStack left=stack.copy();
                    for(int i=0;i<proxy.getSlots()&&!left.isEmpty();i++)left=proxy.insertItem(i,left,false);
                    if(!p.isCreative()&&left.getCount()<stack.getCount())p.setItemInHand(hand,left);
                    bus.setChanged();
                }
                bus.report(p);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState st,Level level,BlockPos pos,Player player,BlockHitResult hit){
            if(!player.getMainHandItem().isEmpty())return InteractionResult.PASS;
            if(player instanceof ServerPlayer p&&level.getBlockEntity(pos) instanceof ItemHatchBE bus){
                if(bus.wired==Role.SERVICE&&bus.linked()!=null&&bus.editable(p))bus.linked().service(p);
                else {
                    if(player.isShiftKeyDown()&&bus.editable(p)){
                        bus.filter=ItemStack.EMPTY;bus.medium=FluidStack.EMPTY;bus.manual=null;bus.side=null;
                        var current=bus.linked();if(current!=null)current.refreshNow(p.serverLevel());
                        bus.setChanged();bus.invalidateCapabilities();
                    }
                    bus.report(p);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** This BE owns only a binding and a non-consumable filter. All stock remains in the controller. */
    public static final class ItemHatchBE extends BlockEntity {
        BlockPos controllerPos;
        Role wired=Role.ITEM_PORT;
        Direction side,manual;
        ItemStack filter=ItemStack.EMPTY;
        FluidStack medium=FluidStack.EMPTY;
        private final int[] volume=new int[20];
        private long stamp=Long.MIN_VALUE;
        private int total;
        private int measure(int moved){
            if(level==null)return 0;
            long now=level.getGameTime();
            if(stamp==Long.MIN_VALUE||now<stamp||now-stamp>=20){
                Arrays.fill(volume,0);total=0;
            }else for(long tick=stamp+1;tick<=now;tick++){
                int index=Math.floorMod(tick,20);
                total-=volume[index];volume[index]=0;
            }
            stamp=now;
            if(moved>0){
                int n=Math.min(Integer.MAX_VALUE-total,moved);
                total+=n;volume[Math.floorMod(now,20)]+=n;
            }
            return total;
        }
        boolean transferable(){return filter.isEmpty()&&medium.isEmpty()&&manual==null;}
        boolean permits(FluidStack f){return medium.isEmpty()||FluidStack.isSameFluidSameComponents(medium,f);}

        public ItemHatchBE(BlockPos pos,BlockState state){super(ITEM_HATCH_TYPE.get(),pos,state);}
        boolean available(BlockPos controller){
            if(controllerPos==null||controller.equals(controllerPos))return true;
            if(level==null||!level.hasChunkAt(controllerPos))return false;
            return !(level.getBlockEntity(controllerPos) instanceof MultiblockHost old)
                || MultiblockHost.active(old)!=null&&!MultiblockHost.ownsHatch(old,worldPosition,false);
        }
        boolean outward(Set<BlockPos> body,Direction front){
            if(getBlockState().is(ITEM_HATCH.get()))return true;
            var selected=manual;
            if(selected==null)for(Direction d:List.of(front,front.getCounterClockWise(),front.getClockWise(),front.getOpposite(),Direction.UP,Direction.DOWN)){
                if(!body.contains(worldPosition.relative(d))){selected=d;break;}
            }
            if(selected==null||body.contains(worldPosition.relative(selected)))return false;
            if(side!=selected){side=selected;setChanged();invalidateCapabilities();}
            return true;
        }
        void bind(BlockPos controller,Role role){
            if(controller.equals(controllerPos)&&role==wired)return;
            if(!available(controller))return;
            controllerPos=controller.immutable();wired=role;setChanged();invalidateCapabilities();
        }
        public void bind(BlockPos controller){bind(controller,Role.ITEM_PORT);}
        void unbind(BlockPos controller){
            if(!Objects.equals(controllerPos,controller))return;
            controllerPos=null;
            setChanged();invalidateCapabilities();
        }
        boolean editable(ServerPlayer p){
            if(!Construction.mayEdit(p,worldPosition))return false;
            var host=linked();
            return host==null||p.isCreative()||Objects.equals(host.factoryTeam(),Research.teamId(p));
        }
        void report(ServerPlayer p){
            var role=Component.translatable(wired.label);
            Object direction=side==null?"*":Component.translatable("direction.sencly."+side.getName());
            if(linked()==null){p.displayClientMessage(Component.translatable("port.sencly.unbound"),true);return;}
            String address=controllerPos.toShortString();
            if(wired.pipe()){
                var line=Component.translatable("port.sencly.pipe",role,direction,address);
                if(!medium.isEmpty())line.append(" · ").append(Component.translatable("media.sencly.filter",medium.getHoverName()));
                for(int i=0;i<fluids.getTanks();i++){
                    FluidStack s=fluids.getFluidInTank(i);
                    if(!s.isEmpty())line.append(Component.translatable("port.sencly.contents",s.getHoverName(),s.getAmount()));
                }
                p.displayClientMessage(line,true);
            }else p.displayClientMessage(Component.translatable("port.sencly.items",role,direction,address,
                filter.isEmpty()?Component.translatable("port.sencly.any"):filter.getHoverName()),true);
        }
        MultiblockHost linked(){
            if(isRemoved()||level==null||controllerPos==null||!level.hasChunkAt(controllerPos))return null;
            return level.getBlockEntity(controllerPos) instanceof MultiblockHost host
                && MultiblockHost.ownsHatch(host,worldPosition,false)?host:null;
        }
        boolean item(){return wired==Role.ITEM_PORT||wired==Role.INLET||wired==Role.OUTLET;}
        boolean access(Direction face){return (side==null||face==null||face==side)&&linked()!=null;}
        boolean accepts(ItemStack s){return filter.isEmpty()||ItemStack.isSameItemSameComponents(filter,s);}
        private IItemHandler delegate(){
            var h=linked();
            if(h==null)return null;
            return wired==Role.SERVICE?h.serviceIntake():item()?h.multiblockItems():null;
        }
        private final IItemHandler forwarding=new IItemHandler(){
            private boolean valid(IItemHandler h,int slot){return h!=null&&slot>=0&&slot<h.getSlots();}
            @Override public int getSlots(){var h=delegate();return h==null?0:h.getSlots();}
            @Override public int getSlotLimit(int slot){var h=delegate();return valid(h,slot)?h.getSlotLimit(slot):0;}
            @Override public ItemStack getStackInSlot(int slot){
                var h=delegate();
                if(!valid(h,slot))return ItemStack.EMPTY;
                ItemStack s=h.getStackInSlot(slot);
                return accepts(s)?s:ItemStack.EMPTY;
            }
            @Override public boolean isItemValid(int slot,ItemStack s){
                var h=delegate();return wired!=Role.OUTLET&&accepts(s)&&valid(h,slot)&&h.isItemValid(slot,s);
            }
            @Override public ItemStack insertItem(int slot,ItemStack s,boolean simulate){
                var h=delegate();
                if(wired==Role.OUTLET||!accepts(s)||!valid(h,slot))return s;
                int before=s.getCount();
                var remainder=h.insertItem(slot,s,simulate);
                if(!simulate)measure(before-remainder.getCount());
                return remainder;
            }
            @Override public ItemStack extractItem(int slot,int amount,boolean simulate){
                var h=delegate();
                if(wired==Role.INLET||!valid(h,slot)||amount<=0||!accepts(h.getStackInSlot(slot)))return ItemStack.EMPTY;
                var goods=h.extractItem(slot,amount,simulate);
                if(!simulate)measure(goods.getCount());
                return goods;
            }
        };
        IItemHandler proxy(){return forwarding;}
        private final IFluidHandler fluids=new IFluidHandler(){
            private IFluidHandler delegate(){var h=linked();return h==null?null:h.multiblockFluids(wired);}
            private boolean valid(IFluidHandler h,int slot){return h!=null&&slot>=0&&slot<h.getTanks();}
            private boolean feeds(){return wired==Role.LIQUID_IN||wired==Role.GAS_IN;}
            @Override public int getTanks(){var h=delegate();return h==null?0:h.getTanks();}
            @Override public int getTankCapacity(int slot){var h=delegate();return valid(h,slot)?h.getTankCapacity(slot):0;}
            @Override public FluidStack getFluidInTank(int slot){
                var h=delegate();var fluid=valid(h,slot)?h.getFluidInTank(slot):FluidStack.EMPTY;
                return permits(fluid)?fluid:FluidStack.EMPTY;
            }
            @Override public boolean isFluidValid(int i,FluidStack stack){
                var h=delegate();return feeds()&&valid(h,i)&&permits(stack)&&h.isFluidValid(i,stack);
            }
            @Override public int fill(FluidStack stack,FluidAction action){
                var h=delegate();int accepted=h!=null&&feeds()&&permits(stack)?h.fill(stack,action):0;
                if(action.execute())measure(accepted);
                return accepted;
            }
            @Override public FluidStack drain(FluidStack stack,FluidAction action){
                var h=delegate();var out=h!=null&&!feeds()&&permits(stack)?h.drain(stack,action):FluidStack.EMPTY;
                if(action.execute())measure(out.getAmount());
                return out;
            }
            @Override public FluidStack drain(int amount,FluidAction action){
                if(amount<=0)return FluidStack.EMPTY;
                if(!medium.isEmpty())return drain(medium.copyWithAmount(amount),action);
                var h=delegate();var out=h!=null&&!feeds()?h.drain(amount,action):FluidStack.EMPTY;
                if(action.execute())measure(out.getAmount());
                return out;
            }
        };
        public void writeJade(CompoundTag out){
            out.putString("Kind","item");
            var h=delegate();out.putBoolean("Linked",linked()!=null);
            if(controllerPos!=null)out.putString("Ctrl",controllerPos.toShortString());
            out.putString("Role",wired.label);
            out.putInt("Moved",measure(0));
            if(wired.pipe()&&!medium.isEmpty())out.putString("Sort",medium.getFluid().getFluidType().getDescriptionId(medium));
            if(item()&&!filter.isEmpty())out.putString("Sort",filter.getDescriptionId());
            if(side!=null)out.putString("Dir",side.getName());
            if(wired.pipe()&&linked()!=null) {
                int limit=Math.min(8,fluids.getTanks());
                out.putInt("Tanks",limit);
                for(int i=0;i<limit;i++) {
                    var stack=fluids.getFluidInTank(i);
                    if(stack.isEmpty())continue;
                    out.putString("Type"+i,stack.getFluid().getFluidType().getDescriptionId(stack));
                    out.putInt("Amount"+i,stack.getAmount());
                }
            }
            if(h!=null){
                int slots=h.getSlots(),used=0;
                for(int i=0;i<slots;i++)if(!h.getStackInSlot(i).isEmpty())used++;
                out.putInt("Used",used);out.putInt("Slots",slots);
            }
        }
        @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider reg){
            super.saveAdditional(tag,reg);
            if(controllerPos!=null)tag.putLong("Controller",controllerPos.asLong());
            if(side!=null)tag.putString("Side",side.getName());
            if(manual!=null)tag.putString("Manual",manual.getName());
            if(!filter.isEmpty())tag.put("Filter",filter.save(reg));
            if(!medium.isEmpty())tag.put("Medium",medium.save(reg));
            tag.putString("Socket",wired.name());
        }
        @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider reg){
            super.loadAdditional(tag,reg);
            controllerPos=tag.contains("Controller")?BlockPos.of(tag.getLong("Controller")):null;
            manual=Direction.byName(tag.getString("Manual"));side=Direction.byName(tag.getString("Side"));
            filter=ItemStack.parseOptional(reg,tag.getCompound("Filter"));
            medium=FluidStack.parseOptional(reg,tag.getCompound("Medium"));
            try{wired=Role.valueOf(tag.getString("Socket"));}catch(IllegalArgumentException invalid){wired=Role.ITEM_PORT;}
        }
    }

    static void useTool(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event){
        if(event.isCanceled()||!(event.getEntity() instanceof ServerPlayer p)||event.getFace()==null
                ||!(event.getLevel().getBlockEntity(event.getPos()) instanceof ItemHatchBE port))return;
        boolean wrench=BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem()).toString().equals("sencly:wrench");
        if(!wrench&&(!p.isShiftKeyDown()||event.getItemStack().isEmpty()||(!port.item()&&!port.wired.pipe())))return;
        FluidStack pick=FluidStack.EMPTY;
        if(!wrench&&port.wired.pipe()){
            pick=net.neoforged.neoforge.fluids.FluidUtil.getFluidContained(event.getItemStack()).orElse(FluidStack.EMPTY);
            if(pick.isEmpty())return;
            if(plan.sencly.ProcessFluids.gas(pick)!=(port.wired==Role.GAS_IN||port.wired==Role.GAS_OUT)){
                p.displayClientMessage(Component.translatable("port.sencly.mismatch"),true);
                event.setCancellationResult(InteractionResult.FAIL);event.setCanceled(true);return;
            }
        }
        if(port.editable(p)){
            if(wrench){
                port.manual=p.isShiftKeyDown()?null:event.getFace();port.side=port.manual;
                var h=port.linked();if(h!=null)h.refreshNow(p.serverLevel());
            }else if(port.wired.pipe())port.medium=pick.copyWithAmount(1);
            else port.filter=event.getItemStack().copyWithCount(1);
            port.setChanged();port.invalidateCapabilities();port.report(p);
        }
        event.setCancellationResult(InteractionResult.SUCCESS);event.setCanceled(true);
    }


    public static final class ProjectorItem extends Item {
        public ProjectorItem(Properties p) { super(p); }

        @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
            out.add(Component.translatable("tip.sencly.structure_projector").withStyle(ChatFormatting.AQUA));
            out.add(Component.translatable("tip.sencly.structure_projector.2").withStyle(ChatFormatting.GRAY));
        }

        @Override public net.minecraft.world.InteractionResultHolder<ItemStack> use(Level level,Player player,net.minecraft.world.InteractionHand hand){
            if(player instanceof ServerPlayer p)MultiblockNet.showControls(p);
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
        }
        @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext ctx) {
            Level level = ctx.getLevel();
            BlockPos pos = ctx.getClickedPos();
            if(level.getBlockState(pos).is(plan.sencly.Warehouse.CRATE.get())){
                if(ctx.getPlayer() instanceof ServerPlayer p)SiteSupply.link(p,pos);
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!(level.getBlockEntity(pos) instanceof MultiblockHost host)) return InteractionResult.PASS;
            if (!(ctx.getPlayer() instanceof ServerPlayer player) || !(level instanceof ServerLevel server)) {
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (player.isShiftKeyDown()) {
                autoBuild(server, player, pos, host);
            } else {
                inspect(server, player, pos, host);
            }
            return InteractionResult.SUCCESS;
        }

        public static void inspect(ServerLevel level,ServerPlayer player,BlockPos origin,MultiblockHost controller){
            MultiblockNet.inspect(player,origin,controller,false);
        }
        private static void autoBuild(ServerLevel level,ServerPlayer player,BlockPos origin,MultiblockHost host){
            MultiblockNet.confirm(player,origin,host);
        }
    }
}
