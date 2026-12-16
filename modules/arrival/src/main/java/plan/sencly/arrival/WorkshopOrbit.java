package plan.sencly.arrival;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Small pixel-space motion layer for the Dyson construction title plate. */
final class WorkshopOrbit {
    static final int PLATE_WIDTH=1920, PLATE_HEIGHT=1080;
    private static final double STAR_X=1374.9, STAR_Y=450.8;
    private static final double TAU=2.0*Math.PI;
    private static final boolean REDUCE_MOTION=Boolean.getBoolean("sencly.reduceTitleMotion");

    // Same fixed focus, separate inclinations and travel speeds. 1920x1080 design coordinates, not GUI or texture dimensions.
    private static final Track INNER=new Track(216,60,-0.39,16300L);
    private static final Track SAILS=new Track(300,92,0.26,21900L);
    private static final Track FREIGHT=new Track(366,126,-0.27,27300L);
    private static final Track FRAME=new Track(334,116,-0.26,49500L);

    private WorkshopOrbit() {}

    // Keep the full UV range. Clip the oversized quad at the framebuffer edges rather
    // than rounding a source rectangle independently from the moving construction layer.
    record Plate(int left,int top,int width,int height) {
        static Plate cover(int w,int h) {
            if ((long)w*PLATE_HEIGHT < (long)h*PLATE_WIDTH) {
                int full=(int)Math.round((double)h*PLATE_WIDTH/PLATE_HEIGHT);
                return new Plate(-(int)Math.round((full-w)*0.75),0,full,h);
            }
            int full=(int)Math.round((double)w*PLATE_HEIGHT/PLATE_WIDTH);
            return new Plate(0,-((full-h)/2),w,full);
        }
    }

    static void render(GuiGraphics g,ResourceLocation art,int width,int height,int railRight) {
        var window=Minecraft.getInstance().getWindow();
        int w=window.getWidth(),h=window.getHeight();
        if(w<=0 || h<=0) return;
        Plate plate=Plate.cover(w,h);
        // GameRenderer projects to framebuffer size / GUI scale (not the rounded
        // Screen dimensions). Cancel that scale only for the plate and moving craft.
        float unit=(float)(1.0/window.getGuiScale());
        g.pose().pushPose();
        try {
            g.pose().scale(unit,unit,1);
            g.pose().translate(plate.left,plate.top,0);
            g.blit(art,0,0,plate.width,plate.height,0f,0f,PLATE_WIDTH,PLATE_HEIGHT,PLATE_WIDTH,PLATE_HEIGHT);
            var view=new View(g,(double)plate.width/PLATE_WIDTH,(double)plate.height/PLATE_HEIGHT);
            animate(view,width,height,railRight);
        } finally {
            g.pose().popPose();
        }
    }

    private static void animate(View view,int width,int height,int railRight) {
        // In 1.21.1 GuiGraphics scissor coordinates remain in GUI units, ignoring pose.
        GuiGraphics g=view.g;
        int clearLeft=Math.max(width/2+4,railRight+8);
        if(clearLeft>=width-2) return;
        g.enableScissor(clearLeft,0,width,height);
        try {
            long ms=REDUCE_MOTION?6800L:Util.getMillis();
            // Far side first: dims the tiny craft as they cross behind the star.
            guides(view,ms);
            smallPanels(view,ms,false);
            starActivity(view,ms);
            smallPanels(view,ms,true);

            // Larger silhouettes make movement read at a glance: two wings of builders and a supply tug.
            convoy(view,INNER, phase(ms,INNER.period,0.32),3,0xFF76C4B5,0xFFCFEDE1,false);
            convoy(view,SAILS, phase(ms,SAILS.period,0.72),3,0xFF75A8C1,0xFFD5F0E9,false);
            convoy(view,FREIGHT, phase(ms,FREIGHT.period,0.13),2,0xFFC8794E,0xFFFFD599,true);
        } finally {
            g.disableScissor();
        }
    }

    private static void guides(View v,long ms) {
        // On-screen traces are short separated dashes, never a high-contrast victory ring.
        for(int i=0;i<40;i++) {
            double a=TAU*i/40;
            var p=FRAME.at(a);
            v.dot(p.x,p.y,2.2,0x286D9CA6);
            if(i%5==0) {
                var q=FRAME.at(a+0.022);
                v.dot(q.x,q.y,1.9,0x2B658C9A);
            }
        }
        double a=phase(ms,FRAME.period,0.80);
        for(int i=0;i<9;i++) {
            var p=FRAME.at(a-i*0.038);
            v.dot(p.x,p.y,i<3?3.4:2.1,((62-i*4)<<24)|0x77AAAD);
        }
    }

