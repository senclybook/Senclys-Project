package plan.sencly;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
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
    private static final int COLOR_CYAN = 0x3CE6F2;
    private static final int COLOR_ORANGE = 0xF28524;
    private static final int COLOR_CRIMSON = 0xFF4D62;
    private static final int COLOR_CERAMIC = 0xF4F4EB;

    private static final class TracePass extends RenderType {
        private TracePass() {
            super("", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
        }

        static final RenderType TYPE = create(
            "sencly_belt_diagnostics_flow",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            1 << 15,
            false,
            false,
            CompositeState.builder()
                .setShaderState(POSITION_COLOR_SHADER)
                .setTransparencyState(LIGHTNING_TRANSPARENCY)
                .setDepthTestState(LEQUAL_DEPTH_TEST)
                .setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL)
                .createCompositeState(false));
    }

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
            if (!level.isLoaded(pos)) return null;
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
        if (!level.isLoaded(hitPos)) return;
        if (!(level.getBlockEntity(hitPos) instanceof Machine target) || !target.belt) return;

        TraceResult traced = traceClientBelt(level, hitPos);
        BeltSurvey.Report<BlockPos> report = traced.report();
        BlockPos jam = report.lastJam();
        boolean isLoop = report.end() == BeltSurvey.End.LOOP;
        if (jam == null && !isLoop) return;

        List<BlockPos> path = traced.path();
        int stopIndex = jam != null ? traced.stepsTo(jam) : path.size() - 1;
        if (stopIndex < 0) stopIndex = path.size() - 1;
        int segmentCount = Math.min(stopIndex, Math.max(0, path.size() - 1));

        BlockPos closure = null;
        if (isLoop && jam == null && !path.isEmpty()) {
            BlockPos tail = path.get(path.size() - 1);
            if (level.getBlockEntity(tail) instanceof Machine tailBelt && tailBelt.belt) {
                closure = tail.relative(tailBelt.direction());
            }
        }
        int totalSegments = segmentCount + (closure != null ? 1 : 0);

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = (level.getGameTime() % 24000L) + partial;
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 0.28f);
        float flowShift = (time * 0.14f) % 1.0f;

        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();

        pose.pushPose();
        try {
            pose.translate(-cam.x, -cam.y, -cam.z);
            PoseStack.Pose last = pose.last();

            // Pass 1: Iris-safe immediate flush for traced spine lines, animated wireframe chevrons & root node box
            RenderType lines = RenderType.lines();
            BufferBuilder lineBuf = Tesselator.getInstance().begin(lines.mode(), lines.format());
            MeshData lineMesh = null;
            boolean lineBuilt = false;
            try {
                // Draw downstream path spine transitioning smoothly into crimson/orange near a jam
                for (int i = 0; i < segmentCount; i++) {
                    BlockPos a = path.get(i);
                    BlockPos b = path.get(i + 1);
                    float approach = jam != null ? Math.clamp((i + 1.0f) / Math.max(1.0f, segmentCount), 0.0f, 1.0f) : 0.0f;
                    int segRgb = jam != null && approach > 0.65f
                        ? blendRgb(COLOR_CYAN, COLOR_ORANGE, (approach - 0.65f) / 0.35f)
                        : COLOR_CYAN;
                    lineSegment(lineBuf, last,
                        a.getX() + 0.5f, a.getY() + 0.39f, a.getZ() + 0.5f,
                        b.getX() + 0.5f, b.getY() + 0.39f, b.getZ() + 0.5f,
                        (segRgb >> 16) & 255, (segRgb >> 8) & 255, segRgb & 255, 225);
                }
                if (closure != null) {
                    BlockPos tail = path.get(path.size() - 1);
                    lineSegment(lineBuf, last,
                        tail.getX() + 0.5f, tail.getY() + 0.39f, tail.getZ() + 0.5f,
                        closure.getX() + 0.5f, closure.getY() + 0.39f, closure.getZ() + 0.5f,
                        60, 230, 242, 235);
                }

                // Animated downstream wireframe chevrons gliding along the conveyor path
                emitWireChevrons(lineBuf, last, path, segmentCount, closure, totalSegments, jam != null, flowShift);

                // Root jam (crimson/orange) or loop node (cyan) diagnostic wireframe cage + floating diamond beacon
                if (jam != null) {
                    float g = 0.24f + 0.14f * pulse;
                    float a = 0.82f + 0.18f * pulse;
                    LevelRenderer.renderLineBox(pose, lineBuf, new AABB(jam).inflate(0.018), 1.0f, g, 0.28f, a);
                    AABB beltBox = new AABB(jam.getX(), jam.getY(), jam.getZ(),
                        jam.getX() + 1.0, jam.getY() + 0.34, jam.getZ() + 1.0).inflate(0.012);
                    LevelRenderer.renderLineBox(pose, lineBuf, beltBox, 0.95f, 0.52f, 0.14f, 0.94f);
                    float bob = 0.08f * (float) Math.sin(time * 0.20f);
                    emitDiamond(lineBuf, last, jam.getX() + 0.5f, jam.getY() + 1.38f + bob, jam.getZ() + 0.5f,
                        0.19f + 0.03f * pulse, time * 0.08f, COLOR_CRIMSON, 240);
                } else if (isLoop && !path.isEmpty()) {
                    BlockPos loopMark = path.get(path.size() - 1);
                    float a = 0.78f + 0.20f * pulse;
                    LevelRenderer.renderLineBox(pose, lineBuf, new AABB(loopMark).inflate(0.018), 0.24f, 0.90f, 0.95f, a);
                    AABB beltBox = new AABB(loopMark.getX(), loopMark.getY(), loopMark.getZ(),
                        loopMark.getX() + 1.0, loopMark.getY() + 0.34, loopMark.getZ() + 1.0).inflate(0.012);
                    LevelRenderer.renderLineBox(pose, lineBuf, beltBox, 0.95f, 0.76f, 0.32f, 0.88f);
                    float bob = 0.08f * (float) Math.sin(time * 0.20f);
                    emitDiamond(lineBuf, last, loopMark.getX() + 0.5f, loopMark.getY() + 1.35f + bob, loopMark.getZ() + 0.5f,
                        0.18f + 0.03f * pulse, -time * 0.08f, COLOR_CYAN, 235);
                }

                lineMesh = lineBuf.build();
                lineBuilt = true;
            } finally {
                if (!lineBuilt) discard(lineBuf);
            }
            if (lineMesh != null) {
                lines.draw(lineMesh);
            }

            // Pass 2: Iris-safe immediate flush for glowing directional chevron pulses & root node corner flares
            BufferBuilder quadBuf = Tesselator.getInstance().begin(TracePass.TYPE.mode(), TracePass.TYPE.format());
            MeshData quadMesh = null;
            boolean quadBuilt = false;
            try {
                emitGlowChevrons(quadBuf, last, path, segmentCount, closure, totalSegments, jam != null, flowShift);
                if (jam != null) {
                    emitNodeCornerGlow(quadBuf, last, jam, COLOR_CRIMSON, COLOR_ORANGE, pulse);
                } else if (isLoop && !path.isEmpty()) {
                    emitNodeCornerGlow(quadBuf, last, path.get(path.size() - 1), COLOR_CYAN, COLOR_CERAMIC, pulse);
                }
                quadMesh = quadBuf.build();
                quadBuilt = true;
            } finally {
                if (!quadBuilt) discard(quadBuf);
            }
            if (quadMesh != null) {
                TracePass.TYPE.draw(quadMesh);
            }
        } finally {
            pose.popPose();
        }
    }

    private static void emitWireChevrons(VertexConsumer out, PoseStack.Pose pose,
                                         List<BlockPos> path, int segmentCount, BlockPos closure,
                                         int totalSegments, boolean hasJam, float flowShift) {
        if (totalSegments <= 0) return;
        for (int i = 0; i < totalSegments; i++) {
            BlockPos a = i < segmentCount ? path.get(i) : path.get(path.size() - 1);
            BlockPos b = i < segmentCount ? path.get(i + 1) : closure;
            float ax = a.getX() + 0.5f, ay = a.getY() + 0.41f, az = a.getZ() + 0.5f;
            float bx = b.getX() + 0.5f, by = b.getY() + 0.41f, bz = b.getZ() + 0.5f;
            float dx = bx - ax, dy = by - ay, dz = bz - az;
            float hLen = (float) Math.hypot(dx, dz);
            if (hLen < 1e-4f) continue;
            float fx = dx / hLen, fz = dz / hLen;
            float sx = -fz, sz = fx;

            // Travel smoothly from segment start -> end
            float t = flowShift;
            float cx = ax + dx * t;
            float cy = ay + dy * t;
            float cz = az + dz * t;

            float progress = (i + t) / totalSegments;
            int rgb = chevronRgb(hasJam, progress);
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, bl = rgb & 255;
            float w = 0.22f, back = 0.19f;
            float tipX = cx + fx * 0.12f, tipZ = cz + fz * 0.12f;
            float lx = cx - fx * back + sx * w, lz = cz - fz * back + sz * w;
            float rx = cx - fx * back - sx * w, rz = cz - fz * back - sz * w;
            lineSegment(out, pose, lx, cy, lz, tipX, cy, tipZ, r, g, bl, 235);
            lineSegment(out, pose, rx, cy, rz, tipX, cy, tipZ, r, g, bl, 235);
        }
    }

    private static void emitGlowChevrons(VertexConsumer out, PoseStack.Pose pose,
                                         List<BlockPos> path, int segmentCount, BlockPos closure,
                                         int totalSegments, boolean hasJam, float flowShift) {
        if (totalSegments <= 0) return;
        for (int i = 0; i < totalSegments; i++) {
            BlockPos a = i < segmentCount ? path.get(i) : path.get(path.size() - 1);
            BlockPos b = i < segmentCount ? path.get(i + 1) : closure;
            float ax = a.getX() + 0.5f, ay = a.getY() + 0.405f, az = a.getZ() + 0.5f;
            float bx = b.getX() + 0.5f, by = b.getY() + 0.405f, bz = b.getZ() + 0.5f;
            float dx = bx - ax, dy = by - ay, dz = bz - az;
            float hLen = (float) Math.hypot(dx, dz);
            if (hLen < 1e-4f) continue;
            float fx = dx / hLen, fz = dz / hLen;
            float sx = -fz, sz = fx;

            // Emit 2 staggered luminous chevrons per belt block for fluid continuous motion
            for (int k = 0; k < 2; k++) {
                float t = flowShift + k * 0.5f;
                if (t >= 1.0f) t -= 1.0f;
                float cx = ax + dx * t;
                float cy = ay + dy * t;
                float cz = az + dz * t;

                float progress = (i + t) / totalSegments;
                int rgb = chevronRgb(hasJam, progress);
                int brightCol = argb(blendRgb(rgb, COLOR_CERAMIC, 0.35f), k == 0 ? 185 : 115);
                int tailCol = argb(rgb, 0);

                // Left & right chevron wing quads forming a crisp glowing '>' arrowhead
                float tipX = cx + fx * 0.14f, tipZ = cz + fz * 0.14f;
                float innerX = cx - fx * 0.04f, innerZ = cz - fz * 0.04f;
                float wOut = 0.24f, backOut = 0.21f;
                float wIn = 0.19f, backIn = 0.32f;

                // Left wing
                out.addVertex(pose, tipX, cy, tipZ).setColor(brightCol);
                out.addVertex(pose, innerX, cy, innerZ).setColor(brightCol);
                out.addVertex(pose, cx - fx * backIn + sx * wIn, cy, cz - fz * backIn + sz * wIn).setColor(tailCol);
                out.addVertex(pose, cx - fx * backOut + sx * wOut, cy, cz - fz * backOut + sz * wOut).setColor(tailCol);

                // Right wing
                out.addVertex(pose, tipX, cy, tipZ).setColor(brightCol);
                out.addVertex(pose, cx - fx * backOut - sx * wOut, cy, cz - fz * backOut - sz * wOut).setColor(tailCol);
                out.addVertex(pose, cx - fx * backIn - sx * wIn, cy, cz - fz * backIn - sz * wIn).setColor(tailCol);
                out.addVertex(pose, innerX, cy, innerZ).setColor(brightCol);
            }
        }
    }

    private static void emitNodeCornerGlow(VertexConsumer out, PoseStack.Pose pose,
                                           BlockPos pos, int primaryRgb, int accentRgb, float pulse) {
        float x0 = pos.getX() - 0.015f;
        float x1 = pos.getX() + 1.015f;
        float y0 = pos.getY() + 0.02f;
        float y1 = pos.getY() + 1.04f + 0.18f * pulse;
        float z0 = pos.getZ() - 0.015f;
        float z1 = pos.getZ() + 1.015f;
        float strip = 0.12f;

        int botCol = argb(primaryRgb, Math.round(92 + 58 * pulse));
        int topCol = argb(accentRgb, 0);

        // 4 glowing vertical aerospace corner brackets around the root jam/loop block
        emitCornerPillar(out, pose, x0, z0, 1, 1, strip, y0, y1, botCol, topCol);
        emitCornerPillar(out, pose, x1, z0, -1, 1, strip, y0, y1, botCol, topCol);
        emitCornerPillar(out, pose, x0, z1, 1, -1, strip, y0, y1, botCol, topCol);
        emitCornerPillar(out, pose, x1, z1, -1, -1, strip, y0, y1, botCol, topCol);
    }

    private static void emitCornerPillar(VertexConsumer out, PoseStack.Pose pose,
                                         float cx, float cz, float dirX, float dirZ, float w,
                                         float y0, float y1, int botCol, int topCol) {
        out.addVertex(pose, cx, y0, cz).setColor(botCol);
        out.addVertex(pose, cx + dirX * w, y0, cz).setColor(botCol);
        out.addVertex(pose, cx + dirX * w, y1, cz).setColor(topCol);
        out.addVertex(pose, cx, y1, cz).setColor(topCol);

        out.addVertex(pose, cx, y0, cz).setColor(botCol);
        out.addVertex(pose, cx, y0, cz + dirZ * w).setColor(botCol);
        out.addVertex(pose, cx, y1, cz + dirZ * w).setColor(topCol);
        out.addVertex(pose, cx, y1, cz).setColor(topCol);
    }

    private static void emitDiamond(VertexConsumer out, PoseStack.Pose pose,
                                    float cx, float cy, float cz, float r, float spin, int rgb, int alpha) {
        int red = (rgb >> 16) & 255, gr = (rgb >> 8) & 255, blue = rgb & 255;
        float c = (float) Math.cos(spin) * r;
        float s = (float) Math.sin(spin) * r;
        float x0 = cx + c, z0 = cz + s;
        float x1 = cx - s, z1 = cz + c;
        float x2 = cx - c, z2 = cz - s;
        float x3 = cx + s, z3 = cz - c;

        lineSegment(out, pose, cx, cy + r * 1.3f, cz, x0, cy, z0, red, gr, blue, alpha);
        lineSegment(out, pose, cx, cy + r * 1.3f, cz, x1, cy, z1, red, gr, blue, alpha);
        lineSegment(out, pose, cx, cy + r * 1.3f, cz, x2, cy, z2, red, gr, blue, alpha);
        lineSegment(out, pose, cx, cy + r * 1.3f, cz, x3, cy, z3, red, gr, blue, alpha);
        lineSegment(out, pose, cx, cy - r * 1.3f, cz, x0, cy, z0, red, gr, blue, alpha);
        lineSegment(out, pose, cx, cy - r * 1.3f, cz, x1, cy, z1, red, gr, blue, alpha);
        lineSegment(out, pose, cx, cy - r * 1.3f, cz, x2, cy, z2, red, gr, blue, alpha);
        lineSegment(out, pose, cx, cy - r * 1.3f, cz, x3, cy, z3, red, gr, blue, alpha);
        lineSegment(out, pose, x0, cy, z0, x1, cy, z1, red, gr, blue, alpha);
        lineSegment(out, pose, x1, cy, z1, x2, cy, z2, red, gr, blue, alpha);
        lineSegment(out, pose, x2, cy, z2, x3, cy, z3, red, gr, blue, alpha);
        lineSegment(out, pose, x3, cy, z3, x0, cy, z0, red, gr, blue, alpha);
    }

    private static int chevronRgb(boolean hasJam, float progress) {
        if (!hasJam) return COLOR_CYAN;
        if (progress < 0.55f) return COLOR_CYAN;
        if (progress < 0.82f) return blendRgb(COLOR_CYAN, COLOR_ORANGE, (progress - 0.55f) / 0.27f);
        return blendRgb(COLOR_ORANGE, COLOR_CRIMSON, (progress - 0.82f) / 0.18f);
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

    private static void discard(BufferBuilder buf) {
        try {
            MeshData d = buf.build();
            if (d != null) d.close();
        } catch (Throwable ignored) {}
    }

    private static int argb(int rgb, int alpha) {
        return (Math.clamp(alpha, 0, 255) << 24) | (rgb & 0x00FFFFFF);
    }

    private static int blendRgb(int a, int b, float t) {
        t = Math.clamp(t, 0.0f, 1.0f);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (ar + (br - ar) * t) << 16)
            | ((int) (ag + (bg - ag) * t) << 8)
            | (int) (ab + (bb - ab) * t);
    }
}
