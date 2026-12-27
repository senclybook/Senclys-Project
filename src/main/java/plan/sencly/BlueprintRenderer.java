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
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;

/** One survey per target and tick for both the translucent preview and the inventory shortfall. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class BlueprintRenderer {
    private static final int MAX_BOM_ROWS = 8;

    private BlueprintRenderer() {}

    private static final int MODEL_LIMIT = 72;
    private enum Status { CLEAR, MATCHED, SHORT, BLOCKED }
    private record Spot(BlockPos pos, BlockState state, int facing, Status status) {}
    private record BillEntry(ItemStack stack, String name, int have, int need, boolean missing) {}
    private record Preview(BlockPos hit, AABB bounds, List<Spot> spots, List<BillEntry> bill,
                           boolean wrongOre, int blocked, int missing) {}
    private static CustomData source;
    private static BlueprintData plan;
    private static int turns;
    private static BlockPos anchor;
    private static Preview preview;
    private static long lastTick;
    private static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension;

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        source = null;
        plan = null;
        preview = null;
        anchor = null;
        dimension = null;
    }

    private static Preview survey(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.screen != null || mc.options.hideGui) return null;
        ItemStack held = mc.player.getMainHandItem();
        if (!held.is(BlueprintTool.ITEM.get())) held = mc.player.getOffhandItem();
        if (!held.is(BlueprintTool.ITEM.get())) return null;
        CustomData data = held.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        if (source != data) {
            source = data;
            preview = null;
            turns = BlueprintTool.rotation(held);
            anchor = BlueprintTool.anchor(held);
            var saved = BlueprintTool.readBlueprint(held);
            plan = saved == null ? null : saved.rotated(turns);
        }
        var hit = mc.hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
            ? block.getBlockPos() : null;
        if (preview != null && dimension == mc.level.dimension() && lastTick == mc.level.getGameTime()
                && Objects.equals(hit, preview.hit)) return preview;
        lastTick = mc.level.getGameTime();
        dimension = mc.level.dimension();
        if (plan == null) {
            if (anchor == null || hit == null) return null;
            return preview = new Preview(hit, new AABB(anchor).minmax(new AABB(hit)), List.of(), List.of(), false, 0, 0);
        }
        var origin = hit == null ? null : BlueprintTool.origin(hit, plan);
        var bounds = origin == null ? null : new AABB(origin.getX(), origin.getY(), origin.getZ(),
            origin.getX() + plan.sizeX, origin.getY() + plan.sizeY, origin.getZ() + plan.sizeZ);
        boolean wrongOre = plan.oreAnchor && (hit == null || !BlueprintTool.usableSeam(mc.level, hit));
        boolean creative = mc.player.isCreative();
        var needed = new LinkedHashMap<Item, Integer>();
        var available = new HashMap<Item, Integer>();
        var spots = new ArrayList<Spot>();
        int blocked = 0;
        for (var cell : plan.cells) {
            var state = BlueprintTool.placedState(cell);
            if (state == null) return null;
            var item = state.getBlock().asItem();
            var at = origin == null ? null : origin.offset(cell.dx(), cell.dy(), cell.dz());
            Status status = Status.CLEAR;
            if (at != null) {
                if (!mc.level.isInWorldBounds(at) || !mc.level.hasChunkAt(at) || !mc.level.getWorldBorder().isWithinBounds(at))
                    status = Status.BLOCKED;
                else {
                    var old = mc.level.getBlockState(at);
                    if (BlueprintTool.matches(old, state)) status = Status.MATCHED;
                    else if (old.hasBlockEntity() || !old.canBeReplaced() || !mc.level.isUnobstructed(state, at, CollisionContext.empty()))
                        status = Status.BLOCKED;
                }
            }
            if (status != Status.MATCHED) {
                int need = needed.merge(item, 1, Integer::sum);
                int have = available.computeIfAbsent(item, i -> BlueprintTool.available(mc.player, i));
                if (status == Status.BLOCKED) blocked++;
                else if (!creative && have < need) status = Status.SHORT;
            }
            if (at != null) spots.add(new Spot(at, state, cell.facing2D(), status));
        }
        int missing = 0;
        var rows = new ArrayList<BillEntry>();
        for (var entry : needed.entrySet()) {
            var item = entry.getKey();
            int have = available.get(item), need = entry.getValue();
            boolean shortfall = !creative && have < need;
            if (shortfall) missing++;
            rows.add(new BillEntry(new ItemStack(item), item.getDescription().getString(), have, need, shortfall));
        }
        rows.sort(Comparator.comparing(BillEntry::missing).thenComparingInt(e -> e.need - e.have).reversed());
        return preview = new Preview(hit, bounds, spots, rows, wrongOre, blocked, missing);
    }

    private static final class Ghost extends VertexConsumerWrapper {
        boolean missing;
        Ghost(VertexConsumer out) { super(out); }
        @Override public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            if (missing) parent.setColor(76 + red * 2 / 3, green * 2 / 3, blue / 3, alpha / 2);
            else parent.setColor(red / 2, 48 + green * 4 / 5, 51 + blue * 4 / 5, alpha * 3 / 5);
            return this;
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc = Minecraft.getInstance();
        var view = survey(mc);
        if (view == null || view.bounds == null) return;
        var pose = event.getPoseStack();
        var cam = event.getCamera().getPosition();
        var buffer = mc.renderBuffers().bufferSource();
        pose.pushPose();
        try {
            pose.translate(-cam.x, -cam.y, -cam.z);
            var layer = RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS);
            var ghost = new Ghost(buffer.getBuffer(layer));
            int drawn = 0;
            for (var spot : view.spots) {
                if (spot.status == Status.MATCHED || spot.status == Status.BLOCKED || spot.state.getRenderShape() != RenderShape.MODEL)
                    continue;
                if (++drawn > MODEL_LIMIT) break;
                ghost.missing = spot.status == Status.SHORT || view.wrongOre;
                pose.pushPose();
                try {
                    pose.translate(spot.pos.getX() + .04, spot.pos.getY() + .04, spot.pos.getZ() + .04);
                    pose.scale(.92f, .92f, .92f);
                    mc.getBlockRenderer().renderSingleBlock(spot.state, pose, ignored -> ghost,
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                } finally { pose.popPose(); }
            }
            buffer.endBatch(layer);
            var lines = buffer.getBuffer(RenderType.lines());
            if (plan == null || view.wrongOre || view.blocked > 0)
                LevelRenderer.renderLineBox(pose, lines, view.bounds, 1f, .68f, .22f, .9f);
            else LevelRenderer.renderLineBox(pose, lines, view.bounds, .35f, .94f, .86f, .85f);
            for (var spot : view.spots) {
                var box = new AABB(spot.pos);
                switch (spot.status) {
                    case MATCHED -> LevelRenderer.renderLineBox(pose, lines, box.inflate(.005), .30f, .72f, 1f, .55f);
                    case BLOCKED -> LevelRenderer.renderLineBox(pose, lines, box.inflate(.01), 1f, .28f, .15f, 1f);
                    case SHORT -> LevelRenderer.renderLineBox(pose, lines, box.deflate(.025), 1f, .68f, .25f, 1f);
                    case CLEAR -> LevelRenderer.renderLineBox(pose, lines, box.deflate(.045), .4f, .92f, .72f, .32f);
                }
                if (spot.facing >= 0 && spot.facing < 4 && spot.status != Status.MATCHED && spot.status != Status.BLOCKED)
                    arrow(pose, lines, spot);
            }
            buffer.endBatch(RenderType.lines());
        } finally { pose.popPose(); }
    }

    private static void arrow(PoseStack pose, VertexConsumer lines, Spot spot) {
        Direction d = Direction.from2DDataValue(spot.facing);
        int dx = d.getStepX(), dz = d.getStepZ();
        float x = spot.pos.getX() + .5f + .2f * dx, z = spot.pos.getZ() + .5f + .2f * dz;
        float y = spot.pos.getY() + (spot.state.getBlock() instanceof MachineBlock m && m.belt ? .40f : 1.02f);
        for (int side = -1; side <= 1; side += 2) {
            float sx = -.32f * dx + .18f * side * dz, sz = -.32f * dz - .18f * side * dx;
            lines.addVertex(pose.last(), x, y, z).setColor(255, 235, 138, 255).setNormal(pose.last(), sx, 0, sz);
            lines.addVertex(pose.last(), x + sx, y, z + sz).setColor(255, 235, 138, 255).setNormal(pose.last(), sx, 0, sz);
        }
    }

    @SubscribeEvent
    public static void renderHud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var view = survey(mc);
        if (view == null || plan == null) return;
        var entries = view.bill;
        boolean creative = mc.player.isCreative();

        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        int screenW = g.guiWidth();
        int screenH = g.guiHeight();

        String titleStr = (view.missing > 0 ? Component.translatable("blueprint.sencly.missing_list", view.missing)
            : Component.translatable("blueprint.sencly.hud_title")).getString();
        String countStr = Component.translatable("blueprint.sencly.hud_blocks", plan.cells.size()).getString();
        String dimStr = plan.sizeX + "×" + plan.sizeY + "×" + plan.sizeZ + "  " + turns * 90 + "°";
        var state = view.wrongOre ? Component.translatable("blueprint.sencly.ore_target")
            : view.blocked > 0 ? Component.translatable("blueprint.sencly.blocked_count", view.blocked)
            : entries.isEmpty() ? Component.translatable("blueprint.sencly.nothing_to_place")
            : view.missing == 0 ? Component.translatable("blueprint.sencly.ready") : Component.empty();
        String hint1 = Component.translatable(view.missing > 0 ? "blueprint.sencly.stock_hint" : "blueprint.sencly.hud_hint_1").getString();

        int pad = 7;
        int rowH = 17;
        int rows = view.missing > 0 ? view.missing : entries.size();
        int shown = Math.min(rows, Math.clamp((screenH - 90) / rowH, 1, MAX_BOM_ROWS));
        int extra = rows - shown;
        int first = extra == 0 ? 0 : (int) ((lastTick / 60) % ((rows + shown - 1) / shown)) * shown;
        first = Math.min(first, extra);
        int extraH = extra > 0 ? 12 : 0;

        int headerW = font.width(titleStr) + 12 + font.width(countStr);
        int metaW = font.width(dimStr) + font.width(state) + 8;
        int hintW = font.width(hint1);
        int desiredW = Math.max(172, Math.max(Math.max(headerW, metaW), hintW) + pad * 2);
        int panelW = Math.min(Math.clamp(desiredW, 172, 228), Math.max(140, screenW / 2 - 16));
        int panelH = pad + 27 + shown * rowH + extraH + 6 + 9 + pad;

        int x = screenW - panelW - 10;
        int y = Math.max(8, (screenH - panelH) / 2);

        int accent = view.wrongOre || view.blocked > 0 || view.missing > 0 ? 0xFFFFAF60 : 0xFF56E6D4;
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
        var status = truncate(font, state.getString(), panelW - pad * 2 - font.width(dimStr) - 6);
        g.drawString(font, status, x + panelW - pad - font.width(status), cy, accent, false);
        cy += 12;
        g.fill(x + pad, cy, x + panelW - pad, cy + 1, 0x553A5B73);
        cy += 4;

        // Material rows
        for (int i = 0; i < shown; i++) {
            BillEntry e = entries.get(first + i);
            if (!e.stack.isEmpty()) {
                g.renderFakeItem(e.stack, x + pad, cy);
            }
            String qty = e.missing ? "−" + (e.need - e.have) : creative ? "∞/" + e.need : e.have + "/" + e.need;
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
