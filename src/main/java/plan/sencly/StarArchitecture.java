package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import plan.sencly.multiblock.CoreDetail;
import static plan.sencly.AtlasArchitecture.*;
import static plan.sencly.MegastructureDetail.*;

/**
 * Pure client-side, zero-Mixin world-tiled block-atlas 3D architectural superstructures for:
 *  - Monumental Artificial Star Reactor (ARTIFICIAL_STAR: 72 blocks tall × 48+ blocks wide)
 *  - Monumental Interstellar Logistics Tower (INTERSTELLAR_TOWER: 68 blocks tall + 148-block warp corridor)
 *  - Regional Planetary Logistics Tower (PLANETARY_TOWER: 30 blocks tall + 56-block dispatch beacon)
 *
 * Uses AtlasArchitecture shared block-atlas sprites + real world sky-light shading (WORLD_LIGHT)
 * to match ElevatorArchitecture and Sencly's White-Orange Aerospace engineering identity.
 *
 * Static constants and pure-math geometry/LOD helpers carry zero Minecraft runtime initialization
 * so offline unit tests (MonumentalStarAndPortTest) can verify dimensions and clearances directly.
 */
final class StarArchitecture {
    private StarArchitecture() {}

    // =========================================================================
    // MONUMENTAL ARTIFICIAL STAR DIMENSIONS (72 blocks tall × 48+ blocks wide)
    // Coordinates relative to horizontal center (chamber.x + 0.5, unit.y, chamber.z + 0.5)
    // =========================================================================
    static final float STAR_CORE_Y = 38.0f;
    static final float STAR_PHOTOSPHERE_R = 6.6f;
    static final float STAR_DORMANT_R = 4.4f;
    static final float STAR_CROWN_TOP_Y = 72.0f;
    static final float STAR_UPPER_RING_Y = 60.0f;
    static final float STAR_UPPER_RING_R = 12.5f;
    static final float STAR_LOWER_RING_Y = 14.0f;
    static final float STAR_LOWER_RING_R = 15.5f;
    static final float STAR_BASE_PLINTH_R = 7.5f;
    static final float STAR_ARCH_EQUATOR_R = 22.5f;
    static final float STAR_RADIATOR_MIN_Y = 20.0f;
    static final float STAR_RADIATOR_MAX_Y = 52.0f;
    static final float STAR_RADIATOR_OUTER_R = 29.5f;
    static final float STAR_SIPHON_BOTTOM_Y = 7.5f;
    static final float STAR_SIPHON_TOP_Y = 31.4f;
    static final float STAR_ARCH_EMITTER_R = 20.8f;
    static final float[] STAR_COLLECTOR_RADII = { 13.8f, 17.2f, 20.6f };

    static final int STAR_NEAR_RANGE = 96;
    static final int STAR_MEDIUM_RANGE = 192;
    static final int STAR_VIEW_DISTANCE = 288;

    // =========================================================================
    // MONUMENTAL INTERSTELLAR & PLANETARY LOGISTICS TOWER DIMENSIONS
    // Coordinates relative to tower horizontal center (0, unit.y, depth)
    // =========================================================================
    static final float INTERSTELLAR_BASE_TOP_Y = 22.0f;
    static final float INTERSTELLAR_COLLAR_CLEAR_Y = 26.0f;
    static final float INTERSTELLAR_COLLAR_MAX_R = 4.4f;
    static final float INTERSTELLAR_GALLERY_MIN_Y = 29.0f;
    static final float INTERSTELLAR_GALLERY_MAX_Y = 33.0f;
    static final float INTERSTELLAR_GALLERY_R = 5.4f;
    static final float INTERSTELLAR_RING_LOW_Y = 43.0f;
    static final float INTERSTELLAR_RING_LOW_R = 10.5f;
    static final float INTERSTELLAR_RING_HIGH_Y = 53.0f;
    static final float INTERSTELLAR_RING_HIGH_R = 7.4f;
    static final float INTERSTELLAR_TOP_Y = 68.0f;
    static final float INTERSTELLAR_BEAM_START_Y = 64.0f;
    static final float INTERSTELLAR_BEAM_TOP_Y = 148.0f;

    // Flight-deck corner beacons positioned strictly outside |x|=6..16, |z-7|<=5 landing zones
    static final float INTERSTELLAR_BEACON_X = 16.75f;
    static final float INTERSTELLAR_BEACON_Z = 5.75f;
    static final float INTERSTELLAR_BEACON_HALF_W = 0.20f;
    static final float INTERSTELLAR_BEACON_MIN_Y = 13.5f;
    static final float INTERSTELLAR_BEACON_MAX_Y = 18.0f;

    // Interstellar clear-air landing zone envelope (PortShapes: |x|=6..16, |z-7|<=5, y=14..20 -> block edges)
    static final float LANDING_PAD_MIN_X = 5.5f;
    static final float LANDING_PAD_MAX_X = 16.5f;
    static final float LANDING_PAD_MAX_Z = 5.5f;
    static final float LANDING_PAD_MIN_Y = 13.0f;
    static final float LANDING_PAD_MAX_Y = 21.0f;

    static final int PLANETARY_DEPTH = 4;
    static final int PLANETARY_GUIDE_Y = 11;
    static final float PLANETARY_BASE_TOP_Y = 12.0f;
    static final float PLANETARY_RING_Y = 21.0f;
    static final float PLANETARY_RING_R = 4.5f;
    static final float PLANETARY_TOP_Y = 30.0f;
    static final float PLANETARY_BEAM_START_Y = 28.0f;
    static final float PLANETARY_BEAM_TOP_Y = 56.0f;

    static final int PORT_NEAR_RANGE = 80;
    static final int PORT_MEDIUM_RANGE = 160;
    static final int PORT_VIEW_DISTANCE = 240;

    // 6 Giant solar prominence loop specs: {lonDeg, latDeg, rollDeg, spanRad, archH}
    private static final float[][] GIANT_PROMINENCES = {
        {  12f,  24f,  16f, 1.12f, 3.45f },
        {  74f, -18f, -22f, 1.04f, 2.95f },
        { 138f,  16f,  28f, 1.18f, 3.75f },
        { 196f, -26f, -14f, 0.98f, 2.75f },
        { 258f,  20f,  24f, 1.10f, 3.30f },
        { 320f, -15f, -26f, 1.06f, 3.10f }
    };

    /** Lazy holder so offline tests querying static constants/math never trigger client Circle or GL init. */
    private static final class Rings {
        static final Circle C12 = new Circle(12);
        static final Circle C16 = new Circle(16);
        static final Circle C24 = new Circle(24);
        static final Circle C32 = new Circle(32);
        static final Circle C48 = new Circle(48);
    }

    // =========================================================================
    // PURE-JAVA LOD & ARCHITECTURAL CLEARANCE HELPERS (OFFLINE TESTABLE)
    // =========================================================================

    /** Monumental Artificial Star LOD schedule (96 / 192 / 288 blocks). */
    static CoreDetail starLod(double distSq) {
        if (distSq < (double) STAR_NEAR_RANGE * STAR_NEAR_RANGE) return CoreDetail.NEAR;
        if (distSq < (double) STAR_MEDIUM_RANGE * STAR_MEDIUM_RANGE) return CoreDetail.MEDIUM;
        return distSq < (double) STAR_VIEW_DISTANCE * STAR_VIEW_DISTANCE ? CoreDetail.DISTANT : CoreDetail.HIDDEN;
    }

    /** Monumental Logistics Tower LOD schedule (80 / 160 / 240 blocks). */
    static CoreDetail portLod(double distSq) {
        if (distSq < (double) PORT_NEAR_RANGE * PORT_NEAR_RANGE) return CoreDetail.NEAR;
        if (distSq < (double) PORT_MEDIUM_RANGE * PORT_MEDIUM_RANGE) return CoreDetail.MEDIUM;
        return distSq < (double) PORT_VIEW_DISTANCE * PORT_VIEW_DISTANCE ? CoreDetail.DISTANT : CoreDetail.HIDDEN;
    }

    /**
     * Smooth C1-continuous sweeping profile of the 4 giant diagonal containment arch pylons:
     *  - y = 0  -> r = 7.5  (base plinth shoes clear of the 9x9x9 physical core)
     *  - y = 14 -> r ~ 15.5 (locks directly onto Lower Structural Tie Ring)
     *  - y = 38 -> r = 22.5 (equatorial magnetic belly framing the r=20.6 outer collector ring)
     *  - y = 60 -> r = 12.5 (locks directly onto Upper Orbital Containment Ring)
     *  - y = 72 -> r = 1.2  (Polar Plasma Stabilizer Spire crown)
     */
    static float archRadius(float y) {
        if (y <= 0.0f) return STAR_BASE_PLINTH_R;
        if (y <= STAR_CORE_Y) {
            double u = y / STAR_CORE_Y;
            return (float) (STAR_ARCH_EQUATOR_R
                - (STAR_ARCH_EQUATOR_R - STAR_BASE_PLINTH_R) * Math.pow(1.0 - u, 1.68));
        }
        if (y <= STAR_UPPER_RING_Y) {
            double v = (y - STAR_CORE_Y) / (STAR_UPPER_RING_Y - STAR_CORE_Y);
            return (float) (STAR_ARCH_EQUATOR_R
                - (STAR_ARCH_EQUATOR_R - STAR_UPPER_RING_R) * Math.pow(v, 1.75));
        }
        if (y <= 66.0f) {
            float f = (y - STAR_UPPER_RING_Y) / 6.0f;
            return STAR_UPPER_RING_R + (4.8f - STAR_UPPER_RING_R) * f;
        }
        float f = Math.min(1.0f, (y - 66.0f) / (STAR_CROWN_TOP_Y - 66.0f));
        return 4.8f + (1.2f - 4.8f) * f;
    }

    /** Outer tip radius of the 4 angled thermal radiator wing arrays (y = 20 .. 52). */
    static float radiatorTipRadius(float y) {
        if (y < STAR_RADIATOR_MIN_Y || y > STAR_RADIATOR_MAX_Y) return archRadius(y);
        float norm = (y - STAR_CORE_Y) / 18.0f;
        float bulge = Math.max(0.0f, 1.0f - norm * norm * 0.62f);
        return 25.0f + (STAR_RADIATOR_OUTER_R - 25.0f) * bulge;
    }

    /** Maximum central superstructure horizontal radius of Interstellar Tower at height y. */
    static float interstellarCentralRadius(float y) {
        if (y < INTERSTELLAR_BASE_TOP_Y || y > INTERSTELLAR_TOP_Y) return 0.0f;
        if (y < INTERSTELLAR_COLLAR_CLEAR_Y) {
            float f = (y - INTERSTELLAR_BASE_TOP_Y) / (INTERSTELLAR_COLLAR_CLEAR_Y - INTERSTELLAR_BASE_TOP_Y);
            return 2.6f + (INTERSTELLAR_COLLAR_MAX_R - 2.6f) * f;
        }
        if (y < 36.0f) return 6.4f;
        if (y >= 40.0f && y <= 46.0f) return INTERSTELLAR_RING_LOW_R + 1.4f;
        if (y >= 50.5f && y <= 55.5f) return INTERSTELLAR_RING_HIGH_R + 1.2f;
        return 3.0f;
    }

    /**
     * Verifies that an axis-aligned element centered at (x, y, zFromCenter) with horizontal half-width
     * halfW and vertical half-height halfH never encroaches on the Interstellar Tower's twin freighter
     * clear-air landing zones (|x| in [6..16], |z-7| <= 5, y in [14..20]).
     */
    static boolean clearsInterstellarLandingPads(float x, float y, float zFromCenter, float halfW, float halfH) {
        if (y + halfH <= LANDING_PAD_MIN_Y || y - halfH >= LANDING_PAD_MAX_Y) return true;
        float ax = Math.abs(x);
        float az = Math.abs(zFromCenter);
        boolean overlapX = (ax + halfW) > LANDING_PAD_MIN_X && (ax - halfW) < LANDING_PAD_MAX_X;
        boolean overlapZ = (az - halfW) < LANDING_PAD_MAX_Z;
        return !(overlapX && overlapZ);
    }

