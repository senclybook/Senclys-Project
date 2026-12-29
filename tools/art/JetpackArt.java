import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * White-Orange Aerospace Jetpack & Vector Jetpack Mk.II texture generator.
 * Generates 64x64 inventory icons (jetpack.png, vector_jetpack.png) and 128x128 (4x HD)
 * player-back entity atlas (entity/jetpack.png) matched to JetpackLayer's 32x32 UV grid.
 * Run from project root: java tools/art/JetpackArt.java [rootDir]
 */
public final class JetpackArt {
    private static final int LINE = 0x101c2b;
    private static final int WHITE_HI = 0xf7fafc, WHITE_MID = 0xe1eaf0, WHITE_LO = 0xb4c4d2, WHITE_SH = 0x869bac;
    private static final int ORG_HI = 0xffb04c, ORG_MID = 0xf28524, ORG_LO = 0xc25514, ORG_DARK = 0x7b300c;
    private static final int CARB_HI = 0x4b5e70, CARB_MID = 0x2a3847, CARB_LO = 0x17212d, CARB_DEEP = 0x0c131c;
    private static final int CYAN_GLINT = 0xecffff, CYAN_HI = 0x4ff3ff, CYAN_MID = 0x18b4c4, CYAN_LO = 0x094959, CYAN_DEEP = 0x052431;

    private BufferedImage img;
    private Graphics2D g;

    private void begin(int w, int h) {
        if (g != null) g.dispose();
        img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
    }

    private void rect(int rgb, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        g.setColor(new Color(rgb));
        g.fillRect(x, y, w, h);
    }

    private void gradRect(int x, int y, int w, int h, int c1, int c2, boolean horiz) {
        if (w <= 0 || h <= 0) return;
        g.setPaint(horiz
            ? new GradientPaint(x, y, new Color(c1, true), x + w, y, new Color(c2, true))
            : new GradientPaint(x, y, new Color(c1, true), x, y + h, new Color(c2, true)));
        g.fillRect(x, y, w, h);
    }

    private void cylRect(int x, int y, int w, int h, int sh, int hi, int mid, int deep) {
        if (w <= 0 || h <= 0) return;
        int split = Math.max(1, (int) Math.round(w * 0.34));
        int midEnd = Math.max(split + 1, (int) Math.round(w * 0.75));
        gradRect(x, y, split, h, 0xff000000 | sh, 0xff000000 | hi, true);
        gradRect(x + split, y, midEnd - split, h, 0xff000000 | hi, 0xff000000 | mid, true);
        if (midEnd < w) gradRect(x + midEnd, y, w - midEnd, h, 0xff000000 | mid, 0xff000000 | deep, true);
    }

    private void bevelPlate(int x, int y, int w, int h, int topCol, int botCol, int border) {
        if (w < 3 || h < 3) return;
        rect(border, x, y, w, h);
        gradRect(x + 1, y + 1, w - 2, h - 2, 0xff000000 | topCol, 0xff000000 | botCol, false);
        g.setColor(new Color(255, 255, 255, 115));
        g.fillRect(x + 1, y + 1, w - 2, 1);
        g.setColor(new Color(255, 255, 255, 50));
        g.fillRect(x + 1, y + 2, 1, Math.max(0, h - 4));
        g.setColor(new Color(10, 18, 28, 120));
        g.fillRect(x + 1, y + h - 2, w - 2, 1);
        g.setColor(new Color(10, 18, 28, 70));
        g.fillRect(x + w - 2, y + 2, 1, Math.max(0, h - 4));
    }

    private void cylPlate(int x, int y, int w, int h, int sh, int hi, int mid, int deep, int border) {
        if (w < 3 || h < 3) return;
        rect(border, x, y, w, h);
        cylRect(x + 1, y + 1, w - 2, h - 2, sh, hi, mid, deep);
        g.setColor(new Color(255, 255, 255, 120));
        g.fillRect(x + 1, y + 1, w - 2, 1);
        g.setColor(new Color(10, 18, 28, 115));
        g.fillRect(x + 1, y + h - 2, w - 2, 1);
    }

