// Run from project root: java tools/art/ChemArt.java
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

/**
 * Canonical GTNH 32x32 textures for the Pre-Titanium Chemical Reaction Tower
 * (3 block faces + 6 chemical items with strict binary alpha and >=2px margin).
 */
public class ChemArt {
    static BufferedImage img;
    static Graphics2D g;

    // Industrial steel / PTFE / acid / fuel / silicon GTNH palette
    static final int K = 0x1a1e24, S = 0x30363e, D = 0x4b555f, M = 0x73818b, L = 0xafb9bc, W = 0xeaece4;
    static final int C0 = 0x652e18, C1 = 0xa45428, C2 = 0xd98a42, C3 = 0xffca7a;
    // Chemical PTFE teal-emerald casing ramp
    static final int P0 = 0x163834, P1 = 0x225a52, P2 = 0x398577, P3 = 0x6ec0ad, P4 = 0xbbe8d7;
    // Graphite dark-carbon metallic ramp
    static final int G0 = 0x1b1d24, G1 = 0x2e323d, G2 = 0x484f5e, G3 = 0x6a7487, G4 = 0x9aa6ba, G5 = 0xd3dce8;
    // Sulfur classic GTNH lemon-amber powder ramp
    static final int Y0 = 0x5c4712, Y1 = 0x8f7119, Y2 = 0xc5a226, Y3 = 0xe8cc3d, Y4 = 0xfff078, Y5 = 0xffffc8;
    // Sulfuric acid toxic-lime glass bottle ramp
    static final int A0 = 0x2e4d12, A1 = 0x548a1c, A2 = 0x84c928, A3 = 0xbcf244, A4 = 0xe8ff99;
    // Refined synthetic fuel amber-orange canister ramp
    static final int F0 = 0x5c220e, F1 = 0x9c3e16, F2 = 0xd96b20, F3 = 0xffa638, F4 = 0xffe08a;
    // Plastic polymer ivory-slate sheet ramp
    static final int PL0 = 0x3b444d, PL1 = 0x64707a, PL2 = 0x98a4ac, PL3 = 0xc9d3d6, PL4 = 0xeff4f2, PL5 = 0xffffff;
    // Silicon wafer iridescent deep-navy/cyan monocrystal disc ramp
    static final int SI0 = 0x141e33, SI1 = 0x23385c, SI2 = 0x355c8c, SI3 = 0x548ec2, SI4 = 0x8cc8e8, SI5 = 0xdbf4ff;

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
        Path p = Path.of("src/main/resources/assets/sencly/textures/block/" + name + ".png");
        Files.createDirectories(p.getParent());
        ImageIO.write(img, "png", p.toFile());
    }

    static void saveItem(String name) throws Exception {
        g.dispose();
        int min = 32;
        for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
            int a = img.getRGB(x, y) >>> 24;
            if (a != 0 && a != 255) throw new AssertionError(name + ": antialias at " + x + "," + y);
            if (a != 0) min = Math.min(min, Math.min(Math.min(x, 31 - x), Math.min(y, 31 - y)));
        }
        if (min < 2) throw new AssertionError(name + ": margin too tight " + min);
        Path p = Path.of("src/main/resources/assets/sencly/textures/item/" + name + ".png");
        Files.createDirectories(p.getParent());
        ImageIO.write(img, "png", p.toFile());
    }

    static void chemPlate() {
        start(false);
        rect(K, 0, 0, 32, 32);
        rim(1, 1, 30, 30, P3, P2, P0);
        rim(3, 3, 26, 26, P1, P2, P3);
        for (int y = 5; y < 27; y += 3) rect(y % 2 == 0 ? 0x419081 : 0x32786b, 4, y, 24, 1);
        for (int x : new int[]{2, 27}) for (int y : new int[]{2, 27}) {
            rim(x, y, 3, 3, P3, K, P0);
            rect(P4, x, y, 2, 1);
        }
    }

    public static void main(String[] args) throws Exception {
        // ===== 1. Chem Casing (32x32 PTFE-Teal GTNH Chemical Casing) =====
        chemPlate();
        rim(7, 7, 18, 18, P0, P1, P3);
        rim(8, 8, 16, 16, P3, P2, P1);
        // Subtle hazard amber-gold corner notches
        for (int x : new int[]{9, 21}) for (int y : new int[]{9, 21}) rect(C2, x, y, 2, 2);
        rect(P1, 15, 9, 2, 14);
        rect(P1, 9, 15, 14, 2);
        rect(P4, 15, 15, 2, 2);
        saveBlock("chem_casing");

        // ===== 2. Chemical Reactor Controller (side + top) =====
        chemPlate();
        rim(5, 5, 22, 16, K, S, P3);
        // Glowing acid-green reaction viewport window with bubble columns
        rim(7, 7, 18, 12, P0, A0, P2);
        rect(A1, 8, 8, 16, 10);
        rect(A2, 9, 10, 14, 7);
        rect(A3, 10, 12, 12, 4);
        rect(A4, 11, 13, 3, 2); rect(A4, 18, 11, 2, 2); rect(A3, 15, 9, 2, 2);
        // Copper pressure valves & readout panel underneath
        rim(5, 22, 22, 6, C2, C1, C0);
        rect(K, 8, 24, 16, 2);
        rect(A3, 9, 24, 5, 2);
        rect(F3, 16, 24, 4, 2);
        rect(P4, 22, 24, 1, 2);
        saveBlock("chemical_reactor");

        chemPlate();
        rim(5, 5, 22, 22, C2, C1, C0);
        rim(7, 7, 18, 18, K, S, L);
        rim(10, 10, 12, 12, P3, P1, K);
        rim(12, 12, 8, 8, A3, A2, A0);
        rect(A4, 14, 14, 4, 4);
        saveBlock("chemical_reactor_top");

        // ===== 3. Graphite (32x32 GTNH dark-metallic hexagonal carbon bar) =====
        start(true);
        poly(G0, 3, 18, 17, 7, 23, 7, 29, 11, 29, 16, 15, 26, 9, 26, 3, 22);
        poly(G1, 14, 25, 28, 15, 28, 12, 14, 22);
        poly(G2, 4, 21, 9, 25, 14, 25, 14, 22, 9, 22, 4, 18);
        poly(G2, 4, 18, 17, 8, 22, 8, 28, 12, 14, 22, 9, 22);
        poly(G3, 6, 18, 17, 9, 21, 9, 26, 12, 14, 21, 10, 21);
        poly(G4, 9, 17, 17, 10, 21, 10, 22, 11, 13, 19, 10, 19);
        line(G5, 12, 15, 18, 10);
        line(G4, 5, 18, 17, 8, 22, 8);
        // Crisp laminated carbon striations across side
        line(G0, 14, 22, 14, 25);
        line(G3, 17, 21, 25, 15);
        saveItem("graphite");

        // ===== 4. Sulfur Dust (32x32 iconic GTNH bright yellow powder mound) =====
        start(true);
        poly(Y0, 4, 23, 6, 18, 10, 12, 14, 8, 18, 8, 22, 12, 26, 18, 28, 23, 26, 26, 20, 27, 11, 27, 6, 26);
        poly(Y1, 5, 23, 7, 18, 11, 12, 14, 9, 18, 9, 21, 12, 25, 18, 27, 23, 25, 25, 20, 26, 11, 26, 7, 25);
        poly(Y2, 6, 22, 8, 17, 11, 12, 14, 9, 18, 9, 21, 13, 24, 18, 25, 22, 21, 25, 11, 25, 7, 24);
        poly(Y3, 7, 21, 9, 16, 12, 12, 14, 9, 17, 9, 19, 13, 20, 18, 18, 23, 10, 23, 7, 22);
        poly(Y4, 9, 19, 11, 14, 14, 10, 16, 10, 17, 13, 16, 17, 12, 20, 9, 20);
        int[][] spark = {{13,11},{14,10},{12,13},{15,12},{11,16},{14,15},{10,19},{13,18},{16,17},{11,22}};
        for (int[] s : spark) px(s[0], s[1], Y5);
        int[][] dark = {{19,17},{21,18},{22,21},{19,23},{24,22},{16,24},{12,24},{20,24}};
        for (int[] d : dark) px(d[0], d[1], Y1);
        rect(Y0, 3, 25, 2, 2); px(3, 25, Y3);
        rect(Y0, 27, 25, 2, 2); px(27, 25, Y2);
        saveItem("sulfur_dust");

        // ===== 5. Sulfuric Acid (32x32 GTNH reinforced chemical ampoule filled with lime-green acid) =====
        start(true);
        // Top cap & bottleneck
        rect(K, 12, 2, 8, 4); rim(13, 3, 6, 2, C3, C2, C0);
        rect(K, 13, 6, 6, 4); rect(M, 14, 6, 4, 4); rect(W, 14, 7, 1, 2);
        // Flask glass shoulders & armored body
        poly(K, 12, 9, 20, 9, 25, 14, 25, 27, 22, 29, 10, 29, 7, 27, 7, 14);
        poly(0x6b8b96, 13, 10, 19, 10, 24, 14, 24, 26, 21, 28, 11, 28, 8, 26, 8, 14);
        poly(0x9bc4cc, 13, 10, 18, 10, 22, 14, 22, 25, 20, 27, 11, 27, 9, 25, 9, 14);
        // Glowing green sulfuric acid fill inside lower 2/3
        poly(A0, 9, 16, 23, 16, 23, 26, 21, 28, 11, 28, 9, 26);
        poly(A1, 9, 16, 22, 16, 22, 25, 20, 27, 11, 27, 9, 25);
        rect(A2, 10, 17, 11, 8);
        rect(A3, 10, 17, 9, 3);
        rect(A4, 11, 17, 4, 2);
        // Bubbles & glass highlight
        px(16, 21, A4); px(18, 19, A3); px(13, 23, A4);
        rect(W, 10, 13, 1, 10);
        // Steel protective band around middle
        rect(K, 6, 21, 20, 3); rect(L, 7, 22, 18, 1); rect(D, 18, 22, 7, 1);
        saveItem("sulfuric_acid");

        // ===== 6. Refined Synthetic Fuel (32x32 GTNH industrial fuel canister with amber window) =====
        start(true);
        // Carry handle on top
        rect(K, 10, 3, 12, 5);
        rect(D, 11, 4, 10, 3);
        rect(L, 11, 4, 9, 1);
        rect(0x000000, 13, 5, 6, 2); // transparent handle hole cleared below
        for (int x = 13; x < 19; x++) for (int y = 5; y < 7; y++) img.setRGB(x, y, 0);
        // Canister steel hull
        poly(K, 6, 7, 26, 7, 27, 9, 27, 27, 25, 29, 7, 29, 5, 27, 5, 9);
        rim(6, 8, 20, 20, L, M, S);
        rim(7, 9, 18, 18, M, D, S);
        // Amber fuel gauge window & flame emblem
        rect(K, 10, 11, 12, 13);
        rect(F0, 11, 12, 10, 11);
        rect(F1, 11, 13, 10, 10);
        rect(F2, 12, 14, 8, 8);
        rect(F3, 12, 14, 6, 5);
        rect(F4, 13, 15, 3, 3);
        // Fuel cap nozzle top-right
        rect(K, 22, 4, 4, 4); rect(C2, 23, 5, 2, 2); px(23, 5, C3);
        // Side rib accents
        for (int y : new int[]{11, 22}) { rect(K, 6, y, 4, 2); rect(K, 22, y, 4, 2); }
        saveItem("refined_fuel");

        // ===== 7. Industrial Plastic Sheet (32x32 GTNH clean beveled polymer plate) =====
        start(true);
        // Tilted crisp white-grey polymer sheet (classic GTNH polyethylene sheet!)
        poly(PL0, 3, 11, 22, 4, 29, 9, 29, 22, 10, 29, 3, 24);
        // Bottom thickness lip
        poly(PL1, 4, 23, 10, 28, 28, 21, 28, 18, 10, 25, 4, 20);
        // Smooth matte top polymer surface
        poly(PL2, 4, 11, 22, 5, 28, 9, 28, 18, 10, 25, 4, 20);
        poly(PL3, 5, 11, 22, 5, 27, 9, 27, 17, 10, 24, 5, 20);
        // Crisp diagonal glossy polymer sheen
        poly(PL4, 7, 12, 21, 6, 25, 9, 11, 18, 7, 16);
        poly(PL5, 10, 11, 19, 7, 21, 8, 12, 13);
        line(PL5, 5, 11, 22, 5);
        line(PL1, 10, 25, 28, 18);
        // Subtle embossed corner stamp
        rect(PL1, 21, 15, 3, 2); rect(PL4, 21, 15, 2, 1);
        saveItem("plastic_sheet");

        // ===== 8. High-Purity Silicon Wafer (32x32 GTNH monocrystal wafer disc with micro-die grid!) =====
        start(true);
        // Circular/octagonal notched wafer silhouette
        poly(SI0, 10, 3, 22, 3, 29, 10, 29, 21, 23, 27, 20, 29, 10, 29, 3, 22, 3, 10);
        poly(SI1, 11, 4, 21, 4, 28, 11, 28, 20, 22, 26, 20, 28, 11, 28, 4, 21, 4, 11);
        poly(SI2, 11, 5, 21, 5, 27, 11, 27, 19, 21, 25, 19, 27, 11, 27, 5, 21, 5, 11);
        // Iridescent top-left sheen band
        poly(SI3, 11, 5, 20, 5, 24, 9, 9, 24, 5, 20, 5, 11);
        poly(SI4, 11, 5, 17, 5, 20, 8, 8, 20, 5, 17, 5, 11);
        // Micro-lithography die grid across wafer surface
        for (int x = 8; x <= 24; x += 4) line(SI1, x, 6, x, 26);
        for (int y = 8; y <= 24; y += 4) line(SI1, 6, y, 26, y);
        // Specular micro-die glints
        int[][] dies = {{9,9},{13,9},{9,13},{13,13},{17,13},{13,17}};
        for (int[] d : dies) { px(d[0], d[1], SI5); px(d[0]+1, d[1], SI4); }
        // Alignment flat notch highlight at bottom-right (real silicon wafer detail!)
        line(SI5, 11, 5, 20, 5);
        line(SI4, 22, 26, 27, 21);
        saveItem("silicon_wafer");

        System.out.println("Generated GTNH 32x32 ChemArt: 3 block faces + 6 chemical item sprites!");
    }
}
