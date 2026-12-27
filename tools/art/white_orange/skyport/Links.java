package plan.sencly;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Two short truss spans and the perimeter of the original chamfered deck. */
final class Links {
    private Links() {}

    private static final Block FRAME = Blocks.POLISHED_DEEPSLATE, STEEL = Blocks.POLISHED_ANDESITE;
    private static final Block WHITE = Blocks.SMOOTH_QUARTZ, ORANGE = Blocks.ORANGE_CONCRETE;
    private static final Block GLASS = Blocks.LIGHT_BLUE_STAINED_GLASS, LIGHT = Blocks.SEA_LANTERN;

    static int build(ServerLevel w) {
        var plan = new LinkedHashMap<BlockPos, Block>();
        perimeter(plan);
        span(plan, false);
        span(plan, true);
        for (var pos : plan.keySet()) {
            if (!w.getBlockState(pos).isAir()) throw new IllegalStateException("Skyport link obstructed at " + pos);
        }
        for (var part : plan.entrySet()) {
            if (!w.setBlock(part.getKey(), part.getValue().defaultBlockState(), 18))
                throw new IllegalStateException("Skyport link placement failed at " + part.getKey());
        }
        return plan.size();
    }

    private static void put(Map<BlockPos, Block> plan, BlockPos pos, Block block) {
        if (plan.putIfAbsent(pos, block) != null) throw new IllegalStateException("Duplicate skyport link at " + pos);
    }

    // The shade runs along the rail, keeping the full centre lane and both thresholds clear.
    private static void lamp(Map<BlockPos, Block> plan, BlockPos foot, boolean alongX) {
        put(plan, foot, ORANGE);
        put(plan, foot.above(), Blocks.POLISHED_BLACKSTONE_WALL);
        put(plan, foot.above(2), Blocks.POLISHED_BLACKSTONE_WALL);
        put(plan, foot.above(3), LIGHT);
        for (int i = -1; i <= 1; i++)
            put(plan, foot.offset(alongX ? i : 0, 4, alongX ? 0 : i), Blocks.SMOOTH_QUARTZ_SLAB);
    }

    private static void perimeter(Map<BlockPos, Block> plan) {
        for (int x = -37; x <= 35; x++) for (int z = -28; z <= 34; z++) {
            int dx = Math.min(x + 37, 35 - x), dz = Math.min(z + 28, 34 - z);
            if (Math.min(Math.min(dx, dz), dx + dz - 4) != 0) continue;
            if (z == 34 && Math.abs(x + 2) <= 4 || x == 35 && Math.abs(z + 12) <= 4) continue;
            var foot = new BlockPos(x, 169, z);
            int u = Math.abs(x + 1), v = Math.abs(z - 3);
            if (z == -28 && Math.abs(x + 2) <= 4) {
                put(plan, foot, GLASS);
            } else if (dx + dz == 4) {
                put(plan, foot, dx == 2 ? ORANGE : WHITE);
                if (dx == 2) {
                    put(plan, foot.above(), LIGHT);
                    put(plan, foot.above(2), Blocks.SMOOTH_QUARTZ_SLAB);
                }
            } else if (dz == 0 ? u == 29 || z == 34 && u == 10 : v == 22 || v == 0) {
                lamp(plan, foot, dz == 0);
            } else if (dz == 0 ? Math.abs(u - 19) <= 1 : Math.abs(z - 14) <= 1) {
                put(plan, foot, WHITE);
                put(plan, foot.above(), Blocks.MOSS_BLOCK);
            } else {
                boolean jamb = z == 34 && Math.abs(x + 2) == 5 || x == 35 && Math.abs(z + 12) == 5;
                put(plan, foot, jamb ? ORANGE : (dz == 0 ? u : v) % 8 == 0 ? WHITE : GLASS);
            }
        }
    }

    private static void span(Map<BlockPos, Block> plan, boolean east) {
        for (int along = 0; along < 7; along++) for (int across = -4; across <= 4; across++) {
            var floor = east ? new BlockPos(36 + along, 168, -12 + across)
                             : new BlockPos(-2 + across, 168, 35 + along);
            int side = Math.abs(across), end = Math.abs(along - 3);
            put(plan, floor, paving(along, side));
            if (side == 4) {
                if (end == 0) lamp(plan, floor.above(), east);
                else put(plan, floor.above(), end == 3 ? WHITE : GLASS);
            }
            for (int depth = 1; depth <= 5; depth++) {
                var beam = truss(side, end, depth);
                if (beam != null) put(plan, floor.below(depth), beam);
            }
        }
    }

    private static Block paving(int along, int side) {
        if (side == 4) return ORANGE;
        if (side == 3) return WHITE;
        if (side == 0 && along % 4 == 2) return Blocks.WAXED_CUT_COPPER;
        if (along + side == 4) return Blocks.LIGHT_GRAY_CONCRETE;
        return side == 2 ? STEEL : Blocks.GRAY_CONCRETE;
    }

    private static Block truss(int side, int end, int depth) {
        // A pair of sloping white braces meet the lower chords, leaving open triangular bays.
        if (side == 4) {
            if (depth == 1 || depth == 5) return end == 0 ? ORANGE : FRAME;
            if (end == 3) return STEEL;
            if (depth + end == 4 || depth + end == 5) return WHITE;
            return null;
        }
        if (depth == 1) return side == 3 || end == 0 || end == 3 ? FRAME : STEEL;
        if (depth == 5) {
            if (end == 0) return side == 0 ? LIGHT : STEEL;
            return side == 3 ? FRAME : null;
        }
        if (end == 3) return depth == 3 ? STEEL : FRAME;
        if (side == 0 && (depth == 2 || end == 0)) return depth == 3 ? Blocks.WAXED_CUT_COPPER : FRAME;
        return null;
    }
}
