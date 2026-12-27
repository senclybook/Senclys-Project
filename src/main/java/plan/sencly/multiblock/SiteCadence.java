package plan.sencly.multiblock;

/** Tick clocks only. Never persisted or used to authorize production. */
public final class SiteCadence {
    private SiteCadence() {}

    static final class Retry {
        private int delay;
        private long last;

        void reset() { delay = 0; }
        boolean requested() { return delay == 0; }
        boolean due(long now) { return requested() || now < last || now - last >= delay; }

        void failed(long now) {
            if (now < last) reset();
            delay = delay == 0 ? 20 : Math.min(200, 2 * delay);
            last = now;
        }
    }

    /** Publish the first transition immediately, then coalesce subsequent display changes. */
    public static final class Lamp {
        private long last;
        private boolean initialized;

        public boolean allow(long now) {
            if (initialized && now >= last && now - last < 20) return false;
            last = now;
            initialized = true;
            return true;
        }
    }
}
