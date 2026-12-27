package plan.sencly;

/** Standalone JDK 21 offline unit test verifying 1-to-1 real-action coupling in {@link SkyEpoch}. */
public final class SkyEpochTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        // 1. Fresh world: zero fake visuals
        var s0 = SkyEpoch.evaluate(false, false, false, false, false, false, false, false, false, false, 0, 0, 0, 0, 0);
        check(s0.stage() == 0 && !s0.anyVisible(), "Fresh world must have zero sky elements: " + s0);

        // 2. Building real Research Tower spawns exactly 1 survey satellite, zero rings/lanes/sails
        var s1 = SkyEpoch.evaluate(true, false, false, false, false, false, false, false, false, false, 0, 0, 0, 0, 0);
        check(s1.stage() == 1 && s1.satellites() == 1 && s1.ringArcs() == 0
            && s1.activeFlights() == 0 && s1.visitedLanes() == 0 && s1.sails() == 0 && s1.builtNodes() == 0,
            "Research tower should spawn only 1 satellite: " + s1);

        // 3. Shipyard ground test builds 1/3 drydock orbital arc (not full ring!) and 2nd/3rd satellite
        var s2 = SkyEpoch.evaluate(true, true, true, false, false, false, false, false, false, false, 0, 0, 0, 0, 0);
        check(s2.stage() == 2 && s2.satellites() == 3 && s2.ringArcs() == 1 && s2.activeFlights() == 0,
            "Shipyard should start 1/3 construction arc only: " + s2);

        // 4. Exoplanet landing + live flights -> 2/3 ring, 1 visited lane, exact live flights reflected
        var s3 = SkyEpoch.evaluate(true, true, true, true, true, true, false, false, false, false, 5, 0, 0, 0, 0);
        check(s3.stage() == 3 && s3.ringArcs() == 2 && s3.visitedLanes() == 1 && s3.activeFlights() == 5
            && s3.sails() == 0 && s3.builtNodes() == 0,
            "Stage 3 mismatch: " + s3);

        // 5. Real solar sails + 2nd system + collectors -> full ring, 2 lanes, exact sails & collectors, still 0 Dyson nodes!
        var s4 = SkyEpoch.evaluate(true, true, true, true, true, true, true, false, true, false, 8, 120, 0, 24, 3);
        check(s4.stage() == 4 && s4.ringArcs() == 3 && s4.visitedLanes() == 2 && s4.sails() == 120
            && s4.builtNodes() == 0 && s4.dysonCompletion() == 0.0f && s4.collectors() == 3,
            "Stage 4 must not fake Dyson nodes when builtNodes==0: " + s4);

        // 6. Real carrier rockets complete 6 of 24 Dyson nodes -> dysonCompletion == 0.25
        var s5 = SkyEpoch.evaluate(true, true, true, true, true, true, true, false, true, false, 8, 120, 6, 24, 3);
        check(s5.stage() == 5 && s5.builtNodes() == 6 && Math.abs(s5.dysonCompletion() - 0.25f) < 0.001f && !s5.starReactor(),
            "Stage 5 partial Dyson completion mismatch: " + s5);

        // 7. Real operated Artificial Star + Neutron Star visit -> Stage 6 & 3 visited lanes
        var s6 = SkyEpoch.evaluate(true, true, true, true, true, true, true, true, true, true, 12, 400, 24, 24, 6);
        check(s6.stage() == 6 && s6.visitedLanes() == 3 && s6.starReactor() && s6.dysonCompletion() == 1.0f,
            "Stage 6 mismatch: " + s6);

        // 8. If sails expire back to 0 and flights land to 0, sky reflects live counts immediately
        var quiet = SkyEpoch.evaluate(true, true, true, true, true, true, false, false, false, false, 0, 0, 0, 24, 0);
        check(quiet.activeFlights() == 0 && quiet.sails() == 0 && quiet.collectors() == 0,
            "Expired sails and landed flights must reflect 0: " + quiet);

        // 9. Hash reflects live count changes
        check(s4.compactHash() != s5.compactHash() && s3.compactHash() != quiet.compactHash(), "Hash collision");

        // 10. Night & terminator curve bounds
        float noon = SkyEpoch.nightFactor(0.95);
        float dusk = SkyEpoch.nightFactor(0.0);
        float midnight = SkyEpoch.nightFactor(-0.95);
        check(noon == 0.0f && dusk > 0.3f && dusk < 0.8f && midnight == 1.0f, "Night curve invalid");

        float litDay = SkyEpoch.duskRingGlow(0.8, 0.9);
        float darkNight = SkyEpoch.duskRingGlow(-0.6, -0.8);
        check(litDay >= 0.0f && litDay <= 1.0f && darkNight >= 0.0f && darkNight <= 1.0f && darkNight > litDay + 0.5f,
            "Terminator glow invalid");

        System.out.println("SENCLY_SKY_EPOCH_PASS");
    }
}
