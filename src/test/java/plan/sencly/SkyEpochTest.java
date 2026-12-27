package plan.sencly;

/** Standalone JDK 21 offline unit test for {@link SkyEpoch}. */
public final class SkyEpochTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        // 1. Fresh world starts cleanly at stage 0 with zero sky flags
        var s0 = SkyEpoch.evaluate(false, false, false, false, false, false, false, false, false, false, false, false, 0, 0, 0);
        check(s0.stage() == 0 && s0.flags() == 0 && s0.systems() == 1, "Expected empty stage 0: " + s0);

        // 2. Stage 1: Matrix Research Tower unlocks orbital survey beacons
        var s1 = SkyEpoch.evaluate(true, false, false, false, false, false, false, false, false, false, false, false, 0, 0, 0);
        check(s1.stage() == 1 && s1.has(SkyEpoch.FLAG_BEACONS) && !s1.has(SkyEpoch.FLAG_ORBIT_RING), "Expected stage 1: " + s1);

        // 3. Stage 2: Shipyard unlocks orbital ring & drydock silhouette
        var s2 = SkyEpoch.evaluate(true, true, true, false, false, false, false, false, false, false, false, false, 0, 0, 0);
        check(s2.stage() == 2 && s2.has(SkyEpoch.FLAG_ORBIT_RING) && !s2.has(SkyEpoch.FLAG_FREIGHT), "Expected stage 2: " + s2);

        // 4. Stage 3: Alien landing unlocks freight streams & 2 systems
        var s3 = SkyEpoch.evaluate(true, true, true, true, true, false, false, false, false, false, false, false, 0, 0, 0);
        check(s3.stage() == 3 && s3.has(SkyEpoch.FLAG_FREIGHT) && s3.systems() == 2, "Expected stage 3: " + s3);

        // 5. Stage 4: Solar sails or Interstellar Tower / 2nd system unlocks star-lanes
        var s4 = SkyEpoch.evaluate(true, true, true, true, true, true, true, true, false, false, false, false, 120, 0, 2);
        check(s4.stage() == 4 && s4.has(SkyEpoch.FLAG_STAR_LANES) && s4.systems() == 3 && s4.sails() == 120 && s4.collectors() == 2,
            "Expected stage 4: " + s4);

        // 6. Stage 5: Built Dyson nodes unlock Dyson lattice
        var s5 = SkyEpoch.evaluate(true, true, true, true, true, true, true, true, false, true, false, false, 300, 12, 4);
        check(s5.stage() == 5 && s5.has(SkyEpoch.FLAG_DYSON_LATTICE) && s5.nodes() == 12, "Expected stage 5: " + s5);

        // 7. Stage 6: Artificial Star or Neutron+Antimatter unlocks Stellar Aurora
        var s6 = SkyEpoch.evaluate(true, true, true, true, true, true, true, true, true, true, true, true, 800, 40, 8);
        check(s6.stage() == 6 && s6.has(SkyEpoch.FLAG_STELLAR_AURORA) && s6.systems() == 4, "Expected stage 6: " + s6);

        // 8. Out-of-order safety: launching sails before building interstellar tower still sets FLAG_STAR_LANES
        var ooo = SkyEpoch.evaluate(false, false, false, false, false, false, false, false, false, false, false, false, 10, 0, 0);
        check(ooo.has(SkyEpoch.FLAG_STAR_LANES) && ooo.stage() == 4, "Out-of-order sails failed: " + ooo);

        // 9. Hash changes when sails/nodes/stage change
        check(s4.compactHash() != s5.compactHash() && s0.compactHash() != s1.compactHash(), "Hash collision");

        // 10. Night factor & terminator glow curve monotonicity and bounds
        float noon = SkyEpoch.nightFactor(0.95);
        float dusk = SkyEpoch.nightFactor(0.0);
        float midnight = SkyEpoch.nightFactor(-0.95);
        check(noon == 0.0f && dusk > 0.3f && dusk < 0.8f && midnight == 1.0f, "Night curve invalid");

        float litDay = SkyEpoch.duskRingGlow(0.8, 0.9);
        float darkNight = SkyEpoch.duskRingGlow(-0.6, -0.8);
        check(litDay >= 0.0f && litDay <= 1.0f && darkNight >= 0.0f && darkNight <= 1.0f && darkNight > litDay + 0.5f,
            "Terminator glow invalid: day=" + litDay + " night=" + darkNight);

        System.out.println("SENCLY_SKY_EPOCH_PASS");
    }
}
