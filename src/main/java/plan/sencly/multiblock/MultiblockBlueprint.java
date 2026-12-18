package plan.sencly.multiblock;

import java.util.*;

/**
 * Pure-Java declarative GTNH-style multiblock structure definition & validator.
 * Zero Minecraft runtime dependencies so blueprints and stacking rules can be unit-tested offline.
 *
 * Coordinate convention in local space (controller at local (0, 0, 0), facing = forward/front):
 *   localX: right (+1) / left (-1) when looking from front toward back of machine
 *   localY: up (+1) / down (-1)
 *   localZ: depth into structure (+1 = behind controller)
 */
public final class MultiblockBlueprint {

    public enum Facing {
        NORTH(0, -1, 1, 0),   // Front faces NORTH (-Z): depth goes SOUTH (+Z), right goes EAST (+X)
        SOUTH(0, 1, -1, 0),   // Front faces SOUTH (+Z): depth goes NORTH (-Z), right goes WEST (-X)
        WEST(-1, 0, 0, -1),   // Front faces WEST (-X):  depth goes EAST (+X),  right goes NORTH (-Z)
        EAST(1, 0, 0, 1);     // Front faces EAST (+X):  depth goes WEST (-X),  right goes SOUTH (+Z)

        final int frontX, frontZ, rightX, rightZ;
        Facing(int frontX, int frontZ, int rightX, int rightZ) {
            this.frontX = frontX;
            this.frontZ = frontZ;
            this.rightX = rightX;
            this.rightZ = rightZ;
        }

        public Pos toWorld(Pos origin, int localX, int localY, int localZ) {
            // depth (+localZ) goes opposite to front vector
            int dx = rightX * localX - frontX * localZ;
            int dz = rightZ * localX - frontZ * localZ;
            return new Pos(origin.x + dx, origin.y + localY, origin.z + dz);
        }
    }

    public record Pos(int x, int y, int z) {}

    public enum Role {
        AIR("空气", 0),
        CONTROLLER("主控方块", 1),
        CASING("标准工业机械方块", 2),
        GLASS("科研观察玻璃", 3),
        BASE_CASING("工业机械方块 / 能源仓 / 物料仓", 4),
        CHEM_CASING("耐腐化工机械方块", 5),
        LOGISTICS_CASING("钛合金物流结构块", 6),
        LOGISTICS_BASE("钛合金物流结构块 / 能源仓 / 物料仓", 7),
        DYSON_CASING("戴森工程结构块", 8),
        DYSON_BASE("戴森工程结构块 / 能源仓 / 物料仓", 9);

        public final String label;
        public final int colorCode;
        Role(String label, int colorCode) { this.label = label; this.colorCode = colorCode; }
    }

    public record Slot(int lx, int ly, int lz, Role role, String preferredBlockId) {}

    public record Mismatch(Pos pos, Role expected, String preferredBlockId, boolean occupied) {}

    public record CheckResult(
        boolean formed,
        Facing facing,
        int tiers,
        List<Pos> energyHatches,
        List<Pos> itemHatches,
        List<Mismatch> mismatches
    ) {}

    @FunctionalInterface
    public interface BlockProbe {
        /** Returns the block registry id string (e.g. "minecraft:air", "sencly:machine_casing") at world Pos. */
        String blockAt(Pos pos);
    }

    private final String id;
    private final String controllerId;
    private final List<Slot> baseSlots;       // fixed lower layers including controller layer
    private final List<Slot> ringSlots;       // optional stackable middle ring (placed at ly = ringBaseY + (tier-1))
    private final List<Slot> capSlots;        // top cap layer (shifted up by (tiers - 1))
    private final int maxTiers;

    private MultiblockBlueprint(String id, String controllerId, List<Slot> baseSlots,
                                List<Slot> ringSlots, List<Slot> capSlots, int maxTiers) {
        this.id = id;
        this.controllerId = controllerId;
        this.baseSlots = List.copyOf(baseSlots);
        this.ringSlots = List.copyOf(ringSlots);
        this.capSlots = List.copyOf(capSlots);
        this.maxTiers = Math.max(1, maxTiers);
    }

    public String id() { return id; }
    public String controllerId() { return controllerId; }
    public int maxTiers() { return maxTiers; }

    public String dimensionsLabel() {
        return switch (id) {
            case "sencly:chemical_tower" -> "5×5底+3×3塔";
            case "sencly:matrix_tower" -> "4×4底/3×3室/2×2柱+四角";
            case "sencly:planetary_tower" -> "3×3塔+天线";
            case "sencly:rail_ejector" -> "5×3×5";
            case "sencly:ray_receiver" -> "5×5×4";
            case "sencly:vertical_silo" -> "3×3×8";
            case "sencly:interstellar_tower" -> "7×7×8";
            default -> "3×3×3";
        };
    }

    /** Horizontal footprint label used by JEI when showing per-tier heights. */
    public String footprintLabel() {
        return switch (id) {
            case "sencly:matrix_tower" -> "4×4";
            case "sencly:chemical_tower" -> "5×5";
            default -> "3×3";
        };
    }

    /** Per-tier JEI header: chemical tower is a tapered notched 5x5 base + 3x3 column, never a 5x5 box. */
    public String tieredDimensionsLabel(int hCount) {
        return switch (id) {
            case "sencly:matrix_tower" -> "4×4底+2×2柱+四角 高" + hCount;
            case "sencly:chemical_tower" -> "5×5底+3×3塔 高" + hCount;
            default -> footprintLabel() + "×" + hCount;
        };
    }

