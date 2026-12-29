package plan.sencly;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/**
 * Sub-pixel plot marks. Two transparent edges cover roughly one physical pixel
 * each. All paths share the ordinary GUI batch, scissor and projection. No shader
 * swaps or private framebuffers. Construct inside the plot's current pose.
 */
public final class ConsoleInk {
    private static final double TAU=Math.PI*2;
    private final GuiGraphics graphics;
    private final Matrix4f pose;
    private final double feather;
    private final int left,top,right,bottom;

    public ConsoleInk(GuiGraphics graphics){
        this(graphics,Integer.MIN_VALUE,Integer.MIN_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE);
    }
    public ConsoleInk(GuiGraphics graphics,int left,int top,int right,int bottom){
        this.left=left;this.top=top;this.right=right;this.bottom=bottom;
        this.graphics=graphics;
        pose=graphics.pose().last().pose();
        feather=.85/Math.max(1,Minecraft.getInstance().getWindow().getGuiScale());
    }

    // The scissor is still authoritative. Avoid building thousands of invisible dots at 3x zoom.
    private boolean visible(double x,double y,double r){
        return x+r>=left&&x-r<=right&&y+r>=top&&y-r<=bottom;
    }
    private VertexConsumer pen(){return graphics.bufferSource().getBuffer(RenderType.gui());}
    private void vertex(VertexConsumer v,double x,double y,int color){
        v.addVertex(pose,(float)x,(float)y,0).setColor(color);
    }
    private static int faint(int color,double factor){
        return color&0xffffff|(int)Math.round((color>>>24)*factor)<<24;
    }

    private void band(VertexConsumer v,double x,double y,double inner,double outer,int a,int b,int steps){
        if(outer<=inner)return;
        double stride=TAU/steps,c=Math.cos(stride),s=Math.sin(stride);
        double dx=1,dy=0;
        for(int i=0;i<steps;i++){
            double nx=dx*c-dy*s,ny=dx*s+dy*c;
            vertex(v,x+dx*inner,y+dy*inner,a);
            vertex(v,x+nx*inner,y+ny*inner,a);
            vertex(v,x+nx*outer,y+ny*outer,b);
            vertex(v,x+dx*outer,y+dy*outer,b);
            dx=nx;dy=ny;
        }
    }
    public void disc(double x,double y,double radius,int color){
        if(radius<=0||(color>>>24)==0||!visible(x,y,radius+feather))return;
        var v=pen();
        int n=(int)Math.clamp(Math.ceil(radius*3),9,80);
        double solid=Math.max(0,radius-feather*.55);
        band(v,x,y,0,solid,color,color,n);
        band(v,x,y,solid,radius+feather*.55,color,color&0xffffff,n);
    }
    public void halo(double x,double y,double radius,int color){
        if(radius<=0||(color>>>24)==0||!visible(x,y,radius+feather))return;
        var v=pen();
        int a=faint(color,.46),b=faint(color,.12);
        band(v,x,y,0,radius*.25,color,a,24);
        band(v,x,y,radius*.25,radius*.58,a,b,24);
        band(v,x,y,radius*.58,radius,b,color&0xffffff,24);
    }
    public void ring(double x,double y,double radius,double thickness,int color){
        if(radius<=0||thickness<=0||(color>>>24)==0)return;
        var v=pen();
        double half=Math.max(0,(thickness-feather)*.5);
        int n=(int)Math.clamp(Math.ceil(6*Math.sqrt(radius)),18,160);
        int edge=color&0xffffff;
        if(thickness<feather)color=faint(color,thickness/feather);
        band(v,x,y,Math.max(0,radius-half-feather),Math.max(0,radius-half),edge,color,n);
        band(v,x,y,Math.max(0,radius-half),radius+half,color,color,n);
        band(v,x,y,radius+half,radius+half+feather,color,edge,n);
    }
    public void dots(double x,double y,double radius,double spacing,double size,int color){
        if(radius<=0||size<=0||spacing<=0||(color>>>24)==0)return;
        int count=(int)Math.clamp(Math.round(TAU*radius/spacing),6L,1024L);
        double c=Math.cos(TAU/count),s=Math.sin(TAU/count);
        double dx=radius,dy=0;
        var v=pen();
        for(int i=0;i<count;i++){
            if(visible(x+dx,y+dy,size+feather))band(v,x+dx,y+dy,0,size+.42*feather,color,color&0xffffff,6);
            double nx=dx*c-dy*s;
            dy=dx*s+dy*c;dx=nx;
        }
    }
    public void line(double x1,double y1,double x2,double y2,double thickness,int color){
        double pad=thickness+feather;
        if(Math.max(x1,x2)+pad<left||Math.min(x1,x2)-pad>right||
            Math.max(y1,y2)+pad<top||Math.min(y1,y2)-pad>bottom)return;
        double length=Math.hypot(x2-x1,y2-y1);
        if(length<.001||thickness<=0||(color>>>24)==0)return;
        var v=pen();
        double dx=(y1-y2)/length,dy=(x2-x1)/length;
        double h=Math.max(0,(thickness-feather)*.5);
        int edge=color&0xffffff;
        if(thickness<feather)color=faint(color,thickness/feather);
        for(int i=0;i<3;i++){
            if(i==1&&h==0)continue;
            double a=i==0?-h-feather:i==1?-h:h, b=i==0?-h:i==1?h:h+feather;
            int ca=i==0?edge:color,cb=i==2?edge:color;
            vertex(v,x1+a*dx,y1+a*dy,ca);
            vertex(v,x1+b*dx,y1+b*dy,cb);
            vertex(v,x2+b*dx,y2+b*dy,cb);
            vertex(v,x2+a*dx,y2+a*dy,ca);
        }
    }
}
