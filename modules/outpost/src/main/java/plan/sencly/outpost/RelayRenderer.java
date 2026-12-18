package plan.sencly.outpost;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;

/** Faceted beacon and two broken orbital paths. No extra entities or idle server ticker. */
final class RelayRenderer implements BlockEntityRenderer<Relay.Station> {
    RelayRenderer(BlockEntityRendererProvider.Context context) {}

    @Override public void render(Relay.Station relay,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        var level=relay.getLevel();
        if (level==null) return;
        int role=relay.getBlockState().getValue(Relay.ROLE);
        if (role==0 || !level.isEmptyBlock(relay.getBlockPos().above())) return;
        float t=(level.getGameTime()%2400+partial)*(Mth.TWO_PI/120);
        int rgb=role==1?0x54ffbd:role==2?0x34cfff:0xff8836;
        var vertices=buffers.getBuffer(RenderType.lightning());
        pose.pushPose();
        pose.translate(.5,1.36+.023*Mth.sin(2*t),.5);
        pose.mulPose(Axis.YP.rotation(t));
        for (int i=0;i<8;i++) {
            float a=i*Mth.PI/4,b=(i+1)*Mth.PI/4;
            float x=.092f*Mth.cos(a),z=.092f*Mth.sin(a);
            float u=.092f*Mth.cos(b),w=.092f*Mth.sin(b);
            // A narrow fan connects the recessed projection lens to the signal crystal.
            int color=(0x1c<<24)|rgb;
            vertex(vertices,pose,.063f*Mth.cos(a),-.39f,.063f*Mth.sin(a),color);
            vertex(vertices,pose,.063f*Mth.cos(b),-.39f,.063f*Mth.sin(b),color);
            vertex(vertices,pose,u,-.09f,w,0x04000000|rgb);
            vertex(vertices,pose,x,-.09f,z,0x04000000|rgb);
        }
        for (int i=0;i<4;i++) {
            float a=i*Mth.HALF_PI,b=(i+1)*Mth.HALF_PI;
            int color=((i%2==0?188:112)<<24)|rgb;
            vertex(vertices,pose,0,.225f,0,0xffeeffff);
            vertex(vertices,pose,.155f*Mth.cos(a),0,.155f*Mth.sin(a),color);
            vertex(vertices,pose,0,-.225f,0,0x99000000|rgb);
            vertex(vertices,pose,.155f*Mth.cos(b),0,.155f*Mth.sin(b),color);
        }
        pose.mulPose(Axis.ZP.rotation(.32f));
        orbit(vertices,pose,.393f,.018f,rgb,role==3?4*t:t);
        pose.mulPose(Axis.XP.rotation(.9f));
        orbit(vertices,pose,.298f,.012f,role==3?0xffe392:0xafffff,-2*t);
        pose.popPose();
    }

    private static void vertex(VertexConsumer v,PoseStack p,float x,float y,float z,int argb) {
        v.addVertex(p.last(),x,y,z).setColor(argb);
    }

    private static void orbit(VertexConsumer v,PoseStack p,float r,float width,int rgb,float t) {
        for (int i=0;i<48;i++) {
            if (i%16<2) continue;
            float a=t+i*Mth.TWO_PI/48, b=t+(i+1)*Mth.TWO_PI/48;
            int color=((i%16)*12+48)<<24|rgb;
            float inner=r-(i%16==15?width*2.5f:width);
            vertex(v,p,r*Mth.cos(a),0,r*Mth.sin(a),color);
            vertex(v,p,r*Mth.cos(b),0,r*Mth.sin(b),color);
            vertex(v,p,inner*Mth.cos(b),0,inner*Mth.sin(b),color);
            vertex(v,p,inner*Mth.cos(a),0,inner*Mth.sin(a),color);
        }
    }
}
