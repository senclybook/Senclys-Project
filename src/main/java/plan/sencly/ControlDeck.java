package plan.sencly;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.fluids.FluidStack;

/** Console surfaces and controls. All bounds are half-open, in GUI pixels. */
public final class ControlDeck implements AutoCloseable {
    public static final int ICE=0xffe7f4ff, BLUE=0xff89cfff, TEAL=0xff5ae8d4, AMBER=0xffffc36d,
        ROSE=0xffff847f, FAINT=0xff9cb6cb, BASE=0xff091625, EDGE=0xff29445b,
        WELL=0xff07121e, PANEL=0xff10263a, RAISED=0xff18344b, VEIL=0xa006101c;
    // White-Orange Aerospace Glass shared accents
    public static final int AERO_CYAN=0xff3ce6f2, AERO_ORANGE=0xfff28524, AERO_CERAMIC=0xfff4f4eb,
        AERO_SLATE=0xf00b1420, AERO_STEEL=0xff2b4157;
    // Older consoles still refer to this accent by name.
    static final int VIOLET=0xffc5b1ff;
    private record Key(int id,int x,int y,int w,int h) {
        boolean hits(double a,double b){return inside(a,b,x,y,w,h);}
    }
    private final List<Key> buttons=new ArrayList<>();
    private GuiGraphics g;
    private int mouseX,mouseY;
    Component hover;
    static Component f(String key,Object... args){return Component.translatable("freight.sencly."+key,args);}
    static Component num(Object value){return Component.literal(String.valueOf(value));}
    static Component item(String id,boolean fluid){
        var key=ResourceLocation.tryParse(id);
        if(id.isBlank()||key==null)return f("any");
        if(fluid&&BuiltInRegistries.FLUID.containsKey(key))return new FluidStack(BuiltInRegistries.FLUID.get(key),1).getHoverName();
        if(!fluid&&BuiltInRegistries.ITEM.containsKey(key))return BuiltInRegistries.ITEM.get(key).getDescription();
        return num(id);
    }

    public static boolean inside(double x,double y,int left,int top,int w,int h){
        return x>=left&&y>=top&&x<(long)left+w&&y<(long)top+h;
    }
    private static int alpha(int color,int a){return color&0xffffff|a<<24;}

    /** A panel always renders its controls, even at t=0. The transforms are visual only. */
    public static float enterProgress(long openMillis){
        return DeckMotion.progress(openMillis,Util.getMillis());
    }

    private static WeakReference<Screen> owner=new WeakReference<>(null);
    private static DeckMotion motion;

