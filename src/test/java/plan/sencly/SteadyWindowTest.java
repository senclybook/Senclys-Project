package plan.sencly;

import java.util.Random;

/** Runs without a game, world, client or open screen. */
public final class SteadyWindowTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static void main(String[] args) {
        var line = new SteadyWindow();
        var other = new SteadyWindow();
        for (int sec = 0; sec < 60; sec++) {
            line.add(sec, 4, 0);
            line.add(sec, 0, 2);
        }
        check(line.steadySeconds(59, 120) == 59, "open second included");
        line.add(60, 0, 8);
        check(line.steadySeconds(60, 120) == 60, "open second displaced first second");
        check(line.totalProduced(60) == 240 && line.totalConsumed(60) == 120, "totals");
        check(line.steadySeconds(60, 121) == 0, "rounded target down");
        check(line.steadySeconds(61, 120) == 0, "ignored consumption");
        check(other.steadySeconds(60, 1) == 0, "shared state");
        check(line.steadySeconds(180, 120) == 0 && line.totalProduced(180) == 0, "idle time credited");

        var pulse = new SteadyWindow();
        pulse.add(0, 120, 0);
        check(pulse.steadySeconds(60, 120) == 0, "one burst sustained a minute");
        var gaps = new SteadyWindow();
        for (int sec = 0; sec < 60; sec++) gaps.add(sec, sec == 16 ? 0 : sec == 10 ? 2 : 1, 0);
        check(gaps.totalProduced(60) == 60 && gaps.steadySeconds(60, 60) < 60,
            "offset gap slipped through six fixed buckets");
        var matrix = new SteadyWindow();
        for (int sec = 0; sec < 60; sec += 7) matrix.add(sec, 4, 0);
        check(matrix.steadySeconds(60, 24) == 60, "normal seven-second batch rejected");
        matrix.add(1, 1, 0);
        check(matrix.totalProduced(2) == 1 && matrix.steadySeconds(61, 24) == 0, "clock reset");
        var large = new SteadyWindow();
        for (int sec = 0; sec < 60; sec++) large.add(sec, Integer.MAX_VALUE, 0);
        check(large.steadySeconds(60, Integer.MAX_VALUE) == 60 &&
              large.totalProduced(60) == Integer.MAX_VALUE, "overflow");

        // Compare the ring buffer with a direct sum over every full sliding interval.
        int[] amounts = new int[4000];
        var random = new Random(23064);
        var history = new SteadyWindow();
        for (int now = 0; now < amounts.length; now++) {
            int input = random.nextInt(4), output = random.nextInt(9);
            history.add(now, output, input);
            amounts[now] = output - input;
            int target = 1 + random.nextInt(180), expected = 0;
            for (int age = 10; age <= Math.min(60, now); age++) {
                int sum = 0;
                for (int i = now - age; i < now - age + 10; i++) sum += amounts[i];
                if (sum * 60 < 10 * target) break;
                expected = age;
            }
            check(history.steadySeconds(now, target) == expected, "wrong progress at " + now);
        }
        System.out.println("Steady telemetry verified, including 4000 sliding-window comparisons");
    }
}
