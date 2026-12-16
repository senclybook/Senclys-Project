package plan.sencly.arrival;

import java.util.ArrayList;
import java.util.List;

/** Button geometry stays separate from the art and from vanilla's button actions. */
final class WorkshopLayout {
    record Size(int width, int height) {}
    record Box(int x, int y, int width, int height) {
        int bottom() { return y + height; }
        int right() { return x + width; }
    }
    record Plan(int x, int span, int header, boolean subtitle, int split,
                List<Box> actions, List<Box> pair, List<Box> tools) {}

    private WorkshopLayout() {}

    static Plan fit(int width, int height, int actions, int modsIndex, int pair,
                    List<Size> tools) {
        if (width < 200 || height < 150 || actions == 0) return null;
        var preferred = fit(width, height, actions, modsIndex, pair, tools, false);
        return preferred != null ? preferred : fit(width, height, actions, modsIndex, pair, tools, true);
    }

    private static Plan fit(int width, int height, int actionCount, int modsIndex,
                            int pairCount, List<Size> tools, boolean compact) {
        int x = Math.min(34, Math.max(16, width / 16));
        int span = Math.min(164, Math.max(92, width * 42 / 100 - x));
        boolean tight = height < 230;
        int bottom = height - 33; // Keep the title screen's native version/copyright clear.
        int header = compact ? (height < 168 ? 8 : 12) : (tight ? 15 : Math.max(23, height / 10));
        int firstRow = header + (compact ? 24 : 43);
        int gap = 2, sectionGap = compact ? 3 : 5;
        int primaryHeight = compact ? 17 : (tight ? 19 : 23);
        int ordinaryHeight = compact ? 13 : (tight ? 14 : 18);
        int y = firstRow, split = 0, last = y;
        var actions = new ArrayList<Box>();
        var pair = new ArrayList<Box>();

        for (int i = 0; i < actionCount; i++) {
            if (i == modsIndex) {
                split = y;
                y += sectionGap;
            }
            int h = i == 0 ? primaryHeight : ordinaryHeight;
            var box = new Box(x, y, span, h);
            actions.add(box);
            last = box.bottom();
            y = last + (i == 0 ? (compact ? 3 : 5) : gap);
        }
        if (pairCount > 0) {
            if (split == 0) {
                split = y;
                y += sectionGap;
            }
            int available = span - (pairCount - 1) * 5;
            if (available / pairCount < 38) return null;
            int left = x;
            for (int i = 0; i < pairCount; i++) {
                int cell = (available * (i + 1)) / pairCount - (available * i) / pairCount;
                pair.add(new Box(left, y, cell, ordinaryHeight));
                left += cell + 5;
            }
            last = y + ordinaryHeight;
        }
        if (last > bottom) return null;

        var toolRows = wrap(tools, x, last + 5, span);
        if (!fits(toolRows, bottom) && compact) {
            // The main rail still reads top-to-bottom in a short window. Put small
            // native buttons in a nearby sidecar instead of leaving them at vanilla x/y.
            int right = x + span + 6;
            toolRows = wrap(tools, right, firstRow, width - right - 8);
            if (fits(toolRows, bottom) && !toolRows.isEmpty()) {
                int nextBottom = toolRows.getLast().bottom();
                for (Box b : toolRows) nextBottom = Math.max(nextBottom, b.bottom());
                int dy = Math.max(0, Math.min(last, bottom) - nextBottom);
                toolRows = toolRows.stream().map(b -> new Box(b.x, b.y + dy, b.width, b.height)).toList();
            }
        }
        if (!fits(toolRows, bottom)) return null;
        return new Plan(x, span, header, !compact, split,
            List.copyOf(actions), List.copyOf(pair), List.copyOf(toolRows));
    }

    private static boolean fits(List<Box> tools, int bottom) {
        return tools != null && tools.stream().allMatch(b -> b.bottom() <= bottom);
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
}
