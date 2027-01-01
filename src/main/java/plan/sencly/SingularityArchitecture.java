package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import plan.sencly.multiblock.CoreDetail;
import plan.sencly.multiblock.LandmarkModules;
import plan.sencly.multiblock.LandmarkShapes;
import static plan.sencly.AtlasArchitecture.*;
import static plan.sencly.MegastructureDetail.*;
import static plan.sencly.multiblock.CoreDetail.*;

/**
 * Pure client-side, zero-Mixin world-tiled block-atlas 3D architecture and elevated relativistic
 * singularity engine for Sencly's Monumental Gravitational Singularity Accelerator
 * (~114 blocks tall x 86-block span, 73-block vertical accelerator ring centered at y = 56).
 *
 * Uses shared AtlasArchitecture block-atlas sprites and real world sky-light shading so the entire
 * monumental superstructure seamlessly matches physical ground blocks and ElevatorArchitecture across
 * Day, Sunset, Midnight, Rain, and Sencly-Aero-Shaders.
 */
final class SingularityArchitecture {
    private SingularityArchitecture() {}

    // Monumental architectural dimensions (ground-level plinth center = (0, 0, 0), +Z into ring)
    static final float PLINTH_TOP_Y = 20.0f;
    static final float CHAMBER_Y = LandmarkShapes.RING_Y + 0.5f;
    static final float CORE_Y = 56.0f;
    static final float RING_INNER_R = 29.5f;
    static final float RING_MID_R = 32.8f;
    static final float RING_OUTER_R = 36.5f;
    static final float RING_HALF_THICKNESS = 3.75f; // 7.5-block architectural ring thickness
    static final float CROWN_TOP_Y = 114.0f;
    static final float BUTTRESS_X = 38.5f;
    static final float BUTTRESS_OUTER_X = 43.0f;    // 86-block total lateral wingspan
    static final float BUTTRESS_TOP_Y = 74.0f;

    // Elevated relativistic singularity & containment field dimensions
    static final float HORIZON = 6.2f;              // 12.4-block diameter pitch-black event horizon
    static final float LENS_INNER_R = 6.25f;
    static final float LENS_OUTER_R = 11.8f;
    static final float DISK_INNER_R = 7.8f;
    static final float DISK_OUTER_R = 24.8f;        // ~50-block-wide 5-band relativistic accretion disc
    static final float DISK_TILT_DEG = 18.0f;
    static final float JET_LENGTH = 85.0f;          // 170-block twin polar jets (upper tip y = 136.8+)
    static final float[] GIMBAL_RADII = { 19.5f, 23.5f, 27.2f };
    static final float[] GIMBAL_TILTS = { 38.0f, -54.0f, 76.0f };

    // Companion calibration obelisk spires (rising off physical 7-block obelisks at x = +-16, z = 0)
    static final float OBELISK_BASE_X = 16.0f;
    static final float OBELISK_SPIRE_BASE_Y = 6.0f;
    static final float OBELISK_SPIRE_TOP_Y = 26.5f;
    static final float OBELISK_TIP_X_OFFSET = 7.5f; // sweeps outward to x = +-23.5 to clear colossal ring

    // 5 Keplerian shearing plasma bands; every speed * 20 is an exact integer for seamless 7200-tick wrap.
    static final float[] DISK_EDGES = { 7.8f, 9.6f, 12.2f, 15.8f, 20.2f, 24.8f };
    static final float[] DISK_SPIN = { 2.40f, 1.85f, 1.30f, 0.85f, 0.55f };
    private static final int[] DISK_BAND_RGB = { SOLAR_WHITE, 0xFFE08A, 0xFF9C2E, 0x58E0FF, 0x7266FF, 0x4430CF };
    private static final int[] DISK_OPACITY = { 255, 242, 214, 168, 110, 0 };

    private static final float[] BUTTRESS_DECKS = { 26.0f, 44.0f, 58.0f };
    private static final float[] CROWN_BRIDGE_YS = { 97.6f, 106.4f };
    private static final float[] SIPHON_COLLAR_YS = { 15.6f, 18.6f };

    // Pre-allocated render-thread scratch objects for zero-allocation camera-aligned lensing.
    private static final Vector3f LENS_EYE = new Vector3f();
    private static final Quaternionf LENS_ROT = new Quaternionf();

    /** Pure-math horizontal tip X for a companion obelisk socket at local X (x = +-16 -> +-23.5). */
    static float obeliskTipX(int socketLocalX) {
        int s = Integer.signum(socketLocalX);
        return s == 0 ? 0f : socketLocalX + s * OBELISK_TIP_X_OFFSET;
    }

    /** Pure-math upper polar jet altitude in local coordinates above ground plinth y = 0. */
    static float jetUpperTipY() {
        return CORE_Y + JET_LENGTH * (float) Math.cos(Math.toRadians(DISK_TILT_DEG));
    }

