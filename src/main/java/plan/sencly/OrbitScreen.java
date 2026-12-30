package plan.sencly;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import static plan.sencly.ControlDeck.*;
import static plan.sencly.TeamTechScreen.AERO_CYAN;
import static plan.sencly.TeamTechScreen.AERO_ORANGE;

/** Full-screen interactive holographic Dyson & orbital ring console. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
final class OrbitScreen extends Screen {
    private static final int HOLO_BORDER = 0xFF27455E;
    private static final int EMERALD = 0xFF3BE8B0;
    private static final int ALERT_RED = 0xFFFF5268;
    private static final float OPEN_DURATION_MS = 300f;
    private static final float CLOSE_DURATION_MS = 190f;

    // Non-blocking holographic aperture collapse effect rendered smoothly for 190ms on close
    private static long closeFxStartMs = -1L;

    private final ControlDeck ui = new ControlDeck();
    private final BlockPos machine = FxSounds.Client.target(OrbitalUnit.class);
    private CompoundTag data;
    private OrbitView.Track track;
    private OrbitDial dial;

    // Reflection-contracted fields (preserved verbatim for OrbitTrial / ConsoleTrial!)
    private int tab, chosen, support = -1, confirm = -1, confirmUntil, ticks, expire;
    private int requested = -1, requestUntil;
    private int radius, tilt, phase, target;
    private boolean extend, auto;
    private String message = "";

    // Holographic animation & interactive viewport camera state
    private long openedAt;
    private long lastFrameMs;
    private float dockIndicatorPos;
    private final Map<Integer, Float> btnAnim = new HashMap<>();
    private int pressedId = -1;
    private long pressedUntilMs;

    private double viewZoom = 1.0, targetZoom = 1.0;
    private double panX = 0.0, panY = 0.0, targetPanX = 0.0, targetPanY = 0.0;
    private double viewPitch = 0.42, targetPitch = 0.42;
    private double viewYaw = 0.0, targetYaw = 0.0;
    private boolean draggingCanvas;
    private int dragButton;
    private double lastDragX, lastDragY;
    private long lastEmptyClickAt;

    private static Component tr(String key, Object... args) {
        return Component.translatable("orbit.sencly." + key, args);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        closeFxStartMs = -1L;
    }

    /** Smooth 190ms reverse holographic aperture collapse after closing OrbitScreen (zero input lag!). */
    @SubscribeEvent
    public static void renderCloseEffect(RenderGuiEvent.Post event) {
        if (closeFxStartMs < 0) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null) {
            closeFxStartMs = -1L;
            return;
        }
        long elapsed = Util.getMillis() - closeFxStartMs;
        if (elapsed < 0 || elapsed >= (long) CLOSE_DURATION_MS) {
            closeFxStartMs = -1L;
            return;
        }
        float p = elapsed / CLOSE_DURATION_MS;
        float t = 1f - easeInCubic(p);
        GuiGraphics g = event.getGuiGraphics();
        int sw = g.guiWidth(), sh = g.guiHeight();
        int halfH = Math.max(1, Math.round((sh / 2f) * t));
        int apTop = sh / 2 - halfH;
        int apBot = sh / 2 + halfH;
        g.fill(0, apTop, sw, apBot, withAlpha(0x050D19, Math.round(150 * t)));
        float intensity = Math.min(1f, (1f - t) * 2.0f + 0.25f) * t;
        int cyan = withAlpha(AERO_CYAN, Math.round(230 * intensity));
        int orange = withAlpha(AERO_ORANGE, Math.round(220 * intensity));
        int glow = withAlpha(AERO_CYAN, Math.round(64 * intensity));
        g.fill(0, apTop - 1, sw, apTop + 1, cyan);
        g.fill(sw / 2 - 56, apTop - 1, sw / 2 + 56, apTop + 1, orange);
        g.fillGradient(0, Math.max(0, apTop - 8), sw, apTop, 0x003CE6F2, glow);
        g.fill(0, apBot - 1, sw, apBot + 1, cyan);
        g.fill(sw / 2 - 56, apBot - 1, sw / 2 + 56, apBot + 1, orange);
        g.fillGradient(0, apBot, sw, Math.min(sh, apBot + 8), glow, 0x003CE6F2);
    }

    static void receive(CompoundTag data) {
        var mc = Minecraft.getInstance();
        if (data.getBoolean("Open")) {
            closeFxStartMs = -1L;
            mc.setScreen(new OrbitScreen(data));
        } else if (mc.screen instanceof OrbitScreen view && view.data.getUUID("Session").equals(data.getUUID("Session"))) {
            view.apply(data);
        }
    }

    private OrbitScreen(CompoundTag packet) {
        super(tr("title"));
        this.tab = packet.getInt("Kind");
        this.dockIndicatorPos = tab;
        this.openedAt = Util.getMillis();
        this.lastFrameMs = openedAt;
        apply(packet);
    }

    private void apply(CompoundTag t) {
        // A poll for the old layer can be in flight while the player clicks through several layers.
        if (requested >= 0 && requested != t.getInt("Ring")) return;
        requested = -1;
        var next = OrbitView.Track.read(t);
        boolean change = track == null || track.id() != next.id();
        boolean grid = change || track.count() != next.count();
        // Each group of fields is submitted independently. Polls and unrelated acknowledgements
        // must not erase a local quota while an inclination or team project is being edited.
        if (grid || radius == track.radius() && tilt == track.tilt() && phase == track.longitude()) {
            radius = next.radius();
            tilt = next.tilt();
            phase = next.longitude();
        }
        if (change || auto == data.getBoolean("Auto") && target == data.getInt("Target")) {
            auto = t.getBoolean("Auto");
            target = t.getInt("Target");
        }
        target = Math.min(target, next.capacity());
        if (change || extend == data.getBoolean("Extend")) extend = t.getBoolean("Extend");
        if (grid) {
            chosen = Math.clamp(t.getInt("Work"), 0, next.count() - 1);
            support = t.getInt("Work") < 0 ? -1 : t.getInt("Support");
            confirm = -1;
            expire = 0;
            if (dial != null) dial = new OrbitDial(width, height, next.count());
        } else if (confirm == 7 && !Objects.equals(track.vertices().get(chosen), next.vertices().get(chosen))
                || confirm == 8 && track.sails() != next.sails()) {
            confirm = -1;
        }
        var root = next.vertices().get(support);
        if (root == null || !root.complete() || next.vertices().containsKey(chosen)) support = -1;
        track = next;
        data = t;
        var status = t.getString("Notice");
        if (!status.isBlank()) {
            message = status;
            expire = ticks + 64;
            confirm = -1;
        }
    }

    @Override protected void init() {
        dial = new OrbitDial(width, height, track.count());
        clampPan();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() {
        closeFxStartMs = Util.getMillis();
        ControlDeck.click(machine);
        super.onClose();
    }

    private void send(int code, int ring, int a, int b, int c) {
        PacketDistributor.sendToServer(new OrbitNet.Edit(data.getUUID("Session"), data.getLong("Revision"), code, ring, a, b, c));
    }

    private void command(int code, int a, int b, int c) { send(code, track.id(), a, b, c); }

    @Override public void tick() {
        if (++ticks >= requestUntil) requested = -1;
        if (ticks >= confirmUntil) confirm = -1;
        if (ticks % 20 == 0) send(0, requested < 0 ? track.id() : requested, 0, 0, 0);
        if (ticks > 11980) onClose();
    }

    // ---- Contracted Hit Testing & Coordinate Queries ----

    int buttonAt(double x, double y) { return ui.hit(x - dial.left, y - dial.top); }

    int socketX(int index) { return (int) Math.round(dial.left + dial.viewX(index, panX, viewZoom)); }

    int socketY(int index) { return (int) Math.round(dial.top + dial.viewY(index, panY, viewZoom)); }

    private int anchor(int socket) {
        var node = track.vertices().get(socket);
        if (node != null) return node.anchor();
        if (socket == chosen && support >= 0) return support;
        int best = -1, d = track.count();
        for (var other : track.vertices().values()) {
            int gap = DysonMath.span(other.socket(), socket, track.count());
            if (gap < d && other.complete()) { d = gap; best = other.socket(); }
        }
        return best;
    }

    private int span(int socket, int base) { return base < 0 ? 0 : DysonMath.span(socket, base, track.count()); }

    private int cost(int socket, int base) {
        var node = track.vertices().get(socket);
        return node == null ? DysonMath.structureCost(track.radius(), span(socket, base), track.built()) : node.cost();
    }

    private int reach() { return Math.max(4, track.count() / 8); }
    private boolean linked() { return data.getInt("Linked") == track.id(); }

    private int layer(int id) {
        if (id >= 30 && id < 90) return id - 30;
        return Math.floorMod((requested < 0 ? track.id() : requested) + (id == 13 ? -1 : 1), data.getInt("Choices"));
    }

    private boolean insideCanvas(double lx, double ly) {
        return inside(lx, ly, dial.canvasLeft(), dial.canvasTop(), dial.canvasWidth(), dial.canvasHeight());
    }

    private void clampPan() {
        double maxPan = Math.max(0.0, dial == null ? 0.0 : dial.radius * Math.max(0.0, targetZoom - 0.85));
        targetPanX = Math.clamp(targetPanX, -maxPan, maxPan);
        targetPanY = Math.clamp(targetPanY, -maxPan, maxPan);
    }

    private void resetViewCamera() {
        targetZoom = 1.0;
        targetPanX = 0.0;
        targetPanY = 0.0;
        targetPitch = 0.42;
        targetYaw = 0.0;
    }

    // ---- Input Handling ----

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE && confirm >= 0) {
            confirm = -1;
            ControlDeck.click(machine);
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            int step = (mods & GLFW.GLFW_MOD_SHIFT) == 0 ? 1 : -1;
            return activate(10 + Math.floorMod(tab + step, OrbitDial.TAB_COUNT), 0);
        }
        if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            return activate(key == GLFW.GLFW_KEY_PAGE_UP ? 13 : 14, 0);
        }
        if (tab == 1 && (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT)) {
            return activate(key == GLFW.GLFW_KEY_LEFT ? 18 : 19, 0);
        }
        if (key == GLFW.GLFW_KEY_R || key == GLFW.GLFW_KEY_HOME) {
            resetViewCamera();
            ControlDeck.click(machine);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy == 0) return super.mouseScrolled(x, y, dx, dy);
        double lx = x - dial.left, ly = y - dial.top;
        // Preserve layer-bar wheel switching verbatim (checked by OrbitTrial!)
        if (inside(lx, ly, 8, 22, dial.formX - 22, 17)) {
            return activate(dy > 0 ? 13 : 14, 0);
        }
        // Smooth zoom inside the central holographic orbital viewport
        if (insideCanvas(lx, ly)) {
            double factor = dy > 0 ? 1.12 : (1.0 / 1.12);
            targetZoom = Math.clamp(targetZoom * factor, 0.78, 2.20);
            if (targetZoom <= 1.02 && targetZoom >= 0.96) {
                targetPanX *= 0.4;
                targetPanY *= 0.4;
            }
            clampPan();
            return true;
        }
        return super.mouseScrolled(x, y, dx, dy);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        int id = buttonAt(x, y);
        if (id >= 0) {
            pressedId = id;
            pressedUntilMs = Util.getMillis() + 120;
            return activate(id, button);
        }
        double lx = x - dial.left, ly = y - dial.top;
        int socket = dial.socketTransformed(lx, ly, panX, panY, viewZoom);
        if (socket >= 0) {
            if (button == 1) {
                var v = track.vertices().get(socket);
                support = v != null && v.complete() && socket != chosen ? socket : -1;
            } else {
                chosen = socket;
                support = -1;
                tab = 1;
            }
            confirm = -1;
            ControlDeck.click(machine);
            return true;
        }
        if (insideCanvas(lx, ly)) {
            long now = Util.getMillis();
            if (button == 0 && now - lastEmptyClickAt < 320) {
                resetViewCamera();
                ControlDeck.click(machine);
                lastEmptyClickAt = 0;
                return true;
            }
            if (button == 0) lastEmptyClickAt = now;
            draggingCanvas = true;
            dragButton = button;
            lastDragX = x;
            lastDragY = y;
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (draggingCanvas) {
            double moveX = x - lastDragX;
            double moveY = y - lastDragY;
            lastDragX = x;
            lastDragY = y;
            if (dragButton == 0 && targetZoom > 1.05) {
                targetPanX += moveX;
                targetPanY += moveY;
                clampPan();
            } else {
                // Smooth 3D inspection of the projected orbital inclination plane
                targetYaw += moveX * 0.014;
                targetPitch = Math.clamp(targetPitch + moveY * 0.014, -1.15, 1.15);
            }
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        draggingCanvas = false;
        return super.mouseReleased(x, y, button);
    }

    private boolean activate(int id, int button) {
        if (id == 99) {
            onClose();
            return true;
        }
        ControlDeck.click(machine);
        if (id == 13 || id == 14 || (id >= 30 && id < 90)) {
            requested = layer(id);
            requestUntil = ticks + 60;
            confirm = -1;
            send(0, requested, 0, 0, 0);
            return true;
        }
        // Never apply an action to a different layer while waiting for its snapshot.
        if (requested >= 0 && (id < 10 || id == 29)) return true;
        if ((id == 7 || id == 8) && confirm != id) {
            confirm = id;
            confirmUntil = ticks + 100;
            return true;
        }
        confirm = -1;
        switch (id) {
            case 0, 1, 2, 3, 5, 6, 7, 8, 9 -> {
                if (id == 0) tab = 0;
                else if (id == 2) command(2, radius, tilt, phase);
                else if (id == 3) command(3, chosen, support, extend ? 1 : 0);
                else command(id, chosen, 0, 0);
            }
            case 4 -> command(4, target, auto ? 1 : 0, 0);
            case 29 -> command(10, data.getCompound("Machine").getBoolean("Photons") ? 0 : 1, 0, 0);
            case 28 -> OrbitalPreferences.cycle();
            case 10, 11, 12 -> tab = id - 10;
            case 15 -> auto = !auto;
            case 16 -> extend = !extend;
            case 17 -> support = -1;
            case 18, 19 -> {
                chosen = Math.floorMod(chosen + (id == 18 ? -1 : 1), track.count());
                support = -1;
            }
            case 20, 21, 22, 23, 24, 25, 26, 27 -> {
                int step = (id % 2 == 0 ? -1 : 1) * (hasShiftDown() ? 8 : 1);
                int center = DysonMath.nominalRadius(track.id());
                switch ((id - 20) / 2) {
                    case 0 -> radius = Math.clamp(radius + step, center - 16, center + 16);
                    case 1 -> tilt = Math.clamp(tilt + step * 3, -90, 90);
                    case 2 -> phase = Math.floorMod(phase + step * 5, 360);
                    case 3 -> target = Math.clamp(target + step * (button == 1 ? 1 : 8), 0, track.capacity());
                }
            }
        }
        return true;
    }

    // ---- Holographic Color, Easing & Animated Control Primitives ----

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

    private float animBtn(int id, boolean active, float dtSec) {
        float cur = btnAnim.getOrDefault(id, 0f);
        float next = active ? Math.min(1f, cur + dtSec * 10.5f) : Math.max(0f, cur - dtSec * 7.0f);
        btnAnim.put(id, next);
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
            g.fill(x + w - 5, y, x + w, y + 1, cornerTick);
            g.fill(x + w - 1, y, x + w, y + 5, cornerTick);
            g.fill(x, y + h - 5, x + 1, y + h, cornerTick);
            g.fill(x, y + h - 1, x + 5, y + h, cornerTick);
        }
    }

    /** Tactile holographic button registering its exact hit box in ui for buttonAt()/OrbitTrial. */
    private void holoKey(GuiGraphics g, int id, int x, int y, int w, int h, Component label,
            int accent, boolean selected, boolean pulseHighlight, int mx, int my, float dtSec, float pulse) {
        ui.region(id, x, y, w, h);
        boolean armed = confirm == id;
        Component text = armed ? tr("confirm") : label;
        int col = armed ? ALERT_RED : accent;
        boolean over = inside(mx, my, x, y, w, h);
        float glow = animBtn(id, over || selected || armed, dtSec);
        int dip = (pressedId == id && Util.getMillis() < pressedUntilMs) ? 1 : 0;
        int by = y + dip;

        int fillTop;
        int fillBot;
        int border;
        if (armed) {
            fillTop = lerpColor(0xE036131D, 0xF4561828, pulse);
            fillBot = 0xE81C0A12;
            border = lerpColor(ALERT_RED, AMBER, pulse);
        } else if (pulseHighlight) {
            fillTop = lerpColor(0xDC1B2230, 0xF02B2A26, Math.max(glow, pulse * 0.65f));
            fillBot = 0xE00C1522;
            border = lerpColor(withAlpha(AERO_ORANGE, 175), ICE, Math.max(glow * 0.6f, pulse * 0.45f));
        } else {
            fillTop = lerpColor(selected ? 0xE615304A : 0xD40F1F32, 0xF01C3B58, glow);
            fillBot = lerpColor(selected ? 0xE60B1C2E : 0xD4081320, 0xF010253A, glow);
            border = lerpColor(selected ? col : withAlpha(col, 145), ICE, glow * 0.55f);
        }

        drawHoloPlate(g, x, by, w, h, fillTop, fillBot, border, (selected || armed || pulseHighlight || glow > 0.3f) ? col : 0);
        if (armed || pulseHighlight) {
            g.renderOutline(x - 1, by - 1, w + 2, h + 2, withAlpha(armed ? ALERT_RED : AERO_ORANGE, Math.round(70 + 95 * pulse)));
        }
        if (glow > 0.1f) {
            int sweepX = x + 2 + (int) ((Util.getMillis() / 15L) % Math.max(1, w + 18)) - 12;
            int s0 = Math.max(x + 2, sweepX), s1 = Math.min(x + w - 2, sweepX + 10);
            if (s0 < s1) g.fill(s0, by + 1, s1, by + h - 1, withAlpha(ICE, Math.round(22 * glow)));
            int half = Math.round((w - 6) * 0.5f * glow);
            int mid = x + w / 2;
            g.fill(mid - half, by + h - 2, mid + half, by + h - 1, col);
        }
        int ink = armed ? lerpColor(ICE, AMBER, pulse * 0.4f) : lerpColor(selected ? ICE : col, ICE, glow * 0.75f);
        center(g, text, x + 2, by + Math.max(1, (h - font.lineHeight) / 2), w - 4, ink);
        if (over && font.width(text) > w - 4) ui.hover = text;
    }

    private void key(GuiGraphics g, int id, int x, int compactY, int w, Component label, int color,
            boolean pulseHighlight, int mx, int my, float dtSec, float pulse) {
        holoKey(g, id, x, dial.row(compactY), w, dial.buttonHeight(), label, color, false, pulseHighlight, mx, my, dtSec, pulse);
    }

    private void pair(GuiGraphics g, int id, int y, String text, int color, boolean right,
            boolean selected, boolean pulseHighlight, int mx, int my, float dtSec, float pulse) {
        int half = (dial.formWidth - 3) / 2;
        int x = dial.formX + (right ? half + 3 : 0);
        int w = right ? dial.formWidth - half - 3 : half;
        holoKey(g, id, x, dial.row(y), w, dial.buttonHeight(), tr(text), color, selected, pulseHighlight, mx, my, dtSec, pulse);
    }

    private void setting(GuiGraphics g, int field, int y, String text, int value, String suffix,
            int mx, int my, float dtSec, float pulse) {
        int x = dial.formX, minus = x + dial.formWidth * 61 / 147, b = dial.buttonHeight() + 1;
        int plus = x + dial.formWidth - b, base = dial.row(y) + (b - 10) / 2;
        ui.text(tr(text), x, base, minus - x - 3, FAINT);
        holoKey(g, 20 + field * 2, minus, dial.row(y), b, dial.buttonHeight(), num("−"), AERO_CYAN, false, false, mx, my, dtSec, pulse);
        center(g, num(value + suffix), minus + b + 2, base, plus - minus - b - 4, ICE);
        holoKey(g, 21 + field * 2, plus, dial.row(y), b, dial.buttonHeight(), num("+"), AERO_CYAN, false, false, mx, my, dtSec, pulse);
    }

    /** Travelling luminous progress flow bar inside measured portion. */
    private void flow(GuiGraphics g, int x, int y, int width, int value, int capacity, int color, boolean active) {
        if (width <= 0) return;
        g.fill(x, y, x + width, y + 4, 0xCC060E18);
        g.renderOutline(x, y, width, 4, 0x662C4B66);
        int length = pixels(width - 2, value, Math.max(1, capacity));
        if (length > 0) {
            g.fill(x + 1, y + 1, x + 1 + length, y + 3, color);
        }
        int end = x + 1 + length;
        if (!active || end - (x + 1) < 3) return;
        int head = (int) ((Util.getMillis() / 22 + y) % (end - x + 18)) + x - 4;
        for (int i = 0; i < 4; i++) {
            int from = Math.max(x + 1, head - i * 3), to = Math.min(end, head - i * 3 + 3);
            if (from < to) g.fill(from, y + 1, to, y + 3, ((160 - i * 38) << 24) | 0xFFFFFF);
        }
    }

    private static void drawModeGlyph(GuiGraphics g, int idx, int x, int y, int col) {
        if (idx == 0) { // Orbital ellipse icon (7x7)
            g.fill(x + 1, y + 1, x + 6, y + 2, withAlpha(col, 180));
            g.fill(x, y + 2, x + 1, y + 5, col);
            g.fill(x + 6, y + 2, x + 7, y + 5, col);
            g.fill(x + 1, y + 5, x + 6, y + 6, withAlpha(col, 180));
            g.fill(x + 3, y + 3, x + 4, y + 4, AERO_ORANGE);
        } else if (idx == 1) { // Structural truss / node icon (7x7)
            g.fill(x, y, x + 2, y + 2, col);
            g.fill(x + 5, y, x + 7, y + 2, col);
            g.fill(x + 2, y + 1, x + 5, y + 2, withAlpha(col, 170));
            g.fill(x + 3, y + 2, x + 4, y + 5, withAlpha(col, 170));
            g.fill(x + 2, y + 5, x + 5, y + 7, col);
        } else { // Optical beam receiver icon (7x7)
            g.fill(x + 3, y, x + 4, y + 4, AERO_ORANGE);
            g.fill(x + 1, y + 3, x + 6, y + 4, col);
            g.fill(x, y + 4, x + 7, y + 5, withAlpha(col, 190));
            g.fill(x + 2, y + 5, x + 5, y + 7, col);
        }
    }

    // ---- Top Header & Layer Selector Strip ----

    private void renderHeaderAndLayers(GuiGraphics g, int mx, int my, float dtSec, float pulse) {
        // Left-aligned compact title
        g.fill(8, 5, 11, 17, AERO_ORANGE);
        g.fill(12, 5, 13, 17, AERO_CYAN);
        ui.text(title, 17, 7, Math.max(70, dial.formX - 96), ICE);

        // Compact active-layer telemetry pill next to title when space allows
        if (dial.formX >= 220) {
            String badge = "第 " + (track.id() + 1) + " 层 · " + (track.online() ? "在线" : "停机");
            int bw = font.width(badge) + 12;
            int bx = dial.formX - 14 - bw;
            int bCol = track.online() ? EMERALD : FAINT;
            drawHoloPlate(g, bx, 5, bw, 13, 0xCC0A1828, 0xCC060E18, withAlpha(bCol, 155), 0);
            g.fill(bx + 2, 7, bx + 4, 15, bCol);
            center(g, Component.literal(badge), bx + 5, 7, bw - 7, bCol);
        }

        // Layer selector strip above the orbital canvas (preserves IDs 13, 14, 30+i & OrbitDial.layerX!)
        int count = data.getInt("Choices");
        holoKey(g, 13, 8, 23, 16, 15, num("◀"), AERO_CYAN, false, false, mx, my, dtSec, pulse);
        holoKey(g, 14, dial.formX - 30, 23, 16, 15, num("▶"), AERO_CYAN, false, false, mx, my, dtSec, pulse);
        ui.text(tr("tab_0"), 27, 26, 22, FAINT);
        for (int i = 0; i < count; i++) {
            int lx = dial.layerX(i, count);
            int end = dial.layerX(i + 1, count) - 2;
            boolean active = i == track.id();
            boolean pending = i == requested;
            int col = pending ? AMBER : active ? AERO_CYAN : i == data.getInt("Linked") ? BLUE : FAINT;
            holoKey(g, 30 + i, lx, 23, end - lx, 15, num(i + 1), col, active, pending, mx, my, dtSec, pulse);
        }

        // Right glass inspector header & Bind / Online controls
        int ix = dial.formX - 4, iw = dial.formWidth + 8;
        int iy = 3, ih = dial.height - 39;
        drawHoloPlate(g, ix, iy, iw, ih, 0xDE0B1727, 0xEA060F1B, withAlpha(AERO_CYAN, 145), AERO_CYAN);
        g.fill(ix + 2, iy + 1, ix + 44, iy + 3, AERO_ORANGE);
        g.fill(ix + 46, iy + 1, ix + iw - 2, iy + 2, withAlpha(AERO_CYAN, 180));

        // Top-right inspector title + Close X (id 99)
        String inspectorTitle = switch (tab) {
            case 0 -> "轨道参数与帆群";
            case 1 -> "壳层节点施工";
            default -> "光路效率与输出";
        };
        g.fill(dial.formX, 8, dial.formX + 2, 16, AERO_ORANGE);
        fit(g, Component.literal(inspectorTitle), dial.formX + 6, 8, dial.formWidth - 26, ICE);
        holoKey(g, 99, dial.formX + dial.formWidth - 15, 5, 15, 14, Component.literal("✕"), ROSE, false, false, mx, my, dtSec, pulse);

        // Bind & Online/Stop buttons (IDs 1 & 5)
        int half = (dial.formWidth - 3) / 2;
        holoKey(g, 1, dial.formX, 23, half, 15, tr(linked() ? "bound" : "link"),
            linked() ? EMERALD : AERO_ORANGE, linked(), !linked(), mx, my, dtSec, pulse);
        holoKey(g, 5, dial.formX + half + 3, 23, dial.formWidth - half - 3, 15,
            tr(track.online() ? "stop" : "start"), track.online() ? FAINT : EMERALD, false, false, mx, my, dtSec, pulse);
        g.fill(dial.formX, 42, dial.formX + dial.formWidth, 43, withAlpha(HOLO_BORDER, 180));
    }

    // ---- Right Glass Inspector Tab Contents ----

    private void renderOrbitTab(GuiGraphics g, int mx, int my, float dtSec, float pulse) {
        int x = dial.formX, w = dial.formWidth;
        boolean shapeDirty = radius != track.radius() || tilt != track.tilt() || phase != track.longitude();
        boolean sailDirty = target != data.getInt("Target") || auto != data.getBoolean("Auto");

        setting(g, 0, 48, "radius", radius, "", mx, my, dtSec, pulse);
        setting(g, 1, 64, "tilt", tilt, "°", mx, my, dtSec, pulse);
        setting(g, 2, 80, "phase", phase, "°", mx, my, dtSec, pulse);
        key(g, 2, x, 96, w, tr("draw"), shapeDirty ? AERO_ORANGE : AERO_CYAN, shapeDirty, mx, my, dtSec, pulse);
        g.fill(x, dial.row(114), x + w, dial.row(114) + 1, withAlpha(HOLO_BORDER, 165));

        setting(g, 3, 119, "quota", target, "", mx, my, dtSec, pulse);
        pair(g, 15, 136, auto ? "auto" : "manual", auto ? AERO_CYAN : FAINT, false, auto, false, mx, my, dtSec, pulse);
        pair(g, 4, 136, "order", AERO_ORANGE, true, false, sailDirty, mx, my, dtSec, pulse);

        long expiry = data.getLong("Expiry");
        int forecast = DysonMath.raw(track.radius(), data.getInt("Light"), Math.max(0, target - track.sails()), 0, 0);
        ui.text(tr("life", data.getLong("Lifetime") / 1200,
            expiry == Long.MAX_VALUE ? "–" : Math.max(0, (expiry - minecraft.level.getGameTime()) / 1200), forecast),
            x, dial.row(155), w, FAINT);
        key(g, 8, x, 170, w, tr("recover"), ROSE, false, mx, my, dtSec, pulse);

        // Tall screen live ring summary card below controls (zero clutter on compact screens!)
        renderInspectorSummaryCard(g, x, dial.row(170) + dial.buttonHeight() + 8, w);
    }

    private void renderStructureTab(GuiGraphics g, int mx, int my, float dtSec, float pulse) {
        int x = dial.formX, w = dial.formWidth, b = dial.buttonHeight() + 1;
        holoKey(g, 18, x, dial.row(49), b, dial.buttonHeight(), num("◀"), AERO_CYAN, false, false, mx, my, dtSec, pulse);
        center(g, tr("node", chosen + 1, track.count()), x + b + 3, dial.row(49) + (b - 10) / 2, w - b * 2 - 6, ICE);
        holoKey(g, 19, x + w - b, dial.row(49), b, dial.buttonHeight(), num("▶"), AERO_CYAN, false, false, mx, my, dtSec, pulse);

        var vertex = track.vertices().get(chosen);
        int base = anchor(chosen), sp = span(chosen, base), bill = cost(chosen, base);
        boolean blocked = vertex == null && !track.vertices().isEmpty() && (base < 0 || sp > reach());
        ui.text(tr("support", base < 0 ? "–" : base + 1, sp), x, dial.row(69), w, blocked ? ALERT_RED : BLUE);
        int made = vertex == null ? 0 : vertex.paid();
        int delta = made == bill ? 0 : DysonMath.raw(track.radius(), data.getInt("Light"), 0, 1, base < 0 ? 0 : 1);
        ui.text(blocked ? tr("reach", reach()) : tr("cost", made, bill, delta), x, dial.row(82), w, blocked ? ALERT_RED : AMBER);
        int current = data.getInt("Work");
        flow(g, x, dial.row(94), w, made, bill, AERO_CYAN, current == chosen && track.online());

        pair(g, 16, 102, extend ? "extend" : "single", extend ? AERO_CYAN : FAINT, false, extend, false, mx, my, dtSec, pulse);
        pair(g, 3, 102, "assign", AERO_ORANGE, true, false, !blocked && (vertex == null || !vertex.complete()) && current != chosen, mx, my, dtSec, pulse);
        ui.text(tr("work", current < 0 ? "–" : current + 1, vertex == null || !vertex.complete() ? "–" : vertex.health() / 10 + "%"),
            x, dial.row(121), w, ICE);
        pair(g, 9, 135, "cancel", FAINT, false, false, false, mx, my, dtSec, pulse);
        pair(g, 6, 135, "repair", EMERALD, true, false, vertex != null && vertex.complete() && vertex.health() < 800, mx, my, dtSec, pulse);
        key(g, 7, x, 152, w, tr("refund", vertex == null ? 0 : vertex.refund()), ROSE, false, mx, my, dtSec, pulse);
        ui.text(tr("hint"), x, dial.row(173), w, withAlpha(AERO_CYAN, 200));

        renderInspectorSummaryCard(g, x, dial.row(173) + 14, w);
    }

    private void renderOpticsTab(GuiGraphics g, int mx, int my, float dtSec, float pulse) {
        int x = dial.formX, w = dial.formWidth;
        var path = data.getIntArray("Path");
        var unit = data.getCompound("Machine");
        for (int i = 0; i < path.length; i++) {
            int y = dial.row(51 + 14 * i);
            ui.text(tr("factor_" + i), x, y, 62, FAINT);
            flow(g, x + 63, y + 3, w - 104, path[i], 1000, i == 6 ? EMERALD : AERO_CYAN, unit.getInt("Input") > 0);
            ui.text(num(path[i] / 10.0 + "%"), x + w - 38, y, 38, i == 6 ? AERO_CYAN : ICE);
            if (inside(mx, my, x, y - 2, w, 13)) ui.hover = tr("optics_" + i);
        }
        ui.text(tr("split", unit.getInt("Peers"), unit.getInt("Input")), x, dial.row(151), w, AMBER);
        ui.text(tr("output", unit.getInt("Output"), unit.getInt("Lens") / 20), x, dial.row(164), w, EMERALD);
        if (data.getInt("Kind") == 2) {
            boolean focused = unit.getBoolean("Photons");
            key(g, 29, x, 175, w, tr(focused ? "mode_beam" : "mode_power", unit.getInt("Progress")),
                focused ? AERO_CYAN : EMERALD, false, mx, my, dtSec, pulse);
        } else {
            ui.text(tr(data.getBoolean("Relay") ? "relay" : "no_relay"), x, dial.row(177), w, AERO_CYAN);
        }
        renderInspectorSummaryCard(g, x, dial.row(175) + dial.buttonHeight() + 8, w);
    }

    /** Extra live Dyson telemetry card shown inside right inspector when vertical height permits (e.g. 640×360). */
    private void renderInspectorSummaryCard(GuiGraphics g, int x, int y, int w) {
        int maxBot = dial.height - 40;
        int availH = maxBot - y;
        if (availH < 34) return;
        int h = Math.min(availH, 48);
        drawHoloPlate(g, x, y, w, h, 0xCC071220, 0xD8050C16, withAlpha(HOLO_BORDER, 170), AERO_CYAN);
        int built = track.built();
        int totalSlots = Math.max(1, track.count());
        int pct = built * 100 / totalSlots;
        fit(g, Component.literal("戴森环实时遥测"), x + 6, y + 4, w - 50, FAINT);
        String pStr = pct + "%";
        g.drawString(font, pStr, x + w - font.width(pStr) - 6, y + 4, EMERALD, false);
        flow(g, x + 6, y + 15, w - 12, built, totalSlots, EMERALD, track.online() && built > 0);
        fit(g, Component.literal("本层发电 " + data.getInt("Power") + " FE/t"), x + 6, y + 23, w - 12, AERO_CYAN);
        if (h >= 42) {
            fit(g, Component.literal("在轨帆 " + track.sails() + "/" + track.capacity() + " · 节点 " + built + "/" + totalSlots),
                x + 6, y + 34, w - 12, AMBER);
        }
    }

    // ---- Footer Telemetry Bar & Centered Bottom Mode Dock ----

    private void renderFooterAndBottomDock(GuiGraphics g, int mx, int my, float dtSec, float pulse) {
        int w = dial.width, h = dial.height;
        var unit = data.getCompound("Machine");

        // Slim telemetry & status row directly above the centered bottom dock
        int stripY = h - 34;
        int leftW = Math.max(90, dial.formX - 18);
        flow(g, 8, stripY, leftW, unit.getInt("FE"), Math.max(1, unit.getInt("Cap")), AERO_CYAN,
            unit.getInt("Input") > 0 || unit.getInt("Output") > 0);
        ui.text(tr("stock", unit.getInt("Fuel"), unit.getInt("FE"), unit.getInt("Progress")),
            8, stripY + 5, leftW, ICE);

        var status = confirm >= 0 ? tr("confirm_hint")
            : requested >= 0 ? tr("waiting", requested + 1)
            : expire > ticks ? tr(message)
            : data.getBoolean("Old") ? tr("legacy")
            : !unit.getBoolean("Sky") ? tr("blocked")
            : !linked() ? tr("bind_first")
            : unit.getBoolean("Photons")
                ? tr(unit.getBoolean("Full") ? "beam_full" : unit.getInt("Lens") == 0 && unit.getInt("Fuel") == 0 ? "beam_lens" : "beam_collect")
                : tr("cargo");
        int stCol = confirm >= 0 ? ALERT_RED : requested >= 0 || expire > ticks ? AMBER : FAINT;
        ui.text(status, dial.formX, stripY + 2, dial.formWidth, stCol);

        // Centered Bottom Mode Dock (preserves Tab IDs 10, 11, 12!)
        int dockH = h >= 270 ? 22 : 19;
        int dockY = h - dockH - 2;
        int tabW = w < 350 ? 42 : w < 440 ? 54 : 70;
        int gap = 3, pad = 3;
        int dockW = tabW * OrbitDial.TAB_COUNT + gap * (OrbitDial.TAB_COUNT - 1) + pad * 2;
        int dockX = (w - dockW) / 2;

        g.fill(dockX - 1, dockY - 1, dockX + dockW + 1, dockY + dockH + 1, 0x343CE6F2);
        drawHoloPlate(g, dockX, dockY, dockW, dockH, 0xEE0C1828, 0xF407101C, withAlpha(AERO_CYAN, 185), AERO_ORANGE);

        int pillX = dockX + pad + Math.round(dockIndicatorPos * (tabW + gap));
        g.fillGradient(pillX, dockY + 2, pillX + tabW, dockY + dockH - 2, 0xE0183A57, 0xE00E253B);
        g.fill(pillX + 3, dockY + 2, pillX + tabW - 3, dockY + 3, AERO_ORANGE);
        g.fill(pillX + 3, dockY + dockH - 3, pillX + tabW - 3, dockY + dockH - 2, AERO_CYAN);

        for (int i = 0; i < OrbitDial.TAB_COUNT; i++) {
            int tx = dockX + pad + i * (tabW + gap);
            int id = 10 + i;
            ui.region(id, tx, dockY + 1, tabW, dockH - 2);
            boolean active = i == tab;
            boolean over = inside(mx, my, tx, dockY + 1, tabW, dockH - 2);
            float glow = animBtn(id, over || active, dtSec);
            if (!active && glow > 0.05f) {
                g.fill(tx, dockY + 2, tx + tabW, dockY + dockH - 2, withAlpha(AERO_CYAN, Math.round(34 * glow)));
            }
            int dip = (pressedId == id && Util.getMillis() < pressedUntilMs) ? 1 : 0;
            int ink = active ? ICE : lerpColor(FAINT, ICE, glow);
            Component lbl = tr("tab_" + i);
            boolean showGlyph = tabW >= 50;
            if (showGlyph) {
                int contentW = 10 + font.width(lbl);
                int sx = tx + Math.max(3, (tabW - contentW) / 2);
                drawModeGlyph(g, i, sx, dockY + (dockH - 7) / 2 + dip, active ? AERO_CYAN : ink);
                fit(g, lbl, sx + 10, dockY + (dockH - font.lineHeight) / 2 + dip, tabW - 13, ink);
            } else {
                center(g, lbl, tx + 2, dockY + (dockH - font.lineHeight) / 2 + dip, tabW - 4, ink);
            }
        }

        // Left of centered dock: compact totals readout
        if (dockX > 56) {
            ui.text(tr("totals", track.sails(), track.capacity(), track.built()),
                8, dockY + (dockH - font.lineHeight) / 2, dockX - 14, withAlpha(AERO_CYAN, 215));
        }

        // Right of centered dock: visual detail toggle button (ID 28)
        int detailW = Math.min(72, Math.max(54, w - (dockX + dockW) - 14));
        holoKey(g, 28, w - 8 - detailW, dockY + 1, detailW, dockH - 2,
            tr("detail_" + OrbitalPreferences.detail()), BLUE, false, false, mx, my, dtSec, pulse);
    }

    // ---- Tooltips (Preserved verbatim for all sockets, layers & controls) ----

    private List<Component> socketHint(int index) {
        var v = track.vertices().get(index);
        int base = anchor(index);
        int paid = v == null ? 0 : v.paid();
        var info = tr("socket", index + 1, paid, cost(index, base));
        var state = tr(index == data.getInt("Work") ? "building" : v == null ? "empty" : v.complete() ? "built" : "started",
            index + 1, v == null ? 0 : v.health() / 10).copy().withColor((v != null && v.complete() ? TEAL : AMBER) & 0xFFFFFF);
        if (v != null && v.complete()) {
            if (index != chosen && !track.vertices().containsKey(chosen)) {
                int distance = span(chosen, index);
                return List.of(state, info, tr(distance <= reach() ? "pick_anchor" : "far", chosen + 1, distance, reach()));
            }
            return List.of(state, info, tr("can_refund", v.refund()));
        }
        if (v == null && !track.vertices().isEmpty() && (base < 0 || span(index, base) > reach())) {
            return List.of(state, tr("reach", reach()));
        }
        return List.of(state, info, tr("remaining", cost(index, base) - paid));
    }

    private List<Component> hint(int id, int cursor) {
        if (cursor >= 0) return socketHint(cursor);
        if (id == 13 || id == 14 || (id >= 30 && id < 90)) {
            int ring = layer(id);
            var summary = tr("ring", ring + 1, data.getInt("Choices")).copy().withColor(TEAL & 0xFFFFFF);
            var bound = tr("station", data.getInt("Linked") + 1);
            var here = ring == track.id() ? track : OrbitView.rings(OrbitView.system()).stream()
                .filter(t -> t.id() == ring).findFirst().orElse(null);
            if (here != null) return List.of(summary, bound, tr("totals", here.sails(), here.capacity(), here.built()), tr("layer_hint"));
            return List.of(summary, bound, tr("layer_hint"));
        }
        if (id >= 10 && id <= 12) return List.of(tr("page_" + (id - 10)), tr("tab_hint"));
        if (id >= 20 && id <= 27) return List.of(tr(id >= 26 ? "target_hint" : "step_hint"));
        if ((id >= 2 && id <= 9 || id == 29) && !linked()) return List.of(tr("bind_first"));
        var vertex = track.vertices().get(chosen);
        Component tip = switch (id) {
            case 1 -> linked() ? tr("station", track.id() + 1) : tr("bind_hint", track.id() + 1);
            case 2 -> track.sails() == 0 && track.vertices().isEmpty() ? tr("shape_hint", DysonMath.sockets(radius)) : tr("fixed");
            case 3 -> vertex != null && vertex.complete() ? tr("already_built")
                : !track.vertices().isEmpty() && vertex == null && (anchor(chosen) < 0 || span(chosen, anchor(chosen)) > reach())
                    ? tr("reach", reach()) : tr("assign_hint", chosen + 1);
            case 4 -> auto && !data.getBoolean("AllowAuto") ? tr("need_auto") : tr("sail_hint", target);
            case 5 -> tr(track.online() ? "off_hint" : "on_hint");
            case 6 -> tr(vertex == null || !vertex.complete() || vertex.health() == 1000 ? "healthy" : "repair_hint");
            case 7 -> vertex == null ? tr("no_node") : track.vertices().values().stream().anyMatch(n -> n.anchor() == chosen)
                ? tr("supports") : tr("refund", vertex.refund());
            case 8 -> tr("recovery_hint", track.sails(), track.sails() / 3);
            case 9 -> tr("pause_hint");
            case 15 -> tr(data.getBoolean("AllowAuto") ? "auto_hint" : "need_auto");
            case 16 -> tr("extend_hint");
            case 18, 19 -> tr("arrow_hint");
            case 28 -> tr("detail_hint");
            case 29 -> tr("mode_hint", DysonMath.PHOTON_FE);
            default -> ui.hover;
        };
        return tip == null ? List.of() : confirm >= 0 && confirm == id ? List.of(tip, tr("confirm_hint")) : List.of(tip);
    }

    // ---- Full-Screen Holographic Backdrop ----

    private void renderFullBackdrop(GuiGraphics g, long now) {
        g.fillGradient(0, 0, width, height, 0xC8050D19, 0xE4040913);
        g.fillGradient(0, 0, width, 42, 0x243CE6F2, 0x003CE6F2);
        g.fillGradient(0, height - 42, width, height, 0x00030811, 0x6A030811);

        int step = 28;
        for (int gx = 14; gx < width - 10; gx += step) {
            for (int gy = 14; gy < height - 10; gy += step) {
                g.fill(gx, gy, gx + 1, gy + 1, 0x1E3CE6F2);
            }
        }
        int scanY = (int) ((now / 30L) % (height + 40)) - 20;
        g.fillGradient(0, scanY - 10, width, scanY, 0x003CE6F2, 0x123CE6F2);
        g.fill(0, scanY, width, scanY + 1, 0x1E3CE6F2);

        // Outer aerospace corner brackets
        int cCyan = withAlpha(AERO_CYAN, 200);
        int cOrange = withAlpha(AERO_ORANGE, 200);
        int m = 3, len = 14;
        g.fill(m, m, m + len, m + 1, cCyan); g.fill(m, m, m + 1, m + len, cCyan);
        g.fill(width - m - len, m, width - m, m + 1, cOrange); g.fill(width - m - 1, m, width - m, m + len, cOrange);
        g.fill(m, height - m - 1, m + len, height - m, cOrange); g.fill(m, height - m - len, m + 1, height - m, cOrange);
        g.fill(width - m - len, height - m - 1, width - m, height - m, cCyan); g.fill(width - m - 1, height - m - len, width - m, height - m, cCyan);
    }

    // ---- Main Render Loop ----

    @Override public void render(GuiGraphics g, int x, int y, float delta) {
        long now = Util.getMillis();
        float dtSec = Math.clamp((now - lastFrameMs) / 1000f, 0.001f, 0.08f);
        lastFrameMs = now;

        float animT = easeOutCubic((now - openedAt) / OPEN_DURATION_MS);
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 220.0);

        // Smooth interactive orbital viewport camera interpolation
        double follow = 1.0 - Math.pow(0.0005, dtSec);
        viewZoom += (targetZoom - viewZoom) * follow;
        panX += (targetPanX - panX) * follow;
        panY += (targetPanY - panY) * follow;
        viewPitch += (targetPitch - viewPitch) * follow;
        viewYaw += (targetYaw - viewYaw) * follow;
        dockIndicatorPos += (tab - dockIndicatorPos) * Math.min(1f, dtSec * 14f);

        int mx = x - dial.left, my = y - dial.top;
        int cursor = dial.socketTransformed(mx, my, panX, panY, viewZoom);

        boolean apertureActive = animT < 0.992f;
        int apTop = 0, apBot = height;
        if (apertureActive) {
            int halfH = Math.max(2, Math.round((height / 2f) * animT));
            apTop = height / 2 - halfH;
            apBot = height / 2 + halfH;
            g.fill(0, 0, width, height, scaleAlpha(0x88030811, animT));
            g.enableScissor(0, apTop, width, apBot);
        }

        try {
            renderFullBackdrop(g, now);

            try (var panel = ui.start(g, dial.left, dial.top, dial.width, dial.height, x, y, AERO_CYAN)) {
                // Overpaint standard ControlDeck frame with sleek full-screen holographic aerospace glass shell
                drawHoloPlate(g, 0, 0, dial.width, dial.height, 0xD8081422, 0xE6050C17, withAlpha(AERO_CYAN, 140), AERO_CYAN);
                g.fill(2, 1, Math.min(dial.width - 4, 84), 3, AERO_ORANGE);
                g.fill(Math.min(dial.width - 4, 86), 1, dial.width - 2, 2, withAlpha(AERO_CYAN, 175));

                renderHeaderAndLayers(g, mx, my, dtSec, pulse);

                new OrbitDiagram(dial, track, data, chosen, anchor(chosen), cursor)
                    .draw(g, tab == 0, radius, tilt, phase, now * 0.001, panX, panY, viewZoom, viewPitch, viewYaw);

                if (tab == 0) renderOrbitTab(g, mx, my, dtSec, pulse);
                else if (tab == 1) renderStructureTab(g, mx, my, dtSec, pulse);
                else renderOpticsTab(g, mx, my, dtSec, pulse);

                renderFooterAndBottomDock(g, mx, my, dtSec, pulse);
            }
        } finally {
            if (apertureActive) g.disableScissor();
        }

        // Dual cyan/orange holographic aperture laser beams during open reveal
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

        int button = buttonAt(x, y);
        var tips = hint(button, cursor);
        boolean layer = button == 13 || button == 14 || (button >= 30 && button < 90);
        if (!tips.isEmpty() && animT > 0.9f) {
            ConsoleTip.show(g, font, tips, x, y, AERO_CYAN, false,
                cursor < 0 && !layer ? null : (l, t, r, b) -> {
                    int cost = Math.max(0, r - dial.left - dial.formX + 7);
                    if (t < dial.top + 40 && b > dial.top + 22) cost += layer ? 300 : 80;
                    if (inside(dial.cx + dial.left, dial.cy + dial.top, l - 14, t - 14, r - l + 28, b - t + 28)) cost += 125;
                    if (inside(socketX(chosen), socketY(chosen), l - 4, t - 4, r - l + 8, b - t + 8)) cost += 100;
                    return cost;
                });
        }
    }
}
