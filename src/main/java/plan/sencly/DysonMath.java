package plan.sencly;

/**
 * Pure-Java math for the mid-game Dyson Swarm (EM-Rail Ejector + Orbiting Solar Sails + Ray Receiver).
 * Zero Minecraft imports so every formula can be unit-tested offline.
 */
public final class DysonMath {
    private DysonMath() {}

    /** Mid-game Dyson Swarm solar-sail capacity (foundation before Dyson Shell frames & shell panels). */
    public static final int MAX_SWARM_SAILS = 400;

    /** Dyson Sphere structural shell capacity: nodes 1..30 build meridian/equatorial ribs, 31..120 fill solar panels! */
    public static final int MAX_SHELL_NODES = 120;
    public static final int SHELL_FRAME_NODES = 30;

    /** Vertical Launching Silo power draw & launch timing: 800 FE/t * 60 ticks = 48,000 FE per carrier rocket. */
    public static final int SILO_CAPACITY = 128_000;
    public static final int SILO_RATE = 800;
    public static final int SILO_CYCLE_TICKS = 60;
    public static final int SILO_ENERGY_PER_SHOT = SILO_RATE * SILO_CYCLE_TICKS;

    /** EM-Rail Ejector power draw & shot timing: 300 FE/t * 40 ticks = 12,000 FE per solar sail launched. */
    public static final int EJECTOR_CAPACITY = 64_000;
    public static final int EJECTOR_RATE = 300;
    public static final int EJECTOR_CYCLE_TICKS = 40;
    public static final int EJECTOR_ENERGY_PER_SHOT = EJECTOR_RATE * EJECTOR_CYCLE_TICKS;

    /** Ray Receiver internal buffer & output curve (scales across both Dyson Swarm sails and Sphere shell nodes). */
    public static final int RECEIVER_CAPACITY = 512_000;
    public static final int RECEIVER_BASE_OUTPUT = 160;
    public static final int RECEIVER_PER_SAIL = 16;
    public static final int RECEIVER_PER_NODE = 160;
    public static final int RECEIVER_MAX_OUTPUT = 6_400;
    public static final int RECEIVER_MAX_BOOSTED = 9_600;
    public static final int RECEIVER_SPHERE_MAX_OUTPUT = 25_600;
    public static final int RECEIVER_SPHERE_MAX_BOOSTED = 38_400;
    /** Active reception ticks per Graviton Lens (10 minutes at 20 TPS). */
    public static final int LENS_DURATION_TICKS = 12_000;

    /**
     * Standard Ray Receiver output (FE/t) without Graviton Lens focus (swarm only).
     * Returns 0 if sky is blocked or no solar sails are orbiting the star yet.
     */
    public static int rayReceiverOutput(int activeSails, boolean canSeeSky) {
        return rayReceiverOutput(activeSails, 0, canSeeSky, false);
    }

    /**
     * Ray Receiver output (FE/t), optionally boosted 1.5x by an active Graviton Lens (swarm only).
     */
    public static int rayReceiverOutput(int activeSails, boolean canSeeSky, boolean lensBoosted) {
        return rayReceiverOutput(activeSails, 0, canSeeSky, lensBoosted);
    }

    /**
     * Full Ray Receiver output (FE/t) combining orbiting Solar Sails (up to 6,400 FE/t)
     * and Dyson Sphere Shell structure nodes (up to +19,200 FE/t = 25,600 FE/t standard / 38,400 FE/t boosted).
     */
    public static int rayReceiverOutput(int activeSails, int activeNodes, boolean canSeeSky, boolean lensBoosted) {
        if (!canSeeSky) return 0;
        int sails = Math.min(Math.max(0, activeSails), MAX_SWARM_SAILS);
        int nodes = Math.min(Math.max(0, activeNodes), MAX_SHELL_NODES);
        if (sails <= 0 && nodes <= 0) return 0;
        int swarmPart = sails > 0 ? Math.min(RECEIVER_MAX_OUTPUT, RECEIVER_BASE_OUTPUT + sails * RECEIVER_PER_SAIL) : 0;
        int shellPart = nodes * RECEIVER_PER_NODE;
        int base = Math.min(RECEIVER_SPHERE_MAX_OUTPUT, swarmPart + shellPart);
        int cap = nodes > 0 ? RECEIVER_SPHERE_MAX_BOOSTED : RECEIVER_MAX_BOOSTED;
        return lensBoosted ? Math.min(cap, (base * 3) / 2) : base;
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

    /** Normalized 0..1 structural frame progress (nodes 1..30 build the twin meridian + equatorial arches). */
    public static float shellFrameProgress(int activeNodes) {
        if (activeNodes <= 0) return 0.0f;
        return Math.min(1.0f, activeNodes / (float) SHELL_FRAME_NODES);
    }

    /** Normalized 0..1 solar shell panel fill progress (nodes 31..120 populate photovoltaic megastructure plates). */
    public static float shellPanelProgress(int activeNodes) {
        if (activeNodes <= SHELL_FRAME_NODES) return 0.0f;
        return Math.min(1.0f, (activeNodes - SHELL_FRAME_NODES) / (float) (MAX_SHELL_NODES - SHELL_FRAME_NODES));
    }

    /** Percentage (0..100) toward full Dyson Sphere megastructure completion. */
    public static int shellProgressPercent(int activeNodes) {
        if (activeNodes <= 0) return 0;
        return Math.clamp((activeNodes * 100) / MAX_SHELL_NODES, 0, 100);
    }
}
