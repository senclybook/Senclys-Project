package plan.sencly.outpost;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/** A fixed plinth, slewing twin rails and a short bolt terminating at the server-confirmed hit. */
@EventBusSubscriber(modid="sencly_outpost",value=Dist.CLIENT)
public final class SentryRenderer implements BlockEntityRenderer<ArcSentry.Battery> {
    static final ModelResourceLocation HEAD = new ModelResourceLocation(
        ResourceLocation.parse("sencly_outpost:block/sentry_head"), "standalone");
    private final BlockRenderDispatcher blocks;

    private SentryRenderer(BlockEntityRendererProvider.Context ctx) { blocks = ctx.getBlockRenderDispatcher(); }

    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional event) { event.register(HEAD); }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ArcSentry.TYPE.get(), SentryRenderer::new);
        event.registerBlockEntityRenderer(Relay.TYPE.get(), RelayRenderer::new);
        event.registerEntityRenderer(Skimmer.TYPE.get(), SkimmerRenderer::new);
    }

    @Override public void render(ArcSentry.Battery be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        var dir = be.aim;
        float age = be.lastShot == Long.MIN_VALUE ? 100 : (be.getLevel().getGameTime()-be.lastShot) + partial;
        float kick = age >= 0 && age < 6 ? .09f * (1f-age/6f) : 0;
        pose.pushPose();
        pose.translate(.5,ArcSentry.PIVOT,.5);
        pose.mulPose(Axis.YP.rotation((float)Math.atan2(-dir.x,-dir.z)));
        var angle = (float)Math.atan2(dir.y,dir.horizontalDistance());
        pose.mulPose(Axis.XP.rotation(angle));
        if (age >= 0 && age < 4 && dir.length() > .63) {
            float fade=1-age/4;
            bolt(pose,buffers,(float)dir.length(),.055f*fade,be.lensVisible?0xc072ff:0x35baff,(int)(100*fade));
            bolt(pose,buffers,(float)dir.length(),.018f*fade,0xc5ffff,(int)(250*fade));
        }
        pose.translate(-.5,-ArcSentry.PIVOT,kick-.5);
        var model=Minecraft.getInstance().getModelManager().getModel(HEAD);
        blocks.getModelRenderer().renderModel(pose.last(),buffers.getBuffer(RenderType.solid()),
            be.getBlockState(),model,1f,1f,1f,light,overlay);
        pose.popPose();
    }

    private static void bolt(PoseStack pose, MultiBufferSource buffers, float distance, float radius, int rgb, int alpha) {
        var v=buffers.getBuffer(RenderType.lightning());
        int color=(alpha<<24)|rgb;
        for (int i=0;i<4;i++) {
            float a=i*Mth.HALF_PI, b=(i+1)*Mth.HALF_PI;
            float x=Mth.cos(a)*radius, y=Mth.sin(a)*radius, u=Mth.cos(b)*radius, w=Mth.sin(b)*radius;
            v.addVertex(pose.last(),x,y,-.46f).setColor(color);
            v.addVertex(pose.last(),x,y,-distance).setColor(color);
            v.addVertex(pose.last(),u,w,-distance).setColor(color);
            v.addVertex(pose.last(),u,w,-.46f).setColor(color);
        }
    }
}
