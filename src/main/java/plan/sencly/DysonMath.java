package plan.sencly;

import java.util.*;

/** Conservative energy arithmetic. Optical efficiencies are expressed in thousandths. */
public final class DysonMath{
    private DysonMath(){}
    static final int EJECTOR_CAPACITY=128000,EJECTOR_RATE=1200,EJECTOR_CYCLE_TICKS=40;
    static final int SILO_CAPACITY=512000,SILO_RATE=4000,SILO_CYCLE_TICKS=100;
    static final int RECEIVER_CAPACITY=2048000,RECEIVER_RATE=64000,LENS_DURATION_TICKS=12000;
    static final int CONTINUITY=400;
    static final long SERVICE_INTERVAL=72000L;
    public static int nominalRadius(int orbit){return 118+orbit*38;}
    static int sockets(int radius){return Math.clamp((int)Math.round(radius/2.5),36,128);}
    static int span(int a,int b,int slots){
        int gap=Math.abs(a-b);return Math.min(gap,slots-gap);
    }
    static int capacity(int radius,int completed,int luminosity){
        return Math.min(12000,4*radius+completed*14+(luminosity-1000)/3);
    }
    static long lifetime(int radius,int luminosity){
        long base=196000L*radius/150;
        return Math.clamp(1200*(base*1250/luminosity/1200),72000L,360000L);
    }
    static int structureCost(int radius,int span,int built){
        return 1+Math.max(0,(radius-100)/55)+Math.max(0,span-1)+built/16;
    }
    static int raw(int radius,int luminosity,int sails,int maintainedNodes,int links){
        long collectingArea=Math.max(0,sails)*24L+Math.max(0,maintainedNodes)*1000L+Math.max(0,links)*180L;
        return (int)Math.min(4_000_000L,collectingArea*luminosity*135/(1000L*radius));
    }
    public record Path(int angle,int air,int distance,int tracking,int signal,boolean visible){
        int efficiency(){
            long a=visible?(long)angle*air*distance*tracking*signal:0;
            return (int)(a/1_000_000_000_000L);
        }
        int delivered(int photons){return (int)(Math.max(0,photons)*(long)efficiency()/1000);}
        int request(int spare){
            int k=efficiency();
            return k==0||spare<=0?0:(int)Math.min(RECEIVER_RATE,Math.ceilDiv((long)spare*1000,k));
        }
    }
    public static Path optics(boolean clear,double sun,double orbit,int atmosphere,int continuity,
                              boolean lens,boolean relay,boolean rain,boolean storm){
        double altitude=Math.clamp(sun,0,1);
        int angle=(int)Math.round(1000*Math.pow(altitude,lens?.38:.75));
        if(relay)angle=Math.max(angle,lens?560:300);
        int air=Math.clamp(1000-(int)((long)atmosphere*(lens?6:17)/100)-(storm?235:rain?115:0),200,1000);
        int distance=Math.clamp((int)Math.round(1_400_000/(880+Math.max(0,orbit)*.62)),380,1000);
        int tracking=lens?1000:780;
        int signal=600+400*Math.clamp(continuity,0,CONTINUITY)/CONTINUITY;
        return new Path(angle,air,distance,tracking,signal,clear);
    }
    /** Proportional allocation with a rotating remainder. No receiver can overdraw, even at 1 FE/t. */
    public static int[] split(int budget,int[] ask,long epoch){
        int[] share=new int[ask.length];
        long total=0;
        for(int n:ask)total+=Math.max(0,n);
        if(total==0||budget<=0)return share;
        int left=(int)Math.min(total,budget);
        int start=Math.floorMod(epoch,ask.length);
        for(int i=0;i<ask.length&&left>0;i++){
            int slot=(i+start)%ask.length;
            if(ask[slot]<=0)continue;
            share[slot]=(int)(ask[slot]*(long)left/total);
            total-=ask[slot];left-=share[slot];
        }
        return share;
    }
    /** A ring uses one inclination and one longitude. Advance is a function of game time only. */
    public record Point(double x,double y,double z){}
    public static Point point(double angle,double inclination,double longitude){
        double x=Math.cos(angle),d=Math.sin(angle),y=d*Math.sin(inclination),z=d*Math.cos(inclination);
        return new Point(x*Math.cos(longitude)-z*Math.sin(longitude),y,z*Math.cos(longitude)+x*Math.sin(longitude));
    }
}
