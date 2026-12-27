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
import plan.sencly.research.ResearchTree;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class WorksScreen extends AbstractContainerScreen<WorksMenu> {
    private static final int ICE=0xffd6ebfa, AQUA=0xff57e6d2, AMBER=0xffffbb62, STEEL=0xff88a9bb;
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
        g.drawString(font,font.plainSubstrByWidth(label,width),x,y,color,false);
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
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);
        return true;
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my) {}
    @Override protected void renderBg(GuiGraphics g,float partial,int mouseX,int mouseY) {
        int mx=mouseX-leftPos,my=mouseY-topPos;
        g.pose().pushPose();
        g.pose().translate(leftPos,topPos,0);
        g.fill(0,0,226,222,0xff426376);
        g.fill(1,1,225,221,0xff0d1926);
        g.fill(2,2,224,21,0xff1c3344);
        g.fill(2,2,5,21,AQUA);
        text(g,title.getString(),10,7,95,ICE);
        String charge=menu.energy()+" FE";
        text(g,charge,217-font.width(charge),7,110,AQUA);
        g.fill(2,21,2+222*menu.energy()/Fabricator.CAPACITY,23,AQUA);
        hover=ItemStack.EMPTY;
        var recipe=menu.preview();
        if(recipe!=null) {
            int n=menu.batch();
            for(int i=0;i<recipe.inputs().size();i++) {
                int x=10+i*19;
                var cost=recipe.inputs().get(i);
                int qty=cost.getCount()*n;
                g.fill(x-1,27,x+17,46,0xff203544);
                g.fill(x,45,x+16,46,menu.stocked(cost)>=qty ? AQUA : AMBER);
                g.renderItem(cost,x,28);
                g.renderItemDecorations(font,cost,x,28,""+qty);
                if(mx>=x && mx<x+17 && my>=27 && my<46) hover=cost;
            }
            text(g,"➜",171,32,15,AQUA);
            g.fill(190,26,213,47,0xff214956);
            g.renderItem(recipe.result(),193,28);
            g.renderItemDecorations(font,recipe.result(),193,28,""+recipe.result().getCount()*n);
            if(mx>=188 && mx<218 && my>=26 && my<47) hover=recipe.result();
            text(g,(menu.shown()+1)+"/"+menu.count()+"  "+Component.translatable("research.sencly."+recipe.requires()).getString(),10,51,117,STEEL);
            text(g,menu.actual()+"/"+menu.demand()+" FE/t",129,51,90,STEEL);
        }
        for(var slot:menu.slots) {
            int x=slot.x,y=slot.y;
            g.fill(x-1,y-1,x+17,y+17,slot.index==8 ? AQUA : 0xff304d61);
            g.fill(x,y,x+16,y+16,0xff182b3c);
        }
        text(g,status(),89,69,98,menu.state()==Fabricator.Status.RUNNING?AQUA:AMBER);
        g.fill(89,83,181,87,0xff304757);
        if(recipe!=null) g.fill(89,83,89+Math.min(92,menu.progress()*92/recipe.ticks()),87,AQUA);
        String mode=switch(menu.station()) {
            case 0 -> msg(menu.phase()?"phase":"induction");
            case 1 -> msg("purity",menu.purity()/2);
            default -> msg("line",menu.sections());
        };
        text(g,mode+"  ×"+menu.lanes(),89,94,101,STEEL);
        String[] labels={msg(menu.auto()?"auto":"unlock"),"<",">",msg(menu.paired()?"parallel":"single"),
            msg("cancel"),msg("pause"),msg("resume")};
        for(int i=0;i<X.length;i++) {
            int id=action(i);
            boolean busy=id<4&&menu.paid();
            g.fill(X[i],111,X[i]+W[i],128,!busy&&button(mx,my)==id ? 0xff365773 : 0xff1a3447);
            text(g,labels[id],X[i]+Math.max(1,(W[i]-font.width(labels[id]))/2),115,W[i],
                busy?STEEL:id==4?AMBER:id==6?AQUA:ICE);
        }
        g.fill(10,132,216,133,0xff294456);
        g.pose().popPose();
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
