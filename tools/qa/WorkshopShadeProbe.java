package plan.sencly.arrival;

/** Headless parity check for the previously one-column-at-a-time title shading. */
public final class WorkshopShadeProbe {
    public static void main(String[] args) {
        long columns = 0;
        for (int width = 0; width <= 8192; width++) {
            int cursor = 0;
            var bands = WorkshopShade.bands(width);
            if (bands.size() > Math.min(width, 244)) throw new AssertionError("Too many bands: " + width);
            for (var band : bands) {
                if (band.from() != cursor || band.to() <= cursor || band.to() > width)
                    throw new AssertionError("Invalid coverage: " + width + ", " + band);
                while (cursor < band.to()) {
                    double t = cursor / (double)width;
                    int alpha = (int)(243 * (1 - t) * (1 - t));
                    if (band.color() != ((alpha << 24) | 0x061117))
                        throw new AssertionError("Changed color at " + width + ":" + cursor);
                    cursor++;
                    columns++;
                }
            }
            if (cursor != width) throw new AssertionError("Incomplete coverage: " + width);
        }
        System.out.printf("Verified %,d columns; gradient fill calls: 1080p GUI1 438 -> %d, 4K GUI1 678 -> %d%n",
            columns, WorkshopShade.bands(438).size(), WorkshopShade.bands(678).size());
    }
}
