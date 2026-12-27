package plan.sencly;

import java.util.*;

public final class FreightRotationTest {
    private static void require(boolean condition,String what){
        if(!condition)throw new AssertionError(what);
    }
    public static void main(String[] args){
        var queue=new FreightMarket.Rotation<Integer>();
        for(int id=0;id<100;id++){queue.wake(id);queue.wake(id);}
        var served=new ArrayList<Integer>();
        for(int tick=0;tick<7;tick++){
            int first=served.size();
            queue.run(tick,(id,left)->{served.add(id);return 1;});
            queue.run(tick,(id,left)->{throw new AssertionError("second invocation reset budget");});
            require(served.size()-first<=16,"tower cap");
        }
        require(served.size()==100,"starvation");
        for(int i=0;i<100;i++)require(served.get(i)==i,"FIFO");
        queue.run(8,(id,left)->{throw new AssertionError("dormant offer retried");});
        for(int id=0;id<100;id++)queue.wake(id);
        int[] turns=new int[100];
        for(int tick=9;tick<109;tick++){
            int[] usage={0,0};
            queue.run(tick,(id,left)->{
                turns[id]++;usage[0]++;
                int matches=Math.min(left,1+id%3);
                usage[1]+=matches;
                queue.wake(id);
                return matches;
            });
            require(usage[0]<=16&&usage[1]==16,"under/over booked slice");
            for(int j=0;j<16;j++)require(queue.departure(tick),"short departure slice");
            require(!queue.departure(tick),"too many simultaneous launches");
        }
        var counts=Arrays.stream(turns).summaryStatistics();
        require(counts.getMin()>0&&counts.getMax()-counts.getMin()<=1,"unfair repeat dispatch");
        var waiting=new FreightMarket.Rotation<Integer>();
        waiting.wake(1);waiting.defer(1,120);waiting.wake(1);
        waiting.defer(2,120);waiting.remove(2);
        waiting.run(119,(id,left)->{throw new AssertionError("early cooldown");});
        int[] active={0};
        waiting.run(120,(id,left)->{active[0]+=id;return 0;});
        require(active[0]==1,"cooldown or removal");
        for(int i=0;i<100;i++)waiting.wake(i);
        for(int i=0;i<4;i++)require(waiting.backhaul(121),"backhaul budget");
        require(!waiting.backhaul(121),"backhaul monopolized schedule");
        active[0]=0;
        waiting.run(121,(id,left)->{active[0]++;return 0;});
        require(active[0]==12,"failed searches consumed no visit budget");
        System.out.println("100 suppliers, 7 ticks for first service, mixed tiers 100 ticks: "+counts);
    }
}
