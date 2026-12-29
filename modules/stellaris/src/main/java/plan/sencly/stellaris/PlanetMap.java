package plan.sencly.stellaris;

import java.util.Random;
import plan.sencly.SectorAtlas;
import plan.sencly.SectorAtlas.GasKind;
import plan.sencly.SectorAtlas.Landscape;
import plan.sencly.SectorAtlas.StarClass;

/** CPU-only spherical synthesis. Pixels are straight ARGB until the render-thread upload. */
final class PlanetMap {
    static final int WIDTH=512, HEIGHT=256;
    record Seed(long seed, Landscape land, GasKind gas, StarClass star, int atmosphere) {}
    record Layers(int[] albedo, int[] clouds, int[] emission) {}

    private final int salt;
    private final Seed body;
    private final int[] day=new int[WIDTH*HEIGHT];
    private final int[] night, clouds;
    private final double storm;

    private PlanetMap(Seed body) {
        this.body=body;
        salt=(int)SectorAtlas.mix(body.seed);
        night=body.land==Landscape.HOME || body.land==Landscape.RIFT ? new int[day.length] : null;
        clouds=body.atmosphere>250 ? new int[day.length] : null;
        storm=(salt & 65535)*Math.TAU/65536.0;
    }

    static Layers generate(Seed seed) {
        return new PlanetMap(seed).bake();
    }

    private Layers bake() {
        for (int j=0;j<HEIGHT;j++) {
            double lat=Math.PI*(.5-(j+.5)/HEIGHT);
            double y=Math.sin(lat), horizontal=Math.cos(lat);
            for (int i=0;i<WIDTH;i++) {
                int index=j*WIDTH+i;
                double lon=Math.TAU*(i+.5)/WIDTH;
                double x=horizontal*Math.cos(lon),z=horizontal*Math.sin(lon);
                int pixel;
                if (body.star!=null) pixel=photosphere(x,y,z);
                else if (body.gas!=null) pixel=giant(lon,y,x,z);
                else pixel=rock(index,x,y,z);
                day[index]=0xff000000|pixel;
                if (clouds!=null) clouds[index]=weather(lon,x,y,z);
            }
        }
        if (body.land==Landscape.BASALT) craters();
        return new Layers(day,clouds,night);
    }

    // Evaluate continuous noise in 3D, so the longitude seam and both poles share one surface.
    private static double hash(int value) {
        value^=value>>>16;
        value*=0x7feb352d;
        value^=value>>>15;
        value*=0x846ca68b;
        value^=value>>>16;
        return value/2147483648.0;
    }
    private static double fade(double t) { return t*t*(3-2*t); }
    private static double smooth(double a,double b,double x) {
        return fade(Math.clamp((x-a)/(b-a),0,1));
    }
    private static double mix(double a,double b,double t) { return a+(b-a)*t; }
    private static int tint(int a,int b,double t) {
        t=Math.clamp(t,0,1);
        return (int)mix(a>>16&255,b>>16&255,t)<<16 | (int)mix(a>>8&255,b>>8&255,t)<<8
            | (int)mix(a&255,b&255,t);
    }
    private static int value(int rgb,double light) {
        return Math.clamp((int)((rgb>>16&255)*light),0,255)<<16 |
            Math.clamp((int)((rgb>>8&255)*light),0,255)<<8 | Math.clamp((int)((rgb&255)*light),0,255);
    }
    private static double plane(int h,double x,double y) {
        return mix(mix(hash(h),hash(h+173),x),mix(hash(h+1877),hash(h+2050),x),y);
    }
    private double noise(double x,double y,double z,double frequency) {
        x=x*frequency+27.27; y=y*frequency+38.83; z=z*frequency+73.15;
        int i=(int)Math.floor(x),j=(int)Math.floor(y),k=(int)Math.floor(z);
        int h=salt+i*173+j*1877+k*128021;
        double fx=fade(x-i),fy=fade(y-j);
        return mix(plane(h,fx,fy),plane(h+128021,fx,fy),fade(z-k));
    }
    private double fbm(double x,double y,double z,double f,int octaves) {
        double amplitude=.63,total=0;
        for (int i=0;i<octaves;i++) {
            total+=noise(x,y,z,f)*amplitude;
            f*=2.09;
            amplitude*=.53;
        }
        return total;
    }

