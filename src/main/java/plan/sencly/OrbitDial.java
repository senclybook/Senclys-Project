package plan.sencly;

/** Geometry shared by the projection, mouse hit testing and keyboard navigation. */
final class OrbitDial {
    static final int TAB_COUNT = 3;
    final int width, height, left, top, cx, cy, radius, formX, formWidth;
    private final int[] xs, ys;

    OrbitDial(int sw, int sh, int sockets) {
        width = Math.clamp(sw - 6, 314, 398);
        height = Math.clamp(sh - 14, 226, 266);
        left = (sw - width) / 2;
        top = (sh - height) / 2;
        int grow = Math.min((width - 314) / 2, height - 226);
        cx = 78 + grow / 2;
        cy = 110 + (height - 226) / 2;
        radius = 61 + grow / 2;
        formX = 159 + grow;
        formWidth = width - formX - 8;
        xs = new int[sockets];
        ys = new int[sockets];
        for (int i = 0; i < sockets; i++) {
            double a = i * Math.TAU / sockets;
            xs[i] = cx + (int)Math.round(radius * Math.sin(a));
            ys[i] = cy - (int)Math.round(radius * Math.cos(a));
        }
    }

    int x(int index) { return xs[index]; }
    int y(int index) { return ys[index]; }
    int row(int compactY) { return compactY + (compactY - 48) * (height - 226) / 136; }
    int buttonHeight() { return 14 + (height - 226) / 10; }
    int layerX(int i, int count) { return 51 + (formX - 82) * i / count; }

    int socket(double x, double y) {
        if (y < 40 || y >= height - 45 || Math.abs(Math.hypot(x - cx, y - cy) - radius) > 10) return -1;
        int index = (int)Math.round(Math.atan2(x - cx, cy - y) * xs.length / Math.TAU);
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
}
