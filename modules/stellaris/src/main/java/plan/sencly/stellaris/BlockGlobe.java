package plan.sencly.stellaris;

import java.util.ArrayList;
import java.util.List;

/**
 * Exposed faces of a block-built globe. Each column has one contiguous span, so
 * finding its two ends along all three axes gives the shell without filling a volume.
 * The same seed maps are used on the UV sphere at a distance and on the steps up close.
 */
final class BlockGlobe {
    private BlockGlobe() {}

    static final int HALF=24;
    private static final double RADIUS=HALF+.33;
    private static final double UNIT=1.0/(HALF+.5);
    static final List<Face> SHELL=generate();

    record Point(float x,float y,float z,float u,float v) {}
    record Face(int axis,int side,float plane,float nx,float ny,float nz,float u,float v,
                Point a,Point b,Point c,Point d) {
        boolean inView(float x,float y,float z) {
            return side*(axis==0?x:axis==1?y:z)>plane;
        }
    }

    // At the longitude cut choose the copy of each texture corner nearest its cell.
    private static Point point(int axis,double a,double b,double c,double anchor) {
        double x=axis==0?a:axis==1?c:b;
        double y=axis==0?b:axis==1?a:c;
        double z=axis==0?c:axis==1?b:a;
        double u=Math.atan2(z,x)/Math.TAU;
        u+=Math.rint(anchor-u);
        double v=.5-Math.atan2(y,Math.hypot(x,z))/Math.PI;
        return new Point((float)(x*UNIT),(float)(y*UNIT),(float)(z*UNIT),(float)u,(float)v);
    }

    // Constant UVs on a block cloud must hit texel centres. At a texture boundary
    // perspective interpolation could otherwise alternate between sky and cloud.
    private static float sample(float uv,int size) {
        return (Math.clamp((int)(uv*size),0,size-1)+.5f)/size;
    }

    private static List<Face> generate() {
        var result=new ArrayList<Face>();
        for(int axis=0;axis<3;axis++) for(int side=-1;side<=1;side+=2) {
            for(int j=-HALF;j<=HALF;j++) for(int i=-HALF;i<=HALF;i++) {
                double depth=RADIUS*RADIUS-i*i-j*j;
                if (depth<0) continue;
                int block=(int)Math.sqrt(depth);
                double plane=(block+.5)*side;
                var cell=point(axis,block*side,i,j,.5);
                float inv=1/(float)Math.sqrt(cell.x*cell.x+cell.y*cell.y+cell.z*cell.z);
                double left=i-.5*side,right=i+.5*side;
                result.add(new Face(axis,side,(float)(Math.abs(plane)*UNIT),cell.x*inv,cell.y*inv,cell.z*inv,
                    sample(cell.u,PlanetMap.WIDTH),sample(cell.v,PlanetMap.HEIGHT),
                    point(axis,plane,left,j-.5,cell.u),point(axis,plane,right,j-.5,cell.u),
                    point(axis,plane,right,j+.5,cell.u),point(axis,plane,left,j+.5,cell.u)));
            }
        }
        return List.copyOf(result);
    }
}
