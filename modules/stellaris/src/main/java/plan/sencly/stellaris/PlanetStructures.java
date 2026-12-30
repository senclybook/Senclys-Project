package plan.sencly.stellaris;

import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import plan.sencly.PlanetSurface;
import plan.sencly.SectorAtlas;
import plan.sencly.Sencly;
import plan.sencly.Warehouse;
import plan.sencly.research.Research;

/**
 * Deterministic, strictly chunk-local (dx, dz in [-6, +6]) White-Orange Pioneer Outpost Ruins
 * & Colonial Wreckage across all 6 alien exoplanet landscapes:
 * - GLACIER: 极地先驱观测穹顶 (White-Orange Geodesic Pioneer Observatory Dome + Ice/Amethyst Spire)
 * - BASALT:  地热钻井残骸站 (Scorched Geothermal Borehole Derrick bridging an active fumarole pit)
 * - RIFT:    坠毁先驱轨道空投舱 (Tilted Crashed Orbital Drop-Pod with broken asymmetric solar wings)
 * - SALT:    晶盐光束校准阵 (Calcite & Quartz Resonator Ring around a Solar Calibration Mast)
 * - MESA:    深空微弱信标中继塔 (Tall Deep-Space Communications Relay Pylon with canted dish)
 * - TUNDRA:  先驱补给舱与着陆坪 (Frost-dusted Berth Deck Apron + Intact Vertical Orbital Supply Pod)
 */
final class PlanetStructures {
    static final String TAG_EXO_SALVAGE = "SenclyExoSalvage";
    static final String TAG_SPACE_SALVAGE = "SenclySpaceSalvage";

    /** Strict chunk-local half-span around chunk center (minX + 8, minZ + 8) -> [minX + 2, minX + 14]. */
    static final int MAX_OFFSET = 6;
    /** Maximum downward slope-cushioning depth under foundation pillars. */
    static final int FOUNDATION_DEPTH = 3;
    private static final Pattern RESOURCE_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    private PlanetStructures() {}

    /** Pure-Java material palette resolved lazily into real Sencly / vanilla BlockStates during worldgen. */
    enum Material {
        AIR("minecraft:air", true),
        CLEAN_CASING("sencly:clean_casing", false),
        BERTH_DECK("sencly:berth_deck", false),
        MACHINE_CASING("sencly:machine_casing", false),
        DYSON_CASING("sencly:dyson_casing", false),
        LOAD_BEAM("sencly:load_beam", false),
        PIPE_RACK("sencly:pipe_rack", false),
        COOLING_LOOP("sencly:cooling_loop", false),
        SERVICE_PANEL("sencly:service_panel", false),
        ORANGE_ACCENT("minecraft:orange_concrete", false),
        COPPER_TRIM("minecraft:waxed_cut_copper", false),
        RESEARCH_GLASS("sencly:research_glass", false),
        GUIDANCE_BEACON("sencly:guidance_beacon", false),
        SEA_LANTERN("minecraft:sea_lantern", false),
        GEOTHERMAL_VENT("sencly:geothermal_vent", false),
        IRON_BARS("minecraft:iron_bars", false),
        LIGHTNING_ROD("minecraft:lightning_rod", false),
        DEEPSLATE_BRICKS("minecraft:deepslate_bricks", false),
        POLISHED_DEEPSLATE("minecraft:polished_deepslate", false),
        DEEPSLATE_SLAB("minecraft:polished_deepslate_slab", false),
        QUARTZ_SLAB("minecraft:smooth_quartz_slab", false),
        BLUE_ICE("minecraft:blue_ice", false),
        PACKED_ICE("minecraft:packed_ice", false),
        AMETHYST("minecraft:amethyst_block", false),
        MAGMA("minecraft:magma_block", false),
        OBSIDIAN("minecraft:obsidian", false),
        BLACKSTONE_BRICKS("minecraft:polished_blackstone_bricks", false),
        GILDED_BLACKSTONE("minecraft:gilded_blackstone", false),
        BASALT_CHAR("minecraft:smooth_basalt", false),
        CALCITE("minecraft:calcite", false),
        QUARTZ_PILLAR("minecraft:quartz_pillar", false),
        TERRACOTTA_BASE("minecraft:orange_terracotta", false),
        SNOW_DRIFT("minecraft:snow_block", false);

        final String blockId;
        final boolean air;

        Material(String blockId, boolean air) {
            this.blockId = blockId;
            this.air = air;
        }

        boolean solid() { return !air; }

        boolean whiteOrangeIndustrial() {
            return switch (this) {
                case CLEAN_CASING, BERTH_DECK, MACHINE_CASING, DYSON_CASING, LOAD_BEAM,
                     PIPE_RACK, COOLING_LOOP, SERVICE_PANEL, ORANGE_ACCENT, COPPER_TRIM,
                     RESEARCH_GLASS, GUIDANCE_BEACON, SEA_LANTERN -> true;
                default -> false;
            };
        }
    }

    record BlockPlacement(int dx, int dy, int dz, Material material) {}
    record Footing(int dx, int dy, int dz, Material fill) {}
    record CrateAnchor(int dx, int dy, int dz) {}
    record LootEntry(String itemId, int count) {}

    record LandmarkPlan(
            SectorAtlas.Landscape landscape,
            List<BlockPlacement> blocks,
            List<Footing> footings,
            CrateAnchor crate) {
        int solidCount() {
            int n = 0;
            for (BlockPlacement b : blocks) if (b.material().solid()) n++;
            return n;
        }

        int industrialCount() {
            int n = 0;
            for (BlockPlacement b : blocks) if (b.material().whiteOrangeIndustrial()) n++;
            return n;
        }

        Material materialAt(int dx, int dy, int dz) {
            for (BlockPlacement b : blocks) {
                if (b.dx() == dx && b.dy() == dy && b.dz() == dz) return b.material();
            }
            return null;
        }

        boolean withinChunkBounds() {
            if (crate == null || !inChunkBounds(crate.dx(), crate.dz())) return false;
            for (BlockPlacement b : blocks) {
                if (!inChunkBounds(b.dx(), b.dz())) return false;
            }
            for (Footing f : footings) {
                if (!inChunkBounds(f.dx(), f.dz())) return false;
            }
            return true;
        }
    }

    static boolean inChunkBounds(int dx, int dz) {
        return Math.abs(dx) <= MAX_OFFSET && Math.abs(dz) <= MAX_OFFSET;
    }

    static boolean isValidResourceId(String id) {
        return id != null && RESOURCE_ID.matcher(id).matches();
    }

    private static final class PlanBuilder {
        private final SectorAtlas.Landscape landscape;
        private final int rot;
        private final Map<Long, BlockPlacement> blocks = new LinkedHashMap<>();
        private final Map<Long, Footing> footings = new LinkedHashMap<>();
        private CrateAnchor crate;

        PlanBuilder(SectorAtlas.Landscape landscape, int rot) {
            this.landscape = landscape;
            this.rot = Math.floorMod(rot, 4);
        }

        private int rx(int dx, int dz) {
            return switch (rot) {
                case 1 -> -dz;
                case 2 -> -dx;
                case 3 -> dz;
                default -> dx;
            };
        }

        private int rz(int dx, int dz) {
            return switch (rot) {
                case 1 -> dx;
                case 2 -> -dz;
                case 3 -> -dx;
                default -> dz;
            };
        }

        private static long pack(int dx, int dy, int dz) {
            return (((long) (dx + 64) & 0xFFL) << 24)
                    | (((long) (dy + 64) & 0xFFFFL) << 8)
                    | ((long) (dz + 64) & 0xFFL);
        }

        void set(int dx, int dy, int dz, Material material) {
            int x = rx(dx, dz), z = rz(dx, dz);
            if (!inChunkBounds(x, z)) {
                throw new IllegalArgumentException(landscape + " block out of chunk bounds: (" + x + "," + dy + "," + z + ")");
            }
            blocks.put(pack(x, dy, z), new BlockPlacement(x, dy, z, material));
        }

        void foot(int dx, int dy, int dz, Material fill) {
            int x = rx(dx, dz), z = rz(dx, dz);
            if (!inChunkBounds(x, z)) {
                throw new IllegalArgumentException(landscape + " footing out of chunk bounds: (" + x + "," + dy + "," + z + ")");
            }
            footings.put(pack(x, dy, z), new Footing(x, dy, z, fill));
        }

        void setWithFoot(int dx, int dy, int dz, Material material, Material fill) {
            set(dx, dy, dz, material);
            foot(dx, dy, dz, fill);
        }

