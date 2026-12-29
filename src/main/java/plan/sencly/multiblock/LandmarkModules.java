package plan.sencly.multiblock;

import java.util.ArrayList;
import java.util.List;
import plan.sencly.multiblock.MultiblockBlueprint.BlockProbe;
import plan.sencly.multiblock.MultiblockBlueprint.Facing;
import plan.sencly.multiblock.MultiblockBlueprint.Pos;
import plan.sencly.multiblock.MultiblockBlueprint.Role;

/** Shared between the construction desk, the server and the offline drawing tests. */
public final class LandmarkModules {
    private LandmarkModules() {}

    public static final String ANCHOR = "sencly:landmark_anchor";
    public static final int BUFFER = 2_048_000, BOOST_BUFFER = 3_072_000;
    public static final int MAX_DRAW = 32_000, CYCLE = 100, FAST_CYCLE = 75;
    public static final int FIELD_COST = 12_000, CATALYSIS_COST = 48_000, REACTION_TICKS = 200;
    public static final int MOTOR = 400, MINING = 3_200, FRACTIONATION = 2_400, RELAY = 400;

    public enum Kind {
        POWER(Role.BUS), MINE(Role.WORK_CELL), GAS(Role.PIPE_RACK),
        LOGISTICS(Role.CONVEYOR), CALIBRATION(Role.FIELD);

        public final String column;
        Kind(Role column) { this.column = column.material; }
        public String key() { return "megahub.sencly.module." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    public record Part(Pos offset, String id) {}
    public record Survey(Part missing, boolean unloaded) {
        public boolean complete() { return !unloaded && missing == null; }
        public String state() { return unloaded ? "unloaded" : complete() ? "attached" : "free"; }
    }
    public record Socket(Pos foot, Kind kind, List<Part> tower) {
        public Pos location(Pos origin, Facing facing) {
            return facing.toWorld(origin, foot.x(), foot.y(), foot.z());
        }
        public Pos position(Pos origin, Facing facing, Part part) {
            var p = part.offset();
            return facing.toWorld(origin, foot.x()+p.x(), foot.y()+p.y(), foot.z()+p.z());
        }
        /** A null probe result means that this chunk has not been received yet. */
        public Survey inspect(Pos origin, Facing facing, BlockProbe probe) {
            Part first = null;
            for (var part : tower) {
                String id = probe.blockAt(position(origin, facing, part));
                if (id == null) return new Survey(null, true);
                if (first == null && !part.id().equals(id)) first = part;
            }
            return new Survey(first, false);
        }
        public boolean matches(Pos origin, Facing facing, BlockProbe probe) {
            for (var part : tower)
                if (!part.id().equals(probe.blockAt(position(origin, facing, part)))) return false;
            return true;
        }
    }

    /** The bottom rib points towards the hub. Two neighbouring hubs cannot claim the same tower. */
    private static Socket socket(int x, int z, Kind kind, int depth) {
        List<Part> tower = new ArrayList<>(47);
        tower.add(new Part(new Pos(0, 0, 0), ANCHOR));
        for (int y = 1; y <= 3; y++) tower.add(new Part(new Pos(0, y, 0), kind.column));
        for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) {
            if (i == 0 && k == 0) continue;
            boolean corner = i != 0 && k != 0;
            boolean rib = i == -Integer.signum(x) && k == Integer.signum(depth-z);
            var shell = corner ? Role.DYSON_CASING : Role.CLEAN_CASING;
            tower.add(new Part(new Pos(i, 0, k), (rib ? Role.BRACE : shell).material));
            for (int y = corner ? 1 : 2; y <= 3; y++)
                tower.add(new Part(new Pos(i, y, k), (corner ? Role.BEAM : Role.GLASS).material));
            tower.add(new Part(new Pos(i, 4, k), shell.material));
            if (!corner) tower.add(new Part(new Pos(i, 5, k), Role.GLASS.material));
        }
        tower.add(new Part(new Pos(0, 4, 0), Role.CLEAN_CASING.material));
        tower.add(new Part(new Pos(0, 5, 0), Role.CLEAN_CASING.material));
        tower.add(new Part(new Pos(0, 6, 0), Role.GUIDE.material));
        return new Socket(new Pos(x, -1, z), kind, List.copyOf(tower));
    }

    public static final List<Socket> ELEVATOR = List.of(
        socket(0, -5, Kind.POWER, LandmarkShapes.ELEVATOR_DEPTH),
        socket(14, 9, Kind.MINE, LandmarkShapes.ELEVATOR_DEPTH),
        socket(0, 23, Kind.GAS, LandmarkShapes.ELEVATOR_DEPTH),
        socket(-14, 9, Kind.LOGISTICS, LandmarkShapes.ELEVATOR_DEPTH));
    public static final List<Socket> RING = List.of(
        socket(-16, 11, Kind.CALIBRATION, LandmarkShapes.RING_DEPTH),
        socket(16, 11, Kind.CALIBRATION, LandmarkShapes.RING_DEPTH));

    public static List<Socket> sockets(MultiblockBlueprint bp) {
        if (bp == MultiblockBlueprint.SPACE_ELEVATOR) return ELEVATOR;
        if (bp == MultiblockBlueprint.SINGULARITY_RING) return RING;
        return List.of();
    }

    public static int scan(List<Socket> slots, Pos origin, Facing facing, BlockProbe probe) {
        int mask = 0;
        for (int i = 0; i < slots.size(); i++)
            if (slots.get(i).matches(origin, facing, probe)) mask |= 1 << i;
        return mask;
    }

    public static boolean has(int mask, Kind kind) {
        return kind != Kind.CALIBRATION && (mask & (1 << kind.ordinal())) != 0;
    }
    public static int capacity(int mask) { return has(mask, Kind.LOGISTICS) ? BOOST_BUFFER : BUFFER; }
    public static int period(int mask) { return has(mask, Kind.LOGISTICS) ? FAST_CYCLE : CYCLE; }
    public static int elevatorCost(int mask, boolean mining, boolean gas) {
        return MOTOR + (has(mask, Kind.LOGISTICS) ? RELAY : 0)
            + (mining && has(mask, Kind.MINE) ? MINING : 0)
            + (gas && has(mask, Kind.GAS) ? FRACTIONATION : 0);
    }
    /** Up to one quarter of this orbit, still subject to the shared dispatch budget. */
    public static int request(int available, int room) {
        return Math.max(0, Math.min(MAX_DRAW, Math.min(available / 4, room)));
    }
    public static int lanes(int anchors) { return 1 + Math.clamp(anchors, 0, 2); }
    public static int discount(int anchors) { return 15 * (lanes(anchors) - 1); }
    /** One electromagnetic field serves all lanes. Round up just once per powered tick. */
    public static int cost(int base, int anchors) {
        return (int) Math.ceilDiv((long) Math.max(base, 0) * (100 - discount(anchors)), 100);
    }
}
