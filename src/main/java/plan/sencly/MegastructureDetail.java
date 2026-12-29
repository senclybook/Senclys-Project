package plan.sencly;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Pure client-side White-Orange Aerospace geometry and directional pseudo-shading helpers
 * shared by the original Sencly megastructure BERs. Zero allocations in draw loops.
 */
final class MegastructureDetail {
    private MegastructureDetail() {}

    // White-Orange Aerospace palette (docs/ART_STYLE.md)
    static final int CERAMIC = 0xF2EFEA;
    static final int CERAMIC_BRIGHT = 0xFAF8F3;
    static final int CERAMIC_SHADE = 0xDDDAD4;
    static final int CERAMIC_TRIM = 0xC2C6C4;
    static final int TITANIUM = 0x263240;
    static final int SLATE = 0x3D4E61;
    static final int TITANIUM_DARK = 0x161E2B;
    static final int GRAPHITE = 0x0F1520;
    static final int ORANGE = 0xF68622;
    static final int ORANGE_DEEP = 0xD46616;
    static final int ORANGE_BRIGHT = 0xFFA23A;
    static final int CYAN = 0x28E6F2;
    static final int ICE = 0x6BE8FA;
    static final int ICE_WHITE = 0xB8F9FF;
    static final int SNOW = 0xE6FFFF;
    static final int DEEP_BLUE = 0x2F78FF;
    static final int VIOLET = 0x6852EA;
    static final int GOLD = 0xFFAE38;
    static final int AMBER = 0xFF8C24;
    static final int SOLAR_WHITE = 0xFFF4D0;
    static final int BLACK = 0x030207;

    // Directional pseudo-shading multipliers for unlit solid BER assemblies
    static final float TOP_LIGHT = 1.05f;
    static final float NS_LIGHT = 0.88f;
    static final float EW_LIGHT = 0.74f;
    static final float BOTTOM_LIGHT = 0.56f;

    /** Shared RenderTypes: SOLID writes depth, PLASMA filters translucently, LIGHT adds glow. */
    private static final class Pass extends RenderStateShard {
        private Pass() { super("sencly_megastructure", () -> {}, () -> {}); }
        static final RenderType SOLID = create("sencly_horizon", NO_TRANSPARENCY);
        static final RenderType PLASMA = create("sencly_disk", TRANSLUCENT_TRANSPARENCY);
        static final RenderType LIGHT = create("sencly_field", LIGHTNING_TRANSPARENCY);

