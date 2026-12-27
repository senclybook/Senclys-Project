package plan.sencly.stellaris;

import plan.sencly.PlanetSurface;
import plan.sencly.SectorAtlas.Landscape;
import plan.sencly.SectorAtlas.Planet;

/** A single rolling patch of the same height field as PlanetGenerator. No chunk requests,
 * world reads, ore markers or player structures. Samples stay anchored on the world grid. */
final class PlanetRelief {
    static final int STEP=4, HALF=96, SIDE=HALF*2;
    final Planet planet;
    final int left, north;
    final int[] heights=new int[SIDE*SIDE];
    final int[] colors=new int[SIDE*SIDE];
    // Camera-relative projected corners, reused across frames.
    final float[] x=new float[4*SIDE*SIDE], y=new float[x.length], z=new float[x.length];
    final int[] alpha=new int[x.length];

    private static int origin(double coord) {
        return (int)Math.floor((coord+32)/64)*64-HALF*STEP;
    }

    boolean covers(Planet p,double cx,double cz) {
        return planet==p && left==origin(cx) && north==origin(cz);
    }

    PlanetRelief(Planet p,double cx,double cz) {
        if (p.home()) throw new IllegalArgumentException("The overworld uses its own terrain generator");
        planet=p;
        left=origin(cx);
        north=origin(cz);
        boolean lakes=PlanetSurface.hasWater(p);
        for(int row=0;row<SIDE;row++) for(int col=0;col<SIDE;col++) {
            int i=row*SIDE+col;
            int wx=left+col*STEP, wz=north+row*STEP;
            int rock=PlanetSurface.height(p,wx,wz);
            boolean wet=lakes && rock<PlanetSurface.SEA;
            heights[i]=(wet ? PlanetSurface.SEA : rock)+1;
            colors[i]=material(p.landscape(),wet,rock,PlanetSurface.field(p.terrain(),wx,wz));
        }
        for(int row=0;row<SIDE-1;row++) for(int col=0;col<SIDE-1;col++) {
            int i=row*SIDE+col;
            int dx=heights[i+1]-heights[i], dz=heights[i+SIDE]-heights[i];
            float slope=Math.clamp(.99f+.016f*dx+.012f*dz,.75f,1.11f);
            colors[i]=shade(colors[i],slope);
        }
    }

    private static int material(Landscape type,boolean wet,int h,long noise) {
        if (wet) return type==Landscape.GLACIER ? 0x70a8d3 : 0x337495;
        boolean accent=(noise&7)==0;
        return switch(type) {
            case GLACIER -> h>87 ? 0xe9f6ff : 0xc3e5ee;
            case MESA -> h>87 ? 0xe28f47 : h>66 ? 0xc66a36 : 0xad532d;
            case RIFT -> h<53 ? 0x713e37 : h<68 ? 0x975342 : accent ? 0x9a4838 : 0xb66c50;
            case SALT -> accent ? 0xc0b69b : 0xe8dbbd;
            case BASALT -> accent ? 0x3c3844 : h%6<2 ? 0x49414b : 0x645e6a;
            case TUNDRA -> h>86 ? 0x849877 : 0x547457;
            case HOME -> throw new IllegalArgumentException();
        };
    }

    static int shade(int rgb,float k) {
        return Math.min(255,(int)((rgb>>16&255)*k))<<16
            | Math.min(255,(int)((rgb>>8&255)*k))<<8 | Math.min(255,(int)((rgb&255)*k));
    }

    private static float fade(float t) {
        t=Math.clamp(t,0,1);
        return t*t*(3-2*t);
    }

    /** Keep the patch at the opaque fog boundary. It never covers the visible ground,
     * and fades away altogether on approach. The view ray is unchanged by compression. */
    void project(double cx,double cy,double cz,float range,boolean cylinder) {
        float high=fade((float)(cy-PlanetSurface.floor(planet,(int)Math.floor(cx),(int)Math.floor(cz))-35)/65);
        for(int row=0;row<SIDE;row++) for(int col=0;col<SIDE;col++) {
            int i=row*SIDE+col;
            float dx=(float)(left+col*STEP-cx), dz=(float)(north+row*STEP-cz);
            float dy=(float)(heights[i]-cy);
            // Keep each sampled column level. Joining adjacent heights with sloped
            // triangles makes an alien valley look curved even when viewed straight down.
            int first=i*4;
            for(int v=0;v<4;v++) {
                int j=first+v;
                float px=dx+(v<2 ? -STEP/2 : STEP/2);
                float pz=dz+(v==0 || v==3 ? -STEP/2 : STEP/2);
                float r=(float)Math.sqrt(px*px+pz*pz);
                float distance=cylinder?Math.max(r,Math.abs(dy)):(float)Math.sqrt(r*r+dy*dy);
                float show=fade((distance/range-.90f)/.26f);
                float haze=1-fade((r-84)/260);
                alpha[j]=dy<0 ? Math.round(222*high*show*haze) : 0;
                float scale=distance>range*.97f ? range*.97f/distance : 1;
                x[j]=px*scale;
                y[j]=dy*scale;
                z[j]=pz*scale;
            }
        }
    }
}
