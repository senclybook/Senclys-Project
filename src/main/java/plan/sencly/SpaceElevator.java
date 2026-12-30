package plan.sencly;

import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import plan.sencly.multiblock.LandmarkModules.Kind;
import plan.sencly.multiblock.LandmarkShapes;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.research.Research;
import static plan.sencly.multiblock.LandmarkModules.*;

/** Orbital freight lift. Only FE that cleared the common Dyson dispatch can leave the output bus. */
public final class SpaceElevator extends LandmarkController {
    private static final int TANK = 32_000;
    private static final int[] GAS_YIELD = {500, 100};
    private static final String[] ORES = {"minecraft:raw_iron", "minecraft:raw_copper", "minecraft:raw_gold",
        "sencly:fire_ice", "sencly:optical_grating", "sencly:spiniform_crystal", "sencly:unipolar_magnet"};
    private final int[] gas = new int[2];
    private final Fluid[] media = {
        BuiltInRegistries.FLUID.get(ResourceLocation.parse("sencly:hydrogen")),
        BuiltInRegistries.FLUID.get(ResourceLocation.parse("sencly:deuterium"))
    };
    private int oreProgress, gasProgress, shipment, orbital, draw, exported;
    private long exportTick = Long.MIN_VALUE;
    private boolean exporting;

    public SpaceElevator(BlockPos pos, BlockState state) {
        super(MultiblockBlocks.ELEVATOR_TYPE.get(), pos, state, ORES.length);
    }
    public static Block controller(BlockBehaviour.Properties properties) { return new Head(properties, false); }
    @Override public MultiblockBlueprint blueprint() { return MultiblockBlueprint.SPACE_ELEVATOR; }
    @Override public int getMaxEnergyStored() { return Math.max(energy, capacity(modules)); }
    @Override public UUID collectorTeam() { return owner; }
    public boolean exporting() { return exporting; }

    /** Query an already loaded hub. No global registration, chunk loading or cross-team effects. */
    public boolean logisticsActive(UUID team, int system) {
        return team != null && team.equals(owner) && system >= 0 && operating() && has(modules, Kind.LOGISTICS)
            && level instanceof ServerLevel world && WorldAtlas.system(world, worldPosition.getX()) == system;
    }

    private void requestPower(ServerLevel world) {
        draw = 0;
        if (!has(modules, Kind.POWER)) return;
        int room = Math.min(MAX_DRAW, capacity(modules) - energy);
        if (room <= 0) return;
        var star = OrbitData.star(world, worldPosition.getX());
        if (star == null) return;
        var data = OrbitData.get(world.getServer());
        for (int layer = 0; layer < star.orbits() && room > 0; layer++) {
            var ring = data.project(owner, star, layer, false);
            if (ring == null || !ring.enabled) continue;
            int ask = request(ring.power(), room);
            if (ask > 0) {
                data.dispatch.submit(world, ring, this, ask);
                room -= ask;
            }
        }
    }

    int credit(ServerLevel world, OrbitData data, DysonLedger.Ring ring, int watts) {
        if (watts <= 0 || level != world || !ready() || !ring.enabled || !has(modules, Kind.POWER)
                || world.hasNeighborSignal(worldPosition) || !moduleIntact(world, Kind.POWER)
                || data.project(owner, OrbitData.star(world, worldPosition.getX()), ring.number, false) != ring)
            return 0;
        int accepted = Math.min(Math.min(watts, MAX_DRAW - draw), request(ring.power(), capacity(modules) - energy));
        if (accepted <= 0) return 0;
        draw += accepted;
        energy += accepted;
        orbital += accepted;
        FactoryTelemetry.power(world, owner, accepted, 0);
        setChanged();
        return accepted;
    }

    @Override public boolean canExtract() {
        return ready() && !exporting && orbital > 0 && has(modules, Kind.POWER)
            && !level.hasNeighborSignal(worldPosition);
    }
    @Override public int extractEnergy(int amount, boolean simulate) {
        if (amount <= 0 || !canExtract() || !(level instanceof ServerLevel world) || !moduleIntact(world, Kind.POWER)) return 0;
        long now = world.getGameTime();
        int left = MAX_DRAW - (exportTick == now ? exported : 0);
        int reserve = elevatorCost(modules, true, true);
        int n = Math.min(Math.min(left, amount), Math.min(orbital, energy - reserve));
        if (n <= 0) return 0;
        if (!simulate) {
            if (exportTick != now) { exportTick = now; exported = 0; }
            exported += n;
            orbital -= n;
            energy -= n;
            FactoryTelemetry.power(world, owner, 0, n);
            setChanged();
        }
        return n;
    }
    @Override public int extractMultiblockEnergy(int amount, boolean simulate) {
        return extractEnergy(amount, simulate);
    }

