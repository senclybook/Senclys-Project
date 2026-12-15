// Run from project root: java tools/art/LogisticsArt.java
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

/**
 * Canonical GTNH 32x32 textures for Post-Titanium Multiblock Logistics Towers (PLS & ILS):
 * 4 block faces (logistics_casing, planetary_tower_front, interstellar_tower_front, logistics_tower_top)
 * + 2 GTNH 32x32 item sprites (logistics_drone, logistics_vessel) with strict binary alpha & >=2px margin.
 */
public class LogisticsArt {
    static BufferedImage img;
    static Graphics2D g;

    // Dark industrial frame + GTNH Titanium lavender-silver + Aerospace cyan beacon + Copper accents
    static final int K = 0x1a1c24, D = 0x353746, A = 0x525568, B = 0x7b7f94, L = 0xb4b8cc, W = 0xebecf5;
    static final int TI0 = 0x382e4a, TI1 = 0x554a6c, TI2 = 0x786c92, TI3 = 0x9d93ba, TI4 = 0xc4bedc, TI5 = 0xe6e3f5, TI6 = 0xfaf9ff;
    static final int C0 = 0x652e18, C1 = 0x9c4824, C2 = 0xd67a38, C3 = 0xffca7a;
    static final int T0 = 0x123240, T1 = 0x1d5b6e, T2 = 0x2e97ab, T3 = 0x5ce0e6, T4 = 0xb8ffff;
    static final int V0 = 0x2b1d4a, V1 = 0x56398c, V2 = 0x8d63d4, V3 = 0xc8a4ff, V4 = 0xf0e4ff;

    static void start(boolean alpha) {
        img = new BufferedImage(32, 32, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    static void px(int x, int y, int rgb) {
        if (x >= 0 && x < 32 && y >= 0 && y < 32) img.setRGB(x, y, 0xff000000 | rgb);
    }

    static void rect(int rgb, int x, int y, int w, int h) {
        g.setColor(new Color(rgb));
        g.fillRect(x, y, w, h);
    }

    static void rim(int x, int y, int w, int h, int top, int mid, int bot) {
        rect(bot, x, y, w, h);
        rect(top, x, y, w - 1, h - 1);
        rect(mid, x + 1, y + 1, w - 2, h - 2);
    }

    static void poly(int rgb, int... xy) {
        Polygon p = new Polygon();
        for (int i = 0; i < xy.length; i += 2) p.addPoint(xy[i], xy[i + 1]);
        g.setColor(new Color(rgb));
        g.fillPolygon(p);
        g.drawPolygon(p);
    }

    static void line(int rgb, int... xy) {
        g.setColor(new Color(rgb));
        for (int i = 2; i < xy.length; i += 2) g.drawLine(xy[i - 2], xy[i - 1], xy[i], xy[i + 1]);
    }

    static void saveBlock(String name) throws Exception {
        g.dispose();
        Path dir = Path.of("src/main/resources/assets/sencly/textures/block");
        Files.createDirectories(dir);
        ImageIO.write(img, "png", dir.resolve(name + ".png").toFile());
    }

    static void saveItem(String name) throws Exception {
        g.dispose();
        int min = 32;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                int a = img.getRGB(x, y) >>> 24;
                if (a != 0 && a != 255) throw new AssertionError(name + ": semi-alpha at " + x + "," + y);
                if (a != 0) min = Math.min(min, Math.min(Math.min(x, 31 - x), Math.min(y, 31 - y)));
            }
        }
        if (min < 2) throw new AssertionError(name + ": margin too tight " + min);
        Path dir = Path.of("src/main/resources/assets/sencly/textures/item");
        Files.createDirectories(dir);
        ImageIO.write(img, "png", dir.resolve(name + ".png").toFile());
    }

    static void drawTitaniumBasePlate() {
        rim(0, 0, 32, 32, TI4, TI2, TI0);
        rim(2, 2, 28, 28, TI5, TI3, TI1);
        // Subtle brushed titanium diagonal ribs
        for (int y = 6; y <= 24; y += 6) {
            line(TI1, 4, y, 27, y);
            line(TI4, 4, y + 1, 27, y + 1);
        }
        // Corner aerospace brass bolts
        for (int[] c : new int[][]{{3, 3}, {26, 3}, {3, 26}, {26, 26}}) {
            rect(K, c[0], c[1], 3, 3);
            rect(C2, c[0], c[1], 2, 2);
            px(c[0], c[1], C3);
        }
    }

