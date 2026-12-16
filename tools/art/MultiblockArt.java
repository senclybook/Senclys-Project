// Run from project root: java tools/art/MultiblockArt.java
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

/**
 * GTNH 32x32 textures for multiblock casings, hatches, translucent research glass,
 * and the handheld Structure Hologram Projector item.
 */
public class MultiblockArt {
    static BufferedImage img;
    static final int K=0x14191d, S=0x2a333b, D=0x48565f, M=0x6f818b, L=0xaab8bc, W=0xe6efe9;
    static final int C0=0x683923, C1=0xb46635, C2=0xefaf62, C3=0xffebc1;
    static final int T0=0x1b3f4a, T1=0x2d717c, T2=0x58b8b8, T3=0xb2f2ea;

    static void rect(int x, int y, int w, int h, int argb) {
        for (int i = x; i < x + w; i++)
            for (int j = y; j < y + h; j++)
                if (i >= 0 && i < 32 && j >= 0 && j < 32) img.setRGB(i, j, argb);
    }

    static void solid(int x, int y, int w, int h, int rgb) { rect(x, y, w, h, 0xff000000 | rgb); }

    static void rim(int x, int y, int w, int h, int top, int mid, int bot) {
        solid(x, y, w, h, bot);
        solid(x, y, w - 1, h - 1, top);
        solid(x + 1, y + 1, w - 2, h - 2, mid);
    }

    static void casingBase() {
        img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
        solid(0, 0, 32, 32, K);
        rim(1, 1, 30, 30, L, M, S);
        rim(3, 3, 26, 26, D, M, L);
        // Subtle brushed horizontal texture lines
        for (int y = 5; y < 27; y += 3) solid(4, y, 24, 1, y % 2 == 0 ? 0x778992 : 0x677882);
        // Corner bolts
        for (int x : new int[]{2, 27}) for (int y : new int[]{2, 27}) {
            rim(x, y, 3, 3, D, K, S);
            solid(x, y, 2, 1, L);
        }
    }

    static void saveBlock(String name) throws Exception {
        Path p = Path.of("src/main/resources/assets/sencly/textures/block/" + name + ".png");
        Files.createDirectories(p.getParent());
        ImageIO.write(img, "png", p.toFile());
    }

    public static void main(String[] args) throws Exception {
        // 1. Standard Industrial Machine Casing
        casingBase();
        rim(7, 7, 18, 18, S, M, L);
        rim(8, 8, 16, 16, L, M, D);
        solid(15, 9, 2, 14, D);
        solid(9, 15, 14, 2, D);
        solid(14, 14, 4, 4, S);
        solid(15, 15, 2, 2, L);
        saveBlock("machine_casing");

        // 2. Research Glass (translucent 32x32 ARGB)
        img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        // Translucent optical cyan tint interior
        rect(3, 3, 26, 26, 0x553b9bb0);
        // Crisp diagonal specular glints
        for (int i = 0; i < 8; i++) {
            rect(6 + i, 12 - i, 2, 1, 0xccdbfcff);
            rect(17 + i, 25 - i, 2, 1, 0x99a6e8f2);
        }
        // Thin metallic industrial frame border
        solid(0, 0, 32, 3, K); solid(0, 29, 32, 3, K);
        solid(0, 0, 3, 32, K); solid(29, 0, 3, 32, K);
        solid(1, 1, 30, 1, L); solid(1, 1, 1, 30, L);
        solid(1, 30, 30, 1, D); solid(30, 1, 1, 30, D);
        // Corner reinforced brackets with cyan indicator pixel
        for (int x : new int[]{1, 26}) for (int y : new int[]{1, 26}) {
            rim(x, y, 5, 5, L, D, K);
            solid(x + 2, y + 2, 1, 1, T3);
        }
        saveBlock("research_glass");

        // 3. Multiblock Energy Hatch
        casingBase();
        rim(6, 6, 20, 20, K, S, L);
        rim(7, 7, 18, 18, C2, C1, C0);
        rim(9, 9, 14, 14, K, S, C2);
        // High-voltage lightning bolt emblem
        solid(16, 10, 4, 2, C3);
        solid(14, 12, 4, 2, C2);
        solid(12, 14, 8, 2, C3);
        solid(15, 16, 4, 2, C2);
        solid(13, 18, 4, 2, C3);
        solid(12, 20, 3, 2, C2);
        saveBlock("energy_hatch");

        // 4. Multiblock Item Hatch
        casingBase();
        rim(6, 6, 20, 20, K, S, L);
        rim(7, 7, 18, 18, L, D, K);
        rim(10, 10, 12, 12, K, S, M);
        // Cyan bidirectional conveyor chevrons
        for (int i = 0; i < 4; i++) {
            solid(15 - i, 11 + i, 2 + i * 2, 1, i == 0 ? T3 : T2);
            solid(15 - i, 20 - i, 2 + i * 2, 1, i == 0 ? C3 : C2);
        }
        saveBlock("item_hatch");
        saveProjectorAndFinish();
    }

