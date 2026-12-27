package plan.sencly;

import static plan.sencly.GridPhysics.*;

public final class GridPhysicsTest {
    private static void check(boolean ok){ if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        for(int invalid:new int[]{-1,0,64001,Integer.MAX_VALUE}){
            try{inletMark(invalid);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        for (int band=0;band<4;band++) {
            int rated=rating(band);
            check(minimumBand(rated)==band&&minimumBand(band==0?1:rating(band-1)+1)==band);
            check(inletMark(rated).equals(new String[]{"Mk.I","Mk.II","Mk.III","Mk.IV"}[band]));
            check(rated==(1000<<(2*band)) && current(rated,band)==8 && current(rated+1,band)==9);
            for(int span:new int[]{1,2,32,128,1024,Integer.MAX_VALUE}) {
                int eff=efficiency(span,band,false);
                check(eff<=efficiency(span,band,true) && eff>=7500);
                for (int n=0;n<=rated;n++) {
                    int wanted=deliver(n,eff);
                    int bill=required(wanted,eff);
                    check(bill<=n && wanted<=bill && deliver(bill,eff)==wanted);
                    if(bill>0)check(deliver(bill-1,eff)<wanted);
                }
            }
            check(deliver(rated,EFFICIENCY)==rated*96/100);
            Meter m=new Meter(band);
            for(int tick=0;tick<1200;tick++) {
                m.request(tick,rated);
                for(int side=0;side<8;side++)m.record(tick,rated/8,rated/8);
                check(m.remaining(tick)==0 && m.used==rated && m.heat==0);
            }
            try{m.record(1199,1,1); throw new AssertionError();}catch(IllegalArgumentException expected){}
            try{m.record(1199,0,1); throw new AssertionError();}catch(IllegalArgumentException expected){}
            m.watch().snapshot(1200);
            for(int t=1200;t<1260;t++) {
                m.request(t,Integer.MAX_VALUE);
                m.record(t,rated,rated-5);
                m.trace(false,false,true,rated,rated-5);
            }
            m.advance(1260);
            check(m.remaining(1260)==0 && m.tripUntil==1360 && m.remaining(1359)==0 && m.remaining(1360)==rated);
            int[] log=m.watch().snapshot(1260);
            for (int i=0;i<60;i++)check(log[i]==rated && log[60+i]==5 && log[120+i]==0);
            check(log[180]==60*rated && log[181]==0);
            m.advance(1360);
            check(java.util.Arrays.stream(m.watch().snapshot(1360)).sum()==0);
            m.advance(1461);
            check(m.history==null);
        }
    }
}
