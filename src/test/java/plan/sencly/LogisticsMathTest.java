package plan.sencly;

import java.util.*;
import static plan.sencly.LogisticsMath.*;

public final class LogisticsMathTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        check(!sharesNetwork(a,true,b,false)&&!sharesNetwork(null,true,a,true)&&sharesNetwork(a,true,b,true));
        check(sharesNetwork(a,false,a,false));
        check(canDispatchAt(Long.MIN_VALUE,0)&&!canDispatchAt(20,39)&&canDispatchAt(20,40));
        check(lane("  枢纽/Line_A 7!#$").equals("枢纽/Line_A 7"));
        check(lane("x".repeat(81)).length()==MAX_LANE);
        check(priority(1,0,10000)>priority(5,9999,10000));
        check(Vehicle.WARP.fuel(0)==192000&&Vehicle.DRONE.fuel(100)>Vehicle.DRONE.fuel(20));
        check(Vehicle.WARP.duration(20)>Vehicle.VESSEL.duration(20));
        check(Vehicle.VESSEL.payload(true,false)==4000&&Vehicle.SHUTTLE.payload(true,true)==0);
        check(Vehicle.VESSEL.payload(false,true)==2*VESSEL_BATCH);
        check(progress(20,40,45)==1&&progress(20,40,25)==.25&&progress(20,40,19)==0);
        var rng=new Random(8119);
        for(int i=0;i<75000;i++){
            int count=rng.nextInt(16001),reserve=rng.nextInt(16001),stock=rng.nextInt(16001);
            int target=rng.nextInt(16001),room=16000-stock,pending=rng.nextInt(16001);
            int min=1+rng.nextInt(128),capacity=1+rng.nextInt(4000);
            int n=amount(count,reserve,stock,target,room,pending,min,capacity);
            int expected=Math.min(capacity,Math.min(count-reserve,Math.min(target-stock,room)-pending));
            check(n==(expected<min?0:expected));
        }
        System.out.println("Dispatch reserves, in-flight demand, fair lanes, public sharing and freight");
    }
}
