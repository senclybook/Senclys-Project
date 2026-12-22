package plan.sencly;

import net.minecraft.core.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import static plan.sencly.Fixture.*;

/** Sample the exact delayed frames used by BeltRenderer. The single copper tracer
 * should cross the four corners monotonically, even if several pulses arrive together. */
final class BeltSight {
    private final BlockPos[] path=new BlockPos[50];
    private int samples,advances,turns,gaps;
    private double clock,last=-1;
    BeltSight(){
        int n=0;
        var p=FleetLoad.start(Batch.ACTOR*20).offset(1,0,1);
        for(Direction d:java.util.List.of(Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.NORTH)){
            for(int j=0;j<(d.getAxis()==Direction.Axis.X?13:12);j++){path[n++]=p;p=p.relative(d);}
        }
    }
    void observe(Minecraft mc,RenderFrameEvent.Post e){
        var w=mc.level;
        if(w==null)return;
        double now=w.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false)-BeltMotion.DELAY;
        if(clock>=now)return;
        if(now-clock>36){last=-1;gaps++;}
        clock=now;
        int markers=0,items=0;
        double pos=-1;
        for(int i=0;i<50;i++){
            if(!(w.getBlockEntity(path[i]) instanceof Machine belt)||belt.motion==null)return;
            var frame=belt.motion.sample(clock);
            if(frame==null)return;
            if(!frame.cargo().isEmpty())items++;
            if(!frame.head().isEmpty())items++;
            if(frame.cargo().is(Items.RAW_COPPER)){markers++;pos=i*2+frame.entryProgress(clock);}
            if(frame.head().is(Items.RAW_COPPER)){markers++;pos=i*2+1+(frame.blocked()?1:frame.progress(clock));}
        }
        if(items==0&&samples==0)return;
        require(markers==1&&items==90,"visual discontinuity "+items+"/"+markers+" at "+clock);
        samples++;
        if(last>=0){
            double diff=pos-last;
            if(diff< -50){turns++;diff+=100;}
            require(diff>=-1e-5&&diff<50,"tracer reversed "+last+" -> "+pos);
            if(diff>0)advances++;
        }
        last=pos;
    }
    void verify(){
        require(advances>100&&turns>0,"insufficient visible motion "+advances+"/"+turns);
        pass("Tracked one copper tracer among 89 ore pieces in "+samples+" rendered frames, "+
            turns+" full laps, "+gaps+" clock gaps");
    }
}
