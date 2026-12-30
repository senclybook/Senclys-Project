package plan.sencly.stellaris;

import java.util.ArrayList;
import java.util.List;
import plan.sencly.SectorAtlas;
import plan.sencly.SectorAtlas.GasGiant;
import plan.sencly.SectorAtlas.Planet;

/** Chart-local coordinates. The camera projects the real X/Z ephemeris, never the slot ordinal. */
final class ChartViewport {
    static final double MIN_ZOOM=.6, MAX_ZOOM=3;
    static final int GAS=-2, EMPTY=-1;
    private static final int MARGIN=15;
    private static final double DRAG_THRESHOLD=3.0, DECAY=.0105;

    record Rect(int x,int y,int w,int h) {
        int right(){return x+w;}
        int bottom(){return y+h;}
        boolean contains(double mx,double my){return mx>=x&&mx<right()&&my>=y&&my<bottom();}
        int midX(){return x+w/2;}
        int midY(){return y+h/2;}
    }
    record Layout(int width,int height,Rect field,int side,int tabY,Rect action,boolean wide) {
        /** Legacy boxed layout contract verified by ChartViewportTest. */
        static Layout fit(int width,int height){
            if(width>=410&&height>=282){
                int w=Math.min(width-16,480),h=Math.min(height-16,278),s=w/2-12;
                return new Layout(w,h,new Rect(8,26,s-14,h-58),s,26,
                    new Rect(s,h-56,w-8-s,24),true);
            }
            return new Layout(312,222,new Rect(7,26,159,160),172,4,new Rect(173,191,132,23),false);
        }
        /** Full-screen holographic navigation console layout (scale 2 & scale 3 adaptive). */
        static Layout console(int width,int height){
            int w=Math.max(312,width),h=Math.max(222,height);
            boolean wide=w>=460&&h>=260;
            if(wide){
                int dockY=h-34;
                int inspW=Math.clamp(w/3-6,176,218);
                int side=w-inspW-10;
                Rect field=new Rect(10,32,Math.max(120,side-18),Math.max(120,dockY-40));
                Rect action=new Rect(side+8,dockY-34,inspW-16,22);
                return new Layout(w,h,field,side,dockY+3,action,true);
            }
            int dockY=h-29;
            int inspW=Math.clamp(w*39/100,134,174);
            int side=w-inspW-6;
            Rect field=new Rect(6,25,Math.max(120,side-12),Math.max(120,dockY-31));
            Rect action=new Rect(side+6,dockY-29,inspW-12,19);
            return new Layout(w,h,field,side,dockY+3,action,false);
        }
        boolean bottomDock(){return tabY>height-48;}
        Rect tab(int index,int count){
            if(bottomDock()){
                int n=Math.max(1,count);
                int gap=wide?5:3;
                int tabW=wide?Math.clamp((width-48-(n-1)*gap)/n,76,108)
                    :Math.clamp((width-24-(n-1)*gap)/n,58,82);
                int totalW=n*tabW+(n-1)*gap;
                int startX=(width-totalW)/2;
                return new Rect(startX+index*(tabW+gap),tabY,tabW,wide?20:18);
            }
            int start=wide?side:128;
            int w=this.width-start-(wide?6:4);
            int x=start+index*w/count;
            return new Rect(x,tabY,start+(index+1)*w/count-x-2,wide?17:14);
        }
        Rect dock(int count){
            int n=Math.max(1,count);
            Rect first=tab(0,n),last=tab(n-1,n);
            int padX=wide?6:4;
            return new Rect(first.x()-padX,tabY-3,last.right()-first.x()+padX*2,first.h()+6);
        }
    }
    record Body(int id,String mark,double dx,double dz,double orbit) {}
    record Trip(long distance,int fuel) {
        static Trip to(Planet from,Planet to){
            return new Trip(Math.round(from.distance(to)),SectorAtlas.cruiseCost(from,to));
        }
        static Trip to(Planet from,GasGiant to){
            // Collector deployment is possible at the edge of the envelope, not at the gas core.
            double center=Math.hypot(Math.hypot(to.x()-from.x(),to.z()-from.z()),to.y()-from.y());
            double approach=Math.max(0,center-to.deployRadius());
            return new Trip(Math.round(approach),SectorAtlas.estimateCruise(from.system(),to.system(),approach));
        }
    }
    final Rect field;
    final List<Body> bodies;
    final int system;
    final double fit;
    private final double reach;
    private double zoom=1,target=1,focusX,focusY,panX,panY,vx,vy;
    private long updated=-1,dragTime,emptyTime=-1;
    private double startX,startY,lastX,lastY,emptyX,emptyY;
    private boolean down,dragging;

