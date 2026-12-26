package plan.sencly.stellaris;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import plan.sencly.TransportHull;
import static plan.sencly.TransportHull.part;
import static plan.sencly.TransportHull.partRot;

final class StarshipRenderer extends EntityRenderer<StarshipEntity> {
    private static final int ACCENT_LIGHT=LightTexture.FULL_BRIGHT;
    private static final Block HULL = Blocks.WHITE_CONCRETE;
    private static final Block ARMOR = Blocks.LIGHT_GRAY_CONCRETE;
    private static final Block DARK = Blocks.BLACK_CONCRETE;
    private static final Block TRIM = Blocks.ORANGE_CONCRETE;
    private static final Block ACCENT = Blocks.CYAN_CONCRETE;
    StarshipRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 2.6f;
    }

    @Override
    public ResourceLocation getTextureLocation(StarshipEntity entity) {
        return ResourceLocation.parse("minecraft:textures/block/white_concrete.png");
    }

    @Override
    public void render(StarshipEntity ship, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buf, int packedLight) {
        var mc = Minecraft.getInstance();
        boolean localFirstPerson = mc.player != null && mc.player.getVehicle() == ship
            && mc.options.getCameraType().isFirstPerson();
        float smoothYaw = Mth.lerp(partialTick, ship.yRotO, ship.getYRot());
        float smoothPitch = Mth.lerp(partialTick, ship.xRotO, ship.getXRot());
        float roll = ship.getRollDegrees();
        int light = ship.isInStarSpace() ? LightTexture.FULL_BRIGHT : packedLight;

        if (localFirstPerson) {
            // Camera-space cockpit frame: anchored to the pilot's view (not the rolling hull), so it stays a slim
            // lower-screen coaming and can never swing a huge dark plate across the centre of the screen.
            pose.pushPose();
            float shipRad = (float) Math.toRadians(smoothYaw);
            pose.translate(-Mth.sin(shipRad) * 0.32, 2.84, Mth.cos(shipRad) * 0.32);
            pose.mulPose(Axis.YP.rotationDegrees(-mc.player.getYRot()));
            pose.mulPose(Axis.XP.rotationDegrees(mc.player.getXRot()));
            part(mc, pose, buf, DARK, 0.0f, -0.46f, 1.10f, 0.95f, 0.09f, 0.34f, light);
            part(mc, pose, buf, TRIM, 0.0f, -0.44f, 1.28f, 0.46f, 0.06f, 0.13f, ACCENT_LIGHT);
            for (int s : new int[]{-1, 1}) {
                partRot(mc, pose, buf, DARK, s * 0.55f, -0.30f, 0.82f, 0.07f, 0.15f, 1.05f, light, 0, 0, 0);
                part(mc, pose, buf, ACCENT, s * 0.54f, -0.21f, 1.02f, 0.05f, 0.04f, 0.28f, ACCENT_LIGHT);
                partRot(mc, pose, buf, HULL, s * 1.12f, -0.70f, 1.02f, 0.92f, 0.075f, 0.52f, light, s * 14f, 0, 0);
                part(mc, pose, buf, ACCENT, s * 0.90f, -0.65f, 1.22f, 0.11f, 0.045f, 0.36f, ACCENT_LIGHT);
                partRot(mc, pose, buf, TRIM, s * 1.55f, -0.71f, 0.92f, 0.30f, 0.06f, 0.28f, light, s * 14f, 0, 0);
            }
            partRot(mc, pose, buf, ARMOR, 0.0f, -1.06f, 2.75f, 0.58f, 0.13f, 0.88f, light, 0, 0, 0);
            partRot(mc, pose, buf, TRIM, 0.0f, -1.08f, 3.28f, 0.30f, 0.09f, 0.42f, light, 0, 0, 0);
            pose.popPose();
            super.render(ship, yaw, partialTick, pose, buf, packedLight);
            return;
        }
        pose.pushPose();
        pose.translate(0.0, 0.55, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(-smoothYaw));
        pose.mulPose(Axis.XP.rotationDegrees(smoothPitch));
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        float flare=ship.isPulseActive()?1.15f:ship.getDisplaySpeed()>2?.55f:.20f;
        TransportHull.render(pose,buf,light,6,ship.isPulseActive(),flare);
        pose.popPose();
        // Name tags are drawn by super.render; call it LAST so the hull can never paint over the player's ship name.
        super.render(ship, yaw, partialTick, pose, buf, packedLight);
    }
}
