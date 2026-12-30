package plan.sencly;

import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import static plan.sencly.ControlDeck.*;

/** Unified full-viewport holographic interstellar freight dispatch console. */
final class FreightScreen extends Screen {
    private static final float OPEN_DURATION_MS=300f;
    private static final float CLOSE_DURATION_MS=190f;
    private static final int AERO_CYAN=TeamTechScreen.AERO_CYAN;
    private static final int AERO_ORANGE=TeamTechScreen.AERO_ORANGE;
    private static final int HOLO_BORDER=0xFF27455E;

    private record Hit(int id,int x,int y,int w,int h,Component tip) {
        boolean contains(double mx,double my){return inside(mx,my,x,y,w,h);}
    }

    private final List<Hit> hits=new ArrayList<>();
    private final Map<Integer,Float> btnAnim=new HashMap<>();
    private final net.minecraft.core.BlockPos machine;
    private CompoundTag state,draft;
    private int left,top,panelW,panelH;
    private int orderIndex,tripIndex,tab,placePage,ticks;
    private boolean edited,closing;
    private int confirm=-1;
    private long selection;
    private long openedAt,closingAt,lastFrameMs,pressedUntilMs;
    private int pressedId=-1;
    private float dockIndicatorPos;
    private Component hoverTip;

    private FreightScreen(CompoundTag state){
        super(f("dispatch"));
        this.state=state;
        machine=state.contains("Anchor")?FxSounds.Client.target(LogisticsTower.TowerBE.class):null;
        boolean terminal=state.getBoolean("Terminal");
        tab=!terminal||(state.contains("Bay")&&state.getInt("Bay")>=0)?1:0;
        openedAt=Util.getMillis();
        lastFrameMs=openedAt;
        dockIndicatorPos=dockIndexFor(tab);
        select(0);
    }

    static void receive(FreightNet.Panel m){
        var mc=Minecraft.getInstance();
        if(m.view()==null)return;
        if(m.window()>=0){
            if(mc.player!=null&&mc.player.containerMenu instanceof TowerMenu menu&&menu.containerId==m.window()){
                menu.view=m.view();
                if(mc.screen instanceof TowerScreen screen)screen.synced();
            }
        }else if(m.view().getBoolean("OpenDesk"))mc.setScreen(new FreightScreen(m.view()));
        else if(mc.screen instanceof FreightScreen live&&live.state.getUUID("Session").equals(m.view().getUUID("Session")))
            live.update(m.view());
    }

    private ListTag orders(){return state.getList("Orders",Tag.TAG_COMPOUND);}
    private ListTag flights(){return state.getList("Flights",Tag.TAG_COMPOUND);}
    private ListTag places(){return state.getList("Places",Tag.TAG_COMPOUND);}
    private static UUID key(CompoundTag row,String name){return FreightNet.uuid(row,name);}
    private boolean hasTerminal(){return state.getBoolean("Terminal");}
    private boolean compact(){return width<480||height<268;}

    private int[] dockTabs(){
        return hasTerminal()?new int[]{0,1,2}:new int[]{1,2};
    }
    private int dockIndexFor(int t){
        int[] tabs=dockTabs();
        for(int i=0;i<tabs.length;i++)if(tabs[i]==t)return i;
        return 0;
    }

    private void select(int i){
        orderIndex=Math.floorMod(i,Math.max(1,orders().size()));
        draft=orders().isEmpty()?new CompoundTag():orders().getCompound(orderIndex).copy();
        edited=false;
    }

    private void update(CompoundTag view){
        int oldSize=orders().size();
        var chosen=key(draft,"Key");
        boolean changedPage=state.getInt("Page")!=view.getInt("Page");
        state=view;
        if(!hasTerminal()&&tab==0)tab=1;
        if(orders().size()>oldSize)select(orders().size()-1);
        else{
            int index=-1;
            for(int i=0;i<orders().size();i++)if(chosen.equals(key(orders().getCompound(i),"Key"))){index=i;break;}
            if(index<0||!edited)select(index<0?Math.min(orderIndex,Math.max(0,orders().size()-1)):index);
            else orderIndex=index;
        }
        if(changedPage){tripIndex=0;selection=0;}
        if(selection!=0)for(int i=0;i<flights().size();i++)if(flights().getCompound(i).getLong("ID")==selection){tripIndex=i;break;}
        tripIndex=Math.min(tripIndex,Math.max(0,flights().size()-1));
        long id=flights().isEmpty()?0:flights().getCompound(tripIndex).getLong("ID");
        if(selection!=id)confirm=-1;
        selection=id;
    }

    @Override protected void init(){
        boolean c=compact();
        panelW=c?Math.min(Math.max(312,width-10),418):Math.min(width-24,592);
        panelH=c?Math.max(198,height-36):Math.max(220,height-48);
        left=(width-panelW)/2;
        top=c?5:10;
    }

    @Override public boolean isPauseScreen(){return false;}

    @Override public void onClose(){
        if(closing){
            super.onClose();
            return;
        }
        closing=true;
        closingAt=Util.getMillis();
        ControlDeck.click(machine);
    }

    private void send(int code,int page){
        var payload=draft.copy();
        payload.putUUID("Session",state.getUUID("Session"));
        FreightNet.send(-1,code,page,selection,payload);
    }

    @Override public void tick(){
        if(closing)return;
        if(++ticks%20==0)send(0,state.getInt("Page"));
        if(ticks>=11980)onClose();
    }

    private Component address(String type){
        UUID id=key(draft,type);
        for(var p:places()){
            var row=(CompoundTag)p;
            if(key(row,"Key").equals(id))return num(row.getString("Name"));
        }
        return f(type.equals("Origin")?"no_source":"no_dest");
    }

    private void cycle(String type,int dir){
        var valid=new ArrayList<UUID>();
        for(var p:places()){
            var row=(CompoundTag)p;
            if(type.equals("Origin")&&!row.getBoolean("Loader"))continue;
            var id=key(row,"Key");
            if(!id.equals(key(draft,type.equals("Origin")?"Target":"Origin")))valid.add(id);
        }
        if(valid.isEmpty())return;
        int current=valid.indexOf(key(draft,type));
        draft.putUUID(type,valid.get(Math.floorMod(current+dir,valid.size())));
        edited=true;
    }

    private boolean mutable(){
        if(orders().isEmpty())return false;
        var o=orders().getCompound(orderIndex);
        return o.getLong("Ticket")==0&&!o.getBoolean("Arrived");
    }

    private ShuttleSpec plan(){
        var p=ShuttleSpec.read(draft);
        return p==null?ShuttleSpec.IRON:p;
    }

    private void choose(ShuttleSpec next){
        next.write(draft);
        draft.putInt("Quantity",Math.clamp(draft.getInt("Quantity"),1,next.maximum(draft.getBoolean("Remote"))));
        edited=true;
    }

    private int placesPerPage(){return compact()?5:7;}