    /** Pure-math radial distance from singularity center (0, CORE_Y) to companion obelisk spire tip. */
    static float obeliskTipRadiusFromCore() {
        float dx = OBELISK_BASE_X + OBELISK_TIP_X_OFFSET;
        float dy = CORE_Y - OBELISK_SPIRE_TOP_Y;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static Circle circle(CoreDetail lod) {
        return lod == NEAR ? C48 : lod == MEDIUM ? C24 : C12;
    }

    /**
     * Renders the entire facing-aligned monumental Singularity Calibration Ring superstructure,
     * twin flanking buttress anchor towers, polar collector crown, lower siphon nexus, elevated
     * singularity core/disc/gimbals/emitters/jets, and companion calibration obelisk spires.
     *
     * Origin (0, 0, 0) is the ground-level center of the 23x23x20 physical plinth, with local +Z
     * facing into the ring and local +-X spanning left/right across the vertical ring.
     */
    static void renderSuperstructure(PoseStack pose, MultiBufferSource buffers, CoreDetail lod,
                                     float t, boolean active, int syncedModules) {
        var sp = new Sprites();
        VertexConsumer atlas = solidBuffer(buffers);
        float tile = lod == NEAR ? 2.4f : (lod == MEDIUM ? 3.4f : 5.2f);

        // 1) World-lit block-atlas architectural superstructure (Zones 1, 2, 3, 4 solid, 6 solid)
        //    Always visible once formed, matching Space Elevator's persistent monumental presence.
        renderBaseCradle(pose, atlas, sp, lod, WORLD_LIGHT, FULL_BRIGHT, tile, active);
        renderButtressTowers(pose, atlas, sp, lod, WORLD_LIGHT, FULL_BRIGHT, tile, active);
        renderColossalRing(pose, atlas, sp, lod, WORLD_LIGHT, FULL_BRIGHT, tile, active);
        renderPolarCrown(pose, atlas, sp, lod, WORLD_LIGHT, FULL_BRIGHT, tile, active);
        renderLowerSiphonFrame(pose, atlas, sp, lod, WORLD_LIGHT, FULL_BRIGHT, tile, active);
        if (syncedModules != 0) {
            renderObeliskSpiresSolid(pose, atlas, sp, lod, WORLD_LIGHT, FULL_BRIGHT, tile, active, syncedModules);
        }

        // 2) Directional-shaded SOLID pass: 4 axial emitter cannons (always) + event horizon & gimbals (active)
        VertexConsumer body = buffers.getBuffer(SOLID);
        pose.pushPose();
        try {
            pose.translate(0.0, CORE_Y, 0.0);
            if (lod != DISTANT) {
                renderEmitterCannonsSolid(pose, body, lod);
            }
            if (active) {
                renderEventHorizon(pose, body, lod);
                if (lod != DISTANT) {
                    renderGimbalsSolid(pose, body, lod, t);
                }
            }
        } finally { pose.popPose(); }

        if (!active) return;

        // 3) Translucent PLASMA pass: 50-block-wide 5-band tilted Relativistic Accretion Disc
        //    (Submitted before LandmarkRenderer calls renderLensing on PLASMA so the Einstein halo
        //    wraps cleanly over foreground accretion bands!)
        VertexConsumer plasma = buffers.getBuffer(PLASMA);
        pose.pushPose();
        try {
            pose.translate(0.0, CORE_Y, 0.0);
            pose.mulPose(Axis.XP.rotationDegrees(DISK_TILT_DEG));
            renderAccretionDisk(pose, plasma, lod, t);
        } finally { pose.popPose(); }

        // 4) Additive LIGHT pass: jets, gimbals, emitter beams, containment lattice, siphon & beacons
        VertexConsumer glow = buffers.getBuffer(LIGHT);
        renderArchitecturalBeacons(pose, glow, lod, t);
        renderLowerSiphonGlow(pose, glow, lod, t);
        if (syncedModules != 0 && lod != DISTANT) {
            renderObeliskSpiresGlow(pose, glow, lod, t, syncedModules);
        }

        pose.pushPose();
        try {
            pose.translate(0.0, CORE_Y, 0.0);
            pose.pushPose();
            try {
                pose.mulPose(Axis.XP.rotationDegrees(DISK_TILT_DEG));
                renderRelativisticJets(glow, pose.last().pose(), lod, t);
            } finally { pose.popPose(); }

            if (lod != DISTANT) {
                renderGimbalsGlow(pose, glow, lod, t);
                renderEmitterCannonsGlow(pose, glow, lod, t);
                renderContainmentField(pose, glow, lod, t);
            }
        } finally { pose.popPose(); }
    }

    /**
     * World-space camera-aligned Einstein Gravitational Lensing Halo centered at (at.x+0.5, at.y+CORE_Y, at.z+0.5).
     * Must be invoked AFTER facing rotation is popped (world space) and AFTER renderAccretionDisk
     * on the same PLASMA buffer so the lensed photon ring wraps cleanly over bright foreground bands.
     */
    static void renderLensing(PoseStack pose, VertexConsumer v, Camera camera, BlockPos at,
                              CoreDetail lod, float t) {
        var p = camera.getPosition();
        float ex = (float) (p.x - (at.getX() + 0.5));
        float ey = (float) (p.y - (at.getY() + CORE_Y));
        float ez = (float) (p.z - (at.getZ() + 0.5));
        float range = Mth.sqrt(ex * ex + ey * ey + ez * ez);
        if (range <= HORIZON + 0.05f) return;

        pose.pushPose();
        try {
            pose.translate(0.0, CORE_Y, 0.0);
            LENS_EYE.set(ex, ey, ez);
            camera.rotation().transformInverse(LENS_EYE).normalize();
            pose.mulPose(camera.rotation());
            LENS_ROT.rotationTo(0f, 0f, 1f, LENS_EYE.x, LENS_EYE.y, LENS_EYE.z);
            pose.mulPose(LENS_ROT);
            // Exact tangent-horizon shift so the halo circle tracks the sphere silhouette at any angle/range.
            double shift = (HORIZON * HORIZON) / (range + Math.sqrt(range * range - HORIZON * HORIZON));
            pose.translate(0.0, 0.0, shift);
            pose.mulPose(Axis.XP.rotationDegrees(90f));
            var m = pose.last().pose();

            Circle c = lod == DISTANT ? C24 : circle(lod);
            int pulse = (int) (124 + 18 * Mth.sin(t * Mth.TWO_PI / 60f));
            // Razor-crisp incandescent white photon ring hugging the 12.4-block event horizon
            strip(v, m, c, LENS_INNER_R, 6.58f, 0f, 0f, SOLAR_WHITE, 255, SOLAR_WHITE, 252);
            // Luminous white-gold inner Einstein arc
            strip(v, m, c, 6.58f, 7.45f, 0f, 0f, SOLAR_WHITE, 236, 0xFFD276, pulse);
            // Sweeping golden gravitational halo fading softly outward
            strip(v, m, c, 7.45f, 9.85f, 0f, 0f, GOLD, pulse, GOLD, 0);
            if (lod == NEAR) {
                // Secondary sharp lensed photon echo ring & outer gravitational corona up to r = 11.8
                strip(v, m, c, 7.72f, 7.90f, 0f, 0f, SOLAR_WHITE, 114, GOLD, 58);
                strip(v, m, c, 8.20f, LENS_OUTER_R, 0f, 0f, GOLD, 42, GOLD, 0);
                for (int i = 0; i < c.count; i++) {
                    int amp = (int) (96 + 74 * c.z[i] * c.z[i] + 32 * Mth.cos(0.07f * t + i * Mth.TWO_PI * 3f / c.count));
                    segment(v, m, c, i, 7.36f, 7.56f, 0f, 0f, GOLD, amp, SOLAR_WHITE, amp / 3);
                    segment(v, m, c, i, 8.05f, 8.42f, 0f, 0f, GOLD, amp / 3, GOLD, 0);
                }
            }
        } finally { pose.popPose(); }
    }

    // =========================================================================
    // ZONE 1A: SEAMLESS BASE CRADLE RISING OFF THE PHYSICAL 23x23x20 PLINTH
    // =========================================================================

    private static void renderBaseCradle(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                         int light, int emit, float tile, boolean active) {
        // 4 massive stepped ceramic-titanium corner transition piers rising off the y=16 plinth shoulders
        // and heavy angled haunch girders bridging smoothly up into the lower colossal ring cradle (y=18..28).
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                // Lower wide dark-titanium shoe seating cleanly on physical y=16 shoulder
                texBox(v, pose, sx * 7.6f, 18.2f, sz * 4.4f, 1.55f, 2.2f, 1.45f, sp.tread, TINT_WHITE, light, 2.0f);
                texBox(v, pose, sx * 7.8f, 18.4f, sz * 4.55f, 1.32f, 1.75f, 1.25f, sp.cap, TINT_WHITE, light, 2.0f);
                texBox(v, pose, sx * 7.7f, 20.6f, sz * 4.45f, 1.62f, 0.34f, 1.52f, sp.ceramic, TINT_ORANGE, light, 2.0f);

                // Stepped upper cradle knee transitioning from plinth into lower ring flanks
                texBox(v, pose, sx * 9.8f, 22.8f, sz * 3.4f, 1.65f, 2.1f, 1.15f, sp.cap, TINT_WHITE, light, 2.2f);
                texBox(v, pose, sx * 9.8f, 25.05f, sz * 3.4f, 1.72f, 0.28f, 1.22f, sp.ceramic, TINT_ORANGE, light, 2.0f);

                // Heavy angled haunch girders locking physical plinth shoulders directly into lower ring arc
                texBeam(v, pose, sx * 7.4f, 17.8f, sz * 4.2f, sx * 15.2f, 25.6f, sz * 2.9f, 0.92f, 0.82f, sp.rib, TINT_TITAN, light, tile);
                texBeam(v, pose, sx * 8.1f, 17.4f, sz * 4.6f, sx * 15.8f, 25.1f, sz * 3.3f, 0.48f, 0.48f, sp.cap, TINT_WHITE, light, tile);
                if (lod != DISTANT) {
                    // Secondary diagonal transfer brace locking into lower-mid ring keel
                    texStrut(v, pose, sx * 9.6f, 16.5f, sz * 5.6f, sx * 12.6f, 23.6f, sz * 3.1f, 0.42f, sp.tread, TINT_WHITE, light, 2.2f);
                }
            }

            // Left & Right Cardinal Saddle Piers seated cleanly onto physical (sx*6, y=20, z=0) crown beacons
            texBox(v, pose, sx * 6.2f, 21.8f, 0f, 1.45f, 1.85f, 3.25f, sp.tread, TINT_WHITE, light, 2.0f);
            texBox(v, pose, sx * 6.45f, 22.1f, 0f, 1.22f, 1.35f, 3.48f, sp.cap, TINT_WHITE, light, 2.0f);
            texBox(v, pose, sx * 6.35f, 23.65f, 0f, 1.52f, 0.28f, 3.56f, sp.ceramic, TINT_ORANGE, light, 2.0f);
        }

