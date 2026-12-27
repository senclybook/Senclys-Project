package plan.sencly;

import java.util.*;
import plan.sencly.FreightSlots.SteadySupply;
import static plan.sencly.LogisticsMath.Mode.*;

public final class SteadySupplyTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        UUID team=new UUID(7,1),other=new UUID(7,2);
        String wire="sencly:copper_wire";
        var window=new SteadyWindow();
        for(int s=0;s<59;s++)window.add(s,3,1);
        check(SteadySupply.prove(window,59,120,0)==0,"early proof");
        window.add(59,10000,1);
        int demonstrated=SteadySupply.prove(window,60,120,0);
        check(demonstrated==120,"a one-second spike raised the proven rate");
        var db=new SteadySupply.Proofs();
        check(db.record(team,wire,demonstrated,120),"initial proof");
        check(!db.record(team,wire,119,120)&&!db.record(other,wire,120,0),"invalid proof");
        check(db.record(team,"create:iron_sheet",100000,60),"fast iron");
        var loaded=new SteadySupply.Proofs();
        for(var row:db.snapshot())
            loaded.record(row.team(),row.item(),row.rate(),row.item().equals(wire)?120:60);
        check(loaded.rate(team,wire)==120&&loaded.rate(other,wire)==0,"lost proof or crossed teams");
        check(loaded.rate(team,"create:iron_sheet")==960,"per-minute cap");
        check(SteadySupply.prove(window,3600,120,loaded.rate(team,wire))==120,"retired factory");

        var slot=new FreightSlots.Rule(false);
        slot.filter=wire;
        slot.steady(0,true,120);
        check(!slot.steadySupply,"storage");
        slot.mode=SUPPLY;
        slot.steady(0,true,0);
        check(!slot.steadySupply,"unproven");
        slot.steady(12,true,6000);
        check(!slot.steadySupply,"tank");
        slot.steady(0,true,120);slot.remainder=30;
        slot.resetIfChanged(0,wire);
        check(slot.steadySupply&&slot.remainder==30,"unrelated setting reset");
        slot.mode=DEMAND;slot.resetIfChanged(0,wire);
        check(!slot.steadySupply&&slot.remainder==0,"mode reset");
        for(String next:List.of("", "create:iron_sheet")){
            slot.mode=SUPPLY;slot.filter=wire;slot.steady(0,true,120);
            slot.filter=next;slot.resetIfChanged(0,wire);
            check(!slot.steadySupply,"filter reset");
        }
        check(SteadySupply.plan(120,0,4,199).count()==0,"insufficient charge");
        check(SteadySupply.plan(120,0,0,5000).cost()==0,"full slot");
        check(SteadySupply.plan(120,0,1,5000).cost()==200,"headroom");
        check(SteadySupply.plan(960,0,64,799).count()==3,"charge cap");
        for(int rate:new int[]{24,30,48,60,120,121,959,960,6000}){
            int items=0,energy=0,rem=0;
            for(int sec=0;sec<60;sec++){
                var fill=SteadySupply.plan(rate,rem,4096-items,5000);
                check(fill.count()<=16,"per-second cap");
                items+=fill.count();energy+=fill.cost();rem=fill.remainder();
            }
            check(items==Math.min(rate,960)&&energy==200*items&&rem==0,"minute balance "+rate);
        }
        System.out.println("Steady proof round-trip, eligibility, team isolation, 9 rates, FE and stock caps");
    }
}
