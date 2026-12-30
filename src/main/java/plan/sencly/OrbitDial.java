package plan.sencly;

/** Full-screen responsive geometry shared by orbital projection, hit testing, and navigation. */
final class OrbitDial {
    static final int TAB_COUNT = 3;
    final int width, height, left, top, cx, cy, radius, formX, formWidth;
    private final int[] xs, ys;

    OrbitDial(int sw, int sh, int sockets) {
        width = Math.max(Math.min(sw - 6, 314), sw - 16);
        height = Math.max(Math.min(sh - 14, 226), sh - 16);
        left = (sw - width) / 2;
        top = (sh - height) / 2;
        formWidth = Math.clamp(147 + (width - 314) * 3 / 10, 147, 224);
        formX = width - 8 - formWidth;
        cx = 7 + (formX - 18) / 2;
        cy = 42 + (height - 88) / 2;
        int maxRx = Math.min(cx - 13, formX - 12 - cx);
        int maxRy = Math.min(cy - 48, height - 52 - cy);
        radius = Math.max(40, Math.min(maxRx, maxRy));
        xs = new int[sockets];
        ys = new int[sockets];
        for (int i = 0; i < sockets; i++) {
            double a = i * Math.TAU / sockets;
            xs[i] = cx + (int) Math.round(radius * Math.sin(a));
            ys[i] = cy - (int) Math.round(radius * Math.cos(a));
        }
    }

    int canvasLeft() { return 7; }
    int canvasTop() { return 42; }
    int canvasWidth() { return formX - 18; }
    int canvasHeight() { return height - 88; }

    int x(int index) { return xs[index]; }
    int y(int index) { return ys[index]; }

    double viewX(int index, double panX, double zoom) {
        return cx + panX + (xs[index] - cx) * zoom;
    }

    double viewY(int index, double panY, double zoom) {
        return cy + panY + (ys[index] - cy) * zoom;
    }

    int row(int compactY) {
        int spread = Math.min(height - 226, 76);
        return compactY + (compactY - 48) * spread / 140;
    }

    int buttonHeight() {
        int spread = Math.min(height - 226, 76);
        return Math.clamp(14 + spread / 14, 14, 19);
    }

    int layerX(int i, int count) {
        int span = Math.min(formX - 83, Math.max(count * 16, count * 24));
        return 51 + span * i / count;
    }

    int socket(double x, double y) {
        if (y < 40 || y >= height - 45 || Math.abs(Math.hypot(x - cx, y - cy) - radius) > 10) return -1;
        int index = (int) Math.round(Math.atan2(x - cx, cy - y) * xs.length / Math.TAU);
        // Rounding the painted centres matters on a dense layer, where slots can be 3 px apart.
        int best = -1;
        double closest = Double.POSITIVE_INFINITY;
        for (int i = index - 1; i <= index + 1; i++) {
            int s = Math.floorMod(i, xs.length);
            double dx = x - xs[s], dy = y - ys[s], distance = dx * dx + dy * dy;
            if (distance < closest) { best = s; closest = distance; }
        }
        return best;
    }

    int socketTransformed(double mx, double my, double panX, double panY, double zoom) {
        if (Math.abs(panX) < 0.01 && Math.abs(panY) < 0.01 && Math.abs(zoom - 1.0) < 0.005) {
            return socket(mx, my);
        }
        if (mx < canvasLeft() || mx >= canvasLeft() + canvasWidth()
                || my < canvasTop() || my >= canvasTop() + canvasHeight()) {
            return -1;
        }
        double inv = 1.0 / Math.max(0.5, zoom);
        double dx = cx + (mx - cx - panX) * inv;
        double dy = cy + (my - cy - panY) * inv;
        if (Math.abs(Math.hypot(dx - cx, dy - cy) - radius) > 10.5 * inv) return -1;
        int index = (int) Math.round(Math.atan2(dx - cx, cy - dy) * xs.length / Math.TAU);
        int best = -1;
        double closest = Double.POSITIVE_INFINITY;
        for (int i = index - 1; i <= index + 1; i++) {
            int s = Math.floorMod(i, xs.length);
            double ex = dx - xs[s], ey = dy - ys[s], distance = ex * ex + ey * ey;
            if (distance < closest) { best = s; closest = distance; }
        }
        return best;
    }
}
