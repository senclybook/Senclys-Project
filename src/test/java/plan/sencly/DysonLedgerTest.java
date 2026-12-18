package plan.sencly;

import java.util.UUID;

/** Standalone offline test for per-team Dyson Swarm ownership and legacy migration. */
public final class DysonLedgerTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        UUID a = UUID.nameUUIDFromBytes("team-a".getBytes());
        UUID b = UUID.nameUUIDFromBytes("team-b".getBytes());
        int maxSails = 400, maxNodes = 120;

        // Legacy save: global counters are visible before any team claims them.
        DysonLedger legacy = new DysonLedger();
        legacy.putLegacy(5, 7, 3, 4);
        check(legacy.sails(a) == 5 && legacy.nodes(b) == 3, "legacy sky visible before claim");
        check(legacy.globalSails() == 5 && legacy.globalNodes() == 3, "legacy global totals");
        // First team launch inherits the legacy sky exactly once, then no longer leaks to other teams.
        check(legacy.launchSails(a, 2, maxSails) == 7, "first team inherits legacy + adds");
        check(legacy.sails(a) == 7 && legacy.sails(b) == 0, "legacy must not leak to other teams after migration");
        check(legacy.nodes(a) == 3 && legacy.nodes(b) == 0, "nodes migrate with the same claim");
        check(legacy.globalSails() == 7 && legacy.globalNodes() == 3, "global after migration no double count");
        // Another team starts from zero and stays isolated.
        check(legacy.launchSails(b, 4, maxSails) == 4, "team B starts clean");
        check(legacy.launchRockets(b, 2, maxNodes) == 2, "team B rockets");
        check(legacy.sails(a) == 7 && legacy.nodes(a) == 3, "team A untouched by team B");
        check(legacy.globalSails() == 11 && legacy.globalNodes() == 5, "global sums all teams");
        // Caps are enforced per team.
        check(legacy.launchSails(b, 1000, maxSails) == maxSails, "team sail cap");
        check(legacy.launchRockets(a, 1000, maxNodes) == maxNodes, "team node cap");
        check(legacy.sails(a) == 7, "team A still 7 after B cap");
        // Unowned launch keeps legacy global behaviour (tools/tests/back-compat).
        DysonLedger unowned = new DysonLedger();
        unowned.putLegacy(0, 0, 0, 0);
        check(unowned.launchSails(null, 3, maxSails) == 3 && unowned.globalSails() == 3, "null team legacy launch");
        check(unowned.launchRockets(null, 2, maxNodes) == 2 && unowned.nodes(null) == 2, "null team legacy rockets");
        // Explicit saved team entries round-trip independently of legacy.
        DysonLedger restored = new DysonLedger();
        restored.putLegacy(1, 1, 1, 1);
        restored.putTeam(a, 9, 10, 4, 5);
        check(restored.sails(a) == 9 && restored.nodes(a) == 4 && restored.globalSails() == 10, "restored team counters");
        check(restored.sails(null) == 1 && restored.globalNodes() == 5, "restored legacy + team sum");
        System.out.println("PASS: DysonLedger per-team ownership, legacy claim, caps & global aggregation");
    }
}