    private static void smallPanels(View v,long ms,boolean front) {
        double turn=phase(ms,SAILS.period,0.02);
        for(int i=0;i<12;i++) {
            double a=turn+i*TAU/12;
            boolean near=Math.sin(a)>=0;
            if(near!=front) continue;
            var p=SAILS.at(a);
            if(!near && behindStar(p)) continue;
            int shell=near?0xA45891A3:0x65496F87;
            int edge=near?0xDAB4D8D3:0x93839BA7;
            v.rect(p.x-5,p.y-1.8,10,3.6,shell);
            v.dot(p.x+(Math.cos(a)>0?5:-5),p.y,2.0,edge);
        }
    }

    private static void starActivity(View v,long ms) {
        // Local coronal flecks, not scene-wide brightness changes. Keep the illustrated core unobscured.
        double drift=phase(ms,17400L,0.40);
        for(int i=0;i<11;i++) {
            double a=drift+i*TAU/11;
            double breathe=0.5+0.5*Math.sin(phase(ms,5700L,i*0.151));
            double rx=104+i%4*8+breathe*6;
            double x=STAR_X+rx*Math.cos(a), y=STAR_Y+rx*0.95*Math.sin(a);
            int alpha=(int)(41+breathe*104);
            v.dot(x,y,i%3==0?3.8:2.2,(alpha<<24)|0xFFAE67);
            if(i%4==0) v.dot(x-2,y-2,2.1,(alpha/2<<24)|0xFFDA96);
        }
    }

    private static void convoy(View v,Track t,double a,int count,int wing,int lamp,boolean freight) {
        for(int i=count-1;i>=0;i--) {
            double angle=a-i*0.103;
            var p=t.at(angle);
            if(Math.sin(angle)<0 && behindStar(p)) continue;
            var behind=t.at(angle-0.036);
            double heading=p.x>=behind.x?1:-1;
            double weight=i==0?1.75:1.35;
            int side=freight?0xD2B98764:0xD25B7988;
            // Engine exhaust follows the tangent of the actual path, not a horizontal blur.
            for(int k=1;k<=3;k++) {
                var exhaust=t.at(angle-0.034*k);
                v.dot(exhaust.x,exhaust.y,3.6-k*0.55,((115-k*24)<<24)|(lamp&0xFFFFFF));
            }
            double x=p.x, y=p.y;
            v.rect(x-5*weight,y-2*weight,10*weight,4*weight,0xE51A232C);
            if(freight) {
                v.rect(x-4*weight,y-3*weight,6*weight,5*weight,wing);
                v.rect(x+heading*2*weight-1.5,y-2*weight,3*weight,3*weight,side);
                v.dot(x+heading*4.0*weight,y-0.8,2.8,lamp);
            } else {
                v.rect(x-6*weight,y-3*weight,4*weight,6*weight,wing);
                v.rect(x+2*weight,y-3*weight,4*weight,6*weight,wing);
                v.rect(x-1.6,y-1.6,3.2,3.2,side);
                v.dot(x+heading*2.4,y-1.0,2.5,lamp);
            }
        }
    }

    private static boolean behindStar(Point p) {
        double dx=p.x-STAR_X,dy=p.y-STAR_Y;
        return dx*dx+dy*dy<104.0*104.0;
    }

    private static double phase(long millis,long period,double offset) {
        return TAU*(Math.floorMod(millis,period)/(double)period+offset);
    }

    private record Point(double x,double y) {}
    private record Track(double a,double b,double tilt,long period) {
        Point at(double angle) {
            double u=a*Math.cos(angle), w=b*Math.sin(angle);
            double c=Math.cos(tilt), s=Math.sin(tilt);
            return new Point(STAR_X+u*c-w*s,STAR_Y+u*s+w*c);
        }
    }

    private record View(GuiGraphics g,double sx,double sy) {
        void dot(double x,double y,double size,int color) {
            rect(x-size/2,y-size/2,size,size,color);
        }
        void rect(double x,double y,double w,double h,int color) {
            // Keep moving silhouettes behind the rising foreground platform at far right.
            if (x>1536 && y+h>866-(x-1374)*0.52) return;
            int l=(int)Math.round((x)*sx),t=(int)Math.round((y)*sy);
            int r=(int)Math.round((x+w)*sx),b=(int)Math.round((y+h)*sy);
            g.fill(l,t,Math.max(l+1,r),Math.max(t+1,b),color);
        }
    }
}
