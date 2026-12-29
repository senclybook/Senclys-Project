package plan.sencly;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import static plan.sencly.ControlDeck.*;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class TowerScreen extends AbstractContainerScreen<TowerMenu>{
    private static final String[] FIELDS={"Priority","Target","Reserve","Batch"};
    private static final int[] CAPS={64,256,1024,4096},TANK_CAPS={1000,4000,FreightSlots.TANK};
    private static final int ROW=100,MODE=1,FIRST_CAP=2,STEADY=6;
    private final ControlDeck ui=new ControlDeck();
    private final net.minecraft.core.BlockPos machine=FxSounds.Client.target(LogisticsTower.TowerBE.class);
    private int selected;
    private CompoundTag draft;
    private EditBox lane;
    private boolean consent,dirty,choosing;
    @SubscribeEvent public static void register(RegisterMenuScreensEvent e){e.register(LogisticsTower.MENU.get(),TowerScreen::new);}
    TowerScreen(TowerMenu menu,Inventory inventory,Component name){
        super(menu,inventory,name);imageWidth=TowerMenu.W;imageHeight=TowerMenu.H;
    }
    private static Component d(String key,Object... args){return Component.translatable("logistics.sencly.dsp."+key,args);}
    private CompoundTag rule(int i){return menu.view.getCompound("Slot"+i);}
    private static boolean tank(int i){return i>=FreightSlots.GOODS;}
    private static int[] caps(int i){return tank(i)?TANK_CAPS:CAPS;}
    private static int tint(int mode){return mode==1?TEAL:mode==2?AMBER:FAINT;}
    private static String material(CompoundTag r){
        return r.getString("Filter").isBlank()?r.getString("Stock"):r.getString("Filter");
    }
    @Override protected void init(){
        super.init();
        String restore=lane==null?"":lane.getValue();
        lane=new EditBox(font,leftPos+42,topPos+58,106,14,f("lane"));
        lane.setMaxLength(40);lane.setValue(restore);lane.setTextColor(ICE);lane.visible=menu.details;
        lane.setResponder(s->{if(draft!=null&&!s.equals(draft.getString("Lane")))dirty=true;});
        addRenderableWidget(lane);
        FreightNet.send(menu.containerId,0,0,0,new CompoundTag());
    }
    void synced(){
        if(!menu.view.contains("Slot"+selected)){menu.page=0;selected=0;choosing=false;}
        if(menu.details&&!dirty&&lane!=null&&!lane.isFocused())edit();
    }
    private void edit(){
        draft=rule(selected).copy();
        lane.setValue(draft.getString("Lane"));consent=false;dirty=false;
    }
    private void details(boolean show){
        menu.details=lane.visible=show;choosing=false;
        lane.setFocused(false);setFocused(null);
        if(show)edit();else{draft=null;consent=dirty=false;}
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==256&&(menu.details||choosing)){details(false);return true;}
        if(lane.isFocused()){
            if(key==257||key==335){apply();return true;}
            lane.keyPressed(key,scan,mods);return true;
        }
        return super.keyPressed(key,scan,mods);
    }
    private void send(CompoundTag settings,long slot){
        FreightNet.send(menu.containerId,10,selected,slot,settings);
    }
    private void apply(){
        if(draft==null)return;
        draft.putString("Lane",lane.getValue());send(draft,0);details(false);
    }
    private void sample(int choice,int slot){
        var settings=rule(selected).copy();
        settings.putInt("Sample",choice);send(settings,slot);choosing=false;
    }
    private void changeRow(int i,int action,int button){
        boolean cancel=choosing&&selected==i;
        selected=i;choosing=false;
        var r=rule(i);
        if(r.isEmpty())return;
        if(action==0){
            if(button==1)sample(2,0);
            else if(!menu.getCarried().isEmpty()||r.getString("Filter").isEmpty()&&r.getInt("Count")>0)sample(1,0);
            else choosing=!cancel;
        }else if(action==STEADY){
            if(!r.getBoolean("SteadySupply")&&!canSupply(i,r))return;
            var change=new CompoundTag();change.putBoolean("SteadySupply",!r.getBoolean("SteadySupply"));
            FreightNet.send(menu.containerId,11,i,0,change);
        }else{
            // Keep rapid mode and capacity clicks coherent until the next authoritative reply.
            if(action==MODE)r.putInt("Mode",Math.floorMod(r.getInt("Mode")+(button==1?-1:1),3));
            else r.putInt("Target",caps(i)[action-FIRST_CAP]);
            send(r,0);
        }
    }
    private void change(int id,int button){
        if(id>=ROW){changeRow((id-ROW)/10,(id-ROW)%10,button);return;}
        if(id<4){menu.page=id;selected=id*TowerMenu.ROWS;choosing=false;return;}
        if(id==4){details(!menu.details);return;}
        if(id==5){
            if(menu.getCarried().isEmpty())FreightNet.send(menu.containerId,9,selected,0,new CompoundTag());
            return;
        }
        if(id==6){choosing=false;return;}
        if(id==7){sample(2,0);return;}
        if(draft==null)return;
        if(id==24){apply();return;}
        if(id==26){edit();return;}
        if(id==23&&!draft.getBoolean("Open")&&!consent){consent=true;return;}
        consent=false;dirty=true;
        if(id==23){
            draft.putBoolean("Open",!draft.getBoolean("Open"));draft.putBoolean("Consent",true);
        }else if(id>=30&&id<38){
            int field=(id-30)/2;
            int step=field==0?1:tank(selected)?(button==1?1:250):button==1?8:1;
            int max=field==0?5:tank(selected)?FreightSlots.TANK:field==3?64:FreightSlots.MAX_STOCK;
            int min=field==0||field==2?0:1;
            var name=FIELDS[field];
            draft.putInt(name,Math.clamp(draft.getInt(name)+(id%2==0?-step:step),min,max));
        }
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(lane.visible&&lane.isMouseOver(x,y)){
            setFocused(lane);lane.setFocused(true);return lane.mouseClicked(x,y,button);
        }
        lane.setFocused(false);
        int id=ui.hit(x-leftPos,y-topPos);
        if(id>=0){
            if(button==0||button==1){ControlDeck.click(machine);change(id,button);}
            return true;
        }
        if(choosing){
            for(int i=LogisticsTower.SIZE;i<menu.slots.size();i++){
                var slot=menu.getSlot(i);
                if(isHovering(slot.x,slot.y,16,16,x,y)&&slot.hasItem()){ControlDeck.click(machine);sample(3,i);return true;}
            }
            choosing=false;return true;
        }
        if(!menu.details)for(int i=0;i<TowerMenu.ROWS;i++){
            int index=menu.page*TowerMenu.ROWS+i;
            if(isHovering(6,36+25*i,149,24,x,y)&&!rule(index).isEmpty()){
                selected=index;
                if(tank(index)||x>=leftPos+26){ControlDeck.click(machine);return true;}
            }
        }
        return super.mouseClicked(x,y,button);
    }
    private boolean canSupply(int i,CompoundTag r){
        return FreightSlots.SteadySupply.eligible(i,LogisticsMath.Mode.byOrdinal(r.getInt("Mode")),
            r.getString("Filter"),r.getInt("Proven"));
    }
    private void header(GuiGraphics g,int x,int y){
        var t=menu.view;
        TeamTechScreen.aeroPill(g,12,4,99,13,TeamTechScreen.AERO_CYAN);
        TeamTechScreen.aeroPill(g,113,4,130,13,TeamTechScreen.AERO_ORANGE);
        TeamTechScreen.aeroPill(g,245,4,63,13,TeamTechScreen.AERO_CYAN);
        ui.text(d("power",t.getInt("Energy")),16,6,92,TeamTechScreen.AERO_CYAN);
        ui.text(menu.large()?d("fleet",t.getInt("Drones"),t.getInt("Vessels")):d("drones",t.getInt("Drones")),118,6,122,ICE);
        ui.text(d("tier_"+Math.clamp(t.getInt("Tier"),1,3)),250,6,56,TeamTechScreen.AERO_ORANGE);
        if(y>=1&&y<19){
            if(x<111&&menu.large())ui.hover=f("orbit_fee",t.getInt("OrbitalFE"),LogisticsMath.Vehicle.WARP.fuel(0));
            else if(x>=111&&x<244)ui.hover=f("live",t.getInt("Active"),t.getInt("Trips"));
        }
        if(menu.details){
            ui.key(4,6,21,49,d("back"),BLUE);
            var id=material(rule(selected));
            ui.text(d("edit",selected+1,id.isBlank()?f("any"):item(id,tank(selected))),61,24,243,ICE);
            return;
        }
        int pages=menu.large()?3:2;
        for(int i=0;i<pages;i++)ui.key(i,6+38*i,21,36,num((i*4+1)+"–"+(i*4+4)),menu.page==i?TEAL:FAINT);
        ui.key(3,6+38*pages,21,36,d("tanks"),menu.page==3?TEAL:FAINT);
        ui.key(4,162,21,79,d("settings",selected+1),ICE);
        ui.key(5,244,21,64,14,f("traffic"),BLUE,f("traffic_help"));
    }
    private void row(GuiGraphics g,int i,int x,int my){
        var r=rule(i);
        if(r.isEmpty())return;
        int y=36+25*(i%TowerMenu.ROWS),base=ROW+i*10,mode=r.getInt("Mode");
        int count=r.getInt("Count"),target=r.getInt("Target"),moving=r.getInt("Airborne");
        boolean tank=tank(i),picked=choosing&&selected==i;
        int color=tint(mode);
        g.fill(5,y,309,y+24,selected==i?0xF41A283A:TeamTechScreen.AERO_PANEL);
        g.renderOutline(5,y,304,24,selected==i?TeamTechScreen.AERO_CYAN:TeamTechScreen.AERO_STEEL);
        g.fill(6,y+1,8,y+23,selected==i?TeamTechScreen.AERO_ORANGE:mode==1?TeamTechScreen.AERO_CYAN:mode==2?TeamTechScreen.AERO_ORANGE:TeamTechScreen.AERO_STEEL);
        if(target>0){
            int barW=Math.clamp((int)(122L*Math.min(count,target)/target),0,122);
            g.fill(30,y+22,152,y+23,TeamTechScreen.AERO_STEEL);
            if(barW>0)g.fill(30,y+22,30+barW,y+23,mode==2?TeamTechScreen.AERO_ORANGE:TeamTechScreen.AERO_CYAN);
        }
        String id=material(r);
        if(tank){
            ui.text(f("tank_"+(i%2),(i-FreightSlots.GOODS)/2+1),8,y+7,21,i%2==0?BLUE:VIOLET);
        }else{
            int sx=TowerMenu.x(i),sy=TowerMenu.y(i);
            g.fill(sx,sy,sx+16,sy+16,BASE);g.renderOutline(sx-1,sy-1,18,18,selected==i?TEAL:EDGE);
            if(!menu.getSlot(i).hasItem()&&!id.isBlank()){
                var key=ResourceLocation.tryParse(id);
                if(key!=null&&BuiltInRegistries.ITEM.containsKey(key)){
                    g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(key)),sx,sy);
                    g.fill(sx,sy,sx+16,sy+16,0x650b1927);
                }
            }
        }
        var name=id.isBlank()?d(tank?"choose_medium":"choose"):item(id,tank);
        ui.key(base,29,y+1,94,12,picked?d("picking"):name,picked?AMBER:id.isBlank()?BLUE:ICE,
            picked?d("sample_help"):d("choose_help",name));
        ui.key(base+MODE,125,y+1,29,13,f("mode_"+mode),color,d("mode_"+mode));
        ui.text(num(count+"/"+target),30,y+15,63,ICE);
        if(moving>0)ui.text(d("moving",moving),95,y+15,60,TEAL);
        if(x>=28&&x<155&&my>=y+14&&my<y+24)
            ui.hover=d(tank?"tally_mb":"tally",count,target,moving);
        int left=156;
        var caps=caps(i);
        for(int k=0;k<caps.length;k++){
            int n=caps[k],width=tank?(k==2?37:33):(k==0?18:k==1?24:30);
            ui.key(base+FIRST_CAP+k,left,y+4,width,16,num(n),n==target?TEAL:FAINT,d(tank?"limit_mb":"limit",n));
            if(n==target)g.renderOutline(left,y+4,width,16,TEAL);
            left+=width+1;
        }
        if(tank){
            ui.text(num("mB"),278,y+8,26,FAINT);return;
        }
        boolean on=r.getBoolean("SteadySupply"),eligible=canSupply(i,r);
        int rate=r.getInt("Proven");
        var help=rate<=0?d("locked",TelemetryScreen.OPEN.getTranslatedKeyMessage()):
            mode!=1?d("supply_only",rate):d("direct_help",rate,FreightSlots.SteadySupply.COST);
        ui.key(base+STEADY,263,y+4,44,16,on?d("on"):d("direct"),on?TEAL:eligible?BLUE:FAINT,help);
    }
    private void advanced(GuiGraphics g,int x,int y){
        TeamTechScreen.aeroSurface(g,6,36,149,97,true);
        TeamTechScreen.aeroSurface(g,159,36,150,97,true);
        g.fill(7,37,9,132,TeamTechScreen.AERO_ORANGE);
        g.fill(160,37,162,132,TeamTechScreen.AERO_CYAN);
        var live=rule(selected);
        ui.text(f("mode_"+draft.getInt("Mode")),9,42,42,tint(draft.getInt("Mode")));
        ui.text(f("held",live.getInt("Held"),live.getInt("Pending")),50,42,104,FAINT);
        ui.text(f("lane"),10,61,29,FAINT);
        boolean open=draft.getBoolean("Open");
        ui.key(23,9,76,140,15,f(consent?"confirm":open?"public":"private"),consent||open?ROSE:TEAL,f("sharing"));
        for(int i=0;i<FIELDS.length;i++){
            int top=38+17*i;
            ui.text(f("policy_"+i),163,top+3,54,ICE);
            ui.key(30+i*2,217,top,16,14,num("−"),FAINT,f("help_"+i));
            ui.text(num(draft.getInt(FIELDS[i])),239,top+3,45,ICE);
            ui.key(31+i*2,290,top,16,14,num("+"),FAINT,f("help_"+i));
        }
        if(live.contains("Retained")){
            int net=live.getInt("Retained"),moving=live.getInt("Moving"),gap=live.getInt("Missing");
            ui.text(f("demand_balance",net,moving,gap),10,98,144,gap>0?AMBER:TEAL);
            if(x>=8&&x<154&&y>=95&&y<108)
                ui.hover=f("demand_detail",net,live.getInt("Count"),live.getInt("CapacityGoal"),moving);
        }else ui.text(d("in_flight",live.getInt("Airborne")),10,98,140,FAINT);
        ui.key(26,9,115,60,f("reset"),FAINT);
        ui.key(24,74,115,75,f(dirty?"commit":"apply"),dirty?AMBER:TEAL);
        ui.text(d(tank(selected)?"steps_mb":"steps"),163,118,142,FAINT);
    }
    private void inventory(GuiGraphics g){
        g.fill(6,136,308,137,TeamTechScreen.AERO_STEEL);
        g.fill(6,136,54,137,TeamTechScreen.AERO_ORANGE);
        TeamTechScreen.aeroSurface(g,6,140,164,84,true);
        TeamTechScreen.aeroSurface(g,176,140,133,84,true);
        for(int i=LogisticsTower.SIZE;i<menu.slots.size();i++){
            var slot=menu.getSlot(i);g.renderOutline(slot.x-1,slot.y-1,18,18,choosing&&slot.hasItem()?TeamTechScreen.AERO_CYAN:TeamTechScreen.AERO_STEEL);
        }
        g.fill(173,142,174,222,TeamTechScreen.AERO_STEEL);
        for(int i=LogisticsTower.CARGO_SLOTS;i<LogisticsTower.SIZE;i++)if(menu.enabled(i)){
            int x=TowerMenu.x(i),y=TowerMenu.y(i);
            g.fill(x,y,x+16,y+16,TeamTechScreen.AERO_SLATE);g.renderOutline(x-1,y-1,18,18,TeamTechScreen.AERO_STEEL);
            ui.text(f("gear_"+i),x-5,y+20,31,FAINT);
        }
        if(choosing){
            ui.text(d("sample_help"),180,185,127,AMBER);
            ui.key(6,180,202,126,d("cancel"),FAINT);return;
        }
        var r=rule(selected);
        int rate=r.getInt("Proven");
        if(menu.details){
            ui.text(f("live",menu.view.getInt("Active"),menu.view.getInt("Trips")),180,185,127,FAINT);
            if(menu.large())ui.text(f("orbit_fee",menu.view.getInt("OrbitalFE"),LogisticsMath.Vehicle.WARP.fuel(0)),180,202,127,BLUE);
        }else{
            if(r.getBoolean("SteadySupply"))ui.text(d("running",rate),180,185,127,TEAL);
            else if(rate>0)ui.text(d("proven",rate),180,185,127,BLUE);
            else ui.text(d(tank(selected)?"tank_steps":"hint"),180,185,127,FAINT);
            if(!r.getString("Filter").isEmpty()){
                ui.key(7,180,202,126,14,d("clear",selected+1),FAINT,d("clear_help"));
            }else ui.text(d("unfiltered",selected+1),180,205,127,FAINT);
        }
    }
    @Override protected void renderBg(GuiGraphics g,float dt,int mx,int my){
        try(var panel=ui.start(g,leftPos,topPos,imageWidth,imageHeight,mx,my)){
            TeamTechScreen.aeroShell(g,0,0,imageWidth,imageHeight,TeamTechScreen.AERO_ORANGE);
            int x=mx-leftPos,y=my-topPos;
            header(g,x,y);
            if(menu.details)advanced(g,x,y);
            else for(int j=0;j<TowerMenu.ROWS;j++)row(g,menu.page*TowerMenu.ROWS+j,x,y);
            inventory(g);
        }
    }
    @Override protected void renderLabels(GuiGraphics g,int x,int y){}
    @Override protected void renderSlotContents(GuiGraphics g,ItemStack stack,Slot slot,String text){
        // The row already shows the complete stock. A vanilla front-stack count would contradict it.
        super.renderSlotContents(g,stack,slot,slot.index<LogisticsTower.CARGO_SLOTS&&text==null?"":text);
    }
    @Override public void render(GuiGraphics g,int x,int y,float dt){
        super.render(g,x,y,dt);renderTooltip(g,x,y);
        if(ui.hover!=null&&menu.getCarried().isEmpty())g.renderTooltip(font,ui.hover,x,y);
    }
}
