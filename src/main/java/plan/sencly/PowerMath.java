package plan.sencly;

/** Pure generation & storage formulas for TieredPower (zero Minecraft runtime dependencies). */
public final class PowerMath {
    private PowerMath() {}

    public static final int WIND_CAP = 16_000, WIND_PUSH = 80;
    public static final int SOLAR_CAP = 24_000, SOLAR_PUSH = 80;
    public static final int THERMAL_CAP = 64_000, THERMAL_RATE = 180, THERMAL_PUSH = 240;
    public static final int CELL_CAP = 200_000, CELL_TRANSFER = 400;
    public static final int EXCHANGER_CAP = 200_000, EXCHANGER_RATE = 400;

    // Reassign unused shares before touching capability state; one real call per sink.
    static int[] allocateEnergy(int offered, int[] caps) {
        int remaining = Math.max(0, offered);
        int[] amounts = new int[caps.length];
        for (int i = 0; i < caps.length; i++) {
            int cap = Math.max(0, caps[i]);
            amounts[i] = Math.min(cap, Math.ceilDiv(remaining, caps.length - i));
            remaining -= amounts[i];
        }
        for (int i = 0; i < caps.length && remaining > 0; i++) {
            int extra = Math.min(remaining, Math.max(0, caps[i] - amounts[i]));
            amounts[i] += extra;
            remaining -= extra;
        }
        return amounts;
    }

    static int exchangerBudget(long tick, long now, int used) {
        return tick == now ? Math.max(0, EXCHANGER_RATE - used) : EXCHANGER_RATE;
    }

    /** Fuel-free wind curve: 24 FE/t at Y<=64 scaling linearly to 64 FE/t at Y>=160, +10% rain, +25% thunder. */
    public static int windOutput(int y, boolean openSky, boolean raining, boolean thundering) {
        if (!openSky) return 0;
        int clampedY = Math.clamp(y, 64, 160);
        int base = 24 + (clampedY - 64) * 40 / 96;
        if (thundering) return base * 5 / 4;
        if (raining) return base * 11 / 10;
        return base;
    }

    /** Clean daytime solar curve: 48 FE/t clear, 24 FE/t rain, 12 FE/t thunder, 0 at night or covered. */
    public static int solarOutput(boolean openSky, boolean isDay, boolean raining, boolean thundering) {
        if (!openSky || !isDay) return 0;
        if (thundering) return 12;
        if (raining) return 24;
        return 48;
    }
}
