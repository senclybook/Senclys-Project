package plan.sencly;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import static plan.sencly.ControlDeck.*;
import static plan.sencly.TeamTechScreen.AERO_CYAN;
import static plan.sencly.TeamTechScreen.AERO_ORANGE;

/** Holographic Dyson & orbital ring schematic with 3D-projected inclination plane, solar sail streaks & node reticles. */
record OrbitDiagram(OrbitDial dial, OrbitView.Track track, CompoundTag data, int chosen, int anchor, int cursor) {
    private static final int GOLD = 0xFFFFB122;
    private static final int ORANGE = 0xFFF27D21;
    private static final int EMERALD = 0xFF3BE8B0;
    private static final int ALERT_RED = 0xFFFF5268;

    void draw(GuiGraphics g, boolean preview, int radius, int tilt, int phase, double seconds) {
        draw(g, preview, radius, tilt, phase, seconds, 0.0, 0.0, 1.0, 0.42, 0.0);
    }

    void draw(GuiGraphics g, boolean preview, int radius, int tilt, int phase, double seconds,
            double panX, double panY, double zoom, double viewPitch, double viewYaw) {
        int vx = dial.canvasLeft();
        int vy = dial.canvasTop();
        int vw = dial.canvasWidth();
        int vh = dial.canvasHeight();
        int vRight = vx + vw;
        int vBottom = vy + vh;

        // Holographic viewport frame & deep-space backdrop
        g.fillGradient(vx, vy, vRight, vBottom, 0xDF050E1B, 0xEA030811);
        g.renderOutline(vx, vy, vw, vh, 0xB82A4F6B);
        // Glowing aerospace viewport corner ticks
        g.fill(vx, vy, vx + 10, vy + 1, AERO_CYAN);
        g.fill(vx, vy, vx + 1, vy + 10, AERO_CYAN);
        g.fill(vRight - 10, vy, vRight, vy + 1, AERO_ORANGE);
        g.fill(vRight - 1, vy, vRight, vy + 10, AERO_ORANGE);
        g.fill(vx, vBottom - 1, vx + 10, vBottom, AERO_ORANGE);
        g.fill(vx, vBottom - 10, vx + 1, vBottom, AERO_ORANGE);
        g.fill(vRight - 10, vBottom - 1, vRight, vBottom, AERO_CYAN);
        g.fill(vRight - 1, vBottom - 10, vRight, vBottom, AERO_CYAN);

        // Clip inside dial-local viewport (using exact current pose translation for pixel-perfect scissor!)
        int offX = Math.round(g.pose().last().pose().m30());
        int offY = Math.round(g.pose().last().pose().m31());
        int sx0 = offX + vx + 1;
        int sy0 = offY + vy + 1;
        int sx1 = offX + vRight - 1;
        int sy1 = offY + vBottom - 1;
        g.enableScissor(sx0, sy0, sx1, sy1);
        try {
            double cx = dial.cx + panX;
            double cy = dial.cy + panY;
            double r = dial.radius * zoom;
            double pulse = 0.5 + 0.5 * Math.sin(seconds * 2.8);

            // 1. Deep-space deterministic starfield & faint polar blueprint reticle
            drawStarfield(g, vx + 2, vy + 2, vw - 4, vh - 4, seconds);

            // Gentle drifting radar scanline inside viewport
            int scanY = vy + (int) ((seconds * 28.0) % Math.max(1, vh));
            g.fillGradient(vx + 1, Math.max(vy + 1, scanY - 8), vRight - 1, scanY, 0x003CE6F2, 0x163CE6F2);
            g.fill(vx + 1, scanY, vRight - 1, scanY + 1, 0x243CE6F2);

            var ink = new ConsoleInk(g, vx, vy, vRight, vBottom);

            // Faint polar range guides & cardinal axes
            ink.line(cx - r * 1.12, cy, cx + r * 1.12, cy, 0.65, 0x243CE6F2);
            ink.line(cx, cy - r * 1.12, cx, cy + r * 1.12, 0.65, 0x243CE6F2);
            ink.ring(cx, cy, r * 0.48, 0.6, 0x243CE6F2);
            ink.ring(cx, cy, r * 0.78, 0.6, 0x263CE6F2);
            ink.ring(cx, cy, r * 1.07, 0.65, 0x343CE6F2);

            // 2. Sibling orbital rings in this star system (faint 3D holographic background context)
            drawSiblingShells(ink, cx, cy, r, viewPitch, viewYaw);

            // 3. Multi-layer active Dyson / Orbital construction ring
            ink.ring(cx, cy, r, 3.2, 0x223CE6F2);
            ink.ring(cx, cy, r, 1.0, track.online() ? 0xCC3CE6F2 : 0x883D6580);
            ink.ring(cx, cy, r - 6 * zoom, 0.75, 0x6E38617C);
            ink.dots(cx, cy, r - 10.5 * zoom, Math.max(5.5, 7.0 * zoom), 0.65, 0x99497899);
            for (int i = 0; i < 24; i++) {
                double a = i * Math.TAU / 24.0;
                double dx = Math.cos(a), dy = Math.sin(a);
                boolean major = (i % 6) == 0;
                double len = (major ? 5.0 : 2.5) * zoom;
                ink.line(cx + dx * (r - len), cy + dy * (r - len),
                    cx + dx * (r - 1.2 * zoom), cy + dy * (r - 1.2 * zoom),
                    major ? 1.1 : 0.75, major ? 0xCC3CE6F2 : 0x7789CFFF);
            }

            // 4. Live 3D-Projected Inclination / Longitude Orbital Ellipse Preview (real-time tilt/phase/radius!)
            drawProjectedOrbitPlane(ink, cx, cy, r, radius, tilt, phase, preview, seconds, viewPitch, viewYaw);

            // 5. Animated Rotating Solar Sail Streaks along the sail belt
            drawSolarSailStreaks(ink, cx, cy, r - 10.5 * zoom, seconds, zoom);

            // 6. Completed Structural Bridges & Active Construction Link with Energy Pulses
            drawStructuralBridges(ink, panX, panY, zoom, seconds);

            // 7. Pulsing Completed Nodes, Active Construction Beacon & Targeting Reticle
            drawNodesAndReticles(ink, panX, panY, zoom, pulse, seconds);

            // 8. Volumetric Central Star / Black Hole Core
            drawStarCore(ink, cx, cy, r, pulse, seconds);

            // 9. Crisp Corner Viewport HUD Overlays (Never overlapping the ring!)
            drawViewportHud(g, vx, vy, vw, vh, preview, radius, tilt, phase, zoom, panX, panY);
        } finally {
            g.disableScissor();
        }
    }

