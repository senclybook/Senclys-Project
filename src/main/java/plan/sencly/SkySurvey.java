package plan.sencly;

import java.util.UUID;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;

/** Built once per observing team per sample. Milestones persist across travel, physical counts do not. */
final class SkySurvey {
    static final int RINGS=5;
    private static final class Counts {
        int sails,nodes,slots,collectors,flights;
    }
    private final Counts[] systems=new Counts[SectorAtlas.SYSTEMS];
    private final Counts totals=new Counts();

    SkySurvey(DysonLedger ledger,UUID team,IntUnaryOperator collectors){
        for(int i=0;i<systems.length;i++){
            var local=systems[i]=new Counts();
            local.collectors=collectors.applyAsInt(i);
            if(ledger!=null)for(int j=0;j<RINGS;j++){
                var ring=ledger.get(team,i,j);
                if(!present(ring))continue;
                local.sails+=ring.sails();
                local.nodes+=ring.built();
                local.slots+=ring.slots();
            }
            totals.sails+=local.sails;
            totals.nodes+=local.nodes;
            totals.slots+=local.slots;
            totals.collectors+=local.collectors;
        }
    }

    // An empty design opened on a controller contributes neither slots nor geometry.
    static boolean present(DysonLedger.Ring ring){
        return ring!=null&&(ring.sails()>0||!ring.nodes.isEmpty());
    }
    private boolean known(int index){return index>=0&&index<systems.length;}

    void flight(int from,int to,long start,long finish,long now,boolean delayed){
        if(delayed||now<start||now>=finish||(!known(from)&&!known(to)))return;
        totals.flights++;
        if(known(from))systems[from].flights++;
        if(to!=from&&known(to))systems[to].flights++;
    }

    SkyEpoch.State milestones(Predicate<String> achieved){
        return SkyEpoch.evaluate(
            achieved.test("research_tower"),achieved.test("survey"),achieved.test("ground_test"),
            achieved.test("orbit_departure"),achieved.test("alien_landing"),achieved.test("drone_handover"),
            achieved.test("second_system"),achieved.test("neutron_system"),achieved.test("stellar_delivery"),
            achieved.test("star_reactor"),totals.flights,totals.sails,totals.nodes,totals.slots,totals.collectors);
    }

    SkyEpoch.State view(int system,SkyEpoch.State milestones){
        if(!known(system))return new SkyEpoch.State(milestones.stage(),0,0,0,0,0,0,0,0,false);
        var local=systems[system];
        return new SkyEpoch.State(milestones.stage(),milestones.satellites(),milestones.ringArcs(),local.flights,
            milestones.visitedLanes(),local.sails,local.nodes,local.slots,local.collectors,milestones.starReactor());
    }
}
