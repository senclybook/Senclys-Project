package plan.sencly.arrival;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Client presentation only: the original title widgets own every action and accessible label. */
@EventBusSubscriber(modid="sencly_arrival",value=Dist.CLIENT)
public final class WorkshopTitle {
    private static final ResourceLocation ART=ResourceLocation.fromNamespaceAndPath("sencly_arrival","textures/gui/title_orbit.png");
    private static final boolean VANILLA=Boolean.getBoolean("sencly.keepVanillaTitle");
    private static final boolean REDUCED=Boolean.getBoolean("sencly.reduceTitleMotion");
    private static final int CYAN=0xFF82CABA, WARM=0xFFE9AF76, PAPER=0xFFECEDE1, INK=0xFF0B151A;
    private WorkshopTitle() {}

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void open(ScreenEvent.Opening event) {
        var mc=Minecraft.getInstance();
        if(!VANILLA && event.getNewScreen()!=null && event.getNewScreen().getClass()==TitleScreen.class
                && mc.getResourceManager().getResource(ART).isPresent())
            event.setNewScreen(new WorkshopScreen());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void layoutAfterNative(ScreenEvent.Init.Post event) {
        if(event.getScreen() instanceof WorkshopScreen screen) screen.layout();
    }
    public static boolean suppressVanillaSplash(TitleScreen screen) { return screen instanceof WorkshopScreen workshop && workshop.usable; }
    public static boolean paintNativeRow(AbstractWidget widget,GuiGraphics graphics) {
        if(Minecraft.getInstance().screen instanceof WorkshopScreen screen) {
            Kind kind=screen.skins.get(widget);
            if(kind!=null) {
                screen.row(graphics,widget,kind);
                return true;
            }
        }
        return false;
    }

    private enum Kind { WORLD, MULTI, REALMS, MODS, OPTIONS, QUIT, RESET }
    private static Kind kind(AbstractWidget widget) {
        if(!(widget.getMessage().getContents() instanceof TranslatableContents t)) return null;
        return switch(t.getKey()) {
            case "menu.singleplayer","menu.playdemo" -> Kind.WORLD;
            case "menu.multiplayer" -> Kind.MULTI;
            case "menu.online" -> Kind.REALMS;
            case "fml.menu.mods" -> Kind.MODS;
            case "menu.options" -> Kind.OPTIONS;
            case "menu.quit" -> Kind.QUIT;
            case "menu.resetdemo" -> Kind.RESET;
            default -> null;
        };
    }
    private static void rule(GuiGraphics g,int x,int y,int len,int color) { g.fill(x,y,x+len,y+1,color); }
    private static void pixelLine(GuiGraphics g,int x0,int y0,int x1,int y1,int color) {
        int dx=Math.abs(x1-x0),sx=x0<x1?1:-1,dy=-Math.abs(y1-y0),sy=y0<y1?1:-1,err=dx+dy;
        for(;;) {
            g.fill(x0,y0,x0+1,y0+1,color);
            if(x0==x1&&y0==y1) return;
            int e=err*2;
            if(e>=dy) { err+=dy;x0+=sx; }
            if(e<=dx) { err+=dx;y0+=sy; }
        }
    }
    private static void emblem(GuiGraphics g,int x,int y) {
        // Pixel cell, tilted ring, and warm collection node. Original mark, no game logo assets.
        int[][] points={{9,0},{17,4},{17,13},{9,17},{1,13},{1,4},{9,0}};
        for(int i=1;i<points.length;i++)
            pixelLine(g,x+points[i-1][0],y+points[i-1][1],x+points[i][0],y+points[i][1],0xFF77A7A3);
        pixelLine(g,x+2,y+13,x+16,y+5,0xFF3D7779);
        g.fill(x+7,y+6,x+12,y+11,0xFF355559);
        g.fill(x+8,y+7,x+11,y+10,0xFF9CE0C7);
        g.fill(x+14,y+4,x+17,y+7,WARM);
    }

    private static final class WorkshopScreen extends TitleScreen {
        private final Map<AbstractWidget,Kind> skins=new IdentityHashMap<>();
        private int x,span,header,split,utilityY;
        private boolean laidOut, usable;
        private WorkshopScreen() {
            super(false,new LogoRenderer(false) {
                @Override public void renderLogo(GuiGraphics g,int w,float alpha,int y) {
                    if(g.guiWidth()<200||g.guiHeight()<150) super.renderLogo(g,w,alpha,y);
                }
            });
        }
        @Override protected void init() {
            skins.clear(); laidOut=false; split=0;
            super.init();
        }
        private void layout() {
            if(laidOut) return;
            laidOut=true;
            usable=width>=200&&height>=150;
            if(!usable) return; // Retain the native layout and logo for very small windows.
            x=Math.min(34,Math.max(16,width/16));
            span=Math.min(164,Math.max(92,width*42/100-x));
            boolean tight=height<230;
            header=tight?15:Math.max(23,height/10);
            int y=header+43;
            int line=tight?16:20;
            int primaryH=tight?19:23;
            int footer=Math.max(133,height-21);
            var actions=new ArrayList<AbstractWidget>();
            var utilities=new ArrayList<AbstractWidget>();
            var pair=new ArrayList<AbstractWidget>();
            int defaultTop=height/4+32;
            for(var child:children()) {
                if(!(child instanceof AbstractWidget w)||!w.visible) continue;
                Kind kind=kind(w);
                if(kind!=null&&w instanceof Button) {
                    if(kind==Kind.OPTIONS||kind==Kind.QUIT) pair.add(w);
                    else actions.add(w);
                } else if(w.getWidth()>=14&&w.getWidth()<=26&&w.getHeight()<=24
                        && w.getY()>=defaultTop && w.getY()<=defaultTop+115
                        && Math.abs(w.getX()+w.getWidth()/2-width/2)<=175) utilities.add(w);
            }
            actions.sort(Comparator.comparing(WorkshopTitle::kind));
            pair.sort(Comparator.comparing(WorkshopTitle::kind));
            if(y+primaryH+line*(Math.max(0,actions.size()-1)+(pair.isEmpty()?0:1))+25>footer) {
                y=header+33;
                line=Math.max(13,(footer-y-22-primaryH)/Math.max(1,actions.size()-1+(pair.isEmpty()?0:1)));
            }
            int plainH=Math.max(12,line-2);
            for(var w:actions) {
                Kind kind=kind(w);
                if(kind==Kind.MODS) { split=y; y+=5; }
                int h=kind==Kind.WORLD?primaryH:plainH;
                place(w,x,y,span,h,kind);
                y+=kind==Kind.WORLD?h+5:line;
            }
            if(!pair.isEmpty()) {
                if(split==0) { split=y; y+=5; }
                int cell=(span-(pair.size()-1)*5)/pair.size();
                for(int i=0;i<pair.size();i++) place(pair.get(i),x+i*(cell+5),y,cell,plainH,kind(pair.get(i)));
                y+=line;
            }
            utilityY=y+3;
            int next=x;
            for(var widget:utilities) {
                if(next+widget.getWidth()>x+span||utilityY+widget.getHeight()>height-13) break;
                widget.setX(next);widget.setY(utilityY);
                next+=widget.getWidth()+5;
            }
        }
        private void place(AbstractWidget w,int x,int y,int width,int height,Kind kind) {
            w.setX(x);w.setY(y);w.setWidth(width);w.setHeight(height);skins.put(w,kind);
        }
        @Override protected void renderPanorama(GuiGraphics g,float delta) {
            if(!laidOut) layout();
            if(!usable) { super.renderPanorama(g,delta);return; }
            final int pw=WorkshopOrbit.PLATE_WIDTH, ph=WorkshopOrbit.PLATE_HEIGHT;
            double sw=pw, sh=ph, u=0.0, v=0.0;
            if((long)width*ph<(long)height*pw) { sw=Math.max(1.0,(double)ph*width/height); u=(pw-sw)*0.75; }
            else { sh=Math.max(1.0,(double)pw*height/width); v=(ph-sh)*0.5; }
            double marginX=Math.max(2.0,sw*0.0175), marginY=Math.max(2.0,sh*0.0175);
            sw-=2.0*marginX; sh-=2.0*marginY;
            u+=marginX; v+=marginY;
            if(!REDUCED) {
                double phase=(net.minecraft.Util.getMillis()%31_000L)*Math.PI*2.0/31_000.0;
                u+=Math.min(24.0,marginX)*Math.sin(phase);
                v+=Math.min(10.0,marginY)*Math.sin(phase+0.65);
            }
            int isw=Math.max(1,(int)Math.round(sw)), ish=Math.max(1,(int)Math.round(sh));
            g.blit(ART,0,0,width,height,(float)u,(float)v,isw,ish,pw,ph);
            WorkshopOrbit.render(g,width,height,u,v,sw,sh,x+span);
            int fadeEnd=Math.min(width,x+span+Math.max(64,width/8));
            for(int i=0;i<fadeEnd;i++) {
                double t=i/(double)fadeEnd;
                int a=(int)(243*(1-t)*(1-t));
                g.fill(i,0,i+1,height,(a<<24)|0x061117);
            }
            g.fillGradient(0,Math.max(0,height-31),width,height,0x00050C10,0xDC050C10);
        }
        @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta) {
            super.render(g,mouseX,mouseY,delta);
            if(!usable) return;
            var mc=Minecraft.getInstance();
            boolean zh=mc.getLanguageManager().getSelected().startsWith("zh_");
            var title=Component.literal(zh?"天书工程":"SENCLY'S PROJECT");
            int titleX=x+24;
            emblem(g,x,header);
            float scale=Math.min(2.0f,(span-24)/(float)Math.max(1,mc.font.width(title)));
            g.pose().pushPose();
            g.pose().translate(titleX,header-1,0);
            g.pose().scale(scale,scale,1);
            g.drawString(mc.font,title,0,0,PAPER,true);
            g.pose().popPose();
            if(height>=170) {
                String sub=zh?"戴森球 · 轨道控制台":"DYSON SPHERE / CONTROL";
                float subScale=Math.min(1.0f,span/(float)Math.max(1,mc.font.width(sub)));
                g.pose().pushPose();
                g.pose().translate(x,header+23,0);
                g.pose().scale(subScale,subScale,1);
                g.drawString(mc.font,sub,0,0,0xFFAACBC7,true);
                g.pose().popPose();
                rule(g,x,header+36,span,0x806D9895);
                rule(g,x,header+36,16,0xFF91C8BE);
            }
            if(split>0) rule(g,x+1,split+1,span-2,0x795C7A78);
        }
        private void row(GuiGraphics g,AbstractWidget w,Kind kind) {
            int l=w.getX(),t=w.getY(),r=l+w.getWidth(),b=t+w.getHeight();
            boolean primary=kind==Kind.WORLD;
            boolean hover=w.active&&w.isHovered();
            boolean focus=w.active&&w.isFocused();
            int accent=primary?WARM:CYAN;
            if(primary) {
                g.fillGradient(l,t,r,b,hover||focus?0xFF865B40:0xFF684632,hover||focus?0xFF52372D:0xFF412C24);
                rule(g,l,t,r-l,hover||focus?0xFFFFC892:0xFFA77450);
                rule(g,l,b-1,r-l,0xFF1A1717);
                g.fill(l,t+1,l+2,b-1,accent);
                pixelLine(g,r-13,t+(b-t)/2-2,r-11,t+(b-t)/2,0xFFFFDCB5);
                pixelLine(g,r-11,t+(b-t)/2,r-13,t+(b-t)/2+2,0xFFFFDCB5);
            } else {
                int shell=hover||focus?0xE3284146:0x7A101D23;
                g.fill(l,t,r,b,shell);
                rule(g,l,b-1,r-l,hover||focus?0xB45C8D87:0x59587978);
                if(hover||focus) g.fill(l,t,l+2,b,accent);
            }
            if(focus) {
                rule(g,l,t,r-l,0xFFBFE7D4);
                g.fill(r-1,t,r,b,0xFFBFE7D4);
            }
            int color=w.active?(primary?0xFFFFEBD2:hover||focus?0xFFE3F2E7:0xFFBDCFCC):0xFF738784;
            int iconX=l+7, iconY=t+(b-t-8)/2;
            glyph(g,kind,iconX,iconY,w.active?accent:0xFF61716F);
            var font=Minecraft.getInstance().font;
            int max=Math.max(4,w.getWidth()-(primary?35:23));
            var label=font.width(w.getMessage())<=max?w.getMessage():
                Component.literal(font.plainSubstrByWidth(w.getMessage().getString(),Math.max(2,max-6))+"…");
            g.drawString(font,label,l+22,t+(b-t-8)/2,color,false);
        }
    }

