package plan.sencly.multiblock;

import java.util.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;

/** Version 1. Use only when repairing a structure carried over from an existing world. */
final class HistoricLayouts {
    private HistoricLayouts() {}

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
        return MultiblockBlueprint.createSimple("sencly:matrix_tower", "sencly:matrix_lab", base, ring, cap, 4);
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
        return MultiblockBlueprint.createSimple("sencly:chemical_tower", "sencly:chemical_reactor", base, ring, cap, 4);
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
        return MultiblockBlueprint.createSimple("sencly:planetary_tower", "sencly:planetary_tower", base, List.of(), cap, 1);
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
        return MultiblockBlueprint.createSimple(id, controllerId, base, List.of(), cap, 1);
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
        return MultiblockBlueprint.createSimple(id,id,slots,List.of(),List.of(),1);
    }


    private static final List<MultiblockBlueprint> ALL=List.of(
        buildMatrixTower(),buildChemicalTower(),buildPlanetaryTower(),buildInterstellarTower(),
        INDUCTION_FURNACE, LITHOGRAPHY_ARRAY, ORBITAL_LINE, RAIL_EJECTOR, RAY_RECEIVER, VERTICAL_SILO);
    static MultiblockBlueprint get(String id){
        for(var bp:ALL) if(bp.id().equals(id)) return bp;
        return null;
    }
}
