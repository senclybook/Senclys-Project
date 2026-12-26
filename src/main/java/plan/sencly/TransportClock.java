package plan.sencly;

/** Global 20 Hz clock. Four, eight and sixteen items per second without rounding periods. */
final class TransportClock {
    private TransportClock() {}
    static boolean due(long tick, int rate) {
        int phase=Math.floorMod(tick,20);
        return phase*rate/20 != Math.floorDiv((phase-1)*rate,20);
    }
    static long previous(long time,int rate) {
        while(!due(time,rate)) time--;
        return time;
    }
    static int duration(long time,int rate) {
        int length=1;
        while(!due(time+length,rate)) length++;
        return length;
    }
    static float fraction(double time,long since,int rate) {
        return (float)Math.clamp((time-since)/duration(since,rate),0,1);
    }
}