        private static RenderType create(String name, TransparencyStateShard blend) {
            return RenderType.create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                65536, false, false, RenderType.CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(blend)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(blend == NO_TRANSPARENCY ? COLOR_DEPTH_WRITE : COLOR_WRITE)
                    .createCompositeState(false));
        }
    }

    static final RenderType SOLID = Pass.SOLID;
    static final RenderType PLASMA = Pass.PLASMA;
    static final RenderType LIGHT = Pass.LIGHT;

    static final class Circle {
        final int count;
        final float[] x, z;

        Circle(int count) {
            this.count = count;
            x = new float[count + 1];
            z = new float[count + 1];
            for (int i = 0; i < count; i++) {
                double angle = 2.0 * Math.PI * i / count;
                x[i] = (float) Math.cos(angle);
                z[i] = (float) Math.sin(angle);
            }
            x[count] = 1f;
            z[count] = 0f;
        }
    }

    static final Circle C48 = new Circle(48);
    static final Circle C32 = new Circle(32);
    static final Circle C24 = new Circle(24);
    static final Circle C16 = new Circle(16);
    static final Circle C12 = new Circle(12);
    static final Circle C8 = new Circle(8);

    static int shade(int rgb, float factor) {
        int r = Mth.clamp((int) (((rgb >> 16) & 0xFF) * factor), 0, 255);
        int g = Mth.clamp((int) (((rgb >> 8) & 0xFF) * factor), 0, 255);
        int b = Mth.clamp((int) ((rgb & 0xFF) * factor), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    /** Continuous directional shading matching TOP=1.05, NS=0.88, EW=0.74, BOTTOM=0.56. */
    static float normalFactor(float nx, float ny, float nz) {
        float lenSq = nx * nx + ny * ny + nz * nz;
        if (lenSq < 1e-8f) return NS_LIGHT;
        float yTerm = (ny >= 0f ? TOP_LIGHT : BOTTOM_LIGHT) * ny * ny;
        return (yTerm + NS_LIGHT * nz * nz + EW_LIGHT * nx * nx) / lenSq;
    }

    static void vertex(VertexConsumer v, Matrix4f m, float x, float y, float z, int rgb, int alpha) {
        int a = Mth.clamp(alpha, 0, 255);
        v.addVertex(m, x, y, z).setColor((a << 24) | (rgb & 0xFFFFFF));
    }

    static void quad(VertexConsumer v, Matrix4f m,
                     float x1, float y1, float z1, float x2, float y2, float z2,
                     float x3, float y3, float z3, float x4, float y4, float z4,
                     int rgb, int alpha) {
        int argb = (Mth.clamp(alpha, 0, 255) << 24) | (rgb & 0xFFFFFF);
        v.addVertex(m, x1, y1, z1).setColor(argb);
        v.addVertex(m, x2, y2, z2).setColor(argb);
        v.addVertex(m, x3, y3, z3).setColor(argb);
        v.addVertex(m, x4, y4, z4).setColor(argb);
    }

    static void ribbon(VertexConsumer v, Matrix4f m,
                       float ax, float ay, float az, float bx, float by, float bz,
                       float dx, float dy, float dz, int rgb, int a, int b) {
        int ca = (Mth.clamp(a, 0, 255) << 24) | (rgb & 0xFFFFFF);
        int cb = (Mth.clamp(b, 0, 255) << 24) | (rgb & 0xFFFFFF);
        v.addVertex(m, ax - dx, ay - dy, az - dz).setColor(ca);
        v.addVertex(m, ax + dx, ay + dy, az + dz).setColor(ca);
        v.addVertex(m, bx + dx, by + dy, bz + dz).setColor(cb);
        v.addVertex(m, bx - dx, by - dy, bz - dz).setColor(cb);
    }

    static void ribbonGrad(VertexConsumer v, Matrix4f m,
                           float ax, float ay, float az, float bx, float by, float bz,
                           float dx, float dy, float dz, int rgbA, int a, int rgbB, int b) {
        int ca = (Mth.clamp(a, 0, 255) << 24) | (rgbA & 0xFFFFFF);
        int cb = (Mth.clamp(b, 0, 255) << 24) | (rgbB & 0xFFFFFF);
        v.addVertex(m, ax - dx, ay - dy, az - dz).setColor(ca);
        v.addVertex(m, ax + dx, ay + dy, az + dz).setColor(ca);
        v.addVertex(m, bx + dx, by + dy, bz + dz).setColor(cb);
        v.addVertex(m, bx - dx, by - dy, bz - dz).setColor(cb);
    }

    static void strip(VertexConsumer v, Matrix4f m, Circle c, float inner, float outer,
                      float y0, float y1, int from, int a, int to, int b) {
        for (int i = 0; i < c.count; i++) {
            segment(v, m, c, i, inner, outer, y0, y1, from, a, to, b);
        }
    }

    static void segment(VertexConsumer v, Matrix4f m, Circle c, int i, float r, float s,
                        float y, float h, int from, int a, int to, int b) {
        int c0 = (Mth.clamp(a, 0, 255) << 24) | (from & 0xFFFFFF);
        int c1 = (Mth.clamp(b, 0, 255) << 24) | (to & 0xFFFFFF);
        v.addVertex(m, c.x[i] * r, y, c.z[i] * r).setColor(c0);
        v.addVertex(m, c.x[i] * s, h, c.z[i] * s).setColor(c1);
        v.addVertex(m, c.x[i + 1] * s, h, c.z[i + 1] * s).setColor(c1);
        v.addVertex(m, c.x[i + 1] * r, y, c.z[i + 1] * r).setColor(c0);
    }

    /** Unshaded emissive box for LIGHT / PLASMA passes. */
    static void flatBox(VertexConsumer v, Matrix4f m, float x, float y, float z,
                        float w, float h, float d, int rgb, int alpha) {
        float x0 = x - w, x1 = x + w, y0 = y - h, y1 = y + h, z0 = z - d, z1 = z + d;
        quad(v, m, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, rgb, alpha);
        quad(v, m, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, rgb, alpha);
        quad(v, m, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, rgb, alpha);
        quad(v, m, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, rgb, alpha);
        quad(v, m, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, rgb, alpha);
        quad(v, m, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, rgb, alpha);
    }

    /** Directional-shaded solid box: top 1.05x, N/S 0.88x, E/W 0.74x, bottom 0.56x. */
    static void shadedBox(VertexConsumer v, Matrix4f m, float cx, float cy, float cz,
                          float hx, float hy, float hz, int rgb) {
        shadedBox(v, m, cx, cy, cz, hx, hy, hz, rgb, 1f);
    }

    static void shadedBox(VertexConsumer v, Matrix4f m, float cx, float cy, float cz,
                          float hx, float hy, float hz, int rgb, float env) {
        float x0 = cx - hx, x1 = cx + hx, y0 = cy - hy, y1 = cy + hy, z0 = cz - hz, z1 = cz + hz;
        int top = shade(rgb, TOP_LIGHT * env);
        int bot = shade(rgb, BOTTOM_LIGHT * env);
        int ns = shade(rgb, NS_LIGHT * env);
        int ew = shade(rgb, EW_LIGHT * env);
        quad(v, m, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, ns, 255);
        quad(v, m, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, ns, 255);
        quad(v, m, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, top, 255);
        quad(v, m, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, bot, 255);
        quad(v, m, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, ew, 255);
        quad(v, m, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, ew, 255);
    }

    /** Vertically tapered frustum with directional slope shading (bottom y0: hx0,hz0 -> top y1: hx1,hz1). */
    static void shadedFrustumY(VertexConsumer v, Matrix4f m, float cx, float cy, float cz,
                               float hx0, float hz0, float hx1, float hz1, float hy, int rgb, float env) {
        float y0 = cy - hy, y1 = cy + hy, dy = 2f * hy;
        int top = shade(rgb, TOP_LIGHT * env);
        int bot = shade(rgb, BOTTOM_LIGHT * env);
        int ns = shade(rgb, normalFactor(0f, hz0 - hz1, dy) * env);
        int ew = shade(rgb, normalFactor(dy, hx0 - hx1, 0f) * env);
        if (hx1 > 1e-4f && hz1 > 1e-4f) {
            quad(v, m, cx - hx1, y1, cz + hz1, cx + hx1, y1, cz + hz1, cx + hx1, y1, cz - hz1, cx - hx1, y1, cz - hz1, top, 255);
        }
        if (hx0 > 1e-4f && hz0 > 1e-4f) {
            quad(v, m, cx - hx0, y0, cz - hz0, cx + hx0, y0, cz - hz0, cx + hx0, y0, cz + hz0, cx - hx0, y0, cz + hz0, bot, 255);
        }
        quad(v, m, cx - hx0, y0, cz + hz0, cx + hx0, y0, cz + hz0, cx + hx1, y1, cz + hz1, cx - hx1, y1, cz + hz1, ns, 255);
        quad(v, m, cx + hx0, y0, cz - hz0, cx - hx0, y0, cz - hz0, cx - hx1, y1, cz - hz1, cx + hx1, y1, cz - hz1, ns, 255);
        quad(v, m, cx + hx0, y0, cz + hz0, cx + hx0, y0, cz - hz0, cx + hx1, y1, cz - hz1, cx + hx1, y1, cz + hz1, ew, 255);
        quad(v, m, cx - hx0, y0, cz - hz0, cx - hx0, y0, cz + hz0, cx - hx1, y1, cz + hz1, cx - hx1, y1, cz - hz1, ew, 255);
    }

    /** Horizontally tapered housing along X (x0 = cx-hx has hy0,hz0; x1 = cx+hx has hy1,hz1). */
    static void shadedTaperX(VertexConsumer v, Matrix4f m, float cx, float cy, float cz,
                             float hx, float hy0, float hz0, float hy1, float hz1, int rgb, float env) {
        float x0 = cx - hx, x1 = cx + hx, dx = 2f * hx;
        int end = shade(rgb, EW_LIGHT * env);
        int top = shade(rgb, normalFactor(hy0 - hy1, dx, 0f) * env);
        int bot = shade(rgb, normalFactor(hy0 - hy1, -dx, 0f) * env);
        int side = shade(rgb, normalFactor(hz0 - hz1, 0f, dx) * env);
        if (hy0 > 1e-4f && hz0 > 1e-4f) {
            quad(v, m, x0, cy - hy0, cz - hz0, x0, cy - hy0, cz + hz0, x0, cy + hy0, cz + hz0, x0, cy + hy0, cz - hz0, end, 255);
        }
        if (hy1 > 1e-4f && hz1 > 1e-4f) {
            quad(v, m, x1, cy - hy1, cz + hz1, x1, cy - hy1, cz - hz1, x1, cy + hy1, cz - hz1, x1, cy + hy1, cz + hz1, end, 255);
        }
        quad(v, m, x0, cy + hy0, cz + hz0, x1, cy + hy1, cz + hz1, x1, cy + hy1, cz - hz1, x0, cy + hy0, cz - hz0, top, 255);
        quad(v, m, x0, cy - hy0, cz - hz0, x1, cy - hy1, cz - hz1, x1, cy - hy1, cz + hz1, x0, cy - hy0, cz + hz0, bot, 255);
        quad(v, m, x0, cy - hy0, cz + hz0, x1, cy - hy1, cz + hz1, x1, cy + hy1, cz + hz1, x0, cy + hy0, cz + hz0, side, 255);
        quad(v, m, x1, cy - hy1, cz - hz1, x0, cy - hy0, cz - hz0, x0, cy + hy0, cz - hz0, x1, cy + hy1, cz - hz1, side, 255);
    }

    /** Chamfered aerospace armor housing with beveled top and bottom shoulders. */
    static void shadedBevelBox(VertexConsumer v, Matrix4f m, float cx, float cy, float cz,
                               float hx, float hy, float hz, float bevel, int rgb, float env) {
        float b = Math.min(bevel, Math.min(hx, Math.min(hy, hz)) * 0.45f);
        float coreH = hy - b;
        if (coreH > 1e-4f) {
            shadedBox(v, m, cx, cy, cz, hx, coreH, hz, rgb, env);
        }
        shadedFrustumY(v, m, cx, cy + coreH + b * 0.5f, cz, hx, hz, hx - b, hz - b, b * 0.5f, rgb, env);
        shadedFrustumY(v, m, cx, cy - coreH - b * 0.5f, cz, hx - b, hz - b, hx, hz, b * 0.5f, rgb, env);
    }

    /** Directional-shaded rectangular-section structural torus (fast MEDIUM-LOD ring). */
    static void shadedTorus(VertexConsumer v, Matrix4f m, Circle c, float r, float yCenter,
                            float w, float h, int rgb, float env) {
        int top = shade(rgb, TOP_LIGHT * env);
        int bot = shade(rgb, BOTTOM_LIGHT * env);
        float rIn = r - w, rOut = r + w, y0 = yCenter - h, y1 = yCenter + h;
        for (int i = 0; i < c.count; i++) {
            float rx = (c.x[i] + c.x[i + 1]) * 0.5f;
            float rz = (c.z[i] + c.z[i + 1]) * 0.5f;
            int wall = shade(rgb, normalFactor(rx, 0f, rz) * env);
            int innerWall = shade(rgb, normalFactor(rx, 0f, rz) * 0.88f * env);
            segment(v, m, c, i, rIn, rOut, y1, y1, top, 255, top, 255);
            segment(v, m, c, i, rIn, rOut, y0, y0, bot, 255, bot, 255);
            segment(v, m, c, i, rOut, rOut, y0, y1, wall, 255, wall, 255);
            segment(v, m, c, i, rIn, rIn, y0, y1, innerWall, 255, innerWall, 255);
        }
    }

    /** Directional-shaded 8-facet beveled aerospace ring (NEAR-LOD sculptural ring). */
    static void shadedBevelRing(VertexConsumer v, Matrix4f m, Circle c, float r, float yCenter,
                                float w, float h, float bevel, int rgb, float env) {
        shadedRingArc(v, m, c, 0, c.count, r, yCenter, w, h, bevel, rgb, env, false);
    }

    /** Directional-shaded beveled structural armor arch segment with optional closed end caps. */
    static void shadedRingArc(VertexConsumer v, Matrix4f m, Circle c, int startIdx, int span,
                              float r, float yCenter, float w, float h, float bevel,
                              int rgb, float env, boolean capEnds) {
        float b = Math.min(bevel, Math.min(w, h) * 0.45f);
        float r0 = r - w, r1 = r - w + b, r2 = r + w - b, r3 = r + w;
        float y0 = yCenter - h, y1 = yCenter - h + b, y2 = yCenter + h - b, y3 = yCenter + h;
        int top = shade(rgb, TOP_LIGHT * env);
        int bot = shade(rgb, BOTTOM_LIGHT * env);
        for (int s = 0; s < span; s++) {
            int i = (startIdx + s) % c.count;
            float rx = (c.x[i] + c.x[i + 1]) * 0.5f;
            float rz = (c.z[i] + c.z[i + 1]) * 0.5f;
            int outWall = shade(rgb, normalFactor(rx, 0f, rz) * env);
            int inWall = shade(rgb, normalFactor(rx, 0f, rz) * 0.88f * env);
            int outUp = shade(rgb, normalFactor(rx, 1f, rz) * env);
            int outDn = shade(rgb, normalFactor(rx, -1f, rz) * env);
            int inUp = shade(rgb, normalFactor(-rx, 1f, -rz) * 0.96f * env);
            int inDn = shade(rgb, normalFactor(-rx, -1f, -rz) * 0.92f * env);
            segment(v, m, c, i, r1, r2, y3, y3, top, 255, top, 255);
            segment(v, m, c, i, r2, r3, y3, y2, outUp, 255, outUp, 255);
            segment(v, m, c, i, r3, r3, y1, y2, outWall, 255, outWall, 255);
            segment(v, m, c, i, r3, r2, y1, y0, outDn, 255, outDn, 255);
            segment(v, m, c, i, r2, r1, y0, y0, bot, 255, bot, 255);
            segment(v, m, c, i, r1, r0, y0, y1, inDn, 255, inDn, 255);
            segment(v, m, c, i, r0, r0, y1, y2, inWall, 255, inWall, 255);
            segment(v, m, c, i, r0, r1, y2, y3, inUp, 255, inUp, 255);
        }
        if (capEnds && span < c.count) {
            ringEndCap(v, m, c, startIdx % c.count, r0, r1, r2, r3, y0, y1, y2, y3, rgb, env);
            ringEndCap(v, m, c, (startIdx + span) % c.count, r0, r1, r2, r3, y0, y1, y2, y3, rgb, env);
        }
    }

    private static void ringEndCap(VertexConsumer v, Matrix4f m, Circle c, int idx,
                                   float r0, float r1, float r2, float r3,
                                   float y0, float y1, float y2, float y3, int rgb, float env) {
        float cx = c.x[idx], cz = c.z[idx];
        int cap = shade(rgb, normalFactor(-cz, 0f, cx) * env);
        quad(v, m, cx * r0, y1, cz * r0, cx * r3, y1, cz * r3, cx * r3, y2, cz * r3, cx * r0, y2, cz * r0, cap, 255);
        quad(v, m, cx * r0, y2, cz * r0, cx * r3, y2, cz * r3, cx * r2, y3, cz * r2, cx * r1, y3, cz * r1, cap, 255);
        quad(v, m, cx * r1, y0, cz * r1, cx * r2, y0, cz * r2, cx * r3, y1, cz * r3, cx * r0, y1, cz * r0, cap, 255);
    }

    /** Directional-shaded tapered cylinder / cone / thruster bell nozzle. */
    static void shadedCylinder(VertexConsumer v, Matrix4f m, Circle c, float cx, float cy, float cz,
                               float r0, float r1, float y0, float y1, int rgb, float env,
                               boolean capBottom, boolean capTop) {
        float dy = y1 - y0;
        float dr = r0 - r1;
        int top = shade(rgb, TOP_LIGHT * env);
        int bot = shade(rgb, BOTTOM_LIGHT * env);
        for (int i = 0; i < c.count; i++) {
            float x0 = c.x[i], z0 = c.z[i], x1 = c.x[i + 1], z1 = c.z[i + 1];
            float rx = (x0 + x1) * 0.5f, rz = (z0 + z1) * 0.5f;
            int side = shade(rgb, normalFactor(rx * dy, dr, rz * dy) * env);
            quad(v, m,
                cx + x0 * r0, cy + y0, cz + z0 * r0,
                cx + x1 * r0, cy + y0, cz + z1 * r0,
                cx + x1 * r1, cy + y1, cz + z1 * r1,
                cx + x0 * r1, cy + y1, cz + z0 * r1, side, 255);
            if (capBottom && r0 > 1e-4f) {
                quad(v, m, cx, cy + y0, cz, cx + x1 * r0, cy + y0, cz + z1 * r0,
                    cx + x0 * r0, cy + y0, cz + z0 * r0, cx, cy + y0, cz, bot, 255);
            }
            if (capTop && r1 > 1e-4f) {
                quad(v, m, cx, cy + y1, cz, cx + x0 * r1, cy + y1, cz + z0 * r1,
                    cx + x1 * r1, cy + y1, cz + z1 * r1, cx, cy + y1, cz, top, 255);
            }
        }
    }

    /** Directional-shaded 4-sided 3D structural strut connecting A to B. */
    static void shadedStrut(VertexConsumer v, Matrix4f m,
                            float ax, float ay, float az, float bx, float by, float bz,
                            float r, int rgb, float env) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-5f) return;
        dx /= len; dy /= len; dz /= len;
        float refX = Math.abs(dy) > 0.92f ? 1f : 0f;
        float refY = Math.abs(dy) > 0.92f ? 0f : 1f;
        // u = normalize(d x ref)
        float ux = dy * 0f - dz * refY;
        float uy = dz * refX - dx * 0f;
        float uz = dx * refY - dy * refX;
        float uLen = Mth.sqrt(ux * ux + uy * uy + uz * uz);
        if (uLen < 1e-5f) return;
        ux /= uLen; uy /= uLen; uz /= uLen;
        // w = d x u
        float wx = dy * uz - dz * uy;
        float wy = dz * ux - dx * uz;
        float wz = dx * uy - dy * ux;

        float urx = ux * r, ury = uy * r, urz = uz * r;
        float wrx = wx * r, wry = wy * r, wrz = wz * r;
        int cUp = shade(rgb, normalFactor(wx, wy, wz) * env);
        int cDn = shade(rgb, normalFactor(-wx, -wy, -wz) * env);
        int cRt = shade(rgb, normalFactor(ux, uy, uz) * env);
        int cLt = shade(rgb, normalFactor(-ux, -uy, -uz) * env);

        quad(v, m,
            ax - urx + wrx, ay - ury + wry, az - urz + wrz,
            ax + urx + wrx, ay + ury + wry, az + urz + wrz,
            bx + urx + wrx, by + ury + wry, bz + urz + wrz,
            bx - urx + wrx, by - ury + wry, bz - urz + wrz, cUp, 255);
        quad(v, m,
            ax + urx - wrx, ay + ury - wry, az + urz - wrz,
            ax - urx - wrx, ay - ury - wry, az - urz - wrz,
            bx - urx - wrx, by - ury - wry, bz - urz - wrz,
            bx + urx - wrx, by + ury - wry, bz + urz - wrz, cDn, 255);
        quad(v, m,
            ax + urx - wrx, ay + ury - wry, az + urz - wrz,
            ax + urx + wrx, ay + ury + wry, az + urz + wrz,
            bx + urx + wrx, by + ury + wry, bz + urz + wrz,
            bx + urx - wrx, by + ury - wry, bz + urz - wrz, cRt, 255);
        quad(v, m,
            ax - urx + wrx, ay - ury + wry, az - urz + wrz,
            ax - urx - wrx, ay - ury - wry, az - urz - wrz,
            bx - urx - wrx, by - ury - wry, bz - urz - wrz,
            bx - urx + wrx, by - ury + wry, bz - urz + wrz, cLt, 255);
    }

    /** Multi-sided glowing plasma torus tube (visible smoothly from all viewing angles). */
    static void plasmaTube(VertexConsumer v, Matrix4f m, Circle c, float rMajor, float rMinor,
                           float yCenter, int sides, int rgb, int alpha) {
        int argb = (Mth.clamp(alpha, 0, 255) << 24) | (rgb & 0xFFFFFF);
        for (int k = 0; k < sides; k++) {
            float p0 = k * Mth.TWO_PI / sides;
            float p1 = (k + 1) * Mth.TWO_PI / sides;
            float ra = rMajor + rMinor * Mth.cos(p0), ya = yCenter + rMinor * Mth.sin(p0);
            float rb = rMajor + rMinor * Mth.cos(p1), yb = yCenter + rMinor * Mth.sin(p1);
            for (int i = 0; i < c.count; i++) {
                v.addVertex(m, c.x[i] * ra, ya, c.z[i] * ra).setColor(argb);
                v.addVertex(m, c.x[i] * rb, yb, c.z[i] * rb).setColor(argb);
                v.addVertex(m, c.x[i + 1] * rb, yb, c.z[i + 1] * rb).setColor(argb);
                v.addVertex(m, c.x[i + 1] * ra, ya, c.z[i + 1] * ra).setColor(argb);
            }
        }
    }

    /** Volumetric 3D helical plasma flux ribbon spiraling smoothly around a horizontal torus. */
    static void helicalRibbon(VertexConsumer v, Matrix4f m, float rMajor, float rMinor,
                              int turns, int steps, float phase, float yCenter,
                              float halfW, int rgb, int alpha) {
        float px = 0f, py = 0f, pz = 0f;
        float pnx = 0f, pny = 0f, pnz = 0f;
        float ptx = 0f, pty = 0f, ptz = 0f;
        for (int i = 0; i <= steps; i++) {
            float theta = (i / (float) steps) * Mth.TWO_PI;
            float phi = theta * turns + phase;
            float ct = Mth.cos(theta), st = Mth.sin(theta);
            float cp = Mth.cos(phi), sp = Mth.sin(phi);
            float rad = rMajor + rMinor * cp;
            float x = rad * ct, y = yCenter + rMinor * sp, z = rad * st;
            float nx = cp * ct * halfW, ny = sp * halfW, nz = cp * st * halfW;
            float tx = -sp * ct * halfW, ty = cp * halfW, tz = -sp * st * halfW;
            if (i > 0) {
                int a = (int) (alpha * (0.72f + 0.28f * Mth.sin(phi * 2f)));
                int ca = (Mth.clamp(a, 0, 255) << 24) | (rgb & 0xFFFFFF);
                v.addVertex(m, px - pnx, py - pny, pz - pnz).setColor(ca);
                v.addVertex(m, px + pnx, py + pny, pz + pnz).setColor(ca);
                v.addVertex(m, x + nx, y + ny, z + nz).setColor(ca);
                v.addVertex(m, x - nx, y - ny, z - nz).setColor(ca);

                v.addVertex(m, px - ptx, py - pty, pz - ptz).setColor(ca);
                v.addVertex(m, px + ptx, py + pty, pz + ptz).setColor(ca);
                v.addVertex(m, x + tx, y + ty, z + tz).setColor(ca);
                v.addVertex(m, x - tx, y - ty, z - tz).setColor(ca);
            }
            px = x; py = y; pz = z;
            pnx = nx; pny = ny; pnz = nz;
            ptx = tx; pty = ty; ptz = tz;
        }
    }

    /** Curved magnetic solar prominence plasma arch rising off and returning to the photosphere in XY. */
    static void solarProminence(VertexConsumer v, Matrix4f m, float baseR, float archH, float spanRad,
                                int steps, float halfW, float wavePhase,
                                int rgbOuter, int aOuter, int rgbCore, int aCore) {
        float px = 0f, py = 0f, pz = 0f;
        float prx = 0f, pry = 0f, pw = 0f;
        int pao = 0, pac = 0;
        for (int i = 0; i <= steps; i++) {
            float u = i / (float) steps;
            float ang = (u - 0.5f) * spanRad;
            float s = Mth.sin(u * Mth.PI);
            float arch = s * (1.18f - 0.18f * s);
            float ripple = 1f + 0.065f * Mth.sin(u * Mth.TWO_PI + wavePhase);
            float r = baseR + archH * arch * ripple;
            float ca = Mth.cos(ang), sa = Mth.sin(ang);
            float x = r * ca, y = r * sa;
            float z = 0.09f * archH * s * Mth.sin(u * Mth.TWO_PI + wavePhase * 0.6f);
            float w = halfW * (0.38f + 0.62f * s);
            float rx = ca * w, ry = sa * w;
            int ao = (int) (aOuter * (0.30f + 0.70f * s));
            int ac = (int) (aCore * (0.25f + 0.75f * s));
            if (i > 0) {
                int c0o = (Mth.clamp(pao, 0, 255) << 24) | (rgbOuter & 0xFFFFFF);
                int c1o = (Mth.clamp(ao, 0, 255) << 24) | (rgbOuter & 0xFFFFFF);
                v.addVertex(m, px - prx, py - pry, pz).setColor(c0o);
                v.addVertex(m, px + prx, py + pry, pz).setColor(c0o);
                v.addVertex(m, x + rx, y + ry, z).setColor(c1o);
                v.addVertex(m, x - rx, y - ry, z).setColor(c1o);

                v.addVertex(m, px, py, pz - pw).setColor(c0o);
                v.addVertex(m, px, py, pz + pw).setColor(c0o);
                v.addVertex(m, x, y, z + w).setColor(c1o);
                v.addVertex(m, x, y, z - w).setColor(c1o);

                int c0c = (Mth.clamp(pac, 0, 255) << 24) | (rgbCore & 0xFFFFFF);
                int c1c = (Mth.clamp(ac, 0, 255) << 24) | (rgbCore & 0xFFFFFF);
                v.addVertex(m, px - prx * 0.45f, py - pry * 0.45f, pz).setColor(c0c);
                v.addVertex(m, px + prx * 0.45f, py + pry * 0.45f, pz).setColor(c0c);
                v.addVertex(m, x + rx * 0.45f, y + ry * 0.45f, z).setColor(c1c);
                v.addVertex(m, x - rx * 0.45f, y - ry * 0.45f, z).setColor(c1c);

                v.addVertex(m, px, py, pz - pw * 0.45f).setColor(c0c);
                v.addVertex(m, px, py, pz + pw * 0.45f).setColor(c0c);
                v.addVertex(m, x, y, z + w * 0.45f).setColor(c1c);
                v.addVertex(m, x, y, z - w * 0.45f).setColor(c1c);
            }
            px = x; py = y; pz = z;
            prx = rx; pry = ry; pw = w;
            pao = ao; pac = ac;
        }
    }
}
