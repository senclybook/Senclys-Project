package plan.sencly.stellaris;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.Random;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.phys.Vec3;
import plan.sencly.SectorAtlas;
import plan.sencly.stellaris.StarspaceMath.Body;
import static plan.sencly.stellaris.StellarRenderer.flush;
import static plan.sencly.stellaris.StellarRenderer.quads;

/** Analytic limb and orbital geometry in camera-relative space. */
final class SpaceSky {
    private SpaceSky() {}
    static final float COS_TILT=(float)Math.cos(.40), SIN_TILT=(float)Math.sin(.40);
    private static final Vec3 UP=new Vec3(0,1,0), EAST=new Vec3(1,0,0);
    private static final int STEPS=128;
    private static final double[] COS=new double[STEPS+1], SIN=new double[STEPS+1];
    static {
        for (int i=0;i<=STEPS;i++) {
            COS[i]=Math.cos(i*Math.TAU/STEPS);
            SIN[i]=Math.sin(i*Math.TAU/STEPS);
        }
    }
    record Frame(PoseStack.Pose pose,Vec3 c,double r,Vec3 eye,Vec3 sun,double time) {}
    private static int argb(int rgb,double a) {
        return Math.clamp((int)(a*255),0,255)<<24|(rgb&0xffffff);
    }
    private static int color(int a,int b,double f) {
        int k=Math.clamp((int)(f*256),0,256), h=256-k;
        return ((((a&0xff00ff)*h+(b&0xff00ff)*k)>>>8)&0xff00ff) |
            ((((a&0xff00)*h+(b&0xff00)*k)>>>8)&0xff00);
    }
    private static void vertex(VertexConsumer v,PoseStack.Pose pose,Vec3 p,int argb) {
        v.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(argb);
    }
    static void quad(VertexConsumer v,PoseStack.Pose pose,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int near,int far) {
        vertex(v,pose,a,near);vertex(v,pose,b,near);vertex(v,pose,c,far);vertex(v,pose,d,far);
    }

    private static Vec3 tangent(Vec3 axis) {
        return axis.cross(Math.abs(axis.y)>.98?EAST:UP).normalize();
    }

    private static Vec3 galactic(double lon,double lat) {
        double y=Math.sin(lat),z=Math.cos(lat)*Math.sin(lon),x=Math.cos(lat)*Math.cos(lon);
        return new Vec3(.838*x-.546*y,.546*x+.838*y,z);
    }
    private record Star(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int tint,boolean flare) {}
    private static final Star[] STARS=starField();
    private static Star[] starField() {
        Random rng=new Random(0x5e4c7a2b11L);
        int[] spectrum={0xd4f4ff,0xffe4bb,0xb0c9ff,0xffffff,0xe3d9ff,0x91cfff};
        var stars=new Star[2304];
        for(int i=0;i<stars.length;i++) {
            double lat=i<1520?Math.asin(rng.nextDouble()*2-1):rng.nextGaussian()*.112;
            Vec3 p=galactic(rng.nextDouble()*Math.TAU,lat);
            double magnitude=rng.nextDouble();
            boolean flare=magnitude>.977;
            double size=.00084+Math.pow(magnitude,6)*.00245;
            Vec3 u=tangent(p);
            int rgb=spectrum[rng.nextInt(spectrum.length)];
            Vec3 centre=p.scale(48),right=u.scale(48*size), up=p.cross(right);
            stars[i]=new Star(centre.add(right),centre.add(up),centre.subtract(right),centre.subtract(up),
                argb(rgb,.46+.54*magnitude),flare);
        }
        return stars;
    }

