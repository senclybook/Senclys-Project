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
    }
    private static void check(Report<Integer> actual, Report<Integer> expected) {
        if (!actual.equals(expected)) throw new AssertionError(actual + " != " + expected);
    }
}
