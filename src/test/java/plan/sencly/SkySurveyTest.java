package plan.sencly;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Offline exercise of the ledger, route boundaries and incremental client updates. */
public final class SkySurveyTest {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }

    public static void main(String[] args){
        var atlas=new SectorAtlas(328);
        var ledger=new DysonLedger();
        var team=new UUID(1,0);
        var home=ledger.open(team,atlas.stars().getFirst(),0);
        var spare=ledger.open(team,atlas.stars().getFirst(),1);
        var remote=ledger.open(team,atlas.stars().get(1),0);
        check(!SkySurvey.present(spare),"empty plan");
        check(home.launch(0,false)&&remote.launch(0,false)&&remote.launch(0,false),"launch");
        check(home.designate(0,-1,false)&&home.rocket()&&home.built()==1,"build");
        for(int i=2;i<1026;i++)
            check(ledger.open(new UUID(i,0),atlas.stars().getFirst(),0).launch(0,false),"other team's sail");

        var survey=new SkySurvey(ledger,team,i->i==1?3:0);
        survey.flight(0,0,10,20,10,false); // At departure, both endpoints share the same system.
        var port=new FreightAddress("minecraft:overworld",BlockPos.asLong(10,60,40),new UUID(4,0),team);
        var planet=new FreightAddress(atlas.slot(5).dimension(),port.pos(),new UUID(5,0),team);
        var orbital=new FreightAddress(SectorAtlas.SPACE,BlockPos.asLong(SectorAtlas.SYSTEM_GAP,40,0),new UUID(6,0),team);
        check(OrbitNet.endpoint(null,port)==0&&OrbitNet.endpoint(null,planet)==-1,"unbound atlas");
        check(OrbitNet.endpoint(atlas,orbital)==1&&OrbitNet.endpoint(atlas,planet)==1,"space and planet addresses");
        survey.flight(OrbitNet.endpoint(atlas,port),OrbitNet.endpoint(atlas,orbital),10,20,19,false);
        survey.flight(2,0,10,20,20,false); // At arrival, the vehicle is no longer in flight.
        survey.flight(2,1,10,20,9,false);
        survey.flight(2,1,10,20,15,true);  // Delayed even if the scheduled arrival is in the future.
        var teamState=survey.milestones(e->false);
        var a=survey.view(0,teamState);
        var b=survey.view(1,teamState);
        check(a.sails()==1&&a.builtNodes()==1&&a.totalSlots()==home.slots(),"only active local rings");
        check(a.dysonCompletion()==1f/home.slots()&&a.dysonCompletion()<.06f,"exact single-node span");
        check(b.sails()==2&&b.builtNodes()==0&&b.stage()==5,"local objects and team progress");
        check(a.collectors()==0&&b.collectors()==3,"collector locality");
        check(a.activeFlights()==2&&b.activeFlights()==1&&teamState.activeFlights()==2,"flight endpoints");
        check(!survey.view(2,teamState).anyVisible(),"unrelated system");
        check(!survey.view(-1,survey.milestones(e->true)).anyVisible(),"unknown dimension");

        var other=new SkySurvey(ledger,new UUID(2,0),i->0);
        var foreign=other.view(0,other.milestones(e->false));
        check(foreign.sails()==1&&foreign.builtNodes()==0&&foreign.stage()==4,"team isolation");
        home.expire(home.nextExpiry());
        check(home.remove(0)>=0&&!SkySurvey.present(home),"last node salvaged");
        var next=new SkySurvey(ledger,team,i->0);
        check(!next.view(0,next.milestones(e->false)).anyVisible(),"no expired or salvaged geometry");
        var missing=new SkySurvey(null,team,i->i==0?1:0);
        check(missing.view(0,missing.milestones(e->false)).collectors()==1,"independent collector ledger");
        check(new SkyEpoch.State(5,0,0,0,0,0,1,0,0,false).dysonCompletion()==0,"no valid sockets");
        deltas();
        System.out.println("SENCLY_SKY_SURVEY_PASS");
    }

    private static void deltas(){
        OrbitView.clear();
        var full=new CompoundTag();
        full.putInt("System",1);
        full.putInt("SkyStage",4);
        full.putInt("SkySails",2);
        full.putInt("SkyFlights",40);
        var ring=new CompoundTag();
        ring.putInt("Ring",0);
        ring.putInt("Sails",2);
        var rows=new ListTag();
        rows.add(ring);
        full.put("Changed",rows);
        OrbitView.delta(full);
        OrbitView.delta(new CompoundTag());
        check(OrbitView.system()==1&&OrbitView.sails()==2&&OrbitView.sky().sails()==2,"empty delta");
        var more=full.copy();
        more.putInt("SkyFlights",41);
        OrbitView.delta(more);
        check(OrbitView.sky().activeFlights()==41,"flight count above previous hash saturation");
        var removal=full.copy();
        removal.getList("Changed",Tag.TAG_COMPOUND).getCompound(0).putInt("Sails",0);
        removal.putInt("SkySails",0);
        OrbitView.delta(removal);
        check(OrbitView.rings(1).isEmpty()&&OrbitView.sky().sails()==0,"removed ring");
        OrbitView.delta(full);
        var reset=new CompoundTag();
        reset.putInt("System",1);
        reset.putBoolean("Reset",true);
        OrbitView.delta(reset);
        check(OrbitView.sails()==0&&!OrbitView.sky().anyVisible(),"team changed in same system");
        OrbitView.delta(full);
        var jump=new CompoundTag();
        jump.putInt("System",2);
        OrbitView.delta(jump);
        check(OrbitView.rings(1).isEmpty()&&OrbitView.rings(2).isEmpty()&&OrbitView.sky().stage()==0,"system jump");
        OrbitView.clear();
        check(OrbitView.system()==-1,"logout");
    }
}
