package plan.sencly.research;

import java.util.*;

/**
 * Repeatable post-universe_matrix deep-space research tracks.
 * Pure Java so cost scaling and bonus math can be unit-tested offline.
 */
public final class InfiniteTech {
    public static final String GATE = "universe_matrix";
    public static final int MAX_LEVEL = 1000;

    public enum Track {
        MINING_YIELD("mining_yield", 15, 200, "sencly:mining_field"),
        LOGISTICS_SPEED("logistics_speed", 15, 200, "sencly:logistics_vessel"),
        RAY_FOCUS("ray_focus", 12, 200, "sencly:ray_receiver"),
        LAB_OVERCLOCK("lab_overclock", 20, 200, "sencly:matrix_lab");

        public final String id;
        public final int stepPercent;
        public final int baseCost;
        public final String icon;

        Track(String id, int stepPercent, int baseCost, String icon) {
            this.id = id;
            this.stepPercent = stepPercent;
            this.baseCost = baseCost;
            this.icon = icon;
        }

        public String titleKey() { return "infinite.sencly." + id; }
        public String detailKey() { return "infinite.sencly." + id + ".detail"; }

        /** Deep-space matrix cost for upgrading from {@code currentLevel} to {@code currentLevel + 1}. */
        public int nextDeepSpaceCost(int currentLevel) {
            int lvl = Math.max(0, Math.min(currentLevel, MAX_LEVEL));
            return baseCost * (lvl + 1);
        }

        public ResearchTree.Cost nextCost(int currentLevel) {
            return new ResearchTree.Cost(0, 0, 0, 0, 0, nextDeepSpaceCost(currentLevel));
        }

        /** Total percentage bonus at {@code level} (e.g., 15, 30, 45...). */
        public int bonusPercent(int level) {
            return Math.max(0, level) * stepPercent;
        }

        /**
         * Extra item count rolled for MINING_YIELD (guarantees floor(pct/100) plus probabilistic remainder).
         * {@code roll0to99} must be in [0, 99].
         */
        public int extraYield(int level, int roll0to99) {
            int pct = bonusPercent(level);
            if (pct <= 0) return 0;
            return pct / 100 + (roll0to99 < (pct % 100) ? 1 : 0);
        }

        /** Scaled positive integer value (e.g., payload capacity, ray output, lab speed) with minimum +1 when level>0. */
        public int scale(int base, int level) {
            if (base <= 0 || level <= 0) return base;
            long scaled = (long) base * (100L + bonusPercent(level)) / 100L;
            return (int) Math.min(Integer.MAX_VALUE, Math.max(base + 1L, scaled));
        }
    }

    private static final Map<String, Track> BY_ID;
    static {
        var map = new LinkedHashMap<String, Track>();
        for (Track t : Track.values()) map.put(t.id, t);
        BY_ID = Collections.unmodifiableMap(map);
    }

    private InfiniteTech() {}

    public static Track byId(String id) { return BY_ID.get(id); }
    public static Collection<Track> all() { return BY_ID.values(); }
}
