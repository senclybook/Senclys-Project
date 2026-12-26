package plan.sencly;

import java.util.*;

/** Offline unit tests for two-point belt L-routing, corner flipping, and 3D cable/pipe routing. */
public final class LineBuilderTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    private static void verifyContiguousBelt(List<LinePath.Step> path, int sx, int sy, int sz, int ex, int ez) {
        check(!path.isEmpty(), "non-empty belt path");
        var first = path.getFirst();
        var last = path.getLast();
        check(first.x() == sx && first.y() == sy && first.z() == sz, "start matches");
        check(last.x() == ex && last.y() == sy && last.z() == ez, "end matches");
        var seen = new HashSet<String>();
        for (int i = 0; i < path.size(); i++) {
            var s = path.get(i);
            check(s.y() == sy, "belt stays on horizontal plane");
            check(s.facing2D() >= 0 && s.facing2D() <= 3, "valid facing");
            check(seen.add(s.x() + "," + s.z()), "no duplicate belt cell");
            if (i + 1 < path.size()) {
                var n = path.get(i + 1);
                int dx = n.x() - s.x(), dz = n.z() - s.z();
                check(Math.abs(dx) + Math.abs(dz) == 1, "adjacent steps");
                // Critical invariant: every belt cell MUST face directly into the next cell!
                int expectedFacing = dx == 1 ? LinePath.EAST : dx == -1 ? LinePath.WEST
                    : dz == 1 ? LinePath.SOUTH : LinePath.NORTH;
                check(s.facing2D() == expectedFacing, "cell " + i + " must face next cell");
            }
        }
    }

    public static void main(String[] args) {
        // 1. Straight lines in all 4 directions
        verifyContiguousBelt(LinePath.beltRoute(0, 64, 0, 5, 0, LinePath.NORTH, false), 0, 64, 0, 5, 0);
        verifyContiguousBelt(LinePath.beltRoute(0, 64, 0, -5, 0, LinePath.NORTH, false), 0, 64, 0, -5, 0);
        verifyContiguousBelt(LinePath.beltRoute(0, 64, 0, 0, 6, LinePath.EAST, false), 0, 64, 0, 0, 6);
        verifyContiguousBelt(LinePath.beltRoute(0, 64, 0, 0, -6, LinePath.EAST, false), 0, 64, 0, 0, -6);

        // 2. L-shaped turns in all 4 quadrants, normal & flipped corner
        int[][] corners = {{6, 4}, {-6, 4}, {6, -4}, {-6, -4}};
        for (int[] c : corners) {
            for (int f = 0; f < 4; f++) {
                var a = LinePath.beltRoute(10, 70, 20, 10 + c[0], 20 + c[1], f, false);
                var b = LinePath.beltRoute(10, 70, 20, 10 + c[0], 20 + c[1], f, true);
                verifyContiguousBelt(a, 10, 70, 20, 10 + c[0], 20 + c[1]);
                verifyContiguousBelt(b, 10, 70, 20, 10 + c[0], 20 + c[1]);
                check(a.size() == Math.abs(c[0]) + Math.abs(c[1]) + 1, "manhattan length");
                check(!a.equals(b), "flipCorner must pick the alternate L-turn");
            }
        }

        // 3. Length cap enforced
        check(LinePath.beltRoute(0, 64, 0, 40, 0, LinePath.EAST, false).isEmpty(), "over-max belt rejected");
        check(LinePath.beltRoute(0, 64, 0, 31, 0, LinePath.EAST, false).size() == 32, "exact max belt accepted");

        // 4. 3D conduit route for cables & pipes
        var pipeA = LinePath.conduitRoute(0, 64, 0, 4, 68, 3, false);
        var pipeB = LinePath.conduitRoute(0, 64, 0, 4, 68, 3, true);
        check(pipeA.size() == 12 && pipeB.size() == 12, "3D manhattan length");
        check(!pipeA.equals(pipeB), "3D flipCorner alternates horizontal bend");
        for (int i = 0; i + 1 < pipeA.size(); i++) {
            var p = pipeA.get(i);
            var q = pipeA.get(i + 1);
            check(Math.abs(p.x() - q.x()) + Math.abs(p.y() - q.y()) + Math.abs(p.z() - q.z()) == 1, "3D adjacent");
        }
        check(LinePath.conduitRoute(0, 64, 0, 15, 74, 15, false).isEmpty(), "over-max conduit rejected");
        System.out.println("SENCLY_LINE_PATH_PASS");
    }
}