    private void feedGrid(ServerLevel world) {
        if (!canExtract()) return;
        // Only the bus below the controller is an output. Never feed our own two input hatches.
        var at = worldPosition.below();
        if (!world.hasChunkAt(at) || !(world.getBlockEntity(at) instanceof MultiblockBlocks.EnergyHatchBE bus)) return;
        int offer = bus.extractEnergy(MAX_DRAW, true);
        if (offer <= 0) return;
        int moved;
        exporting = true;
        try { moved = Math.clamp(PowerGrid.distribute(world, at, offer), 0, offer); }
        finally { exporting = false; }
        if (moved > 0) bus.extractEnergy(moved, false);
    }

    @Override boolean operate(ServerLevel world) {
        int index = shipment % 5 == 4 ? 3 + shipment / 5 % 4 : shipment % 3;
        var ore = stock.get(index);
        int yield = index < 3 ? 8 : 2;
        boolean mine = has(modules, Kind.MINE) && (ore.isEmpty() || ore.getComponentsPatch().isEmpty()
            && ore.getCount() <= ore.getMaxStackSize() - yield
            && BuiltInRegistries.ITEM.getKey(ore.getItem()).toString().equals(ORES[index]));
        boolean pull = has(modules, Kind.GAS) && (gas[0] <= TANK - GAS_YIELD[0] || gas[1] <= TANK - GAS_YIELD[1]);
        int cost = elevatorCost(modules, mine, pull);
        boolean powered = energy >= cost;
        if (powered) {
            energy -= cost;
            orbital = Math.min(energy, orbital);
            // 3 and 4 units per tick preserve paid work on either side of a relay change.
            int step = 300 / period(modules);
            if (mine && (oreProgress += step) >= 300) {
                oreProgress -= 300;
                var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(ORES[index]));
                if (ore.isEmpty()) stock.set(index, new ItemStack(item, yield));
                else ore.grow(yield);
                FactoryTelemetry.produced(world, owner, item, yield);
                shipment = (shipment + 1) % 60;
            }
            if (pull && (gasProgress += step) >= 300) {
                gasProgress -= 300;
                for (int i = 0; i < gas.length; i++) if (gas[i] <= TANK - GAS_YIELD[i]) gas[i] += GAS_YIELD[i];
            }
            var front = getBlockState().getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.NORTH);
            UtilityFeedback.elevator(world, worldPosition, worldPosition.relative(front.getOpposite(), LandmarkShapes.ELEVATOR_DEPTH));
            setChanged();
        }
        feedGrid(world);
        requestPower(world);
        return powered;
    }

    private final IFluidHandler outlets = new IFluidHandler() {
        @Override public int getTanks() { return gas.length; }
        @Override public int getTankCapacity(int i) { return i >= 0 && i < gas.length ? TANK : 0; }
        @Override public FluidStack getFluidInTank(int i) {
            return getTankCapacity(i) == 0 || gas[i] <= 0 ? FluidStack.EMPTY : new FluidStack(media[i], gas[i]);
        }
        @Override public boolean isFluidValid(int i, FluidStack stack) { return false; }
        @Override public int fill(FluidStack stack, FluidAction action) { return 0; }
        @Override public FluidStack drain(FluidStack wanted, FluidAction action) {
            if (wanted.isEmpty() || !ready()) return FluidStack.EMPTY;
            for (int i = 0; i < gas.length; i++) {
                var fluid = getFluidInTank(i);
                if (fluid.isEmpty() || !FluidStack.isSameFluidSameComponents(fluid, wanted)) continue;
                int n = Math.min(gas[i], wanted.getAmount());
                if (action.execute()) { gas[i] -= n; setChanged(); }
                return fluid.copyWithAmount(n);
            }
            return FluidStack.EMPTY;
        }
        @Override public FluidStack drain(int n, FluidAction action) {
            if (n <= 0) return FluidStack.EMPTY;
            for (int i = 0; i < gas.length; i++) if (gas[i] > 0)
                return drain(new FluidStack(media[i], n), action);
            return FluidStack.EMPTY;
        }
    };
    @Override public IFluidHandler multiblockFluids(Role role) { return role == Role.GAS_OUT && ready() ? outlets : null; }
    @Override public boolean canDismantle() { return gas[0] == 0 && gas[1] == 0 && super.canDismantle(); }

    @Override Component readout() {
        return note("lift_status", has(modules, Kind.POWER) && !level.hasNeighborSignal(worldPosition) ? draw : 0,
            period(modules), gas[0], gas[1]);
    }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        tag.putInt("OrbitFE", orbital);
        tag.putInt("Mining", oreProgress);
        tag.putInt("Pumping", gasProgress);
        tag.putInt("Shipment", shipment);
        tag.putInt("Hydrogen", gas[0]);
        tag.putInt("Deuterium", gas[1]);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        orbital = Math.clamp(tag.getInt("OrbitFE"), 0, energy);
        oreProgress = Math.clamp(tag.getInt("Mining"), 0, 299);
        gasProgress = Math.clamp(tag.getInt("Pumping"), 0, 299);
        shipment = Math.floorMod(tag.getInt("Shipment"), 60);
        gas[0] = Math.clamp(tag.getInt("Hydrogen"), 0, TANK);
        gas[1] = Math.clamp(tag.getInt("Deuterium"), 0, TANK);
    }
}