    // =========================================================================
    // PART 1: MONUMENTAL ARTIFICIAL STAR CONFINEMENT MATRIX (y = 0 .. 72)
    // =========================================================================

    /**
     * Renders the world-tiled block-atlas solid architecture of the 72x48 Artificial Star Matrix:
     * base siphon collar, 4 diagonal sweeping containment arches, 4 cantilevered radiator wing arrays,
     * lower & upper structural tie rings, polar stabilizer spire, and 3 collector ring rails + 8 pods.
     * Rendered whenever star.formed is true (even idle).
     */
    static void renderArtificialStarSolid(PoseStack pose, MultiBufferSource buffers,
                                        CoreDetail lod, float t, boolean active) {
        var sp = new Sprites();
        VertexConsumer v = solidBuffer(buffers);
        int light = WORLD_LIGHT;
        int emit = active ? FULL_BRIGHT : WORLD_LIGHT;
        float tile = lod == CoreDetail.NEAR ? 2.4f : (lod == CoreDetail.MEDIUM ? 4.0f : 7.0f);
        Circle ringC = lod == CoreDetail.DISTANT ? Rings.C12 : Rings.C16;

        renderStarBaseCollar(pose, v, sp, lod, light, emit, tile, ringC);
        renderStarTieRings(pose, v, sp, lod, light, emit, tile, ringC);
        renderStarArchesAndRadiators(pose, v, sp, lod, light, emit, tile);
        renderStarPolarSpire(pose, v, sp, lod, light, emit, tile, ringC);
        renderStarCollectorRailsSolid(pose, v, sp, lod, t, light, emit, tile, ringC);
    }

    /**
     * Renders all additive stellar & magnetic energy FX for the elevated monumental star (y = 38)
     * and the vertical Plasma Power Siphon Column (y = 7.5 .. 31.4).
     * Expects pose translated to (chamber.x + 0.5, unit.y, chamber.z + 0.5) in world-aligned orientation.
     */
    static void renderArtificialStarGlow(PoseStack pose, MultiBufferSource buffers,
                                       CoreDetail lod, float t, boolean active, float wave, float pulse) {
        VertexConsumer vc = buffers.getBuffer(LIGHT);
        Circle c = lod == CoreDetail.NEAR ? Rings.C48 : (lod == CoreDetail.MEDIUM ? Rings.C24 : Rings.C12);

        // 1) Vertical Plasma Power Siphon Column (y = 3.5 .. 31.4)
        renderStarSiphonGlow(pose, vc, c, lod, t, active, wave);

        if (!active) {
            // Subtle dormant containment trace on elevated rings so idle star reads clearly in twilight
            pose.pushPose();
            try {
                pose.translate(0.0, STAR_CORE_Y, 0.0);
                pose.mulPose(Axis.XP.rotationDegrees(7f));
                var m = pose.last().pose();
                strip(vc, m, c, STAR_COLLECTOR_RADII[2] - 0.14f, STAR_COLLECTOR_RADII[2] + 0.14f,
                    0f, 0f, CYAN, 44, DEEP_BLUE, 44);
            } finally { pose.popPose(); }
            return;
        }

        // 2) Elevated Colossal Star: Camera-facing multi-layer Solar Corona + 12 specular starlight fins
        pose.pushPose();
        try {
            pose.translate(0.0, STAR_CORE_Y, 0.0);
            pose.mulPose(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
            pose.mulPose(Axis.ZP.rotationDegrees(t * 0.25f));
            renderGiantCorona(vc, pose.last().pose(), lod, wave, t);
        } finally { pose.popPose(); }

        // 3) 6 Giant Animated Solar Prominence Plasma Loops erupting off the spinning photosphere
        pose.pushPose();
        try {
            pose.translate(0.0, STAR_CORE_Y, 0.0);
            pose.mulPose(Axis.ZP.rotationDegrees(18f));
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.95f));
            renderGiantProminences(pose, vc, lod, (STAR_PHOTOSPHERE_R - 0.25f) * pulse, t);
        } finally { pose.popPose(); }

        // 4) 3 Gigantic Counter-Rotating Luminous Collector Rings + 8 Pod Nozzles & Inward Cyan Lances
        renderStarCollectorRingsGlow(pose, vc, c, lod, t, wave);

