package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Renders live holographic wireframes for the Factory Line Blueprint selection box and paste preview. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class BlueprintRenderer {
    private BlueprintRenderer() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ItemStack held = mc.player.getMainHandItem();
        if (!held.is(BlueprintTool.ITEM.get())) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;

        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        var buffer = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffer.getBuffer(RenderType.lines());

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        BlueprintData bp = BlueprintTool.readBlueprint(held);
        if (bp != null) {
            BlueprintData rotated = bp.rotated(BlueprintTool.rotation(held));
            BlockPos origin = hit.getBlockPos().above();
            // Outer bounding box in glowing cyan
            AABB outer = new AABB(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + rotated.sizeX, origin.getY() + rotated.sizeY, origin.getZ() + rotated.sizeZ);
            LevelRenderer.renderLineBox(pose, lines, outer, 0.35f, 0.94f, 0.86f, 0.85f);
            // Individual cell outlines (green=clear, blue=already matching, amber=obstructed)
            int limit = Math.min(rotated.cells.size(), 256);
            for (int i = 0; i < limit; i++) {
                var c = rotated.cells.get(i);
                BlockPos p = origin.offset(c.dx(), c.dy(), c.dz());
                var existing = mc.level.getBlockState(p);
                boolean clear = existing.canBeReplaced();
                boolean matched = !clear && net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .getKey(existing.getBlock()).toString().equals(c.blockId());
                AABB box = new AABB(p).deflate(0.05);
                if (clear) LevelRenderer.renderLineBox(pose, lines, box, 0.4f, 0.92f, 0.72f, 0.55f);
                else if (matched) LevelRenderer.renderLineBox(pose, lines, box, 0.30f, 0.72f, 1.0f, 0.65f);
                else LevelRenderer.renderLineBox(pose, lines, box, 1.0f, 0.65f, 0.25f, 0.85f);
            }
        } else {
            BlockPos a = BlueprintTool.anchor(held);
            if (a != null) {
                BlockPos b = hit.getBlockPos();
                AABB sel = new AABB(
                    Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                    Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
                LevelRenderer.renderLineBox(pose, lines, sel, 1.0f, 0.78f, 0.35f, 0.9f);
            }
        }

        pose.popPose();
        buffer.endBatch(RenderType.lines());
    }
}
