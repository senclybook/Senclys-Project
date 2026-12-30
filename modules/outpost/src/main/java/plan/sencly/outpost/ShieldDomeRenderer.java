package plan.sencly.outpost;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;

/**
 * Renders a translucent multi-latitude geodesic Planetary Shield Dome, travelling vertical
 * scan-wave ring, equatorial containment band, and levitating White-Orange Aerospace emitter
 * core with counter-rotating stabilizer gimbals above active Shield Generators.
 */
@EventBusSubscriber(modid = "sencly_outpost", value = Dist.CLIENT)
public final class ShieldDomeRenderer implements BlockEntityRenderer<DefenseTurrets.ShieldBE> {
    static final float DOME_RADIUS = 3.6f;
    static final int LAT_BANDS = 6;
    static final int LON_SEGS = 24;
    static final float EMITTER_Y = 1.35f;
    static final float DOME_BASE_Y = 0.22f;
    static final float SCAN_CYCLE_TICKS = 90f;
    static final int VIEW_DISTANCE = 128;

    // White-Orange Aerospace palette (docs/ART_STYLE.md)
    private static final int CERAMIC = 0xF2F4F7;
    private static final int TITANIUM = 0x282C32;
    private static final int SLATE = 0x3A4756;
    private static final int ORANGE = 0xF28524;
    private static final int ORANGE_BRIGHT = 0xFFAF42;
    private static final int CYAN = 0x3CE6F2;
    private static final int CYAN_DEEP = 0x16A2CC;
    private static final int ICE_WHITE = 0xDCFFFF;

    private static final float[] COS24 = new float[LON_SEGS + 1];
    private static final float[] SIN24 = new float[LON_SEGS + 1];
    private static final float[] COS16 = new float[17];
    private static final float[] SIN16 = new float[17];

    static {
        for (int i = 0; i < LON_SEGS; i++) {
            double a = 2.0 * Math.PI * i / LON_SEGS;
            COS24[i] = (float) Math.cos(a);
            SIN24[i] = (float) Math.sin(a);
        }
        COS24[LON_SEGS] = 1f;
        SIN24[LON_SEGS] = 0f;
        for (int i = 0; i < 16; i++) {
            double a = 2.0 * Math.PI * i / 16;
            COS16[i] = (float) Math.cos(a);
            SIN16[i] = (float) Math.sin(a);
        }
        COS16[16] = 1f;
        SIN16[16] = 0f;
    }

    /** Lazy RenderTypes keep offline unit tests free from OpenGL / RenderSystem initialization. */
    private static final class Pass extends RenderStateShard {
        private Pass() { super("sencly_outpost_shield", () -> {}, () -> {}); }
        static final RenderType SOLID = build("sencly_shield_solid", NO_TRANSPARENCY);
        static final RenderType SHELL = build("sencly_shield_shell", TRANSLUCENT_TRANSPARENCY);
        static final RenderType GLOW = build("sencly_shield_glow", LIGHTNING_TRANSPARENCY);

        private static RenderType build(String name, TransparencyStateShard blend) {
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

    ShieldDomeRenderer(BlockEntityRendererProvider.Context ctx) {}

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DefenseTurrets.SHIELD_TYPE.get(), ShieldDomeRenderer::new);
    }

    @Override
    public AABB getRenderBoundingBox(DefenseTurrets.ShieldBE be) {
        return new AABB(be.getBlockPos()).inflate(5.5);
    }

    @Override
    public int getViewDistance() {
        return VIEW_DISTANCE;
    }

    // ==================== Pure Geodesic Dome Geometry & Wave Math (Unit-Tested) ====================

    /** Elevation angle in radians for latitude ring index in [0, LAT_BANDS]: 0 at equator, PI/2 at apex. */
    static float latitudeAngle(int latIndex) {
        int clamped = Math.clamp(latIndex, 0, LAT_BANDS);
        return (float) (Math.PI * 0.5 * clamped / LAT_BANDS);
    }

    /** Horizontal radius of the specified latitude ring on a hemisphere of radius {@code domeRadius}. */
    static float latitudeRadius(float domeRadius, int latIndex) {
        if (!Float.isFinite(domeRadius) || domeRadius <= 0f) return 0f;
        int clamped = Math.clamp(latIndex, 0, LAT_BANDS);
        if (clamped == LAT_BANDS) return 0f;
        return domeRadius * (float) Math.cos(latitudeAngle(clamped));
    }