    private static void skyPoint(BufferBuilder out,PoseStack.Pose pose,int i,int j) {
        double u=i/96.0,v=j/16.0;
        var p=galactic(u*Math.TAU,(v-.5)*.77).scale(52);
        out.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setUv((float)u,(float)v).setColor(-1);
    }
    static void stars(PoseStack.Pose pose,DynamicTexture galaxy) {
        if(galaxy!=null) {
            var milky=quads(galaxy);
            for(int i=0;i<96;i++) for(int j=0;j<16;j++) {
                skyPoint(milky,pose,i,j); skyPoint(milky,pose,i+1,j);
                skyPoint(milky,pose,i+1,j+1); skyPoint(milky,pose,i,j+1);
            }
            flush(milky);
        }
        var out=quads(null);
        for(var star:STARS) {
            if(star.flare) {
                Vec3 p=star.a.lerp(star.c,.5),u=star.a.subtract(p),v=star.b.subtract(p);
                for(int sign=-1;sign<=1;sign+=2) {
                    Vec3 a=u.scale(.35),b=v.scale(.35);
                    var tip=p.add(v.scale(sign*4.8));
                    quad(out,pose,p.add(a),p.subtract(a),tip,tip,argb(star.tint,.8),argb(star.tint,0));
                    tip=p.add(u.scale(sign*3.6));
                    quad(out,pose,p.add(b),p.subtract(b),tip,tip,argb(star.tint,.8),argb(star.tint,0));
                }
            }
            quad(out,pose,star.a,star.b,star.c,star.d,star.tint,star.tint);
        }
        flush(out);
    }

    static void orbits(PoseStack.Pose pose,Body star,List<Body> bodies,Vec3 observer) {
        var out=quads(null);
        var survey=FlightChart.instruments;
        for(var b:bodies) {
            if(b.star()) continue;
            boolean current=b.landable() && survey!=null && survey.course()==SectorAtlas.slot(b.dimensionId());
            int rgb=current?0x6be8fd:0x6f9ec2;
            Vec3 prev=null;
            double last=0;
            for(int i=0;i<=256;i++) {
                var q=StarspaceMath.orbitPoint(star,b,Math.TAU*i/256);
                var delta=new Vec3(q.x(),q.y(),q.z()).subtract(observer);
                double distance=delta.length();
                Vec3 point=delta.scale(46/Math.max(distance,1));
                if(prev!=null && prev.dot(point)>0) {
                    double alpha=Math.clamp((Math.min(distance,last)-170)/700,0,1)*(current?.60:.36);
                    var normal=prev.cross(point).normalize().scale(current?.096:.079);
                    int tint=argb(rgb,alpha);
                    quad(out,pose,prev,point,point.add(normal),prev.add(normal),tint,rgb);
                    quad(out,pose,prev,point,point.subtract(normal),prev.subtract(normal),tint,rgb);
                }
                last=distance;
                prev=point;
            }
        }
        flush(out);
    }

