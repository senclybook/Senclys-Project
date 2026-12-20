package plan.sencly;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

/** One physical inventory shared by the player menu, hoppers and industrial logistics. */
public final class Warehouse {
    private static final String ID = "warehouse";
    private static final int SIZE = 6 * 9;
    static final DeferredBlock<WarehouseBlock> BLOCK = Industry.BLOCKS.registerBlock(ID,
        WarehouseBlock::new, Properties.of().strength(2.5F, 6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    static final DeferredItem<BlockItem> ITEM = Sencly.ITEMS.registerItem(ID, p -> ItemHints.block(BLOCK.get(), p, ID));
    public static final DeferredBlock<WarehouseBlock> CRATE=Industry.BLOCKS.registerBlock("construction_crate",
        WarehouseBlock::new,Properties.of().strength(3.5F,8).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    static final DeferredItem<BlockItem> CRATE_ITEM=Sencly.ITEMS.registerItem("construction_crate",p->ItemHints.block(CRATE.get(),p,"construction_crate"));
    static final DeferredBlock<WarehouseBlock> HANDOFF=Industry.BLOCKS.registerBlock("handoff",
        WarehouseBlock::new,Properties.of().strength(2.5F,6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    static final DeferredItem<BlockItem> HANDOFF_ITEM=Sencly.ITEMS.registerItem("handoff",
        p->ItemHints.block(HANDOFF.get(),p,"handoff"));
    static final Supplier<BlockEntityType<Stock>> TYPE = Industry.TYPES.register(ID,
        () -> BlockEntityType.Builder.of(Stock::new, BLOCK.get(),CRATE.get(),HANDOFF.get()).build(null));

    static void register(IEventBus bus) {
        bus.addListener(Warehouse::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TYPE.get(), (stock, side) -> stock.handler);
    }

    public static class WarehouseBlock extends Block implements EntityBlock {
        protected WarehouseBlock(Properties properties) { super(properties); }

        @Override public Stock newBlockEntity(BlockPos pos, BlockState state) {
            return new Stock(pos, state);
        }

        @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,net.minecraft.world.entity.LivingEntity owner,ItemStack stack){
            if(owner instanceof net.minecraft.server.level.ServerPlayer player&&level.getBlockEntity(pos) instanceof Stock stock){
                var id=plan.sencly.research.Research.teamId(player);
                if(id!=null){
                    stock.getPersistentData().putUUID("BuilderTeam",id);stock.setChanged();
                    if(state.is(HANDOFF.get())||state.is(BLOCK.get()))FreightOrders.connect(player,stock,false);
                }
            }
        }

        @Override protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
            return level.getBlockEntity(pos) instanceof Stock stock ? stock : null;
        }

        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                           Player player, BlockHitResult hit) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof Stock stock) player.openMenu(stock);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

        @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
            return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
        }

        @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            // Vanilla ignores same-block state updates and notifies nearby comparators on replacement.
            if (!level.isClientSide) Containers.dropContentsOnDestroy(state, next, level, pos);
            super.onRemove(state, level, pos, next, moving);
        }
    }

    public static class Stock extends BaseContainerBlockEntity {
        java.util.UUID owner(){
            var data=getPersistentData();
            return data.hasUUID("BuilderTeam")?data.getUUID("BuilderTeam"):null;
        }
        boolean shuttle(){return getBlockState().is(HANDOFF.get());}
        boolean hub(){return shuttle()||getBlockState().is(BLOCK.get());}
        @Override public void setRemoved(){
            if(level instanceof net.minecraft.server.level.ServerLevel l&&hub()&&owner()!=null&&l.hasChunkAt(worldPosition)
                    &&!l.getBlockState(worldPosition).is(getBlockState().getBlock())&&getPersistentData().hasUUID("PortSeal"))
                FreightNetwork.forget(l.getServer(),getPersistentData().getUUID("PortSeal"));
            super.setRemoved();
        }
        public boolean flightDock(java.util.UUID team){
            var tag=getPersistentData();
            return !isRemoved()&&getBlockState().is(BLOCK.get())&&team!=null&&tag.hasUUID("BuilderTeam")
                &&team.equals(tag.getUUID("BuilderTeam"));
        }
        private final int capacity;
        private NonNullList<ItemStack> items;
        // Neighbours may still hold this capability after the warehouse has been removed.
        private final InvWrapper handler = new InvWrapper(this) {
            @Override public ItemStack getStackInSlot(int slot) {
                return isRemoved() ? ItemStack.EMPTY : super.getStackInSlot(slot);
            }
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                return !isRemoved() && super.isItemValid(slot, stack);
            }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return isRemoved() ? stack : super.insertItem(slot, stack, simulate);
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return isRemoved() ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
            }
            @Override public void setStackInSlot(int slot, ItemStack stack) {
                if (!isRemoved()) super.setStackInSlot(slot, stack);
            }
        };

        Stock(BlockPos pos, BlockState state) { this(TYPE.get(), pos, state, SIZE); }

        protected Stock(BlockEntityType<?> type, BlockPos pos, BlockState state, int capacity) {
            super(type, pos, state);
            this.capacity = capacity;
            items = NonNullList.withSize(capacity, ItemStack.EMPTY);
        }

        public final InvWrapper inventory() { return handler; }

        @Override public void setItem(int index,ItemStack stack){
            super.setItem(index,stack);
            if(stack.isEmpty()||!stack.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA)
                    ||!(level instanceof net.minecraft.server.level.ServerLevel world)
                    ||world.dimension()!=net.minecraft.world.level.Level.OVERWORLD||!flightDock(owner()))return;
            var team=owner();var body=SampleOrigin.code(stack);
            if(body.isBlank()||!plan.sencly.research.Research.hasEvent(world,team,"sample_return"))return;
            var atlas=WorldAtlas.get(world.getServer());
            if(atlas!=null&&atlas.planets().stream().anyMatch(p->!p.home()&&p.code().equals(body)
                    &&plan.sencly.research.Research.hasEvent(world,team,"touchdown_"+p.slot())))
                plan.sencly.research.Research.record(world,team,"sample_stored");
        }

        void writeJade(CompoundTag out) {
            int used = 0, total = 0;
            for (ItemStack s : items) {
                if (!s.isEmpty()) { used++; total += s.getCount(); }
            }
            out.putInt("Used", used);
            out.putInt("Cap", capacity);
            out.putInt("Total", total);
        }

        @Override public int getContainerSize() { return capacity; }
        @Override protected NonNullList<ItemStack> getItems() { return items; }
        @Override protected void setItems(NonNullList<ItemStack> items) { this.items = items; }
        @Override protected Component getDefaultName() { return shuttle()?HANDOFF.get().getName():getBlockState().is(CRATE.get())?CRATE.get().getName():Component.translatable("container.sencly.warehouse"); }

        @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
            return ChestMenu.sixRows(id, inventory, this);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            items = NonNullList.withSize(capacity, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, items, registries);
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            ContainerHelper.saveAllItems(tag, items, registries);
        }
    }
}
