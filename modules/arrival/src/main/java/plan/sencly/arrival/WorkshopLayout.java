package plan.sencly.arrival;

import java.util.ArrayList;
import java.util.List;

/** Logical GUI pixels only. The native widgets still own focus, narration and actions. */
final class WorkshopLayout {
    private static final int FOOTER = 33;
    record Size(int width, int height) {}
    record Box(int x, int y, int width, int height) {
        int bottom() { return y + height; }
        int right() { return x + width; }
        Box move(int dy) { return new Box(x, y + dy, width, height); }
    }
    record Plan(int x, int span, int header, boolean subtitle, int split,
                List<Box> actions, List<Box> pair, List<Box> tools) {}

    private WorkshopLayout() {}

    static Plan fit(int width, int height, int actions, int modsIndex, int pair,
                    List<Size> tools) {
        if (width < 200 || height < 150 || actions == 0) return null;
        int x = Math.clamp(Math.round(width * .085f), 12, height / 5);
        int span = Math.clamp(Math.round(width * .31f), 96, Math.clamp(height / 2 + 18, 156, 256));
        // Measure the whole group first, including any mod-added utility rows. Prefer equal
        // margins. Only the very shortest windows need to borrow space from the top margin.
        for (int style = 0; style <= 2; style++) {
            var plan = measure(width, height, x, span, actions, modsIndex, pair, tools, style);
            if (plan != null) return plan;
        }
        return null;
    }

    private static Plan measure(int width, int height, int x, int span, int actionCount, int modsIndex,
                                int pairCount, List<Size> tools, int style) {
        boolean compact = style == 2;
        boolean subtitle = !compact && height >= 218;
        int ordinary = compact ? 11 : style == 1 ? 14 : Math.clamp(height / 18, 15, 30);
        int primary = ordinary + (compact ? 2 : Math.clamp(ordinary / 3, 4, 8));
        int gap = compact ? 2 : Math.clamp(ordinary / 5, 3, 7);
        int section = compact ? 3 : gap + 2;
        int firstRow = subtitle ? Math.clamp(height / 7, 44, 70) : compact ? 21 : 25;
        int y = firstRow, split = 0;
        var actions = new ArrayList<Box>();
        var pair = new ArrayList<Box>();
        for (int i = 0; i < actionCount; i++) {
            if (i > 0 && i == modsIndex) {
                split = y + (section - gap) / 2;
                y += section;
            }
            var box = new Box(x, y, span, i == 0 ? primary : ordinary);
            actions.add(box);
            y = box.bottom() + gap;
        }
        if (pairCount > 0) {
            if (split == 0) {
                split = y + (section - gap) / 2;
                y += section;
            }
            int available = span - (pairCount - 1) * gap;
            if (available / pairCount < 38) return null;
            for (int i = 0; i < pairCount; i++) {
                int start = available * i / pairCount;
                pair.add(new Box(x + start + i * gap, y, available * (i + 1) / pairCount - start, ordinary));
            }
            y += ordinary + gap;
        }
        int last = y - gap;
        var icons = wrap(tools, x, last + gap * 2, span);
        if (icons == null) return null;
        int end = bottom(icons, last);
        if (compact && end > height - FOOTER - 4) {
            int right = x + span + 7;
            icons = wrap(tools, right, firstRow, width - right - 6);
            if (icons == null) return null;
            icons = shift(icons, Math.max(0, last - bottom(icons, 0)));
            end = bottom(icons, last);
        }
        int header = Math.min((height - end) / 2, height - FOOTER - end);
        if (header < (compact ? 4 : FOOTER)) return null;
        return new Plan(x, span, header, subtitle, split > 0 ? split + header : 0,
            shift(actions, header), shift(pair, header), shift(icons, header));
    }

    private static List<Box> shift(List<Box> boxes, int dy) {
        return boxes.stream().map(box -> box.move(dy)).toList();
    }
    private static int bottom(List<Box> icons, int floor) {
        for (var box : icons) floor = Math.max(floor, box.bottom());
        return floor;
    }

    private static List<Box> wrap(List<Size> elements, int x, int y, int width) {
        var out = new ArrayList<Box>();
        int cursor = x, rowHeight = 0;
        for (Size s : elements) {
            if (s.width > width) return null;
            if (cursor + s.width > x + width) {
                cursor = x;
                y += rowHeight + 4;
                rowHeight = 0;
            }
            out.add(new Box(cursor, y, s.width, s.height));
            cursor += s.width + 5;
            rowHeight = Math.max(rowHeight, s.height);
        }
        return out;
    }

    /** Start a new slide from the currently visible position, including mid-transition reversals. */
    static final class Highlight {
        static final int DURATION_MS = 150;
        private Box target;
        private long start;
        private float fromX, fromY, fromHeight, fromAlpha;
        private int toX, toY, toHeight;
        float x, y, height, alpha;

        void update(Box next, long now, boolean still) {
            sample(now);
            if (next == target) return;
            if (next != null) {
                toX = next.x();
                toY = next.y() + 1;
                toHeight = next.height() - 2;
                if (alpha == 0) {
                    x = toX;
                    y = toY + toHeight / 2f;
                    height = 0;
                }
            }
            target = next;
            fromX = x;
            fromY = y;
            fromHeight = height;
            fromAlpha = alpha;
            start = still ? now - DURATION_MS : now;
            sample(now);
        }

        private void sample(long now) {
            float t = Math.clamp((now - start) / (float) DURATION_MS, 0f, 1f);
            t = t * t * (3f - 2f * t);
            x = fromX + t * (toX - fromX);
            y = fromY + t * (toY - fromY);
            height = fromHeight + t * (toHeight - fromHeight);
            alpha = fromAlpha + t * ((target == null ? 0 : 1) - fromAlpha);
        }
    }
}
