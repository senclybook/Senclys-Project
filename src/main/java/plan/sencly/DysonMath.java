package plan.sencly;

/**
 * Pure-Java math for the mid-game Dyson Swarm (EM-Rail Ejector + Orbiting Solar Sails + Ray Receiver).
 * Zero Minecraft imports so every formula can be unit-tested offline.
 */
public final class DysonMath {
    private DysonMath() {}

    /** Mid-game Dyson Swarm solar-sail capacity (foundation before future Dyson Shell frames & antimatter). */
    public static final int MAX_SWARM_SAILS = 400;

    /** EM-Rail Ejector power draw & shot timing: 300 FE/t * 40 ticks = 12,000 FE per solar sail launched. */
    public static final int EJECTOR_CAPACITY = 64_000;
    public static final int EJECTOR_RATE = 300;
    public static final int EJECTOR_CYCLE_TICKS = 40;
    public static final int EJECTOR_ENERGY_PER_SHOT = EJECTOR_RATE * EJECTOR_CYCLE_TICKS;

    /** Ray Receiver internal buffer & output curve (scales smoothly with active solar sails in orbit). */
    public static final int RECEIVER_CAPACITY = 256_000;
    public static final int RECEIVER_BASE_OUTPUT = 160;
    public static final int RECEIVER_PER_SAIL = 16;
    public static final int RECEIVER_MAX_OUTPUT = 6_400;
    public static final int RECEIVER_MAX_BOOSTED = 9_600;
    /** Active reception ticks per Graviton Lens (10 minutes at 20 TPS). */
    public static final int LENS_DURATION_TICKS = 12_000;

    /**
     * Standard Ray Receiver output (FE/t) without Graviton Lens focus.
     * Returns 0 if sky is blocked or no solar sails are orbiting the star yet.
     */
    public static int rayReceiverOutput(int activeSails, boolean canSeeSky) {
        return rayReceiverOutput(activeSails, canSeeSky, false);
    }

    /**
     * Ray Receiver output (FE/t), optionally boosted 1.5x by an active Graviton Lens (up to 9,600 FE/t).
     */
    public static int rayReceiverOutput(int activeSails, boolean canSeeSky, boolean lensBoosted) {
        if (!canSeeSky || activeSails <= 0) return 0;
        int clamped = Math.min(activeSails, MAX_SWARM_SAILS);
        int base = Math.min(RECEIVER_MAX_OUTPUT, RECEIVER_BASE_OUTPUT + clamped * RECEIVER_PER_SAIL);
        return lensBoosted ? Math.min(RECEIVER_MAX_BOOSTED, (base * 3) / 2) : base;
    }

    /** Normalized 0..1 visual density for the 3D orbiting Solar Sail Ring around the star in star_space. */
    public static float ringVisualDensity(int activeSails) {
        if (activeSails <= 0) return 0.0f;
        int clamped = Math.min(activeSails, MAX_SWARM_SAILS);
        return Math.min(1.0f, 0.15f + 0.85f * clamped / (float) MAX_SWARM_SAILS);
    }

    /** Percentage (0..100) toward full mid-game Dyson Swarm saturation. */
    public static int swarmProgressPercent(int activeSails) {
        if (activeSails <= 0) return 0;
        return Math.clamp((activeSails * 100) / MAX_SWARM_SAILS, 0, 100);
    }
}
