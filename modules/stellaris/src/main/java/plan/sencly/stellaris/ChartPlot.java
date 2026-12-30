package plan.sencly.stellaris;

import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import plan.sencly.ConsoleInk;
import plan.sencly.ControlDeck;
import plan.sencly.SectorAtlas;
import plan.sencly.TeamTechScreen;
import plan.sencly.stellaris.ChartViewport.Body;
import plan.sencly.stellaris.ChartViewport.Trip;
import static plan.sencly.ControlDeck.*;
import static plan.sencly.stellaris.ChartViewport.*;

/** Draw and pick the same projected positions in a holographic galactic star-map viewport. */
final class ChartPlot {
    private static final int[] LX={ 1,-1, 1,-1, 0, 0, 1,-1}, LY={-1,-1, 1, 1,-1, 1, 0, 0};
    private static final int STAR_COUNT=72;
    private static final int AERO_CYAN=TeamTechScreen.AERO_CYAN;
    private static final int AERO_ORANGE=TeamTechScreen.AERO_ORANGE;
    private static final int AERO_STEEL=TeamTechScreen.AERO_STEEL;

    private final SectorAtlas atlas;
    private final SectorAtlas.Planet from;
    private final SectorAtlas.Star star;
    private final SectorAtlas.GasGiant giant;
    private final ChartViewport camera;
    private final List<Body> bodies;
    private final int[] labelX,labelY;
    private final Component[] marks;
    private final float[] bgStarX=new float[STAR_COUNT], bgStarY=new float[STAR_COUNT], bgPhase=new float[STAR_COUNT];
    private final int[] bgColor=new int[STAR_COUNT];
    private final boolean[] bgBig=new boolean[STAR_COUNT];
    private double lastX=Double.NaN,lastY,lastScale;

    ChartPlot(SectorAtlas atlas,SectorAtlas.Planet from,ChartViewport camera){
        this.atlas=atlas;this.from=from;this.camera=camera;bodies=camera.bodies;
        star=atlas.stars().get(camera.system);giant=atlas.gasGiant(camera.system).orElse(null);
        labelX=new int[bodies.size()];labelY=new int[bodies.size()];
        marks=bodies.stream().map(b->Component.literal(b.mark())).toArray(Component[]::new);
        var rng=new Random(atlas.seed()^0x517CC1B727220A95L^(camera.system*0x9E3779B97F4A7C15L));
        int[] starPalette={0xFFE7F4FF,0xFFB6E8FF,0xFF8AD8FF,0xFFFFDFAA,0xFFD0C4FF};
        for(int i=0;i<STAR_COUNT;i++){
            bgStarX[i]=rng.nextFloat();
            bgStarY[i]=rng.nextFloat();
            bgPhase[i]=rng.nextFloat()*6.28318f;
            bgColor[i]=starPalette[rng.nextInt(starPalette.length)]&0xFFFFFF;
            bgBig[i]=rng.nextInt(7)==0;
        }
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
            int radius=body.id()==GAS?14:11;
            for(int j=0;j<16;j++){
                int d=radius+(j<8?0:7);
                int ax=(int)Math.round(px)+LX[j%8]*d,ay=(int)Math.round(py)+LY[j%8]*d;
                if(!field.contains(ax-6,ay-6)||!field.contains(ax+6,ay+6)||Math.hypot(ax-x,ay-y)<16)continue;
                boolean clear=true;
                for(var b:bodies){
                    if(Math.hypot(ax-camera.x(b),ay-camera.y(b))<(b.id()==GAS?13:10)){clear=false;break;}
                }
                for(int l=0;l<i&&clear;l++)if(Math.abs(ax-labelX[l])<12&&Math.abs(ay-labelY[l])<12)clear=false;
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
            if(Math.abs(mx-labelX[i])<=6&&Math.abs(my-labelY[i])<=6)return b.id();
            double dist=Math.hypot(mx-camera.x(b),my-camera.y(b));
            if(dist<(b.id()==GAS?10:8)&&dist<best){id=b.id();best=dist;}
        }
        return id;
    }

