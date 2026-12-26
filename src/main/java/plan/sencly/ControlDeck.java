package plan.sencly;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.fluids.FluidStack;
import plan.sencly.multiblock.AssemblyView;

/** Small shared control strip used by the station and handheld terminal. Coordinates are design pixels. */
final class ControlDeck{
    static final int ICE=0xffe0eff6,BLUE=0xff7dd4fb,TEAL=0xff6ee1bb,AMBER=0xffffbe69,
        ROSE=0xffff8c72,FAINT=0xff92abbe,VIOLET=0xffc5b1ff,BASE=0xff0b1927,EDGE=0xff294457;
    private record Key(int id,int x,int y,int w,int h){
        boolean hits(double a,double b){return a>=x&&b>=y&&a<x+w&&b<y+h;}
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
    void start(GuiGraphics canvas,int left,int top,int width,int height,int x,int y){
        g=canvas;buttons.clear();hover=null;mouseX=x-left;mouseY=y-top;
        g.pose().pushPose();g.pose().translate(left,top,0);
        g.fill(0,0,width,height,BASE);g.fillGradient(1,1,width-1,19,0xff1a3547,0xff102333);
        g.renderOutline(0,0,width,height,0xff486374);
        g.fill(6,6,9,14,TEAL);
    }
    void finish(){g.pose().popPose();}
    void text(Component c,int x,int y,int width,int color){
        AssemblyView.text(g,c,x,y,width,color);
        if(mouseX>=x&&mouseX<x+width&&mouseY>=y&&mouseY<y+10&&Minecraft.getInstance().font.width(c)>width)hover=c;
    }
    void bar(int x,int y,int width,int fill,int cap,int color){
        g.fill(x,y,x+width,y+3,EDGE);
        g.fill(x,y,x+(int)Math.clamp((long)width*fill/Math.max(1,cap),0,width),y+3,color);
    }
    void line(int x,int y,int width){g.fill(x,y,x+width,y+1,EDGE);}
    void key(int id,int x,int y,int w,Component label,int color){key(id,x,y,w,14,label,color,null);}
    void key(int id,int x,int y,int w,int h,Component label,int color,Component help){
        var button=new Key(id,x,y,w,h);buttons.add(button);
        boolean over=button.hits(mouseX,mouseY);
        g.fill(x,y,x+w,y+h,over?0xff345b6f:0xff193345);
        g.fill(x,y+h-1,x+w,y+h,color);
        text(label,x+3,y+(h-8)/2,w-6,over?ICE:color);
        if(over&&help!=null)hover=help;
    }
    int hit(double x,double y){
        for(var button:buttons)if(button.hits(x,y))return button.id;
        return -1;
    }
}
