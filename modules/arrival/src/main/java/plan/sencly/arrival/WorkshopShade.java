package plan.sencly.arrival;

import java.util.ArrayList;
import java.util.List;

/** Coalesces adjacent columns that already share the same quantized shade. */
final class WorkshopShade {
    private WorkshopShade() {}

    record Band(int from, int to, int color) {}

    static List<Band> bands(int width) {
        if (width <= 0) return List.of();
        var result = new ArrayList<Band>();
        int from = 0, alpha = alpha(0, width);
        for (int x = 1; x < width; x++) {
            int next = alpha(x, width);
            if (next != alpha) {
                result.add(new Band(from, x, (alpha << 24) | 0x061117));
                from = x;
                alpha = next;
            }
        }
        result.add(new Band(from, width, (alpha << 24) | 0x061117));
        return List.copyOf(result);
    }

    static int tint(int rgb, float opacity) {
        return (Math.clamp(Math.round(opacity * 255), 0, 255) << 24) | (rgb & 0xffffff);
    }

    static int blend(int from, int to, float amount) {
        int a = Math.round(amount * 256), b = 256 - a;
        int rgb = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int channel = ((from >>> shift & 255) * b + (to >>> shift & 255) * a) >> 8;
            rgb |= channel << shift;
        }
        return rgb;
    }

    private static int alpha(int x, int width) {
        double t = x / (double)width;
        return (int)(243 * (1 - t) * (1 - t));
    }
}