    void render(GuiGraphics g,int selected,int hover,long now){
        labels();
        var f=camera.field;
        var m=g.pose().last().pose();
        int sx=Math.round(m.m30()+f.x()),sy=Math.round(m.m31()+f.y());
        g.enableScissor(sx,sy,sx+f.w(),sy+f.h());
        try{
            double cx=camera.cx(),cy=camera.cy(),k=camera.scale();
            double pulse=.5+.5*Math.sin(now*.0028);
            // Deep-space holographic viewport slate
            g.fillGradient(f.x(),f.y(),f.right(),f.bottom(),0xEA050D1A,0xF2081625);
            var ink=new ConsoleInk(g,f.x(),f.y(),f.right(),f.bottom());
            // Subtle stellar nebula bloom centered on the star
            int nebCol=star.corona()&0xFFFFFF;
            ink.halo(cx,cy,Math.max(f.w(),f.h())*.52,nebCol|0x1A000000);
            starfield(g,cx,cy,now);
            gridAndRadar(g,ink,cx,cy,k,now);

            Body target=null;
            for(var body:bodies){
                double r=body.orbit()*k;
                if(body.id()==selected)target=body;
                boolean active=body.id()==selected,over=body.id()==hover;
                boolean gas=body.id()==GAS;
                int baseRing=over?0xA8C6FFFF:active?0x883CE6F2:gas?0x48D6A266:0x34648EB2;
                int dotCol=over?0xFFE9FFFC:active?0xFF63F2FF:gas?0xFFD2A46D:0xFF7CA5C7;
                if(active||over){
                    ink.ring(cx,cy,r,over?2.2:1.5,over?0x3896FFFF:0x283CE6F2);
                }
                ink.ring(cx,cy,r,over?1.05:active?.82:.55,baseRing);
                ink.dots(cx,cy,r,over?2.7:active?3.2:4.1,over?.92:active?.82:.65,dotCol);
            }

            if(target!=null&&target.id()!=from.slot())route(g,ink,target,now);
            sun(ink,cx,cy,pulse,now);

            for(var body:bodies)if(body.id()!=hover&&body.id()!=selected)marker(ink,body,false,false,pulse,now);
            if(target!=null&&selected!=hover)marker(ink,target,true,false,pulse,now);
            for(var b:bodies)if(b.id()==hover)marker(ink,b,b.id()==selected,true,pulse,now);

            for(int i=0;i<bodies.size();i++){
                if(labelX[i]<0)continue;
                int px=labelX[i],py=labelY[i],id=bodies.get(i).id();
                boolean isSel=id==selected,isHov=id==hover,isOrig=id==from.slot();
                int tint=isHov?ICE:isOrig?AERO_ORANGE:isSel?AERO_CYAN:FAINT;
                int bg=isSel||isHov?0xE40A1E33:0xC8071423;
                ControlDeck.plate(g,px-5,py-5,11,11,bg);
                if(isSel||isHov||isOrig){
                    g.renderOutline(px-5,py-5,11,11,(tint&0xFFFFFF)|0xB8000000);
                }
                ControlDeck.center(g,marks[i],px-4,py-4,9,tint);
            }

            // Ultra-subtle optical scanline sweep across the map viewport
            int scanY=f.y()+(int)((now/26L)%(f.h()+36))-18;
            g.fillGradient(f.x(),scanY-10,f.right(),scanY,0x003CE6F2,0x143CE6F2);
            g.fill(f.x(),scanY,f.right(),scanY+1,0x223CE6F2);
        }finally{g.disableScissor();}

        // Outer holographic viewport frame with cyan/orange aerospace corner brackets & compass notches
        g.renderOutline(f.x(),f.y(),f.w(),f.h(),0xB02B4D68);
        int cLen=10;
        g.fill(f.x(),f.y(),f.x()+cLen,f.y()+1,AERO_CYAN);
        g.fill(f.x(),f.y(),f.x()+1,f.y()+cLen,AERO_CYAN);
        g.fill(f.right()-cLen,f.y(),f.right(),f.y()+1,AERO_ORANGE);
        g.fill(f.right()-1,f.y(),f.right(),f.y()+cLen,AERO_ORANGE);
        g.fill(f.x(),f.bottom()-1,f.x()+cLen,f.bottom(),AERO_ORANGE);
        g.fill(f.x(),f.bottom()-cLen,f.x()+1,f.bottom(),AERO_ORANGE);
        g.fill(f.right()-cLen,f.bottom()-1,f.right(),f.bottom(),AERO_CYAN);
        g.fill(f.right()-1,f.bottom()-cLen,f.right(),f.bottom(),AERO_CYAN);
        for(int side:new int[]{-1,1}){
            int mid=f.midX(),edge=side<0?f.y():f.bottom()-1;
            g.fill(mid-4,edge,mid+5,edge+1,AERO_CYAN);
            mid=f.midY();edge=side<0?f.x():f.right()-1;
            g.fill(edge,mid-4,edge+1,mid+5,AERO_CYAN);
        }
    }