/** Common server-side host. The client only needs the normal facing, formed and working states. */
abstract class LandmarkController extends BlockEntity implements MultiblockHost, IEnergyStorage {
    final NonNullList<ItemStack> stock;
    UUID owner;
    int modules, energy;
    private boolean formed;
    // Client-thread only. These weak keys let the chunk renderer follow formation and unloading
    // without scanning chunks for block entities or referencing client classes on the server.
    static final java.util.Set<LandmarkController> CLIENT_HUBS =
        java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private long nextCheck, nextModules, lastRun = Long.MIN_VALUE;
    private record Witness(BlockPos at, Block block) {
        boolean matches(ServerLevel world) {
            var chunk = world.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
            return chunk != null && chunk.getBlockState(at).is(block);
        }
    }
    private Witness[] witnesses = {};
    private Witness[][] towers = {};
    private int cursor;

    LandmarkController(BlockEntityType<?> type, BlockPos pos, BlockState state, int slots) {
        super(type, pos, state);
        stock = NonNullList.withSize(slots, ItemStack.EMPTY);
    }

    static final class Head extends Block implements EntityBlock {
        private final boolean ring;
        Head(BlockBehaviour.Properties properties, boolean ring) {
            super(properties);
            this.ring = ring;
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(WorkshopVisual.FORMED, false).setValue(WorkshopVisual.WORKING, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.HORIZONTAL_FACING, WorkshopVisual.FORMED, WorkshopVisual.WORKING);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
        }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return ring ? new SingularityRing(pos, state) : new SpaceElevator(pos, state);
        }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
            if (world.isClientSide || type != (ring ? MultiblockBlocks.RING_TYPE.get() : MultiblockBlocks.ELEVATOR_TYPE.get())) return null;
            return (level, pos, s, be) -> ((LandmarkController) be).tick((ServerLevel) level);
        }
        @Override public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity who, ItemStack stack) {
            super.setPlacedBy(world, pos, state, who, stack);
            if (who instanceof ServerPlayer p && world.getBlockEntity(pos) instanceof LandmarkController host) {
                host.owner = Research.teamId(p);
                host.setChanged();
            }
        }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player who, BlockHitResult hit) {
            if (who instanceof ServerPlayer p && !p.isSpectator() && level.getBlockEntity(pos) instanceof LandmarkController host
                    && MultiblockHost.editAllowed(p, pos)) host.inspect(p);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        @Override protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState next, boolean moving) {
            if (!world.isClientSide && !next.is(this) && world.getBlockEntity(pos) instanceof LandmarkController host) {
                for (var stack : host.stock) if (!stack.isEmpty())
                    Containers.dropItemStack(world, pos.getX(), pos.getY(), pos.getZ(), stack);
            }
            super.onRemove(state, world, pos, next, moving);
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) CLIENT_HUBS.add(this);
    }

    public final int syncedModules() { return modules; }

    private void publishModules(ServerLevel world, int mask) {
        if (modules == mask) return;
        modules = mask;
        setChanged();
        world.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registry) {
        var tag = new CompoundTag();
        tag.putInt("Modules", modules);
        return tag;
    }
    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registry) {
        modules = tag.getInt("Modules") & ((1 << sockets(blueprint()).size()) - 1);
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    // NeoForge's default incremental packet handler deserializes the full saved inventory.
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registry) {
        handleUpdateTag(packet.getTag(), registry);
    }

    @Override public final Facing preferredFacing() { return MultiblockVisual.front(getBlockState()); }
    @Override public final UUID factoryTeam() { return owner; }
    final boolean ready() { return formed && owner != null && !isRemoved() && level instanceof ServerLevel; }
    final boolean operating() {
        if (!ready()) return false;
        long now = level.getGameTime();
        return lastRun == now || lastRun == now - 1;
    }
    abstract boolean operate(ServerLevel world);
    abstract Component readout();

    @Override public final CheckResult checkAndUpdate(ServerLevel world) {
        var result = MultiblockHost.validateAndBind(world, worldPosition, blueprint(), preferredFacing());
        boolean rebind = !formed || result.facing() != preferredFacing() || witnesses.length == 0;
        formed = result.formed();
        nextCheck = world.getGameTime() + (formed ? 100 : 20);
        MultiblockVisual.setFormed(world, worldPosition, formed, result.facing());
        if (!formed) {
            lastRun = Long.MIN_VALUE;
            witnesses = new Witness[0];
            towers = new Witness[0][];
            publishModules(world, 0);
        } else {
            if (rebind) {
                var origin = MultiblockHost.toPos(worldPosition);
                var slots = blueprint().slotsForTiers(1);
                witnesses = new Witness[slots.size()];
                for (int i = 0; i < slots.size(); i++) {
                    var at = MultiblockHost.toBlockPos(slots.get(i).place(origin, result.facing()));
                    witnesses[i] = new Witness(at, world.getBlockState(at).getBlock());
                }
                var sockets = sockets(blueprint());
                towers = new Witness[sockets.size()][];
                for (int i = 0; i < towers.length; i++) {
                    var socket = sockets.get(i);
                    towers[i] = socket.tower().stream().map(part -> new Witness(
                        MultiblockHost.toBlockPos(socket.position(origin, result.facing(), part)),
                        BuiltInRegistries.BLOCK.get(ResourceLocation.parse(part.id())))).toArray(Witness[]::new);
                }
                cursor = 0;
            }
            nextModules = world.getGameTime();
            scanModules(world);
        }
        return result;
    }

    private void scanModules(ServerLevel world) {
        // Newly built towers join on the next survey. Losing an active one stops the bonus
        // before the next payment. Positions and block identities are resolved only on formation.
        long now = world.getGameTime();
        boolean full = now >= nextModules;
        int mask = 0;
        for (int i = 0; i < towers.length; i++) {
            if ((full || (modules & 1 << i) != 0) && intactTower(world, i)) mask |= 1 << i;
        }
        publishModules(world, mask);
        if (full) nextModules = now + 20;
    }
    private boolean intactTower(ServerLevel world, int index) {
        for (var site : towers[index]) if (!site.matches(world)) return false;
        return true;
    }
    final boolean moduleIntact(ServerLevel world, Kind kind) {
        return has(modules, kind) && intactTower(world, kind.ordinal());
    }

    // Check one slice each tick, not the entire tower. Never request a chunk on another base's behalf.
    private boolean intact(ServerLevel world) {
        int end = Math.min(witnesses.length, cursor + Math.ceilDiv(witnesses.length, 20));
        while (cursor < end) {
            if (!witnesses[cursor++].matches(world)) {
                witnesses = new Witness[0];
                return false;
            }
        }
        if (cursor == witnesses.length) cursor = 0;
        return true;
    }

    private void tick(ServerLevel world) {
        long now = world.getGameTime();
        if (now >= nextCheck || formed && !intact(world)) checkAndUpdate(world);
        else if (formed) scanModules(world);
        boolean active = ready() && !world.hasNeighborSignal(worldPosition) && operate(world);
        lastRun = active ? now : Long.MIN_VALUE;
        WorkshopVisual.set(world, worldPosition, active);
    }

    static MutableComponent note(String key, Object... args) {
        return Component.translatable("megahub.sencly." + key, args);
    }
    private void inspect(ServerPlayer p) {
        var world = p.serverLevel();
        var team = Research.teamId(p);
        if (owner == null && team != null && (p.isCreative() || Research.isUnlocked(p, MultiblockHost.required(blueprint(), 1)))) {
            owner = team;
            setChanged();
        }
        if (!p.isCreative() && (owner == null || !owner.equals(team))) {
            p.displayClientMessage(Component.translatable("build.sencly.claim"), true);
            return;
        }
        var check = refreshNow(world);
        var state = !formed ? "unfinished" : world.hasNeighborSignal(worldPosition) ? "paused" : operating() ? "running" : "idle";
        var status = note("status", getBlockState().getBlock().getName(), note(state), energy, getMaxEnergyStored())
            .withStyle(ChatFormatting.AQUA);
        if (formed) status.append("\n").append(readout().copy().withStyle(ChatFormatting.WHITE));
        var slots = sockets(blueprint());
        var origin = MultiblockHost.toPos(worldPosition);
        for (int i = 0; i < slots.size(); i++) {
            var socket = slots.get(i);
            var at = MultiblockHost.toBlockPos(socket.location(origin, check.facing()));
            boolean attached = (modules & (1 << i)) != 0;
            status.append("\n").append(note("socket", Component.translatable(socket.kind().key()), at.toShortString(),
                note(!world.hasChunkAt(at) ? "unloaded" : attached ? "attached" : "free"))
                .withStyle(attached ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }
        p.sendSystemMessage(status);
        if (this instanceof SpaceElevator && formed && operating()) {
            UtilityFeedback.elevatorInspect(world, worldPosition);
        }
        if (!formed) MultiblockBlocks.ProjectorItem.inspect(world, p, worldPosition, this);
    }

    @Override public final int getEnergyStored() { return energy; }
    @Override public final boolean canReceive() { return ready() && energy < getMaxEnergyStored(); }
    @Override public final int receiveMultiblockEnergy(int n, boolean simulate) { return receiveEnergy(n, simulate); }
    @Override public final int receiveEnergy(int amount, boolean simulate) {
        if (!canReceive() || amount <= 0) return 0;
        int accepted = Math.min(amount, getMaxEnergyStored() - energy);
        if (!simulate) { energy += accepted; setChanged(); }
        return accepted;
    }
    @Override public boolean canExtract() { return false; }
    @Override public int extractEnergy(int amount, boolean simulate) { return 0; }

    boolean accepts(int slot, ItemStack stack) { return false; }
    boolean output(int slot) { return true; }
    private final IItemHandler cargo = new IItemHandler() {
        @Override public int getSlots() { return stock.size(); }
        @Override public int getSlotLimit(int i) { return 64; }
        @Override public ItemStack getStackInSlot(int i) {
            return ready() && i >= 0 && i < stock.size() ? stock.get(i) : ItemStack.EMPTY;
        }
        @Override public boolean isItemValid(int i, ItemStack stack) {
            return ready() && i >= 0 && i < stock.size() && !stack.isEmpty()
                && stack.getComponentsPatch().isEmpty() && accepts(i, stack);
        }
        @Override public ItemStack insertItem(int i, ItemStack stack, boolean simulate) {
            if (!isItemValid(i, stack)) return stack;
            var stored = stock.get(i);
            if (!stored.isEmpty() && !ItemStack.isSameItemSameComponents(stack, stored)) return stack;
            int n = Math.min(stack.getCount(), Math.min(64, stack.getMaxStackSize()) - stored.getCount());
            if (n <= 0) return stack;
            if (!simulate) {
                stock.set(i, stack.copyWithCount(stored.getCount() + n));
                setChanged();
            }
            return stack.copyWithCount(stack.getCount() - n);
        }
        @Override public ItemStack extractItem(int i, int n, boolean simulate) {
            var stored = getStackInSlot(i);
            if (stored.isEmpty() || n <= 0 || !output(i)) return ItemStack.EMPTY;
            var result = stored.copyWithCount(Math.min(n, stored.getCount()));
            if (!simulate) { stored.shrink(result.getCount()); setChanged(); }
            return result;
        }
    };
    @Override public final IItemHandler multiblockItems() { return ready() ? cargo : null; }
    @Override public boolean canDismantle() { return stock.stream().allMatch(ItemStack::isEmpty); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        if (owner != null) tag.putUUID("Team", owner);
        tag.putInt("Buffer", energy);
        ContainerHelper.saveAllItems(tag, stock, provider);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        owner = tag.hasUUID("Team") ? tag.getUUID("Team") : null;
        energy = Math.clamp(tag.getInt("Buffer"), 0, this instanceof SpaceElevator ? BOOST_BUFFER : getMaxEnergyStored());
        stock.clear();
        ContainerHelper.loadAllItems(tag, stock, provider);
    }
}
