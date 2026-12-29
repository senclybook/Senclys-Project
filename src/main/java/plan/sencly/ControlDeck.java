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
        g.fillGradient(x+2,y+2,right-2,y+19,0xff1c3d58,0xff112a41);
        g.fill(x+2,y+19,right-2,y+20,0xff38637c);
        g.fill(x+3,y+19,x+w/3,y+20,alpha(accent,118));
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
        g.fill(x-1,y-1,x+17,y+17,edge);
        g.fillGradient(x,y,x+16,y+16,WELL,0xff112639);
        g.fill(x+1,y+15,x+15,y+16,alpha(edge,94));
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
        plate(g,x,y,w,h,blend(enabled?alpha(ink,134):EDGE,ICE,light));
        g.fillGradient(x+1,y+1,x+w-1,y+h-1,blend(enabled?RAISED:PANEL,0xff315977,light),
            blend(BASE,RAISED,light));
        if(enabled)g.fill(x+2,y+h-1,x+w-2,y+h,alpha(ink,185+Math.round(70*light)));
        if(light>0){
            g.fill(x+2,y+h-2,x+w-2,y+h-1,alpha(ink,Math.round(204*light)));
            g.fill(x+2,y+1,x+w-2,y+2,alpha(TEAL,Math.round(46*light)));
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
