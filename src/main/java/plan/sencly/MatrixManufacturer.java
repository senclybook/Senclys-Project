package plan.sencly;

import plan.sencly.research.ProcessAccess;
import plan.sencly.research.StudyOrders;
import plan.sencly.research.StudyOrders.Batch;

import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import plan.sencly.research.Research;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;

/** Matrix lab tower: manufactures matrices in manufacturing mode, or consumes belt-fed matrices for team research. */
public final class MatrixManufacturer extends BaseContainerBlockEntity implements IEnergyStorage, WorldlyContainer, MultiblockHost {
    static final Supplier<BlockEntityType<MatrixManufacturer>> TYPE = Industry.TYPES.register("matrix_lab",
        () -> BlockEntityType.Builder.of(MatrixManufacturer::new, MatrixContent.LAB.get()).build(null));

    static void register(IEventBus bus) {
        bus.addListener((RegisterCapabilitiesEvent e) -> {
            e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TYPE.get(), (lab, side) -> lab.port);
            e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, TYPE.get(), (lab, side) -> lab);
        });
    }

    private static final int OUT = 8, SIZE = 9, CAPACITY = 32000;
    static final int RATE = StudyOrders.RATE, OUTPUT_COUNT = StudyOrders.OUTPUT_COUNT;
    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    boolean manufacturing;
    boolean formed;
    int tiers = 1;
    int missingCount;
    private MultiblockBlueprint.Facing lastFacing = MultiblockBlueprint.Facing.NORTH;
    private int energy, progress, progressCarry, checkTicks;
    private String running = "";
    // Client-synced visual cues only (not persisted; zero impact on save/Jade contracts).
    private int visualMask;
    private int visualTiers;
    private boolean visualResearch = true;

    MatrixManufacturer(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); lastFacing=MultiblockVisual.front(state); }

    int clientMatrixMask() { return visualMask; }
    int clientTiers() { return visualTiers; }
    boolean clientResearchMode() { return visualResearch; }

    private int bufferedMatrixMask() {
        int mask = 0;
        for (int i = 0; i < OUT; i++) {
            ItemStack st = items.get(i);
            if (!st.isEmpty()) {
                int idx = Research.matrixIndex(st.getItem());
                if (idx >= 0) mask |= (1 << idx);
            }
        }
        return mask;
    }

    private int activeManufacturingMask(String product) {
        if (product == null || product.isEmpty()) return 0;
        int idx = Research.matrixIndex(item(product));
        return idx >= 0 ? (1 << idx) : 0;
    }

    private void syncVisual(ServerLevel server, int mask, int tierCount, boolean researchMode) {
        int clampedMask = mask & 0x3F;
        int clampedTiers = Math.clamp(tierCount, 0, 4);
        if (visualMask == clampedMask && visualTiers == clampedTiers && visualResearch == researchMode) return;
        visualMask = clampedMask;
        visualTiers = clampedTiers;
        visualResearch = researchMode;
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override public UUID factoryTeam() { return researchTeam; }
    @Override public MultiblockBlueprint blueprint() { return MultiblockBlueprint.MATRIX_TOWER; }
    @Override public MultiblockBlueprint.Facing preferredFacing() { return lastFacing; }
    @Override public IItemHandler multiblockItems() { return !isRemoved() && formed ? port : null; }
    @Override public int receiveMultiblockEnergy(int maxReceive, boolean simulate) { return receiveEnergy(maxReceive, simulate); }

    @Override public MultiblockBlueprint.CheckResult checkAndUpdate(ServerLevel server) {
        var res = MultiblockHost.validateAndBind(server, worldPosition, MultiblockBlueprint.MATRIX_TOWER, lastFacing);
        boolean changed = formed != res.formed() || tiers != res.tiers() || missingCount != res.mismatches().size();
        if(!formed&&res.formed())Research.record(server,researchTeam,"research_tower");
        formed = res.formed();
        tiers = res.formed() ? res.tiers() : 0;
        missingCount = res.mismatches().size();
        lastFacing = res.facing();
        MultiblockVisual.setFormed(server, worldPosition, formed,lastFacing);
        if (changed) setChanged();
        return res;
    }

    private UUID researchTeam;

    void bindResearchTeam(ServerPlayer player) {
        if (researchTeam != null || player.isSpectator()) return;
        UUID key = Research.teamId(player);
        if (key != null) {
            researchTeam = key;
            setChanged();
        }
    }

    boolean rebindResearchTeam(UUID key) {
        if (key == null || key.equals(researchTeam)) return false;
        researchTeam = key;
        setChanged();
        return true;
    }

    void toggle() {
        manufacturing = !manufacturing;
        if (!manufacturing) WorkshopVisual.set(level,worldPosition,false);
        if (level instanceof ServerLevel server) {
            syncVisual(server, manufacturing ? activeManufacturingMask(running) : bufferedMatrixMask(),
                formed ? tiers : 0, !manufacturing);
        }
        setChanged();
    }

    static final List<Batch> RECIPES = StudyOrders.ALL;

    static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }

    private boolean technologyAllows(Batch batch) {
        if (!batch.needsTower()) return true;
        return formed && level instanceof ServerLevel world
            && ProcessAccess.allowed(world,researchTeam,batch.product(),"energy");
    }

    private boolean ready(Batch batch) {
        if (!technologyAllows(batch)) return false;
        Item product = item(batch.product());
        if (product == Items.AIR) return false;
        ItemStack out = items.get(OUT);
        if (!out.isEmpty() && (!ItemStack.isSameItemSameComponents(out, new ItemStack(product))
                || out.getCount() + OUTPUT_COUNT > out.getMaxStackSize())) return false;
        return hasInputs(batch);
    }

    private boolean hasInputs(Batch batch) {
        for (var input : batch.inputs().entrySet()) {
            int need = input.getValue();
            Item wanted = item(input.getKey());
            if (wanted == Items.AIR) return false;
            for (int i = 0; i < OUT && need > 0; i++)
                if (items.get(i).is(wanted)) need -= items.get(i).getCount();
            if (need > 0) return false;
        }
        return true;
    }

    // A belt can complete a second recipe while the first is already consuming power.
    // Keep the first job if it is still runnable; never reset it merely due to priority.
    private Batch nextBatch() {
        // After an explicit team handover, don't silently replace a blocked in-flight batch.
        if (progress > 0) {
            for (Batch batch : RECIPES) {
                if (batch.product().equals(running) && hasInputs(batch) && !technologyAllows(batch)) return null;
            }
        }
        Batch fallback = null;
        for (Batch batch : RECIPES) {
            if (!ready(batch)) continue;
            if (progress == 0 || batch.product().equals(running)) return batch;
            if (fallback == null) fallback = batch;
        }
        return fallback;
    }

    // Jade queries only the targeted block. No inventory data or tick broadcasts.
    void writeStatus(CompoundTag data) {
        if (level instanceof ServerLevel server) checkAndUpdate(server);
        data.putBoolean("Formed", formed);
        data.putInt("Tiers", tiers);
        data.putInt("Missing", missingCount);
        data.putInt("FE", energy);
        if (!manufacturing) {
            data.putString("Mode", "research");
            int stored = 0;
            for (int i = 0; i < OUT; i++) {
                ItemStack st = items.get(i);
                if (!st.isEmpty() && Research.matrixIndex(st.getItem()) >= 0) stored += st.getCount();
            }
            data.putInt("StoredMatrices", stored);
            if (level instanceof ServerLevel server) {
                Research.writeLabResearchStatus(server, researchTeam, data);
            }
            return;
        }
        if (!formed && !hasInputs(RECIPES.stream().filter(b -> !b.needsTower()).findFirst().orElseThrow())) {
            data.putString("Mode", "unformed");
            return;
        }
        ItemStack output = items.get(OUT);
        if (!output.isEmpty() && output.getCount() + OUTPUT_COUNT > output.getMaxStackSize()) {
            data.putString("Mode", "full");
            return;
        }
        Batch batch = nextBatch();
        if (batch == null) {
            if (!output.isEmpty() && RECIPES.stream().anyMatch(b -> technologyAllows(b) && hasInputs(b))) {
                data.putString("Mode", "change");
                return;
            }
            for (Batch candidate : RECIPES) {
                if (technologyAllows(candidate) || !hasInputs(candidate)) continue;
                data.putString("Mode", researchTeam == null ? "team_unbound" : "tech_locked");
                data.putString("LockedProduct", candidate.product());
                return;
            }
            data.putString("Mode", "feed");
            return;
        }
        data.putString("Mode", energy < RATE ? "power" : "working");
        data.putInt("Progress", batch.product().equals(running) ? progress * 100 / batch.ticks() : 0);
        data.putString("Product", batch.product());
    }

    void tick() {
        if (level instanceof ServerLevel server && (checkTicks++ % 20 == 0)) {
            checkAndUpdate(server);
        }
        if (!manufacturing && level instanceof ServerLevel server) {
            int legacyRan = formed ? Research.labTick(server, researchTeam, Math.min(tiers, energy / RATE)) : 0;
            if (legacyRan != 0) { energy -= legacyRan * RATE; setChanged(); }
            boolean active = Research.researchLabTick(
                server, researchTeam, worldPosition, formed, tiers, energy >= RATE, items, OUT,
                () -> { energy -= RATE; setChanged(); },
                () -> {
                    UtilityFeedback.matrixSlot(server, worldPosition, true);
                    MachineFx.MATRIX.pulse(level, worldPosition, Direction.NORTH, true);
                    setChanged();
                });
            syncVisual(server, bufferedMatrixMask(), formed ? tiers : 0, true);
            WorkshopVisual.set(level, worldPosition, legacyRan > 0 || active);
            return;
        }
        Batch batch = manufacturing && energy >= RATE ? nextBatch() : null;
        if (batch == null) {
            if (level instanceof ServerLevel server) syncVisual(server, 0, formed ? tiers : 0, false);
            WorkshopVisual.set(level, worldPosition, false);
            return;
        }
        if (level instanceof ServerLevel server) {
            syncVisual(server, activeManufacturingMask(batch.product()), formed ? tiers : 0, false);
        }
        if (!running.equals(batch.product())) {
            running = batch.product();
            progress = 0;
            progressCarry = 0;
        }
        int baseMult = formed ? MultiblockBlueprint.speedNumerator(tiers) : 1; // 2=1.0x, 3=1.5x, 4=2.0x, 5=2.5x
        int bonus = level instanceof ServerLevel sl
            ? plan.sencly.research.InfiniteTech.Track.LAB_OVERCLOCK.bonusPercent(
                Research.infiniteLevel(sl, researchTeam, plan.sencly.research.InfiniteTech.Track.LAB_OVERCLOCK))
            : 0;
        int step = baseMult * (100 + bonus); // denominator 200: exact +20% per LAB_OVERCLOCK level with zero truncation
        // A casing can be removed between the periodic checks. Never commit a batch on a broken tower.
        if (progress + (progressCarry + step) / 200 >= batch.ticks() && level instanceof ServerLevel server) {
            if (!checkAndUpdate(server).formed() && !batch.product().equals("sencly:power_data")) {
                WorkshopVisual.set(level, worldPosition, false);
                return;
            }
            baseMult = formed ? MultiblockBlueprint.speedNumerator(tiers) : 1;
            bonus = plan.sencly.research.InfiniteTech.Track.LAB_OVERCLOCK.bonusPercent(
                Research.infiniteLevel(server, researchTeam, plan.sencly.research.InfiniteTech.Track.LAB_OVERCLOCK));
            step = baseMult * (100 + bonus);
        }
        energy -= RATE;
        WorkshopVisual.set(level, worldPosition, true);
        progressCarry += step;
        progress += progressCarry / 200;
        progressCarry %= 200;
        if (progress >= batch.ticks()) {
            for (var input : batch.inputs().entrySet()) {
                int need = input.getValue();
                Item wanted = item(input.getKey());
                for (int i = 0; i < OUT && need > 0; i++) {
                    ItemStack stack = items.get(i);
                    if (!stack.is(wanted)) continue;
                    int used = Math.min(stack.getCount(), need);
                    stack.shrink(used);
                    need -= used;
                    if (stack.isEmpty()) items.set(i, ItemStack.EMPTY);
                }
                if (level instanceof ServerLevel sl) FactoryTelemetry.consumed(sl, researchTeam, wanted, input.getValue());
            }
            Item productItem = item(batch.product());
            if (items.get(OUT).isEmpty()) items.set(OUT, new ItemStack(productItem, OUTPUT_COUNT));
            else items.get(OUT).grow(OUTPUT_COUNT);
            progress = 0;
            progressCarry = 0;
            if(level instanceof ServerLevel server) {
                Research.produced(server,researchTeam,items.get(OUT));
                FactoryTelemetry.produced(server,researchTeam,productItem,OUTPUT_COUNT);
                UtilityFeedback.matrixSlot(server, worldPosition, false);
            }
            MachineFx.MATRIX.pulse(level, worldPosition, Direction.NORTH, true);
        }
        setChanged();
    }

    @Override public int getContainerSize() { return SIZE; }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> contents) { items = contents; }
    @Override protected Component getDefaultName() {
        return Component.translatable(formed?"lab.sencly.tower":"lab.sencly.bench",tiers);
    }
    /** Conveniently hand-load a matrix stack into a research-mode lab's belt buffer. */
    int insertMatrixHand(ItemStack held) {
        if (isRemoved() || manufacturing || held.isEmpty() || Research.matrixIndex(held.getItem()) < 0) return 0;
        int before = held.getCount();
        // First merge into an existing slot of the same matrix type.
        for (int i = 0; i < OUT && !held.isEmpty(); i++) {
            ItemStack slot = items.get(i);
            if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, held)) {
                int space = Math.min(slot.getMaxStackSize(), getMaxStackSize()) - slot.getCount();
                if (space > 0) {
                    int take = Math.min(space, held.getCount());
                    slot.grow(take);
                    held.shrink(take);
                }
            }
        }
        // Keep one input per color, exactly as for a belt. Leave the remainder in hand.
        for (int i = 0; i < OUT && !held.isEmpty(); i++) {
            if (items.get(i).isEmpty() && canPlaceItemThroughFace(i, held, Direction.UP)) {
                int take = Math.min(Math.min(held.getMaxStackSize(), getMaxStackSize()), held.getCount());
                items.set(i, held.split(take));
                break;
            }
        }
        int moved = before - held.getCount();
        if (moved > 0) setChanged();
        return moved;
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        if (isRemoved() || slot < 0 || slot >= OUT || stack.isEmpty()) return false;
        if (!manufacturing) return Research.matrixIndex(stack.getItem()) >= 0;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        for (Batch batch : RECIPES) if (batch.inputs().containsKey(id) && technologyAllows(batch)) return true;
        return false;
    }

    @Override public int[] getSlotsForFace(Direction side) { return new int[]{0,1,2,3,4,5,6,7,8}; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        if (!canPlaceItem(slot, stack)) return false;
        // A saturated supply belt must leave space for the other ingredients.
        for (int i = 0; i < OUT; i++) if (i != slot && items.get(i).is(stack.getItem())) return false;
        return true;
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return !isRemoved() && manufacturing && slot == OUT;
    }

    private final IItemHandler port = new IItemHandler() {
        private final InvWrapper inventory = new InvWrapper(MatrixManufacturer.this);
        @Override public int getSlots() { return SIZE; }
        @Override public ItemStack getStackInSlot(int slot) { return isRemoved() ? ItemStack.EMPTY : getItem(slot); }
        @Override public int getSlotLimit(int slot) { return getMaxStackSize(); }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return canPlaceItem(slot, stack); }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return canPlaceItemThroughFace(slot, stack, null) ? inventory.insertItem(slot, stack, simulate) : stack;
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return !isRemoved() && manufacturing && slot == OUT && amount > 0
                ? inventory.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
        }
    };

    @Override public int receiveEnergy(int amount, boolean simulate) {
        if (!canReceive() || amount <= 0) return 0;
        int accepted = Math.min(amount, CAPACITY - energy);
        if (!simulate && accepted > 0) { energy += accepted; setChanged(); }
        return accepted;
    }
    @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
    @Override public boolean canReceive() { return !isRemoved() && energy < CAPACITY; }
    @Override public boolean canExtract() { return false; }
    @Override public int getEnergyStored() { return isRemoved() ? 0 : energy; }
    @Override public int getMaxEnergyStored() { return CAPACITY; }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return new AbstractContainerMenu(MenuType.GENERIC_9x1, id) {
            @Override public boolean stillValid(Player player) {
                return manufacturing && MatrixManufacturer.this.stillValid(player)
                    && player instanceof ServerPlayer sp && researchTeam!=null && researchTeam.equals(Research.teamId(sp));
            }
            @Override public ItemStack quickMoveStack(Player player, int index) {
                if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
                Slot source = slots.get(index);
                if (!source.hasItem()) return ItemStack.EMPTY;
                ItemStack stack = source.getItem(), before = stack.copy();
                if (index < SIZE ? !moveItemStackTo(stack, SIZE, slots.size(), true)
                        : !canPlaceItem(0, stack) || !moveItemStackTo(stack, 0, OUT, false)) return ItemStack.EMPTY;
                if (stack.isEmpty()) source.setByPlayer(ItemStack.EMPTY);
                else source.setChanged();
                source.onTake(player, stack);
                return before;
            }
            {
                for (int i = 0; i < SIZE; i++) {
                    addSlot(new Slot(MatrixManufacturer.this, i, 8 + 18*i, 18) {
                        @Override public boolean mayPlace(ItemStack stack) { return canPlaceItem(getContainerSlot(), stack); }
                        @Override public boolean mayPickup(Player player) { return manufacturing; }
                    });
                }
                for (int i = 0; i < 27; i++) addSlot(new Slot(inventory, i+9, 8 + 18*(i%9), 49 + 18*(i/9)));
                for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, 8 + 18*i, 107));
            }
        };
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        if (level instanceof ServerLevel) {
            visualTiers = formed ? Math.clamp(tiers, 1, 4) : 0;
            visualResearch = !manufacturing;
            if (visualMask == 0) {
                visualMask = (manufacturing ? activeManufacturingMask(running) : bufferedMatrixMask()) & 0x3F;
            }
        }
        tag.putInt("VisMask", visualMask);
        tag.putInt("VisTiers", visualTiers);
        tag.putBoolean("VisResearch", visualResearch);
        return tag;
    }
    @Override public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        visualMask = tag.getInt("VisMask") & 0x3F;
        visualTiers = Math.clamp(tag.getInt("VisTiers"), 0, 4);
        visualResearch = tag.getBoolean("VisResearch");
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
        handleUpdateTag(packet.getTag(), registries);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        manufacturing = tag.getBoolean("Manufacturing");
        researchTeam = tag.hasUUID("ResearchTeam") ? tag.getUUID("ResearchTeam") : null;
        energy = Math.clamp(tag.getInt("Energy"), 0, CAPACITY);
        running = LegacyNames.canonical(tag.getString("Running"));
        progress = 0;
        progressCarry = 0;
        for (Batch batch : RECIPES) if (batch.product().equals(running)) {
            progress = Math.clamp(tag.getInt("Progress"), 0, batch.ticks()-1);
            progressCarry = Math.clamp(tag.getInt("ProgressCarry"), 0, 199);
            break;
        }
    }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putBoolean("Manufacturing", manufacturing);
        if (researchTeam != null) tag.putUUID("ResearchTeam", researchTeam);
        tag.putInt("Energy", energy);
        tag.putString("Running", running);
        tag.putInt("Progress", progress);
        tag.putInt("ProgressCarry", progressCarry);
    }
}