    private int rock(int i,double x,double y,double z) {
        double warp=fbm(x+1,y,z,3.4,4);
        double h=fbm(x+warp*.18,y,z-warp*.12,2.45,6);
        double ridges=1-Math.abs(fbm(x,y+warp*.13,z,13,4))*1.6;
        double grain=noise(x,y,z,94);
        double pole=Math.abs(y)+warp*.062+h*.025;
        int c;
        switch (body.land) {
            case HOME -> {
                double coast=h-.094+grain*.016;
                if (coast<0) {
                    c=tint(0x14294c,0x2c679e,Math.round(5*smooth(-.5,-.045,coast))/5.0);
                    c=tint(c,0x4dbaa9,Math.round(4*smooth(-.084,-.006,coast))/4.0);
                } else {
                    double arid=smooth(.12,.42,Math.abs(y))*(1-smooth(.41,.62,Math.abs(y)));
                    c=tint(0x305b42,0x91b95a,Math.round(6*(.5+warp+.14*grain))/6.0);
                    c=tint(c,0xdcb776,Math.round(arid*4*smooth(-.2,.18,warp+.11))/4.0);
                    c=tint(0xf0d193,c,smooth(.005,.022,coast));
                    double height=coast+.22*ridges+.047*grain;
                    c=tint(c,0x807564,smooth(.38,.55,height));
                    c=tint(c,0xf8f6e8,smooth(.58,.71,height));
                    double slope=noise(x-.021,y+.013,z,27)-noise(x+.021,y-.013,z,27);
                    c=value(c,1+(.25*slope+.11*grain)*smooth(.13,.44,height));
                    // Warm population centres prefer low coasts. No glow in open water.
                    double density=noise(x,y,z,28)+.42*noise(x,y,z,9);
                    if (pole<.81 && coast<.24 && density>.27 && hash(i+salt)>.43+coast) {
                        int alpha=(int)(95+160*smooth(.25,.9,density));
                        night[i]=alpha<<24 | (grain>.2?0xffedba:0xffad50);
                    }
                }
                c=tint(c,0xe7fbff,smooth(.821,.882,pole+grain*.025));
            }
            case RIFT -> {
                double seam=Math.abs(fbm(x+warp*.17,y,z+h*.16,4.3,5));
                double crack=Math.min(seam,Math.abs(noise(x,y,z,13))*.65+.035);
                c=tint(0x312739,0x9b4c39,Math.round(7*(h+.44))/7.0);
                c=tint(c,0xb64219,smooth(.18,.04,crack));
                double lava=Math.round(4*smooth(.056,.009,crack)*smooth(-.48,-.1,warp))/4.0;
                int hot=tint(0xf2671f,0xffd971,smooth(.03,0,crack));
                c=tint(c,hot,lava);
                night[i]=(int)(222*lava)<<24|hot;
            }
            case GLACIER -> {
                double ice=h+.09+.3*pole;
                c=tint(0x031c4c,0x0f6292,smooth(-.3,.01,ice));
                c=tint(c,tint(0x89ddec,0xf3ffff,.44+h+.36*ridges),smooth(-.016,.009,ice));
                double fault=Math.abs(fbm(x,y+.1*warp,z,7,3));
                c=tint(c,0x1a6289,.69*smooth(.034,.005,fault)*smooth(0,.1,ice));
                c=tint(c,0xffffff,smooth(.8,.96,pole));
            }
            case SALT -> {
                c=tint(0x046568,0x38cdb8,smooth(-.43,-.09,h));
                double terrace=Math.sin(h*84+warp*5);
                c=tint(c,tint(0xc69862,0xfff4c7,.67+terrace*.18+warp*.54),smooth(-.15,-.106,h));
                c=tint(c,0xfffdee,smooth(.065,.014,Math.abs(h+.108)));
            }
            case MESA -> {
                double shelf=Math.floor((h+.8)*11)/11;
                c=tint(0x812d22,0xf99f57,shelf-.34);
                c=tint(c,0x5c1620,smooth(.109,.028,1-ridges));
                double dust=Math.sin(68*y+warp*5+h*8);
                c=tint(c,0xffcc8d,smooth(.08,.48,warp)*(.37+dust*.18));
            }
            case TUNDRA -> {
                c=tint(0x122e33,0x53938a,.37+h+warp*.34);
                c=tint(c,0x7abed2,smooth(-.124,-.19,h));
                c=tint(c,0xeaf9ff,smooth(.63,.88,pole+h*.16));
            }
            case BASALT -> c=tint(0x262439,0xafa0a2,.39+h+.23*warp);
            default -> throw new IllegalStateException("Missing landscape");
        }
        return value(c,.94+.1*ridges+.068*grain);
    }

