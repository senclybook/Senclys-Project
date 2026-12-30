package plan.sencly;

import java.util.List;
import net.minecraft.Util;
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
    private static final int AERO_CYAN=TeamTechScreen.AERO_CYAN;
    private static final int AERO_ORANGE=TeamTechScreen.AERO_ORANGE;
    private static final int AERO_STEEL=TeamTechScreen.AERO_STEEL;
    private static final int HOLO_BORDER=0xFF27455E;

    private final ControlDeck ui=new ControlDeck();
    private final net.minecraft.core.BlockPos machine=FxSounds.Client.target(LogisticsTower.TowerBE.class);
    private final float[] rowGlow=new float[TowerMenu.ROWS];
    private final long openedAt=Util.getMillis();
    private long lastFrameMs=openedAt;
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
    private static int tint(int mode){return mode==1?AERO_CYAN:mode==2?AERO_ORANGE:FAINT;}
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

    // ---- Holographic Aerospace Visual Primitives ----

    private static int withAlpha(int color,int a){
        return (color&0x00FFFFFF)|(Math.clamp(a,0,255)<<24);
    }

    private static void drawHoloShell(GuiGraphics g,int w,int h,long now){
        // Deep holographic glass container shell aligned to exact 314x228 TowerMenu coordinates
        g.fillGradient(2,0,w,2,0xEC0D1C2E,0xEC0D1C2E);
        g.fillGradient(0,2,w,h-2,0xEC0B1726,0xF4060F1B);
        g.fillGradient(0,h-2,w-2,h,0xF4060F1B,0xF4060F1B);
        g.fillGradient(2,2,w-2,20,0xE813253B,0xDC0B1726);
        g.fill(2,0,w,1,withAlpha(AERO_CYAN,175));
        g.fill(0,h-1,w-2,h,withAlpha(AERO_CYAN,145));
        g.fill(0,2,1,h-1,HOLO_BORDER);
        g.fill(w-1,1,w,h-2,HOLO_BORDER);
        g.fill(1,1,2,2,AERO_CYAN);
        g.fill(w-2,h-2,w-1,h-1,AERO_CYAN);
        // White-orange & plasma-cyan header trim bars
        g.fill(2,1,78,3,AERO_ORANGE);
        g.fill(80,1,w-2,2,AERO_CYAN);
        g.fill(2,19,w-2,20,0x88294A65);
        g.fill(2,19,64,20,AERO_ORANGE);
        // Aerospace corner brackets
        g.fill(0,0,9,1,AERO_CYAN);g.fill(0,0,1,9,AERO_CYAN);
        g.fill(w-9,0,w,1,AERO_ORANGE);g.fill(w-1,0,w,9,AERO_ORANGE);
        g.fill(0,h-1,9,h,AERO_ORANGE);g.fill(0,h-9,1,h,AERO_ORANGE);
        g.fill(w-9,h-1,w,h,AERO_CYAN);g.fill(w-1,h-9,w,h,AERO_CYAN);
        // Left header twin beacons
        g.fill(5,5,7,16,AERO_ORANGE);
        g.fill(8,5,9,16,AERO_CYAN);
        // Subtle live scanline sheen across shell
        int sy=22+(int)((now/32L)%(h-28));
        g.fill(2,sy,w-2,sy+1,0x143CE6F2);
    }

    private static void drawFlowBar(GuiGraphics g,int x,int y,int w,int h,long value,long cap,int accent,long now,boolean active){
        if(w<4)return;
        g.fill(x,y,x+w,y+h,0xCC040A13);
        int fill=ControlDeck.pixels(w,value,Math.max(1L,cap));
        if(fill>0){
            g.fill(x,y,x+fill,y+h,accent);
            if(active){
                int pulse=x+(int)((now/24L)%(w+14))-10;
                int a=Math.max(x,pulse),b=Math.min(x+fill,pulse+8);
                if(a<b)g.fill(a,y,b,y+h,0x99FFFFFF);
            }
        }
    }

    private void header(GuiGraphics g,int x,int y,long now){
        var t=menu.view;
        int energy=t.getInt("Energy");
        int energyCap=menu.large()?LogisticsMath.ILS_CAPACITY:LogisticsMath.PLS_CAPACITY;
        int drones=t.getInt("Drones"),vessels=t.getInt("Vessels"),activeTrips=t.getInt("Active");

        // Energy status pill with live animated energy flow bar
        g.fill(12,3,111,18,0xCC071322);
        g.renderOutline(12,3,99,15,withAlpha(AERO_CYAN,155));
        g.fill(13,4,15,17,AERO_CYAN);
        ui.text(d("power",energy),18,5,90,AERO_CYAN);
        drawFlowBar(g,16,15,92,2,energy,energyCap,AERO_CYAN,now,energy>0);

        // Fleet / drone-bay status pill with animated activity flow bar
        g.fill(113,3,243,18,0xCC071322);
        g.renderOutline(113,3,130,15,withAlpha(activeTrips>0?AERO_CYAN:AERO_ORANGE,155));
        g.fill(114,4,116,17,activeTrips>0?AERO_CYAN:AERO_ORANGE);
        if(activeTrips>0){
            float blink=.5f+.5f*(float)Math.sin(now*.007);
            g.fill(236,6,239,9,withAlpha(AERO_CYAN,Math.round(135+120*blink)));
        }
        ui.text(menu.large()?d("fleet",drones,vessels):d("drones",drones),119,5,116,ICE);
        int fleetCap=menu.large()?LogisticsMath.MAX_DRONES+LogisticsMath.MAX_VESSELS:LogisticsMath.MAX_DRONES;
        drawFlowBar(g,117,15,123,2,drones+vessels,fleetCap,activeTrips>0?AERO_CYAN:AERO_ORANGE,now,activeTrips>0||drones+vessels>0);

        // Tier badge
        g.fill(245,3,308,18,0xCC0A1524);
        g.renderOutline(245,3,63,15,withAlpha(AERO_ORANGE,165));
        g.fill(246,4,248,17,AERO_ORANGE);
        ui.text(d("tier_"+Math.clamp(t.getInt("Tier"),1,3)),251,6,54,AERO_ORANGE);

        if(y>=1&&y<19){
            if(x<111&&menu.large())ui.hover=f("orbit_fee",t.getInt("OrbitalFE"),LogisticsMath.Vehicle.WARP.fuel(0));
            else if(x>=111&&x<244)ui.hover=f("live",activeTrips,t.getInt("Trips"));
        }
        if(menu.details){
            ui.key(4,6,21,49,d("back"),AERO_CYAN);
            var id=material(rule(selected));
            ui.text(d("edit",selected+1,id.isBlank()?f("any"):item(id,tank(selected))),61,24,243,ICE);
            return;
        }
        int pages=menu.large()?3:2;
        for(int i=0;i<pages;i++){
            boolean on=menu.page==i;
            ui.key(i,6+38*i,21,36,num((i*4+1)+"–"+(i*4+4)),on?AERO_CYAN:FAINT);
            if(on)g.fill(8+38*i,34,40+38*i,35,AERO_ORANGE);
        }
        boolean onTank=menu.page==3;
        ui.key(3,6+38*pages,21,36,d("tanks"),onTank?AERO_CYAN:FAINT);
        if(onTank)g.fill(8+38*pages,34,40+38*pages,35,AERO_ORANGE);
        ui.key(4,162,21,79,d("settings",selected+1),ICE);
        ui.key(5,244,21,64,14,f("traffic"),AERO_CYAN,f("traffic_help"));
    }

    private void row(GuiGraphics g,int i,int x,int my,float dtSec,long now){
        var r=rule(i);
        if(r.isEmpty())return;
        int slotRow=i%TowerMenu.ROWS;
        int y=36+25*slotRow,base=ROW+i*10,mode=r.getInt("Mode");
        int count=r.getInt("Count"),target=r.getInt("Target"),moving=r.getInt("Airborne");
        boolean tank=tank(i),picked=choosing&&selected==i,sel=selected==i;
        int modeCol=tint(mode);

        boolean overRow=inside(x,my,5,y,304,24);
        float targetGlow=sel?1f:overRow?0.65f:0f;
        rowGlow[slotRow]+=(targetGlow-rowGlow[slotRow])*Math.min(1f,dtSec*10f);
        float glow=rowGlow[slotRow];

        int bg=ControlDeck.blend(0xD8091524,sel?0xEE13273E:0xE40F2035,glow);
        int edge=ControlDeck.blend(HOLO_BORDER,sel?AERO_CYAN:modeCol,glow);
        g.fill(5,y,309,y+24,bg);
        g.renderOutline(5,y,304,24,edge);
        g.fill(6,y+1,8,y+23,sel?AERO_ORANGE:modeCol);
        if(sel){
            g.fill(304,y,309,y+1,AERO_CYAN);
            g.fill(308,y,309,y+5,AERO_CYAN);
        }

        // Animated stock + inbound transit progress flow bar along row bottom
        if(target>0){
            int barW=122;
            g.fill(30,y+21,30+barW,y+23,0xCC040A13);
            int stockPx=ControlDeck.pixels(barW,Math.min(count,target),target);
            int inboundPx=moving>0?ControlDeck.pixels(barW,Math.min(count+moving,target),target):stockPx;
            if(inboundPx>stockPx){
                float p=.55f+.45f*(float)Math.sin(now*.008);
                g.fill(30+stockPx,y+21,30+inboundPx,y+23,withAlpha(AERO_CYAN,Math.round(110+115*p)));
            }
            if(stockPx>0){
                int barCol=mode==2?AERO_ORANGE:mode==1?AERO_CYAN:BLUE;
                g.fill(30,y+21,30+stockPx,y+23,barCol);
                if(moving>0||r.getBoolean("SteadySupply")){
                    int sh=30+(int)((now/22L)%(barW+12))-8;
                    int a=Math.max(30,sh),b=Math.min(30+stockPx,sh+8);
                    if(a<b)g.fill(a,y+21,b,y+23,0x88FFFFFF);
                }
            }
        }

        String id=material(r);
        if(tank){
            g.fill(7,y+4,26,y+20,0xCC06101D);
            g.renderOutline(7,y+4,19,16,withAlpha(i%2==0?AERO_CYAN:VIOLET,150));
            ui.text(f("tank_"+(i%2),(i-FreightSlots.GOODS)/2+1),9,y+8,17,i%2==0?AERO_CYAN:VIOLET);
        }else{
            // Preserve EXACT TowerMenu slot coordinates (sx=8, sy=40+25*(i%4))!
            int sx=TowerMenu.x(i),sy=TowerMenu.y(i);
            g.fill(sx,sy,sx+16,sy+16,0xE8050D18);
            g.renderOutline(sx-1,sy-1,18,18,sel?AERO_CYAN:HOLO_BORDER);
            if(sel){
                g.fill(sx-1,sy-1,sx+3,sy,AERO_ORANGE);
                g.fill(sx-1,sy-1,sx,sy+3,AERO_ORANGE);
            }
            if(!menu.getSlot(i).hasItem()&&!id.isBlank()){
                var key=ResourceLocation.tryParse(id);
                if(key!=null&&BuiltInRegistries.ITEM.containsKey(key)){
                    g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(key)),sx,sy);
                    g.fill(sx,sy,sx+16,sy+16,0x650B1927);
                }
            }
        }

        var name=id.isBlank()?d(tank?"choose_medium":"choose"):item(id,tank);
        ui.key(base,29,y+1,94,12,picked?d("picking"):name,picked?AERO_ORANGE:id.isBlank()?BLUE:ICE,
            picked?d("sample_help"):d("choose_help",name));

        // Color-coded Supply / Demand / Storage Mode Pill with hover glow
        ui.key(base+MODE,125,y+1,29,13,f("mode_"+mode),modeCol,d("mode_"+mode));
        if(mode!=0){
            g.fill(126,y+12,153,y+13,modeCol);
        }

        ui.text(num(count+"/"+target),30,y+14,63,ICE);
        if(moving>0)ui.text(d("moving",moving),95,y+14,60,AERO_CYAN);
        if(x>=28&&x<155&&my>=y+13&&my<y+23)
            ui.hover=d(tank?"tally_mb":"tally",count,target,moving);

        int left=156;
        var caps=caps(i);
        for(int k=0;k<caps.length;k++){
            int n=caps[k],width=tank?(k==2?37:33):(k==0?18:k==1?24:30);
            boolean eq=n==target;
            ui.key(base+FIRST_CAP+k,left,y+4,width,16,num(n),eq?AERO_CYAN:FAINT,d(tank?"limit_mb":"limit",n));
            if(eq){
                g.renderOutline(left,y+4,width,16,AERO_CYAN);
                g.fill(left+2,y+19,left+width-2,y+20,AERO_ORANGE);
            }
            left+=width+1;
        }
        if(tank){
            ui.text(num("mB"),278,y+8,26,FAINT);return;
        }

        boolean on=r.getBoolean("SteadySupply"),eligible=canSupply(i,r);
        int rate=r.getInt("Proven");
        var help=rate<=0?d("locked",TelemetryScreen.OPEN.getTranslatedKeyMessage()):
            mode!=1?d("supply_only",rate):d("direct_help",rate,FreightSlots.SteadySupply.COST);
        ui.key(base+STEADY,263,y+4,44,16,on?d("on"):d("direct"),on?AERO_CYAN:eligible?BLUE:FAINT,help);
        if(on){
            float pulse=.5f+.5f*(float)Math.sin(now*.006);
            g.renderOutline(263,y+4,44,16,withAlpha(AERO_CYAN,Math.round(140+115*pulse)));
        }
    }

    private void advanced(GuiGraphics g,int x,int y){
        g.fill(6,36,155,133,0xCC071322);
        g.renderOutline(6,36,149,97,withAlpha(AERO_ORANGE,135));
        g.fill(7,37,9,132,AERO_ORANGE);

        g.fill(159,36,309,133,0xCC071322);
        g.renderOutline(159,36,150,97,withAlpha(AERO_CYAN,135));
        g.fill(160,37,162,132,AERO_CYAN);

        var live=rule(selected);
        ui.text(f("mode_"+draft.getInt("Mode")),11,42,42,tint(draft.getInt("Mode")));
        ui.text(f("held",live.getInt("Held"),live.getInt("Pending")),52,42,100,FAINT);
        ui.text(f("lane"),11,61,29,FAINT);
        ControlDeck.editFrame(g,41,57,108,16,lane.isFocused());

        boolean open=draft.getBoolean("Open");
        ui.key(23,11,76,138,15,f(consent?"confirm":open?"public":"private"),consent||open?ROSE:AERO_CYAN,f("sharing"));
        for(int i=0;i<FIELDS.length;i++){
            int top=38+17*i;
            ui.text(f("policy_"+i),164,top+3,52,ICE);
            ui.key(30+i*2,217,top,16,14,num("−"),FAINT,f("help_"+i));
            ui.text(num(draft.getInt(FIELDS[i])),239,top+3,45,ICE);
            ui.key(31+i*2,290,top,16,14,num("+"),FAINT,f("help_"+i));
        }
        if(live.contains("Retained")){
            int net=live.getInt("Retained"),moving=live.getInt("Moving"),gap=live.getInt("Missing");
            ui.text(f("demand_balance",net,moving,gap),11,98,142,gap>0?AERO_ORANGE:AERO_CYAN);
            if(x>=8&&x<154&&y>=95&&y<108)
                ui.hover=f("demand_detail",net,live.getInt("Count"),live.getInt("CapacityGoal"),moving);
        }else ui.text(d("in_flight",live.getInt("Airborne")),11,98,138,FAINT);
        ui.key(26,11,115,58,f("reset"),FAINT);
        ui.key(24,74,115,75,f(dirty?"commit":"apply"),dirty?AERO_ORANGE:AERO_CYAN);
        ui.text(d(tank(selected)?"steps_mb":"steps"),164,118,141,FAINT);
    }

    private void inventory(GuiGraphics g,long now){
        g.fill(6,136,308,137,HOLO_BORDER);
        g.fill(6,136,68,137,AERO_ORANGE);
        g.fill(70,136,170,137,withAlpha(AERO_CYAN,175));

        // Player inventory holographic bay (slot positions 100% unchanged!)
        g.fill(6,140,170,224,0xCC071220);
        g.renderOutline(6,140,164,84,HOLO_BORDER);
        for(int i=LogisticsTower.SIZE;i<menu.slots.size();i++){
            var slot=menu.getSlot(i);
            boolean pickable=choosing&&slot.hasItem();
            g.fill(slot.x,slot.y,slot.x+16,slot.y+16,0xD0050C16);
            g.renderOutline(slot.x-1,slot.y-1,18,18,pickable?AERO_CYAN:AERO_STEEL);
        }

        // Gear & telemetry bay (right side)
        g.fill(176,140,309,224,0xCC071220);
        g.renderOutline(176,140,133,84,withAlpha(AERO_CYAN,120));
        g.fill(177,141,179,223,AERO_CYAN);

        for(int i=LogisticsTower.CARGO_SLOTS;i<LogisticsTower.SIZE;i++)if(menu.enabled(i)){
            // Preserve EXACT gear slot coordinates (183 + 33*(i-12), 148)!
            int sx=TowerMenu.x(i),sy=TowerMenu.y(i);
            boolean stocked=menu.getSlot(i).hasItem();
            g.fill(sx,sy,sx+16,sy+16,0xE4050C16);
            g.renderOutline(sx-1,sy-1,18,18,stocked?withAlpha(AERO_CYAN,190):HOLO_BORDER);
            // Status LED pip above each gear bay
            g.fill(sx+6,sy-4,sx+10,sy-2,stocked?AERO_CYAN:AERO_STEEL);
            ui.text(f("gear_"+i),sx-5,sy+20,31,stocked?ICE:FAINT);
        }

        if(choosing){
            ui.text(d("sample_help"),182,185,123,AERO_ORANGE);
            ui.key(6,182,202,122,d("cancel"),FAINT);return;
        }
        var r=rule(selected);
        int rate=r.getInt("Proven");
        if(menu.details){
            ui.text(f("live",menu.view.getInt("Active"),menu.view.getInt("Trips")),182,185,123,FAINT);
            if(menu.large())ui.text(f("orbit_fee",menu.view.getInt("OrbitalFE"),LogisticsMath.Vehicle.WARP.fuel(0)),182,202,123,BLUE);
        }else{
            if(r.getBoolean("SteadySupply"))ui.text(d("running",rate),182,185,123,AERO_CYAN);
            else if(rate>0)ui.text(d("proven",rate),182,185,123,BLUE);
            else ui.text(d(tank(selected)?"tank_steps":"hint"),182,185,123,FAINT);
            if(!r.getString("Filter").isEmpty()){
                ui.key(7,182,202,122,14,d("clear",selected+1),FAINT,d("clear_help"));
            }else ui.text(d("unfiltered",selected+1),182,205,123,FAINT);
        }
    }

    private void renderScreenVeil(GuiGraphics g,long now,float intro){
        int aTop=Math.round(145*intro),aBot=Math.round(185*intro);
        g.fillGradient(0,0,width,height,(aTop<<24)|0x040B16,(aBot<<24)|0x030811);
        int scanY=(int)((now/28L)%(height+36))-18;
        g.fillGradient(0,scanY-10,width,scanY,0x003CE6F2,withAlpha(AERO_CYAN,Math.round(18*intro)));
        g.fill(0,scanY,width,scanY+1,withAlpha(AERO_CYAN,Math.round(28*intro)));
        int cCyan=withAlpha(AERO_CYAN,Math.round(190*intro));
        int cOrange=withAlpha(AERO_ORANGE,Math.round(190*intro));
        int m=4,len=12;
        g.fill(m,m,m+len,m+1,cCyan);g.fill(m,m,m+1,m+len,cCyan);
        g.fill(width-m-len,m,width-m,m+1,cOrange);g.fill(width-m-1,m,width-m,m+len,cOrange);
        g.fill(m,height-m-1,m+len,height-m,cOrange);g.fill(m,height-m-len,m+1,height-m,cOrange);
        g.fill(width-m-len,height-m-1,width-m,height-m,cCyan);g.fill(width-m-1,height-m-len,width-m,height-m,cCyan);
    }

    @Override protected void renderBg(GuiGraphics g,float dt,int mx,int my){
        long now=Util.getMillis();
        float dtSec=Math.clamp((now-lastFrameMs)/1000f,0.001f,0.08f);
        lastFrameMs=now;
        float intro=Math.clamp((now-openedAt)/240f,0f,1f);
        intro=1f-(1f-intro)*(1f-intro)*(1f-intro);
        renderScreenVeil(g,now,intro);

        try(var panel=ui.start(g,leftPos,topPos,imageWidth,imageHeight,mx,my)){
            drawHoloShell(g,imageWidth,imageHeight,now);
            int x=mx-leftPos,y=my-topPos;
            header(g,x,y,now);
            if(menu.details)advanced(g,x,y);
            else for(int j=0;j<TowerMenu.ROWS;j++)row(g,menu.page*TowerMenu.ROWS+j,x,y,dtSec,now);
            inventory(g,now);
        }
    }

    @Override protected void renderLabels(GuiGraphics g,int x,int y){}

    @Override protected void renderSlotContents(GuiGraphics g,ItemStack stack,Slot slot,String text){
        // The row already shows the complete stock. A vanilla front-stack count would contradict it.
        super.renderSlotContents(g,stack,slot,slot.index<LogisticsTower.CARGO_SLOTS&&text==null?"":text);
    }

    @Override public void render(GuiGraphics g,int x,int y,float dt){
        super.render(g,x,y,dt);renderTooltip(g,x,y);
        if(ui.hover!=null&&menu.getCarried().isEmpty()){
            ConsoleTip.show(g,font,List.of(ui.hover),x,y,AERO_CYAN,false,null);
        }
    }
}
