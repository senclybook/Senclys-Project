package plan.sencly;

import java.util.*;

/** Offline unit test for BlueprintData bounds, lossless 90-degree rotations, and bill counting. */
public final class BlueprintDataTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    private static void reject(int x, int y, int z, List<BlueprintData.Cell> cells) {
        try {
            new BlueprintData(x, y, z, cells);
        } catch (IllegalArgumentException invalid) {
            return;
        }
        throw new AssertionError("Invalid drawing was accepted: " + cells.size());
    }

    private static void validateCells() {
        var belt = new BlueprintData.Cell(0, 0, 0, "sencly:belt", 0, false, "", 0, 0);
        reject(1, 1, 1, List.of());
        reject(1, 1, 1, List.of(belt, belt));
        reject(25, 1, 1, List.of(belt));
        reject(1, 13, 1, List.of(belt));
        reject(1, 1, 25, List.of(belt));
        for (int n : new int[]{-1, 1, Integer.MAX_VALUE}) {
            reject(1, 1, 1, List.of(new BlueprintData.Cell(0, n, 0, belt.blockId(), 0, false, "", 0, 0)));
            reject(1, 1, 1, List.of(new BlueprintData.Cell(n, 0, 0, belt.blockId(), 0, false, "", 0, 0)));
            reject(1, 1, 1, List.of(new BlueprintData.Cell(0, 0, n, belt.blockId(), 0, false, "", 0, 0)));
        }
        for (String id : List.of("sencly:", "sencly:BElt", "sencly:a:b", "sencly:matrix_lab", "sencly:iron_deposit", "other:belt"))
            reject(1, 1, 1, List.of(new BlueprintData.Cell(0, 0, 0, id, 0, false, "", 0, 0)));
        for (int facing : new int[]{-2, 4, 5, Integer.MAX_VALUE})
            reject(1, 1, 1, List.of(new BlueprintData.Cell(0, 0, 0, belt.blockId(), facing, false, "", 0, 0)));
        for (int bad : new int[]{-1, 5}) {
            reject(1, 1, 1, List.of(new BlueprintData.Cell(0, 0, 0, "sencly:priority_splitter", 0, false, "", bad, 0)));
            reject(1, 1, 1, List.of(new BlueprintData.Cell(0, 0, 0, "sencly:priority_splitter", 0, false, "", 0, bad)));
        }
        for (int face : new int[]{-1, BlueprintData.UP, BlueprintData.DOWN}) {
            var panel = new BlueprintData.Cell(0, 0, 0, "sencly:mute_button", face, false, "", 0, 0);
            check(new BlueprintData(1, 1, 1, List.of(panel)).rotated(-1).cells.getFirst().equals(panel), "mount direction");
        }
        var dense = new ArrayList<BlueprintData.Cell>();
        for (int i = 0; i <= BlueprintData.MAX_BLOCKS; i++)
            dense.add(new BlueprintData.Cell(i % 16, i / 256, i / 16 % 16, belt.blockId(), 0, false, "", 0, 0));
        reject(16, 5, 16, dense);
        dense.removeLast();
        var maximum = new BlueprintData(16, 4, 16, dense);
        check(maximum.rotated(-1).rotated(1).cells.equals(dense), "1024-cell journal footprint");
    }

    private static void oreTemplate() {
        var layout = BlueprintData.ORE_LINE;
        var order = List.of("miner", "belt", "smelter", "belt", "warehouse");
        check(layout.bill().equals(Map.of("sencly:miner", 1, "sencly:belt", 2, "sencly:smelter", 1, "sencly:warehouse", 1)),
            "template inventory cost");
        check(BlueprintData.stored(5, 1, 1, layout.cells, true).oreAnchor, "issued book lost miner anchor");
        check(!BlueprintData.stored(5, 1, 1, layout.cells, false).oreAnchor, "normal copy moved to miner anchor");
        check(!BlueprintData.stored(5, 1, 1, layout.cells.reversed(), true).oreAnchor, "forged anchor");
        check(!BlueprintData.stored(6, 1, 1, layout.cells, true).oreAnchor, "forged dimensions");
        for (int turn = 0; turn < 4; turn++) {
            var rotated = layout.rotated(turn);
            check(rotated.oreAnchor && rotated.bill().equals(layout.bill()), "rotated template identity");
            var drill = rotated.cells.getFirst();
            int east = switch (turn) { case 0 -> 1; case 2 -> -1; default -> 0; };
            int south = switch (turn) { case 1 -> 1; case 3 -> -1; default -> 0; };
            for (int i = 0; i < order.size(); i++) {
                var c = rotated.cells.get(i);
                check(c.blockId().equals("sencly:" + order.get(i)) && !c.extract(), "output order");
                check(c.facing2D() == (i == 4 ? -1 : (3 + turn) % 4), "belt points away from source");
                check(c.dx() == drill.dx() + east * i && c.dz() == drill.dz() + south * i && c.dy() == 0, "miner pivot");
            }
        }
    }

    public static void main(String[] args) {
        validateCells();
        oreTemplate();
        var cells = List.of(
            new BlueprintData.Cell(0, 0, 0, "sencly:belt", 2, true, "", 0, 0),                           // NORTH
            new BlueprintData.Cell(2, 0, 1, "sencly:priority_splitter", 3, false, "minecraft:iron_ingot", 2, 1), // EAST, out=right(2), in=front(1)
            new BlueprintData.Cell(1, 0, 1, "sencly:priority_splitter", 1, false, "", 4, 3),             // WEST, out=left(4), in=back(3)
            new BlueprintData.Cell(2, 1, 1, "sencly:belt", 0, false, "", 0, 0),                          // SOUTH
            new BlueprintData.Cell(0, 1, 0, "sencly:power_cable", -1, false, "", 0, 0)                   // faceless (-1)
        );
        var bp = new BlueprintData(3, 2, 2, cells);
        var bill = bp.bill();
        check(bill.get("sencly:belt") == 2 && bill.get("sencly:priority_splitter") == 2 && bill.get("sencly:power_cable") == 1,
            "bill counts");

        // 4 clockwise rotations must return exact original coordinates, sizes, and facings
        var r1 = bp.rotated(1);
        check(r1.sizeX == 2 && r1.sizeZ == 3, "90 deg swapped dims");
        check(r1.cells.get(0).facing2D() == 3, "facing rotated CW");
        var r4 = r1.rotated(1).rotated(1).rotated(1);
        check(r4.sizeX == bp.sizeX && r4.sizeZ == bp.sizeZ, "360 deg dims");
        check(r4.cells.equals(bp.cells), "360 deg exact identity");

        // Every 90-degree rotation preserves cell count, bill, and valid bounds
        for (int k = 0; k < 4; k++) {
            var rk = bp.rotated(k);
            check(rk.cells.size() == bp.cells.size(), "rotated(" + k + ") cell count");
            check(rk.bill().equals(bill), "rotated(" + k + ") bill preserved");
            for (var c : rk.cells) {
                check(c.dx() >= 0 && c.dx() < rk.sizeX && c.dy() >= 0 && c.dy() < rk.sizeY && c.dz() >= 0 && c.dz() < rk.sizeZ,
                    "rotated(" + k + ") cell in bounds");
            }
        }

        // Block whitelist
        check(BlueprintData.allowedBlock("sencly:belt"), "belt allowed");
        check(BlueprintData.allowedBlock("sencly:priority_splitter"), "priority splitter allowed");
        check(!BlueprintData.allowedBlock("sencly:iron_deposit"), "ore deposit blocked");
        check(!BlueprintData.allowedBlock("minecraft:stone"), "non-sencly blocked");
        System.out.println("SENCLY_BLUEPRINT_DATA_PASS");
    }
}