    public static void main(String[] args) throws Exception {
        // 1. Titanium Logistics Casing block face (32x32)
        start(false);
        drawTitaniumBasePlate();
        // Central recessed titanium aerospace cross-truss + cyan beacon strips
        rim(7, 7, 18, 18, TI1, D, TI4);
        rect(TI2, 9, 9, 14, 14);
        rect(TI4, 10, 10, 12, 12);
        rect(T0, 13, 8, 6, 16);
        rect(T2, 14, 9, 4, 14);
        rect(T3, 15, 10, 2, 12);
        px(15, 11, T4); px(16, 15, T4); px(15, 20, T4);
        saveBlock("logistics_casing");

        // 2. Planetary Logistics Tower (PLS) controller front face
        start(false);
        drawTitaniumBasePlate();
        rect(K, 4, 4, 24, 24);
        rim(5, 5, 22, 22, TI3, D, K);
        // Holographic planetary globe + orbital drone ring
        rect(T0, 7, 7, 18, 14);
        rect(T1, 8, 8, 16, 12);
        // Stylized planet disc + cyan orbit bar
        rect(T2, 12, 10, 8, 8);
        rect(T3, 13, 11, 6, 6);
        rect(T4, 14, 11, 3, 2);
        line(C3, 8, 16, 23, 11);
        px(21, 11, W); px(10, 15, T4);
        // Bottom control status bar
        rect(K, 7, 22, 18, 4);
        rect(T3, 8, 23, 5, 2);
        rect(C2, 14, 23, 4, 2);
        rect(TI4, 19, 23, 5, 2);
        saveBlock("planetary_tower_front");

        // 3. Interstellar Logistics Tower (ILS) controller front face
        start(false);
        drawTitaniumBasePlate();
        rect(K, 4, 4, 24, 24);
        rim(5, 5, 22, 22, TI4, V0, K);
        // Deep-space interstellar star-gate / warp portal readout
        rect(V0, 7, 7, 18, 14);
        rect(V1, 8, 8, 16, 12);
        // Radiant violet-cyan warp diamond
        poly(V2, 16, 8, 22, 14, 16, 19, 10, 14);
        poly(T3, 16, 10, 20, 14, 16, 17, 12, 14);
        rect(T4, 15, 13, 2, 2);
        px(9, 9, V4); px(22, 9, T4); px(9, 18, T4); px(22, 18, V4);
        // Bottom quantum channel bar
        rect(K, 7, 22, 18, 4);
        rect(V3, 8, 23, 6, 2);
        rect(T3, 15, 23, 5, 2);
        rect(C3, 21, 23, 3, 2);
        saveBlock("interstellar_tower_front");

        // 4. Launchpad Crown Top Face
        start(false);
        drawTitaniumBasePlate();
        rect(K, 5, 5, 22, 22);
        rect(D, 6, 6, 20, 20);
        // High-visibility aerospace yellow/cyan landing chevrons
        for (int i = 0; i < 4; i++) {
            rect(C2, 7 + i * 5, 7, 3, 2);
            rect(C2, 7 + i * 5, 23, 3, 2);
        }
        rect(T1, 11, 11, 10, 10);
        rect(T3, 13, 13, 6, 6);
        rect(T4, 15, 15, 2, 2);
        saveBlock("logistics_tower_top");

        // 5. Logistics Drone (32x32 GTNH quad-rotor titanium cargo drone!)
        start(true);
        // 4 outer quad-rotor shrouds
        int[][] rotors = {{4, 5}, {20, 5}, {4, 18}, {20, 18}};
        for (int[] r : rotors) {
            rect(K, r[0], r[1], 8, 7);
            rect(TI1, r[0] + 1, r[1] + 1, 6, 5);
            rect(T1, r[0] + 2, r[1] + 2, 4, 3);
            rect(T3, r[0] + 2, r[1] + 2, 3, 1);
            px(r[0] + 3, r[1] + 3, T4);
        }
        // X-frame titanium arms linking rotors to central hull
        line(K, 8, 9, 23, 21); line(K, 23, 9, 8, 21);
        line(TI3, 9, 9, 22, 20); line(TI3, 22, 9, 9, 20);
        // Central armored titanium drone chassis + underslung copper cargo pod
        poly(K, 11, 9, 21, 9, 23, 14, 21, 23, 11, 23, 9, 14);
        poly(TI3, 12, 10, 20, 10, 22, 14, 20, 21, 12, 21, 10, 14);
        poly(TI5, 13, 11, 19, 11, 20, 14, 12, 14);
        // Cyan guidance eye
        rect(K, 13, 13, 6, 4);
        rect(T2, 14, 14, 4, 2);
        rect(T4, 15, 14, 2, 1);
        // Underslung cargo crate
        rect(K, 12, 21, 8, 7);
        rect(C1, 13, 22, 6, 5);
        rect(C2, 13, 22, 5, 4);
        rect(C3, 14, 23, 3, 1);
        saveItem("logistics_drone");

        // 6. Logistics Vessel (32x32 GTNH sleek interstellar twin-pod cargo vessel!)
        start(true);
        // Sleek upper-right pointing heavy freighter silhouette
        poly(K, 27, 4, 28, 8, 22, 18, 24, 23, 18, 27, 13, 24, 9, 28, 4, 24, 7, 18, 4, 13, 9, 8, 16, 10);
        // Twin side cargo containers (copper-titanium armored pods)
        poly(C1, 6, 13, 10, 9, 15, 12, 11, 17);
        poly(C2, 7, 13, 10, 10, 14, 12, 11, 16);
        line(C3, 8, 12, 11, 10);
        poly(C1, 15, 22, 20, 17, 23, 22, 18, 26);
        poly(C2, 16, 22, 20, 18, 22, 22, 18, 25);
        line(C3, 17, 21, 20, 19);
        // Central titanium-alloy hull spine
        poly(TI2, 26, 5, 27, 8, 15, 22, 10, 18, 22, 6);
        poly(TI4, 26, 6, 26, 8, 15, 20, 12, 18, 23, 6);
        poly(TI5, 25, 6, 23, 9, 16, 16, 15, 15, 22, 7);
        px(26, 6, TI6);
        // Violet-cyan warp bridge visor
        poly(K, 21, 9, 23, 11, 19, 15, 17, 13);
        poly(V2, 21, 10, 22, 11, 19, 14, 18, 13);
        px(21, 10, T4); px(20, 11, V4);
        // Rear warp-plasma drive core (bottom-left)
        poly(D, 6, 21, 11, 25, 9, 27, 5, 24);
        rect(V2, 6, 22, 4, 4);
        rect(T3, 6, 23, 3, 2);
        px(6, 24, T4); px(7, 23, V4);
        saveItem("logistics_vessel");

        System.out.println("Generated GTNH 32x32 LogisticsArt: 4 block faces + 2 logistics item sprites!");
    }
}
