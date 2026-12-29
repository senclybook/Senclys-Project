package plan.sencly;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import static plan.sencly.ControlDeck.*;
import static net.minecraft.network.chat.Component.translatable;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class PlantScreen extends AbstractContainerScreen<PlantMenu>{
    private final net.minecraft.core.BlockPos machine=FxSounds.Client.target(ProcessPlant.class);
    final List<Target> keys=new ArrayList<>();
    record Target(int x,int y,int width,int id){
        boolean contains(int a,int b){return a>=x&&a<x+width&&b>=y&&b<y+14;}
    }
    private Component hover;
    private boolean settings;
    @SubscribeEvent public static void register(RegisterMenuScreensEvent event){event.register(ProcessMachines.MENU.get(),PlantScreen::new);}
    PlantScreen(PlantMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title);imageWidth=PlantMenu.W;imageHeight=PlantMenu.H;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE&&settings){
            settings=false;keys.clear();return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public boolean mouseClicked(double x,double y,int key){
        if(key==0&&orderTitle((int)x-leftPos,(int)y-topPos)
                &&ProcessJei.showOrders(menu.station()))return true;
        if(key==0&&minecraft!=null&&minecraft.gameMode!=null)
            for(var entry:keys)if(entry.contains((int)x-leftPos,(int)y-topPos)){
                if(entry.id==-1){ControlDeck.click(machine);settings=!settings;keys.clear();return true;}
                if(entry.id==8&&!hasShiftDown())return true;
                ControlDeck.click(machine);
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId,entry.id);return true;
            }
        return super.mouseClicked(x,y,key);
    }
    private boolean orderTitle(int x,int y){
        return x>=81&&x<225&&y>=21&&y<35
            &&net.neoforged.fml.ModList.get().isLoaded("jei");
    }
    private void line(GuiGraphics g,Component text,int x,int y,int w,int tint){
        fit(g,text,x,y,w,tint);
    }
    private void key(GuiGraphics g,int id,int x,int y,int width,int mx,int my,Component label,int tint){
        var box=new Target(x,y,width,id);boolean over=box.contains(mx,my);
        boolean busy=(id>=0&&id<=3||id==6)&&(menu.paid()||menu.val(21)>0);
        if(!busy)keys.add(box);else tint=FAINT;
        int ink=switch(id){
            case 8 -> ROSE;
            case 9 -> AMBER;
            case 10 -> TEAL;
            default -> tint;
        };
        button(g,x,y,width,14,label,ink,over,!busy);
        if(over)hover=busy?translatable(menu.val(21)>0?"plant.sencly.finish":"plant.sencly.order_busy"):switch(id){
            case -1 -> settings?null:translatable("plant.sencly.config");
            case 9,10 -> translatable(id==9?"works.sencly.hint_pause":"works.sencly.hint_resume");
            default -> translatable("plant.sencly.button_"+id);
        };
    }
    private void controls(GuiGraphics g,ProcessRecipe recipe,boolean dock,int fraction,int mx,int my){
        int x=190,w=95;
        boolean generator=ProcessSeries.generator(menu.station());
        if(settings){
            if(!generator)key(g,3,x,136,46,mx,my,translatable("plant.sencly.mode_"+menu.val(9)),BLUE);
            if(menu.val(14)>1)key(g,6,x+49,136,46,mx,my,translatable(menu.val(12)==1?"plant.sencly.parallel":"plant.sencly.serial"),TEAL);
            key(g,4,x,154,46,mx,my,menu.val(10)==0?translatable("plant.sencly.heat"):Component.literal(menu.val(10)+" K"),AMBER);
            key(g,5,x+49,154,46,mx,my,menu.val(11)==0?translatable("plant.sencly.pressure"):Component.literal(menu.val(11)+" bar"),BLUE);
            if(menu.val(20)>0)key(g,7,x,172,w,mx,my,translatable("plant.sencly.wear",menu.val(20)),AMBER);
            else if(menu.val(10)==0&&menu.val(11)==0)line(g,translatable("plant.sencly.lamp"),x+3,176,w-6,FAINT);
            key(g,-1,x,195,w,mx,my,translatable("plant.sencly.back"),BLUE);
            return;
        }
        if(menu.state()==PlantWork.Status.MOORED)line(g,translatable("plant.sencly.berthed"),x,138,w,TEAL);
        else if(dock)line(g,translatable("plant.sencly.part_"+Math.min(6,fraction*6/900)),x,138,w,AMBER);
        else if(recipe!=null){
            int need=menu.demand();
            boolean shortfall=!generator&&need>menu.large(22)&&menu.val(16)>0;
            line(g,generator?Component.literal("+"+recipe.rate()+" FE/t"):translatable("plant.sencly.rate_now",need),
                x,138,w,shortfall?AMBER:BLUE);
        }
        if(recipe!=null&&!generator&&menu.state()!=PlantWork.Status.MOORED&&mx>=x&&mx<x+w&&my>=135&&my<151)
            hover=translatable("plant.sencly.grid_detail",menu.singleDemand(),menu.demand(),menu.large(22));
        if(menu.held()&&menu.paid()&&menu.val(21)==0){
            key(g,8,x,153,w,mx,my,translatable("plant.sencly.stop"),AMBER);
        }else if(menu.state()==PlantWork.Status.MOORED){
            line(g,translatable("plant.sencly.next_ship"),x,156,w,FAINT);
        }else if(menu.val(20)>=100){
            key(g,7,x,153,w,mx,my,translatable("plant.sencly.wear",menu.val(20)),AMBER);
        }else if(menu.paid()||menu.val(21)>0){
            line(g,translatable("plant.sencly.in_progress",fraction/10),x,156,w,TEAL);
        }else{
            boolean special=menu.val(15)==0&&recipe!=null&&recipe.requiresSelection();
            line(g,translatable(special?"plant.sencly.locked_only":"plant.sencly.order_hint"),x,156,w,special?TEAL:FAINT);
            if(mx>=x&&mx<x+w&&my>=153&&my<168)
                hover=translatable(special?"plant.sencly.requires_selection":"plant.sencly.order_help");
        }
        key(g,-1,x,174,w,mx,my,translatable("plant.sencly.tune"),FAINT);
        key(g,menu.held()?10:9,x,195,w,mx,my,translatable(menu.held()?"works.sencly.resume":"works.sencly.pause"),menu.held()?TEAL:BLUE);
    }
    private int stateColor(){
        if(menu.held())return AMBER;
        return switch(menu.state()){
            case WORKING,GENERATING,TEST,MOORED -> TEAL;
            case STRUCTURE,POWER,UNDERVOLTAGE,COOLANT,OFFLINE,SERVICE -> ROSE;
            default -> AMBER;
        };
    }
    @Override protected void renderBg(GuiGraphics g,float step,int mouseX,int mouseY){
        try(var panel=enter(g,mouseX,mouseY)){
            g.pose().translate(leftPos,topPos,0);
            drawDeck(g,mouseX-leftPos,mouseY-topPos);
        }
    }
    private void drawDeck(GuiGraphics g,int mx,int my){
        keys.clear();hover=null;
        int accent=stateColor();
        frame(g,0,0,imageWidth,imageHeight,accent);
        line(g,title,14,6,123,ICE);
        line(g,Component.literal(menu.large(3)+" FE   ·   "+menu.large(17)+" / "+menu.large(22)+" FE/t"),142,3,143,ICE);
        meter(g,142,13,143,5,menu.large(3),ProcessPlant.CAP,menu.large(3)==0?ROSE:TEAL);
        plate(g,6,38,153,58,PANEL);
        card(g,161,38,127,58,accent);
        plate(g,6,132,169,81,PANEL);
        card(g,182,132,107,81,settings?BLUE:accent);
        key(g,0,8,21,15,mx,my,Component.literal("◀"),BLUE);
        key(g,1,25,21,15,mx,my,Component.literal("▶"),BLUE);
        key(g,2,42,21,35,mx,my,translatable("plant.sencly.auto"),menu.val(15)==1?TEAL:FAINT);
        var shown=menu.shown();var recipe=shown==null?null:shown.value();
        boolean dock=recipe!=null&&recipe.dock()||ProcessSeries.dock(menu.station());
        boolean moored=menu.state()==PlantWork.Status.MOORED;
        int progress=menu.large(5),goal=recipe==null?1:recipe.ticks()*1000;
        if(recipe!=null&&recipe.generator()&&menu.val(21)>0)progress=Math.max(0,goal-menu.val(21)*1000);
        int fraction=moored?1000:Math.clamp((int)(progress*1000L/goal),0,1000);
        boolean browse=orderTitle(mx,my),canBrowse=net.neoforged.fml.ModList.get().isLoaded("jei");
        if(canBrowse)line(g,Component.literal("▼"),214,24,10,browse?TEAL:BLUE);
        if(browse)hover=translatable("plant.sencly.browse_hint");
        line(g,shown==null?translatable(canBrowse?"plant.sencly.browse":"plant.sencly.wait"):
                WorkcellOrders.title(shown.id(),shown.value()),83,24,canBrowse?128:141,browse?TEAL:ICE);
        var unit=ProcessSeries.get(menu.station());
        var scale=dock?translatable("plant.sencly.yard_layout",slotsCount())
            :unit!=null&&!unit.hall()?translatable("plant.sencly.single")
            :translatable("plant.sencly.stages",menu.val(16),menu.val(13),menu.val(14));
        line(g,scale,227,24,62,BLUE);
        for(int i=0;i<slotsCount();i++){
            int x=PlantMenu.ix(i),y=PlantMenu.iy(i);
            int group=i/4;
            int stroke=dock&&group==fraction*6/900?AMBER:dock&&group<fraction*6/900?TEAL:EDGE;
            if(moored)stroke=EDGE;
            else if(dock&&recipe!=null&&i<recipe.inputs().size()){
                var required=recipe.inputs().get(i);
                var have=menu.getSlot(i).getItem();
                if(!have.is(required.getItem())||have.getCount()<required.getCount())stroke=ROSE;
                else if(fraction==0)stroke=TEAL;
            }
            slot(g,x,y,stroke);
            if(!moored&&recipe!=null&&i<recipe.inputs().size()&&!menu.getSlot(i).hasItem()
                    &&(dock||!menu.hasInput(recipe.inputs().get(i)))){
                var need=recipe.inputs().get(i);
                g.renderItem(need,x,y);
                g.pose().pushPose();g.pose().translate(0,0,220);
                g.fill(x,y,x+16,y+16,0xa5071728);
                line(g,Component.literal(Integer.toString(need.getCount())),x+2,y+8,13,ICE);
                g.pose().popPose();
                if(mx>=x&&mx<x+16&&my>=y&&my<y+16)hover=translatable("plant.sencly.need",need.getHoverName(),need.getCount());
            }
        }
        if(!menu.wideDeck()){
            line(g,Component.literal(menu.val(7)+" K    /    "+menu.val(8)+" bar"),10,65,144,BLUE);
            if(recipe!=null){
                var w=recipe.window();
                line(g,Component.literal(w.minK()+"–"+w.maxK()+" K    "+w.minBar()+"–"+w.maxBar()+" bar"),10,78,144,FAINT);
            }
        }
        line(g,translatable(dock?"plant.sencly.rig":"plant.sencly.tool"),167,43,38,AMBER);
        if(dock){
            line(g,translatable("plant.sencly.delivery"),200,43,84,TEAL);
            line(g,translatable(moored?"plant.sencly.board":"plant.sencly.clearance"),199,61,86,BLUE);
            if(mx>=195&&mx<286&&my>=42&&my<76)hover=translatable("plant.sencly.ship_help");
        }else line(g,translatable("plant.sencly.result"),210,43,75,TEAL);
        for(int i=0;i<5;i++){
            if(i>0&&!menu.getSlot(PlantStock.OUTPUT+i-1).isActive())continue;
            int x=i==0?169:210+(i-1)*19;
            slot(g,x,58,i==0?AMBER:TEAL);
        }
        if(recipe!=null&&!recipe.catalyst().isEmpty()){
            if(!menu.getSlot(PlantStock.CATALYST).hasItem()){
                g.renderItem(recipe.catalyst(),169,58);
                if(mx>=168&&mx<186&&my>=57&&my<75)hover=recipe.catalyst().getHoverName();
            }
            if(recipe.life()>0){
                int left=Math.max(0,recipe.life()-menu.val(19));
                line(g,Component.literal(""+left),187,61,20,AMBER);
                if(mx>=186&&mx<208&&my>=57&&my<75)hover=translatable("plant.sencly.life_left",left,recipe.life());
            }
        }
        Component state=menu.held()?translatable("works.sencly.manual_pause"):translatable("plant.sencly.state."+menu.state().key());
        if(!menu.held()&&recipe!=null){
            if(menu.state()==PlantWork.Status.LOCKED)state=recipe.gateHint(menu.orderGate());
            if(menu.state()==PlantWork.Status.UNDERVOLTAGE)state=translatable("plant.sencly.demand_gap",menu.demand());
            if(menu.state()==PlantWork.Status.STAGE&&recipe.stages()>menu.val(16))
                state=translatable("plant.sencly.need_stages",recipe.stages());
        }
        badge(g,166,79,119,state,accent);
        if(my>=79&&my<=94&&mx>160)hover=state;
        meter(g,8,98,277,7,fraction,1000,accent);
        if(dock)for(int i=1;i<6;i++)g.fill(8+249*i/6,97,9+249*i/6,104,AMBER);
        for(int i=0;i<8;i++){
            int x=9+i*34+(i>=4?5:0);var tank=menu.tank(i);
            plate(g,x,107,31,23,PANEL);
            int color=i<4?BLUE:TEAL;
            if(tank.isEmpty()){
                if(!moored&&recipe!=null&&i<recipe.feeds().size()&&!menu.hasFluid(recipe.feeds().get(i))){
                    var need=recipe.feeds().get(i);
                    line(g,need.getHoverName(),x+1,108,30,AMBER);
                    line(g,Component.literal("−"+need.getAmount()),x+1,117,28,AMBER);
                    if(mx>=x&&mx<x+31&&my>=108&&my<128)hover=translatable("plant.sencly.feed_needed",
                        need.getHoverName(),need.getAmount());
                }else line(g,Component.literal((i<4?"↓ ":"↑ ")+(i%4+1)),x+6,113,21,FAINT);
                continue;
            }
            meter(g,x,126,31,4,tank.getAmount(),ProcessTanks.CAPACITY,color);
            line(g,tank.getHoverName(),x+1,108,30,color);
            line(g,Component.literal(tank.getAmount()+" mB"),x+1,117,30,ICE);
            if(mx>=x&&mx<x+31&&my>=108&&my<128)hover=translatable("media.sencly.amount",tank.getHoverName(),tank.getAmount(),ProcessTanks.CAPACITY);
        }
        for(int i=PlantStock.SIZE;i<menu.slots.size();i++){
            var inv=menu.getSlot(i);slot(g,inv.x,inv.y,EDGE);
        }
        controls(g,recipe,dock,fraction,mx,my);
    }
    private int slotsCount(){return menu.wideDeck()?24:8;}
    @Override protected void renderLabels(GuiGraphics g,int x,int y){}
    @Override public void render(GuiGraphics g,int x,int y,float dt){
        super.render(g,x,y,dt);if(hover!=null)g.renderTooltip(font,hover,x,y);else renderTooltip(g,x,y);
    }
}
