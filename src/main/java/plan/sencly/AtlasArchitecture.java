package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import static plan.sencly.MegastructureDetail.Circle;

/**
 * Shared pure-client, zero-Mixin world-tiled block-atlas 3D architectural primitives for
 * Sencly's monumental megastructure superstructures (Space Elevator, Singularity Calibration Ring,
 * Artificial Star Reactor, Fusion Station, Interstellar Tower, and Dyson Swarm Installations).
 *
 * All geometry samples TextureAtlas.LOCATION_BLOCKS sprites with real world sky-light shading so
 * every monumental BER superstructure seamlessly matches physical ground blocks across Day, Sunset,
 * Midnight, Rain, and Sencly-Aero-Shaders.
 */
final class AtlasArchitecture {
    private AtlasArchitecture() {}

    // Exact White-Orange Aerospace palette tints matching ElevatorArchitecture & docs/ART_STYLE.md
    static final int TINT_WHITE   = 0xFFFFFF;
    static final int TINT_IVORY   = 0xF4F4EB;
    static final int TINT_TITAN   = 0xD8E2EC;
    static final int TINT_DARK    = 0xA8B6C6;
    static final int TINT_STEEL   = 0x7A8B9E;
    static final int TINT_ORANGE  = 0xFE892D;
    static final int TINT_BURNT   = 0xDC6D1E;
    static final int TINT_GLASS   = 0xD8F8FF;
    static final int TINT_CYAN    = 0x6BE8FA;
    static final int TINT_GOLD    = 0xFFC252;

    static final int WORLD_LIGHT  = LightTexture.pack(6, 15);
    static final int FULL_BRIGHT  = LightTexture.FULL_BRIGHT;

    private static final ResourceLocation TEX_CAP         = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/cap");
    private static final ResourceLocation TEX_TREAD       = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/tread");
    private static final ResourceLocation TEX_RIB         = ResourceLocation.fromNamespaceAndPath("sencly", "block/workshop/rib");
    private static final ResourceLocation TEX_LOUVER      = ResourceLocation.fromNamespaceAndPath("sencly", "block/workshop/louver");
    private static final ResourceLocation TEX_GUIDE       = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/guide");
    private static final ResourceLocation TEX_GLASS       = ResourceLocation.fromNamespaceAndPath("sencly", "block/research_glass");
    private static final ResourceLocation TEX_SOLAR       = ResourceLocation.fromNamespaceAndPath("sencly", "block/solar_panel_top");
    private static final ResourceLocation TEX_PANEL_CLEAN = ResourceLocation.fromNamespaceAndPath("sencly", "block/workshop/panel_clean");
    private static final ResourceLocation TEX_PANEL_DYSON = ResourceLocation.fromNamespaceAndPath("sencly", "block/workshop/panel_dyson");
    private static final ResourceLocation TEX_CERAMIC     = ResourceLocation.withDefaultNamespace("block/quartz_block_bottom");

    private static final ResourceLocation TEX_GLAZING = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/glass");
    private static final ResourceLocation TEX_SHIELD = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/thermal_tile");
    private static final ResourceLocation TEX_CRYO = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/cryofin");
    private static final ResourceLocation TEX_PRISM = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/prism_mirror");
    private static final ResourceLocation TEX_PIVOT = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/pivot");
    private static final ResourceLocation TEX_ENAMEL = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/enamel");
    private static final ResourceLocation TEX_PANEL = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/panel");
    private static final ResourceLocation TEX_FIN = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/fin");
    private static final ResourceLocation TEX_WINDING = ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/winding");

    // All monumental renderers share the block atlas. A restitch replaces the cap sprite,
    // so the render thread can refresh the whole palette without retaining stale UVs.
    private static Sprites palette;

    static Sprites sprites() {
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        var cap = atlas.apply(TEX_CAP);
        if (palette == null || palette.cap != cap) palette = new Sprites(atlas, cap);
        return palette;
    }

    static final class Sprites {
        final TextureAtlasSprite cap, tread, rib, louver, guide, glass, solar, panelClean, panelDyson, ceramic;

