package plan.sencly;

import java.util.*;

/**
 * Pure-Java path builder for two-point drag-laying of conveyor belts (2D L-route with corner flip)
 * and cables/pipes (3D L-route + vertical riser). Zero Minecraft dependencies for offline testing.
 *
 * Facing2D follows Direction.get2DDataValue(): 0=SOUTH(+Z), 1=WEST(-X), 2=NORTH(-Z), 3=EAST(+X).
 */
public final class LinePath {
    public static final int MAX_LENGTH = 32;
    public static final int MAX_UPGRADE = 64;

    public static final int SOUTH = 0, WEST = 1, NORTH = 2, EAST = 3;

    public record Step(int x, int y, int z, int facing2D) {}

    private LinePath() {}

    public static int facingFor(int dx, int dz, int fallback) {
        if (dx == 0 && dz == 0) return Math.floorMod(fallback, 4);
        if (Math.abs(dx) >= Math.abs(dz)) return dx > 0 ? EAST : WEST;
        return dz > 0 ? SOUTH : NORTH;
    }

    /**
     * Builds a continuous L-shaped belt route on plane {@code y = sy} from (sx, sy, sz) to (ex, sy, ez).
     * Returns empty list if the route exceeds {@link #MAX_LENGTH}.
     */
    public static List<Step> beltRoute(int sx, int sy, int sz, int ex, int ez, int initialFacing2D, boolean flipCorner) {
        int dx = ex - sx;
        int dz = ez - sz;
        int total = Math.abs(dx) + Math.abs(dz) + 1;
        if (total > MAX_LENGTH) return List.of();
        int fallback = Math.floorMod(initialFacing2D, 4);
        if (dx == 0 && dz == 0) return List.of(new Step(sx, sy, sz, fallback));

        var out = new ArrayList<Step>(total);
        if (dx == 0) {
            int stepZ = Integer.signum(dz);
            int dir = stepZ > 0 ? SOUTH : NORTH;
            for (int z = sz; z != ez + stepZ; z += stepZ) out.add(new Step(sx, sy, z, dir));
            return List.copyOf(out);
        }
        if (dz == 0) {
            int stepX = Integer.signum(dx);
            int dir = stepX > 0 ? EAST : WEST;
            for (int x = sx; x != ex + stepX; x += stepX) out.add(new Step(x, sy, sz, dir));
            return List.copyOf(out);
        }

        boolean xFirst = (fallback == EAST || fallback == WEST);
        if (flipCorner) xFirst = !xFirst;

        int stepX = Integer.signum(dx), dirX = stepX > 0 ? EAST : WEST;
        int stepZ = Integer.signum(dz), dirZ = stepZ > 0 ? SOUTH : NORTH;

        if (xFirst) {
            // Walk X from sx up to (ex - stepX) facing dirX, then corner (ex, sz) and Z leg facing dirZ
            for (int x = sx; x != ex; x += stepX) out.add(new Step(x, sy, sz, dirX));
            for (int z = sz; z != ez + stepZ; z += stepZ) out.add(new Step(ex, sy, z, dirZ));
        } else {
            // Walk Z from sz up to (ez - stepZ) facing dirZ, then corner (sx, ez) and X leg facing dirX
            for (int z = sz; z != ez; z += stepZ) out.add(new Step(sx, sy, z, dirZ));
            for (int x = sx; x != ex + stepX; x += stepX) out.add(new Step(x, sy, ez, dirX));
        }
        return List.copyOf(out);
    }

    /**
     * Builds a continuous 3D Manhattan route for cables and pipes from (sx, sy, sz) to (ex, ey, ez).
     * {@code flipCorner} swaps X-first vs Z-first horizontal legs; vertical riser runs at the end.
     * Returns empty list if the route exceeds {@link #MAX_LENGTH}.
     */
    public static List<Step> conduitRoute(int sx, int sy, int sz, int ex, int ey, int ez, boolean flipCorner) {
        int dx = ex - sx, dy = ey - sy, dz = ez - sz;
        int total = Math.abs(dx) + Math.abs(dy) + Math.abs(dz) + 1;
        if (total > MAX_LENGTH) return List.of();
        var out = new ArrayList<Step>(total);
        int cx = sx, cy = sy, cz = sz;
        out.add(new Step(cx, cy, cz, -1));

        int stepX = Integer.signum(dx), stepY = Integer.signum(dy), stepZ = Integer.signum(dz);
        if (!flipCorner) {
            while (cx != ex) { cx += stepX; out.add(new Step(cx, cy, cz, -1)); }
            while (cz != ez) { cz += stepZ; out.add(new Step(cx, cy, cz, -1)); }
        } else {
            while (cz != ez) { cz += stepZ; out.add(new Step(cx, cy, cz, -1)); }
            while (cx != ex) { cx += stepX; out.add(new Step(cx, cy, cz, -1)); }
        }
        while (cy != ey) { cy += stepY; out.add(new Step(cx, cy, cz, -1)); }
        return List.copyOf(out);
    }
}