    private void starfield(GuiGraphics g,double cx,double cy,long now){
        var f=camera.field;
        double shiftX=(cx-f.midX())*0.16,shiftY=(cy-f.midY())*0.16;
        for(int i=0;i<STAR_COUNT;i++){
            double ux=((bgStarX[i]*f.w()+shiftX)%f.w()+f.w())%f.w();
            double uy=((bgStarY[i]*f.h()+shiftY)%f.h()+f.h())%f.h();
            int px=f.x()+(int)ux,py=f.y()+(int)uy;
            double tw=0.45+0.55*Math.sin(now*0.0019+bgPhase[i]);
            int alpha=(int)Math.round((bgBig[i]?135:88)*tw);
            int col=bgColor[i]|(alpha<<24);
            g.fill(px,py,px+1,py+1,col);
            if(bgBig[i]){
                int faint=bgColor[i]|((alpha/3)<<24);
                g.fill(px-1,py,px+2,py+1,faint);
                g.fill(px,py-1,px+1,py+2,faint);
            }
        }
    }

    private void gridAndRadar(GuiGraphics g,ConsoleInk ink,double cx,double cy,double scale,long now){
        var f=camera.field;
        // Faint Cartesian grid
        double step=1200*scale;
        while(step<22)step*=2;
        while(step>48)step/=2;
        for(double x=cx+Math.ceil((f.x()-cx)/step)*step;x<f.right();x+=step){
            int col=(int)Math.round(x);
            boolean axis=Math.abs(x-cx)<.5;
            g.fill(col,f.y(),col+1,f.bottom(),axis?0x2C3CE6F2:0x142A5B79);
        }
        for(double y=cy+Math.ceil((f.y()-cy)/step)*step;y<f.bottom();y+=step){
            int row=(int)Math.round(y);
            boolean axis=Math.abs(y-cy)<.5;
            g.fill(f.x(),row,f.right(),row+1,axis?0x2C3CE6F2:0x142A5B79);
        }

        // Concentric holographic radar range rings
        double maxR=Math.hypot(f.w(),f.h())*.72;
        double ringStep=2500*scale;
        while(ringStep<26)ringStep*=2;
        while(ringStep>64)ringStep/=2;
        double outerRadar=0;
        for(double r=ringStep;r<maxR;r+=ringStep){
            ink.ring(cx,cy,r,0.55,0x1C3CE6F2);
            outerRadar=r;
        }

        // 8-spoke polar azimuth ticks around outer radar ring
        double spokeR=Math.min(outerRadar>0?outerRadar:Math.min(f.w(),f.h())*.44,Math.min(f.w(),f.h())*.47);
        if(spokeR>24){
            for(int i=0;i<8;i++){
                double ang=i*(Math.PI/4.0);
                double dx=Math.cos(ang),dy=Math.sin(ang);
                boolean cardinal=(i&1)==0;
                ink.line(cx+dx*18,cy+dy*18,cx+dx*spokeR,cy+dy*spokeR,cardinal?.55:.4,cardinal?0x1B3CE6F2:0x103CE6F2);
                double tickIn=spokeR-(cardinal?5:3),tickOut=spokeR+2;
                ink.line(cx+dx*tickIn,cy+dy*tickIn,cx+dx*tickOut,cy+dy*tickOut,cardinal?.85:.6,cardinal?0x483CE6F2:0x2A3CE6F2);
            }
            // Subtle rotating radar sweep ray
            double sweepAng=(now*0.00042)%(Math.PI*2);
            for(int t=0;t<4;t++){
                double a=sweepAng-t*0.065;
                int alpha=(28-t*6);
                ink.line(cx+Math.cos(a)*10,cy+Math.sin(a)*10,cx+Math.cos(a)*spokeR,cy+Math.sin(a)*spokeR,
                    t==0?.9:.6,(AERO_CYAN&0xFFFFFF)|(alpha<<24));
            }
        }
    }

