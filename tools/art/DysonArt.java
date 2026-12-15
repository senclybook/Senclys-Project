// Run from project root: java tools/art/DysonArt.java
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

/**
 * Canonical GTNH 32x32 textures for Mid-Game Purple/Green Matrices & 3x3x5 Dyson Swarm Multiblocks:
 * 4 block faces (dyson_casing, rail_ejector_front, ray_receiver_front, dyson_top)
 * + 4 GTNH 32x32 item sprites (matrix_purple, matrix_green, solar_sail, graviton_lens)
 * with strict binary alpha & >=2px margin.
 */
public class DysonArt {
    static BufferedImage img;
    static Graphics2D g;

    // Dark titanium-charcoal chassis + radiant solar gold + cyan plasma + unified 5-matrix palettes (Blue/Red/Yellow/Purple/Green)
    static final int K = 0x161822, D = 0x2a2d3c, A = 0x454960, B = 0x6e738f, L = 0xa8adc7, W = 0xf2f4ff;
    static final int G0 = 0x6e4710, G1 = 0xa86f18, G2 = 0xdea128, G3 = 0xffd252, G4 = 0xfff2a8;
    static final int T0 = 0x103242, T1 = 0x1a5c72, T2 = 0x2c9ab5, T3 = 0x5ce6f2, T4 = 0xc8ffff;
    static final int B0 = 0x0b2a66, B1 = 0x1652ad, B2 = 0x2685f0, B3 = 0x6ec2ff, B4 = 0xd9f2ff;
    static final int R0 = 0x5c0e1d, R1 = 0xa31a2f, R2 = 0xe83344, R3 = 0xff7a7a, R4 = 0xffdede;
    static final int Y0 = 0x6b4308, Y1 = 0xb07210, Y2 = 0xf0ad1e, Y3 = 0xffde66, Y4 = 0xfff8cf;
    static final int P0 = 0x3b135c, P1 = 0x6b22a3, P2 = 0xa244e8, P3 = 0xd388ff, P4 = 0xf6dcff;
    static final int E0 = 0x0e472d, E1 = 0x1a7a4c, E2 = 0x2cc278, E3 = 0x6ef7b2, E4 = 0xd6ffea;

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

    static void drawDysonBasePlate() {
        rim(0, 0, 32, 32, B, D, K);
        rim(2, 2, 28, 28, L, A, D);
        // Gold-titanium diagonal Dyson thermal radiators
        for (int i = 5; i <= 25; i += 5) {
            line(D, 4, i, 27, i);
            line(B, 4, i + 1, 27, i + 1);
        }
        // Radiant solar-gold corner rivets
        for (int[] c : new int[][]{{3, 3}, {26, 3}, {3, 26}, {26, 26}}) {
            rect(K, c[0], c[1], 3, 3);
            rect(G2, c[0], c[1], 2, 2);
            px(c[0], c[1], G4);
        }
    }

    static void drawMatrixCube(int c0, int c1, int c2, int c3, int c4) {
        start(true);
        // Crisp 32x32 isometric DSP matrix hypercube inside 3..28 (margin >= 3)
        // Outer dark silhouette
        poly(K, 16, 3, 28, 9, 28, 23, 16, 29, 4, 23, 4, 9);
        // Top diamond face (brightest)
        poly(c3, 16, 4, 27, 9, 16, 15, 5, 9);
        poly(c4, 16, 6, 23, 9, 16, 13, 9, 9);
        // Left face (medium glow)
        poly(c2, 5, 10, 15, 16, 15, 28, 5, 22);
        poly(c3, 7, 13, 13, 17, 13, 25, 7, 21);
        // Right face (deep shade)
        poly(c1, 17, 16, 27, 10, 27, 22, 17, 28);
        poly(c0, 19, 18, 25, 14, 25, 21, 19, 25);
        // Metallic titanium cube wireframe struts & bright energy core lines
        line(D, 16, 4, 27, 9, 27, 22, 16, 28, 5, 22, 5, 9, 16, 4);
        line(L, 16, 15, 16, 28);
        line(L, 5, 10, 16, 15, 27, 10);
        // Glowing central prism node
        rect(c4, 15, 14, 2, 3);
        px(16, 8, W); px(15, 15, W); px(10, 18, c4); px(22, 17, c3);
    }