    // Observe input only. Hit testing, cancellation and widget dispatch belong to the host screen.
    @EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
    public static final class Input {
        private Input(){}
        @SubscribeEvent public static void down(ScreenEvent.MouseButtonPressed.Pre event){
            if(owner.get()==event.getScreen())motion.down(event.getMouseX(),event.getMouseY(),event.getButton());
        }
        @SubscribeEvent public static void up(ScreenEvent.MouseButtonReleased.Pre event){
            if(owner.get()==event.getScreen())motion.up(event.getButton());
        }
        @SubscribeEvent public static void close(ScreenEvent.Closing event){
            if(owner.get()==event.getScreen()){owner.clear();motion=null;}
        }
        @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
            owner.clear();motion=null;
        }
    }

    /** One cue per accepted action. The machine's synchronized mute switch remains authoritative. */
    public static void click(){click(null);}
    public static void click(BlockPos source){
        if(motion!=null)motion.activate(Util.getMillis());
        FxSounds.Client.click(source);
    }

    /** Scope the fade to this panel. Never tint subsequent tooltips or external HUDs. */
    public static final class Panel implements AutoCloseable {
        private final GuiGraphics canvas;
        private final float[] tint;
        private Panel(GuiGraphics canvas,float progress){
            this.canvas=canvas;
            if(progress<1){
                canvas.flush();
                tint=RenderSystem.getShaderColor().clone();
                canvas.setColor(tint[0],tint[1],tint[2],tint[3]*progress);
            }else tint=null;
            canvas.pose().pushPose();
            canvas.pose().translate(0,motion.lift,0);
        }
        @Override public void close(){
            try {
                if(tint!=null){
                    try {canvas.flush();}
                    finally {canvas.setColor(tint[0],tint[1],tint[2],tint[3]);}
                }
            }finally{canvas.pose().popPose();}
        }
    }
    public static Panel enter(GuiGraphics g,int mx,int my){
        var screen=Minecraft.getInstance().screen;
        long now=Util.getMillis();
        if(motion==null||owner.get()!=screen){
            owner=new WeakReference<>(screen);
            motion=new DeckMotion(now);
        }
        return new Panel(g,motion.begin(mx,my,now));
    }

    /** Cubic ease-out progress (0..1) for smooth holographic console entry animations. */
    public static float holoProgress(long openedAtMs,int durationMs){
        if(durationMs<=0)return 1f;
        float t=Math.clamp((Util.getMillis()-openedAtMs)/(float)durationMs,0f,1f);
        float u=1f-t;
        return 1f-u*u*u;
    }

    /** Holographic console entry with custom duration (e.g. 300ms) while preserving hover/press tracking. */
    public static Panel enterHolo(GuiGraphics g,int mx,int my,long openedAtMs,int durationMs){
        var screen=Minecraft.getInstance().screen;
        long now=Util.getMillis();
        if(motion==null||owner.get()!=screen){
            owner=new WeakReference<>(screen);
            motion=new DeckMotion(now);
        }
        motion.begin(mx,my,now);
        float progress=holoProgress(openedAtMs,durationMs);
        motion.lift=Math.round(5f*(1f-progress));
        return new Panel(g,progress);
    }

    // Accept local coordinates in translated panels as well as absolute widget coordinates.
    private static int screenX(GuiGraphics g,int x){return x+Math.round(g.pose().last().pose().m30());}
    private static int screenY(GuiGraphics g,int y){return y+Math.round(g.pose().last().pose().m31())-motion.lift;}
    public static float glow(GuiGraphics g,int x,int y,int w,int h,boolean over){
        return motion==null?(over?1:0):motion.glow(screenX(g,x),screenY(g,y),w,h,over);
    }
    public static int press(GuiGraphics g,int x,int y,int w,int h){
        return motion!=null&&motion.pressed(screenX(g,x),screenY(g,y),w,h)?1:0;
    }

    static int blend(int from,int to,float amount){
        if(amount<=0)return from;
        if(amount>=1)return to;
        return net.minecraft.util.FastColor.ARGB32.lerp(amount,from,to);
    }

    public static void frame(GuiGraphics g,int x,int y,int w,int h,int accent){
        int right=x+w,bottom=y+h;
        g.renderOutline(x-2,y-2,w+4,h+4,0x172ca6de);
        g.renderOutline(x-1,y-1,w+2,h+2,0x383ea4d6);
        g.fillGradient(x,y,right,bottom,0xff0e2134,BASE);
        g.fillGradient(x+2,y+2,right-2,y+19,0xff1a364f,0xff102438);
        g.fill(x+3,y+2,right-3,y+3,0x24f4f4eb);
        g.fill(x+2,y+19,right-2,y+20,0xff38637c);
        g.fill(x+3,y+19,x+w/3,y+20,alpha(accent,132));
        g.fill(x+5,y+4,x+12,y+17,alpha(accent,28));
        g.fill(x+7,y+5,x+10,y+16,accent);
        g.renderOutline(x+1,y+1,w-2,h-2,WELL);
        g.renderOutline(x,y,w,h,0xff436681);
        for(int i=0;i<4;i++){
            int cx=(i&1)==0?x:right-1,cy=i<2?y:bottom-1;
            int a=(i&1)==0?cx:cx-3,b=i<2?cy:cy-3;
            g.fill(a,cy,a+4,cy+1,TEAL);
            g.fill(cx,b,cx+1,b+4,TEAL);
        }
    }

    /** Layered White-Orange Aerospace Glass console frame with titanium sheen, corner L-brackets & subtle scanlines. */
    public static void holoFrame(GuiGraphics g,int x,int y,int w,int h,int accent){
        if(w<12||h<24)return;
        int right=x+w,bottom=y+h;
        // Soft aerospace outer atmospheric glow
        g.renderOutline(x-2,y-2,w+4,h+4,alpha(accent,22));
        g.renderOutline(x-1,y-1,w+2,h+2,alpha(AERO_CYAN,48));
        // Layered deep aerospace slate body (#0B1420 -> #070E18)
        g.fillGradient(x,y,right,bottom,0xf40b1420,0xf8070e18);
        // Subtle horizontal scanline glass texture (ultra-low alpha 0x08)
        for(int sy=y+22;sy<bottom-2;sy+=3){
            g.fill(x+2,sy,right-2,sy+1,0x08e7f4ff);
        }
        // Header titanium bar + ceramic top highlight sheen
        g.fillGradient(x+2,y+2,right-2,y+19,0xf6152436,0xf40d1928);
        g.fill(x+2,y+2,right-2,y+3,0x34f4f4eb);
        // Signature White-Orange Aerospace dual accent strip along top rim
        int orangeW=Math.clamp(w/4,28,88);
        int cyanW=Math.clamp(w/3,36,120);
        g.fill(x+6,y+1,Math.min(right-6,x+6+orangeW),y+2,AERO_ORANGE);
        g.fill(Math.min(right-6,x+8+orangeW),y+1,Math.min(right-6,x+8+orangeW+cyanW),y+2,AERO_CYAN);
        // Header divider & state glow
        g.fill(x+2,y+19,right-2,y+20,AERO_STEEL);
        g.fill(x+3,y+19,Math.min(right-3,x+Math.max(40,w/3)),y+20,alpha(accent,168));
        // Left header twin-stripe aerospace beacon (orange + accent)
        g.fill(x+5,y+4,x+11,y+17,alpha(accent,26));
        g.fill(x+6,y+5,x+8,y+16,AERO_ORANGE);
        g.fill(x+9,y+5,x+10,y+16,accent);
        // Crisp inner rim shadow + outer steel-titanium border
        g.renderOutline(x+1,y+1,w-2,h-2,0xd8040a12);
        g.renderOutline(x,y,w,h,0xff36536e);
        // 4 precision corner L-brackets in accent with ceramic highlight vertex
        int arm=5;
        int tip=blend(accent,AERO_CERAMIC,0.35f);
        // Top-left
        g.fill(x,y,x+arm,y+1,accent);g.fill(x,y,x+1,y+arm,accent);g.fill(x,y,x+1,y+1,tip);
        // Top-right
        g.fill(right-arm,y,right,y+1,accent);g.fill(right-1,y,right,y+arm,accent);g.fill(right-1,y,right,y+1,tip);
        // Bottom-left
        g.fill(x,bottom-1,x+arm,bottom,accent);g.fill(x,bottom-arm,x+1,bottom,accent);g.fill(x,bottom-1,x+1,bottom,tip);
        // Bottom-right
        g.fill(right-arm,bottom-1,right,bottom,accent);g.fill(right-1,bottom-arm,right,bottom,accent);g.fill(right-1,bottom-1,right,bottom,tip);
    }

    /** Alias for holoFrame for consistent aerospace shell naming across screens. */
    public static void holoShell(GuiGraphics g,int x,int y,int w,int h,int accent){
        holoFrame(g,x,y,w,h,accent);
    }

    /** Precision aerospace recessed item slot well (18x18 outer bounds around 16x16 slot at x,y). */
    public static void holoSlotFrame(GuiGraphics g,int x,int y,int accent){
        int rim=accent==EDGE?AERO_STEEL:alpha(accent,168);
        g.fill(x-1,y-1,x+17,y+17,rim);
        g.fillGradient(x,y,x+16,y+16,0xff060e18,0xff0f1e30);
        // Recessed top-left shadow & subtle bottom-right ceramic gleam
        g.fill(x,y,x+16,y+1,0x7802060c);
        g.fill(x,y,x+1,y+16,0x6802060c);
        g.fill(x+1,y+15,x+16,y+16,0x24f4f4eb);
        g.fill(x+15,y+1,x+16,y+16,0x1af4f4eb);
        // Subtle corner accent micro-ticks
        int tick=accent==EDGE?0xff4d6d87:accent;
        g.fill(x-1,y-1,x+1,y,tick);g.fill(x-1,y-1,x,y+1,tick);
        g.fill(x+15,y+16,x+17,y+17,tick);g.fill(x+16,y+15,x+17,y+17,tick);
    }

    /** Animated aerospace energy/progress bar with recessed track, glossy highlight & traveling specular pulse. */
    public static void flowBar(GuiGraphics g,int x,int y,int w,int h,long value,long max,int accent,boolean active){
        if(w<3||h<3)return;
        g.fill(x,y,x+w,y+h,AERO_STEEL);
        g.fillGradient(x+1,y+1,x+w-1,y+h-1,0xff050c15,0xff0b1726);
        g.fill(x+1,y+1,x+w-1,y+2,0x5801050a);
        int innerW=w-2;
        int length=pixels(innerW,value,max);
        int end=x+1+length;
        if(length>0){
            int botCol=blend(accent,0xff051220,0.36f);
            g.fillGradient(x+1,y+1,end,y+h-1,accent,botCol);
            // Vertical glossy ceramic highlight along top edge
            g.fill(x+1,y+1,end,y+2,alpha(AERO_CERAMIC,h>=5?118:82));
            if(h>=5)g.fill(x+1,y+h-2,end,y+h-1,0x48030e1a);
            // Smooth traveling specular energy pulse sweeping left-to-right whenever active && value > 0
            if(active&&value>0){
                int pulseW=Math.clamp(innerW/5,10,24);
                int cycle=Math.max(1,length+pulseW+10);
                int pos=(int)((Util.getMillis()/22L)%cycle)-pulseW;
                int p0=Math.max(x+1,x+1+pos),p1=Math.min(end,x+1+pos+pulseW);
                if(p0<p1)g.fill(p0,y+1,p1,y+h-1,alpha(ICE,44));
                int coreW=Math.max(4,pulseW/2);
                int c0=Math.max(x+1,x+1+pos+(pulseW-coreW)/2),c1=Math.min(end,c0+coreW);
                if(c0<c1)g.fill(c0,y+1,c1,y+h-1,alpha(AERO_CERAMIC,96));
                int tip0=Math.max(x+1,c1-2),tip1=Math.min(end,c1);
                if(tip0<tip1)g.fill(tip0,y+1,tip1,y+h-1,alpha(0xffffffff,138));
                // Luminous leading edge cap while advancing
                if(length<innerW)g.fill(Math.max(x+1,end-1),y+1,end,y+h-1,alpha(AERO_CERAMIC,180));
            }
        }
        // Subtle 25% / 50% / 75% aerospace graduation ticks
        if(w>=40&&h>=4){
            for(int q=1;q<=3;q++){
                int mark=x+1+innerW*q/4;
                int tickH=q==2?h-2:Math.max(2,(h-2)/2+1);
                g.fill(mark,y+1,mark+1,y+1+tickH,mark<end?0x66041322:0x55476b88);
            }
        }
    }

    /** Vertical aerospace glass fluid tank with 25/50/75% ticks, bright top meniscus & animated rising shimmer. */
    public static void fluidGauge(GuiGraphics g,int x,int y,int w,int h,int amount,int capacity,int color,boolean active){
        if(w<4||h<6)return;
        int right=x+w,bottom=y+h;
        // Glass cylinder housing
        g.fill(x,y,right,bottom,AERO_STEEL);
        g.fillGradient(x+1,y+1,right-1,bottom-1,0xff050c15,0xff0b1828);
        // Subtle left glass specular reflection
        if(w>=6)g.fill(x+2,y+2,x+3,bottom-2,0x1af4f4eb);
        int innerH=h-2;
        int fillH=pixels(innerH,amount,capacity);
        if(fillH>0){
            int topY=bottom-1-fillH;
            int deep=blend(color,0xff06101b,0.34f);
            g.fillGradient(x+1,topY,right-1,bottom-1,color,deep);
            // Left vertical glass gleam inside liquid column
            if(w>=6)g.fill(x+2,topY+1,x+3,bottom-1,alpha(AERO_CERAMIC,52));
            // Subtle animated rising shimmer when active
            if(active&&fillH>=3){
                int span=fillH+8;
                int rise=(int)((Util.getMillis()/45L)%span);
                int sy=bottom-1-rise;
                int s0=Math.max(topY+1,sy-2),s1=Math.min(bottom-1,sy+1);
                if(s0<s1)g.fill(x+1,s0,right-1,s1,alpha(ICE,62));
                if(w>=7&&fillH>=6){
                    int rise2=(int)(((Util.getMillis()/60L)+span/2)%span);
                    int by=bottom-2-rise2;
                    if(by>topY+1&&by<bottom-2)g.fill(x+w/2,by,x+w/2+1,by+1,alpha(AERO_CERAMIC,120));
                }
            }
            // Bright top meniscus line
            g.fill(x+1,topY,right-1,topY+1,blend(color,AERO_CERAMIC,0.68f));
            if(fillH>=3)g.fill(x+1,topY+1,right-1,topY+2,alpha(color,185));
        }
        // Subtle 25% / 50% / 75% graduation ticks etched on glass
        for(int q=1;q<=3;q++){
            int ty=bottom-1-innerH*q/4;
            int tw=q==2?Math.max(3,w/3):Math.max(2,w/4);
            int tickCol=q==2?0x98e7f4ff:0x649cb6cb;
            g.fill(x+1,ty,Math.min(right-1,x+1+tw),ty+1,tickCol);
            if(w>=8)g.fill(Math.max(x+1,right-1-Math.max(1,tw-1)),ty,right-1,ty+1,0x489cb6cb);
        }
    }

    /** Pixel width required by rateBadge(g, x, y, text, accent). */
    public static int rateBadgeWidth(String text){
        return Math.max(20,Minecraft.getInstance().font.width(text)+11);
    }

    /** Sleek compact aerospace telemetry pill displaying live throughput (e.g. "120/min", "+480 FE/t"). */
    public static void rateBadge(GuiGraphics g,int x,int y,String text,int accent){
        rateBadge(g,x,y,rateBadgeWidth(text),text,accent);
    }

    /** Bounded variant of rateBadge that clamps neatly into maxW with zero text overflow. */
    public static void rateBadge(GuiGraphics g,int x,int y,int maxW,String text,int accent){
        if(maxW<12||text==null||text.isEmpty())return;
        int w=maxW;
        plate(g,x,y,w,12,alpha(accent,124));
        plate(g,x+1,y+1,w-2,10,0xee07111d);
        plate(g,x+1,y+1,w-2,10,alpha(accent,26));
        g.fill(x+1,y+2,x+3,y+10,accent);
        g.fill(x+3,y+1,x+w-3,y+2,0x2af4f4eb);
        center(g,Component.literal(text),x+4,y+2,w-6,blend(accent,ICE,0.42f));
    }

    /** Crisp 5x5 aerospace status LED indicator with gentle sinusoidal halo pulse when pulsing. */
    public static void statusLed(GuiGraphics g,int x,int y,int color,boolean pulsing){
        float pulse=pulsing?0.55f+0.45f*(float)Math.sin(Util.getMillis()*0.0052):0.35f;
        if(pulsing)g.fill(x-2,y-2,x+7,y+7,alpha(color,Math.round(26*pulse)));
        g.fill(x-1,y-1,x+6,y+6,alpha(color,Math.round((pulsing?76:30)*pulse)));
        g.fill(x,y,x+5,y+5,0xe6050b13);
        int core=pulsing?blend(color,AERO_CERAMIC,0.22f*pulse):color;
        g.fill(x+1,y+1,x+4,y+4,core);
        g.fill(x+1,y+1,x+2,y+2,alpha(AERO_CERAMIC,pulsing?Math.round(150+85*pulse):125));
    }

    /** Clean compact items/min formatter (>=100 -> integer 120/min, >=10 -> 18.5/min, <10 -> 2.4/min). */
    public static String formatPerMin(double itemsPerMin){
        if(!Double.isFinite(itemsPerMin)||itemsPerMin<=0.0)return "0/min";
        if(itemsPerMin>=100.0)return Math.round(itemsPerMin)+"/min";
        if(itemsPerMin<0.1)return "<0.1/min";
        double rounded=Math.round(itemsPerMin*10.0)/10.0;
        if(rounded>=100.0)return Math.round(rounded)+"/min";
        if(rounded==Math.rint(rounded))return (long)rounded+"/min";
        return String.format(java.util.Locale.ROOT,"%.1f/min",rounded);
    }

    /** Clean compact mB/min formatter for fluid-only production processes. */
    public static String formatFluidPerMin(double mbPerMin){
        if(!Double.isFinite(mbPerMin)||mbPerMin<=0.0)return "0 mB/min";
        if(mbPerMin>=10000.0){
            double buckets=mbPerMin/1000.0;
            return buckets>=100.0
                ?Math.round(buckets)+" B/min"
                :String.format(java.util.Locale.ROOT,"%.1f B/min",buckets);
        }
        if(mbPerMin>=10.0)return Math.round(mbPerMin)+" mB/min";
        return String.format(java.util.Locale.ROOT,"%.1f mB/min",mbPerMin);
    }

    /** Cut only the outermost pixel on each corner. */
    public static void plate(GuiGraphics g,int x,int y,int w,int h,int color){
        if(w<3||h<3)return;
        g.fill(x+1,y,x+w-1,y+h,color);
        g.fill(x,y+1,x+1,y+h-1,color);
        g.fill(x+w-1,y+1,x+w,y+h-1,color);
    }

    public static void card(GuiGraphics g,int x,int y,int w,int h,int accent){
        if(w<5||h<4)return;
        plate(g,x,y,w,h,PANEL);
        g.fillGradient(x+1,y+1,x+w-1,y+h-1,alpha(accent,15),alpha(accent,3));
        g.fill(x+2,y,x+w-2,y+1,alpha(accent,43));
        g.fill(x,y+2,x+2,y+h-2,accent);
        boolean over=motion!=null&&inside(motion.mouseX,motion.mouseY,screenX(g,x),screenY(g,y),w,h);
        float light=glow(g,x,y,w,h,over);
        if(light>0){
            g.fillGradient(x+2,y+1,x+w-1,y+h-1,alpha(BLUE,Math.round(26*light)),alpha(TEAL,Math.round(6*light)));
            g.renderOutline(x,y,w,h,alpha(blend(accent,ICE,.5f),Math.round(124*light)));
        }
    }
    public static void badge(GuiGraphics g,int x,int y,Component value,int color){
        badge(g,x,y,Minecraft.getInstance().font.width(value)+12,value,color);
    }
    public static void badge(GuiGraphics g,int x,int y,int width,Component value,int color){
        if(width<7)return;
        plate(g,x,y,width,13,alpha(color,101));
        plate(g,x+1,y+1,width-2,11,WELL);
        plate(g,x+1,y+1,width-2,11,alpha(color,31));
        center(g,value,x+3,y+2,width-6,color);
    }

    static int pixels(int width,long value,long cap){
        if(width<=0||value<=0||cap<=0)return 0;
        if(value>=cap)return width;
        // Keep exact pixel boundaries for ordinary values, without overflowing large grid totals.
        long length=value<=Long.MAX_VALUE/width?value*width/cap:(long)(width*(value/(double)cap));
        return (int)Math.clamp(length,1L,Math.max(1L,width-1L));
    }
    public static void meter(GuiGraphics g,int x,int y,int w,int h,long fill,long cap,int color){
        if(w<3||h<3)return;
        g.fill(x,y,x+w,y+h,EDGE);
        g.fill(x+1,y+1,x+w-1,y+h-1,WELL);
        int length=pixels(w-2,fill,cap);
        int end=x+1+length;
        if(length>0){
            g.fill(x+1,y+1,end,y+h-1,color);
            if(h>=5)g.fill(x+1,y+h-2,end,y+h-1,0x44031524);
            if(h>=5&&fill<cap){
                int start=x+1+(int)((Util.getMillis()/32)%(w+14))-12;
                int from=Math.max(x+1,start),to=Math.min(end,start+8);
                if(from<to)g.fill(from,y+1,to,y+h-2,0x66ffffff);
            }
        }
        if(w>=40&&h>=4)for(int i=1;i<10;i++){
            int mark=x+1+(w-2)*i/10;
            g.fill(mark,y+1,mark+1,y+(i==5?h-1:3),mark<end?0x7f061f33:0x504c7594);
        }
    }
    public static void section(GuiGraphics g,int x,int y,int w,Component title){
        if(w<8)return;
        g.fill(x,y+1,x+2,y+8,BLUE);
        fit(g,title,x+6,y,w-6,FAINT);
        int gap=x+11+Minecraft.getInstance().font.width(title);
        if(gap<x+w)g.fill(gap,y+4,x+w,y+5,EDGE);
    }
    public static void slot(GuiGraphics g,int x,int y,int edge){
        holoSlotFrame(g,x,y,edge);
    }
    public static void editFrame(GuiGraphics g,int x,int y,int w,int h,boolean focused){
        plate(g,x,y,w,h,focused?BLUE:0xff42617b);
        g.fill(x+1,y+1,x+w-1,y+h-1,WELL);
        g.fill(x+3,y+h-2,x+w-3,y+h-1,focused?0x8063b8e9:EDGE);
    }
    public static void fit(GuiGraphics g,Component value,int x,int y,int width,int color){
        label(g,value,x,y,width,color,false);
    }
    public static void center(GuiGraphics g,Component value,int x,int y,int width,int color){
        label(g,value,x,y,width,color,true);
    }
    private static void label(GuiGraphics g,Component value,int x,int y,int width,int color,boolean centered){
        if(width<=0)return;
        var font=Minecraft.getInstance().font;
        String text=value.getString();
        int pixels=font.width(text);
        float scale=Math.min(1f,width/(float)Math.max(1,pixels));
        if(scale<.65f){
            // The ellipsis and its neighbours can have different advances in each fallback font.
            int room=(int)(width/.65f)-font.width("…");
            if(room<0)return;
            text=font.plainSubstrByWidth(text,room)+"…";
            pixels=font.width(text);
            scale=Math.min(.65f,width/(float)Math.max(1,pixels));
        }
        float dx=centered?Math.max(0,(width-pixels*scale)/2f):0;
        var pose=g.pose();
        pose.pushPose();
        try{
            pose.translate(x+dx,y+font.lineHeight*(1-scale)/2f,0);
            pose.scale(scale,scale,1);
            g.drawString(font,text,0,0,color,false);
        }finally{pose.popPose();}
    }
    public static void button(GuiGraphics g,int x,int y,int w,int h,Component label,int color,boolean over,boolean enabled){
        if(w<5||h<6)return;
        int ink=enabled?color:FAINT;
        float light=glow(g,x,y,w,h,enabled&&over);
        if(!enabled)light=0;
        int dip=enabled?press(g,x,y,w,h):0;
        y+=dip;h-=dip;
        // Subtle outer hover glow halo
        if(light>0.04f){
            g.renderOutline(x-1,y-1,w+2,h+2,alpha(ink,Math.round(54*light)));
        }
        plate(g,x,y,w,h,blend(enabled?alpha(ink,142):EDGE,ICE,light*0.85f));
        g.fillGradient(x+1,y+1,x+w-1,y+h-1,blend(enabled?0xff182e44:PANEL,0xff2b5170,light),
            blend(0xff0a1523,0xff163047,light));
        // Crisp beveled top ceramic/titanium highlight
        g.fill(x+2,y+1,x+w-2,y+2,enabled?blend(0x2ef4f4eb,alpha(AERO_CYAN,122),light):0x14f4f4eb);
        // Corner accent tick (top-left aerospace notch)
        if(enabled){
            int tick=alpha(ink,178+Math.round(77*light));
            g.fill(x+1,y+1,x+4,y+2,tick);
            g.fill(x+1,y+1,x+2,y+3,tick);
            g.fill(x+2,y+h-1,x+w-2,y+h,alpha(ink,188+Math.round(67*light)));
        }
        if(light>0){
            g.fill(x+2,y+h-2,x+w-2,y+h-1,alpha(ink,Math.round(212*light)));
        }
        center(g,label,x+2,y+Math.max(1,(h-Minecraft.getInstance().font.lineHeight+dip)/2),w-4,blend(ink,ICE,light));
    }

    static void headerTab(GuiGraphics g,int x,int y,int w,int h,Component label,boolean selected,boolean over){
        float light=glow(g,x,y,w,h,over);
        int dip=press(g,x,y,w,h);
        if(light>0){
            g.fillGradient(x+11,y+1,x+w-2,y+19,alpha(BLUE,0),alpha(BLUE,Math.round(light*42)));
            g.fill(x+11,y+18,x+w-2,y+20,alpha(TEAL,Math.round(light*195)));
        }
        if(selected)g.fill(x+11,y+19,x+w-2,y+20,BLUE);
        center(g,label,x+11,y+6+dip,w-13,blend(selected?BLUE:FAINT,ICE,light));
    }
    /** Keep vanilla widget focus, narration, dispatch and keyboard activation. */
    static Button widget(int x,int y,int w,int h,Component label,Button.OnPress action,BooleanSupplier selected){
        return widget(x,y,w,h,label,action,selected,null);
    }
    static Button widget(int x,int y,int w,int h,Component label,Button.OnPress action,BooleanSupplier selected,BlockPos source){
        return new Button(Button.builder(label,action).bounds(x,y,w,h)){
            @Override protected void renderWidget(GuiGraphics canvas,int mx,int my,float dt){
                boolean on=active&&selected.getAsBoolean();
                button(canvas,getX(),getY(),getWidth(),getHeight(),getMessage(),on?BLUE:ICE,isHoveredOrFocused(),active);
                if(on)canvas.fill(getX()+2,getY()+3,getX()+4,getY()+getHeight()-3,BLUE);
            }
            @Override public void playDownSound(SoundManager sound){ControlDeck.click(source);}
        };
    }

    private Panel panel;
    ControlDeck start(GuiGraphics canvas,int left,int top,int width,int height,int x,int y){
        return start(canvas,left,top,width,height,x,y,TEAL);
    }
    ControlDeck start(GuiGraphics canvas,int left,int top,int width,int height,int x,int y,int accent){
        panel=enter(canvas,x,y);
        g=canvas;buttons.clear();hover=null;mouseX=x-left;mouseY=y-top;
        try {
            g.pose().translate(left,top,0);
            frame(g,0,0,width,height,accent);
            return this;
        }catch(RuntimeException|Error ex){close();throw ex;}
    }
    @Override public void close(){
        var current=panel;panel=null;g=null;
        if(current!=null)current.close();
    }
    void finish(){close();}
    void text(Component c,int x,int y,int width,int color){
        fit(g,c,x,y,width,color);
        if(inside(mouseX,mouseY,x,y,width,10)&&Minecraft.getInstance().font.width(c)>width)hover=c;
    }
    void bar(int x,int y,int width,int fill,int cap,int color){
        if(width<=0)return;
        g.fill(x,y,x+width,y+3,EDGE);
        int length=pixels(width,fill,cap);
        if(length>0)g.fill(x,y,x+length,y+3,color);
    }
    void line(int x,int y,int width){g.fill(x,y,x+width,y+1,EDGE);}
    void key(int id,int x,int y,int w,Component label,int color){key(id,x,y,w,14,label,color,null);}
    void region(int id,int x,int y,int w,int h){buttons.add(new Key(id,x,y,w,h));}
    void key(int id,int x,int y,int w,int h,Component label,int color,Component help){
        region(id,x,y,w,h);
        boolean over=inside(mouseX,mouseY,x,y,w,h);
        button(g,x,y,w,h,label,color,over,true);
        if(over&&(help!=null||Minecraft.getInstance().font.width(label)>w-4))hover=help!=null?help:label;
    }
    int hit(double x,double y){
        for(var button:buttons)if(button.hits(x,y))return button.id;
        return -1;
    }
}