    /** Vertical height above equator of the specified latitude ring on a hemisphere of radius {@code domeRadius}. */
    static float latitudeHeight(float domeRadius, int latIndex) {
        if (!Float.isFinite(domeRadius) || domeRadius <= 0f) return 0f;
        int clamped = Math.clamp(latIndex, 0, LAT_BANDS);
        if (clamped == 0) return 0f;
        return domeRadius * (float) Math.sin(latitudeAngle(clamped));
    }

    /** Normalized [0, 1) phase of the vertical scan wave travelling smoothly from equator to apex. */
    static float scanWavePhase(float timeTicks) {
        if (!Float.isFinite(timeTicks)) return 0f;
        float p = (timeTicks % SCAN_CYCLE_TICKS) / SCAN_CYCLE_TICKS;
        if (p < 0f) p += 1f;
        return p >= 1f ? 0f : p;
    }

    /** Smooth C1 raised-cosine bell pulse [0, 1] peaking when a latitude's normalized height matches wavePhase. */
    static float scanWavePulse(float normHeight, float wavePhase) {
        if (!Float.isFinite(normHeight) || !Float.isFinite(wavePhase)) return 0f;
        float d = Math.abs(Math.clamp(normHeight, 0f, 1f) - Math.clamp(wavePhase, 0f, 1f));
        float halfWidth = 0.16f;
        if (d >= halfWidth) return 0f;
        float c = 0.5f * (1f + (float) Math.cos(Math.PI * d / halfWidth));
        return c * c;
    }

    /** Vertical Fresnel-like rim brightening weight in [0.24, 1.0]: bright equatorial band, clear overhead canopy. */
    static float fresnelRimWeight(float normHeight) {
        if (!Float.isFinite(normHeight)) return 0.24f;
        float h = Math.clamp(normHeight, 0f, 1f);
        float rim = 1f - h;
        return 0.24f + 0.76f * rim * rim;
    }

    /** Clamped energy fill ratio [0, 1] driving shield glow intensity and rib pulsation. */
    static float domeChargeRatio(int energy) {
        return Math.clamp(energy / (float) DefenseTurrets.ShieldBE.CAPACITY, 0f, 1f);
    }

    // ==================== 3-Pass BER Rendering (Shader-ON & Shader-OFF Safe) ====================