    /** Tangency of a finite-distance view ray to each atmospheric shell. At close range the
     * visible horizon is in front of the equator, so a flat disc would shrink into the planet. */
    private static Vec3 rim(Frame f,Vec3 direction,double ratio) {
        double radius=f.r*ratio;
        double cosine=Math.min(.998,radius/f.c.length());
        return f.c.add(f.eye.scale(radius*cosine)).add(direction.scale(radius*Math.sqrt(1-cosine*cosine)));
    }
    // Each projected ring is a bundle of rays with the same impact parameter. The first
    // samples intersect the scattering layer and the last ones skim its thinner outer edge.
    private static final double[] AIR_RADII={.968,.988,1.002,1.009,1.016,1.026,1.044,1.085};
    private static final double[] AIR_ALPHA={0,.35,.79,.66,.45,.19,.054,0};
    private static final double[] AIR_WHITE={0,.05,.33,.49,.18,.03,0,0};
    private static final double[] FRESNEL=new double[AIR_RADII.length];
    static {
        for(int k=0;k<FRESNEL.length;k++) {
            double ratio=Math.min(AIR_RADII[k]/1.016,1);
            double cosine=Math.sqrt(1-ratio*ratio);
            FRESNEL[k]=.04+.96*Math.pow(1-cosine,3);
        }
    }
    static void limb(Frame f,Body b) {
        var u=tangent(f.eye);
        var v=f.eye.cross(u);
        var out=quads(null);
        int sky=b.gasGiant()?b.atmoRgb():color(b.atmoRgb(),0x2c93ff,.49);
        int n=AIR_RADII.length;
        Vec3[] previous=new Vec3[n], edge=new Vec3[n];
        int[] prev=new int[n], colors=new int[n];
        int step=f.r/f.c.length()<.03?4:1;
        for(int i=0;i<=STEPS;i+=step) {
            var axis=u.scale(COS[i]).add(v.scale(SIN[i]));
            double sun=rim(f,axis,1).subtract(f.c).normalize().dot(f.sun);
            double light=Math.clamp(.18+sun*1.74,0,1);
            int scatter=color(sky,0xffaa51,Math.max(0,1-Math.abs(sun)*4));
            for(int k=0;k<n;k++) {
                edge[k]=rim(f,axis,AIR_RADII[k]);
                colors[k]=argb(color(scatter,0xf7ffff,AIR_WHITE[k]),light*FRESNEL[k]*AIR_ALPHA[k]);
                if (i==0 || k==0 || (colors[k]|prev[k]|colors[k-1]|prev[k-1])>>>24==0) continue;
                vertex(out,f.pose,previous[k-1],prev[k-1]);
                vertex(out,f.pose,edge[k-1],colors[k-1]);
                vertex(out,f.pose,edge[k],colors[k]);
                vertex(out,f.pose,previous[k],prev[k]);
            }
            var swap=previous;previous=edge;edge=swap;
            var tmp=prev;prev=colors;colors=tmp;
        }
        flush(out);
    }

    private record Band(double start,double end,int inner,int outer,double alpha) {}
    private static final Band[] DUST={
        new Band(1.205,1.338,0x978570,0xf0dfb6,.33),
        new Band(1.344,1.505,0xdbd5c2,0xb99c82,.72),
        new Band(1.515,1.759,0xffecb9,0xfff8e4,.94),
        new Band(1.817,1.963,0xdcb891,0xe9f2fe,.75),
        new Band(1.976,2.084,0xadb2c0,0xcdd8ef,.37)};
    private static final Band[] PLASMA={
        new Band(1.13,1.32,0xfffef2,0xffd166,.97),
        new Band(1.32,1.74,0xffd569,0xff7729,.91),
        new Band(1.74,2.15,0xff792c,0x8d4460,.67),
        new Band(2.15,2.72,0x98507c,0x5b58c8,.48),
        new Band(2.72,3.17,0x6f5fe1,0x0e3870,.2)};

    static void rings(Frame f,Body b,boolean neutron,boolean front) {
        var out=quads(null);
        if (b.blackHole() || b.gasGiant()) disc(out,f,b,front);
        if (b.blackHole() || neutron) jets(out,f,front);
        if (b.star()) {
            if (b.blackHole() && front) {
                halo(out,f,.989,1.002,0x98350e,0xfffcdb,.25,1);
                halo(out,f,1.002,1.024,0xffffff,0xfff6bb,1,1);
                halo(out,f,1.024,1.060,0xffaf43,0x5c1707,.95,.18);
                halo(out,f,1.060,1.073,0xff9c48,0xffedac,.5,.99);
                halo(out,f,1.073,1.097,0xffedac,0xff8318,.99,.52);
                halo(out,f,1.097,1.345,0xff7920,0x772164,.52,0);
            } else if (!b.blackHole() && !front) {
                halo(out,f,.978,1.088,0xffef9a,b.coreRgb(),.94,.39);
                halo(out,f,1.088,1.29,b.coreRgb(),b.bandRgb(),.39,.12);
                halo(out,f,1.29,1.73,b.bandRgb(),b.bandRgb(),.12,0);
                prominences(out,f,b);
            }
        }
        flush(out);
    }

