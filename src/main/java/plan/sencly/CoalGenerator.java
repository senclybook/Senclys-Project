package plan.sencly;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

final class CoalGenerator {
    private static final String ID = "coal_generator";
    static final int CAPACITY = 16_000, RATE = 40, BURN_TICKS = 200;
    static final DeferredBlock<GeneratorBlock> BLOCK = Industry.BLOCKS.registerBlock(ID,
        GeneratorBlock::new, Properties.of().strength(2.5F, 6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    static final DeferredItem<BlockItem> ITEM = Sencly.ITEMS.registerItem(ID, p -> ItemHints.block(BLOCK.get(), p, ID));
    static final Supplier<BlockEntityType<Engine>> TYPE = Industry.TYPES.register(ID,
        () -> BlockEntityType.Builder.of(Engine::new, BLOCK.get()).build(null));

    static void register(IEventBus bus) {
        bus.addListener(CoalGenerator::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TYPE.get(), (engine, side) -> engine);
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, TYPE.get(), (engine, side) -> engine);
    }

    private static boolean valid(ItemStack stack) {
        return stack.is(Items.COAL) || stack.is(Items.CHARCOAL);
    }

    static final class GeneratorBlock extends Block implements EntityBlock {
        GeneratorBlock(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(WorkshopVisual.WORKING,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            b.add(WorkshopVisual.WORKING);
        }

        @Override public Engine newBlockEntity(BlockPos pos, BlockState state) { return new Engine(pos, state); }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                               BlockEntityType<T> type) {
            if (level.isClientSide || type != TYPE.get()) return null;
            return (world, pos, block, entity) -> ((Engine) entity).tick((ServerLevel) world);
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity owner, ItemStack stack) {
            if (owner instanceof net.minecraft.server.level.ServerPlayer sp && level.getBlockEntity(pos) instanceof Engine engine) {
                engine.bind(sp);
            }
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!valid(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof Engine engine) {
                if (player instanceof net.minecraft.server.level.ServerPlayer sp) engine.bind(sp);
                int accepted = stack.getCount() - engine.insertItem(0, stack, false).getCount();
                if (accepted == 0) player.displayClientMessage(Component.translatable("message.sencly.coal_generator.full"), true);
                else {
                    stack.consume(accepted, player);
                    engine.report(player);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                           Player player, BlockHitResult hit) {
            if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof Engine engine) engine.report(player);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            if (!level.isClientSide && !next.is(this) && level.getBlockEntity(pos) instanceof Engine engine) {
                ItemStack drop = engine.fuel;
                engine.fuel = ItemStack.EMPTY;
                if (!drop.isEmpty()) Containers.dropItemStack(level, pos.getX()+0.5, pos.getY()+0.5, pos.getZ()+0.5, drop);
            }
            super.onRemove(state, level, pos, next, moving);
        }
    }

    static final class Engine extends BlockEntity implements IEnergyStorage, IItemHandler {
        private ItemStack fuel = ItemStack.EMPTY;
        private java.util.UUID team;
        private int stored, remaining;
        private long lastGenerated = Long.MIN_VALUE;
        private boolean dispatching;
        // Automatic delivery and pulls from all faces share the same per-tick output.
        private long transferTick = Long.MIN_VALUE;
        private int sentThisTick;

        private void debit(int moved) {
            long now = level.getGameTime();
            if (transferTick != now) {
                transferTick = now;
                sentThisTick = 0;
            }
            sentThisTick += moved;
            stored -= moved;
            setChanged();
        }

        Engine(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }

        void bind(net.minecraft.server.level.ServerPlayer sp) {
            if (team == null) {
                var id = plan.sencly.research.Research.teamId(sp);
                if (id != null) { team = id; setChanged(); }
            }
        }

        private void report(Player player) {
            player.displayClientMessage(Component.translatable("message.sencly.coal_generator.status",
                stored, fuel.getCount(), remaining), true);
        }

        void writeJade(CompoundTag out) {
            out.putInt("FE", stored);
            out.putInt("Cap", CAPACITY);
            out.putInt("Fuel", fuel.getCount());
            out.putInt("Burn", remaining);
            boolean redstone = level != null && level.hasNeighborSignal(worldPosition);
            boolean working = !redstone && stored <= CAPACITY - RATE && (remaining > 0 || !fuel.isEmpty());
            out.putBoolean("Redstone", redstone);
            out.putBoolean("Working", working);
        }

        private void tick(ServerLevel world) {
            if (isRemoved() || dispatching) return;
            boolean powered = world.hasNeighborSignal(worldPosition);
            boolean generated = stored <= CAPACITY - RATE && (remaining > 0 || !fuel.isEmpty()) && !powered;
            if (generated) {
                if (remaining == 0) {
                    var consumed = fuel.getItem();
                    fuel.shrink(1);
                    remaining = BURN_TICKS;
                    FactoryTelemetry.consumed(world, team, consumed, 1);
                }
                remaining--;
                stored += RATE;
                lastGenerated = world.getGameTime();
                if (remaining == BURN_TICKS - 1 || (world.getGameTime() + worldPosition.hashCode()) % 60 == 0) {
                    UtilityFeedback.burn(world, worldPosition, remaining == BURN_TICKS - 1);
                }
            }
            // A nearly full buffer may alternate generation and FE delivery; don't flash the lamp every tick.
            // Redstone bypasses the visual fade and stops it immediately.
            boolean fade = !powered && remaining > 0 && lastGenerated != Long.MIN_VALUE
                && world.getGameTime() - lastGenerated < 6;
            WorkshopVisual.set(world,worldPosition,generated || fade);
            int offered = extractEnergy(RATE, true);
            int sent = 0;
            if (offered > 0) {
                // A receiving block may query our FE capability again during its callback.
                dispatching = true;
                try {
                    sent = Math.clamp(PowerGrid.distribute(world, worldPosition, offered), 0, offered);
                    if (sent > 0) debit(sent);
                } finally {
                    dispatching = false;
                }
            }
            if (generated || sent > 0) FactoryTelemetry.power(world, team, generated ? RATE : 0, sent);
            if (generated && sent == 0) setChanged();
        }

        @Override public int getEnergyStored() { return stored; }
        @Override public int getMaxEnergyStored() { return CAPACITY; }
        @Override public boolean canReceive() { return false; }
        @Override public boolean canExtract() { return true; }
        @Override public int receiveEnergy(int amount, boolean simulate) { return 0; }
        @Override public int extractEnergy(int amount, boolean simulate) {
            if (amount <= 0 || dispatching || isRemoved() || stored == 0) return 0;
            if (!(level instanceof ServerLevel server)) return 0;
            int budget = transferTick == level.getGameTime() ? RATE - sentThisTick : RATE;
            int moved = Math.min(budget, Math.min(stored, amount));
            if (!simulate && moved > 0) {
                debit(moved);
                FactoryTelemetry.power(server, team, 0, moved);
            }
            return moved;
        }

        @Override public int getSlots() { return 1; }
        @Override public int getSlotLimit(int slot) { return slot == 0 ? 64 : 0; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return slot == 0 && valid(stack); }
        @Override public ItemStack getStackInSlot(int slot) { return slot == 0 ? fuel.copy() : ItemStack.EMPTY; }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (isRemoved() || stack.isEmpty() || !isItemValid(slot, stack)
                || (!fuel.isEmpty() && !ItemStack.isSameItemSameComponents(fuel, stack))) return stack;
            int room = Math.min(getSlotLimit(slot), stack.getMaxStackSize()) - fuel.getCount();
            if (room <= 0) return stack;
            int accepted = Math.min(room, stack.getCount());
            if (!simulate) {
                fuel = stack.copyWithCount(fuel.getCount() + accepted);
                setChanged();
            }
            return stack.copyWithCount(stack.getCount() - accepted);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            team = tag.hasUUID("Team") ? tag.getUUID("Team") : null;
            transferTick = tag.getLong("TransferTick");
            sentThisTick = Math.clamp(tag.getInt("Sent"), 0, RATE);
            stored = Math.clamp(tag.getInt("Energy"), 0, CAPACITY);
            remaining = Math.clamp(tag.getInt("BurnTicks"), 0, BURN_TICKS);
            fuel = ItemStack.parseOptional(registries, tag.getCompound("Fuel"));
            if (!valid(fuel)) fuel = ItemStack.EMPTY;
            else fuel.limitSize(Math.min(64, fuel.getMaxStackSize()));
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (team != null) tag.putUUID("Team", team);
            tag.putLong("TransferTick", transferTick);
            tag.putInt("Sent", sentThisTick);
            tag.putInt("Energy", stored);
            tag.putInt("BurnTicks", remaining);
            if (!fuel.isEmpty()) tag.put("Fuel", fuel.save(registries));
        }
    }
}