    @Override
    public void render(DefenseTurrets.ShieldBE be, float partial, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        if (be.getLevel() == null || be.energy < DefenseTurrets.ShieldBE.CHARGE_COST
                || be.getLevel().hasNeighborSignal(be.getBlockPos())) return;
        float t = (be.getLevel().getGameTime() % 7200L) + partial;
        float charge = domeChargeRatio(be.energy);
        float pulse = 0.5f + 0.5f * Mth.sin(t * (Mth.TWO_PI / 45f));
        float wavePhase = scanWavePhase(t);
        float bob = 0.042f * Mth.sin(t * (Mth.TWO_PI / 60f));

        pose.pushPose();
        try {
            // PASS 1: Directional-shaded White-Orange Aerospace emitter collar & dual counter-rotating stabilizer gimbals
            VertexConsumer solid = buffer.getBuffer(Pass.SOLID);
            renderEmitterHardware(pose, solid, t, bob);

            // PASS 2: Translucent multi-latitude energy hemisphere membrane (6 lat x 24 lon, clear overhead visibility)
            VertexConsumer shell = buffer.getBuffer(Pass.SHELL);
            pose.pushPose();
            pose.translate(0.5, DOME_BASE_Y, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.28f));
            renderDomeMembrane(shell, pose.last().pose(), charge, wavePhase);
            pose.popPose();

            // PASS 3: Selective HDR-bloom additive glow — equatorial containment band, geodesic ribs, scan wave & crystal
            VertexConsumer glow = buffer.getBuffer(Pass.GLOW);

            // Emitter conduit, dual-axis glowing crystal & gimbal energy rails
            renderEmitterGlow(pose, glow, t, bob, charge, pulse);

            // Dome containment band, geodesic lattice & travelling scan-wave ring
            pose.pushPose();
            pose.translate(0.5, DOME_BASE_Y, 0.5);
            renderEquatorialBand(glow, pose.last().pose(), charge, pulse);
            renderScanWave(glow, pose.last().pose(), wavePhase, charge);
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.28f));
            renderGeodesicRibs(glow, pose.last().pose(), charge, pulse, wavePhase, t);
            pose.popPose();
        } finally {
            pose.popPose();
        }
    }

    private static void renderEmitterHardware(PoseStack pose, VertexConsumer solid, float t, float bob) {
        pose.pushPose();
        pose.translate(0.5, EMITTER_Y + bob, 0.5);

        // Central dual-axis rotating White-Orange aerospace containment housing around crystal
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(t * 2.4f));
        pose.mulPose(Axis.XP.rotationDegrees(18f * Mth.sin(t * (Mth.TWO_PI / 120f))));
        Matrix4f cm = pose.last().pose();
        for (int k = 0; k < 4; k++) {
            float ang = k * Mth.HALF_PI;
            float cx = Mth.cos(ang), cz = Mth.sin(ang);
            // Ceramic-white vertical stabilizer fin + safety-orange shoulder clamp
            shadedBox(solid, cm, cx * 0.22f, 0f, cz * 0.22f, 0.042f, 0.14f, 0.042f, CERAMIC);
            shadedBox(solid, cm, cx * 0.255f, 0.04f, cz * 0.255f, 0.026f, 0.055f, 0.026f, ORANGE);
            shadedBox(solid, cm, cx * 0.255f, -0.04f, cz * 0.255f, 0.026f, 0.055f, 0.026f, TITANIUM);
        }
        pose.popPose();

        // Outer stabilizer gimbal ring (dark titanium structural track + 4 White-Orange clamp shoes)
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(26f));
        pose.mulPose(Axis.YP.rotationDegrees(t * 1.85f));
        Matrix4f om = pose.last().pose();
        solidRing(solid, om, 0.62f, 0.026f, 0.022f, TITANIUM);
        for (int k = 0; k < 4; k++) {
            float ang = k * Mth.HALF_PI;
            float cx = Mth.cos(ang) * 0.62f, cz = Mth.sin(ang) * 0.62f;
            shadedBox(solid, om, cx, 0f, cz, 0.060f, 0.040f, 0.060f, CERAMIC);
            shadedBox(solid, om, cx * 1.04f, 0.024f, cz * 1.04f, 0.036f, 0.022f, 0.036f, ORANGE);
        }
        pose.popPose();

        // Inner counter-rotating stabilizer gimbal ring (warm ceramic white + titanium pivot lugs)
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(-34f));
        pose.mulPose(Axis.YP.rotationDegrees(-t * 2.75f));
        Matrix4f im = pose.last().pose();
        solidRing(solid, im, 0.46f, 0.020f, 0.018f, CERAMIC);
        for (int k = 0; k < 4; k++) {
            float ang = k * Mth.HALF_PI + Mth.PI * 0.25f;
            shadedBox(solid, im, Mth.cos(ang) * 0.46f, 0f, Mth.sin(ang) * 0.46f, 0.042f, 0.030f, 0.042f, SLATE);
        }
        pose.popPose();

        pose.popPose();
    }

    private static void renderEmitterGlow(PoseStack pose, VertexConsumer glow, float t, float bob, float charge, float pulse) {
        pose.pushPose();
        pose.translate(0.5, EMITTER_Y + bob, 0.5);

        // Slender vertical plasma emitter feed conduit from generator lens (y=1.0) to floating core
        Matrix4f baseM = pose.last().pose();
        float feedBottom = -(EMITTER_Y - 1.0f + bob);
        int feedAlpha = (int) (72 + 44 * charge);
        for (int i = 0; i < 4; i++) {
            float a0 = i * Mth.HALF_PI, a1 = (i + 1) * Mth.HALF_PI;
            float rBot = 0.095f, rTop = 0.045f;
            int cBot = argb(CYAN, feedAlpha);
            int cTop = argb(ICE_WHITE, feedAlpha / 2);
            glow.addVertex(baseM, Mth.cos(a0) * rBot, feedBottom, Mth.sin(a0) * rBot).setColor(cBot);
            glow.addVertex(baseM, Mth.cos(a1) * rBot, feedBottom, Mth.sin(a1) * rBot).setColor(cBot);
            glow.addVertex(baseM, Mth.cos(a1) * rTop, -0.06f, Mth.sin(a1) * rTop).setColor(cTop);
            glow.addVertex(baseM, Mth.cos(a0) * rTop, -0.06f, Mth.sin(a0) * rTop).setColor(cTop);
        }

        // Dual-axis rotating containment crystal (bright ice-white inner octahedron + plasma-cyan outer shell)
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(t * 2.4f));
        pose.mulPose(Axis.XP.rotationDegrees(18f * Mth.sin(t * (Mth.TWO_PI / 120f))));
        Matrix4f cm = pose.last().pose();
        drawOctahedron(glow, cm, 0.13f, 0.21f, ICE_WHITE, (int) (190 + 48 * pulse));
        drawOctahedron(glow, cm, 0.20f, 0.30f, CYAN, (int) (108 + 52 * charge));
        // Warm safety-orange energy collar around the crystal equator
        glowRingFlat(glow, cm, 0.24f, 0.275f, 0f, ORANGE_BRIGHT, (int) (150 + 50 * pulse));
        pose.popPose();

        // Glowing plasma-cyan energy rails inlaid inside both counter-rotating stabilizer gimbals
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(26f));
        pose.mulPose(Axis.YP.rotationDegrees(t * 1.85f));
        glowRingFlat(glow, pose.last().pose(), 0.56f, 0.598f, 0f, CYAN, (int) (125 + 65 * charge));
        pose.popPose();

        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(-34f));
        pose.mulPose(Axis.YP.rotationDegrees(-t * 2.75f));
        glowRingFlat(glow, pose.last().pose(), 0.415f, 0.445f, 0f, ICE_WHITE, (int) (115 + 65 * charge));
        pose.popPose();

        pose.popPose();
    }

    private static void renderDomeMembrane(VertexConsumer shell, Matrix4f m, float charge, float wavePhase) {
        float chargeGain = 0.68f + 0.32f * charge;
        for (int lat = 0; lat < LAT_BANDS; lat++) {
            float r0 = latitudeRadius(DOME_RADIUS, lat);
            float y0 = latitudeHeight(DOME_RADIUS, lat);
            float r1 = latitudeRadius(DOME_RADIUS, lat + 1);
            float y1 = latitudeHeight(DOME_RADIUS, lat + 1);

            float nh0 = lat / (float) LAT_BANDS;
            float nh1 = (lat + 1) / (float) LAT_BANDS;
            float fres0 = fresnelRimWeight(nh0);
            float fres1 = fresnelRimWeight(nh1);
            float w0 = scanWavePulse(nh0, wavePhase);
            float w1 = scanWavePulse(nh1, wavePhase);

            int rgb0 = blendRgb(blendRgb(CYAN_DEEP, CYAN, fres0), ICE_WHITE, w0 * 0.48f);
            int rgb1 = blendRgb(blendRgb(CYAN_DEEP, CYAN, fres1), ICE_WHITE, w1 * 0.48f);
            float baseA0 = (14f + 58f * fres0 + 30f * w0) * chargeGain;
            float baseA1 = (12f + 56f * fres1 + 30f * w1) * chargeGain;

            for (int lon = 0; lon < LON_SEGS; lon++) {
                // Subtle checkerboard cell shimmer highlights the geodesic facet structure
                float facet = ((lat + lon) & 1) == 0 ? 1.0f : 0.78f;
                int c0 = argb(rgb0, Math.round(baseA0 * facet));
                int c1 = argb(rgb1, Math.round(baseA1 * facet));

                float cx0 = COS24[lon], sz0 = SIN24[lon];
                float cx1 = COS24[lon + 1], sz1 = SIN24[lon + 1];
                shell.addVertex(m, cx0 * r0, y0, sz0 * r0).setColor(c0);
                shell.addVertex(m, cx1 * r0, y0, sz1 * r0).setColor(c0);
                shell.addVertex(m, cx1 * r1, y1, sz1 * r1).setColor(c1);
                shell.addVertex(m, cx0 * r1, y1, sz0 * r1).setColor(c1);
            }
        }
    }

    private static void renderEquatorialBand(VertexConsumer glow, Matrix4f m, float charge, float pulse) {
        float gain = 0.72f + 0.28f * charge;
        int skirtBot = argb(CYAN, Math.round((112 + 34 * pulse) * gain));
        int skirtTop = argb(CYAN_DEEP, 0);
        int coreCol = argb(ICE_WHITE, Math.round((152 + 56 * charge) * (0.88f + 0.12f * pulse)));

        for (int i = 0; i < LON_SEGS; i++) {
            float x0 = COS24[i] * DOME_RADIUS, z0 = SIN24[i] * DOME_RADIUS;
            float x1 = COS24[i + 1] * DOME_RADIUS, z1 = SIN24[i + 1] * DOME_RADIUS;
            // Soft Fresnel glow skirt rising from equator
            glow.addVertex(m, x0, -0.05f, z0).setColor(skirtBot);
            glow.addVertex(m, x1, -0.05f, z1).setColor(skirtBot);
            glow.addVertex(m, x1, 0.34f, z1).setColor(skirtTop);
            glow.addVertex(m, x0, 0.34f, z0).setColor(skirtTop);
            // Bright razor-sharp equatorial containment belt
            glow.addVertex(m, x0, -0.025f, z0).setColor(coreCol);
            glow.addVertex(m, x1, -0.025f, z1).setColor(coreCol);
            glow.addVertex(m, x1, 0.050f, z1).setColor(coreCol);
            glow.addVertex(m, x0, 0.050f, z0).setColor(coreCol);

            // 8 Aerospace safety-orange containment anchor nodes spaced every 45 degrees
            if (i % 3 == 0) {
                float ax = COS24[i] * (DOME_RADIUS + 0.02f);
                float az = SIN24[i] * (DOME_RADIUS + 0.02f);
                float tx = -SIN24[i] * 0.14f, tz = COS24[i] * 0.14f;
                int orangeCol = argb(ORANGE_BRIGHT, Math.round(185 + 50 * pulse));
                glow.addVertex(m, ax - tx, -0.04f, az - tz).setColor(orangeCol);
                glow.addVertex(m, ax + tx, -0.04f, az + tz).setColor(orangeCol);
                glow.addVertex(m, ax + tx, 0.09f, az + tz).setColor(orangeCol);
                glow.addVertex(m, ax - tx, 0.09f, az - tz).setColor(orangeCol);
            }
        }
    }

    private static void renderGeodesicRibs(VertexConsumer glow, Matrix4f m, float charge, float pulse, float wavePhase, float t) {
        float chargeGain = 0.62f + 0.38f * charge;
        float ribHalf = 0.026f;

        // 1. Latitude energy ribs (rings 1..LAT_BANDS-1)
        for (int lat = 1; lat < LAT_BANDS; lat++) {
            float nh = lat / (float) LAT_BANDS;
            float r = latitudeRadius(DOME_RADIUS, lat);
            float y = latitudeHeight(DOME_RADIUS, lat);
            float fres = fresnelRimWeight(nh);
            float wp = scanWavePulse(nh, wavePhase);
            int rgb = blendRgb(CYAN, ICE_WHITE, wp * 0.72f);
            int alpha = Math.round((44f + 46f * fres + 110f * wp + 16f * pulse) * chargeGain);
            int col = argb(rgb, alpha);

            // Surface-tangent ribbon height along the meridian slope
            float phi = latitudeAngle(lat);
            float dr = -Mth.sin(phi) * ribHalf;
            float dy = Mth.cos(phi) * ribHalf;
            float rLo = r - dr, yLo = y - dy;
            float rHi = r + dr, yHi = y + dy;
            for (int lon = 0; lon < LON_SEGS; lon++) {
                glow.addVertex(m, COS24[lon] * rLo, yLo, SIN24[lon] * rLo).setColor(col);
                glow.addVertex(m, COS24[lon + 1] * rLo, yLo, SIN24[lon + 1] * rLo).setColor(col);
                glow.addVertex(m, COS24[lon + 1] * rHi, yHi, SIN24[lon + 1] * rHi).setColor(col);
                glow.addVertex(m, COS24[lon] * rHi, yHi, SIN24[lon] * rHi).setColor(col);
            }
        }

        // 2. 12 curved longitude meridians + alternating surface-tangent geodesic diagonal energy ribs
        for (int lat = 0; lat < LAT_BANDS; lat++) {
            float r0 = latitudeRadius(DOME_RADIUS, lat);
            float y0 = latitudeHeight(DOME_RADIUS, lat);
            float r1 = latitudeRadius(DOME_RADIUS, lat + 1);
            float y1 = latitudeHeight(DOME_RADIUS, lat + 1);

            float nh0 = lat / (float) LAT_BANDS;
            float nh1 = (lat + 1) / (float) LAT_BANDS;
            float w0 = scanWavePulse(nh0, wavePhase);
            float w1 = scanWavePulse(nh1, wavePhase);
            float f0 = fresnelRimWeight(nh0);
            float f1 = fresnelRimWeight(nh1);

            int col0 = argb(blendRgb(CYAN, ICE_WHITE, w0 * 0.65f),
                Math.round((38f + 44f * f0 + 96f * w0 + 14f * pulse) * chargeGain));
            int col1 = argb(blendRgb(CYAN, ICE_WHITE, w1 * 0.65f),
                Math.round((34f + 42f * f1 + 96f * w1 + 14f * pulse) * chargeGain));

            for (int lon = 0; lon < LON_SEGS; lon += 2) {
                float cx = COS24[lon], sz = SIN24[lon];
                float tx = -sz * ribHalf, tz = cx * ribHalf;
                float topScale = (lat == LAT_BANDS - 1) ? 0.35f : 1.0f;

                glow.addVertex(m, cx * r0 - tx, y0, sz * r0 - tz).setColor(col0);
                glow.addVertex(m, cx * r0 + tx, y0, sz * r0 + tz).setColor(col0);
                glow.addVertex(m, cx * r1 + tx * topScale, y1, sz * r1 + tz * topScale).setColor(col1);
                glow.addVertex(m, cx * r1 - tx * topScale, y1, sz * r1 - tz * topScale).setColor(col1);

                // Alternating geodesic cross-struts on bands 0..4 lie flush on the curved dome surface
                if (lat < LAT_BANDS - 1) {
                    int lonA = ((lat & 1) == 0) ? lon : (lon + 2) % LON_SEGS;
                    int lonB = ((lat & 1) == 0) ? (lon + 2) % LON_SEGS : lon;
                    float ax = COS24[lonA] * r0, az = SIN24[lonA] * r0;
                    float bx = COS24[lonB] * r1, bz = SIN24[lonB] * r1;
                    float dx = bx - ax, dy = y1 - y0, dz = bz - az;
                    float nx = ax + bx, ny = y0 + y1, nz = az + bz;
                    // Surface-tangent ribbon half-vector = normalize(dir x normal) * halfD
                    float px = dy * nz - dz * ny;
                    float py = dz * nx - dx * nz;
                    float pz = dx * ny - dy * nx;
                    float pLen = Mth.sqrt(px * px + py * py + pz * pz);
                    float scale = pLen > 1e-5f ? 0.018f / pLen : 0f;
                    px *= scale; py *= scale; pz *= scale;
                    int diag0 = argb(CYAN, Math.round((24f + 26f * f0 + 68f * w0) * chargeGain));
                    int diag1 = argb(CYAN, Math.round((22f + 24f * f1 + 68f * w1) * chargeGain));
                    glow.addVertex(m, ax - px, y0 - py, az - pz).setColor(diag0);
                    glow.addVertex(m, ax + px, y0 + py, az + pz).setColor(diag0);
                    glow.addVertex(m, bx + px, y1 + py, bz + pz).setColor(diag1);
                    glow.addVertex(m, bx - px, y1 - py, bz - pz).setColor(diag1);
                }
            }
        }

        // 3. Apex keystone crown ring + warm safety-orange containment halo
        float apexPulse = scanWavePulse(1.0f, wavePhase);
        glowRingFlat(glow, m, 0.24f, 0.30f, DOME_RADIUS - 0.02f, ICE_WHITE,
            Math.round((115 + 95 * apexPulse) * chargeGain));
        glowRingFlat(glow, m, 0.13f, 0.17f, DOME_RADIUS + 0.01f, ORANGE_BRIGHT,
            Math.round((100 + 60 * Mth.sin(t * 0.18f) * 0.5f + 50 * apexPulse) * chargeGain));
    }

    private static void renderScanWave(VertexConsumer glow, Matrix4f m, float wavePhase, float charge) {
        float env = Mth.clamp(Math.min(wavePhase / 0.10f, (1f - wavePhase) / 0.14f), 0f, 1f);
        if (env <= 0.01f) return;

        float phi = wavePhase * Mth.HALF_PI;
        float rLead = DOME_RADIUS * Mth.cos(phi);
        float yLead = DOME_RADIUS * Mth.sin(phi);
        float phiTrail = Math.max(0f, phi - 0.14f);
        float rTrail = DOME_RADIUS * Mth.cos(phiTrail);
        float yTrail = DOME_RADIUS * Mth.sin(phiTrail);
        float phiFront = Math.min(Mth.HALF_PI, phi + 0.025f);
        float rFront = DOME_RADIUS * Mth.cos(phiFront);
        float yFront = DOME_RADIUS * Mth.sin(phiFront);

        float gain = (0.75f + 0.25f * charge) * env;
        int leadCol = argb(ICE_WHITE, Math.round(215 * gain));
        int midCol = argb(CYAN, Math.round(138 * gain));
        int tailCol = argb(CYAN_DEEP, 0);

        for (int i = 0; i < LON_SEGS; i++) {
            float c0 = COS24[i], s0 = SIN24[i];
            float c1 = COS24[i + 1], s1 = SIN24[i + 1];
            // Bright razor-sharp leading scan crest
            glow.addVertex(m, c0 * rLead, yLead, s0 * rLead).setColor(leadCol);
            glow.addVertex(m, c1 * rLead, yLead, s1 * rLead).setColor(leadCol);
            glow.addVertex(m, c1 * rFront, yFront, s1 * rFront).setColor(midCol);
            glow.addVertex(m, c0 * rFront, yFront, s0 * rFront).setColor(midCol);
            // Smooth trailing plasma-cyan wake skirt hugging the sphere
            glow.addVertex(m, c0 * rTrail, yTrail, s0 * rTrail).setColor(tailCol);
            glow.addVertex(m, c1 * rTrail, yTrail, s1 * rTrail).setColor(tailCol);
            glow.addVertex(m, c1 * rLead, yLead, s1 * rLead).setColor(midCol);
            glow.addVertex(m, c0 * rLead, yLead, s0 * rLead).setColor(midCol);
        }
    }

    // ==================== Lightweight Geometric Primitives ====================

    private static void drawOctahedron(VertexConsumer v, Matrix4f m, float r, float h, int rgb, int alpha) {
        int topCol = argb(blendRgb(rgb, ICE_WHITE, 0.35f), alpha);
        int midCol = argb(rgb, alpha);
        int botCol = argb(blendRgb(rgb, CYAN_DEEP, 0.35f), Math.round(alpha * 0.78f));
        for (int i = 0; i < 4; i++) {
            float a0 = i * Mth.HALF_PI, a1 = (i + 1) * Mth.HALF_PI;
            float x0 = Mth.cos(a0) * r, z0 = Mth.sin(a0) * r;
            float x1 = Mth.cos(a1) * r, z1 = Mth.sin(a1) * r;
            v.addVertex(m, 0f, h, 0f).setColor(topCol);
            v.addVertex(m, x0, 0f, z0).setColor(midCol);
            v.addVertex(m, 0f, -h, 0f).setColor(botCol);
            v.addVertex(m, x1, 0f, z1).setColor(midCol);
        }
    }

    private static void glowRingFlat(VertexConsumer v, Matrix4f m, float innerR, float outerR, float y, int rgb, int alpha) {
        int col = argb(rgb, alpha);
        for (int i = 0; i < 16; i++) {
            v.addVertex(m, COS16[i] * innerR, y, SIN16[i] * innerR).setColor(col);
            v.addVertex(m, COS16[i + 1] * innerR, y, SIN16[i + 1] * innerR).setColor(col);
            v.addVertex(m, COS16[i + 1] * outerR, y, SIN16[i + 1] * outerR).setColor(col);
            v.addVertex(m, COS16[i] * outerR, y, SIN16[i] * outerR).setColor(col);
        }
    }

    private static void solidRing(VertexConsumer v, Matrix4f m, float r, float halfW, float halfH, int rgb) {
        float rIn = r - halfW, rOut = r + halfW;
        int top = argb(shade(rgb, 1.05f), 255);
        int bot = argb(shade(rgb, 0.58f), 255);
        int side = argb(shade(rgb, 0.84f), 255);
        for (int i = 0; i < 16; i++) {
            float c0 = COS16[i], s0 = SIN16[i], c1 = COS16[i + 1], s1 = SIN16[i + 1];
            // Top face
            v.addVertex(m, c0 * rIn, halfH, s0 * rIn).setColor(top);
            v.addVertex(m, c1 * rIn, halfH, s1 * rIn).setColor(top);
            v.addVertex(m, c1 * rOut, halfH, s1 * rOut).setColor(top);
            v.addVertex(m, c0 * rOut, halfH, s0 * rOut).setColor(top);
            // Bottom face
            v.addVertex(m, c0 * rOut, -halfH, s0 * rOut).setColor(bot);
            v.addVertex(m, c1 * rOut, -halfH, s1 * rOut).setColor(bot);
            v.addVertex(m, c1 * rIn, -halfH, s1 * rIn).setColor(bot);
            v.addVertex(m, c0 * rIn, -halfH, s0 * rIn).setColor(bot);
            // Outer wall
            v.addVertex(m, c0 * rOut, -halfH, s0 * rOut).setColor(side);
            v.addVertex(m, c1 * rOut, -halfH, s1 * rOut).setColor(side);
            v.addVertex(m, c1 * rOut, halfH, s1 * rOut).setColor(side);
            v.addVertex(m, c0 * rOut, halfH, s0 * rOut).setColor(side);
            // Inner wall
            v.addVertex(m, c1 * rIn, -halfH, s1 * rIn).setColor(side);
            v.addVertex(m, c0 * rIn, -halfH, s0 * rIn).setColor(side);
            v.addVertex(m, c0 * rIn, halfH, s0 * rIn).setColor(side);
            v.addVertex(m, c1 * rIn, halfH, s1 * rIn).setColor(side);
        }
    }

    private static void shadedBox(VertexConsumer v, Matrix4f m, float cx, float cy, float cz,
                                  float hx, float hy, float hz, int rgb) {
        float x0 = cx - hx, x1 = cx + hx, y0 = cy - hy, y1 = cy + hy, z0 = cz - hz, z1 = cz + hz;
        int top = argb(shade(rgb, 1.05f), 255);
        int bot = argb(shade(rgb, 0.56f), 255);
        int ns = argb(shade(rgb, 0.88f), 255);
        int ew = argb(shade(rgb, 0.74f), 255);
        quad(v, m, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, ns);
        quad(v, m, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, ns);
        quad(v, m, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, top);
        quad(v, m, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, bot);
        quad(v, m, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, ew);
        quad(v, m, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, ew);
    }

    private static void quad(VertexConsumer v, Matrix4f m,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4, int argb) {
        v.addVertex(m, x1, y1, z1).setColor(argb);
        v.addVertex(m, x2, y2, z2).setColor(argb);
        v.addVertex(m, x3, y3, z3).setColor(argb);
        v.addVertex(m, x4, y4, z4).setColor(argb);
    }

    private static int argb(int rgb, int alpha) {
        return (Math.clamp(alpha, 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    private static int shade(int rgb, float f) {
        int r = Math.clamp(Math.round(((rgb >> 16) & 255) * f), 0, 255);
        int g = Math.clamp(Math.round(((rgb >> 8) & 255) * f), 0, 255);
        int b = Math.clamp(Math.round((rgb & 255) * f), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static int blendRgb(int a, int b, float t) {
        t = Math.clamp(t, 0f, 1f);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (ar + (br - ar) * t) << 16)
            | ((int) (ag + (bg - ag) * t) << 8)
            | (int) (ab + (bb - ab) * t);
    }
}
