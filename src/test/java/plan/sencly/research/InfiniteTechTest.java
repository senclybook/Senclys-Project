package plan.sencly.research;

/** Offline unit test for InfiniteTech scaling, yield rolls, and bonus formulas. */
public final class InfiniteTechTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        check(InfiniteTech.all().size() == 4, "expected 4 infinite tracks");
        for (var track : InfiniteTech.all()) {
            check(InfiniteTech.byId(track.id) == track, "lookup " + track.id);
            check(track.nextDeepSpaceCost(0) == 200, "lv0 cost " + track.id);
            check(track.nextDeepSpaceCost(1) == 400, "lv1 cost " + track.id);
            check(track.nextDeepSpaceCost(9) == 2000, "lv9 cost " + track.id);
            check(track.bonusPercent(0) == 0, "lv0 bonus");
            check(track.bonusPercent(4) == 4 * track.stepPercent, "lv4 bonus");
            check(track.scale(100, 0) == 100, "lv0 scale");
            check(track.scale(100, 2) == 100 + 2 * track.stepPercent, "lv2 scale");
            check(track.scale(2, 1) >= 3, "minimum +1 scale");
        }
        var mine = InfiniteTech.Track.MINING_YIELD;
        check(mine.extraYield(0, 0) == 0, "lv0 yield");
        check(mine.extraYield(1, 0) == 1 && mine.extraYield(1, 14) == 1 && mine.extraYield(1, 15) == 0, "lv1 15% roll");
        // Lv 7 => +105% => guaranteed +1, plus 5% chance of +2
        check(mine.extraYield(7, 4) == 2 && mine.extraYield(7, 5) == 1, "lv7 105% roll");
        System.out.println("SENCLY_INFINITE_TECH_PASS");
    }
}
