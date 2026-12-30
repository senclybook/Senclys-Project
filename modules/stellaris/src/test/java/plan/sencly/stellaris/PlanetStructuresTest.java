package plan.sencly.stellaris;

import java.util.*;
import net.minecraft.resources.ResourceLocation;
import plan.sencly.SectorAtlas.Landscape;
import plan.sencly.stellaris.PlanetStructures.*;

/**
 * Pure offline verification for exoplanet White-Orange Pioneer Outpost Ruins:
 * - Strict chunk-local bounds (dx, dz in [-6, +6] -> [minX + 2, minX + 14]) across all 6 landscapes & rotations
 * - Minimum architectural block count, White-Orange industrial palette presence, slope footings, and reachable crate anchor
 * - System-scaled salvage loot pools (systems 0..3): valid ResourceLocations, positive bounded counts,
 *   tier-matched research data matrices (2..6), and modest rare mineral curiosity samples (1..4)
 */
public final class PlanetStructuresTest {
    private static final Landscape[] ALIEN_LANDSCAPES = {
        Landscape.GLACIER, Landscape.BASALT, Landscape.RIFT,
        Landscape.SALT, Landscape.MESA, Landscape.TUNDRA
    };
    private static final String[] TIER_MATRICES = {
        "sencly:power_data", "sencly:material_data", "sencly:fabrication_data", "sencly:routing_data"
    };
    private static final Set<String> RARE_MINERALS = Set.of(
        "sencly:fire_ice", "sencly:optical_grating", "sencly:spiniform_crystal", "sencly:unipolar_magnet"
    );

    private static void check(boolean ok, String issue) {
        if (!ok) throw new AssertionError(issue);
    }

    private static long packPos(int x, int y, int z) {
        return (((long) (x + 64) & 0xFFL) << 24)
                | (((long) (y + 64) & 0xFFFFL) << 8)
                | ((long) (z + 64) & 0xFFL);
    }

