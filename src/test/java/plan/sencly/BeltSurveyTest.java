package plan.sencly;

import static plan.sencly.BeltSurvey.*;

public final class BeltSurveyTest {
    public static void main(String[] args) {
        check(trace(0, i -> new Segment<>(i < 4 ? i+1 : null, i == 1 || i == 2)),
            new Report<>(4, 2, End.TERMINAL));
        check(trace(0, i -> i == 2 ? null : new Segment<>(i+1, false)),
            new Report<>(2, null, End.UNLOADED));
        check(trace(0, i -> new Segment<>((i+1)%3, false)),
            new Report<>(3, null, End.LOOP));
        check(trace(0, i -> new Segment<>(i+1, false)),
            new Report<>(32, null, End.LIMIT));

        // Downstream jam prioritization: multiple blocked belts -> lastJam is furthest downstream.
        check(trace(0, i -> new Segment<>(i < 8 ? i+1 : null, i == 0 || i == 2 || i == 5 || i == 7)),
            new Report<>(8, 7, End.TERMINAL));
        // Entire line back-pressured -> lastJam is the head of the stall, not the starting belt.
        check(trace(0, i -> new Segment<>(i < 6 ? i+1 : null, true)),
            new Report<>(6, 5, End.TERMINAL));
        // Only starting belt blocked -> lastJam stays at start.
        check(trace(0, i -> new Segment<>(i < 5 ? i+1 : null, i == 0)),
            new Report<>(5, 0, End.TERMINAL));
        // Back-pressured line reaching LIMIT -> lastJam is the 32nd belt (index 31).
        check(trace(0, i -> new Segment<>(i+1, true)),
            new Report<>(32, 31, End.LIMIT));
        // Blocked belts before an unloaded chunk -> preserves furthest known downstream jam.
        check(trace(0, i -> i == 4 ? null : new Segment<>(i+1, i == 0 || i == 2)),
            new Report<>(4, 2, End.UNLOADED));

        // Loop detection with blocked belts: pure cycle with multiple jams picks furthest in traversal order.
        check(trace(0, i -> new Segment<>((i+1)%3, i == 0 || i == 2)),
            new Report<>(3, 2, End.LOOP));
        check(trace(0, i -> new Segment<>((i+1)%3, i == 1)),
            new Report<>(3, 1, End.LOOP));
        // Lasso (entry belt feeding into a 3-belt cycle: 0 -> 1 -> 2 -> 3 -> 1) with blocked belts.
        check(trace(0, i -> new Segment<>(i == 3 ? 1 : i+1, i == 0 || i == 2)),
            new Report<>(4, 2, End.LOOP));
        check(trace(0, i -> new Segment<>(i == 3 ? 1 : i+1, i == 0)),
            new Report<>(4, 0, End.LOOP));

        // Non-belt at start never registers as a belt jam.
        check(trace(0, i -> new Segment<>(null, true)),
            new Report<>(0, null, End.TERMINAL));
    }
    private static void check(Report<Integer> actual, Report<Integer> expected) {
        if (!actual.equals(expected)) throw new AssertionError(actual + " != " + expected);
    }
}