    private void route(GuiGraphics g,ConsoleInk ink,Body target,long now){
        double bx=camera.x(target),by=camera.y(target);
        double ax=camera.cx()+(from.x()-star.x())*camera.scale();
        double ay=camera.cy()+(from.z()-star.z())*camera.scale();
        double dx=bx-ax,dy=by-ay,length=Math.hypot(dx,dy);
        if(length<6)return;
        double ux=dx/length,uy=dy/length;
        boolean warp=from.system()!=camera.system;
        // A remote origin is off-chart. Start the visible leg along its true bearing.
        if(warp){
            length=Math.min(length,Math.hypot(camera.field.w(),camera.field.h())+camera.scale()*target.orbit()*2);
            ax=bx-length*ux;ay=by-length*uy;
        }

        // Quadratic Bezier control point curving gracefully away from the central star
        double midX=(ax+bx)*.5,midY=(ay+by)*.5;
        double nx=-uy,ny=ux;
        double toMidX=midX-camera.cx(),toMidY=midY-camera.cy();
        if(toMidX*nx+toMidY*ny<0){nx=-nx;ny=-ny;}
        double curve=warp?Math.clamp(length*.08,8,24):Math.clamp(length*.17,12,48);
        double cpx=midX+nx*curve,cpy=midY+ny*curve;

        int glowCol=warp?0x3A8E7BFF:0x343CE6F2;
        int mainCol=warp?0xD49EA8FF:0xD83CE6F2;
        int chevCol=warp?0xFFC6D0FF:0xFF7CFFFF;

        // Draw curved glowing holographic arc with crisp segmented dashes
        int segs=(int)Math.clamp(length/5.5,14,72);
        double px=ax,py=ay;
        for(int i=1;i<=segs;i++){
            double t=i/(double)segs;
            double qx=quad(ax,cpx,bx,t),qy=quad(ay,cpy,by,t);
            ink.line(px,py,qx,qy,3.0,glowCol);
            if((i&1)==1||warp){
                ink.line(px,py,qx,qy,1.05,mainCol);
            }
            px=qx;py=qy;
        }

        // Traveling plasma-cyan telemetry chevrons & glowing pulses moving from origin -> destination
        int pulses=Math.clamp((int)(length/52),2,5);
        double speed=warp?0.00055:0.00042;
        double basePhase=(now*speed)%1.0;
        for(int p=0;p<pulses;p++){
            double t=(basePhase+p/(double)pulses)%1.0;
            if(t<0.04||t>0.96)continue;
            double hx=quad(ax,cpx,bx,t),hy=quad(ay,cpy,by,t);
            double tx=quadDeriv(ax,cpx,bx,t),ty=quadDeriv(ay,cpy,by,t);
            double tl=Math.hypot(tx,ty);
            if(tl<0.001)continue;
            tx/=tl;ty/=tl;
            double perpX=-ty,perpY=tx;
            // Trailing plasma wake
            double tBack=Math.max(0,t-0.045);
            double bx0=quad(ax,cpx,bx,tBack),by0=quad(ay,cpy,by,tBack);
            ink.line(bx0,by0,hx,hy,1.75,warp?0xA09A88FF:0xB43CE6F2);
            // Crisp glowing chevron arrowhead ">"
            double wing=3.4;
            ink.line(hx-tx*wing+perpX*wing*0.75,hy-ty*wing+perpY*wing*0.75,hx,hy,1.15,chevCol);
            ink.line(hx-tx*wing-perpX*wing*0.75,hy-ty*wing-perpY*wing*0.75,hx,hy,1.15,chevCol);
            ink.halo(hx,hy,4.6,warp?0xB49A88FF:0xC23CE6F2);
            ink.disc(hx,hy,1.15,0xFFF0FFFF);
        }

        // Inline distance / ETA / fuel telemetry readout badge right alongside the arc midpoint
        double badgeT=warp?0.58:0.5;
        double arx=quad(ax,cpx,bx,badgeT),ary=quad(ay,cpy,by,badgeT);
        Trip trip=target.id()==GAS
            ?Trip.to(from,giant)
            :Trip.to(from,atlas.slot(target.id()));
        String label;
        if(warp){
            label="跃迁航道 · 燃料 "+trip.fuel();
        }else{
            int etaSec=Math.max(1,(int)Math.round(trip.distance()/125.0));
            label=trip.distance()+" m · 约"+etaSec+"s";
        }
        var font=Minecraft.getInstance().font;
        int bw=Math.min(camera.field.w()-14,font.width(label)+12);
        int bh=12;
        int rx=(int)Math.round(arx+nx*10)-bw/2;
        int ry=(int)Math.round(ary+ny*10)-bh/2;
        var f=camera.field;
        rx=Math.clamp(rx,f.x()+5,Math.max(f.x()+5,f.right()-bw-5));
        ry=Math.clamp(ry,f.y()+5,Math.max(f.y()+5,f.bottom()-bh-20));
        // Avoid overlapping the central star disc
        if(Math.hypot(rx+bw*.5-camera.cx(),ry+bh*.5-camera.cy())<18){
            ry=Math.clamp((int)Math.round(camera.cy()+(ry<camera.cy()?-24:14)),f.y()+5,f.bottom()-bh-20);
        }
        int badgeAccent=warp?0xFFA8A0FF:target.id()==GAS?AERO_ORANGE:AERO_CYAN;
        ControlDeck.plate(g,rx,ry,bw,bh,0xDC081626);
        g.renderOutline(rx,ry,bw,bh,(badgeAccent&0xFFFFFF)|0x9A000000);
        g.fill(rx+1,ry+2,rx+3,ry+bh-2,badgeAccent);
        ControlDeck.fit(g,Component.literal(label),rx+6,ry+2,bw-9,ICE);
    }

