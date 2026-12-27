package plan.sencly;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import static plan.sencly.ControlDeck.*;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class TowerScreen extends AbstractContainerScreen<TowerMenu>{
    private static final String[] FIELDS={"Priority","Target","Reserve","Batch"};
    private final ControlDeck ui=new ControlDeck();
    private int selected;
    private CompoundTag draft;
    private EditBox lane;
    private boolean consent,dirty;
    @SubscribeEvent public static void register(RegisterMenuScreensEvent e){e.register(LogisticsTower.MENU.get(),TowerScreen::new);}
    TowerScreen(TowerMenu menu,Inventory inventory,Component name){
        super(menu,inventory,name);imageWidth=TowerMenu.W;imageHeight=TowerMenu.H;
    }
    @Override protected void init(){
        super.init();
        String restore=lane==null?"":lane.getValue();
        lane=new EditBox(font,leftPos+207,topPos+42,98,13,f("lane"));
        lane.setMaxLength(40);lane.setValue(restore);lane.setTextColor(ICE);
        lane.setResponder(s->{if(draft!=null&&!s.equals(draft.getString("Lane")))dirty=true;});
        addRenderableWidget(lane);
        FreightNet.send(menu.containerId,0,0,0,new CompoundTag());
    }
    void synced(){if(!dirty&&lane!=null&&!lane.isFocused())select(selected);}
    private void select(int i){
        selected=i;draft=menu.view.getCompound("Slot"+i).copy();
        lane.setValue(draft.getString("Lane"));consent=false;dirty=false;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(lane.isFocused()&&key!=256){
            if(key==257||key==335){lane.setFocused(false);apply();return true;}
            lane.keyPressed(key,scan,mods);return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    private void apply(){
        if(draft==null)return;
        draft.putString("Lane",lane.getValue());
        FreightNet.send(menu.containerId,10,selected,0,draft);dirty=false;consent=false;
        draft=null;
    }
    private void change(int id,int button){
        if(id<16){select(id);return;}
        if(draft==null)return;
        if(id==24){apply();return;}
        if(id==25){
            if(menu.getCarried().isEmpty())FreightNet.send(menu.containerId,9,selected,0,draft);
            return;
        }
        if(id==26){select(selected);return;}
        if(id==23&&!draft.getBoolean("Open")&&!consent){consent=true;return;}
        consent=false;dirty=true;
        switch(id){
            case 20->draft.putInt("Mode",Math.floorMod(draft.getInt("Mode")+(button==1?-1:1),3));
            case 21->{draft.putInt("Sample",1);apply();}
            case 22->{draft.putInt("Sample",2);apply();}
            case 23->{draft.putBoolean("Open",!draft.getBoolean("Open"));draft.putBoolean("Consent",true);}
            default->{
                int field=(id-30)/2;
                if(field<0||field>3)return;
                int step=field==0?1:selected>=12?(button==1?1:hasShiftDown()?1000:250):hasShiftDown()?8:1;
                int max=field==0?5:selected>=12?FreightSlots.TANK:64;
                int min=field==0||field==2?0:1;
                var name=FIELDS[field];
                draft.putInt(name,Math.clamp(draft.getInt(name)+(id%2==0?-step:step),min,max));
            }
        }
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(lane.isMouseOver(x,y)){
            setFocused(lane);lane.setFocused(true);return lane.mouseClicked(x,y,button);
        }
        lane.setFocused(false);
        int id=ui.hit(x-leftPos,y-topPos);
        if(id>=0){change(id,button);return true;}
        return super.mouseClicked(x,y,button);
    }
    private static int tint(int mode){return mode==1?TEAL:mode==2?AMBER:FAINT;}
    @Override protected void renderBg(GuiGraphics g,float dt,int mx,int my){
        if(draft==null&&!menu.view.isEmpty())select(selected);
        ui.start(g,leftPos,topPos,imageWidth,imageHeight,mx,my);
        ui.text(title,13,6,104,ICE);
        ui.text(num(menu.view.getInt("Energy")+" FE"),119,6,72,BLUE);
        if(menu.large()){
            int fee=LogisticsMath.Vehicle.WARP.fuel(0),stored=menu.view.getInt("OrbitalFE");
            ui.bar(119,16,72,stored,fee,stored>=fee?TEAL:AMBER);
            if(mx>=leftPos+119&&mx<leftPos+191&&my>=topPos&&my<=topPos+20)ui.hover=f("orbit_fee",stored,fee);
        }
        ui.text(f("live",menu.view.getInt("Active"),menu.view.getInt("Trips")),194,6,113,TEAL);
        g.fill(171,20,172,222,EDGE);
        for(int i=0;i<16;i++){
            if(!menu.enabled(i))continue;
            int x=TowerMenu.x(i),y=TowerMenu.y(i);
            g.fill(x,y,x+16,y+16,0xff172d3d);g.renderOutline(x-1,y-1,18,18,i==selected&&i<12?ICE:EDGE);
            if(i>=12){ui.text(f("gear_"+i),x-2,y+19,38,FAINT);continue;}
            var rule=menu.view.getCompound("Slot"+i);
            int mode=rule.getInt("Mode"),color=tint(mode);
            int amount=rule.getInt("Held")+rule.getInt("Pending");
            ui.key(i,x-2,y+18,21,11,num((i+1)+(amount>0?"*":"")),color,
                f("choose",f("mode_"+mode),item(rule.getString("Filter"),false),rule.getString("Lane")));
        }
        int tanks=menu.large()?4:2;
        for(int i=0;i<tanks;i++){
            var rule=menu.view.getCompound("Slot"+(12+i));
            int x=8+40*i,color=i%2==0?BLUE:VIOLET;
            String fluid=rule.getString("Stock");
            int quantity=rule.getInt("Count");
            ui.key(12+i,x,86,37,14,f("tank_"+(i%2),i/2+1),selected==i+12?ICE:color,
                    f("tank",item(fluid,true),quantity,FreightSlots.TANK));
            ui.bar(x,103,37,quantity,FreightSlots.TANK,color);
        }
        for(int i=16;i<menu.slots.size();i++){
            var slot=menu.getSlot(i);g.renderOutline(slot.x-1,slot.y-1,18,18,EDGE);
        }
        if(draft!=null){
            var rule=menu.view.getCompound("Slot"+selected);
            ui.text(f("bay",selected+1),177,24,53,ICE);
            int mode=draft.getInt("Mode");
            ui.key(20,232,21,73,f("mode_"+mode),tint(mode));
            ui.text(f("lane"),177,44,28,FAINT);
            int sample=draft.getInt("Sample");
            var filter=sample==1?f("pending_sample"):sample==2?f("any"):item(draft.getString("Filter"),selected>=12);
            ui.key(21,177,60,104,14,filter,BLUE,f("sample_hint"));
            ui.key(22,284,60,21,num("×"),FAINT);
            for(int i=0;i<4;i++){
                int y=78+i*16;
                boolean active=i==0||i==3||i==1&&mode==2||i==2&&mode==1;
                int c=active?ICE:FAINT;
                ui.text(f("policy_"+i),177,y+3,56,c);
                ui.key(30+i*2,235,y,15,14,num("−"),FAINT,f("help_"+i));
                ui.text(num(draft.getInt(FIELDS[i])),254,y+3,33,c);
                ui.key(31+i*2,290,y,15,14,num("+"),FAINT,f("help_"+i));
            }
            boolean open=draft.getBoolean("Open");
            ui.key(23,177,143,128,14,f(consent?"confirm":open?"public":"private"),consent||open?ROSE:TEAL,f("sharing"));
            ui.text(f("held",rule.getInt("Held"),rule.getInt("Pending")),178,162,127,FAINT);
            ui.key(24,177,175,79,f(dirty?"commit":"apply"),dirty?AMBER:TEAL);
            ui.key(26,259,175,46,f("reset"),FAINT);
            ui.key(25,177,193,128,15,f("traffic"),BLUE,f("traffic_help"));
            if(!dirty&&rule.contains("Retained")){
                int net=rule.getInt("Retained"),moving=rule.getInt("Moving"),gap=rule.getInt("Missing");
                ui.text(f("demand_balance",net,moving,gap),178,213,126,gap>0?AMBER:TEAL);
                if(mx>=leftPos+177&&mx<leftPos+305&&my>=topPos+211&&my<topPos+224)
                    ui.hover=f("demand_detail",net,rule.getInt("Count"),rule.getInt("CapacityGoal"),moving);
            }else ui.text(f(selected<12?"steps":"mb"),178,213,126,FAINT);
        }
        ui.finish();
    }
    @Override protected void renderLabels(GuiGraphics g,int x,int y){}
    @Override public void render(GuiGraphics g,int x,int y,float dt){
        super.render(g,x,y,dt);renderTooltip(g,x,y);
        if(ui.hover!=null&&menu.getCarried().isEmpty())g.renderTooltip(font,ui.hover,x,y);
    }
}
