package plan.sencly;

import java.util.UUID;
import static plan.sencly.DysonLedger.*;

public final class DysonLedgerTest {
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args){
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        var home=new SectorAtlas.Star(0,"AO110",1100,0,0,3);
        var far=new SectorAtlas.Star(1,"BI381",1900,0,0,5);
        var data=new DysonLedger();
        data.unowned=new Legacy(400,600,120,200);
        check(data.get(a,0,0)==null,"read caused adoption");
        check(data.adopt(a,home,10)&&!data.adopt(b,home,11),"one time");
        int count=0;
        for(int i=0;i<home.orbits();i++){
            Ring r=data.get(a,0,i);
            if(r!=null)count+=r.built();
        }
        check(count==120&&data.get(a,0,0).sails()==400,"full historical balance");
        check(data.get(b,0,0)==null&&data.get(a,1,0)==null,"team and system isolation");
        var r=data.open(b,far,2);
        check(r!=null&&r.draw(200,45,712)&&r.longitude==352,"orbit design");
        check(!r.draw(1000,15,90)&&!r.draw(200,91,0)&&r.radius==200,"invalid edit");
        check(r.capacity()>400&&r.slots()>0,"sector capacity");
        r.target(3,true);
        for(int k=0;k<3;k++)check(r.launch(100*k,false),"paid launch");
        check(!r.launch(350,true)&&r.expire(r.life()-1)==0,"not expired");
        check(r.expire(r.life())==1&&r.expire(r.life())==0,"same batch charged twice");
        check(!r.launch(r.life(),false)&&r.launch(r.life(),true),"automatic top-up");
        check(!r.draw(199,12,14),"may not move occupied orbit");
        check(r.recoverSails()==1&&r.recoverSails()==0,"deconstruction");
        check(r.designate(0,-1,false),"first socket");
        int cost=r.pending().remaining();
        check(cost>1,"large radius cost");
        for(int k=0;k<cost;k++)check(r.rocket(),"frame payment");
        check(!r.rocket()&&r.built()==1,"overpayment");
        check(r.quote(r.slots()/2,0)==null,"long jump");
        check(r.designate(3,0,false),"nearby extension");
        int c=r.pending().cost();
        check(c>cost,"span surcharge");
        while(r.pending()!=null)check(r.rocket(),"extension");
        check(r.remove(0)<0,"load bearing");
        int before=r.power();
        for(int t=0;t<DysonMath.SERVICE_INTERVAL;t++)r.used();
        check(r.power()<before&&r.repair(0)&&r.repair(3)&&r.power()==before,"service");
        check(!r.repair(0)&&r.remove(3)==c/2&&r.remove(3)<0,"refund once");
        check(r.remove(0)==cost/2&&r.built()==0&&r.power()==0,"empty project");
        check(data.open(a,home,3)==null&&data.open(null,far,0)==null,"invalid key");
        System.out.println("Old accounts, paid frame positions, wear, top-up, maintenance and refunds");
    }
}