    private static double quad(double a,double c,double b,double t){
        double u=1-t;
        return u*u*a+2*u*t*c+t*t*b;
    }
    private static double quadDeriv(double a,double c,double b,double t){
        return 2*(1-t)*(c-a)+2*t*(b-c);
    }

    private void sun(ConsoleInk ink,double x,double y,double pulse,long now){
        int corona=star.corona()&0xFFFFFF;
        ink.halo(x,y,20+pulse*4.2,corona|((int)(105+pulse*48)<<24));
        ink.halo(x,y,11.5+pulse*1.8,corona|((int)(155+pulse*42)<<24));
        if(star.starClass()==SectorAtlas.StarClass.BLACK_HOLE){
            double wobble=Math.sin(now*.0022)*0.4;
            ink.ring(x,y,7.2+pulse*.35,.95,0xD0FF9A38);
            ink.disc(x,y,5.6,0xFF030207);
            ink.ring(x,y,5.2,.85,0xFFFFF0C2);
            // Polar relativistic jets
            ink.line(x-2.4,y-14,x+2.4,y+14,.85,0x7898D8FF);
            // Tilted incandescent accretion disc
            ink.line(x-12,y+3.2+wobble,x+12,y-3.2-wobble,2.1,0xCCFF8E24);
            ink.line(x-9.5,y+2.4+wobble,x+9.5,y-2.4-wobble,.8,0xFFFFF0B8);
        }else{
            // Optical diffraction cross spikes
            double spike=11.5+pulse*2.2;
            int flareCol=corona|((int)(62+pulse*32)<<24);
            ink.line(x-spike,y,x+spike,y,.75,flareCol);
            ink.line(x,y-spike,x,y+spike,.75,flareCol);
            ink.disc(x,y,5.8,0xFF000000|star.color());
            ink.halo(x-1.0,y-1.0,5.5,0xF2FFFCE8);
            ink.disc(x-1.2,y-1.2,2.1,0xD8FFFFFF);
            if(star.starClass()==SectorAtlas.StarClass.NEUTRON_STAR){
                double jAng=now*.0014;
                double jx=Math.cos(jAng)*14,jy=Math.sin(jAng)*14;
                ink.line(x-jx,y-jy,x+jx,y+jy,1.1,0xCCE6FEFF);
                ink.ring(x,y,8.5,.6,0x72A8E8FF);
            }
        }
    }

