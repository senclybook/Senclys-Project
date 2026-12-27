package plan.sencly.outpost;

import java.util.*;
import static plan.sencly.outpost.RaidForecast.*;

public final class RaidForecastTest {
    static void check(boolean ok,String why) { if(!ok)throw new AssertionError(why); }
    public static void main(String[] args) {
        check(seconds(FIRST)==10 && seconds(BETWEEN)==9 && seconds(1)==1 && seconds(4)==1 && seconds(5)==2,"countdown");
        check(bearing(0,-14)==0 && bearing(14,0)==90 && bearing(0,14)==180 && bearing(-14,0)==270,"bearing");
        check(compass(359)==0 && compass(22)==0 && compass(23)==1 && compass(337)==7 && compass(338)==0,"compass");
        check(wave(false,false,1,65535).equals(List.of(new Contact(3,PATROL),new Contact(11,PATROL))),"standard landing");
        check(wave(true,false,1,65535).stream().map(Contact::site).toList().equals(List.of(3,8,13)),"surge landing");
        check(wave(true,false,5,65535).getFirst().model()==LEADER,"home leader");
        check(wave(true,true,5,65535).stream().map(Contact::model).toList().equals(
            List.of(OVERLORD,BREAKER,PATROL,GUARD,BREAKER,RUNNER,GUARD,BREAKER)),"offworld final wave");
        check(wave(false,true,2,65535).get(1).model()==BREAKER,"offworld breaker");
        check(wave(false,false,2,65535).stream().allMatch(c->c.model()==PATROL),"home patrol");
        check(wave(true,true,1,0).isEmpty() && wave(false,false,4,1).isEmpty(),"no valid landing");
        for(int mask=1;mask<=65535;mask++) {
            var contacts=wave(true,true,5,mask);
            int used=0;
            for(var c:contacts) {
                check((mask & (1<<c.site()))!=0,"blocked landing");
                used|=1<<c.site();
            }
            check(contacts.size()==8 && Integer.bitCount(used)==Math.min(8,Integer.bitCount(mask)),"duplicate before capacity");
        }
        for(int pad=0;pad<16;pad++) {
            int x=dx(pad),z=dz(pad);
            check(distance(x,z)==14,"landing radius");
            check(Math.abs(Math.IEEEremainder(bearing(x,z)-(90+pad*22.5),360))<3,"bearing uses rounded terrain");
        }
        System.out.println("SENCLY_OUTPOST_FORECAST_PASS masks=65536");
    }
}