    static void drawJamAlarm(boolean alert) {
        casingBase();
        // Top & bottom subtle industrial hazard stripes (muted steel-amber standby, bright amber-black alert)
        for (int x = 6; x < 26; x++) {
            boolean stripe = ((x + 1) / 3) % 2 == 0;
            int col = alert ? (stripe ? 0xf59e0b : K) : (stripe ? 0x526570 : S);
            solid(x, 4, 1, 2, col);
            solid(x, 26, 1, 2, col);
        }
        // Recessed armored monitor bezel
        rim(6, 7, 20, 18, K, S, L);
        rim(7, 8, 18, 16, alert ? 0xfb923c : D, alert ? 0x7c1d1d : 0x162933, K);
        if (alert) {
            // Blazing orange-red alert display with glowing white-gold '!' beacon
            solid(9, 10, 14, 12, 0xdc2626);
            solid(10, 11, 12, 10, 0xf97316);
            // Outer dark halo behind '!' for razor contrast
            solid(14, 11, 4, 7, 0x991b1b);
            solid(14, 19, 4, 3, 0x991b1b);
            // Crisp bright '!' glyph
            solid(15, 11, 2, 6, 0xfffbeb);
            solid(15, 19, 2, 2, 0xfffbeb);
            // Corner alert LED pips
            solid(9, 10, 1, 1, 0xfef08a); solid(22, 10, 1, 1, 0xfef08a);
            solid(9, 21, 1, 1, 0xfef08a); solid(22, 21, 1, 1, 0xfef08a);
        } else {
            // Cool industrial slate-cyan standby readout with crisp cyan '!' emblem
            solid(9, 10, 14, 12, 0x132c38);
            solid(10, 11, 12, 10, 0x1a3b4a);
            // Subtle horizontal scanlines
            for (int y = 12; y <= 20; y += 2) solid(10, y, 12, 1, 0x163340);
            // Crisp cyan '!' glyph
            solid(15, 11, 2, 6, T2);
            solid(15, 11, 1, 5, T3);
            solid(15, 19, 2, 2, T2);
            solid(15, 19, 1, 1, T3);
            // Corner green/cyan status LED
            solid(21, 11, 1, 1, 0x4ade80);
        }
    }

    static void saveProjectorAndFinish() throws Exception {

        // 5. Industrial Jam Alarm (standby & triggered alert, 32x32 GTNH bolted housing matching machine_casing)
        drawJamAlarm(false);
        saveBlock("jam_alarm");
        drawJamAlarm(true);
        saveBlock("jam_alarm_on");

        // 6. Handheld Structure Hologram Projector (32x32 GTNH item sprite, binary alpha, >=2px margin)
        img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        // Diagonal dark-steel emitter wand (bottom-left to center)
        Polygon outline = new Polygon(new int[]{3, 13, 18, 18, 8, 3}, new int[]{24, 14, 14, 19, 29, 29}, 6);
        g.setColor(new Color(0xff000000 | K)); g.fillPolygon(outline); g.drawPolygon(outline);
        Polygon body = new Polygon(new int[]{4, 13, 17, 17, 8, 4}, new int[]{24, 15, 15, 19, 28, 28}, 6);
        g.setColor(new Color(0xff000000 | D)); g.fillPolygon(body);
        g.setColor(new Color(0xff000000 | L)); g.drawLine(5, 24, 13, 16); g.drawLine(6, 24, 14, 16);
        // Copper focusing emitter collar at (14..19, 12..17)
        solid(13, 13, 6, 6, K);
        rim(14, 14, 4, 4, C2, C1, C0);
        solid(15, 15, 2, 2, T3);
        // Grip rivets
        solid(7, 25, 2, 2, C2); solid(10, 22, 2, 2, C2);
        // Projected glowing cyan 3D isometric wireframe hologram cube (top-right, within 2..29)
        // Outer back cube edges
        g.setColor(new Color(0xff000000 | T0));
        g.setStroke(new BasicStroke(3));
        g.drawPolygon(new int[]{16, 22, 28, 28, 22, 16}, new int[]{6, 3, 6, 13, 16, 13}, 6);
        // Crisp bright cyan wireframe edges
        g.setStroke(new BasicStroke(1));
        g.setColor(new Color(0xff000000 | T2));
        g.drawPolygon(new int[]{16, 22, 28, 28, 22, 16}, new int[]{6, 3, 6, 13, 16, 13}, 6);
        // Inner isometric Y edges
        g.setColor(new Color(0xff000000 | T3));
        g.drawLine(16, 6, 22, 9);
        g.drawLine(28, 6, 22, 9);
        g.drawLine(22, 9, 22, 16);
        // Specular vertices on cube corners
        for (int[] v : new int[][]{{22, 3}, {16, 6}, {28, 6}, {22, 9}, {22, 16}}) {
            solid(v[0], v[1], 1, 1, W);
        }
        // Emitter beam specks from collar to hologram
        solid(18, 12, 1, 1, T3); solid(19, 11, 1, 1, T2);
        g.dispose();

        // Validate strict binary alpha & >=2px margin
        int min = 32;
        for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
            int a = img.getRGB(x, y) >>> 24;
            if (a != 0 && a != 255) throw new AssertionError("projector antialias at " + x + "," + y);
            if (a != 0) min = Math.min(min, Math.min(Math.min(x, 31 - x), Math.min(y, 31 - y)));
        }
        if (min < 2) throw new AssertionError("projector margin too tight: " + min);
        Path item = Path.of("src/main/resources/assets/sencly/textures/item/structure_projector.png");
        Files.createDirectories(item.getParent());
        ImageIO.write(img, "png", item.toFile());
        System.out.println("Generated GTNH 32x32 multiblock blocks + structure_projector item!");
    }
}