        final TextureAtlasSprite glazing, shield, cryo, prism, pivot, enamel, panel, fin, winding;

        private Sprites(java.util.function.Function<ResourceLocation, TextureAtlasSprite> atlas, TextureAtlasSprite cap) {
            this.cap   = cap;
            glazing    = atlas.apply(TEX_GLAZING);
            tread      = atlas.apply(TEX_TREAD);
            rib        = atlas.apply(TEX_RIB);
            louver     = atlas.apply(TEX_LOUVER);
            guide      = atlas.apply(TEX_GUIDE);
            glass      = atlas.apply(TEX_GLASS);
            solar      = atlas.apply(TEX_SOLAR);
            panelClean = atlas.apply(TEX_PANEL_CLEAN);
            panelDyson = atlas.apply(TEX_PANEL_DYSON);
            ceramic    = atlas.apply(TEX_CERAMIC);
            shield     = atlas.apply(TEX_SHIELD);
            cryo       = atlas.apply(TEX_CRYO);
            prism      = atlas.apply(TEX_PRISM);
            pivot      = atlas.apply(TEX_PIVOT);
            enamel     = atlas.apply(TEX_ENAMEL);
            panel      = atlas.apply(TEX_PANEL);
            fin        = atlas.apply(TEX_FIN);
            winding    = atlas.apply(TEX_WINDING);
        }
    }

    static VertexConsumer solidBuffer(MultiBufferSource buffers) {
        return buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
    }

    static void texBox(VertexConsumer v, PoseStack pose, float cx, float cy, float cz,
                       float hx, float hy, float hz, TextureAtlasSprite sp, int rgb, int light, float tile) {
        var last = pose.last();
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float x0 = cx - hx, x1 = cx + hx, y0 = cy - hy, y1 = cy + hy, z0 = cz - hz, z1 = cz + hz;
        float w = hx * 2f, h = hy * 2f, d = hz * 2f;
        tiledQuad(v, last, x0, y0, z1,  w, 0, 0,  0, h, 0,  0, 0, 1,  w, h, sp, r, g, b, light, tile);
        tiledQuad(v, last, x1, y0, z0, -w, 0, 0,  0, h, 0,  0, 0, -1, w, h, sp, r, g, b, light, tile);
        tiledQuad(v, last, x1, y0, z1,  0, 0, -d, 0, h, 0,  1, 0, 0,  d, h, sp, r, g, b, light, tile);
        tiledQuad(v, last, x0, y0, z0,  0, 0, d,  0, h, 0, -1, 0, 0,  d, h, sp, r, g, b, light, tile);
        tiledQuad(v, last, x0, y1, z1,  w, 0, 0,  0, 0, -d, 0, 1, 0,  w, d, sp, r, g, b, light, tile);
        tiledQuad(v, last, x0, y0, z0,  w, 0, 0,  0, 0, d,  0, -1, 0, w, d, sp, r, g, b, light, tile);
    }

    /** World-tiled tapered vertical frustum (bottom half-extents hx0,hz0 -> top hx1,hz1). */
    static void texFrustumY(VertexConsumer v, PoseStack pose, float cx, float cy, float cz,
                            float hx0, float hz0, float hx1, float hz1, float hy,
                            TextureAtlasSprite sp, int rgb, int light, float tile) {
        texRaked(v,pose,cz, cx,cy-hy,hx0,hz0, cx,cy+hy,hx1,hz1, sp,rgb,light,tile);
    }

