package plan.sencly;

import java.util.*;

/** Dispatch rules. Quantities for sealed media are in mB. */
public final class LogisticsMath {
    private LogisticsMath(){}
    public static final int PLS_CAPACITY=240_000,ILS_CAPACITY=1_200_000;
    public static final int PLS_MAX_IN=4000,ILS_MAX_IN=16000;
    public static final int DRONE_BATCH=16,VESSEL_BATCH=32,MAX_DRONES=16,MAX_VESSELS=8;
    public static final int SHORT_RANGE=96,LOCAL_RANGE=768,EXTENDED_RANGE=2048;
    public static final int MAX_LANE=20;
    public enum Mode{
        STORAGE,SUPPLY,DEMAND;
        Mode next(){return values()[(ordinal()+1)%values().length];}
        public static Mode byOrdinal(int n){return n==1?SUPPLY:n==2?DEMAND:STORAGE;}
        public String key(){return "freight.sencly.mode_"+ordinal();}
    }
    public enum Vehicle{
        SHUTTLE,DRONE,VESSEL,WARP;
        boolean vessel(){return ordinal()>=2;}
        int payload(boolean fluid,boolean autonomy){
            if(this==SHUTTLE)return fluid?0:64;
            return (fluid?(vessel()?4000:1000):(vessel()?VESSEL_BATCH:DRONE_BATCH))*(autonomy?2:1);
        }
        int fuel(double distance){
            return switch(this){
                case SHUTTLE->0;
                case DRONE->500+8*(int)Math.ceil(Math.clamp(distance,0.0,EXTENDED_RANGE));
                case VESSEL->48000;
                case WARP->192000;
            };
        }
        int landing(){return switch(this){case SHUTTLE->0;case DRONE->64;case VESSEL->1000;case WARP->4000;};}
        int duration(double distance){
            return switch(this){
                case SHUTTLE->64+(int)Math.ceil(1.8*distance);
                case DRONE->80+(int)Math.ceil(.78*distance);
                case VESSEL->440;
                case WARP->800;
            };
        }
    }
    /** A service age of one minute outranks one priority step. */
    public static long priority(int priority,long since,long now){
        return Math.clamp(priority,0,5)*1200L+Math.max(0,now-since);
    }
    public static int amount(int available,int reserve,int existing,int target,int space,
                             int pending,int minimum,int payload){
        long free=Math.min(Math.max(0L,(long)target-existing),Math.max(0,space))-Math.max(0,pending);
        long surplus=Math.max(0L,(long)available-Math.max(0,reserve));
        long n=Math.min(free,Math.min(payload,surplus));
        return n<Math.max(1,minimum)?0:(int)n;
    }
    static boolean sharesNetwork(UUID a,boolean openA,UUID b,boolean openB){
        return a!=null&&b!=null&&(a.equals(b)||openA&&openB);
    }
    static boolean canDispatchAt(long last,long now){
        return last==Long.MIN_VALUE||now<last||now-last>=20;
    }
    public static String lane(String text){
        if(text==null)return "";
        var clean=new StringBuilder();
        text.strip().codePoints().filter(i->Character.isLetterOrDigit(i)||" _-./".indexOf(i)>=0)
            .limit(MAX_LANE).forEach(clean::appendCodePoint);
        return clean.toString().strip();
    }
    public static double progress(long start,long finish,long now){
        return finish<=start?1:Math.clamp((now-start)/(double)(finish-start),0,1);
    }
}
