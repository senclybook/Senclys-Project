package plan.sencly.stellaris;

import java.util.Arrays;
import java.util.HashSet;
import plan.sencly.PlanetSurface;
import plan.sencly.SectorAtlas;
import plan.sencly.SectorAtlas.*;

/** Pixel regressions run without a window, Minecraft, NativeImage or an OpenGL context. */
public final class PlanetMapTest {
    private static final HashSet<Integer> palettes=new HashSet<>();
    private static void check(boolean ok,String msg) { if (!ok) throw new AssertionError(msg); }

    private static void check(PlanetMap.Seed seed) {
        var result=PlanetMap.generate(seed);
        var surface=result.albedo();
        int size=512*256;
        check(surface.length==size && palettes.add(Arrays.hashCode(surface)),"dimensions or reused surface "+seed);
        int unique=(int)Arrays.stream(surface).distinct().count();
        check(seed.star()==StarClass.BLACK_HOLE ? unique==1 && surface[0]==0xff020106 : unique>128,"colour detail "+seed);
        check(Arrays.stream(surface).allMatch(c->(c>>>24)==255),"holes in opaque surface");
        check((result.clouds()!=null)==(seed.atmosphere()>250),"atmosphere threshold");
        if (result.clouds()!=null) {
            check(result.clouds().length==size && Arrays.stream(result.clouds()).anyMatch(c->(c>>>24)>36)
                && Arrays.stream(result.clouds()).anyMatch(c->(c>>>24)==0),"cloud contrast");
        }
        boolean luminous=seed.land()==Landscape.HOME || seed.land()==Landscape.RIFT;
        check((result.emission()!=null)==luminous,"night materials");
        if(luminous) {
            long count=Arrays.stream(result.emission()).filter(c->(c>>>24)>96).count();
            check(count>50 && count<size/4,"night coverage "+count);
        }
    }

    private static void shell() {
        // A closed hull: every undirected cell edge has exactly two exterior neighbours.
        var edges=new java.util.HashMap<Long,Integer>();
        int[] sides=new int[6];
        for(var face:BlockGlobe.SHELL) {
            sides[2*face.axis()+(face.side()>0?1:0)]++;
            check(face.u()*PlanetMap.WIDTH%1==.5f && face.v()*PlanetMap.HEIGHT%1==.5f,"cloud on texel boundary");
            var corners=java.util.List.of(face.a(),face.b(),face.c(),face.d());
            for(int i=0;i<4;i++) {
                var a=corners.get(i);
                var b=corners.get((i+1)%4);
                int x=point(a),y=point(b);
                check(x!=y && a.v()>=0 && a.v()<=1,"collapsed or unmapped face");
                double radius=Math.sqrt(a.x()*a.x()+a.y()*a.y()+a.z()*a.z());
                check(radius>=.95 && radius<=1.035,"protrusion beyond atmosphere");
                long key=((long)Math.min(x,y)<<32)|Math.max(x,y);
                edges.merge(key,1,Integer::sum);
            }
            var a=face.a();var b=face.b();var c=face.c();
            double ax=b.x()-a.x(),ay=b.y()-a.y(),az=b.z()-a.z();
            double bx=c.x()-a.x(),by=c.y()-a.y(),bz=c.z()-a.z();
            check((ay*bz-az*by)*a.x()+(az*bx-ax*bz)*a.y()+(ax*by-ay*bx)*a.z()>0,"inward face");
            check(face.inView(2*face.nx(),2*face.ny(),2*face.nz()) && !face.inView(0,0,0),"near side culling");
        }
        for(int n:sides) check(n==sides[0] && n>1500,"missing block shell");
        check(edges.values().stream().allMatch(n->n==2),"hole or duplicate face in globe");
    }

    private static int point(BlockGlobe.Point p) {
        int scale=2*BlockGlobe.HALF+1;
        return (Math.round(scale*p.x())+scale)<<14 | (Math.round(scale*p.y())+scale)<<7
            | (Math.round(scale*p.z())+scale);
    }

    private static void relief() {
        var p=new SectorAtlas(301).slot(1);
        var a=new PlanetRelief(p,8,8);
        var b=new PlanetRelief(p,-33,8);
        int n=PlanetRelief.SIDE, stride=64/PlanetRelief.STEP;
        check(a.covers(p,-31,0) && !a.covers(p,-33,0),"negative grid anchors");
        for(int i=0;i<a.heights.length;i+=31) {
            int x=a.left+i%n*PlanetRelief.STEP,z=a.north+i/n*PlanetRelief.STEP;
            check(a.heights[i]==PlanetSurface.floor(p,x,z)+1,"terrain height mismatch");
            if (i%n+stride<n-1 && i/n<n-1)
                check(a.heights[i]==b.heights[i+stride] && a.colors[i]==b.colors[i+stride],"terrain seam");
        }
        for(boolean cylinder: new boolean[]{false,true}) {
            a.project(8,330,8,80,cylinder);
            check(a.alpha[4*(n+1)*PlanetRelief.HALF]>190,"short view re-entry");
            for (int i=0;i<a.alpha.length;i++) {
                if (i/4%n==0 || i/4/n==0 || i/4%n==n-1 || i/4/n==n-1) check(a.alpha[i]==0,"patch outline");
                if (a.alpha[i]>0) {
                    double r=Math.hypot(a.x[i],a.z[i]);
                    double depth=cylinder ? Math.max(r,-a.y[i]) : Math.hypot(r,a.y[i]);
                    check(depth>71.99 && depth<77.61,"terrain covering near blocks");
                    double scale=a.y[i]/(a.heights[i/4]-330f);
                    double expected=a.left+i/4%n*PlanetRelief.STEP+(i%4<2?-2:2)-8;
                    check(Math.abs(a.x[i]/scale-expected)<.001,"non-horizontal terrain top");
                }
            }
            a.project(8,119,8,80,cylinder);
            check(Arrays.stream(a.alpha).allMatch(x->x==0),"landing must show actual blocks only");
        }
    }

    public static void main(String[] args) {
        shell();
        relief();
        for (var planet: Landscape.values())
            check(new PlanetMap.Seed(94231,planet,null,null,planet==Landscape.BASALT?250:251));
        for (var giant: GasKind.values()) check(new PlanetMap.Seed(99,null,giant,null,1000));
        for (var star: StarClass.values()) check(new PlanetMap.Seed(2399,null,null,star,0));
        var home=new PlanetMap.Seed(11,Landscape.HOME,null,null,1000);
        var first=PlanetMap.generate(home);
        var second=PlanetMap.generate(home);
        check(Arrays.equals(first.albedo(),second.albedo()) && Arrays.equals(first.clouds(),second.clouds())
            && Arrays.equals(first.emission(),second.emission()),"non-reproducible layers");
        check(!palettes.contains(Arrays.hashCode(first.albedo())),"seed variation");
        System.out.println("PASS: deterministic world maps, gas storms, stellar spectra, clouds and dark-side lights");
    }
}
