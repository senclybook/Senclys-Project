package plan.sencly.stellaris;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import plan.sencly.ConsoleInk;
import plan.sencly.ConsoleTip;
import plan.sencly.ControlDeck;
import plan.sencly.SectorAtlas;
import plan.sencly.TeamTechScreen;
import plan.sencly.WorldAtlas;
import static plan.sencly.ControlDeck.*;
import static plan.sencly.stellaris.ChartViewport.*;

/** Full-screen holographic galactic navigation console. Only the server can accept a planet as a destination. */
final class ChartScreen extends Screen {
    private static final float OPEN_DURATION_MS=300f;
    private static final float CLOSE_DURATION_MS=190f;
    private static final int AERO_CYAN=TeamTechScreen.AERO_CYAN;
    private static final int AERO_ORANGE=TeamTechScreen.AERO_ORANGE;
    private static final int HOLO_BORDER=0xFF27455E;

    private final FlightChart.View view;
    private final SectorAtlas atlas;
    private final SectorAtlas.Planet from;
    private final Map<Integer,ChartReadout> cards=new HashMap<>();
    private final Map<String,Float> btnAnim=new HashMap<>();
    private Layout layout;
    private ChartViewport camera;
    private ChartPlot plot;
    private int left,top,selected;
    private long pickedAt,openedAt,lastFrameMs,closingAt,pressedUntilMs;
    private boolean closing;
    private float dockIndicatorPos;
    private String pressedId;
    private int pressed=EMPTY;

    static Component tr(String key,Object... args){return Component.translatable("chart.sencly."+key,args);}

    private ChartScreen(FlightChart.View view){
        super(tr("title"));
        this.view=view;
        atlas=new SectorAtlas(view.seed());
        from=atlas.slot(atlas.active(view.origin())?view.origin():0);
        selected=atlas.active(view.pick())?view.pick():1;
        openedAt=Util.getMillis();
        lastFrameMs=openedAt;
        dockIndicatorPos=atlas.slot(selected).system();
    }

    static void open(FlightChart.View view){
        WorldAtlas.syncClient(view.seed());
        Minecraft.getInstance().setScreen(new ChartScreen(view));
    }

    @Override protected void init(){
        int system=camera==null?atlas.slot(selected).system():camera.system;
        layout=Layout.console(width,height);
        left=0;top=0;
        focus(system,selected);
    }

    @Override public boolean isPauseScreen(){return false;}

    @Override public void onClose(){
        super.onClose();
    }

    private void requestAnimatedClose(){
        if(closing){
            super.onClose();
            return;
        }
        closing=true;
        closingAt=Util.getMillis();
        ControlDeck.click();
    }

    private void focus(int system,int id){
        camera=new ChartViewport(atlas,system,layout.field());
        plot=new ChartPlot(atlas,from,camera);
        cards.clear();
        for(var body:camera.bodies){
            int slot=body.id();
            cards.put(slot,slot==GAS?new ChartReadout(view,from,atlas.gasGiant(system).orElseThrow()):
                new ChartReadout(view,atlas,from,atlas.slot(slot)));
        }
        pressed=EMPTY;
        select(cards.containsKey(id)?id:camera.bodies.getFirst().id());
    }

    private void select(int id){selected=id;pickedAt=Util.getMillis();}

    private boolean enabled(){
        return selected>=0&&(view.available()&(1<<selected))!=0&&(view.warp()||camera.system==0);
    }

    private int tabAt(double x,double y){
        int count=atlas.stars().size();
        for(int i=0;i<count;i++)if(layout.tab(i,count).contains(x,y))return i;
        return -1;
    }

    private Rect resetBtn(){
        int closeW=18,zoomW=layout.wide()?38:32,recW=layout.wide()?42:34,gap=4;
        int y=layout.wide()?6:4,h=layout.wide()?18:16;
        int closeX=width-10-closeW;
        int zoomX=closeX-gap-zoomW;
        int recX=zoomX-gap-recW;
        return new Rect(recX,y,recW,h);
    }
    private Rect zoomBtn(){
        int closeW=18,zoomW=layout.wide()?38:32,gap=4;
        int y=layout.wide()?6:4,h=layout.wide()?18:16;
        int closeX=width-10-closeW;
        return new Rect(closeX-gap-zoomW,y,zoomW,h);
    }
    private Rect closeBtn(){
        int closeW=18,y=layout.wide()?6:4,h=layout.wide()?18:16;
        return new Rect(width-10-closeW,y,closeW,h);
    }

