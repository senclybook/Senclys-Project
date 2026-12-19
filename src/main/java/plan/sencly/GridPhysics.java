package plan.sencly;

/** Integer FE at the boundary. All internal loss fractions are in ten-thousandths. */
public final class GridPhysics {
    private GridPhysics() {}
    public static final int AMPS=8, UNIT=10_000, EFFICIENCY=9_600;
    public static int voltage(int band) {
        if (band<0||band>3) throw new IllegalArgumentException("invalid distribution band");
        return 125<<(2*band);
    }
    public static int rating(int band){return AMPS*voltage(band);}
    public static int current(int load,int band){
        return Math.ceilDiv(Math.max(0,load),voltage(band));
    }
    public static int efficiency(int distance,int band,boolean insulated){
        if(distance<=1) return UNIT;
        int slope=insulated?1:switch(band){case 0->12;case 1->6;case 2->3;default->2;};
        return UNIT-(int)Math.min(2500L,(long)slope*(distance-1));
    }
    public static int deliver(int sent,int efficiency){
        return (int)((long)Math.max(0,sent)*efficiency/UNIT);
    }
    /** Round upstream cost up, so partial acceptance and repeated simulation cannot mint energy. */
    public static int required(int accepted,int efficiency){
        return (int)Math.min(Integer.MAX_VALUE,Math.ceilDiv((long)Math.max(0,accepted)*UNIT,efficiency));
    }

    /** One budget for every feeder on a connected circuit, irrespective of the number of sides. */
    static final class Meter {
        final int rating;
        long tick=Long.MIN_VALUE, tripUntil=Long.MIN_VALUE;
        int used,loss,heat,offered;
        boolean mismatch,surveyed;
        Meter(int band){rating=rating(band);}
        int remaining(long gameTick){
            if(gameTick<tripUntil) return 0;
            return gameTick==tick?rating-used:rating;
        }
        void advance(long now){
            if(tick==now)return;
            if(tick==now-1 && offered>rating+rating/4 && used>=rating*9/10)heat++;
            else heat=Math.max(0,heat-2);
            used=loss=offered=0;
            mismatch=surveyed=false;
            tick=now;
            if(heat>=60){tripUntil=now+100;heat=0;}
        }
        void request(long now,int amount){
            advance(now);
            if(now>=tripUntil)offered=(int)Math.min(2L*rating,(long)offered+amount);
        }
        void record(long now,int debit,int credit){
            advance(now);
            if(debit<credit||credit<0||debit>remaining(now)) throw new IllegalArgumentException("invalid grid transfer");
            used+=debit;loss+=debit-credit;
        }
    }
}
