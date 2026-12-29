package plan.sencly.multiblock;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import plan.sencly.multiblock.MultiblockBlueprint.Pos;
import plan.sencly.multiblock.MultiblockBlueprint.Role;
import plan.sencly.multiblock.MultiblockBlueprint.Slot;
import static plan.sencly.multiblock.MultiblockBlueprint.Role.*;

/** Centred drawings. Only the shaft and the vacuum chamber reserve empty space. */
public final class LandmarkShapes {
    private LandmarkShapes() {}

    public static final int ELEVATOR_DEPTH = 9, RING_DEPTH = 11, RING_Y = 10;

    private static final class Drawing {
        final Map<Pos, Role> cells = new HashMap<>();
        final int depth;

        Drawing(int depth) { this.depth = depth; }

        void put(int x, int y, int z, Role role) {
            cells.put(new Pos(x, y, z + depth), role);
        }

        /** Rotate a radial feature onto the four cardinal axes. */
        void radial(int offset, int y, int radius, Role role) {
            put(offset, y, -radius, role);
            put(radius, y, offset, role);
            put(-offset, y, radius, role);
            put(-radius, y, -offset, role);
        }

        /** The two cells across the bevel keep a diagonal course face-connected. */
        void band(int y, int inner, int outer, int bevel, Role role) {
            for (int x = -outer; x <= outer; x++) for (int z = -outer; z <= outer; z++) {
                int axial = Math.max(Math.abs(x), Math.abs(z));
                int diagonal = Math.abs(x) + Math.abs(z);
                if (diagonal <= 2 * outer - bevel && (axial >= inner || diagonal >= 2 * inner - bevel - 1))
                    put(x, y, z, role);
            }
        }

        void voidBox(int radius, int bottom, int top) {
            for (int y = bottom; y <= top; y++) for (int x = -radius; x <= radius; x++)
                for (int z = -radius; z <= radius; z++) put(x, y, z, AIR);
        }

        MultiblockBlueprint finish(String id) {
            put(0, 0, -depth, CONTROLLER);
            List<Slot> result = cells.entrySet().stream().map(e -> {
                var p = e.getKey();
                var r = e.getValue();
                return new Slot(p.x(), p.y(), p.z(), r, switch (r) {
                    case CONTROLLER -> "sencly:" + id;
                    case POWER_PORT -> MultiblockBlueprint.POWER.get(3);
                    default -> r.material;
                });
            }).sorted(Comparator.comparingInt(Slot::ly).thenComparingInt(Slot::lz)
                .thenComparingInt(Slot::lx)).toList();
            return MultiblockBlueprint.design(id, id, 1, ignored -> result);
        }
    }

