package plan.sencly;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

final class BeamShape {
    // Exact emitter lens center on the 32x32 extractor / extractor_mk2 sprites (pixel 27.0, 3.5 -> [0,1]^3 model coords).
    static final float NOZZLE_X = 27.0f / 32.0f;
    static final float NOZZLE_Y = (32.0f - 3.5f) / 32.0f;
    static final float NOZZLE_Z = 0.5f;

    // Front face centres in the same 16-unit space as the baked winding, cooler and prism.
    static Vector4f aperture(int width) {
        return switch(width) {
            case 1 -> new Vector4f(.5f,12f/16,.5f/16,1);
            case 3 -> new Vector4f(.5f,12.25f/16,-4f/16,1);
            case 5 -> new Vector4f(.5f,12.5f/16,-6.5f/16,1);
            default -> throw new IllegalArgumentException("Unknown extractor head "+width);
        };
    }

    interface Sink { void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color); }

    // Third-person world-space fallback matching the extended hand/nozzle position.
    static Vec3 start(Vec3 eye,Vec3 target,float yaw,boolean rightHand) {
        double angle=Math.toRadians(yaw);
        Vec3 right=new Vec3(-Math.cos(angle),0,-Math.sin(angle));
        Vec3 forward=target.subtract(eye).normalize();
        Vec3 down=forward.cross(right).normalize();
        double near=Math.min(1,eye.distanceTo(target)*.65);
        return eye.add(forward.scale(.62*near)).add(right.scale((rightHand?.36:-.36)*near)).add(down.scale(.28*near));
    }

    /**
     * Unprojects a first-person hand nozzle screen coordinate (ndcX, ndcY) into world-relative-to-camera space
     * at depth {@code depth} in front of the camera so the beam start maps to the exact same screen pixel as the
     * 3D held model's emitter tip regardless of world FOV, aspect ratio, pitch/yaw, or view bobbing.
     */
    static Vec3 unprojectNdc(float ndcX, float ndcY, float depth, Matrix4f worldModelView, Matrix4f worldProjection) {
        float m00 = worldProjection.m00();
        float m11 = worldProjection.m11();
        if (Math.abs(m00) < 1e-5f || Math.abs(m11) < 1e-5f) return new Vec3(0, 0, -depth);
        float vx = ndcX * depth / m00;
        float vy = ndcY * depth / m11;
        Vector4f rel = new Vector4f(vx, vy, -depth, 1.0f);
        new Matrix4f(worldModelView).invert().transform(rel);
        return new Vec3(rel.x, rel.y, rel.z);
    }

    static void emit(Vec3 start,Vec3 end,Vec3 normal,double distance,double age,int period,boolean mk2,Sink out) {
        Vec3 axis=end.subtract(start).normalize();
        Vec3 u=normal.cross(Math.abs(normal.y)>.5 ? new Vec3(1,0,0) : new Vec3(0,1,0));
        Vec3 v=normal.cross(u);
        Vec3 side=axis.cross(end).normalize();
        if(side.lengthSqr()<.01) side=u;
        int tint=mk2?0xff922b:0x14e7ff;
        double pulse=Math.pow(1-age%period/period,4);
        double width=(.45+.55*Math.min(age/3,1))*(.009+.004*pulse);
        double startScale=Math.clamp(start.length()/.45,.28,1.0);
        double scale=Math.clamp(distance/8,.45,2);
        // Camera-facing sheath, luminous filament and a travelling charge.
        strip(out,start,end,side,width*startScale,width*scale,0x70000000|tint);
        strip(out,start,end,side,width*.32*startScale,width*.38*scale,0xffecffff);
        double t=age%6/6;
        strip(out,start.lerp(end,Math.max(0,t-.13)),start.lerp(end,t),side,0,width*1.25,0xde000000|tint);
        double size=scale*(.048+.026*pulse);
        strip(out,end.subtract(u.scale(size)),end.add(u.scale(size)),v,size,size,0x7a000000|tint);
        double core=size*.42;
        strip(out,end.subtract(v.scale(core)),end.add(v.scale(core)),u,core,core,0xfffff9de);
        // Short-lived chips radiate tangentially and lift away from the struck face.
        for(int i=0;i<5;i++) {
            double phase=age/5+i*.2;
            double f=phase-Math.floor(phase);
            double theta=i*2.4+Math.floor(phase)*1.7;
            Vec3 radial=u.scale(Math.cos(theta)).add(v.scale(Math.sin(theta)));
            Vec3 tip=end.add(radial.scale(size*(.6+2.3*f))).add(normal.scale(.065*f));
            strip(out,tip.subtract(radial.scale(size*.65)),tip,normal.cross(radial),size*.15,0,
                    ((int)(230*(1-f))<<24)|(i%2==0?tint:0xfff8cb));
        }
    }

    private static void strip(Sink out,Vec3 a,Vec3 b,Vec3 side,double w0,double w1,int color) {
        Vec3 x=side.scale(w0),y=side.scale(w1);
        out.quad(a.subtract(x),a.add(x),b.add(y),b.subtract(y),color);
    }
}