    private static void halo(VertexConsumer out,Frame f,double a,double b,int ca,int cb,double fa,double fb) {
        Vec3 u=tangent(f.eye),v=f.eye.cross(u);
        Vec3 last=u;
        for(int i=1;i<=STEPS;i++) {
            Vec3 next=u.scale(COS[i]).add(v.scale(SIN[i]));
            // Tangent-plane expansion also works when the observer is within the outer corona.
            Vec3 inner=rim(f,last,1), end=rim(f,next,1);
            double radius=f.r*Math.sqrt(Math.max(.001,1-f.r*f.r/f.c.lengthSqr()));
            quad(out,f.pose,inner.add(last.scale(radius*(a-1))),end.add(next.scale(radius*(a-1))),
                end.add(next.scale(radius*(b-1))),inner.add(last.scale(radius*(b-1))),argb(ca,fa),argb(cb,fb));
            last=next;
        }
    }

    private static void prominences(VertexConsumer out,Frame f,Body b) {
        if (f.r/f.c.length()<.027) return;
        Vec3 u=tangent(f.eye),v=f.eye.cross(u);
        // Sparse, broken arches made of sparks on the same grid as the stellar surface.
        double step=f.r/40;
        for(int n=0;n<4;n++) {
            double phase=f.time*.018+n*4.88;
            double angle=n*2.39996+f.time*.0008;
            double size=.05+.21*Math.pow(.5+.5*Math.sin(phase),2);
            double dx=Math.cos(angle),dy=Math.sin(angle);
            double horizon=f.r*Math.sqrt(Math.max(.001,1-f.r*f.r/f.c.lengthSqr()));
            var centre=f.c.add(f.eye.scale(f.r*f.r/f.c.length()));
            for(int i=0;i<=24;i++) {
                double t=i/24.0;
                double h=horizon+f.r*(size*Math.sin(.92*Math.PI*t)-.028);
                double along=f.r*((t-.5)*.29+.055*Math.sin(t*5+phase));
                if (i>14 && (i+n)%4==0) continue;
                double x=Math.round((dx*h-dy*along)/step)*step;
                double y=Math.round((dx*along+dy*h)/step)*step;
                var p=centre.add(u.scale(x)).add(v.scale(y));
                var w=u.scale(step*.54);var a=v.scale(step*.54);
                int c=argb(color(b.bandRgb(),b.coreRgb(),1-t),.92-t*.59);
                quad(out,f.pose,p.add(w).add(a),p.subtract(w).add(a),
                    p.subtract(w).subtract(a),p.add(w).subtract(a),c,c);
            }
        }
    }

    private static Vec3 radial(int i) {
        return new Vec3(COS[i],SIN[i]*SIN_TILT,SIN[i]*COS_TILT);
    }
    private static final double[] RING_STEPS={0,.055,.15,.21,.30,.42,.49,.56,.68,.81,.86,.95,1};
    private static final double[] DENSITY={.52,.75,.93,.63,.89,.76,1,.87,.79,.93,.48,.87,.61};

    /** Evaluate shadows at the corners, not once per band. Both the inner and outer edges of
     * each strip cross the penumbra at different longitudes. */
    private static int ringColor(Frame f,Body body,Band band,double r,int k,Vec3 direction,double theta) {
        double t=RING_STEPS[k];
        int rgb=color(band.inner,band.outer,t);
        if (body.blackHole()) {
            double phase=theta-f.time*.027/Math.pow(r,1.5);
            double swirl=phase*3+Math.log(r)*19;
            double knot=.5+.5*Math.sin(swirl+.64*Math.sin(phase*7));
            double glow=knot*knot*knot*(.71+.29*Math.sin(phase*12+swirl));
            rgb=color(rgb,0xffedc5,glow*.51);
            double fade=Math.clamp((3.17-r)*2.8,0,1);
            return argb(rgb,band.alpha*fade*(.74+.26*glow));
        }
        double sun=direction.dot(f.sun);
        double d=r*Math.sqrt(Math.max(0,1-sun*sun));
        double shade=sun<0?Math.clamp((d-.946)/.108,0,1):1;
        shade=shade*shade*(3-2*shade);
        double density=DENSITY[k];
        if (r<1.32) density*=Math.clamp((r-1.205)*10,0,1);
        if (r>2) density*=Math.clamp((2.084-r)*15,0,1);
        rgb=color(rgb,body.atmoRgb(),.39);
        rgb=color(0x090c19,color(rgb,0xffffff,(density-.6)*.39),.054+.946*shade);
        return argb(rgb,band.alpha*density);
    }

