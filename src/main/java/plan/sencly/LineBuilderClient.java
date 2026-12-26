package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * 3D holographic route preview and compact bottom-center HUD pill for {@link LineBuilder}.
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class LineBuilderClient {
    private LineBuilderClient() {}

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        LineBuilder.clientAnchor = null;
    }

    private record Preview(LineBuilder.Anchor anchor, LineBuilder.Kind kind, Block heldBlock,
                           BlockPos endPos, List<LinePath.Step> route) {}

    private static Preview computePreview(Minecraft mc) {
        if (mc.player == null || mc.level == null) return null;
        LineBuilder.Anchor anchor = LineBuilder.clientAnchor;
        if (anchor == null) return null;
        ItemStack held = mc.player.getMainHandItem();
        if (held.isEmpty()) return null;
        LineBuilder.Kind kind = LineBuilder.kindOf(held.getItem());
        if (kind == null) return null;
        if (!anchor.matches(mc.level, LineBuilder.itemIdOf(held.getItem()))) return null;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return new Preview(anchor, kind, LineBuilder.blockOf(held.getItem()), anchor.pos(),
                LineBuilder.routeFor(kind, anchor, anchor.pos()));
        }
        BlockPos endPos = LineBuilder.placementPos(mc.level, hit.getBlockPos(), hit.getDirection());
        return new Preview(anchor, kind, LineBuilder.blockOf(held.getItem()), endPos,
            LineBuilder.routeFor(kind, anchor, endPos));
    }

    @SubscribeEvent
    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        Preview prev = computePreview(mc);
        if (prev == null) return;

        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        var buffer = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffer.getBuffer(RenderType.lines());

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        if (prev.route().isEmpty()) {
            // Distance exceeded MAX_LENGTH: highlight anchor in amber and target in coral-red
            LevelRenderer.renderLineBox(pose, lines, new AABB(prev.anchor().pos()).deflate(0.04), 1.0f, 0.78f, 0.28f, 0.9f);
            LevelRenderer.renderLineBox(pose, lines, new AABB(prev.endPos()).deflate(0.04), 1.0f, 0.32f, 0.28f, 0.9f);
            pose.popPose();
            buffer.endBatch(RenderType.lines());
            return;
        }

        boolean isBelt = prev.kind() == LineBuilder.Kind.BELT;
        for (int i = 0; i < prev.route().size(); i++) {
            var step = prev.route().get(i);
            BlockPos p = new BlockPos(step.x(), step.y(), step.z());
            BlockState existing = mc.level.getBlockState(p);
            boolean matched = existing.is(prev.heldBlock());
            boolean clear = existing.canBeReplaced();
            float r = clear ? 0.30f : matched ? 0.32f : 1.00f;
            float g = clear ? 0.96f : matched ? 0.72f : 0.34f;
            float b = clear ? 0.78f : matched ? 1.00f : 0.30f;
            float a = clear ? 0.85f : 0.90f;

            if (isBelt) {
                AABB box = new AABB(p.getX() + 0.04, p.getY() + 0.02, p.getZ() + 0.04,
                    p.getX() + 0.96, p.getY() + 0.32, p.getZ() + 0.96);
                LevelRenderer.renderLineBox(pose, lines, box, r, g, b, a);
                drawBeltChevron(pose, lines, p, Direction.from2DDataValue(step.facing2D()), r, g, b, 0.95f);
            } else {
                AABB box = new AABB(p.getX() + 0.28, p.getY() + 0.28, p.getZ() + 0.28,
                    p.getX() + 0.72, p.getY() + 0.72, p.getZ() + 0.72);
                LevelRenderer.renderLineBox(pose, lines, box, r, g, b, a);
                if (i > 0) {
                    var last = prev.route().get(i - 1);
                    drawSegment(pose, lines,
                        last.x() + 0.5f, last.y() + 0.5f, last.z() + 0.5f,
                        step.x() + 0.5f, step.y() + 0.5f, step.z() + 0.5f,
                        r, g, b, 0.95f);
                }
            }
        }

        // Accent outline around start anchor
        BlockPos ap = prev.anchor().pos();
        AABB startBox = isBelt
            ? new AABB(ap.getX() + 0.02, ap.getY() + 0.01, ap.getZ() + 0.02, ap.getX() + 0.98, ap.getY() + 0.35, ap.getZ() + 0.98)
            : new AABB(ap).deflate(0.18);
        LevelRenderer.renderLineBox(pose, lines, startBox, 1.0f, 0.86f, 0.35f, 0.95f);

        pose.popPose();
        buffer.endBatch(RenderType.lines());
    }

    private static void drawBeltChevron(PoseStack pose, VertexConsumer lines, BlockPos p, Direction dir,
                                        float r, float g, float b, float a) {
        float cx = p.getX() + 0.5f, y = p.getY() + 0.34f, cz = p.getZ() + 0.5f;
        float fx = dir.getStepX(), fz = dir.getStepZ();
        Direction right = dir.getClockWise();
        float rx = right.getStepX(), rz = right.getStepZ();
        float tipX = cx + fx * 0.26f, tipZ = cz + fz * 0.26f;
        float baseX = cx - fx * 0.14f, baseZ = cz - fz * 0.14f;
        drawSegment(pose, lines, baseX - rx * 0.24f, y, baseZ - rz * 0.24f, tipX, y, tipZ, r, g, b, a);
        drawSegment(pose, lines, baseX + rx * 0.24f, y, baseZ + rz * 0.24f, tipX, y, tipZ, r, g, b, a);
    }

    private static void drawSegment(PoseStack pose, VertexConsumer lines,
                                    float x1, float y1, float z1, float x2, float y2, float z2,
                                    float r, float g, float b, float a) {
        PoseStack.Pose last = pose.last();
        float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-4f ? dx / len : 0f;
        float ny = len > 1e-4f ? dy / len : 1f;
        float nz = len > 1e-4f ? dz / len : 0f;
        lines.addVertex(last, x1, y1, z1).setColor(r, g, b, a).setNormal(last, nx, ny, nz);
        lines.addVertex(last, x2, y2, z2).setColor(r, g, b, a).setNormal(last, nx, ny, nz);
    }

    @SubscribeEvent
    public static void renderHud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.options.hideGui) return;
        Preview prev = computePreview(mc);
        if (prev == null) return;

        Component primary;
        int accent;
        if (prev.route().isEmpty()) {
            primary = Component.translatable("line.sencly.hud_over", LinePath.MAX_LENGTH);
            accent = 0xFFFF6E6E;
        } else {
            int need = 0, blocked = 0;
            for (var step : prev.route()) {
                BlockPos p = new BlockPos(step.x(), step.y(), step.z());
                BlockState st = mc.level.getBlockState(p);
                if (st.is(prev.heldBlock())) continue;
                if (st.canBeReplaced()) need++;
                else blocked++;
            }
            int have = mc.player.isCreative() ? 999 : LineBuilder.countItem(mc.player, mc.player.getMainHandItem().getItem());
            boolean autoExtract = false;
            if (prev.kind() == LineBuilder.Kind.BELT && !prev.route().isEmpty()) {
                var first = prev.route().getFirst();
                BlockPos fp = new BlockPos(first.x(), first.y(), first.z());
                Direction fd = Direction.from2DDataValue(first.facing2D());
                autoExtract = LineBuilder.isPullableContainer(mc.level, fp.relative(fd.getOpposite()));
            }
            if (blocked > 0) {
                primary = Component.translatable("line.sencly.hud_blocked", prev.route().size(), blocked);
                accent = 0xFFFF7A59;
            } else if (!mc.player.isCreative() && have < need) {
                primary = Component.translatable("line.sencly.hud_short", need, have);
                accent = 0xFFFFB84D;
            } else if (autoExtract) {
                primary = Component.translatable("line.sencly.hud_extract", need, mc.player.isCreative() ? "∞" : String.valueOf(have));
                accent = 0xFF4CF0C8;
            } else {
                primary = Component.translatable("line.sencly.hud", need, mc.player.isCreative() ? "∞" : String.valueOf(have));
                accent = 0xFF5CE1E6;
            }
        }

        Component hint = Component.translatable("line.sencly.hud_hint");
        GuiGraphics gg = event.getGuiGraphics();
        var font = mc.font;
        int w = Math.max(font.width(primary), font.width(hint)) + 16;
        int h = 28;
        int x = (mc.getWindow().getGuiScaledWidth() - w) / 2;
        int y = mc.getWindow().getGuiScaledHeight() - 78;

        gg.fill(x, y, x + w, y + h, 0xCC0D161F);
        gg.fill(x, y, x + w, y + 1, accent);
        gg.fill(x, y + h - 1, x + w, y + h, 0x88243848);
        gg.drawCenteredString(font, primary, x + w / 2, y + 4, accent);
        gg.drawCenteredString(font, hint, x + w / 2, y + 16, 0xFFB8CAD8);
    }
}