    private static void glyph(GuiGraphics g,Kind kind,int x,int y,int c) {
        switch(kind) {
            case WORLD -> {
                pixelLine(g,x+1,y,x+7,y+3,c);
                pixelLine(g,x+7,y+3,x+1,y+6,c);
                pixelLine(g,x+1,y+6,x+1,y,c);
            }
            case MULTI -> {
                rule(g,x,y+1,3,c);rule(g,x+4,y+1,3,c);rule(g,x+2,y+5,3,c);
                g.fill(x+3,y+1,x+4,y+5,c);
            }
            case REALMS -> {
                pixelLine(g,x+1,y+3,x+3,y,c);pixelLine(g,x+3,y,x+6,y+3,c);
                pixelLine(g,x+6,y+3,x+3,y+6,c);pixelLine(g,x+3,y+6,x+1,y+3,c);
            }
            case MODS, RESET -> {
                rule(g,x+1,y+1,6,c);rule(g,x+1,y+3,6,c);rule(g,x+1,y+5,6,c);
                g.fill(x,y+1,x+1,y+6,c);
            }
            case OPTIONS -> {
                rule(g,x,y+1,7,c);rule(g,x,y+5,7,c);
                g.fill(x+2,y,x+3,y+3,c);g.fill(x+5,y+4,x+6,y+7,c);
            }
            case QUIT -> {
                pixelLine(g,x+1,y+1,x+6,y+6,c);pixelLine(g,x+6,y+1,x+1,y+6,c);
            }
        }
    }
}
