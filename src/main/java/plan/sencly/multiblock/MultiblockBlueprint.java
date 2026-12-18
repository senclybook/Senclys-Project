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
        DYSON_BASE("戴森工程结构块 / 能源仓 / 物料仓", 9),
        POWER_PORT("能源仓", 10),
        ITEM_PORT("物料仓", 11),
        HEAT_COIL("同级感应或相位线圈", 12),
        CLEAN_CASING("气密舱壁", 13),
        CLEAN_BASE("气密舱壁 / 能源仓 / 物料仓", 14),
        FILTER("层流过滤器", 15),
        OPTICS("光路阵列", 16),
        LINE_RAIL("精装导轨", 17),
        ARM("精装机械臂", 18),
        ACCELERATOR("磁加速轨段", 19),
        MIRROR("聚光镜瓣", 20),
        BRACE("发射井承力架", 21);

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
        var blocks=slotsForTiers(1);
        var xs=blocks.stream().mapToInt(Slot::lx).summaryStatistics();
        var ys=blocks.stream().mapToInt(Slot::ly).summaryStatistics();
        var zs=blocks.stream().mapToInt(Slot::lz).summaryStatistics();
        return (xs.getMax()-xs.getMin()+1)+"×"+(zs.getMax()-zs.getMin()+1)+"×"+(ys.getMax()-ys.getMin()+1);
    }

    /**
     * Canonical GTNH + DSP 3x3x3(+stackable) Matrix Research Tower:
     *   Layer -1 (base, 3x3):   9x machine_casing (any base casing may be replaced by energy_hatch or item_hatch)
     *   Layer  0 (core, 3x3):   front-center = matrix_lab controller, 4 corners = machine_casing,
     *                           3 side/back walls = research_glass, center = air (hollow chamber)
     *   Extra tiers (2..4):     stackable ring of 4 corner machine_casing + 4 wall research_glass + hollow center
     *   Top cap (3x3):          8 perimeter machine_casing + 1 center research_glass skylight
     */
    public static final MultiblockBlueprint MATRIX_TOWER = buildMatrixTower();

    /**
     * Canonical GTNH 3x3x3(+stackable) Chemical Reaction Tower (pre-titanium chemistry):
     *   Layer -1 (base, 3x3):   9x machine_casing (any base slot replaceable by energy_hatch or item_hatch)
     *   Layer  0 (core, 3x3):   front-center = chemical_reactor controller, 4 corners = chem_casing,
     *                           3 side/back walls = research_glass, center = air (hollow reaction chamber)
     *   Extra tiers (2..4):     stackable ring of 4 corner chem_casing + 4 wall research_glass + hollow center
     *   Top cap (3x3):          8 perimeter chem_casing + 1 center machine_casing pressure vent
     */
    public static final MultiblockBlueprint CHEMICAL_TOWER = buildChemicalTower();

    /**
     * Post-Titanium GTNH 3x3x5 Planetary Logistics Tower (PLS):
     *   Layer -1 (3x3 base):    9x logistics_casing (any base slot replaceable by energy_hatch or item_hatch)
     *   Layer  0 (3x3 core):    front-center = planetary_tower controller, 4 corners logistics_casing,
     *                           3 side/back walls research_glass, center = air
     *   Layers 1..2 (3x3 shaft):4 corners logistics_casing + 4 walls research_glass + hollow center air
     *   Layer  3 (3x3 crown):   8 perimeter logistics_casing launch deck + open center drone bay (air)
     */
    public static final MultiblockBlueprint PLANETARY_TOWER = buildPlanetaryTower();

    /**
     * Post-Titanium GTNH 5x5x7 Interstellar Logistics Tower (ILS):
     *   5x5 base + lower ring + taller 4-layer spire shaft + 5x5 orbital vessel launch crown.
     */
    public static final MultiblockBlueprint INTERSTELLAR_TOWER = buildInterstellarTower();

    // Patterns run from the controller's left to its right, front to rear, bottom to top.
    // Whitespace is outside the machine. A dot is a real clearance that must stay empty.
    public static final MultiblockBlueprint INDUCTION_FURNACE = pattern("induction_furnace",
        "EBI/BBB/BBB", "SCS/G.G/SSS", "HHH/H.H/HHH", "SGS/G.G/SGS");
    public static final MultiblockBlueprint LITHOGRAPHY_ARRAY = pattern("lithography_array",
        "QEQIQ/QQQQQ/QQQQQ", "KGCGK/G...G/KGGGK", "KGGGK/O...O/KGGGK", "KFFFK/KGGGK/KFFFK");
    public static final MultiblockBlueprint ORBITAL_LINE = pattern("orbital_line",
        "EJI/JJJ/JJJ/JJJ/JJJ/JJJ/JJJ",
        "LCL/LRL/LRL/LRL/LRL/LRL/LRL",
        "G.G/A.A/ . /A.A/ . /A.A/G.G",
        "LLL/ . / . /LLL/ . / . /LLL");

    /** Seven-section inclined, twin-rail accelerator. The muzzle sits over the last segment. */
    public static final MultiblockBlueprint RAIL_EJECTOR = pattern("rail_ejector",
        " YYY /YYYYY/ YYY /YYYYY/ YYY /YYYYY/ YYY ",
        " DCD /DX.XD/ X.X /DD.DD/ D.D /DD.DD/ D.D ",
        " G.G / ... / ... / X.X / X.X / D.D / D.D ",
        "     /     /     / ... / ... / X.X / D.D ",
        "     /     /     /     /     / ... / X.X ");
    /** Three stepped rings and an open optical axis, not a launch tower. */
    public static final MultiblockBlueprint RAY_RECEIVER = pattern("ray_receiver",
        "  YYY  /  YYY  /  YYY  /  YYY  /  YYY  /       /       ",
        "  DCD  /  GGG  /  DGD  /  G.G  /  DGD  /       /       ",
        "       /       /  MMM  /  M.M  /  MMM  /       /       ",
        "       /  MMM  / M   M / M . M / M   M /  MMM  /       ",
        "  MMM  / M   M /M     M/M  .  M/M     M/ M   M /  MMM  ");
    /** Open launch tube and four braced towers with service galleries. */
    public static final MultiblockBlueprint VERTICAL_SILO = pattern("vertical_silo",
        "YYYYY/YYYYY/YYYYY/YYYYY/YYYYY",
        "DDCDD/D...D/G...G/D...D/DDGDD",
        "V   V/ ... / ... / ... /V   V",
        "V   V/ ... / ... / ... /V   V",
        "VDDDV/D...D/D...D/D...D/VDDDV",
        "V   V/ ... / ... / ... /V   V",
        "V   V/ ... / ... / ... /V   V",
        "VGGGV/G...G/G...G/G...G/VGGGV",
        " DDD /D...D/D...D/D...D/ DDD ");

    public static MultiblockBlueprint createSimple(String id, String controllerId,
                                                   List<Slot> baseSlots, List<Slot> ringSlots,
                                                   List<Slot> capSlots, int maxTiers) {
        return new MultiblockBlueprint(id, controllerId, baseSlots, ringSlots, capSlots, maxTiers);
    }

    private static MultiblockBlueprint buildMatrixTower() {
        List<Slot> base = new ArrayList<>();
        // Layer y = -1: solid 3x3 base (lx in -1..1, lz in 0..2), hatches allowed anywhere on base!
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                base.add(new Slot(lx, -1, lz, Role.BASE_CASING, "sencly:machine_casing"));
            }
        }
        // Layer y = 0: controller at (0,0,0), corners casing, side/back walls research_glass, center air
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
        // Stackable upper ring (relative to tier offset y = 1, 2, 3): 4 corners casing, 4 walls glass, center air
        List<Slot> ring = new ArrayList<>();
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 1) {
                    ring.add(new Slot(lx, 1, lz, Role.AIR, "minecraft:air"));
                } else if (Math.abs(lx) == 1 && (lz == 0 || lz == 2)) {
                    ring.add(new Slot(lx, 1, lz, Role.CASING, "sencly:machine_casing"));
                } else {
                    ring.add(new Slot(lx, 1, lz, Role.GLASS, "sencly:research_glass"));
                }
            }
        }
        // Top cap (relative to tier=1 at y = 1; shifted up by tiers-1): 8 casing perimeter + center glass skylight
        List<Slot> cap = new ArrayList<>();
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 1) {
                    cap.add(new Slot(lx, 1, lz, Role.GLASS, "sencly:research_glass"));
                } else {
                    cap.add(new Slot(lx, 1, lz, Role.CASING, "sencly:machine_casing"));
                }
            }
        }
        return new MultiblockBlueprint("sencly:matrix_tower", "sencly:matrix_lab", base, ring, cap, 4);
    }

    private static MultiblockBlueprint buildChemicalTower() {
        List<Slot> base = new ArrayList<>();
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                base.add(new Slot(lx, -1, lz, Role.BASE_CASING, "sencly:machine_casing"));
            }
        }
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 0) {
                    base.add(new Slot(lx, 0, lz, Role.CONTROLLER, "sencly:chemical_reactor"));
                } else if (lx == 0 && lz == 1) {
                    base.add(new Slot(lx, 0, lz, Role.AIR, "minecraft:air"));
                } else if (Math.abs(lx) == 1 && (lz == 0 || lz == 2)) {
                    base.add(new Slot(lx, 0, lz, Role.CHEM_CASING, "sencly:chem_casing"));
                } else {
                    base.add(new Slot(lx, 0, lz, Role.GLASS, "sencly:research_glass"));
                }
            }
        }
        List<Slot> ring = new ArrayList<>();
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 1) {
                    ring.add(new Slot(lx, 1, lz, Role.AIR, "minecraft:air"));
                } else if (Math.abs(lx) == 1 && (lz == 0 || lz == 2)) {
                    ring.add(new Slot(lx, 1, lz, Role.CHEM_CASING, "sencly:chem_casing"));
                } else {
                    ring.add(new Slot(lx, 1, lz, Role.GLASS, "sencly:research_glass"));
                }
            }
        }
        List<Slot> cap = new ArrayList<>();
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                if (lx == 0 && lz == 1) {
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
        // Layer y = -1: solid 3x3 titanium logistics base (lx in -1..1, lz in 0..2), hatches allowed anywhere!
        for (int lz = 0; lz <= 2; lz++) {
            for (int lx = -1; lx <= 1; lx++) {
                base.add(new Slot(lx, -1, lz, Role.LOGISTICS_BASE, "sencly:logistics_casing"));
            }
        }
        // Layer y = 0: controller at (0,0,0), 4 corners logistics_casing, 3 walls research_glass, hollow center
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
        // Layers y = 1..2: 3x3 vertical shaft (4 corners casing + 4 faces glass + hollow center air)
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
        // Layer y = 3: 3x3 launch deck rim (8 casing perimeter + open center drone bay air) -> total 3x3x5!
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
        return new MultiblockBlueprint("sencly:planetary_tower", "sencly:planetary_tower", base, List.of(), cap, 1);
    }

    private static MultiblockBlueprint buildInterstellarTower() {
        int shaftLayers = 4;
        String id = "sencly:interstellar_tower";
        String controllerId = "sencly:interstellar_tower";
        List<Slot> base = new ArrayList<>();
        // Layer y = -1: solid 5x5 titanium logistics base (lx in -2..2, lz in 0..4), hatches allowed anywhere!
        for (int lz = 0; lz <= 4; lz++) {
            for (int lx = -2; lx <= 2; lx++) {
                base.add(new Slot(lx, -1, lz, Role.LOGISTICS_BASE, "sencly:logistics_casing"));
            }
        }
        // Layer y = 0: 5x5 perimeter ring with controller at (0,0,0), windows on faces, 3x3 hollow core
        for (int lz = 0; lz <= 4; lz++) {
            for (int lx = -2; lx <= 2; lx++) {
                boolean onEdge = Math.abs(lx) == 2 || lz == 0 || lz == 4;
                if (lx == 0 && lz == 0) {
                    base.add(new Slot(lx, 0, lz, Role.CONTROLLER, controllerId));
                } else if (!onEdge) {
                    base.add(new Slot(lx, 0, lz, Role.AIR, "minecraft:air"));
                } else if ((Math.abs(lx) <= 1 && (lz == 0 || lz == 4)) || (Math.abs(lx) == 2 && lz >= 1 && lz <= 3)) {
                    // Front/back/side windows (skipping controller at 0,0)
                    boolean glassWindow = (lz == 4 && Math.abs(lx) <= 1) || (Math.abs(lx) == 2 && lz == 2);
                    base.add(new Slot(lx, 0, lz, glassWindow ? Role.GLASS : Role.LOGISTICS_CASING,
                        glassWindow ? "sencly:research_glass" : "sencly:logistics_casing"));
                } else {
                    base.add(new Slot(lx, 0, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                }
            }
        }
        // Tapered 3x3 vertical tower shaft (lx in -1..1, lz in 1..3) for y = 1..shaftLayers
        for (int y = 1; y <= shaftLayers; y++) {
            for (int lz = 1; lz <= 3; lz++) {
                for (int lx = -1; lx <= 1; lx++) {
                    if (lx == 0 && lz == 2) {
                        base.add(new Slot(lx, y, lz, Role.AIR, "minecraft:air"));
                    } else if (Math.abs(lx) == 1 && (lz == 1 || lz == 3)) {
                        base.add(new Slot(lx, y, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                    } else {
                        base.add(new Slot(lx, y, lz, Role.GLASS, "sencly:research_glass"));
                    }
                }
            }
        }
        // Top 5x5 launch deck rim at y = shaftLayers + 1, with open 3x3 central drone/vessel bay!
        int capY = shaftLayers + 1;
        List<Slot> cap = new ArrayList<>();
        for (int lz = 0; lz <= 4; lz++) {
            for (int lx = -2; lx <= 2; lx++) {
                boolean onEdge = Math.abs(lx) == 2 || lz == 0 || lz == 4;
                if (onEdge) {
                    cap.add(new Slot(lx, capY, lz, Role.LOGISTICS_CASING, "sencly:logistics_casing"));
                } else {
                    cap.add(new Slot(lx, capY, lz, Role.AIR, "minecraft:air"));
                }
            }
        }
        return new MultiblockBlueprint(id, controllerId, base, List.of(), cap, 1);
    }

    private static MultiblockBlueprint pattern(String name,String... layers) {
        String id="sencly:"+name;
        List<Slot> slots=new ArrayList<>();
        String[] base=layers[0].split("/",-1);
        int width=base[0].length();
        for(int y=0;y<layers.length;y++) {
            String[] rows=layers[y].split("/",-1);
            if(rows.length!=base.length) throw new IllegalArgumentException(name+" depth");
            for(int z=0;z<rows.length;z++) {
                if(rows[z].length()!=width) throw new IllegalArgumentException(name+" width "+y+"/"+z);
                for(int col=0;col<width;col++) {
                    int x=col-width/2;
                    char token=rows[z].charAt(col);
                    if(token==' ') continue;
                    slots.add(switch(token) {
                        case 'C' -> new Slot(x,y-1,z,Role.CONTROLLER,id);
                        case '.' -> new Slot(x,y-1,z,Role.AIR,"minecraft:air");
                        case 'B' -> new Slot(x,y-1,z,Role.BASE_CASING,"sencly:machine_casing");
                        case 'S' -> new Slot(x,y-1,z,Role.CASING,"sencly:machine_casing");
                        case 'G' -> new Slot(x,y-1,z,Role.GLASS,"sencly:research_glass");
                        case 'J' -> new Slot(x,y-1,z,Role.LOGISTICS_BASE,"sencly:logistics_casing");
                        case 'L' -> new Slot(x,y-1,z,Role.LOGISTICS_CASING,"sencly:logistics_casing");
                        case 'D' -> new Slot(x,y-1,z,Role.DYSON_CASING,"sencly:dyson_casing");
                        case 'Y' -> new Slot(x,y-1,z,Role.DYSON_BASE,"sencly:dyson_casing");
                        case 'E' -> new Slot(x,y-1,z,Role.POWER_PORT,"sencly:energy_hatch");
                        case 'I' -> new Slot(x,y-1,z,Role.ITEM_PORT,"sencly:item_hatch");
                        case 'H' -> new Slot(x,y-1,z,Role.HEAT_COIL,"sencly:induction_coil");
                        case 'K' -> new Slot(x,y-1,z,Role.CLEAN_CASING,"sencly:clean_casing");
                        case 'Q' -> new Slot(x,y-1,z,Role.CLEAN_BASE,"sencly:clean_casing");
                        case 'F' -> new Slot(x,y-1,z,Role.FILTER,"sencly:clean_filter");
                        case 'O' -> new Slot(x,y-1,z,Role.OPTICS,"sencly:focus_array");
                        case 'R' -> new Slot(x,y-1,z,Role.LINE_RAIL,"sencly:line_rail");
                        case 'A' -> new Slot(x,y-1,z,Role.ARM,"sencly:line_arm");
                        case 'X' -> new Slot(x,y-1,z,Role.ACCELERATOR,"sencly:ejector_rail");
                        case 'M' -> new Slot(x,y-1,z,Role.MIRROR,"sencly:receiver_mirror");
                        case 'V' -> new Slot(x,y-1,z,Role.BRACE,"sencly:silo_brace");
                        default -> throw new IllegalArgumentException(name+" symbol "+token);
                    });
                }
            }
        }
        return createSimple(id,id,slots,List.of(),List.of(),1);
    }

    public static boolean matchesRole(Role role, String controllerId, String actualBlockId) {
        return switch (role) {
            case AIR -> actualBlockId.equals("minecraft:air") || actualBlockId.equals("minecraft:cave_air")
                    || actualBlockId.equals("minecraft:void_air");
            case CONTROLLER -> actualBlockId.equals(controllerId);
            case POWER_PORT -> actualBlockId.equals("sencly:energy_hatch");
            case ITEM_PORT -> actualBlockId.equals("sencly:item_hatch");
            case HEAT_COIL -> actualBlockId.equals("sencly:induction_coil") || actualBlockId.equals("sencly:phase_coil");
            case CLEAN_CASING -> actualBlockId.equals("sencly:clean_casing");
            case CLEAN_BASE -> actualBlockId.equals("sencly:clean_casing") || actualBlockId.equals("sencly:energy_hatch") || actualBlockId.equals("sencly:item_hatch");
            case FILTER -> actualBlockId.equals("sencly:clean_filter");
            case OPTICS -> actualBlockId.equals("sencly:focus_array");
            case LINE_RAIL -> actualBlockId.equals("sencly:line_rail");
            case ARM -> actualBlockId.equals("sencly:line_arm");
            case ACCELERATOR -> actualBlockId.equals("sencly:ejector_rail");
            case MIRROR -> actualBlockId.equals("sencly:receiver_mirror");
            case BRACE -> actualBlockId.equals("sencly:silo_brace");
            case CASING -> actualBlockId.equals("sencly:machine_casing");
            case CHEM_CASING -> actualBlockId.equals("sencly:chem_casing");
            case LOGISTICS_CASING -> actualBlockId.equals("sencly:logistics_casing");
            case DYSON_CASING -> actualBlockId.equals("sencly:dyson_casing");
            case GLASS -> actualBlockId.equals("sencly:research_glass");
            case BASE_CASING -> actualBlockId.equals("sencly:machine_casing")
                    || actualBlockId.equals("sencly:energy_hatch")
                    || actualBlockId.equals("sencly:item_hatch");
            case LOGISTICS_BASE -> actualBlockId.equals("sencly:logistics_casing")
                    || actualBlockId.equals("sencly:energy_hatch")
                    || actualBlockId.equals("sencly:item_hatch");
            case DYSON_BASE -> actualBlockId.equals("sencly:dyson_casing")
                    || actualBlockId.equals("sencly:energy_hatch")
                    || actualBlockId.equals("sencly:item_hatch");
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
        String heat=null;
        for (Slot s : slotsForTiers(tiers)) {
            Pos wp = facing.toWorld(origin, s.lx, s.ly, s.lz);
            String actual = probe.blockAt(wp);
            if (s.role == Role.HEAT_COIL && matchesRole(s.role,controllerId,actual)) {
                if (heat == null) heat=actual;
                else if (!actual.equals(heat)) {
                    bad.add(new Mismatch(wp,s.role,heat,true));
                    continue;
                }
            }
            if (matchesRole(s.role, controllerId, actual)) {
                if (s.role == Role.BASE_CASING || s.role == Role.LOGISTICS_BASE || s.role == Role.DYSON_BASE
                        || s.role == Role.CLEAN_BASE || s.role == Role.POWER_PORT || s.role == Role.ITEM_PORT) {
                    if (actual.equals("sencly:energy_hatch")) energy.add(wp);
                    else if (actual.equals("sencly:item_hatch")) items.add(wp);
                }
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
            if (!matchesRole(Role.AIR, controllerId, aboveActual)) {
                blockedAbove.add(abovePos);
            }
            String oldActual = probe.blockAt(oldPos);
            if (matchesRole(newRing.role(), controllerId, oldActual)) {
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
        boolean possible = blockedAbove.isEmpty();
        return new TierUpgradePlan(possible, targetTier, List.copyOf(blockedAbove), List.copyOf(liftUpByOne),
            List.copyOf(clearToAir), Collections.unmodifiableMap(placeBlocks), Collections.unmodifiableMap(neededItems));
    }
}
