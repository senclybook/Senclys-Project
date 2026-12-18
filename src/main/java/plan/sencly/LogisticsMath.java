package plan.sencly;

/**
 * Pure-Java routing, energy cost, and fleet throughput math for Post-Titanium GTNH Multiblock
 * Planetary Logistics Stations (PLS, DSP-style compact 3x3 spire: hub + shaft + 3x3 dish deck + 1x1 mast, no pedestal) and Interstellar Logistics Stations (ILS, 7x7x8 starport).
 * Zero Minecraft/NeoForge imports for fast offline unit testing.
 */
public final class LogisticsMath {
    private LogisticsMath() {}

    public static final int MAX_CHANNELS = 16;
    public static final int PLS_CAPACITY = 200_000;
    public static final int PLS_MAX_IN = 800;
    public static final int ILS_CAPACITY = 600_000;
    public static final int ILS_MAX_IN = 2_000;

    public static final int DRONE_BATCH = 8;      // items per drone per dispatch
    public static final int VESSEL_BATCH = 16;    // items per interstellar vessel per dispatch
    public static final int MAX_DRONES = 16;
    public static final int MAX_VESSELS = 8;

    public static final int PLANETARY_BASE_FE = 500;
    public static final int PLANETARY_FE_PER_BLOCK = 8;
    public static final int PLANETARY_MAX_FE = 8_000;
    public static final int INTERSTELLAR_TRIP_FE = 12_000;

    public enum Mode {
        STORAGE("仓储"),
        SUPPLY("供应"),
        DEMAND("需求");

        public final String label;
        Mode(String label) { this.label = label; }

        public Mode next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public static Mode byOrdinal(int idx) {
            Mode[] all = values();
            return (idx >= 0 && idx < all.length) ? all[idx] : STORAGE;
        }
    }

    /** Only actual home deliveries from a team's own off-world mines count toward its receipt. */
    static int recordTitanium(int received, int accepted, java.util.UUID source, java.util.UUID destination,
                              String from, String to) {
        if (accepted <= 0 || source == null || !source.equals(destination) || !"minecraft:overworld".equals(to)
                || !("stellaris:moon".equals(from) || "stellaris:mars".equals(from))) return received;
        return Math.clamp((long) received + accepted, 0, VESSEL_BATCH);
    }

    public static int clampChannel(int ch) {
        if (ch < 1) return MAX_CHANNELS;
        if (ch > MAX_CHANNELS) return 1;
        return ch;
    }

    /** Computes FE required for one planetary drone dispatch over a 3D Euclidean distance. */
    public static int planetaryEnergyCost(double distanceBlocks) {
        if (distanceBlocks <= 0.0) return PLANETARY_BASE_FE;
        long raw = Math.round(PLANETARY_BASE_FE + distanceBlocks * PLANETARY_FE_PER_BLOCK);
        return (int) Math.min(PLANETARY_MAX_FE, Math.max(PLANETARY_BASE_FE, raw));
    }

    /** Computes FE required for one dispatch between two towers (same-dim = drone, cross-dim = vessel). */
    public static int dispatchEnergyCost(boolean sameDimension, double distanceBlocks) {
        return sameDimension ? planetaryEnergyCost(distanceBlocks) : INTERSTELLAR_TRIP_FE;
    }

    static boolean canDispatchAt(long lastDispatch, long now) {
        return lastDispatch == Long.MIN_VALUE || now < lastDispatch || now - lastDispatch >= 20;
    }

    /** Computes maximum item count moved in one dispatch based on available fleet units. */
    public static int batchSize(boolean sameDimension, int drones, int vessels) {
        if (sameDimension) {
            int d = Math.clamp(drones, 0, MAX_DRONES);
            return d * DRONE_BATCH;
        }
        int v = Math.clamp(vessels, 0, MAX_VESSELS);
        return v * VESSEL_BATCH;
    }

    static boolean sharesNetwork(java.util.UUID source, boolean sourcePublic,
                                 java.util.UUID destination, boolean destinationPublic) {
        return source != null && destination != null
            && (source.equals(destination) || sourcePublic && destinationPublic);
    }

    /** Checks whether a supply tower can serve a demand tower under DSP channel + scope rules. */
    public static boolean canRoute(
            boolean supplyFormed, Mode supplyMode, int supplyChannel, boolean supplyInterstellar, String supplyDim,
            boolean demandFormed, Mode demandMode, int demandChannel, boolean demandInterstellar, String demandDim,
            int availableDrones, int availableVessels) {
        if (!supplyFormed || !demandFormed) return false;
        if (supplyMode != Mode.SUPPLY || demandMode != Mode.DEMAND) return false;
        if (supplyChannel != demandChannel || supplyChannel < 1 || supplyChannel > MAX_CHANNELS) return false;
        boolean sameDim = supplyDim != null && supplyDim.equals(demandDim);
        if (sameDim) {
            return availableDrones > 0;
        }
        // Cross-dimension shipping strictly requires BOTH towers to be Interstellar Logistics Towers (ILS) + >=1 vessel!
        return supplyInterstellar && demandInterstellar && availableVessels > 0;
    }
}
