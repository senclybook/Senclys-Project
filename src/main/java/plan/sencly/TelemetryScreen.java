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

import static plan.sencly.ControlDeck.*;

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
    private static final int ROW_PITCH = 21;
    private static final int UNIT_LEFT = 159, UNIT_WIDTH = 58;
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
        search = addRenderableWidget(new EditBox(font, left + 14, top + 30, W - 184, 10, label("search")));
        search.setBordered(false);
        search.setTextColor(ICE);
        search.setMaxLength(128);
        search.setHint(label("search"));
        search.setValue(query);
        search.setResponder(value -> { filtered = null; scroll = 0; });
        search.visible = tab == 0;
        filtered = null;
    }

    private void selectTab(int next) {
        ControlDeck.click();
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
        if (rx >= W - 20 && rx < W && ry >= 0 && ry < 22) { ControlDeck.click(); onClose(); return true; }
        if (ry >= 0 && ry < 22 && rx >= 0 && rx < 240) {
            selectTab(Math.min(2, rx / 80));
            return true;
        }
        if (tab == 0 && inside(rx, ry, 8, 26, W - 172, 16) && !search.isMouseOver(mx, my)) {
            setFocused(search);
            return true;
        }
        if (tab == 0 && inside(rx, ry, W - UNIT_LEFT, 26, UNIT_WIDTH, 16)) {
            boolean wantSecond = rx >= W - UNIT_LEFT + UNIT_WIDTH / 2;
            if (wantSecond != perSecond) {
                ControlDeck.click();
                perSecond = wantSecond;
            }
            return true;
        }
        if (tab == 0 && ry >= 26 && ry < 42 && rx >= W - 96 && rx < W - 8) {
            filtered = null;
            ControlDeck.click();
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
        g.fill(0, 0, width, height, VEIL);
        List<Component> tips;
        try (var panel = enter(g, mx, my)) { tips = drawDeck(g, mx, my, partial); }
        if (!tips.isEmpty()) g.renderComponentTooltip(font, tips, mx, my);
    }

    private List<Component> drawDeck(GuiGraphics g, int mx, int my, float partial) {
        TeamTechScreen.renderConsoleBar(g, font, left, top, 1, mx, my);
        frame(g, left, top, W, H, TeamTechScreen.AERO_CYAN);
        TeamTechScreen.aeroShell(g, left, top, W, H, TeamTechScreen.AERO_CYAN);
        int edge = left + W;
        String[] tabKeys = {"telemetry.sencly.tab.prod", "telemetry.sencly.tab.power", "telemetry.sencly.tab.stations"};
        for (int i = 0; i < 3; i++) {
            int x = left + i * 80;
            boolean over = inside(mx, my, x, top, 80, 22);
            headerTab(g, x, top, 80, 22, Component.translatable(tabKeys[i]), i == tab, over);
            if (i == tab) g.fill(x + 11, top + 19, x + 78, top + 21, TeamTechScreen.AERO_ORANGE);
        }
        if (!view.teamName().isBlank()) {
            TeamTechScreen.aeroPill(g, left + 244, top + 4, Math.max(24, W - 266), 13, TeamTechScreen.AERO_CYAN);
            fit(g, Component.literal(view.teamName()), left + 249, top + 6, W - 274, ICE);
        }
        button(g, edge - 19, top + 3, 15, 14, Component.literal("×"), ROSE, inside(mx, my, edge - 20, top, 20, 22), true);

        List<Component> tips = List.of();
        if (tab == 0) {
            editFrame(g, left + 8, top + 26, W - 172, 16, search.isFocused());
            search.render(g, mx, my, partial);
            tips = renderProduction(g, mx, my);
        } else if (tab == 1) renderPower(g);
        else tips = renderStations(g, mx, my);

        int footer = top + H - 18;
        TeamTechScreen.aeroSurface(g, left + 6, footer, W - 12, 14, true);
        g.fill(left + 7, footer + 2, left + 9, footer + 12, TeamTechScreen.AERO_ORANGE);
        var message = tab == 0 ? label("rule") : Component.translatable("telemetry.sencly.footer");
        int available = W - 22;
        if (tab == 0) {
            int size = rows().size();
            String count = size == 0 ? "0" : (scroll + 1) + "–" + Math.min(scroll + capacity(), size) + "/" + size;
            right(g, count, edge - 10, footer + 3, TeamTechScreen.AERO_CYAN);
            available -= font.width(count) + 12;
        }
        fit(g, message, left + 12, footer + 3, available, FAINT);
        if (inside(mx, my, left + 8, footer, available, 16) && font.width(message) > available) tips = List.of(message);
        return tips;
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

    private String rate(int value, boolean shortForm) {
        double n = Math.abs((double) value) / (perSecond ? 60 : 1);
        String sign = value < 0 ? "-" : "";
        if (shortForm && n >= 1000000) return sign + Math.round(n / 1000000) + "M";
        if (shortForm && n >= 10000) return sign + Math.round(n / 1000) + "k";
        if (n == Math.rint(n)) return sign + (long) n;
        return sign + String.format(Locale.ROOT, "%.2f", n);
    }

    private int capacity() { return Math.max(1, (H - 81) / ROW_PITCH); }

    private void scrollbar(GuiGraphics g, int size, int visible, int start, int pitch) {
        if (size <= visible) return;
        int length = visible * pitch - 1, x = left + W - 6;
        int thumb = Math.max(3, visible * length / size);
        int y = top + start + scroll * (length - thumb) / (size - visible);
        g.fill(x, top + start, x + 2, top + start + length, EDGE);
        g.fill(x, y, x + 2, y + thumb, BLUE);
    }

    private List<Component> renderProduction(GuiGraphics g, int mx, int my) {
        int edge = left + W;
        var unit = label(perSecond ? "second" : "minute");
        int ux = edge - UNIT_LEFT;
        boolean focus = inside(mx, my, ux, top + 26, UNIT_WIDTH, 16);
        plate(g, ux, top + 26, UNIT_WIDTH, 16, blend(EDGE, ICE, glow(g, ux, top + 26, UNIT_WIDTH, 16, focus)));
        for (int i = 0; i < 2; i++) {
            boolean on = (i == 1) == perSecond;
            int x = ux + i * UNIT_WIDTH / 2;
            int half = UNIT_WIDTH / 2;
            float light = glow(g, x, top + 26, half, 16, inside(mx, my, x, top + 26, half, 16));
            int dip = press(g, x, top + 26, half, 16);
            plate(g, x + 1, top + 27 + dip, half - 2, 14 - dip, on ? blend(BLUE, ICE, light) : blend(WELL, RAISED, light));
            center(g, label(i == 1 ? "second" : "minute"), x + 1, top + 30 + dip, half - 2, on ? WELL : blend(FAINT, ICE, light));
        }
        String[] sorts = {"", "prod", "cons", "net"};
        var order = sort == 0 ? label("groups") : Component.translatable("telemetry.sencly.sort." + sorts[sort]);
        button(g, edge - 96, top + 26, 88, 16, order, BLUE, inside(mx, my, edge - 96, top + 26, 88, 16), true);
        TeamTechScreen.aeroSurface(g, left + 7, top + 45, W - 14, 14, true);
        section(g, left + 10, top + 48, W - 235, label("item"));
        center(g, label("net").copy().append(unit), edge - 217, top + 48, 78, FAINT);
        center(g, label("progress"), edge - 132, top + 48, 117, FAINT);

        var rows = rows();
        int visible = capacity();
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - visible));
        if (rows.isEmpty()) {
            TeamTechScreen.aeroSurface(g, left + 7, top + 60, W - 14, H - 80, false);
            center(g, view.items().isEmpty() ? Component.translatable("telemetry.sencly.prod.empty") : label("none"),
                left + 12, top + H / 2, W - 24, FAINT);
            return List.of();
        }
        scrollbar(g, rows.size(), visible, 61, ROW_PITCH);
        ItemRow hovered = null;
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            var row = rows.get(scroll + i);
            int y = top + 61 + i * ROW_PITCH;
            boolean over = inside(mx, my, left + 8, y, W - 16, 20);
            if (over) hovered = row;
            int ink = switch (group(row)) {
                case 0 -> ROSE;
                case 1 -> TeamTechScreen.AERO_CYAN;
                case 2 -> row.target() > 0 ? TeamTechScreen.AERO_ORANGE : TeamTechScreen.AERO_CYAN;
                default -> FAINT;
            };
            float light = glow(g, left + 8, y, W - 16, 20, over);
            g.fill(left + 8, y, edge - 8, y + 20, blend((i & 1) == 0 ? TeamTechScreen.AERO_PANEL : TeamTechScreen.AERO_SLATE, 0xF41E2B3E, light));
            g.renderOutline(left + 8, y, W - 16, 20, over ? TeamTechScreen.AERO_CYAN : TeamTechScreen.AERO_STEEL);
            g.fill(left + 9, y + 1, left + 11, y + 19, ink);
            g.renderItem(icon(row.itemId()), left + 23, y + 2);
            fit(g, Component.literal(resourceName(row)), left + 44, y + 6, W - 265, ICE);
            right(g, (row.net() > 0 ? "+" : "") + rate(row.net(), true), edge - 149, y + 6, ink);
            if (row.target() > 0) {
                int seconds = row.steadySeconds();
                meter(g, edge - 132, y + 6, 68, 7, seconds, FactoryTelemetry.WINDOW_SECONDS, ink);
                if (seconds == FactoryTelemetry.WINDOW_SECONDS) badge(g, edge - 60, y + 3, 48, label("qualified"), TeamTechScreen.AERO_CYAN);
                else center(g, Component.literal(seconds + "/" + FactoryTelemetry.WINDOW_SECONDS), edge - 60, y + 6, 48, ink);
            } else center(g, Component.literal("—"), edge - 132, y + 6, 117, FAINT);
        }
        if (hovered == null) return List.of();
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
        return tips;
    }

    private void renderPower(GuiGraphics g) {
        long totalGen = view.power().stream().mapToLong(PowerRow::genPerTick).sum();
        long totalDeliv = view.power().stream().mapToLong(PowerRow::deliveredPerTick).sum();
        section(g, left + 8, top + 30, W - 16, Component.translatable("telemetry.sencly.power.summary", totalGen, totalDeliv));
        if (view.power().isEmpty()) {
            center(g, Component.translatable("telemetry.sencly.power.empty"), left + 12, top + H / 2, W - 24, FAINT);
            return;
        }
        int maxVisible = Math.max(1, (H - 66) / 30);
        scroll = Math.clamp(scroll, 0, Math.max(0, view.power().size() - maxVisible));
        scrollbar(g, view.power().size(), maxVisible, 48, 30);
        for (int i = 0; i < maxVisible && scroll + i < view.power().size(); i++) {
            PowerRow p = view.power().get(scroll + i);
            int ry = top + 48 + i * 30;
            int ink = p.deliveredPerTick() * 10L > p.genPerTick() * 9L ? AMBER : TEAL;
            card(g, left + 8, ry, W - 16, 27, ink);
            fit(g, dimLabel(p.dimension()), left + 15, ry + 4, 108, ICE);
            fit(g, Component.translatable("telemetry.sencly.power.row", p.genPerTick(), p.deliveredPerTick()),
                left + 130, ry + 4, W - 145, ink);
            meter(g, left + 15, ry + 16, W - 30, 7, p.deliveredPerTick(), p.genPerTick(), ink);
        }
    }

    private List<Component> renderStations(GuiGraphics g, int mx, int my) {
        long alertCount = view.alerts().stream().filter(a -> !a.status().equals("ok")).count();
        section(g, left + 8, top + 30, W - 16, Component.translatable("telemetry.sencly.stations.summary", view.alerts().size(), alertCount));
        if (view.alerts().isEmpty()) {
            center(g, Component.translatable("telemetry.sencly.stations.empty"), left + 12, top + H / 2, W - 24, FAINT);
            return List.of();
        }
        int maxVisible = Math.max(1, (H - 64) / ROW_PITCH);
        scroll = Math.clamp(scroll, 0, Math.max(0, view.alerts().size() - maxVisible));
        scrollbar(g, view.alerts().size(), maxVisible, 46, ROW_PITCH);
        List<Component> tips = List.of();
        for (int i = 0; i < maxVisible && scroll + i < view.alerts().size(); i++) {
            AlertRow a = view.alerts().get(scroll + i);
            int y = top + 46 + i * ROW_PITCH;
            String kind = Component.translatable(a.interstellar() ? "telemetry.sencly.station.star" : "telemetry.sencly.station.planet").getString();
            var location = Component.literal(kind + " · ").append(dimLabel(a.dimension()));
            var coordinates = Component.literal(a.pos().toShortString());
            var state = Component.translatable("telemetry.sencly.status." + a.status());
            int ink = switch (a.status()) {
                case "low_power" -> ROSE;
                case "full", "stalled" -> TeamTechScreen.AERO_ORANGE;
                default -> TeamTechScreen.AERO_CYAN;
            };
            boolean over = inside(mx, my, left + 8, y, W - 16, 20);
            if (over) tips = List.of(location, coordinates, state);
            float light = glow(g, left + 8, y, W - 16, 20, over);
            g.fill(left + 8, y, left + W - 8, y + 20, blend((i & 1) == 0 ? TeamTechScreen.AERO_PANEL : TeamTechScreen.AERO_SLATE, 0xF41E2B3E, light));
            g.renderOutline(left + 8, y, W - 16, 20, over ? TeamTechScreen.AERO_CYAN : TeamTechScreen.AERO_STEEL);
            g.fill(left + 9, y + 1, left + 11, y + 19, ink);
            fit(g, location, left + 15, y + 6, W - 241, ICE);
            fit(g, coordinates, left + W - 222, y + 6, 108, FAINT);
            right(g, a.energyPct() + "%", left + W - 77, y + 6, a.energyPct() < 20 ? ROSE : TeamTechScreen.AERO_CYAN);
            badge(g, left + W - 69, y + 3, 57, state, ink);
        }
        return tips;
    }
}
