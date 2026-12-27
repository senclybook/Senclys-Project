package plan.sencly.outpost;

import static plan.sencly.Words.tr;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import plan.sencly.DysonSwarm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import plan.sencly.Route;
import plan.sencly.Sencly;

/** The raid drives targeting. Idle batteries have no ticking block entity or global target list. */
public final class ArcSentry {
    private static final String ID = "sencly_outpost";
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    static final int CAPACITY = 16_000, COST = 400, COOLDOWN = 15, RADIUS = 16;
    static final double PIVOT = 13.0 / 16;

    public static final DeferredBlock<Mount> BLOCK = BLOCKS.registerBlock("arc_sentry", Mount::new,
        BlockBehaviour.Properties.of().strength(3.0F, 8.0F).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<BlockItem> ITEM = ITEMS.registerItem("arc_sentry", p -> new BlockItem(BLOCK.get(), p) {
        @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("tip.sencly_outpost.sentry").withStyle(ChatFormatting.AQUA));
            lines.add(Component.translatable("tip.sencly_outpost.load").withStyle(ChatFormatting.GRAY));
        }
    });
    public static final DeferredItem<Item> ROUND = ITEMS.registerItem("coil_round", p -> new Item(p) {
        @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("tip.sencly_outpost.round").withStyle(ChatFormatting.AQUA));
        }
    });
    static final Supplier<BlockEntityType<Battery>> TYPE = TYPES.register("arc_sentry",
        () -> BlockEntityType.Builder.of(Battery::new, BLOCK.get()).build(null));

    private ArcSentry() {}

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
        bus.addListener((RegisterCapabilitiesEvent e) -> {
            e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, TYPE.get(), (be, side) -> be);
            e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TYPE.get(), (be, side) -> be);
        });
    }

    public static final class Mount extends Block implements EntityBlock {
        private static final VoxelShape BASE = Block.box(0, 0, 0, 16, 9, 16);
        private static final VoxelShape OUTLINE = net.minecraft.world.phys.shapes.Shapes.or(
            BASE, Block.box(2, 9, 2, 14, 16, 14));

        Mount(Properties p) { super(p); }
        @Override public Battery newBlockEntity(BlockPos pos, BlockState state) { return new Battery(pos, state); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext ctx) { return OUTLINE; }
        @Override protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext ctx) { return BASE; }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos pos,
                Player player, InteractionHand hand, BlockHitResult hit) {
            if (stack.is(DysonSwarm.GRAVITON_LENS.get())) {
                if (player instanceof ServerPlayer sp && !sp.isSpectator() && sp.mayBuild() && l.mayInteract(sp,pos)
                        && l.getBlockEntity(pos) instanceof Battery be) {
                    if (be.install(stack) && !sp.isCreative()) stack.shrink(1);
                    sp.displayClientMessage(tr("sentry.lens",be.status()),true);
                }
                return ItemInteractionResult.sidedSuccess(l.isClientSide);
            }
            if (!stack.is(ROUND.get())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (player instanceof ServerPlayer sp && !sp.isSpectator() && sp.mayBuild() && l.mayInteract(sp,pos)
                    && l.getBlockEntity(pos) instanceof Battery be) {
                var rest = be.insertItem(0, stack, false);
                int accepted = stack.getCount() - rest.getCount();
                if (!sp.isCreative()) stack.shrink(accepted);
                sp.displayClientMessage(tr("sentry.loaded",accepted,be.status()),true);
            }
            return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }

        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player player, BlockHitResult hit) {
            if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (player instanceof ServerPlayer sp && !sp.isSpectator() && l.getBlockEntity(pos) instanceof Battery be) {
                if (sp.isShiftKeyDown() && sp.getMainHandItem().isEmpty() && sp.mayBuild() && l.mayInteract(sp,pos)) {
                    if (!be.magazine.isEmpty()) Sencly.give(sp, be.unload());
                    if (be.focused()) Sencly.give(sp, be.unfocus());
                }
                sp.displayClientMessage(be.status(),true);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }

        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
        @Override protected int getAnalogOutputSignal(BlockState s, Level l, BlockPos pos) {
            return l.getBlockEntity(pos) instanceof Battery be ? (be.magazine.getCount() * 15 + 63) / 64 : 0;
        }
        @Override protected void onRemove(BlockState s, Level l, BlockPos pos, BlockState next, boolean moving) {
            if (!s.is(next.getBlock()) && !l.isClientSide && l.getBlockEntity(pos) instanceof Battery be) {
                Block.popResource(l, pos, be.unload());
                if (be.focused()) Block.popResource(l,pos,be.unfocus());
            }
            super.onRemove(s,l,pos,next,moving);
        }
    }

    public static final class Battery extends BlockEntity implements IEnergyStorage, IItemHandler, plan.sencly.TieredPower.PriorityLoad {
        @Override public int distributionPriority() { return OutpostService.priority(this,RADIUS); }
        private final DefensePolicy.Gate grid=new DefensePolicy.Gate();
        private final DefensePolicy.Patrol patrol=new DefensePolicy.Patrol();
        private int energy;
        private ItemStack magazine = ItemStack.EMPTY;
        private ItemStack lens = ItemStack.EMPTY;
        boolean lensVisible;
        long lastShot = Long.MIN_VALUE;
        boolean focused() { return !lens.isEmpty(); }

        boolean install(ItemStack stack) {
            if (focused() || !stack.is(DysonSwarm.GRAVITON_LENS.get()) || isRemoved()) return false;
            lens=stack.copyWithCount(1);
            updateOptics();
            return true;
        }

        private ItemStack unfocus() {
            var out=lens;
            lens=ItemStack.EMPTY;
            updateOptics();
            return out;
        }

        private void updateOptics() {
            setChanged();
            if (level instanceof ServerLevel sl && sl.getBlockState(worldPosition).is(BLOCK.get()))
                sl.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        }

        Vec3 aim = new Vec3(0, 0, -1);

        public Battery(BlockPos pos, BlockState state) { super(TYPE.get(),pos,state); }

        int rounds() { return magazine.getCount(); }
        int available() {
            if (isRemoved() || level == null || !level.hasChunksAt(worldPosition.offset(-1,0,-1),worldPosition.offset(1,0,1))
                    || level.hasNeighborSignal(worldPosition)) return 0;
            return Math.min(magazine.getCount(),energy/COST);
        }

        String stateKey() {
            String mode="offline";
            if (level instanceof ServerLevel sl && (sl.dimension() == Level.OVERWORLD
                    || sl.dimension().location().toString().startsWith(plan.sencly.SectorAtlas.PREFIX))) {
                var route = Route.get(sl);
                if (route.front != null && route.front.distSqr(worldPosition) <= RADIUS * RADIUS) {
                    mode=!sl.hasChunksAt(worldPosition.offset(-1,0,-1),worldPosition.offset(1,0,1))?"unloaded":
                        sl.hasNeighborSignal(worldPosition)?"muted":magazine.isEmpty()?"ammo":
                        energy<COST?"power":OutpostService.active(route)==null?"standby":"alert";
                }
            }
            return mode;
        }
        Component status(){return status(focused(),stateKey(),rounds(),energy);}
        static Component status(boolean focused,String mode,int stock,int watts){
            return tr(focused?"sentry.focus":"sentry.stats",tr("sentry."+mode),stock,watts,CAPACITY);
        }

        ItemStack unload() {
            var result = magazine;
            magazine = ItemStack.EMPTY;
            setChanged();
            return result;
        }

        boolean engage(ServerLevel sl, Raid raid) {
            long now = sl.getGameTime();
            if (isRemoved() || level != sl || magazine.isEmpty() || energy < COST
                    || worldPosition.distSqr(raid.front) > RADIUS * RADIUS
                    || !DefensePolicy.cooled(now,lastShot,COOLDOWN*DefensePolicy.interval(raid.pressure,true,worldPosition.distSqr(raid.front)))
                    || !patrol.due(now,raid.waveToken,raid.urgent)
                    || !sl.hasChunksAt(worldPosition.offset(-1,0,-1),worldPosition.offset(1,0,1))
                    || sl.hasNeighborSignal(worldPosition)) return false;
            var origin = Vec3.atBottomCenterOf(worldPosition).add(0, PIVOT, 0);
            // The caller sorts by danger to the objective. Never acquire by entity type or tag alone.
            for (Skimmer h : raid.mobs) {
                if (!h.isAlive() || h.level() != sl || h.invulnerableTime > 10 || !h.getTags().contains(Raid.TAG)) continue;
                Vec3 target = h.getBoundingBox().getCenter();
                if (origin.distanceToSqr(target) > RADIUS * RADIUS) continue;
                var path = new net.minecraft.world.phys.AABB(origin, target).inflate(0.001);
                if (!sl.hasChunksAt(BlockPos.containing(path.minX,path.minY,path.minZ),
                        BlockPos.containing(path.maxX,path.maxY,path.maxZ))) continue;
                var trace = new ClipContext(origin, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
                if (sl.clip(trace).getType() != HitResult.Type.MISS) continue;
                patrol.found();
                // In a surge, approaching skimmers jam normal tracking for the first 1.5 seconds.
                if (raid.surge && raid.lifetime > (focused()?118:114)) {
                    if (raid.lifetime % 2 == 0) {
                        aim = target.subtract(origin);
                        sl.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
                    }
                    return false;
                }
                boolean focus=focused() && h.getHealth()>10 && energy>=3*COST;
                if (!h.hurt(sl.damageSources().generic(), focus?22f:10f)) continue;
                int price=focus?3*COST:COST;
                energy -= price;
                raid.spent += price;
                magazine.shrink(1);
                if (magazine.isEmpty()) magazine = ItemStack.EMPTY;
                aim = target.subtract(origin);
                lastShot = now;
                setChanged();
                sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
                sl.playSound(null, worldPosition, SoundEvents.TRIDENT_THROW.value(), SoundSource.BLOCKS, .55f, 1.75f);
                return true;
            }
            patrol.missed(now,5,raid.signal?10:20);
            return false;
        }

        @Override public int getSlots() { return 1; }
        @Override public int getSlotLimit(int slot) { return slot == 0 ? 64 : 0; }
        @Override public ItemStack getStackInSlot(int slot) { return !isRemoved() && slot == 0 ? magazine : ItemStack.EMPTY; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return !isRemoved() && slot == 0 && stack.is(ROUND.get()); }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (!isItemValid(slot,stack) || (!magazine.isEmpty() && !ItemStack.isSameItemSameComponents(magazine,stack))) return stack;
            int n = Math.min(stack.getCount(), Math.min(getSlotLimit(slot), stack.getMaxStackSize()) - magazine.getCount());
            if (n <= 0) return stack;
            if (!simulate) {
                if (magazine.isEmpty()) magazine = stack.copyWithCount(n); else magazine.grow(n);
                setChanged();
            }
            return stack.copyWithCount(stack.getCount()-n);
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        @Override public int receiveEnergy(int amount, boolean simulate) {
            if (!canReceive() || amount <= 0) return 0;
            int accepted = Math.min(CAPACITY - energy, Math.min(256, amount));
            accepted=OutpostService.intake(level,worldPosition,RADIUS,true,grid,accepted,simulate);
            if (!simulate && accepted > 0) { energy += accepted; setChanged(); }
            return accepted;
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return isRemoved() ? 0 : energy; }
        @Override public int getMaxEnergyStored() { return CAPACITY; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return !isRemoved() && energy < CAPACITY; }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
            super.saveAdditional(tag,lookup);
            tag.putInt("FE",energy);
            if (focused()) tag.put("Lens",lens.save(lookup));
            if (!magazine.isEmpty()) tag.put("Rounds",magazine.save(lookup));
            tag.putLong("LastShot",lastShot);
        }
        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
            super.loadAdditional(tag,lookup);
            if (tag.contains("AimX")) {
                lensVisible=tag.getBoolean("Focused");
                aim = new Vec3(tag.getDouble("AimX"),tag.getDouble("AimY"),tag.getDouble("AimZ"));
            } else {
                lens=ItemStack.parseOptional(lookup,tag.getCompound("Lens"));
                if (!lens.is(DysonSwarm.GRAVITON_LENS.get())) lens=ItemStack.EMPTY;
                else lens.limitSize(1);
                energy = Math.clamp(tag.getInt("FE"),0,CAPACITY);
                magazine = ItemStack.parseOptional(lookup,tag.getCompound("Rounds"));
                if (!magazine.is(ROUND.get())) magazine = ItemStack.EMPTY;
                else magazine.limitSize(Math.min(magazine.getMaxStackSize(),64));
            }
            lastShot = tag.contains("LastShot") ? tag.getLong("LastShot") : Long.MIN_VALUE;
        }
        @Override public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
            var tag = new CompoundTag();
            tag.putLong("LastShot",lastShot);
            tag.putBoolean("Focused",focused());
            tag.putDouble("AimX",aim.x);
            tag.putDouble("AimY",aim.y);
            tag.putDouble("AimZ",aim.z);
            return tag;
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
    }
}