    private int detailY(){return layout.field().y()+5;}
    private int detailH(){return Math.max(80,layout.action().y()-detailY()-4);}
    private int inspectorW(){return width-layout.side()-(layout.wide()?10:6);}

    // ---- Animation & Holographic Drawing Utilities ----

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
    private float animate(String key,boolean active,float dtSec){
        float cur=btnAnim.getOrDefault(key,0f);
        float next=active?Math.min(1f,cur+dtSec*9.5f):Math.max(0f,cur-dtSec*6.5f);
        btnAnim.put(key,next);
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

    private void drawHoloButton(GuiGraphics g,String id,Rect r,Component label,int accent,
                                boolean enabled,boolean primary,int mx,int my,float dtSec,long now){
        boolean over=enabled&&r.contains(mx,my);
        float glow=animate(id,over||primary,dtSec);
        int dip=(id.equals(pressedId)&&now<pressedUntilMs)?1:0;
        int by=r.y()+dip;
        int fillTop=enabled?lerpColor(primary?0xE0132C44:0xD8112236,0xF21D3B5A,glow):0xB40B1420;
        int fillBot=enabled?lerpColor(0xD80A1624,0xF011253B,glow):0xB408101A;
        int border=enabled?lerpColor(withAlpha(accent,primary?215:155),ICE,glow*.6f):HOLO_BORDER;
        drawHoloPlate(g,r.x(),by,r.w(),r.h(),fillTop,fillBot,border,enabled&&(glow>.22f||primary)?accent:0);
        if(enabled&&(glow>.1f||primary)){
            int sweepX=r.x()+2+(int)((now/15L)%Math.max(1,r.w()+24))-18;
            int sx0=Math.max(r.x()+2,sweepX),sx1=Math.min(r.right()-2,sweepX+16);
            if(sx0<sx1)g.fill(sx0,by+1,sx1,by+r.h()-1,withAlpha(ICE,Math.round((primary?28:24)*Math.max(.4f,glow))));
            int railHalf=Math.round((r.w()-6)*.5f*Math.max(primary?.7f:0f,glow));
            int cx=r.midX();
            g.fill(cx-railHalf,by+r.h()-2,cx+railHalf,by+r.h()-1,accent);
        }
        int textCol=enabled?lerpColor(primary?ICE:accent,ICE,glow*.8f):FAINT;
        center(g,label,r.x()+4,by+(r.h()-font.lineHeight)/2,r.w()-8,textCol);
    }

    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float dt){
        long now=Util.getMillis();
        float dtSec=Math.clamp((now-lastFrameMs)/1000f,0.001f,0.08f);
        lastFrameMs=now;

        float animT;
        if(closing){
            float p=(now-closingAt)/CLOSE_DURATION_MS;
            if(p>=1f){
                super.onClose();
                return;
            }
            animT=1f-easeInCubic(p);
        }else{
            animT=easeOutCubic((now-openedAt)/OPEN_DURATION_MS);
        }

        camera.advance(now);
        dockIndicatorPos+=(camera.system-dockIndicatorPos)*Math.min(1f,dtSec*14f);

        int mx=mouseX-left,my=mouseY-top;
        int hover=camera.held()||camera.moving()||animT<.9f?EMPTY:plot.pick(mx,my);
        int tab=tabAt(mx,my);

        // Holographic vertical aperture reveal during 300ms open / 190ms close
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

            int topSlide=Math.round(-16*(1f-animT));
            renderHeader(g,topSlide,mx,my,dtSec,now);

            // Central holographic star-map canvas
            plot.render(g,selected,hover,now);
            if(aperture)g.enableScissor(0,apTop,width,apBot);
            renderMapOverlay(g);

            // Right-side holographic glass inspector card
            int rightSlide=Math.round(28*(1f-animT));
            renderInspectorCard(g,rightSlide,mx,my,dtSec,now);

            // Centered bottom star-system selector dock
            int dockSlide=Math.round(22*(1f-animT));
            renderSystemDock(g,dockSlide,tab,mx,my,dtSec,now);
        }finally{
            if(aperture)g.disableScissor();
        }

