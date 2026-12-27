package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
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
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * Self-contained tiered power generation & orbital Energy Exchanger suite.
 * All generators push natively through PowerGrid.distribute (cables + overhead poles + accumulators).
 */
public final class TieredPower {
    /** Optional for add-on loads. Return 0..2 only while rationing, or -1 to respect the user's setting. */
    public interface PriorityLoad {
        int distributionPriority();
    }

    private TieredPower() {}

    static final int WIND_CAP = PowerMath.WIND_CAP, WIND_PUSH = PowerMath.WIND_PUSH;
    static final int SOLAR_CAP = PowerMath.SOLAR_CAP, SOLAR_PUSH = PowerMath.SOLAR_PUSH;
    static final int THERMAL_CAP = PowerMath.THERMAL_CAP, THERMAL_RATE = PowerMath.THERMAL_RATE, THERMAL_PUSH = PowerMath.THERMAL_PUSH;
    static final int GEO_CAP = 320_000, GEO_PUSH = 3_200;
    static final int CELL_CAP = PowerMath.CELL_CAP, CELL_TRANSFER = PowerMath.CELL_TRANSFER;
    static final int EXCHANGER_CAP = PowerMath.EXCHANGER_CAP, EXCHANGER_RATE = PowerMath.EXCHANGER_RATE;

    private static Properties machineProps() {
        return Properties.of().strength(2.5F, 6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK);
    }

    static final DeferredBlock<WindBlock> WIND_BLOCK = Industry.BLOCKS.registerBlock("wind_turbine", WindBlock::new, machineProps());
    static final DeferredBlock<SolarBlock> SOLAR_BLOCK = Industry.BLOCKS.registerBlock("solar_panel", SolarBlock::new, machineProps());
    static final DeferredBlock<ThermalBlock> THERMAL_BLOCK = Industry.BLOCKS.registerBlock("thermal_generator", ThermalBlock::new, machineProps());
    static final DeferredBlock<GeothermalBlock> GEOTHERMAL_BLOCK = Industry.BLOCKS.registerBlock("geothermal_generator", GeothermalBlock::new, machineProps());
    static final DeferredBlock<ExchangerBlock> EXCHANGER_BLOCK = Industry.BLOCKS.registerBlock("energy_exchanger", ExchangerBlock::new, machineProps());

    static final DeferredItem<BlockItem> WIND_ITEM = Sencly.ITEMS.registerItem("wind_turbine", p -> ItemHints.block(WIND_BLOCK.get(), p, "wind_turbine"));
    static final DeferredItem<BlockItem> SOLAR_ITEM = Sencly.ITEMS.registerItem("solar_panel", p -> ItemHints.block(SOLAR_BLOCK.get(), p, "solar_panel"));
    static final DeferredItem<BlockItem> THERMAL_ITEM = Sencly.ITEMS.registerItem("thermal_generator", p -> ItemHints.block(THERMAL_BLOCK.get(), p, "thermal_generator"));
    static final DeferredItem<BlockItem> GEOTHERMAL_ITEM = Sencly.ITEMS.registerItem("geothermal_generator", p -> ItemHints.block(GEOTHERMAL_BLOCK.get(), p, "geothermal_generator"));
    static final DeferredItem<BlockItem> EXCHANGER_ITEM = Sencly.ITEMS.registerItem("energy_exchanger", p -> ItemHints.block(EXCHANGER_BLOCK.get(), p, "energy_exchanger"));
    static final DeferredItem<EnergyCellItem> ENERGY_CELL = Sencly.ITEMS.registerItem("energy_cell",
        p -> new EnergyCellItem(p.stacksTo(1)));

