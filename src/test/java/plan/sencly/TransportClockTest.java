package plan.sencly;

public final class TransportClockTest {
    private static void check(boolean ok){if(!ok) throw new AssertionError();}
    public static void main(String[] args){
        for (int rate:new int[]{4,8,16}) for(long origin:new long[]{-20,0,3,1024,10_000_000_007L}) {
            int packets=0;
            for(long t=origin;t<origin+1200;t++){
                long prev=TransportClock.previous(t,rate);
                int stride=TransportClock.duration(prev,rate);
                check(TransportClock.due(prev,rate) && TransportClock.due(prev+stride,rate));
                check(prev<=t && t<prev+stride);
                if(TransportClock.due(t,rate))packets++;
                float start=TransportClock.fraction(t,prev,rate);
                float end=TransportClock.fraction(t+1,prev,rate);
                check(start>=0 && start<end && end<=1);
                check((start==0)==(t==prev) && (end==1)==TransportClock.due(t+1,rate));
                for(int frame=1;frame<=10;frame++){
                    float draw=TransportClock.fraction(t+frame/10.0,prev,rate);
                    check(draw>=start && draw<=end);start=draw;
                }
            }
            check(packets==60*rate);
        }
    }
}
