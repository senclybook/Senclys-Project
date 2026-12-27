package plan.sencly;

/**
 * Pure-Java model for "Sky Evolution" (天穹演进) strictly coupled 1-to-1 to REAL player actions,
 * built structures, live in-flight freight, deployed orbital collectors, visited star systems,
 * and live Dyson Swarm sails/nodes. Zero fake decorations for unbuilt or unvisited milestones.
 */
public final class SkyEpoch {
    public record State(
            int stage,         // Highest achieved real epoch (0..6) for milestone announcement
            int satellites,    // 0..3 real orbital survey satellites
            int ringArcs,      // 0=none, 1=1/3 drydock construction arc, 2=2/3 planetary arc, 3=full 360° ring
            int activeFlights, // Live in-flight drones/vessels from FreightNetwork (0 = no freight streaks!)
            int visitedLanes,  // 0..3 real visited star-system routes (alien_landing, second_system, neutron_system)
            int sails,         // Live unexpired solar sails across team's Dyson rings (0 = no sail band!)
            int builtNodes,    // Real completed Dyson structural nodes (0 = no Dyson lattice!)
            int totalSlots,    // Total sockets across active Dyson rings (drives real arc completion ratio)
            int collectors,    // Real deployed Gas Giant Orbital Collectors (0 = no collector trails!)
            boolean starReactor // True ONLY after actually building & operating the 9x9x9 Artificial Star
    ) {
        public static final State EMPTY = new State(0, 0, 0, 0, 0, 0, 0, 0, 0, false);

        public boolean anyVisible() {
            return satellites > 0 || ringArcs > 0 || activeFlights > 0 || visitedLanes > 0
                || sails > 0 || builtNodes > 0 || collectors > 0 || starReactor;
        }

        public float dysonCompletion() {
            if (builtNodes <= 0) return 0.0f;
            int denom = Math.max(Math.max(12, totalSlots), builtNodes);
            return Math.clamp((float) builtNodes / denom, 0.06f, 1.0f);
        }

        public int compactHash() {
            int h = stage;
            h = h * 31 + satellites;
            h = h * 31 + ringArcs;
            h = h * 31 + Math.min(activeFlights, 32);
            h = h * 31 + visitedLanes;
            h = h * 31 + Math.min(sails, 4096);
            h = h * 31 + Math.min(builtNodes, 256);
            h = h * 31 + Math.min(totalSlots, 512);
            h = h * 31 + Math.min(collectors, 64);
            h = h * 31 + (starReactor ? 1 : 0);
            return h;
        }
    }

    private SkyEpoch() {}

    /**
     * Evaluates the sky strictly from real executed player milestones and live world counts.
     * Unlocking tech nodes alone NEVER spawns fake orbital structures or unvisited star-lanes.
     */
    public static State evaluate(
            boolean researchTowerFormed,
            boolean chartSurveyed,
            boolean shipyardTested,
            boolean orbitDeparted,
            boolean alienLanded,
            boolean droneDelivered,
            boolean secondSystemVisited,
            boolean neutronSystemVisited,
            boolean stellarDelivered,
            boolean starReactorOperated,
            int liveFlights,
            int liveSails,
            int liveBuiltNodes,
            int totalRingSlots,
            int deployedCollectors) {
        int flights = Math.max(0, liveFlights);
        int sails = Math.max(0, liveSails);
        int nodes = Math.max(0, liveBuiltNodes);
        int slots = Math.max(0, totalRingSlots);
        int collectors = Math.max(0, deployedCollectors);

        // 1. Survey satellites: earned strictly by real tower, chart survey & shipyard test
        int satellites = 0;
        if (researchTowerFormed) satellites++;
        if (chartSurveyed) satellites++;
        if (shipyardTested || orbitDeparted) satellites++;

        // 2. Orbital ring construction arcs: grows ONLY as real orbital/logistics infrastructure operates
        int ringArcs = 0;
        if (shipyardTested || orbitDeparted) ringArcs = 1;
        if (ringArcs >= 1 && (alienLanded || droneDelivered)) ringArcs = 2;
        if (ringArcs >= 2 && (stellarDelivered || collectors > 0 || nodes > 0)) ringArcs = 3;

        // 3. Visited star-lanes: 1 lane per genuinely visited exoplanet / star system tier
        int visitedLanes = 0;
        if (alienLanded) visitedLanes = 1;
        if (secondSystemVisited) visitedLanes = Math.max(visitedLanes, 2);
        if (neutronSystemVisited) visitedLanes = 3;

        // 4. Highest real milestone epoch (0..6) for celebratory progression banner
        int stage = 0;
        if (satellites > 0) stage = 1;
        if (ringArcs >= 1) stage = 2;
        if (flights > 0 || collectors > 0 || droneDelivered || alienLanded) stage = Math.max(stage, 3);
        if (sails > 0 || secondSystemVisited || stellarDelivered) stage = Math.max(stage, 4);
        if (nodes > 0) stage = Math.max(stage, 5);
        if (starReactorOperated) stage = 6;

        return new State(stage, satellites, ringArcs, flights, visitedLanes, sails, nodes, slots, collectors, starReactorOperated);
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
     * {@code segmentDotSun in [-1, 1]}. Dark-side segments ignite with cyan-gold port lights at dusk/night.
     */
    public static float duskRingGlow(double sunY, double segmentDotSun) {
        float night = nightFactor(sunY);
        double shadow = Math.clamp((0.25 - segmentDotSun) / 0.65, 0.0, 1.0);
        double smoothShadow = shadow * shadow * (3.0 - 2.0 * shadow);
        return (float) Math.clamp(0.18 + 0.52 * night + 0.45 * smoothShadow * (0.35 + 0.65 * night), 0.0, 1.0);
    }
}
