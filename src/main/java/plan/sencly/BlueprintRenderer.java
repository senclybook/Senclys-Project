package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * One survey per target and tick for the color-coded 3D holographic preview,
 * Aerospace Glass status strip, inventory shortfall BOM, and client mirror keybind.
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class BlueprintRenderer {
    private static final int MAX_BOM_ROWS = 8;
    private static final int MODEL_LIMIT = 72;

    // Color-coded readiness palette
    private static final int COL_READY = 0xFF3CE6F2;   // Plasma Cyan (#3CE6F2)
    private static final int COL_SHORT = 0xFFFFCA58;   // Amber Gold (#FFCA58)
    private static final int COL_BLOCKED = 0xFFFF5A6B; // Rose Red (#FF5A6B)

    static final KeyMapping MIRROR_KEY = new KeyMapping(
        "key.sencly.blueprint_mirror", GLFW.GLFW_KEY_M, "key.categories.sencly");

    private BlueprintRenderer() {}

    private enum Status { CLEAR, MATCHED, SHORT, BLOCKED }
    private record Spot(BlockPos pos, BlockState state, int facing, Status status) {}
    private record BillEntry(ItemStack stack, String name, int have, int need, boolean missing) {}
    private record Preview(BlockPos hit, AABB bounds, List<Spot> spots, List<BillEntry> bill,
                           boolean wrongOre, int readyBlocks, int shortBlocks, int blocked, int missing) {}

    private static CustomData source;
    private static BlueprintData plan;
    private static int turns;
    private static int mirrorMode;
    private static BlockPos anchor;
    private static Preview preview;
    private static long lastTick;
    private static net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension;

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(MIRROR_KEY);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        source = null;
        plan = null;
        preview = null;
        anchor = null;
        turns = 0;
        mirrorMode = BlueprintData.MIRROR_NONE;
        dimension = null;
    }

    private static InteractionHand heldPopulatedHand(Minecraft mc) {
        if (mc.player == null) return null;
        ItemStack main = mc.player.getMainHandItem();
        if (main.is(BlueprintTool.ITEM.get()) && BlueprintTool.readBlueprint(main) != null) {
            return InteractionHand.MAIN_HAND;
        }
        ItemStack off = mc.player.getOffhandItem();
        if (off.is(BlueprintTool.ITEM.get()) && BlueprintTool.readBlueprint(off) != null) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        boolean active = mc.player != null && mc.level != null && mc.player.isAlive()
            && !mc.player.isSpectator() && mc.screen == null && !SenclyHooks.isCutsceneActive();
        while (MIRROR_KEY.consumeClick()) {
            if (!active) continue;
            InteractionHand hand = heldPopulatedHand(mc);
            if (hand != null) {
                FxSounds.Client.click();
                PacketDistributor.sendToServer(new BlueprintTool.Flip(hand == InteractionHand.OFF_HAND));
            }
        }
    }

    @SubscribeEvent
    public static void onInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.player.isAlive() || mc.player.isSpectator()
                || mc.screen != null || !mc.player.isShiftKeyDown() || SenclyHooks.isCutsceneActive()) {
            return;
        }
        if (mc.hitResult == null || mc.hitResult.getType() != HitResult.Type.MISS) return;
        ItemStack main = mc.player.getMainHandItem();
        if (main.is(BlueprintTool.ITEM.get()) && BlueprintTool.readBlueprint(main) != null) {
            event.setCanceled(true);
            event.setSwingHand(false);
            FxSounds.Client.click();
            PacketDistributor.sendToServer(new BlueprintTool.Flip(false));
        }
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
            mirrorMode = BlueprintTool.mirrorMode(held);
            anchor = BlueprintTool.anchor(held);
            var saved = BlueprintTool.readBlueprint(held);
            plan = saved == null ? null : saved.transformed(turns, mirrorMode);
        }
        var hit = mc.hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
            ? block.getBlockPos() : null;
        if (preview != null && dimension == mc.level.dimension() && lastTick == mc.level.getGameTime()
                && Objects.equals(hit, preview.hit)) return preview;
        lastTick = mc.level.getGameTime();
        dimension = mc.level.dimension();
        if (plan == null) {
            if (anchor == null || hit == null) return null;
            return preview = new Preview(hit, new AABB(anchor).minmax(new AABB(hit)), List.of(), List.of(), false, 0, 0, 0, 0);
        }
        var origin = hit == null ? null : BlueprintTool.origin(hit, plan);
        var bounds = origin == null ? null : new AABB(origin.getX(), origin.getY(), origin.getZ(),
            origin.getX() + plan.sizeX, origin.getY() + plan.sizeY, origin.getZ() + plan.sizeZ);
        boolean wrongOre = plan.oreAnchor && (hit == null || !BlueprintTool.usableSeam(mc.level, hit));
        boolean creative = mc.player.isCreative();
        var needed = new LinkedHashMap<Item, Integer>();
        var available = new HashMap<Item, Integer>();
        var spots = new ArrayList<Spot>(plan.cells.size());
        int readyBlocks = 0;
        int shortBlocks = 0;
        int blocked = 0;
        for (var cell : plan.cells) {
            var state = BlueprintTool.placedState(cell);
            if (state == null) return null;
            var item = state.getBlock().asItem();
            var at = origin == null ? null : origin.offset(cell.dx(), cell.dy(), cell.dz());
            Status status = Status.CLEAR;
            if (at != null) {
                if (!mc.level.isInWorldBounds(at) || !mc.level.hasChunkAt(at) || !mc.level.getWorldBorder().isWithinBounds(at)) {
                    status = Status.BLOCKED;
                } else {
                    var old = mc.level.getBlockState(at);
                    if (BlueprintTool.matches(old, state)) status = Status.MATCHED;
                    else if (old.hasBlockEntity() || !old.canBeReplaced() || !mc.level.isUnobstructed(state, at, CollisionContext.empty())) {
                        status = Status.BLOCKED;
                    }
                }
            }
            if (status != Status.MATCHED) {
                int need = needed.merge(item, 1, Integer::sum);
                int have = available.computeIfAbsent(item, i -> BlueprintTool.available(mc.player, i));
                if (status == Status.BLOCKED) {
                    blocked++;
                } else if (!creative && have < need) {
                    status = Status.SHORT;
                    shortBlocks++;
                } else {
                    readyBlocks++;
                }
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
        return preview = new Preview(hit, bounds, spots, rows, wrongOre, readyBlocks, shortBlocks, blocked, missing);
    }

    private static final class Ghost extends VertexConsumerWrapper {
        Status mode = Status.CLEAR;
        Ghost(VertexConsumer out) { super(out); }
        @Override public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            int r, g, b, a;
            switch (mode) {
                case SHORT -> { // Amber Gold (#FFCA58)
                    r = Math.min(255, 112 + red * 3 / 5);
                    g = Math.min(255, 78 + green * 3 / 5);
                    b = Math.min(255, 22 + blue / 4);
                    a = alpha * 145 / 255;
                }
                case BLOCKED -> { // Rose Red (#FF5A6B)
                    r = Math.min(255, 134 + red / 2);
                    g = Math.min(255, 18 + green / 4);
                    b = Math.min(255, 28 + blue / 4);
                    a = alpha * 135 / 255;
                }
                default -> { // Plasma Cyan (#3CE6F2)
                    r = Math.min(255, 24 + red / 3);
                    g = Math.min(255, 92 + green * 3 / 5);
                    b = Math.min(255, 104 + blue * 3 / 5);
                    a = alpha * 162 / 255;
                }
            }
            parent.setColor(r, g, b, a);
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
        float pulse = 0.78f + 0.22f * (float) Math.sin((mc.level.getGameTime() % 40) * Math.PI / 20.0);
        pose.pushPose();
        try {
            pose.translate(-cam.x, -cam.y, -cam.z);
            var layer = RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS);
            var ghost = new Ghost(buffer.getBuffer(layer));
            int drawn = 0;
            for (var spot : view.spots) {
                if (spot.status == Status.MATCHED || spot.state.getRenderShape() != RenderShape.MODEL) {
                    continue;
                }
                if (++drawn > MODEL_LIMIT) break;
                ghost.mode = (spot.status == Status.BLOCKED || view.wrongOre) ? Status.BLOCKED
                    : spot.status == Status.SHORT ? Status.SHORT : Status.CLEAR;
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
            if (plan == null) {
                LevelRenderer.renderLineBox(pose, lines, view.bounds, 1.000f, 0.792f, 0.345f, 0.92f);
            } else if (view.wrongOre || view.blocked > 0) {
                LevelRenderer.renderLineBox(pose, lines, view.bounds, 1.000f, 0.353f, 0.420f, 0.94f);
            } else if (view.shortBlocks > 0) {
                LevelRenderer.renderLineBox(pose, lines, view.bounds, 1.000f, 0.792f, 0.345f, 0.90f);
            } else {
                LevelRenderer.renderLineBox(pose, lines, view.bounds, 0.235f, 0.902f, 0.949f, 0.88f);
            }

            for (var spot : view.spots) {
                var box = new AABB(spot.pos);
                switch (spot.status) {
                    case MATCHED -> LevelRenderer.renderLineBox(pose, lines, box.inflate(.005), 0.30f, 0.72f, 0.96f, 0.45f);
                    case BLOCKED -> {
                        LevelRenderer.renderLineBox(pose, lines, box.inflate(.012), 1.000f, 0.353f, 0.420f, pulse);
                        crossMark(pose, lines, spot.pos, pulse);
                    }
                    case SHORT -> LevelRenderer.renderLineBox(pose, lines, box.deflate(.022), 1.000f, 0.792f, 0.345f, 0.96f);
                    case CLEAR -> LevelRenderer.renderLineBox(pose, lines, box.deflate(.035), 0.235f, 0.902f, 0.949f, 0.72f);
                }
                if (spot.facing >= 0 && spot.facing < 4 && spot.status != Status.MATCHED && spot.status != Status.BLOCKED) {
                    arrow(pose, lines, spot);
                }
            }
            buffer.endBatch(RenderType.lines());
        } finally { pose.popPose(); }
    }

    private static void crossMark(PoseStack pose, VertexConsumer lines, BlockPos pos, float alpha) {
        var last = pose.last();
        float y = pos.getY() + 1.015f;
        float x0 = pos.getX() + 0.14f, x1 = pos.getX() + 0.86f;
        float z0 = pos.getZ() + 0.14f, z1 = pos.getZ() + 0.86f;
        lines.addVertex(last, x0, y, z0).setColor(1.000f, 0.353f, 0.420f, alpha).setNormal(last, 0.707f, 0f, 0.707f);
        lines.addVertex(last, x1, y, z1).setColor(1.000f, 0.353f, 0.420f, alpha).setNormal(last, 0.707f, 0f, 0.707f);
        lines.addVertex(last, x1, y, z0).setColor(1.000f, 0.353f, 0.420f, alpha).setNormal(last, -0.707f, 0f, 0.707f);
        lines.addVertex(last, x0, y, z1).setColor(1.000f, 0.353f, 0.420f, alpha).setNormal(last, -0.707f, 0f, 0.707f);
    }

    private static void arrow(PoseStack pose, VertexConsumer lines, Spot spot) {
        Direction d = Direction.from2DDataValue(spot.facing);
        int dx = d.getStepX(), dz = d.getStepZ();
        float x = spot.pos.getX() + .5f + .2f * dx, z = spot.pos.getZ() + .5f + .2f * dz;
        float y = spot.pos.getY() + (spot.state.getBlock() instanceof MachineBlock m && m.belt ? .40f : 1.02f);
        int r = spot.status == Status.SHORT ? 255 : 150;
        int g = spot.status == Status.SHORT ? 202 : 255;
        int b = spot.status == Status.SHORT ? 88 : 255;
        for (int side = -1; side <= 1; side += 2) {
            float sx = -.32f * dx + .18f * side * dz, sz = -.32f * dz - .18f * side * dx;
            lines.addVertex(pose.last(), x, y, z).setColor(r, g, b, 255).setNormal(pose.last(), sx, 0, sz);
            lines.addVertex(pose.last(), x + sx, y, z + sz).setColor(r, g, b, 255).setNormal(pose.last(), sx, 0, sz);
        }
    }

    @SubscribeEvent
    public static void renderHud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var view = survey(mc);
        if (view == null || plan == null) return;
        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        renderOverlayStrip(g, font, view);
        renderBomPanel(g, font, mc.player.isCreative(), view);
    }

    /** Compact bottom-center Aerospace Glass status strip: dims, rotation, mirror, and ready/short/blocked counts. */
    private static void renderOverlayStrip(GuiGraphics g, Font font, Preview view) {
        int screenW = g.guiWidth();
        int screenH = g.guiHeight();
        String dimPart = plan.sizeX + "×" + plan.sizeY + "×" + plan.sizeZ;
        String rotPart = (turns * 90) + "°";
        String mirPart = BlueprintTool.mirrorLabel(mirrorMode);
        String readyPart = "就绪 " + view.readyBlocks;
        String shortPart = "缺料 " + view.shortBlocks;
        String blockPart = "阻塞 " + view.blocked;
        String sep = "  ·  ";
        String slash = " / ";

        String fullLine = dimPart + sep + rotPart + sep + "镜像: " + mirPart + sep
            + readyPart + slash + shortPart + slash + blockPart;
        String hintLine = "潜行右键施工 · 潜行右键空气旋转 · M 切换镜像 · 双击清空";

        int maxW = Math.max(180, screenW - 24);
        int w = Math.min(maxW, Math.max(font.width(fullLine), font.width(hintLine)) + 20);
        int h = 30;
        int x = (screenW - w) / 2;
        int y = Math.max(8, screenH - 76);

        int accent = (view.wrongOre || view.blocked > 0) ? COL_BLOCKED
            : view.shortBlocks > 0 ? COL_SHORT : COL_READY;

        g.fill(x, y, x + w, y + h, 0xD80B1420);
        g.fill(x, y, x + w, y + 2, accent);
        g.fill(x, y + h - 1, x + w, y + h, 0x882B4157);
        g.fill(x, y + 2, x + 1, y + h - 1, 0x772B4157);
        g.fill(x + w - 1, y + 2, x + w, y + h - 1, 0x772B4157);

        int lineW = font.width(fullLine);
        if (lineW <= w - 10) {
            int cx = x + (w - lineW) / 2;
            int cy = y + 6;
            g.drawString(font, dimPart, cx, cy, ControlDeck.AERO_CERAMIC, false); cx += font.width(dimPart);
            g.drawString(font, sep, cx, cy, 0xFF4F6B82, false); cx += font.width(sep);
            g.drawString(font, rotPart, cx, cy, COL_READY, false); cx += font.width(rotPart);
            g.drawString(font, sep, cx, cy, 0xFF4F6B82, false); cx += font.width(sep);
            String mirFull = "镜像: " + mirPart;
            int mirCol = mirrorMode == BlueprintData.MIRROR_NONE ? 0xFFA4BACB : ControlDeck.AERO_ORANGE;
            g.drawString(font, mirFull, cx, cy, mirCol, false); cx += font.width(mirFull);
            g.drawString(font, sep, cx, cy, 0xFF4F6B82, false); cx += font.width(sep);
            g.drawString(font, readyPart, cx, cy, COL_READY, false); cx += font.width(readyPart);
            g.drawString(font, slash, cx, cy, 0xFF4F6B82, false); cx += font.width(slash);
            g.drawString(font, shortPart, cx, cy, view.shortBlocks > 0 ? COL_SHORT : 0xFF6B8194, false); cx += font.width(shortPart);
            g.drawString(font, slash, cx, cy, 0xFF4F6B82, false); cx += font.width(slash);
            g.drawString(font, blockPart, cx, cy, view.blocked > 0 ? COL_BLOCKED : 0xFF6B8194, false);
        } else {
            g.drawCenteredString(font, truncate(font, fullLine, w - 10), x + w / 2, y + 6, accent);
        }
        g.drawCenteredString(font, truncate(font, hintLine, w - 10), x + w / 2, y + 18, 0xFF9CB6CB);
    }

    private static void renderBomPanel(GuiGraphics g, Font font, boolean creative, Preview view) {
        var entries = view.bill;
        int screenW = g.guiWidth();
        int screenH = g.guiHeight();

        String titleStr = (view.missing > 0 ? Component.translatable("blueprint.sencly.missing_list", view.missing)
            : Component.translatable("blueprint.sencly.hud_title")).getString();
        String countStr = Component.translatable("blueprint.sencly.hud_blocks", plan.cells.size()).getString();
        String dimStr = plan.sizeX + "×" + plan.sizeY + "×" + plan.sizeZ + "  " + turns * 90 + "°"
            + (mirrorMode == BlueprintData.MIRROR_NONE ? "" : " " + BlueprintTool.mirrorLabel(mirrorMode));
        var state = view.wrongOre ? Component.translatable("blueprint.sencly.ore_target")
            : view.blocked > 0 ? Component.translatable("blueprint.sencly.blocked_count", view.blocked)
            : entries.isEmpty() ? Component.translatable("blueprint.sencly.nothing_to_place")
            : view.missing == 0 ? Component.translatable("blueprint.sencly.ready") : Component.empty();
        String hint1 = Component.translatable(view.missing > 0 ? "blueprint.sencly.stock_hint" : "blueprint.sencly.hud_hint_1").getString();

        int pad = 7;
        int rowH = 17;
        int rows = view.missing > 0 ? view.missing : entries.size();
        int shown = Math.min(rows, Math.clamp((screenH - 96) / rowH, 1, MAX_BOM_ROWS));
        int extra = rows - shown;
        int first = extra == 0 ? 0 : (int) ((lastTick / 60) % ((rows + shown - 1) / shown)) * shown;
        first = Math.min(first, extra);
        int extraH = extra > 0 ? 12 : 0;

        int headerW = font.width(titleStr) + 12 + font.width(countStr);
        int metaW = font.width(dimStr) + font.width(state) + 8;
        int hintW = font.width(hint1);
        int desiredW = Math.max(176, Math.max(Math.max(headerW, metaW), hintW) + pad * 2);
        int panelW = Math.min(Math.clamp(desiredW, 176, 232), Math.max(140, screenW / 2 - 16));
        int panelH = pad + 27 + shown * rowH + extraH + 6 + 9 + pad;

        int x = screenW - panelW - 10;
        int y = Math.max(8, Math.min((screenH - panelH) / 2, screenH - panelH - 86));

        int accent = (view.wrongOre || view.blocked > 0) ? COL_BLOCKED
            : view.missing > 0 ? COL_SHORT : COL_READY;
        // Frosted Aerospace Glass backdrop & hairline frame
        g.fill(x, y, x + panelW, y + panelH, 0xD40B1420);
        g.fill(x, y, x + panelW, y + 2, accent);
        g.fill(x, y + panelH - 1, x + panelW, y + panelH, 0x882B4157);
        g.fill(x, y + 2, x + 1, y + panelH - 1, 0x772B4157);
        g.fill(x + panelW - 1, y + 2, x + panelW, y + panelH - 1, 0x772B4157);

        // Header
        int cy = y + pad;
        g.drawString(font, titleStr, x + pad, cy, 0xFFEAF6FF, true);
        g.drawString(font, countStr, x + panelW - pad - font.width(countStr), cy, COL_READY, false);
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
            int qtyColor = (creative || !e.missing) ? COL_READY : COL_BLOCKED;
            int nameX = x + pad + 19;
            int maxNameW = Math.max(24, panelW - pad * 2 - 19 - qtyW - 6);
            String label = truncate(font, e.name, maxNameW);
            g.drawString(font, label, nameX, cy + 4, e.missing ? 0xFFF5D8DC : 0xFFD8E6F2, false);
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