    static final Supplier<BlockEntityType<WindBE>> WIND_TYPE = Industry.TYPES.register("wind_turbine",
        () -> BlockEntityType.Builder.of(WindBE::new, WIND_BLOCK.get()).build(null));
    static final Supplier<BlockEntityType<SolarBE>> SOLAR_TYPE = Industry.TYPES.register("solar_panel",
        () -> BlockEntityType.Builder.of(SolarBE::new, SOLAR_BLOCK.get()).build(null));
    static final Supplier<BlockEntityType<ThermalBE>> THERMAL_TYPE = Industry.TYPES.register("thermal_generator",
        () -> BlockEntityType.Builder.of(ThermalBE::new, THERMAL_BLOCK.get()).build(null));
    static final Supplier<BlockEntityType<GeothermalBE>> GEOTHERMAL_TYPE = Industry.TYPES.register("geothermal_generator",
        () -> BlockEntityType.Builder.of(GeothermalBE::new, GEOTHERMAL_BLOCK.get()).build(null));
    static final Supplier<BlockEntityType<ExchangerBE>> EXCHANGER_TYPE = Industry.TYPES.register("energy_exchanger",
        () -> BlockEntityType.Builder.of(ExchangerBE::new, EXCHANGER_BLOCK.get()).build(null));

