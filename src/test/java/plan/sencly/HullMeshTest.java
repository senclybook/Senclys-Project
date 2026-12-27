package plan.sencly;

import java.util.List;
import static plan.sencly.HullMesh.*;

/** Every LOD must assemble in order, fit the existing berth and keep a legible outline. */
public final class HullMeshTest {
    private static Face patch(int stage,int w){
        return new Face(new Point(new V(0,0,0),0,1),new Point(new V(w/16f,0,0),1,1),
                new Point(new V(w/16f,.25f,0),1,0),new Point(new V(0,.25f,0),0,0),
                new V(0,0,1),-1,stage);
    }
    public static void main(String[] args) {
        // At step 0 the plate is whole. A raised pad covers its middle in step 1.
        // Cutting a shared surface must not stretch its UVs or eat the earlier step.
        HullSurface surface=new HullSurface();
        Face plate=patch(0,8), inset=patch(1,3);
        var stack=List.of(plate,inset);
        assert surface.bake(stack,0).length==1;
        var trimmed=surface.bake(stack,1);
        assert trimmed.length==2;
        assert trimmed[0].a().pos().x()==3/16f&&trimmed[0].a().u()==.375f;
        surface.fill(0,0,0,8,4,1,2);
        assert surface.bake(stack,2).length==0;
        int previous=0;
        for(int lod=0;lod<=2;lod++){
            var mesh=new HullMesh(lod);
            for(int stage=0;stage<=6;stage++){
                boolean fitted=false;
                for(Face f:mesh.stages[stage]){
                    assert f.stage()<=stage;
                    fitted|=f.stage()==stage;
                    var ordered=f.b().pos().minus(f.a().pos()).cross(f.d().pos().minus(f.a().pos())).unit();
                    assert ordered.x()*f.normal().x()+ordered.y()*f.normal().y()+ordered.z()*f.normal().z()>.999f;
                }
                assert fitted : stage;
            }
            int count=mesh.skin.length+mesh.lamps.length+mesh.feet.length;
            assert count>previous && count<2000 : count;
            previous=count;
            int[] stages=new int[7];
            float min=Float.MAX_VALUE,maxZ=0,maxX=0;
            for(var pass:List.of(mesh.skin,mesh.lamps,mesh.feet)){
                int last=-1;
                for(Face face:pass){
                    assert face.stage()>=last;
                    last=face.stage();
                    stages[last]++;
                    var n=face.normal();
                    assert Math.abs(n.x()*n.x()+n.y()*n.y()+n.z()*n.z()-1)<.0001;
                    for(Point p:List.of(face.a(),face.b(),face.c(),face.d())){
                        assert p.u()>=0 && p.u()<=1 && p.v()>=0 && p.v()<=1;
                        var v=p.pos();
                        assert v.y()>=0 && v.y()<5 && Math.abs(v.x())<4.5 && Math.abs(v.z())<5.5;
                        min=Math.min(min,v.y());
                        maxX=Math.max(maxX,Math.abs(v.x()));
                        maxZ=Math.max(maxZ,Math.abs(v.z()));
                    }
                }
            }
            for(int s:stages)assert s>0;
            assert maxX>3 && maxZ>4;
            if(lod>0)assert min==0 && mesh.feet.length>0;
            System.out.println("Farstar LOD "+lod+": "+count+" quads");
        }
    }
}
