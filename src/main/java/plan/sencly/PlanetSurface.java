package plan.sencly;

import java.util.List;
import plan.sencly.SectorAtlas.Landscape;
import plan.sencly.SectorAtlas.Planet;
import plan.sencly.SectorAtlas.Vein;

/** Stateless, border-continuous relief and prospecting map. All coordinates here are world coordinates. */
public final class PlanetSurface {
    private PlanetSurface(){}
    public static final int LANDING_X=8,LANDING_Z=8,LANDING_Y=84,SEA=63;
    private static final int[] MARK_X={25,-22,8,36,-38,22,-43,43};
    private static final int[] MARK_Z={7,15,-33,-28,-21,47,36,32};
    public record Point(int x,int z){}
    public static Point near(Planet planet,int index){
        int x=MARK_X[index%MARK_X.length],z=MARK_Z[index%MARK_Z.length];
        int n=(int)(planet.terrain()&3L);
        for(int i=0;i<n;i++){int old=x;x=-z;z=old;}
        return new Point(LANDING_X+x,LANDING_Z+z);
    }
    public static long field(long salt,int x,int z){
        return SectorAtlas.mix(salt+(long)x*341873128712L+(long)z*132897987541L);
    }
    private static double sample(long salt,int x,int z){
        return (field(salt,x,z)>>>11)*0x1.0p-52-1;
    }
    private static double mix(double a,double b,double w){return a+(b-a)*w;}
    private static double blend(double fraction){
        double t=Math.clamp(fraction,0,1);return t*t*(3-2*t);
    }
    static double noise(long salt,double x,double z){
        int a=(int)Math.floor(x), b=(int)Math.floor(z);
        double fx=blend(x-a),fz=blend(z-b);
        return mix(mix(sample(salt,a,b),sample(salt,a+1,b),fx),
            mix(sample(salt,a,b+1),sample(salt,a+1,b+1),fx),fz);
    }
    public static int height(Planet planet,int x,int z){
        double radius=Math.hypot(x-LANDING_X,z-LANDING_Z);
        if(radius<14)return LANDING_Y;
        long key=planet.terrain();
        double broad=noise(key,x/106.0,z/106.0);
        double mid=noise(key+193,x/40.0,z/38.0),fine=noise(key+205,x/12.0,z/12.0);
        double ridge=1-Math.abs(noise(key-85,(x+fine*3)/53,(z+mid*6)/63));
        double raw=switch(planet.landscape()){
            case RIFT -> 76+broad*23+mid*10+fine*2-35*Math.pow(ridge,9);
            case GLACIER -> 69+16*broad+24*ridge*ridge+9*mid+3*fine;
            case SALT -> 61+Math.max(0,broad+.18)*26+7*mid+1.3*fine;
            case BASALT -> 78+Math.floor((broad*25+mid*14+ridge*22)/5.0)*5+fine*2;
            case MESA -> 66+38*blend(broad*1.55+.5)+9*mid+2*fine+10*ridge;
            case TUNDRA -> 70+12*broad+8*mid+14*ridge*ridge+fine*2;
            case HOME -> LANDING_Y;
        };
        // A low-gradient apron lets an unloaded return ship settle even in a canyon biome.
        raw=mix(LANDING_Y,mix(Math.clamp(raw,74,91),raw,blend((radius-55)/45)),blend((radius-14)/34));
        return Math.clamp((int)Math.round(raw),20,186);
    }
    public static boolean hasWater(Planet p){
        return p.landscape()==Landscape.TUNDRA||p.landscape()==Landscape.SALT||p.landscape()==Landscape.GLACIER;
    }
    public static int floor(Planet planet,int x,int z){
        int y=height(planet,x,z);
        return hasWater(planet)?Math.max(SEA,y):y;
    }
    /** A prospect is a durable deposit, never a loose ore drop spawned once per chunk load. */
    public static Vein vein(Planet p,int x,int z){
        if(p.home())return null;
        var deposits=p.minerals();
        int dx=x-LANDING_X,dz=z-LANDING_Z;
        if(Math.abs(dx)<=60&&Math.abs(dz)<=60){
            if(Math.abs(dx)<15&&Math.abs(dz)<15)return null;
            for(int i=0;i<deposits.size();i++){
                var point=near(p,i);
                if(point.x==x&&point.z==z)return deposits.get(i);
            }
            return null;
        }
        int cx=Math.floorDiv(x,56),cz=Math.floorDiv(z,56);
        long key=field(p.terrain()+17,cx,cz);
        int ox=Math.floorMod(x,56)-8-(int)((key>>>8)%40);
        int oz=Math.floorMod(z,56)-8-(int)((key>>>16)%40);
        if((ox==0&&oz==0)||(ox==3&&oz==1&&(key&1)==0)||(ox==-2&&oz==2&&(key&3)==0)){
            int n=(int)((key>>>24)%(deposits.size()+2));
            return deposits.get(n>=deposits.size()?0:n);
        }
        return null;
    }
    public static List<Vein> band(Planet planet){return planet.minerals();}
}