    /** Tapered fairing with an offset centreline. Horizontal end sections close flush at a knee. */
    static void texRaked(VertexConsumer v, PoseStack pose, float cz,
                         float x0, float y0, float hx0, float hz0, float x1, float y1, float hx1, float hz1,
                         TextureAtlasSprite sp, int rgb, int light, float tile) {
        var last = pose.last();
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float h = y1-y0;
        float avgW = hx0 + hx1, avgD = hz0 + hz1;
        // Keep seams aligned along long tapered masts instead of stretching
        // a single armour texture over the entire height.
        int rows = Math.min(24, Math.max(1, (int)Math.ceil(h / tile)));
        for (int row = 0; row < rows; row++) {
            float start = (float)row / rows, end = (float)(row+1) / rows;
            float low = Mth.lerp(start,y0,y1), high = Mth.lerp(end,y0,y1);
            float ax = Mth.lerp(start,hx0,hx1), az = Mth.lerp(start,hz0,hz1);
            float bx = Mth.lerp(end,hx0,hx1), bz = Mth.lerp(end,hz0,hz1);
            float lowerX = Mth.lerp(start,x0,x1), upperX = Mth.lerp(end,x0,x1);
            // +Z
            emitQuadSimple(v, last, lowerX - ax, low, cz + az, lowerX + ax, low, cz + az,
                upperX + bx, high, cz + bz, upperX - bx, high, cz + bz, 0, (hz0 - hz1) / h, 1, sp, r, g, b, light);
            // -Z
            emitQuadSimple(v, last, lowerX + ax, low, cz - az, lowerX - ax, low, cz - az,
                upperX - bx, high, cz - bz, upperX + bx, high, cz - bz, 0, (hz0 - hz1) / h, -1, sp, r, g, b, light);
            // +X
            emitQuadSimple(v, last, lowerX + ax, low, cz + az, lowerX + ax, low, cz - az,
                upperX + bx, high, cz - bz, upperX + bx, high, cz + bz, 1, (hx0 - hx1 + x0 - x1) / h, 0, sp, r, g, b, light);
            // -X
            emitQuadSimple(v, last, lowerX - ax, low, cz - az, lowerX - ax, low, cz + az,
                upperX - bx, high, cz + bz, upperX - bx, high, cz - bz, -1, (hx0 - hx1 + x1 - x0) / h, 0, sp, r, g, b, light);
        }
        // Top & bottom
        if (hx1 > 1e-3f && hz1 > 1e-3f) {
            tiledQuad(v, last, x1 - hx1, y1, cz + hz1, hx1 * 2f, 0, 0, 0, 0, -hz1 * 2f, 0, 1, 0,
                Math.max(0.5f, avgW), Math.max(0.5f, avgD), sp, r, g, b, light, tile);
        }
        if (hx0 > 1e-3f && hz0 > 1e-3f) {
            tiledQuad(v, last, x0 - hx0, y0, cz - hz0, hx0 * 2f, 0, 0, 0, 0, hz0 * 2f, 0, -1, 0,
                Math.max(0.5f, avgW), Math.max(0.5f, avgD), sp, r, g, b, light, tile);
        }
    }

    /**
     * Closed strip of a conical shell, from index first up to (but not including) end.
     * Both skins share their radial seams. A constant vertical thickness means adjacent
     * rows meet even when the slope changes. One complete sprite per facet, no UV crop.
     */
    static void texSector(VertexConsumer v, PoseStack pose, Circle c, int first, int end,
                          float r0, float y0, float r1, float y1, float depth,
                          TextureAtlasSprite face, TextureAtlasSprite back, TextureAtlasSprite edge,
                          int light) {
        var p = pose.last();
        float low = y0 - depth, high = y1 - depth;
        float dr = r1-r0, fall = y0-y1;
        for (int i = first; i < end; i++) {
            float a = c.x[i], b = c.z[i], x = c.x[i+1], z = c.z[i+1];
            float mx = (a+x)*.5f, mz = (b+z)*.5f;
            float ny = dr*(mx*mx + mz*mz);
            emitQuadSimple(v,p, a*r0,y0,b*r0, x*r0,y0,z*r0, x*r1,y1,z*r1, a*r1,y1,b*r1,
                    mx*fall,ny,mz*fall, face,255,255,255,light);
            emitQuadSimple(v,p, a*r1,high,b*r1, x*r1,high,z*r1, x*r0,low,z*r0, a*r0,low,b*r0,
                    -mx*fall,-ny,-mz*fall, back,255,255,255,light);
            emitQuadSimple(v,p, x*r1,high,z*r1, a*r1,high,b*r1, a*r1,y1,b*r1, x*r1,y1,z*r1,
                    mx,0,mz, edge,255,255,255,light);
            emitQuadSimple(v,p, a*r0,low,b*r0, x*r0,low,z*r0, x*r0,y0,z*r0, a*r0,y0,b*r0,
                    -mx,0,-mz, edge,255,255,255,light);
        }
        if (end-first == c.count) return;
        float a=c.x[first], b=c.z[first], x=c.x[end], z=c.z[end];
        emitQuadSimple(v,p, a*r1,high,b*r1, a*r0,low,b*r0, a*r0,y0,b*r0, a*r1,y1,b*r1,
                b,0,-a,edge,255,255,255,light);
        emitQuadSimple(v,p, x*r0,low,z*r0, x*r1,high,z*r1, x*r1,y1,z*r1, x*r0,y0,z*r0,
                -z,0,x,edge,255,255,255,light);
    }

