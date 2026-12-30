package plan.sencly;

import java.util.*;

/**
 * Pure-Java factory line blueprint layout and lossless 90-degree rotation math.
 * Zero Minecraft dependencies so selection/rotation/bill logic can be unit-tested offline.
 */
public final class BlueprintData {
    public static final int MAX_SPAN_XZ = 24;
    public static final int MAX_SPAN_Y = 12;
    public static final int MAX_BLOCKS = 1024;

    private static final Set<String> MULTIBLOCK_CONTROLLERS = Set.of(
        "matrix_lab", "chemical_reactor", "ore_washer", "alloy_smelter", "arc_furnace",
        "assembly_bay", "vacuum_refinery", "cryo_separator", "mining_field", "shipyard",
        "fusion_station", "induction_furnace", "lithography_array", "orbital_line",
        "logistics_tower", "interstellar_tower", "rail_ejector", "vertical_silo",
        "ray_receiver", "stellar_generator"
    );
    private static final java.util.regex.Pattern FACTORY_ID = java.util.regex.Pattern.compile("sencly:[a-z0-9_./-]+");
    static final int UP = 4, DOWN = 5;
    public static final int MIRROR_NONE = 0, MIRROR_X = 1, MIRROR_Z = 2;

    /** Horizontal ordinals are SOUTH, WEST, NORTH, EAST. Vertical mounts do not turn. */
    public record Cell(int dx, int dy, int dz, String blockId, int facing2D, boolean extract,
                       String filter, int priorityOut, int priorityIn) {
        public Cell rotatedCW(int steps, int sizeX, int sizeZ) {
            int s = Math.floorMod(steps, 4);
            int rx = dx, rz = dz;
            int w = sizeX, d = sizeZ;
            for (int i = 0; i < s; i++) {
                // 90 deg clockwise around Y: (x, z) -> (d - 1 - z, x), swapping dims
                int nx = d - 1 - rz;
                int nz = rx;
                rx = nx;
                rz = nz;
                int tmp = w; w = d; d = tmp;
            }
            int rotFace = facing2D < 0 || facing2D >= UP ? facing2D : (facing2D + s) & 3;
            return new Cell(rx, dy, rz, blockId, rotFace, extract, filter, priorityOut, priorityIn);
        }

        public Cell mirrored(int mirrorMode, int sizeX, int sizeZ) {
            int m = Math.floorMod(mirrorMode, 3);
            if (m == MIRROR_NONE) return this;
            int mx = m == MIRROR_X ? (sizeX - 1 - dx) : dx;
            int mz = m == MIRROR_Z ? (sizeZ - 1 - dz) : dz;
            int mFace = facing2D;
            if (facing2D >= 0 && facing2D < UP) {
                if (m == MIRROR_X) {
                    // SOUTH(0)->0, WEST(1)<->EAST(3), NORTH(2)->2
                    mFace = facing2D == 1 ? 3 : facing2D == 3 ? 1 : facing2D;
                } else {
                    // SOUTH(0)<->NORTH(2), WEST(1)->1, EAST(3)->3
                    mFace = facing2D == 0 ? 2 : facing2D == 2 ? 0 : facing2D;
                }
            }
            // Horizontal mirror reverses chirality: PrioritySplitter RIGHT(2) <-> LEFT(4)
            int mOut = swapSidePriority(priorityOut);
            int mIn = swapSidePriority(priorityIn);
            return new Cell(mx, dy, mz, blockId, mFace, extract, filter, mOut, mIn);
        }

        private static int swapSidePriority(int code) {
            return code == 2 ? 4 : code == 4 ? 2 : code;
        }
    }

    public final int sizeX, sizeY, sizeZ;
    public final List<Cell> cells;
    final boolean oreAnchor;

    // Output flows east. Machines push onto belts so no belt should pull from the next container.
    static final BlueprintData ORE_LINE = new BlueprintData(5, 1, 1, List.of(
        new Cell(0, 0, 0, "sencly:miner", 3, false, "", 0, 0),
        new Cell(1, 0, 0, "sencly:belt", 3, false, "", 0, 0),
        new Cell(2, 0, 0, "sencly:smelter", 3, false, "", 0, 0),
        new Cell(3, 0, 0, "sencly:belt", 3, false, "", 0, 0),
        new Cell(4, 0, 0, "sencly:warehouse", -1, false, "", 0, 0)
    ), true);

