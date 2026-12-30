package plan.sencly.outpost;

import static plan.sencly.Words.tr;
import static plan.sencly.outpost.DefenseNet.*;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import plan.sencly.ConsoleInk;
import plan.sencly.ControlDeck;
import plan.sencly.SenclyHooks;

/** North is always up. The holographic defense setup console and live tactical HUD share the same radar. */
@EventBusSubscriber(modid="sencly_outpost",value=Dist.CLIENT)
public final class CommandScreen extends Screen {
    // White-Orange Aerospace Holographic Palette (docs/ART_STYLE.md)
    private static final int SLATE = 0xFF0A1524;
    private static final int SLATE_DEEP = 0xFF060E18;
    private static final int SURFACE = 0xE8102034;
    private static final int TITANIUM = 0xFF282C32;
    private static final int STEEL = 0xFF2B465F;
    private static final int LINE = 0xFF223C52;
    private static final int CERAMIC = 0xFFF2F4F7;
    private static final int CYAN = 0xFF3CE6F2;
    private static final int ORANGE = 0xFFF28524;
    private static final int CRIMSON = 0xFFFF4D62;
    private static final int DUSK = 0xFF8AA4B8;
    private static final int PURPLE = 0xFFC5B1FF;

    static final int W = 368, H = 258;
    static final int ENTER_DURATION_MS = 300;
    static final float RADAR_SWEEP_PERIOD_MS = 3200f;
    static final float RADAR_TRAIL_ARC_RAD = (float) Math.toRadians(76.0);
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final int HUD_PANEL_W = 152;
    private static final int HUD_PANEL_H = 74;

    private static Frame active;
    private static int remaining;

    private Frame view;
    private boolean surge;
    private boolean sent;
    private double scale = 1;
    private int x0, y0;
    private final long openedAt;
    private long lastFrameMs;
    private final Map<String, Float> btnAnim = new HashMap<>();
    private String pressedId = "";
    private long pressedUntilMs;

    private CommandScreen(Frame f) {
        super(tr("front.desk"));
        view = f;
        surge = (f.flags() & KEY) != 0;
        openedAt = Util.getMillis();
        lastFrameMs = openedAt;
    }

    @Override public boolean isPauseScreen() { return false; }

    // ==================== Pure Radar Sweep, Ease & HUD Placement Math (Unit-Tested) ====================

    /** Normalizes any angle in radians into the half-open interval [0, 2*PI). */
    static float normalizeAngleRad(float angleRad) {
        if (!Float.isFinite(angleRad)) return 0f;
        float a = angleRad % TWO_PI;
        if (a < 0f) a += TWO_PI;
        return a >= TWO_PI ? 0f : a;
    }

    /** Clockwise radar sweep azimuth in radians [0, 2*PI), starting at North (-Y = 0). */
    static float radarSweepAngleRad(long timeMs) {
        long period = (long) RADAR_SWEEP_PERIOD_MS;
        long mod = Math.floorMod(timeMs, period);
        return normalizeAngleRad(TWO_PI * (mod / RADAR_SWEEP_PERIOD_MS));
    }

    /** Smooth phosphor trailing decay [0, 1] for a bearing behind the rotating radar sweep beam. */
    static float radarTrailWeight(float sampleAngleRad, float sweepAngleRad, float trailArcRad) {
        if (!Float.isFinite(sampleAngleRad) || !Float.isFinite(sweepAngleRad)
                || !Float.isFinite(trailArcRad) || trailArcRad <= 0f) return 0f;
        float lag = normalizeAngleRad(sweepAngleRad - sampleAngleRad);
        if (lag > trailArcRad) return 0f;
        float u = 1f - lag / trailArcRad;
        return u * u;
    }

    /** Smooth [0, 1] threat beacon pulse for inbound wave markers and hostile threat vectors. */
    static float radarThreatPulse(long timeMs) {
        double phase = (Math.floorMod(timeMs, 1100L) / 1100.0) * Math.PI * 2.0;
        return 0.5f + 0.5f * (float) Math.sin(phase);
    }

    /** Smooth cubic ease-out [0, 1] over the 300ms holographic console entrance. */
    static float holoEnterEase(long elapsedMs) {
        if (elapsedMs <= 0L) return 0f;
        if (elapsedMs >= ENTER_DURATION_MS) return 1f;
        float t = elapsedMs / (float) ENTER_DURATION_MS;
        float u = 1f - t;
        return 1f - u * u * u;
    }

    /**
     * Computes collision-free top-left [x, y] for the live tactical HUD on the mid-right,
     * staying clear of FTB Chunks minimap (top-left), Jade (top-center), and WorkshopBottleneckHud (top-right y=10..26).
     */
    static int[] hudAnchor(int guiWidth, int guiHeight, int panelW, int panelH) {
        int marginX = guiWidth < 420 ? 6 : 10;
        int x = Math.max(6, guiWidth - panelW - marginX);
        int minTop = 36; // Always sits cleanly below WorkshopBottleneckHud (y=10..26) & top-right pills
        int maxTop = Math.max(minTop, guiHeight - panelH - 12);
        int y = Math.min(minTop, maxTop);
        if (y + panelH > guiHeight - 6) {
            y = Math.max(34, guiHeight - panelH - 6);
        }
        return new int[]{x, y};
    }

    // ==================== Lifecycle & Network Event Handling (Contracts Preserved) ====================

    @SubscribeEvent public static void clear(ClientPlayerNetworkEvent.LoggingOut event) {
        incoming = null;
        active = null;
        remaining = 0;
    }

    private static boolean supportedClient(Level level) {
        return level != null && (level.dimension() == Level.OVERWORLD
            || level.dimension().location().toString().startsWith(plan.sencly.SectorAtlas.PREFIX));
    }

