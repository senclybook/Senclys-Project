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
import plan.sencly.multiblock.AssemblyView;
import static net.minecraft.network.chat.Component.translatable;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class PlantScreen extends AbstractContainerScreen<PlantMenu>{
    static final int CLEAR=0xffdceaf4,BLUE=0xff83d4ec,AMBER=0xffffba67,GREEN=0xff6ae1b3,MUTED=0xff89a5b5;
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
        if(key==0&&minecraft!=null&&minecraft.gameMode!=null)
            for(var entry:keys)if(entry.contains((int)x-leftPos,(int)y-topPos)){
                if(entry.id==-1){settings=!settings;keys.clear();return true;}
                if(entry.id==8&&!hasShiftDown())return true;
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId,entry.id);return true;
            }
        return super.mouseClicked(x,y,key);
    }
    private void line(GuiGraphics g,Component text,int x,int y,int w,int tint){
        AssemblyView.text(g,text,x,y,w,tint);
    }
    private void key(GuiGraphics g,int id,int x,int y,int width,int mx,int my,Component label,int tint){
        var box=new Target(x,y,width,id);boolean over=box.contains(mx,my);
        boolean busy=(id>=0&&id<=3||id==6)&&(menu.paid()||menu.val(21)>0);
        if(!busy)keys.add(box);else tint=MUTED;
        g.fill(x,y,x+width,y+14,over?0xff325e72:0xff1c384a);g.fill(x,y+13,x+width,y+14,tint);
        line(g,label,x+3,y+3,width-6,tint);
        if(over)hover=busy?translatable(menu.val(21)>0?"plant.sencly.finish":"plant.sencly.order_busy"):switch(id){
            case -1 -> settings?null:translatable("plant.sencly.config");
            case 9,10 -> translatable(id==9?"works.sencly.hint_pause":"works.sencly.hint_resume");
            default -> translatable("plant.sencly.button_"+id);
        };
    }
    private void controls(GuiGraphics g,ProcessRecipe recipe,boolean dock,int fraction,int mx,int my){
        int x=190,w=95;
        boolean generator=menu.station().equals("fusion_station");
        if(settings){
            if(!generator)key(g,3,x,136,46,mx,my,translatable("plant.sencly.mode_"+menu.val(9)),BLUE);
            if(menu.val(14)>1)key(g,6,x+49,136,46,mx,my,translatable(menu.val(12)==1?"plant.sencly.parallel":"plant.sencly.serial"),GREEN);
            key(g,4,x,154,46,mx,my,menu.val(10)==0?translatable("plant.sencly.heat"):Component.literal(menu.val(10)+" K"),AMBER);
            key(g,5,x+49,154,46,mx,my,menu.val(11)==0?translatable("plant.sencly.pressure"):Component.literal(menu.val(11)+" bar"),BLUE);
            if(menu.val(20)>0)key(g,7,x,172,w,mx,my,translatable("plant.sencly.wear",menu.val(20)),AMBER);
            else if(menu.val(10)==0&&menu.val(11)==0)line(g,translatable("plant.sencly.lamp"),x+3,176,w-6,MUTED);
            key(g,-1,x,195,w,mx,my,translatable("plant.sencly.back"),BLUE);
            return;
        }
        if(dock)line(g,translatable("plant.sencly.part_"+Math.min(6,fraction*6/900)),x,138,w,AMBER);
        else if(recipe!=null){
            int need=menu.demand();
            boolean shortfall=!generator&&need>menu.large(22)&&menu.val(16)>0;
            line(g,generator?Component.literal("+"+recipe.rate()+" FE/t"):translatable("plant.sencly.rate_now",need),
                x,138,w,shortfall?AMBER:BLUE);
        }
        if(recipe!=null&&!generator&&mx>=x&&mx<x+w&&my>=135&&my<151)
            hover=translatable("plant.sencly.grid_detail",menu.singleDemand(),menu.demand(),menu.large(22));
        if(menu.held()&&menu.paid()&&menu.val(21)==0){
            key(g,8,x,153,w,mx,my,translatable("plant.sencly.stop"),AMBER);
        }else if(menu.val(20)>=100){
            key(g,7,x,153,w,mx,my,translatable("plant.sencly.wear",menu.val(20)),AMBER);
        }else if(menu.paid()||menu.val(21)>0){
            line(g,translatable("plant.sencly.in_progress",fraction/10),x,156,w,GREEN);
        }else{
            boolean special=menu.val(15)==0&&recipe!=null&&recipe.requiresSelection();
            line(g,translatable(special?"plant.sencly.locked_only":"plant.sencly.order_hint"),x,156,w,special?GREEN:MUTED);
            if(mx>=x&&mx<x+w&&my>=153&&my<168)
                hover=translatable(special?"plant.sencly.requires_selection":"plant.sencly.order_help");
        }
        key(g,-1,x,174,w,mx,my,translatable("plant.sencly.tune"),MUTED);
        key(g,menu.held()?10:9,x,195,w,mx,my,translatable(menu.held()?"works.sencly.resume":"works.sencly.pause"),menu.held()?GREEN:BLUE);
    }
    @Override protected void renderBg(GuiGraphics g,float step,int mouseX,int mouseY){
        int mx=mouseX-leftPos,my=mouseY-topPos;
        g.pose().pushPose();g.pose().translate(leftPos,topPos,0);
        keys.clear();hover=null;
        g.fill(0,0,imageWidth,imageHeight,0xff0b1a26);g.renderOutline(0,0,imageWidth,imageHeight,0xff426477);
        g.fill(7,6,10,16,GREEN);
        line(g,title,14,7,126,CLEAR);
        line(g,Component.literal(menu.large(3)+" FE   ·   "+menu.large(17)+" / "+menu.large(22)+" FE/t"),144,7,142,BLUE);
        key(g,0,8,21,15,mx,my,Component.literal("◀"),BLUE);
        key(g,1,25,21,15,mx,my,Component.literal("▶"),BLUE);
        key(g,2,42,21,35,mx,my,translatable("plant.sencly.auto"),menu.val(15)==1?GREEN:MUTED);
        var shown=menu.shown();var recipe=shown==null?null:shown.value();
        boolean dock=menu.station().equals("shipyard");
        int progress=menu.large(5),goal=recipe==null?1:recipe.ticks()*1000;
        if(recipe!=null&&recipe.generator()&&menu.val(21)>0)progress=Math.max(0,goal-menu.val(21)*1000);
        int fraction=Math.clamp((int)(progress*1000L/goal),0,1000);
        line(g,shown==null?translatable("plant.sencly.wait"):translatable("process.sencly."+shown.id().getPath().replace('/','_')),
                83,24,141,CLEAR);
        line(g,translatable("plant.sencly.stages",menu.val(16),menu.val(13),menu.val(14)),227,24,62,BLUE);
        for(int i=0;i<slotsCount();i++){
            int x=PlantMenu.ix(i),y=PlantMenu.iy(i);
            int group=i/4;
            int stroke=dock&&group==fraction*6/900?AMBER:dock&&group<fraction*6/900?GREEN:0xff385369;
            if(dock&&recipe!=null&&i<recipe.inputs().size()){
                var required=recipe.inputs().get(i);
                var have=menu.getSlot(i).getItem();
                if(!have.is(required.getItem())||have.getCount()<required.getCount())stroke=0xffc96c56;
                else if(fraction==0)stroke=GREEN;
            }
            g.renderOutline(x-1,y-1,18,18,stroke);
            g.fill(x,y,x+16,y+16,0xff172c3d);
            if(recipe!=null&&i<recipe.inputs().size()&&!menu.getSlot(i).hasItem()
                    &&(dock||!menu.hasInput(recipe.inputs().get(i)))){
                var need=recipe.inputs().get(i);
                g.renderItem(need,x,y);
                g.pose().pushPose();g.pose().translate(0,0,220);
                g.fill(x,y,x+16,y+16,0xa5071728);
                line(g,Component.literal(Integer.toString(need.getCount())),x+2,y+8,13,CLEAR);
                g.pose().popPose();
                if(mx>=x&&mx<x+16&&my>=y&&my<y+16)hover=translatable("plant.sencly.need",need.getHoverName(),need.getCount());
            }
        }
        if(!dock){
            line(g,Component.literal(menu.val(7)+" K    /    "+menu.val(8)+" bar"),10,65,144,BLUE);
            if(recipe!=null){
                var w=recipe.window();
                line(g,Component.literal(w.minK()+"–"+w.maxK()+" K    "+w.minBar()+"–"+w.maxBar()+" bar"),10,78,144,MUTED);
            }
        }
        line(g,translatable("plant.sencly.tool"),162,43,42,AMBER);
        line(g,translatable("plant.sencly.result"),210,43,75,GREEN);
        for(int i=0;i<5;i++){
            int x=i==0?169:210+(i-1)*19;
            g.fill(x-1,57,x+17,75,i==0?0xff553e32:0xff193e40);
            g.renderOutline(x-1,57,18,18,i==0?AMBER:GREEN);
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
        var state=menu.held()?translatable("works.sencly.manual_pause"):translatable("plant.sencly.state."+menu.state().key());
        if(!menu.held()&&recipe!=null){
            if(menu.state()==PlantWork.Status.UNDERVOLTAGE)state=translatable("plant.sencly.demand_gap",menu.demand());
            if(menu.state()==PlantWork.Status.STAGE&&recipe.stages()>menu.val(16))
                state=translatable("plant.sencly.need_stages",recipe.stages());
        }
        line(g,state,164,81,123,menu.state()==PlantWork.Status.WORKING?GREEN:AMBER);
        if(my>=79&&my<=94&&mx>160)hover=state;
        g.fill(8,98,285,102,0xff1c4359);g.fill(8,98,8+277*fraction/1000,102,GREEN);
        if(dock)for(int i=1;i<6;i++)g.fill(8+249*i/6,97,9+249*i/6,104,AMBER);
        for(int i=0;i<8;i++){
            int x=9+i*34+(i>=4?5:0);var tank=menu.tank(i);
            g.fill(x,108,x+31,127,0xff142d40);
            int color=i<4?BLUE:GREEN;
            if(tank.isEmpty()){
                if(recipe!=null&&i<recipe.feeds().size()&&!menu.hasFluid(recipe.feeds().get(i))){
                    var need=recipe.feeds().get(i);
                    line(g,need.getHoverName(),x+1,109,29,AMBER);
                    line(g,Component.literal("−"+need.getAmount()),x+1,117,28,AMBER);
                    if(mx>=x&&mx<x+31&&my>=108&&my<128)hover=translatable("plant.sencly.feed_needed",
                        need.getHoverName(),need.getAmount());
                }else line(g,Component.literal((i<4?"↓ ":"↑ ")+(i%4+1)),x+6,113,21,MUTED);
                continue;
            }
            g.fill(x,125,x+Math.max(1,tank.getAmount()*31/ProcessTanks.CAPACITY),127,color);
            line(g,tank.getHoverName(),x+1,109,29,color);
            line(g,Component.literal(tank.getAmount()+" mB"),x+1,117,28,CLEAR);
            if(mx>=x&&mx<x+31&&my>=108&&my<128)hover=translatable("media.sencly.amount",tank.getHoverName(),tank.getAmount(),ProcessTanks.CAPACITY);
        }
        for(int i=PlantStock.SIZE;i<menu.slots.size();i++){
            var slot=menu.getSlot(i);g.fill(slot.x-1,slot.y-1,slot.x+17,slot.y+17,0xff152d3e);
            g.renderOutline(slot.x-1,slot.y-1,18,18,0xff2b4759);
        }
        controls(g,recipe,dock,fraction,mx,my);
        g.pose().popPose();
    }
    private int slotsCount(){return menu.station().equals("shipyard")?24:8;}
    @Override protected void renderLabels(GuiGraphics g,int x,int y){}
    @Override public void render(GuiGraphics g,int x,int y,float dt){
        super.render(g,x,y,dt);renderTooltip(g,x,y);if(hover!=null)g.renderTooltip(font,hover,x,y);
    }
}