    /** Crisp horizontal architectural ring built from world-tiled textured quad segments around Y axis. */
    static void texRing(VertexConsumer v, PoseStack pose, Circle c, float radius, float yCenter,
                        float halfW, float halfH, TextureAtlasSprite sp, int rgb, int light, float tile) {
        var last = pose.last();
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float rIn = radius - halfW, rOut = radius + halfW;
        float y0 = yCenter - halfH, y1 = yCenter + halfH;
        float h = halfH * 2f, w = halfW * 2f;
        float segLen = radius * Mth.TWO_PI / c.count;

        for (int i = 0; i < c.count; i++) {
            float c0 = c.x[i], s0 = c.z[i];
            float c1 = c.x[i + 1], s1 = c.z[i + 1];
            float mx = (c0 + c1) * 0.5f, mz = (s0 + s1) * 0.5f;
            float mLen = Mth.sqrt(mx * mx + mz * mz);
            float onx = mx / mLen, onz = mz / mLen;

            float ox0 = c0 * rOut, oz0 = s0 * rOut, ox1 = c1 * rOut, oz1 = s1 * rOut;
            float ix0 = c0 * rIn,  iz0 = s0 * rIn,  ix1 = c1 * rIn,  iz1 = s1 * rIn;

            tiledQuad(v, last, ox0, y0, oz0, ox1 - ox0, 0, oz1 - oz0, 0, h, 0, onx, 0, onz, segLen, h, sp, r, g, b, light, tile);
            tiledQuad(v, last, ix1, y0, iz1, ix0 - ix1, 0, iz0 - iz1, 0, h, 0, -onx, 0, -onz, segLen, h, sp, r, g, b, light, tile);
            // Annular sectors are trapezoids. A parallelogram here leaves daylight
            // between adjacent panels, particularly on the broad docking decks.
            int lanes = Math.max(1, (int)Math.ceil(w / tile));
            int spans = Math.max(1, (int)Math.ceil(segLen / tile));
            for (int lane = 0; lane < lanes; lane++) {
                float lo = Mth.lerp((float)lane / lanes, rIn, rOut);
                float hi = Mth.lerp((float)(lane+1) / lanes, rIn, rOut);
                for (int j = 0; j < spans; j++) {
                    float a = (float)j / spans, b1 = (float)(j+1) / spans;
                    float x = Mth.lerp(a,c0,c1), z = Mth.lerp(a,s0,s1);
                    float X = Mth.lerp(b1,c0,c1), Z = Mth.lerp(b1,s0,s1);
                    emitQuadSimple(v,last, x*lo,y1,z*lo, X*lo,y1,Z*lo, X*hi,y1,Z*hi, x*hi,y1,z*hi,
                            0,1,0,sp,r,g,b,light);
                    emitQuadSimple(v,last, x*hi,y0,z*hi, X*hi,y0,Z*hi, X*lo,y0,Z*lo, x*lo,y0,z*lo,
                            0,-1,0,sp,r,g,b,light);
                }
            }
        }
    }

