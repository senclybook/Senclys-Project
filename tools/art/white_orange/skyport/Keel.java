package plan.sencly;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Underside of the exhibition deck. Invoked once by the map builder on the server thread. */
final class Keel {
    private Keel() {}

    private static final Block FRAME = Blocks.POLISHED_DEEPSLATE, PANEL = Blocks.DEEPSLATE_TILES;
    private static final Block RECESS = Blocks.BLACK_CONCRETE, STEEL = Blocks.POLISHED_ANDESITE;
    private static final Block PORCELAIN = Blocks.SMOOTH_QUARTZ, PAINT = Blocks.ORANGE_CONCRETE;
    private static final Block VENT = Blocks.CYAN_CONCRETE, LIGHT = Blocks.SEA_LANTERN;

    static int build(ServerLevel w) {
        record Part(BlockPos at, Block block) {}
        var plan = new ArrayList<Part>();
        // Check the whole drawing before making the first change. The iterator reuses its position.
        for (var p : BlockPos.betweenClosed(new BlockPos(-38, 153, -29), new BlockPos(36, 166, 35))) {
            Block material = at(p.getX(), p.getY(), p.getZ());
            if (material == null) continue;
            if (!w.getBlockState(p).isAir()) throw new IllegalStateException("Skyport keel obstructed at " + p);
            plan.add(new Part(p.immutable(), material));
        }
        for (var part : plan) {
            if (!w.setBlock(part.at(), part.block().defaultBlockState(), 18))
                throw new IllegalStateException("Skyport keel placement failed at " + part.at());
        }
        return plan.size();
    }

    private static Block at(int x, int y, int z) {
        if (z == 35 && x >= -6 && x <= 2) return null;
        if (x == 36 && z >= -17 && z <= -7) return null;
        // Fold the deck about (-1, 3). The four-block corner cuts meet the existing y=167 rim.
        int u = Math.abs(x + 1), v = Math.abs(z - 3);
        int inset = Math.min(Math.min(36 - u, 31 - v), 63 - u - v);
        if (y >= 162) return hull(u, y, v, inset);
        if (inset < 3) return null;
        if (u <= 6) return spine(u, y, v);

        int dx = Math.abs(u - 25), dz = Math.abs(v - 20);
        // Octagonal sockets at x=-26/24, z=-17/23. Keep the beams out of the exhausts.
        int radius = Math.max(dx, dz), ring = Math.max(3 * radius, 2 * (dx + dz));
        if (ring <= 24) return drive(radius, Math.min(dx, dz), ring, y);
        return ribs(u, y, v);
    }

    private static Block hull(int u, int y, int v, int inset) {
        if (inset < 0) {
            if (inset != -1 || y < 164) return null;
            boolean side = u == 37 && (v <= 2 || Math.abs(v - 24) <= 1);
            boolean end = v == 32 && (Math.abs(u - 25) <= 2 || Math.abs(u - 12) <= 1);
            boolean corner = u >= 33 && u <= 36 && v >= 28 && v <= 31;
            if (!side && !end && !corner) return null;
            return y == 166 ? FRAME : y == 165 ? PAINT : STEEL;
        }
        int run = 36 - u < 31 - v ? v : u;
        boolean seam = run % 10 <= 1;
        if (inset == 0 && y >= 164) {
            if (u >= 32 && v >= 27) return y == 166 ? STEEL : PORCELAIN;
            if (y == 166) return FRAME;
            if (y == 165 && run == 8) return LIGHT;
            if (seam) return STEEL;
            return y == 165 ? PORCELAIN : RECESS;
        }
        // Each step shares a full row with the preceding one, closing the hollow skirt.
        if (inset >= 1 && inset <= 2 && y >= 163 && y <= 164)
            return y == 164 ? FRAME : seam ? STEEL : PORCELAIN;
        if (inset >= 3 && inset <= 4 && y <= 163) return y == 163 ? STEEL : FRAME;
        if (inset >= 5 && y == 162) return u % 9 == 0 || v % 10 == 0 ? FRAME : PANEL;
        return null;
    }

    private static Block spine(int u, int y, int v) {
        // The center rail rises toward both ends, with two pairs of orange retaining bands.
        int floor = 154 + Math.max(0, (v - 10) / 3) + Math.max(0, (u - 1) / 2);
        int h = y - floor;
        if (h < 0 || (h >= 2 && u != 6)) return null;
        if (u <= 1) return h == 0 && u == 0 && (v == 0 || v == 12) ? LIGHT : FRAME;
        if (u <= 3) return STEEL;
        if (v == 5 || v == 6 || v == 19 || v == 20) return h <= 1 ? PAINT : FRAME;
        return h <= 1 ? PORCELAIN : PANEL;
    }

    private static Block ribs(int u, int y, int v) {
        int offset = Math.min(v, Math.abs(v - 20));
        if (offset <= 2) {
            int floor = 156 + (u - 7) / 5 + (v > 10 ? 1 : 0) + (offset == 2 ? 1 : 0);
            boolean tie = u % 6 == 1;
            if (y >= floor && (offset == 2 || y <= floor + 1 || tie)) {
                if (y == floor) return offset < 2 ? FRAME : PORCELAIN;
                return tie ? PAINT : STEEL;
            }
        }
        if (Math.abs(u - 25) <= 1 && y >= 159) return y == 159 ? FRAME : y == 161 ? STEEL : PORCELAIN;
        if (u < 20 && Math.abs(2 * (v - 7) - (u - 7)) <= 2 && y >= 159) return y == 159 ? STEEL : FRAME;
        return null;
    }

    private static Block drive(int r, int side, int ring, int y) {
        if (y == 161) return ring > 18 ? (side <= 1 ? STEEL : FRAME) : null;
        if (y >= 158) {
            if (r == 8 && side <= 1) return y == 159 && side == 0 ? PAINT : FRAME;
            if (ring <= 15 || ring > 21) return null;
            if (y == 158) return side <= 1 ? STEEL : FRAME;
            return side == 0 ? FRAME : side == 2 ? PAINT : PORCELAIN;
        }
        if (y == 157) return ring > 12 && ring <= 18 ? (side <= 2 ? PAINT : STEEL) : null;
        // Four small inspection windows and a recessed diffuser above the open lower lip.
        if (r == 6 && side <= 1 && y >= 154) {
            if (y == 155) return side == 0 ? LIGHT : VENT;
            return FRAME;
        }
        if (ring > 15) return null;
        if (y == 156 && ring <= 9) {
            if (r == 1 && side == 1) return LIGHT;
            return r == 2 ? VENT : RECESS;
        }
        if (ring <= (y == 153 ? 12 : 9)) return null;
        if (y == 154) return side == 0 ? VENT : RECESS;
        return y == 153 ? STEEL : FRAME;
    }
}
