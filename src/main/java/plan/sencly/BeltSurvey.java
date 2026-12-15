package plan.sencly;

import java.util.HashSet;
import java.util.function.Function;

/** Follow only single-output belts. No inventory reads or simulated transfers. */
final class BeltSurvey {
    static final int LIMIT = 32;
    enum End { TERMINAL, UNLOADED, LOOP, LIMIT }
    record Segment<P>(P next, boolean blocked) {}
    record Report<P>(int count, P lastJam, End end) {}

    // A null segment means unloaded, a null next means a non-belt.
    static <P> Report<P> trace(P pos, Function<P, Segment<P>> sample) {
        var seen = new HashSet<P>();
        P jam = null;
        int count = 0;
        while (count < LIMIT) {
            if (!seen.add(pos)) return new Report<>(count, jam, End.LOOP);
            Segment<P> belt = sample.apply(pos);
            if (belt == null) return new Report<>(count, jam, End.UNLOADED);
            if (belt.next() == null) return new Report<>(count, jam, End.TERMINAL);
            // Back pressure can block a whole line. Prefer the downstream obstruction.
            if (belt.blocked()) jam = pos;
            pos = belt.next();
            count++;
        }
        return new Report<>(count, jam, End.LIMIT);
    }
}
