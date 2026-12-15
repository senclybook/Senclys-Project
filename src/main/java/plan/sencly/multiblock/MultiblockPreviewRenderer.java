package plan.sencly.multiblock;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Client-side 3D GTNH hologram preview renderer (zero mixins, Embeddium-safe).
 * Ghost boxes fade dynamically and vanish the instant a matching block is placed at that position.
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class MultiblockPreviewRenderer {
    private static final long DURATION_MS = 20_000L;

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var hologram = MultiblockNet.latest;
        if (hologram == null || hologram.ghosts().isEmpty()) return;
        long elapsed = System.currentTimeMillis() - MultiblockNet.receivedAtMs;
        if (elapsed > DURATION_MS) {
            MultiblockNet.latest = null;
            return;
        }
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || !level.dimension().location().equals(hologram.dimension())) return;

        float fade = elapsed > DURATION_MS - 2500L ? (DURATION_MS - elapsed) / 2500f : 1.0f;
        float pulse = 0.72f + 0.28f * (float) Math.sin(elapsed / 260.0);
        float alpha = Math.clamp(fade * pulse, 0.15f, 1.0f);

        Vec3 cam = event.getCamera().getPosition();
        var source = mc.renderBuffers().bufferSource();
        var linesType = RenderType.lines();
        VertexConsumer out = source.getBuffer(linesType);
        PoseStack.Pose pose = event.getPoseStack().last();

        for (var g : hologram.ghosts()) {
            if (!level.hasChunkAt(g.pos())) continue;
            // Disappear automatically once player places the right block (or clears an air slot)!
            String actual = BuiltInRegistries.BLOCK.getKey(level.getBlockState(g.pos()).getBlock()).toString();
            if (actual.equals(g.expectedBlockId())) continue;
            if ((g.kind() == 4 || g.kind() == 7 || g.kind() == 9)
                    && (actual.equals("sencly:energy_hatch") || actual.equals("sencly:item_hatch"))) continue;

            float r, gr, b;
            switch (g.kind()) {
                case 2 -> { r = 0.45f; gr = 0.90f; b = 1.00f; } // Research glass: sky blue
                case 3 -> { r = 1.00f; gr = 0.32f; b = 0.28f; } // Wrong/blocking block: bright red
                case 4 -> { r = 1.00f; gr = 0.80f; b = 0.35f; } // Base casing / hatch slot: warm gold
                case 5 -> { r = 0.35f; gr = 0.95f; b = 0.52f; } // Chemical casing: industrial emerald-green
                case 6 -> { r = 0.78f; gr = 0.72f; b = 1.00f; } // Titanium logistics casing: GTNH titanium lavender
                case 7 -> { r = 0.98f; gr = 0.82f; b = 0.48f; } // Logistics base / hatch slot: titanium-gold
                case 8 -> { r = 1.00f; gr = 0.84f; b = 0.25f; } // Dyson casing: radiant solar gold
                case 9 -> { r = 1.00f; gr = 0.62f; b = 0.28f; } // Dyson base / hatch slot: solar amber
                default -> { r = 0.35f; gr = 0.95f; b = 0.85f; } // Standard casing: cyan
            }
            double x0 = g.pos().getX() - cam.x + 0.03;
            double y0 = g.pos().getY() - cam.y + 0.03;
            double z0 = g.pos().getZ() - cam.z + 0.03;
            double x1 = x0 + 0.94, y1 = y0 + 0.94, z1 = z0 + 0.94;
            drawBox(out, pose, (float) x0, (float) y0, (float) z0, (float) x1, (float) y1, (float) z1, r, gr, b, alpha);
        }
        source.endBatch(linesType);
    }

    private static void drawBox(VertexConsumer out, PoseStack.Pose pose,
                                float x0, float y0, float z0, float x1, float y1, float z1,
                                float r, float g, float b, float a) {
        // Bottom 4 edges
        edge(out, pose, x0, y0, z0, x1, y0, z0, r, g, b, a);
        edge(out, pose, x1, y0, z0, x1, y0, z1, r, g, b, a);
        edge(out, pose, x1, y0, z1, x0, y0, z1, r, g, b, a);
        edge(out, pose, x0, y0, z1, x0, y0, z0, r, g, b, a);
        // Top 4 edges
        edge(out, pose, x0, y1, z0, x1, y1, z0, r, g, b, a);
        edge(out, pose, x1, y1, z0, x1, y1, z1, r, g, b, a);
        edge(out, pose, x1, y1, z1, x0, y1, z1, r, g, b, a);
        edge(out, pose, x0, y1, z1, x0, y1, z0, r, g, b, a);
        // Vertical 4 edges
        edge(out, pose, x0, y0, z0, x0, y1, z0, r, g, b, a);
        edge(out, pose, x1, y0, z0, x1, y1, z0, r, g, b, a);
        edge(out, pose, x1, y0, z1, x1, y1, z1, r, g, b, a);
        edge(out, pose, x0, y0, z1, x0, y1, z1, r, g, b, a);
    }

    private static void edge(VertexConsumer out, PoseStack.Pose pose,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float r, float g, float b, float a) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 0 ? dx / len : 0, ny = len > 0 ? dy / len : 1, nz = len > 0 ? dz / len : 0;
        out.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
        out.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
    }
}
