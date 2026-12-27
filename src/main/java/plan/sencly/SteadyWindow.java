package plan.sencly;

import java.util.Arrays;

/** One team and one resource. Keep the open second separate from the 60 sealed seconds. */
final class SteadyWindow {
    static final int SECONDS = 60;
    private static final int SAMPLE = 10;
    private static final int SLOTS = SECONDS + 1;
    private final long[] stamped = new long[SLOTS];
    private final long[] produced = new long[SLOTS], consumed = new long[SLOTS];
    private long first = Long.MAX_VALUE, last = Long.MIN_VALUE;

    void add(long second, int output, int input) {
        if (output < 0 || input < 0) throw new IllegalArgumentException("Negative amount");
        if (second < last) {
            Arrays.fill(produced, 0);
            Arrays.fill(consumed, 0);
            first = second;
        }
        first = Math.min(first, second);
        last = second;
        int slot = Math.floorMod(second, SLOTS);
        if (stamped[slot] != second) {
            stamped[slot] = second;
            produced[slot] = consumed[slot] = 0;
        }
        produced[slot] += output;
        consumed[slot] += input;
    }

    private long net(long second) {
        int i = Math.floorMod(second, SLOTS);
        return stamped[i] == second ? produced[i] - consumed[i] : 0;
    }

    /** Read-only. Unobserved seconds count as zero, even if no dashboard was open. */
    int steadySeconds(long now, int targetPerMinute) {
        if (targetPerMinute <= 0) throw new IllegalArgumentException("Expected positive net rate");
        if (now <= first || now < last || now - last > SAMPLE) return 0;
        long net = 0;
        int verified = 0;
        // Batches take up to seven seconds. Verify each overlapping 10 s window,
        // working backwards from the last closed second. A burst cannot cover a gap.
        for (int age = 1; age <= SECONDS && now - age >= first; age++) {
            net += net(now - age);
            if (age > SAMPLE) net -= net(now - age + SAMPLE);
            if (age < SAMPLE) continue;
            if (net * SECONDS < (long) targetPerMinute * SAMPLE) break;
            verified = age;
        }
        return verified;
    }

    int totalProduced(long now) { return total(now, produced); }
    int totalConsumed(long now) { return total(now, consumed); }
    private int total(long now, long[] values) {
        long sum = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (stamped[i] < now && stamped[i] >= now - SECONDS) sum += values[i];
        }
        return (int) Math.min(Integer.MAX_VALUE, sum);
    }
}