    private void craters() {
        Random rng=new Random(body.seed);
        for(int n=0;n<450;n++){
            int cx=rng.nextInt(WIDTH),cy=16+rng.nextInt(HEIGHT-32);
            double r=1.6+Math.pow(rng.nextDouble(),5)*11;
            double scale=Math.sin(cy*Math.PI/HEIGHT);
            int half=(int)Math.ceil(1.3*r/scale);
            for(int dy=-(int)(1.3*r);dy<=1.3*r;dy++)for(int dx=-half;dx<=half;dx++){
                if(cy+dy<0||cy+dy>=HEIGHT)continue;
                double d=Math.sqrt(dx*dx*scale*scale+dy*dy)/r;
                if(d>1.26)continue;
                int k=(cy+dy)*WIDTH+Math.floorMod(cx+dx,WIDTH);
                double floor=.57+.25*smooth(.1,.87,d);
                double rim=smooth(.71,.94,d)*smooth(1.26,.95,d);
                day[k]=0xff000000|value(day[k],mix(floor,1,smooth(.73,1,d))+rim*(.65-(dx*scale+dy)*.24/r));
            }
        }
    }
    private int giant(double lon,double y,double x,double z) {
        boolean ice=body.gas==GasKind.ICE_GIANT;
        double u=Math.atan2(Math.sin(lon-storm),Math.cos(lon-storm))*.60;
        double v=y+.24;
        double d=Math.sqrt(u*u+v*v);
        double twist=3.4*smooth(.44,.02,d);
        double q=y+(u*Math.sin(twist)+v*(Math.cos(twist)-1))*.78;
        double shear=Math.sin(24*q)*.18;
        double billow=fbm(x+shear,q*2.1,z,6,4);
        q+=.054*billow+.014*noise(x,y,z,4);
        double band=.46+.28*Math.sin(33*q+.75)+.16*Math.sin(71*q+1.2)+.082*Math.sin(140*q+billow);
        band=Math.round(9*band)/9.0;
        int low=ice?0x21325b:0x793d2a, mid=ice?0x357fb0:0xc77842, high=ice?0x84d9e8:0xffdfa6;
        int c=tint(tint(low,mid,smooth(.08,.52,band)),high,smooth(.46,.88,band));
        c=tint(c,ice?0xe5ffff:0xfff6da,smooth(.75,.96,band+billow*.38));
        double radius=d+.022*billow;
        c=tint(c,high,smooth(.214,.166,radius));
        int spot=tint(ice?0x061f64:0xb13618,ice?0x43b8ef:0xff9359,.44+.28*Math.sin(radius*104+twist+billow*5));
        c=tint(c,spot,smooth(.159,.118,radius));
        c=tint(c,high,smooth(.054,.012,radius));
        return value(c,.97+billow*.13+.035*noise(x,y,z,75));
    }

