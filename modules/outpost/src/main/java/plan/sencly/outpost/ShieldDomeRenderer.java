package plan.sencly.outpost;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;

/** Renders a translucent glowing energy dome & orbital stabilizer rings over active Planetary Shield Generators. */
@EventBusSubscriber(modid = "sencly_outpost", value = Dist.CLIENT)
public final class ShieldDomeRenderer implements BlockEntityRenderer<DefenseTurrets.ShieldBE> {
    ShieldDomeRenderer(BlockEntityRendererProvider.Context ctx) {}

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DefenseTurrets.SHIELD_TYPE.get(), ShieldDomeRenderer::new);
    }

    @Override
    public AABB getRenderBoundingBox(DefenseTurrets.ShieldBE be) {
        return new AABB(be.getBlockPos()).inflate(6.0);
    }

    @Override
    public void render(DefenseTurrets.ShieldBE be, float partial, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        if (be.getLevel() == null || be.energy < DefenseTurrets.ShieldBE.CHARGE_COST || be.getLevel().hasNeighborSignal(be.getBlockPos())) return;
        float t = be.getLevel().getGameTime() + partial;
        float chargeRatio = Math.min(1.0f, (float) be.energy / DefenseTurrets.ShieldBE.CAPACITY);
        int alpha = (int) (75 + 95 * chargeRatio);

        pose.pushPose();
        pose.translate(0.5, 1.35, 0.5);
        VertexConsumer vc = buffer.getBuffer(RenderType.lightning());

        // Glowing emitter crystal
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(t * 2.5f));
        drawRing(vc, pose.last().pose(), 0.42f, 0.14f, 140, 245, 255, 200);
        pose.popPose();

        // Outer translucent geodesic energy rings
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(t * 1.1f));
        drawRing(vc, pose.last().pose(), 3.2f, 0.08f, 70, 225, 255, alpha);
        pose.mulPose(Axis.XP.rotationDegrees(60f));
        drawRing(vc, pose.last().pose(), 3.2f, 0.07f, 90, 235, 255, alpha - 15);
        pose.mulPose(Axis.ZP.rotationDegrees(60f));
        drawRing(vc, pose.last().pose(), 3.2f, 0.07f, 110, 245, 255, alpha - 20);
        pose.popPose();

        pose.popPose();
    }

    private static void drawRing(VertexConsumer vc, Matrix4f m, float radius, float halfH, int r, int g, int b, int a) {
        int segs = 24;
        for (int i = 0; i < segs; i++) {
            double a0 = 2.0 * Math.PI * i / segs;
            double a1 = 2.0 * Math.PI * (i + 1) / segs;
            float x0 = (float) Math.cos(a0) * radius, z0 = (float) Math.sin(a0) * radius;
            float x1 = (float) Math.cos(a1) * radius, z1 = (float) Math.sin(a1) * radius;
            vc.addVertex(m, x0, -halfH, z0).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
            vc.addVertex(m, x1, -halfH, z1).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
            vc.addVertex(m, x1, halfH, z1).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
            vc.addVertex(m, x0, halfH, z0).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
            vc.addVertex(m, x1, -halfH, z1).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
            vc.addVertex(m, x0, -halfH, z0).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
            vc.addVertex(m, x0, halfH, z0).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
            vc.addVertex(m, x1, halfH, z1).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
        }
    }
}