    private static void disc(VertexConsumer out,Frame f,Body b,boolean front) {
        var bands=b.blackHole()?PLASMA:DUST;
        int stride=f.r/f.c.length()>.027?1:4;
        for(int i=0;i<STEPS;i++) {
            var a=radial(i);
            var z=radial(i+1);
            if ((a.add(z).dot(f.eye)>=0)!=front) continue;
            for(var band:bands) {
                Vec3 pa=null,pz=null;
                int ca=0,cz=0;
                for (int k=0;k<RING_STEPS.length;k+=stride) {
                    double radius=band.start+RING_STEPS[k]*(band.end-band.start);
                    Vec3 na=f.c.add(a.scale(radius*f.r)),nz=f.c.add(z.scale(radius*f.r));
                    int ra=ringColor(f,b,band,radius,k,a,i*Math.TAU/STEPS);
                    int rz=ringColor(f,b,band,radius,k,z,(i+1)*Math.TAU/STEPS);
                    if (k!=0) {
                        vertex(out,f.pose,pa,ca);vertex(out,f.pose,pz,cz);
                        vertex(out,f.pose,nz,rz);vertex(out,f.pose,na,ra);
                    }
                    pa=na;pz=nz;ca=ra;cz=rz;
                }
            }
        }
    }

    private static final double[] BEAM_WIDTH={0,.11,.23,.45,.7,1};
    private static final double[] BEAM_LIGHT={1,.95,.75,.39,.14,0};
    private static final int[] BEAM_TINT={0xffffff,0xe6ffff,0x91eaff,0x589cff,0x6048ff,0x8832fc};
    private static void jets(VertexConsumer out,Frame f,boolean front) {
        var axis=new Vec3(0,COS_TILT,-SIN_TILT);
        Vec3 across=axis.cross(f.eye).normalize();
        if (across.lengthSqr()<.01) return;
        for (int sign=-1;sign<=1;sign+=2) {
            if ((axis.dot(f.eye)*sign>=0)!=front) continue;
            var pole=axis.scale(sign);
            double pulse=.86+.14*Math.sin(f.time*.22);
            Vec3 last=null;
            double lastSize=0,lastLight=0;
            // A narrow bright spine, wider blue sheath and outward moving knots.
            for (int j=0;j<=28;j++) {
                double t=j/28.0;
                double wave=Math.sin(t*26-f.time*.17);
                double knot=wave*wave*wave*wave;
                double size=f.r*(.15+t*.27)*(.94+.1*knot);
                double light=(1-t)*(.82+.18*knot)*pulse;
                Vec3 point=f.c.add(pole.scale(f.r*(1.08+t*4.35)));
                if (j>0) for (int side=-1;side<=1;side+=2) {
                    for(int k=0;k<BEAM_WIDTH.length-1;k++) {
                        double a=BEAM_WIDTH[k]*side,z=BEAM_WIDTH[k+1]*side;
                        vertex(out,f.pose,last.add(across.scale(lastSize*a)),argb(BEAM_TINT[k],BEAM_LIGHT[k]*lastLight));
                        vertex(out,f.pose,point.add(across.scale(size*a)),argb(BEAM_TINT[k],BEAM_LIGHT[k]*light));
                        vertex(out,f.pose,point.add(across.scale(size*z)),argb(BEAM_TINT[k+1],BEAM_LIGHT[k+1]*light));
                        vertex(out,f.pose,last.add(across.scale(lastSize*z)),argb(BEAM_TINT[k+1],BEAM_LIGHT[k+1]*lastLight));
                    }
                }
                last=point;lastSize=size;lastLight=light;
            }
        }
    }
}
