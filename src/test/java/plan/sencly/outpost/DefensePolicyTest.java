package plan.sencly.outpost;

import static plan.sencly.outpost.DefensePolicy.*;

public final class DefensePolicyTest {
    static void check(boolean ok,String why) { if(!ok)throw new AssertionError(why); }
    public static void main(String[] args) {
        check(pressure(false,false,false)==CLEAR,"clear");
        check(pressure(true,false,true)==CORE && pressure(false,true,true)==CORE,"core load before arc");
        check(pressure(false,false,true)==CLOSE,"arc reserve");
        check(corePriority(CLEAR,0,200)==-1 && weaponPriority(CLEAR,true,1)==-1,"ordinary grid settings");
        check(corePriority(CORE,199,200)==0 && corePriority(CORE,200,200)==-1,"relay reserve releases priority");
        check(corePriority(CORE,19999,20000)==0 && corePriority(CLOSE,20000,20000)==-1,"dome releases before full");
        check(weaponPriority(CLOSE,true,64)==1 && weaponPriority(CORE,true,65)==2
            && weaponPriority(CORE,false,1)==2,"only nearby arcs are secondary");
        check(inputLimit(CLEAR,false,26*26)==Integer.MAX_VALUE && interval(CLEAR,false,26*26)==1,"normal operation");
        check(inputLimit(CLOSE,true,64)==Integer.MAX_VALUE && inputLimit(CORE,true,64)==32,"close arc priority");
        check(inputLimit(CORE,false,64)<32 && inputLimit(CORE,true,65)<32,"laser or remote arc cannot claim close priority");
        for(int p:new int[]{CORE,CLOSE}) {
            int last=0,limit=Integer.MAX_VALUE;
            for(int r:new int[]{7,12,24}) {
                int wait=interval(p,false,r*r),fe=inputLimit(p,false,r*r);
                check(wait>last && fe>0 && fe<limit,"distance band "+r);
                check(cooled(0,Long.MIN_VALUE,35*wait) && cooled(40,50,wait),"first shot or world reset");
                check(!cooled(10+8*wait-1,10,8*wait) && cooled(10+8*wait,10,8*wait),"laser cooldown");
                last=wait;limit=fe;
            }
        }
        Gate inlet=new Gate();
        check(inlet.admit(20,6,100,true)==6 && inlet.admit(20,6,4,false)==4,"simulation consumed FE");
        check(inlet.admit(20,6,10,true)==2 && inlet.admit(20,6,10,false)==2 && inlet.admit(20,6,10,false)==0,
            "multiple sides bypassed cap");
        check(inlet.admit(21,6,10,false)==6,"next tick budget");
        Object wave=new Object();
        Patrol patrol=new Patrol();
        int now=0;
        for(int wait:new int[]{5,10,20,20,20}) {
            check(patrol.due(now,wave,false),"missed scheduled scan");
            patrol.missed(now,5,20);
            check(!patrol.due(now+wait-1,wave,false),"idle scan too soon");
            now+=wait;
        }
        check(patrol.due(now,wave,false),"idle cap");
        patrol.missed(now,5,20);
        check(patrol.due(now,wave,true),"close threat");
        patrol.missed(now,5,20);
        check(patrol.due(now,new Object(),false),"new wave");
        patrol.found();
        check(patrol.due(0,wave,false),"clock rollback");
        System.out.println("SENCLY_OUTPOST_POWER_PATROL_PASS");
    }
}
