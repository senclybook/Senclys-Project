package plan.sencly;

import net.minecraft.nbt.CompoundTag;
import static plan.sencly.PlantWork.Status.*;
import plan.sencly.ProcessRecipe.Window;

/** Exercise the same per-tick controller as PlantWork.advance without a server or a block entity. */
public final class PlantConditioningTest {
    private static final Window POLYMER=new Window(345,460,20,60);
    private static final Window COLD=new Window(30,95,15,50);
    private static final Window CRACKING=new Window(960,1170,2,6);

    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static void automatic(PlantWork work,Window w){
        int dc=Math.abs(work.kelvin-w.aimK());
        int dp=Math.abs(work.bar-w.aimBar());
        int ticks=Math.max(Math.ceilDiv(dc,256),Math.ceilDiv(dp,16));
        int expected=dc+Math.ceilDiv(dp,2)*12;
        int spent=0;
        for(int i=0;i<ticks;i++){
            var state=work.condition(w,1024,false);
            check(state==HEAT||state==CONDENSE||state==PRESSURE,"stalled "+w+" "+state);
            check(work.draw>0&&work.draw<=1024,"energy budget");
            spent+=work.draw;
        }
        check(work.kelvin==w.aimK()&&work.bar==w.aimBar(),"wrong target "+w);
        check(work.heatSetting==0&&work.pressureSetting==0,"auto was overwritten");
        check(spent==expected,"conditioning fee "+spent+" instead of "+expected);
        check(work.condition(w,0,false)==IDLE&&work.draw==0,"charged twice");
    }
    private static PlantWork restore(PlantWork work){
        var tag=new CompoundTag();
        work.save(tag);
        var restored=new PlantWork(null);
        restored.loadBatch(tag);
        return restored;
    }
    public static void main(String[] args){
        var work=new PlantWork(null);
        check(work.targetK()==0&&work.targetBar()==0&&work.kelvin==298&&work.bar==1,"placement");
        automatic(work,Window.AMBIENT);
        automatic(work,POLYMER);
        automatic(work,COLD);
        automatic(work,CRACKING);
        automatic(work,new Window(620,780,2,8));
        automatic(work,Window.AMBIENT);
        // First step heats and compresses together. A save during warm-up retains both readings.
        check(work.condition(POLYMER,500,false)==HEAT&&work.kelvin==345&&work.bar==17,"concurrent ramp");
        check(work.draw==47+8*12,"partial pressure fee");
        work=restore(work);
        check(work.kelvin==345&&work.bar==17&&!work.paid(),"warm-up reload");
        automatic(work,POLYMER);

        work=new PlantWork(null);
        check(work.condition(POLYMER,0,false)==POWER&&work.draw==0&&work.bar==1,"unpowered");
        check(work.condition(POLYMER,7,false)==HEAT&&work.draw==7&&work.kelvin==305,"weak grid");
        check(work.condition(POLYMER,51,false)==HEAT&&work.draw==40&&work.bar==1,"shared budget");
        check(work.condition(POLYMER,11,false)==POWER&&work.draw==0&&work.bar==1,"pump reserve");
        check(work.condition(POLYMER,12,false)==PRESSURE&&work.draw==12&&work.bar==3,"one stroke");
        automatic(work,POLYMER);
        check(work.condition(COLD,0,true)==CONDENSE&&work.draw==0,"generator bootstrap");

        work=new PlantWork(null);
        work.heatSetting=1;
        check(work.condition(POLYMER,500,false)==OFFLINE&&work.draw==0&&work.bar==1,"unsafe heat");
        work.heatSetting=0;
        work.pressureSetting=1;
        check(work.condition(POLYMER,500,false)==HEAT&&work.kelvin==345,"temperature override leaked");
        check(work.condition(POLYMER,500,false)==OFFLINE&&work.draw==0&&work.bar==1,"unsafe pressure");
        work.pressureSetting=4;
        check(work.condition(POLYMER,500,false)==PRESSURE&&work.bar==3,"manual pressure step");
        work.heatSetting=3;
        var warm=new Window(500,680,20,40);
        check(work.condition(warm,500,false)==HEAT&&work.kelvin==369&&work.bar==3,"manual heat step");
        work=restore(work);
        check(work.targetK()==600&&work.targetBar()==30,"manual dials after reload");
        for(int i=0;i<32;i++)work.condition(warm,500,false);
        check(work.condition(warm,500,false)==IDLE&&work.kelvin==600&&work.bar==30,"manual targets");
        work.heatSetting=work.pressureSetting=0;
        automatic(work,POLYMER);
        var legacy=new CompoundTag();
        legacy.putInt("TargetHeat",99);
        work.loadBatch(legacy);
        check(work.targetK()==0&&work.targetBar()==0,"absent or invalid dials");
    }
}
