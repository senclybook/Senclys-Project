package plan.sencly;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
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
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;

/**
 * GTNH Large-Chemical-Reactor style 5x5 chemical plant (3..6 layers tall, stackable 1..4 tiers up to 2.5x speed).
 * Produces Graphite, Sulfur, Sulfuric Acid, Refined Fuel, Plastic Sheets, Silicon Wafers,
 * plus high-yield chemical circuit & micro-crystal lines.
 */
public final class ChemicalTower {
    private ChemicalTower() {}

    static final int OUT_PRIMARY = 7, OUT_BYPRODUCT = 8, SIZE = 9, CAPACITY = 48_000, RATE = 60;

    static final DeferredBlock<Block> CHEM_CASING = Industry.BLOCKS.registerBlock("chem_casing", Block::new,
        Properties.of().strength(3.0F, 8.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));

    static final DeferredBlock<ReactorBlock> REACTOR = Industry.BLOCKS.registerBlock("chemical_reactor", ReactorBlock::new,
        Properties.of().strength(3.0F, 8.0F).sound(SoundType.METAL).requiresCorrectToolForDrops().lightLevel(s -> 6).pushReaction(PushReaction.BLOCK));

    static final DeferredItem<BlockItem> CHEM_CASING_ITEM = Sencly.ITEMS.registerItem("chem_casing",
        p -> ItemHints.block(CHEM_CASING.get(), p, "chem_casing"));
    static final DeferredItem<BlockItem> REACTOR_ITEM = Sencly.ITEMS.registerItem("chemical_reactor",
        p -> ItemHints.block(REACTOR.get(), p, "chemical_reactor"));

    public static final DeferredItem<Item> GRAPHITE = Sencly.part("graphite");
    public static final DeferredItem<Item> SULFUR_DUST = Sencly.part("sulfur_dust");
    public static final DeferredItem<Item> SULFURIC_ACID = Sencly.part("sulfuric_acid");
    public static final DeferredItem<Item> REFINED_FUEL = Sencly.part("refined_fuel");
    public static final DeferredItem<Item> PLASTIC_SHEET = Sencly.part("plastic_sheet");
    public static final DeferredItem<Item> SILICON_WAFER = Sencly.part("silicon_wafer");

    static final Supplier<BlockEntityType<ReactorBE>> TYPE = Industry.TYPES.register("chemical_reactor",
        () -> BlockEntityType.Builder.of(ReactorBE::new, REACTOR.get()).build(null));

    record Reaction(String id, int ticks, Map<String, Integer> inputs,
                    String primary, int primaryCount, String byproduct, int byproductCount) {}

