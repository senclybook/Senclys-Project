package plan.sencly.stellaris;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import plan.sencly.ConsoleInk;
import plan.sencly.ControlDeck;
import plan.sencly.SectorAtlas;
import plan.sencly.stellaris.ChartViewport.Body;
import static plan.sencly.ControlDeck.*;
import static plan.sencly.stellaris.ChartViewport.*;

/** Draw and pick the same projected positions, including the optional collector orbit. */
final class ChartPlot {
    private static final int[] LX={ 1,-1, 1,-1, 0, 0, 1,-1}, LY={-1,-1, 1, 1,-1, 1, 0, 0};
    private final SectorAtlas atlas;
    private final SectorAtlas.Planet from;
    private final SectorAtlas.Star star;
    private final SectorAtlas.GasGiant giant;
    private final ChartViewport camera;
    private final List<Body> bodies;
    private final int[] labelX,labelY;
    private final Component[] marks;
    private double lastX=Double.NaN,lastY,lastScale;

    ChartPlot(SectorAtlas atlas,SectorAtlas.Planet from,ChartViewport camera){
        this.atlas=atlas;this.from=from;this.camera=camera;bodies=camera.bodies;
        star=atlas.stars().get(camera.system);giant=atlas.gasGiant(camera.system).orElse(null);
        labelX=new int[bodies.size()];labelY=new int[bodies.size()];
        marks=bodies.stream().map(b->Component.literal(b.mark())).toArray(Component[]::new);
    }

    private void labels(){
        double x=camera.cx(),y=camera.cy(),k=camera.scale();
        if(lastX==x&&lastY==y&&lastScale==k)return;
        lastX=x;lastY=y;lastScale=k;
        var field=camera.field;
        for(int i=0;i<bodies.size();i++){
            var body=bodies.get(i);
            double px=camera.x(body),py=camera.y(body);
            labelX[i]=-100;
            if(!field.contains(px,py))continue;
            // Short, clickable callouts keep almost coincident giant/planet centers addressable.
            int radius=body.id()==GAS?12:9;
            for(int j=0;j<16;j++){
                int d=radius+(j<8?0:7);
                int ax=(int)Math.round(px)+LX[j%8]*d,ay=(int)Math.round(py)+LY[j%8]*d;
                if(!field.contains(ax-5,ay-6)||!field.contains(ax+5,ay+6)||Math.hypot(ax-x,ay-y)<15)continue;
                boolean clear=true;
                for(var b:bodies){
                    if(Math.hypot(ax-camera.x(b),ay-camera.y(b))<(b.id()==GAS?12:10)){clear=false;break;}
                }
                for(int l=0;l<i&&clear;l++)if(Math.abs(ax-labelX[l])<11&&Math.abs(ay-labelY[l])<12)clear=false;
                if(clear){labelX[i]=ax;labelY[i]=ay;break;}
            }
        }
    }
    int occlusion(int x,int y,int right,int bottom){
        // Prefer open sky over covering the locked inspector or another selectable marker.
        int cost=Math.max(0,right-camera.field.right()-4);
        if(inside(camera.cx(),camera.cy(),x-8,y-8,right-x+16,bottom-y+16))cost+=160;
        for(var b:bodies)if(inside(camera.x(b),camera.y(b),x-7,y-7,right-x+14,bottom-y+14))cost+=95;
        return cost;
    }
    int pick(double mx,double my){
        if(!camera.field.contains(mx,my))return EMPTY;
        labels();
        int id=EMPTY;
        double best=Double.POSITIVE_INFINITY;
        for(int i=0;i<bodies.size();i++){
            var b=bodies.get(i);
            if(Math.abs(mx-labelX[i])<=5&&Math.abs(my-labelY[i])<=6)return b.id();
            double dist=Math.hypot(mx-camera.x(b),my-camera.y(b));
            if(dist<(b.id()==GAS?9:7)&&dist<best){id=b.id();best=dist;}
        }
        return id;
    }
    void render(GuiGraphics g,int selected,int hover,long now){
        labels();
        var f=camera.field;
        var m=g.pose().last().pose();
        int x=Math.round(m.m30()+f.x()),y=Math.round(m.m31()+f.y());
        g.enableScissor(x,y,x+f.w(),y+f.h());
        try{
            double cx=camera.cx(),cy=camera.cy(),k=camera.scale();
            double pulse=.5+.5*Math.sin(now*.0029);
            g.fillGradient(f.x(),f.y(),f.right(),f.bottom(),0xff06111f,0xff0a1e2c);
            grid(g,cx,cy,k);
            var ink=new ConsoleInk(g,f.x(),f.y(),f.right(),f.bottom());
            Body target=null;
            for(var body:bodies){
                double r=body.orbit()*k;
                if(body.id()==selected)target=body;
                boolean active=body.id()==selected,over=body.id()==hover;
                int color=over?0xffe9fffc:active?0xff5ae8d4:body.id()==GAS?0xffba976d:0xff789cbd;
                if(active||over)ink.ring(cx,cy,r,over?1.12:.7,over?0x8d8cfff2:0x555ae8d4);
                ink.dots(cx,cy,r,over?2.65:3.1,over?.91:active?.85:.73,color);
            }
            if(target!=null&&target.id()!=from.slot())route(ink,target,now);
            sun(ink,cx,cy,pulse);
            for(var body:bodies)if(body.id()!=hover&&body.id()!=selected)marker(ink,body,false,false,pulse);
            if(target!=null&&selected!=hover)marker(ink,target,true,false,pulse);
            for(var b:bodies)if(b.id()==hover)marker(ink,b,b.id()==selected,true,pulse);
            for(int i=0;i<bodies.size();i++){
                if(labelX[i]<0)continue;
                int px=labelX[i],py=labelY[i],id=bodies.get(i).id();
                int tint=id==hover?ICE:id==from.slot()?AMBER:id==selected?TEAL:FAINT;
                ControlDeck.plate(g,px-5,py-5,10,11,0xcd071525);
                ControlDeck.center(g,marks[i],px-4,py-4,8,tint);
            }
        }finally{g.disableScissor();}
        g.renderOutline(f.x(),f.y(),f.w(),f.h(),EDGE);
        for(int side:new int[]{-1,1}){
            int mid=f.midX(),edge=side<0?f.y():f.bottom()-1;
            g.fill(mid-3,edge,mid+4,edge+1,BLUE);
            mid=f.midY();edge=side<0?f.x():f.right()-1;
            g.fill(edge,mid-3,edge+1,mid+4,BLUE);
        }
    }

