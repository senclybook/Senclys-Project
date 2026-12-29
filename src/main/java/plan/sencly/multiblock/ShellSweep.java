package plan.sencly.multiblock;

import java.util.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** A single commissioning pass over the actual exterior, leaving holes and launch shafts open. */
final class ShellSweep {
    private static final int DURATION = 28;
    private static final Map<BlockPos, ShellSweep> active = new HashMap<>();
    private final List<List<Edge>> layers = new ArrayList<>();
    private final int floor;
    private final long start;

    private record Edge(float x, float z, float dx, float dz) {
        void draw(VertexConsumer out, PoseStack.Pose pose, float low, float high, int bottom, int top) {
            out.addVertex(pose, x, low, z).setColor(bottom);
            out.addVertex(pose, x + dx, low, z + dz).setColor(bottom);
            out.addVertex(pose, x + dx, high, z + dz).setColor(top);
            out.addVertex(pose, x, high, z).setColor(top);
        }
    }

    private ShellSweep(ShellLayout plan, int turn, long now) {
        floor = plan.min.y();
        start = now;
        for (int i = floor; i <= plan.max.y(); i++) layers.add(new ArrayList<>());
        var cells = new HashSet<BlockPos>();
        for (var slot : plan.design.slotsForTiers(plan.tier))
            if (slot.solid()) cells.add(IndustrialShells.offset(BlockPos.ZERO, slot.local(), turn));
        for (var p : cells) for (var face : Direction.Plane.HORIZONTAL) {
            if (cells.contains(p.relative(face))) continue;
            int dx = face.getStepX(), dz = face.getStepZ();
            layers.get(p.getY() - floor).add(new Edge(
                p.getX() + .5f + dx * .528f - dz * .5f,
                p.getZ() + .5f + dz * .528f + dx * .5f, dz, -dx));
        }
    }

    static void clear() { active.clear(); }
    static void cancel(BlockPos at) { active.remove(at); }
    static void expire(long now) {
        if (!active.isEmpty()) active.values().removeIf(s -> now < s.start || now - s.start >= DURATION);
    }
    static void begin(BlockPos at, ShellLayout plan, int turn, long now) {
        var mc = Minecraft.getInstance();
        if (active.size() >= 6 || mc.player == null || !mc.player.blockPosition().closerThan(at, 72)
                || mc.options.particles().get() == ParticleStatus.MINIMAL) return;
        active.put(at, new ShellSweep(plan, turn, now));
    }

    static void render(RenderLevelStageEvent event) {
        if (active.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var source = mc.renderBuffers().bufferSource();
        var layer = RenderType.debugQuads();
        var out = source.getBuffer(layer);
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        active.forEach((at, sweep) -> {
            float age = mc.level.getGameTime() - sweep.start + partial;
            if (age < 0 || age >= DURATION || at.distToCenterSqr(camera) > 80 * 80) return;
            pose.pushPose();
            pose.translate(at.getX() - camera.x, at.getY() - camera.y, at.getZ() - camera.z);
            sweep.draw(out, pose.last(), age / DURATION);
            pose.popPose();
        });
        source.endBatch(layer);
    }

    private void draw(VertexConsumer out, PoseStack.Pose pose, float phase) {
        float y = phase * (layers.size() + 1.2f);
        for (int i = Math.max(0, (int)(y - 1.2f)); i <= (int)y && i < layers.size(); i++) {
            float base = Math.max(i, y - 1.2f), end = Math.min(i + 1, y);
            float split = Math.clamp(y - .09f, base, end);
            for (var edge : layers.get(i)) {
                if (base < split) edge.draw(out, pose, floor + base, floor + split, trail(y - base), trail(y - split));
                if (split < end) edge.draw(out, pose, floor + split, floor + end, 0x9824e4ee, 0xe6ccfff8);
            }
        }
    }

    private static int trail(float depth) {
        return (int)(98 * (1 - depth / 1.2f)) << 24 | 0x24e4ee;
    }
}