    @Override public boolean keyPressed(int keyCode,int scanCode,int modifiers){
        if(closing)return super.keyPressed(keyCode,scanCode,modifiers);
        if(keyCode==GLFW.GLFW_KEY_TAB){
            int[] tabs=dockTabs();
            int cur=dockIndexFor(tab);
            int next=tabs[Math.floorMod(cur+(hasShiftDown()?-1:1),tabs.length)];
            tab=next;
            if(tab==1)update(state);
            ControlDeck.click(machine);
            return true;
        }
        return super.keyPressed(keyCode,scanCode,modifiers);
    }

    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(closing||dy==0)return false;
        if(tab==1){
            int page=state.getInt("Page"),maxPage=Math.max(0,Math.ceilDiv(state.getInt("Total"),FreightNet.PAGE)-1);
            int next=Math.clamp(page+(dy<0?1:-1),0,maxPage);
            if(next!=page){send(0,next);return true;}
        }else if(tab==2){
            int maxPage=Math.max(0,Math.ceilDiv(places().size(),placesPerPage())-1);
            int next=Math.clamp(placePage+(dy<0?1:-1),0,maxPage);
            if(next!=placePage){placePage=next;return true;}
        }
        return super.mouseScrolled(mx,my,dx,dy);
    }

    @Override public boolean mouseClicked(double x,double y,int button){
        if(closing)return true;
        int id=-1;
        for(int i=hits.size()-1;i>=0;i--){
            if(hits.get(i).contains(x,y)){id=hits.get(i).id;break;}
        }
        if(id<0)return super.mouseClicked(x,y,button);
        pressedId=id;
        pressedUntilMs=Util.getMillis()+120;
        ControlDeck.click(machine);
        int dir=button==1?-1:1,page=state.getInt("Page");
        if((id==4||id==6||id==7)&&confirm!=id){confirm=id;return true;}
        confirm=-1;
        switch(id){
            case 99->onClose();
            case 1,2,3,4,5,6,7->{edited=false;send(id,page);}
            case 10->{if(hasTerminal())tab=0;}
            case 11->{tab=1;update(state);}
            case 9->tab=2;
            case 12->select(orderIndex-1);
            case 13->select(orderIndex+1);
            case 14->choose(ShuttleSpec.next(minecraft.level,plan(),dir));
            case 15->{draft.putBoolean("Remote",!draft.getBoolean("Remote"));choose(plan());}
            case 16->cycle("Origin",dir);
            case 17->cycle("Target",dir);
            case 18,19,20,21->{
                var k=id<20?"Quantity":"Reserve";
                int step=(hasShiftDown()?8:1)*(id%2==0?-1:1);
                draft.putInt(k,Math.clamp(draft.getInt(k)+step,id<20?1:0,id<20?plan().maximum(draft.getBoolean("Remote")):4096));
                edited=true;
            }
            case 22->send(0,Math.max(0,page-1));
            case 23->send(0,page+1);
            case 24->{draft.putBoolean("Loop",!draft.getBoolean("Loop"));edited=true;}
            case 25->placePage=Math.max(0,placePage-1);
            case 26->{
                int maxP=Math.max(0,Math.ceilDiv(places().size(),placesPerPage())-1);
                placePage=Math.min(maxP,placePage+1);
            }
            default->{
                if(id>=30&&id<38&&id-30<flights().size()){
                    tripIndex=id-30;
                    selection=flights().getCompound(tripIndex).getLong("ID");
                }else if(id>=1000&&id<2000){
                    int idx=id-1000;
                    if(idx<places().size()&&mutable()){
                        var row=places().getCompound(idx);
                        var pid=key(row,"Key");
                        if(row.getBoolean("Loader")&&!pid.equals(key(draft,"Target"))){
                            draft.putUUID("Origin",pid);edited=true;tab=0;
                        }
                    }
                }else if(id>=2000&&id<3000){
                    int idx=id-2000;
                    if(idx<places().size()&&mutable()){
                        var row=places().getCompound(idx);
                        var pid=key(row,"Key");
                        if(!pid.equals(key(draft,"Origin"))){
                            draft.putUUID("Target",pid);edited=true;tab=0;
                        }
                    }
                }
            }
        }
        return true;
    }

    // ---- Animation & Holographic Drawing Primitives ----

    private static float easeOutCubic(float t){
        float u=1f-Math.clamp(t,0f,1f);
        return 1f-u*u*u;
    }
    private static float easeInCubic(float t){
        float c=Math.clamp(t,0f,1f);
        return c*c*c;
    }
    private static int withAlpha(int color,int a){
        return (color&0x00FFFFFF)|(Math.clamp(a,0,255)<<24);
    }
    private static int scaleAlpha(int color,float factor){
        int a=(color>>>24)&0xFF;
        return withAlpha(color,Math.round(a*Math.clamp(factor,0f,1f)));
    }
    private static int lerpColor(int a,int b,float t){
        t=Math.clamp(t,0f,1f);
        int aa=(a>>>24)&255,ar=(a>>16)&255,ag=(a>>8)&255,ab=a&255;
        int ba=(b>>>24)&255,br=(b>>16)&255,bg=(b>>8)&255,bb=b&255;
        return ((int)(aa+(ba-aa)*t)<<24)|((int)(ar+(br-ar)*t)<<16)
            |((int)(ag+(bg-ag)*t)<<8)|(int)(ab+(bb-ab)*t);
    }
    private float animate(int id,boolean active,float dtSec){
        float cur=btnAnim.getOrDefault(id,0f);
        float next=active?Math.min(1f,cur+dtSec*9.5f):Math.max(0f,cur-dtSec*6.5f);
        btnAnim.put(id,next);
        return next;
    }

    private static void drawHoloPlate(GuiGraphics g,int x,int y,int w,int h,int fillTop,int fillBot,int border,int cornerTick){
        if(w<6||h<6)return;
        g.fillGradient(x+2,y,x+w,y+2,fillTop,fillTop);
        g.fillGradient(x,y+2,x+w,y+h-2,fillTop,fillBot);
        g.fillGradient(x,y+h-2,x+w-2,y+h,fillBot,fillBot);
        g.fill(x+2,y,x+w,y+1,border);
        g.fill(x,y+h-1,x+w-2,y+h,border);
        g.fill(x,y+2,x+1,y+h-1,border);
        g.fill(x+w-1,y+1,x+w,y+h-2,border);
        g.fill(x+1,y+1,x+2,y+2,border);
        g.fill(x+w-2,y+h-2,x+w-1,y+h-1,border);
        if(cornerTick!=0){
            g.fill(x+w-6,y,x+w,y+1,cornerTick);
            g.fill(x+w-1,y,x+w,y+6,cornerTick);
            g.fill(x,y+h-6,x+1,y+h,cornerTick);
            g.fill(x,y+h-1,x+6,y+h,cornerTick);
        }
    }

    private void drawBtn(GuiGraphics g,int id,int x,int y,int w,int h,Component label,int accent,
                         Component tip,boolean primary,int mx,int my,float dtSec,long now){
        boolean over=inside(mx,my,x,y,w,h);
        hits.add(new Hit(id,x,y,w,h,tip));
        if(over&&(tip!=null||font.width(label)>w-6))hoverTip=tip!=null?tip:label;
        float glow=animate(id,over||primary,dtSec);
        int dip=(id==pressedId&&now<pressedUntilMs)?1:0;
        int by=y+dip;
        int fillTop=lerpColor(primary?0xE0132C44:0xD4102032,0xEE1C3856,glow);
        int fillBot=lerpColor(0xD4091522,0xEE10243A,glow);
        int border=lerpColor(withAlpha(accent,primary?210:155),ICE,glow*.6f);
        drawHoloPlate(g,x,by,w,h,fillTop,fillBot,border,glow>.25f||primary?accent:0);
        if(glow>.1f||primary){
            int sweep=x+2+(int)((now/15L)%Math.max(1,w+20))-14;
            int a=Math.max(x+2,sweep),b=Math.min(x+w-2,sweep+12);
            if(a<b)g.fill(a,by+1,b,by+h-1,withAlpha(ICE,Math.round(24*Math.max(.35f,glow))));
            int half=Math.round((w-6)*.5f*Math.max(primary?.65f:0f,glow));
            g.fill(x+w/2-half,by+h-2,x+w/2+half,by+h-1,accent);
        }
        int ink=lerpColor(primary?ICE:accent,ICE,glow*.8f);
        center(g,label,x+3,by+(h-font.lineHeight)/2,w-6,ink);
    }

    private void drawActionBtn(GuiGraphics g,int id,int x,int y,int w,int h,String key,int color,
                               int mx,int my,float dtSec,long now){
        boolean armed=confirm==id;
        drawBtn(g,id,x,y,w,h,f(armed?"sure":key),armed?ROSE:color,null,armed,mx,my,dtSec,now);
    }

    private static void drawStatusPill(GuiGraphics g,int x,int y,int w,int h,Component text,int accent,int textCol){
        if(w<12)return;
        g.fill(x,y,x+w,y+h,0xCC06111F);
        g.renderOutline(x,y,w,h,(accent&0xFFFFFF)|0x92000000);
        g.fill(x+1,y+1,x+3,y+h-1,accent);
        fit(g,text,x+6,y+(h-8)/2,w-9,textCol);
    }

    private void drawText(GuiGraphics g,Component c,int x,int y,int w,int color,int mx,int my){
        fit(g,c,x,y,w,color);
        if(inside(mx,my,x,y,w,10)&&font.width(c)>w)hoverTip=c;
    }

    private static void drawDockGlyph(GuiGraphics g,int tabId,int x,int y,int col){
        if(tabId==0){ // Work orders clipboard icon (7x7)
            g.fill(x+1,y,x+6,y+1,col);
            g.fill(x,y+1,x+7,y+7,withAlpha(col,90));
            g.renderOutline(x,y+1,7,6,col);
            g.fill(x+2,y+3,x+5,y+4,col);
            g.fill(x+2,y+5,x+4,y+6,col);
        }else if(tabId==1){ // Live interstellar flight arc + shuttle icon (7x7)
            g.fill(x,y+5,x+2,y+7,withAlpha(col,180));
            g.fill(x+5,y,x+7,y+2,col);
            g.fill(x+2,y+4,x+4,y+5,col);
            g.fill(x+3,y+2,x+5,y+3,col);
        }else{ // Stations network nodes icon (7x7)
            g.fill(x,y+2,x+2,y+4,col);
            g.fill(x+5,y,x+7,y+2,col);
            g.fill(x+5,y+5,x+7,y+7,col);
            g.fill(x+2,y+3,x+5,y+4,withAlpha(col,170));
            g.fill(x+4,y+1,x+5,y+6,withAlpha(col,170));
        }
    }

    /** Live animated curved interstellar route pulse strip showing origin -> moving shuttle -> destination. */
    private void renderRoutePulseStrip(GuiGraphics g,int x,int y,int w,int h,Component fromName,Component toName,
                                       double progress,int accent,Component centerLabel,boolean blocked,long now){
        g.fillGradient(x,y,x+w,y+h,0xE2050E1B,0xE8081626);
        g.renderOutline(x,y,w,h,(accent&0xFFFFFF)|0x98000000);
        g.fill(x+1,y+1,x+3,y+h-1,accent);

        // Subtle starfield specks & grid ticks inside strip
        for(int i=0;i<14;i++){
            int sx=x+8+((i*53+17)%Math.max(12,w-16));
            int sy=y+4+((i*29+7)%Math.max(8,h-8));
            g.fill(sx,sy,sx+1,sy+1,0x448AD8FF);
        }

        int sideW=Math.clamp(w*28/100,66,126);
        int leftNodeX=x+sideW+6;
        int rightNodeX=x+w-sideW-6;
        int arcY=y+h/2+(h>=44?5:2);

        // Origin & destination station labels
        int labelY=y+(h>=44?10:(h-16)/2);
        fit(g,f("origin"),x+7,labelY,sideW-10,FAINT);
        fit(g,fromName,x+7,labelY+10,sideW-10,ICE);

        int rx=x+w-sideW+4;
        fit(g,f("target"),rx,labelY,sideW-10,FAINT);
        fit(g,toName,rx,labelY+10,sideW-10,ICE);

        if(rightNodeX-leftNodeX>24){
            var ink=new ConsoleInk(g,x,y,x+w,y+h);
            double ax=leftNodeX,ay=arcY;
            double bx=rightNodeX,by=arcY;
            double midX=(ax+bx)*.5;
            double arcLift=h>=44?14.0:6.5;
            double cpx=midX,cpy=arcY-arcLift;
            double p=Math.clamp(progress,0.0,1.0);

            // Origin & Destination beacon rings
            double pulse=.5+.5*Math.sin(now*.004);
            ink.halo(ax,ay,5.5+pulse,0x88F28524);
            ink.disc(ax,ay,2.5,AERO_ORANGE);
            ink.halo(bx,by,5.5+pulse,(accent&0xFFFFFF)|0x88000000);
            ink.disc(bx,by,2.5,accent);

            // Curved segmented holographic lane (completed segment lit, remaining dashed)
            int segs=28;
            double px=ax,py=ay;
            for(int i=1;i<=segs;i++){
                double t=i/(double)segs;
                double qx=quad(ax,cpx,bx,t),qy=quad(ay,cpy,by,t);
                boolean doneSeg=t<=p;
                if(doneSeg){
                    ink.line(px,py,qx,qy,3.2,(accent&0xFFFFFF)|0x34000000);
                    ink.line(px,py,qx,qy,1.25,accent);
                }else if((i&1)==1){
                    ink.line(px,py,qx,qy,0.85,0x666E9EC2);
                }
                px=qx;py=qy;
            }

            // Traveling telemetry pulse chevrons along the lane
            if(!blocked){
                double base=(now*0.00055)%1.0;
                for(int k=0;k<3;k++){
                    double t=(base+k/3.0)%1.0;
                    if(t<0.05||t>0.95)continue;
                    double cx=quad(ax,cpx,bx,t),cy=quad(ay,cpy,by,t);
                    double tx=quadDeriv(ax,cpx,bx,t),ty=quadDeriv(ay,cpy,by,t);
                    double len=Math.hypot(tx,ty);
                    if(len<0.001)continue;
                    tx/=len;ty/=len;
                    double nx=-ty,ny=tx;
                    double wng=2.6;
                    int cCol=(accent&0xFFFFFF)|(t<=p?0xE0000000:0x72000000);
                    ink.line(cx-tx*wng+nx*wng*.75,cy-ty*wng+ny*wng*.75,cx,cy,0.95,cCol);
                    ink.line(cx-tx*wng-nx*wng*.75,cy-ty*wng-ny*wng*.75,cx,cy,0.95,cCol);
                }
            }

            // Live moving shuttle / freighter icon positioned at exact real-time progress!
            double st=Math.clamp(p,0.04,0.96);
            double sx=quad(ax,cpx,bx,st),sy=quad(ay,cpy,by,st);
            double tx=quadDeriv(ax,cpx,bx,st),ty=quadDeriv(ay,cpy,by,st);
            double len=Math.hypot(tx,ty);
            if(len>0.001){tx/=len;ty/=len;}
            double nx=-ty,ny=tx;
            // Plasma engine exhaust wake
            ink.line(sx-tx*9,sy-ty*9,sx-tx*2,sy-ty*2,2.1,(accent&0xFFFFFF)|0x99000000);
            ink.halo(sx,sy,6.4,(accent&0xFFFFFF)|0xB0000000);
            // White-orange aerospace shuttle silhouette (nose + swept wings)
            ink.line(sx-tx*3.2,sy-ty*3.2,sx+tx*3.8,sy+ty*3.8,1.8,ICE);
            ink.line(sx-tx*2.4+nx*3.4,sy-ty*2.4+ny*3.4,sx+tx*1.0,sy+ty*1.0,1.25,AERO_ORANGE);
            ink.line(sx-tx*2.4-nx*3.4,sy-ty*2.4-ny*3.4,sx+tx*1.0,sy+ty*1.0,1.25,AERO_ORANGE);
            ink.disc(sx+tx*1.5,sy+ty*1.5,1.2,0xFFFFFFFF);
        }

        // Center live status / ETA pill
        if(centerLabel!=null&&h>=34){
            int cw=Math.min(w-sideW*2+24,font.width(centerLabel)+14);
            int cx=x+(w-cw)/2;
            int cy=y+h-13;
            g.fill(cx,cy,cx+cw,cy+11,0xDC06111F);
            g.renderOutline(cx,cy,cw,11,(accent&0xFFFFFF)|0x9A000000);
            center(g,centerLabel,cx+3,cy+2,cw-6,blocked?ROSE:ICE);
        }
    }

    private static double quad(double a,double c,double b,double t){
        double u=1-t;return u*u*a+2*u*t*c+t*t*b;
    }
    private static double quadDeriv(double a,double c,double b,double t){
        return 2*(1-t)*(c-a)+2*t*(b-c);
    }

    // ---- Main Render Pipeline ----

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        long now=Util.getMillis();
        float dtSec=Math.clamp((now-lastFrameMs)/1000f,0.001f,0.08f);
        lastFrameMs=now;
        hits.clear();
        hoverTip=null;

        float animT;
        if(closing){
            float p=(now-closingAt)/CLOSE_DURATION_MS;
            if(p>=1f){super.onClose();return;}
            animT=1f-easeInCubic(p);
        }else{
            animT=easeOutCubic((now-openedAt)/OPEN_DURATION_MS);
        }

        dockIndicatorPos+=(dockIndexFor(tab)-dockIndicatorPos)*Math.min(1f,dtSec*14f);

        boolean aperture=animT<0.992f;
        int apTop=0,apBot=height;
        if(aperture){
            int halfH=Math.max(2,Math.round((height/2f)*animT));
            apTop=height/2-halfH;
            apBot=height/2+halfH;
            g.fill(0,0,width,height,scaleAlpha(0x88030811,animT));
            g.enableScissor(0,apTop,width,apBot);
        }

        try{
            renderHoloBackdrop(g,now);

            int panelSlide=Math.round(12*(1f-animT));
            int px=left,py=top+panelSlide;

            // Main expanded holographic console shell
            drawHoloPlate(g,px,py,panelW,panelH,0xE60A1626,0xF006101C,withAlpha(AERO_CYAN,180),AERO_CYAN);
            g.fill(px+2,py+1,px+Math.min(84,panelW/4),py+3,AERO_ORANGE);
            g.fill(px+Math.min(86,panelW/4+2),py+1,px+panelW-2,py+2,withAlpha(AERO_CYAN,195));
            g.fill(px+2,py+21,px+panelW-2,py+22,0x88294A65);

            renderHeader(g,px,py,mouseX,mouseY,dtSec,now);

            if(tab==0&&hasTerminal())renderOrders(g,px,py,mouseX,mouseY,dtSec,now);
            else if(tab==1)renderFlights(g,px,py,mouseX,mouseY,dtSec,now);
            else renderPlaces(g,px,py,mouseX,mouseY,dtSec,now);

            int dockSlide=Math.round(20*(1f-animT));
            renderBottomDock(g,dockSlide,mouseX,mouseY,dtSec,now);
        }finally{
            if(aperture)g.disableScissor();
        }

        // Holographic aperture laser beams during open/close
        if(aperture){
            g.pose().pushPose();
            g.pose().translate(0,0,320);
            try{
                float intensity=Math.min(1f,(1f-animT)*2.2f);
                int beam=withAlpha(AERO_CYAN,Math.round(230*intensity));
                int glow=withAlpha(AERO_CYAN,Math.round(56*intensity));
                int orange=withAlpha(AERO_ORANGE,Math.round(220*intensity));
                g.fill(0,apTop-1,width,apTop+1,beam);
                g.fill(width/2-68,apTop-1,width/2+68,apTop+1,orange);
                g.fillGradient(0,Math.max(0,apTop-10),width,apTop,0x003CE6F2,glow);
                g.fill(0,apBot-1,width,apBot+1,beam);
                g.fill(width/2-68,apBot-1,width/2+68,apBot+1,orange);
                g.fillGradient(0,apBot,width,Math.min(height,apBot+10),glow,0x003CE6F2);
            }finally{g.pose().popPose();}
        }

        if(hoverTip!=null&&!closing&&animT>.92f){
            ConsoleTip.show(g,font,List.of(hoverTip),mouseX,mouseY,AERO_CYAN,false,null);
        }
    }

    private void renderHoloBackdrop(GuiGraphics g,long now){
        g.fillGradient(0,0,width,height,0xCC050D19,0xE4040913);
        g.fillGradient(0,0,width,40,0x223CE6F2,0x003CE6F2);
        g.fillGradient(0,height-42,width,height,0x00030811,0x74030811);
        for(int gx=16;gx<width;gx+=32){
            for(int gy=16;gy<height;gy+=32)g.fill(gx,gy,gx+1,gy+1,0x1E3CE6F2);
        }
        int scanY=(int)((now/28L)%(height+40))-20;
        g.fillGradient(0,scanY-10,width,scanY,0x003CE6F2,0x143CE6F2);
        g.fill(0,scanY,width,scanY+1,0x203CE6F2);

        int cCyan=withAlpha(AERO_CYAN,205),cOrange=withAlpha(AERO_ORANGE,205);
        int m=4,len=13;
        g.fill(m,m,m+len,m+1,cCyan);g.fill(m,m,m+1,m+len,cCyan);
        g.fill(width-m-len,m,width-m,m+1,cOrange);g.fill(width-m-1,m,width-m,m+len,cOrange);
        g.fill(m,height-m-1,m+len,height-m,cOrange);g.fill(m,height-m-len,m+1,height-m,cOrange);
        g.fill(width-m-len,height-m-1,width-m,height-m,cCyan);g.fill(width-m-1,height-m-len,width-m,height-m,cCyan);
    }

    private void renderHeader(GuiGraphics g,int px,int py,int mx,int my,float dtSec,long now){
        g.fill(px+7,py+5,px+10,py+17,AERO_ORANGE);
        g.fill(px+11,py+5,px+12,py+17,AERO_CYAN);
        int titleW=Math.min(110,font.width(title)+6);
        fit(g,title,px+16,py+7,titleW,ICE);

        int closeW=16,rx=px+panelW-closeW-6;
        drawBtn(g,99,rx,py+4,closeW,14,Component.literal("✕"),ROSE,null,false,mx,my,dtSec,now);

        // Telemetry status pills right-aligned before close button
        int cursor=rx-5;
        int totalFlights=state.getInt("Total");
        String flightTxt="在途 "+totalFlights;
        int fw=Math.max(46,font.width(flightTxt)+12);
        cursor-=fw;
        drawStatusPill(g,cursor,py+5,fw,12,Component.literal(flightTxt),totalFlights>0?AERO_CYAN:HOLO_BORDER,totalFlights>0?AERO_CYAN:FAINT);

        String placeTxt="站点 "+places().size();
        int pw=Math.max(44,font.width(placeTxt)+12);
        cursor-=pw+4;
        if(cursor>px+20+titleW){
            drawStatusPill(g,cursor,py+5,pw,12,Component.literal(placeTxt),BLUE,ICE);
        }

        if(state.contains("Anchor")&&!compact()){
            String anchorTxt=state.getString("Anchor");
            int aw=Math.min(cursor-px-titleW-28,font.width(anchorTxt)+14);
            if(aw>54){
                cursor-=aw+4;
                drawStatusPill(g,cursor,py+5,aw,12,Component.literal(anchorTxt),AERO_ORANGE,AMBER);
            }
        }
    }

    // ---- Tab 0: 工单调度 (Orders Dispatch View) ----

    private void renderOrders(GuiGraphics g,int px,int py,int mx,int my,float dtSec,long now){
        boolean c=compact();
        int pad=c?7:10;
        int x0=px+pad,w=panelW-pad*2;
        int y=py+26;
        int btnH=c?14:16;

        // Top order toolbar
        drawBtn(g,12,x0,y,16,btnH,num("◀"),BLUE,null,false,mx,my,dtSec,now);
        int navW=c?44:56;
        drawStatusPill(g,x0+18,y,navW,btnH,num((orders().isEmpty()?0:orderIndex+1)+" / "+orders().size()),AERO_CYAN,ICE);
        drawBtn(g,13,x0+20+navW,y,16,btnH,num("▶"),BLUE,null,false,mx,my,dtSec,now);

        int ax=x0+40+navW;
        int bw=c?40:50;
        drawActionBtn(g,1,ax,y,bw,btnH,"new",AERO_CYAN,mx,my,dtSec,now);
        ax+=bw+4;

        if(orders().isEmpty()){
            int ey=y+btnH+16;
            drawHoloPlate(g,x0,ey,w,54,0xCC071322,0xCC050E1A,withAlpha(AERO_CYAN,120),AERO_CYAN);
            center(g,f("none"),x0+10,ey+22,w-20,FAINT);
            return;
        }

        var actual=orders().getCompound(orderIndex);
        boolean mut=mutable();
        boolean signed=actual.getBoolean("Arrived");
        drawActionBtn(g,2,ax,y,bw,btnH,"copy",BLUE,mx,my,dtSec,now);
        ax+=bw+4;
        if(mut||actual.getBoolean("Loop")){
            drawActionBtn(g,3,ax,y,bw,btnH,actual.getBoolean("Paused")?"resume":"pause",AERO_ORANGE,mx,my,dtSec,now);
            ax+=bw+4;
        }
        if(mut||signed){
            drawActionBtn(g,4,ax,y,bw,btnH,"archive",FAINT,mx,my,dtSec,now);
            ax+=bw+4;
        }

        // Order status pill on far right of toolbar
        int statusCode=actual.getInt("Status");
        boolean blocked=!edited&&(statusCode==1||statusCode==6||statusCode==7||statusCode==8);
        boolean activeState=!edited&&(statusCode==9||statusCode==10||statusCode==11);
        int statusAccent=edited?AERO_ORANGE:blocked?ROSE:activeState?AERO_CYAN:AMBER;
        Component statusComp=edited?f("dirty"):f("state_"+statusCode);
        int statW=Math.max(48,x0+w-ax-2);
        if(statW>=48){
            drawStatusPill(g,ax+2,y,statW,btnH,statusComp,statusAccent,statusAccent);
        }

        y+=btnH+(c?4:6);

        // Live Animated Route Pulse Strip for the selected order
        var route=plan();
        boolean remote=draft.getBoolean("Remote");
        int count=draft.getInt("Quantity");
        int goal=Math.max(1,count*route.input()),goods=Math.max(1,count*route.output()),load=remote?goal:goods;
        double progress;
        if(edited)progress=0.12;
        else if(signed)progress=1.0;
        else if(actual.getInt("Moving")>0||statusCode==9)progress=0.25+0.65*((now%3200L)/3200.0);
        else{
            double mFrac=Math.min(1.0,actual.getInt("Mined")/(double)goal);
            double pFrac=Math.min(1.0,actual.getInt("Made")/(double)goal);
            progress=Math.clamp(0.08+0.42*(mFrac*0.5+pFrac*0.5),0.08,0.55);
        }
        int stripH=c?28:40;
        Component stripMid=c?null:(blocked?statusComp:signed?f("state_11"):Component.literal((remote?"远程加工航线":"直达配送航线")+" · "+Math.round(progress*100)+"%"));
        renderRoutePulseStrip(g,x0,y,w,stripH,address("Origin"),address("Target"),progress,statusAccent,stripMid,blocked,now);
        y+=stripH+(c?4:7);

        // Two-column Holographic Glass Body
        int footerH=c?18:22;
        int bodyH=Math.max(82,py+panelH-y-footerH-(c?6:10));
        int leftW=(w-6)/2;
        int rightW=w-6-leftW;
        int rightX=x0+leftW+6;

        // Left Card: Contract & Routing
        drawHoloPlate(g,x0,y,leftW,bodyH,0xCC071322,0xD4050D18,withAlpha(AERO_CYAN,120),0);
        g.fill(x0+1,y+3,x0+3,y+bodyH-3,AERO_ORANGE);
        int lx=x0+7,lw=leftW-12,ly=y+(c?4:7);

        // Raw -> Product icon pedestals
        g.fill(lx,ly,lx+18,ly+18,0xE4040A14);
        g.renderOutline(lx,ly,18,18,withAlpha(AERO_ORANGE,170));
        g.renderItem(route.raw().getDefaultInstance(),lx+1,ly+1);

        int prodX=lx+lw-18;
        g.fill(prodX,ly,prodX+18,ly+18,0xE4040A14);
        g.renderOutline(prodX,ly,18,18,withAlpha(AERO_CYAN,170));
        g.renderItem(route.product().getDefaultInstance(),prodX+1,ly+1);

        Component name=route.mill()?Component.translatable("process.sencly."+route.recipe().split(":")[1].replace('/','_')):route.raw().getDescription();
        Component help=f("conversion",route.input(),route.raw().getDescription(),route.output(),route.product().getDescription(),
            item("sencly:"+route.station(),false));
        int midW=Math.max(40,lw-44);
        if(mut)drawBtn(g,14,lx+22,ly+1,midW,16,name,BLUE,help,false,mx,my,dtSec,now);
        else drawText(g,name,lx+22,ly+5,midW,ICE,mx,my);

        ly+=c?21:24;
        Component mode=f(remote?"remote":"local");
        Component modeHelp=f(remote?"remote_help":"local_help",FreightOrders.RADIUS,LogisticsMath.SHORT_RANGE);
        int rowH=c?14:16;
        if(mut)drawBtn(g,15,lx,ly,lw,rowH,mode,AERO_CYAN,modeHelp,false,mx,my,dtSec,now);
        else drawStatusPill(g,lx,ly,lw,rowH,mode,HOLO_BORDER,FAINT);

        ly+=rowH+(c?3:5);
        int lblW=c?34:42;
        for(int i=0;i<2;i++){
            String type=i==0?"Origin":"Target";
            fit(g,f(i==0?"origin":"target"),lx,ly+(rowH-8)/2,lblW,FAINT);
            if(mut)drawBtn(g,16+i,lx+lblW+2,ly,lw-lblW-2,rowH,address(type),BLUE,f("choose_place"),false,mx,my,dtSec,now);
            else drawText(g,address(type),lx+lblW+3,ly+(rowH-8)/2,lw-lblW-4,ICE,mx,my);
            ly+=rowH+(c?3:5);
        }

        // Quantity & Reserve Steppers
        int half=(lw-4)/2;
        for(int i=0;i<2;i++){
            int sx=lx+i*(half+4);
            int val=i==0?count:draft.getInt("Reserve");
            Component kLabel=f(i==0?(route.mill()?"cycles":"quantity"):"reserve");
            if(c){
                fit(g,kLabel,sx,ly+3,28,ICE);
                int bx=sx+30;
                if(mut){
                    drawBtn(g,18+2*i,bx,ly,14,14,num("−"),FAINT,f("steps"),false,mx,my,dtSec,now);
                    center(g,num(val),bx+15,ly+3,Math.max(18,half-59),BLUE);
                    drawBtn(g,19+2*i,sx+half-14,ly,14,14,num("+"),FAINT,f("steps"),false,mx,my,dtSec,now);
                }else{
                    fit(g,num(val),bx+2,ly+3,half-32,BLUE);
                }
            }else{
                fit(g,kLabel,sx,ly,half,FAINT);
                int sy=ly+11;
                if(mut){
                    drawBtn(g,18+2*i,sx,sy,18,16,num("−"),FAINT,f("steps"),false,mx,my,dtSec,now);
                    center(g,num(val),sx+20,sy+4,Math.max(20,half-40),ICE);
                    drawBtn(g,19+2*i,sx+half-18,sy,18,16,num("+"),FAINT,f("steps"),false,mx,my,dtSec,now);
                }else{
                    fit(g,num(val),sx,sy+4,half,BLUE);
                }
            }
        }

        // Right Card: Milestones & Execution Telemetry
        drawHoloPlate(g,rightX,y,rightW,bodyH,0xCC071322,0xD4050D18,withAlpha(AERO_CYAN,120),0);
        g.fill(rightX+1,y+3,rightX+3,y+bodyH-3,AERO_CYAN);
        int rx=rightX+7,rw=rightW-12,ry=y+(c?4:7);

        if(!c){
            long receipts=actual.getLong("Completed");
            fit(g,receipts>0?f("totals",receipts,actual.getLong("Units")):f("first"),rx,ry,rw,ICE);
            ry+=13;
        }

        int mStep=c?15:24;
        for(int i=0;i<4;i++){
            int step=remote&&i==1?2:remote&&i==2?1:i;
            int full=step==0?goal:step==1?goods:load;
            int n=edited?0:switch(step){
                case 0->actual.getInt("Mined");
                case 1->actual.getInt("Made")*route.output()/route.input();
                case 2->actual.getInt(signed?"Accepted":"Moving");
                default->signed&&actual.getInt("Made")>=goal?load:0;
            };
            int col=n>=full?AERO_CYAN:n==0?FAINT:AERO_ORANGE;
            if(c){
                fit(g,f("milestone_"+step),rx,ry+1,36,col);
                meter(g,rx+38,ry+3,Math.max(24,rw-84),5,Math.min(n,full),full,col);
                String numStr=Math.min(n,full)+"/"+full;
                fit(g,Component.literal(numStr),rx+rw-42,ry+1,42,ICE);
            }else{
                fit(g,f("milestone_"+step),rx,ry,rw-64,col);
                String numStr=Math.min(n,full)+" / "+full;
                int nw=font.width(numStr);
                g.drawString(font,numStr,rx+rw-nw,ry,ICE,false);
                meter(g,rx,ry+11,rw,6,Math.min(n,full),full,col);
            }
            ry+=mStep;
        }

        boolean tracked=!edited&&actual.contains("Missing")&&(actual.getLong("Ticket")>0||actual.getBoolean("Loop"));
        Component infoLine=tracked
            ?f("dispatch_balance",actual.getInt("Accepted"),actual.getInt("Moving"),actual.getInt("Missing"))
            :route.mill()?f("loading",load,(remote?route.raw():route.product()).getDescription(),
                item("sencly:"+route.station(),false),FreightOrders.RADIUS)
            :modeHelp;
        drawText(g,infoLine,rx,Math.min(ry+2,y+bodyH-(c?22:26)),rw,tracked?AERO_CYAN:FAINT,mx,my);
        drawText(g,f("fuel"),rx,y+bodyH-(c?11:13),rw,BLUE,mx,my);

        // Bottom Footer Bar: Apply / Commit + Loop Toggle + Totals
        int fy=py+panelH-footerH-(c?4:6);
        int cx=x0;
        if(mut){
            int cw=c?78:96;
            drawBtn(g,5,cx,fy,cw,footerH,f(edited?"commit":"apply"),edited?AERO_ORANGE:AERO_CYAN,null,edited,mx,my,dtSec,now);
            cx+=cw+5;
        }
        boolean loop=draft.getBoolean("Loop");
        int lwBtn=c?62:76;
        if(mut)drawBtn(g,24,cx,fy,lwBtn,footerH,f(loop?"repeat":"once"),loop?AERO_ORANGE:BLUE,f("repeat_help"),loop,mx,my,dtSec,now);
        else drawStatusPill(g,cx,fy,lwBtn,footerH,f(loop?"repeat":"once"),loop?AERO_ORANGE:BLUE,loop?AMBER:BLUE);
        cx+=lwBtn+8;

        long receipts=actual.getLong("Completed");
        drawText(g,receipts>0?f("totals",receipts,actual.getLong("Units")):f("first"),cx,fy+(footerH-8)/2,Math.max(30,x0+w-cx),FAINT,mx,my);
    }

    // ---- Tab 1: 实时航班 (Live Flights Telemetry + Animated Interstellar Route Pulse Strip) ----

    private void renderFlights(GuiGraphics g,int px,int py,int mx,int my,float dtSec,long now){
        boolean c=compact();
        int pad=c?7:10;
        int x0=px+pad,w=panelW-pad*2;
        int topY=py+26;
        int bodyH=panelH-32;
        int listW=c?138:Math.clamp(w*36/100,172,208);
        int detailX=x0+listW+6;
        int detailW=w-listW-6;

        // Left Flight Roster Column
        drawHoloPlate(g,x0,topY,listW,bodyH,0xCC071322,0xD4050D18,withAlpha(AERO_CYAN,120),0);
        int page=state.getInt("Page"),total=state.getInt("Total");
        int pgH=c?14:16;
        drawBtn(g,22,x0+4,topY+4,16,pgH,num("◀"),BLUE,null,false,mx,my,dtSec,now);
        drawBtn(g,23,x0+listW-20,topY+4,16,pgH,num("▶"),BLUE,null,false,mx,my,dtSec,now);
        String pgTxt=(page+1)+"/"+Math.max(1,Math.ceilDiv(total,FreightNet.PAGE))+" · "+total;
        center(g,Component.literal(pgTxt),x0+22,topY+4+(pgH-8)/2,listW-44,ICE);

        if(flights().isEmpty()){
            drawHoloPlate(g,detailX,topY,detailW,bodyH,0xCC071322,0xD4050D18,withAlpha(HOLO_BORDER,150),0);
            center(g,f("no_flights"),detailX+10,topY+bodyH/2-5,detailW-20,FAINT);
            return;
        }

        long gameNow=minecraft.level!=null?minecraft.level.getGameTime():0L;
        int rowTop=topY+pgH+8;
        int availListH=bodyH-pgH-12;
        int rowStep=Math.clamp(availListH/FreightNet.PAGE,16,30);
        int rowH=Math.max(14,rowStep-2);

        for(int i=0;i<flights().size();i++){
            var t=flights().getCompound(i);
            int ry=rowTop+i*rowStep;
            boolean sel=i==tripIndex;
            int delay=t.getInt("Delay");
            int accent=delay>0?ROSE:sel?AERO_CYAN:AERO_ORANGE;
            int id=30+i;
            boolean over=inside(mx,my,x0+4,ry,listW-8,rowH);
            hits.add(new Hit(id,x0+4,ry,listW-8,rowH,null));
            float glow=animate(id,over||sel,dtSec);
            int fill=lerpColor(sel?0xE0122A42:0xB8091524,0xEE18334E,glow);
            int border=lerpColor(sel?accent:HOLO_BORDER,ICE,glow*.45f);
            g.fill(x0+4,ry,x0+listW-4,ry+rowH,fill);
            g.renderOutline(x0+4,ry,listW-8,rowH,border);
            g.fill(x0+5,ry+1,x0+7,ry+rowH-1,accent);

            Component label=num("#"+t.getLong("ID")+" · ").copy().append(f("vehicle_"+t.getInt("Vehicle")));
            fit(g,label,x0+10,ry+(rowH>=22?3:(rowH-8)/2),listW-34,sel?ICE:lerpColor(FAINT,ICE,glow));

            double prog=LogisticsMath.progress(t.getLong("Start"),t.getLong("End"),gameNow);
            String pctStr=delay>0?"阻":((int)(prog*100))+"%";
            int pw=font.width(pctStr);
            g.drawString(font,pctStr,x0+listW-pw-7,ry+(rowH>=22?3:(rowH-8)/2),delay>0?ROSE:sel?AERO_CYAN:FAINT,false);

            // Mini live progress bar along bottom of flight row
            if(rowH>=16){
                int barY=ry+rowH-3;
                int barW=listW-16;
                g.fill(x0+9,barY,x0+9+barW,barY+2,0x88040B14);
                int fillW=Math.max(1,(int)Math.round(barW*prog));
                g.fill(x0+9,barY,x0+9+fillW,barY+2,delay>0?ROSE:AERO_CYAN);
            }
        }

        // Right Detail Column: Live Flight Monitor + Animated Interstellar Route Pulse Strip
        drawHoloPlate(g,detailX,topY,detailW,bodyH,0xCC071322,0xD4050D18,withAlpha(AERO_CYAN,135),AERO_CYAN);
        var t=flights().getCompound(tripIndex);
        int delay=t.getInt("Delay");
        int leg=t.getInt("Leg");
        int amount=t.getInt("Amount");
        boolean emptyCargo=amount<1;
        int flightAccent=delay>0?ROSE:emptyCargo?AMBER:AERO_CYAN;

        int dx=detailX+7,dw=detailW-14,dy=topY+6;

        // Top badges: #ID + Vehicle + Leg + Lane
        Component head=num("#"+t.getLong("ID")+" · ").copy().append(f("vehicle_"+t.getInt("Vehicle")));
        fit(g,head,dx,dy+2,dw/2,ICE);
        int pillW=Math.min(dw/2-2,font.width(f("leg_"+leg))+14);
        drawStatusPill(g,dx+dw-pillW,dy,pillW,13,f("leg_"+leg),flightAccent,flightAccent);
        String lane=t.getString("Lane");
        if(!lane.isBlank()&&!c){
            int lw=Math.min(72,font.width(lane)+12);
            drawStatusPill(g,dx+dw-pillW-lw-4,dy,lw,13,Component.literal(lane),BLUE,BLUE);
        }
        dy+=17;

        // HERO: Live Animated Interstellar Route Pulse Strip
        long end=t.getLong("End");
        double prog=LogisticsMath.progress(t.getLong("Start"),end,gameNow);
        int percent=(int)Math.round(100*prog);
        Component centerBadge=delay==0
            ?Component.literal(percent+"% · ").append(f("eta",Math.max(0,Math.ceilDiv(end-gameNow,20))))
            :f("delay_"+delay);
        int stripH=c?44:62;
        renderRoutePulseStrip(g,dx,dy,dw,stripH,num(t.getString("From")),num(t.getString("To")),
            prog,flightAccent,centerBadge,delay>0,now);
        dy+=stripH+(c?5:8);

        // Cargo & Status Telemetry Card
        int cargoH=c?34:46;
        g.fill(dx,dy,dx+dw,dy+cargoH,0xB8050E1A);
        g.renderOutline(dx,dy,dw,cargoH,withAlpha(flightAccent,115));
        g.fill(dx+1,dy+1,dx+3,dy+cargoH-1,flightAccent);

        String itemId=t.getString("Item");
        boolean fluid=t.getBoolean("Fluid");
        int textX=dx+8;
        if(!emptyCargo&&!fluid){
            var rl=ResourceLocation.tryParse(itemId);
            if(rl!=null&&BuiltInRegistries.ITEM.containsKey(rl)){
                int ix=dx+8,iy=dy+(cargoH-18)/2;
                g.fill(ix,iy,ix+18,iy+18,0xE8040A14);
                g.renderOutline(ix,iy,18,18,withAlpha(AERO_ORANGE,170));
                g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(rl)),ix+1,iy+1);
                textX=ix+24;
            }
        }
        var cargoName=item(itemId,fluid);
        Component payloadTxt=emptyCargo?f("empty"):f("payload",cargoName,amount,fluid?" mB":"");
        drawText(g,payloadTxt,textX,dy+(c?5:8),dx+dw-textX-6,emptyCargo?AMBER:ICE,mx,my);
        Component subStatus=delay==0?f("eta",Math.max(0,Math.ceilDiv(end-gameNow,20))):f("delay_"+delay);
        drawText(g,subStatus,textX,dy+(c?18:24),dx+dw-textX-6,delay>0?ROSE:AERO_CYAN,mx,my);
        dy+=cargoH+(c?5:8);

        // Action Controls (Recall / Divert)
        int actH=c?16:19;
        int bx=dx;
        if(t.getBoolean("Mine")&&leg<=1){
            int rw=c?72:88;
            drawActionBtn(g,6,bx,dy,rw,actH,"recall",AERO_ORANGE,mx,my,dtSec,now);
            bx+=rw+6;
        }
        if(delay>0&&state.contains("Anchor")){
            int rw=c?84:102;
            drawActionBtn(g,7,bx,dy,rw,actH,"divert",AERO_CYAN,mx,my,dtSec,now);
        }

        // Footnotes cleanly anchored near bottom of detail card
        int footY=topY+bodyH-(c?22:26);
        drawText(g,f("divert_tip"),dx,footY,dw,FAINT,mx,my);
        drawText(g,f("unloaded"),dx,footY+11,dw,BLUE,mx,my);
    }

    // ---- Tab 2: 站点总览 (Registered Team Stops Directory) ----

    private void renderPlaces(GuiGraphics g,int px,int py,int mx,int my,float dtSec,long now){
        boolean c=compact();
        int pad=c?7:10;
        int x0=px+pad,w=panelW-pad*2;
        int topY=py+26;
        int bodyH=panelH-32;
        var list=places();
        int perPage=placesPerPage();
        int totalPages=Math.max(1,Math.ceilDiv(list.size(),perPage));
        placePage=Math.clamp(placePage,0,totalPages-1);

        int loaders=0;
        for(var tag:list)if(((CompoundTag)tag).getBoolean("Loader"))loaders++;

        // Summary & pagination header
        int barH=c?15:17;
        drawStatusPill(g,x0,topY,c?150:200,barH,Component.literal("已登记 "+list.size()+" 站 · 装卸货台 "+loaders),AERO_CYAN,ICE);
        int navX=x0+w-92;
        drawBtn(g,25,navX,topY,16,barH,num("◀"),BLUE,null,false,mx,my,dtSec,now);
        center(g,Component.literal((placePage+1)+" / "+totalPages),navX+18,topY+(barH-8)/2,56,ICE);
        drawBtn(g,26,navX+76,topY,16,barH,num("▶"),BLUE,null,false,mx,my,dtSec,now);

        int listY=topY+barH+6;
        int listH=bodyH-barH-6;
        drawHoloPlate(g,x0,listY,w,listH,0xCC071322,0xD4050D18,withAlpha(AERO_CYAN,120),0);

        if(list.isEmpty()){
            center(g,f("choose_place"),x0+10,listY+listH/2-5,w-20,FAINT);
            return;
        }

        boolean canBind=hasTerminal()&&mutable();
        UUID curOrigin=key(draft,"Origin"),curTarget=key(draft,"Target");
        int start=placePage*perPage;
        int end=Math.min(list.size(),start+perPage);
        int rowStep=Math.clamp((listH-8)/perPage,22,34);
        int rowH=rowStep-3;

        for(int idx=start;idx<end;idx++){
            var row=list.getCompound(idx);
            int ry=listY+5+(idx-start)*rowStep;
            boolean loader=row.getBoolean("Loader");
            UUID pid=key(row,"Key");
            boolean isOrigin=canBind&&pid.equals(curOrigin);
            boolean isTarget=canBind&&pid.equals(curTarget);
            int accent=isOrigin?AERO_ORANGE:isTarget?AERO_CYAN:loader?BLUE:HOLO_BORDER;

            g.fill(x0+5,ry,x0+w-5,ry+rowH,0xC4081524);
            g.renderOutline(x0+5,ry,w-10,rowH,withAlpha(accent,145));
            g.fill(x0+6,ry+1,x0+8,ry+rowH-1,accent);

            int roleW=c?48:58;
            drawStatusPill(g,x0+11,ry+(rowH-12)/2,roleW,12,Component.literal(loader?"装卸货台":"仓储站点"),loader?AERO_CYAN:AMBER,loader?AERO_CYAN:AMBER);

            int btnArea=canBind?(c?102:122):0;
            int nameX=x0+15+roleW;
            int nameW=Math.max(40,w-26-roleW-btnArea);
            String titleStr=row.getString("Name");
            if(isOrigin)titleStr+="  [当前发货]";
            else if(isTarget)titleStr+="  [当前收货]";
            drawText(g,Component.literal(titleStr),nameX,ry+(rowH-8)/2,nameW,ICE,mx,my);

            if(canBind){
                int bw=c?46:56;
                int bh=Math.min(rowH-4,15);
                int by=ry+(rowH-bh)/2;
                int bx2=x0+w-8-bw;
                int bx1=bx2-4-bw;
                if(loader&&!pid.equals(curTarget)){
                    drawBtn(g,1000+idx,bx1,by,bw,bh,Component.literal("设发货"),AERO_ORANGE,null,isOrigin,mx,my,dtSec,now);
                }
                if(!pid.equals(curOrigin)){
                    drawBtn(g,2000+idx,bx2,by,bw,bh,Component.literal("设收货"),AERO_CYAN,null,isTarget,mx,my,dtSec,now);
                }
            }
        }
    }

    // ---- Centered Bottom Tab Dock (Matching TeamTechScreen!) ----

    private void renderBottomDock(GuiGraphics g,int slideY,int mx,int my,float dtSec,long now){
        int[] tabs=dockTabs();
        boolean c=compact();
        int tabW=c?82:96;
        int gap=4,pad=5;
        int dockW=tabs.length*tabW+(tabs.length-1)*gap+pad*2;
        int dockH=c?23:26;
        int dx=(width-dockW)/2;
        int dy=height-dockH-(c?4:6)+slideY;

        g.fill(dx-2,dy-1,dx+dockW+2,dy+dockH+1,0x343CE6F2);
        drawHoloPlate(g,dx,dy,dockW,dockH,0xEE0C1828,0xF407101C,withAlpha(AERO_CYAN,185),AERO_ORANGE);

        int pillX=dx+pad+Math.round(dockIndicatorPos*(tabW+gap));
        g.fillGradient(pillX,dy+3,pillX+tabW,dy+dockH-3,0xE4183A57,0xE40E253B);
        g.fill(pillX+4,dy+3,pillX+tabW-4,dy+4,AERO_ORANGE);
        g.fill(pillX+4,dy+dockH-4,pillX+tabW-4,dy+dockH-3,AERO_CYAN);

        for(int i=0;i<tabs.length;i++){
            int tId=tabs[i];
            int hitId=tId==0?10:tId==1?11:9;
            int tx=dx+pad+i*(tabW+gap);
            boolean active=tab==tId;
            boolean over=inside(mx,my,tx,dy+2,tabW,dockH-4);
            hits.add(new Hit(hitId,tx,dy+2,tabW,dockH-4,null));
            float glow=animate(hitId,over||active,dtSec);
            if(!active&&glow>0.05f){
                g.fill(tx,dy+3,tx+tabW,dy+dockH-3,withAlpha(AERO_CYAN,Math.round(36*glow)));
                int half=Math.round((tabW-10)*.5f*glow);
                g.fill(tx+tabW/2-half,dy+dockH-4,tx+tabW/2+half,dy+dockH-3,AERO_CYAN);
            }
            int dip=(hitId==pressedId&&now<pressedUntilMs)?1:0;
            int ink=active?ICE:lerpColor(FAINT,ICE,glow);
            Component lbl=Component.literal(tId==0?"工单调度":tId==1?"实时航班":"站点总览");
            int contentW=11+font.width(lbl);
            int sx=tx+Math.max(4,(tabW-contentW)/2);
            drawDockGlyph(g,tId,sx,dy+(dockH-7)/2+dip,active?AERO_CYAN:ink);
            fit(g,lbl,sx+11,dy+(dockH-font.lineHeight)/2+dip,tabW-16,ink);
        }
    }
}