        // Dual cyan/orange holographic laser aperture beams during open/close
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

        if(camera.held()||closing||animT<.92f)return;
        int inspW=inspectorW();
        if(hover!=EMPTY){
            cards.get(hover).popup(g,font,mouseX,mouseY,
                (x,y,r,b)->plot.occlusion(x-left,y-top,r-left,b-top));
        }else if(tab>=0){
            hint(g,starInfo(atlas.stars().get(tab)),mouseX,mouseY);
        }else if(inside(mx,my,layout.side(),detailY()+detailH()-26,inspW,26)){
            hint(g,tr(selected==GAS?"estimate_gas":"estimate"),mouseX,mouseY);
        }else if(inside(mx,my,layout.side(),detailY()+detailH()-42,inspW,15)){
            hint(g,cards.get(selected).rare,mouseX,mouseY);
        }else if(inside(mx,my,layout.field().x(),layout.field().bottom()-16,layout.field().w(),16)){
            hint(g,tr("gesture_help",FlightChart.key("chart")),mouseX,mouseY);
        }
    }

    private void renderHoloBackdrop(GuiGraphics g,long now){
        g.fillGradient(0,0,width,height,0xCE050D19,0xE4040913);
        g.fillGradient(0,0,width,42,0x243CE6F2,0x003CE6F2);
        g.fillGradient(0,height-44,width,height,0x00030811,0x74030811);

        int scanY=(int)((now/30L)%(height+40))-20;
        g.fillGradient(0,scanY-10,width,scanY,0x003CE6F2,0x143CE6F2);
        g.fill(0,scanY,width,scanY+1,0x203CE6F2);

        int cCyan=withAlpha(AERO_CYAN,205);
        int cOrange=withAlpha(AERO_ORANGE,205);
        int m=4,len=13;
        g.fill(m,m,m+len,m+1,cCyan);g.fill(m,m,m+1,m+len,cCyan);
        g.fill(width-m-len,m,width-m,m+1,cOrange);g.fill(width-m-1,m,width-m,m+len,cOrange);
        g.fill(m,height-m-1,m+len,height-m,cOrange);g.fill(m,height-m-len,m+1,height-m,cOrange);
        g.fill(width-m-len,height-m-1,width-m,height-m,cCyan);g.fill(width-m-1,height-m-len,width-m,height-m,cCyan);
    }

    private void renderHeader(GuiGraphics g,int slideY,int mx,int my,float dtSec,long now){
        boolean wide=layout.wide();
        int y=(wide?6:4)+slideY;
        int x=wide?10:7;
        int barH=wide?18:16;

        // Left-aligned aerospace title & active star telemetry pill
        g.fill(x,y+2,x+3,y+barH-2,AERO_ORANGE);
        g.fill(x+4,y+2,x+5,y+barH-2,AERO_CYAN);
        int titleW=Math.min(wide?108:84,font.width(title)+4);
        fit(g,title,x+9,y+(barH-font.lineHeight)/2,titleW,ICE);

        var star=atlas.stars().get(camera.system);
        Rect rec=resetBtn(),zm=zoomBtn(),cl=closeBtn();
        int rightLimit=rec.x()-6;
        int pillX=x+12+titleW;
        int avail=rightLimit-pillX;

        if(avail>64){
            Component info=starInfo(star);
            Component origin=tr("origin",from.code());
            int originW=wide&&avail>195?Math.min(96,font.width(origin)+14):0;
            int starW=Math.min(avail-(originW>0?originW+5:0),font.width(info)+22);
            drawHoloPlate(g,pillX,y,starW,barH,0xCC0B1829,0xCC06101C,withAlpha(star.corona()|0xFF000000,150),0);
            var ink=new ConsoleInk(g,pillX,y,pillX+starW,y+barH);
            drawStarGlyph(ink,star,pillX+9,y+barH*.5);
            fit(g,info,pillX+16,y+(barH-font.lineHeight)/2,starW-20,AMBER);

            if(originW>0){
                int ox=pillX+starW+5;
                drawHoloPlate(g,ox,y,originW,barH,0xC40B1726,0xC406101C,withAlpha(AERO_ORANGE,150),0);
                g.fill(ox+2,y+3,ox+4,y+barH-3,AERO_ORANGE);
                fit(g,origin,ox+7,y+(barH-font.lineHeight)/2,originW-10,ICE);
            }
        }

        // Top-right minimal utility controls (matching TeamTechScreen)
        Rect recS=new Rect(rec.x(),rec.y()+slideY,rec.w(),rec.h());
        Rect zmS=new Rect(zm.x(),zm.y()+slideY,zm.w(),zm.h());
        Rect clS=new Rect(cl.x(),cl.y()+slideY,cl.w(),cl.h());
        drawHoloButton(g,"util:reset",recS,Component.literal(wide?"⌖ 复位":"复位"),AERO_CYAN,true,false,mx,my,dtSec,now);
        drawHoloButton(g,"util:zoom",zmS,Component.literal(Math.round(camera.zoom()*100)+"%"),BLUE,true,false,mx,my,dtSec,now);
        drawHoloButton(g,"util:close",clS,Component.literal("✕"),ROSE,true,false,mx,my,dtSec,now);
    }

    private void renderMapOverlay(GuiGraphics g){
        var f=layout.field();
        int y=f.bottom()-15;
        int x=f.x()+6;
        int hundredths=(int)Math.round(camera.zoom()*100);
        String zoomStr=hundredths/100+"."+(hundredths/10%10)+(hundredths%10)+"×";

        // Dynamic scale bar inside bottom-left of holographic map viewport
        int unit=1;
        while(unit*camera.scale()<19)unit*=10;
        if(unit*camera.scale()>112)unit/=5;
        else if(unit*camera.scale()>50)unit/=2;
        int bar=(int)Math.round(unit*camera.scale());
        String scaleTxt=unit+" m";

        int boxW=layout.wide()?Math.min(f.w()-12,42+bar+font.width(scaleTxt)+18):Math.min(f.w()-12,38+font.width(tr("origin",from.code()))+14);
        g.fill(x-2,y-2,x+boxW,y+11,0xB406111E);
        g.renderOutline(x-2,y-2,boxW+2,13,0x662C5472);
        fit(g,Component.literal(zoomStr),x+2,y,30,AERO_CYAN);
        if(layout.wide()){
            int start=x+34;
            g.fill(start,y+5,start+bar,y+6,AERO_CYAN);
            g.fill(start,y+2,start+1,y+7,AERO_CYAN);
            g.fill(start+bar-1,y+2,start+bar,y+7,AERO_CYAN);
            fit(g,Component.literal(scaleTxt),start+bar+5,y,boxW-38-bar,FAINT);
            String gest=tr("gestures").getString();
            int gw=font.width(gest)+10;
            if(f.right()-gw-6>x+boxW+8){
                g.fill(f.right()-gw-5,y-2,f.right()-4,y+11,0xA406111E);
                fit(g,Component.literal(gest),f.right()-gw,y,gw-4,0xFF83A5BF);
            }
        }else{
            fit(g,tr("origin",from.code()),x+34,y,boxW-36,AMBER);
        }
    }

    private void renderInspectorCard(GuiGraphics g,int slideX,int mx,int my,float dtSec,long now){
        int x=layout.side()+slideX;
        int y=layout.field().y();
        int w=inspectorW();
        int h=layout.field().h();
        boolean gas=selected==GAS;
        int borderAccent=gas?AERO_ORANGE:AERO_CYAN;

        drawHoloPlate(g,x,y,w,h,0xE80A1626,0xF206101C,withAlpha(borderAccent,185),borderAccent);
        g.fill(x+2,y+1,x+Math.min(54,w/3),y+3,AERO_ORANGE);
        g.fill(x+Math.min(56,w/3+2),y+1,x+w-2,y+2,withAlpha(AERO_CYAN,200));

        cards.get(selected).panel(g,x,detailY(),w,detailH(),layout.wide(),enterProgress(pickedAt));

        var a=layout.action();
        Rect shifted=new Rect(a.x()+slideX,a.y(),a.w(),a.h());
        boolean ok=enabled();
        String key=gas?"orbit_only":ok?"choose":camera.system!=0&&!view.warp()?"locked":"offline";
        Component label=ok?Component.literal("▸ "+tr(key).getString()):tr(key);
        drawHoloButton(g,"act:course",shifted,label,ok?AERO_ORANGE:AMBER,ok,ok,mx,my,dtSec,now);
    }

    private void renderSystemDock(GuiGraphics g,int slideY,int hoverTab,int mx,int my,float dtSec,long now){
        int count=atlas.stars().size();
        Rect dock=layout.dock(count);
        int dx=dock.x(),dy=dock.y()+slideY,dw=dock.w(),dh=dock.h();

        // Outer luminous cyan glow + chamfered holographic dock shell (matching TeamTechScreen)
        g.fill(dx-2,dy-1,dx+dw+2,dy+dh+1,0x343CE6F2);
        drawHoloPlate(g,dx,dy,dw,dh,0xEE0C1828,0xF407101C,withAlpha(AERO_CYAN,185),AERO_ORANGE);

        // Smoothly sliding active highlight bar
        Rect t0=layout.tab(0,count);
        int stride=count>1?layout.tab(1,count).x()-t0.x():t0.w();
        int pillX=t0.x()+Math.round(dockIndicatorPos*stride);
        int pillY=t0.y()+slideY;
        g.fillGradient(pillX,pillY,pillX+t0.w(),pillY+t0.h(),0xE4183A57,0xE40E253B);
        g.fill(pillX+4,pillY,pillX+t0.w()-4,pillY+1,AERO_ORANGE);
        g.fill(pillX+4,pillY+t0.h()-1,pillX+t0.w()-4,pillY+t0.h(),AERO_CYAN);

        for(int i=0;i<count;i++){
            Rect box=layout.tab(i,count);
            int bx=box.x(),by=box.y()+slideY,bw=box.w(),bh=box.h();
            boolean on=i==camera.system;
            boolean over=i==hoverTab;
            boolean locked=i>0&&!view.warp();
            String hitKey="sys:"+i;
            float glow=animate(hitKey,over||on,dtSec);
            int dip=(hitKey.equals(pressedId)&&now<pressedUntilMs)?1:0;

            if(!on&&glow>0.05f){
                g.fill(bx,by,bx+bw,by+bh,withAlpha(AERO_CYAN,Math.round(36*glow)));
                int half=Math.round((bw-10)*.5f*glow);
                g.fill(bx+bw/2-half,by+bh-1,bx+bw/2+half,by+bh,AERO_CYAN);
            }

            var star=atlas.stars().get(i);
            var ink=new ConsoleInk(g,bx,by,bx+bw,by+bh);
            int textCol=on?ICE:locked?0xFF8B99AA:lerpColor(FAINT,ICE,glow);
            String codeTxt=star.code();
            int iconSpace=13;
            int tagSpace=(locked||i==from.system())?10:0;
            int contentW=Math.min(bw-8,iconSpace+font.width(codeTxt)+tagSpace);
            int sx=bx+Math.max(4,(bw-contentW)/2);
            drawStarGlyph(ink,star,sx+4,by+bh*.5+dip);
            fit(g,Component.literal(codeTxt),sx+11,by+(bh-font.lineHeight)/2+dip,bw-16-tagSpace,textCol);

            if(i==from.system()){
                // Small orange origin dot indicator
                g.fill(bx+bw-7,by+bh/2-1+dip,bx+bw-4,by+bh/2+2+dip,AERO_ORANGE);
            }else if(locked){
                // Subtle amber warp-lock pip
                g.fill(bx+bw-7,by+bh/2-2+dip,bx+bw-4,by+bh/2+2+dip,withAlpha(AMBER,180));
            }
        }
    }

    private static void drawStarGlyph(ConsoleInk ink,SectorAtlas.Star star,double x,double y){
        if(star.starClass()==SectorAtlas.StarClass.BLACK_HOLE){
            ink.ring(x,y,3.3,0.9,0xFFFF9B38);
            ink.disc(x,y,2.4,0xFF040308);
        }else{
            ink.halo(x,y,4.6,(star.corona()&0xFFFFFF)|0x99000000);
            ink.disc(x,y,2.4,star.color()|0xFF000000);
            if(star.starClass()==SectorAtlas.StarClass.NEUTRON_STAR){
                ink.line(x-3.5,y-3.5,x+3.5,y+3.5,.65,0xCCE6FEFF);
            }
        }
    }

    private void hint(GuiGraphics g,Component value,int mx,int my){
        ConsoleTip.show(g,font,List.of(value),mx,my,AERO_CYAN,false,null);
    }

    private static Component starInfo(SectorAtlas.Star star){
        return Component.literal(star.code()+" · ").append(Component.translatable(star.starClass().key()))
            .append(tr("luminosity",star.luminosity()/10));
    }

    @Override public boolean keyPressed(int keyCode,int scanCode,int modifiers){
        if(closing)return super.keyPressed(keyCode,scanCode,modifiers);
        if(keyCode==GLFW.GLFW_KEY_TAB){
            int count=atlas.stars().size();
            int dir=hasShiftDown()?-1:1;
            focus(Math.floorMod(camera.system+dir,count),EMPTY);
            ControlDeck.click();
            return true;
        }
        if(keyCode==GLFW.GLFW_KEY_R||keyCode==GLFW.GLFW_KEY_HOME){
            camera.reset();pressed=EMPTY;ControlDeck.click();return true;
        }
        if((keyCode==GLFW.GLFW_KEY_ENTER||keyCode==GLFW.GLFW_KEY_KP_ENTER)&&enabled()){
            ControlDeck.click();
            PacketDistributor.sendToServer(new FlightChart.Select(selected));
            onClose();
            return true;
        }
        return super.keyPressed(keyCode,scanCode,modifiers);
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(closing)return false;
        return camera.scroll(x-left,y-top,vertical,Util.getMillis())||super.mouseScrolled(x,y,horizontal,vertical);
    }

    @Override public boolean mouseClicked(double x,double y,int button){
        if(closing)return true;
        double mx=x-left,my=y-top;
        if(button==1&&layout.field().contains(mx,my)){
            camera.reset();pressed=EMPTY;ControlDeck.click();return true;
        }
        if(button!=0)return super.mouseClicked(x,y,button);
        long now=Util.getMillis();
        if(closeBtn().contains(mx,my)){
            pressedId="util:close";pressedUntilMs=now+120;
            requestAnimatedClose();return true;
        }
        if(resetBtn().contains(mx,my)||zoomBtn().contains(mx,my)){
            pressedId=resetBtn().contains(mx,my)?"util:reset":"util:zoom";
            pressedUntilMs=now+120;
            camera.reset();pressed=EMPTY;ControlDeck.click();return true;
        }
        int tab=tabAt(mx,my);
        if(tab>=0){
            pressedId="sys:"+tab;pressedUntilMs=now+120;
            focus(tab,EMPTY);ControlDeck.click();return true;
        }
        if(camera.begin(mx,my,now)){
            pressed=plot.pick(mx,my);return true;
        }
        if(layout.action().contains(mx,my)&&enabled()){
            pressedId="act:course";pressedUntilMs=now+120;
            ControlDeck.click();
            PacketDistributor.sendToServer(new FlightChart.Select(selected));
            onClose();return true;
        }
        return super.mouseClicked(x,y,button);
    }

    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(closing||button!=0||!camera.held())return super.mouseDragged(x,y,button,dx,dy);
        camera.drag(x-left,y-top,Util.getMillis());return true;
    }

    @Override public boolean mouseReleased(double x,double y,int button){
        if(closing||button!=0||!camera.held())return super.mouseReleased(x,y,button);
        double mx=x-left,my=y-top;
        long now=Util.getMillis();
        if(camera.end(mx,my,now)){
            int hit=plot.pick(mx,my);
            boolean blank=hit==EMPTY&&pressed==EMPTY&&Math.hypot(mx-camera.cx(),my-camera.cy())>9;
            if(camera.doubleTap(mx,my,blank,now))ControlDeck.click();
            else if(hit!=EMPTY&&hit==pressed){select(hit);ControlDeck.click();}
        }
        pressed=EMPTY;
        return true;
    }
}