        // 5) Inward Plasma Confinement Lances from the 4 giant arches + Polar Stabilization Flux + Beacons
        renderStarArchLancesAndBeacons(pose, vc, c, lod, t, wave);
    }

    /** Armored Plasma Siphon Collector Collar atop the physical 9x9x9 reactor crown (y = 7.5 .. 11.8). */
    private static void renderStarBaseCollar(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                             int light, int emit, float tile, Circle ringC) {
        // Seated cleanly around the physical y=7..8 guidance crown (r = 1.9 .. 3.4)
        texRing(v, pose, ringC, 2.65f, 8.35f, 0.72f, 0.65f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 2.45f, 9.35f, 0.62f, 0.45f, sp.cap, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 2.85f, 9.45f, 0.22f, 0.24f, sp.ceramic, TINT_ORANGE, light, tile);
        texRing(v, pose, ringC, 2.15f, 10.65f, 0.42f, 0.62f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 1.85f, 10.65f, 0.16f, 0.46f, sp.guide, TINT_WHITE, emit, 1.8f);

        // 4 diagonal structural anchor struts locking the physical crown collar smoothly toward the 4 base plinths
        for (int k = 0; k < 4; k++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(45f + k * 90f));
                orientedBeam(v, pose, 2.7f, 9.2f, 0f, 9.2f, 6.4f, 0f, 0.36f, 0.36f, sp.rib, TINT_TITAN, light, tile);
                texBox(v, pose, 2.55f, 10.95f, 0f, 0.46f, 0.85f, 0.56f, sp.cap, TINT_WHITE, light, 1.8f);
                texBox(v, pose, 2.85f, 11.45f, 0f, 0.32f, 0.26f, 0.48f, sp.ceramic, TINT_ORANGE, light, 1.5f);
            } finally { pose.popPose(); }
        }
    }

    /** Crisp 16-sided Lower (y=14, r=15.5) & Upper (y=60, r=12.5) Horizontal Structural Tie Rings. */
    private static void renderStarTieRings(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                           int light, int emit, float tile, Circle ringC) {
        // Lower Structural Tie Ring (y = 14.0, r = 15.5)
        texRing(v, pose, ringC, STAR_LOWER_RING_R, STAR_LOWER_RING_Y - 0.55f, 1.25f, 0.65f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, STAR_LOWER_RING_R + 0.10f, STAR_LOWER_RING_Y + 0.55f, 1.18f, 0.55f, sp.cap, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, STAR_LOWER_RING_R + 1.32f, STAR_LOWER_RING_Y + 0.05f, 0.24f, 0.34f, sp.ceramic, TINT_ORANGE, light, tile);
        texRing(v, pose, ringC, STAR_LOWER_RING_R - 1.18f, STAR_LOWER_RING_Y + 0.05f, 0.18f, 0.32f, sp.guide, TINT_WHITE, emit, 2.2f);

        // 4 Cardinal armored sensor & observation blisters suspended on the Lower Tie Ring (framing cardinal approaches!)
        if (lod != CoreDetail.DISTANT) {
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                    texBox(v, pose, STAR_LOWER_RING_R, STAR_LOWER_RING_Y + 0.15f, 0f, 1.65f, 1.38f, 2.25f, sp.cap, TINT_WHITE, light, tile);
                    texBox(v, pose, STAR_LOWER_RING_R + 1.68f, STAR_LOWER_RING_Y + 0.20f, 0f, 0.10f, 0.72f, 1.45f, sp.glass, TINT_GLASS, emit, 1.8f);
                    texBox(v, pose, STAR_LOWER_RING_R, STAR_LOWER_RING_Y + 1.65f, 0f, 1.35f, 0.26f, 1.85f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                    texBox(v, pose, STAR_LOWER_RING_R, STAR_LOWER_RING_Y - 1.35f, 0f, 1.25f, 0.35f, 1.65f, sp.louver, TINT_WHITE, light, 1.8f);
                } finally { pose.popPose(); }
            }
        }

        // Upper Orbital Containment Ring (y = 60.0, r = 12.5)
        texRing(v, pose, ringC, STAR_UPPER_RING_R, STAR_UPPER_RING_Y - 0.85f, 1.55f, 0.85f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, STAR_UPPER_RING_R + 0.15f, STAR_UPPER_RING_Y + 0.75f, 1.62f, 0.78f, sp.cap, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, STAR_UPPER_RING_R + 1.75f, STAR_UPPER_RING_Y + 0.05f, 0.28f, 0.42f, sp.ceramic, TINT_ORANGE, light, tile);
        texRing(v, pose, ringC, STAR_UPPER_RING_R - 1.52f, STAR_UPPER_RING_Y - 0.05f, 0.20f, 0.48f, sp.guide, TINT_WHITE, emit, 2.2f);
        if (lod != CoreDetail.DISTANT) {
            // 8 Radial capacitor & exhaust housings ringing the Upper Orbital Containment Ring
            for (int k = 0; k < 8; k++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(k * 45f));
                    texBox(v, pose, STAR_UPPER_RING_R + 0.1f, STAR_UPPER_RING_Y + 0.1f, 0f, 1.95f, 1.72f, 1.15f, sp.tread, TINT_WHITE, light, tile);
                    texBox(v, pose, STAR_UPPER_RING_R + 0.35f, STAR_UPPER_RING_Y + 0.35f, 0f, 1.75f, 1.25f, 0.92f, sp.cap, TINT_WHITE, light, tile);
                    texBox(v, pose, STAR_UPPER_RING_R + 2.08f, STAR_UPPER_RING_Y + 0.15f, 0f, 0.12f, 0.85f, 0.72f, sp.louver, TINT_WHITE, light, 1.5f);
                    texBox(v, pose, STAR_UPPER_RING_R + 0.25f, STAR_UPPER_RING_Y + 1.92f, 0f, 1.55f, 0.32f, 0.88f, sp.ceramic, TINT_ORANGE, light, 1.8f);
                } finally { pose.popPose(); }
            }
        }
    }

    /** 4 Colossal Sweeping Diagonal Containment Arch Pylons (y = -1..60) + 4 Angled Radiator Wing Arrays. */
    private static void renderStarArchesAndRadiators(PoseStack pose, VertexConsumer v, Sprites sp,
                                                     CoreDetail lod, int light, int emit, float tile) {
        int segs = lod == CoreDetail.DISTANT ? 7 : 13;
        float yStart = 7.5f, yEnd = STAR_UPPER_RING_Y;
        float dy = (yEnd - yStart) / segs;

        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            try {
                // Positioned along the 4 diagonal axes (45, 135, 225, 315 deg) keeping cardinal lanes wide open!
                pose.mulPose(Axis.YP.rotationDegrees(45f + arm * 90f));

                // 1) Heavy Stepped Base Plinth Shoe (y = -1 .. 8, r = 7.5)
                texBox(v, pose, STAR_BASE_PLINTH_R + 0.6f, -0.35f, 0f, 2.55f, 0.65f, 2.45f, sp.tread, TINT_WHITE, light, tile);
                texBox(v, pose, STAR_BASE_PLINTH_R + 0.8f, 2.15f, 0f, 2.15f, 1.95f, 1.98f, sp.tread, TINT_WHITE, light, tile);
                texBox(v, pose, STAR_BASE_PLINTH_R + 1.15f, 2.35f, 0f, 1.85f, 1.65f, 1.72f, sp.cap, TINT_WHITE, light, tile);
                texBox(v, pose, STAR_BASE_PLINTH_R + 0.95f, 4.35f, 0f, 2.28f, 0.36f, 2.08f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                // Upper stepped haunch rising from y=4.5 to y=8.2 as the arch begins its outward sweep
                texBox(v, pose, 10.25f, 6.35f, 0f, 2.05f, 1.85f, 1.68f, sp.cap, TINT_WHITE, light, tile);
                texBox(v, pose, 10.45f, 8.25f, 0f, 2.18f, 0.36f, 1.78f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                if (lod != CoreDetail.DISTANT) {
                    // Recessed Dyson status plate & side louver cooling grilles on each plinth shoe
                    texBox(v, pose, STAR_BASE_PLINTH_R + 3.04f, 2.35f, 0f, 0.08f, 0.95f, 0.95f, sp.panelDyson, TINT_WHITE, emit, 1.9f);
                    texBox(v, pose, STAR_BASE_PLINTH_R + 0.8f, 2.35f, 2.02f, 1.25f, 1.15f, 0.10f, sp.louver, TINT_WHITE, light, 1.6f);
                    texBox(v, pose, STAR_BASE_PLINTH_R + 0.8f, 2.35f, -2.02f, 1.25f, 1.15f, 0.10f, sp.louver, TINT_WHITE, light, 1.6f);
                }

                // 2) Sweeping Double-Chord Ceramic-Titanium Containment Arch Spine (y = 7.5 .. 60.0)
                for (int i = 0; i < segs; i++) {
                    float y0 = yStart + i * dy;
                    float y1 = y0 + dy;
                    float r0 = archRadius(y0);
                    float r1 = archRadius(y1);

                    // Outer heavy White ceramic armor spine (r + 0.72): radial half-depth 0.88, tangential half-width 1.18
                    orientedBeam(v, pose, r0 + 0.72f, y0, 0f, r1 + 0.72f, y1, 0f,
                        0.88f, 1.18f, sp.cap, TINT_WHITE, light, tile);
                    // Inner dark-titanium structural magnetic rail spine (r - 0.38)
                    orientedBeam(v, pose, r0 - 0.38f, y0, 0f, r1 - 0.38f, y1, 0f,
                        0.56f, 0.82f, sp.tread, TINT_WHITE, light, tile);
                    // Emissive cyan inner magnetic guide strip facing the star
                    orientedBeam(v, pose, r0 - 0.92f, y0, 0f, r1 - 0.92f, y1, 0f,
                        0.12f, 0.32f, sp.guide, TINT_WHITE, emit, 2.4f);

                    if (lod != CoreDetail.DISTANT) {
                        // Flanking dark-titanium rib chords & slatted louver side vents
                        for (int s = -1; s <= 1; s += 2) {
                            orientedBeam(v, pose, r0 + 0.12f, y0, s * 1.18f, r1 + 0.12f, y1, s * 1.18f,
                                0.28f, 0.28f, sp.rib, TINT_TITAN, light, tile);
                        }
                        if (lod == CoreDetail.NEAR && i % 2 == 0) {
                            float ym = (y0 + y1) * 0.5f, rm = (r0 + r1) * 0.5f;
                            texBox(v, pose, rm + 0.20f, ym, 1.24f, 0.78f, dy * 0.36f, 0.12f, sp.louver, TINT_WHITE, light, 1.6f);
                            texBox(v, pose, rm + 0.20f, ym, -1.24f, 0.78f, dy * 0.36f, 0.12f, sp.louver, TINT_WHITE, light, 1.6f);
                        }
                    }
                }

                // 3) Safety-Orange Structural Clamp Collars every 8 blocks along the sweeping arch
                for (float cy = 16f; cy <= 56f; cy += 8f) {
                    float cr = archRadius(cy);
                    texBox(v, pose, cr + 0.28f, cy, 0f, 1.62f, 0.42f, 1.48f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                    if (lod == CoreDetail.NEAR) {
                        texBox(v, pose, cr + 1.68f, cy, 0f, 0.32f, 0.62f, 1.05f, sp.tread, TINT_WHITE, light, 1.6f);
                    }
                }

                // 4) Monumental Equatorial Magnetic Containment Node Housing (y = 38.0, r = 22.5)
                texBox(v, pose, STAR_ARCH_EQUATOR_R + 0.35f, STAR_CORE_Y, 0f, 1.95f, 3.25f, 2.05f, sp.tread, TINT_WHITE, light, tile);
                texBox(v, pose, STAR_ARCH_EQUATOR_R + 0.75f, STAR_CORE_Y, 0f, 1.68f, 2.55f, 1.82f, sp.cap, TINT_WHITE, light, tile);
                texBox(v, pose, STAR_ARCH_EQUATOR_R + 0.65f, STAR_CORE_Y, 0f, 1.92f, 0.72f, 2.18f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                // Inward magnetic containment lance barrel (inner face at r = 21.15, clear of r=20.6 ring!)
                texBox(v, pose, STAR_ARCH_EQUATOR_R - 1.05f, STAR_CORE_Y, 0f, 0.55f, 1.15f, 1.15f, sp.rib, TINT_DARK, light, 1.8f);
                texBox(v, pose, STAR_ARCH_EQUATOR_R - 1.55f, STAR_CORE_Y, 0f, 0.14f, 0.78f, 0.78f, sp.guide, TINT_WHITE, emit, 1.6f);

                // 5) Angled Safety-Orange Thermal Radiator Wing Array cantilevered outward (r = 22.5..29.5, y = 20..52)
                renderArchRadiatorWing(pose, v, sp, lod, light, emit, tile);
            } finally { pose.popPose(); }
        }
    }

    /** Cantilevered twin V-angled slatted dark-titanium & glowing safety-orange thermal radiator wing array. */
    private static void renderArchRadiatorWing(PoseStack pose, VertexConsumer v, Sprites sp,
                                               CoreDetail lod, int light, int emit, float tile) {
        // 3 heavy central cantilevered support booms connecting the sweeping arch spine to the wingtip manifold
        float[] boomYs = { 23.0f, STAR_CORE_Y, 49.0f };
        for (float by : boomYs) {
            float rIn = archRadius(by) + 0.9f;
            float rOut = radiatorTipRadius(by);
            orientedBeam(v, pose, rIn, by, 0f, rOut, by, 0f, 0.42f, 0.48f, sp.rib, TINT_TITAN, light, tile);
            texBox(v, pose, rOut + 0.15f, by, 0f, 0.42f, 0.65f, 0.88f, sp.ceramic, TINT_ORANGE, light, 1.8f);
        }

        // Twin V-dihedral angled radiator leaves (+-14 deg in NEAR/MEDIUM; unified swept wing in DISTANT)
        float[] angles = lod == CoreDetail.DISTANT ? new float[]{ 0f } : new float[]{ -14f, 14f };
        float rBot = radiatorTipRadius(STAR_RADIATOR_MIN_Y);
        float rMid = radiatorTipRadius(STAR_CORE_Y);
        float rTop = radiatorTipRadius(STAR_RADIATOR_MAX_Y);
        int panels = lod == CoreDetail.DISTANT ? 3 : 6;
        float step = (STAR_RADIATOR_MAX_Y - STAR_RADIATOR_MIN_Y) / panels;

        for (float ang : angles) {
            pose.pushPose();
            try {
                if (ang != 0f) {
                    pose.translate(21.0, 0.0, 0.0);
                    pose.mulPose(Axis.YP.rotationDegrees(ang));
                    pose.translate(-21.0, 0.0, 0.0);
                }
                // Swept ceramic outer leading-edge wing fence (y=20 -> y=38 -> y=52)
                orientedBeam(v, pose, rBot, STAR_RADIATOR_MIN_Y, 0f, rMid, STAR_CORE_Y, 0f,
                    0.46f, 0.38f, sp.cap, TINT_WHITE, light, tile);
                orientedBeam(v, pose, rMid, STAR_CORE_Y, 0f, rTop, STAR_RADIATOR_MAX_Y, 0f,
                    0.46f, 0.38f, sp.cap, TINT_WHITE, light, tile);
                // Upper & lower angled perimeter wing ribs locking tips back into the arch
                orientedBeam(v, pose, archRadius(STAR_RADIATOR_MIN_Y) + 1.0f, STAR_RADIATOR_MIN_Y, 0f,
                    rBot, STAR_RADIATOR_MIN_Y, 0f, 0.38f, 0.34f, sp.cap, TINT_WHITE, light, tile);
                orientedBeam(v, pose, archRadius(STAR_RADIATOR_MAX_Y) + 1.0f, STAR_RADIATOR_MAX_Y, 0f,
                    rTop, STAR_RADIATOR_MAX_Y, 0f, 0.38f, 0.34f, sp.cap, TINT_WHITE, light, tile);

                // Paired slatted dark-titanium louver radiator banks + glowing safety-orange heat-pipe manifolds!
                for (int i = 0; i < panels; i++) {
                    float py = STAR_RADIATOR_MIN_Y + (i + 0.5f) * step;
                    float rIn = archRadius(py) + 1.55f;
                    float rOut = radiatorTipRadius(py) - 0.50f;
                    float rMidP = (rIn + rOut) * 0.5f;
                    float halfRad = Math.max(0.8f, (rOut - rIn) * 0.5f);

                    texBox(v, pose, rMidP, py, 0f, halfRad, step * 0.38f, 0.18f, sp.louver, TINT_DARK, light, tile);
                    for (int s = -1; s <= 1; s += 2) {
                        texBox(v, pose, rMidP, py, s * 0.25f, halfRad * 0.94f, 0.20f, 0.11f,
                            sp.ceramic, TINT_ORANGE, emit, 2.0f);
                    }
                }
            } finally { pose.popPose(); }
        }
    }

    /** Polar Plasma Stabilizer Crown & Spire (y = 60 .. 72). */
    private static void renderStarPolarSpire(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                             int light, int emit, float tile, Circle ringC) {
        // 4 Sweeping upper crown ribs converging from Upper Containment Ring (y=60, r=12.5) to Polar Collar (y=66, r=4.8)
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(45f + arm * 90f));
                orientedBeam(v, pose, STAR_UPPER_RING_R, STAR_UPPER_RING_Y + 0.6f, 0f,
                    4.8f, 66.2f, 0f, 0.72f, 0.95f, sp.cap, TINT_WHITE, light, tile);
                orientedBeam(v, pose, STAR_UPPER_RING_R - 0.6f, STAR_UPPER_RING_Y - 0.4f, 0f,
                    4.5f, 65.2f, 0f, 0.48f, 0.62f, sp.rib, TINT_TITAN, light, tile);
                // Vertical stabilization fin cresting each crown rib
                texBox(v, pose, 6.2f, 65.8f, 0f, 1.35f, 1.25f, 0.38f, sp.ceramic, TINT_ORANGE, light, 1.8f);
            } finally { pose.popPose(); }
        }

        // Polar Stabilizer Collar Ring (y = 66.0, r = 4.8)
        texRing(v, pose, ringC, 4.8f, 65.6f, 0.85f, 0.68f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 4.95f, 66.5f, 0.78f, 0.48f, sp.cap, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 5.65f, 66.1f, 0.24f, 0.32f, sp.ceramic, TINT_ORANGE, light, 2.0f);

        // Central Polar Plasma Stabilizer Spire (y = 59.5 .. 72.0)
        // Lower downward-facing magnetic plasma nozzle (y = 59.5 .. 65.0)
        texFrustumY(v, pose, 0f, 62.25f, 0f, 1.45f, 1.45f, 2.65f, 2.65f, 2.75f, sp.tread, TINT_WHITE, light, tile);
        texBox(v, pose, 0f, 65.4f, 0f, 2.85f, 0.75f, 2.85f, sp.cap, TINT_WHITE, light, tile);
        texBox(v, pose, 0f, 66.3f, 0f, 2.95f, 0.32f, 2.95f, sp.ceramic, TINT_ORANGE, light, 1.8f);
        // Upper tapered ceramic-titanium crown needle rising cleanly to y = 72.0!
        texFrustumY(v, pose, 0f, 69.1f, 0f, 2.15f, 2.15f, 0.55f, 0.55f, 2.90f, sp.cap, TINT_WHITE, light, tile);
        texBox(v, pose, 0f, 68.5f, 0f, 1.85f, 0.28f, 1.85f, sp.ceramic, TINT_ORANGE, light, 1.6f);
        texBox(v, pose, 0f, 70.6f, 0f, 1.18f, 0.24f, 1.18f, sp.ceramic, TINT_ORANGE, light, 1.6f);
        texBox(v, pose, 0f, 71.75f, 0f, 0.42f, 0.25f, 0.42f, sp.guide, TINT_WHITE, emit, 1.0f);
    }

    /** 3 Gigantic Counter-Rotating Magnetic Collector Ring carrier rails (r=13.8, 17.2, 20.6) + 8 Emitter Pods. */
    private static void renderStarCollectorRailsSolid(PoseStack pose, VertexConsumer v, Sprites sp,
                                                      CoreDetail lod, float t, int light, int emit,
                                                      float tile, Circle ringC) {
        pose.pushPose();
        try {
            pose.translate(0.0, STAR_CORE_Y, 0.0);

            // Ring 1 (r = 13.8): Inner solar-flux collector rail
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(t * 0.55f));
                pose.mulPose(Axis.ZP.rotationDegrees(24f));
                texRing(v, pose, ringC, STAR_COLLECTOR_RADII[0], 0f, 0.36f, 0.32f, sp.tread, TINT_WHITE, light, tile);
                if (lod != CoreDetail.DISTANT) {
                    for (int k = 0; k < 6; k++) {
                        pose.pushPose();
                        try {
                            pose.mulPose(Axis.YP.rotationDegrees(k * 60f));
                            texBox(v, pose, STAR_COLLECTOR_RADII[0] + 0.12f, 0f, 0f, 0.52f, 0.52f, 0.72f, sp.cap, TINT_WHITE, light, 1.8f);
                            texBox(v, pose, STAR_COLLECTOR_RADII[0] + 0.22f, 0f, 0f, 0.56f, 0.22f, 0.55f, sp.ceramic, TINT_ORANGE, light, 1.6f);
                        } finally { pose.popPose(); }
                    }
                }
            } finally { pose.popPose(); }

            // Ring 2 (r = 17.2): Mid counter-rotating magnetic stabilization rail
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(-t * 0.42f + 35f));
                pose.mulPose(Axis.XP.rotationDegrees(-28f));
                texRing(v, pose, ringC, STAR_COLLECTOR_RADII[1], 0f, 0.44f, 0.38f, sp.rib, TINT_TITAN, light, tile);
                if (lod != CoreDetail.DISTANT) {
                    for (int k = 0; k < 8; k++) {
                        pose.pushPose();
                        try {
                            pose.mulPose(Axis.YP.rotationDegrees(k * 45f));
                            texBox(v, pose, STAR_COLLECTOR_RADII[1] + 0.15f, 0f, 0f, 0.62f, 0.58f, 0.85f, sp.cap, TINT_WHITE, light, 1.8f);
                            texBox(v, pose, STAR_COLLECTOR_RADII[1] + 0.25f, 0f, 0f, 0.66f, 0.26f, 0.62f, sp.ceramic, TINT_ORANGE, light, 1.6f);
                        } finally { pose.popPose(); }
                    }
                }
            } finally { pose.popPose(); }

            // Ring 3 (r = 20.6): Outer Heavy Collector Ring + 8 Sculpted White-Orange Field-Emitter Pods!
            // Tilted gently (7 deg) with inward-offset pods (outer face r <= 21.05 < arch inner face r = 21.2+)!
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(t * 0.30f));
                pose.mulPose(Axis.XP.rotationDegrees(7f));
                texRing(v, pose, ringC, STAR_COLLECTOR_RADII[2], 0f, 0.42f, 0.44f, sp.tread, TINT_WHITE, light, tile);
                texRing(v, pose, ringC, STAR_COLLECTOR_RADII[2] + 0.26f, 0f, 0.16f, 0.28f, sp.cap, TINT_WHITE, light, tile);

                int podStep = lod == CoreDetail.DISTANT ? 2 : 1;
                for (int k = 0; k < 8; k += podStep) {
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-k * 45f));
                        pose.translate(STAR_COLLECTOR_RADII[2] - 0.18f, 0f, 0f);
                        // Dark-titanium coil cradle
                        texBox(v, pose, 0.0f, 0f, 0f, 0.52f, 0.72f, 1.05f, sp.tread, TINT_WHITE, light, 1.8f);
                        // Sculpted ceramic-white outer cowl armor (outer edge at r = 20.42 + 0.58 = 21.00!)
                        texBox(v, pose, 0.18f, 0f, 0f, 0.40f, 0.82f, 0.92f, sp.cap, TINT_WHITE, light, 1.8f);
                        // Safety-orange magnetic field-coil collar
                        texBox(v, pose, 0.12f, 0f, 0f, 0.48f, 0.34f, 1.12f, sp.ceramic, TINT_ORANGE, light, 1.6f);
                        // Inward-directed dark-titanium containment emitter barrel
                        texBox(v, pose, -0.78f, 0f, 0f, 0.42f, 0.46f, 0.56f, sp.rib, TINT_DARK, light, 1.6f);
                        texBox(v, pose, -1.22f, 0f, 0f, 0.10f, 0.34f, 0.44f, sp.guide, TINT_WHITE, emit, 1.2f);
                        if (lod == CoreDetail.NEAR) {
                            // Flanking cooling louver fins
                            for (int s = -1; s <= 1; s += 2) {
                                texBox(v, pose, 0.12f, s * 0.88f, 0f, 0.32f, 0.14f, 0.76f, sp.louver, TINT_WHITE, light, 1.4f);
                            }
                        }
                    } finally { pose.popPose(); }
                }
            } finally { pose.popPose(); }
        } finally { pose.popPose(); }
    }

    // =========================================================================
    // PART 1 GLOW PASSES (SIPHON, CORONA, PROMINENCES, COLLECTOR RINGS, LANCES)
    // =========================================================================

    private static void renderStarSiphonGlow(PoseStack pose, VertexConsumer vc, Circle c,
                                             CoreDetail lod, float t, boolean active, float wave) {
        var m = pose.last().pose();
        if (!active) {
            // Subtle dormant plasma tether filament linking physical core to dormant star
            strip(vc, m, c, 0.28f, 0.28f, STAR_SIPHON_BOTTOM_Y, STAR_CORE_Y - STAR_DORMANT_R,
                AMBER, 34, DEEP_BLUE, 18);
            return;
        }
        float pulseW = 1.0f + 0.08f * wave;
        // Core siphon link inside the physical crown (y = 3.5 .. 8.0)
        strip(vc, m, c, 0.34f * pulseW, 0.52f * pulseW, 3.8f, STAR_SIPHON_BOTTOM_Y, SOLAR_WHITE, 185, GOLD, 165);

        // Main incandescent Golden-Cyan Plasma Power Siphon Column (y = 7.5 .. 31.4)
        strip(vc, m, c, 0.62f * pulseW, 0.96f * pulseW, STAR_SIPHON_BOTTOM_Y, STAR_SIPHON_TOP_Y,
            SOLAR_WHITE, 215, SOLAR_WHITE, 235);
        strip(vc, m, c, 1.15f * pulseW, 1.75f * pulseW, STAR_SIPHON_BOTTOM_Y, STAR_SIPHON_TOP_Y,
            GOLD, 138, ORANGE_BRIGHT, 162);
        strip(vc, m, c, 1.68f, 2.35f, STAR_SIPHON_BOTTOM_Y, STAR_SIPHON_TOP_Y,
            CYAN, 74, ICE, 96);

        // 5 Descending luminous plasma compression rings carrying stellar power down into the physical core!
        int rings = lod == CoreDetail.DISTANT ? 3 : 5;
        for (int i = 0; i < rings; i++) {
            float u = Mth.positiveModulo((t * 0.018f) + (float) i / rings, 1.0f);
            float ry = STAR_SIPHON_TOP_Y - u * (STAR_SIPHON_TOP_Y - STAR_SIPHON_BOTTOM_Y);
            float rad = 2.45f - u * 0.72f + 0.15f * Mth.sin(u * Mth.PI);
            float env = Mth.sin(u * Mth.PI);
            int a = (int) (195 * env);
            strip(vc, m, c, rad - 0.18f, rad + 0.18f, ry - 0.24f, ry + 0.24f, CYAN, a, ICE_WHITE, a);
            strip(vc, m, c, rad * 0.72f, rad * 0.92f, ry, ry, GOLD, (int) (175 * env), SOLAR_WHITE, (int) (195 * env));
        }
    }

    /** Camera-facing multi-layer Solar Corona + 12 animated specular starlight fins (r = 6.6 .. 12.5). */
    private static void renderGiantCorona(VertexConsumer vc, Matrix4f m, CoreDetail lod, float wave, float t) {
        Circle c = lod == CoreDetail.NEAR ? Rings.C48 : Rings.C24;
        for (int i = 0; i < c.count; i++) {
            float x0 = c.x[i], y0 = c.z[i], x1 = c.x[i + 1], y1 = c.z[i + 1];

            // Layer 1: Incandescent white-gold inner rim (r = 6.2 .. 8.3)
            float rRim = 8.15f + 0.35f * wave;
            vc.addVertex(m, 6.25f * x0, 6.25f * y0, 0f).setColor(255, 246, 214, 188);
            vc.addVertex(m, rRim * x0, rRim * y0, 0f).setColor(255, 182, 62, 0);
            vc.addVertex(m, rRim * x1, rRim * y1, 0f).setColor(255, 182, 62, 0);
            vc.addVertex(m, 6.25f * x1, 6.25f * y1, 0f).setColor(255, 246, 214, 188);

            // Layer 2: Billowing golden-orange solar atmosphere (r = 6.1 .. 10.6)
            float rMid = 10.1f + 0.52f * wave + (i % 4 == 0 ? 0.65f - 0.55f * wave : 0f);
            vc.addVertex(m, 6.10f * x0, 6.10f * y0, 0f).setColor(255, 184, 72, 152);
            vc.addVertex(m, rMid * x0, rMid * y0, 0f).setColor(255, 96, 20, 0);
            vc.addVertex(m, rMid * x1, rMid * y1, 0f).setColor(255, 96, 20, 0);
            vc.addVertex(m, 6.10f * x1, 6.10f * y1, 0f).setColor(255, 184, 72, 152);

            // Layer 3: Outer crimson-amber radiant halo (r = 6.6 .. 12.5)
            if (lod != CoreDetail.DISTANT) {
                float rOut = 12.2f + 0.35f * wave;
                vc.addVertex(m, 6.60f * x0, 6.60f * y0, 0f).setColor(255, 128, 32, 74);
                vc.addVertex(m, rOut * x0, rOut * y0, 0f).setColor(235, 58, 12, 0);
                vc.addVertex(m, rOut * x1, rOut * y1, 0f).setColor(235, 58, 12, 0);
                vc.addVertex(m, 6.60f * x1, 6.60f * y1, 0f).setColor(255, 128, 32, 74);
            }
        }

        // 12 Crisp animated specular starlight corona fins (r = 6.5 .. 12.5)
        int fins = lod == CoreDetail.DISTANT ? 6 : 12;
        for (int k = 0; k < fins; k++) {
            float angle = k * (Mth.TWO_PI / fins) + t * 0.004f;
            float cx = Mth.cos(angle), cy = Mth.sin(angle);
            float tx = -cy, ty = cx;
            float p = 0.5f + 0.5f * Mth.sin(t * 0.09f + k * 1.05f);
            float tip = (k % 2 == 0 ? 11.8f : 10.4f) + 0.72f * p;
            float baseW = k % 2 == 0 ? 0.58f : 0.36f;
            float bx = 6.45f * cx, by = 6.45f * cy;
            float px = tip * cx, py = tip * cy;
            int a = (int) ((k % 2 == 0 ? 185 : 138) * (0.72f + 0.28f * p));
            vc.addVertex(m, bx - tx * baseW, by - ty * baseW, 0f).setColor(255, 246, 212, a);
            vc.addVertex(m, bx + tx * baseW, by + ty * baseW, 0f).setColor(255, 246, 212, a);
            vc.addVertex(m, px + tx * 0.06f, py + ty * 0.06f, 0f).setColor(255, 162, 48, 0);
            vc.addVertex(m, px - tx * 0.06f, py - ty * 0.06f, 0f).setColor(255, 162, 48, 0);
        }
    }

    /** 6 Giant Animated Solar Prominence Plasma Loops arching 2.6..3.8 blocks off the giant photosphere. */
    private static void renderGiantProminences(PoseStack pose, VertexConsumer vc, CoreDetail lod, float baseR, float t) {
        int count = lod == CoreDetail.NEAR ? GIANT_PROMINENCES.length : (lod == CoreDetail.MEDIUM ? 4 : 2);
        int steps = lod == CoreDetail.NEAR ? 20 : 12;
        for (int i = 0; i < count; i++) {
            float[] cfg = GIANT_PROMINENCES[i];
            float breathe = 0.90f + 0.14f * Mth.sin(t * 0.06f + i * 1.45f);
            float archH = cfg[4] * breathe;
            float wavePhase = t * 0.11f + i * 1.85f;
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(cfg[0]));
                pose.mulPose(Axis.ZP.rotationDegrees(cfg[1]));
                pose.mulPose(Axis.XP.rotationDegrees(cfg[2]));
                var m = pose.last().pose();
                solarProminence(vc, m, baseR, archH, cfg[3], steps, 0.42f, wavePhase,
                    ORANGE_BRIGHT, 168, SOLAR_WHITE, 238);
                if (lod == CoreDetail.NEAR) {
                    float half = cfg[3] * 0.5f;
                    float fx = baseR * Mth.cos(half), fy = baseR * Mth.sin(half);
                    flatBox(vc, m, fx, fy, 0f, 0.42f, 0.42f, 0.42f, SOLAR_WHITE, 205);
                    flatBox(vc, m, fx, -fy, 0f, 0.42f, 0.42f, 0.42f, SOLAR_WHITE, 205);
                }
            } finally { pose.popPose(); }
        }
    }

    /** 3 Gigantic Counter-Rotating Luminous Magnetic Collector Rings + 8 Pod Nozzles & Inward Cyan Lances. */
    private static void renderStarCollectorRingsGlow(PoseStack pose, VertexConsumer vc, Circle c,
                                                     CoreDetail lod, float t, float wave) {
        pose.pushPose();
        try {
            pose.translate(0.0, STAR_CORE_Y, 0.0);

            // Ring 1 (r = 13.8): Golden-solar inner collector flux band
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(t * 0.55f));
                pose.mulPose(Axis.ZP.rotationDegrees(24f));
                var m = pose.last().pose();
                float r1 = STAR_COLLECTOR_RADII[0];
                strip(vc, m, c, r1 - 0.58f, r1 - 0.58f, -0.22f, 0.22f, GOLD, 172, SOLAR_WHITE, 195);
                strip(vc, m, c, r1 - 1.15f, r1 - 0.45f, 0f, 0f, ORANGE_BRIGHT, 0, GOLD, 138);
            } finally { pose.popPose(); }

            // Ring 2 (r = 17.2): Counter-rotating cyan plasma confinement band
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(-t * 0.42f + 35f));
                pose.mulPose(Axis.XP.rotationDegrees(-28f));
                var m = pose.last().pose();
                float r2 = STAR_COLLECTOR_RADII[1];
                strip(vc, m, c, r2 - 0.62f, r2 - 0.62f, -0.26f, 0.26f, CYAN, 168, ICE_WHITE, 188);
                strip(vc, m, c, r2 - 1.35f, r2 - 0.50f, 0f, 0f, DEEP_BLUE, 0, CYAN, 125);
            } finally { pose.popPose(); }

            // Ring 3 (r = 20.6): Outer Magnetic Collector Ring + 8 Emitter Pods firing cyan containment lances!
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(t * 0.30f));
                pose.mulPose(Axis.XP.rotationDegrees(7f));
                var m = pose.last().pose();
                float r3 = STAR_COLLECTOR_RADII[2];
                strip(vc, m, c, r3 - 0.56f, r3 - 0.56f, -0.32f, 0.32f, CYAN, 184, ICE_WHITE, 205);
                strip(vc, m, c, r3 - 1.55f, r3 - 0.48f, 0f, 0f, DEEP_BLUE, 0, CYAN, 122);

                int podStep = lod == CoreDetail.DISTANT ? 2 : 1;
                for (int k = 0; k < 8; k += podStep) {
                    float p = 0.78f + 0.22f * Mth.sin(t * 0.14f + k * Mth.HALF_PI * 0.5f);
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-k * 45f));
                        var pm = pose.last().pose();
                        // Glowing emitter nozzle crystal at r = 19.15
                        flatBox(vc, pm, r3 - 1.48f, 0f, 0f, 0.16f, 0.36f, 0.44f, ICE_WHITE, (int) (235 * p));
                        // Bright cyan magnetic containment lance firing inward toward the blazing star (r=19.1 -> r=10.2)
                        ribbon(vc, pm, r3 - 1.50f, 0f, 0f, 10.2f, 0f, 0f, 0f, 0.34f, 0f, CYAN, (int) (165 * p), 0);
                        ribbon(vc, pm, r3 - 1.50f, 0f, 0f, 10.2f, 0f, 0f, 0f, 0f, 0.38f, CYAN, (int) (165 * p), 0);
                        ribbon(vc, pm, r3 - 1.50f, 0f, 0f, 12.6f, 0f, 0f, 0f, 0.14f, 0f, ICE_WHITE, (int) (225 * p), 0);
                        if (lod == CoreDetail.NEAR) {
                            flatBox(vc, pm, r3 + 0.48f, 0f, 0f, 0.08f, 0.28f, 0.65f, GOLD, (int) (180 + 35 * wave));
                        }
                    } finally { pose.popPose(); }
                }
            } finally { pose.popPose(); }
        } finally { pose.popPose(); }
    }

    /** 4 Inward Plasma Confinement Lances from the 4 giant arches + Polar Stabilization Flux + Apex Beacon. */
    private static void renderStarArchLancesAndBeacons(PoseStack pose, VertexConsumer vc, Circle c,
                                                       CoreDetail lod, float t, float wave) {
        float strobe = 0.60f + 0.40f * Mth.sin(t * 0.20f);
        // 1) 4 Inward Equatorial Plasma Confinement Lances from the 4 giant diagonal arches (r = 20.8 -> 7.0)
        for (int arm = 0; arm < 4; arm++) {
            float p = 0.80f + 0.20f * Mth.sin(t * 0.12f + arm * Mth.HALF_PI);
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(45f + arm * 90f));
                var m = pose.last().pose();
                // Emitter muzzle glow on equatorial arch node
                flatBox(vc, m, STAR_ARCH_EMITTER_R, STAR_CORE_Y, 0f, 0.24f, 0.72f, 0.72f, ICE_WHITE, (int) (235 * p));
                // Heavy crossed cyan-white plasma confinement lance locking the blazing star!
                ribbon(vc, m, STAR_ARCH_EMITTER_R, STAR_CORE_Y, 0f, 7.2f, STAR_CORE_Y, 0f,
                    0f, 0.48f, 0f, CYAN, (int) (178 * p), (int) (45 * p));
                ribbon(vc, m, STAR_ARCH_EMITTER_R, STAR_CORE_Y, 0f, 7.2f, STAR_CORE_Y, 0f,
                    0f, 0f, 0.52f, CYAN, (int) (178 * p), (int) (45 * p));
                ribbon(vc, m, STAR_ARCH_EMITTER_R, STAR_CORE_Y, 0f, 8.8f, STAR_CORE_Y, 0f,
                    0f, 0.18f, 0f, SNOW, (int) (230 * p), (int) (90 * p));
                // Subtle orange thermal aviation beacon at outer radiator wingtip (r = 29.9)
                flatBox(vc, m, STAR_RADIATOR_OUTER_R + 0.65f, STAR_CORE_Y, 0f,
                    0.35f, 0.55f, 0.55f, ORANGE_BRIGHT, (int) (220 * strobe));
            } finally { pose.popPose(); }
        }

        // 2) Polar Downward Stabilization Flux Beam (y = 59.5 -> 44.6) + Apex Spire Beacon (y = 72.3)
        var wm = pose.last().pose();
        strip(vc, wm, c, 0.62f, 0.92f, 44.8f, 59.6f, SOLAR_WHITE, 172, ICE_WHITE, 192);
        strip(vc, wm, c, 1.35f, 1.85f, 44.8f, 59.6f, GOLD, 84, CYAN, 118);
        // Upper Orbital Ring underside cyan plasma field curtain
        strip(vc, wm, c, STAR_UPPER_RING_R - 1.4f, STAR_UPPER_RING_R - 1.4f,
            STAR_UPPER_RING_Y - 1.4f, STAR_UPPER_RING_Y - 6.8f, CYAN, 95, DEEP_BLUE, 0);
        // Polar Apex Stabilizer Beacon & subtle vertical needle flare at y = 72.0 .. 79.0
        flatBox(vc, wm, 0f, STAR_CROWN_TOP_Y + 0.45f, 0f, 0.55f, 0.55f, 0.55f, ICE_WHITE, (int) (230 * strobe));
        strip(vc, wm, c, 0.24f, 0.04f, STAR_CROWN_TOP_Y + 0.3f, STAR_CROWN_TOP_Y + 7.5f,
            CYAN, (int) (185 * strobe), DEEP_BLUE, 0);
    }

    // =========================================================================
    // PART 2A: MONUMENTAL INTERSTELLAR LOGISTICS TOWER (y = 22 .. 68 + 148 BEAM)
    // =========================================================================

    /**
     * Renders the monumental White-Orange Aerospace superstructure of INTERSTELLAR_TOWER.
     * Expects pose translated to tower horizontal center (0, unit.y, 7) and Y-rotated to tower local frame
     * (where +-X spans the twin landing pads at |x|=6..16 and -Z faces the front controller).
     * Solid architecture renders whenever FORMED; warp rings spin & beam/strobes illuminate when WORKING.
     */
    static void renderInterstellarTower(PoseStack pose, MultiBufferSource buffers,
                                        CoreDetail lod, float t, boolean working) {
        var sp = new Sprites();
        VertexConsumer v = solidBuffer(buffers);
        int light = WORLD_LIGHT;
        int emit = working ? FULL_BRIGHT : WORLD_LIGHT;
        float tile = lod == CoreDetail.NEAR ? 2.2f : (lod == CoreDetail.MEDIUM ? 3.8f : 6.5f);
        Circle ringC = lod == CoreDetail.DISTANT ? Rings.C24 : Rings.C48;
        float spinT = working ? t : 0f;

        // Zone A: Panoramic Orbital Traffic Control Gallery (y = 22 .. 36)
        renderInterstellarZoneA(pose, v, sp, lod, light, emit, tile, ringC);
        // Zone C: Twin-Pronged Subspace Spire Mast (y = 36 .. 68)
        renderInterstellarZoneC(pose, v, sp, lod, light, emit, tile, ringC);
        // Zone B: Dual Counter-Rotating Subspace Warp-Beacon Rings (y = 43 r=10.5, y = 53 r=7.4)
        renderInterstellarZoneBSolid(pose, v, sp, lod, spinT, light, emit, tile, ringC);
        // Outer Flight-Deck Corner Beacon Stanchions (x = +-16.75, z = +-5.75, y = 13.5..18.0)
        renderInterstellarDeckBeaconsSolid(pose, v, sp, lod, light, emit, tile);

        // Additive FX pass (active warp corridor beam, ascending holo-pulse rings, ring strips, deck strobes)
        if (!working) return;
        VertexConsumer vc = buffers.getBuffer(LIGHT);
        Circle gc = lod == CoreDetail.NEAR ? Rings.C32 : (lod == CoreDetail.MEDIUM ? Rings.C24 : Rings.C12);
        renderInterstellarGlow(pose, vc, gc, lod, t);
    }

    /** Zone A: Panoramic Orbital Traffic Control Gallery (y = 20 .. 36, r <= 4.4 below y = 26). */
    private static void renderInterstellarZoneA(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                                int light, int emit, float tile, Circle ringC) {
        // 1) Solid Stepped White-Orange Transition Pedestal seated flush onto physical y=19..21 crown cap (r <= 4.4 below y=26!)
        //    Wraps seamlessly around the ly=20 3x3 cap and ly=21 GUIDE beacon with ZERO floating air gap!
        texBox(v, pose, 0f, 21.10f, 0f, 2.35f, 1.15f, 2.35f, sp.tread, TINT_WHITE, light, tile);
        texBox(v, pose, 0f, 22.35f, 0f, 2.52f, 0.36f, 2.52f, sp.ceramic, TINT_ORANGE, light, 1.8f);
        texFrustumY(v, pose, 0f, 24.45f, 0f, 2.42f, 2.42f, 3.92f, 3.92f, 1.85f, sp.cap, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 3.35f, 24.65f, 0.56f, 0.42f, sp.ceramic, TINT_ORANGE, light, 2.0f);
        // 4 heavy diagonal transition gussets anchoring down onto the physical ly=19 tower deck (r=3.3, y=19.8)
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                orientedBeam(v, pose, 3.30f, 19.75f, 0f, 2.25f, 23.85f, 0f, 0.44f, 0.48f, sp.rib, TINT_TITAN, light, tile);
                texBox(v, pose, 3.35f, 20.15f, 0f, 0.62f, 0.45f, 0.72f, sp.tread, TINT_WHITE, light, 1.6f);
            } finally { pose.popPose(); }
        }

        // 2) Flaring Armored Control Gallery Keel (y = 26.0 .. 29.0, expanding safely ABOVE y = 26!)
        texRing(v, pose, ringC, 4.75f, 27.15f, 0.95f, 0.88f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 5.45f, 28.35f, 0.88f, 0.65f, sp.cap, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 6.28f, 28.45f, 0.22f, 0.30f, sp.ceramic, TINT_ORANGE, light, 2.0f);

        // 3) Full 360-degree Cyan-Glazed Observation Deck (r = 5.4, y = 29.0 .. 33.0)
        texRing(v, pose, ringC, INTERSTELLAR_GALLERY_R, 31.0f, 0.45f, 2.0f, sp.glass, TINT_GLASS, emit, 2.0f);
        // Inner dark-titanium core atrium shaft visible behind the observation glazing
        texRing(v, pose, ringC, 3.15f, 31.0f, 0.65f, 2.25f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 2.65f, 31.0f, 0.16f, 1.85f, sp.guide, TINT_WHITE, emit, 2.0f);

        // 4) Upper Armored Gallery Roof & Stepped Crown (y = 33.0 .. 36.2)
        texRing(v, pose, ringC, 5.55f, 33.55f, 0.95f, 0.58f, sp.cap, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 6.38f, 33.55f, 0.24f, 0.26f, sp.ceramic, TINT_ORANGE, light, 2.0f);
        texRing(v, pose, ringC, 4.15f, 34.85f, 1.05f, 0.72f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 3.25f, 35.85f, 0.85f, 0.48f, sp.cap, TINT_WHITE, light, tile);

        // 5) 4 Sweeping Structural Ribs + 8 Glazing Mullions + Cantilevered Aerospace Sensor Booms
        int mullions = lod == CoreDetail.DISTANT ? 4 : 8;
        for (int k = 0; k < mullions; k++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(k * (360f / mullions)));
                // Window mullion stanchion
                texBox(v, pose, INTERSTELLAR_GALLERY_R + 0.35f, 31.0f, 0f, 0.32f, 2.15f, 0.30f, sp.rib, TINT_TITAN, light, 1.8f);
            } finally { pose.popPose(); }
        }
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                // Heavy sweeping White-Orange external arch rib from y=24 -> y=31 -> y=35.5
                orientedBeam(v, pose, 3.15f, 24.2f, 0f, 6.15f, 28.6f, 0f, 0.42f, 0.46f, sp.cap, TINT_WHITE, light, tile);
                texBox(v, pose, 6.15f, 31.0f, 0f, 0.48f, 2.55f, 0.56f, sp.cap, TINT_WHITE, light, tile);
                texBox(v, pose, 6.62f, 31.0f, 0f, 0.14f, 1.35f, 0.42f, sp.louver, TINT_WHITE, light, 1.5f);
                orientedBeam(v, pose, 6.15f, 33.4f, 0f, 3.25f, 35.8f, 0f, 0.42f, 0.46f, sp.cap, TINT_WHITE, light, tile);
                texBox(v, pose, 6.42f, 33.75f, 0f, 0.46f, 0.34f, 0.64f, sp.ceramic, TINT_ORANGE, light, 1.6f);

                // Cantilevered Aerospace Sensor Booms: long along +-Z (arm 1, 3), compact along +-X (arm 0, 2)
                if (lod != CoreDetail.DISTANT) {
                    boolean alongZ = (arm % 2 == 1);
                    float boomEnd = alongZ ? 9.6f : 7.4f;
                    float boomMid = (6.3f + boomEnd) * 0.5f;
                    float halfL = (boomEnd - 6.3f) * 0.5f;
                    texBox(v, pose, boomMid, 33.6f, 0f, halfL, 0.30f, 0.38f, sp.rib, TINT_TITAN, light, 1.8f);
                    texBox(v, pose, boomEnd, 33.8f, 0f, 0.38f, 0.55f, 0.72f, sp.ceramic, TINT_ORANGE, light, 1.6f);
                    texBox(v, pose, boomEnd, 34.95f, 0f, 0.16f, 0.95f, 0.16f, sp.cap, TINT_WHITE, light, 1.5f);
                    if (alongZ) {
                        // Wide cross-bar flight-traffic radar antenna along +-Z
                        texBox(v, pose, boomEnd, 35.55f, 0f, 0.18f, 0.18f, 1.45f, sp.cap, TINT_WHITE, light, 1.5f);
                    }
                }
            } finally { pose.popPose(); }
        }
    }

    /** Zone C: Tapered Ceramic-Titanium Relay Spine + Twin-Pronged Subspace Spire Mast (y = 36 .. 68). */
    private static void renderInterstellarZoneC(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                                int light, int emit, float tile, Circle ringC) {
        // Tapered central spine (y = 36 .. 58)
        texFrustumY(v, pose, 0f, 47.0f, 0f, 2.35f, 2.35f, 1.25f, 1.25f, 11.0f, sp.tread, TINT_WHITE, light, tile);
        texFrustumY(v, pose, 0f, 47.0f, 0f, 2.52f, 1.65f, 1.42f, 0.95f, 10.6f, sp.cap, TINT_WHITE, light, tile);
        texFrustumY(v, pose, 0f, 47.0f, 0f, 1.65f, 2.52f, 0.95f, 1.42f, 10.6f, sp.cap, TINT_WHITE, light, tile);

        // Rotary Ring Bearing Housings at y = 43 and y = 53
        texRing(v, pose, ringC, 2.65f, INTERSTELLAR_RING_LOW_Y, 0.65f, 0.95f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 3.15f, INTERSTELLAR_RING_LOW_Y, 0.25f, 0.42f, sp.ceramic, TINT_ORANGE, light, 1.8f);
        texRing(v, pose, ringC, 2.15f, INTERSTELLAR_RING_HIGH_Y, 0.55f, 0.82f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 2.58f, INTERSTELLAR_RING_HIGH_Y, 0.22f, 0.36f, sp.ceramic, TINT_ORANGE, light, 1.8f);

        // Two lateral traffic-control galleries rise out of the roof.
        // Stop below the low rotor so the rotating spokes never sweep the bays.
        for (int side = -1; side <= 1; side += 2) {
            float x = side * 6.5f;
            texBeam(v,pose,side*3,35,0,x,38,0,1.18f,0.78f,sp.tread,TINT_WHITE,light,tile);
            texBox(v,pose,x,38,0,2.05f,0.48f,1.65f,sp.cap,TINT_IVORY,light,tile);
            texBox(v,pose,x,38.96f,0,1.88f,0.49f,1.48f,sp.glass,TINT_GLASS,emit,tile);
            texBox(v,pose,x,39.68f,0,2.15f,0.28f,1.83f,sp.cap,TINT_IVORY,light,tile);
            texBox(v,pose,x+side*2,38.96f,0,0.22f,0.58f,1.5f,sp.ceramic,TINT_ORANGE,light,tile);
            texBeam(v,pose,x,38,0,side*2,40,0,0.74f,0.42f,sp.rib,TINT_TITAN,light,tile);
            if (lod == CoreDetail.DISTANT) continue;
            for (int face = -1; face <= 1; face += 2) {
                texBox(v,pose,x,38.93f,face*1.5f,0.11f,0.6f,0.1f,sp.rib,TINT_WHITE,light,tile);
                texBeam(v,pose,side*1.72f,44,face,side*1.42f,52,face,
                        0.32f,0.46f,sp.louver,TINT_WHITE,light,tile);
                texBox(v,pose,side*2.16f,47,face,0.12f,1.55f,0.11f,sp.guide,TINT_WHITE,emit,tile);
            }
        }

        // Twin-Pronged Subspace Tuning Fork Spire (y = 55.0 .. 68.0) along +-Z!
        for (int s = -1; s <= 1; s += 2) {
            // Swept base shoulder flaring from central mast (z = +-0.9) out to prong axis (z = +-1.65)
            orientedBeam(v, pose, 0f, 54.5f, s * 0.95f, 0f, 59.0f, s * 1.65f, 0.68f, 0.62f, sp.cap, TINT_WHITE, light, tile);
            // Tall tapered twin prong blade rising cleanly to y = 68.0!
            texFrustumY(v, pose, 0f, 63.5f, s * 1.55f, 0.72f, 0.62f, 0.28f, 0.24f, 4.5f, sp.cap, TINT_WHITE, light, tile);
            // Inner dark-titanium tuning rail & emissive cyan warp guide facing the central navigation crown
            texBox(v, pose, 0f, 63.0f, s * 1.08f, 0.36f, 4.0f, 0.22f, sp.rib, TINT_TITAN, light, tile);
            texBox(v, pose, 0f, 63.5f, s * 0.88f, 0.16f, 3.6f, 0.10f, sp.guide, TINT_WHITE, emit, 1.8f);
            // Safety-orange collar bands & crown prong tip
            texBox(v, pose, 0f, 61.5f, s * 1.55f, 0.76f, 0.30f, 0.66f, sp.ceramic, TINT_ORANGE, light, 1.6f);
            texBox(v, pose, 0f, 66.2f, s * 1.55f, 0.48f, 0.28f, 0.44f, sp.ceramic, TINT_ORANGE, light, 1.4f);
        }
        // Bridge yoke locking twin prongs at y = 59.2 + Navigation Crown Core Pedestal (y = 63.2)
        texBox(v, pose, 0f, 59.2f, 0f, 0.62f, 0.48f, 1.75f, sp.tread, TINT_WHITE, light, 1.8f);
        texBox(v, pose, 0f, 64.5f, 0f, 0.44f, 0.65f, 0.44f, sp.guide, TINT_WHITE, emit, 1.2f);
    }

    /** Zone B: Dual Counter-Rotating Armored Subspace Warp-Beacon Rings (y=43 r=10.5, y=53 r=7.4). */
    private static void renderInterstellarZoneBSolid(PoseStack pose, VertexConsumer v, Sprites sp,
                                                     CoreDetail lod, float t, int light, int emit,
                                                     float tile, Circle ringC) {
        // Lower Warp-Beacon Ring (y = 43.0, r = 10.5)
        pose.pushPose();
        try {
            pose.translate(0.0, INTERSTELLAR_RING_LOW_Y, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.48f));
            drawWarpBeaconRingSolid(pose, v, sp, lod, INTERSTELLAR_RING_LOW_R, 1.05f, 0.72f, 3.0f, light, emit, tile, ringC);
        } finally { pose.popPose(); }

        // Upper Counter-Rotating Warp-Beacon Ring (y = 53.0, r = 7.4)
        pose.pushPose();
        try {
            pose.translate(0.0, INTERSTELLAR_RING_HIGH_Y, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(-t * 0.68f + 45f));
            drawWarpBeaconRingSolid(pose, v, sp, lod, INTERSTELLAR_RING_HIGH_R, 0.85f, 0.58f, 2.4f, light, emit, tile, ringC);
        } finally { pose.popPose(); }
    }

    private static void drawWarpBeaconRingSolid(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                                float radius, float halfW, float halfH, float hubR,
                                                int light, int emit, float tile, Circle ringC) {
        // Layered armored White-Orange block-atlas ring
        texRing(v, pose, ringC, radius, -halfH * 0.42f, halfW, halfH * 0.58f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, radius + 0.08f, halfH * 0.45f, halfW * 1.04f, halfH * 0.52f, sp.cap, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, radius + halfW + 0.16f, 0.0f, 0.20f, halfH * 0.36f, sp.ceramic, TINT_ORANGE, light, 2.0f);
        texRing(v, pose, ringC, radius - halfW - 0.10f, 0.0f, 0.14f, halfH * 0.48f, sp.guide, TINT_WHITE, emit, 2.0f);

        // 4 Radial Structural Spokes + 4 Safety-Orange Warp-Coil Nacelles!
        for (int k = 0; k < 4; k++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(k * 90f));
                // Twin parallel dark-titanium spoke girders connecting hub to ring
                orientedBeam(v, pose, hubR, 0f, 0f, radius - halfW, 0f, 0f, 0.28f, 0.34f, sp.rib, TINT_TITAN, light, tile);
                // Bulky White-Orange Warp-Coil Nacelle mounted at the cardinal node on the ring
                texBox(v, pose, radius + 0.15f, 0f, 0f, halfW * 1.28f, halfH * 1.42f, 1.08f, sp.tread, TINT_WHITE, light, 1.8f);
                texBox(v, pose, radius + 0.35f, 0.12f, 0f, halfW * 1.15f, halfH * 1.05f, 0.88f, sp.cap, TINT_WHITE, light, 1.8f);
                texBox(v, pose, radius + 0.45f, 0f, 0f, halfW * 1.22f, halfH * 0.48f, 1.18f, sp.ceramic, TINT_ORANGE, light, 1.6f);
                texBox(v, pose, radius + halfW * 1.38f, 0f, 0f, 0.12f, halfH * 0.72f, 0.65f, sp.louver, TINT_WHITE, light, 1.4f);
                if (lod == CoreDetail.NEAR) {
                    texBox(v, pose, radius + 0.25f, halfH * 1.52f, 0f, halfW * 0.85f, 0.18f, 0.68f, sp.ceramic, TINT_ORANGE, light, 1.5f);
                }
            } finally { pose.popPose(); }
        }
    }

    /** 4 Sleek Flight-Deck Outer Corner Beacon Pillars (x = +-16.75, z = +-5.75, y = 13.5..18.0). */
    private static void renderInterstellarDeckBeaconsSolid(PoseStack pose, VertexConsumer v, Sprites sp,
                                                           CoreDetail lod, int light, int emit, float tile) {
        if (lod == CoreDetail.DISTANT) return;
        float bx = INTERSTELLAR_BEACON_X;
        float bz = INTERSTELLAR_BEACON_Z;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                float px = sx * bx;
                float pz = sz * bz;
                // Angled structural gussets bolting the stanchion cleanly to the physical y=13 deck corner blocks
                orientedBeam(v, pose, sx * 16.95f, 12.85f, sz * 5.05f, px, 13.85f, pz, 0.16f, 0.16f, sp.rib, TINT_TITAN, light, 1.5f);
                orientedBeam(v, pose, sx * 16.05f, 12.85f, sz * 5.95f, px, 13.85f, pz, 0.16f, 0.16f, sp.rib, TINT_TITAN, light, 1.5f);
                // Vertical beacon stanchion (strictly outside |x| <= 16.5, |z| <= 5.5!)
                texBox(v, pose, px, 15.75f, pz, INTERSTELLAR_BEACON_HALF_W, 2.25f, INTERSTELLAR_BEACON_HALF_W,
                    sp.tread, TINT_WHITE, light, 1.6f);
                texBox(v, pose, px, 14.35f, pz, INTERSTELLAR_BEACON_HALF_W + 0.06f, 0.24f, INTERSTELLAR_BEACON_HALF_W + 0.06f,
                    sp.ceramic, TINT_ORANGE, light, 1.2f);
                texBox(v, pose, px, 17.55f, pz, INTERSTELLAR_BEACON_HALF_W + 0.04f, 0.42f, INTERSTELLAR_BEACON_HALF_W + 0.04f,
                    sp.guide, TINT_WHITE, emit, 1.2f);
            }
        }
    }

    /** Zone D: Active Warp-Corridor Telemetry Beam (y = 64..148), Ascending Pulse Rings, Ring Strips & Deck Strobes. */
    private static void renderInterstellarGlow(PoseStack pose, VertexConsumer vc, Circle c, CoreDetail lod, float t) {
        var m = pose.last().pose();
        float strobe = 0.55f + 0.45f * Mth.sin(t * 0.22f);
        float wave = Mth.sin(t * (Mth.TWO_PI / 40f));

        // 1) Navigation Crown Core between the Twin Prongs (y = 64.5)
        pose.pushPose();
        try {
            pose.translate(0.0, 64.5, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(-t * 2.4f));
            var cm = pose.last().pose();
            flatBox(vc, cm, 0f, 0f, 0f, 0.68f + 0.08f * wave, 0.92f + 0.10f * wave, 0.68f + 0.08f * wave, GOLD, 220);
            flatBox(vc, cm, 0f, 0f, 0f, 0.38f, 0.55f, 0.38f, SOLAR_WHITE, 245);
            strip(vc, cm, c, 1.55f, 1.85f, -0.14f, 0.14f, CYAN, 185, ICE_WHITE, 205);
        } finally { pose.popPose(); }

        // 2) Rising Cyan-Gold Warp-Corridor Telemetry Beam (y = 64 .. 148)
        float beamTop = INTERSTELLAR_BEAM_TOP_Y;
        float beamMid = 104.0f;
        strip(vc, m, c, 0.48f, 0.36f, INTERSTELLAR_BEAM_START_Y, beamMid, SOLAR_WHITE, 215, GOLD, 165);
        strip(vc, m, c, 0.36f, 0.14f, beamMid, beamTop, GOLD, 165, AMBER, 0);
        strip(vc, m, c, 1.25f, 1.85f, INTERSTELLAR_BEAM_START_Y, beamMid, CYAN, 128, ICE, 86);
        strip(vc, m, c, 1.85f, 2.65f, beamMid, beamTop, ICE, 86, DEEP_BLUE, 0);

        // 6 Ascending Expanding Holo-Pulse Rings climbing smoothly from y = 64 to y = 148!
        int pulseRings = lod == CoreDetail.DISTANT ? 3 : 6;
        for (int i = 0; i < pulseRings; i++) {
            float u = Mth.positiveModulo((t * 0.012f) + (float) i / pulseRings, 1.0f);
            float py = INTERSTELLAR_BEAM_START_Y + u * (beamTop - INTERSTELLAR_BEAM_START_Y);
            float rad = 1.65f + u * 6.8f;
            float fade = Mth.sin(u * Mth.PI);
            int a = (int) (190 * fade);
            strip(vc, m, c, rad - 0.16f, rad + 0.16f, py - 0.22f, py + 0.22f, CYAN, a, ICE_WHITE, a);
            strip(vc, m, c, rad - 0.65f, rad, py, py, DEEP_BLUE, 0, GOLD, (int) (115 * fade));
        }

        // 3) Glowing Cyan Phase Strips & Warp Lances on the Dual Counter-Rotating Warp Rings
        pose.pushPose();
        try {
            pose.translate(0.0, INTERSTELLAR_RING_LOW_Y, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.48f));
            var rm = pose.last().pose();
            float r = INTERSTELLAR_RING_LOW_R;
            strip(vc, rm, c, r - 1.25f, r - 1.25f, -0.24f, 0.24f, CYAN, 185, ICE_WHITE, 205);
            strip(vc, rm, c, r + 1.25f, r + 1.65f, 0f, 0f, ICE, 125, DEEP_BLUE, 0);
            for (int k = 0; k < 4; k++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(k * 90f));
                    var nm = pose.last().pose();
                    flatBox(vc, nm, r + 1.55f, 0f, 0f, 0.14f, 0.48f, 0.52f, ORANGE_BRIGHT, (int) (225 * strobe));
                    ribbon(vc, nm, r - 1.35f, 0f, 0f, 3.2f, 0f, 0f, 0f, 0.22f, 0f, CYAN, 145, 25);
                } finally { pose.popPose(); }
            }
        } finally { pose.popPose(); }

        pose.pushPose();
        try {
            pose.translate(0.0, INTERSTELLAR_RING_HIGH_Y, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(-t * 0.68f + 45f));
            var rm = pose.last().pose();
            float r = INTERSTELLAR_RING_HIGH_R;
            strip(vc, rm, c, r - 1.02f, r - 1.02f, -0.20f, 0.20f, GOLD, 185, SOLAR_WHITE, 205);
            strip(vc, rm, c, r + 1.02f, r + 1.35f, 0f, 0f, CYAN, 120, DEEP_BLUE, 0);
            for (int k = 0; k < 4; k++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(k * 90f));
                    var nm = pose.last().pose();
                    flatBox(vc, nm, r + 1.28f, 0f, 0f, 0.12f, 0.38f, 0.42f, ICE_WHITE, (int) (225 * strobe));
                } finally { pose.popPose(); }
            }
        } finally { pose.popPose(); }

        // 4) Crisp Illuminated Flight-Deck Corner Beacons (strobing amber-cyan approach lights!)
        if (lod != CoreDetail.DISTANT) {
            for (int sx = -1; sx <= 1; sx += 2) {
                for (int sz = -1; sz <= 1; sz += 2) {
                    float px = sx * INTERSTELLAR_BEACON_X;
                    float pz = sz * INTERSTELLAR_BEACON_Z;
                    int col = (sx * sz > 0) ? CYAN : ORANGE_BRIGHT;
                    int a = (int) (145 + 100 * (0.5f + 0.5f * Mth.sin(t * 0.24f + (sx + sz) * 0.8f)));
                    flatBox(vc, m, px, INTERSTELLAR_BEACON_MAX_Y + 0.28f, pz, 0.28f, 0.28f, 0.28f, col, a);
                    // Vertical holographic flight-corridor approach guide shaft above each corner pillar
                    ribbon(vc, m, px, INTERSTELLAR_BEACON_MAX_Y + 0.3f, pz,
                        px, INTERSTELLAR_BEACON_MAX_Y + 5.5f, pz, 0.16f, 0f, 0f, col, a, 0);
                    ribbon(vc, m, px, INTERSTELLAR_BEACON_MAX_Y + 0.3f, pz,
                        px, INTERSTELLAR_BEACON_MAX_Y + 5.5f, pz, 0f, 0f, 0.16f, col, a, 0);
                }
            }
        }
    }

    // =========================================================================
    // PART 2B: MONUMENTAL PLANETARY LOGISTICS TOWER (y = 12 .. 30 + 56 BEAM)
    // =========================================================================

    /**
     * Renders the sleek 30-block-tall White-Orange Regional Orbital Relay Spire of PLANETARY_TOWER.
     * Expects pose translated to tower horizontal center (0, unit.y, 4) and Y-rotated to tower local frame.
     */
    static void renderPlanetaryTower(PoseStack pose, MultiBufferSource buffers,
                                     CoreDetail lod, float t, boolean working) {
        var sp = new Sprites();
        VertexConsumer v = solidBuffer(buffers);
        int light = WORLD_LIGHT;
        int emit = working ? FULL_BRIGHT : WORLD_LIGHT;
        float tile = lod == CoreDetail.NEAR ? 2.0f : (lod == CoreDetail.MEDIUM ? 3.4f : 5.5f);
        Circle ringC = lod == CoreDetail.DISTANT ? Rings.C12 : Rings.C16;
        float spinT = working ? t : 0f;

        // 1) Solid Stepped White-Orange Base Pedestal seated flush onto physical y=10..11 crown cap
        texBox(v, pose, 0f, 11.45f, 0f, 1.55f, 1.15f, 1.55f, sp.tread, TINT_WHITE, light, tile);
        texBox(v, pose, 0f, 12.75f, 0f, 1.72f, 0.32f, 1.72f, sp.ceramic, TINT_ORANGE, light, 1.8f);
        texFrustumY(v, pose, 0f, 13.75f, 0f, 1.65f, 1.65f, 2.25f, 2.25f, 0.85f, sp.cap, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 2.48f, 14.35f, 0.18f, 0.24f, sp.ceramic, TINT_ORANGE, light, 1.8f);
        // Cyan-glazed regional flight-control ring (y = 14.6 .. 16.8)
        texRing(v, pose, ringC, 2.15f, 15.70f, 0.32f, 1.05f, sp.glass, TINT_GLASS, emit, 1.8f);
        texRing(v, pose, ringC, 1.25f, 15.70f, 0.42f, 1.15f, sp.tread, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 2.25f, 17.10f, 0.55f, 0.42f, sp.cap, TINT_WHITE, light, tile);
        texRing(v, pose, ringC, 2.65f, 17.15f, 0.16f, 0.20f, sp.ceramic, TINT_ORANGE, light, 1.8f);

        // 2) Tapered Ceramic-Titanium Relay Mast & 4 Aerodynamic Stabilizer Fins (y = 17.5 .. 30.0)
        texFrustumY(v, pose, 0f, 23.75f, 0f, 1.38f, 1.38f, 0.38f, 0.38f, 6.25f, sp.cap, TINT_WHITE, light, tile);
        texBox(v, pose, 0f, PLANETARY_RING_Y, 0f, 1.48f, 0.55f, 1.48f, sp.tread, TINT_WHITE, light, 1.8f);
        texBox(v, pose, 0f, 25.0f, 0f, 1.05f, 0.24f, 1.05f, sp.ceramic, TINT_ORANGE, light, 1.5f);
        texBox(v, pose, 0f, 28.0f, 0f, 0.68f, 0.22f, 0.68f, sp.ceramic, TINT_ORANGE, light, 1.4f);
        texBox(v, pose, 0f, 29.75f, 0f, 0.34f, 0.25f, 0.34f, sp.guide, TINT_WHITE, emit, 1.0f);

        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                // Swept fin hugging the relay mast
                orientedBeam(v, pose, 2.15f, 17.0f, 0f, 1.15f, 26.5f, 0f, 0.24f, 0.28f, sp.rib, TINT_TITAN, light, tile);
                if (lod != CoreDetail.DISTANT) {
                    texBox(v, pose, 2.25f, 15.70f, 0f, 0.26f, 1.15f, 0.26f, sp.cap, TINT_WHITE, light, 1.5f);
                }
            } finally { pose.popPose(); }
        }

        // 3) Rotating Regional Telemetry Ring (y = 21.0, r = 4.5)
        pose.pushPose();
        try {
            pose.translate(0.0, PLANETARY_RING_Y, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(spinT * 0.85f));
            texRing(v, pose, ringC, PLANETARY_RING_R, -0.22f, 0.56f, 0.34f, sp.tread, TINT_WHITE, light, tile);
            texRing(v, pose, ringC, PLANETARY_RING_R + 0.05f, 0.24f, 0.58f, 0.30f, sp.cap, TINT_WHITE, light, tile);
            texRing(v, pose, ringC, PLANETARY_RING_R + 0.64f, 0.0f, 0.14f, 0.22f, sp.ceramic, TINT_ORANGE, light, 1.8f);
            texRing(v, pose, ringC, PLANETARY_RING_R - 0.56f, 0.0f, 0.10f, 0.26f, sp.guide, TINT_WHITE, emit, 1.8f);
            for (int k = 0; k < 4; k++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(k * 90f));
                    orientedBeam(v, pose, 1.45f, 0f, 0f, PLANETARY_RING_R - 0.55f, 0f, 0f, 0.18f, 0.20f, sp.rib, TINT_TITAN, light, tile);
                    texBox(v, pose, PLANETARY_RING_R + 0.15f, 0f, 0f, 0.72f, 0.56f, 0.62f, sp.cap, TINT_WHITE, light, 1.6f);
                    texBox(v, pose, PLANETARY_RING_R + 0.24f, 0f, 0f, 0.76f, 0.24f, 0.68f, sp.ceramic, TINT_ORANGE, light, 1.4f);
                } finally { pose.popPose(); }
            }
        } finally { pose.popPose(); }

        if (!working) return;

        // 4) Active Pulsing Upward Dispatch Beacon (y = 28 .. 56) + Rotating Ring Phase Glow
        VertexConsumer vc = buffers.getBuffer(LIGHT);
        Circle gc = lod == CoreDetail.NEAR ? Rings.C24 : Rings.C12;
        var m = pose.last().pose();
        float strobe = 0.60f + 0.40f * Mth.sin(t * 0.24f);

        // Apex beacon crystal
        flatBox(vc, m, 0f, PLANETARY_TOP_Y + 0.35f, 0f, 0.36f, 0.44f, 0.36f, GOLD, (int) (225 * strobe));
        flatBox(vc, m, 0f, PLANETARY_TOP_Y + 0.35f, 0f, 0.18f, 0.24f, 0.18f, SOLAR_WHITE, 245);

        // Pulsing upward dispatch beam (y = 28 .. 56)
        strip(vc, m, gc, 0.28f, 0.10f, PLANETARY_BEAM_START_Y, PLANETARY_BEAM_TOP_Y, SOLAR_WHITE, 190, GOLD, 0);
        strip(vc, m, gc, 0.72f, 1.35f, PLANETARY_BEAM_START_Y, PLANETARY_BEAM_TOP_Y, CYAN, 118, DEEP_BLUE, 0);

        // 4 Ascending expanding telemetry pulse rings (y = 28 .. 56)
        int rings = lod == CoreDetail.DISTANT ? 2 : 4;
        for (int i = 0; i < rings; i++) {
            float u = Mth.positiveModulo((t * 0.022f) + (float) i / rings, 1.0f);
            float py = PLANETARY_BEAM_START_Y + u * (PLANETARY_BEAM_TOP_Y - PLANETARY_BEAM_START_Y);
            float rad = 0.85f + u * 3.15f;
            float fade = Mth.sin(u * Mth.PI);
            int a = (int) (180 * fade);
            strip(vc, m, gc, rad - 0.10f, rad + 0.10f, py - 0.14f, py + 0.14f, CYAN, a, ICE_WHITE, a);
        }

        // Rotating telemetry ring inner cyan glow
        pose.pushPose();
        try {
            pose.translate(0.0, PLANETARY_RING_Y, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.85f));
            var rm = pose.last().pose();
            strip(vc, rm, gc, PLANETARY_RING_R - 0.68f, PLANETARY_RING_R - 0.68f, -0.14f, 0.14f, CYAN, 172, ICE_WHITE, 195);
        } finally { pose.popPose(); }
    }

    /**
     * Singularity-free, twist-free 3D world-tiled structural beam connecting A to B at ANY angle
     * (including purely vertical equatorial arch segments). For XY-plane beams, halfU is radial
     * normal thickness and halfW is tangential width along Z.
     */
    private static void orientedBeam(VertexConsumer v, PoseStack pose,
                                     float ax, float ay, float az, float bx, float by, float bz,
                                     float halfU, float halfW,
                                     net.minecraft.client.renderer.texture.TextureAtlasSprite sp,
                                     int rgb, int light, float tile) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4f) return;
        float dnx = dx / len, dny = dy / len, dnz = dz / len;

        // Choose reference strictly non-collinear with d: (0,0,1) for all XY & steep beams, else (1,0,0)
        float rx, ry, rz;
        if (Math.abs(dnz) < 0.90f) { rx = 0f; ry = 0f; rz = 1f; }
        else { rx = 1f; ry = 0f; rz = 0f; }

        // u = normalize(d x ref)
        float ux = dny * rz - dnz * ry;
        float uy = dnz * rx - dnx * rz;
        float uz = dnx * ry - dny * rx;
        float uLen = Mth.sqrt(ux * ux + uy * uy + uz * uz);
        if (uLen < 1e-5f) return;
        ux /= uLen; uy /= uLen; uz /= uLen;

        // w = d x u (forms right-handed orthonormal frame where (-u) x d = +w and w x d = +u)
        float wx = dny * uz - dnz * uy;
        float wy = dnz * ux - dnx * uz;
        float wz = dnx * uy - dny * ux;

        float urx = ux * halfU, ury = uy * halfU, urz = uz * halfU;
        float wrx = wx * halfW, wry = wy * halfW, wrz = wz * halfW;
        var last = pose.last();
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;

        // +w face (origin A+ur+wr, edgeU = -2*ur, edgeV = d -> normal +w)
        tiledQuad(v, last, ax + urx + wrx, ay + ury + wry, az + urz + wrz,
            -2f * urx, -2f * ury, -2f * urz, dx, dy, dz, wx, wy, wz, halfU * 2f, len, sp, r, g, b, light, tile);
        // -w face (origin A-ur-wr, edgeU = +2*ur, edgeV = d -> normal -w)
        tiledQuad(v, last, ax - urx - wrx, ay - ury - wry, az - urz - wrz,
            2f * urx, 2f * ury, 2f * urz, dx, dy, dz, -wx, -wy, -wz, halfU * 2f, len, sp, r, g, b, light, tile);
        // +u face (origin A+ur-wr, edgeU = +2*wr, edgeV = d -> normal +u)
        tiledQuad(v, last, ax + urx - wrx, ay + ury - wry, az + urz - wrz,
            2f * wrx, 2f * wry, 2f * wrz, dx, dy, dz, ux, uy, uz, halfW * 2f, len, sp, r, g, b, light, tile);
        // -u face (origin A-ur+wr, edgeU = -2*wr, edgeV = d -> normal -u)
        tiledQuad(v, last, ax - urx + wrx, ay - ury + wry, az - urz + wrz,
            -2f * wrx, -2f * wry, -2f * wrz, dx, dy, dz, -ux, -uy, -uz, halfW * 2f, len, sp, r, g, b, light, tile);
    }
}