    private void drawStarfield(GuiGraphics g, int x, int y, int w, int h, double seconds) {
        int seed = data.getString("Name").hashCode() ^ 0x5E7C13;
        int stars = Math.clamp((w * h) / 720, 26, 72);
        for (int i = 0; i < stars; i++) {
            seed = seed * 1664525 + 1013904223;
            int sx = x + Math.floorMod(seed >>> 16, Math.max(1, w));
            seed = seed * 1664525 + 1013904223;
            int sy = y + Math.floorMod(seed >>> 16, Math.max(1, h));
            double twinkle = 0.45 + 0.55 * Math.sin(seconds * (1.2 + (i % 5) * 0.45) + i * 1.7);
            int alpha = (int) Math.round((45 + (i % 3) * 38) * twinkle);
            int col = (i % 7 == 0) ? (alpha << 24 | 0x3CE6F2)
                : (i % 11 == 0) ? (alpha << 24 | 0xFFD998)
                : (alpha << 24 | 0xD8EEFF);
            g.fill(sx, sy, sx + 1, sy + 1, col);
        }
    }

    private void drawSiblingShells(ConsoleInk ink, double cx, double cy, double r, double pitch, double yaw) {
        var others = OrbitView.rings(OrbitView.system());
        if (others.isEmpty()) return;
        double baseR = Math.max(80.0, track.radius());
        for (var other : others) {
            if (other.id() == track.id()) continue;
            double scale = Math.clamp(other.radius() / baseR, 0.36, 0.72) * r * 0.62;
            double inc = Math.toRadians(other.tilt());
            double lon = Math.toRadians(other.longitude());
            int segs = 36;
            double[] prev = project3D(DysonMath.point(0, inc, lon), scale, pitch, yaw);
            for (int i = 1; i <= segs; i++) {
                double a = i * Math.TAU / segs;
                double[] cur = project3D(DysonMath.point(a, inc, lon), scale, pitch, yaw);
                int col = cur[2] >= 0 ? 0x383CE6F2 : 0x1A3CE6F2;
                ink.line(cx + prev[0], cy + prev[1], cx + cur[0], cy + cur[1], 0.75, col);
                prev = cur;
            }
        }
    }

