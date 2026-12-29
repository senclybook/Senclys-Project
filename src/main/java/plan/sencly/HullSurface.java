package plan.sencly;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static java.lang.Math.*;
import static plan.sencly.HullMesh.*;

/**
 * Bake the visible quads once for each state of the construction jig. The last plate fitted
 * owns a shared surface. Cut earlier ones at pixel boundaries instead of adding a depth bias.
 * The scratch grid is discarded before rendering, and never allocated per entity or per frame.
 */
final class HullSurface {
    private static final int W=128, H=80, D=176, SLAB=W*H;
    private final byte[] solid=new byte[SLAB*D], seen=new byte[SLAB*D];
    private final boolean[] mask=new boolean[D*D];

    private static int at(int x,int y,int z){
        return x+W/2+(y+1)*W+(z+D/2)*SLAB;
    }

    void fill(int x,int y,int z,int X,int Y,int Z,int stage){
        for(int k=z;k<Z;k++)for(int j=y;j<Y;j++){
            for(int i=at(x,j,k),end=i+X-x;i<end;i++){
                if(solid[i]==0)solid[i]=(byte)(stage+1);
            }
        }
    }

    Face[] bake(List<Face> faces,int stage){
        Arrays.fill(seen,(byte)0);
        List<Face> visible=new ArrayList<>();
        for(int i=faces.size()-1;i>=0;i--){
            Face f=faces.get(i);
            if(f.stage()<=stage)clip(f,visible,stage+1);
        }
        return visible.reversed().toArray(Face[]::new);
    }

    private static int stride(V v){
        return round(v.x()+v.y()*W+v.z()*SLAB);
    }

    private void clip(Face f,List<Face> out,int through){
        var a=f.a().pos().mul(16);
        var w=f.b().pos().mul(16).minus(a);
        var h=f.d().pos().mul(16).minus(a);
        var n=f.normal();
        // Retain the actual bevels and the thin, offset window/marking decals.
        if(abs(n.x())+abs(n.y())+abs(n.z())>1.0001f
                || !f.c().pos().minus(f.d().pos()).mul(16).equals(w)
                || a.x()!=rint(a.x())||a.y()!=rint(a.y())||a.z()!=rint(a.z())){
            out.add(f);return;
        }
        int width=round(abs(w.x())+abs(w.y())+abs(w.z()));
        int height=round(abs(h.x())+abs(h.y())+abs(h.z()));
        V right=w.mul(1f/width), up=h.mul(1f/height);
        int x0=(int)floor(a.x()+.5*(right.x()+up.x()+n.x()));
        int y0=(int)floor(a.y()+.5*(right.y()+up.y()+n.y()));
        int z0=(int)floor(a.z()+.5*(right.z()+up.z()+n.z()));
        int start=at(x0,y0,z0),du=stride(right),dv=stride(up);
        int bit=1<<(n.x()>0?0:n.x()<0?1:n.y()>0?2:n.y()<0?3:n.z()>0?4:5);
        boolean overlap=false,any=false;
        for(int y=0;y<height;y++)for(int x=0;x<width;x++){
            int i=start+x*du+y*dv;
            boolean outside=solid[i]==0||solid[i]>through;
            boolean free=(seen[i]&bit)==0;
            overlap|=outside&&!free;
            mask[y*width+x]=outside&&free;
            any|=outside&&free;
            seen[i]|=(byte)bit;
        }
        if(!any)return;
        if(!overlap){out.add(f);return;}
        for(int y=0;y<height;y++)for(int x=0;x<width;x++){
            if(!mask[y*width+x])continue;
            int end=x+1,bottom=y+1;
            while(end<width&&mask[y*width+end])end++;
            rows:while(bottom<height){
                for(int u=x;u<end;u++)if(!mask[bottom*width+u])break rows;
                bottom++;
            }
            for(int row=y;row<bottom;row++)Arrays.fill(mask,row*width+x,row*width+end,false);
            float u=x/(float)width,U=end/(float)width,v=y/(float)height,V=bottom/(float)height;
            out.add(new Face(point(f,u,v),point(f,U,v),point(f,U,V),point(f,u,V),n,f.color(),f.stage()));
        }
    }

    private static Point point(Face f,float u,float v){
        var a=f.a().pos();
        var s=f.b().pos().minus(a).mul(u);
        var t=f.d().pos().minus(a).mul(v);
        V p=new V(a.x()+s.x()+t.x(),a.y()+s.y()+t.y(),a.z()+s.z()+t.z());
        return new Point(p,f.a().u()+(f.b().u()-f.a().u())*u,f.a().v()+(f.d().v()-f.a().v())*v);
    }
}
