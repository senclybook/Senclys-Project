package plan.sencly;

import static plan.sencly.Words.tr;
import static plan.sencly.ControlDeck.*;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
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
import plan.sencly.TeamTechNet.*;
import static plan.sencly.TeamTechNet.CAT_TECH;
import static plan.sencly.TeamTechNet.CAT_PERSONAL;
import static plan.sencly.TeamTechNet.CAT_INFINITE;

/**
 * Full-screen holographic horizontal tech tree console.
 * Remote DSP-style research queuing with real-time matrix progress, lab telemetry, and ETA.
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class TeamTechScreen extends Screen {
    static final KeyMapping OPEN = new KeyMapping("key.sencly.tech_tree", GLFW.GLFW_KEY_T, "key.categories.sencly");

    // Unified Modern Aerospace Industrial UI palette (shared across consoles)
    public static final int AERO_SLATE = 0xE8101620;
    public static final int AERO_PANEL = 0xF0141C28;
    public static final int AERO_HEADER = 0xF2172130;
    public static final int AERO_STEEL = 0xFF2E3E52;
    public static final int AERO_ORANGE = 0xFFF28524;
    public static final int AERO_CYAN = 0xFF3CE6F2;

    // Holographic glass & matrix accent palette
    private static final int HOLO_GLASS = 0xD20A1524;
    private static final int HOLO_GLASS_HI = 0xE412243A;
    private static final int HOLO_BORDER = 0xFF27455E;
    private static final int[] MATRIX_COLORS = {
        0xFF38C6FF, // 0: Electromagnetic (Cyan-Blue)
        0xFFFF4D62, // 1: Energy (Crimson-Red)
        0xFFFFC93B, // 2: Structure (Amber-Gold)
        0xFFC66BFF, // 3: Information (Violet)
        0xFF4BE88B, // 4: Gravity (Emerald)
        0xFFF2FAFF  // 5: Universe (Ceramic-White)
    };
    private static final String[] MATRIX_ITEMS = {
        "sencly:power_data", "sencly:material_data", "sencly:fabrication_data",
        "sencly:routing_data", "sencly:orbital_data", "sencly:deep_space_data"
    };
    private static final String[] CONSOLE_TABS = {
        "console.sencly.tab_tech", "console.sencly.tab_telemetry", "console.sencly.tab_settings"
    };
    private static final String[] NAV_TABS = {
        "text.sencly.tech.nav_tree", "text.sencly.tech.nav_perks", "text.sencly.tech.nav_infinite"
    };
    private static final int[] PHASE_START_COL = {0, 3, 6, 10, 14};
    private static final int[] PHASE_END_COL   = {2, 5, 9, 13, 20};
    private static final int[] PHASE_ACCENT    = {0xFF38C6FF, 0xFFFFC93B, 0xFFF28524, 0xFFC66BFF, 0xFF4BE88B};
    private static final String[] ROMANS       = {"I", "II", "III", "IV", "V", "VI"};
    private static final int CONSOLE_TAB_W = 74, CONSOLE_TAB_H = 17, CONSOLE_TAB_GAP = 3;

    // Animation durations (ms)
    private static final float OPEN_DURATION_MS = 300f;
    private static final float CLOSE_DURATION_MS = 190f;

    /** Shared deterministic horizontal graph coordinates (also verified offline by ControlDeckTest). */
    static final class TreeLayout {
        static final int TECH_W = 136, TECH_H = 44, TECH_COL_STEP = 178, TECH_ROW_STEP = 56;
        static final int PERK_W = 94,  PERK_H = 42, PERK_COL_STEP = 112, PERK_ROW_STEP = 52;
        static final int INF_W  = 186, INF_H  = 82, INF_COL_STEP  = 202, INF_ROW_STEP  = 96;

        int cardWidth(int category) {
            return switch (category) {
                case CAT_PERSONAL -> PERK_W;
                case CAT_INFINITE -> INF_W;
                default -> TECH_W;
            };
        }
        int cardHeight(int category) {
            return switch (category) {
                case CAT_PERSONAL -> PERK_H;
                case CAT_INFINITE -> INF_H;
                default -> TECH_H;
            };
        }
        int worldX(int category, int col) {
            return switch (category) {
                case CAT_PERSONAL -> 114 + col * PERK_COL_STEP;
                case CAT_INFINITE -> 20 + col * INF_COL_STEP;
                default -> 38 + col * TECH_COL_STEP;
            };
        }
        int worldY(int category, int row) {
            return switch (category) {
                case CAT_PERSONAL -> 24 + row * PERK_ROW_STEP;
                case CAT_INFINITE -> 32 + row * INF_ROW_STEP;
                default -> 32 + row * TECH_ROW_STEP;
            };
        }
    }

    private final TreeLayout layout = new TreeLayout();
    private final Map<String, ItemStack> iconCache = new HashMap<>();
    private final Map<String, Float> hoverAnim = new HashMap<>();
    private final Map<String, Float> btnAnim = new HashMap<>();

    private Snapshot view;
    private int tab = CAT_TECH;
    private String selection;
    private String lastClickId;
    private long lastClickAt;
    private String notice = "";
    private int noticeColor = AERO_CYAN;
    private int age, waiting, noticeTicks;

    // Camera state (world coordinates at center of visible graph viewport)
    private double camX, camY, targetCamX, targetCamY;
    private double velX, velY;
    private float zoom = 1.0f, targetZoom = 1.0f;
    private boolean camInitialized;
    private boolean userHasDragged;

    // Drag tracking
    private boolean pointerDown, dragging;
    private double dragStartX, dragStartY, lastDragX, lastDragY;

    // Open / Close / Drawer / Dock animation state
    private long openedAt;
    private boolean closing;
    private long closingAt;
    private long lastFrameMs;
    private float drawerAnim = 0f;
    private float dockIndicatorPos = 0f;
    private float leftNavIndicatorPos = 0f;

    // Clickable hit regions recorded per-frame for precision animation & input
    private record HitRect(String id, int x, int y, int w, int h) {
        boolean hits(double mx, double my) { return inside(mx, my, x, y, w, h); }
    }
    private final List<HitRect> uiHits = new ArrayList<>();
    private String pressedHitId;
    private long pressedUntilMs;

    @SubscribeEvent public static void registerKeys(RegisterKeyMappingsEvent e) { e.register(OPEN); }

    private TeamTechScreen(Snapshot s) {
        super(tr("tech.title"));
        this.view = s;
        this.openedAt = Util.getMillis();
        this.lastFrameMs = openedAt;
        selectDefault();
    }

    // ---- Shared Aerospace Helpers (used by TelemetryScreen, ProductionScreen, TowerScreen, WorksScreen, SiteScreen) ----

    /** Crisp dark-titanium translucent slate backdrop with safety-orange & plasma-cyan aerospace header trim. */
    public static void aeroShell(GuiGraphics g, int x, int y, int w, int h, int statusAccent) {
        int right = x + w, bottom = y + h;
        g.fill(x + 1, y + 1, right - 1, bottom - 1, AERO_SLATE);
        g.fillGradient(x + 2, y + 2, right - 2, y + 20, AERO_HEADER, 0xEC111824);
        g.renderOutline(x + 1, y + 1, w - 2, h - 2, AERO_STEEL);
        int orangeW = Math.clamp(w / 4, 34, 96);
        int cyanW = Math.clamp(w / 3, 44, 136);
        g.fill(x + 2, y + 1, x + 2 + orangeW, y + 3, AERO_ORANGE);
        g.fill(x + 4 + orangeW, y + 1, Math.min(right - 2, x + 4 + orangeW + cyanW), y + 2, AERO_CYAN);
        g.fill(x + 2, y + 20, right - 2, y + 21, AERO_STEEL);
        g.fill(x + 2, y + 20, x + 2 + Math.min(orangeW, w / 5), y + 21, statusAccent);
        g.fill(x + 6, y + 5, x + 8, y + 16, AERO_ORANGE);
        g.fill(x + 9, y + 5, x + 10, y + 16, AERO_CYAN);
        g.fill(x + 1, bottom - 4, x + 2, bottom - 1, AERO_CYAN);
        g.fill(x + 1, bottom - 2, x + 5, bottom - 1, AERO_CYAN);
        g.fill(right - 2, bottom - 4, right - 1, bottom - 1, AERO_ORANGE);
        g.fill(right - 5, bottom - 2, right - 1, bottom - 1, AERO_ORANGE);
    }

    /** Recessed dark-titanium slate viewport/panel with crisp 1px steel-slate border. */
    public static void aeroSurface(GuiGraphics g, int x, int y, int w, int h, boolean elevated) {
        if (w < 4 || h < 4) return;
        g.fill(x, y, x + w, y + h, elevated ? AERO_PANEL : AERO_SLATE);
        g.renderOutline(x, y, w, h, AERO_STEEL);
    }

    /** High-contrast dark-titanium status pill with colored left telemetry rail & steel border. */
    public static void aeroPill(GuiGraphics g, int x, int y, int w, int h, int accent) {
        if (w < 6 || h < 6) return;
        g.fill(x, y, x + w, y + h, AERO_PANEL);
        g.renderOutline(x, y, w, h, AERO_STEEL);
        g.fill(x + 1, y + 1, x + 3, y + h - 1, accent);
    }

    static void renderConsoleBar(GuiGraphics g, Font font, int panelLeft, int panelTop, int activeIndex, int mx, int my) {
        int barY = Math.max(2, panelTop - 19);
        for (int i = 0; i < CONSOLE_TABS.length; i++) {
            int tx = panelLeft + i * (CONSOLE_TAB_W + CONSOLE_TAB_GAP);
            boolean active = i == activeIndex;
            boolean hover = !active && inside(mx, my, tx, barY, CONSOLE_TAB_W, CONSOLE_TAB_H);
            g.fill(tx, barY, tx + CONSOLE_TAB_W, barY + CONSOLE_TAB_H, active ? AERO_HEADER : hover ? AERO_PANEL : AERO_SLATE);
            g.renderOutline(tx, barY, CONSOLE_TAB_W, CONSOLE_TAB_H, active ? AERO_CYAN : hover ? 0xFF4B647F : AERO_STEEL);
            if (active) {
                g.fill(tx + 1, barY + 1, tx + 22, barY + 3, AERO_ORANGE);
                g.fill(tx + 23, barY + 1, tx + CONSOLE_TAB_W - 1, barY + 2, AERO_CYAN);
                g.fill(tx + 1, barY + CONSOLE_TAB_H - 1, tx + CONSOLE_TAB_W - 1, barY + CONSOLE_TAB_H, AERO_CYAN);
            } else if (hover) {
                g.fill(tx + 1, barY + 1, tx + 16, barY + 2, AERO_ORANGE);
            }
            center(g, Component.translatable(CONSOLE_TABS[i]), tx + 3, barY + 5, CONSOLE_TAB_W - 6, active ? ICE : hover ? BLUE : FAINT);
        }
    }

    static boolean clickConsoleBar(int panelLeft, int panelTop, int activeIndex, double mx, double my) {
        int barY = Math.max(2, panelTop - 19);
        if (my < barY || my >= barY + CONSOLE_TAB_H) return false;
        for (int i = 0; i < CONSOLE_TABS.length; i++) {
            int tx = panelLeft + i * (CONSOLE_TAB_W + CONSOLE_TAB_GAP);
            if (mx >= tx && mx < tx + CONSOLE_TAB_W) {
                if (i == activeIndex) return true;
                switchConsole(i);
                return true;
            }
        }
        return false;
    }

    private static void switchConsole(int index) {
        var mc = Minecraft.getInstance();
        ControlDeck.click();
        if (index == 0) PacketDistributor.sendToServer(new TeamTechNet.OpenRequest());
        else if (index == 1) PacketDistributor.sendToServer(new FactoryTelemetry.Request(true));
        else if (index == 2) mc.setScreen(new ProductionScreen());
    }

    // ---- Network Lifecycle ----

    @SubscribeEvent public static void incoming(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        while (OPEN.consumeClick()) {
            if (mc.player != null && mc.player.isAlive() && mc.screen == null)
                PacketDistributor.sendToServer(new OpenRequest());
        }
        Snapshot s = TeamTechNet.latest;
        TeamTechNet.latest = null;
        if (s == null || mc.player == null || !mc.player.isAlive()) return;
        if (s.open() && (mc.screen == null || mc.screen instanceof TeamTechScreen
                || mc.screen instanceof TelemetryScreen || mc.screen instanceof ProductionScreen)) {
            mc.setScreen(new TeamTechScreen(s));
        } else if (mc.screen instanceof TeamTechScreen screen && s.session().equals(screen.view.session())) {
            if (!s.team().equals(screen.view.team())) {
                screen.selection = null;
                screen.notice = tr("tech.changed").getString();
                screen.noticeColor = AMBER;
                screen.noticeTicks = 70;
            }
            screen.view = s;
            screen.age = 0;
            if (!s.message().isEmpty()) {
                screen.waiting = 0;
                screen.notice = Component.translatable(s.message()).getString();
                screen.noticeColor = switch (s.message()) {
                    case "tech.sencly.started", "tech.sencly.queued", "tech.sencly.prioritized", "tech.sencly.unlocked" -> AERO_CYAN;
                    case "tech.sencly.dequeued" -> AMBER;
                    case "tech.sencly.pending", "tech.sencly.queue_full", "text.sencly.tech.needed" -> ROSE;
                    default -> AERO_ORANGE;
                };
                screen.noticeTicks = 75;
            }
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    private int expectedVpWidth() {
        int rightReserve = selected() != null ? (drawerW() + 14) : 0;
        return Math.max(120, width - 8 - rightReserve - vpLeft());
    }

    private float zoomFloor() {
        return tab == CAT_INFINITE ? 0.45f : 0.55f;
    }

    private float defaultZoom() {
        int expW = expectedVpWidth();
        int expH = Math.max(100, vpBottom() - vpTop());
        if (tab == CAT_INFINITE) {
            float zx = (expW - 12f) / (float) (TreeLayout.INF_COL_STEP + TreeLayout.INF_W);
            float zy = (expH - 20f) / (float) (TreeLayout.INF_ROW_STEP + TreeLayout.INF_H + 44);
            return Math.clamp(Math.min(zx, zy), zoomFloor(), 0.94f);
        }
        if (tab == CAT_PERSONAL) {
            float zy = (expH - 16f) / (float) (4 * TreeLayout.PERK_ROW_STEP + TreeLayout.PERK_H + 34);
            return Math.clamp(Math.min(width < 520 ? 0.72f : 0.86f, zy), 0.62f, 0.90f);
        }
        float zy = (expH - 18f) / (float) (4 * TreeLayout.TECH_ROW_STEP + TreeLayout.TECH_H + 42);
        return Math.clamp(Math.min(width < 480 ? 0.74f : 0.94f, zy), 0.66f, 0.96f);
    }

    @Override protected void init() {
        float baseZoom = defaultZoom();
        if (!camInitialized) {
            camInitialized = true;
            drawerAnim = selected() != null ? 1f : 0f;
            zoom = baseZoom;
            targetZoom = baseZoom;
            focusInitialCamera(true);
        } else {
            // Re-adapt zoom cleanly when the user changes GUI scale or window size
            targetZoom = Math.clamp(targetZoom, zoomFloor(), 1.45f);
            if (tab == CAT_INFINITE) {
                targetZoom = zoom = baseZoom;
                focusInitialCamera(true);
            } else if (width < 480 && targetZoom > 0.82f) {
                targetZoom = baseZoom;
                zoom = baseZoom;
            }
            clampCameraTarget();
        }
    }

    @Override public void onClose() {
        if (closing) {
            super.onClose();
            return;
        }
        closing = true;
        closingAt = Util.getMillis();
        ControlDeck.click();
    }

    @Override public void tick() {
        if (noticeTicks > 0) noticeTicks--;
        if (waiting > 0 && --waiting == 0) age = 19;
        if (++age % 15 == 0 && waiting == 0 && !closing) send("");
    }

    private void send(String id) {
        PacketDistributor.sendToServer(new Request(view.session(), view.team(), id));
    }

    // ---- Helper Queries ----

    private ItemStack iconStack(String id) {
        return iconCache.computeIfAbsent(id, key -> {
            var rl = ResourceLocation.tryParse(key);
            var item = rl == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.AIR);
            if (item == Items.AIR)
                item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly:power_data")).orElse(Items.NETHER_STAR);
            return new ItemStack(item);
        });
    }

    private List<Node> visible() {
        return view.nodes().stream().filter(n -> n.category() == tab).toList();
    }

    private Node byId(String id) {
        if (id == null) return null;
        return view.nodes().stream().filter(n -> n.id().equals(id)).findFirst().orElse(null);
    }

    private Node selected() {
        if (selection == null) return null;
        return visible().stream().filter(n -> n.id().equals(selection)).findFirst().orElse(null);
    }

    private Node activeResearchNode() {
        return view.nodes().stream().filter(Node::active).findFirst().orElse(null);
    }

    private long queuedCount() {
        return view.nodes().stream().filter(Node::queued).count();
    }

    private void selectDefault() {
        var list = visible();
        if (list.isEmpty()) { selection = null; return; }
        Node pick = list.stream().filter(Node::active).findFirst()
            .orElseGet(() -> list.stream().filter(n -> !n.done() && n.ready()).findFirst()
            .orElse(list.getFirst()));
        selection = pick.id();
    }

    // ---- Viewport & Camera Geometry (Strict Non-Overlapping Zones!) ----

    private int leftRailW() { return Math.clamp(width / 6, 94, 118); }
    private int drawerW() { return Math.clamp(width / 3 - 16, 152, 198); }

    /** Strict central holographic canvas bounds — NOTHING in the graph ever bleeds outside this window! */
    private int vpLeft() { return leftRailW() + 18; }
    private int vpTop() { return 30; }
    private int vpRight() {
        int drawerReserve = drawerAnim > 0.01f ? Math.round((drawerW() + 14) * drawerAnim) : 0;
        return Math.max(vpLeft() + 60, width - 8 - drawerReserve);
    }
    private int vpBottom() { return height - 42; }

    private int canvasCenterX() { return (vpLeft() + vpRight()) / 2; }
    private int canvasCenterY() { return (vpTop() + vpBottom()) / 2; }

    private double worldToScreenX(double wx) { return canvasCenterX() + (wx - camX) * zoom; }
    private double worldToScreenY(double wy) { return canvasCenterY() + (wy - camY) * zoom; }
    private double screenToWorldX(double sx) { return camX + (sx - canvasCenterX()) / zoom; }
    private double screenToWorldY(double sy) { return camY + (sy - canvasCenterY()) / zoom; }

    private void clampCameraTarget() {
        double minX, maxX, minY, maxY;
        if (tab == CAT_TECH) {
            minX = 90; maxX = 38 + 20 * TreeLayout.TECH_COL_STEP + TreeLayout.TECH_W - 40;
            minY = 60; maxY = 32 + 4 * TreeLayout.TECH_ROW_STEP + TreeLayout.TECH_H - 10;
        } else if (tab == CAT_PERSONAL) {
            minX = 80; maxX = 114 + 5 * TreeLayout.PERK_COL_STEP + TreeLayout.PERK_W;
            minY = 65; maxY = 24 + 4 * TreeLayout.PERK_ROW_STEP + TreeLayout.PERK_H - 5;
        } else {
            minX = 100; maxX = 20 + TreeLayout.INF_COL_STEP + TreeLayout.INF_W;
            minY = 65; maxY = 32 + TreeLayout.INF_ROW_STEP + TreeLayout.INF_H;
        }
        targetCamX = Math.clamp(targetCamX, minX, maxX);
        targetCamY = Math.clamp(targetCamY, minY, maxY);
    }

    private void focusNode(Node n, boolean instant) {
        if (n == null) return;
        double cx = layout.worldX(n.category(), n.col()) + layout.cardWidth(n.category()) * 0.5;
        double cy = layout.worldY(n.category(), n.row()) + layout.cardHeight(n.category()) * 0.5;
        targetCamX = cx;
        targetCamY = cy;
        clampCameraTarget();
        if (instant) { camX = targetCamX; camY = targetCamY; velX = velY = 0; }
    }

    private void focusPhase(int phaseIdx) {
        int midCol = (PHASE_START_COL[phaseIdx] + PHASE_END_COL[phaseIdx]) / 2;
        targetCamX = layout.worldX(CAT_TECH, midCol) + TreeLayout.TECH_W * 0.5;
        targetCamY = layout.worldY(CAT_TECH, 2) + TreeLayout.TECH_H * 0.5;
        clampCameraTarget();
        velX = velY = 0;
    }

    private void focusInitialCamera(boolean instant) {
        if (tab == CAT_TECH) {
            Node focus = visible().stream().filter(Node::active).findFirst()
                .orElseGet(() -> visible().stream().filter(n -> !n.done() && n.ready()).findFirst().orElse(null));
            if (focus != null) {
                focusNode(focus, instant);
                return;
            }
            targetCamX = layout.worldX(CAT_TECH, 1) + TreeLayout.TECH_W * 0.5;
            targetCamY = layout.worldY(CAT_TECH, 2) + TreeLayout.TECH_H * 0.5;
        } else if (tab == CAT_PERSONAL) {
            // Frame Track Headers (x=10..104) + Ranks I..II cleanly right inside the expected viewport!
            double halfVpWorld = expectedVpWidth() / (2.0 * Math.max(0.55f, targetZoom));
            targetCamX = 4 + halfVpWorld;
            targetCamY = 24 + 2.0 * TreeLayout.PERK_ROW_STEP + TreeLayout.PERK_H * 0.5;
        } else {
            if ((TreeLayout.INF_COL_STEP + TreeLayout.INF_W) * targetZoom > expectedVpWidth() && selected() != null) {
                focusNode(selected(), instant);
                return;
            }
            targetCamX = 20 + TreeLayout.INF_COL_STEP * 0.5 + TreeLayout.INF_W * 0.5;
            targetCamY = 24 + TreeLayout.INF_ROW_STEP * 0.5 + TreeLayout.INF_H * 0.5;
        }
        clampCameraTarget();
        if (instant) { camX = targetCamX; camY = targetCamY; velX = velY = 0; }
    }

    private int activePhaseIndex() {
        double col = (camX - 38 - TreeLayout.TECH_W * 0.5) / TreeLayout.TECH_COL_STEP;
        for (int i = PHASE_START_COL.length - 1; i >= 0; i--) {
            if (col >= PHASE_START_COL[i] - 0.5) return i;
        }
        return 0;
    }

    // ---- Research Queue Actions (Pure DSP Remote Queuing) ----

    private void queueNode(Node n, boolean prioritize) {
        if (n == null || n.done() || !n.ready() || !view.canSubmit() || view.team().isEmpty()) return;
        ControlDeck.click();
        send((prioritize ? "prio:" : "queue:") + n.queueTargetId());
        waiting = 40;
        noticeTicks = 0;
    }

    private void cancelNode(Node n) {
        if (n == null || !n.queued() || view.team().isEmpty()) return;
        ControlDeck.click();
        send("cancel:" + n.queueTargetId());
        waiting = 40;
        noticeTicks = 0;
    }

    private void switchTab(int nextTab) {
        if (tab == nextTab) return;
        ControlDeck.click();
        tab = nextTab;
        selectDefault();
        targetZoom = defaultZoom();
        focusInitialCamera(false);
    }

    // ---- Input Handling (Mouse Drag, Wheel Zoom, Clicks, Keyboard) ----

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (closing || dy == 0) return false;
        double beforeWX = screenToWorldX(mx);
        double beforeWY = screenToWorldY(my);
        float factor = dy > 0 ? 1.12f : (1f / 1.12f);
        targetZoom = Math.clamp(targetZoom * factor, zoomFloor(), 1.45f);
        zoom = targetZoom;
        double afterWX = screenToWorldX(mx);
        double afterWY = screenToWorldY(my);
        camX += (beforeWX - afterWX);
        camY += (beforeWY - afterWY);
        targetCamX = camX;
        targetCamY = camY;
        clampCameraTarget();
        return true;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (closing) return true;
        if (button == 0) {
            for (int i = uiHits.size() - 1; i >= 0; i--) {
                HitRect hr = uiHits.get(i);
                if (hr.hits(mx, my)) {
                    pressedHitId = hr.id;
                    pressedUntilMs = Util.getMillis() + 120;
                    handleUiHit(hr.id);
                    return true;
                }
            }
            // Absorb clicks inside Left Rail, Right Inspector, or Bottom Dock
            if (!insideViewport(mx, my)) return true;
            pointerDown = true;
            dragging = false;
            dragStartX = lastDragX = mx;
            dragStartY = lastDragY = my;
            velX = velY = 0;
            return true;
        }
        if (button == 2 || button == 1) {
            if (!insideViewport(mx, my)) return true;
            pointerDown = true;
            dragging = true;
            dragStartX = lastDragX = mx;
            dragStartY = lastDragY = my;
            velX = velY = 0;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private boolean insideViewport(double mx, double my) {
        if (inside(mx, my, width - 122, 4, 118, 24)) return false;
        return inside(mx, my, vpLeft(), vpTop(), vpRight() - vpLeft(), vpBottom() - vpTop());
    }

    @Override public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!pointerDown || closing) return super.mouseDragged(mx, my, button, dx, dy);
        double dist = Math.hypot(mx - dragStartX, my - dragStartY);
        if (dist > 4.0) {
            dragging = true;
            userHasDragged = true;
        }
        if (dragging) {
            double stepX = (mx - lastDragX) / zoom;
            double stepY = (my - lastDragY) / zoom;
            camX -= stepX;
            camY -= stepY;
            targetCamX = camX;
            targetCamY = camY;
            velX = -stepX * 0.65;
            velY = -stepY * 0.65;
            clampCameraTarget();
            camX = targetCamX;
            camY = targetCamY;
        }
        lastDragX = mx;
        lastDragY = my;
        return true;
    }

    @Override public boolean mouseReleased(double mx, double my, int button) {
        if (pointerDown && button == 0 && !dragging) {
            if (insideViewport(mx, my)) {
                double wx = screenToWorldX(mx);
                double wy = screenToWorldY(my);
                Node hit = hitTestNode(wx, wy);
                if (hit != null) {
                    ControlDeck.click();
                    long now = Util.getMillis();
                    boolean dbl = hit.id().equals(lastClickId) && now - lastClickAt < 340;
                    lastClickId = hit.id();
                    lastClickAt = now;
                    selection = hit.id();
                    noticeTicks = 0;
                    if (dbl && !hit.done() && hit.ready()) {
                        if (hit.queued()) cancelNode(hit);
                        else queueNode(hit, false);
                    }
                } else {
                    selection = null;
                }
            }
        }
        pointerDown = false;
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    private Node hitTestNode(double wx, double wy) {
        int cw = layout.cardWidth(tab), ch = layout.cardHeight(tab);
        for (Node n : visible()) {
            int nx = layout.worldX(tab, n.col());
            int ny = layout.worldY(tab, n.row());
            if (wx >= nx && wy >= ny && wx < nx + cw && wy < ny + ch) return n;
        }
        return null;
    }

    private void handleUiHit(String id) {
        if (id.startsWith("dock:")) {
            int idx = Integer.parseInt(id.substring(5));
            if (idx != 0) switchConsole(idx);
        } else if (id.startsWith("nav:")) {
            switchTab(Integer.parseInt(id.substring(4)));
        } else if (id.startsWith("phase:")) {
            ControlDeck.click();
            if (tab != CAT_TECH) switchTab(CAT_TECH);
            focusPhase(Integer.parseInt(id.substring(6)));
        } else if (id.equals("util:recenter")) {
            ControlDeck.click();
            targetZoom = defaultZoom();
            focusInitialCamera(false);
        } else if (id.equals("util:zoom_reset")) {
            ControlDeck.click();
            targetZoom = 1.0f;
        } else if (id.equals("util:close")) {
            onClose();
        } else if (id.equals("drawer:close")) {
            ControlDeck.click();
            selection = null;
        } else if (id.equals("active:jump")) {
            Node act = activeResearchNode();
            if (act != null) {
                ControlDeck.click();
                tab = act.category();
                selection = act.id();
                focusNode(act, false);
            }
        } else if (id.startsWith("parent:")) {
            Node p = byId(id.substring(7));
            if (p != null) {
                ControlDeck.click();
                tab = p.category();
                selection = p.id();
                focusNode(p, false);
            }
        } else if (id.equals("act:start")) {
            queueNode(selected(), false);
        } else if (id.equals("act:prio")) {
            queueNode(selected(), true);
        } else if (id.equals("act:cancel")) {
            cancelNode(selected());
        }
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (OPEN.matches(keyCode, scanCode)) { onClose(); return true; }
        if (keyCode == GLFW.GLFW_KEY_TAB) { switchTab((tab + 1) % 3); return true; }
        if (keyCode == GLFW.GLFW_KEY_HOME || keyCode == GLFW.GLFW_KEY_R) {
            ControlDeck.click();
            focusInitialCamera(false);
            return true;
        }
        int pan = 96;
        if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_A) { targetCamX -= pan; clampCameraTarget(); return true; }
        if (keyCode == GLFW.GLFW_KEY_RIGHT || keyCode == GLFW.GLFW_KEY_D) { targetCamX += pan; clampCameraTarget(); return true; }
        if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_W) { targetCamY -= pan; clampCameraTarget(); return true; }
        if (keyCode == GLFW.GLFW_KEY_DOWN || keyCode == GLFW.GLFW_KEY_S) { targetCamY += pan; clampCameraTarget(); return true; }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            Node sel = selected();
            if (sel != null && !sel.done() && sel.ready()) {
                if (sel.queued()) cancelNode(sel);
                else queueNode(sel, hasShiftDown());
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ---- Animation & Color Utilities ----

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

    private float animateValue(Map<String, Float> map, String key, boolean active, float dtSec) {
        float cur = map.getOrDefault(key, 0f);
        float speed = active ? 9.5f : 6.5f;
        float next = active ? Math.min(1f, cur + dtSec * speed) : Math.max(0f, cur - dtSec * speed);
        map.put(key, next);
        return next;
    }

    private int nodeTierColor(Node n) {
        int[] req = n.req();
        for (int i = 5; i >= 0; i--) if (req[i] > 0) return MATRIX_COLORS[i];
        return AERO_CYAN;
    }

    private static String formatDuration(int seconds) {
        if (seconds < 0) return "--:--";
        int h = seconds / 3600;
        int m = (seconds % 3600) / 60;
        int s = seconds % 60;
        if (h > 0) return String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.ROOT, "%02d:%02d", m, s);
    }

    private record EtaEstimate(int seconds, int bottleneckColor, int bottleneckRateTenths, boolean liveLab, boolean factoryBased) {}

    private static String shortMatName(int c) {
        if (c < 0 || c >= 6) return "矩阵";
        return tr("tech.currency." + c).getString();
    }

    private static String compactCount(int n) {
        if (n >= 10000) return String.format(Locale.ROOT, "%.1fk", n / 1000.0);
        if (n >= 1000 && n % 100 == 0) return (n % 1000 == 0) ? (n / 1000) + "k" : String.format(Locale.ROOT, "%.1fk", n / 1000.0);
        return Integer.toString(n);
    }

    private static String formatRateTenths(int tenths) {
        if (tenths % 10 == 0) return Integer.toString(tenths / 10);
        return String.format(Locale.ROOT, "%.1f", tenths / 10.0);
    }

    // A first batch has just come out of the same station that will now consume it.
    // Its last minute of production says nothing about the time to process the stock in hand.
    private boolean benchPreview(Node n) {
        return !n.active() && !n.done() && n.id().equals("energy") && view.poweredLabs() == 0;
    }

    /** Real per-color bottleneck ETA based on active labs, factory production telemetry, or single-tower StudyOrders rates. */
    private EtaEstimate estimateEta(Node n) {
        if (n.done()) return new EtaEstimate(0, -1, 0, false, false);
        int[] rem = n.remaining();
        if (n.active()) {
            int bc = view.bottleneckColor();
            if (view.waitingMatrixMask() != 0 || view.activeEtaSeconds() < 0) {
                return new EtaEstimate(-1, bc, 0, true, false);
            }
            int br = (bc >= 0 && bc < 6) ? view.colorRateTenths()[bc] : 0;
            return new EtaEstimate(view.activeEtaSeconds(), bc, br, true, false);
        }
        if (benchPreview(n)) {
            int ticks = 2 * plan.sencly.research.Research.TICKS_PER_MATRIX;
            return new EtaEstimate((rem[0] * ticks + 19) / 20, 0, 12000 / ticks, false, false);
        }
        int maxSec = 0, bottleneck = -1, bRate = 0;
        boolean usedFactory = false;
        int labCapT = view.potentialRatePerMinTenths() > 0 ? view.potentialRatePerMinTenths() : Integer.MAX_VALUE;
        for (int c = 0; c < 6; c++) {
            if (rem[c] <= 0) continue;
            int prodT = view.colorProdPerMin()[c] * 10;
            int baseT = plan.sencly.research.Research.baselineRateTenths(c);
            int effT;
            boolean fromFactory;
            if (prodT > 0) {
                effT = Math.min(prodT, labCapT);
                fromFactory = true;
            } else {
                effT = Math.min(baseT, labCapT);
                fromFactory = false;
            }
            int sec = Math.max(1, (int) Math.ceil(rem[c] * 600.0 / Math.max(1, effT)));
            if (sec >= maxSec) {
                maxSec = sec;
                bottleneck = c;
                bRate = effT;
                usedFactory = fromFactory;
            }
        }
        return new EtaEstimate(maxSec, bottleneck, bRate, false, usedFactory);
    }

    /** Render per-color jeweled matrix pips + exact counts (wraps neatly into 2 rows if 4-6 colors on a card). */
    private void drawPerColorPips(GuiGraphics g, int[] counts, int x, int y, int maxW, boolean muted, int textCol, boolean allowWrap) {
        int px = x, py = y;
        int limit = x + maxW;
        if (!allowWrap) {
            int needed = 0, colors = 0;
            for (int count : counts) if (count > 0) {
                needed += 12 + font.width(compactCount(count));
                colors++;
            }
            // A narrow summary must still represent every remaining color.
            if (needed - 2 > maxW && colors > 0) {
                int step = Math.min(12, maxW / colors);
                for (int i = 0; i < counts.length; i++) if (counts[i] > 0) {
                    drawMatrixPip(g, px, y + 1, MATRIX_COLORS[i], muted);
                    px += step;
                }
                return;
            }
        }
        for (int i = 0; i < 6; i++) {
            if (counts[i] <= 0) continue;
            String num = compactCount(counts[i]);
            int chipW = 7 + font.width(num) + 3;
            if (px > x && px + chipW > limit) {
                if (!allowWrap) break;
                px = x;
                py += 10;
            }
            if (px + chipW > limit + 4) break;
            drawMatrixPip(g, px, py + 1, MATRIX_COLORS[i], muted);
            g.drawString(font, num, px + 7, py + 1, textCol, false);
            px += chipW + 2;
        }
    }

    private void drawPerColorPips(GuiGraphics g, int[] counts, int x, int y, int maxW, boolean muted, int textCol) {
        drawPerColorPips(g, counts, x, y, maxW, muted, textCol, false);
    }

    private int measurePerColorPips(int[] counts) {
        int w = 0;
        for (int i = 0; i < 6; i++) {
            if (counts[i] <= 0) continue;
            w += 7 + font.width(compactCount(counts[i])) + 5;
        }
        return w;
    }

    // ---- Chamfered Holographic Drawing Primitives ----

    private static void drawHoloPlate(GuiGraphics g, int x, int y, int w, int h, int fillTop, int fillBot, int border, int cornerTick) {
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

    /** Crisp jeweled matrix color pip with dark rim & bright center specular. */
    private static void drawMatrixPip(GuiGraphics g, int x, int y, int color, boolean muted) {
        int col = muted ? withAlpha(color, 130) : color;
        g.fill(x, y, x + 6, y + 6, 0xCC040A12);
        g.fill(x + 1, y + 1, x + 5, y + 5, col);
        g.fill(x + 1, y + 1, x + 3, y + 2, withAlpha(ICE, muted ? 70 : 170));
    }

    private void drawAnimatedButton(GuiGraphics g, String hitId, int x, int y, int w, int h,
            Component label, int accent, boolean enabled, boolean selected, int mx, int my, float dtSec) {
        boolean over = enabled && inside(mx, my, x, y, w, h);
        float glow = animateValue(btnAnim, hitId, over || selected, dtSec);
        int dip = (hitId.equals(pressedHitId) && Util.getMillis() < pressedUntilMs) ? 1 : 0;
        if (enabled) uiHits.add(new HitRect(hitId, x, y, w, h));
        int by = y + dip;
        int fillTop = enabled ? lerpColor(0xD8112236, 0xF01C3755, glow) : 0xB00B1420;
        int fillBot = enabled ? lerpColor(0xD80A1624, 0xF011253B, glow) : 0xB008101A;
        int border = enabled ? lerpColor(withAlpha(accent, 155), ICE, glow * 0.65f) : HOLO_BORDER;
        drawHoloPlate(g, x, by, w, h, fillTop, fillBot, border, enabled && glow > 0.25f ? accent : 0);
        if (enabled && glow > 0.1f) {
            int sweepX = x + 2 + (int) ((Util.getMillis() / 14L) % Math.max(1, w + 24)) - 18;
            int sx0 = Math.max(x + 2, sweepX), sx1 = Math.min(x + w - 2, sweepX + 16);
            if (sx0 < sx1) g.fill(sx0, by + 1, sx1, by + h - 1, withAlpha(ICE, Math.round(30 * glow)));
            int railHalf = Math.round((w - 6) * 0.5f * glow);
            int cx = x + w / 2;
            g.fill(cx - railHalf, by + h - 2, cx + railHalf, by + h - 1, accent);
        }
        int textCol = enabled ? lerpColor(selected ? ICE : accent, ICE, glow * 0.8f) : FAINT;
        center(g, label, x + 4, by + (h - font.lineHeight) / 2, w - 8, textCol);
    }

    /** Crisp custom vector icons drawn for the 3 bottom-center dock tabs (never font-dependent!). */
    private static void drawDockGlyph(GuiGraphics g, int idx, int x, int y, int col) {
        if (idx == 0) { // Tech Tree branching nodes icon (7x7)
            g.fill(x, y + 2, x + 2, y + 4, col);
            g.fill(x + 2, y + 3, x + 4, y + 4, col);
            g.fill(x + 4, y + 1, x + 5, y + 6, col);
            g.fill(x + 5, y + 1, x + 7, y + 3, col);
            g.fill(x + 5, y + 4, x + 7, y + 6, col);
        } else if (idx == 1) { // Telemetry bars icon (7x7)
            g.fill(x, y + 4, x + 2, y + 7, col);
            g.fill(x + 3, y + 2, x + 5, y + 7, col);
            g.fill(x + 6, y, x + 8, y + 7, col);
        } else { // Settings sliders icon (7x7)
            g.fill(x, y + 1, x + 7, y + 2, withAlpha(col, 150));
            g.fill(x + 4, y, x + 6, y + 3, col);
            g.fill(x, y + 5, x + 7, y + 6, withAlpha(col, 150));
            g.fill(x + 1, y + 4, x + 3, y + 7, col);
        }
    }

    // ---- Main Render Pipeline ----

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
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

        // 2. Smooth Camera Physics
        if (!dragging) {
            if (Math.abs(velX) > 0.05 || Math.abs(velY) > 0.05) {
                targetCamX += velX;
                targetCamY += velY;
                double damp = Math.pow(0.06, dtSec);
                velX *= damp;
                velY *= damp;
                clampCameraTarget();
            }
            double follow = 1.0 - Math.pow(0.0008, dtSec);
            camX += (targetCamX - camX) * follow;
            camY += (targetCamY - camY) * follow;
        }
        zoom += (targetZoom - zoom) * (float) (1.0 - Math.pow(0.0005, dtSec));

        float targetDrawer = selected() != null ? 1f : 0f;
        drawerAnim += (targetDrawer - drawerAnim) * Math.min(1f, dtSec * 12f);
        leftNavIndicatorPos += (tab - leftNavIndicatorPos) * Math.min(1f, dtSec * 14f);
        dockIndicatorPos += (0f - dockIndicatorPos) * Math.min(1f, dtSec * 14f);

        // 3. Holographic Vertical Aperture Reveal (eliminates floating opaque 3D item icons during open/close!)
        boolean apertureActive = animT < 0.992f;
        int apTop = 0, apBot = height;
        if (apertureActive) {
            int halfH = Math.max(2, Math.round((height / 2f) * animT));
            apTop = height / 2 - halfH;
            apBot = height / 2 + halfH;
            // Subtle dimmed outer atmosphere outside the expanding aperture
            g.fill(0, 0, width, height, scaleAlpha(0x88030811, animT));
            g.enableScissor(0, apTop, width, apBot);
        }

        Node hoveredNode = null;
        try {
            // 4. Full-Screen Translucent Holographic Backdrop
            renderHoloBackdrop(g, now, animT);

            // 5. Scissor-Clipped Central Horizontal Tree Viewport (ZERO bleed-through behind rails/ruler/drawer/dock!)
            int vl = vpLeft(), vt = vpTop(), vr = vpRight(), vb = vpBottom();
            int rulerH = tab == CAT_TECH ? 14 : 0;
            int graphTop = vt + rulerH;
            int clipTop = apertureActive ? Math.max(graphTop, apTop) : graphTop;
            int clipBot = apertureActive ? Math.min(vb, apBot) : vb;
            if (vr > vl + 12 && clipBot > clipTop + 12) {
                g.enableScissor(vl, clipTop, vr, clipBot);
                try {
                    hoveredNode = renderGraphCanvas(g, mx, my, now, dtSec, animT);
                } finally {
                    g.disableScissor();
                }
                if (tab == CAT_TECH) {
                    int rClipTop = apertureActive ? Math.max(vt, apTop) : vt;
                    int rClipBot = apertureActive ? Math.min(vt + rulerH, apBot) : vt + rulerH;
                    if (rClipBot > rClipTop) {
                        g.enableScissor(vl, rClipTop, vr, rClipBot);
                        try {
                            renderStickyPhaseRuler(g, vl, vt, vr);
                        } finally {
                            g.disableScissor();
                        }
                    }
                }
                if (apertureActive) g.enableScissor(0, apTop, width, apBot);
                // Crisp subtle viewport edge frame ticks (left, top & right holographic glass edge lines)
                g.fill(vl, vt, vr, vt + 1, 0x3A3CE6F2);
                g.fill(vl, vt + 1, vl + 1, vb - 4, 0x443CE6F2);
                g.fill(vr - 1, vt + 1, vr, vb - 4, 0x443CE6F2);
            }

            // 6. Floating Foreground HUD Panels elevated at Z=+260 (guaranteed above ALL 3D item icons!)
            g.pose().pushPose();
            g.pose().translate(0, 0, 260);
            try {
                int leftSlide = Math.round(-28 * (1f - animT));
                renderLeftRail(g, leftSlide, mx, my, now, dtSec);

                int topSlide = Math.round(-16 * (1f - animT));
                renderTopBar(g, topSlide, mx, my, dtSec);

                if (drawerAnim > 0.02f && selected() != null) {
                    int drawerSlide = Math.round((drawerW() + 24) * (1f - drawerAnim * animT));
                    renderRightInspector(g, selected(), drawerSlide, mx, my, now, dtSec);
                }

                int dockSlide = Math.round(24 * (1f - animT));
                renderBottomCenterDock(g, dockSlide, mx, my, dtSec);

                if (noticeTicks > 0 && !notice.isBlank()) {
                    renderNoticeToast(g);
                }

                // Custom sleek holographic hover readout (never ugly vanilla purple box!)
                if (hoveredNode != null && !dragging && insideViewport(mx, my) && animT > 0.9f) {
                    renderHoloTooltip(g, hoveredNode, mx, my);
                }
            } finally {
                g.pose().popPose();
            }
        } finally {
            if (apertureActive) g.disableScissor();
        }

        // 7. Dual Cyan/Orange Holographic Aperture Laser Beams along top & bottom edges during open/close!
        if (apertureActive) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 320);
            try {
                float edgeIntensity = Math.min(1f, (1f - animT) * 2.2f);
                int beamCol = withAlpha(AERO_CYAN, Math.round(230 * edgeIntensity));
                int glowCol = withAlpha(AERO_CYAN, Math.round(58 * edgeIntensity));
                int orangeAccent = withAlpha(AERO_ORANGE, Math.round(220 * edgeIntensity));
                g.fill(0, apTop - 1, width, apTop + 1, beamCol);
                g.fill(width / 2 - 64, apTop - 1, width / 2 + 64, apTop + 1, orangeAccent);
                g.fillGradient(0, Math.max(0, apTop - 10), width, apTop, 0x003CE6F2, glowCol);
                g.fill(0, apBot - 1, width, apBot + 1, beamCol);
                g.fill(width / 2 - 64, apBot - 1, width / 2 + 64, apBot + 1, orangeAccent);
                g.fillGradient(0, apBot, width, Math.min(height, apBot + 10), glowCol, 0x003CE6F2);
            } finally {
                g.pose().popPose();
            }
        }
    }

    private void renderHoloBackdrop(GuiGraphics g, long now, float animT) {
        g.fillGradient(0, 0, width, height, 0xC6050D19, 0xE0040913);
        g.fillGradient(0, 0, width, 44, 0x263CE6F2, 0x003CE6F2);
        g.fillGradient(0, height - 48, width, height, 0x00030811, 0x6C030811);

        // Parallax holographic coordinate grid inside central viewport
        float step = 30f * zoom;
        if (step >= 10f) {
            int vl = vpLeft(), vr = vpRight(), vt = vpTop(), vb = vpBottom();
            double ox = (canvasCenterX() - camX * zoom) % step;
            double oy = (canvasCenterY() - camY * zoom) % step;
            while (ox < vl) ox += step;
            while (oy < vt) oy += step;
            for (double gx = ox; gx < vr; gx += step) {
                int ix = (int) gx;
                for (double gy = oy; gy < vb; gy += step) {
                    int iy = (int) gy;
                    g.fill(ix, iy, ix + 1, iy + 1, 0x263CE6F2);
                }
            }
            float major = step * 5f;
            double mx0 = (canvasCenterX() - camX * zoom) % major;
            double my0 = (canvasCenterY() - camY * zoom) % major;
            while (mx0 < vl) mx0 += major;
            while (my0 < vt) my0 += major;
            for (double gx = mx0; gx < vr; gx += major) {
                int ix = (int) gx;
                for (double gy = my0; gy < vb; gy += major) {
                    int iy = (int) gy;
                    g.fill(ix - 3, iy, ix + 4, iy + 1, 0x383CE6F2);
                    g.fill(ix, iy - 3, ix + 1, iy + 4, 0x383CE6F2);
                }
            }
        }

        // Ultra-subtle holographic optical sweep wave
        int scanY = (int) ((now / 28L) % (height + 40)) - 20;
        g.fillGradient(0, scanY - 12, width, scanY, 0x003CE6F2, 0x163CE6F2);
        g.fill(0, scanY, width, scanY + 1, 0x243CE6F2);

        // Four corner holographic projection brackets
        int cCyan = withAlpha(AERO_CYAN, 200);
        int cOrange = withAlpha(AERO_ORANGE, 200);
        int m = 5, len = 14;
        g.fill(m, m, m + len, m + 1, cCyan); g.fill(m, m, m + 1, m + len, cCyan);
        g.fill(width - m - len, m, width - m, m + 1, cOrange); g.fill(width - m - 1, m, width - m, m + len, cOrange);
        g.fill(m, height - m - 1, m + len, height - m, cOrange); g.fill(m, height - m - len, m + 1, height - m, cOrange);
        g.fill(width - m - len, height - m - 1, width - m, height - m, cCyan); g.fill(width - m - 1, height - m - len, width - m, height - m, cCyan);
    }

    // ---- Full-Screen Horizontal Graph Canvas ----

    private Node renderGraphCanvas(GuiGraphics g, int mx, int my, long now, float dtSec, float animT) {
        var list = visible();
        Map<String, Node> byIdMap = new HashMap<>(list.size() * 2);
        for (Node n : list) byIdMap.put(n.id(), n);

        Node hovered = null;
        if (insideViewport(mx, my)) {
            hovered = hitTestNode(screenToWorldX(mx), screenToWorldY(my));
        }
        String focusId = hovered != null ? hovered.id() : selection;
        Set<String> highlightNodes = new HashSet<>();
        Set<String> highlightEdges = new HashSet<>();
        if (focusId != null && byIdMap.containsKey(focusId)) {
            collectAncestors(focusId, byIdMap, highlightNodes, highlightEdges);
            for (Node n : list) {
                if (n.parents().contains(focusId)) {
                    highlightNodes.add(n.id());
                    highlightEdges.add(focusId + "->" + n.id());
                }
            }
        }

        float openScale = 0.95f + 0.05f * animT;
        float effZoom = zoom * openScale;
        int cx = canvasCenterX(), cy = canvasCenterY();

        g.pose().pushPose();
        try {
            g.pose().translate(cx, cy, 0);
            g.pose().scale(effZoom, effZoom, 1f);
            g.pose().translate(-camX, -camY, 0);

            if (tab == CAT_TECH) renderPhaseBands(g);
            else if (tab == CAT_PERSONAL) renderPersonalTrackHeaders(g, list);
            else if (tab == CAT_INFINITE) renderInfiniteHeader(g);

            List<Node[]> normalEdges = new ArrayList<>();
            List<Node[]> brightEdges = new ArrayList<>();
            for (Node child : list) {
                for (String pid : child.parents()) {
                    Node parent = byIdMap.get(pid);
                    if (parent == null) continue;
                    String edgeKey = pid + "->" + child.id();
                    boolean hi = highlightEdges.contains(edgeKey) || child.active();
                    if (hi) brightEdges.add(new Node[]{parent, child});
                    else normalEdges.add(new Node[]{parent, child});
                }
            }
            for (Node[] edge : normalEdges) drawHorizontalEdge(g, edge[0], edge[1], false, now);
            for (Node[] edge : brightEdges) drawHorizontalEdge(g, edge[0], edge[1], true, now);

            for (Node n : list) {
                boolean isOver = n == hovered;
                boolean isSel = n.id().equals(selection);
                boolean isRelated = highlightNodes.contains(n.id());
                float hAnim = animateValue(hoverAnim, n.id(), isOver || isSel, dtSec);
                if (tab == CAT_INFINITE) renderInfiniteNode(g, n, hAnim, isSel, now);
                else if (tab == CAT_PERSONAL) renderPersonalNode(g, n, hAnim, isSel, now);
                else renderTechNode(g, n, hAnim, isSel, isRelated, now);
            }
        } finally {
            g.pose().popPose();
        }
        return hovered;
    }

    private static void collectAncestors(String id, Map<String, Node> map, Set<String> nodes, Set<String> edges) {
        if (!nodes.add(id)) return;
        Node n = map.get(id);
        if (n == null) return;
        for (String p : n.parents()) {
            if (map.containsKey(p)) {
                edges.add(p + "->" + id);
                collectAncestors(p, map, nodes, edges);
            }
        }
    }

    private void renderPhaseBands(GuiGraphics g) {
        int topY = -80;
        int botY = 32 + 4 * TreeLayout.TECH_ROW_STEP + TreeLayout.TECH_H + 80;
        for (int p = 0; p < PHASE_START_COL.length; p++) {
            int x0 = layout.worldX(CAT_TECH, PHASE_START_COL[p]) - 18;
            int x1 = layout.worldX(CAT_TECH, PHASE_END_COL[p]) + TreeLayout.TECH_W + 18;
            int accent = PHASE_ACCENT[p];
            int bandTint = withAlpha(accent, (p & 1) == 0 ? 11 : 6);
            g.fill(x0, topY, x1, botY, bandTint);
            g.fill(x0, topY, x0 + 1, botY, withAlpha(accent, 42));
        }
    }

    /** Sticky horizontal phase timeline ruler pinned cleanly along the top edge of the viewport! */
    private void renderStickyPhaseRuler(GuiGraphics g, int vl, int vt, int vr) {
        int barH = 14;
        g.fill(vl, vt, vr, vt + barH, 0xB8071220);
        for (int p = 0; p < PHASE_START_COL.length; p++) {
            int wx0 = layout.worldX(CAT_TECH, PHASE_START_COL[p]) - 18;
            int wx1 = layout.worldX(CAT_TECH, PHASE_END_COL[p]) + TreeLayout.TECH_W + 18;
            int sx0 = (int) Math.round(worldToScreenX(wx0));
            int sx1 = (int) Math.round(worldToScreenX(wx1));
            if (sx1 <= vl || sx0 >= vr) continue;
            int accent = PHASE_ACCENT[p];
            int cl0 = Math.max(vl, sx0), cl1 = Math.min(vr, sx1);
            g.fill(cl0, vt, cl1, vt + 1, withAlpha(accent, 185));
            g.fill(cl0, vt + barH - 1, cl1, vt + barH, withAlpha(accent, 60));
            if (sx0 >= vl) g.fill(sx0, vt, sx0 + 1, vt + barH, withAlpha(accent, 140));
            int labelX = Math.max(vl + 6, sx0 + 6);
            int avail = cl1 - labelX - 4;
            if (avail > 28) {
                g.fill(labelX - 3, vt + 3, labelX - 1, vt + barH - 3, accent);
                fit(g, Component.translatable("text.sencly.tech.phase." + p), labelX + 1, vt + 3, avail, withAlpha(accent, 235));
            }
        }
    }

    private void renderPersonalTrackHeaders(GuiGraphics g, List<Node> list) {
        for (Node n : list) {
            if (n.col() != 0) continue;
            int y = layout.worldY(CAT_PERSONAL, n.row());
            int x = 10;
            int w = 94, h = TreeLayout.PERK_H;
            long count = list.stream().filter(m -> m.row() == n.row() && m.done()).count();
            int accent = count == 6 ? AERO_CYAN : AERO_ORANGE;
            drawHoloPlate(g, x, y, w, h, 0xD80D1B2D, 0xD808121E, withAlpha(accent, 175), accent);
            g.renderItem(iconStack(n.icon()), x + 6, y + (h - 16) / 2);
            String name = tr("perk." + n.title(), 0).getString().replaceAll("\\s*0\\s*$", "").trim();
            fit(g, Component.literal(name), x + 26, y + 9, w - 30, ICE);
            fit(g, Component.literal(count + " / 6 阶"), x + 26, y + 23, w - 30, accent);
        }
    }

    private void renderInfiniteHeader(GuiGraphics g) {
        Node gate = byId(plan.sencly.research.InfiniteTech.GATE);
        boolean unlocked = gate != null && gate.done();
        int x0 = 20, y0 = 10, totalW = TreeLayout.INF_COL_STEP + TreeLayout.INF_W;
        g.fill(x0, y0 + 13, x0 + totalW, y0 + 14, withAlpha(unlocked ? AERO_CYAN : AMBER, 130));
        g.fill(x0, y0 + 2, x0 + 3, y0 + 11, unlocked ? AERO_CYAN : AMBER);
        fit(g, unlocked ? tr("tech.hint_infinite") : Component.translatable("infinite.sencly.banner"),
            x0 + 8, y0 + 2, totalW - 10, unlocked ? AERO_CYAN : AMBER);
    }

    /** Orthogonal holographic conduit connecting parent right-port → child left-port with animated pulse packets. */
    private void drawHorizontalEdge(GuiGraphics g, Node parent, Node child, boolean highlighted, long now) {
        int cw = layout.cardWidth(tab), ch = layout.cardHeight(tab);
        int x1 = layout.worldX(tab, parent.col()) + cw;
        int y1 = layout.worldY(tab, parent.row()) + ch / 2;
        int x2 = layout.worldX(tab, child.col());
        int y2 = layout.worldY(tab, child.row()) + ch / 2;

        boolean longSpan = tab == CAT_TECH && (child.col() - parent.col() > 1);
        boolean done = parent.done() && child.done();
        boolean activeFlow = child.active() || (parent.done() && child.ready());

        int color;
        if (child.active()) {
            color = AERO_ORANGE;
        } else if (highlighted) {
            color = parent.done() ? AERO_CYAN : AERO_ORANGE;
        } else if (longSpan) {
            color = done ? 0x4E3CE6F2 : 0x34506C84;
        } else if (done) {
            color = 0xCC3CE6F2;
        } else if (activeFlow) {
            color = 0xCCF28524;
        } else {
            color = 0x8836536C;
        }

        int thick = highlighted || child.active() ? 2 : 1;

        if (!longSpan) {
            int midX = (x1 + x2) / 2;
            drawSeg(g, x1, y1, midX, y1, color, thick);
            if (y1 != y2) drawSeg(g, midX, y1, midX, y2, color, thick);
            drawSeg(g, midX, y2, x2, y2, color, thick);
            if (highlighted || activeFlow || done) {
                float speed = child.active() ? 1100f : 2200f;
                float phase = ((now + (parent.id().hashCode() & 0x3FF) * 3L) % (long) speed) / speed;
                drawPulseOn3Seg(g, x1, y1, midX, y2, x2, phase, child.active() ? AERO_ORANGE : AERO_CYAN);
            }
        } else {
            int busY = (parent.row() <= 1 && child.row() <= 1) ? 20
                : 32 + 4 * TreeLayout.TECH_ROW_STEP + TreeLayout.TECH_H + 10 + (parent.row() % 3) * 4;
            int stubOut = x1 + 12;
            int stubIn = x2 - 12;
            drawSeg(g, x1, y1, stubOut, y1, color, thick);
            drawSeg(g, stubOut, y1, stubOut, busY, color, thick);
            drawSeg(g, stubOut, busY, stubIn, busY, color, thick);
            drawSeg(g, stubIn, busY, stubIn, y2, color, thick);
            drawSeg(g, stubIn, y2, x2, y2, color, thick);
            if (highlighted || child.active()) {
                float phase = (now % 1600L) / 1600f;
                int px = (int) (stubOut + (stubIn - stubOut) * phase);
                g.fill(px - 3, busY - 1, px + 4, busY + 2, withAlpha(ICE, 220));
            }
        }
        int portCol = withAlpha(color, highlighted || child.active() ? 255 : 190);
        g.fill(x1 - 1, y1 - 1, x1 + 2, y1 + 2, portCol);
        g.fill(x2 - 2, y2 - 1, x2 + 1, y2 + 2, portCol);
    }

    private static void drawSeg(GuiGraphics g, int x1, int y1, int x2, int y2, int color, int thick) {
        int l = Math.min(x1, x2), t = Math.min(y1, y2), r = Math.max(x1, x2) + thick, b = Math.max(y1, y2) + thick;
        g.fill(l, t, r, b, color);
    }

    private static void drawPulseOn3Seg(GuiGraphics g, int x1, int y1, int midX, int y2, int x2, float t, int color) {
        float l1 = Math.abs(midX - x1), l2 = Math.abs(y2 - y1), l3 = Math.abs(x2 - midX);
        float total = Math.max(1f, l1 + l2 + l3);
        float d = t * total;
        int px, py;
        if (d <= l1) {
            px = (int) (x1 + Math.signum(midX - x1) * d);
            py = y1;
        } else if (d <= l1 + l2) {
            px = midX;
            py = (int) (y1 + Math.signum(y2 - y1) * (d - l1));
        } else {
            px = (int) (midX + Math.signum(x2 - midX) * (d - l1 - l2));
            py = y2;
        }
        g.fill(px - 2, py - 2, px + 3, py + 3, withAlpha(color, 130));
        g.fill(px - 1, py - 1, px + 2, py + 2, ICE);
    }

    // ---- Tech / Personal / Infinite Node Cards ----

    private void renderTechNode(GuiGraphics g, Node n, float hover, boolean selected, boolean related, long now) {
        int x = layout.worldX(CAT_TECH, n.col());
        int y = layout.worldY(CAT_TECH, n.row());
        int w = TreeLayout.TECH_W, h = TreeLayout.TECH_H;

        float pulseWave = 0.5f + 0.5f * (float) Math.sin(now / 260.0);
        int tierCol = nodeTierColor(n);

        if (n.active()) {
            int auraA = Math.round(75 + 65 * pulseWave);
            g.renderOutline(x - 2, y - 2, w + 4, h + 4, withAlpha(AERO_ORANGE, auraA));
            g.renderOutline(x - 1, y - 1, w + 2, h + 2, withAlpha(AERO_CYAN, auraA + 30));
        } else if (selected || hover > 0.05f) {
            int glowCol = n.done() ? AERO_CYAN : n.ready() ? AERO_ORANGE : BLUE;
            g.renderOutline(x - 1, y - 1, w + 2, h + 2, withAlpha(glowCol, Math.round((selected ? 180 : 120) * Math.max(hover, selected ? 1f : 0f))));
        }

        int fillTop, fillBot, border;
        if (n.active()) {
            fillTop = 0xEC1E2837; fillBot = 0xEC111A28;
            border = lerpColor(AERO_ORANGE, AERO_CYAN, pulseWave * 0.45f);
        } else if (n.done()) {
            fillTop = lerpColor(0xDC0F2538, 0xEE183750, hover);
            fillBot = lerpColor(0xDC091725, 0xEE0F2538, hover);
            border = lerpColor(withAlpha(AERO_CYAN, 200), ICE, hover * 0.5f);
        } else if (n.queued()) {
            fillTop = lerpColor(0xE01B2332, 0xEE263245, hover);
            fillBot = 0xE0101824;
            border = lerpColor(AMBER, ICE, hover * 0.45f);
        } else if (n.ready()) {
            fillTop = lerpColor(0xDC142234, 0xEE1F344C, hover);
            fillBot = 0xDC0B1624;
            border = lerpColor(withAlpha(AERO_ORANGE, 205), ICE, hover * 0.5f);
        } else {
            fillTop = lerpColor(0xBC0B131F, 0xD8122032, hover);
            fillBot = 0xBC080E18;
            border = lerpColor(related ? 0xFF476985 : HOLO_BORDER, BLUE, hover * 0.55f);
        }

        int corner = n.active() ? AERO_ORANGE : (selected || n.done() ? AERO_CYAN : (n.ready() ? AERO_ORANGE : 0));
        drawHoloPlate(g, x, y, w, h, fillTop, fillBot, border, corner);

        // Subtle glass top bevel reflection
        g.fill(x + 3, y + 1, x + w - 8, y + 2, withAlpha(ICE, n.done() || n.active() ? 26 : 14));
        // Left matrix-tier color indicator rail
        g.fill(x + 2, y + 4, x + 4, y + h - 4, n.done() || n.ready() || n.queued() ? tierCol : withAlpha(tierCol, 95));

        if (hover > 0.1f) {
            int sx = x + 4 + (int) ((now / 16L) % (w + 26)) - 18;
            int a = Math.max(x + 2, sx), b = Math.min(x + w - 2, sx + 18);
            if (a < b) g.fill(a, y + 1, b, y + h - 1, withAlpha(ICE, Math.round(24 * hover)));
        }

        // Holographic Icon Pedestal with chamfered highlight ticks
        int ix = x + 8, iy = y + (h - 22) / 2;
        g.fill(ix, iy, ix + 22, iy + 22, 0xE2060E19);
        int pedCol = withAlpha(n.active() ? AERO_ORANGE : n.done() ? AERO_CYAN : tierCol, n.done() || n.ready() || n.queued() ? 190 : 90);
        g.renderOutline(ix, iy, 22, 22, pedCol);
        g.fill(ix, iy, ix + 4, iy + 1, ICE);
        g.fill(ix, iy, ix + 1, iy + 4, ICE);
        g.renderItem(iconStack(n.icon()), ix + 3, iy + 3);

        // Crisp Tech Name
        int tx = x + 34, tw = w - 38;
        int nameCol = (n.done() || n.ready() || n.queued() || selected || hover > 0.2f) ? ICE : 0xFF8CA6BC;
        fit(g, Component.literal(n.localTitle()), tx, y + 7, tw - 18, nameCol);

        // Top-right micro status glyph
        if (n.done()) {
            g.drawString(font, "✓", x + w - 12, y + 6, AERO_CYAN, false);
        } else if (n.active()) {
            String pct = (n.progressPermille() / 10) + "%";
            g.drawString(font, pct, x + w - font.width(pct) - 5, y + 6, AERO_ORANGE, false);
        } else if (n.queued()) {
            String q = "#" + (n.queueSlot() + 1);
            g.drawString(font, q, x + w - font.width(q) - 5, y + 6, AMBER, false);
        } else if (n.ready()) {
            g.drawString(font, "◆", x + w - 11, y + 6, withAlpha(AERO_ORANGE, Math.round(160 + 95 * pulseWave)), false);
        }

        // Second row: Live progress bar + per-color remaining pips (NEVER summed total!)
        if (n.active() || n.hasPartialProgress()) {
            int[] remaining = n.remaining();
            int colors = 0;
            for (int amount : remaining) if (amount > 0) colors++;
            boolean twoLines = colors >= 4;
            int barX = tx, barY = y + (twoLines ? 17 : 21), barW = tw - 4;
            g.fill(barX, barY, barX + barW, barY + 4, 0xCC060E18);
            int fillW = Math.max(2, barW * n.progressPermille() / 1000);
            int barCol = n.active() ? (view.waitingMatrixMask() != 0 ? AMBER : AERO_ORANGE) : AERO_CYAN;
            g.fill(barX, barY, barX + fillW, barY + 4, barCol);
            if (n.active() && view.waitingMatrixMask() == 0) {
                int sh = barX + (int) ((now / 18L) % Math.max(1, barW));
                if (sh < barX + fillW) g.fill(sh, barY, Math.min(barX + fillW, sh + 7), barY + 4, 0x99FFFFFF);
            }
            // Show exact remaining count PER matrix color (never lumped together!)
            drawPerColorPips(g, remaining, tx, y + (twoLines ? 21 : 29), tw, false,
                n.active() ? 0xFFEAF6FF : FAINT, twoLines);
        } else {
            int colors = 0;
            for (int v : n.req()) if (v > 0) colors++;
            drawPerColorPips(g, n.req(), tx, colors >= 4 ? y + 20 : y + 25, tw, n.done(), n.done() ? FAINT : 0xFFD0E6F8, colors >= 4);
        }
    }

    private void renderPersonalNode(GuiGraphics g, Node n, float hover, boolean selected, long now) {
        int x = layout.worldX(CAT_PERSONAL, n.col());
        int y = layout.worldY(CAT_PERSONAL, n.row());
        int w = TreeLayout.PERK_W, h = TreeLayout.PERK_H;
        int tierCol = nodeTierColor(n);
        int border = n.active() ? AERO_ORANGE : n.done() ? AERO_CYAN : n.ready() ? AERO_ORANGE : HOLO_BORDER;
        drawHoloPlate(g, x, y, w, h,
            lerpColor(n.done() ? 0xDC102638 : HOLO_GLASS, HOLO_GLASS_HI, hover),
            0xD208121E, lerpColor(border, ICE, hover * 0.5f), selected || n.active() ? border : 0);
        g.fill(x + 2, y + 4, x + 4, y + h - 4, tierCol);
        String roman = n.col() < ROMANS.length ? ROMANS[n.col()] : Integer.toString(n.col() + 1);
        fit(g, Component.literal("第 " + roman + " 阶"), x + 9, y + 6, w - 26, n.done() || n.ready() ? ICE : FAINT);
        if (n.done()) g.drawString(font, "✓", x + w - 12, y + 6, AERO_CYAN, false);
        else if (n.active()) g.drawString(font, (n.progressPermille() / 10) + "%", x + w - 26, y + 6, AERO_ORANGE, false);
        else if (n.queued()) g.drawString(font, "#" + (n.queueSlot() + 1), x + w - 18, y + 6, AMBER, false);

        fit(g, Component.literal(n.localDetail()), x + 9, y + 18, w - 13, n.done() ? AERO_CYAN : 0xFFC5DCF0);
        if (n.active() || n.hasPartialProgress()) {
            int barW = w - 16;
            g.fill(x + 9, y + h - 8, x + 9 + barW, y + h - 4, 0xCC060E18);
            g.fill(x + 9, y + h - 8, x + 9 + Math.max(2, barW * n.progressPermille() / 1000), y + h - 4, AERO_ORANGE);
        } else if (!n.done()) {
            int[] req = n.req();
            for (int i = 0; i < 6; i++) if (req[i] > 0) {
                drawMatrixPip(g, x + 9, y + h - 10, MATRIX_COLORS[i], false);
                g.drawString(font, "×" + req[i], x + 17, y + h - 10, FAINT, false);
                break;
            }
        }
    }

    private void renderInfiniteNode(GuiGraphics g, Node n, float hover, boolean selected, long now) {
        int x = layout.worldX(CAT_INFINITE, n.col());
        int y = layout.worldY(CAT_INFINITE, n.row());
        int w = TreeLayout.INF_W, h = TreeLayout.INF_H;
        int border = n.active() ? AERO_ORANGE : n.ready() ? AERO_CYAN : HOLO_BORDER;
        drawHoloPlate(g, x, y, w, h,
            lerpColor(HOLO_GLASS, HOLO_GLASS_HI, hover), 0xD807111D,
            lerpColor(border, ICE, hover * 0.55f), selected || n.active() ? AERO_ORANGE : AERO_CYAN);
        g.fill(x + 2, y + 6, x + 5, y + h - 6, n.active() ? AERO_ORANGE : AERO_CYAN);
        int ix = x + 11, iy = y + 11;
        g.fill(ix, iy, ix + 24, iy + 24, 0xE2060E19);
        g.renderOutline(ix, iy, 24, 24, AERO_CYAN);
        g.renderItem(iconStack(n.icon()), ix + 4, iy + 4);
        fit(g, Component.literal(n.localTitle()), x + 40, y + 11, w - 46, ICE);
        fit(g, Component.literal(n.done() ? "已达最高等级" : "下级消耗：宇宙矩阵 ×" + n.deepSpace()), x + 40, y + 24, w - 46, MATRIX_COLORS[5]);
        paragraph(g, n.localDetail(), x + 11, y + 40, w - 20, 26, 0xFFC0D8EE);
        int barW = w - 22;
        g.fill(x + 11, y + h - 11, x + 11 + barW, y + h - 6, 0xCC060E18);
        if (n.active() || n.hasPartialProgress()) {
            g.fill(x + 11, y + h - 11, x + 11 + Math.max(2, barW * n.progressPermille() / 1000), y + h - 6, AERO_ORANGE);
        }
    }

    // ---- Left Floating Holographic Rail (Subtitles on the Left — Clean Frosted Backdrop!) ----

    private void renderLeftRail(GuiGraphics g, int slideX, int mx, int my, long now, float dtSec) {
        int railX = 8 + slideX;
        int railW = leftRailW() + 6;
        int railY = 8;
        int railH = height - 48;
        boolean compact = height < 280;

        // Clean frosted dark-glass sidebar plate — ZERO bleed-through from graph canvas!
        drawHoloPlate(g, railX, railY, railW, railH, 0xE0081322, 0xE8050D18, withAlpha(AERO_CYAN, 110), AERO_CYAN);
        g.fill(railX + 2, railY + 1, railX + 36, railY + 3, AERO_ORANGE);
        g.fill(railX + 38, railY + 1, railX + railW - 2, railY + 2, withAlpha(AERO_CYAN, 180));

        int x = railX + 6;
        int w = railW - 12;
        int y = railY + 7;

        // Brand title + unlocked counter
        g.fill(x, y + 1, x + 3, y + 20, AERO_ORANGE);
        g.fill(x + 4, y + 1, x + 5, y + 20, AERO_CYAN);
        fit(g, Component.translatable("text.sencly.tech.holo_title"), x + 9, y + 1, w - 10, ICE);
        long doneTech = view.nodes().stream().filter(n -> n.category() == CAT_TECH && n.done()).count();
        long totalTech = view.nodes().stream().filter(n -> n.category() == CAT_TECH).count();
        fit(g, Component.literal("已解锁 " + doneTech + " / " + totalTech), x + 9, y + 12, w - 10, AERO_CYAN);

        // Subtitle Group 1: Research Views (左侧小标题导航)
        int navY = y + (compact ? 25 : 29);
        g.fill(x, navY - 4, x + w, navY - 3, withAlpha(AERO_CYAN, 70));
        int navH = compact ? 18 : 22;
        int navGap = compact ? 3 : 4;
        int slideBarY = navY + Math.round(leftNavIndicatorPos * (navH + navGap));
        g.fill(x, slideBarY + 3, x + 3, slideBarY + navH - 3, AERO_ORANGE);

        for (int i = 0; i < NAV_TABS.length; i++) {
            int by = navY + i * (navH + navGap);
            boolean active = tab == i;
            boolean over = inside(mx, my, x + 4, by, w - 4, navH);
            String hitId = "nav:" + i;
            float glow = animateValue(btnAnim, hitId, over || active, dtSec);
            uiHits.add(new HitRect(hitId, x + 4, by, w - 4, navH));
            int fill = lerpColor(0xA80B1829, active ? 0xE6152F49 : 0xD413263B, glow);
            int border = lerpColor(withAlpha(HOLO_BORDER, 150), active ? AERO_CYAN : BLUE, glow);
            drawHoloPlate(g, x + 5, by, w - 5, navH, fill, 0xB407111E, border, active ? AERO_CYAN : 0);
            fit(g, Component.literal("0" + (i + 1) + "  " + Component.translatable(NAV_TABS[i]).getString()),
                x + 11, by + (navH - font.lineHeight) / 2, w - 15, active ? ICE : lerpColor(FAINT, ICE, glow));
        }

        // Subtitle Group 2: Phase Quick-Jump Index (in Tech Tree tab when tall enough)
        int curY = navY + NAV_TABS.length * (navH + navGap) + (compact ? 6 : 10);
        int cardH = compact ? 38 : 44;
        int cardY = railY + railH - cardH - 6;

        if (tab == CAT_TECH && cardY - curY >= 104) {
            g.fill(x, curY - 4, x + w, curY - 3, withAlpha(AERO_STEEL, 120));
            fit(g, Component.literal("阶段索引"), x + 3, curY, w - 6, FAINT);
            curY += 12;
            int activePhase = activePhaseIndex();
            int phH = 15;
            for (int p = 0; p < PHASE_START_COL.length; p++) {
                int py = curY + p * (phH + 3);
                if (py + phH > cardY - 6) break;
                boolean cur = p == activePhase;
                boolean over = inside(mx, my, x, py, w, phH);
                String hitId = "phase:" + p;
                float glow = animateValue(btnAnim, hitId, over || cur, dtSec);
                uiHits.add(new HitRect(hitId, x, py, w, phH));
                int accent = PHASE_ACCENT[p];
                if (glow > 0.05f) g.fill(x, py, x + w, py + phH, withAlpha(accent, Math.round(30 * glow)));
                g.fill(x + 2, py + 2, x + 4, py + phH - 2, withAlpha(accent, cur ? 255 : Math.round(110 + 145 * glow)));
                fit(g, Component.translatable("text.sencly.tech.phase." + p),
                    x + 8, py + 3, w - 10, cur ? ICE : lerpColor(FAINT, ICE, glow));
            }
        }

        // Compact Active Research Mini-Card (always cleanly spaced at bottom of Left Rail!)
        Node active = activeResearchNode();
        if (cardY >= curY + 4) {
            if (active != null) {
                boolean over = inside(mx, my, x, cardY, w, cardH);
                float glow = animateValue(btnAnim, "active:jump", over, dtSec);
                uiHits.add(new HitRect("active:jump", x, cardY, w, cardH));
                drawHoloPlate(g, x, cardY, w, cardH,
                    lerpColor(0xDE101F32, 0xF01A314C, glow), 0xDE08121E,
                    lerpColor(AERO_ORANGE, AERO_CYAN, glow * 0.5f), AERO_ORANGE);
                float blink = 0.5f + 0.5f * (float) Math.sin(now / 260.0);
                boolean runningClean = view.activeLabs() > 0 && view.waitingMatrixMask() == 0 && view.activeEtaSeconds() >= 0;
                int dotCol = runningClean ? AERO_CYAN : AERO_ORANGE;
                g.fill(x + 5, cardY + 6, x + 8, cardY + 9, withAlpha(dotCol, Math.round(140 + 115 * blink)));
                String statusStr = runningClean
                    ? "研究中 · " + formatDuration(view.activeEtaSeconds())
                    : waitReason();
                fit(g, Component.literal(statusStr), x + 12, cardY + 4, w - 16, dotCol);
                String pctStr = (active.progressPermille() / 10) + "%";
                int pw = font.width(pctStr);
                fit(g, Component.literal(active.localTitle()), x + 5, cardY + 15, w - pw - 13, ICE);
                g.drawString(font, pctStr, x + w - pw - 5, cardY + 15, AERO_ORANGE, false);
                int barW = w - 10;
                int barY = cardY + (compact ? 26 : 26);
                g.fill(x + 5, barY, x + 5 + barW, barY + 4, 0xCC060E18);
                g.fill(x + 5, barY, x + 5 + Math.max(2, barW * active.progressPermille() / 1000), barY + 4, runningClean ? AERO_ORANGE : AMBER);
                if (!compact) {
                    drawPerColorPips(g, active.remaining(), x + 5, cardY + 32, w - 10, false, 0xFFCDE2F5);
                }
            } else {
                drawHoloPlate(g, x, cardY + 6, w, cardH - 6, 0xB8091422, 0xB8060E18, withAlpha(HOLO_BORDER, 150), 0);
                fit(g, Component.literal("暂无进行中研究"), x + 6, cardY + 12, w - 12, FAINT);
                fit(g, Component.literal("点击节点排程"), x + 6, cardY + 23, w - 12, withAlpha(AERO_CYAN, 190));
            }
        }
    }

    // ---- Top-Right Minimal Controls & Subtle Queue Pill ----

    private void renderTopBar(GuiGraphics g, int slideY, int mx, int my, float dtSec) {
        int y = 8 + slideY;
        int closeW = 20, zoomW = 38, recW = 42, gap = 4;
        int closeX = width - 10 - closeW;
        int zoomX = closeX - gap - zoomW;
        int recX = zoomX - gap - recW;

        long qCount = queuedCount();
        if (qCount > 0 && width >= 480) {
            String qTxt = "队列 " + qCount + "/" + view.queueMax();
            int qW = font.width(qTxt) + 14;
            int qX = recX - gap - qW;
            drawHoloPlate(g, qX, y, qW, 18, 0xCC0D1D2E, 0xCC08121E, withAlpha(AERO_ORANGE, 165), 0);
            g.fill(qX + 2, y + 4, qX + 4, y + 14, AERO_ORANGE);
            center(g, Component.literal(qTxt), qX + 5, y + 5, qW - 7, AMBER);
        }

        // Subtle drag whisper hint at top-center of viewport until user drags once
        if (!userHasDragged && width >= 540 && tab == CAT_TECH) {
            String hint = "按住拖动浏览横向科技树 · 滚轮缩放";
            int hw = font.width(hint) + 18;
            int hx = canvasCenterX() - hw / 2;
            if (hx > vpLeft() + 8 && hx + hw < recX - 58) {
                g.fill(hx, y + 2, hx + hw, y + 16, 0x8807111E);
                g.renderOutline(hx, y + 2, hw, 14, 0x443CE6F2);
                center(g, Component.literal(hint), hx + 4, y + 5, hw - 8, 0xFF8FB4CF);
            }
        }

        drawAnimatedButton(g, "util:recenter", recX, y, recW, 18,
            Component.literal("⌖ " + tr("tech.recenter").getString()), AERO_CYAN, true, false, mx, my, dtSec);
        drawAnimatedButton(g, "util:zoom_reset", zoomX, y, zoomW, 18,
            Component.literal(Math.round(zoom * 100) + "%"), BLUE, true, false, mx, my, dtSec);
        drawAnimatedButton(g, "util:close", closeX, y, closeW, 18,
            Component.literal("✕"), ROSE, true, false, mx, my, dtSec);
    }

    // ---- Bottom-Center 3-Option Floating Holographic Dock (屏幕中心下方!) ----

    private void renderBottomCenterDock(GuiGraphics g, int slideY, int mx, int my, float dtSec) {
        int tabW = width < 460 ? 72 : 82;
        int gap = 4, pad = 5;
        int dockW = tabW * 3 + gap * 2 + pad * 2;
        int dockH = 26;
        int dx = (width - dockW) / 2;
        int dy = height - dockH - 8 + slideY;

        g.fill(dx - 2, dy - 1, dx + dockW + 2, dy + dockH + 1, 0x383CE6F2);
        drawHoloPlate(g, dx, dy, dockW, dockH, 0xEE0C1828, 0xF407101C, withAlpha(AERO_CYAN, 185), AERO_ORANGE);

        int pillX = dx + pad + Math.round(dockIndicatorPos * (tabW + gap));
        g.fillGradient(pillX, dy + 3, pillX + tabW, dy + dockH - 3, 0xE0183A57, 0xE00E253B);
        g.fill(pillX + 4, dy + 3, pillX + tabW - 4, dy + 4, AERO_ORANGE);
        g.fill(pillX + 4, dy + dockH - 4, pillX + tabW - 4, dy + dockH - 3, AERO_CYAN);

        for (int i = 0; i < CONSOLE_TABS.length; i++) {
            int tx = dx + pad + i * (tabW + gap);
            boolean active = i == 0;
            boolean over = inside(mx, my, tx, dy + 2, tabW, dockH - 4);
            String hitId = "dock:" + i;
            float glow = animateValue(btnAnim, hitId, over || active, dtSec);
            uiHits.add(new HitRect(hitId, tx, dy + 2, tabW, dockH - 4));
            if (!active && glow > 0.05f) {
                g.fill(tx, dy + 3, tx + tabW, dy + dockH - 3, withAlpha(AERO_CYAN, Math.round(38 * glow)));
                int half = Math.round((tabW - 10) * 0.5f * glow);
                int mid = tx + tabW / 2;
                g.fill(mid - half, dy + dockH - 4, mid + half, dy + dockH - 3, AERO_CYAN);
            }
            int dip = (hitId.equals(pressedHitId) && Util.getMillis() < pressedUntilMs) ? 1 : 0;
            int ink = active ? ICE : lerpColor(FAINT, ICE, glow);
            Component label = Component.translatable(CONSOLE_TABS[i]);
            int textW = font.width(label);
            int contentW = 11 + textW;
            int startX = tx + Math.max(4, (tabW - contentW) / 2);
            drawDockGlyph(g, i, startX, dy + (dockH - 7) / 2 + dip, active ? AERO_CYAN : ink);
            fit(g, label, startX + 11, dy + (dockH - font.lineHeight) / 2 + dip, tabW - 16, ink);
        }
    }

    // ---- Right Floating Holographic Inspector Drawer (Adaptive for Scale 2 & Scale 3!) ----

    private void renderRightInspector(GuiGraphics g, Node n, int slideX, int mx, int my, long now, float dtSec) {
        int w = drawerW();
        int x = width - w - 8 + slideX;
        int y = 32;
        int h = height - 74;
        int[] req = n.req();
        int rows = 0;
        for (int amount : req) if (amount > 0) rows++;
        boolean compact = h < 210 || h < 188 + rows * 18;
        int footerTop = y + h - (compact ? 27 : 31);
        int tierCol = nodeTierColor(n);

        // Rich frosted backdrop — zero visual bleed from behind!
        drawHoloPlate(g, x, y, w, h, 0xEE0C192A, 0xF407111D, withAlpha(n.active() ? AERO_ORANGE : AERO_CYAN, 190), AERO_CYAN);
        g.fill(x + 2, y + 1, x + 52, y + 3, AERO_ORANGE);
        g.fill(x + 54, y + 1, x + w - 2, y + 2, AERO_CYAN);

        int pad = compact ? 7 : 9;
        int cy = y + pad;

        // Header: Icon + Name + Status + Close X
        int iconBox = compact ? 20 : 24;
        g.fill(x + pad, cy, x + pad + iconBox, cy + iconBox, 0xE8060E18);
        g.renderOutline(x + pad, cy, iconBox, iconBox, tierCol);
        g.pose().pushPose();
        if (compact) {
            g.pose().translate(x + pad + 2, cy + 2, 0);
            g.pose().scale(1f, 1f, 1f);
            g.renderItem(iconStack(n.icon()), 0, 0);
        } else {
            g.renderItem(iconStack(n.icon()), x + pad + 4, cy + 4);
        }
        g.pose().popPose();

        fit(g, Component.literal(n.localTitle()), x + pad + iconBox + 6, cy + 1, w - pad * 2 - iconBox - 20, ICE);

        String badgeText;
        int badgeCol;
        if (n.done()) { badgeText = "✓ 已解锁"; badgeCol = AERO_CYAN; }
        else if (n.active()) { badgeText = activeBadge(n); badgeCol = AERO_ORANGE; }
        else if (n.queued()) { badgeText = "● 研究队列 #" + (n.queueSlot() + 1); badgeCol = AMBER; }
        else if (n.ready()) { badgeText = "◆ 可设为研究目标"; badgeCol = AERO_CYAN; }
        else { badgeText = "○ 前置条件未满足"; badgeCol = FAINT; }
        fit(g, Component.literal(badgeText), x + pad + iconBox + 6, cy + (compact ? 11 : 13), w - pad * 2 - iconBox - 8, badgeCol);

        boolean overX = inside(mx, my, x + w - 18, cy - 2, 14, 14);
        uiHits.add(new HitRect("drawer:close", x + w - 18, cy - 2, 14, 14));
        center(g, Component.literal("×"), x + w - 18, cy, 14, overX ? ROSE : FAINT);

        cy += iconBox + (compact ? 4 : 6);
        g.fill(x + pad, cy, x + w - pad, cy + 1, withAlpha(HOLO_BORDER, 170));
        cy += compact ? 4 : 6;

        // Reserve every color, the live status and the action button before wrapping flavor text.
        int titleH = compact ? 10 : 12;
        int gap = compact ? 4 : 7;
        int rowStep = compact ? Math.clamp((footerTop - cy - titleH - 6 - gap - (n.done() ? 0 : 11))
            / Math.max(1, rows), 12, 15) : 18;
        int boxH = Math.max(22, 6 + rows * rowStep);
        int statusH = n.done() ? 0 : compact ? 25 : 45;
        int descMaxH = Math.min(compact ? 22 : 34, footerTop - cy - titleH - boxH - 2 * gap - statusH);
        if (descMaxH >= 11) {
            cy += paragraph(g, n.localDetail(), x + pad, cy, w - pad * 2, descMaxH, 0xFFC8DEF2) + gap;
        }

        // Section: Required Matrices & Remaining Progress
        g.fill(x + pad, cy, x + pad + 2, cy + 8, AERO_ORANGE);
        fit(g, tr("tech.remaining_title"), x + pad + 6, cy, w - pad * 2 - 6, FAINT);
        cy += titleH;

        int[] paid = n.paid();
        g.fill(x + pad, cy, x + w - pad, cy + boxH, 0xCC060F1A);
        g.renderOutline(x + pad, cy, w - pad * 2, boxH, withAlpha(HOLO_BORDER, 170));

        int ry = cy + 4;
        for (int i = 0; i < 6; i++) {
            if (req[i] <= 0) continue;
            int doneAmt = n.done() ? req[i] : Math.min(paid[i], req[i]);
            int remAmt = Math.max(0, req[i] - doneAmt);
            g.pose().pushPose();
            g.pose().translate(x + pad + 4, ry, 0);
            g.pose().scale(compact ? 0.68f : 0.75f, compact ? 0.68f : 0.75f, 1f);
            g.renderItem(iconStack(MATRIX_ITEMS[i]), 0, 0);
            g.pose().popPose();

            String matName = tr("tech.currency." + i).getString();
            boolean missingNow = n.active() && view.poweredLabs() > 0 && remAmt > 0 && (view.waitingMatrixMask() & (1 << i)) != 0;
            fit(g, Component.literal((missingNow ? "▲ " : "") + matName), x + pad + 17, ry + 1, 56, missingNow ? AMBER : ICE);
            String rightTxt = remAmt == 0 ? "✓ " + req[i] + "/" + req[i]
                : "还需 " + remAmt + " (" + doneAmt + "/" + req[i] + ")";
            int rCol = remAmt == 0 ? AERO_CYAN : MATRIX_COLORS[i];
            int rw = font.width(rightTxt);
            if (rw <= w - pad * 2 - 74) {
                g.drawString(font, rightTxt, x + w - pad - 4 - rw, ry + 1, rCol, false);
            } else {
                fit(g, Component.literal(rightTxt), x + pad + 72, ry + 1, w - pad * 2 - 76, rCol);
            }
            int bx = x + pad + 17, bw = w - pad * 2 - 21;
            if (rowStep < 14) {
                ry += rowStep;
                continue;
            }
            int barOff = compact ? 10 : 11;
            g.fill(bx, ry + barOff, bx + bw, ry + barOff + 3, 0xDD040A12);
            if (doneAmt > 0) {
                g.fill(bx, ry + barOff, bx + Math.max(2, bw * doneAmt / req[i]), ry + barOff + 3, MATRIX_COLORS[i]);
            }
            ry += rowStep;
        }
        cy += boxH + (compact ? 4 : 7);

        // Short windows still show the live reason when there is room for one line only.
        if (!n.done() && cy + statusH > footerTop && cy + 10 <= footerTop) {
            EtaEstimate eta = estimateEta(n);
            String status = eta.seconds() < 0 ? waitReason()
                : (n.active() ? "预计剩余 " : "预估耗时 ") + formatDuration(eta.seconds());
            fit(g, Component.literal(status), x + pad, cy, w - pad * 2, eta.seconds() < 0 ? AMBER : AERO_CYAN);
            cy += 12;
        } else if (!n.done() && cy + statusH <= footerTop) {
            if (!compact) {
                g.fill(x + pad, cy, x + pad + 2, cy + 8, AERO_CYAN);
                fit(g, tr("tech.eta_title"), x + pad + 6, cy, w - pad * 2 - 6, FAINT);
                cy += 11;
            }
            EtaEstimate eta = estimateEta(n);
            int etaBoxH = compact ? 25 : 34;
            boolean liveOk = n.active() && eta.seconds() >= 0;
            boolean liveBlocked = n.active() && eta.seconds() < 0;
            g.fill(x + pad, cy, x + w - pad, cy + etaBoxH, 0xCC060F1A);
            g.renderOutline(x + pad, cy, w - pad * 2, etaBoxH,
                withAlpha(liveOk ? AERO_CYAN : liveBlocked ? AERO_ORANGE : HOLO_BORDER, 185));

            String timeLabel;
            int timeCol;
            if (liveBlocked) {
                timeLabel = waitReason();
                timeCol = AMBER;
            } else if (liveOk) {
                timeLabel = "预计剩余  " + formatDuration(eta.seconds());
                timeCol = AERO_CYAN;
            } else {
                timeLabel = "预估耗时  " + formatDuration(eta.seconds());
                timeCol = ICE;
            }
            fit(g, Component.literal(timeLabel), x + pad + 5, cy + (compact ? 3 : 5), w - pad * 2 - 10, timeCol);

            String labStatus;
            int labCol;
            if (liveOk) {
                String bName = shortMatName(eta.bottleneckColor());
                String rate = formatRateTenths(eta.bottleneckRateTenths());
                labStatus = (view.activeLabs() == 1 ? "单站 · " : view.activeLabs() + " 站并行 · ")
                    + bName + " " + rate + "/分";
                labCol = AERO_CYAN;
            } else if (liveBlocked) {
                labStatus = feedHint();
                labCol = AMBER;
            } else if (benchPreview(n)) {
                labStatus = "单站备齐矩阵 · " + formatRateTenths(eta.bottleneckRateTenths()) + "/分";
                labCol = FAINT;
            } else if (eta.bottleneckColor() >= 0) {
                String bName = shortMatName(eta.bottleneckColor());
                String rate = formatRateTenths(eta.bottleneckRateTenths());
                String src = eta.factoryBased() ? "当前产率" : "单塔产能";
                labStatus = "瓶颈 " + bName + " · 按" + src + " " + rate + "/分";
                labCol = eta.factoryBased() ? AERO_CYAN : FAINT;
            } else {
                labStatus = feedHint();
                labCol = FAINT;
            }
            fit(g, Component.literal(labStatus), x + pad + 5, cy + (compact ? 14 : 18), w - pad * 2 - 10, labCol);
            cy += etaBoxH + (compact ? 4 : 7);
        }

        // Section: Clickable Prerequisites
        if (!n.parents().isEmpty() && cy + 26 < footerTop) {
            g.fill(x + pad, cy, x + pad + 2, cy + 8, BLUE);
            fit(g, Component.literal("前置科技（点击跳转）"), x + pad + 6, cy, w - pad * 2 - 6, FAINT);
            cy += 11;
            for (String pid : n.parents()) {
                if (cy + 13 > footerTop - 2) break;
                Node p = byId(pid);
                boolean pDone = p != null && p.done();
                String pname = p == null ? pid : p.localTitle();
                String pHit = "parent:" + pid;
                boolean pOver = inside(mx, my, x + pad, cy, w - pad * 2, 13);
                uiHits.add(new HitRect(pHit, x + pad, cy, w - pad * 2, 13));
                if (pOver) g.fill(x + pad, cy, x + w - pad, cy + 13, 0x383CE6F2);
                fit(g, Component.literal((pDone ? "✓ " : "○ ") + pname), x + pad + 3, cy + 2, w - pad * 2 - 6,
                    pOver ? ICE : (pDone ? AERO_CYAN : AMBER));
                cy += 13;
            }
        }

        // Drawer Footer: Animated Primary Action Buttons (Pure DSP Remote Queue — ZERO Inventory Deduction!)
        int btnH = compact ? 18 : 20;
        int btnY = y + h - btnH - (compact ? 5 : 7);
        int innerW = w - pad * 2;
        if (n.done()) {
            drawHoloPlate(g, x + pad, btnY, innerW, btnH, 0xCC0C2230, 0xCC081722, withAlpha(AERO_CYAN, 160), 0);
            center(g, Component.literal("✓ 已完成研发"), x + pad, btnY + (btnH - font.lineHeight) / 2, innerW, AERO_CYAN);
        } else if (n.active()) {
            drawAnimatedButton(g, "act:cancel", x + pad, btnY, innerW, btnH,
                tr("tech.action_cancel"), ROSE, true, false, mx, my, dtSec);
        } else if (n.queued()) {
            int leftW = (innerW - 4) * 58 / 100;
            int rightW = innerW - 4 - leftW;
            drawAnimatedButton(g, "act:prio", x + pad, btnY, leftW, btnH,
                tr("tech.action_prioritize"), AERO_ORANGE, true, false, mx, my, dtSec);
            drawAnimatedButton(g, "act:cancel", x + pad + leftW + 4, btnY, rightW, btnH,
                Component.literal("移出"), ROSE, true, false, mx, my, dtSec);
        } else if (n.ready() && view.canSubmit() && !view.team().isEmpty()) {
            boolean hasActive = activeResearchNode() != null;
            if (!hasActive) {
                drawAnimatedButton(g, "act:start", x + pad, btnY, innerW, btnH,
                    tr("tech.action_start"), AERO_CYAN, true, true, mx, my, dtSec);
            } else {
                int leftW = (innerW - 4) * 56 / 100;
                int rightW = innerW - 4 - leftW;
                drawAnimatedButton(g, "act:start", x + pad, btnY, leftW, btnH,
                    tr("tech.action_queue"), AERO_CYAN, true, false, mx, my, dtSec);
                drawAnimatedButton(g, "act:prio", x + pad + leftW + 4, btnY, rightW, btnH,
                    Component.literal("置顶"), AERO_ORANGE, true, false, mx, my, dtSec);
            }
        } else {
            String why = view.team().isEmpty() ? tr("tech.no_team").getString()
                : !view.canSubmit() ? tr("tech.offline").getString()
                : "前置未解锁";
            drawAnimatedButton(g, "act:disabled", x + pad, btnY, innerW, btnH,
                Component.literal(why), FAINT, false, false, mx, my, dtSec);
        }
    }

    private String activeBadge(Node n) {
        String status = view.activeLabs() == 0 ? "等待开工" : view.waitingMatrixMask() != 0 ? "部分运行" : "正在研究";
        return "▶ " + status + " (" + n.progressPermille() / 10 + "%)";
    }

    private String waitReason() {
        if (view.onlineLabs() == 0) return tr("tech.no_labs").getString();
        if (view.poweredLabs() == 0) return tr("tech.lab_unpowered").getString();
        int mask = view.waitingMatrixMask();
        if (Integer.bitCount(mask) > 1) return tr("tech.lab_missing_count", Integer.bitCount(mask)).getString();
        return mask == 0 ? tr("tech.lab_sync").getString()
            : tr("tech.lab_missing", waitingMatrixNames(mask)).getString();
    }

    private String feedHint() {
        if (view.onlineLabs() == 0) return tr("tech.lab_mode").getString();
        return tr(view.poweredLabs() == 0 ? "tech.lab_connect" : "tech.waiting_belt").getString();
    }

    private String waitingMatrixNames(int mask) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            if ((mask & (1 << i)) != 0) names.add(tr("tech.currency." + i).getString().replace("矩阵", ""));
        }
        return names.isEmpty() ? "矩阵" : String.join("/", names) + "矩阵";
    }

    private int paragraph(GuiGraphics g, String value, int left, int top, int maxWidth, int maxHeight, int color) {
        var lines = font.getSplitter().splitLines(value, maxWidth, net.minecraft.network.chat.Style.EMPTY);
        int maxLines = Math.max(1, maxHeight / 11);
        int visible = Math.min(lines.size(), maxLines);
        for (int i = 0; i < visible; i++) {
            String line = lines.get(i).getString();
            if (i == visible - 1 && lines.size() > visible)
                line = font.plainSubstrByWidth(line, Math.max(8, maxWidth - font.width("…"))) + "…";
            g.drawString(font, line, left, top + 11 * i, color, false);
        }
        return visible * 11;
    }

    private void renderNoticeToast(GuiGraphics g) {
        int tw = Math.min(width - 40, font.width(notice) + 24);
        int tx = (width - tw) / 2;
        int ty = height - 56;
        float alpha = Math.min(1f, noticeTicks / 15f);
        drawHoloPlate(g, tx, ty, tw, 17, scaleAlpha(0xEC0C1B2C, alpha), scaleAlpha(0xEC08121E, alpha),
            scaleAlpha(noticeColor, alpha), 0);
        g.fill(tx + 2, ty + 3, tx + 4, ty + 14, scaleAlpha(noticeColor, alpha));
        center(g, Component.literal(notice), tx + 6, ty + 4, tw - 12, scaleAlpha(ICE, alpha));
    }

    /** Custom chamfered translucent holographic hover readout showing per-color remaining matrices & bottleneck ETA. */
    private void renderHoloTooltip(GuiGraphics g, Node n, int mx, int my) {
        if (n.id().equals(selection) && drawerAnim > 0.7f) return;
        String title = n.localTitle();
        String state = n.done() ? "✓ 已解锁" : n.active() ? activeBadge(n)
            : n.queued() ? "● 队列 #" + (n.queueSlot() + 1) : n.ready() ? "◆ 可排程研究" : "○ 前置未解锁";
        int stateCol = n.done() ? AERO_CYAN : n.active() ? AERO_ORANGE : n.queued() ? AMBER : n.ready() ? AERO_CYAN : FAINT;

        if (n.done()) {
            String line2 = "已完成研发 · 点击查看解锁详情";
            int tw = Math.max(font.width(title) + font.width(state) + 24, font.width(line2) + 18);
            int th = 29;
            int cardSX = (int) Math.round(worldToScreenX(layout.worldX(tab, n.col())));
            int cardSY = (int) Math.round(worldToScreenY(layout.worldY(tab, n.row())));
            int cardSH = (int) Math.round(layout.cardHeight(tab) * zoom);
            int tx = Math.clamp(cardSX, vpLeft() + 4, Math.max(vpLeft() + 4, vpRight() - tw - 4));
            int ty = cardSY + cardSH + 6;
            if (ty + th > vpBottom() - 4) ty = cardSY - th - 6;
            if (ty < vpTop() + 16) ty = vpTop() + 16;
            drawHoloPlate(g, tx, ty, tw, th, 0xF00B1829, 0xF606101B, withAlpha(stateCol, 200), stateCol);
            g.drawString(font, title, tx + 7, ty + 5, ICE, false);
            g.drawString(font, state, tx + tw - font.width(state) - 7, ty + 5, stateCol, false);
            g.drawString(font, line2, tx + 7, ty + 17, 0xFFAECAE0, false);
            return;
        }

        int[] rem = n.remaining();
        EtaEstimate eta = estimateEta(n);
        String etaLine;
        int etaCol;
        if (n.active() && eta.seconds() < 0) {
            etaLine = "▲ " + waitReason();
            etaCol = AMBER;
        } else if (n.active()) {
            etaLine = "预计剩余 " + formatDuration(eta.seconds()) + " · 瓶颈 " + shortMatName(eta.bottleneckColor());
            etaCol = AERO_CYAN;
        } else {
            String src = benchPreview(n) ? "单站" : eta.factoryBased() ? "产率" : "单塔";
            etaLine = "预估 " + formatDuration(eta.seconds()) + " · 瓶颈 " + shortMatName(eta.bottleneckColor())
                + " (" + src + " " + formatRateTenths(eta.bottleneckRateTenths()) + "/分)";
            etaCol = 0xFFAECAE0;
        }

        String remPrefix = "还需：";
        int pipsRowW = font.width(remPrefix) + measurePerColorPips(rem) + 14;
        int tw = Math.max(Math.max(font.width(title) + font.width(state) + 24, pipsRowW), font.width(etaLine) + 16);
        int th = 41;
        int cardSX = (int) Math.round(worldToScreenX(layout.worldX(tab, n.col())));
        int cardSY = (int) Math.round(worldToScreenY(layout.worldY(tab, n.row())));
        int cardSH = (int) Math.round(layout.cardHeight(tab) * zoom);
        int tx = Math.clamp(cardSX, vpLeft() + 4, Math.max(vpLeft() + 4, vpRight() - tw - 4));
        int ty = cardSY + cardSH + 6;
        if (ty + th > vpBottom() - 4) ty = cardSY - th - 6;
        if (ty < vpTop() + 16) ty = vpTop() + 16;
        drawHoloPlate(g, tx, ty, tw, th, 0xF00B1829, 0xF606101B, withAlpha(stateCol, 200), stateCol);
        g.drawString(font, title, tx + 7, ty + 5, ICE, false);
        g.drawString(font, state, tx + tw - font.width(state) - 7, ty + 5, stateCol, false);
        g.drawString(font, remPrefix, tx + 7, ty + 17, FAINT, false);
        drawPerColorPips(g, rem, tx + 7 + font.width(remPrefix), ty + 16, tw - 14 - font.width(remPrefix), false, ICE);
        g.drawString(font, etaLine, tx + 7, ty + 29, etaCol, false);
    }
}