    private void marker(ConsoleInk ink,Body b,boolean selected,boolean hover,double pulse,long now){
        double x=camera.x(b),y=camera.y(b);
        boolean gas=b.id()==GAS;
        boolean origin=b.id()==from.slot();
        double r=gas?5.6:4.2;
        int edge=hover?ICE:selected?(gas?AERO_ORANGE:AERO_CYAN):AERO_ORANGE;

        // Subtle pulsing origin beacon
        if(origin){
            ink.ring(x,y,r+3.4+pulse*1.8,.75,(AERO_ORANGE&0xFFFFFF)|((int)(140-pulse*60)<<24));
        }

        // Glow halo for active/hovered/origin markers
        if(hover||selected||origin){
            ink.halo(x,y,r+7.2+pulse*1.4,(edge&0xFFFFFF)|0x74000000);
        }

        if(gas){
            var kind=giant.kind();
            // Back half of Saturn-like planetary ring
            drawGasRing(ink,x,y,r*1.85,r*0.58,-0.28,Math.PI,Math.PI*2,kind.ring);
            // Sculpted banded gas giant orb
            ink.disc(x,y,r,kind.core|0xFF000000);
            ink.line(x-4.2,y-1.4,x+4.0,y-2.9,1.75,0xEE000000|kind.band);
            ink.line(x-3.8,y+1.8,x+4.2,y+0.4,1.1,0xCC000000|kind.band);
            ink.disc(x-1.4,y-1.6,1.6,0x55FFFFFF);
            ink.ring(x,y,r,.55,(kind.band&0xFFFFFF)|0x99000000);
            // Front half of Saturn-like planetary ring (wraps cleanly across orb!)
            drawGasRing(ink,x,y,r*1.85,r*0.58,-0.28,0,Math.PI,kind.ring);
        }else{
            var climate=atlas.slot(b.id()).landscape();
            // Subtle atmospheric rim
            ink.halo(x,y,r+2.2,(climate.sky&0xFFFFFF)|0x42000000);
            ink.disc(x,y,r,climate.ground|0xFF000000);
            // Day-side crescent shifted toward the central star
            double sx=camera.cx()-x,sy=camera.cy()-y;
            double sl=Math.hypot(sx,sy);
            double lx=sl>0.001?sx/sl:-0.7,ly=sl>0.001?sy/sl:-0.7;
            ink.disc(x+lx*1.15,y+ly*1.15,r*0.64,(climate.strata&0xFFFFFF)|0xCC000000);
            ink.disc(x+lx*1.55,y+ly*1.55,r*0.34,(climate.sky&0xFFFFFF)|0xD0000000);
            ink.ring(x,y,r,.65,(climate.sky&0xFFFFFF)|0xB8000000);
        }

        // Smoothly rotating cyan lock-on targeting reticle around selected destination
        if(selected){
            double rr=r+4.4+pulse*0.7;
            double rot=now*0.0016;
            int retCol=gas?AERO_ORANGE:AERO_CYAN;
            for(int q=0;q<4;q++){
                double a0=rot+q*(Math.PI*.5)+0.18;
                double a1=rot+(q+1)*(Math.PI*.5)-0.18;
                drawArc(ink,x,y,rr,a0,a1,1.05,retCol);
                double mid=(a0+a1)*.5;
                double dx=Math.cos(mid),dy=Math.sin(mid);
                ink.line(x+dx*(rr+0.6),y+dy*(rr+0.6),x+dx*(rr+3.0),y+dy*(rr+3.0),0.95,ICE);
            }
        }else if(hover){
            ink.ring(x,y,r+3.2,1.0,ICE);
        }
    }

    private static void drawArc(ConsoleInk ink,double cx,double cy,double r,double a0,double a1,double thick,int color){
        int steps=6;
        double px=cx+Math.cos(a0)*r,py=cy+Math.sin(a0)*r;
        for(int i=1;i<=steps;i++){
            double a=a0+(a1-a0)*(i/(double)steps);
            double nx=cx+Math.cos(a)*r,ny=cy+Math.sin(a)*r;
            ink.line(px,py,nx,ny,thick,color);
            px=nx;py=ny;
        }
    }

    private static void drawGasRing(ConsoleInk ink,double cx,double cy,double rx,double ry,double tilt,
                                    double a0,double a1,int rgb){
        double cosT=Math.cos(tilt),sinT=Math.sin(tilt);
        int steps=12;
        int outerCol=(rgb&0xFFFFFF)|0xD8000000;
        int innerCol=(rgb&0xFFFFFF)|0x88000000;
        double ox0=0,oy0=0,ix0=0,iy0=0;
        for(int i=0;i<=steps;i++){
            double a=a0+(a1-a0)*(i/(double)steps);
            double ca=Math.cos(a),sa=Math.sin(a);
            double ex=ca*rx,ey=sa*ry;
            double ox=cx+ex*cosT-ey*sinT,oy=cy+ex*sinT+ey*cosT;
            double ix=cx+ex*0.78*cosT-ey*0.78*sinT,iy=cy+ex*0.78*sinT+ey*0.78*cosT;
            if(i>0){
                ink.line(ox0,oy0,ox,oy,1.15,outerCol);
                ink.line(ix0,iy0,ix,iy,0.8,innerCol);
            }
            ox0=ox;oy0=oy;ix0=ix;iy0=iy;
        }
    }
}
