package plan.sencly.multiblock;

import java.util.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;

/** Standalone offline unit test for GTNH-style MultiblockBlueprint validation, rotation, hatches & stacking. */
public final class MultiblockBlueprintTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    private static Map<Pos, String> build(Pos origin, Facing facing, int tiers) {
        Map<Pos, String> world = new HashMap<>();
        for (Slot s : MultiblockBlueprint.MATRIX_TOWER.slotsForTiers(tiers)) {
            world.put(facing.toWorld(origin, s.lx(), s.ly(), s.lz()), s.preferredBlockId());
        }
        return world;
    }

    public static void main(String[] args) {
        Pos origin = new Pos(10, 65, -20);

        // 1. All 4 horizontal rotations and all 4 stack heights (1..4) must validate cleanly.
        for (Facing f : Facing.values()) {
            for (int tier = 1; tier <= 4; tier++) {
                var world = build(origin, f, tier);
                CheckResult res = MultiblockBlueprint.MATRIX_TOWER.validate(
                    origin, Facing.NORTH, p -> world.getOrDefault(p, "minecraft:air"));
                check(res.formed(), "should form facing=" + f + " tier=" + tier + " bad=" + res.mismatches());
                check(res.facing() == f, "wrong facing detected: " + res.facing());
                check(res.tiers() == tier, "expected tier=" + tier + " got=" + res.tiers());
            }
        }

        // 2. Energy & Item Hatch substitution on Layer -1 base must form and record exact hatch coordinates.
        var hatchWorld = build(origin, Facing.EAST, 2);
        Pos ePos = Facing.EAST.toWorld(origin, -1, -1, 1);
        Pos iPos = Facing.EAST.toWorld(origin, 1, -1, 1);
        hatchWorld.put(ePos, "sencly:energy_hatch");
        hatchWorld.put(iPos, "sencly:item_hatch");
        CheckResult hRes = MultiblockBlueprint.MATRIX_TOWER.validate(
            origin, Facing.NORTH, p -> hatchWorld.getOrDefault(p, "minecraft:air"));
        check(hRes.formed() && hRes.tiers() == 2, "hatches on base must form tier 2");
        check(hRes.energyHatches().equals(List.of(ePos)), "energy hatch position mismatch");
        check(hRes.itemHatches().equals(List.of(iPos)), "item hatch position mismatch");

        // 3. Hatches are NOT allowed on upper casing corners (only base accepts hatches).
        var badHatch = build(origin, Facing.SOUTH, 1);
        badHatch.put(Facing.SOUTH.toWorld(origin, 1, 0, 2), "sencly:energy_hatch");
        CheckResult bhRes = MultiblockBlueprint.MATRIX_TOWER.validate(
            origin, Facing.SOUTH, p -> badHatch.getOrDefault(p, "minecraft:air"));
        check(!bhRes.formed() && bhRes.mismatches().size() == 1 && bhRes.mismatches().getFirst().occupied(),
            "hatch on upper corner must be rejected as occupied mismatch");

        // 4. Missing glass block reports exact missing block and best facing.
        var missing = build(origin, Facing.WEST, 1);
        Pos hole = Facing.WEST.toWorld(origin, 0, 0, 2);
        missing.remove(hole);
        CheckResult mRes = MultiblockBlueprint.MATRIX_TOWER.validate(
            origin, Facing.NORTH, p -> missing.getOrDefault(p, "minecraft:air"));
        check(!mRes.formed() && mRes.facing() == Facing.WEST, "must identify closest orientation");
        check(mRes.mismatches().size() == 1 && mRes.mismatches().getFirst().pos().equals(hole)
            && mRes.mismatches().getFirst().expected() == Role.GLASS
            && !mRes.mismatches().getFirst().occupied(), "must pinpoint missing research_glass");

        // 5. Blocked hollow center must fail formation.
        var stuffed = build(origin, Facing.NORTH, 1);
        stuffed.put(Facing.NORTH.toWorld(origin, 0, 0, 1), "minecraft:stone");
        CheckResult sRes = MultiblockBlueprint.MATRIX_TOWER.validate(
            origin, Facing.NORTH, p -> stuffed.getOrDefault(p, "minecraft:air"));
        check(!sRes.formed() && sRes.mismatches().size() == 1
            && sRes.mismatches().getFirst().expected() == Role.AIR, "hollow core must stay air");

        // 6. Speed scaling check
        check(MultiblockBlueprint.speedNumerator(1) == 2 && MultiblockBlueprint.speedNumerator(2) == 3
            && MultiblockBlueprint.speedNumerator(3) == 4 && MultiblockBlueprint.speedNumerator(4) == 5,
            "tier speed scaling");

        // 7. Chemical Reaction Tower (3x3x3..3x6x3 with chem_casing + base hatches)
        for (Facing f : Facing.values()) {
            for (int tier = 1; tier <= 4; tier++) {
                Map<Pos, String> chemWorld = new HashMap<>();
                for (Slot s : MultiblockBlueprint.CHEMICAL_TOWER.slotsForTiers(tier)) {
                    chemWorld.put(f.toWorld(origin, s.lx(), s.ly(), s.lz()), s.preferredBlockId());
                }
                Pos chE = f.toWorld(origin, 0, -1, 2);
                chemWorld.put(chE, "sencly:energy_hatch");
                CheckResult cr = MultiblockBlueprint.CHEMICAL_TOWER.validate(
                    origin, Facing.NORTH, p -> chemWorld.getOrDefault(p, "minecraft:air"));
                check(cr.formed() && cr.tiers() == tier && cr.energyHatches().equals(List.of(chE)),
                    "chem tower must form facing=" + f + " tier=" + tier);
            }
        }

        // 8. Post-Titanium 5x5x5 PLS & 5x5x7 ILS Multiblock Towers (4-way rotation + base energy/item hatches)
        for (var bp : List.of(MultiblockBlueprint.PLANETARY_TOWER, MultiblockBlueprint.INTERSTELLAR_TOWER)) {
            for (Facing f : Facing.values()) {
                Map<Pos, String> tw = new HashMap<>();
                for (Slot s : bp.slotsForTiers(1)) {
                    tw.put(f.toWorld(origin, s.lx(), s.ly(), s.lz()), s.preferredBlockId());
                }
                Pos eH = f.toWorld(origin, -2, -1, 2);
                Pos iH = f.toWorld(origin, 2, -1, 2);
                tw.put(eH, "sencly:energy_hatch");
                tw.put(iH, "sencly:item_hatch");
                CheckResult lr = bp.validate(origin, Facing.NORTH, p -> tw.getOrDefault(p, "minecraft:air"));
                check(lr.formed() && lr.facing() == f && lr.energyHatches().equals(List.of(eH))
                    && lr.itemHatches().equals(List.of(iH)),
                    bp.id() + " must form with hatches facing=" + f + " bad=" + lr.mismatches());
            }
        }

        System.out.println("PASS: MultiblockBlueprint (Matrix + Chemical + 5x5 PLS/ILS Towers) 4-way rotation, stacking & hatches");
    }
}
