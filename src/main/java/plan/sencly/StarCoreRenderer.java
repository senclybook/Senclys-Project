package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;
import plan.sencly.multiblock.MultiblockHost;

/** Renders the glowing 3D miniature star and dual magnetic containment rings inside a formed Artificial Star reactor. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class StarCoreRenderer implements BlockEntityRenderer<Substation.Unit> {
    StarCoreRenderer(BlockEntityRendererProvider.Context ctx) {}

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Substation.TYPE.get(), StarCoreRenderer::new);
    }

    @Override
    public AABB getRenderBoundingBox(Substation.Unit unit) {
        return unit instanceof Substation.StarUnit star && star.formed
            ? new AABB(unit.getBlockPos()).inflate(10.0)
            : new AABB(unit.getBlockPos());
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public void render(Substation.Unit unit, float partial, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        if (!(unit instanceof Substation.StarUnit star) || !star.formed || unit.getLevel() == null) return;
        BlockPos origin = unit.getBlockPos();
        var center = MultiblockHost.toBlockPos(star.front.toWorld(MultiblockHost.toPos(origin), 0, 3, 4));
        double dx = center.getX() - origin.getX() + 0.5;
        double dy = center.getY() - origin.getY() + 0.5;
        double dz = center.getZ() - origin.getZ() + 0.5;
        float t = (unit.getLevel().getGameTime() + partial);
        boolean active = star.clientActive || unit.getBlockState().getValue(WorkshopVisual.WORKING);
        float pulse = active ? 1.0f + 0.08f * (float) Math.sin(t * 0.18f) : 0.62f;

        pose.pushPose();
        pose.translate(dx, dy, dz);

        VertexConsumer vc = buffer.getBuffer(RenderType.lightning());
        // Inner incandescent solar core
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(t * (active ? 2.4f : 0.7f)));
        pose.mulPose(Axis.XP.rotationDegrees(t * (active ? 1.5f : 0.4f)));
        drawCube(vc, pose.last().pose(), 0.55f * pulse, 255, active ? 248 : 210, active ? 190 : 140, active ? 235 : 155);
        pose.popPose();

        // Outer golden corona shell
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-t * (active ? 1.8f : 0.5f)));
        pose.mulPose(Axis.ZP.rotationDegrees(t * (active ? 1.1f : 0.3f)));
        drawCube(vc, pose.last().pose(), 0.86f * pulse, 255, active ? 175 : 130, active ? 60 : 50, active ? 120 : 65);
        pose.popPose();

        // Dual counter-rotating magnetic containment rings
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(t * 2.0f));
        pose.mulPose(Axis.XP.rotationDegrees(26f));
        drawRing(vc, pose.last().pose(), 1.32f, 0.07f, 110, 235, 255, active ? 185 : 95);
        pose.popPose();

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-t * 1.6f));
        pose.mulPose(Axis.ZP.rotationDegrees(32f));
        drawRing(vc, pose.last().pose(), 1.18f, 0.06f, 255, 200, 95, active ? 165 : 85);
        pose.popPose();

        pose.popPose();
    }

    private static void drawCube(VertexConsumer vc, Matrix4f m, float r, int red, int green, int blue, int alpha) {
        // 6 quads for a glowing star core
        quad(vc, m, -r, -r, r, r, -r, r, r, r, r, -r, r, r, red, green, blue, alpha);
        quad(vc, m, r, -r, -r, -r, -r, -r, -r, r, -r, r, r, -r, red, green, blue, alpha);
        quad(vc, m, -r, r, -r, -r, r, r, r, r, r, r, r, -r, red, green, blue, alpha);
        quad(vc, m, -r, -r, r, -r, -r, -r, r, -r, -r, r, -r, r, red, green, blue, alpha);
        quad(vc, m, r, -r, r, r, -r, -r, r, r, -r, r, r, r, red, green, blue, alpha);
        quad(vc, m, -r, -r, -r, -r, -r, r, -r, r, r, -r, r, -r, red, green, blue, alpha);
    }

    private static void drawRing(VertexConsumer vc, Matrix4f m, float radius, float halfH, int r, int g, int b, int a) {
        int segs = 24;
        for (int i = 0; i < segs; i++) {
            double a0 = 2.0 * Math.PI * i / segs;
            double a1 = 2.0 * Math.PI * (i + 1) / segs;
            float x0 = (float) Math.cos(a0) * radius, z0 = (float) Math.sin(a0) * radius;
            float x1 = (float) Math.cos(a1) * radius, z1 = (float) Math.sin(a1) * radius;
            quad(vc, m, x0, -halfH, z0, x1, -halfH, z1, x1, halfH, z1, x0, halfH, z0, r, g, b, a);
            quad(vc, m, x1, -halfH, z1, x0, -halfH, z0, x0, halfH, z0, x1, halfH, z1, r, g, b, a);
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f m,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4,
                             int r, int g, int b, int a) {
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
        vc.addVertex(m, x3, y3, z3).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
        vc.addVertex(m, x4, y4, z4).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
    }
}
