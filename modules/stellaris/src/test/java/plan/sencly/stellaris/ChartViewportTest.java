package plan.sencly.stellaris;

import plan.sencly.SectorAtlas;
import static plan.sencly.stellaris.ChartViewport.*;

/** Test world coordinates and deterministic input timestamps; does not require a Minecraft client. */
public final class ChartViewportTest {
    private static void check(boolean flag,String reason){if(!flag)throw new AssertionError(reason);}
    private static void same(double a,double b){
        if(Math.abs(a-b)>1e-7||!Double.isFinite(a+b))throw new AssertionError(a+" vs "+b);
    }
    public static void main(String[] args){
        int bodies=0,gasOuter=0,rockOuter=0,blackHoles=0,emptySystems=0;
        for(long seed=0;seed<720;seed++){
            var atlas=new SectorAtlas(seed);
            var from=atlas.slot(0);
            for(var star:atlas.stars()){
                int system=star.index();
                if(star.starClass()==SectorAtlas.StarClass.BLACK_HOLE)blackHoles++;
                double outer=0;
                int count=0;
                for(var body:atlas.planets())if(body.system()==system){
                    count++;outer=Math.max(outer,body.orbit());
                    var trip=Trip.to(from,body);
                    long expected=body.home()?0:system!=0?980:520+(long)Math.ceil(from.distance(body)*.18);
                    check(trip.fuel()==expected&&trip.distance()==Math.round(from.distance(body)),"planet budget");
                }
                var giant=atlas.gasGiant(system).orElse(null);
                if(giant!=null){
                    if(giant.orbit(star)>outer)gasOuter++;else rockOuter++;
                    outer=Math.max(outer,giant.orbit(star));count++;
                    double reach=Math.hypot(Math.hypot(giant.x()-from.x(),giant.z()-from.z()),giant.y()-from.y())-giant.deployRadius();
                    var trip=Trip.to(from,giant);
                    check(trip.distance()==Math.round(reach)&&trip.fuel()==(system!=0?980:520+(int)Math.ceil(reach*.18)),
                        "estimate must stop at the deployment radius");
                }else emptySystems++;
                for(var layout:new Layout[]{Layout.fit(320,240),Layout.fit(410,282),Layout.fit(560,342)}){
                    var field=layout.field();
                    var camera=new ChartViewport(atlas,system,field);
                    check(camera.bodies.size()==count,"displayed an inactive body");
                    same(outer*camera.fit,Math.min(field.w(),field.h())*.5-15);
                    for(var b:camera.bodies){
                        bodies++;
                        double x=camera.x(b),y=camera.y(b);
                        check(field.contains(x-12,y-12)&&field.contains(x+12,y+12),"clipped "+b);
                        same(Math.hypot(x-camera.cx(),y-camera.cy()),b.orbit()*camera.fit);
                    }
                    // Existing flight probes and the physical course button must stay aligned.
                    check(layout.tab(0,4).contains(layout.width()/2-6,layout.height()/2-98),"first star");
                    check(layout.action().contains(layout.width()/2+84,layout.height()/2+92),"course");
                    check(field.right()<=layout.side()&&field.bottom()<layout.height(),"bounds");
                }
            }
        }
        check(gasOuter>0&&rockOuter>0&&blackHoles>0&&emptySystems>0,"insufficient atlas variation");
        var f=Layout.fit(560,342).field();
        var c=new ChartViewport(new SectorAtlas(1),0,f);
        int x=f.midX()+54,y=f.midY()-26;
        check(!c.scroll(f.right(),y,1,0)&&!c.begin(x,f.bottom(),0),"outside plot");
        double u=(x-c.cx())/c.scale(),v=(y-c.cy())/c.scale();
        check(c.scroll(x,y,24,0),"wheel");
        c.advance(15);check(c.zoom()>1&&c.zoom()<3,"smooth zoom");
        for(int t=16;t<=650;t+=7){
            c.advance(t);same((x-c.cx())/c.scale(),u);same((y-c.cy())/c.scale(),v);
        }
        same(c.zoom(),3);
        c.scroll(x,y,-40,660);c.advance(1500);same(c.zoom(),.6);
        same((x-c.cx())/c.scale(),u);same((y-c.cy())/c.scale(),v);
        c.reset();
        c.begin(x,y,2100);c.drag(x+1,y,2110);check(c.end(x+1,y,2120),"jitter cancelled a tap");
        same(c.cx(),f.midX());
        c.begin(x,y,2200);c.drag(x+24,y,2230);
        check(!c.scroll(x,y,-1,2231)&&!c.end(x+24,y,2240),"drag cannot select");
        double a=c.cx();c.advance(2270);double b=c.cx();c.advance(2300);
        check(b>a&&c.cx()>b&&c.cx()-b<b-a,"damped inertia");
        c.advance(4000);check(!c.moving(),"permanent drift");
        c.reset();c.begin(x,y,4200);c.drag(x+15,y,4220);c.end(x+15,y,4490);c.advance(4800);
        same(c.cx(),f.midX()+15);
        check(!c.doubleTap(x,y,true,4900)&&!c.doubleTap(x,y,false,4950)
            &&!c.doubleTap(x,y,true,5020)&&!c.doubleTap(x+10,y,true,5070)
            &&c.doubleTap(x+9,y,true,5230),"empty double click");
        same(c.cx(),f.midX());same(c.cy(),f.midY());same(c.zoom(),1);
        c.begin(x,y,5500);c.drag(100_000,-100_000,5520);c.end(100_000,-100_000,5530);
        check(Math.hypot(c.cx()-f.midX(),c.cy()-f.midY())<Math.min(f.w(),f.h()),"lost map after fling");
        System.out.println("Chart: "+bodies+" projected positions, "+gasOuter+" outer gas orbits, "+blackHoles+
            " black holes. Anchor, damping, bounds, route and gestures verified.");
    }
}
