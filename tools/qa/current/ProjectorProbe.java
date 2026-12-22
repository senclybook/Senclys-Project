package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.client.Minecraft;
import static plan.sencly.multiblock.MultiblockBlueprint.*;

public final class ProjectorProbe {
    private static int timer,state;
    private static void click(SiteScreen screen,int x,int y){
        if(!screen.mouseClicked((screen.width-312)/2+x,(screen.height-221)/2+y,0))
            throw new AssertionError("unresponsive button "+x+"/"+y);
    }
    /** Return the name of the completed interaction. The parent captures the current framebuffer. */
    public static String act(Minecraft game) {
        var plan=MultiblockNet.latest;
        if(!(game.screen instanceof SiteScreen screen)||plan==null)return "";
        if(++timer<13)return "";
        timer=0;
        if(state==0){
            if(plan.tiers()!=1||AssemblyView.saved(CHEMICAL_TOWER)==null)throw new AssertionError("initial console");
            click(screen,139,183);state++;
            return "select";
        }
        if(plan.tiers()!=3)return "";
        if(!plan.canBuild()||!plan.whole()||!plan.choices().equals(SitePalette.pin(CHEMICAL_TOWER,3,SiteProbe.option())))
            throw new AssertionError("stage or inventory not propagated: "+plan.fault()+" "+plan.gate());
        var loaded=new HashMap<String,Integer>();
        for(var bill:plan.bills()){
            if(bill.need()!=bill.available())throw new AssertionError("stock display "+bill);
            loaded.put(bill.id(),bill.need());
        }
        if(!loaded.equals(SiteProbe.bill()))throw new AssertionError("bill changed after JEI");
        if(state==1){
            click(screen,23,165);state++;
            return "bill";
        }
        if(state==2){
            click(screen,254,204);state++;
            return "confirm";
        }
        return "";
    }
    public static boolean done(){
        var survey=MultiblockNet.latest;
        return state==3&&survey!=null&&!survey.canBuild()&&survey.tiers()==3&&survey.fault().isBlank()
            &&survey.ghosts().stream().allMatch(g->g.state()==BuildPlanner.State.PRESENT);
    }
}