    public static void main(String[] args) throws Exception {
        // 1. Dyson Engineering Casing block face (32x32)
        start(false);
        drawDysonBasePlate();
        rim(6, 6, 20, 20, G1, D, G3);
        rect(G2, 8, 8, 16, 16);
        rect(D, 10, 10, 12, 12);
        // Crossing golden-cyan waveguide conduit
        rect(T0, 13, 7, 6, 18);
        rect(T2, 14, 8, 4, 16);
        rect(G3, 15, 10, 2, 12);
        px(15, 11, G4); px(16, 16, T4); px(15, 20, G4);
        saveBlock("dyson_casing");

        // 2. EM-Rail Ejector controller front face
        start(false);
        drawDysonBasePlate();
        rect(K, 4, 4, 24, 24);
        rim(5, 5, 22, 22, G2, D, K);
        // Twin vertical electromagnetic rail coils + central golden launch slot
        rect(G1, 7, 7, 4, 15);
        rect(G3, 8, 8, 2, 13);
        rect(G1, 21, 7, 4, 15);
        rect(G3, 22, 8, 2, 13);
        // Central plasma accelerator aperture
        rect(T0, 12, 7, 8, 15);
        rect(T2, 13, 8, 6, 13);
        poly(G3, 16, 9, 18, 13, 16, 17, 14, 13);
        rect(T4, 15, 11, 2, 4);
        // Bottom power gauge
        rect(K, 7, 23, 18, 3);
        rect(T3, 8, 24, 7, 1);
        rect(G3, 16, 24, 8, 1);
        saveBlock("rail_ejector_front");

        // 3. Ray Receiver controller front face
        start(false);
        drawDysonBasePlate();
        rect(K, 4, 4, 24, 24);
        rim(5, 5, 22, 22, G3, G0, K);
        // Deep parabolic solar-plasma receiver dish
        rect(G0, 7, 7, 18, 15);
        poly(G1, 16, 7, 24, 14, 16, 21, 8, 14);
        poly(G2, 16, 9, 22, 14, 16, 19, 10, 14);
        poly(G3, 16, 11, 20, 14, 16, 17, 12, 14);
        rect(G4, 15, 13, 2, 2);
        px(16, 14, W);
        // Violet graviton lens indicator ticks
        px(9, 9, P3); px(22, 9, P3); px(9, 19, T3); px(22, 19, T3);
        // Bottom output bar
        rect(K, 7, 23, 18, 3);
        rect(E2, 8, 24, 9, 1);
        rect(G3, 18, 24, 6, 1);
        saveBlock("ray_receiver_front");

        // 4. Dyson Tower Top Face
        start(false);
        drawDysonBasePlate();
        rect(K, 5, 5, 22, 22);
        rect(D, 6, 6, 20, 20);
        // Octagonal gold collector ring + radiant cyan core
        poly(G1, 11, 7, 21, 7, 25, 11, 25, 21, 21, 25, 11, 25, 7, 21, 7, 11);
        poly(G3, 12, 9, 20, 9, 23, 12, 23, 20, 20, 23, 12, 23, 9, 20, 9, 12);
        rect(T1, 11, 11, 10, 10);
        rect(T3, 13, 13, 6, 6);
        rect(G4, 15, 15, 2, 2);
        saveBlock("dyson_top");

        // 5. Unified 5-Color DSP/GTNH Matrix Cubes (all matching canonical Green Matrix style!)
        drawMatrixCube(B0, B1, B2, B3, B4);
        saveItem("matrix_blue");

        drawMatrixCube(R0, R1, R2, R3, R4);
        saveItem("matrix_red");

        drawMatrixCube(Y0, Y1, Y2, Y3, Y4);
        saveItem("matrix_yellow");

        drawMatrixCube(P0, P1, P2, P3, P4);
        saveItem("matrix_purple");

        drawMatrixCube(E0, E1, E2, E3, E4);
        saveItem("matrix_green");

        // 7. Solar Sail (32x32 GTNH hexagonal golden gossamer photovoltaic sail)
        start(true);
        poly(K, 16, 3, 28, 10, 28, 22, 16, 29, 4, 22, 4, 10);
        // Radiant golden-foil facets with specular gradient
        poly(G2, 16, 4, 27, 10, 27, 22, 16, 28, 5, 22, 5, 10);
        poly(G3, 16, 5, 26, 11, 16, 16, 6, 11);
        poly(G1, 16, 16, 26, 21, 16, 27, 6, 21);
        poly(G4, 16, 6, 21, 10, 16, 13, 11, 10);
        // Dark titanium radial tension spokes
        line(D, 16, 4, 16, 28);
        line(D, 5, 10, 27, 22);
        line(D, 27, 10, 5, 22);
        line(L, 16, 4, 27, 10, 27, 22, 16, 28, 5, 22, 5, 10, 16, 4);
        // Central cyan photon anchor node
        rect(K, 13, 13, 6, 6);
        rect(T2, 14, 14, 4, 4);
        rect(T4, 15, 15, 2, 2);
        saveItem("solar_sail");

        // 8. Graviton Lens (32x32 GTNH precision emerald-violet lens in titanium gimbal ring)
        start(true);
        // Outer titanium mounting ring (margin >= 3)
        poly(K, 11, 3, 21, 3, 29, 11, 29, 21, 21, 29, 11, 29, 3, 21, 3, 11);
        poly(A, 11, 4, 21, 4, 28, 11, 28, 21, 21, 28, 11, 28, 4, 21, 4, 11);
        poly(L, 12, 5, 20, 5, 27, 12, 27, 20, 20, 27, 12, 27, 5, 20, 5, 12);
        // 4 gold cardinal clamps
        rect(G2, 14, 3, 4, 3); rect(G3, 15, 4, 2, 1);
        rect(G2, 14, 26, 4, 3); rect(G3, 15, 27, 2, 1);
        rect(G2, 3, 14, 3, 4); rect(G3, 4, 15, 1, 2);
        rect(G2, 26, 14, 3, 4); rect(G3, 27, 15, 1, 2);
        // Inner refractive emerald-violet graviton crystal lens
        poly(K, 12, 7, 20, 7, 25, 12, 25, 20, 20, 25, 12, 25, 7, 20, 7, 12);
        poly(P1, 13, 8, 19, 8, 24, 13, 24, 19, 19, 24, 13, 24, 8, 19, 8, 13);
        poly(E2, 13, 10, 19, 10, 22, 13, 22, 19, 19, 22, 13, 22, 10, 19, 10, 13);
        poly(E3, 14, 11, 18, 11, 20, 14, 20, 18, 18, 20, 14, 20, 11, 18, 11, 14);
        // Crisp diagonal specular glint
        rect(E4, 12, 11, 3, 3);
        px(13, 12, W); px(14, 13, W); px(19, 19, P3);
        saveItem("graviton_lens");

        System.out.println("Generated GTNH 32x32 DysonArt: 4 block faces + 4 mid-game item sprites!");
    }
}
