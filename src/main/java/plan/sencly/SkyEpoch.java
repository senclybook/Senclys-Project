package plan.sencly;

/**
 * Pure-Java progression model and dusk/terminator lighting math for the "Sky Evolution" (天穹演进)
 * visual system. Zero Minecraft dependencies so all milestone rules and lighting curves are unit-tested offline.
 */
public final class SkyEpoch {
    public static final int FLAG_BEACONS        = 1 << 0; // Stage 1: Orbital survey satellites
    public static final int FLAG_ORBIT_RING     = 1 << 1; // Stage 2: Low-orbit ring & orbital drydock
    public static final int FLAG_FREIGHT        = 1 << 2; // Stage 3: Planetary/orbital freight streams
    public static final int FLAG_STAR_LANES     = 1 << 3; // Stage 4: Solar sail band & interstellar star-lanes
    public static final int FLAG_DYSON_LATTICE  = 1 << 4; // Stage 5: Dual-inclination Dyson shell lattice
    public static final int FLAG_STELLAR_AURORA = 1 << 5; // Stage 6: Endgame stellar aurora & singularity halo

    public record State(int stage, int flags, int systems, int sails, int nodes, int collectors) {
        public static final State EMPTY = new State(0, 0, 1, 0, 0, 0);

        public boolean has(int flag) {
            return (flags & flag) != 0;
        }

        public int compactHash() {
            int h = stage;
            h = h * 31 + flags;
            h = h * 31 + systems;
            h = h * 31 + Math.min(sails, 4096);
            h = h * 31 + Math.min(nodes, 256);
            h = h * 31 + Math.min(collectors, 64);
            return h;
        }
    }

    private SkyEpoch() {}

    /**
     * Evaluates the team's visual sky evolution from O(1) progression markers.
     * Independent feature flags ensure out-of-order milestones still appear immediately in the sky.
     */
    public static State evaluate(
            boolean researchTower,
            boolean orbitalSurveyTech,
            boolean shipyard,
            boolean interstellarFlightTech,
            boolean alienLanding,
            boolean planetaryTower,
            boolean interstellarTower,
            boolean secondSystem,
            boolean neutronSystem,
            boolean dysonSwarmTech,
            boolean antimatterTech,
            boolean starReactor,
            int totalSails,
            int totalBuiltNodes,
            int totalCollectors) {
        int sails = Math.max(0, totalSails);
        int nodes = Math.max(0, totalBuiltNodes);
        int collectors = Math.max(0, totalCollectors);

        int flags = 0;
        if (researchTower || orbitalSurveyTech || shipyard || interstellarFlightTech) {
            flags |= FLAG_BEACONS;
        }
        if (shipyard || interstellarFlightTech || alienLanding || planetaryTower || interstellarTower) {
            flags |= FLAG_ORBIT_RING;
        }
        if (alienLanding || planetaryTower || interstellarTower || collectors > 0) {
            flags |= FLAG_FREIGHT;
        }
        if (interstellarTower || secondSystem || neutronSystem || sails > 0) {
            flags |= FLAG_STAR_LANES;
        }
        if (nodes > 0 || dysonSwarmTech || starReactor) {
            flags |= FLAG_DYSON_LATTICE;
        }
        if (starReactor || (antimatterTech && (neutronSystem || nodes > 0))) {
            flags |= FLAG_STELLAR_AURORA;
        }

        // Highest unlocked landmark epoch (0..6) for milestone announcement & progression readout
        int stage = 0;
        if ((flags & FLAG_BEACONS) != 0) stage = 1;
        if ((flags & FLAG_ORBIT_RING) != 0) stage = 2;
        if ((flags & FLAG_FREIGHT) != 0) stage = 3;
        if ((flags & FLAG_STAR_LANES) != 0) stage = 4;
        if ((flags & FLAG_DYSON_LATTICE) != 0) stage = 5;
        if ((flags & FLAG_STELLAR_AURORA) != 0) stage = 6;

        int systems = 1;
        if (alienLanding || planetaryTower) systems = 2;
        if (secondSystem || interstellarTower) systems = 3;
        if (neutronSystem) systems = 4;

        return new State(stage, flags, systems, sails, nodes, collectors);
    }

    /**
     * Smoothly maps sun elevation {@code sunY in [-1, 1]} to night visibility factor in {@code [0, 1]}:
     * 0.0 at high noon, ramping up smoothly through sunset/twilight to 1.0 at full night.
     */
    public static float nightFactor(double sunY) {
        double t = (0.28 - sunY) / 0.50;
        if (t <= 0.0) return 0.0f;
        if (t >= 1.0) return 1.0f;
        return (float) (t * t * (3.0 - 2.0 * t));
    }

    /**
     * Computes orbital ring terminator lighting for a ring segment given {@code sunY} and
     * {@code segmentDotSun in [-1, 1]} (dot product of segment direction with sun direction).
     * Segments slipping into planetary shadow glow brightly with artificial port/beacon lights.
     */
    public static float duskRingGlow(double sunY, double segmentDotSun) {
        float night = nightFactor(sunY);
        double shadow = Math.clamp((0.25 - segmentDotSun) / 0.65, 0.0, 1.0);
        double smoothShadow = shadow * shadow * (3.0 - 2.0 * shadow);
        float glow = (float) Math.clamp(0.18 + 0.52 * night + 0.45 * smoothShadow * (0.35 + 0.65 * night), 0.0, 1.0);
        return glow;
    }
}