    /** True 3D projection of DysonMath.point(angle, tilt, phase) with camera pitch & yaw. */
    private static double[] project3D(DysonMath.Point p, double scale, double pitch, double yaw) {
        double cy = Math.cos(yaw), sy = Math.sin(yaw);
        double rx = p.x() * cy - p.z() * sy;
        double rz = p.x() * sy + p.z() * cy;
        double cp = Math.cos(pitch), sp = Math.sin(pitch);
        double ry = p.y() * cp - rz * sp;
        double depth = p.y() * sp + rz * cp;
        return new double[]{rx * scale, -ry * scale, depth};
    }

    private void drawProjectedOrbitPlane(ConsoleInk ink, double cx, double cy, double r,
            int editRadius, int editTilt, int editPhase, boolean preview,
            double seconds, double pitch, double yaw) {
        double normR = Math.clamp(editRadius / (double) Math.max(80, DysonMath.nominalRadius(3)), 0.35, 1.05);
        double planeScale = r * (preview ? (0.34 + 0.34 * normR) : 0.44);
        double inc = Math.toRadians(editTilt);
        double lon = Math.toRadians(editPhase);

        // Equatorial reference plane ellipse (subtle dashed guide so inclination angle pops visually!)
        if (preview) {
            int refSegs = 40;
            double[] rp = project3D(DysonMath.point(0, 0, 0), planeScale, pitch, yaw);
            for (int i = 1; i <= refSegs; i++) {
                double a = i * Math.TAU / refSegs;
                double[] rc = project3D(DysonMath.point(a, 0, 0), planeScale, pitch, yaw);
                if ((i & 1) == 0) {
                    ink.line(cx + rp[0], cy + rp[1], cx + rc[0], cy + rc[1], 0.65, 0x4489CFFF);
                }
                rp = rc;
            }
        }

        // 3D-projected inclined orbital ring (front arc bright cyan, back arc translucent deep cyan)
        int segs = 64;
        double[] prev = project3D(DysonMath.point(0, inc, lon), planeScale, pitch, yaw);
        int frontCol = preview ? 0xEE3CE6F2 : 0x523CE6F2;
        int backCol = preview ? 0x563CE6F2 : 0x223CE6F2;
        int glowCol = preview ? 0x3A3CE6F2 : 0x123CE6F2;
        for (int i = 1; i <= segs; i++) {
            double a = i * Math.TAU / segs;
            double[] cur = project3D(DysonMath.point(a, inc, lon), planeScale, pitch, yaw);
            boolean front = (prev[2] + cur[2]) >= 0;
            if (preview && front) {
                ink.line(cx + prev[0], cy + prev[1], cx + cur[0], cy + cur[1], 2.8, glowCol);
            }
            ink.line(cx + prev[0], cy + prev[1], cx + cur[0], cy + cur[1],
                preview ? (front ? 1.35 : 0.85) : 0.75, front ? frontCol : backCol);
            prev = cur;
        }

        // Ascending node marker (angle = 0) + orbiting live phase beacon dot
        double[] asc = project3D(DysonMath.point(0, inc, lon), planeScale, pitch, yaw);
        if (preview) {
            ink.line(cx, cy, cx + asc[0], cy + asc[1], 0.75, 0x66F28524);
            ink.halo(cx + asc[0], cy + asc[1], 5.5, 0xAAFF9B32);
            ink.disc(cx + asc[0], cy + asc[1], 2.0, AERO_ORANGE);
            double orbA = seconds * 0.95;
            double[] sat = project3D(DysonMath.point(orbA, inc, lon), planeScale, pitch, yaw);
            ink.halo(cx + sat[0], cy + sat[1], 4.5, 0xAA3CE6F2);
            ink.disc(cx + sat[0], cy + sat[1], 1.5, ICE);
        }
    }