    private int weather(double lon,double x,double y,double z) {
        double turn=lon-storm-1.73;
        double u=Math.atan2(Math.sin(turn),Math.cos(turn))*.86;
        double v=y-.23;
        double d=Math.sqrt(u*u+v*v);
        double twist=4.9*smooth(.56,.015,d);
        double a=lon+(u*(Math.cos(twist)-1)-v*Math.sin(twist))/.86;
        double b=y+v*(Math.cos(twist)-1)+u*Math.sin(twist);
        double dx=Math.cos(a)*Math.sqrt(Math.max(0,1-b*b)),dz=Math.sin(a)*Math.sqrt(Math.max(0,1-b*b));
        double wind=fbm(dx,b,dz,4,3);
        double density=fbm(dx+wind*.12,b*1.64+wind*.14,dz,7,5);
        double wisps=noise(dx+wind*.09,b*2.2,dz,44);
        double coverage=smooth(.073,.535,density+wind*.18+wisps*.07);
        double eye=smooth(.27,.05,d)*(.58+.32*Math.sin(54*d-2*twist+Math.atan2(v,u)*2));
        coverage=Math.max(coverage,eye)*smooth(.018,.05,d);
        coverage=coverage<.24?0:coverage<.46?.51:coverage<.76?.78:1;
        int rgb=body.gas==null?tint(0xc4dce5,0xf6fcff,coverage):body.gas.band;
        int peak=body.gas!=null?53:body.land==Landscape.HOME?211:145;
        return (int)(peak*coverage)<<24|rgb;
    }

    private int photosphere(double x,double y,double z) {
        if (body.star==StarClass.BLACK_HOLE) return 0x020106;
        double flare=fbm(x,y,z,5.8,4);
        double cell=Math.abs(noise(x,y,z,26)+.28*noise(x,y,z,72));
        double thermal=Math.round(6*smooth(.03,.51,cell+.17*flare))/6.0;
        int color=tint(body.star.corona,body.star.color,.05+.94*thermal);
        color=tint(color,0xfffce0,Math.round(5*smooth(.03,.72,flare+thermal*.39))/5.0);
        return value(color,.90+.11*thermal+.11*flare);
    }

    /** A wraparound luminous cosmic dust lane: rich violet-sapphire-magenta-cyan filaments, warm core knots & dark dust rift. */
    static int[] milkyWay() {
        var sky=new PlanetMap(new Seed(0x52d0997L,null,null,StarClass.BLUE_WHITE,0));
        int[] rgb=new int[WIDTH*HEIGHT];
        for(int j=0;j<HEIGHT;j++)for(int i=0;i<WIDTH;i++){
            double a=i*Math.TAU/WIDTH, x=Math.cos(a), z=Math.sin(a), y=2.0*j/HEIGHT-1;
            double warp=sky.fbm(x+1.3,y,z-.9,2.4,4);
            double f=sky.fbm(x+warp*.18,y+warp*.14,z-warp*.16,3.2,6);
            double knots=sky.fbm(z-warp*.14,y,x+warp*.18,7.8,5);
            double ridge=Math.clamp(1-Math.abs(sky.fbm(z,y+warp*.20,x,6.5,5))*1.45,0,1);
            double latitude=y+.20*f+.085*Math.sin(a*3);
            double riftDist=Math.abs(latitude+knots*.18+.035*Math.sin(a*5));
            double dust=smooth(.024,.175,riftDist);
            double rim=smooth(.03,.11,riftDist)*(1-smooth(.11,.22,riftDist));
            double env=smooth(.98,.08,Math.abs(latitude))*smooth(1,.76,Math.abs(y));
            double density=(.36+.56*Math.max(0,f+.5)+.44*Math.max(0,knots+.4)+.30*ridge*ridge);
            double alpha=env*(.24+.76*dust)*density;
            int c=tint(0x1b36a6,0x7628d4,.45+f*.75);
            c=tint(c,0xc83a9e,smooth(.15,.72,f+knots*.55)*.62);
            c=tint(c,0x28d6f4,smooth(.42,.88,ridge+rim*.55)*.54);
            c=tint(c,0xf6b45e,smooth(.42,.86,(f+.5)*(knots+.5)*dust)*.52);
            // The vanilla texture shader discards alpha below .1. Encode the faint dust in RGB.
            rgb[j*WIDTH+i]=0xff000000|tint(0x03040b,c,Math.clamp(alpha,0,1)*.66);
        }
        return rgb;
    }
}
