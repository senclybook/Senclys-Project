package plan.sencly;

import java.util.ArrayList;

/** Render-time only. No commands, logical hit boxes, tick counters or world references. */
final class DeckMotion {
    private static final int ENTER_MS=90, PRESS_MS=64;
    private final long opened;
    private final ArrayList<Light> lights=new ArrayList<>();
    private long frame,now,releaseAt;
    private int pointer=-1;
    private double downX,downY;
    private boolean accepted;
    int mouseX,mouseY,lift;

    DeckMotion(long opened){this.opened=opened;}

    static float progress(long opened,long now){
        return ease(now-opened,ENTER_MS);
    }
    private static float ease(long elapsed,int duration){
        if(elapsed<=0)return 0;
        if(elapsed>=duration)return 1;
        float u=1-elapsed/(float)duration;
        return 1-u*u;
    }

    float begin(int x,int y,long millis){
        mouseX=x;mouseY=y;now=millis;
        for(int i=lights.size()-1;i>=0;i--)if(lights.get(i).seen!=frame)lights.remove(i);
        frame++;
        float progress=progress(opened,now);
        // Snap to GUI pixels so the 1 px lines and small glyphs stay sharp.
        lift=Math.round(4*(1-progress));
        return progress;
    }

    // Only hovered rectangles and their short fade-out tails need any storage.
    private static final class Light {
        final int x,y,w,h;
        long start,seen;
        float from;
        boolean lit;
        Light(int x,int y,int w,int h){this.x=x;this.y=y;this.w=w;this.h=h;}
        float sample(long now){
            float t=ease(now-start,lit?80:112);
            return lit?from+(1-from)*t:from*(1-t);
        }
    }

    float glow(int x,int y,int w,int h,boolean over){
        for(int i=0;i<lights.size();i++){
            var light=lights.get(i);
            if(light.x!=x||light.y!=y||light.w!=w||light.h!=h)continue;
            light.seen=frame;
            float current=light.sample(now);
            if(light.lit!=over){
                light.from=current;light.start=now;light.lit=over;
            }
            if(!over&&current==0)lights.remove(i);
            return current;
        }
        if(!over)return 0;
        var light=new Light(x,y,w,h);
        light.start=now;light.seen=frame;light.lit=true;
        light.from=.14f;
        lights.add(light);
        return light.from;
    }

    void down(double x,double y,int button){
        pointer=button;downX=x;downY=y;accepted=false;
    }
    void up(int button){if(button==pointer)pointer=-1;}
    void activate(long millis){
        if(pointer<0){downX=mouseX;downY=mouseY;}
        accepted=true;
        releaseAt=millis+PRESS_MS;
    }
    boolean pressed(int x,int y,int w,int h){
        return accepted&&(pointer>=0||now<releaseAt)
            &&ControlDeck.inside(downX,downY,x,y,w,h)
            &&ControlDeck.inside(mouseX,mouseY,x,y,w,h);
    }
}
