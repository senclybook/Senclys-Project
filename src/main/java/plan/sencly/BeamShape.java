package plan.sencly;

import net.minecraft.world.phys.Vec3;

final class BeamShape {
    interface Sink { void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color); }

    static Vec3 start(Vec3 eye,Vec3 target,float yaw,boolean rightHand) {
        double angle=Math.toRadians(yaw);
        Vec3 right=new Vec3(-Math.cos(angle),0,-Math.sin(angle));
        Vec3 forward=target.subtract(eye).normalize();
        Vec3 down=forward.cross(right).normalize();
        double near=Math.min(1,eye.distanceTo(target)*.65);
        return eye.add(forward.scale(.63*near)).add(right.scale((rightHand?.23:-.23)*near)).add(down.scale(.18*near));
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
        double scale=Math.clamp(distance/8,.45,2);
        // Camera-facing sheath, luminous filament and a travelling charge.
        strip(out,start,end,side,width,width*scale,0x70000000|tint);
        strip(out,start,end,side,width*.32,width*.38*scale,0xffecffff);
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
