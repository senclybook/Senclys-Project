package plan.sencly.multiblock;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Client-side 3D hologram preview renderer + live on-screen checklist HUD (zero mixins, Embeddium-safe).
 * Ghost boxes fade dynamically and vanish the instant a matching block is placed at that position.
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class MultiblockPreviewRenderer {
    private static final long DURATION_MS = 20_000L;

    private static MultiblockBlueprint.Role roleForKind(int kind) {
        return switch (kind) {
            case 1 -> MultiblockBlueprint.Role.CASING;
            case 2 -> MultiblockBlueprint.Role.GLASS;
            case 4 -> MultiblockBlueprint.Role.BASE_CASING;
            case 5 -> MultiblockBlueprint.Role.CHEM_CASING;
            case 6 -> MultiblockBlueprint.Role.LOGISTICS_CASING;
            case 7 -> MultiblockBlueprint.Role.LOGISTICS_BASE;
            case 8 -> MultiblockBlueprint.Role.DYSON_CASING;
            case 9 -> MultiblockBlueprint.Role.DYSON_BASE;
            default -> null;
        };
    }

    private static boolean satisfied(net.minecraft.client.multiplayer.ClientLevel level, MultiblockNet.Ghost g) {
        if (!level.hasChunkAt(g.pos())) return false;
        String actual = BuiltInRegistries.BLOCK.getKey(level.getBlockState(g.pos()).getBlock()).toString();
        if (actual.equals(g.expectedBlockId())) return true;
        var role = roleForKind(g.kind());
        // Mirror the live formation predicate: an energy/item hatch may sit in ANY casing or window slot,
        // and a window may be built solid with the controller's native casing. Kind 3 = wrong block to clear.
        return role != null && MultiblockBlueprint.matchesRole(role, g.controllerId(), actual);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        MultiblockNet.clearPreview();
    }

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
            if (!level.hasChunkAt(g.pos()) || satisfied(level, g)) continue;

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
            // Draw inner red diagonal X-cross on blocking obstacles so dig-out targets stand out unmistakably
            if (g.kind() == 3) {
                edge(out, pose, (float) x0, (float) y0, (float) z0, (float) x1, (float) y1, (float) z1, r, gr, b, alpha);
                edge(out, pose, (float) x1, (float) y0, (float) z0, (float) x0, (float) y1, (float) z1, r, gr, b, alpha);
                edge(out, pose, (float) x0, (float) y0, (float) z1, (float) x1, (float) y1, (float) z0, r, gr, b, alpha);
                edge(out, pose, (float) x1, (float) y0, (float) z1, (float) x0, (float) y1, (float) z0, r, gr, b, alpha);
            }
        }
        source.endBatch(linesType);
    }

    /** Live top-right GTNH hologram checklist HUD showing remaining blocks in real time as the player builds. */
    @SubscribeEvent
    public static void renderHud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null || mc.options.hideGui) return;
        var hologram = MultiblockNet.latest;
        if (hologram == null || hologram.ghosts().isEmpty()) return;
        if (!mc.level.dimension().location().equals(hologram.dimension())) return;
        long elapsed = System.currentTimeMillis() - MultiblockNet.receivedAtMs;
        if (elapsed > DURATION_MS) return;

        Map<Byte, Integer> counts = new LinkedHashMap<>();
        int remaining = 0;
        for (var g : hologram.ghosts()) {
            if (satisfied(mc.level, g)) continue;
            remaining++;
            counts.merge(g.kind(), 1, Integer::sum);
        }

        GuiGraphics gg = event.getGuiGraphics();
        Font font = mc.font;
        int secLeft = Math.max(1, (int) ((DURATION_MS - elapsed + 999L) / 1000L));
        String title = remaining == 0
            ? "全息蓝图 · ✓ 槽位已补齐"
            : "全息蓝图 · 尚缺 " + remaining + " 处（" + secLeft + "s）";
        String footer = "潜行右键主控一键搭建/加高";

        int maxW = Math.max(font.width(title), font.width(footer));
        for (var e : counts.entrySet()) {
            String row = kindLabel(e.getKey()) + " ×" + e.getValue();
            maxW = Math.max(maxW, font.width(row) + 10);
        }
        int boxW = Math.max(138, maxW + 14);
        int rows = counts.isEmpty() ? 1 : counts.size();
        int boxH = 26 + rows * 11 + 12;
        int x = gg.guiWidth() - boxW - 8;
        int y = Math.max(40, (gg.guiHeight() - boxH) / 3);

        gg.fill(x, y, x + boxW, y + boxH, 0xB8081420);
        gg.fill(x, y, x + boxW, y + 1, remaining == 0 ? 0xFF4ADE80 : 0xFF38BDF8);
        gg.fill(x, y + boxH - 1, x + boxW, y + boxH, 0xFF334155);
        gg.drawString(font, title, x + 7, y + 5, remaining == 0 ? 0xFF6EE7B7 : 0xFFE2F5FF, false);

        // Countdown bar
        int barW = boxW - 14;
        int filled = (int) Math.round(barW * (1.0 - elapsed / (double) DURATION_MS));
        gg.fill(x + 7, y + 16, x + 7 + barW, y + 18, 0xFF1E293B);
        if (filled > 0) {
            gg.fill(x + 7, y + 16, x + 7 + filled, y + 18, remaining == 0 ? 0xFF4ADE80 : 0xFF38BDF8);
        }

        int ry = y + 22;
        if (counts.isEmpty()) {
            gg.drawString(font, "右键主控即可刷新并成型！", x + 7, ry, 0xFF86EFAC, false);
            ry += 11;
        } else {
            for (var e : counts.entrySet()) {
                int col = kindColor(e.getKey());
                gg.fill(x + 7, ry + 1, x + 13, ry + 7, col);
                gg.drawString(font, kindLabel(e.getKey()) + " ×" + e.getValue(), x + 17, ry, 0xFFE2E8F0, false);
                ry += 11;
            }
        }
        gg.drawString(font, footer, x + 7, ry + 1, 0xFF94A3B8, false);
    }

    private static String kindLabel(byte kind) {
        return switch (kind) {
            case 2 -> "科研观察玻璃";
            case 3 -> "清理阻挡/杂物";
            case 4 -> "底层机械块(可换仓)";
            case 5 -> "耐腐化工机械方块";
            case 6 -> "钛合金物流结构块";
            case 7 -> "物流底座(可换仓)";
            case 8 -> "戴森工程结构块";
            case 9 -> "戴森底座(可换仓)";
            default -> "标准工业机械方块";
        };
    }

    private static int kindColor(byte kind) {
        return switch (kind) {
            case 2 -> 0xFF73E6FF;
            case 3 -> 0xFFFF5247;
            case 4 -> 0xFFFFCC59;
            case 5 -> 0xFF59F285;
            case 6 -> 0xFFC7B8FF;
            case 7 -> 0xFFFAD17A;
            case 8 -> 0xFFFFD640;
            case 9 -> 0xFFFA9E47;
            default -> 0xFF59F2D9;
        };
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
