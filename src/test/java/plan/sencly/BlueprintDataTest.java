package plan.sencly;

import java.util.*;

/** Offline unit test for BlueprintData bounds, lossless 90-degree rotations, and bill counting. */
public final class BlueprintDataTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        var cells = List.of(
            new BlueprintData.Cell(0, 0, 0, "sencly:belt", 2, true, "", 0, 0),
            new BlueprintData.Cell(2, 0, 1, "sencly:priority_splitter", 3, false, "minecraft:iron_ingot", 2, 1),
            new BlueprintData.Cell(2, 1, 1, "sencly:belt", 0, false, "", 0, 0)
        );
        var bp = new BlueprintData(3, 2, 2, cells);
        var bill = bp.bill();
        check(bill.get("sencly:belt") == 2 && bill.get("sencly:priority_splitter") == 1, "bill counts");

        // 4 clockwise rotations must return exact original coordinates, sizes, and facings
        var r1 = bp.rotated(1);
        check(r1.sizeX == 2 && r1.sizeZ == 3, "90 deg swapped dims");
        check(r1.cells.get(0).facing2D() == 3, "facing rotated CW");
        var r4 = r1.rotated(1).rotated(1).rotated(1);
        check(r4.sizeX == bp.sizeX && r4.sizeZ == bp.sizeZ, "360 deg dims");
        check(r4.cells.equals(bp.cells), "360 deg exact identity");

        // Block whitelist
        check(BlueprintData.allowedBlock("sencly:belt"), "belt allowed");
        check(BlueprintData.allowedBlock("sencly:priority_splitter"), "priority splitter allowed");
        check(!BlueprintData.allowedBlock("sencly:iron_deposit"), "ore deposit blocked");
        check(!BlueprintData.allowedBlock("minecraft:stone"), "non-sencly blocked");
        System.out.println("SENCLY_BLUEPRINT_DATA_PASS");
    }
}
