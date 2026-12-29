package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.Block;

/** Block-model details on workshop machinery and short-range drones. */
final class WorkshopParts {
    private WorkshopParts(){}
    static void part(Minecraft mc, PoseStack pose, MultiBufferSource buf, Block block,
                             float x, float y, float z, float sx, float sy, float sz, int light) {
        partRot(mc, pose, buf, block, x, y, z, sx, sy, sz, light, 0, 0, 0);
    }

    static void partRot(Minecraft mc, PoseStack pose, MultiBufferSource buf, Block block,
                                float x, float y, float z, float sx, float sy, float sz, int light,
                                float yawDeg, float pitchDeg, float rollDeg) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (yawDeg != 0) pose.mulPose(Axis.YP.rotationDegrees(yawDeg));
        if (pitchDeg != 0) pose.mulPose(Axis.XP.rotationDegrees(pitchDeg));
        if (rollDeg != 0) pose.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        pose.scale(sx, sy, sz);
        pose.translate(-0.5f, -0.5f, -0.5f);
        mc.getBlockRenderer().renderSingleBlock(block.defaultBlockState(), pose, buf, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