    static void register(IEventBus bus) {
        bus.addListener(TieredPower::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, WIND_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SOLAR_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, THERMAL_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, THERMAL_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, GEOTHERMAL_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, EXCHANGER_TYPE.get(), (be, side) -> be);
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, EXCHANGER_TYPE.get(), (be, side) -> be);
        e.registerItem(Capabilities.EnergyStorage.ITEM, (stack, ctx) -> new CellEnergy(stack), ENERGY_CELL.get());
    }

    // ==================== Pure Power Formulas (delegated to PowerMath) ====================
    public static int windOutput(int y, boolean openSky, boolean raining, boolean thundering) {
        return PowerMath.windOutput(y, openSky, raining, thundering);
    }

    public static int solarOutput(boolean openSky, boolean isDay, boolean raining, boolean thundering) {
        return PowerMath.solarOutput(openSky, isDay, raining, thundering);
    }

    /** Returns burn ticks at THERMAL_RATE (180 FE/t) for supported high-density solid/chemical fuels, or 0 if unsupported. */
    public static int thermalBurnTicks(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        if (stack.is(Items.COAL) || stack.is(Items.CHARCOAL)) return 80;        // 14,400 FE
        if (stack.is(Items.COAL_BLOCK)) return 800;                              // 144,000 FE
        if (stack.is(Items.BLAZE_ROD)) return 300;                               // 54,000 FE
        if (stack.is(Items.DRIED_KELP_BLOCK)) return 100;                        // 18,000 FE
        if (stack.is(ChemicalTower.GRAPHITE.get())) return 200;                  // 36,000 FE (2.5x coal)
        if (stack.is(ChemicalTower.REFINED_FUEL.get())) return 500;              // 90,000 FE (6.25x coal)
        return 0;
    }

    // ==================== Industrial Energy Cell Item ====================
    public static int getCellEnergy(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? 0 : Math.clamp(data.copyTag().getInt("Energy"), 0, CELL_CAP);
    }

    public static void setCellEnergy(ItemStack stack, int energy) {
        int clamped = Math.clamp(energy, 0, CELL_CAP);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("Energy", clamped));
    }

    static final class EnergyCellItem extends Item {
        EnergyCellItem(Properties p) { super(p); }
        @Override public boolean isBarVisible(ItemStack stack) { return getCellEnergy(stack) > 0; }
        @Override public int getBarWidth(ItemStack stack) { return Math.round(13.0f * getCellEnergy(stack) / CELL_CAP); }
        @Override public int getBarColor(ItemStack stack) {
            float ratio = (float) getCellEnergy(stack) / CELL_CAP;
            return ratio > 0.5f ? 0x59eedc : ratio > 0.2f ? 0xffcb72 : 0xff7055;
        }
        @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
            out.add(Component.translatable("tip.sencly.energy_cell.charge", getCellEnergy(stack), CELL_CAP)
                .withStyle(net.minecraft.ChatFormatting.GOLD));
            ItemHints.append(out, "energy_cell");
        }
    }

    private record CellEnergy(ItemStack stack) implements IEnergyStorage {
        @Override public int receiveEnergy(int maxReceive, boolean simulate) {
            int stored = getCellEnergy(stack);
            int accepted = Math.min(Math.max(0, maxReceive), Math.min(CELL_CAP - stored, CELL_TRANSFER));
            if (accepted > 0 && !simulate) setCellEnergy(stack, stored + accepted);
            return accepted;
        }
        @Override public int extractEnergy(int maxExtract, boolean simulate) {
            int stored = getCellEnergy(stack);
            int taken = Math.min(Math.max(0, maxExtract), Math.min(stored, CELL_TRANSFER));
            if (taken > 0 && !simulate) setCellEnergy(stack, stored - taken);
            return taken;
        }
        @Override public int getEnergyStored() { return getCellEnergy(stack); }
        @Override public int getMaxEnergyStored() { return CELL_CAP; }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return true; }
    }

    // ==================== Shared Generator Base ====================
    abstract static class GeneratorBE extends BlockEntity implements IEnergyStorage {
        protected int stored, lastOutput;
        protected java.util.UUID team;
        private boolean dispatching;
        private long transferTick = Long.MIN_VALUE;
        private int sentThisTick;

        GeneratorBE(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

        void bind(net.minecraft.server.level.ServerPlayer sp) {
            if (team == null) {
                var id = plan.sencly.research.Research.teamId(sp);
                if (id != null) { team = id; setChanged(); }
            }
        }

        abstract int capacity();
        abstract int pushRate();
        abstract int produce(ServerLevel world);

        void writeJade(CompoundTag tag) {
            tag.putInt("FE", stored);
            tag.putInt("Cap", capacity());
            tag.putInt("Out", lastOutput);
        }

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

        protected void tickServer(ServerLevel world) {
            if (isRemoved() || dispatching) return;
            int made = world.hasNeighborSignal(worldPosition) ? 0 : Math.min(capacity() - stored, produce(world));
            lastOutput = made;
            if (made > 0) stored += made;
            int offered = extractEnergy(pushRate(), true);
            int sent = 0;
            if (offered > 0) {
                dispatching = true;
                try {
                    sent = Math.clamp(PowerGrid.distribute(world, worldPosition, offered), 0, offered);
                    if (sent > 0) debit(sent);
                } finally {
                    dispatching = false;
                }
            }
            if (made > 0 || sent > 0) FactoryTelemetry.power(world, team, made, sent);
            if (made > 0 && sent == 0) setChanged();
        }

        @Override public int getEnergyStored() { return stored; }
        @Override public int getMaxEnergyStored() { return capacity(); }
        @Override public boolean canReceive() { return false; }
        @Override public boolean canExtract() { return true; }
        @Override public int receiveEnergy(int amount, boolean simulate) { return 0; }
        @Override public int extractEnergy(int amount, boolean simulate) {
            if (amount <= 0 || dispatching || isRemoved() || stored == 0 || !(level instanceof ServerLevel server)) return 0;
            int budget = transferTick == level.getGameTime() ? pushRate() - sentThisTick : pushRate();
            int moved = Math.min(budget, Math.min(stored, amount));
            if (!simulate && moved > 0) {
                debit(moved);
                FactoryTelemetry.power(server, team, 0, moved);
            }
            return moved;
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            team = tag.hasUUID("Team") ? tag.getUUID("Team") : null;
            stored = Math.clamp(tag.getInt("Energy"), 0, capacity());
            lastOutput = Math.max(0, tag.getInt("LastOut"));
            transferTick = tag.getLong("TransferTick");
            sentThisTick = Math.clamp(tag.getInt("Sent"), 0, pushRate());
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            if (team != null) tag.putUUID("Team", team);
            tag.putInt("Energy", stored);
            tag.putInt("LastOut", lastOutput);
            tag.putLong("TransferTick", transferTick);
            tag.putInt("Sent", sentThisTick);
        }
    }

    // ==================== 1. Wind Turbine ====================
    static final class WindBlock extends Block implements EntityBlock {
        WindBlock(Properties p) { super(p); }
        @Override public WindBE newBlockEntity(BlockPos pos, BlockState state) { return new WindBE(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != WIND_TYPE.get() ? null : (w, p, st, be) -> ((WindBE) be).tickServer((ServerLevel) w);
        }
        @Override public void setPlacedBy(Level l, BlockPos pos, BlockState s, net.minecraft.world.entity.LivingEntity o, ItemStack st) {
            if (o instanceof net.minecraft.server.level.ServerPlayer sp && l.getBlockEntity(pos) instanceof GeneratorBE be) be.bind(sp);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult h) {
            if (!p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (!l.isClientSide && l.getBlockEntity(pos) instanceof WindBE be) {
                if (p instanceof net.minecraft.server.level.ServerPlayer sp) be.bind(sp);
                var msg = Component.translatable("message.sencly.wind_turbine.status",
                    be.lastOutput, pos.getY(), be.stored, WIND_CAP);
                if (l.hasNeighborSignal(pos)) {
                    msg = msg.append(" · ").append(Component.translatable("plant.sencly.state.paused"));
                }
                p.displayClientMessage(msg, true);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    static final class WindBE extends GeneratorBE {
        WindBE(BlockPos pos, BlockState state) { super(WIND_TYPE.get(), pos, state); }
        @Override int capacity() { return WIND_CAP; }
        @Override int pushRate() { return WIND_PUSH; }
        @Override int produce(ServerLevel world) {
            if (stored >= WIND_CAP) return 0;
            boolean open = world.canSeeSky(worldPosition.above()) && world.isEmptyBlock(worldPosition.above());
            int output=windOutput(worldPosition.getY(),open,world.isRaining(),world.isThundering());
            var planet=WorldAtlas.planet(world).orElse(null);
            return planet==null||planet.home()?output:Math.round(output*planet.wind()/1000f);
        }
        @Override void writeJade(CompoundTag tag) {
            super.writeJade(tag);
            tag.putString("Kind", "wind");
            tag.putInt("Y", worldPosition.getY());
        }
    }

    // ==================== 2. Solar Panel ====================
    static final class SolarBlock extends Block implements EntityBlock {
        SolarBlock(Properties p) { super(p); }
        @Override public SolarBE newBlockEntity(BlockPos pos, BlockState state) { return new SolarBE(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != SOLAR_TYPE.get() ? null : (w, p, st, be) -> ((SolarBE) be).tickServer((ServerLevel) w);
        }
        @Override public void setPlacedBy(Level l, BlockPos pos, BlockState s, net.minecraft.world.entity.LivingEntity o, ItemStack st) {
            if (o instanceof net.minecraft.server.level.ServerPlayer sp && l.getBlockEntity(pos) instanceof GeneratorBE be) be.bind(sp);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult h) {
            if (!p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (!l.isClientSide && l.getBlockEntity(pos) instanceof SolarBE be) {
                if (p instanceof net.minecraft.server.level.ServerPlayer sp) be.bind(sp);
                var msg = Component.translatable("message.sencly.solar_panel.status",
                    be.lastOutput, be.stored, SOLAR_CAP);
                if (l.hasNeighborSignal(pos)) {
                    msg = msg.append(" · ").append(Component.translatable("plant.sencly.state.paused"));
                }
                p.displayClientMessage(msg, true);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    static final class SolarBE extends GeneratorBE {
        SolarBE(BlockPos pos, BlockState state) { super(SOLAR_TYPE.get(), pos, state); }
        @Override int capacity() { return SOLAR_CAP; }
        @Override int pushRate() { return SOLAR_PUSH; }
        @Override int produce(ServerLevel world) {
            if (stored >= SOLAR_CAP) return 0;
            boolean sky = world.dimensionType().hasSkyLight() && world.canSeeSky(worldPosition.above());
            int output=solarOutput(sky,world.isDay(),world.isRaining(),world.isThundering());
            var planet=WorldAtlas.planet(world).orElse(null);
            return planet==null||planet.home()?output:Math.round(output*planet.surfaceLight()/1000f);
        }
        @Override void writeJade(CompoundTag tag) {
            super.writeJade(tag);
            tag.putString("Kind", "solar");
        }
    }

    // ==================== 3. High-Output Thermal Generator ====================
    static final class ThermalBlock extends Block implements EntityBlock {
        ThermalBlock(Properties p) { super(p); }
        @Override public ThermalBE newBlockEntity(BlockPos pos, BlockState state) { return new ThermalBE(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != THERMAL_TYPE.get() ? null : (w, p, st, be) -> ((ThermalBE) be).tickServer((ServerLevel) w);
        }
        @Override public void setPlacedBy(Level l, BlockPos pos, BlockState s, net.minecraft.world.entity.LivingEntity o, ItemStack st) {
            if (o instanceof net.minecraft.server.level.ServerPlayer sp && l.getBlockEntity(pos) instanceof GeneratorBE be) be.bind(sp);
        }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos pos,
                Player p, InteractionHand hand, BlockHitResult hit) {
            if (thermalBurnTicks(stack) <= 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!l.isClientSide && l.getBlockEntity(pos) instanceof ThermalBE be) {
                if (p instanceof net.minecraft.server.level.ServerPlayer sp) be.bind(sp);
                int accepted = stack.getCount() - be.insertItem(0, stack, false).getCount();
                if (accepted == 0) p.displayClientMessage(Component.translatable("message.sencly.coal_generator.full"), true);
                else {
                    stack.consume(accepted, p);
                    be.report(p);
                }
            }
            return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult h) {
            if (!p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (!l.isClientSide && l.getBlockEntity(pos) instanceof ThermalBE be) be.report(p);
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected void onRemove(BlockState s, Level l, BlockPos pos, BlockState next, boolean moving) {
            if (!l.isClientSide && !next.is(this) && l.getBlockEntity(pos) instanceof ThermalBE be && !be.fuel.isEmpty()) {
                ItemStack drop = be.fuel;
                be.fuel = ItemStack.EMPTY;
                Containers.dropItemStack(l, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, drop);
            }
            super.onRemove(s, l, pos, next, moving);
        }
    }

    static final class ThermalBE extends GeneratorBE implements IItemHandler {
        ItemStack fuel = ItemStack.EMPTY;
        int remaining;

        ThermalBE(BlockPos pos, BlockState state) { super(THERMAL_TYPE.get(), pos, state); }
        @Override int capacity() { return THERMAL_CAP; }
        @Override int pushRate() { return THERMAL_PUSH; }

        void report(Player p) {
            var msg = Component.translatable("message.sencly.thermal_generator.status",
                lastOutput, stored, THERMAL_CAP, fuel.getCount(), remaining);
            if (level != null && level.hasNeighborSignal(worldPosition)) {
                msg = msg.append(" · ").append(Component.translatable("plant.sencly.state.paused"));
            }
            p.displayClientMessage(msg, true);
        }

        @Override int produce(ServerLevel world) {
            if (stored > THERMAL_CAP - THERMAL_RATE) return 0;
            if (remaining <= 0) {
                int ticks = thermalBurnTicks(fuel);
                if (ticks <= 0) return 0;
                var consumed = fuel.getItem();
                fuel.shrink(1);
                remaining = ticks;
                FactoryTelemetry.consumed(world, team, consumed, 1);
                UtilityFeedback.burn(world, worldPosition, true);
            }
            remaining--;
            if ((world.getGameTime() + worldPosition.hashCode()) % 60 == 0) {
                UtilityFeedback.burn(world, worldPosition, false);
            }
            return THERMAL_RATE;
        }

        @Override void writeJade(CompoundTag tag) {
            super.writeJade(tag);
            tag.putString("Kind", "thermal");
            tag.putInt("Fuel", fuel.getCount());
            tag.putInt("Burn", remaining);
        }

        @Override public int getSlots() { return 1; }
        @Override public int getSlotLimit(int slot) { return slot == 0 ? 64 : 0; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return slot == 0 && thermalBurnTicks(stack) > 0; }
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

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            remaining = Math.max(0, tag.getInt("BurnTicks"));
            fuel = ItemStack.parseOptional(reg, tag.getCompound("Fuel"));
            if (thermalBurnTicks(fuel) <= 0) fuel = ItemStack.EMPTY;
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            tag.putInt("BurnTicks", remaining);
            if (!fuel.isEmpty()) tag.put("Fuel", fuel.save(reg));
        }
    }

    // ==================== 3b. Geothermal Power Station (Zero-Fuel Exoplanet Vent Power) ====================
    static final class GeothermalBlock extends Block implements EntityBlock {
        GeothermalBlock(Properties p) { super(p); }
        @Override public GeothermalBE newBlockEntity(BlockPos pos, BlockState state) { return new GeothermalBE(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != GEOTHERMAL_TYPE.get() ? null : (w, p, st, be) -> ((GeothermalBE) be).tickServer((ServerLevel) w);
        }
        @Override public void setPlacedBy(Level l, BlockPos pos, BlockState s, net.minecraft.world.entity.LivingEntity o, ItemStack st) {
            if (o instanceof net.minecraft.server.level.ServerPlayer sp && l.getBlockEntity(pos) instanceof GeneratorBE be) be.bind(sp);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult h) {
            if (!p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (!l.isClientSide && l.getBlockEntity(pos) instanceof GeothermalBE be) {
                if (p instanceof net.minecraft.server.level.ServerPlayer sp) be.bind(sp);
                var msg = Component.translatable("message.sencly.geothermal.status",
                    be.lastOutput, be.stored, GEO_CAP);
                BlockState below = l.getBlockState(pos.below());
                if (!below.is(Industry.GEOTHERMAL_VENT.get()) && !below.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) {
                    msg = msg.append(" · ").append(Component.translatable("message.sencly.geothermal.no_vent"));
                }
                if (l.hasNeighborSignal(pos)) {
                    msg = msg.append(" · ").append(Component.translatable("plant.sencly.state.paused"));
                }
                p.displayClientMessage(msg, true);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    static final class GeothermalBE extends GeneratorBE {
        GeothermalBE(BlockPos pos, BlockState state) { super(GEOTHERMAL_TYPE.get(), pos, state); }
        @Override int capacity() { return GEO_CAP; }
        @Override int pushRate() { return GEO_PUSH; }
        @Override int produce(ServerLevel world) {
            if (stored >= GEO_CAP) return 0;
            BlockState below = world.getBlockState(worldPosition.below());
            int out;
            if (below.is(Industry.GEOTHERMAL_VENT.get())) {
                var planet = WorldAtlas.planet(world).orElse(null);
                int kelvin = planet != null ? planet.kelvin() : 320;
                out = Math.clamp(Math.round(1200f * kelvin / 300f), 1200, 2400);
            } else if (below.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) {
                out = 300;
            } else {
                return 0;
            }
            if (team != null && world.getGameTime() % 40 == 0) {
                plan.sencly.research.Research.record(world, team, "geothermal_power");
            }
            return out;
        }
        @Override void writeJade(CompoundTag tag) {
            super.writeJade(tag);
            tag.putString("Kind", "geothermal");
        }
    }

    // ==================== 4. DSP-Style Energy Exchanger (Charge / Discharge Industrial Batteries) ====================
    static final class ExchangerBlock extends Block implements EntityBlock {
        ExchangerBlock(Properties p) { super(p); }
        @Override public ExchangerBE newBlockEntity(BlockPos pos, BlockState state) { return new ExchangerBE(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != EXCHANGER_TYPE.get() ? null : (w, p, st, be) -> ((ExchangerBE) be).tickServer((ServerLevel) w);
        }
        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos pos,
                Player p, InteractionHand hand, BlockHitResult hit) {
            if (!stack.is(ENERGY_CELL.get())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!l.isClientSide && l.getBlockEntity(pos) instanceof ExchangerBE be) {
                if (be.cell.isEmpty()) {
                    be.cell = stack.split(1);
                    be.setChanged();
                    be.report(p);
                } else {
                    ItemStack old = be.cell;
                    be.cell = stack.split(1);
                    be.setChanged();
                    if (!p.getInventory().add(old)) p.drop(old, false);
                    be.report(p);
                }
            }
            return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult h) {
            if (!p.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (!l.isClientSide && l.getBlockEntity(pos) instanceof ExchangerBE be) {
                if (p.isShiftKeyDown()) {
                    be.dischargeMode = !be.dischargeMode;
                    be.setChanged();
                    be.report(p);
                } else if (!be.cell.isEmpty()) {
                    ItemStack out = be.cell;
                    be.cell = ItemStack.EMPTY;
                    be.setChanged();
                    if (!p.getInventory().add(out)) p.drop(out, false);
                    be.report(p);
                } else {
                    be.report(p);
                }
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
        @Override protected void onRemove(BlockState s, Level l, BlockPos pos, BlockState next, boolean moving) {
            if (!l.isClientSide && !next.is(this) && l.getBlockEntity(pos) instanceof ExchangerBE be && !be.cell.isEmpty()) {
                ItemStack drop = be.cell;
                be.cell = ItemStack.EMPTY;
                Containers.dropItemStack(l, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, drop);
            }
            super.onRemove(s, l, pos, next, moving);
        }
    }

    static final class ExchangerBE extends BlockEntity implements IEnergyStorage, IItemHandler {
        ItemStack cell = ItemStack.EMPTY;
        boolean dischargeMode;
        int buffer;
        private boolean dispatching;
        private long externalTick = Long.MIN_VALUE;
        private int externalIn, externalOut;

        private int externalBudget(boolean input) {
            return level instanceof ServerLevel && !isRemoved()
                ? PowerMath.exchangerBudget(externalTick, level.getGameTime(), input ? externalIn : externalOut) : 0;
        }

        private void transferExternal(int change) {
            long now = level.getGameTime();
            if (externalTick != now) {
                externalTick = now;
                externalIn = externalOut = 0;
            }
            if (change > 0) externalIn += change;
            else externalOut -= change;
            buffer += change;
            setChanged();
        }

        ExchangerBE(BlockPos pos, BlockState state) { super(EXCHANGER_TYPE.get(), pos, state); }

        void report(Player p) {
            String modeKey = dischargeMode ? "message.sencly.energy_exchanger.discharge" : "message.sencly.energy_exchanger.charge";
            int cellFe = cell.isEmpty() ? -1 : getCellEnergy(cell);
            p.displayClientMessage(Component.translatable(modeKey,
                cellFe < 0 ? tr("dock.missing") : cellFe + "/" + CELL_CAP + " FE", buffer, EXCHANGER_CAP), true);
        }

        void writeJade(CompoundTag tag) {
            tag.putString("Kind", "exchanger");
            tag.putBoolean("Discharge", dischargeMode);
            tag.putInt("FE", buffer);
            tag.putInt("Cap", EXCHANGER_CAP);
            tag.putInt("CellFE", cell.isEmpty() ? -1 : getCellEnergy(cell));
        }

        void tickServer(ServerLevel world) {
            if (isRemoved() || dispatching || world.hasNeighborSignal(worldPosition)) return;
            boolean dirty = false;
            if (!dischargeMode) {
                // CHARGE MODE: push internal buffer into inserted battery cell
                if (!cell.isEmpty() && buffer > 0) {
                    int stored = getCellEnergy(cell);
                    int move = Math.min(EXCHANGER_RATE, Math.min(buffer, CELL_CAP - stored));
                    if (move > 0) {
                        setCellEnergy(cell, stored + move);
                        buffer -= move;
                        dirty = true;
                    }
                }
            } else {
                // DISCHARGE MODE: drain inserted battery cell into buffer, then distribute to local grid
                if (!cell.isEmpty() && buffer < EXCHANGER_CAP) {
                    int stored = getCellEnergy(cell);
                    int move = Math.min(EXCHANGER_RATE, Math.min(stored, EXCHANGER_CAP - buffer));
                    if (move > 0) {
                        setCellEnergy(cell, stored - move);
                        buffer += move;
                        dirty = true;
                    }
                }
                int offer = Math.min(externalBudget(false), buffer);
                if (offer > 0) {
                    dispatching = true;
                    try {
                        int sent = Mth.clamp(PowerGrid.distribute(world, worldPosition, offer), 0, offer);
                        if (sent > 0) transferExternal(-sent);
                    } finally {
                        dispatching = false;
                    }
                }
            }
            if (dirty) setChanged();
        }

        @Override public int receiveEnergy(int maxReceive, boolean simulate) {
            if (dischargeMode || dispatching || maxReceive <= 0) return 0;
            int accepted = Math.min(maxReceive, Math.min(EXCHANGER_CAP - buffer, externalBudget(true)));
            if (accepted > 0 && !simulate) transferExternal(accepted);
            return accepted;
        }
        @Override public int extractEnergy(int maxExtract, boolean simulate) {
            if (!dischargeMode || dispatching || maxExtract <= 0) return 0;
            int taken = Math.min(maxExtract, Math.min(buffer, externalBudget(false)));
            if (taken > 0 && !simulate) transferExternal(-taken);
            return taken;
        }
        @Override public int getEnergyStored() { return buffer; }
        @Override public int getMaxEnergyStored() { return EXCHANGER_CAP; }
        @Override public boolean canExtract() { return dischargeMode; }
        @Override public boolean canReceive() { return !dischargeMode; }

        // Belt/hopper automation: only extracts COMPLETED cells (full in charge mode, empty in discharge mode)!
        @Override public int getSlots() { return 1; }
        @Override public int getSlotLimit(int slot) { return 1; }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            if (slot != 0 || !stack.is(ENERGY_CELL.get())) return false;
            int e = getCellEnergy(stack);
            return dischargeMode ? e > 0 : e < CELL_CAP;
        }
        @Override public ItemStack getStackInSlot(int slot) { return slot == 0 ? cell.copy() : ItemStack.EMPTY; }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (slot != 0 || !cell.isEmpty() || !isItemValid(slot, stack)) return stack;
            if (!simulate) {
                cell = stack.copyWithCount(1);
                setChanged();
            }
            return stack.getCount() == 1 ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - 1);
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (slot != 0 || amount <= 0 || cell.isEmpty()) return ItemStack.EMPTY;
            int e = getCellEnergy(cell);
            boolean ready = dischargeMode ? e == 0 : e >= CELL_CAP;
            if (!ready) return ItemStack.EMPTY;
            ItemStack out = cell.copy();
            if (!simulate) {
                cell = ItemStack.EMPTY;
                setChanged();
            }
            return out;
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            dischargeMode = tag.getBoolean("Discharge");
            buffer = Math.clamp(tag.getInt("Energy"), 0, EXCHANGER_CAP);
            externalTick = tag.contains("ExternalTick") ? tag.getLong("ExternalTick") : Long.MIN_VALUE;
            externalIn = Math.clamp(tag.getInt("ExternalIn"), 0, EXCHANGER_RATE);
            externalOut = Math.clamp(tag.getInt("ExternalOut"), 0, EXCHANGER_RATE);
            cell = ItemStack.parseOptional(reg, tag.getCompound("Cell"));
            if (!cell.is(ENERGY_CELL.get())) cell = ItemStack.EMPTY;
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            tag.putBoolean("Discharge", dischargeMode);
            tag.putInt("Energy", buffer);
            if (externalTick != Long.MIN_VALUE) {
                tag.putLong("ExternalTick", externalTick);
                tag.putInt("ExternalIn", externalIn);
                tag.putInt("ExternalOut", externalOut);
            }
            if (!cell.isEmpty()) tag.put("Cell", cell.save(reg));
        }
    }
}
