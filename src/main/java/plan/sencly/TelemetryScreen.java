package plan.sencly;

import java.util.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.EditBox;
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

/** Shared team production, power and freight dashboard. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class TelemetryScreen extends Screen {
    static final KeyMapping OPEN = new KeyMapping("key.sencly.telemetry", GLFW.GLFW_KEY_P, "key.categories.sencly");
    private static final String PREFIX = "telemetry.sencly.steady.";
    private int W, H;
    private EditBox search;
    private boolean perSecond;
    private List<ItemRow> filtered;
    private static Component label(String key, Object... args) { return Component.translatable(PREFIX + key, args); }
    private static final int BG = 0xff0a1724, HEADER = 0xff12273a, ROW = 0xff0f2030, ROW_ALT = 0xff13283b,
        BORDER = 0xff3b6178, CYAN = 0xff62efd9, AMBER = 0xffffc268, ROSE = 0xffff7e6b,
        GREEN = 0xff73e6a8, TEXT = 0xffe2f1f8, DIM = 0xff8ea9be;

    private Snapshot view;
    private int tab; // 0=production, 1=power, 2=stations
    private int sort; // 0=net status, 1=produced, 2=consumed, 3=net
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
            scr.filtered = null;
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
        W = Math.min(416, width - 8);
        H = Math.min(274, height - 26);
        left = (width - W) / 2;
        top = Math.max(22, (height - H) / 2);
        String query = search == null ? "" : search.getValue();
        search = addRenderableWidget(new EditBox(font, left + 9, top + 26, W - 156, 16, label("search")));
        search.setMaxLength(128);
        search.setHint(label("search"));
        search.setValue(query);
        search.setResponder(value -> { filtered = null; scroll = 0; });
        search.visible = tab == 0;
        filtered = null;
    }

    private void selectTab(int next) {
        tab = next;
        scroll = 0;
        setFocused(null);
        search.visible = tab == 0;
    }

    @Override
    public void tick() {
        if (++age % 20 == 0) PacketDistributor.sendToServer(new Request(false));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!search.isFocused() && OPEN.matches(keyCode, scanCode)) { onClose(); return true; }
        if (keyCode == GLFW.GLFW_KEY_TAB) { selectTab((tab + 1) % 3); return true; }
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
        if (!search.isMouseOver(mx, my)) setFocused(null);
        if (TeamTechScreen.clickConsoleBar(left, top, 1, mx, my)) return true;
        int rx = (int) mx - left, ry = (int) my - top;
        if (rx >= W - 20 && rx < W && ry >= 0 && ry < 22) { onClose(); return true; }
        if (ry >= 0 && ry < 22 && rx >= 0 && rx < 240) {
            selectTab(Math.min(2, rx / 80));
            return true;
        }
        if (tab == 0 && ry >= 26 && ry < 42 && rx >= W - 141 && rx < W - 101) {
            perSecond = !perSecond;
            return true;
        }
        if (tab == 0 && ry >= 26 && ry < 42 && rx >= W - 96 && rx < W - 8) {
            filtered = null;
            sort = (sort + 1) % 4;
            scroll = 0;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private ItemStack icon(String id) {
        if (id.equals("sencly:sulfuric_solution")) id = "sencly:sulfuric_acid";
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

        if (tab == 0) {
            search.render(g, mx, my, partial);
            renderProduction(g, mx, my);
        }
        else if (tab == 1) renderPower(g);
        else renderStations(g, mx, my);

        // Footer bar
        g.fill(left, top + H - 18, left + W, top + H, HEADER);
        g.fill(left, top + H - 18, left + W, top + H - 17, BORDER);
        if (tab != 0) g.drawString(font, Component.translatable("telemetry.sencly.footer"), left + 8, top + H - 13, DIM, false);
        else {
            var rows = rows();
            String count = rows.isEmpty() ? "0" : (scroll + 1) + "–" + Math.min(scroll + capacity(), rows.size()) + "/" + rows.size();
            g.drawString(font, label("rule"), left + 8, top + H - 13, DIM, false);
            right(g, count, left + W - 8, top + H - 13, DIM);
        }
    }

    private static int group(ItemRow row) {
        if (row.net() < 0) return 0;
        if (row.net() == 0) return 3;
        return row.steadySeconds() == FactoryTelemetry.WINDOW_SECONDS ? 1 : 2;
    }

    private String resourceName(ItemRow row) {
        return icon(row.itemId()).getHoverName().getString() + (row.itemId().equals("sencly:sulfuric_solution") ? " (mB)" : "");
    }

    private List<ItemRow> rows() {
        if (filtered != null) return filtered;
        String query = search.getValue().strip().toLowerCase(Locale.ROOT);
        Comparator<ItemRow> activity = Comparator.comparingLong((ItemRow r) -> (long) r.producedPerMin() + r.consumedPerMin()).reversed();
        Comparator<ItemRow> order = switch (sort) {
            case 1 -> Comparator.comparingInt(ItemRow::producedPerMin).reversed();
            case 2 -> Comparator.comparingInt(ItemRow::consumedPerMin).reversed();
            case 3 -> Comparator.comparingInt(ItemRow::net).reversed();
            default -> Comparator.comparingInt(TelemetryScreen::group).thenComparing(activity);
        };
        filtered = view.items().stream().filter(row -> query.isEmpty() || row.itemId().contains(query)
            || resourceName(row).toLowerCase(Locale.ROOT).contains(query)
            || row.target() > 0 && label("alias." + row.itemId().split(":")[1]).getString().contains(query))
            .sorted(order.thenComparing(ItemRow::itemId)).toList();
        return filtered;
    }

    private void right(GuiGraphics g, String text, int x, int y, int ink) {
        g.drawString(font, text, x - font.width(text), y, ink, false);
    }

    private String fit(String value, int available) {
        return font.width(value) <= available ? value
            : font.plainSubstrByWidth(value, Math.max(0, available - font.width("…"))) + "…";
    }

    private String rate(int value, boolean shortForm) {
        double n = Math.abs((double) value) / (perSecond ? 60 : 1);
        String sign = value < 0 ? "-" : "";
        if (shortForm && n >= 1000000) return sign + Math.round(n / 1000000) + "M";
        if (shortForm && n >= 10000) return sign + Math.round(n / 1000) + "k";
        if (n == Math.rint(n)) return sign + (long) n;
        return sign + String.format(Locale.ROOT, "%.2f", n);
    }

    private int capacity() { return Math.max(1, (H - 81) / 21); }

    private void renderProduction(GuiGraphics g, int mx, int my) {
        var unit = label(perSecond ? "second" : "minute");
        g.fill(left + W - 141, top + 26, left + W - 101, top + 42, 0xff19354a);
        g.drawCenteredString(font, unit, left + W - 121, top + 30, CYAN);
        g.fill(left + W - 96, top + 26, left + W - 8, top + 42, 0xff19354a);
        String[] sorts = {"", "prod", "cons", "net"};
        g.drawCenteredString(font, sort == 0 ? label("groups") : Component.translatable("telemetry.sencly.sort." + sorts[sort]),
            left + W - 52, top + 30, AMBER);
        int edge = left + W;
        g.drawString(font, label("item"), left + 10, top + 48, DIM, false);
        right(g, label("output").getString(), edge - 164, top + 48, CYAN);
        right(g, label("input").getString(), edge - 115, top + 48, AMBER);
        right(g, label("net").getString(), edge - 66, top + 48, TEXT);
        g.drawCenteredString(font, label("progress"), edge - 34, top + 48, DIM);

        var rows = rows();
        int visible = capacity();
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - visible));
        if (rows.isEmpty()) {
            g.drawCenteredString(font, label("none"), left + W / 2, top + H / 2, DIM);
            return;
        }
        if (rows.size() > visible) {
            int length = visible * 21;
            int start = top + 61 + scroll * length / rows.size();
            g.fill(edge - 6, start, edge - 4, start + Math.max(2, visible * length / rows.size()), CYAN);
        }
        ItemRow hovered = null;
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            var row = rows.get(scroll + i);
            int y = top + 61 + i * 21;
            boolean over = mx >= left + 8 && mx < edge - 8 && my >= y && my < y + 20;
            if (over) hovered = row;
            int ink = switch (group(row)) { case 0 -> ROSE; case 1 -> GREEN; case 2 -> CYAN; default -> DIM; };
            g.fill(left + 8, y, edge - 8, y + 20, over ? 0xff1a364d : (i & 1) == 0 ? ROW : ROW_ALT);
            g.fill(left + 8, y, left + 10, y + 20, ink);
            g.renderItem(icon(row.itemId()), left + 12, y + 2);
            g.drawString(font, fit(resourceName(row), W - 248), left + 31, y + 6, TEXT, false);
            right(g, rate(row.producedPerMin(), true), edge - 164, y + 6, CYAN);
            right(g, rate(row.consumedPerMin(), true), edge - 115, y + 6, AMBER);
            right(g, (row.net() > 0 ? "+" : "") + rate(row.net(), true), edge - 66, y + 6, ink);
            if (row.target() > 0) {
                g.fill(edge - 57, y + 15, edge - 11, y + 17, BORDER);
                g.fill(edge - 57, y + 15, edge - 57 + 46 * row.steadySeconds() / 60, y + 17, ink);
                g.drawCenteredString(font, row.steadySeconds() + "/60", edge - 34, y + 3, ink);
            } else g.drawCenteredString(font, "—", edge - 34, y + 6, DIM);
        }
        if (hovered != null) {
            var tips = new ArrayList<Component>();
            tips.add(Component.literal(resourceName(hovered)));
            tips.add(label("state." + group(hovered)));
            tips.add(label("details", rate(hovered.producedPerMin(), false), rate(hovered.consumedPerMin(), false),
                rate(hovered.net(), false), unit));
            if (hovered.target() > 0) {
                tips.add(label("target", rate(hovered.target(), false), unit, hovered.steadySeconds()));
                tips.add(label("rule"));
                if (hovered.itemId().equals("create:iron_sheet")) tips.add(label("sheet_source"));
            }
            g.renderComponentTooltip(font, tips, mx, my);
        }
    }

    private void renderPower(GuiGraphics g) {
        long totalGen = view.power().stream().mapToLong(PowerRow::genPerTick).sum();
        long totalDeliv = view.power().stream().mapToLong(PowerRow::deliveredPerTick).sum();
        g.drawString(font, fit(Component.translatable("telemetry.sencly.power.summary", totalGen, totalDeliv).getString(), W - 20),
            left + 10, top + 30, CYAN, false);

        if (view.power().isEmpty()) {
            g.drawCenteredString(font, Component.translatable("telemetry.sencly.power.empty"), left + W / 2, top + 115, DIM);
            return;
        }
        int maxVisible = Math.max(1, (H - 66) / 30);
        scroll = Math.clamp(scroll, 0, Math.max(0, view.power().size() - maxVisible));
        for (int i = 0; i < maxVisible && scroll + i < view.power().size(); i++) {
            PowerRow p = view.power().get(scroll + i);
            int ry = top + 48 + i * 30;
            g.fill(left + 8, ry, left + W - 8, ry + 27, (i & 1) == 0 ? ROW : ROW_ALT);
            g.drawString(font, fit(dimLabel(p.dimension()).getString(), 110), left + 14, ry + 5, TEXT, false);
            g.drawString(font, fit(Component.translatable("telemetry.sencly.power.row", p.genPerTick(), p.deliveredPerTick()).getString(), W - 140),
                left + 130, ry + 5, CYAN, false);
            int bx = left + 14, bw = W - 28;
            g.fill(bx, ry + 17, bx + bw, ry + 22, 0xff091420);
            int ratio = p.genPerTick() <= 0 ? 0 : (int) Math.clamp(bw * (long) p.deliveredPerTick() / p.genPerTick(), 0, bw);
            if (ratio > 0) g.fill(bx, ry + 17, bx + ratio, ry + 22, ratio > bw * 9 / 10 ? AMBER : GREEN);
        }
    }

    private void renderStations(GuiGraphics g, int mx, int my) {
        long alertCount = view.alerts().stream().filter(a -> !a.status().equals("ok")).count();
        g.drawString(font, Component.translatable("telemetry.sencly.stations.summary", view.alerts().size(), alertCount),
            left + 10, top + 30, alertCount > 0 ? AMBER : GREEN, false);

        if (view.alerts().isEmpty()) {
            g.drawCenteredString(font, Component.translatable("telemetry.sencly.stations.empty"), left + W / 2, top + 115, DIM);
            return;
        }
        int maxVisible = Math.max(1, (H - 64) / 20);
        scroll = Math.clamp(scroll, 0, Math.max(0, view.alerts().size() - maxVisible));
        for (int i = 0; i < maxVisible && scroll + i < view.alerts().size(); i++) {
            AlertRow a = view.alerts().get(scroll + i);
            int ry = top + 46 + i * 20;
            g.fill(left + 8, ry, left + W - 8, ry + 19, (i & 1) == 0 ? ROW : ROW_ALT);
            String kind = Component.translatable(a.interstellar() ? "telemetry.sencly.station.star" : "telemetry.sencly.station.planet").getString();
            String location = kind + " · " + dimLabel(a.dimension()).getString();
            g.drawString(font, fit(location, W - 230), left + 12, ry + 5, TEXT, false);
            g.drawString(font, fit(a.pos().toShortString(), 98), left + W - 213, ry + 5, DIM, false);
            if (mx >= left + 8 && mx < left + W - 8 && my >= ry && my < ry + 19) {
                g.renderComponentTooltip(font, List.of(Component.literal(location), Component.literal(a.pos().toShortString())), mx, my);
            }
            g.drawString(font, a.energyPct() + "%", left + W - 110, ry + 5, a.energyPct() < 20 ? ROSE : CYAN, false);
            int badgeColor = switch (a.status()) {
                case "low_power" -> ROSE;
                case "full", "stalled" -> AMBER;
                default -> GREEN;
            };
            g.drawString(font, Component.translatable("telemetry.sencly.status." + a.status()), left + W - 68, ry + 5, badgeColor, false);
        }
    }
}
