// Run from project root: java tools/art/StellarisArt.java
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import javax.imageio.ImageIO;

/**
 * Canonical GTNH 32x32 item sprites for sencly_stellaris.
 * Palette and crisp anti-alias-off pixel conventions follow tools/art/industrial/{Render,OrbitalArt,Matrix}.java.
 */
public class StellarisArt {
    static BufferedImage img;
    static Graphics2D g;

    // Steel / housing (aligned with OrbitalArt & Render)
    static final int K = 0x302d32, D = 0x494850, A = 0x68676c, B = 0x8f9091, L = 0xbdbbb2, W = 0xe5e2d1;
    // Copper / brass / exhaust accents (aligned with Render)
    static final int C0 = 0x652e18, C1 = 0x984422, C2 = 0xc66733, C3 = 0xec9653, C4 = 0xffca88, C5 = 0xffe8b8;
    // Sci-fi teal / plasma / holo (aligned with OrbitalArt)
    static final int T0 = 0x1a3440, T1 = 0x275057, T2 = 0x3b787f, T3 = 0x5ca49f, T4 = 0x9ad1b9, T5 = 0xd6e8ce;
    // Iconic GregTech Titanium silvery-lavender metallic ramp
    static final int TI0 = 0x382e4a, TI1 = 0x554a6c, TI2 = 0x786c92, TI3 = 0x9d93ba, TI4 = 0xc4bedc, TI5 = 0xe6e3f5, TI6 = 0xfaf9ff;
    // Dark slag / rock matrix for raw ore
    static final int R0 = 0x282730, R1 = 0x43424d, R2 = 0x605f6b;

