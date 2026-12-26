package plan.sencly.outpost;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** A low hull, gimballed thrust packs and a separate pair of outboard armour vanes. */
final class SkimmerRenderer extends EntityRenderer<Skimmer> {
    private static final Block BODY=Blocks.POLISHED_BLACKSTONE, SHELL=Blocks.POLISHED_DEEPSLATE,
        FIN=Blocks.WAXED_CUT_COPPER, EDGE=Blocks.SMOOTH_QUARTZ, EYE=Blocks.SHROOMLIGHT;
    private final BlockRenderDispatcher blocks;
    SkimmerRenderer(EntityRendererProvider.Context context) {
        super(context);
        blocks=context.getBlockRenderDispatcher();
        shadowRadius=.44f;
    }
    @Override public ResourceLocation getTextureLocation(Skimmer entity) {
        return ResourceLocation.parse("minecraft:textures/block/polished_blackstone.png");
    }
    @Override public void render(Skimmer unit,float yaw,float partial,PoseStack p,MultiBufferSource src,int light) {
        super.render(unit,yaw,partial,p,src,light);
        float t=(unit.tickCount+partial)*.16f+unit.getId();
        boolean swift=unit.model()==Skimmer.RUNNER||unit.model()==Skimmer.BREAKER;
        boolean breaker=unit.model()==Skimmer.BREAKER;
        boolean overlord=unit.model()==Skimmer.OVERLORD;
        boolean guard=unit.model()==Skimmer.GUARD||unit.model()==Skimmer.LEADER||overlord;
        boolean lead=unit.model()==Skimmer.LEADER||overlord;
        float scale=overlord?1.48f:lead?1.24f:guard?1.07f:breaker?0.98f:swift?.81f:.93f;
        Block eyeBlock=overlord?Blocks.DIAMOND_BLOCK:breaker?Blocks.AMETHYST_BLOCK:EYE;
        Block trimBlock=overlord?Blocks.AMETHYST_BLOCK:lead?Blocks.GOLD_BLOCK:breaker?Blocks.AMETHYST_BLOCK:FIN;
        p.pushPose();
        p.translate(0,.70+.049f*Mth.sin(t),0);
        p.mulPose(Axis.YP.rotationDegrees(180-Mth.rotLerp(partial,unit.yBodyRotO,unit.yBodyRot)));
        p.mulPose(Axis.ZP.rotation(.047f*Mth.cos(t)+unit.hurtTime*.035f+unit.deathTime*.14f));
        p.mulPose(Axis.XP.rotationDegrees(swift?-10:-4));
        p.scale(scale,scale,scale);
        int overlay=OverlayTexture.pack(0,OverlayTexture.v(unit.hurtTime>0));
        hull(p,src,light,overlay,BODY,0,0,0,.58f,.44f,.78f);
        hull(p,src,light,overlay,guard?EDGE:FIN,0,.23f,.015f,.52f,.12f,.6f);
        hull(p,src,light,overlay,SHELL,0,-.195f,-.12f,.44f,.18f,.65f);
        hull(p,src,light,overlay,FIN,0,.01f,-.4f,.54f,.22f,.07f);
        hull(p,src,light,overlay,BODY,0,.01f,-.45f,.5f,.18f,.055f);
        hull(p,src,LightTexture.FULL_BRIGHT,overlay,eyeBlock,0,.01f,-.484f,.42f,.083f,.03f);
        for (int sign : new int[]{-1,1}) {
            p.pushPose();
            p.translate(sign*.36,.025f+.022f*Mth.cos(t+sign),.105f);
            p.mulPose(Axis.ZP.rotation(.14f*sign));
            hull(p,src,light,overlay,BODY,0,0,0,.24f,.29f,.66f);
            hull(p,src,light,overlay,trimBlock,0,.165f,.02f,.23f,.095f,.52f);
            hull(p,src,LightTexture.FULL_BRIGHT,overlay,eyeBlock,0,-.155f,.045f,.15f,.065f,.45f);
            hull(p,src,LightTexture.FULL_BRIGHT,overlay,eyeBlock,0,0,.34f,.15f,.15f,.03f);
            if (guard) {
                hull(p,src,light,overlay,SHELL,sign*.09f,.05f,-.185f,.24f,.65f,.59f);
                hull(p,src,light,overlay,trimBlock,sign*.09f,.025f,-.5f,.195f,.58f,.08f);
                hull(p,src,LightTexture.FULL_BRIGHT,overlay,eyeBlock,sign*.09f,.04f,-.55f,.14f,.09f,.025f);
            }
            if (swift || lead) {
                p.mulPose(Axis.XP.rotation(.6f));
                hull(p,src,light,overlay,lead?FIN:EDGE,sign*.095f,.42f,.18f,.095f,.6f,.32f);
            }
            p.popPose();
        }
        p.popPose();
    }
    private void hull(PoseStack p,MultiBufferSource src,int light,int overlay,Block block,
                      float x,float y,float z,float w,float h,float d) {
        p.pushPose();
        p.translate(x-w/2,y-h/2,z-d/2);
        p.scale(w,h,d);
        blocks.renderSingleBlock(block.defaultBlockState(),p,src,light,overlay);
        p.popPose();
    }
}
