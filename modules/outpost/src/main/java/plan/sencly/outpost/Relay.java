package plan.sencly.outpost;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import plan.sencly.Route;
import plan.sencly.SenclyHooks;
import plan.sencly.Warehouse;

/** Any combination of old barrels and new relay stations can form a route. */
public final class Relay {
    static final IntegerProperty ROLE = IntegerProperty.create("role", 0, 3);
    public static final DeferredBlock<Platform> BLOCK = ArcSentry.BLOCKS.registerBlock("relay", Platform::new,
        Properties.of().strength(3,7).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK)
            .lightLevel(s -> switch(s.getValue(ROLE)) { case 0 -> 3; case 3 -> 12; default -> 8; }));
    public static final DeferredItem<BlockItem> ITEM = ArcSentry.ITEMS.registerItem("relay", p -> new BlockItem(BLOCK.get(),p) {
        @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("tip.sencly_outpost.relay").withStyle(ChatFormatting.AQUA));
            lines.add(Component.translatable("tip.sencly_outpost.command").withStyle(ChatFormatting.GRAY));
        }
    });
    static final Supplier<BlockEntityType<Station>> TYPE = ArcSentry.TYPES.register("relay",
        () -> BlockEntityType.Builder.of(Station::new, BLOCK.get()).build(null));

    static void register(IEventBus bus) {
        bus.addListener((RegisterCapabilitiesEvent event) ->
            event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, TYPE.get(), (stock,side)->stock));
        bus.addListener((RegisterCapabilitiesEvent event) ->
            event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TYPE.get(), (stock, side) ->
                side!=null && side.getAxis().isHorizontal() ? stock.ammo : stock.inventory()));
    }

    static void refresh(ServerLevel level, Route route, BlockPos pos) {
        if (pos == null || !level.hasChunkAt(pos)) return;
        var state = level.getBlockState(pos);
        if (!state.is(BLOCK.get())) return;
        int role = 0;
        if (level.dimension() == Level.OVERWORLD || level.dimension().location().toString().startsWith(plan.sencly.SectorAtlas.PREFIX)) {
            if (pos.equals(route.front)) role = route.activeRaid == null ? 2 : 3;
            else if (pos.equals(route.home)) role = 1;
        }
        if (role != state.getValue(ROLE)) level.setBlock(pos, state.setValue(ROLE,role), Block.UPDATE_CLIENTS);
    }

    public static final class Platform extends Warehouse.WarehouseBlock implements SenclyHooks.Station {
        Platform(Properties properties) { super(properties); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(ROLE);
        }
        @Override public Station newBlockEntity(BlockPos pos, BlockState state) { return new Station(pos,state); }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            refresh(level, Route.get(level), pos);
        }
    }

    public static final class Station extends Warehouse.Stock implements IEnergyStorage, plan.sencly.TieredPower.PriorityLoad {
        @Override public int distributionPriority() { return OutpostService.priority(this,0); }
        private static final int CAPACITY=2000;
        private int signal;
        boolean pulse() {
            if (signal<DefensePolicy.RELAY_COST) return false;
            signal-=DefensePolicy.RELAY_COST;
            setChanged();
            return true;
        }
        @Override public int receiveEnergy(int request,boolean simulate) {
            if (!canReceive()) return 0;
            int n=Math.clamp(request,0,CAPACITY-signal);
            if(n>0 && !simulate) { signal+=n; setChanged(); }
            return n;
        }
        @Override public boolean canReceive() { return !isRemoved() && getBlockState().getValue(ROLE)>=2 && signal<CAPACITY; }
        @Override public int getEnergyStored() { return signal; }
        @Override public int getMaxEnergyStored() { return CAPACITY; }
        @Override public boolean canExtract() { return false; }
        @Override public int extractEnergy(int request,boolean simulate) { return 0; }
        // A side-fed belt can draw ammunition without jamming on the shield reserve.
        private final InvWrapper ammo = new InvWrapper(this) {
            @Override public ItemStack getStackInSlot(int slot) { return inventory().getStackInSlot(slot); }
            @Override public boolean isItemValid(int slot,ItemStack stack) { return inventory().isItemValid(slot,stack); }
            @Override public void setStackInSlot(int slot,ItemStack stack) { inventory().setStackInSlot(slot,stack); }
            @Override public ItemStack insertItem(int slot,ItemStack stack,boolean simulate) {
                return inventory().insertItem(slot,stack,simulate);
            }
            @Override public ItemStack extractItem(int slot,int count,boolean simulate) {
                var st = getStackInSlot(slot);
                return (st.is(ArcSentry.ROUND.get()) || st.is(DefenseTurrets.HE_SHELL.get()))
                    ? inventory().extractItem(slot,count,simulate) : ItemStack.EMPTY;
            }
        };
        private String log = "";
        Station(BlockPos pos, BlockState state) { super(TYPE.get(),pos,state,27); }

        @Override protected Component getDefaultName() { return Component.translatable("block.sencly_outpost.relay"); }
        @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) { return ChestMenu.threeRows(id,inv,this); }
        @Override public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel sl) sl.scheduleTick(worldPosition, BLOCK.get(), 1);
        }
        public String log() { return log; }
        void record(String line) { log = line; setChanged(); }
        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registry) {
            super.saveAdditional(tag,registry);
            tag.putInt("SignalFE",signal);
            if (!log.isEmpty()) tag.putString("LastDefense",log);
        }
        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registry) {
            super.loadAdditional(tag,registry);
            signal=Math.clamp(tag.getInt("SignalFE"),0,CAPACITY);
            String line = tag.getString("LastDefense");
            log = line.length() <= 96 ? line : "";
        }
    }
}