    static void start() {
        img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    static void px(int x, int y, int col) {
        if (x >= 0 && x < 32 && y >= 0 && y < 32) img.setRGB(x, y, 0xff000000 | col);
    }

    static void rect(int col, int x, int y, int w, int h) {
        g.setColor(new Color(col));
        g.fillRect(x, y, w, h);
    }

    static void poly(int col, int... xy) {
        Polygon p = new Polygon();
        for (int i = 0; i < xy.length; i += 2) p.addPoint(xy[i], xy[i + 1]);
        g.setColor(new Color(col));
        g.fillPolygon(p);
        g.drawPolygon(p);
    }

    static void line(int col, int... xy) {
        g.setColor(new Color(col));
        for (int i = 2; i < xy.length; i += 2) g.drawLine(xy[i - 2], xy[i - 1], xy[i], xy[i + 1]);
    }

    static void oval(int col, int x, int y, int w, int h) {
        g.setColor(new Color(col));
        g.fillOval(x, y, w, h);
        g.drawOval(x, y, w, h);
    }

    static void save(Path dir, String name) throws Exception {
        g.dispose();
        int min = 32;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                int alpha = img.getRGB(x, y) >>> 24;
                if (alpha != 0 && alpha != 255) {
                    throw new AssertionError(name + ": semi-transparent pixel at " + x + "," + y);
                }
                if (alpha != 0) {
                    min = Math.min(min, Math.min(Math.min(x, 31 - x), Math.min(y, 31 - y)));
                }
            }
        }
        if (min < 2) throw new AssertionError(name + ": margin too tight (" + min + ")");
        Files.createDirectories(dir);
        ImageIO.write(img, "png", dir.resolve(name + ".png").toFile());
    }

    /** 1. Star Chart: GTNH field holo-tablet displaying a star, twin orbits, homeworld & titanium planet. */
    static void starChart(Path dir) throws Exception {
        start();
        // Top-right sensor antenna stub
        rect(K, 22, 2, 3, 5);
        rect(B, 23, 3, 1, 3);
        px(23, 2, W);
        // Chamfered armored casing
        poly(K, 4, 5, 27, 5, 29, 7, 29, 25, 27, 27, 4, 27, 2, 25, 2, 7);
        poly(D, 5, 6, 26, 6, 28, 8, 28, 24, 26, 26, 5, 26, 3, 24, 3, 8);
        poly(B, 5, 6, 26, 6, 27, 7, 27, 23, 25, 25, 5, 25, 3, 23, 3, 8);
        // Crisp top-left metallic highlight & copper corner latches
        line(W, 5, 6, 25, 6);
        line(L, 3, 8, 3, 22);
        line(A, 27, 8, 27, 23);
        line(A, 5, 25, 25, 25);
        for (int[] c : new int[][]{{4, 6}, {25, 6}, {4, 24}, {25, 24}}) {
            rect(C0, c[0], c[1], 3, 2);
            rect(C3, c[0], c[1], 2, 1);
        }
        // Recessed cosmic chart screen
        rect(K, 5, 8, 21, 15);
        rect(0x132030, 6, 9, 19, 13);
        // Subtle astro-grid lines
        for (int x = 10; x <= 20; x += 5) line(0x1c3144, x, 9, x, 21);
        for (int y = 12; y <= 18; y += 3) line(0x1c3144, 6, y, 24, y);
        // Outer and inner orbit ellipses (crisp pixels)
        g.setColor(new Color(T2));
        g.drawOval(7, 10, 16, 10);
        g.setColor(new Color(T3));
        g.drawOval(10, 12, 10, 6);
        // Central golden star
        rect(C2, 14, 14, 3, 3);
        rect(C4, 14, 14, 2, 2);
        px(15, 15, C5);
        px(15, 13, C3); px(15, 17, C3); px(13, 15, C3); px(17, 15, C3);
        // Homeworld (teal) on inner orbit
        rect(T4, 10, 14, 2, 2);
        px(10, 14, T5);
        // Neighboring titanium world (lavender-silver) on outer orbit
        rect(TI3, 21, 11, 3, 3);
        rect(TI5, 21, 11, 2, 2);
        px(21, 11, TI6);
        // Background star specks
        px(8, 19, T4); px(23, 19, TI4); px(8, 10, W);
        // Bottom bezel indicator LEDs & button
        rect(K, 7, 24, 3, 2); px(8, 24, T4);
        rect(K, 11, 24, 3, 2); px(12, 24, C4);
        rect(K, 15, 24, 3, 2); px(16, 24, TI4);
        rect(K, 20, 24, 4, 2); rect(A, 21, 24, 2, 1);
        save(dir, "star_chart");
    }

    /** 2. Orbital Thruster: diagonal heavy aerospace plasma thruster with copper manifold, cyan core & wide bell. */
    static void orbitalThruster(Path dir) throws Exception {
        start();
        // Upper-left armored mounting bulkhead & twin feed pipes
        for (int i = 0; i < 2; i++) {
            int x = 3 + i * 5, y = 7 - i * 4;
            rect(K, x, y, 4, 4);
            rect(C2, x + 1, y + 1, 2, 2);
            px(x + 1, y + 1, C4);
        }
        poly(K, 4, 11, 11, 4, 15, 4, 18, 7, 7, 18, 4, 15);
        poly(A, 5, 11, 11, 5, 14, 5, 16, 7, 7, 16, 5, 14);
        poly(L, 6, 11, 11, 6, 13, 6, 15, 8, 9, 14, 6, 12);
        // Main armored plasma chamber
        poly(K, 7, 13, 13, 7, 20, 14, 14, 20);
        poly(D, 8, 13, 13, 8, 19, 14, 14, 19);
        poly(B, 9, 13, 13, 9, 17, 13, 13, 17);
        line(W, 9, 12, 12, 9);
        // Copper thermal manifold bands wrapping chamber
        for (int off : new int[]{0, 4}) {
            int x = 10 + off, y = 16 - off;
            line(C0, x - 3, y - 3, x + 2, y + 2);
            line(C2, x - 2, y - 3, x + 2, y + 1);
            line(C4, x - 2, y - 4, x + 1, y - 1);
        }
        // Cyan plasma viewing core
        poly(K, 11, 13, 13, 11, 16, 14, 14, 16);
        poly(T2, 12, 13, 13, 12, 15, 14, 14, 15);
        px(13, 13, T4);
        px(14, 14, T5);
        // Titanium-reinforced throat collar
        poly(TI0, 14, 20, 20, 14, 22, 16, 16, 22);
        poly(TI2, 15, 19, 19, 15, 21, 17, 17, 21);
        line(TI5, 15, 19, 19, 15);
        // Wide flared de Laval exhaust bell (bottom-right)
        poly(K, 15, 22, 22, 15, 29, 19, 29, 24, 24, 29, 19, 29);
        poly(D, 16, 22, 22, 16, 28, 20, 20, 28);
        poly(A, 17, 22, 22, 17, 26, 19, 19, 26);
        poly(L, 18, 21, 21, 18, 24, 19, 19, 24);
        line(W, 18, 21, 21, 18);
        // Copper thermal lip around exhaust bell
        line(C1, 20, 28, 28, 20);
        line(C3, 21, 27, 27, 21);
        // Inner nozzle mouth + crisp cyan-white plasma core glow
        poly(K, 21, 28, 28, 21, 28, 24, 24, 28);
        poly(T1, 22, 27, 27, 22, 27, 24, 24, 27);
        poly(T3, 23, 27, 27, 23, 26, 25, 25, 26);
        px(24, 24, T4);
        px(25, 25, T5);
        // Compact angled structural strut ribs
        line(K, 14, 8, 19, 13);
        line(TI4, 15, 8, 19, 12);
        line(K, 8, 14, 13, 19);
        line(TI3, 8, 15, 12, 19);
        save(dir, "orbital_thruster");
    }

    /** 3. Raw Titanium: craggy angular metallic ore cluster with sharp crystal facets and dark host rock. */
    static void rawTitanium(Path dir) throws Exception {
        start();
        // Craggy asymmetric ore silhouette (jagged protrusions, not round)
        poly(TI0, 4, 18, 7, 13, 6, 9, 11, 5, 15, 6, 19, 3, 24, 6, 23, 10, 28, 13, 27, 19, 23, 22, 22, 26, 15, 28, 11, 25, 6, 26, 4, 22);
        // Dark host-rock matrix backing
        poly(R1, 5, 18, 8, 13, 7, 9, 11, 6, 15, 7, 19, 4, 23, 6, 22, 10, 27, 13, 26, 18, 22, 21, 21, 25, 15, 27, 11, 24, 7, 25, 5, 22);
        poly(R0, 13, 17, 26, 14, 26, 18, 21, 25, 15, 27, 11, 24, 12, 20);
        // Sharp upper-left crystal prism
        poly(TI1, 7, 13, 7, 9, 11, 6, 16, 8, 15, 14, 10, 16);
        poly(TI3, 8, 12, 8, 9, 11, 7, 15, 9, 14, 13, 10, 14);
        poly(TI5, 9, 10, 11, 7, 14, 8, 12, 11, 9, 11);
        px(11, 8, TI6); px(12, 8, TI6);
        // Dominant central-right faceted titanium spire (pointing up-right)
        poly(TI1, 14, 11, 19, 4, 23, 6, 22, 12, 18, 17, 13, 15);
        poly(TI3, 15, 11, 19, 5, 22, 7, 20, 12, 17, 15, 14, 14);
        poly(TI4, 16, 10, 19, 5, 21, 7, 18, 12, 16, 12);
        poly(TI5, 17, 8, 19, 5, 20, 7, 18, 9);
        px(19, 6, TI6);
        // Protruding far-right angular nugget
        poly(TI1, 20, 13, 26, 13, 26, 18, 21, 21, 18, 18);
        poly(TI3, 21, 14, 25, 14, 25, 17, 21, 19, 19, 17);
        poly(TI4, 21, 14, 24, 14, 23, 16, 21, 16);
        px(23, 14, TI6);
        // Lower-left angular metallic vein block
        poly(TI1, 5, 19, 10, 16, 15, 19, 13, 24, 7, 25, 5, 22);
        poly(TI3, 6, 19, 10, 17, 14, 19, 12, 23, 7, 23, 6, 21);
        poly(TI4, 7, 19, 10, 17, 12, 19, 9, 21, 7, 21);
        px(9, 18, TI5); px(10, 18, TI6);
        // Lower-right smaller crystal glint
        poly(TI2, 15, 21, 19, 20, 21, 24, 16, 26, 14, 24);
        poly(TI4, 16, 21, 19, 21, 19, 23, 16, 24);
        px(17, 21, TI5);
        // Deep rock crevices separating crystal facets
        line(R0, 15, 9, 15, 15, 10, 16);
        line(R0, 15, 15, 19, 19, 21, 22);
        line(R2, 6, 16, 9, 15);
        save(dir, "raw_titanium");
    }

    /** 4. Titanium Dust: authentic GregTech 32x32 shaded metallic powder mound with crisp granular dither. */
    static void titaniumDust(Path dir) throws Exception {
        start();
        // Classic GTNH powder mound silhouette (rounded peak, gently spread base)
        poly(TI0, 4, 23, 6, 18, 10, 12, 14, 8, 18, 8, 22, 12, 26, 18, 28, 23, 26, 26, 20, 27, 11, 27, 6, 26);
        // Base shadow body
        poly(TI1, 5, 23, 7, 18, 11, 12, 14, 9, 18, 9, 21, 12, 25, 18, 27, 23, 25, 25, 20, 26, 11, 26, 7, 25);
        // Mid-tone powder body
        poly(TI2, 6, 22, 8, 17, 11, 12, 14, 9, 18, 9, 21, 13, 24, 18, 25, 22, 21, 25, 11, 25, 7, 24);
        // Sunlit left-and-top slope
        poly(TI3, 7, 21, 9, 16, 12, 12, 14, 9, 17, 9, 19, 13, 20, 18, 18, 23, 10, 23, 7, 22);
        // Bright crown highlight
        poly(TI4, 9, 19, 11, 14, 14, 10, 16, 10, 17, 13, 16, 17, 12, 20, 9, 20);
        poly(TI5, 11, 16, 13, 11, 15, 10, 16, 12, 14, 16, 11, 17);
        // Crisp GTNH metallic powder grain sparkles & shaded specks (deterministic)
        int[][] bright = {
            {13, 11}, {14, 10}, {12, 13}, {15, 12}, {11, 15}, {14, 14}, {10, 18},
            {13, 17}, {16, 16}, {9, 21}, {12, 20}, {15, 19}, {18, 15}, {11, 22}
        };
        for (int[] p : bright) px(p[0], p[1], TI6);
        int[][] hi = {
            {17, 12}, {18, 14}, {19, 16}, {16, 20}, {14, 22}, {17, 22}, {8, 20}, {20, 19}
        };
        for (int[] p : hi) px(p[0], p[1], TI4);
        int[][] shade = {
            {19, 18}, {21, 17}, {22, 20}, {20, 22}, {23, 22}, {16, 24}, {13, 24},
            {24, 21}, {18, 24}, {9, 24}, {15, 21}, {21, 24}
        };
        for (int[] p : shade) px(p[0], p[1], TI1);
        // Tiny stray dust grains flanking the mound base (authentic GTNH detail)
        rect(TI0, 3, 25, 2, 2); px(3, 25, TI3);
        rect(TI0, 27, 25, 2, 2); px(27, 25, TI2);
        px(6, 27, TI0); px(24, 27, TI0);
        save(dir, "titanium_dust");
    }

    /** 5. Titanium Ingot: iconic GregTech 32x32 isometric beveled metallic bar with diagonal sheen. */
    static void titaniumIngot(Path dir) throws Exception {
        start();
        // Outer dark contour of angled isometric ingot
        poly(TI0, 3, 18, 17, 7, 23, 7, 29, 11, 29, 16, 15, 26, 9, 26, 3, 22);
        // Shaded bottom-right side wall
        poly(TI1, 14, 25, 28, 15, 28, 12, 14, 22);
        poly(TI2, 15, 24, 27, 15, 27, 13, 15, 22);
        // Front-left bevel face
        poly(TI2, 4, 21, 9, 25, 14, 25, 14, 22, 9, 22, 4, 18);
        poly(TI3, 5, 21, 9, 24, 13, 24, 13, 22, 9, 22, 5, 19);
        // Top beveled plateau face
        poly(TI3, 4, 18, 17, 8, 22, 8, 28, 12, 14, 22, 9, 22);
        // Inner raised ingot crown
        poly(TI4, 6, 18, 17, 9, 21, 9, 26, 12, 14, 21, 10, 21);
        // Metallic specular sheen bands across the top plateau (GregTech signature glint)
        poly(TI5, 8, 17, 17, 10, 21, 10, 22, 11, 13, 19, 10, 19);
        poly(TI6, 11, 15, 17, 10, 19, 10, 13, 16);
        // Secondary crisp specular highlight near bottom-left corner
        line(TI5, 17, 16, 22, 12);
        line(TI6, 18, 15, 21, 12);
        // Crisp bevel rim edges
        line(TI5, 5, 18, 17, 8, 22, 8);
        line(TI4, 9, 22, 14, 22, 27, 12);
        line(TI0, 14, 22, 14, 25);
        line(TI1, 4, 19, 9, 22);
        // Tiny dark cast-mark notch on front bevel
        px(11, 23, TI1);
        save(dir, "titanium_ingot");
    }

    /** 6. Titanium Alloy: heavy GTNH aerospace riveted plate with structural ribs & teal composite inlay. */
    static void titaniumAlloy(Path dir) throws Exception {
        start();
        // Thick square-chamfered dense plate with lower 3D edge thickness
        poly(K, 4, 4, 27, 4, 29, 6, 29, 26, 26, 29, 5, 29, 3, 27, 3, 6);
        // Bottom/right 3D plate thickness bevel
        poly(TI0, 5, 26, 26, 26, 28, 24, 28, 26, 25, 28, 5, 28, 4, 27);
        poly(TI1, 26, 6, 28, 6, 28, 25, 26, 26);
        // Main top face (titanium metallic base)
        poly(TI2, 5, 5, 26, 5, 27, 6, 27, 25, 25, 26, 5, 26, 4, 25, 4, 6);
        // Top-left bright bevel & diagonal brushed-metal sheen
        poly(TI3, 5, 5, 25, 5, 25, 24, 5, 24);
        poly(TI4, 6, 6, 22, 6, 6, 22);
        poly(TI5, 7, 7, 15, 7, 7, 15);
        line(TI6, 5, 5, 25, 5);
        line(TI5, 5, 5, 5, 24);
        // Recessed central structural aerospace core (horizontal laminated ribs + cyan composite inlay)
        rect(TI0, 9, 9, 13, 13);
        rect(D, 10, 10, 11, 11);
        // Machined horizontal steel-titanium reinforcement slats
        for (int y : new int[]{11, 18}) {
            rect(TI1, 10, y, 11, 2);
            rect(TI3, 10, y, 10, 1);
            px(11, y, TI5);
        }
        // Central glowing cyan composite strut bar
        rect(K, 10, 13, 11, 5);
        rect(T1, 11, 14, 9, 3);
        rect(T3, 11, 14, 8, 2);
        rect(T4, 11, 14, 6, 1);
        px(12, 14, T5); px(13, 14, T5);
        // Vertical clamp pins holding the composite core
        for (int x : new int[]{12, 18}) {
            rect(K, x, 13, 2, 5);
            rect(B, x, 14, 1, 3);
            px(x, 14, W);
        }
        // Secondary machined groove lines
        line(TI1, 9, 22, 22, 22, 22, 9);
        line(TI5, 9, 9, 21, 9);
        line(TI4, 9, 9, 9, 21);
        // Corner aerospace brass/titanium rivets
        for (int[] r : new int[][]{{6, 6}, {22, 6}, {6, 22}, {22, 22}}) {
            rect(K, r[0], r[1], 3, 3);
            rect(C2, r[0], r[1], 2, 2);
            px(r[0], r[1], C4);
        }
        save(dir, "titanium_alloy");
    }

    /** 7. Starship: sleek GTNH 32x32 delta-wing personal starfighter pointing upper-right with cyan canopy & twin thrusters. */
    static void starship(Path dir) throws Exception {
        start();
        // Outer dark armored contour of swept delta-wing starfighter (nose upper-right 28,4; tail lower-left 5,27)
        poly(K, 28, 4, 24, 14, 27, 22, 23, 26, 15, 22, 11, 27, 6, 26, 5, 21, 10, 17, 6, 9, 10, 5, 18, 8);
        // Upper swept wing (left-top) & lower swept wing (right-bottom)
        poly(A, 10, 6, 18, 9, 13, 15, 7, 10);
        poly(L, 10, 7, 16, 9, 12, 13, 8, 10);
        line(W, 10, 7, 15, 9);
        poly(D, 17, 19, 23, 14, 26, 21, 23, 25, 16, 21);
        poly(A, 18, 19, 23, 15, 25, 21, 23, 24, 17, 21);
        // Copper aerospace wingtip trim stripes
        line(C2, 8, 8, 10, 6);
        line(C3, 9, 8, 11, 7);
        line(C2, 23, 24, 25, 22);
        line(C3, 22, 24, 24, 22);
        // Central metallic fuselage spine
        poly(TI2, 27, 5, 23, 13, 13, 23, 9, 19, 19, 9);
        poly(TI4, 26, 6, 21, 13, 13, 21, 11, 19, 19, 11);
        poly(TI5, 25, 7, 21, 11, 15, 17, 14, 16, 20, 10);
        px(26, 6, TI6); px(25, 7, TI6);
        // Pressurized glowing cyan cockpit canopy
        poly(K, 22, 8, 24, 10, 19, 15, 17, 13);
        poly(T2, 22, 9, 23, 10, 19, 14, 18, 13);
        line(T4, 21, 10, 19, 12);
        px(21, 10, T5);
        // Twin rear engine nacelles + blazing cyan pulse cores
        poly(D, 10, 19, 13, 22, 10, 26, 6, 25, 6, 21);
        poly(B, 10, 20, 12, 22, 9, 25, 7, 24, 7, 22);
        rect(T2, 6, 22, 3, 3);
        rect(T4, 6, 23, 2, 2);
        px(6, 24, T5);
        px(8, 25, T4);
        px(5, 25, T3);
        save(dir, "starship");
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args.length > 0
                ? args[0]
                : "modules/stellaris/src/main/resources/assets/sencly_stellaris/textures/item");
        starChart(out);
        orbitalThruster(out);
        rawTitanium(out);
        titaniumDust(out);
        titaniumIngot(out);
        titaniumAlloy(out);
        starship(out);
        System.out.println("Generated 7 GTNH 32x32 Stellaris item sprites in " + out);
    }
}