        // Front & Rear Cardinal Flying Buttress Arches rising off physical (0, y=20, sz*6) crowns
        for (int sz = -1; sz <= 1; sz += 2) {
            texBox(v, pose, 0f, 21.1f, sz * 6.2f, 2.35f, 1.15f, 1.25f, sp.tread, TINT_WHITE, light, 2.0f);
            texBox(v, pose, 0f, 22.4f, sz * 6.2f, 2.15f, 0.30f, 1.32f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            for (int sx = -1; sx <= 1; sx += 2) {
                texBeam(v, pose, sx * 1.65f, 21.2f, sz * 6.1f, sx * 2.85f, 25.4f, sz * 3.45f, 0.56f, 0.52f, sp.cap, TINT_WHITE, light, 2.0f);
                if (lod != DISTANT) {
                    texStrut(v, pose, sx * 1.55f, 17.8f, sz * 7.8f, sx * 2.75f, 24.4f, sz * 3.55f, 0.34f, sp.rib, TINT_TITAN, light, 2.0f);
                }
            }
        }

        // Lower Ring Siphon Coupling Collar underneath the 270 deg bottom apex (y = 20.6 .. 25.8)
        for (int sz = -1; sz <= 1; sz += 2) {
            texBox(v, pose, 0f, 22.6f, sz * 3.35f, 4.45f, 2.35f, 0.72f, sp.tread, TINT_WHITE, light, 2.2f);
            texBox(v, pose, 0f, 22.8f, sz * 3.92f, 3.85f, 1.65f, 0.32f, sp.cap, TINT_WHITE, light, 2.2f);
            texBox(v, pose, 0f, 21.15f, sz * 4.18f, 3.45f, 0.28f, 0.16f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            if (lod == NEAR) {
                texBox(v, pose, 0f, 22.85f, sz * 4.28f, 1.85f, 0.85f, 0.08f, sp.panelClean, TINT_WHITE, active ? emit : light, 1.8f);
            }
        }
    }

    // =========================================================================
    // ZONE 1B: TWIN FLANKING HEAVY INDUSTRIAL SUPPORT BUTTRESS TOWERS
    //          (x = +-38.5, outer span +-43.0 = 86 blocks, y = 0 .. 74)
    // =========================================================================

    // x, elevation, depth. The outer rib bows away from the spine then
    // curls over the trunnion. The lower chord meets the 240/300 degree pods.
    private static final float[][] YOKE = {
        {40, 4, 4}, {45, 17, 6}, {48, 34, 8}, {46, 47, 7}, {39, 56, 5},
        {37, 65, 4}, {31, 74, 3}, {23, 82, 2}
    };

    private static void renderCradle(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                     float sx, int light, int lamp, float tile) {
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 1; i < YOKE.length; i++) {
                float[] a = YOKE[i-1], b = YOKE[i];
                float x = sx*a[0], y = a[1], z = side*a[2];
                float u = sx*b[0], h = b[1], w = side*b[2];
                float width = i < 5 ? 1.8f : 1.32f;
                texBeam(v,pose,x,y,z,u,h,w, width,width,sp.tread,TINT_WHITE,light,tile);
                texBeam(v,pose,x,y,z+side*width,u,h,w+side*width,0.55f,width*0.84f,
                        sp.cap,TINT_IVORY,light,tile);
                boolean joint = i == 2 || i == 4;
                texBox(v,pose,u,h,w,width+0.18f,width,width+0.62f,
                        sp.ceramic,joint ? TINT_ORANGE : TINT_IVORY,light,tile);
                if (lod == DISTANT) continue;
                texBox(v,pose,u,h,w+side*(width+0.65f),width*0.76f,width*0.74f,0.16f,
                        sp.louver,TINT_WHITE,light,tile);
                if (joint) {
                    texBox(v,pose,u,h,w+side*(width+0.87f),width*0.55f,0.19f,0.1f,
                            sp.guide,TINT_WHITE,lamp,tile);
                    texStrut(v,pose,u,h,w,39*sx,h-8,side*3,0.58f,sp.rib,TINT_TITAN,light,tile);
                }
            }
            texBeam(v,pose,39*sx,5,4*side,18*sx,26,3*side,1.28f,1.45f,sp.cap,TINT_IVORY,light,tile);
            texStrut(v,pose,39*sx,8,4*side,19*sx,28,3*side,0.51f,sp.rib,TINT_WHITE,light,tile);
        }
    }

    private static void renderButtressTowers(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                             int light, int emit, float tile, boolean active) {
        for (int side = -1; side <= 1; side += 2) {
            float sx = side;

            // 1) Broad heavy ground anchor plinth pad (x = 35.0 .. 43.4, y = 0 .. 5.4)
            texBox(v, pose, sx * 39.2f, 1.6f, 0f, 4.2f, 1.6f, 5.6f, sp.tread, TINT_WHITE, light, tile);
            texBox(v, pose, sx * 39.0f, 3.8f, 0f, 3.65f, 0.95f, 5.05f, sp.cap, TINT_WHITE, light, tile);
            texBox(v, pose, sx * 39.0f, 4.95f, 0f, 3.78f, 0.32f, 5.18f, sp.ceramic, TINT_ORANGE, light, 2.2f);

            // 2) Splayed Armored A-Frame Anchor Legs (y = 1.5 .. 56.0)
            for (int sz = -1; sz <= 1; sz += 2) {
                // Outer splayed leg: x = +-42.5 at ground -> +-39.6 at y=56
                texBeam(v, pose, sx * 42.5f, 1.5f, sz * 4.4f, sx * 39.6f, 56.0f, sz * 2.75f, 0.96f, 0.96f, sp.tread, TINT_WHITE, light, tile);
                texBeam(v, pose, sx * 43.0f, 1.5f, sz * 4.65f, sx * 40.15f, 56.0f, sz * 2.95f, 0.52f, 0.62f, sp.cap, TINT_WHITE, light, tile);
                // Inner splayed leg: x = +-35.2 at ground -> +-37.4 at y=52 (clears colossal ring cleanly!)
                texBeam(v, pose, sx * 35.2f, 1.5f, sz * 4.4f, sx * 37.4f, 52.0f, sz * 2.75f, 0.86f, 0.86f, sp.rib, TINT_TITAN, light, tile);
                texBeam(v, pose, sx * 34.8f, 1.5f, sz * 4.60f, sx * 37.0f, 52.0f, sz * 2.92f, 0.44f, 0.52f, sp.cap, TINT_IVORY, light, tile);
            }

            // 3) Central Armored Ceramic-Titanium Pylon Spine & Recessed Louvered Cooling Bays (y = 5 .. 63)
            texBox(v, pose, sx * BUTTRESS_X, 34.0f, 0f, 1.75f, 29.0f, 2.55f, sp.cap, TINT_WHITE, light, tile);
            for (int sz = -1; sz <= 1; sz += 2) {
                texBox(v, pose, sx * BUTTRESS_X, 34.0f, sz * 2.68f, 1.38f, 27.5f, 0.22f, sp.louver, TINT_WHITE, light, 2.0f);
            }
            // Stepped ceramic outer spine rib & dark-titanium inner core backing
            texBox(v, pose, sx * (BUTTRESS_X + 1.82f), 34.0f, 0f, 0.36f, 28.0f, 1.85f, sp.rib, TINT_TITAN, light, tile);
            texBox(v, pose, sx * (BUTTRESS_X - 1.80f), 27.0f, 0f, 0.32f, 22.0f, 1.75f, sp.tread, TINT_WHITE, light, tile);

            // 4) Vertical Safety-Orange Coolant Riser Manifolds hugging outer face (y = 5 .. 62)
            for (int sz = -1; sz <= 1; sz += 2) {
                texBox(v, pose, sx * 40.75f, 33.5f, sz * 1.35f, 0.34f, 28.5f, 0.34f, sp.rib, TINT_DARK, light, 2.2f);
                texBox(v, pose, sx * 41.05f, 33.5f, sz * 1.35f, 0.18f, 28.0f, 0.22f, sp.ceramic, TINT_ORANGE, light, 2.4f);
            }
            if (lod != DISTANT) {
                for (float y = 10f; y <= 60f; y += 6f) {
                    texBox(v, pose, sx * 40.85f, y, 0f, 0.44f, 0.34f, 1.95f, sp.ceramic, TINT_ORANGE, light, 1.8f);
                }
            }

            // Paired load paths from the footing to the magnetic bearing.
            renderCradle(pose, v, sp, lod, sx, light, active ? emit : light, tile);

            // 6) Three Cantilevered Maintenance Catwalk Decks (y = 26, 44, 58)
            for (int di = 0; di < BUTTRESS_DECKS.length; di++) {
                float dy = BUTTRESS_DECKS[di];
                texBox(v, pose, sx * 39.2f, dy, 0f, 3.35f, 0.52f, 4.55f, sp.tread, TINT_WHITE, light, 2.2f);
                texBox(v, pose, sx * 39.2f, dy + 0.72f, 0f, 3.45f, 0.32f, 4.65f, sp.cap, TINT_WHITE, light, 2.2f);
                texBox(v, pose, sx * 39.2f, dy + 1.12f, 0f, 3.52f, 0.18f, 4.72f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                if (lod != DISTANT) {
                    // Underside deck cantilever support gussets
                    for (int sz = -1; sz <= 1; sz += 2) {
                        texStrut(v, pose, sx * 39.0f, dy - 3.6f, sz * 2.4f, sx * 39.4f, dy - 0.4f, sz * 4.35f, 0.30f, sp.rib, TINT_TITAN, light, 2.0f);
                    }
                    // Compact telemetry control cabin on y=44 & y=58 outer catwalk decks
                    if (di >= 1) {
                        texBox(v, pose, sx * 41.25f, dy + 2.05f, 0f, 1.15f, 1.15f, 2.25f, sp.cap, TINT_WHITE, light, 1.8f);
                        texBox(v, pose, sx * 42.44f, dy + 2.10f, 0f, 0.08f, 0.75f, 1.65f, sp.glass, TINT_GLASS, active ? emit : light, 1.5f);
                        texBox(v, pose, sx * 41.25f, dy + 3.30f, 0f, 1.24f, 0.22f, 2.35f, sp.tread, TINT_WHITE, light, 1.8f);
                    }
                }
            }

            // 7) Massive Horizontal Equatorial Trunnion Axle Housing locking into +-X ring equator (x = +-35.5, y = 56)
            texBox(v, pose, sx * 36.7f, CORE_Y, 0f, 2.35f, 3.35f, 3.85f, sp.tread, TINT_WHITE, light, 2.2f);
            texBox(v, pose, sx * 36.8f, CORE_Y, 0f, 1.85f, 3.78f, 3.35f, sp.cap, TINT_WHITE, light, 2.2f);
            // Double safety-orange hydraulic shock-absorber collars clamping the trunnion axle
            texBox(v, pose, sx * 35.45f, CORE_Y, 0f, 0.42f, 3.92f, 3.62f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            texBox(v, pose, sx * 38.10f, CORE_Y, 0f, 0.42f, 3.92f, 3.62f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            // Recessed cyan magnetic bearing alignment strip on front & rear of trunnion
            for (int sz = -1; sz <= 1; sz += 2) {
                texBox(v, pose, sx * 36.75f, CORE_Y, sz * 3.90f, 1.35f, 0.42f, 0.08f, sp.guide, TINT_WHITE, active ? emit : light, 1.6f);
            }
            // Heavy diagonal load-transfer haunch struts bracing tower shaft into trunnion cradle
            for (int sz = -1; sz <= 1; sz += 2) {
                texBeam(v, pose, sx * 38.8f, 45.2f, sz * 2.45f, sx * 35.6f, 52.8f, sz * 2.85f, 0.65f, 0.58f, sp.rib, TINT_TITAN, light, 2.2f);
                texBeam(v, pose, sx * 38.8f, 64.2f, sz * 2.25f, sx * 35.6f, 59.2f, sz * 2.75f, 0.58f, 0.52f, sp.cap, TINT_WHITE, light, 2.2f);
            }

            // 8) Upper Crown Shoulder & Twin Heavy Industrial Exhaust Stacks rising to y = 74.0
            texBox(v, pose, sx * BUTTRESS_X, 63.2f, 0f, 2.45f, 1.35f, 3.65f, sp.tread, TINT_WHITE, light, 2.2f);
            texBox(v, pose, sx * BUTTRESS_X, 64.75f, 0f, 2.55f, 0.32f, 3.75f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            for (int sz = -1; sz <= 1; sz += 2) {
                float zStack = sz * 1.85f;
                texFrustumY(v, pose, sx * BUTTRESS_X, 68.8f, zStack, 1.25f, 1.25f, 0.92f, 0.92f, 4.1f, sp.cap, TINT_WHITE, light, 2.0f);
                texBox(v, pose, sx * BUTTRESS_X, 71.8f, zStack, 1.04f, 0.85f, 1.04f, sp.louver, TINT_WHITE, light, 1.5f);
                texBox(v, pose, sx * BUTTRESS_X, 73.05f, zStack, 1.12f, 0.35f, 1.12f, sp.ceramic, TINT_ORANGE, light, 1.6f);
                texBox(v, pose, sx * BUTTRESS_X, 73.70f, zStack, 0.86f, 0.30f, 0.86f, sp.tread, TINT_WHITE, light, 1.5f);
            }
        }
    }

    // =========================================================================
    // ZONE 2: COLOSSAL VERTICAL GRAVITATIONAL ACCELERATOR RING
    //         (center y = 56, inner r = 29.5, outer r = 36.5, thickness = 7.5,
    //          24-segment circular architectural ring + 12 capacitor drum pods)
    // =========================================================================

    private static void renderColossalRing(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                           int light, int emit, float tile, boolean active) {
        pose.pushPose();
        try {
            pose.translate(0.0, CORE_Y, 0.0);
            Circle ringCircle = C48;

            // 1) Multi-stratum circular architectural ring rotated into the vertical X-Y plane (z = 0)
            pose.pushPose();
            try {
                // Local +Y maps to World +Z (thickness), Local (X, Z) maps to vertical (X, -Y) plane!
                pose.mulPose(Axis.XP.rotationDegrees(90f));

                // Deep dark-titanium ribbed inner structural track (r = 29.50 .. 31.20, thickness 5.8)
                texRing(v, pose, ringCircle, 30.35f, 0f, 0.85f, 2.90f, sp.tread, TINT_WHITE, light, tile);
                // Flanking inner stiffening rib rims (r = 29.56 .. 30.24, z = +-2.90 .. +-3.46)
                for (int sz = -1; sz <= 1; sz += 2) {
                    texRing(v, pose, ringCircle, 29.90f, sz * 3.18f, 0.34f, 0.28f, sp.rib, TINT_TITAN, light, tile);
                }
                // Inner glowing plasma-cyan magnetic guide track lining the ring cavity (r = 29.44)
                texRing(v, pose, ringCircle, 29.44f, 0f, 0.06f, 0.72f, sp.guide, TINT_WHITE, active ? emit : light, 2.2f);

                // Mid heavy dark-titanium structural core spine (r = 31.20 .. 33.82, thickness 6.44)
                texRing(v, pose, ringCircle, 32.51f, 0f, 1.31f, 3.22f, sp.rib, TINT_DARK, light, tile);

                // Sculpted warm ceramic-white beveled outer armor ring (r = 33.82 .. 35.80, thickness 6.24)
                texRing(v, pose, ringCircle, 34.81f, 0f, 0.99f, 3.12f, sp.cap, TINT_WHITE, light, tile);
                // Outer beveled ceramic crown ridge (r = 35.80 .. 36.32, thickness 3.60)
                texRing(v, pose, ringCircle, 36.06f, 0f, 0.26f, 1.80f, sp.cap, TINT_WHITE, light, tile);

                // Front & rear proud sculpted warm ceramic-white side armor fascia (reaching z = +-3.75 => 7.5 thick!)
                for (int sz = -1; sz <= 1; sz += 2) {
                    texRing(v, pose, ringCircle, 33.30f, sz * 3.49f, 1.65f, 0.26f, sp.cap, TINT_IVORY, light, tile);
                    // Crisp front & rear recessed safety-orange magnetic containment raceways (z = +-3.81)
                    texRing(v, pose, ringCircle, 32.75f, sz * 3.81f, 0.42f, 0.06f, sp.ceramic, TINT_ORANGE, light, 2.4f);
                    // Secondary outer beveled safety-orange trim band
                    texRing(v, pose, ringCircle, 35.78f, sz * 3.22f, 0.16f, 0.14f, sp.ceramic, TINT_ORANGE, light, 2.4f);
                }
            } finally { pose.popPose(); }

            // 2) 12 Monumental Radial Gravitational Capacitor Drum Pods mounted every 30 deg around the ring
            for (int k = 0; k < 12; k++) {
                // At DISTANT LOD render only the 6 primary anchor pods (0, 60, 120, 180, 240, 300)
                if (lod == DISTANT && (k % 2 != 0)) continue;
                pose.pushPose();
                try {
                    pose.mulPose(Axis.ZP.rotationDegrees(k * 30f));

                    if (k == 9) {
                        // 270 deg (bottom apex): Open-throat Siphon Conduit Aperture Housing (no solid plug!)
                        for (int sy = -1; sy <= 1; sy += 2) {
                            texBox(v, pose, 33.2f, sy * 3.15f, 0f, 3.15f, 0.78f, 4.02f, sp.cap, TINT_WHITE, light, 2.2f);
                            texBox(v, pose, 33.4f, sy * 3.25f, 0f, 2.45f, 0.88f, 4.14f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                        }
                        continue;
                    }

                    // Three stepped pole shoes give each non-axial sector a
                    // distinct ceramic silhouette and a recessed instrument rail.
                    if (k % 3 != 0) {
                        for (int face = -1; face <= 1; face += 2) {
                            for (int i = 1; i <= 3; i++) {
                                float reach = 7.8f - i * 1.42f;
                                float x = 32.1f + (i-1)*1.38f;
                                texBox(v,pose,x,0,face*4.05f,0.64f,reach,0.42f,
                                        i == 2 ? sp.rib : sp.cap,TINT_WHITE,light,tile);
                                if (lod != DISTANT && i == 2) {
                                    texBox(v,pose,x,0,face*4.49f,0.22f,reach-0.35f,0.08f,
                                            sp.guide,TINT_WHITE,active ? emit : light,tile);
                                }
                            }
                        }
                    }
                    // Layered warm ceramic-white armored capacitor drum cowl (r = 30.65 .. 36.25, z = +-3.98)
                    texBox(v, pose, 33.45f, 0f, 0f, 2.80f, 2.35f, 4.64f, sp.cap, TINT_WHITE, light, 2.2f);
                    // Sculpted outer ceramic thermal cap reaching exact RING_OUTER_R = 36.50
                    texBox(v, pose, 36.28f, 0f, 0f, 0.22f, 1.75f, 3.15f, sp.tread, TINT_WHITE, light, 2.0f);

                    // Twin safety-orange inductor collars clamping inner & outer drum waists
                    texBox(v, pose, 31.65f, 0f, 0f, 0.40f, 2.58f, 4.78f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                    texBox(v, pose, 35.15f, 0f, 0f, 0.40f, 2.58f, 4.78f, sp.ceramic, TINT_ORANGE, light, 2.0f);

                    if (lod != DISTANT) {
                        // Flanking louvered deep-titanium cooling vents on tangential sides
                        for (int sy = -1; sy <= 1; sy += 2) {
                            texBox(v, pose, 33.40f, sy * 2.52f, 0f, 2.25f, 0.26f, 3.25f, sp.louver, TINT_WHITE, light, 1.6f);
                        }
                        // Front & rear recessed glowing cyan/gold phase optical bars + diagnostic panels
                        int barTint = (k % 3 == 0) ? TINT_GOLD : TINT_CYAN;
                        for (int sz = -1; sz <= 1; sz += 2) {
                            texBox(v, pose, 33.40f, 0f, sz * 4.70f, 1.15f, 0.48f, 0.08f, sp.guide, barTint, active ? emit : light, 1.6f);
                            if (lod == NEAR) {
                                texBox(v, pose, 33.40f, 1.32f, sz * 4.68f, 0.95f, 0.56f, 0.06f,
                                    k % 2 == 0 ? sp.panelClean : sp.panelDyson, TINT_WHITE, active ? emit : light, 1.6f);
                                texBox(v, pose, 33.40f, -1.32f, sz * 4.68f, 0.95f, 0.56f, 0.06f,
                                    sp.louver, TINT_WHITE, light, 1.6f);
                            }
                        }
                    }
                } finally { pose.popPose(); }
            }
        } finally { pose.popPose(); }
    }

    // =========================================================================
    // ZONE 3: TOWERING TWIN-PYLON POLAR GRAVITATIONAL COLLECTOR CROWN (y = 92 .. 114)
    // =========================================================================

    private static void renderPolarCrown(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                         int light, int emit, float tile, boolean active) {
        for (int side = -1; side <= 1; side += 2) {
            float sx = side;

            // Lower shoulder saddle locking directly onto the top arc of the colossal ring (x = +-7.6, y = 90.5..96.2)
            texBox(v, pose, sx * 7.6f, 93.2f, 0f, 2.55f, 2.85f, 3.65f, sp.tread, TINT_WHITE, light, 2.2f);
            texBox(v, pose, sx * 7.6f, 93.4f, 0f, 2.25f, 2.15f, 3.92f, sp.cap, TINT_WHITE, light, 2.2f);
            texBox(v, pose, sx * 7.6f, 96.15f, 0f, 2.65f, 0.34f, 3.98f, sp.ceramic, TINT_ORANGE, light, 2.0f);

            // Mid tapered ceramic-white collector spire shaft (y = 96.4 .. 108.4)
            texFrustumY(v, pose, sx * 7.5f, 102.4f, 0f, 2.15f, 2.85f, 1.42f, 2.05f, 6.0f, sp.cap, TINT_WHITE, light, tile);
            // Recessed louvered titanium cooling faces & vertical glowing cyan collector glazing
            for (int sz = -1; sz <= 1; sz += 2) {
                texBox(v, pose, sx * 7.5f, 102.2f, sz * 2.55f, 1.05f, 5.15f, 0.22f, sp.louver, TINT_WHITE, light, 1.8f);
            }
            texBox(v, pose, sx * 5.75f, 102.2f, 0f, 0.16f, 4.95f, 1.15f, sp.glass, TINT_GLASS, active ? emit : light, 1.8f);
            // Vertical safety-orange field induction spine on outer face
            texBox(v, pose, sx * 9.35f, 102.4f, 0f, 0.30f, 5.35f, 0.95f, sp.ceramic, TINT_ORANGE, light, 2.0f);

            // Upper crown field coil & tapered emitter spire reaching CROWN_TOP_Y = 114.0
            texBox(v, pose, sx * 7.5f, 108.6f, 0f, 1.75f, 0.48f, 2.35f, sp.ceramic, TINT_ORANGE, light, 1.8f);
            texFrustumY(v, pose, sx * 7.5f, 111.55f, 0f, 1.32f, 1.75f, 0.56f, 0.72f, 2.45f, sp.cap, TINT_WHITE, light, 2.0f);
            texBox(v, pose, sx * 7.5f, 113.85f, 0f, 0.64f, 0.15f, 0.80f, sp.tread, TINT_WHITE, light, 1.5f);

            // Outward-swept aerodynamic telemetry stabilizer wings & diagonal stay-struts into ring shoulder
            if (lod != DISTANT) {
                texBeam(v, pose, sx * 9.0f, 103.0f, 0f, sx * 13.6f, 109.2f, 0f, 0.42f, 0.68f, sp.cap, TINT_WHITE, light, 2.0f);
                texBeam(v, pose, sx * 9.2f, 103.6f, 0f, sx * 13.8f, 109.8f, 0f, 0.20f, 0.24f, sp.ceramic, TINT_ORANGE, light, 2.0f);
                for (int sz = -1; sz <= 1; sz += 2) {
                    texStrut(v, pose, sx * 9.1f, 100.8f, sz * 1.95f, sx * 16.4f, 89.2f, sz * 2.55f, 0.42f, sp.rib, TINT_TITAN, light, 2.4f);
                }
            }
        }

        // Upper Cross-Truss Collector Catwalks & Field Coil Bridges spanning between twin spires (x = -6.4 .. +6.4)
        for (int bi = 0; bi < CROWN_BRIDGE_YS.length; bi++) {
            float by = CROWN_BRIDGE_YS[bi];
            for (int sz = -1; sz <= 1; sz += 2) {
                float bz = sz * (bi == 0 ? 2.35f : 1.75f);
                texBox(v, pose, 0f, by, bz, 6.45f, 0.46f, 0.62f, sp.tread, TINT_WHITE, light, 2.0f);
                texBox(v, pose, 0f, by + 0.56f, bz, 6.25f, 0.26f, 0.48f, sp.cap, TINT_WHITE, light, 2.0f);
                texBox(v, pose, 0f, by + 0.88f, bz, 5.85f, 0.14f, 0.34f, sp.ceramic, TINT_ORANGE, light, 2.0f);
            }
            if (lod != DISTANT) {
                // Open diagonal K-truss lacing framing the upper polar collector bay
                texStrut(v, pose, -5.6f, by, -1.9f, -1.8f, by, 1.9f, 0.22f, sp.rib, TINT_DARK, light, 2.0f);
                texStrut(v, pose, 5.6f, by, -1.9f, 1.8f, by, 1.9f, 0.22f, sp.rib, TINT_DARK, light, 2.0f);
            }
        }
    }

    // =========================================================================
    // ZONE 4: LOWER GROUND-CHAMBER SIPHON NEXUS (y = 10 .. 26)
    // =========================================================================

    private static void renderLowerSiphonFrame(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                               int light, int emit, float tile, boolean active) {
        if (lod == DISTANT) return;
        // Suspended collector collar inside physical 23x23x20 vacuum chamber (y = 10.5, clears r=8 OPTICS)
        texRing(v, pose, C16, 3.25f, CHAMBER_Y, 0.42f, 0.48f, sp.tread, TINT_WHITE, light, 1.8f);
        texRing(v, pose, C16, 3.58f, CHAMBER_Y, 0.18f, 0.24f, sp.ceramic, TINT_ORANGE, light, 1.8f);
        // 4 sleek radial titanium-ceramic collector arms bridging cleanly to the 4 physical r=8 OPTICS sockets
        for (int arm = 0; arm < 4; arm++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                texBox(v, pose, 5.65f, CHAMBER_Y, 0f, 1.95f, 0.34f, 0.44f, sp.rib, TINT_TITAN, light, 1.8f);
                texBox(v, pose, 5.85f, CHAMBER_Y + 0.36f, 0f, 1.65f, 0.16f, 0.34f, sp.cap, TINT_WHITE, light, 1.8f);
                texBox(v, pose, 7.45f, CHAMBER_Y, 0f, 0.24f, 0.56f, 0.56f, sp.ceramic, TINT_ORANGE, light, 1.5f);
            } finally { pose.popPose(); }
        }
        // Vertical open-lattice Siphon Conduit magnetic accelerator rings rising up to the colossal ring bottom
        for (int i = 0; i < SIPHON_COLLAR_YS.length; i++) {
            float cy = SIPHON_COLLAR_YS[i];
            float r = 2.45f - i * 0.22f;
            texRing(v, pose, C16, r, cy, 0.28f, 0.34f, sp.tread, TINT_WHITE, light, 1.8f);
            texRing(v, pose, C16, r + 0.24f, cy, 0.12f, 0.18f, sp.ceramic, TINT_ORANGE, light, 1.8f);
            texRing(v, pose, C16, r - 0.26f, cy, 0.06f, 0.16f, sp.guide, TINT_CYAN, active ? emit : light, 1.6f);
        }
    }

    private static void renderLowerSiphonGlow(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        var m = pose.last().pose();
        float pulse = 0.84f + 0.16f * Mth.sin(t * 0.16f);
        Circle c = lod == NEAR ? C24 : C12;

        // 1) Pulsing cyan-gold Gravitational Anchor Nexus inside physical ground chamber (y = 10.5)
        pose.pushPose();
        try {
            pose.translate(0.0, CHAMBER_Y, 0.0);
            var nm = pose.last().pose();
            float rCore = 1.22f + 0.12f * Mth.sin(t * 0.18f);
            for (int j = 0; j < 8; j++) {
                float a = Mth.PI * (j / 8f - 0.5f), b = a + Mth.PI / 8f;
                strip(v, nm, C16, rCore * Mth.cos(a), rCore * Mth.cos(b), rCore * Mth.sin(a), rCore * Mth.sin(b),
                    CYAN, (int) (135 * pulse), ICE, (int) (135 * pulse));
                float rIn = rCore * 0.58f;
                strip(v, nm, C12, rIn * Mth.cos(a), rIn * Mth.cos(b), rIn * Mth.sin(a), rIn * Mth.sin(b),
                    SOLAR_WHITE, (int) (220 * pulse), GOLD, (int) (220 * pulse));
            }
            // Twin counter-rotating harmonic phase rings around the lower nexus
            if (lod != DISTANT) {
                for (int k = 0; k < 2; k++) {
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(t * (k == 0 ? 1.2f : -1.5f) + k * 90f));
                        pose.mulPose(Axis.XP.rotationDegrees(k == 0 ? 32f : -38f));
                        float rr = 2.05f + k * 0.42f;
                        int col = k == 0 ? GOLD : ICE;
                        strip(v, pose.last().pose(), c, rr - 0.08f, rr + 0.08f, 0f, 0f, col, (int) (175 * pulse), SOLAR_WHITE, (int) (125 * pulse));
                    } finally { pose.popPose(); }
                }
                // 4 inward calibration feed beams from the 4 physical r=8 OPTICS sockets into the chamber nexus
                for (int arm = 0; arm < 4; arm++) {
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                        var am = pose.last().pose();
                        int col = arm % 2 == 0 ? CYAN : GOLD;
                        ribbon(v, am, 7.65f, 0f, 0f, 1.25f, 0f, 0f, 0f, 0.09f, 0f, col, 172, 130);
                        ribbon(v, am, 7.65f, 0f, 0f, 1.25f, 0f, 0f, 0f, 0f, 0.09f, col, 172, 130);
                        ribbon(v, am, 7.65f, 0f, 0f, 1.25f, 0f, 0f, 0f, 0.038f, 0f, SNOW, 232, 185);
                    } finally { pose.popPose(); }
                }
            }
        } finally { pose.popPose(); }

        // 2) Vertical Luminous Gravitational Siphon Conduit linking physical chamber (y = 10.5) -> elevated core (y = 49.8)
        float yTop = CORE_Y - HORIZON;
        strip(v, m, c, 0.42f, 0.24f, CHAMBER_Y, yTop, SNOW, (int) (215 * pulse), SNOW, 175);
        strip(v, m, c, 0.96f, 0.62f, CHAMBER_Y, yTop, CYAN, (int) (122 * pulse), ICE, 86);
        if (lod != DISTANT) {
            strip(v, m, c, 1.55f, 1.10f, CHAMBER_Y, yTop, DEEP_BLUE, 48, VIOLET, 24);
            // Double helical upward-spiraling gold/cyan siphon filaments
            int steps = lod == NEAR ? 44 : 24;
            for (int strand = -1; strand <= 1; strand += 2) {
                int col = strand < 0 ? GOLD : ICE;
                float px = 0f, py = CHAMBER_Y, pz = 0f;
                for (int i = 0; i <= steps; i++) {
                    float f = i / (float) steps;
                    float y = Mth.lerp(f, CHAMBER_Y + 0.8f, yTop);
                    float r = Mth.lerp(f, 1.55f, 0.85f);
                    float theta = strand * (f * 3.5f - t / 48f) * Mth.TWO_PI + (strand < 0 ? 0f : Mth.PI);
                    float x = r * Mth.cos(theta), z = r * Mth.sin(theta);
                    if (i > 0) {
                        int a0 = (int) (178 * (1f - 0.35f * f));
                        ribbon(v, m, px, py, pz, x, y, z, 0.095f, 0f, 0f, col, a0, a0);
                        ribbon(v, m, px, py, pz, x, y, z, 0f, 0f, 0.095f, col, a0, a0);
                    }
                    px = x; py = y; pz = z;
                }
            }
            // Rising electromagnetic siphon rings ascending continuously into the elevated singularity
            for (int k = 0; k < 5; k++) {
                float u = (t / 72f + k * 0.2f) % 1f;
                float ry = Mth.lerp(u, CHAMBER_Y + 1.5f, yTop - 0.8f);
                float rr = Mth.lerp(u, 1.85f, 1.15f);
                int alpha = (int) (188 * Mth.sin(u * Mth.PI));
                strip(v, m, c, rr - 0.22f, rr, ry, ry, SOLAR_WHITE, alpha, CYAN, alpha);
            }
        }
    }

    // =========================================================================
    // ZONE 5: COLOSSAL ELEVATED SINGULARITY CORE, 50-BLOCK ACCRETION DISC,
    //         3 GIANT GIMBALS, 4 AXIAL EMITTER CANNONS & 170-BLOCK POLAR JETS
    // =========================================================================

    private static void renderEventHorizon(PoseStack pose, VertexConsumer body, CoreDetail lod) {
        // Uniform depth-writing pitch-black sphere (12.4-block diameter). Zero UV seams or lit poles.
        int bands = lod == NEAR ? 20 : (lod == MEDIUM ? 14 : 10);
        Circle sphere = lod == NEAR ? C32 : (lod == MEDIUM ? C24 : C16);
        var m = pose.last().pose();
        for (int j = 0; j < bands; j++) {
            float a = Mth.PI * (j / (float) bands - 0.5f);
            float b = a + Mth.PI / bands;
            strip(body, m, sphere, HORIZON * Mth.cos(a), HORIZON * Mth.cos(b),
                HORIZON * Mth.sin(a), HORIZON * Mth.sin(b), BLACK, 255, BLACK, 255);
        }
    }

    private static void renderAccretionDisk(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        Circle c = circle(lod);
        if (lod == DISTANT) {
            var m = pose.last().pose();
            strip(v, m, c, DISK_INNER_R, 15.8f, 0f, 0f, SOLAR_WHITE, 192, GOLD, 124);
            strip(v, m, c, 15.8f, DISK_OUTER_R, 0f, 0f, ICE, 118, VIOLET, 0);
            return;
        }
        for (int k = 0; k < DISK_SPIN.length; k++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(t * DISK_SPIN[k] + k * 71f));
                var m = pose.last().pose();
                float r = DISK_EDGES[k], s = DISK_EDGES[k + 1];
                strip(v, m, c, r, s, 0f, 0f, DISK_BAND_RGB[k], DISK_OPACITY[k], DISK_BAND_RGB[k + 1], DISK_OPACITY[k + 1]);
                // Raised incandescent hot rims and upper/lower sloped glow sheets keep the 50-block disc volumetric edge-on.
                float thickness = 0.22f + k * 0.08f;
                strip(v, m, c, r, r, -thickness, thickness, DISK_BAND_RGB[k], 58, DISK_BAND_RGB[k], 70);
                if (lod == NEAR) {
                    strip(v, m, c, r, s, thickness * 0.65f, 0f, DISK_BAND_RGB[k], 38, DISK_BAND_RGB[k + 1], 0);
                    strip(v, m, c, r, s, -thickness * 0.65f, 0f, DISK_BAND_RGB[k], 38, DISK_BAND_RGB[k + 1], 0);
                }
                int trails = lod == NEAR ? 7 : 3;
                for (int i = 0; i < trails; i++) {
                    int start = (k * 7 + i * 17) % c.count;
                    float offset = (i + 0.55f) / trails;
                    int span = c.count / (i % 2 == 0 ? 2 : 3);
                    int color = i % 3 == 0 ? (k <= 2 ? SOLAR_WHITE : ICE)
                        : (k < 3 ? 0xFFC04E : 0x91AAFF);
                    float prev = r + (s - r) * offset, py = 0f, width = 0f;
                    int alpha = 0;
                    for (int j = 1; j <= span; j++) {
                        int n = (start + j - 1) % c.count;
                        float u = j / (float) span, taper = 4f * u * (1f - u);
                        float a = r + (s - r) * (offset - 0.14f * u);
                        float h = (i % 2 == 0 ? 1f : -1f) * thickness * taper * (1f + 0.32f * c.z[n]);
                        float w = (0.12f + 0.065f * k) * taper;
                        int glow = (int) (taper * (82 + 158 * u));
                        vertex(v, m, c.x[n] * prev, py, c.z[n] * prev, color, alpha);
                        vertex(v, m, c.x[n] * (prev + width), py + width * 0.36f, c.z[n] * (prev + width), color, alpha);
                        vertex(v, m, c.x[n + 1] * (a + w), h + w * 0.36f, c.z[n + 1] * (a + w), color, glow);
                        vertex(v, m, c.x[n + 1] * a, h, c.z[n + 1] * a, color, glow);
                        prev = a; py = h; width = w; alpha = glow;
                    }
                }
            } finally { pose.popPose(); }
        }
    }

    private static void renderRelativisticJets(VertexConsumer v, Matrix4f m, CoreDetail lod, float t) {
        Circle c = lod == NEAR ? C24 : C12;
        for (int pole = -1; pole <= 1; pole += 2) {
            boolean upper = pole > 0;
            // Upper jet soars full JET_LENGTH (+85 blocks -> y=136.8+); lower jet terminates cleanly
            // above the physical ground-chamber gravitational collector nexus (y=10.5) — zero ground piercing!
            float len = upper ? JET_LENGTH : 43.0f;
            float rScale = upper ? 1.0f : 0.56f;
            float aScale = upper ? 1.0f : 0.62f;
            float base = 6.35f * pole, tip = len * pole;
            // Core beam + luminous plasma jacket
            strip(v, m, c, 0.62f * rScale, 0.14f * rScale, base, tip, SNOW, (int) (215 * aScale), SNOW, 0);
            strip(v, m, c, 1.15f * rScale, 2.05f * rScale, base, tip, ICE, (int) (122 * aScale), DEEP_BLUE, 0);
            if (lod == DISTANT) continue;
            strip(v, m, c, 1.72f * rScale, 3.60f * rScale, base, tip, DEEP_BLUE, (int) (74 * aScale), VIOLET, 0);
            strip(v, m, c, 2.55f * rScale, 5.10f * rScale, base, tip, VIOLET, (int) (40 * aScale), VIOLET, 0);
            // Polar launch throat flare hugging the magnetic funnel exit
            strip(v, m, c, 3.10f * rScale, 0.82f * rScale, base, 14.2f * pole, VIOLET, (int) (94 * aScale), CYAN, 0);
            // Helical rising relativistic plasma motes spiraling along the jet axis
            int count = upper ? (lod == NEAR ? 28 : 14) : (lod == NEAR ? 14 : 7);
            for (int i = 0; i < count; i++) {
                float f = (i / (float) count + t / 75f) % 1f;
                float angle = (f * 3.5f - t / 120f) * Mth.TWO_PI * pole;
                float radius = (1.20f + 3.10f * f) * rScale;
                float my = pole * (6.8f + f * (len - 8.5f));
                float sz = (0.18f + 0.12f * (1f - f)) * (upper ? 1.0f : 0.72f);
                flatBox(v, m, radius * Mth.cos(angle), my, radius * Mth.sin(angle),
                    sz, sz * 2.4f, sz, i % 3 == 0 ? SNOW : ICE, (int) (220 * aScale * (1f - f * f)));
            }
        }
    }

    private static void gimbalPose(PoseStack pose, int i, float t) {
        // Every angular speed * 20 is an exact integer so all 3 gimbals wrap seamlessly at 7200 ticks.
        pose.mulPose(Axis.YP.rotationDegrees(i * 60f + t * (i == 1 ? -0.15f : 0.10f)));
        pose.mulPose(Axis.XP.rotationDegrees(GIMBAL_TILTS[i]));
        pose.mulPose(Axis.YP.rotationDegrees(t * (i == 1 ? -0.50f : 0.35f)));
    }

    /** 3 gigantic nested counter-rotating gyroscopic containment gimbals (r = 19.5, 23.5, 27.2). */
    private static void renderGimbalsSolid(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        Circle c = circle(lod);
        int sector = c.count / 6;
        int archSpan = Math.max(1, sector - 2);
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            try {
                float r = GIMBAL_RADII[i];
                int chassis = i == 1 ? 0x2F2B34 : TITANIUM;
                gimbalPose(pose, i, t);
                var m = pose.last().pose();
                // Directional-shaded dark-titanium structural chassis + inner stiffening flange
                if (lod == NEAR) {
                    shadedBevelRing(v, m, c, r, 0f, 0.34f, 0.34f, 0.10f, chassis, 1f);
                    shadedTorus(v, m, C24, r - 0.38f, 0f, 0.085f, 0.20f, TITANIUM_DARK, 1f);
                } else {
                    shadedTorus(v, m, c, r, 0f, 0.32f, 0.32f, chassis, 1f);
                }
                // 6 beveled warm ceramic-white outer armor arches & 6 safety-orange hydraulic clamps
                for (int k = 0; k < 6; k++) {
                    int start = k * sector + 1;
                    shadedRingArc(v, m, c, start, archSpan, r + 0.16f, 0f, 0.28f, 0.40f, 0.10f, CERAMIC, 1f, true);
                    if (lod == NEAR && archSpan > 2) {
                        shadedRingArc(v, m, c, start + 1, archSpan - 2, r + 0.42f, 0f, 0.09f, 0.21f, 0.045f, CERAMIC_SHADE, 1f, true);
                    }
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-k * 60f));
                        pose.translate(r, 0f, 0f);
                        var cm = pose.last().pose();
                        shadedBox(v, cm, 0f, 0f, 0f, 0.54f, 0.52f, 0.68f, TITANIUM_DARK);
                        for (int s = -1; s <= 1; s += 2) {
                            shadedBevelBox(v, cm, 0.06f, 0f, s * 0.74f, 0.62f, 0.48f, 0.19f, 0.075f, CERAMIC, 1f);
                        }
                        // Safety-orange hydraulic clamp collar (outer tip stays <= r + 0.76 < 28.0)
                        shadedBevelBox(v, cm, 0.05f, 0f, 0f, 0.62f, 0.26f, 0.48f, 0.065f, ORANGE, 1f);
                        if (lod == NEAR) {
                            for (int s = -1; s <= 1; s += 2) {
                                shadedBox(v, cm, 0.06f, s * 0.49f, 0f, 0.36f, 0.14f, 0.34f, ORANGE_DEEP);
                                shadedBox(v, cm, 0.68f, s * 0.34f, 0f, 0.08f, 0.055f, 0.42f, SLATE);
                            }
                            shadedBox(v, cm, -0.62f, 0f, 0f, 0.05f, 0.30f, 0.36f, GRAPHITE);
                        }
                    } finally { pose.popPose(); }
                }
            } finally { pose.popPose(); }
        }
    }

    private static void renderGimbalsGlow(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        Circle c = circle(lod);
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            try {
                float r = GIMBAL_RADII[i];
                int rgb = i == 1 ? GOLD : (i == 2 ? CYAN : ICE);
                gimbalPose(pose, i, t);
                var m = pose.last().pose();
                // Luminous inner & outer containment energy rails cleanly proud of titanium & ceramic rims
                strip(v, m, c, r + 0.49f, r + 0.49f, -0.15f, 0.15f, rgb, 182, rgb, 222);
                strip(v, m, c, r - 0.49f, r - 0.49f, -0.14f, 0.14f, rgb, 152, rgb, 192);
                for (int side = -1; side <= 1; side += 2) {
                    float y = side * 0.43f;
                    strip(v, m, c, r - 0.28f, r + 0.28f, y, y, rgb, 96, rgb, 170);
                    for (int k = 0; k < c.count; k += c.count / 6) {
                        segment(v, m, c, k, r - 0.76f, r + 0.76f, y, y, SOLAR_WHITE, 186, rgb, 110);
                    }
                }
                for (int k = 0; k < 6; k++) {
                    float pulse = 0.78f + 0.22f * Mth.sin(t * 0.14f + k * 1.05f + i * 2.1f);
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-k * 60f));
                        pose.translate(r, 0f, 0f);
                        var cm = pose.last().pose();
                        flatBox(v, cm, 0.78f, 0f, 0f, 0.045f, 0.11f, 0.34f, rgb, (int) (232 * pulse));
                        flatBox(v, cm, -0.70f, 0f, 0f, 0.042f, 0.20f, 0.28f, i == 1 ? SOLAR_WHITE : SNOW, (int) (238 * pulse));
                        if (lod == NEAR) {
                            flatBox(v, cm, -0.74f, 0f, 0f, 0.036f, 0.28f, 0.36f, rgb, (int) (138 * pulse));
                        }
                    } finally { pose.popPose(); }
                }
            } finally { pose.popPose(); }
        }
    }

    /** 4 Colossal Axial Emitter Cannons seated on the vertical ring's cardinal axes (r = 28.12..30.25 in X-Y). */
    private static void renderEmitterCannonsSolid(PoseStack pose, VertexConsumer v, CoreDetail lod) {
        pose.pushPose();
        try {
            for (int axis = 0; axis < 4; axis++) {
                var m = pose.last().pose();
                // Rear heavy titanium anchor collar bolted onto the colossal ring's r=29.5 inner track
                shadedBevelBox(v, m, 29.82f, 0f, 0f, 0.46f, 1.55f, 1.55f, 0.18f, TITANIUM_DARK, 1f);
                // Two-step tapered warm ceramic-white accelerator barrel shrouds (r = 28.6 .. 29.5)
                shadedTaperX(v, m, 29.22f, 0f, 0f, 0.34f, 1.12f, 1.12f, 1.38f, 1.38f, CERAMIC, 1f);
                shadedTaperX(v, m, 28.74f, 0f, 0f, 0.28f, 0.86f, 0.86f, 1.08f, 1.08f, CERAMIC_BRIGHT, 1f);
                // Safety-orange magnetic accelerator focusing collar (r = 28.36 .. 28.58)
                shadedTaperX(v, m, 28.48f, 0f, 0f, 0.15f, 0.78f, 0.78f, 0.92f, 0.92f, ORANGE, 1f);
                shadedBox(v, m, 28.36f, 0f, 0f, 0.065f, 0.82f, 0.82f, ORANGE_DEEP);
                // Recessed graphite emitter throat framing the plasma lens (r = 28.30)
                shadedBox(v, m, 28.30f, 0f, 0f, 0.06f, 0.60f, 0.60f, GRAPHITE);
                if (lod == NEAR) {
                    // 4 ceramic focusing prongs (inner tip r = 28.12, cleanly clear of outermost gimbal <= 27.96)
                    for (int s = -1; s <= 1; s += 2) {
                        shadedTaperX(v, m, 28.32f, s * 0.72f, 0f, 0.20f, 0.11f, 0.22f, 0.17f, 0.28f, CERAMIC_SHADE, 1f);
                        shadedTaperX(v, m, 28.32f, 0f, s * 0.72f, 0.20f, 0.22f, 0.11f, 0.28f, 0.17f, CERAMIC_SHADE, 1f);
                        for (int f = -1; f <= 1; f++) {
                            float off = f * 0.36f;
                            shadedBox(v, m, 29.24f, s * 1.32f, off, 0.58f, 0.16f, 0.065f, f == 0 ? SLATE : TITANIUM);
                            shadedBox(v, m, 29.24f, off, s * 1.32f, 0.58f, 0.065f, 0.16f, f == 0 ? SLATE : TITANIUM);
                        }
                    }
                }
                pose.mulPose(Axis.ZP.rotationDegrees(90f));
            }
        } finally { pose.popPose(); }
    }

    /** Layered plasma calibration beams, pulsing emitter lenses & inward flux packets from all 4 cannons. */
    private static void renderEmitterCannonsGlow(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        pose.pushPose();
        try {
            for (int axis = 0; axis < 4; axis++) {
                var m = pose.last().pose();
                int color = axis % 2 == 0 ? CYAN : GOLD;
                int core = axis % 2 == 0 ? SNOW : SOLAR_WHITE;
                float lensPulse = 0.84f + 0.16f * Mth.sin(t * 0.16f + axis * Mth.HALF_PI);

                // Recessed glowing plasma lens inside cannon muzzle
                flatBox(v, m, 28.24f, 0f, 0f, 0.07f, 0.54f, 0.54f, color, (int) (222 * lensPulse));
                flatBox(v, m, 28.18f, 0f, 0f, 0.055f, 0.32f, 0.32f, core, (int) (248 * lensPulse));

                // Inner incandescent core beam filament shooting from r=28.20 -> horizon r=6.35
                ribbon(v, m, 28.20f, 0f, 0f, 6.35f, 0f, 0f, 0f, 0.11f, 0f, core, 236, 170);
                ribbon(v, m, 28.20f, 0f, 0f, 6.35f, 0f, 0f, 0f, 0f, 0.11f, core, 236, 170);
                // Mid luminous plasma calibration beam
                ribbon(v, m, 28.20f, 0f, 0f, 6.40f, 0f, 0f, 0f, 0.28f, 0f, color, 186, 118);
                ribbon(v, m, 28.20f, 0f, 0f, 6.40f, 0f, 0f, 0f, 0f, 0.28f, color, 186, 118);

                if (lod == NEAR) {
                    // Outer translucent magnetic energy sheath + muzzle flare
                    ribbon(v, m, 28.20f, 0f, 0f, 6.60f, 0f, 0f, 0f, 0.56f, 0f, color, 74, 24);
                    ribbon(v, m, 28.20f, 0f, 0f, 6.60f, 0f, 0f, 0f, 0f, 0.56f, color, 74, 24);
                    ribbon(v, m, 28.20f, 0f, 0f, 24.6f, 0f, 0f, 0f, 0.88f, 0f, color, 96, 0);
                    ribbon(v, m, 28.20f, 0f, 0f, 24.6f, 0f, 0f, 0f, 0f, 0.88f, color, 96, 0);
                }
                // 6 travelling inward flux packets racing down each beam into the event horizon
                int packets = lod == NEAR ? 6 : 3;
                for (int j = 0; j < packets; j++) {
                    float u = (t / 40f + axis * 0.17f + j / (float) packets) % 1f;
                    float px = 28.12f - 21.65f * u;
                    float fade = 1f - u * 0.82f;
                    flatBox(v, m, px, 0f, 0f, 0.58f, 0.18f, 0.18f, core, (int) (228 * fade));
                    flatBox(v, m, px + 0.18f, 0f, 0f, 0.82f, 0.34f, 0.34f, color, (int) (118 * fade));
                }
                pose.mulPose(Axis.ZP.rotationDegrees(90f));
            }
        } finally { pose.popPose(); }
    }

    /** Crisp translucent cyan multi-arc geodesic containment lattice (r = 28.2 .. 28.9) inside colossal ring. */
    private static void renderContainmentField(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        Circle c = circle(lod);
        float pulse = 0.80f + 0.20f * Mth.sin(t * Mth.TWO_PI / 90f);
        int arcs = lod == NEAR ? 3 : 2;
        for (int arc = 0; arc < arcs; arc++) {
            pose.pushPose();
            try {
                float dir = arc == 1 ? -1f : 1f;
                float r = 28.15f + arc * 0.38f;
                float yaw = arc * 60f + t * (arc == 0 ? 0.10f : (arc == 1 ? -0.10f : 0.05f));
                float pitch = arc == 0 ? 56f : (arc == 1 ? -56f : 14f);
                float roll = arc == 1 ? 12f : (arc == 2 ? -10f : 0f);
                pose.mulPose(Axis.YP.rotationDegrees(yaw));
                pose.mulPose(Axis.XP.rotationDegrees(pitch));
                if (roll != 0f) pose.mulPose(Axis.ZP.rotationDegrees(roll));
                var m = pose.last().pose();
                float opacity = (arc == 2 ? 0.72f : 1.0f) * pulse;

                strip(v, m, c, r - 0.14f, r - 0.04f, 0f, 0f, ICE, (int) (96 * opacity), CYAN, (int) (54 * opacity));
                strip(v, m, c, r + 0.04f, r + 0.14f, 0f, 0f, CYAN, (int) (54 * opacity), ICE, (int) (96 * opacity));
                strip(v, m, c, r, r, -0.09f, 0.09f, CYAN, (int) (72 * opacity), ICE, (int) (72 * opacity));

                int tickStep = Math.max(2, c.count / 12);
                for (int k = 0; k < c.count; k += tickStep) {
                    segment(v, m, c, k, r - 0.48f, r + 0.48f, 0f, 0f, SNOW, (int) (132 * opacity), CYAN, (int) (36 * opacity));
                }
                if (lod == NEAR) {
                    for (int n = 0; n < 8; n++) {
                        float theta = n * (Mth.TWO_PI / 8f) + t * 0.012f * dir;
                        float nx = Mth.cos(theta) * r, nz = Mth.sin(theta) * r;
                        int nodeRgb = n % 2 == 0 ? SNOW : ICE;
                        flatBox(v, m, nx, 0f, nz, 0.26f, 0.26f, 0.26f, nodeRgb, (int) (190 * opacity));
                        flatBox(v, m, nx, 0f, nz, 0.44f, 0.10f, 0.44f, CYAN, (int) (110 * opacity));
                    }
                }
            } finally { pose.popPose(); }
        }
    }

    /** Navigation strobes on the y=114 polar collector crown, y=74 buttress exhausts & inner ring rails. */
    private static void renderArchitecturalBeacons(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        var m = pose.last().pose();
        float strobe = 0.55f + 0.45f * Mth.sin(t * 0.24f);
        float pulse = 0.78f + 0.22f * Mth.sin(t * 0.12f);

        // Twin polar collector crown cyan navigation strobes at (x = +-7.5, y = 114.3, z = 0)
        for (int side = -1; side <= 1; side += 2) {
            float sx = side;
            flatBox(v, m, sx * 7.5f, CROWN_TOP_Y + 0.35f, 0f, 0.52f, 0.48f, 0.52f, CYAN, (int) (228 * strobe));
            flatBox(v, m, sx * 7.5f, CROWN_TOP_Y + 0.35f, 0f, 0.26f, 0.30f, 0.26f, SNOW, (int) (248 * strobe));
            // Vertical polar collector inner glass glow slots
            flatBox(v, m, sx * 5.62f, 102.2f, 0f, 0.08f, 4.75f, 1.05f, ICE, (int) (165 * pulse));

            // Buttress tower twin exhaust aviation warning beacons at y = 74.3
            for (int sz = -1; sz <= 1; sz += 2) {
                flatBox(v, m, sx * BUTTRESS_X, BUTTRESS_TOP_Y + 0.30f, sz * 1.85f, 0.36f, 0.34f, 0.36f,
                    ORANGE_BRIGHT, (int) (220 * strobe));
            }
        }

        // Luminous plasma-cyan inner track halo circling the vertical colossal ring cavity
        pose.pushPose();
        try {
            pose.translate(0.0, CORE_Y, 0.0);
            pose.mulPose(Axis.XP.rotationDegrees(90f));
            Circle rc = C48;
            var rm = pose.last().pose();
            strip(v, rm, rc, 29.36f, 29.36f, -0.58f, 0.58f, CYAN, (int) (136 * pulse), ICE, (int) (168 * pulse));
            if (lod != DISTANT) {
                strip(v, rm, rc, 29.32f, 29.32f, -0.18f, 0.18f, SNOW, (int) (182 * pulse), SNOW, (int) (182 * pulse));
            }
        } finally { pose.popPose(); }
    }

    // =========================================================================
    // ZONE 6: MONUMENTAL COMPANION CALIBRATION OBELISK SPIRES (y = 6 .. 26.5)
    // =========================================================================

    private static void renderObeliskSpiresSolid(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                                 int light, int emit, float tile, boolean active, int syncedModules) {
        var sockets = LandmarkModules.RING;
        for (int i = 0; i < sockets.size(); i++) {
            if ((syncedModules & (1 << i)) == 0) continue;
            var socket = sockets.get(i);
            float baseX = socket.foot().x();
            float baseZ = socket.foot().z() - LandmarkShapes.RING_DEPTH;
            float sx = Integer.signum(socket.foot().x());
            float tipX = obeliskTipX(socket.foot().x());

            // 1) Lower pedestal collar clamping flush down onto physical 7-block obelisk shoulder (y = 4.6 .. 12.6)
            texBox(v, pose, baseX, 5.65f, baseZ, 1.62f, 1.05f, 1.62f, sp.tread, TINT_WHITE, light, 1.8f);
            texBox(v, pose, baseX, 6.95f, baseZ, 1.56f, 0.72f, 1.56f, sp.cap, TINT_WHITE, light, 1.8f);
            texBox(v, pose, baseX, 7.65f, baseZ, 1.64f, 0.24f, 1.64f, sp.ceramic, TINT_ORANGE, light, 1.6f);
            texBox(v, pose, baseX, 9.85f, baseZ, 1.24f, 2.05f, 1.24f, sp.cap, TINT_WHITE, light, 1.8f);
            texBox(v, pose, baseX, 12.05f, baseZ, 1.44f, 0.34f, 1.44f, sp.ceramic, TINT_ORANGE, light, 1.8f);
            for (int sz = -1; sz <= 1; sz += 2) {
                texBox(v, pose, baseX, 9.65f, baseZ + sz * 1.28f, 0.42f, 1.85f, 0.08f, sp.glass, TINT_GLASS, active ? emit : light, 1.5f);
            }

            // 2) Swept Outward Gravimetric Relay Pylon (x = +-16 -> +-23.5, y = 12.2 .. 24.4)
            //    Bows gracefully outside the 73-block colossal ring curve with full structural clearance!
            texBeam(v, pose, baseX, 12.1f, baseZ, tipX - sx * 0.45f, 24.3f, baseZ, 0.92f, 0.88f, sp.cap, TINT_WHITE, light, tile);
            for (int sz = -1; sz <= 1; sz += 2) {
                texBeam(v, pose, baseX, 12.0f, baseZ + sz * 0.78f, tipX - sx * 0.45f, 24.2f, baseZ + sz * 0.72f,
                    0.34f, 0.36f, sp.rib, TINT_TITAN, light, 2.0f);
            }
            // Inward safety-orange induction rib facing the colossal ring
            texStrut(v, pose, baseX - sx * 0.85f, 12.5f, baseZ, tipX - sx * 1.35f, 24.2f, baseZ, 0.28f, sp.ceramic, TINT_ORANGE, light, 2.0f);

            // Intermediate capacitor stabilizer collar at midpoint (y = 18.2)
            float midX = (baseX + tipX) * 0.5f;
            texBox(v, pose, midX, 18.2f, baseZ, 1.48f, 0.72f, 1.48f, sp.tread, TINT_WHITE, light, 1.8f);
            texBox(v, pose, midX, 18.2f, baseZ, 1.56f, 0.34f, 1.56f, sp.ceramic, TINT_ORANGE, light, 1.8f);
            if (lod != DISTANT) {
                // Outward counter-brace strut anchoring the swept pylon back to the pedestal shoulder
                texStrut(v, pose, baseX + sx * 1.25f, 7.2f, baseZ, midX + sx * 1.10f, 17.8f, baseZ, 0.32f, sp.rib, TINT_DARK, light, 2.0f);
            }

            // 3) Upper Relay Emitter Crown reaching OBELISK_SPIRE_TOP_Y = 26.5
            texBox(v, pose, tipX - sx * 0.2f, 24.65f, baseZ, 1.25f, 0.82f, 1.35f, sp.tread, TINT_WHITE, light, 1.6f);
            texBox(v, pose, tipX - sx * 0.2f, 25.65f, baseZ, 1.15f, 0.30f, 1.25f, sp.ceramic, TINT_ORANGE, light, 1.6f);
            for (int sz = -1; sz <= 1; sz += 2) {
                texBox(v, pose, tipX, 26.15f, baseZ + sz * 0.82f, 0.34f, 0.65f, 0.26f, sp.cap, TINT_WHITE, light, 1.4f);
            }
        }
    }

    private static void renderObeliskSpiresGlow(PoseStack pose, VertexConsumer v, CoreDetail lod,
                                                float t, int syncedModules) {
        var m = pose.last().pose();
        float pulse = 0.80f + 0.20f * Mth.sin(t * 0.20f);
        var sockets = LandmarkModules.RING;
        for (int i = 0; i < sockets.size(); i++) {
            if ((syncedModules & (1 << i)) == 0) continue;
            var socket = sockets.get(i);
            float baseX = socket.foot().x();
            float baseZ = socket.foot().z() - LandmarkShapes.RING_DEPTH;
            float tipX = obeliskTipX(socket.foot().x());

            // Luminous golden/cyan emitter crown crystal at spire tip (tipX, 26.5, 0)
            flatBox(v, m, tipX, OBELISK_SPIRE_TOP_Y, baseZ, 0.44f, 0.44f, 0.44f, GOLD, (int) (215 * pulse));
            flatBox(v, m, tipX, OBELISK_SPIRE_TOP_Y, baseZ, 0.22f, 0.24f, 0.22f, SOLAR_WHITE, (int) (245 * pulse));
            // Luminous upward energy conduit climbing inside the swept pylon
            ribbon(v, m, baseX, OBELISK_SPIRE_BASE_Y + 0.5f, baseZ, tipX, OBELISK_SPIRE_TOP_Y, baseZ,
                0f, 0f, 0.14f, ICE, 148, 198);
            if (lod == NEAR) {
                ribbon(v, m, baseX, OBELISK_SPIRE_BASE_Y + 0.5f, baseZ, tipX, OBELISK_SPIRE_TOP_Y, baseZ,
                    0.14f, 0f, 0f, GOLD, 128, 178);
            }
        }
    }
}
