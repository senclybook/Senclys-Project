package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import plan.sencly.multiblock.CoreDetail;
import static plan.sencly.AtlasArchitecture.*;
import static plan.sencly.MegastructureDetail.*;
import static plan.sencly.multiblock.CoreDetail.*;

/**
 * Monumental White-Orange Aerospace Tokamak Fusion Station superstructure (42 blocks tall x 38 blocks wide).
 *
 * Uses shared TextureAtlas.LOCATION_BLOCKS sprites with real world sky-light shading (WORLD_LIGHT)
 * so the 42-block solenoid spire, 8 sweeping radial D-coil arches, and 4 grounded cryo-radiator
 * pylons seamlessly extend the physical 11x11x7 fusion_station base across all times of day and shaders.
 */
final class FusionArchitecture {
    private FusionArchitecture() {}

    // Pure geometry & animation constants (safe for offline unit tests with zero client init)
    static final float FUSION_CROWN_Y      = 42.0f;
    static final float FUSION_TORUS_Y      = 15.5f;
    static final float FUSION_TORUS_R      = 11.5f;
    static final float FUSION_OUTER_R      = 18.2f;
    static final float FUSION_PYLON_R      = 17.5f;
    static final float FUSION_PYLON_TOP_Y  = 22.0f;
    static final float FUSION_COIL_TOP_Y   = 28.0f;
    static final int   FUSION_COIL_COUNT   = 8;
    static final int   FUSION_PYLON_COUNT  = 4;
    static final int   FUSION_CYCLE        = 360;

    // 4 safety-orange cryogenic manifold ring elevations along the central solenoid spire
    private static final float[] SOLENOID_RING_YS = { 10.0f, 18.0f, 26.0f, 34.0f };

    // 9 radial (r, y) centerline control points for each monumental D-shaped Toroidal Field Coil arch
    // Cleanly encircles the elevated 26-block-diameter plasma torus centered at (r=11.5, y=15.5)
    private static final float[] COIL_R = {  4.3f,  8.6f, 14.2f, 17.6f, 18.2f, 17.2f, 13.4f,  8.4f,  4.2f };
    private static final float[] COIL_Y = {  5.4f,  5.0f,  6.2f, 10.4f, 15.5f, 21.2f, 26.8f, 28.0f, 27.5f };

    // Inward unit offset (toward torus center r=11.5, y=15.5) for inner dark-titanium structural ribs
    private static final float[] COIL_IN_R = {  0.60f,  0.27f, -0.28f, -0.76f, -1.00f, -0.71f, -0.17f,  0.24f,  0.51f };
    private static final float[] COIL_IN_Y = {  0.80f,  0.96f,  0.96f,  0.65f,  0.00f, -0.71f, -0.99f, -0.97f, -0.86f };

    // Cryo-radiator pylon manifold ring heights
    private static final float[] PYLON_BAND_YS = { 8.0f, 13.0f, 18.0f };

    static void render(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float time, boolean active) {
        var sp = new Sprites();
        VertexConsumer solid = solidBuffer(buffers);
        float tile = lod == NEAR ? 2.2f : (lod == MEDIUM ? 3.2f : 4.8f);
        int emit = active ? FULL_BRIGHT : WORLD_LIGHT;

        pose.pushPose();
        try {
            // Origin (0, 0, 0) becomes the ground-deck center of the physical 11x11x7 fusion_station base
            pose.translate(0f, 0f, -5.0f);

            // PASS 1: Solid world-lit White-Orange block-atlas Tokamak superstructure (always shown when FORMED)
            renderCentralSolenoidSpire(pose, solid, sp, lod, emit, tile);
            renderToroidalFieldCoils(pose, solid, sp, lod, emit, tile);
            renderCryoRadiatorPylons(pose, solid, sp, lod, emit, tile);

            // PASS 2: Additive luminous plasma torus, counter-spiraling helices, condenser crown & diagnostics
            if (!active) return;
            VertexConsumer glow = buffers.getBuffer(LIGHT);
            renderPlasmaAndDiagnostics(pose, glow, lod, time);
        } finally {
            pose.popPose();
        }
    }

