package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Offline unit tests for {@link BeltDragTool#planPath} (straight lines, L-bends, continuous facing handoff,
 * auto-bridge elevation up/down, range clamping, obstructed fallback) and {@link BlueprintData#mirror}
 * (X/Z coordinate symmetry, horizontal facing flip, PrioritySplitter side swap, double-mirror identity,
 * and composition with 90-degree rotations).
 */
public final class SmartBeltAndBlueprintTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    private static void verifyContinuousFlow(List<BeltDragTool.BeltStep> path, BlockPos expectedStart, BlockPos expectedEnd) {
        check(!path.isEmpty(), "path must not be empty");
        check(path.getFirst().pos().getX() == expectedStart.getX()
            && path.getFirst().pos().getZ() == expectedStart.getZ(), "start XZ matches");
        check(path.getLast().pos().getX() == expectedEnd.getX()
            && path.getLast().pos().getZ() == expectedEnd.getZ(), "end XZ matches");
        var seenXZ = new HashSet<String>();
        for (int i = 0; i < path.size(); i++) {
            var s = path.get(i);
            check(s.facing().getAxis().isHorizontal(), "facing must be horizontal");
            check(seenXZ.add(s.pos().getX() + "," + s.pos().getZ()), "no duplicate XZ column");
            if (i + 1 < path.size()) {
                var n = path.get(i + 1);
                int dx = n.pos().getX() - s.pos().getX();
                int dz = n.pos().getZ() - s.pos().getZ();
                check(Math.abs(dx) + Math.abs(dz) == 1, "adjacent XZ step at " + i);
                Direction expectedDir = dx == 1 ? Direction.EAST
                    : dx == -1 ? Direction.WEST
                    : dz == 1 ? Direction.SOUTH : Direction.NORTH;
                check(s.facing() == expectedDir, "step " + i + " facing " + s.facing() + " != " + expectedDir);
            }
        }
        if (path.size() >= 2) {
            check(path.getLast().facing() == path.get(path.size() - 2).facing(),
                "last belt must inherit incoming leg facing");
        }
    }

    private static void testBeltStraightLinesAndSingleCell() {
        BlockPos o = new BlockPos(10, 64, 20);
        // Single cell inherits fallback facing
        var singleDefault = BeltDragTool.planPath(o, o, true, true, p -> false, p -> true);
        check(singleDefault.size() == 1 && singleDefault.getFirst().pos().equals(o)
            && !singleDefault.getFirst().elevated() && !singleDefault.getFirst().blocked()
            && singleDefault.getFirst().facing().getAxis().isHorizontal(), "single default cell");
        for (Direction d : Direction.Plane.HORIZONTAL) {
            var single = BeltDragTool.planPath(o, o, true, true, p -> false, p -> true, d);
            check(single.size() == 1 && single.getFirst().facing() == d, "single fallback " + d);
        }

        // All 4 cardinal straight lines
        Direction[] dirs = {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH};
        for (Direction d : dirs) {
            BlockPos end = o.relative(d, 7);
            var path = BeltDragTool.planPath(o, end, true, true, p -> false, p -> true);
            check(path.size() == 8, "straight length for " + d);
            verifyContinuousFlow(path, o, end);
            for (var s : path) {
                check(s.facing() == d && s.pos().getY() == 64 && !s.elevated() && !s.blocked(),
                    "straight step check for " + d);
            }
        }
    }

    private static void testBeltLBendsAndCornerHandoff() {
        BlockPos start = new BlockPos(5, 70, -3);
        int[][] deltas = {{6, 4}, {-6, 4}, {6, -4}, {-6, -4}};
        for (int[] delta : deltas) {
            BlockPos end = start.offset(delta[0], 0, delta[1]);
            var xPath = BeltDragTool.planPath(start, end, true, true, p -> false, p -> true);
            var zPath = BeltDragTool.planPath(start, end, false, true, p -> false, p -> true);
            int expectedLen = Math.abs(delta[0]) + Math.abs(delta[1]) + 1;
            check(xPath.size() == expectedLen && zPath.size() == expectedLen, "L-bend length");
            verifyContinuousFlow(xPath, start, end);
            verifyContinuousFlow(zPath, start, end);
            check(!xPath.equals(zPath), "xFirst vs zFirst must choose distinct elbows");

            // Verify exact elbow coordinates and facing handoff at the corner
            int xCornerIdx = Math.abs(delta[0]);
            var xCorner = xPath.get(xCornerIdx);
            check(xCorner.pos().equals(new BlockPos(end.getX(), start.getY(), start.getZ())), "xFirst corner pos");
            Direction dirX = delta[0] > 0 ? Direction.EAST : Direction.WEST;
            Direction dirZ = delta[1] > 0 ? Direction.SOUTH : Direction.NORTH;
            check(xPath.get(xCornerIdx - 1).facing() == dirX, "pre-corner faces into corner (xFirst)");
            check(xCorner.facing() == dirZ, "corner turns to Z leg (xFirst)");
            check(xPath.getLast().facing() == dirZ, "final tile inherits Z leg (xFirst)");

            int zCornerIdx = Math.abs(delta[1]);
            var zCorner = zPath.get(zCornerIdx);
            check(zCorner.pos().equals(new BlockPos(start.getX(), start.getY(), end.getZ())), "zFirst corner pos");
            check(zPath.get(zCornerIdx - 1).facing() == dirZ, "pre-corner faces into corner (zFirst)");
            check(zCorner.facing() == dirX, "corner turns to X leg (zFirst)");
            check(zPath.getLast().facing() == dirX, "final tile inherits X leg (zFirst)");
        }
    }

    private static void testBeltAutoBridgeAndFallbacks() {
        BlockPos start = new BlockPos(0, 64, 0);
        BlockPos end = new BlockPos(6, 64, 0);
        Set<BlockPos> obstacles = Set.of(new BlockPos(2, 64, 0), new BlockPos(3, 64, 0));

        // Auto-bridge enabled: interior span at x=2,3 hops up to y=65 then steps back down at x=4
        var bridged = BeltDragTool.planPath(start, end, true, true, obstacles::contains, p -> !obstacles.contains(p));
        check(bridged.size() == 7, "bridged path length");
        verifyContinuousFlow(bridged, start, end);
        for (int i = 0; i < bridged.size(); i++) {
            var s = bridged.get(i);
            boolean shouldElevate = (i == 2 || i == 3);
            check(s.elevated() == shouldElevate, "step " + i + " elevation mismatch");
            check(!s.blocked(), "step " + i + " should not be blocked");
            check(s.pos().getY() == (shouldElevate ? 65 : 64), "step " + i + " Y level mismatch");
            check(s.facing() == Direction.EAST, "step " + i + " facing preserved");
        }

        // Auto-bridge disabled: obstacle cells stay at y=64 and are marked blocked
        var noBridge = BeltDragTool.planPath(start, end, true, false, obstacles::contains, p -> !obstacles.contains(p));
        check(noBridge.size() == 7, "noBridge path length");
        for (int i = 0; i < noBridge.size(); i++) {
            var s = noBridge.get(i);
            boolean expectBlocked = (i == 2 || i == 3);
            check(!s.elevated() && s.pos().getY() == 64, "noBridge stays flat");
            check(s.blocked() == expectBlocked, "noBridge blocked status at " + i);
        }

        // Ceiling / 2-high wall above obstacle: cannot elevate -> falls back to blocked at baseY
        Set<BlockPos> wall = Set.of(new BlockPos(3, 64, 0), new BlockPos(3, 65, 0));
        var walled = BeltDragTool.planPath(start, end, true, true, wall::contains, p -> !wall.contains(p));
        check(!walled.get(3).elevated() && walled.get(3).blocked() && walled.get(3).pos().equals(new BlockPos(3, 64, 0)),
            "2-high wall must fall back to blocked at baseY");
        check(!walled.get(2).blocked() && !walled.get(4).blocked(), "neighbors of wall remain clear");

        // Endpoint occupied: endpoints never auto-elevate, marked blocked
        Set<BlockPos> endpointOcc = Set.of(start, end);
        var ep = BeltDragTool.planPath(start, end, true, true, endpointOcc::contains, p -> !endpointOcc.contains(p));
        check(ep.getFirst().blocked() && !ep.getFirst().elevated() && ep.getFirst().pos().equals(start), "start blocked");
        check(ep.getLast().blocked() && !ep.getLast().elevated() && ep.getLast().pos().equals(end), "end blocked");

        // Corner obstacle in L-bend elevates cleanly and keeps corner facing
        BlockPos lStart = new BlockPos(0, 64, 0);
        BlockPos lEnd = new BlockPos(3, 64, 3);
        BlockPos elbow = new BlockPos(3, 64, 0);
        var lBridge = BeltDragTool.planPath(lStart, lEnd, true, true, elbow::equals, p -> !elbow.equals(p));
        check(lBridge.get(3).elevated() && !lBridge.get(3).blocked()
            && lBridge.get(3).pos().equals(new BlockPos(3, 65, 0))
            && lBridge.get(3).facing() == Direction.SOUTH, "corner auto-bridge elevates cleanly");
        check(!lBridge.get(4).elevated() && lBridge.get(4).pos().equals(new BlockPos(3, 64, 1)),
            "post-corner steps back down");
    }

    private static void testBeltRangeClamping() {
        BlockPos origin = new BlockPos(0, 64, 0);

        // Straight +X clamped to exact 48 Manhattan span (49 steps)
        var east = BeltDragTool.planPath(origin, new BlockPos(120, 64, 0), true, true, p -> false, p -> true);
        check(east.size() == BeltDragTool.MAX_SPAN + 1, "straight clamp size");
        check(east.getLast().pos().equals(new BlockPos(48, 64, 0)), "straight clamp endpoint");

        // Straight -Z clamped to exact -48
        var north = BeltDragTool.planPath(origin, new BlockPos(0, 64, -95), true, true, p -> false, p -> true);
        check(north.size() == BeltDragTool.MAX_SPAN + 1 && north.getLast().pos().equals(new BlockPos(0, 64, -48)),
            "negative Z clamp");

        // Symmetric diagonal ray (100, 100) clamps cleanly along ray to (24, 24)
        var diag = BeltDragTool.planPath(origin, new BlockPos(100, 64, 100), true, true, p -> false, p -> true);
        check(diag.getLast().pos().equals(new BlockPos(24, 64, 24)), "symmetric diagonal ray clamp");
        check(diag.size() == BeltDragTool.MAX_SPAN + 1, "diagonal clamped size");

        // Asymmetric diagonal ray (120, 40) -> 3:1 ratio -> (36, 12)
        var asym = BeltDragTool.planPath(origin, new BlockPos(120, 64, 40), false, true, p -> false, p -> true);
        check(asym.getLast().pos().equals(new BlockPos(36, 64, 12)), "asymmetric ray clamp");

        // Rounding stress across arbitrary far points: Manhattan span NEVER exceeds MAX_SPAN
        int[][] farTargets = {{49, 49}, {-51, 50}, {35, -35}, {1, 98}, {-99, -2}, {73, 41}};
        for (int[] t : farTargets) {
            var clamped = BeltDragTool.planPath(origin, new BlockPos(t[0], 64, t[1]), true, true, p -> false, p -> true);
            BlockPos last = clamped.getLast().pos();
            int span = Math.abs(last.getX()) + Math.abs(last.getZ());
            check(span <= BeltDragTool.MAX_SPAN && span >= BeltDragTool.MAX_SPAN - 1,
                "clamped span out of expected range for " + Arrays.toString(t) + ": " + span);
            verifyContinuousFlow(clamped, origin, last);
        }
    }

    private static void testBlueprintMirroringAndRotationComposition() {
        var cells = List.of(
            new BlueprintData.Cell(0, 0, 0, "sencly:belt", 3, true, "", 0, 0),                                   // EAST
            new BlueprintData.Cell(1, 0, 0, "sencly:belt", 1, false, "", 0, 0),                                  // WEST
            new BlueprintData.Cell(2, 0, 0, "sencly:belt", 0, false, "", 0, 0),                                  // SOUTH
            new BlueprintData.Cell(3, 0, 1, "sencly:belt", 2, false, "", 0, 0),                                  // NORTH
            new BlueprintData.Cell(1, 0, 2, "sencly:priority_splitter", 3, false, "minecraft:iron_ingot", 2, 4), // EAST, out=RIGHT(2), in=LEFT(4)
            new BlueprintData.Cell(2, 0, 2, "sencly:priority_splitter", 0, false, "", 1, 3),                     // SOUTH, out=FRONT(1), in=BACK(3)
            new BlueprintData.Cell(0, 1, 1, "sencly:mute_button", BlueprintData.UP, false, "", 0, 0),            // UP mount
            new BlueprintData.Cell(3, 1, 2, "sencly:power_cable", -1, false, "", 0, 0)                           // faceless
        );
        var bp = new BlueprintData(4, 2, 3, cells);

        // 1. mirror(0) is exact identity
        check(bp.mirror(BlueprintData.MIRROR_NONE).cells.equals(bp.cells), "mirror(0) identity");

        // 2. X-mirror: dx -> sizeX - 1 - dx, EAST(3)<->WEST(1), NORTH(2)/SOUTH(0)/UP/faceless unchanged, splitter 2<->4
        var mx = bp.mirror(BlueprintData.MIRROR_X);
        check(mx.sizeX == bp.sizeX && mx.sizeY == bp.sizeY && mx.sizeZ == bp.sizeZ, "mirror X dims preserved");
        check(mx.bill().equals(bp.bill()), "mirror X bill preserved");
        check(mx.cells.get(0).dx() == 3 && mx.cells.get(0).dz() == 0 && mx.cells.get(0).facing2D() == 1, "X mirror EAST->WEST");
        check(mx.cells.get(1).dx() == 2 && mx.cells.get(1).facing2D() == 3, "X mirror WEST->EAST");
        check(mx.cells.get(2).dx() == 1 && mx.cells.get(2).facing2D() == 0, "X mirror SOUTH unchanged");
        check(mx.cells.get(3).dx() == 0 && mx.cells.get(3).facing2D() == 2, "X mirror NORTH unchanged");
        check(mx.cells.get(4).dx() == 2 && mx.cells.get(4).dz() == 2 && mx.cells.get(4).facing2D() == 1
            && mx.cells.get(4).priorityOut() == 4 && mx.cells.get(4).priorityIn() == 2, "X mirror splitter RIGHT<->LEFT");
        check(mx.cells.get(5).priorityOut() == 1 && mx.cells.get(5).priorityIn() == 3, "X mirror splitter FRONT/BACK unchanged");
        check(mx.cells.get(6).facing2D() == BlueprintData.UP && mx.cells.get(7).facing2D() == -1, "X mirror vertical/faceless unchanged");

        // 3. Z-mirror: dz -> sizeZ - 1 - dz, NORTH(2)<->SOUTH(0), EAST(3)/WEST(1)/UP/faceless unchanged, splitter 2<->4
        var mz = bp.mirror(BlueprintData.MIRROR_Z);
        check(mz.sizeX == bp.sizeX && mz.sizeY == bp.sizeY && mz.sizeZ == bp.sizeZ, "mirror Z dims preserved");
        check(mz.bill().equals(bp.bill()), "mirror Z bill preserved");
        check(mz.cells.get(0).dx() == 0 && mz.cells.get(0).dz() == 2 && mz.cells.get(0).facing2D() == 3, "Z mirror EAST unchanged");
        check(mz.cells.get(1).dz() == 2 && mz.cells.get(1).facing2D() == 1, "Z mirror WEST unchanged");
        check(mz.cells.get(2).dz() == 2 && mz.cells.get(2).facing2D() == 2, "Z mirror SOUTH->NORTH");
        check(mz.cells.get(3).dz() == 1 && mz.cells.get(3).facing2D() == 0, "Z mirror NORTH->SOUTH");
        check(mz.cells.get(4).dz() == 0 && mz.cells.get(4).facing2D() == 3
            && mz.cells.get(4).priorityOut() == 4 && mz.cells.get(4).priorityIn() == 2, "Z mirror splitter RIGHT<->LEFT");
        check(mz.cells.get(5).priorityOut() == 1 && mz.cells.get(5).priorityIn() == 3, "Z mirror splitter FRONT/BACK unchanged");

        // 4. Double-mirror exact identity
        check(mx.mirror(BlueprintData.MIRROR_X).cells.equals(bp.cells), "mirror(1).mirror(1) == original");
        check(mz.mirror(BlueprintData.MIRROR_Z).cells.equals(bp.cells), "mirror(2).mirror(2) == original");

        // 5. Dihedral group identities with rotation(1..3)
        // Mirror X followed by Mirror Z equals 180-degree rotation (chirality flips twice -> original!)
        check(bp.mirror(1).mirror(2).cells.equals(bp.rotated(2).cells), "mirror(1).mirror(2) == rotated(2)");
        check(bp.mirror(2).mirror(1).cells.equals(bp.rotated(2).cells), "mirror(2).mirror(1) == rotated(2)");
        // R1 then Mx == Mz then R1
        check(bp.rotated(1).mirror(1).cells.equals(bp.mirror(2).rotated(1).cells), "R1 o Mx == Mz o R1");
        check(bp.rotated(1).mirror(2).cells.equals(bp.mirror(1).rotated(1).cells), "R1 o Mz == Mx o R1");

        // 6. All 12 (rotation, mirror) combinations stay strictly in bounds, preserve bill, and invert cleanly
        for (int r = 0; r < 4; r++) {
            for (int m = 0; m < 3; m++) {
                var t = bp.transformed(r, m);
                check(t.cells.size() == bp.cells.size(), "transformed(" + r + "," + m + ") count");
                check(t.bill().equals(bp.bill()), "transformed(" + r + "," + m + ") bill");
                for (var c : t.cells) {
                    check(c.dx() >= 0 && c.dx() < t.sizeX && c.dy() >= 0 && c.dy() < t.sizeY
                        && c.dz() >= 0 && c.dz() < t.sizeZ, "transformed(" + r + "," + m + ") bounds");
                }
                check(t.mirror(m).rotated(4 - r).cells.equals(bp.cells), "inverse of transformed(" + r + "," + m + ")");
            }
        }

        // 7. Ore-line template preserves oreAnchor and contiguous flow under mirror
        var oreMirX = BlueprintData.ORE_LINE.mirror(BlueprintData.MIRROR_X);
        check(oreMirX.oreAnchor && oreMirX.bill().equals(BlueprintData.ORE_LINE.bill()), "ore line mirror X");
        check(oreMirX.cells.getFirst().dx() == 4 && oreMirX.cells.getFirst().facing2D() == 1, "ore miner points WEST");
        check(oreMirX.cells.getLast().dx() == 0 && oreMirX.cells.getLast().blockId().equals("sencly:warehouse"), "ore warehouse at 0");
    }

    public static void main(String[] args) {
        testBeltStraightLinesAndSingleCell();
        testBeltLBendsAndCornerHandoff();
        testBeltAutoBridgeAndFallbacks();
        testBeltRangeClamping();
        testBlueprintMirroringAndRotationComposition();
        System.out.println("SENCLY_SMART_BELT_AND_BLUEPRINT_PASS");
    }
}