    /**
     * Compact DSP-inspired Matrix Lab for the early game (4x4 footprint, 2x2 crown):
     *   Layer -1 (pad):        4x4 machine_casing pad (lx -1..2, lz -1..2; BASE_CASING so hatches may replace any pad slot)
     *   Layer  0 (lab):        front-center matrix_lab controller, 3x3 casing/glass chamber with hollow core, plus
     *                          a two-block service wing at (2,0,1..2), front porch rails at (-1,0,-1)/(2,0,-1) and an
     *                          open two-cell entry aisle at (0..1,0,-1)
     *   Extra tiers (2..4):    2x2 central machine_casing column at (lx 0..1, lz 0..1) PLUS four outer 4x4-corner
     *                          machine_casing posts at (-1/2, y, -1/2) so stacking also adds blocks at all four corners
     *   Top cap (2x2):          4 machine_casing blocks at (lx 0..1, lz 0..1), centred over the 4x4 base (total 4x4x3..6)
     */
    public static final MultiblockBlueprint MATRIX_TOWER = buildMatrixTower();

    /**
     * Distinct GTNH Chemical Plant silhouette (not a 5x5 box): wide notched lower reaction vessel with a slender
     * 3x3 fractionating column rising from its centre; stackable 1..4 tiers, 3..6 layers tall.
     *   Layer -1 (base, 5x5 minus corners): 21x machine_casing cross-platform (base slots accept energy/item hatches)
     *   Layer  0 (vessel, 5x5 minus corners): front-centre controller, chem_casing side/back pillars, glass inspection
     *                           windows on the four straight faces, open 3x3 reaction chamber inside; the 4 outer corners are free
     *   Extra tiers (2..4):     3x3 column ring: 4 corner chem_casing + 4 research_glass walls + hollow centre air
     *   Top cap (3x3):          8 chem_casing crown + 1 centre machine_casing exhaust vent
     */
    public static final MultiblockBlueprint CHEMICAL_TOWER = buildChemicalTower();

    /**
     * Compact DSP-inspired Planetary Logistics Station ("little nail / mini spire"): NO pedestal, directly 3x3 on the ground.
     *   Layer  0 (hub):         front-center planetary_tower controller, 3x3 hub (4 corners logistics_casing, 4 glass walls,
     *                           hollow core) - footprint starts right at the controller level (hatches may replace any shell slot)
     *   Layers 1..2 (shaft):    3x3 glass shaft: 4 logistics_casing corner pylons + 4 glass walls + hollow lift core
     *   Layer  3 (dish deck):   3x3 launch-dish rim of 8 logistics_casing perimeter + open 1x1 drone bay in the centre
     *   Layer  4 (spire):       1x1 central logistics_casing antenna mast above the bay (total height 5 layers, 3x3 footprint)
     */
    public static final MultiblockBlueprint PLANETARY_TOWER = buildPlanetaryTower();

    /**
     * Distinct GTNH/DSP Starport-style 7x7x8 Interstellar Logistics Tower (ILS):
     *   Layer -1:       7x7 logistics base (hatches may replace any base slot)
     *   Layer  0:       7x7 outer ring: controller front-centre, casing corners/pillars, glass windows, 5x5 hollow transit hall
     *   Layer  1:       5x5 stepped ring (casing corners, glass walls, 3x3 open core)
     *   Layers 2..4:    3x3 glass spire shaft (4 corner casing pylons, open 1x1 lift core)
     *   Layer  5:       5x5 orbital launch deck rim (16 casing blocks, open 3x3 vessel bay)
     *   Layer  6:       3x3 crown: 4 casing beacon pylons + open centre
     */
    public static final MultiblockBlueprint INTERSTELLAR_TOWER = buildInterstellarTower();

    /**
     * Distinct GTNH-style 5x3x5 EM-Rail Ejector (long twin-rail accelerator silhouette, not a square tower):
     *   Layer -1: 5x3 dyson_casing base (accepts energy_hatch / item_hatch)
     *   Layer  0: controller at front-centre, glass inspection windows on the front, side & back casing frame, hollow breech
     *   Layers 1..2: two parallel 5-block accelerator rails (z=0 and z=2) with an open 5x1 launching channel between them
     *   Layer  3: muzzle bridge: casing rails + open central launch aperture (2 casing ends, 3 air)
     */
    public static final MultiblockBlueprint RAIL_EJECTOR = buildRailEjector();

    /**
     * Distinct GTNH-style 5x5x4 Ray Receiver (broad parabolic dish silhouette):
     *   Layer -1: 5x5 dyson_casing base (accepts energy_hatch / item_hatch)
     *   Layer  0: outer 5x5 ring: controller front-centre, casing corners, research_glass photon windows; 3x3 hollow collector chamber
     *   Layer  1: stepped 3x3 dish ring: casing corners, glass rim, glass centre lens
     *   Layer  2: narrow 3x3 dish crown: casing focal feed at centre, glass petals on the four edges, open corners
     */
    public static final MultiblockBlueprint RAY_RECEIVER = buildRayReceiver();

    /**
     * Distinct GTNH-style 3x3x8 Vertical Launching Silo (tall gantry silhouette with a 5-block open launch tube):
     *   Layer -1: 3x3 dyson_casing base (accepts energy_hatch / item_hatch)
     *   Layer  0: vertical_silo controller + 4 corner pylons + glass gantry walls + hollow launch tube
     *   Layers 1..2: glass-walled launch tube with 4 corner pylons (open 1x1 centre)
     *   Layer  3: solid casing brace ring (hoops the gantry together)
     *   Layers 4..5: glass-walled launch tube with 4 corner pylons
     *   Layer  6: 8-block casing launch collar + open rocket bay (air)
     */
    public static final MultiblockBlueprint VERTICAL_SILO = buildVerticalSilo();