    // Ordered from more specific multi-ingredient recipes to simpler base recipes so reactions never collide.
    static final List<Reaction> REACTIONS = new java.util.concurrent.CopyOnWriteArrayList<>(List.of(
        new Reaction("photoresist", 100,
            Map.of("sencly:plastic_sheet", 1, "sencly:refined_fuel", 1, "sencly:sulfuric_acid", 1),
            "sencly:photoresist", 6, "", 0),
        new Reaction("slice_boule", 160,
            Map.of("sencly:silicon_boule", 1, "sencly:sulfuric_acid", 1, "minecraft:glass", 1),
            "sencly:silicon_wafer", 8, "", 0),
        // modular DSP material chain (v0.4): carbon -> crystals -> strange matter -> antimatter.
        new Reaction("antimatter_fuel_rod", 400,
            Map.of("sencly:antimatter", 2, "sencly:annihilation_sphere", 1, "sencly:crystal_lattice", 2),
            "sencly:antimatter_fuel_rod", 1, "", 0),
        new Reaction("annihilation_sphere", 300,
            Map.of("sencly:strange_matter", 2, "sencly:carbon_nanotube", 2, "sencly_stellaris:titanium_alloy", 2),
            "sencly:annihilation_sphere", 2, "", 0),
        new Reaction("critical_photon", 360,
            Map.of("sencly:antimatter", 1, "sencly:graviton_lens", 1, "sencly:routing_data", 1),
            "sencly:critical_photon", 2, "", 0),
        new Reaction("antimatter", 400,
            Map.of("sencly:strange_matter", 1, "sencly:particle_container", 1, "sencly:orbital_data", 1, "sencly:sulfuric_acid", 1),
            "sencly:antimatter", 1, "", 0),
        new Reaction("strange_matter", 320,
            Map.of("sencly:particle_container", 2, "sencly:casimir_crystal", 1, "sencly_stellaris:titanium_alloy", 2, "sencly:sulfuric_acid", 1),
            "sencly:strange_matter", 1, "", 0),
        new Reaction("casimir_crystal", 240,
            Map.of("sencly:graphene", 2, "sencly:titanium_crystal", 2, "sencly:particle_container", 1),
            "sencly:casimir_crystal", 1, "", 0),
        new Reaction("titanium_crystal", 140,
            Map.of("sencly_stellaris:titanium_ingot", 1, "sencly:organic_crystal", 2, "sencly:sulfuric_acid", 1),
            "sencly:titanium_crystal", 2, "", 0),
        new Reaction("organic_crystal", 120,
            Map.of("sencly:refined_fuel", 1, "sencly:plastic_sheet", 2, "minecraft:quartz", 1),
            "sencly:organic_crystal", 2, "", 0),
        new Reaction("carbon_nanotube", 200,
            Map.of("sencly:graphene", 2, "sencly:plastic_sheet", 2, "oritech:steel_ingot", 1),
            "sencly:carbon_nanotube", 1, "", 0),
        new Reaction("graphene_exfoliation", 160,
            Map.of("sencly:graphite", 2, "sencly:sulfuric_acid", 1),
            "sencly:graphene", 2, "", 0),
        new Reaction("chem_circuit", 100,
            Map.of("sencly:plastic_sheet", 2, "sencly:copper_wire", 2, "sencly:sulfuric_acid", 1),
            "sencly:circuit", 4, "", 0),
        new Reaction("chem_micro_crystal", 100,
            Map.of("sencly:silicon_wafer", 1, "minecraft:glass", 2, "minecraft:redstone", 1),
            "sencly:micro_crystal", 4, "", 0),
        new Reaction("silicon_wafer", 140,
            Map.of("minecraft:sand", 4, "sencly:graphite", 1, "sencly:sulfuric_acid", 1),
            "sencly:silicon_wafer", 2, "", 0),
        new Reaction("plastic_sheet", 120,
            Map.of("sencly:refined_fuel", 1, "sencly:graphite", 1, "minecraft:clay_ball", 1),
            "sencly:plastic_sheet", 4, "", 0),
        new Reaction("sulfuric_acid", 120,
            Map.of("sencly:sulfur_dust", 2, "minecraft:iron_ingot", 1, "minecraft:glass", 1),
            "sencly:sulfuric_acid", 2, "", 0),
        new Reaction("refined_fuel", 100,
            Map.of("minecraft:coal", 2, "sencly:graphite", 1, "minecraft:redstone", 1),
            "sencly:refined_fuel", 2, "", 0),
        new Reaction("sulfur_extraction", 100,
            Map.of("minecraft:redstone", 2, "minecraft:coal", 1),
            "sencly:sulfur_dust", 2, "sencly:graphite", 1),
        new Reaction("coal_coking", 100,
            Map.of("minecraft:coal", 2, "minecraft:sand", 1),
            "sencly:graphite", 2, "sencly:sulfur_dust", 1)
    ));

    /** Extension hook for satellite modules (e.g. sencly_stellaris acid leaching & rocket fuel synthesis). */
    public static void registerReaction(String id, int ticks, Map<String, Integer> inputs,
            String primary, int primaryCount, String byproduct, int byproductCount) {
        if (id == null || id.isBlank() || ticks <= 0 || inputs == null || inputs.isEmpty()) return;
        for (Reaction existing : REACTIONS) {
            if (existing.id.equals(id)) return;
        }
        REACTIONS.add(0, new Reaction(id, ticks, Map.copyOf(inputs),
            primary == null ? "" : primary, primaryCount,
            byproduct == null ? "" : byproduct, byproductCount));
    }