    @SubscribeEvent public static void update(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !supportedClient(mc.level)) {
            incoming = null;
            active = null;
            remaining = 0;
            return;
        }
        if (remaining > 0 && --remaining == 0) active = null;
        Frame f = incoming;
        if (f == null) return;
        incoming = null;
        if (f.mode() == OPEN) {
            if (mc.screen == null && !SenclyHooks.isCutsceneActive()) mc.setScreen(new CommandScreen(f));
            else PacketDistributor.sendToServer(new Order(f.id(), 0));
        } else if (f.mode() == UPDATE || f.mode() == CLOSE) {
            if (mc.screen instanceof CommandScreen screen && screen.view.id() == f.id()) {
                if (f.mode() == CLOSE) { screen.sent = true; screen.onClose(); }
                else screen.view = f;
            }
        } else {
            if (mc.screen instanceof CommandScreen screen) { screen.sent = true; screen.onClose(); }
            active = f;
            remaining = f.mode() == LIVE ? 20 : 120;
        }
    }

    @Override protected void init() {
        scale = Math.min(1, Math.min((width - 8.0) / W, (height - 8.0) / H));
        x0 = (int) ((width - W * scale) * .5);
        y0 = (int) ((height - H * scale) * .5);
    }

    @Override public void onClose() {
        super.onClose();
    }

    @Override public void removed() {
        if (!sent && minecraft != null && minecraft.getConnection() != null) {
            PacketDistributor.sendToServer(new Order(view.id(), 0));
        }
        sent = true;
    }

    private void launch() {
        if (!sent && view.reason(surge).isEmpty()) {
            sent = true;
            ControlDeck.click();
            PacketDistributor.sendToServer(new Order(view.id(), surge ? 5 : 3));
            onClose();
        }
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_TAB) {
            boolean next = key == GLFW.GLFW_KEY_TAB ? !surge : key == GLFW.GLFW_KEY_RIGHT;
            if (next != surge) {
                surge = next;
                ControlDeck.click();
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            launch();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private static boolean inside(int x, int y, int l, int t, int w, int h) {
        return x >= l && x < l + w && y >= t && y < t + h;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        int x = (int) ((mx - x0) / scale), y = (int) ((my - y0) / scale);
        long now = Util.getMillis();
        if (inside(x, y, 338, 4, 26, 23)) {
            pressedId = "close";
            pressedUntilMs = now + 120L;
            ControlDeck.click();
            onClose();
        } else if (inside(x, y, 179, 38, 84, 32)) {
            pressedId = "routine";
            pressedUntilMs = now + 120L;
            if (surge) ControlDeck.click();
            surge = false;
        } else if (inside(x, y, 269, 38, 85, 32)) {
            pressedId = "surge";
            pressedUntilMs = now + 120L;
            if (!surge) ControlDeck.click();
            surge = true;
        } else if (inside(x, y, 179, 166, 175, 26)) {
            pressedId = "launch";
            pressedUntilMs = now + 120L;
            launch();
        } else {
            return super.mouseClicked(mx, my, button);
        }
        return true;
    }

    private static String label(String key, Object... args) {
        return tr("front." + key, args).getString();
    }

    static String recap(String log) {
        var p = log.split("/", -1);
        if (p.length != 7 || !"v2".equals(p[0])) return log;
        return label("result", label("1".equals(p[1]) ? "surge" : "defend"),
            label("1".equals(p[2]) ? "clear" : "stop"), p[3], p[4], p[5], p[6]);
    }

    private static void text(GuiGraphics g, String str, int x, int y, int color) {
        g.drawString(Minecraft.getInstance().font, str, x, y, color, false);
    }

    private static void right(GuiGraphics g, String str, int x, int y, int color) {
        text(g, str, x - Minecraft.getInstance().font.width(str), y, color);
    }

    private static void center(GuiGraphics g, String s, int x, int y, int color) {
        text(g, s, x - Minecraft.getInstance().font.width(s) / 2, y, color);
    }

    private static void diamond(GuiGraphics g, int x, int y, int r, int c) {
        for (int i = -r; i <= r; i++) {
            int k = r - Math.abs(i);
            g.fill(x - k, y + i, x + k + 1, y + i + 1, c);
        }
    }

    private static int withAlpha(int color, int alpha) {
        return (Math.clamp(alpha, 0, 255) << 24) | (color & 0x00FFFFFF);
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

    private float anim(String key, boolean active, float dtSec) {
        float cur = btnAnim.getOrDefault(key, 0f);
        float next = active ? Math.min(1f, cur + dtSec * 9.5f) : Math.max(0f, cur - dtSec * 6.5f);
        btnAnim.put(key, next);
        return next;
    }

    private static void drawCorners(GuiGraphics g, int x, int y, int w, int h, int arm, int accent) {
        int r = x + w, b = y + h;
        int tip = lerpColor(accent, CERAMIC, 0.35f);
        g.fill(x, y, x + arm, y + 1, accent); g.fill(x, y, x + 1, y + arm, accent); g.fill(x, y, x + 1, y + 1, tip);
        g.fill(r - arm, y, r, y + 1, accent); g.fill(r - 1, y, r, y + arm, accent); g.fill(r - 1, y, r, y + 1, tip);
        g.fill(x, b - 1, x + arm, b, accent); g.fill(x, b - arm, x + 1, b, accent); g.fill(x, b - 1, x + 1, b, tip);
        g.fill(r - arm, b - 1, r, b, accent); g.fill(r - 1, b - arm, r, b, accent); g.fill(r - 1, b - 1, r, b, tip);
    }

    // ==================== Animated Holographic Tactical Radar ====================

    private static void drawSweepWedge(GuiGraphics g, int cx, int cy, float radius, float sweepRad, int sweepRgb, int maxAlpha) {
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        int slices = 24;
        float step = RADAR_TRAIL_ARC_RAD / slices;
        for (int i = 0; i < slices; i++) {
            // Sweeping clockwise from (sweepRad - trail) up to sweepRad
            float a0 = sweepRad - RADAR_TRAIL_ARC_RAD + i * step;
            float a1 = a0 + step;
            float w0 = (i / (float) slices);
            float w1 = ((i + 1) / (float) slices);
            int c0 = withAlpha(sweepRgb, Math.round(maxAlpha * w0 * w0));
            int c1 = withAlpha(sweepRgb, Math.round(maxAlpha * w1 * w1));
            int inner0 = withAlpha(sweepRgb, Math.round(maxAlpha * 0.45f * w0 * w0));
            int inner1 = withAlpha(sweepRgb, Math.round(maxAlpha * 0.45f * w1 * w1));

            float x0 = cx + (float) Math.sin(a0) * radius;
            float y0 = cy - (float) Math.cos(a0) * radius;
            float x1 = cx + (float) Math.sin(a1) * radius;
            float y1 = cy - (float) Math.cos(a1) * radius;

            // Same front-facing screen-space winding as ConsoleInk.band
            vc.addVertex(m, cx, cy, 0f).setColor(inner0);
            vc.addVertex(m, cx, cy, 0f).setColor(inner1);
            vc.addVertex(m, x1, y1, 0f).setColor(c1);
            vc.addVertex(m, x0, y0, 0f).setColor(c0);
        }
    }

    private static Dot radar(GuiGraphics g, Frame f, int cx, int cy, int r, int mx, int my, int predicted, boolean alertTone) {
        boolean large = r > 40;
        long now = Util.getMillis();
        float sweep = radarSweepAngleRad(now);
        float threatPulse = radarThreatPulse(now);
        int bezelAccent = alertTone ? ORANGE : CYAN;
        var ink = new ConsoleInk(g);

        // 1. Subtle radial holographic radar basin glow & tactical coordinate grid
        ink.disc(cx, cy, r, large ? 0x380A263A : 0x44081D2E);
        ink.disc(cx, cy, r * 0.62, 0x220E364D);

        if (large) {
            int step = r / 3;
            for (int i = -r + step; i < r; i += step) {
                int span = (int) Math.sqrt(Math.max(0, r * r - i * i));
                g.fill(cx + i, cy - span, cx + i + 1, cy + span + 1, 0x28305E7A);
                g.fill(cx - span, cy + i, cx + span + 1, cy + i + 1, 0x28305E7A);
            }
            // Faint 45-degree bearing diagonals
            double diag = r * 0.70710678;
            ink.line(cx - diag, cy - diag, cx + diag, cy + diag, 0.55, 0x22386580);
            ink.line(cx - diag, cy + diag, cx + diag, cy - diag, 0.55, 0x22386580);
        }
        // Cardinal axes
        g.fill(cx - r, cy, cx + r + 1, cy + 1, 0x4838627A);
        g.fill(cx, cy - r, cx + 1, cy + r + 1, 0x4838627A);

        // 2. Concentric graduated range rings
        ink.ring(cx, cy, r * 0.5, 0.85, 0x563A6782);
        if (large) {
            ink.ring(cx, cy, r * 0.25, 0.70, 0x3C315970);
            ink.ring(cx, cy, r * 0.75, 0.85, 0x5E3E728E);
        }

        // 3. Glowing Planetary Shield & defense envelope ring
        boolean shieldUp = f.shield() > 0 || (f.flags() & SUPPLY) != 0;
        if (shieldUp) {
            float shieldR = r * 0.88f;
            int shieldAlpha = Math.round((large ? 76 : 64) + 34 * threatPulse);
            ink.ring(cx, cy, shieldR, large ? 1.55 : 1.1, withAlpha(CYAN, shieldAlpha));
            ink.ring(cx, cy, shieldR - 1.5, 0.65, withAlpha(CERAMIC, shieldAlpha / 3));
        }

        // 4. Outer azimuth bezel ring + aerospace degree ticks & N/E/S/W labels
        ink.ring(cx, cy, r, large ? 1.25 : 1.0, withAlpha(bezelAccent, large ? 155 : 130));
        if (large) {
            for (int k = 0; k < 72; k++) {
                double a = k * Math.PI / 36.0;
                boolean cardinal = (k % 18) == 0;
                boolean major = (k % 6) == 0;
                double sin = Math.sin(a), cos = Math.cos(a);
                double r0 = r + 1.0;
                double r1 = cardinal ? r + 4.5 : (major ? r + 3.2 : r + 1.9);
                int tickCol = cardinal ? (k == 0 ? ORANGE : CERAMIC) : (major ? withAlpha(CYAN, 170) : 0x5A3A637B);
                ink.line(cx + sin * r0, cy - cos * r0, cx + sin * r1, cy - cos * r1, cardinal ? 1.15 : 0.75, tickCol);
            }
            // Crisp N / E / S / W cardinal aerospace ticks (clear of outer bezel ticks & radar frame)
            center(g, "N", cx, cy - r - 15, ORANGE);
            center(g, "S", cx, cy + r + 7, DUSK);
            text(g, "W", cx - r - 14, cy - 4, DUSK);
            text(g, "E", cx + r + 8, cy - 4, DUSK);
            right(g, "16m", cx + r + 19, cy + r + 11, 0xFF67869C);
        } else {
            // Compact north pip on live HUD radar
            g.fill(cx - 1, cy - r - 2, cx + 2, cy - r, ORANGE);
        }

        // 5. Smoothly rotating plasma-cyan radar sweep wedge with trailing phosphor fade
        drawSweepWedge(g, cx, cy, r - 0.8f, sweep, CYAN, large ? 82 : 70);
        double tipX = cx + Math.sin(sweep) * (r - 0.5);
        double tipY = cy - Math.cos(sweep) * (r - 0.5);
        ink.line(cx, cy, tipX, tipY, large ? 1.25 : 0.95, 0xD87CF8FF);
        ink.disc(tipX, tipY, large ? 1.55 : 1.1, 0xF0ECFFFF);

        // 6. Defense turret coverage rings, pulsing threat vectors & contact blips
        Dot hover = null;
        int minDistSq = 40;
        for (var d : f.dots()) {
            double k = r / Math.max(16.0, Math.hypot(d.x(), d.z()));
            double fx = cx + d.x() * k, fy = cy + d.z() * k;
            int x = (int) Math.round(fx), y = (int) Math.round(fy);
            float contactAngle = normalizeAngleRad((float) Math.atan2(d.x(), -d.z()));
            float ping = radarTrailWeight(contactAngle, sweep, RADAR_TRAIL_ARC_RAD);

            if (isDefense(d.kind())) {
                boolean ready = d.kind() == READY;
                if (ready) {
                    // Glowing cyan turret defense coverage halo & ring
                    float covR = large ? 9.5f : 4.2f;
                    ink.halo(fx, fy, covR, withAlpha(CYAN, Math.round((large ? 44 : 34) + 36 * ping)));
                    if (large) {
                        ink.ring(fx, fy, covR * 0.88, 0.7, withAlpha(CYAN, Math.round(52 + 65 * ping)));
                    }
                }
                int n = large ? 3 : 1;
                int bodyCol = ready ? CYAN : (d.kind() == OFFLINE ? 0xFF5D7688 : ORANGE);
                g.fill(x - n - 1, y - n - 1, x + n + 2, y + n + 2, SLATE_DEEP);
                g.fill(x - n, y - n, x + n + 1, y + n + 1, bodyCol);
                if (large) g.fill(x - 1, y - 1, x + 2, y + 2, ready ? CERAMIC : SLATE_DEEP);
                int dist = (mx - x) * (mx - x) + (my - y) * (my - y);
                if (dist < minDistSq) { minDistSq = dist; hover = d; }
            } else if (d.kind() == SITE) {
                boolean incoming = !large || (predicted & (1 << d.ammo())) != 0;
                if (incoming) {
                    // Pulsing inbound threat vector pointing toward the outpost core
                    float vPulse = Math.max(threatPulse, ping);
                    ink.line(fx, fy, cx, cy, large ? 0.95 : 0.7,
                        withAlpha(ORANGE, Math.round((large ? 58 : 48) + 78 * vPulse)));
                    double ringR = (large ? 5.2 : 2.8) + 2.2 * threatPulse;
                    ink.ring(fx, fy, ringR, 0.85, withAlpha(ORANGE, Math.round(135 * (1f - 0.55f * threatPulse) + 80 * ping)));
                    diamond(g, x, y, large ? 3 : 2, ORANGE);
                    if (large) diamond(g, x, y, 1, CERAMIC);
                } else {
                    diamond(g, x, y, 1, 0xFF3A5A70);
                }
            } else {
                // Active hostile / heavy contact with crimson threat vector & pulsing ping ring
                boolean heavy = d.kind() == HEAVY;
                float vPulse = Math.max(threatPulse, ping);
                ink.line(fx, fy, cx, cy, heavy ? 1.15 : 0.85,
                    withAlpha(CRIMSON, Math.round(74 + 100 * vPulse)));
                double pingR = (heavy ? 5.8 : 4.2) + 2.6 * threatPulse;
                ink.ring(fx, fy, pingR, 0.9, withAlpha(CRIMSON, Math.round(170 * (1f - 0.5f * threatPulse) + 60 * ping)));
                diamond(g, x, y, heavy ? 3 : 2, CRIMSON);
                if (heavy) diamond(g, x, y, 1, CERAMIC);
            }
        }

        // 7. Highlight hovered turret dot cleanly
        if (large && hover != null) {
            double k = r / Math.max(16.0, Math.hypot(hover.x(), hover.z()));
            double hx = cx + hover.x() * k, hy = cy + hover.z() * k;
            ink.ring(hx, hy, 7.2, 1.15, CERAMIC);
        }

        // 8. Player position & heading vector
        var player = Minecraft.getInstance().player;
        if (player != null) {
            double dx = player.getX() - f.front().getX() - .5;
            double dz = player.getZ() - f.front().getZ() - .5;
            double ratio = r / Math.max(16.0, Math.hypot(dx, dz));
            double px = cx + dx * ratio, py = cy + dz * ratio;
            double yaw = Math.toRadians(player.getYRot());
            double len = large ? 8.5 : 5.0;
            ink.line(px, py, px - Math.sin(yaw) * len, py + Math.cos(yaw) * len, 1.1, withAlpha(PURPLE, 220));
            diamond(g, (int) Math.round(px), (int) Math.round(py), large ? 2 : 1, PURPLE);
        }

        // 9. Outpost core reticle at center
        ink.halo(cx, cy, large ? 7.5 : 4.0, withAlpha(CYAN, 62));
        diamond(g, cx, cy, large ? 4 : 2, CERAMIC);
        diamond(g, cx, cy, large ? 2 : 1, SLATE_DEEP);
        diamond(g, cx, cy, large ? 1 : 0, CYAN);
        return hover;
    }

    // ==================== Interactive Aerospace Controls ====================

    private void drawModeCard(GuiGraphics g, String id, int x, int w, boolean five, boolean hover, float dtSec, long now) {
        int accent = five ? ORANGE : CYAN;
        boolean sel = surge == five;
        float glow = anim(id, hover || sel, dtSec);
        int dip = (id.equals(pressedId) && now < pressedUntilMs) ? 1 : 0;
        int y = 38 + dip;
        int h = 32;

        int fillTop = sel
            ? (five ? 0xEE352014 : 0xEE0E2E3B)
            : lerpColor(0xDC0C1B2D, 0xEA173049, glow);
        int fillBot = sel
            ? (five ? 0xF01C120C : 0xF0081B25)
            : lerpColor(0xE0081320, 0xEA0F2235, glow);
        int border = sel ? accent : lerpColor(STEEL, accent, glow * 0.72f);

        if (sel || glow > 0.05f) {
            g.renderOutline(x - 1, y - 1, w + 2, h + 2, withAlpha(accent, Math.round((sel ? 52 : 34) * Math.max(0.4f, glow))));
        }
        g.fillGradient(x, y, x + w, y + h, fillTop, fillBot);
        g.renderOutline(x, y, w, h, border);
        // Top highlight bar & left vertical telemetry rail
        g.fill(x + 1, y + 1, x + w - 1, y + 3, sel ? accent : withAlpha(accent, Math.round(70 + 130 * glow)));
        g.fill(x + 1, y + 3, x + 3, y + h - 2, sel ? accent : withAlpha(STEEL, 180));
        if (sel) {
            drawCorners(g, x, y, w, h, 4, accent);
            ControlDeck.statusLed(g, x + w - 9, y + 6, accent, true);
        }

        // Hover specular sweep
        if (glow > 0.1f && !sel) {
            int sweepX = x + 2 + (int) ((now / 16L) % Math.max(1, w + 20)) - 14;
            int sx0 = Math.max(x + 2, sweepX), sx1 = Math.min(x + w - 2, sweepX + 12);
            if (sx0 < sx1) g.fill(sx0, y + 3, sx1, y + h - 1, withAlpha(CERAMIC, Math.round(22 * glow)));
        }

        ControlDeck.fit(g, Component.literal(label(five ? "storm" : "routine")), x + 7, y + 7, w - 18,
            sel ? accent : lerpColor(CERAMIC, accent, glow * 0.35f));
        ControlDeck.fit(g, Component.literal(label(five ? "leader" : "raiders")), x + 7, y + 19, w - 10,
            sel ? CERAMIC : DUSK);
    }

    private void drawLaunchButton(GuiGraphics g, int x, int y, int w, int h, String caption,
                                  int accent, boolean enabled, boolean over, float dtSec, long now) {
        float glow = anim("launch", enabled && over, dtSec);
        int dip = (enabled && "launch".equals(pressedId) && now < pressedUntilMs) ? 1 : 0;
        int by = y + dip;

        if (enabled) {
            int haloA = Math.round(45 + 75 * glow);
            g.renderOutline(x - 1, by - 1, w + 2, h + 2, withAlpha(accent, haloA));
            int topCol = lerpColor(lerpColor(0xF00F2739, accent, 0.28f), lerpColor(accent, CERAMIC, 0.22f), glow);
            int botCol = lerpColor(lerpColor(0xF2081624, accent, 0.16f), accent, glow * 0.72f);
            g.fillGradient(x, by, x + w, by + h, topCol, botCol);
            g.renderOutline(x, by, w, h, lerpColor(accent, CERAMIC, glow * 0.65f));
            // Top ceramic sheen + traveling holographic light sweep
            g.fill(x + 2, by + 1, x + w - 2, by + 2, withAlpha(CERAMIC, Math.round(75 + 95 * glow)));
            int sweepX = x + 2 + (int) ((now / 14L) % Math.max(1, w + 32)) - 22;
            int sx0 = Math.max(x + 2, sweepX), sx1 = Math.min(x + w - 2, sweepX + 18);
            if (sx0 < sx1) g.fill(sx0, by + 1, sx1, by + h - 1, withAlpha(CERAMIC, Math.round(32 + 28 * glow)));
            // Expanding center bottom rail
            int halfRail = Math.round((w - 8) * 0.5f * (0.48f + 0.52f * glow));
            int mid = x + w / 2;
            g.fill(mid - halfRail, by + h - 2, mid + halfRail, by + h - 1, lerpColor(accent, CERAMIC, glow * 0.5f));
            drawCorners(g, x, by, w, h, 5, lerpColor(accent, CERAMIC, glow * 0.45f));
            center(g, caption, x + w / 2, by + 9, glow > 0.55f ? SLATE_DEEP : CERAMIC);
        } else {
            g.fillGradient(x, by, x + w, by + h, 0xD8151B24, 0xE20C1119);
            g.renderOutline(x, by, w, h, withAlpha(CRIMSON, 130));
            g.fill(x + 2, by + 4, x + 4, by + h - 4, withAlpha(CRIMSON, 180));
            center(g, caption, x + w / 2, by + 9, DUSK);
        }
    }

    private void statistic(GuiGraphics g, int y, String key, String value, int color) {
        text(g, key, 185, y, DUSK);
        right(g, value, 349, y, color);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        long now = Util.getMillis();
        float dtSec = Math.clamp((now - lastFrameMs) / 1000f, 0.001f, 0.1f);
        lastFrameMs = now;

        float enter = holoEnterEase(now - openedAt);
        // Smooth aerospace slate backdrop dim fading in over 300ms
        int scrimAlpha = Math.round(0xA6 * enter);
        g.fillGradient(0, 0, width, height, (scrimAlpha << 24) | 0x050D19, (Math.min(255, scrimAlpha + 20) << 24) | 0x030811);

        int x = (int) ((mx - x0) / scale), y = (int) ((my - y0) / scale);
        String reason = view.reason(surge);
        boolean blocked = !reason.isEmpty();
        int accent = blocked ? CRIMSON : (surge ? ORANGE : CYAN);

        try (var panel = ControlDeck.enterHolo(g, mx, my, openedAt, ENTER_DURATION_MS)) {
            g.pose().pushPose();
            g.pose().translate(x0, y0, 0);
            g.pose().scale((float) scale, (float) scale, 1);

            // Base White-Orange Aerospace Holographic Glass frame
            ControlDeck.holoFrame(g, 0, 0, W, H, accent);

            // Refined 28px tactical header bar blending seamlessly over holoFrame's top chrome
            g.fillGradient(2, 2, W - 2, 27, 0xF6132336, 0xF40B1726);
            g.fill(2, 2, W - 2, 3, 0x36F2F4F7);
            g.fill(6, 1, 92, 2, ORANGE);
            g.fill(95, 1, 212, 2, CYAN);
            g.fill(2, 27, W - 2, 28, STEEL);
            g.fill(3, 27, 132, 28, withAlpha(accent, 195));
            drawCorners(g, 0, 0, W, H, 6, accent);

            // Left aerospace beacon + live status LED + dynamically spaced title & mode badge
            g.fill(6, 6, 8, 22, ORANGE);
            g.fill(9, 6, 10, 22, accent);
            diamond(g, 19, 14, 5, accent);
            diamond(g, 19, 14, 3, SLATE_DEEP);
            diamond(g, 19, 14, 1, CERAMIC);
            ControlDeck.statusLed(g, 28, 12, accent, true);
            String cmdTxt = label("command");
            String relayTxt = label("relay");
            text(g, cmdTxt, 38, 10, CERAMIC);
            int relayX = 38 + font.width(cmdTxt) + 8;
            text(g, relayTxt, relayX, 10, DUSK);

            String coords = view.front().toShortString();
            int coordsLeft = 332 - font.width(coords);
            // Compact Chinese tactical mode pill (drawn only when cleanly clear of coordinates)
            String modeTag = blocked ? "警报" : (surge ? "强潮" : "常规");
            int pillW = font.width(modeTag) + 10;
            int pillX = relayX + font.width(relayTxt) + 8;
            if (pillX + pillW < coordsLeft - 6) {
                g.fill(pillX, 8, pillX + pillW, 20, withAlpha(accent, 34));
                g.renderOutline(pillX, 8, pillW, 12, withAlpha(accent, 150));
                center(g, modeTag, pillX + pillW / 2, 10, accent);
            }

            // Front coordinates & animated close button
            right(g, coords, 332, 10, DUSK);
            boolean closeOver = inside(x, y, 338, 4, 26, 23);
            float closeGlow = anim("close", closeOver, dtSec);
            int closeDip = ("close".equals(pressedId) && now < pressedUntilMs) ? 1 : 0;
            if (closeGlow > 0.02f) {
                g.fill(340, 6 + closeDip, 362, 23 + closeDip, withAlpha(CRIMSON, Math.round(54 * closeGlow)));
                g.renderOutline(340, 6 + closeDip, 22, 17, withAlpha(CRIMSON, Math.round(185 * closeGlow)));
            }
            center(g, "×", 351, 10 + closeDip, lerpColor(CERAMIC, CRIMSON, closeGlow));

            // Left holographic radar well (x=10..168, y=34..193)
            g.fillGradient(10, 34, 168, 193, 0xEC07121E, 0xF20A1929);
            g.renderOutline(10, 34, 158, 159, STEEL);
            drawCorners(g, 10, 34, 158, 159, 5, withAlpha(accent, 210));

            int pads = 0, selected = 0;
            for (var d : view.dots()) if (d.kind() == SITE) pads |= 1 << d.ammo();
            var firstWave = RaidForecast.wave(surge, (view.flags() & OFFWORLD) != 0, 1, pads);
            for (var contact : firstWave) selected |= 1 << contact.site();
            Dot hover = radar(g, view, 89, 113, 56, x, y, selected, surge || blocked);

            // Right mode toggle cards
            drawModeCard(g, "routine", 179, 84, false, inside(x, y, 179, 38, 84, 32), dtSec, now);
            drawModeCard(g, "surge", 269, 85, true, inside(x, y, 269, 38, 85, 32), dtSec, now);

            // Mission duration/timer strip
            g.fill(179, 75, 354, 88, 0xB8091523);
            g.fill(179, 75, 181, 88, surge ? ORANGE : CYAN);
            text(g, font.plainSubstrByWidth(label(surge ? "timer" : "duration"), 168), 185, 78, surge ? ORANGE : CYAN);

            // Telemetry readout card (sheets, turret readiness bar, ammo budget)
            g.fillGradient(179, 92, 354, 145, 0xD80B1828, 0xE208121E);
            g.renderOutline(179, 92, 175, 53, STEEL);
            boolean offworld = (view.flags() & OFFWORLD) != 0;
            String sheets = view.homeStock() == -2 || offworld
                ? Integer.toString(view.frontStock())
                : view.frontStock() + " / " + (view.homeStock() < 0 ? label("offline") : Integer.toString(view.homeStock()));
            statistic(g, 97, label("sheets"), sheets, (view.flags() & SUPPLY) == 0 ? CRIMSON : CERAMIC);
            statistic(g, 112, label("ready"), view.ready() + " / " + view.towers(), view.ready() == 0 ? ORANGE : CYAN);
            // Compact animated readiness bar underneath turret count
            ControlDeck.flowBar(g, 185, 123, 164, 4, view.ready(), Math.max(1, view.towers()),
                view.ready() == 0 ? ORANGE : CYAN, view.ready() > 0);
            statistic(g, 132, label("budget"), label("rounds", view.budget()), view.budget() > 0 ? CERAMIC : ORANGE);

            // Hint / blocking condition line
            String hint = blocked ? reason : label(view.ready() == 0 ? "manual" : "one");
            g.fill(180, 151, 183, 156, blocked ? CRIMSON : CYAN);
            text(g, font.plainSubstrByWidth(hint, 167), 186, 150, blocked ? CRIMSON : DUSK);

            // Launch action button
            boolean overLaunch = inside(x, y, 179, 166, 175, 26);
            String launchText;
            if (blocked) {
                launchText = label("wait");
            } else if (offworld) {
                String key = surge ? "launch5_offworld" : "launch3_offworld";
                if (net.minecraft.client.resources.language.I18n.exists("text.sencly.front." + key)) {
                    launchText = label(key);
                } else {
                    String base = label(surge ? "launch5" : "launch3");
                    launchText = surge ? base.replace("×3", "×5") : base.replace("×1", "×2");
                }
            } else {
                launchText = label(surge ? "launch5" : "launch3");
            }
            drawLaunchButton(g, 179, 166, 175, 26, launchText, surge ? ORANGE : CYAN, !blocked, overLaunch, dtSec, now);

            // Bottom telemetry & first-wave forecast deck (x=10..358, y=198..252)
            g.fillGradient(10, 198, 358, 252, 0xD8091523, 0xE807101C);
            g.renderOutline(10, 198, 348, 54, STEEL);
            g.fill(11, 221, 357, 222, LINE);

            if (hover != null) {
                String stock = hover.ammo() == AMMO_NONE
                    ? (net.minecraft.client.resources.language.I18n.exists("text.sencly.front.stock_energy")
                        ? label("stock_energy", hover.power())
                        : label("gun") + " / " + hover.power() + " FE")
                    : label("stock", hover.ammo(), hover.power());
                int stCol = hover.kind() == READY ? CYAN : (hover.kind() == OFFLINE ? DUSK : ORANGE);
                ControlDeck.statusLed(g, 15, 207, stCol, hover.kind() == READY);
                text(g, stock, 24, 206, stCol);
                String state = label(switch (hover.kind()) {
                    case READY -> "able";
                    case NO_AMMO -> "ammo";
                    case NO_POWER -> "power";
                    default -> "halt";
                });
                right(g, state, 352, 206, CERAMIC);
            } else {
                diamond(g, 17, 210, 2, ORANGE); text(g, label("pad"), 24, 206, DUSK);
                g.fill(53, 208, 58, 213, CYAN); text(g, label("gun"), 62, 206, DUSK);
                diamond(g, 92, 210, 2, PURPLE); text(g, label("you"), 99, 206, DUSK);
                String line = view.report().isEmpty() ? label("hover") : label("last", recap(view.report()));
                right(g, font.plainSubstrByWidth(line, 226), 353, 206, view.report().isEmpty() ? DUSK : CERAMIC);
            }

            if (firstWave.isEmpty()) {
                text(g, AlertText.text("lost").getString(), 16, 234, CRIMSON);
            } else {
                var eta = AlertText.text("first", RaidForecast.seconds(RaidForecast.FIRST));
                text(g, eta.append("  ").append(AlertText.unit(firstWave.getFirst().model(), firstWave.size())).getString(),
                    16, 226, ORANGE);
                right(g, AlertText.text("north").getString(), 352, 226, DUSK);
                int col = 0;
                for (var contact : firstWave) {
                    int index = contact.site();
                    if ((selected & (1 << index)) == 0) continue;
                    selected &= ~(1 << index);
                    int bx = 16 + col++ * 112;
                    g.fill(bx, 241, bx + 2, 246, ORANGE);
                    text(g, AlertText.bearing(RaidForecast.dx(index), RaidForecast.dz(index)).getString(), bx + 5, 239, CERAMIC);
                }
            }

            // Holographic aperture scanline sweeping downward during the 300ms entrance
            if (enter < 0.995f) {
                int scanY = Math.round(H * enter);
                int fadeA = Math.round(180 * (1f - enter));
                g.fill(2, scanY, W - 2, Math.min(H - 2, scanY + 2), withAlpha(accent, fadeA));
                g.fillGradient(2, Math.max(2, scanY - 12), W - 2, scanY, 0x00000000, withAlpha(accent, fadeA / 3));
            }

            g.pose().popPose();
        }
    }

    // ==================== Upgraded Live In-Game Tactical HUD Overlay ====================

    private static void cells(GuiGraphics g, int x, int y, int n, int color) {
        int total = Math.max(3, Math.min(5, n));
        int step = total > 3 ? 10 : 12;
        int w = total > 3 ? 8 : 10;
        for (int i = 0; i < total; i++) {
            int cx = x + i * step;
            g.fill(cx, y, cx + w, y + 5, 0xCC060E18);
            g.renderOutline(cx, y, w, 5, i < n ? withAlpha(color, 180) : STEEL);
            if (i < n) {
                g.fill(cx + 1, y + 1, cx + w - 1, y + 4, color);
                g.fill(cx + 1, y + 1, cx + w - 1, y + 2, withAlpha(CERAMIC, 120));
            }
        }
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var f = active;
        if (mc.level == null || mc.player == null || f == null || remaining <= 0 || mc.screen != null || mc.options.hideGui
            || !supportedClient(mc.level) || !mc.player.isAlive() || mc.player.isSpectator()
            || SenclyHooks.isCutsceneActive()
            || mc.player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(f.front())) > 1600) return;
        var g = event.getGuiGraphics();

        // Post-raid victory / aborted summary banner anchored safely below WorkshopBottleneckHud
        if (f.mode() != LIVE) {
            int accent = f.mode() == WON ? CYAN : ORANGE;
            String report = mc.font.plainSubstrByWidth(recap(f.report()), Math.max(120, g.guiWidth() - 40));
            int w = Math.max(156, mc.font.width(report) + 18);
            int h = 38;
            int[] pos = hudAnchor(g.guiWidth(), g.guiHeight(), w, h);
            int x = pos[0], y = pos[1];

            g.renderOutline(x - 1, y - 1, w + 2, h + 2, withAlpha(accent, 42));
            g.fillGradient(x, y, x + w, y + h, 0xEC0A1524, 0xF2060E18);
            g.renderOutline(x, y, w, h, STEEL);
            g.fill(x + 2, y + 1, x + w - 2, y + 2, 0x2AF2F4F7);
            g.fill(x + 2, y + 4, x + 4, y + h - 4, accent);
            g.fill(x + 1, y + h - 2, x + 1 + (w - 2) * remaining / 120, y + h - 1, accent);
            drawCorners(g, x, y, w, h, 4, accent);

            ControlDeck.statusLed(g, x + 8, y + 8, accent, true);
            text(g, label(f.mode() == WON ? "safe" : "over"), x + 17, y + 7, accent);
            right(g, f.spent() + " FE", x + w - 8, y + 7, DUSK);
            text(g, report, x + 9, y + 22, CERAMIC);
            return;
        }

        // Live raid tactical aerospace HUD anchored cleanly on mid-right (zero FTB Chunks / Jade / WorkshopBottleneckHud collision)
        int enemies = f.contacts();
        boolean pressure = (f.flags() & (CORE_FIRST | ARC_FIRST)) != 0;
        boolean critical = f.hull() <= 1 || pressure;
        int accent = critical ? CRIMSON : (enemies == 0 ? CYAN : ORANGE);

        int w = HUD_PANEL_W, h = HUD_PANEL_H;
        int[] pos = hudAnchor(g.guiWidth(), g.guiHeight(), w, h);
        int x = pos[0], y = pos[1];

        // Outer glow + aerospace glass card
        g.renderOutline(x - 1, y - 1, w + 2, h + 2, withAlpha(accent, critical ? 72 : 44));
        g.fillGradient(x, y, x + w, y + h, 0xE60A1524, 0xF0060E18);
        g.renderOutline(x, y, w, h, lerpColor(STEEL, accent, 0.36f));
        g.fill(x + 2, y + 1, x + w - 2, y + 2, 0x26F2F4F7);
        drawCorners(g, x, y, w, h, 5, accent);

        // Top countdown bar with ceramic leading tip
        g.fill(x + 2, y + 2, x + w - 2, y + 4, 0xCC060E18);
        int maxSec = enemies == 0 ? 10 : 30;
        int barW = Math.min(w - 4, Math.max(0, (w - 4) * f.seconds() / Math.max(1, maxSec)));
        if (barW > 0) {
            g.fill(x + 2, y + 2, x + 2 + barW, y + 4, accent);
            g.fill(Math.max(x + 2, x + 1 + barW), y + 2, x + 2 + barW, y + 4, CERAMIC);
        }

        // Compact live animated radar on left
        radar(g, f, x + 34, y + 40, 26, -20, -20, 0, enemies > 0 || critical);

        // Right telemetry strip
        int tx = x + 68;
        ControlDeck.statusLed(g, tx, y + 9, accent, true);
        text(g, label(f.waves() == 5 ? "surge" : "defend") + " " + f.wave() + "/" + f.waves(), tx + 8, y + 8, CERAMIC);
        right(g, f.seconds() + "s", x + w - 6, y + 8, accent);

        text(g, label(enemies == 0 ? "alarm" : "hostile", enemies), tx, y + 20, accent);

        // Shield & Hull segmented telemetry cells
        text(g, label("shield"), tx, y + 32, CYAN);
        cells(g, tx + 15, y + 33, f.shield(), CYAN);

        text(g, label("hull"), tx, y + 44, f.hull() <= 1 ? CRIMSON : ORANGE);
        cells(g, tx + 15, y + 45, f.hull(), f.hull() <= 1 ? CRIMSON : ORANGE);

        // Supply / ammo status clamped cleanly inside panel width
        String supply = label((f.flags() & SHORTAGE) != 0 ? "low"
            : f.towers() == 0 ? "hand" : f.ready() == 0 ? "halt" : "rounds", f.budget());
        int supplyCol = ((f.flags() & SHORTAGE) != 0 || (f.towers() > 0 && f.ready() == 0)) ? CRIMSON : DUSK;
        text(g, mc.font.plainSubstrByWidth(supply, w - 74), tx, y + 58, supplyCol);

        // Docked sub-telemetry banners below HUD (wave bearing preview / power pressure alert)
        int row = y + h + 2;
        if (enemies == 0) {
            var hits = f.dots().stream().filter(d -> d.kind() == SITE).toList();
            if (!hits.isEmpty()) {
                var hit = hits.get(Math.floorMod(mc.level.getGameTime() / 20L, hits.size()));
                String info = AlertText.bearing(hit.x(), hit.z()).append("  ")
                    .append(AlertText.unit(hit.ammo(), (int) hits.stream().filter(hitDot -> hitDot.ammo() == hit.ammo()).count()))
                    .getString();
                g.fillGradient(x, row, x + w, row + 14, 0xE60B1726, 0xEE07101C);
                g.renderOutline(x, row, w, 14, withAlpha(ORANGE, 145));
                g.fill(x + 1, row + 2, x + 3, row + 12, ORANGE);
                text(g, mc.font.plainSubstrByWidth(info, w - 10), x + 6, row + 3, ORANGE);
                row += 16;
            }
        }
        if (pressure) {
            String message = AlertText.text((f.flags() & CORE_FIRST) != 0 ? "core" : "close").getString();
            g.fillGradient(x, row, x + w, row + 14, 0xEA1E0D17, 0xEE10070D);
            g.renderOutline(x, row, w, 14, withAlpha(CRIMSON, 185));
            g.fill(x + 1, row + 2, x + 3, row + 12, CRIMSON);
            text(g, mc.font.plainSubstrByWidth(message, w - 10), x + 6, row + 3, CRIMSON);
        }
    }
}
