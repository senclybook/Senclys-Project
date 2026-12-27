package plan.sencly;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;

import static plan.sencly.ControlDeck.*;

/** Schematic of the current layer. All sails, links and activity cues come from the same snapshot. */
record OrbitDiagram(OrbitDial dial, OrbitView.Track track, CompoundTag data, int chosen, int anchor, int cursor) {
    private static final int GOLD = 0xffffb122, ORANGE = 0xfff27d21;

    void draw(GuiGraphics g, boolean preview, int radius, int tilt, int phase, double seconds) {
        int cx = dial.cx, cy = dial.cy, r = dial.radius;
        plate(g, 7, 42, dial.formX - 20, dial.height - 90, WELL);
        var ink = new ConsoleInk(g);
        ink.ring(cx, cy, r, .8, 0xff39617b);
        ink.ring(cx, cy, r - 6, .7, 0x77345a73);
        ink.dots(cx, cy, r - 10, 7, .62, 0x99416a88);
        for (int i = 0; i < 12; i++) {
            double a = i * Math.TAU / 12;
            double dx = Math.cos(a), dy = Math.sin(a);
            ink.line(cx+dx*(r-5), cy+dy*(r-5), cx+dx*(r-3), cy+dy*(r-3), 1, 0xaa89cfff);
        }

        // Orbit editing previews the proposed plane, distinct from the flat construction dial.
        if (preview) {
            double phi = Math.toRadians(phase), c = Math.cos(phi), s = Math.sin(phi);
            double major = r * .19 + radius * .042, minor = major * Math.cos(Math.toRadians(tilt));
            double x = cx + major*c, y = cy + major*s;
            for (int i = 1; i <= 56; i++) {
                double a = i * Math.TAU / 56, u = major*Math.cos(a), v = minor*Math.sin(a);
                double nx = cx + u*c - v*s, ny = cy + u*s + v*c;
                ink.line(x, y, nx, ny, .85, 0xb089cfff);
                x = nx; y = ny;
            }
            ink.disc(cx + major*c, cy + major*s, 1.7, BLUE);
        }
        int trace = Math.min(96, track.sails());
        for (int i = 0; i < trace; i++) {
            double a = seconds * .12 + i * Math.TAU / trace;
            ink.disc(cx + Math.cos(a)*(r-10), cy + Math.sin(a)*(r-10), 1.1, track.online() ? AMBER : FAINT);
        }
        for (var v : track.vertices().values()) {
            if (v.anchor() >= 0) link(ink, v.socket(), v.anchor(), 1.1, v.complete() ? 0xb25ae8d4 : 0xcbffc36d);
        }
        if (anchor >= 0) {
            int limit = Math.max(4, track.count()/8);
            boolean tooFar = DysonMath.span(chosen, anchor, track.count()) > limit;
            link(ink, chosen, anchor, 1.4, tooFar ? ROSE : BLUE);
        }
        int work = data.getInt("Work");
        double pulse = .5 + .5 * Math.sin(seconds*2.8);
        for (int i = 0; i < track.count(); i++) {
            int x = dial.x(i), y = dial.y(i);
            var v = track.vertices().get(i);
            int color = v==null ? 0xff688ba5 : !v.complete() ? AMBER : v.health()<800 ? ROSE : TEAL;
            if (i == work) ink.halo(x, y, 6 + pulse*1.5, 0xafff9b32);
            if (i == cursor || i == chosen) ink.halo(x, y, 7, 0x885ae8d4);
            ink.disc(x, y, v == null ? 1.15 : 1.95, i==chosen || i==cursor ? ICE : color);
            if (i == work || i == anchor || i == chosen || i == cursor) {
                int outline = i==cursor ? TEAL : i==chosen ? ICE : i==anchor ? BLUE : ORANGE;
                ink.ring(x, y, i==cursor ? 4.7 : 3.7, 1.05, outline);
            }
        }
        star(ink, pulse);
        int power = data.getInt("Power");
        int w = 2*r - 40;
        center(g, num(data.getString("Name") + " · " + data.getInt("Light")/10.0 + "%"), cx-w/2, cy-r+22, w, ICE);
        center(g, num(power + " FE/t"), cx-w/2, cy+r-29, w, power > 0 ? TEAL : FAINT);
    }

    private void link(ConsoleInk ink, int a, int b, double width, int color) {
        ink.line(dial.x(a), dial.y(a), dial.x(b), dial.y(b), width, color);
    }

    private void star(ConsoleInk ink, double pulse) {
        int x = dial.cx, y = dial.cy;
        String code = data.getString("Name");
        boolean dark = code.startsWith(SectorAtlas.StarClass.BLACK_HOLE.prefix);
        boolean cold = data.getInt("Light") >= 1480;
        double r = dial.radius * .135;
        int rim = dark ? ORANGE : cold ? BLUE : GOLD;
        ink.halo(x, y, 2.6*r + pulse*2, 0xb8000000 | (rim & 0xffffff));
        ink.disc(x, y, r, dark ? 0xff030207 : cold ? 0xffc6f6ff : 0xffffe193);
        if (dark) {
            ink.ring(x, y, r, 1.05, 0xffffe1ac);
            ink.line(x-r*1.85, y+r*.60, x+r*1.85, y-r*.60, .9, AMBER);
        } else {
            ink.halo(x - 1, y - 1, r, 0xcfffffff);
            ink.ring(x, y, r, 1.05, rim);
        }
    }
}