    ChartViewport(SectorAtlas atlas,int system,Rect field){
        this.field=field;this.system=system;
        var star=atlas.stars().get(system);
        var all=new ArrayList<Body>();
        for(var p:atlas.planets())if(p.system()==system)
            all.add(new Body(p.slot(),p.code().substring(p.code().length()-1),p.x()-star.x(),p.z()-star.z(),p.orbit()));
        atlas.gasGiant(system).ifPresent(g->all.add(new Body(GAS,"G",g.x()-star.x(),g.z()-star.z(),g.orbit(star))));
        bodies=List.copyOf(all);
        reach=Math.max(1,Math.min(field.w,field.h)*.5-MARGIN);
        double outer=bodies.stream().mapToDouble(Body::orbit).max().orElse(1);
        fit=reach/Math.max(1,outer);
    }
    double cx(){return field.midX()+panX;}
    double cy(){return field.midY()+panY;}
    double zoom(){return zoom;}
    double scale(){return fit*zoom;}
    double x(Body body){return cx()+body.dx*scale();}
    double y(Body body){return cy()+body.dz*scale();}
    boolean held(){return down;}
    boolean moving(){return dragging||Math.hypot(vx,vy)>.035;}
    void reset(){
        panX=panY=vx=vy=0;zoom=target=1;down=dragging=false;
        updated=emptyTime=-1;
    }
    private void constrain(){
        // Enough freedom to center the outermost planet. Never fling the entire chart out of reach.
        double max=reach*zoom+Math.min(field.w,field.h)*.5-10;
        double distance=Math.hypot(panX,panY);
        if(distance<=max)return;
        panX*=max/distance;panY*=max/distance;
        vx=vy=0;
    }
    void advance(long now){
        if(updated<0)updated=now;
        long elapsed=Math.max(0,now-updated);updated=now;
        if(elapsed==0||down)return;
        if(zoom!=target){
            double next=target+(zoom-target)*Math.exp(-elapsed/50.0);
            if(Math.abs(target-next)<.0005)next=target;
            panX=focusX+(panX-focusX)*next/zoom;
            panY=focusY+(panY-focusY)*next/zoom;
            zoom=next;
        }
        if(vx!=0||vy!=0){
            double k=Math.exp(-DECAY*elapsed);
            panX+=vx*(1-k)/DECAY;panY+=vy*(1-k)/DECAY;
            vx*=k;vy*=k;
            if(Math.hypot(vx,vy)<.002)vx=vy=0;
        }
        constrain();
    }
    boolean scroll(double x,double y,double wheel,long now){
        if(!field.contains(x,y)||down||wheel==0||!Double.isFinite(wheel))return false;
        advance(now);emptyTime=-1;
        focusX=x-field.midX();focusY=y-field.midY();
        target=Math.clamp(target*Math.pow(1.19,wheel),MIN_ZOOM,MAX_ZOOM);
        vx=vy=0;return true;
    }
    boolean begin(double x,double y,long now){
        if(!field.contains(x,y))return false;
        advance(now);vx=vy=0;target=zoom;
        startX=lastX=x;startY=lastY=y;dragTime=now;
        down=true;dragging=false;return true;
    }
    void drag(double x,double y,long now){
        if(!down||(!dragging&&Math.hypot(x-startX,y-startY)<DRAG_THRESHOLD))return;
        double dx=x-lastX,dy=y-lastY;
        if(dx==0&&dy==0)return;
        double dt=Math.max(8,now-dragTime);
        double weight=dragging?.55:1;
        vx+=weight*(Math.clamp(dx/dt,-1.1,1.1)-vx);
        vy+=weight*(Math.clamp(dy/dt,-1.1,1.1)-vy);
        panX+=dx;panY+=dy;constrain();
        dragTime=now;lastX=x;lastY=y;dragging=true;emptyTime=-1;
    }
    // A tap is committed only on release, so a drag may start on any body.
    boolean end(double x,double y,long now){
        if(!down)return false;
        drag(x,y,now);
        if(now-dragTime>70)vx=vy=0;
        boolean tap=!dragging&&field.contains(x,y);
        down=dragging=false;updated=now;
        return tap;
    }
    boolean doubleTap(double x,double y,boolean empty,long now){
        boolean match=empty&&emptyTime>=0&&now-emptyTime<=300&&Math.hypot(emptyX-x,emptyY-y)<=5;
        if(match){reset();return true;}
        emptyTime=empty?now:-1;emptyX=x;emptyY=y;return false;
    }
}
