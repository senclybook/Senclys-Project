package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import static plan.sencly.HullMesh.*;

/** The production jig, automated freighters and piloted Farstar all use one spaceframe. */
public final class TransportHull {
    private TransportHull(){}
    public static final ResourceLocation TEXTURE = ResourceLocation.parse("sencly:textures/entity/starship_hull.png");
    private static final HullMesh[] LOD={new HullMesh(0),new HullMesh(1),new HullMesh(2)};
    private static final RenderType SKIN=RenderType.entityCutout(TEXTURE);
    private static final RenderType LIGHTS=RenderType.entityTranslucentEmissive(TEXTURE,false);
    private static final int FULL=LightTexture.FULL_BRIGHT;
    private static final RenderType PLASMA=RenderType.eyes(TEXTURE);
    private static final int[] X={-1,-1,1,1},Y={-1,1,1,-1};
    public static float u(int tile,float fraction){return HullMesh.u(tile,fraction);}
    public static float v(int tile,float fraction){return HullMesh.t(tile,fraction);}

    public static void render(PoseStack pose, MultiBufferSource buf, int light, int stage, boolean pulse, float flare){
        var mc=Minecraft.getInstance();
        float time=mc.level==null?0:mc.level.getGameTime()%1200+mc.getTimer().getGameTimeDeltaPartialTick(false);
        var m=pose.last().pose();
        double d=m.m30()*m.m30()+m.m31()*m.m31()+m.m32()*m.m32();
        renderFlight(pose,buf,light,stage,pulse,flare,time,d,true);
    }

    public static void renderFlight(PoseStack poses,MultiBufferSource out,int light,int stage,boolean pulse,
                                    float flare,float time,double distanceSquared,boolean landing){
        if(stage<0)return;
        var pose=poses.last();
        int lod=distanceSquared<36*36?2:distanceSquared<86*86?1:0;
        HullMesh mesh=LOD[lod];
        var metal=out.getBuffer(SKIN);
        draw(mesh.stages[Math.min(stage,6)],stage,metal,pose,light);
        if(landing)draw(mesh.feet,stage,metal,pose,light);
        if(stage<2)return;

        var glow=out.getBuffer(LIGHTS);
        draw(mesh.lamps,stage,glow,pose,FULL);
        if(stage<6||lod==0)return;
        float power=Mth.clamp(flare,0,1.35f);
        float size=.36f+.16f*(float)Math.pow(Math.max(0,Mth.sin(time*.204f)),8);
        for(int sign:SIGNS){
            int nav=sign>0?0xd4ff3821:0xd439ff87;
            glow(glow,pose,3.41f*sign,1.375f,-1.087f,size,nav);
            glow(glow,pose,3.41f*sign,1.375f,-.66f,size,nav);
            if(landing){
                glow(glow,pose,.97f*sign,1.69f,5.21f,.48f,0x996bffff);
                for(int end:SIGNS)glow(glow,pose,2.06f*sign,.94f,.55f*end,.48f,0x7793ffff);
            }
            if(power>0)glow(glow,pose,sign*2.5f,1.75f,-5.20f,1.26f+power*.2f,0x7754dfff);
        }
        if(power<=0)return;
        var plasma=out.getBuffer(PLASMA);
        for(int sign:SIGNS){
            float flutter=1+.046f*Mth.sin(time*1.54f+sign)+.021f*Mth.sin(time*2.78f);
            float length=power*(pulse?3.04f:1.94f)*flutter;
            drive(plasma,pose,sign*2.5f,1.75f,-5.15f,.6875f,.5f,length,pulse,lod);
            if(lod>1)drive(plasma,pose,sign*1.094f,1.594f,-3.90f,.219f,.219f,length*.55f,pulse,lod);
        }
    }

    private static void draw(Face[] list,int stage,VertexConsumer vc,PoseStack.Pose pose,int light){
        for(Face f:list){
            if(f.stage()>stage)break;
            vertex(vc,pose,f.a(),f.normal(),f.color(),light);
            vertex(vc,pose,f.b(),f.normal(),f.color(),light);
            vertex(vc,pose,f.c(),f.normal(),f.color(),light);
            vertex(vc,pose,f.d(),f.normal(),f.color(),light);
        }
    }
    private static void vertex(VertexConsumer out,PoseStack.Pose pose,Point p,V n,int color,int light){
        var at=p.pos();
        out.addVertex(pose,at.x(),at.y(),at.z()).setColor(color).setUv(p.u(),p.v())
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,n.x(),n.y(),n.z());
    }
    private static void drive(VertexConsumer out, PoseStack.Pose p,float x,float y,float z,float w,float h,
                              float length,boolean pulse,int lod){
        hot(out,p,x-w,y-h,z,-1,NOZZLE,0,1);
        hot(out,p,x-w,y+h,z,-1,NOZZLE,0,0);
        hot(out,p,x+w,y+h,z,-1,NOZZLE,1,0);
        hot(out,p,x+w,y-h,z,-1,NOZZLE,1,1);
        // Rectangular plasma cones follow the four stepped magnetic nozzle lips.
        jet(out,p,x,y,z,w*.85f,h*.84f,length,pulse?0x9d1e60ff:0x7932b0da);
        jet(out,p,x,y,z,w*.65f,h*.61f,length*.76f,pulse?0xc438bcff:0xc45de7eb);
        if(lod>1)jet(out,p,x,y,z,w*.45f,h*.36f,length*.5f,0xfaffffff);
    }
    private static void jet(VertexConsumer vc,PoseStack.Pose p,float x,float y,float z,
                            float w,float h,float length,int color){
        for(int i=0;i<4;i++){
            int j=(i+1)%4;
            hot(vc,p,x+w*X[i],y+h*Y[i],z,color,FLAT,0,0);
            hot(vc,p,x+w*X[j],y+h*Y[j],z,color,FLAT,1,0);
            // The additive pass uses the RGB contribution, so fade the corners to black as well.
            hot(vc,p,x+w*.28f*X[j],y+h*.27f*Y[j],z-length,0,FLAT,1,1);
            hot(vc,p,x+w*.28f*X[i],y+h*.27f*Y[i],z-length,0,FLAT,0,1);
        }
    }
    private static void glow(VertexConsumer vc,PoseStack.Pose p,float x,float y,float z,float r,int color){
        hot(vc,p,x-r,y-r,z,color,HALO,0,1);
        hot(vc,p,x+r,y-r,z,color,HALO,1,1);
        hot(vc,p,x+r,y+r,z,color,HALO,1,0);
        hot(vc,p,x-r,y+r,z,color,HALO,0,0);
    }
    private static void hot(VertexConsumer out,PoseStack.Pose p,float x,float y,float z,int color,int tile,float a,float b){
        out.addVertex(p,x,y,z).setColor(color).setUv(u(tile,a),t(tile,b)).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(FULL).setNormal(p,0,0,-1);
    }
}