    private void seamH(int x, int y, int w) {
        if (w <= 0) return;
        g.setColor(new Color(10, 18, 28, 180));
        g.fillRect(x, y, w, 1);
        g.setColor(new Color(255, 255, 255, 95));
        g.fillRect(x, y + 1, w, 1);
    }

    private void bolt(int x, int y) {
        g.setColor(new Color(14, 22, 32, 215));
        g.fillRect(x, y, 2, 2);
        g.setColor(new Color(220, 236, 246, 230));
        g.fillRect(x, y, 1, 1);
    }

    private void glowGauge(int x, int y, int w, int h) {
        bevelPlate(x, y, w, h, CARB_HI, CARB_DEEP, CARB_DEEP);
        int ix = x + 2, iy = y + 2, iw = w - 4, ih = h - 4;
        if (iw <= 0 || ih <= 0) return;
        gradRect(ix, iy, iw, ih, 0xff44f0ff, 0xff0c6878, false);
        g.setColor(new Color(235, 255, 255, 210));
        g.fillRect(ix + 1, iy + 1, Math.max(1, iw / 2), Math.max(1, ih / 3));
        // Subtle segmented plasma cell ticks
        g.setColor(new Color(6, 36, 49, 130));
        for (int sy = iy + 3; sy < iy + ih - 1; sy += 3) g.fillRect(ix, sy, iw, 1);
    }