    static String gate(Reaction recipe) {
        return switch (recipe.id()) {
            case "annihilation_sphere", "antimatter_fuel_rod" -> "annihilation_containment";
            case "antimatter", "critical_photon" -> "antimatter_engineering";
            case "strange_matter" -> "gravity_matrix";
            case "casimir_crystal" -> "planetary_logistics";
            case "titanium_crystal", "titanium_acid_leach", "desh_titanium_leach" -> "titanium_metallurgy";
            case "rocket_fuel_synthesis" -> "interstellar_flight";
            default -> "";
        };
    }

    static Item item(String id) {
        return id.isEmpty() ? Items.AIR : BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    static void register(IEventBus bus) {
        bus.addListener(ChemicalTower::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent e) {
        e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, TYPE.get(), (be, side) -> be.port);
        e.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, TYPE.get(), (be, side) -> be);
    }

    static final class ReactorBlock extends Block implements EntityBlock {
        static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
        ReactorBlock(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(WorkshopVisual.FORMED, false));
        }

        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }
        @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING);
            b.add(WorkshopVisual.FORMED);
        }

        @Override public ReactorBE newBlockEntity(BlockPos pos, BlockState state) { return new ReactorBE(pos, state); }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            return l.isClientSide || t != TYPE.get() ? null : (w, p, st, be) -> ((ReactorBE) be).tickServer((ServerLevel) w);
        }

        @Override protected void onRemove(BlockState s, Level l, BlockPos pos, BlockState next, boolean moving) {
            if (!l.isClientSide && !next.is(this)) Containers.dropContentsOnDestroy(s, next, l, pos);
            super.onRemove(s, l, pos, next, moving);
        }

        @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,net.minecraft.world.entity.LivingEntity placer,ItemStack item) {
            super.setPlacedBy(level,pos,state,placer,item);
            if (placer instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof ReactorBE be) be.bind(p);
        }

        private void interact(Player player, Level level, BlockPos pos) {
            if (!(player instanceof ServerPlayer server) || server.isSpectator()) return;
            if (!(level.getBlockEntity(pos) instanceof ReactorBE be)) return;
            be.bind(server);
            var res = be.checkAndUpdate((ServerLevel) level);
            if (!res.formed()) {
                MultiblockBlocks.ProjectorItem.inspect((ServerLevel) level, server, pos, be);
            } else {
                server.openMenu(be);
            }
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos pos,
                Player p, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            interact(p, l, pos);
            return ItemInteractionResult.sidedSuccess(l.isClientSide);
        }

        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
            interact(p, l, pos);
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }

    static final class ReactorBE extends BaseContainerBlockEntity implements IEnergyStorage, WorldlyContainer, MultiblockHost {
        private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        boolean formed;
        int tiers = 1, missingCount;
        private MultiblockBlueprint.Facing lastFacing = MultiblockBlueprint.Facing.NORTH;
        private int energy, progress, progressCarry, checkTicks;
        private String running = "";

        ReactorBE(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }

        @Override public UUID factoryTeam() { return team; }
    @Override public MultiblockBlueprint blueprint() { return MultiblockBlueprint.CHEMICAL_TOWER; }
        @Override public MultiblockBlueprint.Facing preferredFacing() { return lastFacing; }
        @Override public IItemHandler multiblockItems() { return !isRemoved() && formed ? port : null; }
        @Override public int receiveMultiblockEnergy(int maxReceive, boolean simulate) { return receiveEnergy(maxReceive, simulate); }

        @Override public MultiblockBlueprint.CheckResult checkAndUpdate(ServerLevel server) {
            var res = MultiblockHost.validateAndBind(server, worldPosition, MultiblockBlueprint.CHEMICAL_TOWER, lastFacing);
            boolean changed = formed != res.formed() || tiers != res.tiers() || missingCount != res.mismatches().size();
            formed = res.formed();
            tiers = res.formed() ? res.tiers() : 0;
            missingCount = res.mismatches().size();
            lastFacing = res.facing();
            MultiblockVisual.setFormed(server, worldPosition, formed);
            if (changed) setChanged();
            return res;
        }

        private boolean canInsertOutput(int slot, String itemId, int count) {
            if (itemId.isEmpty() || count <= 0) return true;
            Item product = item(itemId);
            if (product == Items.AIR) return false;
            ItemStack cur = items.get(slot);
            return cur.isEmpty() || (ItemStack.isSameItemSameComponents(cur, new ItemStack(product))
                && cur.getCount() + count <= cur.getMaxStackSize());
        }

        private boolean hasInputs(Reaction rx) {
            for (var e : rx.inputs.entrySet()) {
                int need = e.getValue();
                Item wanted = item(e.getKey());
                if (wanted == Items.AIR) return false;
                for (int i = 0; i < OUT_PRIMARY && need > 0; i++)
                    if (items.get(i).is(wanted)) need -= items.get(i).getCount();
                if (need > 0) return false;
            }
            return true;
        }

        private UUID team;
        void bind(ServerPlayer p) {
            if (team==null) {
                team=plan.sencly.research.Research.teamId(p);
                setChanged();
            }
        }

        private boolean ready(Reaction rx) {
            String required=gate(rx);
            if (!required.isEmpty() && (!(level instanceof ServerLevel world)
                    || !plan.sencly.research.Research.isTeamUnlocked(world,team,required))) return false;
            return canInsertOutput(OUT_PRIMARY, rx.primary, rx.primaryCount)
                && canInsertOutput(OUT_BYPRODUCT, rx.byproduct, rx.byproductCount)
                && hasInputs(rx);
        }

        private Reaction nextReaction() {
            Reaction fallback = null;
            for (Reaction rx : REACTIONS) {
                if (!ready(rx)) continue;
                if (progress == 0 || rx.id.equals(running)) return rx;
                if (fallback == null) fallback = rx;
            }
            return fallback;
        }

        void writeJade(CompoundTag data) {
            if (level instanceof ServerLevel server) checkAndUpdate(server);
            data.putBoolean("Formed", formed);
            data.putInt("Tiers", tiers);
            data.putInt("Missing", missingCount);
            data.putInt("FE", energy);
            if (!formed) {
                data.putString("Mode", "unformed");
                return;
            }
            Reaction rx = nextReaction();
            if (rx == null) {
                data.putString("Mode", REACTIONS.stream().anyMatch(this::hasInputs) ? "full" : "feed");
                return;
            }
            data.putString("Mode", energy < RATE ? "power" : "working");
            data.putInt("Progress", rx.id.equals(running) ? progress * 100 / rx.ticks : 0);
            data.putString("Product", rx.primary);
        }

        void tickServer(ServerLevel server) {
            if (checkTicks++ % 20 == 0) checkAndUpdate(server);
            if (!formed || energy < RATE) return;
            Reaction rx = nextReaction();
            if (rx == null) return;
            if (!running.equals(rx.id)) {
                running = rx.id;
                progress = 0;
                progressCarry = 0;
            }
            int mult = MultiblockBlueprint.speedNumerator(tiers);
            // A casing may have been removed since the periodic scan. Do not
            // commit either product or spend the final energy on a broken tower.
            if (progress + (progressCarry + mult) / 2 >= rx.ticks) {
                if (!checkAndUpdate(server).formed()) return;
                mult = MultiblockBlueprint.speedNumerator(tiers);
            }
            energy -= RATE;
            progressCarry += mult;
            progress += progressCarry / 2;
            progressCarry %= 2;
            if (progress >= rx.ticks) {
                for (var e : rx.inputs.entrySet()) {
                    int need = e.getValue();
                    Item wanted = item(e.getKey());
                    for (int i = 0; i < OUT_PRIMARY && need > 0; i++) {
                        ItemStack stack = items.get(i);
                        if (!stack.is(wanted)) continue;
                        int used = Math.min(stack.getCount(), need);
                        stack.shrink(used);
                        need -= used;
                        if (stack.isEmpty()) items.set(i, ItemStack.EMPTY);
                    }
                }
                emitOutput(OUT_PRIMARY, rx.primary, rx.primaryCount);
                emitOutput(OUT_BYPRODUCT, rx.byproduct, rx.byproductCount);
                progress = 0;
                progressCarry = 0;
                MachineFx.ASSEMBLE.pulse(server, worldPosition, Direction.NORTH, true);
            }
            setChanged();
        }

        private void emitOutput(int slot, String id, int count) {
            if (id.isEmpty() || count <= 0) return;
            if (items.get(slot).isEmpty()) items.set(slot, new ItemStack(item(id), count));
            else items.get(slot).grow(count);
        }

        @Override public int getContainerSize() { return SIZE; }
        @Override protected NonNullList<ItemStack> getItems() { return items; }
        @Override protected void setItems(NonNullList<ItemStack> contents) { items = contents; }
        @Override protected Component getDefaultName() {
            return Component.literal("化工塔 " + Math.max(1, tiers) + "层 · 1-7料 8主 9副");
        }

        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            if (isRemoved() || slot < 0 || slot >= OUT_PRIMARY || stack.isEmpty()) return false;
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            for (Reaction rx : REACTIONS) if (rx.inputs.containsKey(id)) return true;
            return false;
        }

        @Override public int[] getSlotsForFace(Direction side) { return new int[]{0,1,2,3,4,5,6,7,8}; }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
            if (!formed || !canPlaceItem(slot, stack)) return false;
            for (int i = 0; i < OUT_PRIMARY; i++) if (i != slot && items.get(i).is(stack.getItem())) return false;
            return true;
        }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
            return !isRemoved() && formed && (slot == OUT_PRIMARY || slot == OUT_BYPRODUCT);
        }

        private final IItemHandler port = new IItemHandler() {
            private final InvWrapper inv = new InvWrapper(ReactorBE.this);
            @Override public int getSlots() { return SIZE; }
            @Override public ItemStack getStackInSlot(int slot) { return isRemoved() ? ItemStack.EMPTY : getItem(slot); }
            @Override public int getSlotLimit(int slot) { return getMaxStackSize(); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return canPlaceItem(slot, stack); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return canPlaceItemThroughFace(slot, stack, null) ? inv.insertItem(slot, stack, simulate) : stack;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return !isRemoved() && (slot == OUT_PRIMARY || slot == OUT_BYPRODUCT) && formed && amount > 0
                    ? inv.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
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

        @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) {
            return new AbstractContainerMenu(MenuType.GENERIC_9x1, id) {
                @Override public boolean stillValid(Player p) { return formed && ReactorBE.this.stillValid(p); }
                @Override public ItemStack quickMoveStack(Player p, int index) {
                    if (!stillValid(p) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
                    Slot src = slots.get(index);
                    if (!src.hasItem()) return ItemStack.EMPTY;
                    ItemStack stack = src.getItem(), before = stack.copy();
                    if (index < SIZE ? !moveItemStackTo(stack, SIZE, slots.size(), true)
                            : !canPlaceItem(0, stack) || !moveItemStackTo(stack, 0, OUT_PRIMARY, false)) return ItemStack.EMPTY;
                    if (stack.isEmpty()) src.setByPlayer(ItemStack.EMPTY);
                    else src.setChanged();
                    src.onTake(p, stack);
                    return before;
                }
                {
                    for (int i = 0; i < SIZE; i++) {
                        addSlot(new Slot(ReactorBE.this, i, 8 + 18 * i, 18) {
                            @Override public boolean mayPlace(ItemStack stack) { return canPlaceItem(getContainerSlot(), stack); }
                        });
                    }
                    for (int i = 0; i < 27; i++) addSlot(new Slot(inv, i + 9, 8 + 18 * (i % 9), 49 + 18 * (i / 9)));
                    for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, 8 + 18 * i, 107));
                }
            };
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            team=tag.hasUUID("ResearchTeam") ? tag.getUUID("ResearchTeam") : null;
            items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, items, reg);
            energy = Math.clamp(tag.getInt("Energy"), 0, CAPACITY);
            running = tag.getString("Running");
            progress = 0;
            progressCarry = 0;
            for (Reaction rx : REACTIONS) if (rx.id.equals(running)) {
                progress = Math.clamp(tag.getInt("Progress"), 0, rx.ticks - 1);
                progressCarry = Math.clamp(tag.getInt("ProgressCarry"), 0, 1);
                break;
            }
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            if (team!=null) tag.putUUID("ResearchTeam", team);
            ContainerHelper.saveAllItems(tag, items, reg);
            tag.putInt("Energy", energy);
            tag.putString("Running", running);
            tag.putInt("Progress", progress);
            tag.putInt("ProgressCarry", progressCarry);
        }
    }
}