    private void grid(GuiGraphics g,double cx,double cy,double scale){
        var f=camera.field;
        double step=1000*scale;
        while(step<18)step*=2;
        while(step>39)step/=2;
        for(double x=cx+Math.ceil((f.x()-cx)/step)*step;x<f.right();x+=step){
            int col=(int)Math.round(x);
            g.fill(col,f.y(),col+1,f.bottom(),Math.abs(x-cx)<.01?0x442d6688:0x28306481);
        }
        for(double y=cy+Math.ceil((f.y()-cy)/step)*step;y<f.bottom();y+=step){
            int row=(int)Math.round(y);
            g.fill(f.x(),row,f.right(),row+1,Math.abs(y-cy)<.01?0x442d6688:0x28306481);
        }
    }

    private void route(ConsoleInk ink,Body target,long now){
        double bx=camera.x(target),by=camera.y(target);
        double ax=camera.cx()+(from.x()-star.x())*camera.scale();
        double ay=camera.cy()+(from.z()-star.z())*camera.scale();
        double dx=bx-ax,dy=by-ay,length=Math.hypot(dx,dy);
        if(length<6)return;
        dx/=length;dy/=length;
        // A remote origin is off-chart. Start the visible leg along its true bearing.
        if(from.system()!=camera.system){
            length=Math.min(length,Math.hypot(camera.field.w(),camera.field.h())+camera.scale()*target.orbit()*2);
            ax=bx-length*dx;ay=by-length*dy;
        }
        for(double i=0;i<length;i+=6.5){
            double end=Math.min(i+3.65,length);
            ink.line(ax+i*dx,ay+i*dy,ax+end*dx,ay+end*dy,1.0,0xc465eddf);
        }
        double pitch=Math.min(length,46);
        for(double i=now*.039%pitch;i<length;i+=pitch){
            double x=ax+i*dx,y=ay+i*dy;
            double tail=Math.min(i,5);
            ink.line(x-tail*dx,y-tail*dy,x,y,1.45,0xb04ef9f0);
            ink.halo(x,y,4,0xbf39e9ec);ink.disc(x,y,1.12,0xffeffff9);
        }
    }

    private void sun(ConsoleInk ink,double x,double y,double pulse){
        int corona=star.corona()&0xffffff;
        ink.halo(x,y,16+pulse*3,corona|((int)(120+pulse*52)<<24));
        if(star.starClass()==SectorAtlas.StarClass.BLACK_HOLE){
            ink.ring(x,y,6.1,.85,0xffffa040);
            ink.disc(x,y,5.35,0xff030207);
            ink.ring(x,y,4.9,.75,0xffffeebd);
            ink.line(x-10,y+2.6,x+10,y-2.6,1.8,0xc1ff9629);
            ink.line(x-8,y+2,x+8,y-2,.65,0xffffebad);
        }else{
            ink.disc(x,y,5.6,0xff000000|star.color());
            ink.halo(x-1,y-1,5.6,0xedfffce3);
            if(star.starClass()==SectorAtlas.StarClass.NEUTRON_STAR)
                ink.line(x-4,y-12,x+4,y+12,.86,0xbde6feff);
        }
    }

    private void marker(ConsoleInk ink,Body b,boolean selected,boolean hover,double pulse){
        double x=camera.x(b),y=camera.y(b);
        boolean gas=b.id()==GAS;
        double r=gas?5.25:4;
        int edge=hover?ICE:selected?TEAL:AMBER;
        if(hover||selected||b.id()==from.slot()){
            ink.halo(x,y,r+6+pulse,edge&0xffffff|0x78000000);
            ink.ring(x,y,r+2.5,hover?1.1:.85,edge);
        }
        if(gas){
            var kind=giant.kind();
            ink.disc(x,y,r,kind.core|0xff000000);
            ink.line(x-4,y-1,x+3.5,y-3,1.7,0xff000000|kind.band);
            ink.line(x-3,y+3,x+4,y+1,.9,0xd8000000|kind.band);
            ink.line(x-9,y+2.5,x+9,y-2.5,1.3,0xff000000|kind.ring);
        }else{
            var climate=atlas.slot(b.id()).landscape();
            ink.disc(x,y,r,climate.ground|0xff000000);
            ink.disc(x-.9,y-.9,2.65,climate.sky|0xff000000);
            ink.ring(x,y,r,.68,0xbde0f5ff);
            ink.disc(x-1.45,y-1.6,1.18,0xbdeaffff);
        }
    }
}