    private void drawSolarSailStreaks(ConsoleInk ink, double cx, double cy, double sailR, double seconds, double zoom) {
        int sails = track.sails();
        if (sails <= 0 || sailR < 10) return;
        int count = Math.min(72, Math.max(4, sails));
        double angularSpeed = track.online() ? 0.16 : 0.03;
        double streakArc = Math.min(0.11, 0.045 + 0.05 * Math.min(1.0, sails / 120.0));
        int headCol = track.online() ? 0xFFFFDF72 : 0x889CB6CB;
        int tailCol = track.online() ? 0x88F27D21 : 0x336D8AA0;

        for (int i = 0; i < count; i++) {
            double laneJitter = ((i % 3) - 1) * 1.9 * zoom;
            double rad = sailR + laneJitter;
            double aHead = seconds * angularSpeed + i * Math.TAU / count;
            double aMid = aHead - streakArc * 0.5;
            double aTail = aHead - streakArc;

            double xh = cx + Math.cos(aHead) * rad, yh = cy + Math.sin(aHead) * rad;
            double xm = cx + Math.cos(aMid) * rad, ym = cy + Math.sin(aMid) * rad;
            double xt = cx + Math.cos(aTail) * rad, yt = cy + Math.sin(aTail) * rad;

            ink.line(xt, yt, xm, ym, 0.85, tailCol);
            ink.line(xm, ym, xh, yh, 1.15, track.online() ? 0xD8FFB122 : 0x669CB6CB);
            ink.disc(xh, yh, 1.05, headCol);
        }
    }

    private void drawStructuralBridges(ConsoleInk ink, double panX, double panY, double zoom, double seconds) {
        for (var v : track.vertices().values()) {
            if (v.anchor() < 0) continue;
            double x1 = dial.viewX(v.socket(), panX, zoom), y1 = dial.viewY(v.socket(), panY, zoom);
            double x2 = dial.viewX(v.anchor(), panX, zoom), y2 = dial.viewY(v.anchor(), panY, zoom);
            if (v.complete()) {
                ink.line(x1, y1, x2, y2, 3.0, 0x343CE6F2);
                ink.line(x1, y1, x2, y2, 1.25, 0xCC5AE8D4);
                if (track.online()) {
                    double t = (seconds * 0.45 + (v.socket() * 0.13)) % 1.0;
                    double px = x1 + (x2 - x1) * t;
                    double py = y1 + (y2 - y1) * t;
                    ink.disc(px, py, 1.25, ICE);
                }
            } else {
                ink.line(x1, y1, x2, y2, 1.15, 0xD8FFC36D);
            }
        }
        if (anchor >= 0) {
            int limit = Math.max(4, track.count() / 8);
            boolean tooFar = DysonMath.span(chosen, anchor, track.count()) > limit;
            double x1 = dial.viewX(chosen, panX, zoom), y1 = dial.viewY(chosen, panY, zoom);
            double x2 = dial.viewX(anchor, panX, zoom), y2 = dial.viewY(anchor, panY, zoom);
            int col = tooFar ? ALERT_RED : AERO_CYAN;
            ink.line(x1, y1, x2, y2, 3.2, (col & 0x00FFFFFF) | 0x44000000);
            ink.line(x1, y1, x2, y2, 1.45, col);
        }
    }

