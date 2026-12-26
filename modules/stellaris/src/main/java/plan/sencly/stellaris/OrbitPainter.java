package plan.sencly.stellaris;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.world.phys.Vec3;
import plan.sencly.*;

/** Orbital panels and attachment points are drawn from the same paid sockets as the server energy model. */
final class OrbitPainter{
    private OrbitPainter(){}
    private static final int STEEL=0x405b73,BRASS=0xc18752,SOLAR=0x265781,
        COVER=0x8ecbf7,LAMP=0x62fff1,HOT=0xffb456,FAULT=0xf36b54,DARK=0x314355;

    private record Frame(VertexConsumer out,PoseStack.Pose frame,Vec3 center,Vec3 toEye,Vec3 right,Vec3 up,
                         double scale,boolean near,boolean fine){
        void point(Vec3 p,int tint,float alpha){
            out.addVertex(frame,(float)(center.x+p.x*scale),(float)(center.y+p.y*scale),(float)(center.z+p.z*scale))
                .setColor((tint>>16)&255,(tint>>8)&255,tint&255,(int)(alpha*255));
        }
        boolean visible(Vec3 p){return (p.dot(toEye)>=0)==near;}
        void strip(Vec3 a,Vec3 b,Vec3 normal,int tint,float alpha){
            Vec3 side=normal;
            if(b.subtract(a).cross(side).dot(toEye)<0)side=side.scale(-1);
            point(a.subtract(side),tint,alpha);point(b.subtract(side),tint,alpha);
            point(b.add(side),tint,alpha);point(a.add(side),tint,alpha);
        }
        void beam(Vec3 a,Vec3 b,double width,int tint,float alpha){
            var side=toEye.cross(b.subtract(a));
            if(side.lengthSqr()<.000001)return;
            strip(a,b,side.normalize().scale(width),tint,alpha);
        }
        void dot(Vec3 p,double width,int tint,float alpha){
            var v=up.scale(width);
            strip(p.subtract(v),p.add(v),right.scale(width),tint,alpha);
        }
        void render(OrbitView.Track ring,double game){
            final boolean lit=ring.online();
            double size=ring.radius();
            int rail=lit?STEEL:DARK;
            int glow=lit?LAMP:STEEL;
            if(!ring.vertices().isEmpty()){
                for(var node:ring.vertices().values()){
                    double theta=ring.angle(node.socket(),game);
                    Vec3 p=position(ring,theta,size);
                    int status=!node.complete()?HOT:node.health()<=700?FAULT:glow;
                    if(node.anchor()>=0){
                        double start=ring.angle(node.anchor(),game);
                        double delta=Math.atan2(Math.sin(theta-start),Math.cos(theta-start));
                        double done=node.paid()/(double)node.cost();
                        int n=fine?Math.max(2,(int)Math.ceil(Math.abs(delta)*15)):1;
                        Vec3 a=position(ring,start,size);
                        for(int i=1;i<=n;i++){
                            Vec3 b=position(ring,start+delta*done*i/n,size);
                            if(visible(a.lerp(b,.5))){
                                beam(a,b,fine?1.05:1.45,rail,1);
                                if(fine){
                                    Vec3 m=a.lerp(b,.5),dir=b.subtract(a).normalize();
                                    Vec3 normal=dir.cross(m).normalize();
                                    for(int sign:new int[]{-1,1}){
                                        Vec3 d=normal.scale(sign*4.3);
                                        Vec3 l=a.lerp(b,.06).add(d),h=a.lerp(b,.94).add(d);
                                        strip(l,h,normal.scale(3.6),lit?SOLAR:DARK,.93f);
                                        beam(l.add(d.scale(.82)),h.add(d.scale(.82)),.36,lit?BRASS:STEEL,1);
                                        beam(l,h,.22,lit?COVER:STEEL,.85f);
                                    }
                                    beam(a,b,.27,status,.88f);
                                }
                            }
                            a=b;
                        }
                    }
                    if(visible(p)){
                        dot(p,fine?2.7:2.0,rail,1);
                        if(fine&&lit)dot(p,3.8,status,.22f);
                        dot(p,1.28,status,1);
                    }
                }
            }
            if(ring.sails()<1)return;
            int marks=Math.min(ring.sails(),fine?256:48);
            for(int i=0;i<marks;i++){
                int band=i%3;
                double theta=i*2.3999632297+game*(.0011+.000086*band)*120/size;
                double distance=size-6+6*band;
                Vec3 p=position(ring,theta,distance);
                if(!visible(p))continue;
                int tint=lit?(i%5==0?LAMP:i%2==0?HOT:0xffffc1):STEEL;
                if(fine){
                    Vec3 ahead=position(ring,theta+.014,distance);
                    beam(p,ahead,.54,tint,.98f);
                    dot(p,1.26,tint,.24f);
                }else dot(p,.96,tint,.9f);
            }
        }
    }
    private static Vec3 position(OrbitView.Track track,double angle,double distance){
        var p=track.point(angle);
        return new Vec3(p.x()*distance,p.y()*distance,p.z()*distance);
    }
    static void draw(VertexConsumer out,PoseStack.Pose pose,int system,float x,float y,float z,float scale,
                     float dx,float dy,float dz,double game,boolean front){
        int detail=OrbitalPreferences.detail();
        if(detail==0)return;
        var tracks=OrbitView.rings(system);
        if(tracks.isEmpty())return;
        var eye=new Vec3(dx,dy,dz);
        var right=eye.cross(Math.abs(dy)>.985?new Vec3(0,0,1):new Vec3(0,1,0)).normalize();
        var frame=new Frame(out,pose,new Vec3(x,y,z),eye,right,right.cross(eye).normalize(),scale,front,detail==2&&scale>.024);
        for(var t:tracks)frame.render(t,game);
    }
}