    private static void checkGrounded(Landscape landscape, LandmarkPlan plan) {
        Set<Long> solids = new HashSet<>();
        Set<Long> visited = new HashSet<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        for (BlockPlacement bp : plan.blocks()) {
            if (!bp.material().solid()) continue;
            long k = packPos(bp.dx(), bp.dy(), bp.dz());
            solids.add(k);
            if (bp.dy() <= 0 && visited.add(k)) {
                queue.add(new int[]{bp.dx(), bp.dy(), bp.dz()});
            }
        }
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            for (int[] d : dirs) {
                int nx = cur[0] + d[0], ny = cur[1] + d[1], nz = cur[2] + d[2];
                long nk = packPos(nx, ny, nz);
                if (solids.contains(nk) && visited.add(nk)) {
                    queue.add(new int[]{nx, ny, nz});
                }
            }
        }
        check(visited.size() == solids.size(),
                landscape + " has " + (solids.size() - visited.size()) + " ungrounded/floating blocks");
    }

    public static void main(String[] args) {
        // 1. Validate every palette Material block ID is a valid ResourceLocation
        for (Material m : Material.values()) {
            check(PlanetStructures.isValidResourceId(m.blockId), "invalid material ID syntax: " + m.blockId);
            check(ResourceLocation.tryParse(m.blockId) != null, "ResourceLocation rejected material: " + m.blockId);
        }

        // 2. Validate all 6 alien landscape blueprints across 64 seeds (covering all 4 rotations & height rolls)
        int totalPlansChecked = 0;
        for (Landscape landscape : ALIEN_LANDSCAPES) {
            Set<List<BlockPlacement>> observedOrientations = new HashSet<>();
            for (long seed = 0; seed < 64; seed++) {
                long rngSeed = seed * 9973L + landscape.ordinal();
                LandmarkPlan plan = PlanetStructures.planLandmark(landscape, new Random(rngSeed));
                LandmarkPlan replay = PlanetStructures.planLandmark(landscape, new Random(rngSeed));
                check(plan != null, landscape + " returned null plan");
                check(plan.equals(replay), landscape + " blueprint is not deterministic for seed " + rngSeed);
                check(plan.landscape() == landscape, landscape + " mismatched landscape tag");
                check(plan.withinChunkBounds(), landscape + " spilled outside chunk-local [-6, +6] bounds");

                // Double-check every block, footing, and crate coordinate explicitly against [-6, +6]
                boolean hasCeramic = false, hasDarkDeck = false, hasOrangeAccent = false, hasCyanLight = false;
                for (BlockPlacement bp : plan.blocks()) {
                    check(Math.abs(bp.dx()) <= PlanetStructures.MAX_OFFSET && Math.abs(bp.dz()) <= PlanetStructures.MAX_OFFSET,
                            landscape + " block out of bounds: " + bp);
                    check(bp.dy() >= -2 && bp.dy() <= 20, landscape + " unreasonable vertical offset: " + bp);
                    if (bp.material() == Material.CLEAN_CASING) hasCeramic = true;
                    if (bp.material() == Material.BERTH_DECK || bp.material() == Material.MACHINE_CASING
                            || bp.material() == Material.DYSON_CASING) hasDarkDeck = true;
                    if (bp.material() == Material.SERVICE_PANEL || bp.material() == Material.ORANGE_ACCENT
                            || bp.material() == Material.COPPER_TRIM) hasOrangeAccent = true;
                    if (bp.material() == Material.SEA_LANTERN || bp.material() == Material.GUIDANCE_BEACON
                            || bp.material() == Material.RESEARCH_GLASS) hasCyanLight = true;
                }
                check(hasCeramic && hasDarkDeck && hasOrangeAccent && hasCyanLight,
                        landscape + " missing White-Orange Aerospace palette tier");
                check(!plan.footings().isEmpty(), landscape + " missing slope seam footings");
                for (Footing f : plan.footings()) {
                    check(Math.abs(f.dx()) <= PlanetStructures.MAX_OFFSET && Math.abs(f.dz()) <= PlanetStructures.MAX_OFFSET,
                            landscape + " footing out of bounds: " + f);
                    check(f.fill() != null && f.fill().solid(), landscape + " non-solid footing fill: " + f);
                }

                // Substantial architectural presence & White-Orange industrial styling
                int solid = plan.solidCount();
                int industrial = plan.industrialCount();
                check(solid >= 60, landscape + " too sparse: solid=" + solid);
                check(industrial >= 35, landscape + " lacks White-Orange industrial presence: industrial=" + industrial);

                // Salvage crate anchor: strictly in bounds, supported underneath, 2 blocks of headroom, and open approach
                CrateAnchor c = plan.crate();
                check(c != null, landscape + " missing salvage crate anchor");
                check(PlanetStructures.inChunkBounds(c.dx(), c.dz()), landscape + " crate out of chunk bounds: " + c);
                observedOrientations.add(plan.blocks());

                Material below = plan.materialAt(c.dx(), c.dy() - 1, c.dz());
                check(below != null && below.solid(), landscape + " crate has no solid floor underneath: " + below);
                Material atCrate = plan.materialAt(c.dx(), c.dy(), c.dz());
                check(atCrate == null || atCrate == Material.AIR, landscape + " crate slot blocked by " + atCrate);
                Material head1 = plan.materialAt(c.dx(), c.dy() + 1, c.dz());
                Material head2 = plan.materialAt(c.dx(), c.dy() + 2, c.dz());
                check((head1 == null || head1 == Material.AIR) && (head2 == null || head2 == Material.AIR),
                        landscape + " crate headroom obstructed: " + head1 + ", " + head2);

                boolean hasOpenApproach = false;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    Material side = plan.materialAt(c.dx() + d[0], c.dy(), c.dz() + d[1]);
                    if (side == null || side == Material.AIR) {
                        hasOpenApproach = true;
                        break;
                    }
                }
                check(hasOpenApproach, landscape + " crate completely enclosed with no horizontal access");

                // Every solid block above ground must be 6-neighbor structurally grounded to dy <= 0 (zero floating blocks)
                checkGrounded(landscape, plan);
                totalPlansChecked++;
            }
            check(observedOrientations.size() >= 4, landscape + " did not exercise all 4 cardinal orientations");
        }
        check(PlanetStructures.planLandmark(Landscape.HOME, new Random(1)) == null, "HOME must not generate alien POI");

        // 3. Validate system-scaled expedition salvage loot across systems 0..3 (and out-of-range clamp)
        int totalLootRolls = 0;
        for (int system = 0; system <= 3; system++) {
            Set<String> seenRares = new HashSet<>();
            for (long seed = 0; seed < 64; seed++) {
                List<LootEntry> entries = PlanetStructures.lootPlan(system, new Random(seed * 31337L + system));
                check(entries.size() >= 8 && entries.size() <= 16, "unexpected crate slot count for system " + system + ": " + entries.size());

                boolean hasTierMatrix = false;
                boolean hasRareSample = false;
                Set<String> uniqueItems = new HashSet<>();
                for (LootEntry e : entries) {
                    check(e != null && e.itemId() != null && !e.itemId().isBlank(), "blank loot item ID");
                    check(PlanetStructures.isValidResourceId(e.itemId()), "invalid loot ResourceLocation syntax: " + e.itemId());
                    ResourceLocation rl = ResourceLocation.tryParse(e.itemId());
                    check(rl != null && !rl.getNamespace().isBlank() && !rl.getPath().isBlank(),
                            "ResourceLocation rejected loot item: " + e.itemId());
                    check(e.count() >= 1 && e.count() <= 16, "unbounded loot stack size: " + e);
                    check(uniqueItems.add(e.itemId()), "duplicate item slot in system " + system + ": " + e.itemId());
                    if (e.itemId().equals("sencly:energy_cell")) {
                        check(e.count() == 1, "non-stackable energy_cell must have count 1: " + e);
                    }
                    if (e.itemId().equals(TIER_MATRICES[system])) {
                        hasTierMatrix = true;
                        check(e.count() >= 2 && e.count() <= 6, "matrix bonus out of modest [2,6] bounds: " + e);
                    }
                    if (RARE_MINERALS.contains(e.itemId())) {
                        hasRareSample = true;
                        seenRares.add(e.itemId());
                        check(e.count() >= 1 && e.count() <= 4, "rare mineral curiosity sample out of [1,4] bounds: " + e);
                    }
                }
                check(hasTierMatrix, "system " + system + " missing tier-matched matrix " + TIER_MATRICES[system]);
                check(hasRareSample, "system " + system + " missing rare mineral curiosity sample");
                totalLootRolls++;
            }
            check(system == 0 ? seenRares.equals(Set.of("sencly:fire_ice")) : seenRares.size() == 2,
                    "system " + system + " unexpected rare mineral pool coverage: " + seenRares);
        }
        // Verify negative / high system indices clamp cleanly without throwing
        check(!PlanetStructures.lootPlan(-2, new Random(7)).isEmpty(), "negative system did not clamp cleanly");
        check(!PlanetStructures.lootPlan(99, new Random(7)).isEmpty(), "high system did not clamp cleanly");

        System.out.println("PASS: 6 exoplanet White-Orange ruin blueprints (" + totalPlansChecked
                + " variants strictly within [-6,+6]) and system 0..3 salvage loot (" + totalLootRolls + " rolls)");
    }
}