        void fill(int x0, int y0, int z0, int x1, int y1, int z1, Material material) {
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    for (int z = z0; z <= z1; z++) {
                        set(x, y, z, material);
                    }
                }
            }
        }

        void crate(int dx, int dy, int dz) {
            int x = rx(dx, dz), z = rz(dx, dz);
            if (!inChunkBounds(x, z)) {
                throw new IllegalArgumentException(landscape + " crate out of chunk bounds: (" + x + "," + dy + "," + z + ")");
            }
            this.crate = new CrateAnchor(x, dy, z);
            // Guarantee the crate position and two blocks of headroom stay unobstructed.
            blocks.put(pack(x, dy, z), new BlockPlacement(x, dy, z, Material.AIR));
            blocks.put(pack(x, dy + 1, z), new BlockPlacement(x, dy + 1, z, Material.AIR));
            blocks.put(pack(x, dy + 2, z), new BlockPlacement(x, dy + 2, z, Material.AIR));
        }

        LandmarkPlan build() {
            if (crate == null) throw new IllegalStateException(landscape + " landmark missing salvage crate");
            return new LandmarkPlan(
                    landscape,
                    List.copyOf(blocks.values()),
                    List.copyOf(footings.values()),
                    crate);
        }
    }

    /** Read the actual post-generation surface, including player changes and modded fluids. */
    static int landingFloor(ServerLevel world, int x, int z) {
        var column = new BlockPos(x, 0, z);
        if (!world.getWorldBorder().isWithinBounds(column) || !world.hasChunkAt(column)) return LandingSurvey.UNSAFE;
        int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        if (y < world.getMinBuildHeight() || y + 5 >= Math.min(world.getMaxBuildHeight(), StarspaceMath.REENTRY_ALTITUDE))
            return LandingSurvey.UNSAFE;
        var at = new BlockPos(x, y, z);
        var ground = world.getBlockState(at);
        boolean sturdy = ground.isFaceSturdy(world, at, net.minecraft.core.Direction.UP) && !ground.is(BlockTags.LEAVES);
        boolean wet = !ground.getFluidState().isEmpty(), danger = hazard(ground), clear = true;
        for (int i = 1; i <= 4; i++) {
            var above = at.above(i);
            var state = world.getBlockState(above);
            if (state.isAir()) continue;
            wet |= !state.getFluidState().isEmpty();
            danger |= hazard(state);
            clear &= state.getCollisionShape(world, above).isEmpty();
        }
        return LandingSurvey.floor(y, sturdy, wet, danger, clear);
    }

    private static boolean hazard(BlockState s) {
        return s.is(BlockTags.FIRE) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.CACTUS) || s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE)
                || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.COBWEB)
                || BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().contains("acid");
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer sp) || sp.isSpectator()) return;
            recordSalvage(sp, e.getLevel().getBlockEntity(e.getPos()));
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) -> {
            if (e.isCanceled() || !(e.getPlayer() instanceof ServerPlayer sp) || sp.isSpectator()) return;
            recordSalvage(sp, e.getLevel().getBlockEntity(e.getPos()));
        });
    }

    private static void recordSalvage(ServerPlayer sp, net.minecraft.world.level.block.entity.BlockEntity be) {
        if (be == null || !Sencly.isSalvageContainer(be.getBlockState())) return;
        var data = be.getPersistentData();
        if (data.getBoolean(TAG_EXO_SALVAGE)) {
            if (!Research.hasEvent(sp.serverLevel(), Research.teamId(sp), "exoplanet_poi")) {
                sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("flight.sencly.poi_found"), true);
            }
            Research.record(sp.serverLevel(), Research.teamId(sp), "exoplanet_poi");
        }
        if (data.getBoolean(TAG_SPACE_SALVAGE)) {
            if (!Research.hasEvent(sp.serverLevel(), Research.teamId(sp), "space_derelict")) {
                sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("flight.sencly.derelict_found"), true);
            }
            Research.record(sp.serverLevel(), Research.teamId(sp), "space_derelict");
        }
    }

    static void decorate(WorldGenLevel world, ChunkAccess chunk, SectorAtlas.Planet planet) {
        if (planet == null || planet.home()) return;
        int cx = chunk.getPos().x, cz = chunk.getPos().z;
        // Grid-spaced deterministic placement: roughly 1 landmark per 6x6 chunk sector
        if (Math.floorMod(cx, 6) != 3 || Math.floorMod(cz, 6) != 3) return;
        long h = SectorAtlas.mix(planet.terrain() ^ (cx * 0x9E3779B97F4A7C15L) ^ (cz * 0xBF58476D1CE4E5B9L));
        if ((h & 3L) == 0L) return; // 75% of grid cells carry a POI

        int ox = chunk.getPos().getMinBlockX() + 8;
        int oz = chunk.getPos().getMinBlockZ() + 8;
        // Never touch landing pad clearance
        if (Math.abs(ox - PlanetSurface.LANDING_X) <= 14 && Math.abs(oz - PlanetSurface.LANDING_Z) <= 14) return;
        int groundY = PlanetSurface.height(planet, ox, oz);
        if (PlanetSurface.hasWater(planet) && groundY <= PlanetSurface.SEA + 1) return;
        if (PlanetSurface.vein(planet, ox, oz) != null) return;

        Random rng = new Random(h);
        switch (planet.landscape()) {
            case GLACIER -> buildGlacierSpire(world, planet, ox, groundY, oz, rng);
            case BASALT -> buildBasaltVent(world, planet, ox, groundY, oz, rng);
            case RIFT -> buildRiftWreck(world, planet, ox, groundY, oz, rng);
            case SALT -> buildSaltPillars(world, planet, ox, groundY, oz, rng);
            case MESA -> buildMesaPylon(world, planet, ox, groundY, oz, rng);
            case TUNDRA -> buildTundraPod(world, planet, ox, groundY, oz, rng);
            default -> {}
        }
    }

    private static Block resolveModBlock(String id, Block fallback) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return fallback;
        return BuiltInRegistries.BLOCK.getOptional(rl).orElse(fallback);
    }

    private static BlockState resolve(Material m) {
        Block b = switch (m) {
            case AIR -> Blocks.AIR;
            case CLEAN_CASING -> resolveModBlock("sencly:clean_casing", Blocks.SMOOTH_QUARTZ);
            case BERTH_DECK -> resolveModBlock("sencly:berth_deck", Blocks.POLISHED_DEEPSLATE);
            case MACHINE_CASING -> resolveModBlock("sencly:machine_casing", Blocks.POLISHED_DEEPSLATE);
            case DYSON_CASING -> resolveModBlock("sencly:dyson_casing", Blocks.POLISHED_BLACKSTONE_BRICKS);
            case LOAD_BEAM -> resolveModBlock("sencly:load_beam", Blocks.DEEPSLATE_BRICKS);
            case PIPE_RACK -> resolveModBlock("sencly:pipe_rack", Blocks.IRON_BARS);
            case COOLING_LOOP -> resolveModBlock("sencly:cooling_loop", Blocks.WAXED_OXIDIZED_COPPER);
            case SERVICE_PANEL -> resolveModBlock("sencly:service_panel", Blocks.ORANGE_CONCRETE);
            case ORANGE_ACCENT -> Blocks.ORANGE_CONCRETE;
            case COPPER_TRIM -> Blocks.WAXED_CUT_COPPER;
            case RESEARCH_GLASS -> resolveModBlock("sencly:research_glass", Blocks.LIGHT_BLUE_STAINED_GLASS);
            case GUIDANCE_BEACON -> resolveModBlock("sencly:guidance_beacon", Blocks.SEA_LANTERN);
            case SEA_LANTERN -> Blocks.SEA_LANTERN;
            case GEOTHERMAL_VENT -> resolveModBlock("sencly:geothermal_vent", Blocks.MAGMA_BLOCK);
            case IRON_BARS -> Blocks.IRON_BARS;
            case LIGHTNING_ROD -> Blocks.LIGHTNING_ROD;
            case DEEPSLATE_BRICKS -> Blocks.DEEPSLATE_BRICKS;
            case POLISHED_DEEPSLATE -> Blocks.POLISHED_DEEPSLATE;
            case DEEPSLATE_SLAB -> Blocks.POLISHED_DEEPSLATE_SLAB;
            case QUARTZ_SLAB -> Blocks.SMOOTH_QUARTZ_SLAB;
            case BLUE_ICE -> Blocks.BLUE_ICE;
            case PACKED_ICE -> Blocks.PACKED_ICE;
            case AMETHYST -> Blocks.AMETHYST_BLOCK;
            case MAGMA -> Blocks.MAGMA_BLOCK;
            case OBSIDIAN -> Blocks.OBSIDIAN;
            case BLACKSTONE_BRICKS -> Blocks.POLISHED_BLACKSTONE_BRICKS;
            case GILDED_BLACKSTONE -> Blocks.GILDED_BLACKSTONE;
            case BASALT_CHAR -> Blocks.SMOOTH_BASALT;
            case CALCITE -> Blocks.CALCITE;
            case QUARTZ_PILLAR -> Blocks.QUARTZ_PILLAR;
            case TERRACOTTA_BASE -> Blocks.ORANGE_TERRACOTTA;
            case SNOW_DRIFT -> Blocks.SNOW_BLOCK;
        };
        return b.defaultBlockState();
    }

    private static void place(WorldGenLevel w, int x, int y, int z, BlockState state) {
        BlockPos bp = new BlockPos(x, y, z);
        if (y > 1 && y < 370 && !w.getBlockState(bp).hasBlockEntity()) w.setBlock(bp, state, 2);
    }

    /**
     * Terrain seam cushioning: fills 1..3 blocks downward beneath corner/floor pillars on uneven
     * slopes so pioneer ruins seat firmly into alien terrain instead of floating.
     */
    private static void foundation(WorldGenLevel w, int x, int groundY, int z, BlockState fillBlock) {
        for (int depth = 1; depth <= FOUNDATION_DEPTH; depth++) {
            int fy = groundY - depth;
            if (fy <= 1 || fy >= 370) break;
            BlockPos bp = new BlockPos(x, fy, z);
            BlockState existing = w.getBlockState(bp);
            if (existing.hasBlockEntity()) break;
            if (!existing.canBeReplaced() && existing.getFluidState().isEmpty()) break;
            w.setBlock(bp, fillBlock, 2);
        }
    }

    private static void materialize(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int groundY, int oz,
                                    LandmarkPlan plan, Random rng) {
        for (Footing f : plan.footings()) {
            if (!inChunkBounds(f.dx(), f.dz())) continue;
            foundation(w, ox + f.dx(), groundY + f.dy(), oz + f.dz(), resolve(f.fill()));
        }
        for (BlockPlacement b : plan.blocks()) {
            if (!inChunkBounds(b.dx(), b.dz())) continue;
            place(w, ox + b.dx(), groundY + b.dy(), oz + b.dz(), resolve(b.material()));
        }
        CrateAnchor c = plan.crate();
        if (c != null && inChunkBounds(c.dx(), c.dz())) {
            placeSalvageCrate(w, ox + c.dx(), groundY + c.dy(), oz + c.dz(), planet.system(), rng, TAG_EXO_SALVAGE);
        }
    }

    /** Pure-Java deterministic blueprint entry point for all 6 alien landscapes. */
    static LandmarkPlan planLandmark(SectorAtlas.Landscape landscape, Random rng) {
        if (landscape == null) return null;
        return switch (landscape) {
            case GLACIER -> planGlacierSpire(rng);
            case BASALT -> planBasaltVent(rng);
            case RIFT -> planRiftWreck(rng);
            case SALT -> planSaltPillars(rng);
            case MESA -> planMesaPylon(rng);
            case TUNDRA -> planTundraPod(rng);
            default -> null;
        };
    }

    // ==================== 1. GLACIER: 极地先驱观测穹顶 ====================
    private static void buildGlacierSpire(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
        materialize(w, planet, ox, y, oz, planGlacierSpire(rng), rng);
    }

    static LandmarkPlan planGlacierSpire(Random rng) {
        PlanBuilder b = new PlanBuilder(SectorAtlas.Landscape.GLACIER, rng.nextInt(4));
        int cx = -1, cz = 0;

        // Levelled octagonal dark-titanium foundation deck + slope footings
        for (int lx = -3; lx <= 3; lx++) {
            for (int lz = -3; lz <= 3; lz++) {
                int man = Math.abs(lx) + Math.abs(lz);
                if (man > 5) continue;
                Material floor = (man == 5) ? Material.DYSON_CASING : Material.BERTH_DECK;
                b.setWithFoot(cx + lx, 0, cz + lz, floor, Material.DEEPSLATE_BRICKS);
                if (man <= 3) {
                    b.set(cx + lx, 1, cz + lz, Material.AIR);
                    b.set(cx + lx, 2, cz + lz, Material.AIR);
                    b.set(cx + lx, 3, cz + lz, Material.AIR);
                }
            }
        }
        // Entry guidance threshold & exterior landing step
        b.set(cx, 0, cz + 3, Material.GUIDANCE_BEACON);
        b.setWithFoot(cx, 0, cz + 4, Material.DEEPSLATE_SLAB, Material.DEEPSLATE_BRICKS);
        b.set(cx, 1, cz + 4, Material.AIR);
        b.set(cx, 2, cz + 4, Material.AIR);

        // Ice-rimed snow/glacier drifts hugging the windward hull
        for (int[] drift : new int[][]{{-5, -1}, {-5, 0}, {-4, -3}, {-3, -4}}) {
            b.setWithFoot(drift[0], 0, drift[1], Material.PACKED_ICE, Material.PACKED_ICE);
        }
        b.set(-5, 1, -1, Material.BLUE_ICE);

        // Geodesic observatory lower ring (dy = 1..2): ceramic ribs + panoramic research glass
        for (int lx = -3; lx <= 3; lx++) {
            for (int lz = -3; lz <= 3; lz++) {
                int man = Math.abs(lx) + Math.abs(lz);
                if (man > 5 || (Math.abs(lx) < 3 && Math.abs(lz) < 3 && man < 5)) continue;
                boolean doorway = (lx == 0 && lz == 3);
                if (doorway) {
                    b.set(cx + lx, 1, cz + lz, Material.AIR);
                    b.set(cx + lx, 2, cz + lz, Material.AIR);
                    b.set(cx + lx, 3, cz + lz, Material.ORANGE_ACCENT);
                    continue;
                }
                boolean cardinalRib = (lx == 0 && lz == -3) || (Math.abs(lx) == 3 && lz == 0);
                Material lower = (lx == -3 && lz == 0) ? Material.SERVICE_PANEL
                        : (lx == 3 && lz == 0) ? Material.SERVICE_PANEL
                        : (lx == 0 && lz == -3) ? Material.MACHINE_CASING
                        : Material.CLEAN_CASING;
                b.set(cx + lx, 1, cz + lz, lower);

                Material upper;
                if (cardinalRib) {
                    upper = Material.CLEAN_CASING;
                } else if ((lx == -3 && lz == -1) || (lx == 3 && lz == 1)) {
                    upper = Material.ORANGE_ACCENT;
                } else if (Math.abs(lx) == 1 && lz == 3) {
                    upper = Material.CLEAN_CASING;
                } else {
                    upper = Material.RESEARCH_GLASS;
                }
                b.set(cx + lx, 2, cz + lz, upper);
            }
        }
        // Doorway shoulder coping
        b.set(cx - 1, 3, cz + 3, Material.DEEPSLATE_SLAB);
        b.set(cx + 1, 3, cz + 3, Material.DEEPSLATE_SLAB);

        // Geodesic dome canopy (dy = 3..5): arched ceramic ribs + cyan glass dome
        for (int lx = -2; lx <= 2; lx++) {
            for (int lz = -2; lz <= 2; lz++) {
                int cheb = Math.max(Math.abs(lx), Math.abs(lz));
                int man = Math.abs(lx) + Math.abs(lz);
                if (cheb != 2 || man > 4) continue;
                boolean rib = (lx == 0 || lz == 0);
                b.set(cx + lx, 3, cz + lz, rib ? Material.CLEAN_CASING : Material.RESEARCH_GLASS);
            }
        }
        for (int lx = -1; lx <= 1; lx++) {
            for (int lz = -1; lz <= 1; lz++) {
                boolean corner = Math.abs(lx) == 1 && Math.abs(lz) == 1;
                b.set(cx + lx, 4, cz + lz, corner ? Material.CLEAN_CASING : Material.RESEARCH_GLASS);
            }
        }
        b.set(cx, 5, cz, Material.GUIDANCE_BEACON);
        b.set(cx - 1, 5, cz, Material.QUARTZ_SLAB);
        b.set(cx + 1, 5, cz, Material.QUARTZ_SLAB);
        b.set(cx, 5, cz - 1, Material.QUARTZ_SLAB);
        b.set(cx, 5, cz + 1, Material.QUARTZ_SLAB);

        // Central glowing telemetry core inside dome
        b.set(cx, 1, cz, Material.MACHINE_CASING);
        b.set(cx, 2, cz, Material.SEA_LANTERN);
        b.set(cx, 3, cz, Material.RESEARCH_GLASS);

        // Exterior telemetry antenna mast on north-west buttress
        b.setWithFoot(-4, 0, -2, Material.DYSON_CASING, Material.DEEPSLATE_BRICKS);
        b.set(-4, 1, -2, Material.MACHINE_CASING);
        b.set(-4, 2, -2, Material.CLEAN_CASING);
        b.set(-4, 3, -2, Material.ORANGE_ACCENT);
        b.set(-4, 4, -2, Material.LOAD_BEAM);
        b.set(-4, 5, -2, Material.SEA_LANTERN);
        b.set(-4, 6, -2, Material.IRON_BARS);
        b.set(-5, 6, -2, Material.IRON_BARS);
        b.set(-4, 7, -2, Material.IRON_BARS);
        b.set(-4, 8, -2, Material.LIGHTNING_ROD);

        // Sculpted flanking blue-ice & amethyst crystal spire on east flank (dx in [3..6], dz in [-3..2])
        int spireHeight = 8 + rng.nextInt(3);
        for (int dx = 3; dx <= 5; dx++) {
            for (int dz = -2; dz <= 0; dz++) {
                if (dx == 3 && dz == 0) continue; // Keep clearance beside dome wall
                Material baseMat = ((dx + dz) & 1) == 0 ? Material.BLUE_ICE : Material.PACKED_ICE;
                b.setWithFoot(dx, 0, dz, baseMat, Material.PACKED_ICE);
                if (dx >= 4 || dz == -1) {
                    b.set(dx, 1, dz, (dx == 4 && dz == -1) ? Material.AMETHYST : Material.BLUE_ICE);
                }
            }
        }
        b.setWithFoot(6, 0, -1, Material.BLUE_ICE, Material.PACKED_ICE);
        b.set(6, 1, -1, Material.AMETHYST);
        b.setWithFoot(4, 0, -3, Material.PACKED_ICE, Material.PACKED_ICE);
        b.set(4, 1, -3, Material.BLUE_ICE);
        b.set(4, 2, -1, Material.AMETHYST);
        b.set(5, 2, -1, Material.BLUE_ICE);
        b.set(4, 2, -2, Material.BLUE_ICE);
        for (int dy = 3; dy <= 5; dy++) {
            b.set(4, dy, -1, dy == 4 ? Material.SEA_LANTERN : Material.AMETHYST);
            b.set(5, dy, -1, dy % 2 == 0 ? Material.AMETHYST : Material.BLUE_ICE);
            if (dy <= 4) b.set(4, dy, -2, Material.BLUE_ICE);
        }
        b.set(3, 3, -1, Material.BLUE_ICE);
        b.set(4, 6, -1, Material.BLUE_ICE);
        for (int dy = 6; dy <= spireHeight; dy++) {
            b.set(5, dy, -1, (dy == spireHeight || dy % 2 == 0) ? Material.AMETHYST : Material.BLUE_ICE);
        }
        // Secondary crystal spur framing the south-east approach
        b.setWithFoot(3, 0, 2, Material.PACKED_ICE, Material.PACKED_ICE);
        b.set(3, 1, 2, Material.BLUE_ICE);
        b.set(3, 2, 2, Material.AMETHYST);

        // Salvage crate inside observatory bay
        b.crate(cx - 1, 1, cz + 1);
        return b.build();
    }

    // ==================== 2. BASALT: 地热钻井残骸站 ====================
    private static void buildBasaltVent(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
        materialize(w, planet, ox, y, oz, planBasaltVent(rng), rng);
    }

    static LandmarkPlan planBasaltVent(Random rng) {
        PlanBuilder b = new PlanBuilder(SectorAtlas.Landscape.BASALT, rng.nextInt(4));

        // Scorched volcanic crater rim & sunken glowing magma fumarole pit
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int cheb = Math.max(Math.abs(dx), Math.abs(dz));
                if (cheb <= 1) {
                    boolean corner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                    b.set(dx, -1, dz, corner ? Material.OBSIDIAN : Material.MAGMA);
                    if (dx == 0 && dz == 0) {
                        b.set(0, 0, 0, Material.GEOTHERMAL_VENT);
                    } else if (corner) {
                        b.set(dx, 0, dz, Material.GILDED_BLACKSTONE);
                    } else {
                        b.set(dx, 0, dz, Material.AIR);
                    }
                    b.set(dx, 1, dz, Material.AIR);
                } else if (Math.abs(dx) + Math.abs(dz) <= 5) {
                    Material rim = (cheb == 2 && ((dx + dz) & 1) == 0) ? Material.OBSIDIAN : Material.BLACKSTONE_BRICKS;
                    b.setWithFoot(dx, 0, dz, rim, Material.BLACKSTONE_BRICKS);
                }
            }
        }

        // Steel grating deck piers + west service platform + east condenser manifold
        for (int[] pier : new int[][]{
                {-2, -2}, {2, -2}, {-2, 2}, {2, 2},
                {-4, -2}, {-4, 0}, {-4, 1}, {-4, 2},
                {-3, -2}, {-3, 2}, {3, -1}, {3, 0}, {3, 1}}) {
            b.setWithFoot(pier[0], 0, pier[1], Material.DYSON_CASING, Material.DEEPSLATE_BRICKS);
        }
        b.setWithFoot(-5, 0, 0, Material.DEEPSLATE_SLAB, Material.DEEPSLATE_BRICKS);
        b.setWithFoot(4, 0, 0, Material.DYSON_CASING, Material.DEEPSLATE_BRICKS);

        // Elevated berth_deck grating bridging over the steaming fumarole (dy = 1)
        for (int dx = -4; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx >= -1 && dx <= 1 && Math.abs(dz) <= 1) continue; // Open central borehole shaft
                b.set(dx, 1, dz, Material.BERTH_DECK);
            }
        }
        b.set(-4, 1, 2, Material.GUIDANCE_BEACON);
        // Clear walking space over west service apron
        b.fill(-4, 2, -1, -3, 4, 2, Material.AIR);
        b.set(-5, 1, 0, Material.AIR);
        b.set(-5, 2, 0, Material.AIR);

        // Scorched pump skid (NW) & condenser manifold (E)
        b.set(-4, 2, -2, Material.CLEAN_CASING);
        b.set(-3, 2, -2, Material.SERVICE_PANEL);
        b.set(-4, 3, -2, Material.CLEAN_CASING);
        b.set(-3, 3, -2, Material.COOLING_LOOP);
        for (int dz = -1; dz <= 1; dz++) {
            b.set(3, 1, dz, Material.BERTH_DECK);
        }
        b.set(3, 2, -1, Material.COOLING_LOOP);
        b.set(3, 2, 0, Material.PIPE_RACK);
        b.set(3, 2, 1, Material.ORANGE_ACCENT);
        b.set(4, 1, 0, Material.CLEAN_CASING);
        b.set(4, 2, 0, Material.COOLING_LOOP);

        // Twin White-Orange Geothermal Borehole Derrick rising 8 blocks above deck (dy = 1..9)
        for (int side : new int[]{-2, 2}) {
            b.set(side, 1, 0, Material.MACHINE_CASING);
            b.set(side, 2, 0, Material.SERVICE_PANEL);
            b.set(side, 2, -1, Material.CLEAN_CASING);
            b.set(side, 2, 1, Material.CLEAN_CASING);
            for (int dy = 3; dy <= 8; dy++) {
                Material col = switch (dy) {
                    case 4, 8 -> Material.MACHINE_CASING;
                    case 6 -> Material.ORANGE_ACCENT;
                    default -> Material.CLEAN_CASING;
                };
                b.set(side, dy, 0, col);
            }
        }
        // Ceramic armor fairings on lower derrick piers + warning beacon on deck
        b.set(-2, 1, -2, Material.CLEAN_CASING);
        b.set(2, 1, -2, Material.CLEAN_CASING);
        b.set(-2, 1, 2, Material.CLEAN_CASING);
        b.set(2, 1, 2, Material.GUIDANCE_BEACON);
        // Geothermal pipe & cooling risers flanking the twin derrick columns
        for (int dy = 3; dy <= 6; dy++) {
            b.set(-2, dy, -1, dy == 3 ? Material.ORANGE_ACCENT : Material.PIPE_RACK);
            b.set(2, dy, 1, dy == 3 ? Material.ORANGE_ACCENT : Material.COOLING_LOOP);
        }
        b.set(-2, 3, 1, Material.COPPER_TRIM);
        b.set(2, 3, -1, Material.COPPER_TRIM);

        // Cross-girders & central suspended drill string
        for (int dx = -1; dx <= 1; dx++) {
            b.set(dx, 4, 0, Material.LOAD_BEAM);
            b.set(dx, 7, 0, Material.LOAD_BEAM);
        }
        for (int dy = 2; dy <= 6; dy++) {
            b.set(0, dy, 0, dy == 4 ? Material.MACHINE_CASING : Material.IRON_BARS);
        }

        // Scorched, canted top crown block & warning beacon (leaning toward +X)
        b.set(-1, 8, 0, Material.DYSON_CASING);
        b.set(0, 8, 0, Material.CLEAN_CASING);
        b.set(1, 8, 0, Material.CLEAN_CASING);
        b.set(2, 8, 0, Material.DYSON_CASING);
        b.set(3, 8, 0, Material.ORANGE_ACCENT);
        b.set(3, 7, 0, Material.IRON_BARS); // Hanging severed cable

        b.set(-1, 9, 0, Material.SEA_LANTERN);
        b.set(0, 9, 0, Material.CLEAN_CASING);
        b.set(1, 9, 0, Material.ORANGE_ACCENT);
        b.set(2, 9, 0, Material.COPPER_TRIM);
        b.set(1, 10, 0, Material.GUIDANCE_BEACON);
        b.set(1, 11, 0, Material.LIGHTNING_ROD);

        // Salvage crate on the west berth_deck apron
        b.crate(-4, 2, 1);
        return b.build();
    }

    // ==================== 3. RIFT: 坠毁先驱轨道空投舱 ====================
    private static void buildRiftWreck(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
        materialize(w, planet, ox, y, oz, planRiftWreck(rng), rng);
    }

    static LandmarkPlan planRiftWreck(Random rng) {
        PlanBuilder b = new PlanBuilder(SectorAtlas.Landscape.RIFT, rng.nextInt(4));

        // Charred impact crater skirt & skid trench
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                double norm = (dx * dx) / 25.0 + (dz * dz) / 9.0;
                if (norm > 1.05) continue;
                Material scorch = ((dx + dz) & 1) == 0 ? Material.BASALT_CHAR : Material.BLACKSTONE_BRICKS;
                b.setWithFoot(dx, 0, dz, scorch, Material.BLACKSTONE_BRICKS);
            }
        }
        for (int dz = -1; dz <= 1; dz++) b.set(5, 1, dz, Material.BASALT_CHAR);
        for (int[] mound : new int[][]{{4, -2}, {4, 2}, {-4, -2}, {-4, 2}}) {
            b.setWithFoot(mound[0], 0, mound[1], Material.BASALT_CHAR, Material.BLACKSTONE_BRICKS);
            b.set(mound[0], 1, mound[1], mound[0] > 0 ? Material.OBSIDIAN : Material.BASALT_CHAR);
        }
        // Residual retro-thruster vent scar
        b.setWithFoot(-5, 0, -2, Material.GEOTHERMAL_VENT, Material.BLACKSTONE_BRICKS);
        b.set(-5, 1, -2, Material.AIR);

        // Tilted nose / cockpit buried at +X (dy = 0..2)
        for (int dx = 2; dx <= 3; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                b.setWithFoot(dx, 0, dz, Material.DYSON_CASING, Material.DEEPSLATE_BRICKS);
            }
        }
        b.setWithFoot(4, 0, 0, Material.ORANGE_ACCENT, Material.BLACKSTONE_BRICKS);
        b.setWithFoot(3, 0, -2, Material.CLEAN_CASING, Material.BLACKSTONE_BRICKS);
        b.setWithFoot(3, 0, 2, Material.CLEAN_CASING, Material.BLACKSTONE_BRICKS);
        b.set(2, 1, 0, Material.BERTH_DECK);
        b.set(2, 1, -1, Material.CLEAN_CASING);
        b.set(2, 1, 1, Material.CLEAN_CASING);
        for (int dz = -1; dz <= 1; dz++) {
            b.set(3, 1, dz, Material.RESEARCH_GLASS); // Cockpit visor
            b.set(2, 2, dz, Material.RESEARCH_GLASS); // Upper cockpit canopy
        }
        b.set(4, 1, 0, Material.RESEARCH_GLASS);
        b.set(3, 2, 0, Material.ORANGE_ACCENT);

        // Mid cargo bay (dx = -1..+1): keel, berth_deck floor, ceramic ribs & safety-orange docking collar
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                b.setWithFoot(dx, 0, dz, Material.MACHINE_CASING, Material.DEEPSLATE_BRICKS);
                b.set(dx, 1, dz, Material.BERTH_DECK);
                b.set(dx, 2, dz, Material.AIR);
                b.set(dx, 3, dz, Material.AIR);
            }
            b.setWithFoot(dx, 0, -2, Material.DYSON_CASING, Material.DEEPSLATE_BRICKS);
            b.setWithFoot(dx, 0, 2, Material.DYSON_CASING, Material.DEEPSLATE_BRICKS);
        }
        // Safety-orange docking collar ring at dx = +1
        b.set(1, 1, -2, Material.SERVICE_PANEL);
        b.set(1, 1, 2, Material.SERVICE_PANEL);
        b.set(1, 2, -2, Material.ORANGE_ACCENT);
        b.set(1, 2, 2, Material.ORANGE_ACCENT);
        for (int dz = -2; dz <= 2; dz++) {
            b.set(1, 3, dz, Math.abs(dz) == 2 ? Material.CLEAN_CASING : Material.ORANGE_ACCENT);
        }
        // Ceramic fuselage shell (south wall breached at dx = 0, dz = +2 for player entry!)
        for (int dy = 1; dy <= 3; dy++) {
            b.set(-1, dy, -2, Material.CLEAN_CASING);
            b.set(0, dy, -2, Material.CLEAN_CASING);
            b.set(-1, dy, 2, Material.CLEAN_CASING);
        }
        b.set(0, 1, 2, Material.DEEPSLATE_SLAB);
        b.set(0, 2, 2, Material.AIR);
        b.set(0, 3, 2, Material.AIR);
        for (int dz = -1; dz <= 1; dz++) b.set(-1, 4, dz, Material.CLEAN_CASING);
        b.set(0, 4, -1, Material.CLEAN_CASING);
        b.set(0, 4, 1, Material.QUARTZ_SLAB);
        b.set(0, 4, 0, Material.AIR); // Cracked roof breach above cargo bay

        // Raised tilted aft thruster tail (dx = -4..-2, dy = 1..5)
        for (int dz = -1; dz <= 1; dz++) {
            b.setWithFoot(-2, 1, dz, Material.DYSON_CASING, Material.DEEPSLATE_BRICKS);
            b.set(-2, 2, dz, Material.BERTH_DECK);
            b.set(-3, 2, dz, Material.DYSON_CASING);
            b.set(-3, 3, dz, Material.CLEAN_CASING);
            b.set(-2, 4, dz, Material.CLEAN_CASING);
        }
        b.setWithFoot(-3, 1, 0, Material.LOAD_BEAM, Material.DEEPSLATE_BRICKS);
        b.set(-2, 2, -2, Material.CLEAN_CASING);
        b.set(-2, 2, 2, Material.CLEAN_CASING);
        b.set(-2, 3, -1, Material.CLEAN_CASING);
        b.set(-2, 3, 1, Material.CLEAN_CASING);
        b.set(-2, 3, 0, Material.SEA_LANTERN); // Emergency reactor core
        b.set(-4, 2, -1, Material.MACHINE_CASING);
        b.set(-4, 2, 1, Material.MACHINE_CASING);
        b.set(-4, 2, 0, Material.COPPER_TRIM);
        b.set(-4, 3, -1, Material.COPPER_TRIM);
        b.set(-4, 3, 1, Material.COPPER_TRIM);
        b.set(-3, 4, -1, Material.DYSON_CASING);
        b.set(-3, 4, 1, Material.DYSON_CASING);
        b.set(-3, 4, 0, Material.ORANGE_ACCENT);
        b.set(-4, 4, 0, Material.CLEAN_CASING);
        // Emergency distress beacon & bent dorsal antenna
        b.set(-2, 5, 0, Material.GUIDANCE_BEACON);
        b.set(-3, 5, 0, Material.SEA_LANTERN);
        b.set(-3, 6, 0, Material.IRON_BARS);
        b.set(-3, 7, 0, Material.IRON_BARS);
        b.set(-3, 8, 0, Material.LIGHTNING_ROD);

        // Broken asymmetric solar wing stubs: longer fractured north wing + sheared short south stub
        b.set(-1, 2, -3, Material.LOAD_BEAM);
        b.set(-1, 2, -4, Material.LOAD_BEAM);
        b.set(-1, 2, -5, Material.ORANGE_ACCENT);
        b.set(0, 2, -3, Material.CLEAN_CASING);
        b.set(0, 2, -4, Material.CLEAN_CASING);
        b.set(0, 2, -5, Material.QUARTZ_SLAB);
        b.set(-2, 2, -3, Material.RESEARCH_GLASS);
        b.set(-2, 2, -4, Material.RESEARCH_GLASS);
        b.set(-2, 2, -5, Material.DYSON_CASING);
        // Sheared wingtip shard embedded in crater edge (dz = -6, still strictly within [-6, +6])
        b.setWithFoot(-2, 0, -6, Material.CLEAN_CASING, Material.BASALT_CHAR);
        b.set(-2, 1, -6, Material.ORANGE_ACCENT);
        b.setWithFoot(-1, 0, -6, Material.DYSON_CASING, Material.BASALT_CHAR);
        // Sheared short south wing stub grounded cleanly on scorched soil
        b.set(-2, 2, 3, Material.LOAD_BEAM);
        b.set(-1, 2, 3, Material.ORANGE_ACCENT);
        b.setWithFoot(-2, 0, 4, Material.BASALT_CHAR, Material.BLACKSTONE_BRICKS);
        b.set(-2, 1, 4, Material.CLEAN_CASING);

        // Salvage crate tucked inside the illuminated cargo bay
        b.crate(0, 2, 0);
        return b.build();
    }

    // ==================== 4. SALT: 晶盐光束校准阵 ====================
    private static void buildSaltPillars(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
        materialize(w, planet, ox, y, oz, planSaltPillars(rng), rng);
    }

    static LandmarkPlan planSaltPillars(Random rng) {
        PlanBuilder b = new PlanBuilder(SectorAtlas.Landscape.SALT, rng.nextInt(4));

        // Octagonal berth_deck central calibration plinth
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int man = Math.abs(dx) + Math.abs(dz);
                if (man > 4) continue;
                boolean rim = (man == 4 || Math.abs(dx) == 3 || Math.abs(dz) == 3);
                b.setWithFoot(dx, 0, dz, rim ? Material.DYSON_CASING : Material.BERTH_DECK, Material.CALCITE);
                if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2) {
                    b.set(dx, 1, dz, Material.AIR);
                    b.set(dx, 2, dz, Material.AIR);
                    b.set(dx, 3, dz, Material.AIR);
                }
            }
        }
        // Cardinal alignment inlays & access steps
        b.set(-2, 0, 0, Material.GUIDANCE_BEACON);
        b.set(2, 0, 0, Material.GUIDANCE_BEACON);
        b.set(0, 0, -2, Material.GUIDANCE_BEACON);
        b.set(0, 0, 3, Material.GUIDANCE_BEACON);
        b.set(-3, 0, 0, Material.DEEPSLATE_SLAB);
        b.set(3, 0, 0, Material.DEEPSLATE_SLAB);
        b.set(0, 0, -3, Material.DEEPSLATE_SLAB);

        // Weathered White-Orange Solar Calibration Mast at center (dy = 1..11)
        b.set(0, 1, 0, Material.MACHINE_CASING);
        b.set(0, 2, 0, Material.MACHINE_CASING);
        b.set(-1, 1, 0, Material.SERVICE_PANEL);
        b.set(1, 1, 0, Material.CLEAN_CASING);
        b.set(0, 1, -1, Material.CLEAN_CASING);
        b.set(-2, 1, 0, Material.CLEAN_CASING);
        b.set(2, 1, 0, Material.CLEAN_CASING);
        b.set(0, 1, -2, Material.CLEAN_CASING);
        b.set(-1, 2, 0, Material.COPPER_TRIM);
        b.set(1, 2, 0, Material.COPPER_TRIM);
        b.set(0, 2, -1, Material.ORANGE_ACCENT);
        b.set(-1, 3, 0, Material.CLEAN_CASING);
        b.set(1, 3, 0, Material.CLEAN_CASING);
        b.set(0, 3, -1, Material.CLEAN_CASING);

        for (int dy = 3; dy <= 7; dy++) {
            boolean collar = (dy == 4 || dy == 6);
            b.set(0, dy, 0, collar ? Material.ORANGE_ACCENT : Material.CLEAN_CASING);
            if (collar) {
                b.set(1, dy, 0, Material.IRON_BARS);
                b.set(-1, dy, 0, Material.IRON_BARS);
                b.set(0, dy, 1, Material.IRON_BARS);
                b.set(0, dy, -1, Material.IRON_BARS);
            }
        }
        // Glowing cyan glass collector crown (dy = 8..11)
        b.set(0, 8, 0, Material.DYSON_CASING);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            b.set(d[0], 8, d[1], Material.CLEAN_CASING);
            b.set(d[0], 9, d[1], Material.RESEARCH_GLASS);
        }
        for (int[] diag : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            b.set(diag[0], 8, diag[1], Material.RESEARCH_GLASS);
        }
        b.set(0, 9, 0, Material.SEA_LANTERN);
        b.set(0, 10, 0, Material.GUIDANCE_BEACON);
        b.set(0, 11, 0, Material.LIGHTNING_ROD);

        // Symmetrical calcite & quartz crystal resonator ring (4 primary diagonal + 4 cardinal pylons)
        int[][] diagonals = {{-4, -4}, {4, -4}, {-4, 4}, {4, 4}};
        for (int[] c : diagonals) {
            int h = 5 + rng.nextInt(3);
            b.setWithFoot(c[0], 0, c[1], Material.CALCITE, Material.CALCITE);
            b.set(c[0], 1, c[1], Material.CALCITE);
            for (int dy = 2; dy <= h - 3; dy++) {
                b.set(c[0], dy, c[1], Material.QUARTZ_PILLAR);
            }
            b.set(c[0], h - 2, c[1], Material.COPPER_TRIM);
            b.set(c[0], h - 1, c[1], Material.RESEARCH_GLASS);
            b.set(c[0], h, c[1], Material.SEA_LANTERN);
            // Linking salt crystal slab
            b.setWithFoot(c[0] > 0 ? 3 : -3, 0, c[1] > 0 ? 3 : -3, Material.CALCITE, Material.CALCITE);
        }
        int[][] cardinals = {{-5, 0}, {5, 0}, {0, -5}, {0, 5}};
        for (int[] c : cardinals) {
            int h = 3 + rng.nextInt(2);
            b.setWithFoot(c[0], 0, c[1], Material.CALCITE, Material.CALCITE);
            for (int dy = 1; dy < h; dy++) {
                b.set(c[0], dy, c[1], Material.QUARTZ_PILLAR);
            }
            b.set(c[0], h, c[1], Material.GUIDANCE_BEACON);
        }

        // Salvage crate on south calibration plinth
        b.crate(0, 1, 2);
        return b.build();
    }

    // ==================== 5. MESA: 深空微弱信标中继塔 ====================
    private static void buildMesaPylon(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
        materialize(w, planet, ox, y, oz, planMesaPylon(rng), rng);
    }

    static LandmarkPlan planMesaPylon(Random rng) {
        PlanBuilder b = new PlanBuilder(SectorAtlas.Landscape.MESA, rng.nextInt(4));

        // Stepped deepslate & berth_deck base plinth (dy = 0..1)
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int man = Math.abs(dx) + Math.abs(dz);
                if (man > 5) continue;
                boolean outer = Math.abs(dx) == 3 || Math.abs(dz) == 3 || man == 5;
                Material base = (Math.abs(dx) == 3 && Math.abs(dz) == 2) ? Material.TERRACOTTA_BASE
                        : outer ? Material.POLISHED_DEEPSLATE : Material.BERTH_DECK;
                b.setWithFoot(dx, 0, dz, base, Material.POLISHED_DEEPSLATE);
            }
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int man = Math.abs(dx) + Math.abs(dz);
                if (man <= 3) {
                    b.set(dx, 1, dz, Material.BERTH_DECK);
                }
            }
        }
        b.set(0, 1, 2, Material.DEEPSLATE_SLAB);
        b.set(0, 1, -2, Material.GUIDANCE_BEACON);
        for (int[] corner : new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) {
            b.set(corner[0], 1, corner[1], Material.MACHINE_CASING);
            b.set(corner[0], 2, corner[1], Material.COPPER_TRIM);
        }
        b.fill(-1, 2, -1, 1, 4, 1, Material.AIR);
        // Base transmitter rack
        b.set(-2, 2, 0, Material.CLEAN_CASING);
        b.set(-1, 2, -1, Material.SERVICE_PANEL);

        // Slim clean_casing lattice tower rising 11 blocks (dy = 1..11)
        b.set(0, 1, 0, Material.MACHINE_CASING);
        b.set(0, 2, 0, Material.MACHINE_CASING);
        for (int dy = 3; dy <= 8; dy++) {
            b.set(0, dy, 0, Material.CLEAN_CASING);
        }
        b.set(0, 9, 0, Material.ORANGE_ACCENT);
        b.set(0, 10, 0, Material.DYSON_CASING);
        b.set(0, 11, 0, Material.DYSON_CASING);

        // Lower truss struts & lattice bracing
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, -1}}) {
            b.set(d[0], 1, d[1], Material.LOAD_BEAM);
            b.set(d[0], 2, d[1], Material.LOAD_BEAM);
        }
        b.set(0, 1, 1, Material.LOAD_BEAM);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            b.set(d[0], 3, d[1], Material.COPPER_TRIM);
            b.set(d[0], 4, d[1], Material.IRON_BARS);
            b.set(d[0], 5, d[1], Material.LOAD_BEAM);
        }

        // Safety-orange service gallery deck at dy = 6
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                if (Math.abs(dx) == 2 && Math.abs(dz) == 2) continue;
                boolean perimeter = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                Material tile = (dx == 0 && dz == 2) ? Material.SERVICE_PANEL
                        : perimeter ? Material.ORANGE_ACCENT : Material.BERTH_DECK;
                b.set(dx, 6, dz, tile);
            }
        }
        for (int[] rail : new int[][]{{-2, -1}, {-2, 1}, {2, -1}, {2, 1}, {-1, -2}, {1, -2}, {-1, 2}, {1, 2}}) {
            b.set(rail[0], 7, rail[1], Material.IRON_BARS);
        }

        // Canted skyward parabolic dish frame facing upward & toward +Z (dy = 10..14)
        b.set(0, 11, -1, Material.DYSON_CASING);
        b.set(0, 12, -1, Material.DYSON_CASING);
        b.set(0, 12, -2, Material.LOAD_BEAM);
        // Lower reflector lip & solid ceramic ribs bridging into the azimuth gimbal
        b.set(-1, 10, 1, Material.CLEAN_CASING);
        b.set(0, 10, 1, Material.CLEAN_CASING);
        b.set(1, 10, 1, Material.CLEAN_CASING);
        b.set(0, 10, 2, Material.ORANGE_ACCENT);
        // Mid curved reflector bowl (100% face-connected to gimbal spine)
        b.set(-1, 11, 0, Material.CLEAN_CASING);
        b.set(1, 11, 0, Material.CLEAN_CASING);
        b.set(-1, 11, -1, Material.CLEAN_CASING);
        b.set(1, 11, -1, Material.CLEAN_CASING);
        b.set(-2, 11, 0, Material.CLEAN_CASING);
        b.set(2, 11, 0, Material.CLEAN_CASING);
        b.set(-2, 11, 1, Material.CLEAN_CASING);
        b.set(2, 11, 1, Material.CLEAN_CASING);
        b.set(-3, 11, 0, Material.ORANGE_ACCENT);
        b.set(3, 11, 0, Material.ORANGE_ACCENT);

        b.set(-1, 12, -1, Material.CLEAN_CASING);
        b.set(1, 12, -1, Material.CLEAN_CASING);
        b.set(-1, 12, -2, Material.CLEAN_CASING);
        b.set(1, 12, -2, Material.CLEAN_CASING);
        b.set(-2, 12, -1, Material.CLEAN_CASING);
        b.set(2, 12, -1, Material.CLEAN_CASING);
        b.set(-3, 12, -1, Material.QUARTZ_SLAB);
        b.set(3, 12, -1, Material.QUARTZ_SLAB);
        b.set(0, 12, 0, Material.GUIDANCE_BEACON);
        // Upper reflector rim
        for (int dx = -2; dx <= 2; dx++) {
            b.set(dx, 13, -2, dx == 0 ? Material.ORANGE_ACCENT : Material.CLEAN_CASING);
        }
        // Feed horn tripod & glowing SEA_LANTERN skyward emitter
        b.set(0, 13, 0, Material.IRON_BARS);
        b.set(0, 12, 1, Material.IRON_BARS);
        b.set(-1, 13, 0, Material.IRON_BARS);
        b.set(1, 13, 0, Material.IRON_BARS);
        b.set(0, 13, 1, Material.SEA_LANTERN);
        b.set(0, 14, 1, Material.RESEARCH_GLASS);

        // Salvage crate on the base terrace
        b.crate(1, 2, 1);
        return b.build();
    }

    // ==================== 6. TUNDRA: 先驱补给舱与着陆坪 ====================
    private static void buildTundraPod(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
        materialize(w, planet, ox, y, oz, planTundraPod(rng), rng);
    }

    static LandmarkPlan planTundraPod(Random rng) {
        PlanBuilder b = new PlanBuilder(SectorAtlas.Landscape.TUNDRA, rng.nextInt(4));

        // Frost-dusted 9x9 chamfered berth_deck micro-apron with safety-orange corner markers
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (Math.abs(dx) == 4 && Math.abs(dz) == 4) continue;
                boolean edge = Math.abs(dx) == 4 || Math.abs(dz) == 4;
                boolean orangeCorner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
                boolean approachLight = (Math.abs(dx) == 4 && Math.abs(dz) == 2)
                        || (Math.abs(dz) == 4 && Math.abs(dx) == 2);
                Material tile = orangeCorner ? Material.ORANGE_ACCENT
                        : approachLight ? Material.GUIDANCE_BEACON
                        : edge ? Material.DYSON_CASING
                        : Material.BERTH_DECK;
                b.setWithFoot(dx, 0, dz, tile, Material.DEEPSLATE_BRICKS);
            }
        }
        // Frost dusting along the windward north-west apron perimeter
        b.setWithFoot(-5, 0, -2, Material.SNOW_DRIFT, Material.DEEPSLATE_BRICKS);
        b.setWithFoot(-5, 0, -1, Material.SNOW_DRIFT, Material.DEEPSLATE_BRICKS);
        b.set(-4, 0, -3, Material.SNOW_DRIFT);
        b.set(-4, 1, -3, Material.SNOW_DRIFT);
        b.set(-3, 0, -4, Material.SNOW_DRIFT);

        // Clear apron airspace
        b.fill(-3, 1, -3, 3, 4, 3, Material.AIR);

        // Intact vertical White-Orange Orbital Supply Pod centered at (px = -1, pz = -1)
        int px = -1, pz = -1;
        // Splayed landing struts & heat shield (dy = 1)
        b.set(px, 1, pz, Material.MACHINE_CASING);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            b.set(px + d[0], 1, pz + d[1], Material.DYSON_CASING);
            b.set(px + d[0] * 2, 1, pz + d[1] * 2, Material.LOAD_BEAM);
        }
        // Lower equipment skirt (dy = 2)
        for (int lx = -1; lx <= 1; lx++) {
            for (int lz = -1; lz <= 1; lz++) {
                boolean corner = Math.abs(lx) == 1 && Math.abs(lz) == 1;
                Material m = (lx == 0 && lz == 0) ? Material.MACHINE_CASING
                        : (lx == 0 && lz == 1) ? Material.SERVICE_PANEL
                        : corner ? Material.DYSON_CASING
                        : Material.CLEAN_CASING;
                b.set(px + lx, 2, pz + lz, m);
            }
        }
        // Ceramic cylinder with glowing research_glass status strips (dy = 3..4)
        for (int dy = 3; dy <= 4; dy++) {
            for (int lx = -1; lx <= 1; lx++) {
                for (int lz = -1; lz <= 1; lz++) {
                    boolean corner = Math.abs(lx) == 1 && Math.abs(lz) == 1;
                    Material m = (lx == 0 && lz == 0) ? Material.SEA_LANTERN
                            : corner ? Material.CLEAN_CASING
                            : Material.RESEARCH_GLASS;
                    b.set(px + lx, dy, pz + lz, m);
                }
            }
        }
        // Safety-orange orbital recovery band (dy = 5)
        for (int lx = -1; lx <= 1; lx++) {
            for (int lz = -1; lz <= 1; lz++) {
                boolean corner = Math.abs(lx) == 1 && Math.abs(lz) == 1;
                Material m = (lx == 0 && lz == 0) ? Material.DYSON_CASING
                        : corner ? Material.CLEAN_CASING
                        : Material.ORANGE_ACCENT;
                b.set(px + lx, 5, pz + lz, m);
            }
        }
        // Tapered parachute / retro-thruster cap (dy = 6..8)
        b.set(px, 6, pz, Material.COPPER_TRIM);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            b.set(px + d[0], 6, pz + d[1], Material.CLEAN_CASING);
        }
        for (int[] diag : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            b.set(px + diag[0], 6, pz + diag[1], Material.QUARTZ_SLAB);
        }
        b.set(px, 7, pz, Material.GUIDANCE_BEACON);
        b.set(px, 8, pz, Material.LIGHTNING_ROD);

        // Stacked industrial cargo blocks on east pad
        b.set(2, 1, -1, Material.MACHINE_CASING);
        b.set(3, 1, -1, Material.SERVICE_PANEL);
        b.set(2, 1, 0, Material.CLEAN_CASING);
        b.set(3, 1, 0, Material.MACHINE_CASING);
        b.set(2, 2, 0, Material.ORANGE_ACCENT);
        b.set(2, 2, -1, Material.DEEPSLATE_SLAB);

        // Portable perimeter comms strobe on SW apron corner
        b.set(-3, 1, 3, Material.MACHINE_CASING);
        b.set(-3, 2, 3, Material.IRON_BARS);
        b.set(-3, 3, 3, Material.IRON_BARS);
        b.set(-3, 4, 3, Material.SEA_LANTERN);

        // Expedition salvage crate beside the cargo stack on the open apron
        b.crate(1, 1, 2);
        return b.build();
    }

    // ==================== System-Scaled Expedition Salvage Loot ====================

    /**
     * Pure-Java system-scaled salvage loot table (systems 0..3):
     * - Core industrial salvage (titanium ingots/alloy, wafers, processors, nanotubes, fuel/cells)
     * - Tier-matched expedition research matrix bonus (2..6 pieces, rewarding exploration without skipping factories)
     * - Rare mineral curiosity sample (1..4 pieces, strictly optional shortcut!)
     */
    static List<LootEntry> lootPlan(int system, Random rng) {
        int tier = Math.clamp(system, 0, 3);
        List<LootEntry> out = new ArrayList<>(12);
        switch (tier) {
            case 0 -> {
                out.add(new LootEntry("sencly:service_kit", 2 + rng.nextInt(3)));
                out.add(new LootEntry("sencly:circuit", 3 + rng.nextInt(5)));
                out.add(new LootEntry("sencly:fuel_pellet", 4 + rng.nextInt(6)));
                out.add(new LootEntry("sencly_stellaris:titanium_ingot", 4 + rng.nextInt(5)));
                out.add(new LootEntry("sencly:silicon_wafer", 3 + rng.nextInt(4)));
                out.add(new LootEntry("sencly:energy_cell", 1));
                out.add(new LootEntry("sencly:power_data", 2 + rng.nextInt(4)));
                out.add(new LootEntry("sencly:fire_ice", 1 + rng.nextInt(2)));
            }
            case 1 -> {
                out.add(new LootEntry("sencly:service_kit", 2 + rng.nextInt(3)));
                out.add(new LootEntry("sencly:processor", 2 + rng.nextInt(4)));
                out.add(new LootEntry("sencly:fuel_pellet", 5 + rng.nextInt(6)));
                out.add(new LootEntry("sencly_stellaris:titanium_ingot", 5 + rng.nextInt(5)));
                out.add(new LootEntry("sencly_stellaris:titanium_alloy", 2 + rng.nextInt(4)));
                out.add(new LootEntry("sencly:silicon_wafer", 4 + rng.nextInt(4)));
                out.add(new LootEntry("sencly:space_warper", 1 + rng.nextInt(2)));
                out.add(new LootEntry("sencly:star_core", 1));
                out.add(new LootEntry("sencly:material_data", 3 + rng.nextInt(3)));
                out.add(new LootEntry(rng.nextBoolean() ? "sencly:fire_ice" : "sencly:optical_grating", 2 + rng.nextInt(2)));
            }
            case 2 -> {
                out.add(new LootEntry("sencly:service_kit", 3 + rng.nextInt(3)));
                out.add(new LootEntry("sencly:processor", 3 + rng.nextInt(4)));
                out.add(new LootEntry("sencly:carbon_nanotube", 3 + rng.nextInt(4)));
                out.add(new LootEntry("sencly_stellaris:titanium_alloy", 4 + rng.nextInt(4)));
                out.add(new LootEntry("sencly:energy_cell", 1));
                out.add(new LootEntry("sencly:space_warper", 1 + rng.nextInt(2)));
                out.add(new LootEntry("sencly:star_core", 1));
                out.add(new LootEntry("sencly:quantum_core", 1));
                out.add(new LootEntry("sencly:antimatter_fuel_rod", 1));
                out.add(new LootEntry("sencly:fabrication_data", 3 + rng.nextInt(4)));
                out.add(new LootEntry(rng.nextBoolean() ? "sencly:optical_grating" : "sencly:spiniform_crystal", 2 + rng.nextInt(3)));
            }
            default -> {
                out.add(new LootEntry("sencly:service_kit", 3 + rng.nextInt(3)));
                out.add(new LootEntry("sencly:processor", 4 + rng.nextInt(4)));
                out.add(new LootEntry("sencly:carbon_nanotube", 4 + rng.nextInt(5)));
                out.add(new LootEntry("sencly_stellaris:titanium_alloy", 5 + rng.nextInt(4)));
                out.add(new LootEntry("sencly:titanium_frame", 2 + rng.nextInt(3)));
                out.add(new LootEntry("sencly:space_warper", 2 + rng.nextInt(2)));
                out.add(new LootEntry("sencly:star_core", 1 + rng.nextInt(2)));
                out.add(new LootEntry("sencly:quantum_core", 1));
                out.add(new LootEntry("sencly:antimatter_fuel_rod", 1 + rng.nextInt(2)));
                out.add(new LootEntry("sencly:routing_data", 3 + rng.nextInt(4)));
                out.add(new LootEntry(rng.nextBoolean() ? "sencly:spiniform_crystal" : "sencly:unipolar_magnet", 2 + rng.nextInt(3)));
            }
        }
        return List.copyOf(out);
    }

    static void placeSalvageCrate(WorldGenLevel w, int x, int y, int z, int system, Random rng, String markerTag) {
        BlockPos bp = new BlockPos(x, y, z);
        if (w.isOutsideBuildHeight(bp) || !w.getWorldBorder().isWithinBounds(bp)) return;
        var before = w.getBlockState(bp);
        // Decoration may cut into its own spire. A live freighter must only occupy empty space.
        if (before.hasBlockEntity() || (w instanceof ServerLevel && !before.isAir())) return;
        if (!w.setBlock(bp, Warehouse.CRATE.get().defaultBlockState(), 2)) return;
        if (w.getBlockEntity(bp) instanceof Warehouse.Stock crate && crate.getBlockState().is(Warehouse.CRATE.get())) {
            crate.getPersistentData().putBoolean(markerTag, true);
            List<LootEntry> entries = lootPlan(system, rng);
            int limit = Math.min(entries.size(), crate.getContainerSize());
            for (int slot = 0; slot < limit; slot++) {
                LootEntry entry = entries.get(slot);
                ItemStack stack = item(entry.itemId(), entry.count());
                if (!stack.isEmpty()) crate.setItem(slot, stack);
            }
            crate.setChanged();
        }
    }

    private static ItemStack item(String id, int count) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || count <= 0) return ItemStack.EMPTY;
        Item resolved = BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.IRON_INGOT);
        if (resolved == Items.AIR) resolved = Items.IRON_INGOT;
        int max = Math.max(1, resolved.getDefaultMaxStackSize());
        return new ItemStack(resolved, Math.min(count, max));
    }
}
