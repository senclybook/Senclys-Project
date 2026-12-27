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
    /** The admission limit for one job applies to one inlet, before parallelism. */
    public static int minimumBand(int rate){
        if(rate>0)for(int band=0;band<=3;band++)if(rate<=rating(band))return band;
        throw new IllegalArgumentException("unsupported inlet rate: "+rate);
    }
    public static String inletMark(int rate){
        return switch(minimumBand(rate)){
            case 0 -> "Mk.I";
            case 1 -> "Mk.II";
            case 2 -> "Mk.III";
            default -> "Mk.IV";
        };
    }
    static int scaled(int base,int grade){
        if(base<0||grade<0||grade>3)throw new IllegalArgumentException("Invalid grid protocol");
        return Math.toIntExact((long)base*(AMPS+grade)/AMPS);
    }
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
        private final int nominal;
        private int sampledRating;
        int rating;
        long tick=Long.MIN_VALUE, tripUntil=Long.MIN_VALUE;
        int used,loss,heat,offered,charged,discharged,solar;
        // Keep the history only on circuits that have been inspected.
        History history;
        History watch(){
            if(history==null)history=new History();
            return history;
        }
        boolean mismatch,surveyed;
        Meter(int band){sampledRating=rating=nominal=rating(band);}
        void protocol(int grade){rating=scaled(nominal,grade);}
        int remaining(long gameTick){
            if(gameTick<tripUntil) return 0;
            return gameTick==tick?Math.max(0,rating-used):rating;
        }
        void advance(long now){
            if(tick==now)return;
            // A new research level must not retroactively change the previous tick's fuse test.
            if(tick==now-1 && offered>sampledRating+sampledRating/4 && used>=sampledRating*9/10)heat++;
            else heat=Math.max(0,heat-2);
            if(history!=null&&tick!=Long.MIN_VALUE){
                if(history.until<now)history=null;
                else history.append(tick,used,loss,charged,discharged,solar);
            }
            used=loss=offered=charged=discharged=solar=0;
            mismatch=surveyed=false;
            tick=now;
            if(heat>=60){tripUntil=now+100;heat=0;}
        }
        void request(long now,int amount){
            advance(now);
            sampledRating=rating;
            if(now>=tripUntil)offered=(int)Math.min(2L*rating,(long)offered+amount);
        }
        void record(long now,int debit,int credit){
            advance(now);
            if(debit<credit||credit<0||debit>remaining(now)) throw new IllegalArgumentException("invalid grid transfer");
            used+=debit;loss+=debit-credit;
        }
        void trace(boolean fromBank,boolean toBank,boolean daylight,int debit,int credit){
            if(fromBank)discharged+=debit;
            if(toBank)charged+=credit;
            if(daylight)solar+=debit;
        }
    }

    static final class History{
        static final int LENGTH=60;
        long until;
        private final long[] stamp=new long[LENGTH];
        private final int[] input=new int[LENGTH],loss=new int[LENGTH],charge=new int[LENGTH],
            bank=new int[LENGTH],solar=new int[LENGTH];
        History(){java.util.Arrays.fill(stamp,Long.MIN_VALUE);}
        void append(long tick,int used,int lost,int charged,int discharged,int daylight){
            int i=Math.floorMod(tick,LENGTH);
            stamp[i]=tick;input[i]=used;loss[i]=lost;charge[i]=charged;bank[i]=discharged;solar[i]=daylight;
        }
        /** Exclude the tick currently being routed. Empty ticks remain zero, including after a disconnection. */
        int[] snapshot(long now){
            until=now+100;
            int[] out=new int[LENGTH*3+2];
            for(int i=0;i<LENGTH;i++){
                long time=now-LENGTH+i;int k=Math.floorMod(time,LENGTH);
                if(stamp[k]!=time)continue;
                out[i]=input[k];out[i+LENGTH]=loss[k];out[i+2*LENGTH]=bank[k];
                out[LENGTH*3]+=input[k]-charge[k];out[LENGTH*3+1]+=input[k]-bank[k]-solar[k];
            }
            return out;
        }
    }
}
