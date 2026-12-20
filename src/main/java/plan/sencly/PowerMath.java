package plan.sencly;

/** Pure generation & storage formulas for TieredPower (zero Minecraft runtime dependencies). */
public final class PowerMath {
    private PowerMath() {}

    public static final int WIND_CAP = 16_000, WIND_PUSH = 80;
    public static final int SOLAR_CAP = 24_000, SOLAR_PUSH = 80;
    public static final int THERMAL_CAP = 64_000, THERMAL_RATE = 180, THERMAL_PUSH = 240;
    public static final int CELL_CAP = 200_000, CELL_TRANSFER = 400;
    public static final int EXCHANGER_CAP = 200_000, EXCHANGER_RATE = 400;

    /** Split an integer budget proportionally. The caller rotates the order each tick. */
    static int[] allocateEnergy(int offered, int[] caps) {
        return allocateEnergy(offered,caps,0);
    }
    static int[] allocateEnergy(int offered,int[] caps,long epoch){
        int[] out=new int[caps.length];
        long total=0;
        for(int cap:caps)total+=Math.max(cap,0);
        if(total==0||offered<=0)return out;
        int left=(int)Math.min(total,offered),start=Math.floorMod(epoch,caps.length);
        for(int i=0;i<caps.length&&left>0;i++){
            int k=(start+i)%caps.length;
            if(caps[k]<=0)continue;
            out[k]=(int)((long)caps[k]*left/total);
            total-=caps[k];left-=out[k];
        }
        return out;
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
