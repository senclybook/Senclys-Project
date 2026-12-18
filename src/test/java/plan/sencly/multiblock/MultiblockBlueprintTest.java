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

        // 1b. Compact DSP-inspired Matrix Lab for early game: 4x4 pad + 3x3 glass lab tower with small side wing & porch.
        {
            int mMinX = 99, mMaxX = -99, mMinY = 99, mMaxY = -99, mMinZ = 99, mMaxZ = -99;
            boolean hasWing = false, hasPorchRail = false, hasAisle = false;
            for (Slot s : MultiblockBlueprint.MATRIX_TOWER.slotsForTiers(1)) {
                mMinX = Math.min(mMinX, s.lx()); mMaxX = Math.max(mMaxX, s.lx());
                mMinY = Math.min(mMinY, s.ly()); mMaxY = Math.max(mMaxY, s.ly());
                mMinZ = Math.min(mMinZ, s.lz()); mMaxZ = Math.max(mMaxZ, s.lz());
                if (s.ly() == -1) check(s.lx() >= -1 && s.lx() <= 2 && s.lz() >= -1 && s.lz() <= 2,
                    "matrix lab pad must stay inside the 4x4 footprint");
                if (s.ly() >= 1) check(s.lx() >= 0 && s.lx() <= 1 && s.lz() >= 0 && s.lz() <= 1,
                    "matrix lab tier1 top must be a 2x2 crown at (lx 0..1, lz 0..1)");
                if (s.ly() == 0 && s.lx() == 2 && s.lz() == 1) hasWing = true;
                if (s.ly() == 0 && s.lz() == -1 && (s.lx() == -1 || s.lx() == 2)) hasPorchRail = true;
                if (s.ly() == 0 && s.lz() == -1 && (s.lx() == 0 || s.lx() == 1)) hasAisle = true;
            }
            check(mMaxX - mMinX + 1 == 4 && mMaxZ - mMinZ + 1 == 4 && mMaxY - mMinY + 1 == 3,
                "matrix lab tier1 must fit a compact 4x4x3 envelope");
            check(hasWing && hasPorchRail && hasAisle, "matrix lab must have its small DSP-style side wing and porch aisle");
            long topTier1 = MultiblockBlueprint.MATRIX_TOWER.slotsForTiers(1).stream().filter(s -> s.ly() >= 1).count();
            check(topTier1 == 4, "matrix lab tier1 top must be exactly four blocks (2x2), got " + topTier1);
            // Stacked tiers must also add blocks at the four outer corners of the 4x4 pad at every added layer.
            for (int tier = 2; tier <= 4; tier++) {
                var stacked = MultiblockBlueprint.MATRIX_TOWER.slotsForTiers(tier);
                for (int ly = 1; ly <= tier - 1; ly++) {
                    for (int[] c : new int[][]{{-1,-1},{2,-1},{-1,2},{2,2}}) {
                        int fx = c[0], fz = c[1], fy = ly;
                        check(stacked.stream().anyMatch(s -> s.lx() == fx && s.ly() == fy && s.lz() == fz
                                && s.role() == MultiblockBlueprint.Role.CASING),
                            "matrix lab stacked tier " + tier + " must add a casing at outer corner (" + fx + "," + fy + "," + fz + ")");
                    }
                }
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

        // 2b. Every tiered energy hatch (MV/HV/EV) is accepted in base casing slots and recorded as an energy hatch.
        for (String tierHatch : List.of("sencly:energy_hatch_mv", "sencly:energy_hatch_hv", "sencly:energy_hatch_ev")) {
            var tw = build(origin, Facing.NORTH, 1);
            Pos tp = Facing.NORTH.toWorld(origin, 0, -1, 1);
            tw.put(tp, tierHatch);
            CheckResult tr = MultiblockBlueprint.MATRIX_TOWER.validate(
                origin, Facing.NORTH, p -> tw.getOrDefault(p, "minecraft:air"));
            check(tr.formed() && tr.energyHatches().equals(List.of(tp)),
                tierHatch + " must be accepted as a base energy hatch, bad=" + tr.mismatches());
        }

        // 3. GTNH-style flexible shell: hatches may replace ANY casing or observation-window slot (upper corners too).
        var upperHatch = build(origin, Facing.SOUTH, 1);
        Pos upPos = Facing.SOUTH.toWorld(origin, 1, 0, 2);
        upperHatch.put(upPos, "sencly:energy_hatch");
        CheckResult uhRes = MultiblockBlueprint.MATRIX_TOWER.validate(
            origin, Facing.SOUTH, p -> upperHatch.getOrDefault(p, "minecraft:air"));
        check(uhRes.formed() && uhRes.tiers() == 1 && uhRes.energyHatches().equals(List.of(upPos)),
            "hatch on upper shell casing must be accepted and recorded, bad=" + uhRes.mismatches());
        // 3b. Observation windows are not forced glass: native casing or a roof hatch keeps the structure formed.
        Pos glassPos = null, capPos = null;
        for (Slot s : MultiblockBlueprint.MATRIX_TOWER.slotsForTiers(1)) {
            Pos wp = Facing.NORTH.toWorld(origin, s.lx(), s.ly(), s.lz());
            if (s.role() == MultiblockBlueprint.Role.GLASS && glassPos == null) glassPos = wp;
            if (s.ly() == 1 && s.role() == MultiblockBlueprint.Role.CASING && capPos == null) capPos = wp;
        }
        check(glassPos != null && capPos != null, "matrix tower must have glass and cap casing slots");
        var solidShell = build(origin, Facing.NORTH, 1);
        solidShell.put(glassPos, "sencly:machine_casing");
        solidShell.put(capPos, "sencly:energy_hatch_hv");
        CheckResult ssRes = MultiblockBlueprint.MATRIX_TOWER.validate(
            origin, Facing.NORTH, p -> solidShell.getOrDefault(p, "minecraft:air"));
        check(ssRes.formed() && ssRes.energyHatches().equals(List.of(capPos)),
            "solid casing windows and roof hatch must form GTNH-style, bad=" + ssRes.mismatches());
        // 3c. Wrong-family casing is still rejected; flexibility is bounded to the controller family + hatches.
        var wrongShell = build(origin, Facing.NORTH, 1);
        wrongShell.put(glassPos, "sencly:chem_casing");
        CheckResult wsRes = MultiblockBlueprint.MATRIX_TOWER.validate(
            origin, Facing.NORTH, p -> wrongShell.getOrDefault(p, "minecraft:air"));
        check(!wsRes.formed() && !wsRes.mismatches().isEmpty(), "wrong-family casing must not replace native glass");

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
                int cMinX = 99, cMaxX = -99, cMinY = 99, cMaxY = -99, cMinZ = 99, cMaxZ = -99;
                for (Slot s : MultiblockBlueprint.CHEMICAL_TOWER.slotsForTiers(tier)) {
                    cMinX = Math.min(cMinX, s.lx()); cMaxX = Math.max(cMaxX, s.lx());
                    cMinY = Math.min(cMinY, s.ly()); cMaxY = Math.max(cMaxY, s.ly());
                    cMinZ = Math.min(cMinZ, s.lz()); cMaxZ = Math.max(cMaxZ, s.lz());
                }
                check(cMaxX - cMinX + 1 == 5 && cMaxZ - cMinZ + 1 == 5 && cMaxY - cMinY + 1 == tier + 2,
                    "chem tower must fit a 5x5x(3..6) envelope, got " + (cMaxX - cMinX + 1) + "x" + (cMaxZ - cMinZ + 1) + "x" + (cMaxY - cMinY + 1));
                // It must NOT be a full 5x5 rectangular box: outer corners at y=-1/0 are absent (notched vessel) and
                // every upper column layer is a slender 3x3 (not 5x5).
                for (Slot s : MultiblockBlueprint.CHEMICAL_TOWER.slotsForTiers(tier)) {
                    if (s.ly() <= 0) check(!(Math.abs(s.lx()) == 2 && (s.lz() == 0 || s.lz() == 4)),
                        "chemical tower lower corners must stay notched/free at y=" + s.ly());
                    else check(Math.abs(s.lx()) <= 1 && s.lz() >= 1 && s.lz() <= 3,
                        "chemical tower upper layers must taper to a 3x3 column at y=" + s.ly());
                }
            }
        }

        // 8. DSP-inspired compact 3x3 PLS spire (no pedestal, 3x3 footprint) & 7x7x8 Starport ILS (envelope bounds, 4-way rotation + shell hatches)
        for (Facing f : Facing.values()) {
            Map<Pos, String> plsWorld = new HashMap<>();
            int minX = 99, maxX = -99, minY = 99, maxY = -99, minZ = 99, maxZ = -99;
            for (Slot s : MultiblockBlueprint.PLANETARY_TOWER.slotsForTiers(1)) {
                minX = Math.min(minX, s.lx()); maxX = Math.max(maxX, s.lx());
                minY = Math.min(minY, s.ly()); maxY = Math.max(maxY, s.ly());
                minZ = Math.min(minZ, s.lz()); maxZ = Math.max(maxZ, s.lz());
                plsWorld.put(f.toWorld(origin, s.lx(), s.ly(), s.lz()), s.preferredBlockId());
            }
            check(maxX - minX + 1 == 3 && maxZ - minZ + 1 == 3 && maxY - minY + 1 == 5,
                "PLS must be a direct 3x3x5 DSP spire with no wide pedestal");
            for (Slot s : MultiblockBlueprint.PLANETARY_TOWER.slotsForTiers(1)) {
                check(Math.abs(s.lx()) <= 1 && s.lz() >= 0 && s.lz() <= 2 && s.ly() >= 0,
                    "PLS must not have any pedestal block outside the 3x3 footprint at/under controller level");
                if (s.ly() == 4) check(s.lx() == 0 && s.lz() == 1, "PLS antenna mast must be a 1x1 spire");
            }
            Pos peH = f.toWorld(origin, -1, 0, 1); // west glass wall at hub level accepts an energy hatch
            Pos piH = f.toWorld(origin, 1, 0, 1);  // east glass wall at hub level accepts an item hatch
            plsWorld.put(peH, "sencly:energy_hatch");
            plsWorld.put(piH, "sencly:item_hatch");
            CheckResult pr = MultiblockBlueprint.PLANETARY_TOWER.validate(
                origin, Facing.NORTH, p -> plsWorld.getOrDefault(p, "minecraft:air"));
            check(pr.formed() && pr.facing() == f && pr.energyHatches().equals(List.of(peH))
                && pr.itemHatches().equals(List.of(piH)),
                "PLS direct 3x3 DSP-spire must form with shell hatches facing=" + f + " bad=" + pr.mismatches());

            Map<Pos, String> ilsWorld = new HashMap<>();
            int iMinX = 99, iMaxX = -99, iMinY = 99, iMaxY = -99, iMinZ = 99, iMaxZ = -99;
            for (Slot s : MultiblockBlueprint.INTERSTELLAR_TOWER.slotsForTiers(1)) {
                iMinX = Math.min(iMinX, s.lx()); iMaxX = Math.max(iMaxX, s.lx());
                iMinY = Math.min(iMinY, s.ly()); iMaxY = Math.max(iMaxY, s.ly());
                iMinZ = Math.min(iMinZ, s.lz()); iMaxZ = Math.max(iMaxZ, s.lz());
                ilsWorld.put(f.toWorld(origin, s.lx(), s.ly(), s.lz()), s.preferredBlockId());
            }
            check(iMaxX - iMinX + 1 == 7 && iMaxZ - iMinZ + 1 == 7 && iMaxY - iMinY + 1 == 8,
                "ILS must be strictly 7x7x8");
            Pos ieH = f.toWorld(origin, -2, -1, 2);
            Pos iiH = f.toWorld(origin, 2, -1, 2);
            ilsWorld.put(ieH, "sencly:energy_hatch");
            ilsWorld.put(iiH, "sencly:item_hatch");
            CheckResult ir = MultiblockBlueprint.INTERSTELLAR_TOWER.validate(
                origin, Facing.NORTH, p -> ilsWorld.getOrDefault(p, "minecraft:air"));
            check(ir.formed() && ir.facing() == f && ir.energyHatches().equals(List.of(ieH))
                && ir.itemHatches().equals(List.of(iiH)),
                "ILS 7x7x8 must form with hatches facing=" + f + " bad=" + ir.mismatches());

            for (var hall:List.of(MultiblockBlueprint.INDUCTION_FURNACE,MultiblockBlueprint.LITHOGRAPHY_ARRAY,MultiblockBlueprint.ORBITAL_LINE)) {
                var cells=new HashMap<Pos,String>();
                for(var slot:hall.slotsForTiers(1))
                    check(cells.put(f.toWorld(origin,slot.lx(),slot.ly(),slot.lz()),slot.preferredBlockId())==null,"overlap "+hall.id());
                BlockProbe probe=p->cells.getOrDefault(p,"minecraft:air");
                var built=hall.validate(origin,f,probe);
                check(built.formed() && built.facing()==f && built.energyHatches().size()==1 && built.itemHatches().size()==1,hall.id());
                var port=built.energyHatches().getFirst();
                cells.remove(port);
                check(!hall.validate(origin,f,probe).formed(),"no power "+hall.id());
                cells.put(port,"sencly:energy_hatch_ev");
                check(hall.validate(origin,f,probe).formed(),"energy upgrade "+hall.id());
                if (hall==MultiblockBlueprint.INDUCTION_FURNACE) {
                    cells.put(f.toWorld(origin,-1,1,0),"sencly:phase_coil");
                    check(!hall.validate(origin,f,probe).formed(),"mixed coils");
                    cells.replaceAll((pos,id)->id.equals("sencly:induction_coil")?"sencly:phase_coil":id);
                    check(hall.validate(origin,f,probe).formed(),"phase ring");
                }
            }
            // 9. Distinct Dyson megastructure silhouettes: Rail Ejector 5x7x5, Ray Receiver 7x7x5, Vertical Silo 5x5x9
            for (MultiblockBlueprint dysonBp : List.of(
                    MultiblockBlueprint.RAIL_EJECTOR,
                    MultiblockBlueprint.RAY_RECEIVER,
                    MultiblockBlueprint.VERTICAL_SILO)) {
                int[] dims = dysonBp == MultiblockBlueprint.RAIL_EJECTOR ? new int[]{5, 7, 5}
                    : dysonBp == MultiblockBlueprint.RAY_RECEIVER ? new int[]{7, 7, 5}
                    : new int[]{5, 5, 9};
                Map<Pos, String> dw = new HashMap<>();
                int dMinX = 99, dMaxX = -99, dMinY = 99, dMaxY = -99, dMinZ = 99, dMaxZ = -99;
                for (Slot s : dysonBp.slotsForTiers(1)) {
                    dMinX = Math.min(dMinX, s.lx()); dMaxX = Math.max(dMaxX, s.lx());
                    dMinY = Math.min(dMinY, s.ly()); dMaxY = Math.max(dMaxY, s.ly());
                    dMinZ = Math.min(dMinZ, s.lz()); dMaxZ = Math.max(dMaxZ, s.lz());
                    dw.put(f.toWorld(origin, s.lx(), s.ly(), s.lz()), s.preferredBlockId());
                }
                check(dMaxX - dMinX + 1 == dims[0] && dMaxZ - dMinZ + 1 == dims[1] && dMaxY - dMinY + 1 == dims[2],
                    dysonBp.id() + " must be strictly " + dims[0] + "x" + dims[1] + "x" + dims[2]
                        + " got " + (dMaxX - dMinX + 1) + "x" + (dMaxZ - dMinZ + 1) + "x" + (dMaxY - dMinY + 1));
                Pos deH = f.toWorld(origin, -1, -1, 1);
                Pos diH = f.toWorld(origin, 1, -1, 1);
                dw.put(deH, "sencly:energy_hatch");
                dw.put(diH, "sencly:item_hatch");
                CheckResult dr = dysonBp.validate(origin, Facing.NORTH, p -> dw.getOrDefault(p, "minecraft:air"));
                check(dr.formed() && dr.facing() == f && dr.energyHatches().equals(List.of(deH))
                    && dr.itemHatches().equals(List.of(diH)),
                    dysonBp.id() + " must form with hatches facing=" + f + " bad=" + dr.mismatches());
            }
        }

        // 10. Atomic Multi-Tier Auto-Upgrade Plan (Matrix Tower & Chemical Tower Tier 1 -> 2 -> 3 -> 4, all 4 facings!)
        for (MultiblockBlueprint stackBp : List.of(MultiblockBlueprint.MATRIX_TOWER, MultiblockBlueprint.CHEMICAL_TOWER)) {
            Map<String, Integer> expectedDelta = stackBp == MultiblockBlueprint.MATRIX_TOWER
                ? Map.of("sencly:machine_casing", 8)
                : Map.of("sencly:chem_casing", 4, "sencly:research_glass", 4);
            for (Facing f : Facing.values()) {
                Map<Pos, String> w = new HashMap<>();
                for (Slot s : stackBp.slotsForTiers(1)) {
                    w.put(f.toWorld(origin, s.lx(), s.ly(), s.lz()), s.preferredBlockId());
                }
                for (int t = 1; t < stackBp.maxTiers(); t++) {
                    TierUpgradePlan plan = stackBp.planTierUpgrade(origin, f, t,
                        p -> w.getOrDefault(p, "minecraft:air"));
                    check(plan.possible() && plan.targetTier() == t + 1,
                        stackBp.id() + " upgrade plan must be possible at tier " + t);
                    check(plan.neededItems().equals(expectedDelta),
                        stackBp.id() + " exact delta mismatch, got " + plan.neededItems());
                    // Apply plan exactly like ProjectorItem.autoUpgradeTier
                    for (Pos p : plan.liftUpByOne()) {
                        w.put(new Pos(p.x(), p.y() + 1, p.z()), w.get(p));
                    }
                    for (Pos p : plan.clearToAir()) {
                        w.put(p, "minecraft:air");
                    }
                    for (var e : plan.placeBlocks().entrySet()) {
                        w.put(e.getKey(), e.getValue());
                    }
                    CheckResult after = stackBp.validate(origin, f, p -> w.getOrDefault(p, "minecraft:air"));
                    check(after.formed() && after.tiers() == t + 1,
                        stackBp.id() + " must form tier " + (t + 1) + " after upgrade, got " + after);
                }
                // Max tier cannot upgrade further
                check(!stackBp.planTierUpgrade(origin, f, stackBp.maxTiers(),
                    p -> w.getOrDefault(p, "minecraft:air")).possible(),
                    stackBp.id() + " max tier must not plan further upgrade");
            }
            // Obstruction above cap must fail cleanly with blockedAbove populated
            Map<Pos, String> blocked = new HashMap<>();
            for (Slot s : stackBp.slotsForTiers(1)) {
                blocked.put(Facing.NORTH.toWorld(origin, s.lx(), s.ly(), s.lz()), s.preferredBlockId());
            }
            Pos obstacle = Facing.NORTH.toWorld(origin, 0, 2, 1);
            blocked.put(obstacle, "minecraft:cobblestone");
            TierUpgradePlan bpPlan = stackBp.planTierUpgrade(origin, Facing.NORTH, 1,
                p -> blocked.getOrDefault(p, "minecraft:air"));
            check(!bpPlan.possible() && bpPlan.blockedAbove().equals(List.of(obstacle)),
                "obstructed space above tower must block upgrade cleanly");
        }

        System.out.println("PASS: MultiblockBlueprint (Matrix DSP-lab + Chemical notched-vessel/column + PLS direct 3x3 spire + 7x7x8 Starport ILS + 5x7x5 Rail / 7x7x5 Ray / 5x5x9 Silo + Tier Auto-Upgrade)");
    }
}