    static MultiblockBlueprint elevator() {
        var d = new Drawing(ELEVATOR_DEPTH);
        // Recessed loading apron, continuous dark skirt and a stepped ceramic launch table.
        d.band(-1, 2, 9, 5, BEAM);
        d.band(-1, 9, 9, 5, DYSON_CASING);
        for (int x = -3; x <= 3; x++) for (int r = 6; r <= 8; r++) d.radial(x, -1, r, DECK);
        d.band(0, 2, 9, 5, CLEAN_CASING);
        d.band(0, 9, 9, 5, DYSON_CASING);
        d.band(1, 2, 5, 3, CLEAN_CASING);
        d.band(1, 5, 5, 3, BEAM);
        for (int s : new int[]{-1, 1}) {
            d.put(s, 0, -ELEVATOR_DEPTH, OUTLET);
            d.put(2*s, 0, -ELEVATOR_DEPTH, GAS_OUT);
            d.put(3*s, 0, -ELEVATOR_DEPTH, POWER_PORT);
            d.put(s, -1, -ELEVATOR_DEPTH, BUS);
        }
        d.put(0, -1, -ELEVATOR_DEPTH, GENERATOR);

        // Four swept outriggers. Each return blade grows outwards again, clear of the windows.
        for (int y = 1; y <= 16; y++) {
            int r = 9 - (y-1)/3;
            d.radial(2, y, r, CLEAN_CASING);
            d.radial(3, y, r, CLEAN_CASING);
            d.radial(2, y, r-1, DYSON_CASING);
            d.radial(3, y, r-1, BEAM);
            if (r > 5) d.radial(2, y, r-2, GLASS);
            if (y >= 6 && y <= 11) {
                int tip = 7 + (y-5)/3;
                for (int n = r; n <= tip; n++) d.radial(4, y, n, n == tip ? CLEAN_CASING : BEAM);
                d.radial(3, y, tip, y == 11 ? GUIDE : CLEAN_CASING);
            }
        }
        for (int y = 1; y <= 32; y++) {
            d.radial(2, y, 2, BEAM);
            for (int x = -1; x <= 1; x++) d.radial(x, y, 2, GLASS);
            if (y == 8 || y == 14 || y == 20 || y == 26) {
                for (int x = -2; x <= 2; x++) d.radial(x, y, 3, CLEAN_CASING);
                d.radial(3, y, 3, GUIDE);
            }
        }
        // Four paired diagonal trusses reach the hollow dock from below. Two elbows per
        // step give every upright a face contact, without crossing the traffic aperture.
        for (int r = 2; r <= 5; r++) {
            int y = 27 + r;
            d.radial(r, y, r, BEAM);
            d.radial(r, y, r+1, CLEAN_CASING);
            d.radial(-r, y, r+1, DYSON_CASING);
            d.radial(r+1, y, r+1, BEAM);
        }
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) {
            int r = Math.max(Math.abs(x), Math.abs(z)), diagonal = Math.abs(x) + Math.abs(z);
            if (r < 6 || diagonal > 13) continue;
            if (r <= 7) d.put(x, 33, z, BEAM);
            // Recess the inner landing strip by one block. The gold dial must be able
            // to sweep a full 360 degrees at y=35.5 without clipping a raised tile.
            boolean recessed = x*x + z*z < 55;
            d.put(x, 34, z, recessed ? CLEAN_CASING : DYSON_CASING);
            if (!recessed) d.put(x, 35, z, CLEAN_CASING);
        }
        for (int s : new int[]{-1, 1}) {
            d.radial(s*4, 36, 9, CLEAN_CASING);
            d.radial(s*4, 37, 9, GUIDE);
        }
        d.voidBox(1, -1, 37);
        d.voidBox(5, 33, 37);
        return d.finish("space_elevator");
    }

    static MultiblockBlueprint ring() {
        var d = new Drawing(RING_DEPTH);
        // A narrow faceted plinth. Keep the central floor open along the polar axis.
        for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++) {
            int r = Math.max(Math.abs(x), Math.abs(z)), diagonal = Math.abs(x) + Math.abs(z);
            if (r < 8 || diagonal > 17) continue;
            d.put(x, -1, z, DYSON_CASING);
            d.put(x, 0, z, r == 8 || r == 11 || diagonal == 17 ? CLEAN_CASING : BEAM);
        }
        for (int x = -1; x <= 1; x++) for (int r = 8; r <= 10; r++) d.radial(x, -1, r, DECK);
        // Single-course transparent tension bands join the four open meridians.
        for (int y : new int[]{4, 16}) {
            int r = y == 4 ? 10 : 9;
            d.band(y, r, r, 6, GLASS);
            for (int x = -3; x <= 3; x++) d.radial(x, y, r, CLEAN_CASING);
        }
        for (int y = 1; y <= 19; y++) {
            int r = y <= 2 ? 9 : y <= 6 ? 10 : y <= 13 ? 11 : y <= 15 ? 10 : 25-y;
            for (int x = -1; x <= 1; x++) {
                d.radial(x, y, r, x == 0 ? DYSON_CASING : CLEAN_CASING);
                if (r > 6) d.radial(x, y, r-1, x == 0 ? BEAM : CLEAN_CASING);
            }
        }
        d.radial(0, 19, 6, GUIDE);
        for (int y = RING_Y - 1; y <= RING_Y + 1; y++) {
            d.radial(0, y, 9, BEAM);
            d.radial(0, y, 8, y == RING_Y ? OPTICS : GUIDE);
        }
        for (int s : new int[]{-1,1}) {
            d.radial(s, RING_Y, 9, DYSON_CASING);
            d.radial(s, RING_Y, 8, CLAMP);
            d.put(s, 0, -RING_DEPTH, s < 0 ? INLET : OUTLET);
            d.put(2*s, 0, -RING_DEPTH, POWER_PORT);
        }
        d.voidBox(5, 2, 18);
        return d.finish("singularity_ring");
    }
}
