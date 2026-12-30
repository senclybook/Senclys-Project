package plan.sencly;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Pure client-side 3D holographic workshop bottleneck inspection overlay & compact aerospace HUD strip.
 * Zero server TPS load, zero network packets, never force-loads chunks, Sodium + Iris 1.8.12 safe.
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class WorkshopBottleneckHud {
    private WorkshopBottleneckHud() {}

    static final int SCAN_INTERVAL_TICKS = 10;
    static final int HORIZONTAL_RADIUS = 24;
    static final int HORIZONTAL_RADIUS_SQ = HORIZONTAL_RADIUS * HORIZONTAL_RADIUS;
    static final int VERTICAL_RADIUS = 10;
    static final int MAX_BADGES = 48;

    static final float FADE_START_DIST = 20.0f;
    static final float FADE_END_DIST = 28.0f;
    static final float BASE_FLOAT_HEIGHT = 0.65f;
    static final float BOB_AMPLITUDE = 0.06f;

    static final int COLOR_NO_POWER = 0xFF4D62;
    static final int COLOR_BLOCKED = 0xF28524;
    static final int COLOR_STARVED = 0xFFCA58;
    static final int COLOR_UNFORMED = 0xFFCA58;
    static final int COLOR_HEALTHY = 0x3CE6F2;
    static final int COLOR_CORE_SLATE = 0x0A1524;
    static final int COLOR_CORE_TOP = 0x102238;
    static final int COLOR_CERAMIC = 0xF4F4EB;
    static final int COLOR_MUTED = 0x6E859C;

    /** Diagnostic severity classification for abnormal workshop machines. */
    enum Issue {
        NO_POWER(0, COLOR_NO_POWER),
        STARVED(3, COLOR_STARVED),
        BLOCKED(1, COLOR_BLOCKED),
        UNFORMED(2, COLOR_UNFORMED);

        private final int priority;
        private final int rgb;

        Issue(int priority, int rgb) {
            this.priority = priority;
            this.rgb = rgb;
        }

        /** Lower value means higher operational urgency (NO_POWER < BLOCKED < UNFORMED < STARVED). */
        int priority() { return priority; }

        /** 24-bit RGB accent color for badges and HUD counters. */
        int rgb() { return rgb; }
    }

    /** Immutable badge candidate used for sorting, capping, and rendering. */
    record Badge(BlockPos pos, Issue issue, float blockHeight, double distSq) {}

    /** Aggregated counts of all detected issues inside the scan volume. */
    record Summary(int noPower, int starvedOrUnformed, int blocked) {
        static final Summary EMPTY = new Summary(0, 0, 0);
        int total() { return noPower + starvedOrUnformed + blocked; }
    }

    // Lazy client-only holders keep standalone unit tests free from GLFW/RenderSystem initialization.
    private static final class Keys {
        static final KeyMapping TOGGLE = new KeyMapping(
            "key.sencly.bottleneck_hud", GLFW.GLFW_KEY_B, "key.categories.sencly");
    }

    private static final class BadgePass extends RenderType {
        private BadgePass() {
            super("", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
        }

        static final RenderType TYPE = create(
            "sencly_workshop_bottleneck_badges",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            1 << 16,
            false,
            false,
            CompositeState.builder()
                .setShaderState(POSITION_COLOR_SHADER)
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setDepthTestState(LEQUAL_DEPTH_TEST)
                .setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL)
                .createCompositeState(false));
    }

    private static boolean manualEnabled;
    private static long lastScanTick = Long.MIN_VALUE;
    private static ResourceKey<Level> lastDimension;
    private static List<Badge> cachedBadges = List.of();
    private static Summary cachedSummary = Summary.EMPTY;

    // ==================== Pure Classification & Selection Helpers (Unit-Testable) ====================

    static Issue higherPriority(Issue a, Issue b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.priority() <= b.priority() ? a : b;
    }

    /**
     * Classifies machines with synced WorkshopVisual WORKING / FORMED / SIGNAL properties
     * (ProcessPlant single-block & multiblock structures, and Fabricator halls).
     */
    static Issue classifySignalMachine(boolean isMultiblock, boolean formed, boolean working,
                                       int signal, boolean redstonePaused, boolean outputBlocked) {
        if (isMultiblock && !formed) return Issue.UNFORMED;
        if (working) return null;
        if (redstonePaused || outputBlocked) return Issue.BLOCKED;
        if (signal == 2) return Issue.NO_POWER;
        return Issue.STARVED;
    }

    /** Classifies an Assembler from its client-synced readout state and redstone pause. */
    static Issue classifyAssembler(String state, boolean redstonePaused) {
        if (redstonePaused || "pause".equals(state)) return Issue.BLOCKED;
        if ("energy".equals(state)) return Issue.NO_POWER;
        if ("craft".equals(state) || "powered".equals(state) || "changed".equals(state)) return null;
        return Issue.STARVED;
    }

    /** Classifies Space Elevator and Singularity Ring landmarks (formed & unpaused non-working = underpowered). */
    static Issue classifyLandmark(boolean formed, boolean working, boolean redstonePaused) {
        if (!formed) return Issue.UNFORMED;
        if (working) return null;
        if (redstonePaused) return Issue.BLOCKED;
        return Issue.NO_POWER;
    }

    /** Classifies Matrix Lab controllers (standalone tier-1 benches actively working are healthy). */
    static Issue classifyMatrixLab(boolean formed, boolean working) {
        if (working) return null;
        if (!formed) return Issue.UNFORMED;
        return Issue.STARVED;
    }

    /** Classifies Substation transformers and power turbines/generators. */
    static Issue classifySubstation(boolean transformer, boolean working, boolean redstonePaused) {
        if (working) return null;
        if (redstonePaused) return Issue.BLOCKED;
        return transformer ? Issue.NO_POWER : Issue.STARVED;
    }

    /** Classifies Dyson Swarm orbital units (Rail Ejector, Vertical Silo, Ray Receiver). */
    static Issue classifyOrbitalUnit(boolean formed, boolean working) {
        if (!formed) return Issue.UNFORMED;
        if (working) return null;
        return Issue.STARVED;
    }

    /** Classifies Planetary / Interstellar Logistics Towers (formed idle towers between launches are normal). */
    static Issue classifyLogisticsTower(boolean formed) {
        return formed ? null : Issue.UNFORMED;
    }

    /** Classifies Smelter, Crusher, and Refiner machines from synced cargo/head/charge fields. */
    static Issue classifySmelterOrRefiner(boolean outputBlocked, boolean hasInput, boolean hasFuel) {
        if (outputBlocked) return Issue.BLOCKED;
        if (!hasInput || !hasFuel) return Issue.STARVED;
        return null;
    }

    /** Classifies electric and starter Miner drills from synced cargo/ore/power/fuel state. */
    static Issue classifyMiner(boolean outputFull, boolean hasOre, boolean electricOnly,
                               boolean hasPower, boolean needsFuel, boolean hasFuel) {
        if (outputFull) return Issue.BLOCKED;
        if (!hasOre) return Issue.STARVED;
        if (electricOnly && !hasPower) return Issue.NO_POWER;
        if (!electricOnly && needsFuel && !hasPower && !hasFuel) return Issue.STARVED;
        return null;
    }

    /** Classifies Charging Dock stations. */
    static Issue classifyDock(boolean redstonePaused, boolean hasSupportedItem, boolean itemFull, boolean hasCharge) {
        if (redstonePaused) return Issue.BLOCKED;
        if (hasSupportedItem && !itemFull && !hasCharge) return Issue.NO_POWER;
        return null;
    }

    /** Classifies Coal Generators. */
    static Issue classifyCoalGenerator(boolean working, boolean redstonePaused) {
        if (working) return null;
        if (redstonePaused) return Issue.BLOCKED;
        return Issue.STARVED;
    }

    /**
     * Deduplicates a set of blocked conveyor belts (mapped to their downstream neighbor position)
     * down to root downstream jam heads.
     * - Acyclic chains produce exactly 1 marker at the downstream head (whose next is not blocked).
     * - Closed loops (and lassos entering loops) produce exactly 1 deterministic marker per cycle
     *   chosen by the minimum element under {@code order}.
     */
    static <P> Set<P> deduplicateBlockedBelts(Map<P, P> blockedNextByPos, Comparator<? super P> order) {
        if (blockedNextByPos == null || blockedNextByPos.isEmpty()) return Set.of();
        List<P> sortedNodes = new ArrayList<>(blockedNextByPos.keySet());
        sortedNodes.sort(order);

        Set<P> heads = new LinkedHashSet<>();
        // Pass 1: Downstream sinks (acyclic jam heads whose next position is not in the blocked belt set).
        for (P node : sortedNodes) {
            P next = blockedNextByPos.get(node);
            if (next == null || !blockedNextByPos.containsKey(next)) {
                heads.add(node);
            }
        }

        // Pass 2: Detect closed loops (including lassos feeding into loops) in O(V) time.
        Set<P> visited = new HashSet<>(sortedNodes.size() * 2);
        for (P start : sortedNodes) {
            if (visited.contains(start)) continue;
            Map<P, Integer> pathIndex = new LinkedHashMap<>();
            List<P> path = new ArrayList<>();
            P cur = start;
            while (cur != null && blockedNextByPos.containsKey(cur) && !visited.contains(cur)) {
                Integer seenAt = pathIndex.get(cur);
                if (seenAt != null) {
                    // Found a closed cycle: pick the minimum node in the cycle for 100% determinism.
                    P rep = path.get(seenAt);
                    for (int i = seenAt + 1; i < path.size(); i++) {
                        P candidate = path.get(i);
                        if (order.compare(candidate, rep) < 0) rep = candidate;
                    }
                    heads.add(rep);
                    break;
                }
                pathIndex.put(cur, path.size());
                path.add(cur);
                cur = blockedNextByPos.get(cur);
            }
            visited.addAll(path);
        }
        return heads;
    }

    /** Sorts abnormal machine markers by ascending distance (priority & position tie-break) and caps at {@code maxCount}. */
    static List<Badge> selectNearest(List<Badge> candidates, int maxCount) {
        if (candidates == null || candidates.isEmpty() || maxCount <= 0) return List.of();
        List<Badge> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparingDouble(Badge::distSq)
            .thenComparingInt(b -> b.issue().priority())
            .thenComparing(Badge::pos));
        if (sorted.size() <= maxCount) return List.copyOf(sorted);
        return List.copyOf(sorted.subList(0, maxCount));
    }

    /** Computes category counts across all flagged markers inside the scan volume. */
    static Summary summarize(List<Badge> markers) {
        if (markers == null || markers.isEmpty()) return Summary.EMPTY;
        int noPower = 0, starvedOrUnformed = 0, blocked = 0;
        for (Badge b : markers) {
            switch (b.issue()) {
                case NO_POWER -> noPower++;
                case STARVED, UNFORMED -> starvedOrUnformed++;
                case BLOCKED -> blocked++;
            }
        }
        return new Summary(noPower, starvedOrUnformed, blocked);
    }

    /** Smoothstep alpha fade: 1.0 within 20 blocks, fading smoothly to 0.0 across 20..28 blocks. */
    static float distanceAlpha(float dist) {
        if (!Float.isFinite(dist)) return 0.0f;
        if (dist <= FADE_START_DIST) return 1.0f;
        if (dist >= FADE_END_DIST) return 0.0f;
        float t = (dist - FADE_START_DIST) / (FADE_END_DIST - FADE_START_DIST);
        return 1.0f - t * t * (3.0f - 2.0f * t);
    }

    /** Smooth billboard half-size (in blocks) scaling slightly with distance to stay legible across halls. */
    static float distanceScale(float dist) {
        if (!Float.isFinite(dist)) return 0.24f;
        float clamped = Math.clamp(dist, 2.0f, FADE_END_DIST);
        float t = (clamped - 2.0f) / (FADE_END_DIST - 2.0f);
        return 0.24f + 0.22f * t;
    }

    /** Smooth vertical hover offset in [-0.06, +0.06] blocks around BASE_FLOAT_HEIGHT (0.65 -> 0.59..0.71). */
    static float bobOffset(float timeTicks, float phaseRad) {
        return BOB_AMPLITUDE * (float) Math.sin(timeTicks * 0.12f + phaseRad);
    }

    // ==================== NeoForge Client Lifecycle & Event Hooks ====================

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(Keys.TOGGLE);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        manualEnabled = false;
        clearCache();
    }

    private static void clearCache() {
        lastScanTick = Long.MIN_VALUE;
        lastDimension = null;
        cachedBadges = List.of();
        cachedSummary = Summary.EMPTY;
    }

    private static boolean uiReady(Minecraft mc) {
        return mc.player != null && mc.level != null && mc.screen == null && !mc.options.hideGui
            && mc.player.isAlive() && !mc.player.isSpectator() && !SenclyHooks.isCutsceneActive();
    }

    private static boolean hasInspectionGear(Player player) {
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.is(FieldKit.VISOR.get()) || head.is(FieldKit.VISOR2.get()) || VisorScan.equipped(player) != null) {
            return true;
        }
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        return main.is(FieldKit.WRENCH.get()) || main.is(Equipment.PROBE.get())
            || off.is(FieldKit.WRENCH.get()) || off.is(Equipment.PROBE.get());
    }

    private static boolean isInspectionActive(Player player) {
        return manualEnabled || hasInspectionGear(player);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            clearCache();
            return;
        }

        // Consume toggle hotkey B whenever in-world with no modal screen open.
        while (Keys.TOGGLE.consumeClick()) {
            if (mc.screen == null && mc.player.isAlive() && !mc.player.isSpectator() && !SenclyHooks.isCutsceneActive()) {
                manualEnabled = !manualEnabled;
                ControlDeck.click();
                Component feedback = manualEnabled
                    ? Component.literal("◆ 车间瓶颈巡检已开启").withStyle(s -> s.withColor(COLOR_HEALTHY))
                    : Component.literal("◆ 车间瓶颈巡检已关闭").withStyle(s -> s.withColor(0x9CB6CB));
                mc.player.displayClientMessage(feedback, true);
                lastScanTick = Long.MIN_VALUE;
            }
        }

        if (!uiReady(mc) || !isInspectionActive(mc.player)) {
            if (!cachedBadges.isEmpty() || cachedSummary.total() != 0) {
                clearCache();
            }
            return;
        }

        Level level = mc.level;
        long now = level.getGameTime();
        ResourceKey<Level> dim = level.dimension();
        if (dim != lastDimension || lastScanTick == Long.MIN_VALUE || now < lastScanTick
                || now - lastScanTick >= SCAN_INTERVAL_TICKS) {
            lastScanTick = now;
            lastDimension = dim;
            scanNearby(level, mc.player);
        }
    }

    // ==================== Fast O(BlockEntities) Chunk-Local Scan ====================

    private static void scanNearby(Level level, Player player) {
        BlockPos origin = player.blockPosition();
        int ox = origin.getX(), oy = origin.getY(), oz = origin.getZ();
        double px = player.getX(), py = player.getY(), pz = player.getZ();

        int minCx = (ox - HORIZONTAL_RADIUS) >> 4;
        int maxCx = (ox + HORIZONTAL_RADIUS) >> 4;
        int minCz = (oz - HORIZONTAL_RADIUS) >> 4;
        int maxCz = (oz + HORIZONTAL_RADIUS) >> 4;

        List<Badge> found = new ArrayList<>();
        Map<BlockPos, BlockPos> blockedBelts = new HashMap<>();

        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be == null || be.isRemoved()) continue;
                    BlockPos pos = be.getBlockPos();
                    if (!level.hasChunkAt(pos)) continue;

                    int dx = pos.getX() - ox;
                    int dy = pos.getY() - oy;
                    int dz = pos.getZ() - oz;
                    if (Math.abs(dy) > VERTICAL_RADIUS || dx * dx + dz * dz > HORIZONTAL_RADIUS_SQ) continue;

                    BlockState state = be.getBlockState();
                    if (be instanceof Machine machine && machine.belt) {
                        if (machine.blocked) {
                            BlockPos immutablePos = pos.immutable();
                            blockedBelts.put(immutablePos, immutablePos.relative(machine.direction()).immutable());
                        }
                        continue;
                    }

                    Issue issue = classifyBlockEntity(level, pos, state, be);
                    if (issue != null) {
                        double distSq = centerDistSq(pos, px, py, pz);
                        found.add(new Badge(pos.immutable(), issue, badgeHeight(state), distSq));
                    }
                }
            }
        }

        if (!blockedBelts.isEmpty()) {
            Set<BlockPos> heads = deduplicateBlockedBelts(blockedBelts, BlockPos::compareTo);
            for (BlockPos head : heads) {
                found.add(new Badge(head, Issue.BLOCKED, 0.3125f, centerDistSq(head, px, py, pz)));
            }
        }

        cachedSummary = summarize(found);
        cachedBadges = selectNearest(found, MAX_BADGES);
    }

    private static double centerDistSq(BlockPos pos, double px, double py, double pz) {
        double dx = (pos.getX() + 0.5) - px;
        double dy = (pos.getY() + 0.5) - py;
        double dz = (pos.getZ() + 0.5) - pz;
        return dx * dx + dy * dy + dz * dz;
    }

    private static boolean isRedstonePaused(Level level, BlockPos pos) {
        if (!level.hasChunksAt(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) return false;
        return level.hasNeighborSignal(pos);
    }

    private static float badgeHeight(BlockState state) {
        if (state.getBlock() instanceof MachineBlock mb) {
            if (mb.belt) return 0.3125f;
            if (state.is(Industry.SPLITTER.get()) || state.is(Industry.PRIORITY_SPLITTER.get())
                    || state.is(Industry.SORTER.get())) {
                return 0.625f;
            }
        }
        return 1.0f;
    }

    private static Issue classifyBlockEntity(Level level, BlockPos pos, BlockState state, BlockEntity be) {
        if (be instanceof ProcessPlant plant) {
            boolean isMultiblock = plant.design != null;
            boolean formed = !isMultiblock || state.getOptionalValue(WorkshopVisual.FORMED).orElse(false);
            boolean working = state.getOptionalValue(WorkshopVisual.WORKING).orElse(false);
            int signal = state.getOptionalValue(WorkshopVisual.SIGNAL).orElse(0);
            boolean moored = plant.station.equals("shipyard")
                && (plant.yardSignal & (1 << 16)) != 0 && (plant.yardSignal & 0xFF) == 120;
            return classifySignalMachine(isMultiblock, formed, working, signal, isRedstonePaused(level, pos), moored);
        }
        if (be instanceof Fabricator) {
            boolean formed = state.getOptionalValue(WorkshopVisual.FORMED).orElse(false);
            boolean working = state.getOptionalValue(WorkshopVisual.WORKING).orElse(false);
            int signal = state.getOptionalValue(WorkshopVisual.SIGNAL).orElse(0);
            return classifySignalMachine(true, formed, working, signal, isRedstonePaused(level, pos), false);
        }
        if (be instanceof SpaceElevator || be instanceof SingularityRing) {
            boolean formed = state.getOptionalValue(WorkshopVisual.FORMED).orElse(false);
            boolean working = state.getOptionalValue(WorkshopVisual.WORKING).orElse(false);
            return classifyLandmark(formed, working, isRedstonePaused(level, pos));
        }
        if (be instanceof MatrixManufacturer) {
            boolean formed = state.getOptionalValue(WorkshopVisual.FORMED).orElse(false);
            boolean working = state.getOptionalValue(WorkshopVisual.WORKING).orElse(false);
            return classifyMatrixLab(formed, working);
        }
        if (be instanceof Substation.Unit unit) {
            boolean working = state.getOptionalValue(WorkshopVisual.WORKING).orElse(false)
                || (unit instanceof Substation.StarUnit star && star.clientActive);
            boolean redstone = !unit.transformer() && isRedstonePaused(level, pos);
            return classifySubstation(unit.transformer(), working, redstone);
        }
        if (be instanceof OrbitalUnit) {
            boolean formed = state.getOptionalValue(WorkshopVisual.FORMED).orElse(false);
            boolean working = state.getOptionalValue(WorkshopVisual.WORKING).orElse(false);
            return classifyOrbitalUnit(formed, working);
        }
        if (be instanceof LogisticsTower.TowerBE) {
            boolean formed = state.getOptionalValue(WorkshopVisual.FORMED).orElse(false);
            return classifyLogisticsTower(formed);
        }
        if (be instanceof CoalGenerator.Engine) {
            boolean working = state.getOptionalValue(WorkshopVisual.WORKING).orElse(false);
            return classifyCoalGenerator(working, isRedstonePaused(level, pos));
        }
        if (be instanceof Assembler asm) {
            return classifyAssembler(asm.state, isRedstonePaused(level, pos));
        }
        if (be instanceof Splitter || be instanceof PrioritySplitter || be instanceof Sorter) {
            return ((Machine) be).blocked ? Issue.BLOCKED : null;
        }
        if (be instanceof Dock dock) {
            boolean supported = Dock.supports(dock.cargo);
            boolean itemFull = false;
            if (supported) {
                var battery = new FieldKit.Battery(dock.cargo);
                itemFull = battery.getEnergyStored() >= battery.getMaxEnergyStored();
            }
            return classifyDock(isRedstonePaused(level, pos), supported, itemFull, dock.charge > 0);
        }
        if (be instanceof Smelter smelter) {
            boolean crusher = state.is(Industry.CRUSHER.get());
            Item out = Smelter.result(smelter.cargo, crusher);
            boolean room = smelter.head.isEmpty()
                || (smelter.head.is(out) && smelter.head.getCount() <= Machine.CAPACITY - (crusher ? 2 : 1));
            boolean outputBlocked = smelter.head.getCount() >= Machine.CAPACITY || (out != Items.AIR && !room);
            boolean hasInput = !smelter.cargo.isEmpty() && out != Items.AIR;
            return classifySmelterOrRefiner(outputBlocked, hasInput, smelter.charge > 0);
        }
        if (be instanceof Refiner refiner) {
            boolean outputBlocked = refiner.head.getCount() >= Machine.CAPACITY;
            if (!outputBlocked && !refiner.cargo.isEmpty() && !refiner.head.isEmpty()) {
                var match = level.getRecipeManager().getRecipeFor(
                    RecipeType.SMELTING, new SingleRecipeInput(refiner.cargo), level);
                if (match.isPresent()) {
                    ItemStack product = match.get().value().assemble(
                        new SingleRecipeInput(refiner.cargo.copyWithCount(1)), level.registryAccess());
                    if (!product.isEmpty() && !Refiner.canStoreOutput(refiner.head, product)) {
                        outputBlocked = true;
                    }
                }
            }
            return classifySmelterOrRefiner(outputBlocked, !refiner.cargo.isEmpty(), refiner.charge > 0);
        }
        if (be instanceof Machine miner && miner.drive != null) {
            boolean outputFull = miner.cargo.getCount() >= Machine.CAPACITY;
            BlockPos below = pos.below();
            boolean hasOre = true;
            if (level.hasChunkAt(below)) {
                hasOre = level.getBlockEntity(below) instanceof OreCell cell
                    && cell.left(Production.client, level.getGameTime()) > 0;
            }
            boolean starter = state.is(Industry.MINER.get());
            int draw = miner.drawPerItem();
            boolean hasPower = miner.drive.getEnergyStored() >= draw || miner.progress > 0;
            return classifyMiner(outputFull, hasOre, !starter, hasPower, Production.client.fuel(), miner.charge > 0);
        }
        return null;
    }

    // ==================== 3D World-Space Billboard Holographic Badges (Iris-Safe) ====================

    @SubscribeEvent
    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (!uiReady(mc) || !isInspectionActive(mc.player) || cachedBadges.isEmpty()) return;

        Vec3 cam = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = (mc.level.getGameTime() % 24000L) + partial;

        // Sort back-to-front relative to live camera so translucent badges composite cleanly.
        record RenderBadge(Badge badge, float dist, float alpha) {}
        List<RenderBadge> drawList = new ArrayList<>(cachedBadges.size());
        for (Badge badge : cachedBadges) {
            BlockPos p = badge.pos();
            double dx = (p.getX() + 0.5) - cam.x;
            double dy = (p.getY() + badge.blockHeight() + BASE_FLOAT_HEIGHT) - cam.y;
            double dz = (p.getZ() + 0.5) - cam.z;
            float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float alpha = distanceAlpha(dist);
            if (alpha > 0.015f) {
                drawList.add(new RenderBadge(badge, dist, alpha));
            }
        }
        if (drawList.isEmpty()) return;
        drawList.sort((a, b) -> Float.compare(b.dist(), a.dist()));

        // Flush immediately via Tesselator + RenderType.draw so badges never suffer Iris deferred batching artifacts.
        PoseStack pose = event.getPoseStack();
        var camRot = event.getCamera().rotation();
        BufferBuilder out = Tesselator.getInstance().begin(BadgePass.TYPE.mode(), BadgePass.TYPE.format());
        MeshData mesh = null;
        try {
            for (RenderBadge item : drawList) {
                Badge b = item.badge();
                BlockPos p = b.pos();
                float phase = hashPhase(p);
                float wy = p.getY() + b.blockHeight() + BASE_FLOAT_HEIGHT + bobOffset(time, phase);
                float scale = distanceScale(item.dist());

                pose.pushPose();
                try {
                    pose.translate((p.getX() + 0.5) - cam.x, wy - cam.y, (p.getZ() + 0.5) - cam.z);
                    pose.mulPose(camRot);
                    pose.scale(scale, scale, scale);
                    emitBadge(out, pose.last().pose(), b.issue(), item.alpha(), time, phase);
                } finally {
                    pose.popPose();
                }
            }
            mesh = out.build();
        } finally {
            if (mesh == null) {
                try {
                    MeshData discard = out.build();
                    if (discard != null) discard.close();
                } catch (Throwable ignored) {}
            }
        }

        if (mesh != null) {
            BadgePass.TYPE.draw(mesh);
        }
    }

    private static float hashPhase(BlockPos p) {
        int h = (p.getX() * 73856093) ^ (p.getY() * 19349663) ^ (p.getZ() * 83492791);
        return (h & 1023) * (float) (Math.TAU / 1024.0);
    }

    private static void emitBadge(VertexConsumer out, Matrix4f m, Issue issue, float distAlpha, float time, float phase) {
        int accent = issue.rgb();
        boolean urgent = issue == Issue.NO_POWER;
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * (urgent ? 0.28f : 0.16f) + phase);

        // Layer 0 (z = 0.000): Subtle pulsing outer holographic halo diamond ring
        float haloInner = 1.04f + (urgent ? 0.07f : 0.04f) * pulse;
        float haloOuter = haloInner + (urgent ? 0.18f : 0.12f);
        int haloAlpha = Math.round((urgent ? (64 + 86 * pulse) : (42 + 48 * pulse)) * distAlpha);
        if (haloAlpha > 2) {
            emitDiamondRing(out, m, haloInner, haloOuter, 0.000f, argb(accent, haloAlpha));
        }

        // Layer 1 (z = 0.003): Outer glowing aerospace diamond rim + downward target pointer chevron
        int rimAlpha = Math.round((urgent ? (220 + 35 * pulse) : 228) * distAlpha);
        emitDiamondRing(out, m, 0.87f, 1.01f, 0.003f, argb(accent, rimAlpha));
        emitDownPointer(out, m, 0.003f, argb(accent, Math.round(210 * distAlpha)));

        // Subtle ceramic-white cardinal vertex ticks on the outer rim
        int tickCol = argb(COLOR_CERAMIC, Math.round(180 * distAlpha));
        emitRect(out, m, -0.05f, 0.94f, 0.05f, 1.04f, 0.004f, tickCol);
        emitRect(out, m, -1.04f, -0.05f, -0.94f, 0.05f, 0.004f, tickCol);
        emitRect(out, m, 0.94f, -0.05f, 1.04f, 0.05f, 0.004f, tickCol);

        // Layer 2 (z = 0.006): Dark translucent slate diamond core (#0A1524) + inner hairline double rim
        int coreTop = argb(COLOR_CORE_TOP, Math.round(216 * distAlpha));
        int coreBot = argb(COLOR_CORE_SLATE, Math.round(234 * distAlpha));
        emitDiamondFilled(out, m, 0.87f, 0.006f, coreTop, coreBot);

        int innerRimCol = argb(accent, Math.round((urgent ? (145 + 65 * pulse) : 145) * distAlpha));
        emitDiamondRing(out, m, 0.72f, 0.78f, 0.008f, innerRimCol);

        // Layer 3 (z = 0.011): Razor-sharp vector geometric icon (pure quads, zero font blur)
        int iconMain = argb(blendRgb(accent, COLOR_CERAMIC, urgent ? 0.16f + 0.18f * pulse : 0.18f),
            Math.round(248 * distAlpha));
        int iconHighlight = argb(COLOR_CERAMIC, Math.round(185 * distAlpha));

        switch (issue) {
            case NO_POWER -> emitLightningIcon(out, m, 0.011f, iconMain, iconHighlight);
            case BLOCKED -> emitPauseIcon(out, m, 0.011f, iconMain, iconHighlight);
            case STARVED -> emitExclamationIcon(out, m, 0.011f, iconMain, iconHighlight);
            case UNFORMED -> {
                emitExclamationIcon(out, m, 0.011f, iconMain, iconHighlight);
                // Crisp plasma-cyan blueprint reticle ticks distinguish unformed structures from starved lines
                int cyanTick = argb(COLOR_HEALTHY, Math.round(215 * distAlpha));
                emitBlueprintTicks(out, m, 0.010f, cyanTick);
            }
        }
    }

    private static void emitDiamondFilled(VertexConsumer out, Matrix4f m, float r, float z, int topCol, int botCol) {
        int midCol = blendArgb(topCol, botCol, 0.5f);
        // Single quad with vertices at Top, Left, Bottom, Right (exact diamond!)
        out.addVertex(m, 0f, r, z).setColor(topCol);
        out.addVertex(m, -r, 0f, z).setColor(midCol);
        out.addVertex(m, 0f, -r, z).setColor(botCol);
        out.addVertex(m, r, 0f, z).setColor(midCol);
    }

    private static void emitDiamondRing(VertexConsumer out, Matrix4f m, float inner, float outer, float z, int col) {
        // 4 mitered trapezoidal edges connecting Top -> Left -> Bottom -> Right -> Top
        emitQuad(out, m, 0f, outer, -outer, 0f, -inner, 0f, 0f, inner, z, col);
        emitQuad(out, m, -outer, 0f, 0f, -outer, 0f, -inner, -inner, 0f, z, col);
        emitQuad(out, m, 0f, -outer, outer, 0f, inner, 0f, 0f, -inner, z, col);
        emitQuad(out, m, outer, 0f, 0f, outer, 0f, inner, inner, 0f, z, col);
    }

    private static void emitDownPointer(VertexConsumer out, Matrix4f m, float z, int col) {
        // Sleek tapered downward reticle chevron beneath the diamond pointing at the flagged block
        emitQuad(out, m, -0.17f, -1.03f, 0.17f, -1.03f, 0.02f, -1.24f, -0.02f, -1.24f, z, col);
    }

    private static void emitLightningIcon(VertexConsumer out, Matrix4f m, float z, int col, int sheen) {
        // Upper bolt blade: top-right to mid-left
        emitQuad(out, m, 0.10f, 0.50f, 0.22f, 0.50f, 0.04f, -0.03f, -0.27f, -0.03f, z, col);
        // Lower bolt blade: mid-right to bottom-left
        emitQuad(out, m, -0.04f, 0.04f, 0.27f, 0.04f, -0.10f, -0.50f, -0.22f, -0.50f, z, col);
        // Crisp luminous core bevel across center bolt spine
        emitQuad(out, m, 0.08f, 0.34f, 0.14f, 0.34f, -0.02f, 0.03f, -0.14f, 0.03f, z + 0.001f, sheen);
        emitQuad(out, m, 0.02f, -0.02f, 0.14f, -0.02f, -0.08f, -0.34f, -0.14f, -0.34f, z + 0.001f, sheen);
    }

    private static void emitPauseIcon(VertexConsumer out, Matrix4f m, float z, int col, int sheen) {
        // Twin bold vertical pause bars ||
        emitRect(out, m, -0.29f, -0.35f, -0.09f, 0.35f, z, col);
        emitRect(out, m, 0.09f, -0.35f, 0.29f, 0.35f, z, col);
        // Top ceramic edge gleams
        emitRect(out, m, -0.28f, 0.27f, -0.10f, 0.34f, z + 0.001f, sheen);
        emitRect(out, m, 0.10f, 0.27f, 0.28f, 0.34f, z + 0.001f, sheen);
    }

    private static void emitExclamationIcon(VertexConsumer out, Matrix4f m, float z, int col, int sheen) {
        // Tapered bold vertical stem
        emitQuad(out, m, -0.12f, 0.44f, 0.12f, 0.44f, 0.08f, -0.08f, -0.08f, -0.08f, z, col);
        // Top ceramic edge highlight
        emitRect(out, m, -0.10f, 0.36f, 0.10f, 0.43f, z + 0.001f, sheen);
        // Bottom square dot
        emitRect(out, m, -0.10f, -0.42f, 0.10f, -0.22f, z, col);
    }

    private static void emitBlueprintTicks(VertexConsumer out, Matrix4f m, float z, int col) {
        // Four tiny inner diagonal blueprint framing notches at (+-0.36, +-0.36)
        float d = 0.35f, s = 0.07f;
        emitRect(out, m, -d - s, d - 0.02f, -d + s, d + 0.03f, z, col);
        emitRect(out, m, d - s, d - 0.02f, d + s, d + 0.03f, z, col);
        emitRect(out, m, -d - s, -d - 0.03f, -d + s, -d + 0.02f, z, col);
        emitRect(out, m, d - s, -d - 0.03f, d + s, -d + 0.02f, z, col);
    }

    private static void emitRect(VertexConsumer out, Matrix4f m,
                                 float x0, float y0, float x1, float y1, float z, int col) {
        emitQuad(out, m, x0, y1, x1, y1, x1, y0, x0, y0, z, col);
    }

    private static void emitQuad(VertexConsumer out, Matrix4f m,
                                 float x0, float y0, float x1, float y1,
                                 float x2, float y2, float x3, float y3, float z, int col) {
        out.addVertex(m, x0, y0, z).setColor(col);
        out.addVertex(m, x1, y1, z).setColor(col);
        out.addVertex(m, x2, y2, z).setColor(col);
        out.addVertex(m, x3, y3, z).setColor(col);
    }

    private static int argb(int rgb, int alpha) {
        return (Math.clamp(alpha, 0, 255) << 24) | (rgb & 0x00FFFFFF);
    }

    private static int blendRgb(int a, int b, float t) {
        t = Math.clamp(t, 0f, 1f);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (ar + (br - ar) * t) << 16)
            | ((int) (ag + (bg - ag) * t) << 8)
            | (int) (ab + (bb - ab) * t);
    }

    private static int blendArgb(int a, int b, float t) {
        t = Math.clamp(t, 0f, 1f);
        int aa = (a >>> 24) & 255, ba = (b >>> 24) & 255;
        return argb(blendRgb(a, b, t), (int) (aa + (ba - aa) * t));
    }

    // ==================== Compact Aerospace 2D Telemetry HUD Strip ====================

    @SubscribeEvent
    public static void renderHud(RenderGuiLayerEvent.Post event) {
        if (!event.getName().equals(VanillaGuiLayers.HOTBAR)) return;
        Minecraft mc = Minecraft.getInstance();
        if (!uiReady(mc) || !isInspectionActive(mc.player)) return;

        Summary s = cachedSummary;
        // Show pill whenever issues exist while inspecting, OR whenever hotkey-toggled ON.
        if (s.total() == 0 && !manualEnabled) return;

        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        int y = 10;
        int h = 16;

        String title = "◆ 车间巡检";
        String sep = " · ";
        int padL = 8;
        int padR = 7;

        int accent;
        boolean urgent = s.noPower() > 0;
        if (s.total() == 0) accent = COLOR_HEALTHY;
        else if (urgent) accent = COLOR_NO_POWER;
        else if (s.blocked() > 0) accent = COLOR_BLOCKED;
        else accent = COLOR_STARVED;

        float pulse = 0.5f + 0.5f * (float) Math.sin(Util.getMillis() * (urgent ? 0.0085 : 0.0045));

        if (s.total() == 0) {
            String okText = "✓ 周边产线运行正常";
            int contentW = font.width(title) + 8 + font.width(okText);
            int w = Math.min(contentW + padL + padR, Math.max(120, g.guiWidth() - 20));
            int x = Math.max(10, g.guiWidth() - w - 10);
            drawAerospacePill(g, x, y, w, h, accent, false, pulse);
            int tx = x + padL;
            int ty = y + (h - font.lineHeight) / 2 + 1;
            g.drawString(font, title, tx, ty, ControlDeck.ICE, false);
            tx += font.width(title) + 8;
            if (tx + 16 < x + w - padR) {
                g.drawString(font, okText, tx, ty, 0xFF000000 | COLOR_HEALTHY, false);
            }
            return;
        }

        String pwrTxt = "⚡缺电 " + s.noPower();
        String stvTxt = "!缺料/未成 " + s.starvedOrUnformed();
        String blkTxt = "⏸堵塞 " + s.blocked();

        int pwrCol = s.noPower() > 0 ? (0xFF000000 | COLOR_NO_POWER) : (0xFF000000 | COLOR_MUTED);
        int stvCol = s.starvedOrUnformed() > 0 ? (0xFF000000 | COLOR_STARVED) : (0xFF000000 | COLOR_MUTED);
        int blkCol = s.blocked() > 0 ? (0xFF000000 | COLOR_BLOCKED) : (0xFF000000 | COLOR_MUTED);
        int sepCol = 0xFF47637D;

        int sepW = font.width(sep);
        int titleW = font.width(title);
        int pwrW = font.width(pwrTxt);
        int stvW = font.width(stvTxt);
        int blkW = font.width(blkTxt);

        int fullW = padL + titleW + 8 + pwrW + sepW + stvW + sepW + blkW + padR;
        int w = Math.min(fullW, Math.max(120, g.guiWidth() - 20));
        int x = Math.max(10, g.guiWidth() - w - 10);
        drawAerospacePill(g, x, y, w, h, accent, urgent, pulse);

        int tx = x + padL;
        int ty = y + (h - font.lineHeight) / 2 + 1;
        int rightLimit = x + w - padR;

        g.drawString(font, title, tx, ty, ControlDeck.ICE, false);
        tx += titleW + 8;

        if (tx + pwrW <= rightLimit) {
            g.drawString(font, pwrTxt, tx, ty, pwrCol, false);
            tx += pwrW;
        }
        if (tx + sepW + stvW <= rightLimit) {
            g.drawString(font, sep, tx, ty, sepCol, false);
            tx += sepW;
            g.drawString(font, stvTxt, tx, ty, stvCol, false);
            tx += stvW;
        }
        if (tx + sepW + blkW <= rightLimit) {
            g.drawString(font, sep, tx, ty, sepCol, false);
            tx += sepW;
            g.drawString(font, blkTxt, tx, ty, blkCol, false);
        }
    }

    private static void drawAerospacePill(GuiGraphics g, int x, int y, int w, int h,
                                          int accent, boolean urgentPulse, float pulse) {
        int right = x + w;
        int bottom = y + h;
        // Subtle outer glow halo
        g.renderOutline(x - 1, y - 1, w + 2, h + 2, argb(accent, urgentPulse ? Math.round(45 + 55 * pulse) : 42));
        // Deep aerospace slate glass gradient
        int topFill = urgentPulse ? argb(blendRgb(0x0B1626, 0x240E18, 0.35f * pulse), 228) : 0xE20B1523;
        int botFill = 0xEC070E18;
        g.fillGradient(x, y, right, bottom, topFill, botFill);
        // Ceramic top glass highlight sheen
        g.fill(x + 2, y + 1, right - 2, y + 2, 0x28F4F4EB);
        // Crisp titanium/accent hairline border
        int border = argb(blendRgb(0x2B465F, accent, urgentPulse ? 0.35f + 0.45f * pulse : 0.42f), 215);
        g.renderOutline(x, y, w, h, border);
        // Left signature aerospace status stripe (bright orange/red/cyan)
        int stripeCol = argb(accent, urgentPulse ? Math.round(175 + 80 * pulse) : 245);
        g.fill(x + 2, y + 3, x + 4, bottom - 3, stripeCol);
        // Precision top-left & bottom-right aerospace corner ticks
        int corner = argb(accent, 235);
        g.fill(x, y, x + 4, y + 1, corner);
        g.fill(x, y, x + 1, y + 4, corner);
        g.fill(right - 4, bottom - 1, right, bottom, corner);
        g.fill(right - 1, bottom - 4, right, bottom, corner);
    }
}