    public static MultiblockBlueprint createSimple(String id, String controllerId,
                                                   List<Slot> baseSlots, List<Slot> ringSlots,
                                                   List<Slot> capSlots, int maxTiers) {
        return new MultiblockBlueprint(id, controllerId, baseSlots, ringSlots, capSlots, maxTiers);
    }

    private static MultiblockBlueprint buildMatrixTower() {
        List<Slot> base = new ArrayList<>();
        // Layer -1: compact 4x4 pad (lx -1..2, lz -1..2) for the early-game lab. Hatches may replace any pad slot.
        for (int lz = -1; lz <= 2; lz++) {
            for (int lx = -1; lx <= 2; lx++) {
                base.add(new Slot(lx, -1, lz, Role.BASE_CASING, "sencly:machine_casing"));
            }
        }
        // Layer 0: 3x3 glass lab chamber with canted corners and hollow core (controller at local (0,0,0)).
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 0) {
                    base.add(new Slot(lx, 0, lz, Role.CONTROLLER, "sencly:matrix_lab"));
                } else if (lx == 0 && lz == 1) {
                    base.add(new Slot(lx, 0, lz, Role.AIR, "minecraft:air"));
                } else if (Math.abs(lx) == 1 && (lz == 0 || lz == 2)) {
                    base.add(new Slot(lx, 0, lz, Role.CASING, "sencly:machine_casing"));
                } else {
                    base.add(new Slot(lx, 0, lz, Role.GLASS, "sencly:research_glass"));
                }
            }
        }
        // DSP lab accents inside the 4x4 footprint: a two-block side service wing on the right edge and a
        // two-rail front porch with an open entry aisle in front of the controller.
        base.add(new Slot(2, 0, 1, Role.CASING, "sencly:machine_casing"));
        base.add(new Slot(2, 0, 2, Role.CASING, "sencly:machine_casing"));
        base.add(new Slot(-1, 0, -1, Role.CASING, "sencly:machine_casing"));
        base.add(new Slot(2, 0, -1, Role.CASING, "sencly:machine_casing"));
        base.add(new Slot(0, 0, -1, Role.AIR, "minecraft:air"));
        base.add(new Slot(1, 0, -1, Role.AIR, "minecraft:air"));
        // Stackable upper layers (relative y=1,2,3): a 2x2 central column plus four outer-corner posts on the 4x4 pad
        // corners, so every stacked tier also adds blocks at all four corners (no full 3x3 box above the lab).
        List<Slot> ring = new ArrayList<>();
        for (int lz = 0; lz <= 1; lz++) {
            for (int lx = 0; lx <= 1; lx++) {
                ring.add(new Slot(lx, 1, lz, Role.CASING, "sencly:machine_casing"));
            }
        }
        ring.add(new Slot(-1, 1, -1, Role.CASING, "sencly:machine_casing"));
        ring.add(new Slot(2, 1, -1, Role.CASING, "sencly:machine_casing"));
        ring.add(new Slot(-1, 1, 2, Role.CASING, "sencly:machine_casing"));
        ring.add(new Slot(2, 1, 2, Role.CASING, "sencly:machine_casing"));
        // Top cap: compact 2x2 crown (4 machine_casing) centred over the 4x4 base; never a full 3x3 lid.
        List<Slot> cap = new ArrayList<>();
        for (int lz = 0; lz <= 1; lz++) {
            for (int lx = 0; lx <= 1; lx++) {
                cap.add(new Slot(lx, 1, lz, Role.CASING, "sencly:machine_casing"));
            }
        }
        return new MultiblockBlueprint("sencly:matrix_tower", "sencly:matrix_lab", base, ring, cap, 4);
    }

    private static MultiblockBlueprint buildChemicalTower() {
        List<Slot> base = new ArrayList<>();
        // Layer -1: notched 5x5 platform (5x5 minus the 4 outer corners = 21 slots); hatches may replace any slot.
        for (int lz = 0; lz <= 4; lz++) {
            for (int lx = -2; lx <= 2; lx++) {
                boolean corner = Math.abs(lx) == 2 && (lz == 0 || lz == 4);
                if (!corner) base.add(new Slot(lx, -1, lz, Role.BASE_CASING, "sencly:machine_casing"));
            }
        }
        // Layer 0: wide lower reaction vessel (notched 5x5 rim) with a hollow 3x3 chamber; corners stay free so the
        // silhouette reads as a round-bottom flask/flange instead of a solid square hull.
        for (int lz = 0; lz <= 4; lz++) {
            for (int lx = -2; lx <= 2; lx++) {
                boolean corner = Math.abs(lx) == 2 && (lz == 0 || lz == 4);
                if (corner) continue;
                boolean inner = Math.abs(lx) <= 1 && lz >= 1 && lz <= 3;
                if (inner) {
                    base.add(new Slot(lx, 0, lz, Role.AIR, "minecraft:air"));
                } else if (lx == 0 && lz == 0) {
                    base.add(new Slot(lx, 0, lz, Role.CONTROLLER, "sencly:chemical_reactor"));
                } else if ((Math.abs(lx) == 1 && (lz == 0 || lz == 4)) || (Math.abs(lx) == 2 && lz == 2)) {
                    base.add(new Slot(lx, 0, lz, Role.GLASS, "sencly:research_glass"));
                } else {
                    base.add(new Slot(lx, 0, lz, Role.CHEM_CASING, "sencly:chem_casing"));
                }
            }
        }
        // Extra tiers: slender 3x3 fractionating column centred over the vessel (4 corner chem_casing + 4 glass walls + air core)
        List<Slot> ring = new ArrayList<>();
        for (int lz = 1; lz <= 3; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 2) {
                    ring.add(new Slot(lx, 1, lz, Role.AIR, "minecraft:air"));
                } else if (Math.abs(lx) == 1 && (lz == 1 || lz == 3)) {
                    ring.add(new Slot(lx, 1, lz, Role.CHEM_CASING, "sencly:chem_casing"));
                } else {
                    ring.add(new Slot(lx, 1, lz, Role.GLASS, "sencly:research_glass"));
                }
            }
        }
        // Top cap: 3x3 chem_casing crown with a central machine_casing exhaust vent (3x3 keeps stack upgrades zero-loss)
        List<Slot> cap = new ArrayList<>();
        for (int lz = 1; lz <= 3; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 2) {
                    cap.add(new Slot(lx, 1, lz, Role.CASING, "sencly:machine_casing"));
                } else {
                    cap.add(new Slot(lx, 1, lz, Role.CHEM_CASING, "sencly:chem_casing"));
                }
            }
        }
        return new MultiblockBlueprint("sencly:chemical_tower", "sencly:chemical_reactor", base, ring, cap, 4);
    }

    private static MultiblockBlueprint buildPlanetaryTower() {
        List<Slot> base = new ArrayList<>();
        // No 5x5 pedestal: the station stands directly on the ground as a 3x3 tower (lx -1..1, lz 0..2).
        // Layer 0: 3x3 hub (controller front-centre, casing corners, glass walls, hollow core); hatches may replace any shell slot.
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 0) {
                    base.add(new Slot(lx, 0, lz, Role.CONTROLLER, "sencly:planetary_tower"));
                } else if (lx == 0 && lz == 1) {
                    base.add(new Slot(lx, 0, lz, Role.AIR, "minecraft:air"));
                } else if (Math.abs(lx) == 1 && (lz == 0 || lz == 2)) {
                    base.add(new Slot(lx, 0, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                } else {
                    base.add(new Slot(lx, 0, lz, Role.GLASS, "sencly:research_glass"));
                }
            }
        }
        // Layers 1..2: slender 3x3 shaft (4 pylon corners + 4 glass faces + hollow lift core)
        for (int y = 1; y <= 2; y++) {
            for (int lz = 0; lz <= 2; lz++) {
                for (int lx = -1; lx <= 1; lx++) {
                    if (lx == 0 && lz == 1) {
                        base.add(new Slot(lx, y, lz, Role.AIR, "minecraft:air"));
                    } else if (Math.abs(lx) == 1 && (lz == 0 || lz == 2)) {
                        base.add(new Slot(lx, y, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                    } else {
                        base.add(new Slot(lx, y, lz, Role.GLASS, "sencly:research_glass"));
                    }
                }
            }
        }
        // Layer 3: 3x3 launch-dish rim (8 casing perimeter + open 1x1 drone bay air) — same compact 3x3 footprint.
        List<Slot> cap = new ArrayList<>();
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 1) {
                    cap.add(new Slot(lx, 3, lz, Role.AIR, "minecraft:air"));
                } else {
                    cap.add(new Slot(lx, 3, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                }
            }
        }
        // Layer 4: 1x1 antenna mast spike above the bay -> 3x3 footprint, 5 layers tall (y=0..4), no wide base.
        cap.add(new Slot(0, 4, 1, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
        return new MultiblockBlueprint("sencly:planetary_tower", "sencly:planetary_tower", base, List.of(), cap, 1);
    }

    private static MultiblockBlueprint buildInterstellarTower() {
        String id = "sencly:interstellar_tower";
        String controllerId = "sencly:interstellar_tower";
        List<Slot> base = new ArrayList<>();
        // Layer -1: 7x7 base (lx -3..3, lz 0..6), hatches allowed anywhere
        for (int lz = 0; lz <= 6; lz++)
            for (int lx = -3; lx <= 3; lx++)
                base.add(new Slot(lx, -1, lz, Role.LOGISTICS_BASE, "sencly:logistics_casing"));
        // Layer 0: 7x7 starport outer ring with controller, glass windows and a hollow 5x5 transit hall
        for (int lz = 0; lz <= 6; lz++) {
            for (int lx = -3; lx <= 3; lx++) {
                boolean edge = Math.abs(lx) == 3 || lz == 0 || lz == 6;
                if (lx == 0 && lz == 0) {
                    base.add(new Slot(lx, 0, lz, Role.CONTROLLER, controllerId));
                } else if (!edge) {
                    base.add(new Slot(lx, 0, lz, Role.AIR, "minecraft:air"));
                } else if (Math.abs(lx) == 3 && (lz == 0 || lz == 6)) {
                    base.add(new Slot(lx, 0, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                } else if (lz == 0 || lz == 6 || lz == 3) {
                    base.add(new Slot(lx, 0, lz, Role.GLASS, "sencly:research_glass"));
                } else {
                    base.add(new Slot(lx, 0, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                }
            }
        }
        // Layer 1: 5x5 stepped ring (corners casing, glass walls, 3x3 open core)
        for (int lz = 1; lz <= 5; lz++) {
            for (int lx = -2; lx <= 2; lx++) {
                boolean edge = Math.abs(lx) == 2 || lz == 1 || lz == 5;
                if (!edge) {
                    base.add(new Slot(lx, 1, lz, Role.AIR, "minecraft:air"));
                } else if (Math.abs(lx) == 2 && (lz == 1 || lz == 5)) {
                    base.add(new Slot(lx, 1, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                } else {
                    base.add(new Slot(lx, 1, lz, Role.GLASS, "sencly:research_glass"));
                }
            }
        }
        // Layers 2..4: 3x3 glass spire shaft (4 corner pylons + open lift core)
        for (int y = 2; y <= 4; y++) {
            for (int lz = 2; lz <= 4; lz++) {
                for (int lx = -1; lx <= 1; lx++) {
                    if (lx == 0 && lz == 3) {
                        base.add(new Slot(lx, y, lz, Role.AIR, "minecraft:air"));
                    } else if (Math.abs(lx) == 1 && (lz == 2 || lz == 4)) {
                        base.add(new Slot(lx, y, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                    } else {
                        base.add(new Slot(lx, y, lz, Role.GLASS, "sencly:research_glass"));
                    }
                }
            }
        }
        // Layer 5: 5x5 orbital launch deck rim with open 3x3 vessel bay
        for (int lz = 1; lz <= 5; lz++) {
            for (int lx = -2; lx <= 2; lx++) {
                boolean edge = Math.abs(lx) == 2 || lz == 1 || lz == 5;
                if (edge) base.add(new Slot(lx, 5, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                else base.add(new Slot(lx, 5, lz, Role.AIR, "minecraft:air"));
            }
        }
        // Layer 6: 3x3 top crown: four casing beacon pylons + open centre (height y -1..6 = 8)
        List<Slot> cap = new ArrayList<>();
        for (int lz = 2; lz <= 4; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                boolean corner = Math.abs(lx) == 1 && (lz == 2 || lz == 4);
                if (corner) cap.add(new Slot(lx, 6, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                else cap.add(new Slot(lx, 6, lz, Role.AIR, "minecraft:air"));
            }
        }
        return new MultiblockBlueprint(id, controllerId, base, List.of(), cap, 1);
    }

    private static MultiblockBlueprint buildRailEjector() {
        String controllerId = "sencly:rail_ejector";
        List<Slot> base = new ArrayList<>();
        // Layer -1: 5x3 dyson base (hatches allowed anywhere)
        for (int lz = 0; lz <= 2; lz++)
            for (int lx = -2; lx <= 2; lx++)
                base.add(new Slot(lx, -1, lz, Role.DYSON_BASE, "sencly:dyson_casing"));
        // Layer 0: controller face, glass windows, casing side/back frame, hollow breech
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -2; lx <= 2; lx++) {
                if (lx == 0 && lz == 0) {
                    base.add(new Slot(lx, 0, lz, Role.CONTROLLER, controllerId));
                } else if (lz == 0) {
                    boolean glass = Math.abs(lx) == 1;
                    base.add(new Slot(lx, 0, lz, glass ? Role.GLASS : Role.DYSON_CASING,
                        glass ? "sencly:research_glass" : "sencly:dyson_casing"));
                } else if (lz == 2) {
                    base.add(new Slot(lx, 0, lz, Role.DYSON_CASING, "sencly:dyson_casing"));
                } else if (Math.abs(lx) == 2) {
                    base.add(new Slot(lx, 0, lz, Role.DYSON_CASING, "sencly:dyson_casing"));
                } else {
                    base.add(new Slot(lx, 0, lz, Role.AIR, "minecraft:air"));
                }
            }
        }
        // Layers 1..2: twin parallel accelerator rails, open channel in the middle row
        for (int y = 1; y <= 2; y++) {
            for (int lx = -2; lx <= 2; lx++) {
                base.add(new Slot(lx, y, 0, Role.DYSON_CASING, "sencly:dyson_casing"));
                base.add(new Slot(lx, y, 1, Role.AIR, "minecraft:air"));
                base.add(new Slot(lx, y, 2, Role.DYSON_CASING, "sencly:dyson_casing"));
            }
        }
        // Layer 3: muzzle bridge with an open central launch aperture (air stays open to the sky)
        List<Slot> cap = new ArrayList<>();
        for (int lx = -2; lx <= 2; lx++) {
            cap.add(new Slot(lx, 3, 0, Role.DYSON_CASING, "sencly:dyson_casing"));
            cap.add(new Slot(lx, 3, 2, Role.DYSON_CASING, "sencly:dyson_casing"));
            boolean endCap = Math.abs(lx) == 2;
            cap.add(new Slot(lx, 3, 1, endCap ? Role.DYSON_CASING : Role.AIR,
                endCap ? "sencly:dyson_casing" : "minecraft:air"));
        }
        return new MultiblockBlueprint("sencly:rail_ejector", controllerId, base, List.of(), cap, 1);
    }

    private static MultiblockBlueprint buildRayReceiver() {
        String controllerId = "sencly:ray_receiver";
        List<Slot> base = new ArrayList<>();
        // Layer -1: 5x5 dyson base (hatches allowed anywhere)
        for (int lz = 0; lz <= 4; lz++)
            for (int lx = -2; lx <= 2; lx++)
                base.add(new Slot(lx, -1, lz, Role.DYSON_BASE, "sencly:dyson_casing"));
        // Layer 0: 5x5 outer ring with controller, glass windows and a 3x3 hollow collector
        for (int lz = 0; lz <= 4; lz++) {
            for (int lx = -2; lx <= 2; lx++) {
                boolean edge = Math.abs(lx) == 2 || lz == 0 || lz == 4;
                if (lx == 0 && lz == 0) {
                    base.add(new Slot(lx, 0, lz, Role.CONTROLLER, controllerId));
                } else if (!edge) {
                    base.add(new Slot(lx, 0, lz, Role.AIR, "minecraft:air"));
                } else if (Math.abs(lx) == 2 && (lz == 0 || lz == 4)) {
                    base.add(new Slot(lx, 0, lz, Role.DYSON_CASING, "sencly:dyson_casing"));
                } else {
                    base.add(new Slot(lx, 0, lz, Role.GLASS, "sencly:research_glass"));
                }
            }
        }
        // Layer 1: stepped 3x3 dish ring (casing corners, glass rim + glass lens centre)
        for (int lz = 1; lz <= 3; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                boolean corner = Math.abs(lx) == 1 && (lz == 1 || lz == 3);
                base.add(new Slot(lx, 1, lz,
                    corner ? Role.DYSON_CASING : Role.GLASS,
                    corner ? "sencly:dyson_casing" : "sencly:research_glass"));
            }
        }
        // Layer 2: narrow dish crown (focal casing feed + four glass petals, open corners)
        List<Slot> cap = new ArrayList<>();
        for (int lz = 1; lz <= 3; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                boolean corner = Math.abs(lx) == 1 && (lz == 1 || lz == 3);
                boolean centre = lx == 0 && lz == 2;
                if (corner) cap.add(new Slot(lx, 2, lz, Role.AIR, "minecraft:air"));
                else if (centre) cap.add(new Slot(lx, 2, lz, Role.DYSON_CASING, "sencly:dyson_casing"));
                else cap.add(new Slot(lx, 2, lz, Role.GLASS, "sencly:research_glass"));
            }
        }
        return new MultiblockBlueprint("sencly:ray_receiver", controllerId, base, List.of(), cap, 1);
    }

    private static MultiblockBlueprint buildVerticalSilo() {
        String controllerId = "sencly:vertical_silo";
        List<Slot> base = new ArrayList<>();
        // Layer -1: 3x3 dyson base (hatches allowed anywhere)
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                base.add(new Slot(lx, -1, lz, Role.DYSON_BASE, "sencly:dyson_casing"));
            }
        }
        // Layer 0: controller, 4 corner pylons, glass walls, hollow launch tube
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 0) {
                    base.add(new Slot(lx, 0, lz, Role.CONTROLLER, controllerId));
                } else if (lx == 0 && lz == 1) {
                    base.add(new Slot(lx, 0, lz, Role.AIR, "minecraft:air"));
                } else if (Math.abs(lx) == 1 && (lz == 0 || lz == 2)) {
                    base.add(new Slot(lx, 0, lz, Role.DYSON_CASING, "sencly:dyson_casing"));
                } else {
                    base.add(new Slot(lx, 0, lz, Role.GLASS, "sencly:research_glass"));
                }
            }
        }
        // Layers 1..5: tall glass gantry with a casing hoop at layer 3
        for (int y = 1; y <= 5; y++) {
            boolean hoop = y == 3;
            for (int lz = 0; lz <= 2; lz++) {
                for (int lx = -1; lx <= 1; lx++) {
                    if (lx == 0 && lz == 1) {
                        base.add(new Slot(lx, y, lz, Role.AIR, "minecraft:air"));
                    } else if (Math.abs(lx) == 1 && (lz == 0 || lz == 2)) {
                        base.add(new Slot(lx, y, lz, Role.DYSON_CASING, "sencly:dyson_casing"));
                    } else if (hoop) {
                        base.add(new Slot(lx, y, lz, Role.DYSON_CASING, "sencly:dyson_casing"));
                    } else {
                        base.add(new Slot(lx, y, lz, Role.GLASS, "sencly:research_glass"));
                    }
                }
            }
        }
        // Layer 6: 8-block casing launch collar + open rocket bay
        List<Slot> cap = new ArrayList<>();
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 1) {
                    cap.add(new Slot(lx, 6, lz, Role.AIR, "minecraft:air"));
                } else {
                    cap.add(new Slot(lx, 6, lz, Role.DYSON_CASING, "sencly:dyson_casing"));
                }
            }
        }
        return new MultiblockBlueprint("sencly:vertical_silo", controllerId, base, List.of(), cap, 1);
    }

    /** All energy hatch tiers share the BASE_CASING / *_BASE hatch slot role. */
    public static boolean isEnergyHatch(String blockId) {
        return switch (blockId) {
            case "sencly:energy_hatch", "sencly:energy_hatch_mv", "sencly:energy_hatch_hv", "sencly:energy_hatch_ev" -> true;
            default -> false;
        };
    }

    /** Any energy hatch tier or item hatch can be plugged into a casing/window slot like GTNH hatches. */
    public static boolean isHatch(String blockId) {
        return isEnergyHatch(blockId) || "sencly:item_hatch".equals(blockId);
    }

    /** Native casing family of a controller's shell; used for flexible window/casing substitution. */
    public static String shellCasingFor(String controllerId) {
        if (controllerId == null) return "sencly:machine_casing";
        if (controllerId.contains("chemical")) return "sencly:chem_casing";
        if (controllerId.contains("planetary") || controllerId.contains("interstellar")) return "sencly:logistics_casing";
        if (controllerId.contains("rail_ejector") || controllerId.contains("ray_receiver") || controllerId.contains("vertical_silo"))
            return "sencly:dyson_casing";
        return "sencly:machine_casing";
    }

    /**
     * GTNH-style flexible structure predicate used for live formation checks.
     * Casing positions accept their native casing OR any energy/item hatch anywhere on the shell;
     * observation windows accept research glass, the native casing (solid-wall build) or a hatch.
     * The hollow interior must still stay air and the controller block itself is never substituted.
     */
    public static boolean matchesRole(Role role, String controllerId, String actualBlockId) {
        return switch (role) {
            case AIR -> isAir(actualBlockId);
            case CONTROLLER -> actualBlockId.equals(controllerId);
            case CASING -> actualBlockId.equals("sencly:machine_casing") || isHatch(actualBlockId);
            case CHEM_CASING -> actualBlockId.equals("sencly:chem_casing") || isHatch(actualBlockId);
            case LOGISTICS_CASING -> actualBlockId.equals("sencly:logistics_casing") || isHatch(actualBlockId);
            case DYSON_CASING -> actualBlockId.equals("sencly:dyson_casing") || isHatch(actualBlockId);
            case GLASS -> actualBlockId.equals("sencly:research_glass")
                    || actualBlockId.equals(shellCasingFor(controllerId)) || isHatch(actualBlockId);
            case BASE_CASING -> actualBlockId.equals("sencly:machine_casing") || isHatch(actualBlockId);
            case LOGISTICS_BASE -> actualBlockId.equals("sencly:logistics_casing") || isHatch(actualBlockId);
            case DYSON_BASE -> actualBlockId.equals("sencly:dyson_casing") || isHatch(actualBlockId);
        };
    }

    private static boolean isAir(String blockId) {
        return blockId.equals("minecraft:air") || blockId.equals("minecraft:cave_air") || blockId.equals("minecraft:void_air");
    }

    /** Exact role predicate kept for the tier-upgrade planner's zero-loss cap reuse arithmetic. */
    public static boolean matchesRoleStrict(Role role, String controllerId, String actualBlockId) {
        return switch (role) {
            case AIR -> isAir(actualBlockId);
            case CONTROLLER -> actualBlockId.equals(controllerId);
            case CASING -> actualBlockId.equals("sencly:machine_casing");
            case CHEM_CASING -> actualBlockId.equals("sencly:chem_casing");
            case LOGISTICS_CASING -> actualBlockId.equals("sencly:logistics_casing");
            case DYSON_CASING -> actualBlockId.equals("sencly:dyson_casing");
            case GLASS -> actualBlockId.equals("sencly:research_glass");
            case BASE_CASING, LOGISTICS_BASE, DYSON_BASE -> matchesRole(role, controllerId, actualBlockId);
        };
    }

    /** Returns the full list of slots for a specific stack tier count (1..maxTiers). */
    public List<Slot> slotsForTiers(int tiers) {
        int clamped = Math.clamp(tiers, 1, maxTiers);
        List<Slot> out = new ArrayList<>(baseSlots);
        for (int extra = 0; extra < clamped - 1; extra++) {
            for (Slot s : ringSlots) {
                out.add(new Slot(s.lx, s.ly + extra, s.lz, s.role, s.preferredBlockId));
            }
        }
        for (Slot s : capSlots) {
            out.add(new Slot(s.lx, s.ly + (clamped - 1), s.lz, s.role, s.preferredBlockId));
        }
        return out;
    }

    /** Evaluates one specific facing & tier count. */
    public CheckResult checkOrientation(Pos origin, Facing facing, int tiers, BlockProbe probe) {
        List<Pos> energy = new ArrayList<>();
        List<Pos> items = new ArrayList<>();
        List<Mismatch> bad = new ArrayList<>();
        for (Slot s : slotsForTiers(tiers)) {
            Pos wp = facing.toWorld(origin, s.lx, s.ly, s.lz);
            String actual = probe.blockAt(wp);
            if (matchesRole(s.role, controllerId, actual)) {
                // GTNH-style: a hatch may sit in any casing or observation-window shell slot, not only the bottom base.
                if (isEnergyHatch(actual)) energy.add(wp);
                else if (actual.equals("sencly:item_hatch")) items.add(wp);
            } else {
                boolean occupied = !matchesRole(Role.AIR, controllerId, actual);
                bad.add(new Mismatch(wp, s.role, s.preferredBlockId, occupied));
            }
        }
        return new CheckResult(bad.isEmpty(), facing, tiers, List.copyOf(energy), List.copyOf(items), List.copyOf(bad));
    }

    /**
     * Checks all 4 horizontal facings (and highest valid stack tier first!).
     * If formed, returns the highest formed tier.
     * If unformed, returns the facing with the FEWEST mismatches at tier=1 (best preview orientation!).
     */
    public CheckResult validate(Pos origin, Facing preferredFacing, BlockProbe probe) {
        List<Facing> order = new ArrayList<>(4);
        if (preferredFacing != null) order.add(preferredFacing);
        for (Facing f : Facing.values()) if (!order.contains(f)) order.add(f);

        // First look for any formed structure, preferring tallest valid stack!
        for (Facing f : order) {
            for (int tier = maxTiers; tier >= 1; tier--) {
                CheckResult res = checkOrientation(origin, f, tier, probe);
                if (res.formed) return res;
            }
        }
        // Otherwise pick the tier-1 orientation with the fewest mismatches for clean hologram guidance.
        CheckResult best = null;
        for (Facing f : order) {
            CheckResult res = checkOrientation(origin, f, 1, probe);
            if (best == null || res.mismatches.size() < best.mismatches.size()) best = res;
        }
        return best;
    }

    /** Speed multiplier for stacked towers: Tier 1 = 1.0x, Tier 2 = 1.5x, Tier 3 = 2.0x, Tier 4 = 2.5x. */
    public static int speedNumerator(int tiers) {
        return 2 + Math.max(0, tiers - 1); // divide by 2 -> 2/2=1.0x, 3/2=1.5x, 4/2=2.0x, 5/2=2.5x
    }

    /**
     * Atomic, zero-loss upgrade plan for raising a formed stackable tower from {@code currentTier}
     * to {@code currentTier + 1}. Reusable old-cap blocks are lifted up by +1 into the new cap so
     * zero blocks are lost or duplicated and only the exact net delta items are consumed.
     */
    public record TierUpgradePlan(
        boolean possible,
        int targetTier,
        List<Pos> blockedAbove,
        List<Pos> liftUpByOne,
        List<Pos> clearToAir,
        Map<Pos, String> placeBlocks,
        Map<String, Integer> neededItems
    ) {}

    public TierUpgradePlan planTierUpgrade(Pos origin, Facing facing, int currentTier, BlockProbe probe) {
        if (currentTier < 1 || currentTier >= maxTiers || ringSlots.isEmpty()) {
            return new TierUpgradePlan(false, currentTier, List.of(), List.of(), List.of(), Map.of(), Map.of());
        }
        int targetTier = currentTier + 1;
        Map<String, Slot> oldCapByXZ = new LinkedHashMap<>();
        for (Slot s : capSlots) {
            oldCapByXZ.put(s.lx() + "," + s.lz(), new Slot(s.lx(), s.ly() + (currentTier - 1), s.lz(), s.role(), s.preferredBlockId));
        }
        Map<String, Slot> newRingByXZ = new LinkedHashMap<>();
        for (Slot s : ringSlots) {
            newRingByXZ.put(s.lx() + "," + s.lz(), new Slot(s.lx(), s.ly() + (currentTier - 1), s.lz(), s.role(), s.preferredBlockId));
        }

        List<Pos> blockedAbove = new ArrayList<>();
        List<Pos> liftUpByOne = new ArrayList<>();
        List<Pos> clearToAir = new ArrayList<>();
        Map<Pos, String> placeBlocks = new LinkedHashMap<>();
        Map<String, Integer> neededItems = new LinkedHashMap<>();

        for (var entry : oldCapByXZ.entrySet()) {
            Slot oldCap = entry.getValue();
            Slot newRing = newRingByXZ.get(entry.getKey());
            if (newRing == null) {
                return new TierUpgradePlan(false, targetTier, List.of(), List.of(), List.of(), Map.of(), Map.of());
            }
            Pos oldPos = facing.toWorld(origin, oldCap.lx(), oldCap.ly(), oldCap.lz());
            Pos abovePos = facing.toWorld(origin, oldCap.lx(), oldCap.ly() + 1, oldCap.lz());
            String aboveActual = probe.blockAt(abovePos);
            if (!matchesRoleStrict(Role.AIR, controllerId, aboveActual)) {
                blockedAbove.add(abovePos);
            }
            String oldActual = probe.blockAt(oldPos);
            if (matchesRoleStrict(newRing.role(), controllerId, oldActual)) {
                // Old cap block already satisfies the new ring role (e.g. 4 corner casings): keep it and place a fresh block above.
                placeBlocks.put(abovePos, oldCap.preferredBlockId());
                neededItems.merge(oldCap.preferredBlockId(), 1, Integer::sum);
            } else {
                // Old cap block is lifted +1 into the new cap (preserving exact block, zero item loss).
                liftUpByOne.add(oldPos);
                if (newRing.role() == Role.AIR) {
                    clearToAir.add(oldPos);
                } else {
                    placeBlocks.put(oldPos, newRing.preferredBlockId());
                    neededItems.merge(newRing.preferredBlockId(), 1, Integer::sum);
                }
            }
        }
        // New ring slots that do not overlap the old 2x2 cap footprint (e.g. the rest of the 3x3 ring and the extra
        // outer-corner posts) also need blocks placed on upgrade. Count them so auto-upgrade is not missing corners.
        for (var entry : newRingByXZ.entrySet()) {
            if (oldCapByXZ.containsKey(entry.getKey())) continue;
            Slot extra = entry.getValue();
            Pos wp = facing.toWorld(origin, extra.lx(), extra.ly(), extra.lz());
            String actual = probe.blockAt(wp);
            if (matchesRole(extra.role(), controllerId, actual)) continue;
            if (matchesRoleStrict(Role.AIR, controllerId, actual)) {
                placeBlocks.put(wp, extra.preferredBlockId());
                neededItems.merge(extra.preferredBlockId(), 1, Integer::sum);
            } else {
                blockedAbove.add(wp);
            }
        }
        boolean possible = blockedAbove.isEmpty();
        return new TierUpgradePlan(possible, targetTier, List.copyOf(blockedAbove), List.copyOf(liftUpByOne),
            List.copyOf(clearToAir), Collections.unmodifiableMap(placeBlocks), Collections.unmodifiableMap(neededItems));
    }
}