    private void drawNodesAndReticles(ConsoleInk ink, double panX, double panY, double zoom,
            double pulse, double seconds) {
        int work = data.getInt("Work");
        for (int i = 0; i < track.count(); i++) {
            double x = dial.viewX(i, panX, zoom);
            double y = dial.viewY(i, panY, zoom);
            var v = track.vertices().get(i);
            boolean complete = v != null && v.complete();
            boolean damaged = complete && v.health() < 800;
            int color = v == null ? 0xFF5D809C : !complete ? AMBER : damaged ? ALERT_RED : EMERALD;

            if (complete) {
                double nodePulse = 0.5 + 0.5 * Math.sin(seconds * 2.2 + i * 0.55);
                ink.halo(x, y, 4.4 + nodePulse * 1.4, damaged ? 0x99FF5268 : 0x583CE6F2);
            }
            if (i == work) {
                ink.halo(x, y, 6.8 + pulse * 2.0, 0xBBFF9B32);
                ink.ring(x, y, 4.6 + pulse * 1.0, 1.0, AERO_ORANGE);
            }
            if (i == cursor || i == chosen) {
                ink.halo(x, y, 7.5, i == cursor ? 0xAA3CE6F2 : 0x885AE8D4);
            }

            double dotR = v == null ? 1.15 : complete ? 2.1 : 1.85;
            ink.disc(x, y, dotR, (i == chosen || i == cursor) ? ICE : color);

            if (i == anchor) {
                ink.ring(x, y, 4.0, 1.05, BLUE);
            }
            if (i == chosen || i == cursor) {
                drawTargetingReticle(ink, x, y, i == cursor ? 5.8 : 4.8 + pulse * 0.5,
                    i == cursor ? AERO_CYAN : ICE);
            }
        }
    }

    /** Crisp 4-corner aerospace lock-on targeting brackets around selected/hovered node. */
    private static void drawTargetingReticle(ConsoleInk ink, double cx, double cy, double rad, int col) {
        double arm = Math.max(2.0, rad * 0.48);
        // Top-left
        ink.line(cx - rad, cy - rad, cx - rad + arm, cy - rad, 1.0, col);
        ink.line(cx - rad, cy - rad, cx - rad, cy - rad + arm, 1.0, col);
        // Top-right
        ink.line(cx + rad - arm, cy - rad, cx + rad, cy - rad, 1.0, col);
        ink.line(cx + rad, cy - rad, cx + rad, cy - rad + arm, 1.0, col);
        // Bottom-left
        ink.line(cx - rad, cy + rad, cx - rad + arm, cy + rad, 1.0, col);
        ink.line(cx - rad, cy + rad - arm, cx - rad, cy + rad, 1.0, col);
        // Bottom-right
        ink.line(cx + rad - arm, cy + rad, cx + rad, cy + rad, 1.0, col);
        ink.line(cx + rad, cy + rad - arm, cx + rad, cy + rad, 1.0, col);
    }

    private void drawStarCore(ConsoleInk ink, double x, double y, double ringR, double pulse, double seconds) {
        String code = data.getString("Name");
        boolean dark = code.startsWith(SectorAtlas.StarClass.BLACK_HOLE.prefix);
        boolean cold = data.getInt("Light") >= 1480;
        double r = Math.clamp(ringR * 0.13, 6.5, 16.0);
        int rim = dark ? ORANGE : cold ? AERO_CYAN : GOLD;

        // Multi-pass volumetric corona halo
        ink.halo(x, y, 3.1 * r + pulse * 2.5, (rim & 0x00FFFFFF) | 0x62000000);
        ink.halo(x, y, 1.9 * r + pulse * 1.2, (rim & 0x00FFFFFF) | 0xB0000000);
        ink.disc(x, y, r, dark ? 0xFF030207 : cold ? 0xFFD4F8FF : 0xFFFFE6A1);

        if (dark) {
            // Einstein photon ring + tilted accretion disk + relativistic jets
            ink.ring(x, y, r * 1.04, 1.25, 0xFFFFE2AA);
            ink.line(x - r * 2.2, y + r * 0.65, x + r * 2.2, y - r * 0.65, 1.5, 0x99F27D21);
            ink.line(x - r * 1.85, y + r * 0.55, x + r * 1.85, y - r * 0.55, 0.9, 0xFFFFDF72);
            double jetLen = r * (1.8 + 0.25 * Math.sin(seconds * 3.1));
            ink.line(x - r * 0.3, y - r * 1.0, x - r * 0.75, y - jetLen, 0.9, 0x883CE6F2);
            ink.line(x + r * 0.3, y + r * 1.0, x + r * 0.75, y + jetLen, 0.9, 0x883CE6F2);
        } else {
            ink.halo(x - r * 0.2, y - r * 0.2, r * 0.85, 0xD8FFFFFF);
            ink.ring(x, y, r, 1.05, rim);
            // Subtle crisp optical flare cross
            double flare = r * (1.7 + 0.2 * pulse);
            ink.line(x - flare, y, x + flare, y, 0.7, (rim & 0x00FFFFFF) | 0x55000000);
            ink.line(x, y - flare, x, y + flare, 0.7, (rim & 0x00FFFFFF) | 0x55000000);
        }
    }

