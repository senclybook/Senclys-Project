package plan.sencly;

import java.util.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import plan.sencly.FactoryTelemetry.*;

/** Dyson-Sphere-style global production, sector power, and logistics station alert dashboard ([P]). */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class TelemetryScreen extends Screen {
    static final KeyMapping OPEN = new KeyMapping("key.sencly.telemetry", GLFW.GLFW_KEY_P, "key.categories.sencly");
    private static final int W = 380, H = 250;
    private static final int BG = 0xff0a1724, HEADER = 0xff12273a, ROW = 0xff0f2030, ROW_ALT = 0xff13283b,
        BORDER = 0xff3b6178, CYAN = 0xff62efd9, AMBER = 0xffffc268, ROSE = 0xffff7e6b,
        GREEN = 0xff73e6a8, TEXT = 0xffe2f1f8, DIM = 0xff8ea9be;

    private Snapshot view;
    private int tab; // 0=production, 1=power, 2=stations
    private int sort; // 0=activity, 1=produced, 2=consumed, 3=net
    private int scroll, age;
    private int left, top;
    private final Map<String, ItemStack> iconCache = new HashMap<>();

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent e) {
        e.register(OPEN);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        var mc = Minecraft.getInstance();
        while (OPEN.consumeClick()) {
            if (mc.player != null && mc.player.isAlive() && mc.screen == null) {
                PacketDistributor.sendToServer(new Request(true));
            }
        }
        Snapshot s = FactoryTelemetry.latest;
        FactoryTelemetry.latest = null;
        if (s == null || mc.player == null || !mc.player.isAlive()) return;
        if (s.open() && (mc.screen == null || mc.screen instanceof TelemetryScreen || mc.screen instanceof TeamTechScreen || mc.screen instanceof ProductionScreen)) {
            mc.setScreen(new TelemetryScreen(s));
        } else if (mc.screen instanceof TelemetryScreen scr) {
            scr.view = s;
            scr.age = 0;
        }
    }

    private TelemetryScreen(Snapshot snap) {
        super(Component.translatable("telemetry.sencly.title"));
        this.view = snap;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = Math.max(22, (height - H) / 2);
    }

    @Override
    public void tick() {
        if (++age % 20 == 0) PacketDistributor.sendToServer(new Request(false));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (OPEN.matches(keyCode, scanCode)) { onClose(); return true; }
        if (keyCode == GLFW.GLFW_KEY_TAB) { tab = (tab + 1) % 3; scroll = 0; return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (dy != 0) {
            scroll = Math.max(0, scroll + (dy < 0 ? 1 : -1));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        if (TeamTechScreen.clickConsoleBar(left, top, 1, mx, my)) return true;
        int rx = (int) mx - left, ry = (int) my - top;
        if (rx >= W - 20 && rx < W && ry >= 0 && ry < 22) { onClose(); return true; }
        if (ry >= 0 && ry < 22 && rx >= 0 && rx < 240) {
            tab = Math.min(2, rx / 80);
            scroll = 0;
            return true;
        }
        if (tab == 0 && ry >= 26 && ry < 42 && rx >= W - 96 && rx < W - 8) {
            sort = (sort + 1) % 4;
            scroll = 0;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private ItemStack icon(String id) {
        return iconCache.computeIfAbsent(id, k -> {
            var rl = ResourceLocation.tryParse(k);
            var item = rl == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.AIR);
            return new ItemStack(item == Items.AIR ? Items.IRON_INGOT : item);
        });
    }

    private static Component dimLabel(String dim) {
        if (dim.equals("minecraft:overworld")) return Component.translatable("telemetry.sencly.dim.overworld");
        if (dim.equals("sencly_stellaris:star_space")) return Component.translatable("telemetry.sencly.dim.space");
        if (dim.startsWith("sencly_stellaris:world_")) {
            return Component.translatable("telemetry.sencly.dim.planet", dim.substring("sencly_stellaris:world_".length()));
        }
        return Component.literal(dim);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0x99040c16);
        TeamTechScreen.renderConsoleBar(g, font, left, top, 1, mx, my);
        g.fill(left - 1, top - 1, left + W + 1, top + H + 1, BORDER);
        g.fill(left, top, left + W, top + H, BG);

        // Header tabs
        g.fill(left, top, left + W, top + 22, HEADER);
        String[] tabKeys = {"telemetry.sencly.tab.prod", "telemetry.sencly.tab.power", "telemetry.sencly.tab.stations"};
        for (int i = 0; i < 3; i++) {
            int tx = left + i * 80;
            if (tab == i) g.fill(tx, top + 20, tx + 80, top + 22, CYAN);
            g.drawCenteredString(font, Component.translatable(tabKeys[i]), tx + 40, top + 7, tab == i ? CYAN : DIM);
        }
        String teamBadge = view.teamName().isEmpty() ? "" : view.teamName();
        int maxTeamW = W - 266;
        if (!teamBadge.isEmpty()) {
            if (font.width(teamBadge) > maxTeamW) teamBadge = font.plainSubstrByWidth(teamBadge, Math.max(0, maxTeamW - font.width("…"))) + "…";
            g.drawString(font, teamBadge, left + 248, top + 7, DIM, false);
        }
        g.drawString(font, "×", left + W - 13, top + 7, TEXT, false);

        if (tab == 0) renderProduction(g, mx, my);
        else if (tab == 1) renderPower(g);
        else renderStations(g);

        // Footer bar
        g.fill(left, top + H - 18, left + W, top + H, HEADER);
        g.fill(left, top + H - 18, left + W, top + H - 17, BORDER);
        g.drawString(font, Component.translatable("telemetry.sencly.footer"), left + 8, top + H - 13, DIM, false);
    }

    private void renderProduction(GuiGraphics g, int mx, int my) {
        g.drawString(font, Component.translatable("telemetry.sencly.prod.header"), left + 10, top + 30, CYAN, false);
        String[] sortKeys = {"telemetry.sencly.sort.all", "telemetry.sencly.sort.prod", "telemetry.sencly.sort.cons", "telemetry.sencly.sort.net"};
        g.fill(left + W - 96, top + 26, left + W - 8, top + 41, 0xff19354a);
        g.drawCenteredString(font, Component.translatable(sortKeys[sort]), left + W - 52, top + 30, AMBER);

        var rows = new ArrayList<>(view.items());
        switch (sort) {
            case 1 -> rows.sort(Comparator.comparingInt(ItemRow::producedPerMin).reversed());
            case 2 -> rows.sort(Comparator.comparingInt(ItemRow::consumedPerMin).reversed());
            case 3 -> rows.sort(Comparator.comparingInt((ItemRow r) -> r.producedPerMin() - r.consumedPerMin()).reversed());
            default -> rows.sort(Comparator.comparingInt((ItemRow r) -> r.producedPerMin() + r.consumedPerMin()).reversed());
        }

        int maxVisible = 9;
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - maxVisible));
        if (rows.isEmpty()) {
            g.drawCenteredString(font, Component.translatable("telemetry.sencly.prod.empty"), left + W / 2, top + 115, DIM);
            return;
        }
        int peak = rows.stream().mapToInt(r -> Math.max(r.producedPerMin(), r.consumedPerMin())).max().orElse(1);
        ItemRow hoveredRow = null;
        ItemStack hoveredStack = ItemStack.EMPTY;
        for (int i = 0; i < maxVisible && scroll + i < rows.size(); i++) {
            ItemRow r = rows.get(scroll + i);
            int ry = top + 46 + i * 20;
            boolean over = mx >= left + 8 && mx < left + W - 8 && my >= ry && my < ry + 19;
            g.fill(left + 8, ry, left + W - 8, ry + 19, over ? 0xff1a364d : (i & 1) == 0 ? ROW : ROW_ALT);
            ItemStack st = icon(r.itemId());
            if (over) { hoveredRow = r; hoveredStack = st; }
            g.renderItem(st, left + 10, ry + 1);
            String name = st.getHoverName().getString();
            if (font.width(name) > 102) name = font.plainSubstrByWidth(name, 96) + "…";
            g.drawString(font, name, left + 30, ry + 5, TEXT, false);

            // Mini dual bar for produced vs consumed
            int bx = left + 138, bw = 68;
            int pw = (int) ((long) bw * r.producedPerMin() / Math.max(1, peak));
            int cw = (int) ((long) bw * r.consumedPerMin() / Math.max(1, peak));
            g.fill(bx, ry + 5, bx + bw, ry + 9, 0xff0a1724);
            if (pw > 0) g.fill(bx, ry + 5, bx + Math.max(2, pw), ry + 9, CYAN);
            g.fill(bx, ry + 11, bx + bw, ry + 15, 0xff0a1724);
            if (cw > 0) g.fill(bx, ry + 11, bx + Math.max(2, cw), ry + 15, AMBER);

            g.drawString(font, "+" + r.producedPerMin() + "/m", left + 212, ry + 5, CYAN, false);
            g.drawString(font, "-" + r.consumedPerMin() + "/m", left + 266, ry + 5, AMBER, false);
            int net = r.producedPerMin() - r.consumedPerMin();
            g.drawString(font, (net >= 0 ? "+" : "") + net, left + 324, ry + 5, net > 0 ? GREEN : net < 0 ? ROSE : DIM, false);
        }
        if (hoveredRow != null) {
            int net = hoveredRow.producedPerMin() - hoveredRow.consumedPerMin();
            g.renderComponentTooltip(font, List.of(
                hoveredStack.getHoverName(),
                Component.literal("§b+" + hoveredRow.producedPerMin() + "/m  §6-" + hoveredRow.consumedPerMin() + "/m  §f(" + (net >= 0 ? "+" : "") + net + "/m)")
            ), mx, my);
        }
    }

    private void renderPower(GuiGraphics g) {
        long totalGen = view.power().stream().mapToLong(PowerRow::genPerTick).sum();
        long totalDeliv = view.power().stream().mapToLong(PowerRow::deliveredPerTick).sum();
        g.drawString(font, Component.translatable("telemetry.sencly.power.summary", totalGen, totalDeliv),
            left + 10, top + 30, CYAN, false);

        if (view.power().isEmpty()) {
            g.drawCenteredString(font, Component.translatable("telemetry.sencly.power.empty"), left + W / 2, top + 115, DIM);
            return;
        }
        int maxVisible = 6;
        scroll = Math.clamp(scroll, 0, Math.max(0, view.power().size() - maxVisible));
        for (int i = 0; i < maxVisible && scroll + i < view.power().size(); i++) {
            PowerRow p = view.power().get(scroll + i);
            int ry = top + 48 + i * 30;
            g.fill(left + 8, ry, left + W - 8, ry + 27, (i & 1) == 0 ? ROW : ROW_ALT);
            g.drawString(font, dimLabel(p.dimension()), left + 14, ry + 5, TEXT, false);
            g.drawString(font, Component.translatable("telemetry.sencly.power.row", p.genPerTick(), p.deliveredPerTick()),
                left + 130, ry + 5, CYAN, false);
            int bx = left + 14, bw = W - 28;
            g.fill(bx, ry + 17, bx + bw, ry + 22, 0xff091420);
            int ratio = p.genPerTick() <= 0 ? 0 : (int) Math.clamp(bw * (long) p.deliveredPerTick() / p.genPerTick(), 0, bw);
            if (ratio > 0) g.fill(bx, ry + 17, bx + ratio, ry + 22, ratio > bw * 9 / 10 ? AMBER : GREEN);
        }
    }

    private void renderStations(GuiGraphics g) {
        long alertCount = view.alerts().stream().filter(a -> !a.status().equals("ok")).count();
        g.drawString(font, Component.translatable("telemetry.sencly.stations.summary", view.alerts().size(), alertCount),
            left + 10, top + 30, alertCount > 0 ? AMBER : GREEN, false);

        if (view.alerts().isEmpty()) {
            g.drawCenteredString(font, Component.translatable("telemetry.sencly.stations.empty"), left + W / 2, top + 115, DIM);
            return;
        }
        int maxVisible = 9;
        scroll = Math.clamp(scroll, 0, Math.max(0, view.alerts().size() - maxVisible));
        for (int i = 0; i < maxVisible && scroll + i < view.alerts().size(); i++) {
            AlertRow a = view.alerts().get(scroll + i);
            int ry = top + 46 + i * 20;
            g.fill(left + 8, ry, left + W - 8, ry + 19, (i & 1) == 0 ? ROW : ROW_ALT);
            String kind = Component.translatable(a.interstellar() ? "telemetry.sencly.station.star" : "telemetry.sencly.station.planet").getString();
            g.drawString(font, kind + " · " + dimLabel(a.dimension()).getString(), left + 12, ry + 5, TEXT, false);
            g.drawString(font, a.pos().toShortString(), left + 150, ry + 5, DIM, false);
            g.drawString(font, a.energyPct() + "%", left + 252, ry + 5, a.energyPct() < 20 ? ROSE : CYAN, false);
            int badgeColor = switch (a.status()) {
                case "low_power" -> ROSE;
                case "full", "stalled" -> AMBER;
                default -> GREEN;
            };
            g.drawString(font, Component.translatable("telemetry.sencly.status." + a.status()), left + 292, ry + 5, badgeColor, false);
        }
    }
}