    private void drawPlume(int cx, int topY, int w, int h, boolean vector) {
        var prevAA = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int hw = Math.max(3, (vector ? w + 2 : w) / 2);
        // Tapered supersonic ion plasma cone
        Polygon outer = new Polygon(
            new int[]{cx - hw, cx + hw, cx + Math.max(2, hw / 2), cx, cx - Math.max(2, hw / 2)},
            new int[]{topY, topY, topY + (int) (h * 0.58), topY + h, topY + (int) (h * 0.58)}, 5);
        g.setPaint(new GradientPaint(cx, topY, new Color(55, 240, 255, 215), cx, topY + h, new Color(18, 155, 220, 0)));
        g.fillPolygon(outer);
        int ihw = Math.max(2, hw - 2);
        Polygon inner = new Polygon(
            new int[]{cx - ihw, cx + ihw, cx},
            new int[]{topY, topY, topY + (int) (h * 0.78)}, 3);
        g.setPaint(new GradientPaint(cx, topY, new Color(240, 255, 255, 250), cx, topY + h * 0.78f, new Color(80, 245, 255, 45)));
        g.fillPolygon(inner);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, prevAA);
    }

    private void drawJetpackIcon(boolean vector) {
        begin(64, 64);
        // Optional Mk.II swept aerospace stabilizer winglets behind twin tanks
        if (vector) {
            for (int side : new int[]{-1, 1}) {
                int[] xs = side < 0
                    ? new int[]{2, 13, 13, 5, 2}
                    : new int[]{62, 51, 51, 59, 62};
                int[] ys = {15, 11, 39, 36, 24};
                g.setColor(new Color(LINE));
                g.fillPolygon(xs, ys, 5);
                int[] ixs = side < 0
                    ? new int[]{4, 12, 12, 6, 4}
                    : new int[]{60, 52, 52, 58, 60};
                int[] iys = {17, 13, 36, 34, 24};
                var prevClip = g.getClip();
                g.setClip(new Polygon(ixs, iys, 5));
                gradRect(side < 0 ? 3 : 51, 13, 10, 25, 0xfff5fafc, 0xff9fb2c2, false);
                gradRect(side < 0 ? 3 : 51, 20, 10, 6, 0xffffb04c, 0xffc65714, false);
                g.setClip(prevClip);
                // Glowing cyan wingtip nav strobe
                rect(CYAN_HI, side < 0 ? 4 : 58, 18, 2, 7);
                rect(CYAN_GLINT, side < 0 ? 4 : 59, 19, 1, 4);
            }
        }

        // Top carry arch / telemetry bridge
        bevelPlate(22, vector ? 4 : 6, 20, 10, CARB_HI, CARB_DEEP, LINE);
        rect(LINE, 26, vector ? 7 : 9, 12, 5);
        if (vector) {
            gradRect(27, 8, 10, 3, 0xff4ff3ff, 0xff169cb0, false);
        } else {
            rect(CARB_DEEP, 27, 10, 10, 3);
        }

        // Central armored titanium manifold chassis
        int midY = vector ? 11 : 13;
        int midH = vector ? 36 : 34;
        bevelPlate(20, midY, 24, midH, CARB_HI, CARB_DEEP, LINE);
        cylPlate(22, midY + 2, 20, 16, CARB_MID, CARB_HI, CARB_MID, CARB_DEEP, CARB_DEEP);
        // Central glowing plasma-cyan charge gauge (Mk.II gets expanded reactor diamond HUD)
        if (vector) {
            bevelPlate(23, midY + 3, 18, 14, CARB_MID, CARB_DEEP, LINE);
            gradRect(25, midY + 5, 14, 10, 0xff4ff3ff, 0xff0b596b, false);
            g.setColor(new Color(235, 255, 255, 235));
            g.fillPolygon(new int[]{32, 36, 32, 28}, new int[]{midY + 6, midY + 10, midY + 14, midY + 10}, 4);
            g.setColor(new Color(82, 248, 255, 180));
            g.drawRect(25, midY + 5, 13, 9);
        } else {
            glowGauge(24, midY + 4, 16, 11);
        }
        // Cooling louver vents & bottom orange harness latch
        for (int i = 0; i < 4; i++) {
            int ly = midY + 20 + i * 3;
            rect(CARB_DEEP, 24, ly, 16, 2);
            rect(CARB_HI, 25, ly, 14, 1);
        }
        bevelPlate(25, midY + midH - 6, 14, 4, ORG_HI, ORG_LO, CARB_DEEP);

        // Left & Right twin ceramic-white pressurized turbine pods
        int[] podX = vector ? new int[]{11, 39} : new int[]{8, 40};
        int podW = vector ? 14 : 16;
        int podY = vector ? 10 : 12;
        int podH = 34;
        for (int px : podX) {
            // Upper vector intake cowl / turbine dome cap
            if (vector) {
                bevelPlate(px + 1, 5, podW - 2, 7, CARB_HI, CARB_DEEP, LINE);
                gradRect(px + 3, 7, podW - 6, 3, 0xff4ff3ff, 0xff1690a3, false);
            } else {
                cylPlate(px + 2, 8, podW - 4, 6, WHITE_LO, WHITE_HI, WHITE_MID, WHITE_SH, LINE);
            }
            // Main ceramic-white cylindrical pressurized tank
            cylPlate(px, podY, podW, podH, WHITE_LO, WHITE_HI, WHITE_MID, WHITE_SH, LINE);
            // Upper & lower bold safety-orange stabilizer clamp rings
            cylPlate(px, podY + 4, podW, 6, ORG_LO, ORG_HI, ORG_MID, ORG_DARK, LINE);
            cylPlate(px, podY + podH - 9, podW, 5, ORG_LO, ORG_HI, ORG_MID, ORG_DARK, LINE);
            seamH(px + 1, podY + 12, podW - 2);
            seamH(px + 1, podY + 22, podW - 2);
            // Recessed cryo-fuel telemetry window on tank face
            rect(CARB_DEEP, px + podW / 2 - 2, podY + 14, 4, 7);
            gradRect(px + podW / 2 - 1, podY + 15, 2, 5, 0xff8cffff, 0xff1ab5c4, false);
            bolt(px + 2, podY + 2);
            bolt(px + podW - 4, podY + 2);
            // Dark-titanium exhaust turbine bell
            int nozY = podY + podH - 1;
            bevelPlate(px + 1, nozY, podW - 2, 6, CARB_HI, CARB_DEEP, LINE);
            bevelPlate(px + 2, nozY + 5, podW - 4, 5, CARB_MID, CARB_DEEP, LINE);
            // Subtle thermal bronze collar ring on nozzle
            gradRect(px + 3, nozY + 6, podW - 6, 2, 0xffd67c3a, 0xff703414, false);
            // Glowing plasma-cyan thruster plume
            drawPlume(px + podW / 2, nozY + 10, vector ? 10 : 8, vector ? 10 : 7, vector);
        }

        // Cross-manifold safety-orange structural braces connecting pods to center
        if (vector) {
            for (int bx : new int[]{21, 39}) {
                bevelPlate(bx, 18, 4, 18, CARB_HI, CARB_DEEP, LINE);
                rect(ORG_HI, bx + 1, 20, 2, 6);
                rect(CYAN_HI, bx + 1, 29, 2, 4);
            }
        }
    }

    private void drawEntityAtlas() {
        // 128x128 (4x HD over JetpackLayer's 32x32 logical UV space)
        begin(128, 128);
        // Clean dark-titanium default backdrop so no stray transparent seams ever show
        rect(CARB_LO, 0, 0, 128, 128);

        // 1) Central Spine Manifold: texOffs(0, 0), box 4x8x3 -> UV (0..14, 0..11) => px (0..56, 0..44)
        // Top (12, 0, 16x12) & Bottom (28, 0, 16x12)
        bevelPlate(12, 0, 16, 12, CARB_HI, CARB_DEEP, CARB_DEEP);
        gradRect(14, 2, 12, 3, 0xffffb04c, 0xffc65814, false);
        bevelPlate(28, 0, 16, 12, CARB_MID, CARB_DEEP, CARB_DEEP);
        // Right(0,12,12x32), Front(12,12,16x32), Left(28,12,12x32), Back(40,12,16x32)
        int[] mX = {0, 12, 28, 40};
        int[] mW = {12, 16, 12, 16};
        for (int i = 0; i < 4; i++) {
            int x = mX[i], w = mW[i];
            bevelPlate(x, 12, w, 32, CARB_HI, CARB_DEEP, CARB_DEEP);
            // Ceramic-white upper shoulder yoke trim
            cylPlate(x + 1, 13, w - 2, 6, WHITE_LO, WHITE_HI, WHITE_MID, WHITE_SH, CARB_DEEP);
            // Bottom safety-orange latch collar
            gradRect(x + 1, 39, w - 2, 4, 0xffffae4a, 0xffbf5212, false);
            // Cooling vents on mid-lower chassis
            for (int ly = 30; ly <= 36; ly += 3) {
                rect(CARB_DEEP, x + 2, ly, w - 4, 2);
                rect(CARB_HI, x + 3, ly, w - 6, 1);
            }
            bolt(x + 2, 14);
            bolt(x + w - 4, 14);
        }
        // Central Back Face (40, 12, 16x32): Framed plasma-cyan charge gauge + reactor readout
        glowGauge(42, 19, 12, 10);
        gradRect(43, 31, 10, 2, 0xffffb04c, 0xffdc6b16, false);
        gradRect(43, 34, 7, 2, 0xff4ff3ff, 0xff16a5b8, false);

        // 2) Twin Ceramic Pressurized Tanks: texOffs(0, 12), box 3x9x4 -> UV (0..14, 12..25) => px (0..56, 48..100)
        // Top (16, 48, 12x16) & Bottom (28, 48, 12x16)
        cylPlate(16, 48, 12, 16, WHITE_LO, WHITE_HI, WHITE_MID, WHITE_SH, CARB_DEEP);
        bevelPlate(19, 52, 6, 8, CARB_HI, CARB_DEEP, CARB_DEEP);
        bevelPlate(28, 48, 12, 16, CARB_HI, CARB_DEEP, CARB_DEEP);
        // Side1(0,64,16x36), Front(16,64,12x36), Side2(28,64,16x36), Back(44,64,12x36)
        int[] tX = {0, 16, 28, 44};
        int[] tW = {16, 12, 16, 12};
        for (int i = 0; i < 4; i++) {
            int x = tX[i], w = tW[i];
            // Smooth cylindrical-shaded ceramic-white pressurized tank body
            cylPlate(x, 64, w, 36, WHITE_LO, WHITE_HI, WHITE_MID, WHITE_SH, CARB_DEEP);
            // Dark titanium upper & lower structural tank end-caps
            bevelPlate(x, 64, w, 4, CARB_HI, CARB_DEEP, CARB_DEEP);
            bevelPlate(x, 96, w, 4, CARB_HI, CARB_DEEP, CARB_DEEP);
            // Bold safety-orange stabilizer clamp rings (upper & lower)
            cylPlate(x, 70, w, 5, ORG_LO, ORG_HI, ORG_MID, ORG_DARK, CARB_DEEP);
            cylPlate(x, 90, w, 5, ORG_LO, ORG_HI, ORG_MID, ORG_DARK, CARB_DEEP);
            seamH(x + 1, 77, w - 2);
            seamH(x + 1, 87, w - 2);
            bolt(x + 2, 66);
            bolt(x + w - 4, 66);
            // Recessed cryo-propellant plasma gauge slot on outer/back faces
            if (i == 0 || i == 2 || i == 3) {
                int gx = x + w / 2 - 2;
                rect(CARB_DEEP, gx, 79, 4, 7);
                gradRect(gx + 1, 80, 2, 5, 0xff92ffff, 0xff19b2c2, false);
            }
        }

        // 3) Dual Exhaust Turbine Bells: texOffs(16, 12), box 2x2x3 -> UV (16..26, 12..17) => px (64..104, 48..68)
        // Top (76, 48, 8x12)
        bevelPlate(76, 48, 8, 12, CARB_HI, CARB_DEEP, CARB_DEEP);
        // Bottom (84, 48, 8x12): Glowing plasma-cyan turbine exhaust aperture!
        bevelPlate(84, 48, 8, 12, CARB_HI, CARB_DEEP, CARB_DEEP);
        gradRect(85, 50, 6, 8, 0xff52f5ff, 0xff0d6e82, false);
        rect(CYAN_GLINT, 86, 52, 4, 4);
        // Sides (64..104, 60, 40x8): Ribbed titanium exhaust nozzle with thermal copper/orange band
        bevelPlate(64, 60, 40, 8, CARB_HI, CARB_DEEP, CARB_DEEP);
        gradRect(65, 62, 38, 2, 0xffd97c38, 0xff703112, false);
        for (int vx = 66; vx < 102; vx += 4) rect(CARB_DEEP, vx, 64, 1, 3);

        // 4) Upper Tank Intake Caps: texOffs(16, 0), box 2x1x3 -> UV (16..26, 0..4) => px (64..104, 0..16)
        cylPlate(76, 0, 8, 12, WHITE_LO, WHITE_HI, WHITE_MID, WHITE_SH, CARB_DEEP);
        rect(CARB_DEEP, 78, 3, 4, 6);
        bevelPlate(84, 0, 8, 12, CARB_MID, CARB_DEEP, CARB_DEEP);
        bevelPlate(64, 12, 40, 4, WHITE_HI, WHITE_LO, CARB_DEEP);
        gradRect(65, 13, 38, 2, 0xffffb04c, 0xffc65814, false);

        // 5) Central Upper Carry Arch: texOffs(16, 5), box 3x1x2 -> UV (16..26, 5..8) => px (64..104, 20..32)
        bevelPlate(72, 20, 24, 8, CARB_HI, CARB_DEEP, CARB_DEEP);
        bevelPlate(64, 28, 40, 4, CARB_HI, CARB_DEEP, CARB_DEEP);
        gradRect(76, 29, 16, 2, 0xff4ff3ff, 0xff1496a8, false);

        // 6) Vector Jetpack Mk.II Stabilizer Winglets: texOffs(16, 18), box 3x6x2 -> UV (16..26, 18..26) => px (64..104, 72..104)
        // Top/Bottom (72..96, 72, 24x8)
        cylPlate(72, 72, 24, 8, WHITE_LO, WHITE_HI, WHITE_MID, WHITE_SH, CARB_DEEP);
        // Faces (64..104, 80, 40x24)
        int[] wX = {64, 72, 84, 92};
        int[] wW = {8, 12, 8, 12};
        for (int i = 0; i < 4; i++) {
            int x = wX[i], w = wW[i];
            cylPlate(x, 80, w, 24, WHITE_LO, WHITE_HI, WHITE_MID, WHITE_SH, CARB_DEEP);
            // Bold diagonal-style safety-orange aerospace stabilizer band + dark titanium root
            gradRect(x + 1, 86, w - 2, 6, 0xffffb04c, 0xffc65614, false);
            seamH(x + 1, 93, w - 2);
            bevelPlate(x, 100, w, 4, CARB_HI, CARB_DEEP, CARB_DEEP);
            bolt(x + 2, 82);
        }

        // 7) Vector Jetpack Mk.II Upper Intake Cowls: texOffs(0, 26), box 3x2x4 -> UV (0..14, 26..32) => px (0..56, 104..128)
        bevelPlate(16, 104, 24, 16, CARB_HI, CARB_DEEP, CARB_DEEP);
        gradRect(18, 107, 8, 10, 0xff4ff3ff, 0xff0d6c80, false);
        for (int cx : new int[]{0, 16, 28, 44}) {
            int cw = (cx == 0 || cx == 28) ? 16 : 12;
            cylPlate(cx, 120, cw, 8, WHITE_LO, WHITE_HI, WHITE_MID, WHITE_SH, CARB_DEEP);
            gradRect(cx + 1, 124, cw - 2, 3, 0xffffb04c, 0xffc65614, false);
        }

        // 8) Full-Bright Emissive Plasma Patches (UV 26..32, 0..10 => px 104..128, 0..40)
        // 8a) Charge Core Emissive (26..32, 0..3 => px 104..128, 0..12)
        gradRect(104, 0, 24, 12, 0xff70fbff, 0xff1cd2e6, false);
        rect(CYAN_GLINT, 106, 2, 20, 4);
        // 8b) Exhaust Nozzle Plasma Throat (27..31, 4..6 => px 108..124, 16..24)
        gradRect(108, 16, 16, 8, 0xffd8ffff, 0xff36e8ff, false);
        // 8c) Vector Wingtip Nav Strip (27..31, 7..10 => px 108..124, 28..40)
        gradRect(108, 28, 16, 12, 0xff72fbff, 0xff1ad0e6, false);
        rect(CYAN_GLINT, 110, 30, 12, 5);
    }

    private void save(File root, String relPath) throws Exception {
        File out = new File(root, "src/main/resources/assets/sencly/textures/" + relPath);
        out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
    }

    public static void main(String[] args) throws Exception {
        File root = args.length > 0 ? new File(args[0]) : new File(".");
        JetpackArt art = new JetpackArt();
        art.drawJetpackIcon(false);
        art.save(root, "item/jetpack.png");
        art.drawJetpackIcon(true);
        art.save(root, "item/vector_jetpack.png");
        art.drawEntityAtlas();
        art.save(root, "entity/jetpack.png");
        if (art.g != null) art.g.dispose();
        System.out.println("JetpackArt: generated item/jetpack.png (64x64), item/vector_jetpack.png (64x64), entity/jetpack.png (128x128)");
    }
}
