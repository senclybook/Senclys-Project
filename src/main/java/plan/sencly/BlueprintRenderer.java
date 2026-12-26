package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Renders live holographic wireframes and bill-of-materials HUD for the Factory Blueprint. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class BlueprintRenderer {
    private static final int MAX_BOM_ROWS = 8;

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
            // Outer bounding box: glowing cyan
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
                boolean matched = !clear && BuiltInRegistries.BLOCK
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

    private record BillEntry(ItemStack stack, String name, int have, int need, boolean missing) {}

    @SubscribeEvent
    public static void renderHud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || mc.options.hideGui) return;
        ItemStack held = mc.player.getMainHandItem();
        if (!held.is(BlueprintTool.ITEM.get())) return;
        BlueprintData bp = BlueprintTool.readBlueprint(held);
        if (bp == null) return;

        int rotDeg = BlueprintTool.rotation(held) * 90;
        BlueprintData rotated = bp.rotated(BlueprintTool.rotation(held));
        boolean creative = mc.player.getAbilities().instabuild;

        var invCounts = new HashMap<Item, Integer>();
        if (!creative) {
            for (ItemStack s : mc.player.getInventory().items) {
                if (!s.isEmpty()) invCounts.merge(s.getItem(), s.getCount(), Integer::sum);
            }
            for (ItemStack s : mc.player.getInventory().offhand) {
                if (!s.isEmpty()) invCounts.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }

        var entries = new ArrayList<BillEntry>(bp.bill().size());
        for (var e : bp.bill().entrySet()) {
            ResourceLocation rl = ResourceLocation.tryParse(e.getKey());
            Item item = rl != null ? BuiltInRegistries.ITEM.get(rl) : Items.AIR;
            ItemStack icon = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
            String name = item == Items.AIR ? e.getKey() : item.getDescription().getString();
            int need = e.getValue();
            int have = creative ? need : invCounts.getOrDefault(item, 0);
            boolean missing = !creative && have < need;
            entries.add(new BillEntry(icon, name, have, need, missing));
        }
        entries.sort((a, b) -> {
            int m = Boolean.compare(b.missing, a.missing);
            if (m != 0) return m;
            int c = Integer.compare(b.need, a.need);
            if (c != 0) return c;
            return a.name.compareTo(b.name);
        });

        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        int screenW = g.guiWidth();
        int screenH = g.guiHeight();

        String titleStr = Component.translatable("blueprint.sencly.hud_title").getString();
        String countStr = Component.translatable("blueprint.sencly.hud_blocks", bp.cells.size()).getString();
        String dimStr = rotated.sizeX + "×" + rotated.sizeY + "×" + rotated.sizeZ + "  " + rotDeg + "°";
        String hint1 = Component.translatable("blueprint.sencly.hud_hint_1").getString();

        int pad = 7;
        int rowH = 17;
        int shown = Math.min(entries.size(), MAX_BOM_ROWS);
        int extra = entries.size() - shown;
        int extraH = extra > 0 ? 12 : 0;

        int headerW = font.width(titleStr) + 12 + font.width(countStr);
        int metaW = font.width(dimStr);
        int hintW = font.width(hint1);
        int desiredW = Math.max(172, Math.max(Math.max(headerW, metaW), hintW) + pad * 2);
        int panelW = Math.min(Math.clamp(desiredW, 172, 228), Math.max(140, screenW - 20));
        int panelH = pad + 27 + shown * rowH + extraH + 6 + 9 + pad;

        int x = screenW - panelW - 10;
        int y = Math.max(8, (screenH - panelH) / 2);

        int accent = 0xFF56E6D4;
        // Frosted panel backdrop & hairline frame
        g.fill(x, y, x + panelW, y + panelH, 0xCC0C131C);
        g.fill(x, y, x + panelW, y + 2, accent);
        g.fill(x, y + panelH - 1, x + panelW, y + panelH, 0x88284357);
        g.fill(x, y + 2, x + 1, y + panelH - 1, 0x77284357);
        g.fill(x + panelW - 1, y + 2, x + panelW, y + panelH - 1, 0x77284357);

        // Header
        int cy = y + pad;
        g.drawString(font, titleStr, x + pad, cy, 0xFFEAF6FF, true);
        g.drawString(font, countStr, x + panelW - pad - font.width(countStr), cy, 0xFF8BEAD8, false);
        cy += 11;
        g.drawString(font, dimStr, x + pad, cy, 0xFFA4BACB, false);
        cy += 12;
        g.fill(x + pad, cy, x + panelW - pad, cy + 1, 0x553A5B73);
        cy += 4;

        // Material rows
        for (int i = 0; i < shown; i++) {
            BillEntry e = entries.get(i);
            if (!e.stack.isEmpty()) {
                g.renderFakeItem(e.stack, x + pad, cy);
            }
            String qty = creative ? ("\u221E/" + e.need) : (e.have + "/" + e.need);
            int qtyW = font.width(qty);
            int qtyColor = (creative || !e.missing) ? 0xFF56F0A8 : 0xFFFF6E6E;
            int nameX = x + pad + 19;
            int maxNameW = Math.max(24, panelW - pad * 2 - 19 - qtyW - 6);
            String label = truncate(font, e.name, maxNameW);
            g.drawString(font, label, nameX, cy + 4, e.missing ? 0xFFF3D8D8 : 0xFFD8E6F2, false);
            g.drawString(font, qty, x + panelW - pad - qtyW, cy + 4, qtyColor, false);
            cy += rowH;
        }
        if (extra > 0) {
            String more = Component.translatable("blueprint.sencly.hud_more", extra).getString();
            g.drawString(font, more, x + pad + 2, cy + 1, 0xFF8EA4B8, false);
            cy += extraH;
        }

        // Footer hint
        cy += 2;
        g.fill(x + pad, cy, x + panelW - pad, cy + 1, 0x553A5B73);
        cy += 4;
        g.drawString(font, truncate(font, hint1, panelW - pad * 2), x + pad, cy, 0xFF7FA0B8, false);
    }

    private static String truncate(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) return text;
        int ellW = font.width("…");
        if (maxWidth <= ellW) return "";
        return font.plainSubstrByWidth(text, maxWidth - ellW) + "…";
    }
}