    /** World-tiled 3D textured steel girder / diagonal strut connecting A to B with square cross-section. */
    static void texStrut(VertexConsumer v, PoseStack pose,
                         float ax, float ay, float az, float bx, float by, float bz,
                         float halfR, TextureAtlasSprite sp, int rgb, int light, float tile) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4f) return;
        float dnx = dx / len, dny = dy / len, dnz = dz / len;
        float refX = Math.abs(dny) > 0.92f ? 1f : 0f;
        float refY = Math.abs(dny) > 0.92f ? 0f : 1f;
        float ux = -dnz * refY, uy = dnz * refX, uz = dnx * refY - dny * refX;
        float uLen = Mth.sqrt(ux * ux + uy * uy + uz * uz);
        if (uLen < 1e-5f) return;
        ux /= uLen; uy /= uLen; uz /= uLen;
        float wx = dny * uz - dnz * uy;
        float wy = dnz * ux - dnx * uz;
        float wz = dnx * uy - dny * ux;

        float urx = ux * halfR, ury = uy * halfR, urz = uz * halfR;
        float wrx = wx * halfR, wry = wy * halfR, wrz = wz * halfR;
        var last = pose.last();
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float w = halfR * 2f;

        tiledQuad(v, last, ax - urx + wrx, ay - ury + wry, az - urz + wrz, 2*urx, 2*ury, 2*urz, dx, dy, dz,  wx,  wy,  wz, w, len, sp, r, g, b, light, tile);
        tiledQuad(v, last, ax + urx - wrx, ay + ury - wry, az + urz - wrz, -2*urx, -2*ury, -2*urz, dx, dy, dz, -wx, -wy, -wz, w, len, sp, r, g, b, light, tile);
        tiledQuad(v, last, ax + urx - wrx, ay + ury - wry, az + urz - wrz, 2*wrx, 2*wry, 2*wrz, dx, dy, dz,  ux,  uy,  uz, w, len, sp, r, g, b, light, tile);
        tiledQuad(v, last, ax - urx + wrx, ay - ury + wry, az - urz + wrz, -2*wrx, -2*wry, -2*wrz, dx, dy, dz, -ux, -uy, -uz, w, len, sp, r, g, b, light, tile);
    }

    /** Rectangular-section structural girder (distinct halfW perpendicular to radial/up and halfT thickness). */
    static void texBeam(VertexConsumer v, PoseStack pose,
                        float ax, float ay, float az, float bx, float by, float bz,
                        float halfW, float halfH, TextureAtlasSprite sp, int rgb, int light, float tile) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4f) return;
        float dnx = dx / len, dny = dy / len, dnz = dz / len;
        float refX = Math.abs(dny) > 0.92f ? 1f : 0f;
        float refY = Math.abs(dny) > 0.92f ? 0f : 1f;
        float ux = -dnz * refY, uy = dnz * refX, uz = dnx * refY - dny * refX;
        float uLen = Mth.sqrt(ux * ux + uy * uy + uz * uz);
        if (uLen < 1e-5f) return;
        ux /= uLen; uy /= uLen; uz /= uLen;
        float wx = dny * uz - dnz * uy;
        float wy = dnz * ux - dnx * uz;
        float wz = dnx * uy - dny * ux;

        float urx = ux * halfW, ury = uy * halfW, urz = uz * halfW;
        float wrx = wx * halfH, wry = wy * halfH, wrz = wz * halfH;
        var last = pose.last();
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;

        tiledQuad(v, last, ax - urx + wrx, ay - ury + wry, az - urz + wrz,  2*urx,  2*ury,  2*urz, dx, dy, dz,  wx,  wy,  wz, halfW * 2f, len, sp, r, g, b, light, tile);
        tiledQuad(v, last, ax + urx - wrx, ay + ury - wry, az + urz - wrz, -2*urx, -2*ury, -2*urz, dx, dy, dz, -wx, -wy, -wz, halfW * 2f, len, sp, r, g, b, light, tile);
        tiledQuad(v, last, ax + urx - wrx, ay + ury - wry, az + urz - wrz,  2*wrx,  2*wry,  2*wrz, dx, dy, dz,  ux,  uy,  uz, halfH * 2f, len, sp, r, g, b, light, tile);
        tiledQuad(v, last, ax - urx + wrx, ay - ury + wry, az - urz + wrz, -2*wrx, -2*wry, -2*wrz, dx, dy, dz, -ux, -uy, -uz, halfH * 2f, len, sp, r, g, b, light, tile);
    }

    static void tiledQuad(VertexConsumer v, PoseStack.Pose pose,
                          float ox, float oy, float oz,
                          float ux, float uy, float uz,
                          float vx, float vy, float vz,
                          float nx, float ny, float nz,
                          float uLen, float vLen,
                          TextureAtlasSprite sp, int r, int g, int b, int light, float tile) {
        int nu = Math.max(1, Math.min(20, (int) Math.ceil(uLen / tile)));
        int nv = Math.max(1, Math.min(28, (int) Math.ceil(vLen / tile)));
        float u0 = sp.getU0(), u1 = sp.getU1();
        float v0 = sp.getV0(), v1 = sp.getV1();
        float du = u1 - u0, dv = v1 - v0;

        for (int iu = 0; iu < nu; iu++) {
            float su0 = (float) iu / nu, su1 = (float) (iu + 1) / nu;
            float tu1 = nu > 1 ? u1 : u0 + du * Math.min(1f, uLen / tile);
            for (int iv = 0; iv < nv; iv++) {
                float sv0 = (float) iv / nv, sv1 = (float) (iv + 1) / nv;
                float tv1 = nv > 1 ? v1 : v0 + dv * Math.min(1f, vLen / tile);

                float ax = ox + ux * su0 + vx * sv0, ay = oy + uy * su0 + vy * sv0, az = oz + uz * su0 + vz * sv0;
                float bx = ox + ux * su1 + vx * sv0, by = oy + uy * su1 + vy * sv0, bz = oz + uz * su1 + vz * sv0;
                float cx = ox + ux * su1 + vx * sv1, cy = oy + uy * su1 + vy * sv1, cz = oz + uz * su1 + vz * sv1;
                float dx = ox + ux * su0 + vx * sv1, dy = oy + uy * su0 + vy * sv1, dz = oz + uz * su0 + vz * sv1;

                emit(v, pose, ax, ay, az, r, g, b, u0,  tv1, light, nx, ny, nz);
                emit(v, pose, bx, by, bz, r, g, b, tu1, tv1, light, nx, ny, nz);
                emit(v, pose, cx, cy, cz, r, g, b, tu1, v0,  light, nx, ny, nz);
                emit(v, pose, dx, dy, dz, r, g, b, u0,  v0,  light, nx, ny, nz);
            }
        }
    }

    private static void emitQuadSimple(VertexConsumer v, PoseStack.Pose pose,
                                       float ax, float ay, float az,
                                       float bx, float by, float bz,
                                       float cx, float cy, float cz,
                                       float dx, float dy, float dz,
                                       float nx, float ny, float nz,
                                       TextureAtlasSprite sp, int r, int g, int b, int light) {
        float nLen = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (nLen > 1e-5f) { nx /= nLen; ny /= nLen; nz /= nLen; }
        float u0 = sp.getU0(), u1 = sp.getU1(), v0 = sp.getV0(), v1 = sp.getV1();
        emit(v, pose, ax, ay, az, r, g, b, u0, v1, light, nx, ny, nz);
        emit(v, pose, bx, by, bz, r, g, b, u1, v1, light, nx, ny, nz);
        emit(v, pose, cx, cy, cz, r, g, b, u1, v0, light, nx, ny, nz);
        emit(v, pose, dx, dy, dz, r, g, b, u0, v0, light, nx, ny, nz);
    }

    static void emit(VertexConsumer v, PoseStack.Pose pose,
                     float x, float y, float z, int r, int g, int b,
                     float u, float vCoord, int light, float nx, float ny, float nz) {
        v.addVertex(pose, x, y, z)
            .setColor(r, g, b, 255)
            .setUv(u, vCoord)
            .setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light)
            .setNormal(pose, nx, ny, nz);
    }
}
