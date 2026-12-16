package plan.sencly;

/** Standalone offline unit test for mid-game Dyson Swarm power, lens lensing & 3D ring density math. */
public final class DysonMathTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        // 1. Blocked sky or zero sails must always produce 0 FE/t.
        check(DysonMath.rayReceiverOutput(0, true) == 0, "0 sails must output 0");
        check(DysonMath.rayReceiverOutput(100, false) == 0, "blocked sky must output 0");
        check(DysonMath.rayReceiverOutput(400, false, true) == 0, "blocked sky with lens must output 0");
        check(DysonMath.rayReceiverOutput(-5, true) == 0, "negative sails must output 0");

        // 2. Monotonic output scaling up to standard cap (6,400 FE/t) and lens-boosted cap (9,600 FE/t).
        int oneSail = DysonMath.rayReceiverOutput(1, true);
        int hundredSails = DysonMath.rayReceiverOutput(100, true);
        int fullSwarm = DysonMath.rayReceiverOutput(DysonMath.MAX_SWARM_SAILS, true);
        int overSwarm = DysonMath.rayReceiverOutput(DysonMath.MAX_SWARM_SAILS + 500, true);
        check(oneSail == 176, "1 sail should output 176 FE/t, got " + oneSail);
        check(hundredSails == 1760, "100 sails should output 1760 FE/t, got " + hundredSails);
        check(fullSwarm == DysonMath.RECEIVER_MAX_OUTPUT, "400 sails must hit 6400 FE/t cap, got " + fullSwarm);
        check(overSwarm == DysonMath.RECEIVER_MAX_OUTPUT, "excess sails must clamp at 6400 FE/t");
        check(oneSail < hundredSails && hundredSails < fullSwarm, "output must grow monotonically");

        // 3. Graviton Lens 1.5x focus bonus.
        check(DysonMath.rayReceiverOutput(100, true, true) == 2640, "100 sails with lens = 2640 FE/t");
        check(DysonMath.rayReceiverOutput(DysonMath.MAX_SWARM_SAILS, true, true) == DysonMath.RECEIVER_MAX_BOOSTED,
            "full swarm with lens = 9600 FE/t");

        // 4. Visual ring density & saturation percentage.
        check(DysonMath.ringVisualDensity(0) == 0.0f, "0 sails -> 0 visual density");
        check(DysonMath.ringVisualDensity(1) >= 0.15f, "first sail must already show sparse orbit ring");
        check(DysonMath.ringVisualDensity(DysonMath.MAX_SWARM_SAILS) == 1.0f, "full swarm -> 1.0 density");
        check(DysonMath.swarmProgressPercent(0) == 0 && DysonMath.swarmProgressPercent(200) == 50
            && DysonMath.swarmProgressPercent(400) == 100 && DysonMath.swarmProgressPercent(999) == 100,
            "swarm percentage bounds");

        // 5. Ejector & Vertical Silo shot budget + Dyson Sphere Shell megastructure power scaling.
        check(DysonMath.EJECTOR_ENERGY_PER_SHOT == 12_000, "12,000 FE per solar sail shot");
        check(DysonMath.SILO_ENERGY_PER_SHOT == 48_000, "48,000 FE per carrier rocket launch");
        check(DysonMath.rayReceiverOutput(0, 1, true, false) == 160, "1 shell node alone outputs 160 FE/t");
        check(DysonMath.rayReceiverOutput(DysonMath.MAX_SWARM_SAILS, DysonMath.MAX_SHELL_NODES, true, false) == DysonMath.RECEIVER_SPHERE_MAX_OUTPUT,
            "full swarm + full sphere shell = 25,600 FE/t");
        check(DysonMath.rayReceiverOutput(DysonMath.MAX_SWARM_SAILS, DysonMath.MAX_SHELL_NODES, true, true) == DysonMath.RECEIVER_SPHERE_MAX_BOOSTED,
            "full swarm + full sphere shell boosted = 38,400 FE/t");
        check(DysonMath.shellFrameProgress(0) == 0.0f && DysonMath.shellFrameProgress(30) == 1.0f
            && DysonMath.shellPanelProgress(30) == 0.0f && DysonMath.shellPanelProgress(120) == 1.0f
            && DysonMath.shellProgressPercent(60) == 50, "shell frame & panel progress curves");

        System.out.println("PASS: DysonMath (Dyson Swarm + Dyson Sphere Shell megastructure curves, Graviton Lens 1.5x & progress)");
    }
}
