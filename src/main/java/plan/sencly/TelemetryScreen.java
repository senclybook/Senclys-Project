package plan.sencly;

import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import plan.sencly.FactoryTelemetry.*;

import static plan.sencly.ControlDeck.*;
import static plan.sencly.TeamTechScreen.AERO_CYAN;
import static plan.sencly.TeamTechScreen.AERO_ORANGE;

/** Full-screen holographic production, power grid & freight station telemetry console. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class TelemetryScreen extends Screen {
    static final KeyMapping OPEN = new KeyMapping("key.sencly.telemetry", GLFW.GLFW_KEY_P, "key.categories.sencly");
    private static final String PREFIX = "telemetry.sencly.steady.";
    private static final String[] CONSOLE_TABS = {
        "console.sencly.tab_tech", "console.sencly.tab_telemetry", "console.sencly.tab_settings"
    };
    private static final String[] VIEW_TABS = {"产能监控", "电力网络", "站点运行"};

    private static final int HOLO_BORDER = 0xFF27455E;
    private static final int EMERALD = 0xFF3BE8B0;
    private static final int ALERT_RED = 0xFFFF5268;
    private static final float OPEN_DURATION_MS = 300f;
    private static final float CLOSE_DURATION_MS = 190f;

    private Snapshot view;
    private EditBox search;
    private boolean perSecond;
    private boolean onlyBottlenecks;
    private boolean onlyAlertStations;
    private List<ItemRow> filtered;
    private int tab; // 0=production, 1=power, 2=stations
    private int sort; // 0=net status, 1=produced, 2=consumed, 3=net
    private int scroll, age;
    private final Map<String, ItemStack> iconCache = new HashMap<>();
    private final Map<String, Float> btnAnim = new HashMap<>();

    // Holographic open/close & dock animation state
    private long openedAt;
    private boolean closing;
    private long closingAt;
    private long lastFrameMs;
    private float dockIndicatorPos = 0f;
    private String pressedHitId;
    private long pressedUntilMs;

    private record HitRect(String id, int x, int y, int w, int h) {
        boolean hits(double mx, double my) { return inside(mx, my, x, y, w, h); }
    }
    private final List<HitRect> uiHits = new ArrayList<>();

    // Cached search frame geometry for init() and mouseClicked()
    private int searchFrameX, searchFrameY, searchFrameW, searchFrameH;

    private static Component label(String key, Object... args) {
        return Component.translatable(PREFIX + key, args);
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent e) {
        e.register(OPEN);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        FactoryTelemetry.clearClientHistory();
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
        if (s.open() && (mc.screen == null || mc.screen instanceof TelemetryScreen
                || mc.screen instanceof TeamTechScreen || mc.screen instanceof ProductionScreen)) {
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
        this.openedAt = Util.getMillis();
        this.lastFrameMs = openedAt;
    }

    @Override public boolean isPauseScreen() { return false; }

    private boolean isCompact() { return height < 270 || width < 500; }
    private int headerBottom() { return height < 270 ? 26 : 29; }
    private int dockHeight() { return height < 270 ? 20 : 24; }
    private int dockTop() { return height - dockHeight() - 6; }
    private int panelLeft() { return 8; }
    private int panelTop() { return headerBottom() + 4; }
    private int panelWidth() { return Math.max(240, width - 16); }
    private int panelHeight() { return Math.max(120, dockTop() - 5 - panelTop()); }

    private void computeSearchBounds() {
        int px = panelLeft(), py = panelTop(), pw = panelWidth();
        boolean compact = isCompact();
        int toolY = py + 5;
        int toolH = compact ? 15 : 17;
        int allW = compact ? 30 : 34;
        int botW = compact ? 64 : 84;
        int filterW = allW + botW + 2;
        int unitW = compact ? 48 : 54;
        int sortW = compact ? 66 : 84;
        int sx = px + 8 + filterW + 5;
        int rightBlock = unitW + 4 + sortW + 8;
        int sw = Math.max(60, px + pw - rightBlock - 5 - sx);
        searchFrameX = sx;
        searchFrameY = toolY;
        searchFrameW = sw;
        searchFrameH = toolH;
    }

    @Override
    protected void init() {
        computeSearchBounds();
        String query = search == null ? "" : search.getValue();
        int clearReserve = 14;
        search = addRenderableWidget(new EditBox(font,
            searchFrameX + 5, searchFrameY + (searchFrameH - 9) / 2,
            Math.max(36, searchFrameW - 8 - clearReserve), 10, label("search")));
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
        if (tab == next) return;
        ControlDeck.click();
        tab = next;
        scroll = 0;
        setFocused(null);
        if (search != null) search.visible = tab == 0;
    }

    private void switchConsole(int index) {
        if (index == 1) return;
        ControlDeck.click();
        var mc = Minecraft.getInstance();
        if (index == 0) PacketDistributor.sendToServer(new TeamTechNet.OpenRequest());
        else if (index == 2) mc.setScreen(new ProductionScreen());
    }

    @Override
    public void onClose() {
        if (closing) {
            super.onClose();
            return;
        }
        closing = true;
        closingAt = Util.getMillis();
        ControlDeck.click();
    }

    @Override
    public void tick() {
        if (!closing && ++age % 20 == 0) {
            PacketDistributor.sendToServer(new Request(false));
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (search != null && !search.isFocused() && OPEN.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_TAB) {
            int step = (modifiers & GLFW.GLFW_MOD_SHIFT) == 0 ? 1 : -1;
            selectTab(Math.floorMod(tab + step, 3));
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (closing) return true;
        if (dy != 0) {
            scroll = Math.max(0, scroll + (dy < 0 ? 1 : -1));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (closing) return true;
        if (button != 0) return super.mouseClicked(mx, my, button);
        if (search != null && !search.isMouseOver(mx, my)) setFocused(null);

        for (int i = uiHits.size() - 1; i >= 0; i--) {
            HitRect hr = uiHits.get(i);
            if (hr.hits(mx, my)) {
                pressedHitId = hr.id;
                pressedUntilMs = Util.getMillis() + 120;
                handleHit(hr.id);
                return true;
            }
        }
        if (tab == 0 && search != null
                && inside(mx, my, searchFrameX, searchFrameY, searchFrameW, searchFrameH)
                && !search.isMouseOver(mx, my)) {
            setFocused(search);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private void handleHit(String id) {
        if (id.startsWith("console:")) {
            switchConsole(Integer.parseInt(id.substring(8)));
        } else if (id.startsWith("view:")) {
            selectTab(Integer.parseInt(id.substring(5)));
        } else if (id.equals("util:close")) {
            onClose();
        } else if (id.equals("pill:power")) {
            selectTab(1);
        } else if (id.equals("pill:bottleneck")) {
            ControlDeck.click();
            tab = 0;
            onlyBottlenecks = true;
            filtered = null;
            scroll = 0;
            if (search != null) search.visible = true;
        } else if (id.equals("pill:stations")) {
            selectTab(2);
        } else if (id.equals("prod:all")) {
            if (onlyBottlenecks) {
                ControlDeck.click();
                onlyBottlenecks = false;
                filtered = null;
                scroll = 0;
            }
        } else if (id.equals("prod:bottleneck")) {
            if (!onlyBottlenecks) {
                ControlDeck.click();
                onlyBottlenecks = true;
                filtered = null;
                scroll = 0;
            }
        } else if (id.equals("prod:clear_search")) {
            if (search != null) {
                ControlDeck.click();
                search.setValue("");
                filtered = null;
                scroll = 0;
            }
        } else if (id.equals("unit:min")) {
            if (perSecond) { ControlDeck.click(); perSecond = false; }
        } else if (id.equals("unit:sec")) {
            if (!perSecond) { ControlDeck.click(); perSecond = true; }
        } else if (id.equals("prod:sort")) {
            ControlDeck.click();
            sort = (sort + 1) % 4;
            filtered = null;
            scroll = 0;
        } else if (id.equals("sta:all")) {
            if (onlyAlertStations) { ControlDeck.click(); onlyAlertStations = false; scroll = 0; }
        } else if (id.equals("sta:alert")) {
            if (!onlyAlertStations) { ControlDeck.click(); onlyAlertStations = true; scroll = 0; }
        }
    }

    // ---- Data & Classification Helpers ----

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

    /** 0 = deficit (consumed > produced), 1 = tight balance (<12% surplus), 2 = healthy surplus, 3 = idle. */
    private static int healthState(ItemRow row) {
        if (row.net() < 0) return 0;
        if (row.consumedPerMin() > 0 && row.net() * 100L < row.producedPerMin() * 12L) return 1;
        if (row.producedPerMin() > 0) return 2;
        return 3;
    }

    private static int group(ItemRow row) {
        if (row.net() < 0) return 0;
        if (row.net() == 0) return 3;
        return row.steadySeconds() == FactoryTelemetry.WINDOW_SECONDS ? 1 : 2;
    }

    private String resourceName(ItemRow row) {
        return icon(row.itemId()).getHoverName().getString()
            + (row.itemId().equals("sencly:sulfuric_solution") ? " (mB)" : "");
    }

    private int bottleneckCount() {
        int n = 0;
        for (var r : view.items()) {
            if (healthState(r) <= 1) n++;
        }
        return n;
    }

    private List<ItemRow> rows() {
        if (filtered != null) return filtered;
        String query = search == null ? "" : search.getValue().strip().toLowerCase(Locale.ROOT);
        Comparator<ItemRow> activity = Comparator.comparingLong((ItemRow r) -> (long) r.producedPerMin() + r.consumedPerMin()).reversed();
        Comparator<ItemRow> order = switch (sort) {
            case 1 -> Comparator.comparingInt(ItemRow::producedPerMin).reversed();
            case 2 -> Comparator.comparingInt(ItemRow::consumedPerMin).reversed();
            case 3 -> Comparator.comparingInt(ItemRow::net).reversed();
            default -> Comparator.comparingInt(TelemetryScreen::healthState).thenComparing(activity);
        };
        filtered = view.items().stream()
            .filter(row -> !onlyBottlenecks || healthState(row) <= 1)
            .filter(row -> query.isEmpty() || row.itemId().contains(query)
                || resourceName(row).toLowerCase(Locale.ROOT).contains(query)
                || row.target() > 0 && label("alias." + row.itemId().split(":")[1]).getString().contains(query))
            .sorted(order.thenComparing(ItemRow::itemId))
            .toList();
        return filtered;
    }

    private String rate(int value, boolean shortForm) {
        double n = Math.abs((double) value) / (perSecond ? 60.0 : 1.0);
        String sign = value < 0 ? "-" : "";
        if (shortForm && n >= 1_000_000) return sign + String.format(Locale.ROOT, "%.1fM", n / 1_000_000.0);
        if (shortForm && n >= 10_000) return sign + Math.round(n / 1000.0) + "k";
        if (shortForm && n >= 1_000) return sign + String.format(Locale.ROOT, "%.1fk", n / 1000.0);
        if (n == Math.rint(n)) return sign + (long) n;
        return sign + String.format(Locale.ROOT, shortForm ? "%.1f" : "%.2f", n);
    }

    private static String formatFe(long value) {
        long abs = Math.abs(value);
        String sign = value < 0 ? "-" : "";
        if (abs >= 1_000_000L) return sign + String.format(Locale.ROOT, "%.2fM", abs / 1_000_000.0);
        if (abs >= 10_000L) return sign + String.format(Locale.ROOT, "%.1fk", abs / 1000.0);
        if (abs >= 1_000L) return sign + String.format(Locale.ROOT, "%.2fk", abs / 1000.0);
        return sign + abs;
    }

    private void right(GuiGraphics g, String text, int x, int y, int ink) {
        g.drawString(font, text, x - font.width(text), y, ink, false);
    }

    // ---- Color, Easing & Holographic Drawing Primitives (Matching TeamTechScreen) ----

    private static float easeOutCubic(float t) {
        float u = 1f - Math.clamp(t, 0f, 1f);
        return 1f - u * u * u;
    }

    private static float easeInCubic(float t) {
        float c = Math.clamp(t, 0f, 1f);
        return c * c * c;
    }

    private static int withAlpha(int color, int a) {
        return (color & 0x00FFFFFF) | (Math.clamp(a, 0, 255) << 24);
    }

    private static int scaleAlpha(int color, float factor) {
        int a = (color >>> 24) & 0xFF;
        return withAlpha(color, Math.round(a * Math.clamp(factor, 0f, 1f)));
    }

    private static int lerpColor(int a, int b, float t) {
        t = Math.clamp(t, 0f, 1f);
        int aa = (a >>> 24) & 255, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int ba = (b >>> 24) & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (aa + (ba - aa) * t) << 24)
            | ((int) (ar + (br - ar) * t) << 16)
            | ((int) (ag + (bg - ag) * t) << 8)
            | (int) (ab + (bb - ab) * t);
    }

    private float animateValue(String key, boolean active, float dtSec) {
        float cur = btnAnim.getOrDefault(key, 0f);
        float speed = active ? 10.5f : 7.0f;
        float next = active ? Math.min(1f, cur + dtSec * speed) : Math.max(0f, cur - dtSec * speed);
        btnAnim.put(key, next);
        return next;
    }

    private static void drawHoloPlate(GuiGraphics g, int x, int y, int w, int h,
            int fillTop, int fillBot, int border, int cornerTick) {
        if (w < 6 || h < 6) return;
        g.fillGradient(x + 2, y, x + w, y + 2, fillTop, fillTop);
        g.fillGradient(x, y + 2, x + w, y + h - 2, fillTop, fillBot);
        g.fillGradient(x, y + h - 2, x + w - 2, y + h, fillBot, fillBot);
        g.fill(x + 2, y, x + w, y + 1, border);
        g.fill(x, y + h - 1, x + w - 2, y + h, border);
        g.fill(x, y + 2, x + 1, y + h - 1, border);
        g.fill(x + w - 1, y + 1, x + w, y + h - 2, border);
        g.fill(x + 1, y + 1, x + 2, y + 2, border);
        g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, border);
        if (cornerTick != 0) {
            g.fill(x + w - 6, y, x + w, y + 1, cornerTick);
            g.fill(x + w - 1, y, x + w, y + 6, cornerTick);
            g.fill(x, y + h - 6, x + 1, y + h, cornerTick);
            g.fill(x, y + h - 1, x + 6, y + h, cornerTick);
        }
    }

    private void drawHoloButton(GuiGraphics g, String hitId, int x, int y, int w, int h,
            Component text, int accent, boolean selected, int mx, int my, float dtSec) {
        boolean over = inside(mx, my, x, y, w, h);
        float glow = animateValue(hitId, over || selected, dtSec);
        int dip = (hitId.equals(pressedHitId) && Util.getMillis() < pressedUntilMs) ? 1 : 0;
        uiHits.add(new HitRect(hitId, x, y, w, h));
        int by = y + dip;
        int fillTop = lerpColor(selected ? 0xE615304A : 0xD40F1E30, 0xF01C3956, glow);
        int fillBot = lerpColor(selected ? 0xE60C1D30 : 0xD4091422, 0xF010253A, glow);
        int border = lerpColor(selected ? accent : withAlpha(accent, 140), ICE, glow * 0.55f);
        drawHoloPlate(g, x, by, w, h, fillTop, fillBot, border, selected || glow > 0.35f ? accent : 0);
        if (glow > 0.1f) {
            int sweepX = x + 2 + (int) ((Util.getMillis() / 15L) % Math.max(1, w + 20)) - 14;
            int s0 = Math.max(x + 2, sweepX), s1 = Math.min(x + w - 2, sweepX + 12);
            if (s0 < s1) g.fill(s0, by + 1, s1, by + h - 1, withAlpha(ICE, Math.round(24 * glow)));
            int half = Math.round((w - 6) * 0.5f * glow);
            int cx = x + w / 2;
            g.fill(cx - half, by + h - 2, cx + half, by + h - 1, accent);
        }
        int ink = lerpColor(selected ? ICE : accent, ICE, glow * 0.75f);
        center(g, text, x + 3, by + (h - font.lineHeight) / 2, w - 6, ink);
    }

    private static void drawViewGlyph(GuiGraphics g, int idx, int x, int y, int col) {
        if (idx == 0) { // Production bars + sparkline
            g.fill(x, y + 4, x + 2, y + 7, withAlpha(col, 190));
            g.fill(x + 3, y + 2, x + 5, y + 7, col);
            g.fill(x + 6, y, x + 8, y + 7, col);
        } else if (idx == 1) { // Power lightning bolt
            g.fill(x + 3, y, x + 6, y + 2, col);
            g.fill(x + 2, y + 2, x + 5, y + 3, col);
            g.fill(x + 1, y + 3, x + 7, y + 4, col);
            g.fill(x + 3, y + 4, x + 6, y + 5, col);
            g.fill(x + 2, y + 5, x + 5, y + 7, col);
        } else { // Station radar dish / node
            g.fill(x + 2, y, x + 6, y + 1, withAlpha(col, 175));
            g.fill(x + 1, y + 2, x + 7, y + 3, col);
            g.fill(x + 3, y + 3, x + 5, y + 6, col);
            g.fill(x + 1, y + 6, x + 7, y + 7, withAlpha(col, 210));
        }
    }

    // ---- Main Render Pipeline ----

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        long now = Util.getMillis();
        float dtSec = Math.clamp((now - lastFrameMs) / 1000f, 0.001f, 0.08f);
        lastFrameMs = now;
        uiHits.clear();

        // 1. Open / Close Animation Progress
        float animT;
        if (closing) {
            float p = (now - closingAt) / CLOSE_DURATION_MS;
            if (p >= 1f) {
                super.onClose();
                return;
            }
            animT = 1f - easeInCubic(p);
        } else {
            animT = easeOutCubic((now - openedAt) / OPEN_DURATION_MS);
        }

        dockIndicatorPos += (tab - dockIndicatorPos) * Math.min(1f, dtSec * 14f);

        // 2. Holographic Vertical Aperture Reveal
        boolean apertureActive = animT < 0.992f;
        int apTop = 0, apBot = height;
        if (apertureActive) {
            int halfH = Math.max(2, Math.round((height / 2f) * animT));
            apTop = height / 2 - halfH;
            apBot = height / 2 + halfH;
            g.fill(0, 0, width, height, scaleAlpha(0x88030811, animT));
            g.enableScissor(0, apTop, width, apBot);
        }

        List<Component> tips = List.of();
        try {
            // 3. Full-Screen Deep-Space Translucent Glass Backdrop
            renderHoloBackdrop(g, now);

            // 4. Top Header Bar (Title + Console Switch + Live Health Strip + Close)
            int topSlide = Math.round(-16 * (1f - animT));
            renderTopBar(g, topSlide, mx, my, now, dtSec);

            // 5. Main Central Glass Viewport
            int px = panelLeft(), py = panelTop(), pw = panelWidth(), ph = panelHeight();
            drawHoloPlate(g, px, py, pw, ph, 0xDC0A1524, 0xE6060E1A, withAlpha(AERO_CYAN, 130), AERO_CYAN);
            g.fill(px + 2, py + 1, px + Math.min(pw - 4, 72), py + 3, AERO_ORANGE);
            g.fill(px + Math.min(pw - 4, 74), py + 1, px + pw - 2, py + 2, withAlpha(AERO_CYAN, 165));

            if (tab == 0) {
                tips = renderProductionTab(g, px, py, pw, ph, mx, my, now, dtSec, partial, apertureActive, apTop, apBot);
            } else if (tab == 1) {
                tips = renderPowerTab(g, px, py, pw, ph, mx, my, now, dtSec, apertureActive, apTop, apBot);
            } else {
                tips = renderStationsTab(g, px, py, pw, ph, mx, my, now, dtSec, apertureActive, apTop, apBot);
            }

            // 6. Centered Bottom Dock (Elevated above 3D item icons!)
            g.pose().pushPose();
            g.pose().translate(0, 0, 260);
            try {
                int dockSlide = Math.round(22 * (1f - animT));
                renderBottomDock(g, dockSlide, mx, my, dtSec);
            } finally {
                g.pose().popPose();
            }
        } finally {
            if (apertureActive) g.disableScissor();
        }

        // 7. Holographic Aperture Laser Beams during Open/Close
        if (apertureActive) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 320);
            try {
                float edgeInt = Math.min(1f, (1f - animT) * 2.2f);
                int beamCol = withAlpha(AERO_CYAN, Math.round(230 * edgeInt));
                int glowCol = withAlpha(AERO_CYAN, Math.round(58 * edgeInt));
                int orangeCol = withAlpha(AERO_ORANGE, Math.round(220 * edgeInt));
                g.fill(0, apTop - 1, width, apTop + 1, beamCol);
                g.fill(width / 2 - 64, apTop - 1, width / 2 + 64, apTop + 1, orangeCol);
                g.fillGradient(0, Math.max(0, apTop - 10), width, apTop, 0x003CE6F2, glowCol);
                g.fill(0, apBot - 1, width, apBot + 1, beamCol);
                g.fill(width / 2 - 64, apBot - 1, width / 2 + 64, apBot + 1, orangeCol);
                g.fillGradient(0, apBot, width, Math.min(height, apBot + 10), glowCol, 0x003CE6F2);
            } finally {
                g.pose().popPose();
            }
        }

        // 8. Sleek Holographic Tooltip
        if (!tips.isEmpty() && animT > 0.9f) {
            ConsoleTip.show(g, font, tips, mx, my, tab == 0 ? AERO_ORANGE : AERO_CYAN, false, null);
        }
    }

    private void renderHoloBackdrop(GuiGraphics g, long now) {
        g.fillGradient(0, 0, width, height, 0xC6050D19, 0xE2040913);
        g.fillGradient(0, 0, width, 44, 0x263CE6F2, 0x003CE6F2);
        g.fillGradient(0, height - 44, width, height, 0x00030811, 0x6C030811);

        // Subtle perspective-feel coordinate dot & crosshair grid
        int step = 28;
        for (int gx = 16; gx < width - 12; gx += step) {
            for (int gy = 34; gy < height - 34; gy += step) {
                g.fill(gx, gy, gx + 1, gy + 1, 0x223CE6F2);
            }
        }
        int major = step * 4;
        for (int gx = 16; gx < width - 12; gx += major) {
            for (int gy = 34; gy < height - 34; gy += major) {
                g.fill(gx - 3, gy, gx + 4, gy + 1, 0x303CE6F2);
                g.fill(gx, gy - 3, gx + 1, gy + 4, 0x303CE6F2);
            }
        }

        // Drifting vertical scanline sheen
        int scanY = (int) ((now / 26L) % (height + 40)) - 20;
        g.fillGradient(0, scanY - 12, width, scanY, 0x003CE6F2, 0x163CE6F2);
        g.fill(0, scanY, width, scanY + 1, 0x243CE6F2);

        // Four corner aerospace holographic brackets
        int cCyan = withAlpha(AERO_CYAN, 200);
        int cOrange = withAlpha(AERO_ORANGE, 200);
        int m = 4, len = 14;
        g.fill(m, m, m + len, m + 1, cCyan); g.fill(m, m, m + 1, m + len, cCyan);
        g.fill(width - m - len, m, width - m, m + 1, cOrange); g.fill(width - m - 1, m, width - m, m + len, cOrange);
        g.fill(m, height - m - 1, m + len, height - m, cOrange); g.fill(m, height - m - len, m + 1, height - m, cOrange);
        g.fill(width - m - len, height - m - 1, width - m, height - m, cCyan); g.fill(width - m - 1, height - m - len, width - m, height - m, cCyan);
    }

    // ---- Top Header Bar ----

    private void renderTopBar(GuiGraphics g, int slideY, int mx, int my, long now, float dtSec) {
        int y = 6 + slideY;
        int barH = height < 270 ? 18 : 20;
        boolean compact = isCompact();
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 220.0);

        // Left-aligned compact title
        int x = 10;
        g.fill(x, y + 2, x + 3, y + barH - 2, AERO_ORANGE);
        g.fill(x + 4, y + 2, x + 5, y + barH - 2, AERO_CYAN);
        int titleMaxW = compact ? 68 : 88;
        fit(g, title, x + 9, y + (barH - font.lineHeight) / 2, titleMaxW, ICE);
        int cursorX = x + 9 + Math.min(titleMaxW, font.width(title)) + 8;

        // Compact Console Switch Pills (科技树 / 生产统计 / 采运设置)
        int cTabW = width < 440 ? 44 : width < 540 ? 50 : 58;
        int cGap = 2;
        for (int i = 0; i < CONSOLE_TABS.length; i++) {
            int tx = cursorX + i * (cTabW + cGap);
            boolean active = i == 1;
            drawHoloButton(g, "console:" + i, tx, y + 1, cTabW, barH - 2,
                Component.translatable(CONSOLE_TABS[i]), active ? AERO_CYAN : BLUE, active, mx, my, dtSec);
        }
        int afterTabsX = cursorX + CONSOLE_TABS.length * (cTabW + cGap) + 4;

        // Right-aligned Close button
        int closeW = 18;
        int closeX = width - 10 - closeW;
        drawHoloButton(g, "util:close", closeX, y + 1, closeW, barH - 2,
            Component.literal("✕"), ROSE, false, mx, my, dtSec);

        // Live Summary Health Strip (Grid Margin %, Bottleneck Count, Active Stations)
        int availRight = closeX - 5;
        int availW = availRight - afterTabsX;
        if (availW >= 100) {
            long totalGen = view.power().stream().mapToLong(PowerRow::genPerTick).sum();
            long totalDeliv = view.power().stream().mapToLong(PowerRow::deliveredPerTick).sum();
            int marginPct = totalGen > 0 ? (int) Math.clamp((totalGen - totalDeliv) * 100L / totalGen, -99, 100) : 0;
            int bottlenecks = bottleneckCount();
            int totalStations = view.alerts().size();
            long alertStations = view.alerts().stream().filter(a -> !a.status().equals("ok")).count();

            boolean tightStrip = availW < 185;
            String pwrTxt = totalGen <= 0 ? (tightStrip ? "电 待机" : "电网待机")
                : (tightStrip ? "余量 " + marginPct + "%" : "电网余量 " + marginPct + "%");
            int pwrCol = totalGen <= 0 ? FAINT : marginPct < 15 ? ALERT_RED : marginPct < 25 ? AMBER : EMERALD;

            String botTxt = bottlenecks > 0
                ? (tightStrip ? "瓶颈 " + bottlenecks : "瓶颈预警 " + bottlenecks)
                : (tightStrip ? "产线正常" : "产线畅通");
            int botCol = bottlenecks > 0 ? ALERT_RED : AERO_CYAN;

            String staTxt = alertStations > 0
                ? (tightStrip ? "告警 " + alertStations : "货站告警 " + alertStations)
                : (tightStrip ? "货站 " + totalStations : "在线货站 " + totalStations);
            int staCol = alertStations > 0 ? AERO_ORANGE : AERO_CYAN;

            int gap = 3;
            int maxPillW = Math.min(82, (availW - gap * 2) / 3);
            int p3W = Math.min(maxPillW, Math.max(38, font.width(staTxt) + 12));
            int p2W = Math.min(maxPillW, Math.max(38, font.width(botTxt) + 12));
            int p1W = Math.min(maxPillW, Math.max(40, font.width(pwrTxt) + 12));

            int p3X = availRight - p3W;
            int p2X = p3X - gap - p2W;
            int p1X = p2X - gap - p1W;

            drawHealthPill(g, "pill:power", p1X, y + 1, p1W, barH - 2, pwrTxt, pwrCol,
                totalGen > 0 && marginPct < 15, pulse, mx, my, dtSec);
            drawHealthPill(g, "pill:bottleneck", p2X, y + 1, p2W, barH - 2, botTxt, botCol,
                bottlenecks > 0, pulse, mx, my, dtSec);
            drawHealthPill(g, "pill:stations", p3X, y + 1, p3W, barH - 2, staTxt, staCol,
                alertStations > 0, pulse, mx, my, dtSec);

            // Team name pill if wide enough to spare
            if (!view.teamName().isBlank() && p1X - afterTabsX >= 56) {
                int tw = Math.min(84, p1X - afterTabsX - 6);
                int tx = p1X - 4 - tw;
                drawHoloPlate(g, tx, y + 2, tw, barH - 4, 0xBC0B1726, 0xBC07101B, withAlpha(HOLO_BORDER, 160), 0);
                g.fill(tx + 2, y + 4, tx + 3, y + barH - 4, AERO_CYAN);
                fit(g, Component.literal(view.teamName()), tx + 6, y + (barH - font.lineHeight) / 2, tw - 9, FAINT);
            }
        }
    }

    private void drawHealthPill(GuiGraphics g, String hitId, int x, int y, int w, int h,
            String text, int accent, boolean alertPulse, float pulse, int mx, int my, float dtSec) {
        boolean over = inside(mx, my, x, y, w, h);
        float glow = animateValue(hitId, over, dtSec);
        uiHits.add(new HitRect(hitId, x, y, w, h));
        int fillA = alertPulse ? lerpColor(0xD824111B, 0xEC381524, pulse) : lerpColor(0xCC0C1A2B, 0xE6152B44, glow);
        int border = alertPulse ? lerpColor(withAlpha(accent, 175), accent, pulse)
            : lerpColor(withAlpha(accent, 145), ICE, glow * 0.5f);
        drawHoloPlate(g, x, y, w, h, fillA, 0xD408121E, border, 0);
        g.fill(x + 2, y + 3, x + 4, y + h - 3, alertPulse ? withAlpha(accent, Math.round(160 + 95 * pulse)) : accent);
        center(g, Component.literal(text), x + 5, y + (h - font.lineHeight) / 2, w - 7,
            alertPulse ? lerpColor(accent, ICE, pulse * 0.35f) : lerpColor(accent, ICE, glow * 0.6f));
    }

    // ---- Centered Bottom Dock ----

    private void renderBottomDock(GuiGraphics g, int slideY, int mx, int my, float dtSec) {
        int dockH = dockHeight();
        int tabW = width < 440 ? 64 : width < 540 ? 74 : 88;
        int gap = 4, pad = 4;
        int dockW = tabW * 3 + gap * 2 + pad * 2;
        int dx = (width - dockW) / 2;
        int dy = dockTop() + slideY;

        g.fill(dx - 2, dy - 1, dx + dockW + 2, dy + dockH + 1, 0x363CE6F2);
        drawHoloPlate(g, dx, dy, dockW, dockH, 0xEE0C1828, 0xF407101C, withAlpha(AERO_CYAN, 185), AERO_ORANGE);

        // Smooth sliding active highlight pill
        int pillX = dx + pad + Math.round(dockIndicatorPos * (tabW + gap));
        g.fillGradient(pillX, dy + 2, pillX + tabW, dy + dockH - 2, 0xE0183A57, 0xE00E253B);
        g.fill(pillX + 4, dy + 2, pillX + tabW - 4, dy + 3, AERO_ORANGE);
        g.fill(pillX + 4, dy + dockH - 3, pillX + tabW - 4, dy + dockH - 2, AERO_CYAN);

        for (int i = 0; i < VIEW_TABS.length; i++) {
            int tx = dx + pad + i * (tabW + gap);
            boolean active = i == tab;
            boolean over = inside(mx, my, tx, dy + 2, tabW, dockH - 4);
            String hitId = "view:" + i;
            float glow = animateValue(hitId, over || active, dtSec);
            uiHits.add(new HitRect(hitId, tx, dy + 2, tabW, dockH - 4));
            if (!active && glow > 0.05f) {
                g.fill(tx, dy + 3, tx + tabW, dy + dockH - 3, withAlpha(AERO_CYAN, Math.round(36 * glow)));
                int half = Math.round((tabW - 10) * 0.5f * glow);
                int mid = tx + tabW / 2;
                g.fill(mid - half, dy + dockH - 3, mid + half, dy + dockH - 2, AERO_CYAN);
            }
            int dip = (hitId.equals(pressedHitId) && Util.getMillis() < pressedUntilMs) ? 1 : 0;
            int ink = active ? ICE : lerpColor(FAINT, ICE, glow);
            Component lbl = Component.literal(VIEW_TABS[i]);
            int contentW = 11 + font.width(lbl);
            int startX = tx + Math.max(4, (tabW - contentW) / 2);
            drawViewGlyph(g, i, startX, dy + (dockH - 7) / 2 + dip, active ? AERO_CYAN : ink);
            fit(g, lbl, startX + 11, dy + (dockH - font.lineHeight) / 2 + dip, tabW - 15, ink);
        }

        // Flanking subtle footer telemetry cues when horizontal space permits
        if (dx > 96) {
            Component leftHint = tab == 0 ? label("rule") : Component.translatable("telemetry.sencly.footer");
            fit(g, leftHint, 10, dy + (dockH - font.lineHeight) / 2, dx - 18, FAINT);
        }
        int rightSpace = width - (dx + dockW) - 14;
        if (rightSpace > 44) {
            String rightInfo;
            if (tab == 0) {
                int sz = rows().size();
                int vis = prodCapacity(panelHeight());
                rightInfo = sz == 0 ? "0 项" : (scroll + 1) + "–" + Math.min(scroll + vis, sz) + " / " + sz;
            } else if (tab == 1) {
                rightInfo = "维度 " + view.power().size() + " · 36s趋势";
            } else {
                rightInfo = "站点 " + view.alerts().size() + " 座";
            }
            right(g, rightInfo, width - 10, dy + (dockH - font.lineHeight) / 2, withAlpha(AERO_CYAN, 210));
        }
    }

    // ---- Tab 0: Production Monitoring (Sparklines + Bottleneck Alerts + Quick Filter) ----

    private int prodRowPitch() { return height < 270 ? 23 : 26; }
    private int prodListTop(int py) { return py + (isCompact() ? 39 : 43); }
    private int prodCapacity(int ph) {
        int listH = ph - (isCompact() ? 45 : 49);
        return Math.max(1, listH / prodRowPitch());
    }

    private List<Component> renderProductionTab(GuiGraphics g, int px, int py, int pw, int ph,
            int mx, int my, long now, float dtSec, float partial,
            boolean apertureActive, int apTop, int apBot) {
        computeSearchBounds();
        boolean compact = isCompact();
        boolean wide = pw >= 500;
        int toolY = searchFrameY;
        int toolH = searchFrameH;
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 210.0);

        // 1. Quick Filter Toggle: 全部 / 仅瓶颈预警
        int allW = compact ? 30 : 34;
        int botW = compact ? 64 : 84;
        int fx = px + 8;
        int bCount = bottleneckCount();
        drawHoloButton(g, "prod:all", fx, toolY, allW, toolH,
            Component.literal("全部"), AERO_CYAN, !onlyBottlenecks, mx, my, dtSec);
        String botLbl = bCount > 0
            ? (compact ? "瓶颈(" + bCount + ")" : "仅瓶颈预警(" + bCount + ")")
            : (compact ? "仅瓶颈" : "仅瓶颈预警");
        int botAccent = bCount > 0 ? ALERT_RED : AERO_ORANGE;
        drawHoloButton(g, "prod:bottleneck", fx + allW + 2, toolY, botW, toolH,
            Component.literal(botLbl), botAccent, onlyBottlenecks, mx, my, dtSec);

        // 2. Search Input Box inside Holographic Bezel
        boolean focused = search != null && search.isFocused();
        drawHoloPlate(g, searchFrameX, searchFrameY, searchFrameW, searchFrameH,
            0xE0060F1C, 0xE8040B14, focused ? AERO_CYAN : HOLO_BORDER, focused ? AERO_CYAN : 0);
        if (search != null) {
            search.setX(searchFrameX + 5);
            search.setY(searchFrameY + (searchFrameH - 9) / 2);
            search.setWidth(Math.max(32, searchFrameW - 20));
            search.render(g, mx, my, partial);
            if (!search.getValue().isEmpty()) {
                int cx = searchFrameX + searchFrameW - 13;
                boolean overClr = inside(mx, my, cx, searchFrameY + 1, 12, searchFrameH - 2);
                uiHits.add(new HitRect("prod:clear_search", cx, searchFrameY + 1, 12, searchFrameH - 2));
                center(g, Component.literal("×"), cx, searchFrameY + (searchFrameH - font.lineHeight) / 2, 12, overClr ? ROSE : FAINT);
            }
        }

        // 3. Unit Toggle (/分 | /秒) + Sort Cycle Button
        int unitW = compact ? 48 : 54;
        int sortW = compact ? 66 : 84;
        int sortX = px + pw - 8 - sortW;
        int unitX = sortX - 4 - unitW;
        int halfU = unitW / 2;
        drawHoloButton(g, "unit:min", unitX, toolY, halfU, toolH,
            label("minute"), AERO_CYAN, !perSecond, mx, my, dtSec);
        drawHoloButton(g, "unit:sec", unitX + halfU, toolY, unitW - halfU, toolH,
            label("second"), AERO_CYAN, perSecond, mx, my, dtSec);

        String[] sorts = {"", "prod", "cons", "net"};
        Component orderLbl = sort == 0 ? label("groups") : Component.translatable("telemetry.sencly.sort." + sorts[sort]);
        drawHoloButton(g, "prod:sort", sortX, toolY, sortW, toolH, orderLbl, BLUE, false, mx, my, dtSec);

        // 4. Column Header Strip (Zero Overlap Calculation)
        int hdrY = toolY + toolH + 4;
        int hdrH = 13;
        g.fill(px + 6, hdrY, px + pw - 6, hdrY + hdrH, 0xCC0D1B2C);
        g.fill(px + 6, hdrY + hdrH - 1, px + pw - 6, hdrY + hdrH, withAlpha(AERO_CYAN, 70));

        int statusW = wide ? 116 : 62;
        int statusX = px + pw - 12 - statusW;
        int rateW = wide ? 148 : 82;
        int rateX = statusX - 6 - rateW;
        int sparkW = wide ? 88 : 50;
        int sparkX = rateX - 6 - sparkW;
        int itemX = px + 34;
        int itemW = Math.max(48, sparkX - 6 - itemX);

        fit(g, label("item"), itemX, hdrY + 2, itemW, FAINT);
        center(g, Component.literal("实时趋势"), sparkX, hdrY + 2, sparkW, withAlpha(AERO_CYAN, 200));
        Component unit = label(perSecond ? "second" : "minute");
        if (wide) {
            center(g, Component.literal("产出 / 消耗 / 净产").append(unit), rateX, hdrY + 2, rateW, FAINT);
            center(g, Component.literal("状态 / 稳态进度"), statusX, hdrY + 2, statusW, FAINT);
        } else {
            center(g, Component.literal("净产").append(unit), rateX, hdrY + 2, rateW, FAINT);
            center(g, Component.literal("瓶颈状态"), statusX, hdrY + 2, statusW, FAINT);
        }

        // 5. Scrollable Rows with Sparklines & Bottleneck Badges
        var rows = rows();
        int listY = prodListTop(py);
        int listH = py + ph - 5 - listY;
        int pitch = prodRowPitch();
        int rowH = pitch - 2;
        int visible = Math.max(1, listH / pitch);
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - visible));

        if (rows.isEmpty()) {
            Component emptyMsg = view.items().isEmpty()
                ? Component.translatable("telemetry.sencly.prod.empty")
                : onlyBottlenecks ? Component.literal("当前无瓶颈或紧平衡产线，全厂供需健康")
                : label("none");
            center(g, emptyMsg, px + 16, listY + Math.max(10, listH / 2 - 4), pw - 32,
                onlyBottlenecks ? EMERALD : FAINT);
            return List.of();
        }

        drawScrollbar(g, px + pw - 9, listY, visible * pitch - 2, rows.size(), visible);

        int clipTop = apertureActive ? Math.max(listY, apTop) : listY;
        int clipBot = apertureActive ? Math.min(py + ph - 4, apBot) : py + ph - 4;
        ItemRow hovered = null;

        if (clipBot > clipTop) {
            g.enableScissor(px + 4, clipTop, px + pw - 4, clipBot);
            try {
                for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
                    ItemRow row = rows.get(scroll + i);
                    int ry = listY + i * pitch;
                    int rw = pw - 18;
                    boolean over = inside(mx, my, px + 6, ry, rw, rowH);
                    if (over) hovered = row;

                    int state = healthState(row);
                    int stateCol = switch (state) {
                        case 0 -> ALERT_RED;
                        case 1 -> AERO_ORANGE;
                        case 2 -> EMERALD;
                        default -> FAINT;
                    };

                    // Row holographic glass plate
                    int bgBase = state == 0
                        ? lerpColor(0xD618101C, 0xE628121E, pulse * 0.55f)
                        : ((i & 1) == 0 ? 0xCE0D1928 : 0xC6091320);
                    int bg = over ? lerpColor(bgBase, 0xEC19314A, 0.7f) : bgBase;
                    int border = over ? AERO_CYAN
                        : state == 0 ? withAlpha(ALERT_RED, Math.round(135 + 100 * pulse))
                        : state == 1 ? withAlpha(AERO_ORANGE, 145)
                        : withAlpha(HOLO_BORDER, 150);

                    g.fill(px + 6, ry, px + 6 + rw, ry + rowH, bg);
                    g.renderOutline(px + 6, ry, rw, rowH, border);
                    g.fill(px + 7, ry + 1, px + 9, ry + rowH - 1, stateCol);

                    // Item icon pedestal
                    int iconY = ry + (rowH - 16) / 2;
                    g.fill(px + 12, iconY - 1, px + 30, iconY + 17, 0xCC060E18);
                    g.renderOutline(px + 12, iconY - 1, 18, 18, withAlpha(stateCol, 120));
                    g.renderItem(icon(row.itemId()), px + 13, iconY);

                    // Item name
                    int textY = ry + (rowH - font.lineHeight) / 2;
                    fit(g, Component.literal(resourceName(row)), itemX, textY, itemW,
                        state == 3 ? FAINT : ICE);

                    // Live real-time sparkline (cyan produced vs amber consumed)
                    drawItemSparkline(g, row, sparkX, ry + 2, sparkW, rowH - 4);

                    // Rates (Produced / Consumed / Net)
                    String netStr = (row.net() > 0 ? "+" : "") + rate(row.net(), true);
                    if (wide) {
                        int colW = rateW / 3;
                        right(g, "+" + rate(row.producedPerMin(), true), rateX + colW - 2, textY, AERO_CYAN);
                        right(g, "-" + rate(row.consumedPerMin(), true), rateX + colW * 2 - 2, textY, AERO_ORANGE);
                        right(g, netStr, rateX + rateW - 2, textY, stateCol);
                    } else {
                        right(g, netStr, rateX + rateW - 2, ry + 2, stateCol);
                        String sub = "+" + rate(row.producedPerMin(), true) + " / -" + rate(row.consumedPerMin(), true);
                        fit(g, Component.literal(sub), rateX + 2, ry + rowH - 9, rateW - 4, withAlpha(FAINT, 210));
                    }

                    // Bottleneck Alert Badge (+ Steady Target Progress when wide)
                    String badgeTxt = switch (state) {
                        case 0 -> row.producedPerMin() == 0 ? "亏空" : "缺料";
                        case 1 -> "紧平衡";
                        case 2 -> "充足";
                        default -> "待机";
                    };
                    if (wide && row.target() > 0) {
                        int badgeW = 42;
                        drawStatusBadge(g, statusX, ry + (rowH - 13) / 2, badgeW, badgeTxt, stateCol, state == 0, pulse);
                        int progX = statusX + badgeW + 5;
                        int progW = statusW - badgeW - 5;
                        int sec = row.steadySeconds();
                        if (sec == FactoryTelemetry.WINDOW_SECONDS) {
                            drawStatusBadge(g, progX, ry + (rowH - 13) / 2, progW,
                                label("qualified").getString(), AERO_CYAN, false, pulse);
                        } else {
                            int barY = ry + 4;
                            g.fill(progX, barY, progX + progW, barY + 5, 0xCC060E18);
                            g.renderOutline(progX, barY, progW, 5, withAlpha(stateCol, 130));
                            int fill = pixels(progW - 2, sec, FactoryTelemetry.WINDOW_SECONDS);
                            if (fill > 0) g.fill(progX + 1, barY + 1, progX + 1 + fill, barY + 4, stateCol);
                            center(g, Component.literal(sec + "/" + FactoryTelemetry.WINDOW_SECONDS + "s"),
                                progX, ry + rowH - 10, progW, stateCol);
                        }
                    } else {
                        int badgeW = wide ? 56 : statusW;
                        int bx = wide ? statusX + (statusW - badgeW) / 2 : statusX;
                        drawStatusBadge(g, bx, ry + (rowH - 13) / 2, badgeW, badgeTxt, stateCol, state == 0, pulse);
                        if (!wide && row.target() > 0) {
                            int sec = row.steadySeconds();
                            int fill = pixels(badgeW - 4, sec, FactoryTelemetry.WINDOW_SECONDS);
                            g.fill(bx + 2, ry + rowH - 3, bx + badgeW - 2, ry + rowH - 2, 0x66060E18);
                            if (fill > 0) g.fill(bx + 2, ry + rowH - 3, bx + 2 + fill, ry + rowH - 2, AERO_CYAN);
                        }
                    }
                }
            } finally {
                g.disableScissor();
            }
        }

        if (hovered == null) return List.of();
        var tips = new ArrayList<Component>();
        tips.add(Component.literal(resourceName(hovered)));
        String hNote = switch (healthState(hovered)) {
            case 0 -> "▲ 产线瓶颈：消耗大于产出，上游缺料";
            case 1 -> "● 紧平衡：盈余不足 12%，建议扩容上游";
            case 2 -> "✓ 产能充足：供需稳定盈余";
            default -> "○ 暂无近期产耗记录";
        };
        tips.add(Component.literal(hNote));
        tips.add(label("details", rate(hovered.producedPerMin(), false), rate(hovered.consumedPerMin(), false),
            rate(hovered.net(), false), unit));
        if (hovered.target() > 0) {
            tips.add(label("target", rate(hovered.target(), false), unit, hovered.steadySeconds()));
            if (hovered.itemId().equals("create:iron_sheet")) tips.add(label("sheet_source"));
        }
        return tips;
    }

    private void drawStatusBadge(GuiGraphics g, int x, int y, int w, String text,
            int color, boolean pulseAlert, float pulse) {
        int bg = pulseAlert
            ? lerpColor(0xDC2C0F18, 0xF04D1524, pulse)
            : withAlpha(color, 34);
        int border = pulseAlert
            ? lerpColor(withAlpha(color, 180), ICE, pulse * 0.4f)
            : withAlpha(color, 165);
        g.fill(x, y, x + w, y + 13, 0xDC060E18);
        g.fill(x + 1, y + 1, x + w - 1, y + 12, bg);
        g.renderOutline(x, y, w, 13, border);
        if (pulseAlert) {
            g.fill(x + 3, y + 5, x + 5, y + 8, lerpColor(color, ICE, pulse));
            center(g, Component.literal(text), x + 6, y + 2, w - 8, lerpColor(color, ICE, pulse * 0.5f));
        } else {
            center(g, Component.literal(text), x + 2, y + 2, w - 4, color);
        }
    }

    /** Mini dual-curve trend sparkline (cyan produced vs amber consumed) using client ring buffer. */
    private void drawItemSparkline(GuiGraphics g, ItemRow row, int x, int y, int w, int h) {
        if (w < 14 || h < 8) return;
        g.fill(x, y, x + w, y + h, 0xCC050C16);
        g.renderOutline(x, y, w, h, 0x88243E57);
        int midY = y + h / 2;
        g.fill(x + 1, midY, x + w - 1, midY + 1, 0x223CE6F2);

        ItemTrend trend = FactoryTelemetry.itemHistory(row.itemId());
        int n = trend.length();
        int[] prod = n > 0 ? trend.produced() : new int[]{row.producedPerMin()};
        int[] cons = n > 0 ? trend.consumed() : new int[]{row.consumedPerMin()};
        n = prod.length;

        int maxVal = 1;
        for (int i = 0; i < n; i++) {
            if (prod[i] > maxVal) maxVal = prod[i];
            if (cons[i] > maxVal) maxVal = cons[i];
        }
        int padX = 2, padY = 2;
        int innerW = Math.max(2, w - padX * 2);
        int innerH = Math.max(2, h - padY * 2);
        int baseY = y + h - padY;

        var ink = new ConsoleInk(g, x, y, x + w, y + h);
        if (n == 1) {
            double py = baseY - (prod[0] / (double) maxVal) * innerH;
            double cy = baseY - (cons[0] / (double) maxVal) * innerH;
            if (prod[0] > 0) {
                g.fill(x + padX, (int) Math.round(py), x + w - padX, baseY, 0x223CE6F2);
                ink.line(x + padX, py, x + w - padX, py, 1.0, AERO_CYAN);
            }
            if (cons[0] > 0) {
                ink.line(x + padX, cy, x + w - padX, cy, 1.0, AERO_ORANGE);
            }
            return;
        }

        // Translucent fill under produced curve
        for (int i = 0; i < n; i++) {
            int sx0 = x + padX + i * innerW / Math.max(1, n - 1);
            int sx1 = i + 1 < n ? x + padX + (i + 1) * innerW / Math.max(1, n - 1) : x + padX + innerW;
            int topY = baseY - (int) Math.round((prod[i] / (double) maxVal) * innerH);
            if (sx1 > sx0 && baseY > topY) {
                g.fillGradient(sx0, topY, sx1, baseY, 0x363CE6F2, 0x083CE6F2);
            }
        }
        // Produced curve (cyan)
        double pxPrev = x + padX;
        double pyPrev = baseY - (prod[0] / (double) maxVal) * innerH;
        for (int i = 1; i < n; i++) {
            double nx = x + padX + i * (double) innerW / (n - 1);
            double ny = baseY - (prod[i] / (double) maxVal) * innerH;
            ink.line(pxPrev, pyPrev, nx, ny, 1.05, AERO_CYAN);
            pxPrev = nx;
            pyPrev = ny;
        }
        ink.disc(pxPrev, pyPrev, 1.25, ICE);

        // Consumed curve (amber/orange)
        double cxPrev = x + padX;
        double cyPrev = baseY - (cons[0] / (double) maxVal) * innerH;
        for (int i = 1; i < n; i++) {
            double nx = x + padX + i * (double) innerW / (n - 1);
            double ny = baseY - (cons[i] / (double) maxVal) * innerH;
            ink.line(cxPrev, cyPrev, nx, ny, 1.0, AERO_ORANGE);
            cxPrev = nx;
            cyPrev = ny;
        }
        if (cons[n - 1] > 0) ink.disc(cxPrev, cyPrev, 1.15, AERO_ORANGE);
    }

    // ---- Tab 1: Power Network (Animated Dual-Curve Chart + Reserve Ring Gauge + Dim Cards) ----

    private List<Component> renderPowerTab(GuiGraphics g, int px, int py, int pw, int ph,
            int mx, int my, long now, float dtSec,
            boolean apertureActive, int apTop, int apBot) {
        boolean compact = isCompact();
        boolean wide = pw >= 480;
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 220.0);

        long totalGen = view.power().stream().mapToLong(PowerRow::genPerTick).sum();
        long totalDeliv = view.power().stream().mapToLong(PowerRow::deliveredPerTick).sum();
        long netReserve = totalGen - totalDeliv;
        int marginPct = totalGen > 0 ? (int) Math.clamp(netReserve * 100L / totalGen, -99, 100) : 0;
        boolean overload = totalGen > 0 && marginPct < 15;
        boolean tight = totalGen > 0 && marginPct >= 15 && marginPct < 25;

        // 1. Top Hero Area: Dual-Curve Chart (Left) + Reserve Margin Ring Gauge (Right)
        int heroX = px + 7;
        int heroY = py + 6;
        int heroW = pw - 14;
        int heroH = Math.clamp(ph * 47 / 100, 74, 134);
        int gaugeW = Math.clamp(heroW * 29 / 100, 108, 174);
        int chartW = heroW - gaugeW - 6;
        int gaugeX = heroX + chartW + 6;

        // Left: Holographic Dual-Curve Power Chart
        drawHoloPlate(g, heroX, heroY, chartW, heroH, 0xDC081322, 0xE6050C17,
            withAlpha(overload ? ALERT_RED : AERO_CYAN, 165), AERO_CYAN);
        renderPowerChart(g, heroX, heroY, chartW, heroH, totalGen, totalDeliv, overload, now);

        // Right: Reserve Margin % Ring Gauge
        int gaugeAccent = totalGen <= 0 ? FAINT : overload ? ALERT_RED : tight ? AMBER : EMERALD;
        drawHoloPlate(g, gaugeX, heroY, gaugeW, heroH,
            overload ? lerpColor(0xDC1C0E18, 0xEC2E1220, pulse) : 0xDC081322,
            0xE6050C17,
            overload ? lerpColor(withAlpha(ALERT_RED, 170), ALERT_RED, pulse) : withAlpha(gaugeAccent, 165),
            gaugeAccent);
        renderReserveGauge(g, gaugeX, heroY, gaugeW, heroH, totalGen, totalDeliv, marginPct, gaugeAccent, overload, tight, pulse);

        // 2. Bottom Breakdown Cards (Per-Dimension Power Generation vs Demand)
        int secY = heroY + heroH + 6;
        g.fill(heroX, secY + 1, heroX + 3, secY + 9, overload ? ALERT_RED : AERO_ORANGE);
        fit(g, Component.literal("星区各维度供电与负载明细"), heroX + 7, secY + 1, heroW - 120, ICE);
        if (overload) {
            String warn = "▲ 电网余量低于 15%，请扩容发电！";
            right(g, warn, heroX + heroW - 2, secY + 1, lerpColor(ALERT_RED, ICE, pulse * 0.4f));
        } else {
            right(g, Component.translatable("telemetry.sencly.power.summary", formatFe(totalGen), formatFe(totalDeliv)).getString(),
                heroX + heroW - 2, secY + 1, FAINT);
        }

        int listY = secY + 13;
        int listH = py + ph - 5 - listY;
        if (view.power().isEmpty()) {
            center(g, Component.translatable("telemetry.sencly.power.empty"),
                heroX + 8, listY + Math.max(8, listH / 2 - 4), heroW - 16, FAINT);
            return List.of();
        }

        int cols = wide ? 2 : 1;
        int cardH = compact ? 32 : 38;
        int pitch = cardH + 4;
        int visibleRows = Math.max(1, listH / pitch);
        int totalRows = (view.power().size() + cols - 1) / cols;
        scroll = Math.clamp(scroll, 0, Math.max(0, totalRows - visibleRows));

        drawScrollbar(g, px + pw - 9, listY, visibleRows * pitch - 4, totalRows, visibleRows);

        int colGap = 5;
        int usableW = heroW - (totalRows > visibleRows ? 6 : 0);
        int cardW = (usableW - (cols - 1) * colGap) / cols;

        List<Component> tips = List.of();
        int clipTop = apertureActive ? Math.max(listY, apTop) : listY;
        int clipBot = apertureActive ? Math.min(py + ph - 4, apBot) : py + ph - 4;
        if (clipBot > clipTop) {
            g.enableScissor(px + 4, clipTop, px + pw - 4, clipBot);
            try {
                for (int r = 0; r < visibleRows; r++) {
                    for (int c = 0; c < cols; c++) {
                        int idx = (scroll + r) * cols + c;
                        if (idx >= view.power().size()) break;
                        PowerRow p = view.power().get(idx);
                        int cx = heroX + c * (cardW + colGap);
                        int cy = listY + r * pitch;
                        boolean over = inside(mx, my, cx, cy, cardW, cardH);

                        int dimMargin = p.genPerTick() > 0
                            ? (int) Math.clamp((p.genPerTick() - (long) p.deliveredPerTick()) * 100L / p.genPerTick(), -99, 100)
                            : 0;
                        boolean dimOverload = p.genPerTick() > 0 && dimMargin < 15;
                        boolean dimTight = p.genPerTick() > 0 && dimMargin >= 15 && dimMargin < 25;
                        int accent = dimOverload ? ALERT_RED : dimTight ? AERO_ORANGE : AERO_CYAN;

                        drawHoloPlate(g, cx, cy, cardW, cardH,
                            over ? 0xEC162B42 : (dimOverload ? lerpColor(0xD81D0F18, 0xE62A1320, pulse) : 0xD40C1928),
                            0xDE07101C,
                            over ? ICE : withAlpha(accent, dimOverload ? Math.round(165 + 85 * pulse) : 145),
                            accent);
                        g.fill(cx + 2, cy + 3, cx + 4, cy + cardH - 3, accent);

                        Component dName = dimLabel(p.dimension());
                        fit(g, dName, cx + 8, cy + 4, cardW - 118, ICE);

                        String stTag = dimOverload ? "过载预警" : dimTight ? "余量紧张" : "供电稳定";
                        drawStatusBadge(g, cx + cardW - 50, cy + 3, 45, stTag, accent, dimOverload, pulse);

                        // Mini per-dimension sparkline if card is wide enough
                        if (cardW >= 220) {
                            drawDimSparkline(g, p, cx + cardW - 104, cy + 4, 48, 12);
                        }

                        // Gen / Delivered / Margin readout
                        int infoY = cy + (compact ? 14 : 17);
                        String detail = "发 " + formatFe(p.genPerTick()) + " · 供 " + formatFe(p.deliveredPerTick()) + " FE/t";
                        fit(g, Component.literal(detail), cx + 8, infoY, cardW - 64, 0xFFC5DFF4);
                        right(g, "余量 " + dimMargin + "%", cx + cardW - 6, infoY, accent);

                        // Load meter bar
                        int barY = cy + cardH - (compact ? 8 : 10);
                        meter(g, cx + 8, barY, cardW - 14, 5, p.deliveredPerTick(), Math.max(1, p.genPerTick()), accent);

                        if (over) {
                            tips = List.of(
                                dName,
                                Component.translatable("telemetry.sencly.power.row", p.genPerTick(), p.deliveredPerTick()),
                                Component.literal("当前余量：" + dimMargin + "% (" + stTag + ")")
                            );
                        }
                    }
                }
            } finally {
                g.disableScissor();
            }
        }
        return tips;
    }

    private void renderPowerChart(GuiGraphics g, int x, int y, int w, int h,
            long totalGen, long totalDeliv, boolean overload, long now) {
        // Legend row
        int lx = x + 7, ly = y + 4;
        g.fill(lx, ly + 2, lx + 6, ly + 6, AERO_CYAN);
        String genTxt = "发电 " + formatFe(totalGen) + " FE/t";
        g.drawString(font, genTxt, lx + 9, ly, AERO_CYAN, false);

        int lx2 = lx + 16 + font.width(genTxt);
        int demCol = overload ? ALERT_RED : AERO_ORANGE;
        g.fill(lx2, ly + 2, lx2 + 6, ly + 6, demCol);
        String delivTxt = "负载 " + formatFe(totalDeliv) + " FE/t";
        fit(g, Component.literal(delivTxt), lx2 + 9, ly, Math.max(30, x + w - lx2 - 14), demCol);

        int plotX = x + 7;
        int plotY = y + 16;
        int plotW = w - 14;
        int plotH = h - 22;
        if (plotW < 24 || plotH < 24) return;

        g.fill(plotX, plotY, plotX + plotW, plotY + plotH, 0xCC040B14);
        g.renderOutline(plotX, plotY, plotW, plotH, 0x9924415A);

        PowerTrend trend = FactoryTelemetry.powerHistory();
        long[] gen = trend.length() > 0 ? trend.gen() : new long[]{totalGen};
        long[] deliv = trend.length() > 0 ? trend.delivered() : new long[]{totalDeliv};
        int n = gen.length;

        long peak = 100L;
        for (int i = 0; i < n; i++) {
            if (gen[i] > peak) peak = gen[i];
            if (deliv[i] > peak) peak = deliv[i];
        }
        // Add 15% headroom so peaks don't kiss the top border
        long scaleMax = Math.max(100L, peak + peak / 6);

        // Horizontal telemetry gridlines + scale labels
        for (int step = 0; step <= 2; step++) {
            int gy = plotY + 2 + (plotH - 4) * step / 2;
            for (int gx = plotX + 2; gx < plotX + plotW - 2; gx += 6) {
                g.fill(gx, gy, Math.min(gx + 3, plotX + plotW - 2), gy + 1, 0x2A3CE6F2);
            }
            long val = scaleMax * (2 - step) / 2;
            String lbl = step == 2 ? "0" : formatFe(val);
            g.drawString(font, lbl, plotX + 3, Math.max(plotY + 1, gy - (step == 2 ? 8 : 0)), 0x889CB6CB, false);
        }

        // Gently sweeping vertical scanline across the chart
        int scanX = plotX + 2 + (int) ((now / 24L) % Math.max(1, plotW - 4));
        g.fill(scanX, plotY + 1, scanX + 1, plotY + plotH - 1, 0x283CE6F2);

        if (totalGen <= 0 && totalDeliv <= 0 && peak <= 100L) {
            center(g, Component.literal("等待电网遥测信号…"), plotX + 4, plotY + plotH / 2 - 4, plotW - 8, FAINT);
            return;
        }

        int padL = 28, padR = 6, padT = 5, padB = 4;
        int iw = Math.max(12, plotW - padL - padR);
        int ih = Math.max(12, plotH - padT - padB);
        int bx = plotX + padL;
        int baseY = plotY + plotH - padB;

        var ink = new ConsoleInk(g, plotX, plotY, plotX + plotW, plotY + plotH);

        if (n == 1) {
            double gy = baseY - (gen[0] / (double) scaleMax) * ih;
            double dy = baseY - (deliv[0] / (double) scaleMax) * ih;
            g.fillGradient(bx, (int) Math.round(gy), bx + iw, baseY, 0x423CE6F2, 0x063CE6F2);
            ink.line(bx, gy, bx + iw, gy, 1.5, AERO_CYAN);
            ink.line(bx, dy, bx + iw, dy, 1.4, demCol);
            ink.halo(bx + iw, gy, 4.5, withAlpha(AERO_CYAN, 180));
            ink.disc(bx + iw, gy, 1.8, ICE);
            ink.disc(bx + iw, dy, 1.6, demCol);
            return;
        }

        // Shaded translucent area under Generation curve
        for (int i = 0; i < n - 1; i++) {
            int sx0 = bx + i * iw / (n - 1);
            int sx1 = bx + (i + 1) * iw / (n - 1);
            double avg = (gen[i] + gen[i + 1]) * 0.5;
            int topY = baseY - (int) Math.round((avg / (double) scaleMax) * ih);
            if (sx1 > sx0 && baseY > topY) {
                g.fillGradient(sx0, topY, sx1, baseY, 0x403CE6F2, 0x063CE6F2);
            }
        }

        // Generation curve (plasma-cyan + soft glow)
        double gx0 = bx;
        double gy0 = baseY - (gen[0] / (double) scaleMax) * ih;
        for (int i = 1; i < n; i++) {
            double gx1 = bx + i * (double) iw / (n - 1);
            double gy1 = baseY - (gen[i] / (double) scaleMax) * ih;
            ink.line(gx0, gy0, gx1, gy1, 2.6, 0x383CE6F2);
            ink.line(gx0, gy0, gx1, gy1, 1.35, AERO_CYAN);
            gx0 = gx1;
            gy0 = gy1;
        }
        ink.halo(gx0, gy0, 5.0, withAlpha(AERO_CYAN, 170));
        ink.disc(gx0, gy0, 1.8, ICE);

        // Consumption / Demand curve (safety-orange / pulsing crimson on overload)
        double dx0 = bx;
        double dy0 = baseY - (deliv[0] / (double) scaleMax) * ih;
        for (int i = 1; i < n; i++) {
            double dx1 = bx + i * (double) iw / (n - 1);
            double dy1 = baseY - (deliv[i] / (double) scaleMax) * ih;
            ink.line(dx0, dy0, dx1, dy1, 2.4, withAlpha(demCol, 55));
            ink.line(dx0, dy0, dx1, dy1, 1.3, demCol);
            dx0 = dx1;
            dy0 = dy1;
        }
        ink.halo(dx0, dy0, 4.5, withAlpha(demCol, 170));
        ink.disc(dx0, dy0, 1.6, ICE);
    }

    private void renderReserveGauge(GuiGraphics g, int x, int y, int w, int h,
            long totalGen, long totalDeliv, int marginPct, int accent,
            boolean overload, boolean tight, float pulse) {
        center(g, Component.literal("供电余量"), x + 4, y + 4, w - 8, FAINT);

        int ringAreaH = h - 34;
        double radius = Math.clamp(Math.min(w * 0.34, ringAreaH * 0.44), 16.0, 34.0);
        double cx = x + w * 0.5;
        double cy = y + 14 + ringAreaH * 0.5;

        var ink = new ConsoleInk(g, x, y, x + w, y + h);
        if (overload) {
            ink.halo(cx, cy, radius + 7 + pulse * 3, withAlpha(ALERT_RED, Math.round(70 + 60 * pulse)));
        }
        // Background circular track
        ink.ring(cx, cy, radius, 3.0, 0xCC13263A);
        ink.ring(cx, cy, radius + 3.5, 0.7, withAlpha(accent, 75));

        // Glowing progress arc (clockwise from 12 o'clock)
        double frac = totalGen <= 0 ? 0.0 : Math.clamp(marginPct / 100.0, 0.03, 1.0);
        int segs = Math.max(2, (int) Math.round(48 * frac));
        double startA = -Math.PI * 0.5;
        double sweep = Math.TAU * frac;
        double px = cx + Math.cos(startA) * radius;
        double py = cy + Math.sin(startA) * radius;
        for (int i = 1; i <= segs; i++) {
            double a = startA + sweep * i / segs;
            double nx = cx + Math.cos(a) * radius;
            double ny = cy + Math.sin(a) * radius;
            ink.line(px, py, nx, ny, 3.0, accent);
            px = nx;
            py = ny;
        }
        if (totalGen > 0) {
            ink.halo(px, py, 4.5, withAlpha(accent, 190));
            ink.disc(px, py, 1.7, ICE);
        }

        // Centered percentage readout
        String pctStr = totalGen <= 0 ? "--%" : marginPct + "%";
        center(g, Component.literal(pctStr), (int) (cx - radius + 2), (int) (cy - 4), (int) (radius * 2 - 4),
            overload ? lerpColor(ALERT_RED, ICE, pulse * 0.4f) : ICE);

        // Bottom badge (过载预警 / 余量紧张 / 电网健康)
        String statusStr = totalGen <= 0 ? "电网待机" : overload ? "过载预警" : tight ? "余量紧张" : "电网健康";
        int bw = Math.min(w - 14, 72);
        drawStatusBadge(g, x + (w - bw) / 2, y + h - 17, bw, statusStr, accent, overload, pulse);
    }

    private void drawDimSparkline(GuiGraphics g, PowerRow row, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xCC050C16);
        g.renderOutline(x, y, w, h, 0x7726435E);
        PowerTrend t = FactoryTelemetry.dimPowerHistory(row.dimension());
        long[] gen = t.length() > 0 ? t.gen() : new long[]{row.genPerTick()};
        long[] deliv = t.length() > 0 ? t.delivered() : new long[]{row.deliveredPerTick()};
        int n = gen.length;
        long max = 10L;
        for (int i = 0; i < n; i++) {
            if (gen[i] > max) max = gen[i];
            if (deliv[i] > max) max = deliv[i];
        }
        var ink = new ConsoleInk(g, x, y, x + w, y + h);
        int baseY = y + h - 2;
        int ih = Math.max(2, h - 4);
        int iw = Math.max(2, w - 4);
        if (n == 1) {
            double gy = baseY - (gen[0] / (double) max) * ih;
            double dy = baseY - (deliv[0] / (double) max) * ih;
            ink.line(x + 2, gy, x + w - 2, gy, 0.9, AERO_CYAN);
            ink.line(x + 2, dy, x + w - 2, dy, 0.9, AERO_ORANGE);
            return;
        }
        double gx0 = x + 2, gy0 = baseY - (gen[0] / (double) max) * ih;
        double dx0 = x + 2, dy0 = baseY - (deliv[0] / (double) max) * ih;
        for (int i = 1; i < n; i++) {
            double nx = x + 2 + i * (double) iw / (n - 1);
            double gy1 = baseY - (gen[i] / (double) max) * ih;
            double dy1 = baseY - (deliv[i] / (double) max) * ih;
            ink.line(gx0, gy0, nx, gy1, 0.95, AERO_CYAN);
            ink.line(dx0, dy0, nx, dy1, 0.9, AERO_ORANGE);
            gx0 = nx; gy0 = gy1;
            dx0 = nx; dy0 = dy1;
        }
    }

    // ---- Tab 2: Stations Status (Holographic Station Cards with Live LEDs & Charge Bars) ----

    private List<Component> renderStationsTab(GuiGraphics g, int px, int py, int pw, int ph,
            int mx, int my, long now, float dtSec,
            boolean apertureActive, int apTop, int apBot) {
        boolean compact = isCompact();
        boolean wide = pw >= 480;
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 190.0);

        long alertCount = view.alerts().stream().filter(a -> !a.status().equals("ok")).count();
        int toolY = py + 5;
        int toolH = compact ? 15 : 17;

        // Summary header & filter buttons
        g.fill(px + 8, toolY + 2, px + 11, toolY + toolH - 2, alertCount > 0 ? AERO_ORANGE : AERO_CYAN);
        fit(g, Component.translatable("telemetry.sencly.stations.summary", view.alerts().size(), alertCount),
            px + 15, toolY + (toolH - font.lineHeight) / 2, pw - 140, ICE);

        int bAlertW = compact ? 58 : 72;
        int bAllW = compact ? 44 : 52;
        drawHoloButton(g, "sta:all", px + pw - 8 - bAlertW - 3 - bAllW, toolY, bAllW, toolH,
            Component.literal("全部站点"), AERO_CYAN, !onlyAlertStations, mx, my, dtSec);
        drawHoloButton(g, "sta:alert", px + pw - 8 - bAlertW, toolY, bAlertW, toolH,
            Component.literal(alertCount > 0 ? "异常(" + alertCount + ")" : "仅看异常"),
            alertCount > 0 ? ALERT_RED : AERO_ORANGE, onlyAlertStations, mx, my, dtSec);

        var stations = onlyAlertStations
            ? view.alerts().stream().filter(a -> !a.status().equals("ok")).toList()
            : view.alerts();

        int listY = toolY + toolH + 6;
        int listH = py + ph - 5 - listY;
        if (stations.isEmpty()) {
            Component empty = view.alerts().isEmpty()
                ? Component.translatable("telemetry.sencly.stations.empty")
                : Component.literal("所有在线货站均运转正常，无异常告警");
            center(g, empty, px + 16, listY + Math.max(8, listH / 2 - 4), pw - 32,
                view.alerts().isEmpty() ? FAINT : EMERALD);
            return List.of();
        }

        int cols = wide ? 2 : 1;
        int cardH = compact ? 30 : 35;
        int pitch = cardH + 4;
        int visibleRows = Math.max(1, listH / pitch);
        int totalRows = (stations.size() + cols - 1) / cols;
        scroll = Math.clamp(scroll, 0, Math.max(0, totalRows - visibleRows));

        drawScrollbar(g, px + pw - 9, listY, visibleRows * pitch - 4, totalRows, visibleRows);

        int colGap = 5;
        int usableW = pw - 14 - (totalRows > visibleRows ? 6 : 0);
        int cardW = (usableW - (cols - 1) * colGap) / cols;
        int baseX = px + 7;

        List<Component> tips = List.of();
        int clipTop = apertureActive ? Math.max(listY, apTop) : listY;
        int clipBot = apertureActive ? Math.min(py + ph - 4, apBot) : py + ph - 4;
        if (clipBot > clipTop) {
            g.enableScissor(px + 4, clipTop, px + pw - 4, clipBot);
            try {
                for (int r = 0; r < visibleRows; r++) {
                    for (int c = 0; c < cols; c++) {
                        int idx = (scroll + r) * cols + c;
                        if (idx >= stations.size()) break;
                        AlertRow a = stations.get(idx);
                        int cx = baseX + c * (cardW + colGap);
                        int cy = listY + r * pitch;
                        boolean over = inside(mx, my, cx, cy, cardW, cardH);

                        boolean lowPwr = a.status().equals("low_power");
                        boolean warn = a.status().equals("full") || a.status().equals("stalled");
                        int ink = lowPwr ? ALERT_RED : warn ? AERO_ORANGE : EMERALD;

                        drawHoloPlate(g, cx, cy, cardW, cardH,
                            over ? 0xEC162C44 : (lowPwr ? lerpColor(0xD81D0F18, 0xE62C1320, pulse) : 0xD40C1928),
                            0xDE07101C,
                            over ? ICE : withAlpha(ink, lowPwr ? Math.round(160 + 90 * pulse) : 145),
                            ink);

                        // Animated Status LED Indicator
                        int ledX = cx + 8, ledY = cy + 7;
                        float ledBlink = lowPwr ? pulse : warn ? (0.45f + 0.55f * (float) Math.sin(now / 380.0)) : 0.9f;
                        g.fill(ledX - 1, ledY - 1, ledX + 5, ledY + 5, withAlpha(ink, Math.round(70 * ledBlink)));
                        g.fill(ledX, ledY, ledX + 4, ledY + 4, withAlpha(ink, Math.round(150 + 105 * ledBlink)));
                        g.fill(ledX + 1, ledY + 1, ledX + 2, ledY + 2, ICE);

                        String kind = Component.translatable(a.interstellar()
                            ? "telemetry.sencly.station.star" : "telemetry.sencly.station.planet").getString();
                        Component loc = Component.literal(kind + " · ").append(dimLabel(a.dimension()));
                        Component coords = Component.literal(a.pos().toShortString());
                        Component stateTxt = Component.translatable("telemetry.sencly.status." + a.status());

                        int badgeW = 50;
                        fit(g, loc, cx + 17, cy + 4, cardW - badgeW - 26, ICE);
                        drawStatusBadge(g, cx + cardW - badgeW - 5, cy + 3, badgeW, stateTxt.getString(), ink, lowPwr, pulse);

                        // Coordinates & Energy Bar
                        int barY = cy + cardH - (compact ? 9 : 11);
                        String pctTxt = a.energyPct() + "%";
                        int coordMaxW = Math.min(86, cardW / 3);
                        fit(g, coords, cx + 8, barY - 1, coordMaxW, FAINT);
                        int barX = cx + 10 + coordMaxW;
                        int barW = Math.max(24, cx + cardW - 36 - barX);
                        int barCol = a.energyPct() < 20 ? ALERT_RED : a.energyPct() < 50 ? AERO_ORANGE : AERO_CYAN;
                        meter(g, barX, barY, barW, 5, a.energyPct(), 100, barCol);
                        right(g, pctTxt, cx + cardW - 6, barY - 1, barCol);

                        if (over) {
                            tips = List.of(loc, coords,
                                Component.literal("状态：" + stateTxt.getString() + " · 储能 " + a.energyPct() + "%"));
                        }
                    }
                }
            } finally {
                g.disableScissor();
            }
        }
        return tips;
    }

    private void drawScrollbar(GuiGraphics g, int x, int y, int length, int total, int visible) {
        if (total <= visible || length < 10) return;
        int thumb = Math.max(8, visible * length / total);
        int ty = y + scroll * (length - thumb) / Math.max(1, total - visible);
        g.fill(x, y, x + 2, y + length, 0x7729445B);
        g.fill(x, ty, x + 2, ty + thumb, AERO_CYAN);
    }
}
