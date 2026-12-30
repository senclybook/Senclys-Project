package plan.sencly;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import static plan.sencly.ControlDeck.*;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class WorksScreen extends AbstractContainerScreen<WorksMenu> {
    private final net.minecraft.core.BlockPos machine=FxSounds.Client.target(Fabricator.class);

    private static final int[] X={53,9,31,111,166}, W={55,19,19,52,51};
    private ItemStack hover=ItemStack.EMPTY;
    @SubscribeEvent public static void register(RegisterMenuScreensEvent event) {
        event.register(IndustrialWorks.MENU.get(),WorksScreen::new);
    }
    WorksScreen(WorksMenu menu,Inventory player,Component title) {
        super(menu,player,title);
        imageWidth=WorksMenu.WIDTH;
        imageHeight=WorksMenu.HEIGHT;
    }
    private static String msg(String suffix,Object... args){
        return Component.translatable("works.sencly."+suffix,args).getString();
    }
    private String status() {
        if(menu.held())return msg("manual_pause");
        if(menu.state()==Fabricator.Status.UNDERVOLTAGE&&menu.preview()!=null){
            int rate=menu.preview().rate();
            return menu.maxPort()<rate?msg("inlet_upgrade",GridPhysics.inletMark(rate)):msg("inlet_total");
        }
        return msg("state."+menu.state().name().toLowerCase(java.util.Locale.ROOT),menu.missing(),menu.batch(),
            menu.purity()/2,menu.preview()==null?0:menu.preview().sections());
    }
    private void text(GuiGraphics g,String label,int x,int y,int width,int color) {
        fit(g,Component.literal(label),x,y,width,color);
    }
    private int stateColor(){
        if(menu.held())return AMBER;
        return switch(menu.state()){
            case RUNNING -> TEAL;
            case POWER,STRUCTURE,PORT,TEAM,UNDERVOLTAGE,HEAT,REMOVED -> ROSE;
            default -> AMBER;
        };
    }
    private int action(int slot){
        if(slot==4)return menu.held()?6:5;
        if(slot==3&&menu.held()&&menu.paid())return 4;
        return slot;
    }
    private int button(int x,int y) {
        if (y>=111 && y<128) for (int i=0;i<X.length;i++) if(x>=X[i] && x<X[i]+W[i]) return action(i);
        return -1;
    }
    @Override public boolean mouseClicked(double x,double y,int key) {
        int id=button((int)x-leftPos,(int)y-topPos);
        if (id<0 || key!=0) return super.mouseClicked(x,y,key);
        if (id==4&&!hasShiftDown()||id<4&&menu.paid()) return true;
        ControlDeck.click(machine);
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);
        return true;
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my) {}
    @Override protected void renderBg(GuiGraphics g,float partial,int mouseX,int mouseY) {
        try(var panel=enter(g,mouseX,mouseY)){
            g.pose().translate(leftPos,topPos,0);
            drawDeck(g,mouseX-leftPos,mouseY-topPos);
        }
    }
    private boolean isRunning(){
        if(menu.held())return false;
        return switch(menu.state()){
            case RUNNING,BROWNOUT,PURGING -> true;
            default -> false;
        };
    }
    private String throughputText(FabricationRecipe recipe){
        if(recipe==null)return null;
        int speed=menu.station()==0&&menu.phase()&&!recipe.hot()?2:1;
        int maxBatch=Math.max(1,recipe.result().getMaxStackSize()/Math.max(1,recipe.result().getCount()));
        int effBatch=menu.paid()?menu.batch():(menu.paired()?Math.min(maxBatch,Math.max(1,menu.lanes())):1);
        double perMin=recipe.result().getCount()*effBatch*speed*1200.0/Math.max(1,recipe.ticks());
        return formatPerMin(perMin);
    }
    private void drawDeck(GuiGraphics g,int mx,int my) {
        int accent=stateColor();
        boolean running=isRunning();
        holoFrame(g,0,0,imageWidth,imageHeight,accent);
        text(g,title.getString(),14,6,110,ICE);
        String charge=menu.energy()+" FE";
        int chargeW=Math.min(89,font.width(charge)+10);
        TeamTechScreen.aeroPill(g,219-chargeW,4,chargeW,13,menu.energy()==0?ROSE:AERO_CYAN);
        text(g,charge,221-chargeW+3,6,chargeW-6,menu.energy()==0?ROSE:AERO_CYAN);
        flowBar(g,7,20,212,5,menu.energy(),Fabricator.CAPACITY,menu.energy()==0?ROSE:AERO_CYAN,running||menu.actual()>0);
        TeamTechScreen.aeroSurface(g,6,26,214,21,true);
        TeamTechScreen.aeroPill(g,6,48,214,15,AERO_CYAN);
        card(g,86,65,102,41,accent);
        TeamTechScreen.aeroSurface(g,6,135,214,82,true);
        hover=ItemStack.EMPTY;
        var recipe=menu.preview();
        if(recipe!=null) {
            int n=menu.batch();
            for(int i=0;i<recipe.inputs().size();i++) {
                int x=10+i*19;
                var cost=recipe.inputs().get(i);
                int qty=cost.getCount()*n;
                holoSlotFrame(g,x,28,menu.stocked(cost)>=qty?AERO_CYAN:AERO_ORANGE);
                g.renderItem(cost,x,28);
                g.renderItemDecorations(font,cost,x,28,""+qty);
                if(mx>=x && mx<x+17 && my>=27 && my<46) hover=cost;
            }
            text(g,"→",171,32,15,AERO_ORANGE);
            g.fill(190,26,213,47,TeamTechScreen.AERO_HEADER);
            g.renderOutline(190,26,23,21,AERO_CYAN);
            holoSlotFrame(g,193,28,AERO_CYAN);
            g.renderItem(recipe.result(),193,28);
            g.renderItemDecorations(font,recipe.result(),193,28,""+recipe.result().getCount()*n);
            if(mx>=188 && mx<218 && my>=26 && my<47) hover=recipe.result();
            text(g,(menu.shown()+1)+"/"+menu.count()+"  "+Component.translatable("research.sencly."+recipe.requires()).getString(),11,51,84,FAINT);
            text(g,menu.actual()+"/"+menu.demand()+" FE/t",97,51,63,AERO_CYAN);
            String rateStr=throughputText(recipe);
            if(rateStr!=null)rateBadge(g,162,49,56,rateStr,running?AERO_CYAN:BLUE);
        }
        for(var slot:menu.slots) {
            int x=slot.x,y=slot.y;
            holoSlotFrame(g,x,y,slot.index==8?AERO_CYAN:EDGE);
        }
        statusLed(g,90,72,accent,running);
        badge(g,98,68,86,Component.literal(status()),accent);
        flowBar(g,91,83,93,6,menu.progress(),recipe==null?0:recipe.ticks(),accent,running);
        String mode=switch(menu.station()) {
            case 0 -> msg(menu.phase()?"phase":"induction");
            case 1 -> msg("purity",menu.purity()/2);
            default -> msg("line",menu.sections());
        };
        boolean phaseBoost=menu.station()==0&&menu.phase()&&recipe!=null&&!recipe.hot();
        text(g,mode+"  ×"+menu.lanes()+(phaseBoost?"  2×":""),91,93,93,phaseBoost?TEAL:FAINT);
        String[] labels={msg(menu.auto()?"auto":"unlock"),"<",">",msg(menu.paired()?"parallel":"single"),
            msg("cancel"),msg("pause"),msg("resume")};
        for(int i=0;i<X.length;i++) {
            int id=action(i);
            boolean busy=id<4&&menu.paid();
            int tint=id==4?ROSE:id==6?AERO_CYAN:id==5?AERO_ORANGE:BLUE;
            ControlDeck.button(g,X[i],111,W[i],17,Component.literal(labels[id]),tint,button(mx,my)==id,!busy);
        }
        g.fill(6,132,220,133,AERO_STEEL);
        g.fill(6,132,58,133,AERO_ORANGE);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        super.render(g,mx,my,partial);
        renderTooltip(g,mx,my);
        if(!hover.isEmpty()) g.renderTooltip(font,hover,mx,my);
        int id=button(mx-leftPos,my-topPos);
        if(id>=0)g.renderTooltip(font,Component.translatable("works.sencly.hint_"+switch(id) {
            case 5 -> "pause";
            case 6 -> "resume";
            case 4 -> "cancel";
            default -> menu.paid()?"busy":id==3?"parallel":id==0?"auto":"lock";
        }),mx,my);
        if(mx-leftPos>87&&my-topPos>=49&&my-topPos<105&&mx-leftPos<(my-topPos<65?219:187)&&menu.preview()!=null){
            var job=menu.preview();
            g.renderTooltip(font,java.util.List.of(
                Component.literal(status()).getVisualOrderText(),
                Component.translatable("works.sencly.ports",menu.maxPort(),menu.capacity()).getVisualOrderText(),
                Component.translatable("works.sencly.inlet_batch",GridPhysics.inletMark(job.rate()),menu.demand()).getVisualOrderText(),
                Component.translatable("works.sencly.load",job.rate(),job.sections(),job.ticks()/20.0).getVisualOrderText()),mx,my);
        }
    }
}