    public BlueprintData(int sizeX, int sizeY, int sizeZ, List<Cell> cells) {
        this(sizeX, sizeY, sizeZ, cells, false);
    }

    private BlueprintData(int sizeX, int sizeY, int sizeZ, List<Cell> cells, boolean oreAnchor) {
        if (sizeX < 1 || sizeX > MAX_SPAN_XZ || sizeZ < 1 || sizeZ > MAX_SPAN_XZ || sizeY < 1 || sizeY > MAX_SPAN_Y) {
            throw new IllegalArgumentException("Blueprint dimensions out of bounds: " + sizeX + "x" + sizeY + "x" + sizeZ);
        }
        if (cells.isEmpty() || cells.size() > MAX_BLOCKS) {
            throw new IllegalArgumentException("Invalid blueprint block count: " + cells.size());
        }
        BitSet used = new BitSet(sizeX * sizeY * sizeZ);
        for (var cell : cells) {
            if (cell.dx < 0 || cell.dy < 0 || cell.dz < 0 || cell.dx >= sizeX || cell.dy >= sizeY || cell.dz >= sizeZ
                || !allowedBlock(cell.blockId) || cell.filter == null || cell.facing2D < -1
                || cell.facing2D > ("sencly:mute_button".equals(cell.blockId) ? DOWN : 3)
                || cell.priorityOut < 0 || cell.priorityOut > 4 || cell.priorityIn < 0 || cell.priorityIn > 4)
                throw new IllegalArgumentException("Invalid blueprint cell");
            int index = (cell.dy * sizeX + cell.dx) * sizeZ + cell.dz;
            if (used.get(index)) throw new IllegalArgumentException("Repeated blueprint position");
            used.set(index);
        }
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.cells = List.copyOf(cells);
        this.oreAnchor = oreAnchor;
    }

    static BlueprintData stored(int x, int y, int z, List<Cell> cells, boolean oreAnchor) {
        if (oreAnchor && x == ORE_LINE.sizeX && y == ORE_LINE.sizeY && z == ORE_LINE.sizeZ && ORE_LINE.cells.equals(cells))
            return ORE_LINE;
        return new BlueprintData(x, y, z, cells);
    }

    public BlueprintData rotated(int cwSteps) {
        int s = Math.floorMod(cwSteps, 4);
        if (s == 0) return this;
        int nx = (s % 2 == 0) ? sizeX : sizeZ;
        int nz = (s % 2 == 0) ? sizeZ : sizeX;
        var out = new ArrayList<Cell>(cells.size());
        for (Cell c : cells) out.add(c.rotatedCW(s, sizeX, sizeZ));
        return new BlueprintData(nx, sizeY, nz, out, oreAnchor);
    }

    /**
     * Mirrors coordinates, horizontal facings, and PrioritySplitter side priorities.
     * {@code 0 = none}, {@code 1 = mirror X (EAST <-> WEST)}, {@code 2 = mirror Z (NORTH <-> SOUTH)}.
     */
    public BlueprintData mirror(int mirrorMode) {
        int m = Math.floorMod(mirrorMode, 3);
        if (m == MIRROR_NONE) return this;
        var out = new ArrayList<Cell>(cells.size());
        for (Cell c : cells) out.add(c.mirrored(m, sizeX, sizeZ));
        return new BlueprintData(sizeX, sizeY, sizeZ, out, oreAnchor);
    }

    /** Applies clockwise rotation first, then world-aligned X/Z mirror. */
    public BlueprintData transformed(int cwSteps, int mirrorMode) {
        return rotated(cwSteps).mirror(mirrorMode);
    }

    public Map<String, Integer> bill() {
        var counts = new LinkedHashMap<String, Integer>();
        for (Cell c : cells) counts.merge(c.blockId, 1, Integer::sum);
        return Collections.unmodifiableMap(counts);
    }

    public static boolean allowedBlock(String blockId) {
        if (blockId == null || !FACTORY_ID.matcher(blockId).matches()) return false;
        String path = blockId.substring("sencly:".length());
        if (path.endsWith("_deposit") || path.equals("meteoric_ore") || MULTIBLOCK_CONTROLLERS.contains(path)
                || plan.sencly.multiblock.MultiblockBlueprint.byId(blockId) != null) return false;
        // Allow belts, splitters, sorters, miners, assemblers, cables, poles, tanks, pipes, casings, hatches, lamps
        return true;
    }
}
