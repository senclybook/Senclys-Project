package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Client-side 3D downstream jam/loop trace when inspecting a conveyor belt
 * with a Visor (or visor-relay helmet), Wrench, or Line Probe.
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class BeltDiagnosticsClient {
    private record TraceResult(BeltSurvey.Report<BlockPos> report, List<BlockPos> path) {
        int stepsTo(BlockPos target) {
            if (target == null) return -1;
            for (int i = 0; i < path.size(); i++) {
                if (path.get(i).equals(target)) return i;
            }
            return -1;
        }
    }

    private BeltDiagnosticsClient() {}

    private static boolean hasVisor(Player player) {
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        return head.is(FieldKit.VISOR.get()) || head.is(FieldKit.VISOR2.get()) || VisorScan.equipped(player) != null;
    }

    private static boolean isTraceTool(ItemStack stack) {
        return stack.is(FieldKit.WRENCH.get()) || stack.is(Equipment.PROBE.get());
    }

    private static boolean canShowTrace(Player player) {
        return hasVisor(player) || isTraceTool(player.getMainHandItem()) || isTraceTool(player.getOffhandItem());
    }

    private static boolean uiReady(Minecraft mc) {
        return mc.player != null && mc.level != null && mc.screen == null && !mc.options.hideGui
            && mc.player.isAlive() && !mc.player.isSpectator() && !SenclyHooks.isCutsceneActive();
    }

    private static TraceResult traceClientBelt(Level level, BlockPos start) {
        List<BlockPos> path = new ArrayList<>();
        BeltSurvey.Report<BlockPos> report = BeltSurvey.trace(start.immutable(), pos -> {
            if (!level.hasChunkAt(pos)) return null;
            if (level.getBlockEntity(pos) instanceof Machine belt && belt.belt) {
                path.add(pos.immutable());
                return new BeltSurvey.Segment<>(pos.relative(belt.direction()), belt.blocked);
            }
            return new BeltSurvey.Segment<>(null, false);
        });
        return new TraceResult(report, path);
    }

    @SubscribeEvent
    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (!uiReady(mc) || !canShowTrace(mc.player)) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;

        Level level = mc.level;
        BlockPos hitPos = hit.getBlockPos();
        if (!level.hasChunkAt(hitPos)) return;
        if (!(level.getBlockEntity(hitPos) instanceof Machine target) || !target.belt) return;

        TraceResult traced = traceClientBelt(level, hitPos);
        BeltSurvey.Report<BlockPos> report = traced.report();
        BlockPos jam = report.lastJam();
        boolean isLoop = report.end() == BeltSurvey.End.LOOP;
        if (jam == null && !isLoop) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float pulse = 0.5f + 0.5f * (float) Math.sin((level.getGameTime() + partial) * 0.30);

        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        var buffer = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffer.getBuffer(RenderType.lines());

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        PoseStack.Pose last = pose.last();

        // Draw subtle cyan trace line along the surveyed belt path toward the jam or loop.
        List<BlockPos> path = traced.path();
        int stopIndex = jam != null ? traced.stepsTo(jam) : path.size() - 1;
        if (stopIndex < 0) stopIndex = path.size() - 1;
        for (int i = 0; i < stopIndex && i + 1 < path.size(); i++) {
            BlockPos a = path.get(i);
            BlockPos b = path.get(i + 1);
            lineSegment(lines, last,
                a.getX() + 0.5f, a.getY() + 0.38f, a.getZ() + 0.5f,
                b.getX() + 0.5f, b.getY() + 0.38f, b.getZ() + 0.5f,
                46, 224, 210, 210);
        }
        // Close the loop visually when reporting a loop without an earlier jam cutoff.
        if (isLoop && jam == null && !path.isEmpty()) {
            BlockPos tail = path.get(path.size() - 1);
            if (level.getBlockEntity(tail) instanceof Machine tailBelt && tailBelt.belt) {
                BlockPos closure = tail.relative(tailBelt.direction());
                lineSegment(lines, last,
                    tail.getX() + 0.5f, tail.getY() + 0.38f, tail.getZ() + 0.5f,
                    closure.getX() + 0.5f, closure.getY() + 0.38f, closure.getZ() + 0.5f,
                    255, 190, 72, 220);
            }
        }

        // Highlight the downstream jam block (or loop tail) with a pulsing 3D wireframe box.
        if (jam != null) {
            float g = 0.28f + 0.10f * pulse;
            float a = 0.80f + 0.18f * pulse;
            LevelRenderer.renderLineBox(pose, lines, new AABB(jam).inflate(0.015), 1.0f, g, 0.25f, a);
            AABB beltBox = new AABB(jam.getX(), jam.getY(), jam.getZ(),
                jam.getX() + 1.0, jam.getY() + 0.34, jam.getZ() + 1.0).inflate(0.01);
            LevelRenderer.renderLineBox(pose, lines, beltBox, 1.0f, 0.32f, 0.25f, 0.90f);
        } else if (isLoop && !path.isEmpty()) {
            BlockPos loopMark = path.get(path.size() - 1);
            float a = 0.75f + 0.20f * pulse;
            LevelRenderer.renderLineBox(pose, lines, new AABB(loopMark).inflate(0.015), 1.0f, 0.72f, 0.24f, a);
        }

        pose.popPose();
        buffer.endBatch(RenderType.lines());
    }

    private static void lineSegment(VertexConsumer out, PoseStack.Pose pose,
                                    float x0, float y0, float z0, float x1, float y1, float z1,
                                    int r, int g, int b, int a) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-5f) return;
        float nx = dx / len, ny = dy / len, nz = dz / len;
        out.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
        out.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
    }
}
