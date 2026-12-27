package plan.sencly.outpost;

/** Local load shedding. No FE transfers between unrelated cables or inventories. */
final class DefensePolicy {
    static final int CLEAR=0, CLOSE=1, CORE=2, RELAY_COST=25, RELAY_RESERVE=200;
    static int pressure(boolean shieldLow, boolean relayLow, boolean closeLow) {
        return shieldLow || relayLow ? CORE : closeLow ? CLOSE : CLEAR;
    }
    static boolean close(boolean arc,double distanceSq) { return arc && distanceSq<=8*8; }
    static int corePriority(int pressure,int stored,int reserve) {
        return pressure!=CLEAR && stored<reserve ? 0 : -1;
    }
    static int weaponPriority(int pressure,boolean arc,double distanceSq) {
        return pressure==CLEAR ? -1 : close(arc,distanceSq) ? 1 : 2;
    }
    static int interval(int pressure,boolean arc,double distanceSq) {
        if (pressure==CLEAR || close(arc,distanceSq)) return 1;
        return (pressure==CORE?2:1)*(distanceSq<=8*8?2:distanceSq<=16*16?3:4);
    }
    static int inputLimit(int pressure,boolean arc,double distanceSq) {
        if (pressure==CLEAR) return Integer.MAX_VALUE;
        if (close(arc,distanceSq)) return pressure==CORE?32:Integer.MAX_VALUE;
        return 24/interval(pressure,arc,distanceSq);
    }
    static boolean cooled(long now,long shot,int wait) {
        return shot==Long.MIN_VALUE || now<shot || now-shot>=wait;
    }

    /** Accounting is shared across every cable face. Simulations never consume the tick allowance. */
    static final class Gate {
        private long tick=Long.MIN_VALUE;
        private int accepted;
        int admit(long now,int limit,int request,boolean simulate) {
            int used=tick==now?accepted:0;
            int n=Math.max(0,Math.min(request,limit-used));
            if (!simulate && n>0) { tick=now; accepted=used+n; }
            return n;
        }
    }

    /** A new raid/wave or imminent breach cancels a previous search miss. */
    static final class Patrol {
        private long due,last;
        private int period;
        private Object group;
        boolean due(long now,Object wave,boolean wake) {
            if(group!=wave || now<last || wake) { group=wave; period=0; }
            return period==0 || now>=due;
        }
        void found() { period=0; }
        void missed(long now,int min,int max) {
            period=period==0?min:Math.min(max,2*period);
            last=now;
            due=now+period;
        }
    }
}