    // =========================================================================
    // ZONE 1: COLOSSAL CENTRAL SUPERCONDUCTING SOLENOID SPIRE (y = 6 .. 42)
    // =========================================================================

    private static void renderCentralSolenoidSpire(PoseStack pose, VertexConsumer v, Sprites sp,
                                                   CoreDetail lod, int emit, float tile) {
        Circle ringC = lod == NEAR ? C24 : (lod == MEDIUM ? C16 : C12);

        // 1) Heavy foundation collar seating seamlessly atop the physical y=5..6 crown cap (r = 2.5..4.5)
        texRing(v, pose, ringC, 3.85f, 6.45f, 1.05f, 0.72f, sp.tread, TINT_WHITE, WORLD_LIGHT, tile);
        texFrustumY(v, pose, 0f, 8.0f, 0f, 4.15f, 4.15f, 3.45f, 3.45f, 2.0f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);

        // 2) Main armored superconducting solenoid core column (y = 10 .. 32, r = 3.2..3.8)
        texBox(v, pose, 0f, 21.0f, 0f, 2.45f, 11.0f, 2.45f, sp.rib, TINT_TITAN, WORLD_LIGHT, tile);
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                // Stepped ceramic-white outer armor buttress fins on all 4 cardinal axes
                texBox(v, pose, 3.05f, 21.0f, 0f, 0.62f, 11.0f, 1.75f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
                // Recessed luminous cyan guide conduit strip ascending the solenoid spine
                texBox(v, pose, 3.70f, 21.0f, 0f, 0.08f, 10.6f, 0.36f, sp.guide, TINT_WHITE, emit, 2.0f);
                // Clean diagnostic panel plates between manifold collars
                if (lod != DISTANT) {
                    for (int i = 0; i < 3; i++) {
                        float py = 14.0f + i * 8.0f;
                        texBox(v, pose, 3.68f, py, 1.02f, 0.10f, 1.35f, 0.42f, sp.panelClean, TINT_WHITE, emit, 1.6f);
                        texBox(v, pose, 3.68f, py, -1.02f, 0.10f, 1.35f, 0.42f, sp.panelClean, TINT_WHITE, emit, 1.6f);
                    }
                    // Lower manifold diagnostic console block above physical crown (y = 7.4)
                    texBox(v, pose, 4.10f, 7.6f, 0f, 0.48f, 1.15f, 1.25f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
                    texBox(v, pose, 4.60f, 7.6f, 0f, 0.06f, 0.78f, 0.78f, sp.panelClean, TINT_WHITE, emit, 1.6f);
                }
            } finally {
                pose.popPose();
            }

            // Diagonal ribbed titanium structural core trusses locking solenoid tiers together
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(arm * 90f + 45f));
                texBox(v, pose, 3.15f, 21.0f, 0f, 0.46f, 11.0f, 0.72f, sp.rib, TINT_DARK, WORLD_LIGHT, tile);
                if (lod == NEAR) {
                    for (int i = 0; i < 3; i++) {
                        float y0 = 10.6f + i * 8.0f;
                        float y1 = y0 + 6.8f;
                        texStrut(v, pose, 3.35f, y0, -0.58f, 3.35f, y1,  0.58f, 0.16f, sp.rib, TINT_TITAN, WORLD_LIGHT, 2.0f);
                        texStrut(v, pose, 3.35f, y0,  0.58f, 3.35f, y1, -0.58f, 0.16f, sp.rib, TINT_TITAN, WORLD_LIGHT, 2.0f);
                    }
                }
            } finally {
                pose.popPose();
            }
        }

        // 3) Four monumental Safety-Orange cryogenic manifold rings (y = 10, 18, 26, 34)
        for (int i = 0; i < SOLENOID_RING_YS.length; i++) {
            float ry = SOLENOID_RING_YS[i];
            float rBase = i == 3 ? 4.05f : 3.95f;
            texRing(v, pose, ringC, rBase, ry, 0.76f, 0.68f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
            texRing(v, pose, ringC, rBase + 0.42f, ry, 0.36f, 0.44f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
            if (lod != DISTANT) {
                for (int k = 0; k < 8; k++) {
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(k * 45f));
                        texBox(v, pose, rBase + 0.56f, ry, 0f, 0.32f, 0.62f, 0.44f, sp.cap, TINT_WHITE, WORLD_LIGHT, 1.6f);
                    } finally {
                        pose.popPose();
                    }
                }
            }
        }

        // 4) Upper Louvered Exhaust Gallery (y = 32.0 .. 38.6)
        texBox(v, pose, 0f, 35.3f, 0f, 3.25f, 3.3f, 3.25f, sp.louver, TINT_WHITE, WORLD_LIGHT, 1.8f);
        texRing(v, pose, ringC, 3.85f, 35.6f, 0.42f, 0.92f, sp.glass, TINT_GLASS, emit, 2.0f);
        texRing(v, pose, ringC, 4.15f, 38.25f, 0.72f, 0.48f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
        texRing(v, pose, ringC, 4.42f, 38.65f, 0.32f, 0.24f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
        for (int k = 0; k < 8; k++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(k * 45f));
                texBox(v, pose, 3.92f, 35.3f, 0f, 0.48f, 3.25f, 0.48f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
            } finally {
                pose.popPose();
            }
        }

        // 5) Crowning Cyan Plasma Condenser Halo & Spire (y = 38.6 .. 42.0)
        texFrustumY(v, pose, 0f, 39.75f, 0f, 3.45f, 3.45f, 1.95f, 1.95f, 1.05f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
        texFrustumY(v, pose, 0f, 41.40f, 0f, 1.25f, 1.25f, 0.32f, 0.32f, 0.60f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.6f);
        // Elevated condenser halo collector ring suspended at y = 40.8, r = 5.4
        texRing(v, pose, ringC, 5.40f, 40.80f, 0.56f, 0.42f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
        texRing(v, pose, ringC, 5.75f, 40.95f, 0.28f, 0.24f, sp.cap, TINT_WHITE, WORLD_LIGHT, 1.8f);
        texRing(v, pose, ringC, 4.92f, 40.80f, 0.16f, 0.26f, sp.guide, TINT_WHITE, emit, 1.8f);
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(arm * 90f + 45f));
                texBeam(v, pose, 2.4f, 38.5f, 0f, 5.3f, 40.7f, 0f, 0.34f, 0.32f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texBox(v, pose, 5.65f, 41.05f, 0f, 0.48f, 0.52f, 0.58f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.6f);
            } finally {
                pose.popPose();
            }
        }
    }

    // =========================================================================
    // ZONE 2: 8 MONUMENTAL RADIAL D-SHAPED TOROIDAL FIELD COIL ARCHES
    // =========================================================================

    private static void renderToroidalFieldCoils(PoseStack pose, VertexConsumer v, Sprites sp,
                                                 CoreDetail lod, int emit, float tile) {
        Circle beltC = lod == NEAR ? C32 : (lod == MEDIUM ? C16 : C12);

        // Continuous circumferential structural stabilizer rings tying all 8 giant D-coil arches together
        texRing(v, pose, beltC, 14.2f,  5.45f, 0.85f, 0.62f, sp.tread, TINT_WHITE, WORLD_LIGHT, tile);
        texRing(v, pose, beltC, 18.0f, 15.50f, 0.58f, 0.70f, sp.rib, TINT_TITAN, WORLD_LIGHT, tile);
        texRing(v, pose, beltC, 18.58f, 15.50f, 0.16f, 0.24f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 2.0f);
        texRing(v, pose, beltC, 13.4f, 26.80f, 0.72f, 0.55f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
        // Inner physical torus deck collector collar anchoring all 8 lower D-coil roots at y = 5.15
        texRing(v, pose, beltC, 4.10f,  5.18f, 0.42f, 0.34f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);

        for (int k = 0; k < FUSION_COIL_COUNT; k++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(-k * 45f));

                // Inner root clamp shoe seating cleanly on the physical 11x11 station crown rim (r=2.5..4.5, y=5.0..6.2)
                texBox(v, pose, 3.45f, 5.65f, 0f, 1.05f, 0.62f, 0.92f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texBox(v, pose, 4.35f, 5.35f, 0f, 0.52f, 0.72f, 1.02f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);

                // Sweep the 8 sculpted segments of the monumental D-coil arch (r = 4.2..18.2, y = 5.0..28.0)
                for (int i = 0; i < COIL_R.length - 1; i++) {
                    float r0 = COIL_R[i], y0 = COIL_Y[i];
                    float r1 = COIL_R[i + 1], y1 = COIL_Y[i + 1];

                    // Main warm ceramic-white armored coil body
                    texBeam(v, pose, r0, y0, 0f, r1, y1, 0f, 0.88f, 0.92f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);

                    if (lod != DISTANT) {
                        // Recessed inner dark-titanium structural field-coil spine facing the plasma chamber
                        float ir0 = r0 + COIL_IN_R[i] * 0.82f, iy0 = y0 + COIL_IN_Y[i] * 0.82f;
                        float ir1 = r1 + COIL_IN_R[i + 1] * 0.82f, iy1 = y1 + COIL_IN_Y[i + 1] * 0.82f;
                        texBeam(v, pose, ir0, iy0, 0f, ir1, iy1, 0f, 0.54f, 0.44f, sp.rib, TINT_TITAN, WORLD_LIGHT, tile);
                    }
                    if (lod == NEAR && i >= 2 && i <= 6) {
                        // Sculpted outer dorsal titanium-ceramic reinforcement fin along the outer D-curve
                        float or0 = r0 - COIL_IN_R[i] * 0.88f, oy0 = y0 - COIL_IN_Y[i] * 0.88f;
                        float or1 = r1 - COIL_IN_R[i + 1] * 0.88f, oy1 = y1 - COIL_IN_Y[i + 1] * 0.88f;
                        texBeam(v, pose, or0, oy0, 0f, or1, oy1, 0f, 0.44f, 0.34f, sp.tread, TINT_WHITE, WORLD_LIGHT, tile);
                    }
                }

                // Three iconic Safety-Orange Knee Clamp Housings locking the D-coil elbows
                // 1) Lower outer knee (r=14.2, y=6.2)
                texBox(v, pose, 14.2f, 6.20f, 0f, 1.18f, 1.18f, 1.14f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 2.0f);
                texBox(v, pose, 14.2f, 5.15f, 0f, 1.32f, 0.48f, 1.24f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
                // 2) Equatorial outer containment yoke (r=18.2, y=15.5)
                texBox(v, pose, 18.2f, 15.50f, 0f, 1.18f, 1.55f, 1.20f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texBox(v, pose, 18.45f, 15.50f, 0f, 0.96f, 0.98f, 1.28f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 2.0f);
                if (lod != DISTANT) {
                    texBox(v, pose, 19.45f, 15.50f, 0f, 0.12f, 0.72f, 0.72f, sp.louver, TINT_WHITE, WORLD_LIGHT, 1.5f);
                    texBox(v, pose, 17.05f, 15.50f, 0f, 0.12f, 1.15f, 0.42f, sp.guide, TINT_WHITE, emit, 1.8f);
                }
                // 3) Upper sweeping crest clamp (r=13.4, y=26.8)
                texBox(v, pose, 13.4f, 26.80f, 0f, 1.15f, 1.12f, 1.16f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 2.0f);
                // Upper solenoid return lock housing (r=4.3, y=27.5)
                texBox(v, pose, 4.45f, 27.50f, 0f, 0.85f, 1.18f, 1.05f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);

                // Grounded cardinal outer piers on the 3 non-controller axes (k = 0 (+X), 4 (-X), 6 (-Z))
                // and a wide open ceremonial entrance arch straddling the front +Z controller walkway (k = 2)
                if (k == 0 || k == 4 || k == 6) {
                    texBeam(v, pose, 14.2f, 5.2f, 0f, 15.6f, -0.5f, 0f, 0.86f, 0.86f, sp.tread, TINT_WHITE, WORLD_LIGHT, tile);
                    texBox(v, pose, 15.8f, 0.1f, 0f, 1.35f, 1.15f, 1.35f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
                    texBox(v, pose, 15.8f, 1.35f, 0f, 1.42f, 0.25f, 1.42f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
                } else if (k == 2) {
                    // Front controller axis (+Z): twin flanking portal legs leaving central 5-block walkway wide open!
                    for (int s = -1; s <= 1; s += 2) {
                        texBeam(v, pose, 14.2f, 5.2f, s * 1.15f, 15.4f, -0.5f, s * 3.15f, 0.64f, 0.64f, sp.tread, TINT_WHITE, WORLD_LIGHT, tile);
                        texBox(v, pose, 15.5f, 0.1f, s * 3.25f, 1.05f, 1.15f, 1.05f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
                        texBox(v, pose, 15.5f, 1.32f, s * 3.25f, 1.12f, 0.22f, 1.12f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
                    }
                }
            } finally {
                pose.popPose();
            }
        }
    }

    // =========================================================================
    // ZONE 3: 4 GROUNDED FLANKING CRYO-COOLING RADIATOR PYLONS (r = 17.5, y = 0 .. 22)
    // =========================================================================

    private static void renderCryoRadiatorPylons(PoseStack pose, VertexConsumer v, Sprites sp,
                                                 CoreDetail lod, int emit, float tile) {
        for (int p = 0; p < FUSION_PYLON_COUNT; p++) {
            pose.pushPose();
            try {
                // 4 diagonal axes (45, 135, 225, 315 deg) anchoring the 38-block tokamak solidly to the plaza
                pose.mulPose(Axis.YP.rotationDegrees(-(p * 90f + 45f)));

                // 1) Heavy stepped ceramic-titanium foundation foot (extends to y = -1.0 for flush grounding)
                texBox(v, pose, FUSION_PYLON_R, 0.25f, 0f, 2.25f, 1.25f, 2.35f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texFrustumY(v, pose, FUSION_PYLON_R, 2.75f, 0f, 2.05f, 2.15f, 1.65f, 1.85f, 1.25f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texBox(v, pose, FUSION_PYLON_R, 4.15f, 0f, 1.82f, 0.34f, 1.98f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);

                // Heavy twin foundation struts locking pylon foot into the lower stabilizer ring (r=14.2, y=5.4)
                for (int s = -1; s <= 1; s += 2) {
                    texStrut(v, pose, FUSION_PYLON_R - 0.8f, 1.8f, s * 1.15f, 14.2f, 5.4f, s * 0.85f,
                        0.46f, sp.rib, TINT_TITAN, WORLD_LIGHT, 2.2f);
                }

                // 2) Tall louvered cryo-coolant heat-exchanger radiator stack (y = 4.5 .. 19.5)
                texBox(v, pose, FUSION_PYLON_R, 12.0f, 0f, 1.15f, 7.5f, 1.48f, sp.louver, TINT_WHITE, WORLD_LIGHT, 1.8f);
                // Twin armored ceramic flanking pylon spines
                for (int s = -1; s <= 1; s += 2) {
                    texBox(v, pose, FUSION_PYLON_R + 0.15f, 12.0f, s * 1.62f, 1.38f, 7.6f, 0.48f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
                }
                // Three safety-orange cryo-coolant manifold collector bands (y = 8, 13, 18)
                for (int bi = 0; bi < PYLON_BAND_YS.length; bi++) {
                    float by = PYLON_BAND_YS[bi];
                    texBox(v, pose, FUSION_PYLON_R + 0.15f, by, 0f, 1.56f, 0.42f, 2.18f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
                }
                // Heavy horizontal cryo-coolant transfer bridge locking into the diagonal D-coil outer yoke
                texBeam(v, pose, 16.5f, 20.6f, 0f, FUSION_PYLON_R, 19.6f, 0f, 0.62f, 0.56f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
                if (lod != DISTANT) {
                    texBox(v, pose, FUSION_PYLON_R + 1.58f, 12.0f, 0f, 0.08f, 2.65f, 0.85f, sp.panelClean, TINT_WHITE, emit, 1.8f);
                }

                // 3) Crowning exhaust shroud hood & telemetry mast to y = 22.0
                texFrustumY(v, pose, FUSION_PYLON_R, 20.45f, 0f, 1.55f, 2.02f, 1.05f, 1.45f, 0.95f, sp.cap, TINT_WHITE, WORLD_LIGHT, 1.8f);
                texBox(v, pose, FUSION_PYLON_R, 21.55f, 0f, 0.95f, 0.28f, 1.32f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.6f);
                texBox(v, pose, FUSION_PYLON_R, 21.90f, 0f, 0.34f, 0.22f, 0.34f, sp.guide, TINT_WHITE, emit, 1.2f);
            } finally {
                pose.popPose();
            }
        }
    }

    // =========================================================================
    // ZONE 4: COLOSSAL DOUBLE-LAYER HELICAL PLASMA TORUS & DIAGNOSTIC FX
    // =========================================================================

    private static void renderPlasmaAndDiagnostics(PoseStack pose, VertexConsumer vc, CoreDetail lod, float time) {
        float pulse = 0.86f + 0.14f * Mth.sin(time * (Mth.TWO_PI / 60f));
        Circle pc = lod == NEAR ? C48 : (lod == MEDIUM ? C24 : C12);
        int sides = lod == NEAR ? 8 : (lod == MEDIUM ? 6 : 4);

        // 1) Elevated 26-Block-Diameter Superheated Double-Layer Helical Plasma Torus (y = 15.5, r = 11.5)
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees((time * 1.0f) % 360f));
            Matrix4f pm = pose.last().pose();
            // Incandescent ice-white core filament (rTube = 0.42)
            plasmaTube(vc, pm, pc, FUSION_TORUS_R, 0.42f, FUSION_TORUS_Y, sides, SNOW, (int) (238 * pulse));
            // Luminous cyan plasma mantle (rTube = 0.92)
            plasmaTube(vc, pm, pc, FUSION_TORUS_R, 0.92f, FUSION_TORUS_Y, sides, CYAN, (int) (144 * pulse));
            if (lod != DISTANT) {
                // Outer deep-blue magnetic plasma sheath (rTube = 1.48 => 26-block outer diameter!)
                plasmaTube(vc, pm, pc, FUSION_TORUS_R, 1.48f, FUSION_TORUS_Y, sides, DEEP_BLUE, (int) (68 * pulse));
                // 2 Counter-spiraling helical plasma ribbons threading smoothly through all 8 giant D-coil arches
                int steps = lod == NEAR ? 128 : 64;
                float hPhase = time * (Mth.TWO_PI / 90f);
                helicalRibbon(vc, pm, FUSION_TORUS_R, 1.62f,  8, steps,  hPhase,          FUSION_TORUS_Y, 0.24f, ICE_WHITE, (int) (212 * pulse));
                helicalRibbon(vc, pm, FUSION_TORUS_R, 1.62f, -8, steps, -hPhase + Mth.PI, FUSION_TORUS_Y, 0.20f, CYAN,      (int) (182 * pulse));
            }
        } finally {
            pose.popPose();
        }

        // 2) Crowning Cyan Plasma Condenser Halo (y = 40.8, r = 5.4) + rising solenoid flux pulses
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(-(time * 1.5f) % 360f));
            Matrix4f cm = pose.last().pose();
            Circle hc = lod == NEAR ? C32 : (lod == MEDIUM ? C16 : C12);
            plasmaTube(vc, cm, hc, 4.95f, 0.16f, 40.80f, 4, ICE_WHITE, (int) (220 * pulse));
            plasmaTube(vc, cm, hc, 4.95f, 0.38f, 40.80f, 4, CYAN, (int) (126 * pulse));
            strip(vc, cm, hc, 3.6f, 5.2f, 41.25f, 41.95f, CYAN, (int) (92 * pulse), DEEP_BLUE, 0);
        } finally {
            pose.popPose();
        }

        // 3) Crisp lower ignition plasma ring inside the physical y = 3.0, r = 2.15 core cavity
        if (lod != DISTANT) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees((time * 2.0f) % 360f));
                Matrix4f lm = pose.last().pose();
                Circle lc = lod == NEAR ? C32 : C16;
                plasmaTube(vc, lm, lc, 2.15f, 0.095f, 3.0f, 6, SNOW, (int) (232 * pulse));
                plasmaTube(vc, lm, lc, 2.15f, 0.195f, 3.0f, 6, CYAN, (int) (145 * pulse));
                if (lod == NEAR) {
                    plasmaTube(vc, lm, lc, 2.15f, 0.295f, 3.0f, 4, DEEP_BLUE, (int) (72 * pulse));
                    helicalRibbon(vc, lm, 2.15f, 0.31f, 6, 72, time * (Mth.TWO_PI / 72f), 3.0f, 0.048f, ICE_WHITE, (int) (198 * pulse));
                }
            } finally {
                pose.popPose();
            }
        }

        // 4) Wave-cycling cyan/ice-white/amber diagnostic status bars across all 8 giant D-coil arches + solenoid pulses
        if (lod != DISTANT) {
            float waveIdx = (time * (8.0f / 60f)) % 8.0f;
            for (int k = 0; k < FUSION_COIL_COUNT; k++) {
                float dist = Math.abs(k - waveIdx);
                float wrap = Math.min(dist, 8.0f - dist);
                float hit = Mth.clamp(1.0f - wrap * 0.45f, 0f, 1f);
                int stripRgb = hit > 0.38f ? (hit > 0.78f ? SNOW : CYAN) : AMBER;
                int alpha = (int) (112 + 138 * hit);

                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-k * 45f));
                    Matrix4f dm = pose.last().pose();
                    // Outer equatorial diagnostic status bar cleanly proud of the r=18.2 yoke
                    flatBox(vc, dm, 19.62f, 15.50f, 0f, 0.06f, 0.85f, 0.48f, stripRgb, alpha);
                    // Inward magnetic field emitter slit projecting glow onto the elevated plasma torus
                    flatBox(vc, dm, 16.92f, 15.50f, 0f, 0.08f, 1.05f, 0.34f, hit > 0.38f ? ICE_WHITE : GOLD, (int) (135 + 108 * hit));
                    // Upper D-coil crest diagnostic beacon bar at (r=13.4, y=28.02)
                    flatBox(vc, dm, 13.40f, 28.05f, 0f, 0.78f, 0.12f, 0.54f, stripRgb, alpha);
                    // Lower knee status accent at (r=14.2, y=7.46)
                    flatBox(vc, dm, 14.20f, 7.46f, 0f, 0.65f, 0.08f, 0.45f, hit > 0.45f ? CYAN : ORANGE_BRIGHT, (int) (110 + 115 * hit));
                } finally {
                    pose.popPose();
                }
            }

            // Rising energy pulses along the 4 central solenoid spine channels (y = 10 .. 38)
            float liftPhase = (time % 45f) / 45f;
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                    Matrix4f sm = pose.last().pose();
                    for (int p = 0; p < 3; p++) {
                        float u = (liftPhase + p / 3.0f) % 1.0f;
                        float py = 10.5f + u * 27.0f;
                        int a = (int) (220 * Mth.sin(u * Mth.PI));
                        flatBox(vc, sm, 3.82f, py, 0f, 0.10f, 1.35f, 0.24f, ICE_WHITE, a);
                    }
                } finally {
                    pose.popPose();
                }
            }

            // 4 Cryo-Radiator Pylon top aviation beacons at (r = 17.5, y = 22.25)
            float strobe = 0.55f + 0.45f * Mth.sin(time * (Mth.TWO_PI / 40f));
            for (int p = 0; p < FUSION_PYLON_COUNT; p++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-(p * 90f + 45f)));
                    Matrix4f pm = pose.last().pose();
                    flatBox(vc, pm, FUSION_PYLON_R, FUSION_PYLON_TOP_Y + 0.22f, 0f, 0.32f, 0.26f, 0.32f,
                        p % 2 == 0 ? CYAN : ORANGE_BRIGHT, (int) (235 * strobe));
                } finally {
                    pose.popPose();
                }
            }
        }
    }
}
