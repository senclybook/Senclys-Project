package plan.sencly.arrival;

import static plan.sencly.Words.tr;
import static plan.sencly.arrival.WorkshopShade.blend;
import static plan.sencly.arrival.WorkshopShade.tint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.gui.components.SpriteIconButton;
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
    private static final int BLUE=0xFF92CEED, WARM=0xFFFFC267, PAPER=0xFFFFF4DE;
    private static final int[][] EMBLEM_POINTS={{9,0},{17,4},{17,13},{9,17},{1,13},{1,4},{9,0}};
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
            var skin=screen.skins.get(widget);
            if(skin!=null) {
                screen.row(graphics,widget,skin);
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
        int[][] points=EMBLEM_POINTS;
        for(int i=1;i<points.length;i++)
            pixelLine(g,x+points[i-1][0],y+points[i-1][1],x+points[i][0],y+points[i][1],0xFF8DB6D3);
        pixelLine(g,x+2,y+13,x+16,y+5,0xFF45759B);
        g.fill(x+7,y+6,x+12,y+11,0xFF334D69);
        g.fill(x+8,y+7,x+11,y+10,0xFFB1E2FF);
        g.fill(x+14,y+4,x+17,y+7,WARM);
    }

    private static final class NativeFallbackLogo extends LogoRenderer {
        private boolean visible;
        private NativeFallbackLogo() { super(false); }
        @Override public void renderLogo(GuiGraphics g,int w,float alpha,int y) {
            if(visible) super.renderLogo(g,w,alpha,y);
        }
    }

    private static final class WorkshopScreen extends TitleScreen {
        private record Skin(Kind kind, WorkshopLayout.Box box) {}
        private final Map<AbstractWidget,Skin> skins=new IdentityHashMap<>();
        private WorkshopLayout.Highlight highlight;
        private WorkshopLayout.Box primary;
        private final NativeFallbackLogo fallbackLogo;
        private int x,span,header,split;
        private List<WorkshopShade.Band> shade=List.of();
        private boolean laidOut, usable, subtitle;
        private WorkshopScreen() { this(new NativeFallbackLogo()); }
        private WorkshopScreen(NativeFallbackLogo fallbackLogo) {
            super(false,fallbackLogo);
            this.fallbackLogo=fallbackLogo;
        }
        @Override protected void init() {
            skins.clear(); laidOut=false; split=0;
            highlight=new WorkshopLayout.Highlight();
            primary=null;
            super.init();
        }
        private void layout() {
            if(laidOut) return;
            laidOut=true;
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
                } else if(w instanceof SpriteIconButton || (w.getWidth()>=14&&w.getWidth()<=26&&w.getHeight()<=24
                        && w.getY()>=defaultTop && w.getY()<=defaultTop+115
                        && Math.abs(w.getX()+w.getWidth()/2-width/2)<=175)) utilities.add(w);
            }
            actions.sort(Comparator.comparing(WorkshopTitle::kind));
            pair.sort(Comparator.comparing(WorkshopTitle::kind));
            int modsIndex=-1;
            for(int i=0;i<actions.size();i++) if(kind(actions.get(i))==Kind.MODS) modsIndex=i;
            var plan=WorkshopLayout.fit(width,height,actions.size(),modsIndex,pair.size(),
                utilities.stream().map(w -> new WorkshopLayout.Size(w.getWidth(),w.getHeight())).toList());
            usable=plan!=null;
            fallbackLogo.visible=!usable;
            if(!usable) { shade=List.of(); return; }
            x=plan.x(); span=plan.span(); header=plan.header(); split=plan.split(); subtitle=plan.subtitle();
            shade=WorkshopShade.bands(Math.min(width,x+span+Math.max(64,width/7)));
            for(int i=0;i<actions.size();i++) apply(actions.get(i),plan.actions().get(i));
            for(int i=0;i<pair.size();i++) apply(pair.get(i),plan.pair().get(i));
            for(int i=0;i<utilities.size();i++) {
                var box=plan.tools().get(i);
                utilities.get(i).setX(box.x()); utilities.get(i).setY(box.y());
            }
        }
        private void apply(AbstractWidget widget,WorkshopLayout.Box box) {
            widget.setX(box.x()); widget.setY(box.y());
            widget.setWidth(box.width()); widget.setHeight(box.height());
            Kind kind=kind(widget);
            if(kind==Kind.WORLD) primary=box;
            skins.put(widget,new Skin(kind,box));
        }
        @Override protected void renderPanorama(GuiGraphics g,float delta) {
            if(!laidOut) layout();
            if(!usable) { super.renderPanorama(g,delta);return; }
            WorkshopOrbit.render(g,ART,width,height,x+span);
            for (int i=0;i<shade.size();i++) {
                var band=shade.get(i);
                g.fill(band.from(),0,band.to(),height,band.color());
            }
            g.fillGradient(0,Math.max(0,height-31),width,height,0x00050C10,0xDC050C10);
        }
        private WorkshopLayout.Box selected(int mouseX,int mouseY) {
            boolean keyboard=minecraft.getLastInputType().isKeyboard();
            for(var entry:skins.entrySet()) {
                var w=entry.getKey();
                if(w.visible && w.active && (keyboard ? w.isFocused() : w.isMouseOver(mouseX,mouseY)))
                    return entry.getValue().box();
            }
            return null;
        }
        @Override public void render(GuiGraphics g,int mouseX,int mouseY,float delta) {
            if(!laidOut) layout();
            if(usable) highlight.update(selected(mouseX,mouseY),Util.getMillis(),WorkshopOrbit.REDUCE_MOTION);
            super.render(g,mouseX,mouseY,delta);
            if(!usable) return;
            var title=tr("start.title");
            float zoom=subtitle?Math.clamp(height/400f,1f,1.5f):1f;
            int inset=Math.round(24*zoom);
            float scale=Math.min(2.0f*zoom,(span-inset)/(float)Math.max(1,font.width(title)));
            g.pose().pushPose();
            g.pose().translate(x,header,0);
            g.pose().scale(zoom,zoom,1);
            emblem(g,0,0);
            g.pose().popPose();
            g.pose().pushPose();
            g.pose().translate(x+inset,header+(18*zoom-font.lineHeight*scale)/2,0);
            g.pose().scale(scale,scale,1);
            g.drawString(font,title,0,0,PAPER,true);
            g.pose().popPose();
            if(subtitle) {
                var sub=Component.literal("SENCLY’S PROJECT");
                float subScale=Math.min(zoom,span/(float)Math.max(1,font.width(sub)));
                g.pose().pushPose();
                g.pose().translate(x,header+23*zoom,0);
                g.pose().scale(subScale,subScale,1);
                g.drawString(font,sub,0,0,0xFFACC6DC,true);
                g.pose().popPose();
                int y=header+Math.round(36*zoom);
                rule(g,x,y,span,0x624C7696);
                rule(g,x,y,Math.max(14,span/8),0xFFEAB064);
            }
            if(split>0) rule(g,x+1,split,span-2,0x644B7191);
            light(g);
        }

        private float warmth() {
            return primary==null ? 0 : Math.clamp((primary.bottom()-highlight.y)/primary.height(),0f,1f);
        }
        private void light(GuiGraphics g) {
            float a=highlight.alpha;
            if(a<.01f || highlight.height<1) return;
            int color=blend(BLUE,WARM,warmth());
            g.pose().pushPose();
            g.pose().translate(highlight.x-2,highlight.y,1);
            g.pose().scale(1,highlight.height,1);
            g.fill(-2,0,4,1,tint(color,.10f*a));
            g.fill(-1,0,3,1,tint(color,.24f*a));
            g.fill(0,0,2,1,tint(color,a));
            g.pose().popPose();
        }

        private void row(GuiGraphics g,AbstractWidget w,Skin skin) {
            var box=skin.box();
            var kind=skin.kind();
            int l=box.x(),t=box.y(),r=box.right(),b=box.bottom();
            boolean main=kind==Kind.WORLD;
            int accent=main?WARM:BLUE;
            float dx=highlight.x-l, dy=highlight.y+highlight.height/2-(t+b)/2f;
            float glow=w.active?highlight.alpha*Math.max(0f,1-(dx*dx+dy*dy)/(box.height()*box.height())):0;
            int top=main?blend(0xEB925724,0xFFA86B2E,glow):blend(0xA620344B,0xDF345778,glow);
            int bottom=main?blend(0xDB4E2D1B,0xF275421C,glow):blend(0x89102032,0xCF162E45,glow);
            if(glow>.01f) {
                g.renderOutline(l-2,t-2,r-l+4,b-t+4,tint(accent,.09f*glow));
                g.renderOutline(l-1,t-1,r-l+2,b-t+2,tint(accent,.23f*glow));
            }
            g.fillGradient(l,t,r,b,top,bottom);
            g.renderOutline(l,t,r-l,b-t,tint(accent,(main?.48f:.18f)+.48f*glow));
            rule(g,l+1,t,r-l-2,tint(0xFFFFFF,.10f+.14f*glow));
            if(main) {
                int right=r-12+Math.round(2*glow),mid=t+(b-t)/2;
                pixelLine(g,right-2,mid-2,right,mid,0xFFFFDE9F);
                pixelLine(g,right,mid,right-2,mid+2,0xFFFFDE9F);
            }
            int color=w.active?(main?PAPER:blend(0xFFCEE0F2,0xFFF2FAFF,glow)):0xFF78899B;
            boolean icon=box.width()>=68 || (kind!=Kind.OPTIONS && kind!=Kind.QUIT);
            if(icon) glyph(g,kind,l+7,t+(b-t-8)/2,w.active?accent:0xFF617182);
            int inset=icon?21:3;
            // Reserve the entire hover movement so a label never changes width on mouse-over.
            int max=box.width()-inset-(main?18:4)-(icon?2:0);
            var label=w.getMessage();
            int pixels=font.width(label);
            float preferred=Math.clamp(box.height()/(main?25f:22f),1f,1.4f);
            if(pixels>max){
                int room=max-font.width("…");
                if(room<0)return;
                label=Component.literal(font.plainSubstrByWidth(label.getString(),room)+"…");
                pixels=font.width(label);
                preferred=1f;
            }
            float textScale=Math.min(preferred,max/(float)Math.max(1,pixels));
            float labelX=icon?l+inset+glow*1.5f:(l+r-pixels*textScale)/2;
            g.pose().pushPose();
            g.pose().translate(labelX,(t+b-font.lineHeight*textScale)/2,0);
            g.pose().scale(textScale,textScale,1);
            g.drawString(font,label,0,0,color,false);
            g.pose().popPose();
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