    private void drawViewportHud(GuiGraphics g, int vx, int vy, int vw, int vh,
            boolean preview, int editRadius, int editTilt, int editPhase,
            double zoom, double panX, double panY) {
        var font = Minecraft.getInstance().font;
        int built = track.built();
        int totalSlots = Math.max(1, track.count());
        int pct = built * 100 / totalSlots;
        int power = data.getInt("Power");

        // Top-left: Star code, luminosity & ring completion %
        String starInfo = data.getString("Name") + " · 光度 " + String.format(Locale.ROOT, "%.1f%%", data.getInt("Light") / 10.0);
        fit(g, Component.literal(starInfo), vx + 6, vy + 5, vw - 66, ICE);
        String compInfo = "壳层完工 " + pct + "% (" + built + "/" + totalSlots + ")";
        fit(g, Component.literal(compInfo), vx + 6, vy + 15, vw - 66, built > 0 ? EMERALD : FAINT);

        // Top-right: Zoom badge when zoomed/panned, or compact preview telemetry
        boolean transformed = Math.abs(zoom - 1.0) > 0.02 || Math.abs(panX) > 1.0 || Math.abs(panY) > 1.0;
        if (transformed) {
            String zTxt = Math.round(zoom * 100) + "% · 双击复位";
            int zw = Math.min(vw / 2, font.width(zTxt) + 8);
            g.fill(vx + vw - zw - 4, vy + 4, vx + vw - 4, vy + 15, 0xCC0A1828);
            g.renderOutline(vx + vw - zw - 4, vy + 4, zw, 11, 0xAA3CE6F2);
            center(g, Component.literal(zTxt), vx + vw - zw - 2, vy + 5, zw - 4, AERO_CYAN);
        } else if (preview && vw >= 160) {
            String planeTxt = "R" + editRadius + " · " + editTilt + "° / " + editPhase + "°";
            int pw = Math.min(vw / 2, font.width(planeTxt) + 8);
            g.fill(vx + vw - pw - 4, vy + 4, vx + vw - 4, vy + 15, 0xB0091626);
            g.renderOutline(vx + vw - pw - 4, vy + 4, pw, 11, 0x88F28524);
            center(g, Component.literal(planeTxt), vx + vw - pw - 2, vy + 5, pw - 4, AMBER);
        }

        // Bottom-left: Live Dyson Power Output + Sails count
        String pwrTxt = formatPower(power) + " FE/t";
        fit(g, Component.literal(pwrTxt), vx + 6, vy + vh - 21, vw - 12, power > 0 ? AERO_CYAN : FAINT);
        String sailTxt = "太阳帆 " + track.sails() + " / " + track.capacity();
        fit(g, Component.literal(sailTxt), vx + 6, vy + vh - 11, vw / 2 + 20, track.sails() > 0 ? AMBER : FAINT);

        // Bottom-right: Subtle interactive viewport cue (wide screens)
        if (vw >= 180) {
            String cue = "滚轮缩放 · 拖曳视角";
            int cw = font.width(cue);
            g.drawString(font, cue, vx + vw - cw - 6, vy + vh - 11, 0x888FB4CF, false);
        }
    }

    private static String formatPower(int value) {
        if (value >= 1_000_000) return String.format(Locale.ROOT, "%.2fM", value / 1_000_000.0);
        if (value >= 10_000) return String.format(Locale.ROOT, "%.1fk", value / 1000.0);
        return Integer.toString(value);
    }
}
