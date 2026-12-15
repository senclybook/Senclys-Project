package plan.sencly;

/** Standalone unit check for PowerMath generation & storage formulas (no Minecraft runtime needed). */
public final class PowerMathTest {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        check(java.util.Arrays.equals(PowerMath.allocateEnergy(100, new int[]{100,1}), new int[]{99,1}), "returned unused FE share");
        check(java.util.Arrays.equals(PowerMath.allocateEnergy(100, new int[]{1,100}), new int[]{1,99}), "sink order cannot lose FE");
        check(java.util.Arrays.equals(PowerMath.allocateEnergy(5, new int[]{9,9,9}), new int[]{2,2,1}), "even FE shares");
        check(PowerMath.exchangerBudget(4,4,275)==125 && PowerMath.exchangerBudget(4,5,400)==400,
            "external energy budget shares tick and restores following tick");

        // Wind curve: blocked sky = 0, Y<=64 = 24 FE/t, Y>=160 = 64 FE/t, rain +10%, thunder +25%.
        check(PowerMath.windOutput(120, false, false, false) == 0, "wind needs open sky");
        check(PowerMath.windOutput(40, true, false, false) == 24, "wind clamped low altitude");
        check(PowerMath.windOutput(64, true, false, false) == 24, "wind sea level");
        check(PowerMath.windOutput(112, true, false, false) == 44, "wind mid altitude");
        check(PowerMath.windOutput(160, true, false, false) == 64, "wind peak altitude");
        check(PowerMath.windOutput(240, true, false, false) == 64, "wind clamped high altitude");
        check(PowerMath.windOutput(160, true, true, false) == 70, "wind rain bonus");
        check(PowerMath.windOutput(160, true, true, true) == 80, "wind thunder bonus");

        // Solar curve: sky + day = 48 FE/t, rain = 24, thunder = 12, night/covered = 0.
        check(PowerMath.solarOutput(false, true, false, false) == 0, "solar needs open sky");
        check(PowerMath.solarOutput(true, false, false, false) == 0, "solar zero at night");
        check(PowerMath.solarOutput(true, true, false, false) == 48, "solar clear day");
        check(PowerMath.solarOutput(true, true, true, false) == 24, "solar rain");
        check(PowerMath.solarOutput(true, true, true, true) == 12, "solar thunder");

        // Capacity & transfer invariants
        check(PowerMath.THERMAL_RATE == 180 && PowerMath.THERMAL_PUSH == 240, "thermal rates");
        check(PowerMath.EXCHANGER_RATE == 400 && PowerMath.CELL_CAP == 200_000, "exchanger rates");
        check(PowerMath.CELL_CAP % PowerMath.EXCHANGER_RATE == 0, "cell charges cleanly in exact ticks");
        System.out.println("PASS: wind altitude/weather curves, solar sky/day curves, thermal & exchanger invariants");
    }
}
