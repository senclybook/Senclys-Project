package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import plan.sencly.multiblock.CoreDetail;
import static plan.sencly.AtlasArchitecture.*;
import static plan.sencly.MegastructureDetail.*;
import static plan.sencly.multiblock.CoreDetail.*;

/**
 * Monumental White-Orange Aerospace 3D superstructures for the three Dyson Swarm installations:
 *   1. Rail Ejector  (RAIL_EJECTOR)  — 48-block-long 36-deg Twin-Rail Electromagnetic Mass Driver
 *   2. Ray Receiver  (RAY_RECEIVER)  — 46-block-tall x 38-block-diameter Parabolic Dyson Collector Dish
 *   3. Vertical Silo (VERTICAL_SILO) — 56-block-tall Aerospace Carrier Rocket Service Gantry Tower
 *
 * Uses shared TextureAtlas.LOCATION_BLOCKS sprites with real world sky-light shading (WORLD_LIGHT)
 * and zero per-frame allocations inside draw loops.
 */
final class DysonArchitecture {
    private DysonArchitecture() {}

    // =========================================================================
    // PURE DIMENSION & ANIMATION CONSTANTS (safe for offline unit testing)
    // =========================================================================

    // 1) Electromagnetic Rail Ejector
    static final float EJECTOR_ELEV_DEG       = 36.0f;
    static final float EJECTOR_LENGTH         = 46.8f; // 46.8-block elevated barrel (>48-block total with breech)
    static final float EJECTOR_BREECH_Y       = 3.8f;
    static final float EJECTOR_BREECH_Z       = -3.2f;
    static final int   EJECTOR_COLLAR_COUNT   = 7;
    static final float EJECTOR_COLLAR_SPACING = 6.0f;
    static final float EJECTOR_STREAK_RANGE   = 115.0f;
    static final int   EJECTOR_CYCLE          = 90; // divides 7200 cleanly (7200 / 90 = 80)

    // 2) Parabolic Dyson Ray Receiver
    static final float RECEIVER_CENTER_Z      = -4.0f;
    static final float RECEIVER_DISH_INNER_R  = 5.4f;
    static final float RECEIVER_DISH_R        = 19.0f; // 38-block diameter collector dish
    static final float RECEIVER_DISH_INNER_Y  = 6.4f;
    static final float RECEIVER_DISH_RIM_Y    = 19.5f;
    static final float RECEIVER_FOCAL_Y       = 38.0f;
    static final float RECEIVER_TOP_Y         = 46.0f;
    static final float RECEIVER_BEAM_TOP_Y    = 180.0f;
    static final int   RECEIVER_PETAL_COUNT   = 12;
    static final int   RECEIVER_PYLON_COUNT   = 3;
    static final int   RECEIVER_PIER_COUNT    = 4;

    // 3) Vertical Carrier Rocket Launch Silo
    static final float SILO_CENTER_Z          = -3.0f;
    static final float SILO_TOWER_OFFSET      = 5.2f;
    static final float SILO_TOP_Y             = 56.0f;
    static final float SILO_ROCKET_HEIGHT     = 30.0f;
    static final float SILO_PAD_Y             = 11.0f;
    static final float SILO_MAX_Y             = 210.0f;
    static final float SILO_RELOAD_START_Y    = -17.0f;
    static final float SILO_LIFTOFF_START     = 0.28f;
    static final float SILO_LIFTOFF_END       = 0.82f;
    static final int   SILO_CYCLE             = 240; // divides 7200 cleanly (7200 / 240 = 30)

    // Static precomputed geometry tables (zero allocations during rendering)
    private static final float[] RECEIVER_TIER_R = { 5.4f, 10.0f, 14.5f, 19.0f };
    private static final float[] RECEIVER_TIER_Y = {
        receiverDishY(5.4f), receiverDishY(10.0f), receiverDishY(14.5f), receiverDishY(19.0f)
    };
    private static final float[] RECEIVER_PYLON_ANGLES = { 270.0f, 30.0f, 150.0f }; // back (-Z) + two front-flanking
    private static final float[] RECEIVER_PYLON_R = { 14.6f, 15.8f, 11.8f, 6.4f, 2.9f };
    private static final float[] RECEIVER_PYLON_Y = { 13.4f, 21.6f, 30.4f, 36.0f, 38.0f };

    private static final float SILO_FRONT_Y = 20.8f;
    private static final float[] SILO_COLLAR_YS = { 11.0f, 20.0f, 29.0f, 38.0f, 47.0f, 55.2f };
    private static final float[] SILO_ARM_YS    = { 20.0f, 32.0f, 44.0f };

    // Pure math helpers (zero Minecraft client dependency)

    /** Parabolic dish surface elevation y(r) smoothly extending the physical r=2..4 mirror bowl. */
    static float receiverDishY(float r) {
        float u = (r - RECEIVER_DISH_INNER_R) / (RECEIVER_DISH_R - RECEIVER_DISH_INNER_R);
        if (u < 0f) u = 0f;
        if (u > 1f) u = 1f;
        return RECEIVER_DISH_INNER_Y + (RECEIVER_DISH_RIM_Y - RECEIVER_DISH_INNER_Y) * (0.45f * u + 0.55f * u * u);
    }

    /** Normalized 240-tick cycle phase u in [0, 1) for the Vertical Launch Silo. */
    static float siloPhase(float time) {
        float wrapped = time % SILO_CYCLE;
        if (wrapped < 0f) wrapped += SILO_CYCLE;
        return wrapped / (float) SILO_CYCLE;
    }

    /**
     * Smooth 240-tick carrier rocket base Y position:
     *   0.00 .. 0.28: staging & ignition warm-up stationary on pad (y = 11)
     *   0.28 .. 0.82: smooth quadratic liftoff acceleration from y = 11 to y = 210
     *   0.82 .. 1.00: fresh carrier rocket smoothly elevates from subterranean silo back to y = 11
     */
    static float siloRocketY(float time) {
        float u = siloPhase(time);
        if (u < SILO_LIFTOFF_START) {
            return SILO_PAD_Y;
        }
        if (u < SILO_LIFTOFF_END) {
            float s = (u - SILO_LIFTOFF_START) / (SILO_LIFTOFF_END - SILO_LIFTOFF_START);
            return SILO_PAD_Y + (SILO_MAX_Y - SILO_PAD_Y) * (s * s);
        }
        float r = (u - SILO_LIFTOFF_END) / (1.0f - SILO_LIFTOFF_END);
        float ease = r * r * (3.0f - 2.0f * r);
        return SILO_RELOAD_START_Y + (SILO_PAD_Y - SILO_RELOAD_START_Y) * ease;
    }

    /** Umbilical service arm swing angle (0 deg = clamped to rocket, 52 deg = retracted clear for liftoff). */
    static float siloArmSwingDeg(float time, boolean active) {
        if (!active) return 0f;
        float u = siloPhase(time);
        if (u < 0.14f) return 0f;
        if (u < 0.25f) {
            float s = (u - 0.14f) / 0.11f;
            return 52.0f * s * s * (3.0f - 2.0f * s);
        }
        if (u < 0.92f) return 52.0f;
        float s = (u - 0.92f) / 0.08f;
        return 52.0f * (1.0f - s * s * (3.0f - 2.0f * s));
    }

    /** Muzzle world-local Y elevation of the 36-degree elevated electromagnetic rail ejector. */
    static float ejectorMuzzleY() {
        return EJECTOR_BREECH_Y + EJECTOR_LENGTH * (float) Math.sin(Math.toRadians(EJECTOR_ELEV_DEG));
    }

    /** Muzzle world-local Z depth (negative = behind controller) of the rail ejector. */
    static float ejectorMuzzleZ() {
        return EJECTOR_BREECH_Z - EJECTOR_LENGTH * (float) Math.cos(Math.toRadians(EJECTOR_ELEV_DEG));
    }

    // =========================================================================
    // 1. ELECTROMAGNETIC RAIL EJECTOR (48-BLOCK 36-DEG TWIN-RAIL MASS DRIVER)
    // =========================================================================

    static void renderEjector(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float time, boolean active) {
        var sp = new Sprites();
        VertexConsumer solid = solidBuffer(buffers);
        float tile = lod == NEAR ? 2.2f : (lod == MEDIUM ? 3.2f : 4.8f);
        int emit = active ? FULL_BRIGHT : WORLD_LIGHT;

        // 1) Heavy Breech Anchor Cradle & Flanking Recoil Housings straddling the physical x=-2..2, z=0..-10 base
        renderEjectorBreechAndSupports(pose, solid, sp, lod, emit, tile);

        // 2) 46.8-Block-Long 36-Degree Elevated Twin-Rail Accelerator Barrel + 7 Safety-Orange Ring Collars
        pose.pushPose();
        try {
            pose.translate(0f, EJECTOR_BREECH_Y, EJECTOR_BREECH_Z);
            // Right-handed +X rotation maps local (0, 0, -s) -> (0, +s*sin(36), -s*cos(36))
            pose.mulPose(Axis.XP.rotationDegrees(EJECTOR_ELEV_DEG));

            renderEjectorBarrelSolid(pose, solid, sp, lod, emit, tile);

            if (active) {
                VertexConsumer glow = buffers.getBuffer(LIGHT);
                renderEjectorActiveFX(pose, glow, lod, time);
            }
        } finally {
            pose.popPose();
        }
    }

    private static void renderEjectorBreechAndSupports(PoseStack pose, VertexConsumer v, Sprites sp,
                                                       CoreDetail lod, int emit, float tile) {
        // Flanking ceramic-titanium trunnion walls seated solidly on the plaza outside the physical breech
        for (int sx = -1; sx <= 1; sx += 2) {
            texBox(v, pose, sx * 3.15f, 1.55f, -5.8f, 0.92f, 2.55f, 4.45f, sp.tread, TINT_WHITE, WORLD_LIGHT, tile);
            texBox(v, pose, sx * 3.35f, 3.85f, -6.2f, 0.78f, 2.25f, 3.85f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
            texBox(v, pose, sx * 3.72f, 5.45f, -6.2f, 0.56f, 0.58f, 3.25f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 2.0f);
            // Ground anchor shoe extending to y = -1.0
            texBox(v, pose, sx * 3.35f, -0.35f, -5.8f, 1.25f, 0.65f, 4.95f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
            if (lod != DISTANT) {
                texBox(v, pose, sx * 4.18f, 3.15f, -6.2f, 0.12f, 1.45f, 2.65f, sp.louver, TINT_WHITE, WORLD_LIGHT, 1.6f);
                texBox(v, pose, sx * 3.35f, 3.45f, -2.28f, 0.52f, 0.95f, 0.10f, sp.panelDyson, TINT_WHITE, emit, 1.6f);
            }
        }
        // Overhead breech capacitor bridge clearing the controller (z = 0, y = 0..1)
        texBox(v, pose, 0f, 3.65f, -2.65f, 2.85f, 1.35f, 1.05f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
        texBox(v, pose, 0f, 5.15f, -2.65f, 2.55f, 0.36f, 0.88f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);

        // Two Heavy Grounded A-Frame Hydraulic Recoil Support Strut Gantries at z = -14 and z = -24
        // Barrel underside heights: at z = -14 => y = 9.9; at z = -24 => y = 17.2
        renderEjectorAFrame(pose, v, sp, lod, -14.0f,  9.9f, 6.2f, -10.2f, tile);
        renderEjectorAFrame(pose, v, sp, lod, -24.0f, 17.2f, 7.8f, -19.2f, tile);

        // Forward angled cantilever brace extending from the z = -24 gantry foot up toward z = -31.5, y = 22.4
        if (lod != DISTANT) {
            for (int sx = -1; sx <= 1; sx += 2) {
                texBeam(v, pose, sx * 4.2f, 11.2f, -24.0f, sx * 2.55f, 22.4f, -31.2f,
                    0.46f, 0.48f, sp.rib, TINT_TITAN, WORLD_LIGHT, tile);
            }
        }
    }

    private static void renderEjectorAFrame(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                            float zPos, float topY, float footX, float recoilFootZ, float tile) {
        // Horizontal cradle crossbeam clasping the underside of the elevated twin-rail barrel
        texBox(v, pose, 0f, topY, zPos, 3.25f, 0.72f, 1.15f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
        texBox(v, pose, 0f, topY - 0.65f, zPos, 2.95f, 0.32f, 0.95f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);

        for (int sx = -1; sx <= 1; sx += 2) {
            // Heavy armored ground anchor plinth seated down to y = -1.0
            texBox(v, pose, sx * footX, 0.15f, zPos, 1.65f, 1.15f, 1.85f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
            texFrustumY(v, pose, sx * footX, 1.85f, zPos, 1.45f, 1.55f, 1.05f, 1.15f, 0.55f, sp.cap, TINT_WHITE, WORLD_LIGHT, 1.8f);

            // Primary sloped ceramic-titanium A-frame strut leg
            texBeam(v, pose, sx * footX, 1.8f, zPos, sx * 2.55f, topY, zPos, 0.74f, 0.78f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
            if (lod != DISTANT) {
                texBeam(v, pose, sx * (footX - 0.75f), 1.8f, zPos, sx * 2.05f, topY - 0.4f, zPos,
                    0.38f, 0.36f, sp.rib, TINT_TITAN, WORLD_LIGHT, tile);
            }

            // Safety-Orange hydraulic recoil absorber cylinder bracing forward recoil into rear thrust shoe
            texBox(v, pose, sx * (footX * 0.72f), -0.15f, recoilFootZ, 1.05f, 0.85f, 1.25f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.8f);
            texStrut(v, pose, sx * (footX * 0.72f), 0.75f, recoilFootZ, sx * 2.65f, topY - 0.25f, zPos,
                0.42f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 2.0f);
        }

        // Mid-elevation horizontal steel tie-beam & X-bracing between the A-frame legs
        float midY = topY * 0.52f;
        float midX = 2.55f + (footX - 2.55f) * 0.48f;
        texBox(v, pose, 0f, midY, zPos, midX, 0.42f, 0.48f, sp.rib, TINT_TITAN, WORLD_LIGHT, tile);
        if (lod != DISTANT) {
            texStrut(v, pose, -midX * 0.92f, midY, zPos,  2.55f, topY - 0.5f, zPos, 0.24f, sp.rib, TINT_DARK, WORLD_LIGHT, 2.4f);
            texStrut(v, pose,  midX * 0.92f, midY, zPos, -2.55f, topY - 0.5f, zPos, 0.24f, sp.rib, TINT_DARK, WORLD_LIGHT, 2.4f);
        }
    }

    private static void renderEjectorBarrelSolid(PoseStack pose, VertexConsumer v, Sprites sp,
                                                 CoreDetail lod, int emit, float tile) {
        float halfLen = EJECTOR_LENGTH * 0.5f;
        float midZ = -halfLen;

        // 1) Twin Armored Ceramic Outer Accelerator Rails (x = +-2.6) + Recessed Dark-Titanium Rail Channels
        for (int sx = -1; sx <= 1; sx += 2) {
            // Main ceramic-white armored outer accelerator rail
            texBox(v, pose, sx * 2.62f, 0.0f, midZ, 0.72f, 1.24f, halfLen, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
            // Upper & lower beveled ceramic rail fairings
            texBox(v, pose, sx * 2.70f,  1.38f, midZ, 0.54f, 0.26f, halfLen - 0.8f, sp.cap, TINT_IVORY, WORLD_LIGHT, tile);
            texBox(v, pose, sx * 2.70f, -1.38f, midZ, 0.54f, 0.26f, halfLen - 0.8f, sp.cap, TINT_IVORY, WORLD_LIGHT, tile);
            // Outer dark-titanium structural bus spine
            texBox(v, pose, sx * 3.42f, 0.0f, midZ, 0.20f, 0.76f, halfLen - 1.2f, sp.tread, TINT_WHITE, WORLD_LIGHT, tile);
            // Recessed inner dark-titanium magnetic accelerator rail channel (sp.rib + sp.tread)
            texBox(v, pose, sx * 1.70f, 0.0f, midZ, 0.32f, 0.88f, halfLen, sp.rib, TINT_TITAN, WORLD_LIGHT, tile);
            texBox(v, pose, sx * 1.62f, -0.78f, midZ, 0.42f, 0.28f, halfLen, sp.tread, TINT_WHITE, WORLD_LIGHT, tile);
            // Glowing cyan magnetic rail guide track lining the central launch trough
            texBox(v, pose, sx * 1.34f, 0.0f, midZ, 0.07f, 0.34f, halfLen - 0.5f, sp.guide, TINT_WHITE, emit, 2.2f);
        }

        // Underside continuous dark-titanium structural keel spine tying both twin rails together
        texBox(v, pose, 0f, -1.42f, midZ, 2.15f, 0.36f, halfLen - 0.6f, sp.tread, TINT_WHITE, WORLD_LIGHT, tile);
        if (lod != DISTANT) {
            texBox(v, pose, 0f, -1.82f, midZ, 1.35f, 0.14f, halfLen - 2.0f, sp.louver, TINT_WHITE, WORLD_LIGHT, 2.0f);
        }

        // 2) Seven Monumental Safety-Orange Superconducting Accelerator Ring Collars spaced every 6 blocks
        for (int i = 0; i < EJECTOR_COLLAR_COUNT; i++) {
            float cz = -(i + 1) * EJECTOR_COLLAR_SPACING;
            float taper = 1.06f - i * 0.032f;
            float wx = 3.85f * taper;
            float hy = 2.08f * taper;

            // Upper & lower armored yoke bridge beams framing the open central magnetic launch trough
            texBox(v, pose, 0f,  hy, cz, wx, 0.52f, 0.94f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
            texBox(v, pose, 0f, -hy, cz, wx, 0.52f, 0.94f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
            texBox(v, pose, 0f,  hy + 0.44f, cz, wx * 0.86f, 0.24f, 0.72f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);

            // Twin massive Safety-Orange superconducting field-coil cheek housings
            for (int sx = -1; sx <= 1; sx += 2) {
                texBox(v, pose, sx * (wx - 0.25f), 0f, cz, 0.62f, hy + 0.35f, 1.08f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 2.0f);
                if (lod != DISTANT) {
                    texBox(v, pose, sx * (wx + 0.32f), 0f, cz, 0.22f, hy * 0.78f, 1.24f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.8f);
                    texBox(v, pose, sx * (wx + 0.48f), 0f, cz, 0.08f, hy * 0.52f, 0.56f, sp.guide, TINT_WHITE, emit, 1.6f);
                }
            }
        }

        // 3) Aerodynamic Twin-Prong Magnetic Muzzle Collimator Fork (z = -45.2 .. -48.0)
        for (int sx = -1; sx <= 1; sx += 2) {
            texBox(v, pose, sx * 2.48f, 0.0f, -EJECTOR_LENGTH - 0.55f, 0.56f, 0.95f, 1.35f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.8f);
            texBox(v, pose, sx * 2.65f, 0.0f, -EJECTOR_LENGTH - 1.10f, 0.44f, 0.62f, 0.72f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.6f);
        }
    }

    private static void renderEjectorActiveFX(PoseStack pose, VertexConsumer vc, CoreDetail lod, float time) {
        float u = ((time % EJECTOR_CYCLE) + EJECTOR_CYCLE) % EJECTOR_CYCLE / (float) EJECTOR_CYCLE;
        Matrix4f m = pose.last().pose();

        // 1) Central glowing cyan magnetic launch trough intensifying during charge phase (0.00..0.64)
        float chargeGlow = u < 0.64f ? (0.45f + 0.55f * (u / 0.64f)) : Mth.clamp(1.0f - (u - 0.64f) * 2.2f, 0.35f, 1.0f);
        flatBox(vc, m, 0f, -0.35f, -EJECTOR_LENGTH * 0.5f, 0.48f, 0.14f, EJECTOR_LENGTH * 0.49f, CYAN, (int) (145 * chargeGlow));
        flatBox(vc, m, 0f, -0.35f, -EJECTOR_LENGTH * 0.5f, 0.18f, 0.08f, EJECTOR_LENGTH * 0.49f, ICE_WHITE, (int) (205 * chargeGlow));

        // 2) Sequential travelling electromagnetic charge wave lighting all 7 accelerator ring collars
        float wavePos = u < 0.66f ? (u / 0.66f) * (EJECTOR_COLLAR_COUNT + 0.5f) : -2.0f;
        for (int i = 0; i < EJECTOR_COLLAR_COUNT; i++) {
            float cz = -(i + 1) * EJECTOR_COLLAR_SPACING;
            float dist = Math.abs(i - wavePos);
            float hit = wavePos >= 0f ? Mth.clamp(1.0f - dist * 0.62f, 0f, 1f) : 0.12f;
            int col = hit > 0.65f ? SNOW : (hit > 0.25f ? CYAN : ORANGE_BRIGHT);
            int a = (int) (85 + 165 * hit);
            float taper = 1.06f - i * 0.032f;
            float wx = 3.85f * taper;
            float hy = 2.08f * taper;
            // Glowing inner accelerator throat halo + outer cheek pulse bars
            flatBox(vc, m, 0f,  hy - 0.58f, cz, 1.35f, 0.12f, 0.42f, col, a);
            flatBox(vc, m, 0f, -hy + 0.58f, cz, 1.35f, 0.12f, 0.42f, col, a);
            for (int sx = -1; sx <= 1; sx += 2) {
                flatBox(vc, m, sx * (wx + 0.58f), 0f, cz, 0.12f, hy * 0.68f, 0.44f, col, a);
            }
        }

        // 3) Blinding Solar Sail EM Projectile Streak & Expanding Cyan Plasma Muzzle Shock Rings (u = 0.56 .. 0.96)
        if (u >= 0.56f && u <= 0.96f) {
            float p = (u - 0.56f) / 0.40f;
            float headS = EJECTOR_LENGTH - 4.0f + p * EJECTOR_STREAK_RANGE;
            float tailS = Math.max(4.0f, headS - (18.0f + 26.0f * p));
            float fade = p < 0.72f ? 1.0f : Mth.clamp((1.0f - p) / 0.28f, 0f, 1f);

            // Crossed volumetric projectile streak ribbons racing 115 blocks skyward along -Z (elevated 36 deg)
            ribbonGrad(vc, m, 0f, 0f, -tailS, 0f, 0f, -headS, 0.52f, 0f, 0f, DEEP_BLUE, 0, CYAN, (int) (215 * fade));
            ribbonGrad(vc, m, 0f, 0f, -tailS, 0f, 0f, -headS, 0f, 0.52f, 0f, DEEP_BLUE, 0, CYAN, (int) (215 * fade));
            ribbonGrad(vc, m, 0f, 0f, -Math.max(tailS, headS - 14f), 0f, 0f, -headS, 0.22f, 0f, 0f, CYAN, 0, SNOW, (int) (248 * fade));
            ribbonGrad(vc, m, 0f, 0f, -Math.max(tailS, headS - 14f), 0f, 0f, -headS, 0f, 0.22f, 0f, CYAN, 0, SNOW, (int) (248 * fade));
            // Gleaming golden-white Solar Sail payload head
            flatBox(vc, m, 0f, 0f, -headS, 0.48f, 0.48f, 1.45f, SOLAR_WHITE, (int) (250 * fade));
            flatBox(vc, m, 0f, 0f, -headS, 1.05f, 0.14f, 0.85f, GOLD, (int) (215 * fade));

            // 3 Expanding Cyan Plasma Muzzle Shock Rings blooming outward at launch (p in 0.0..0.48)
            if (p < 0.48f && lod != DISTANT) {
                Circle sc = lod == NEAR ? C24 : C16;
                float sp = p / 0.48f;
                for (int rIdx = 0; rIdx < 3; rIdx++) {
                    float rp = Mth.clamp(sp * 1.35f - rIdx * 0.16f, 0f, 1f);
                    if (rp <= 0.01f || rp >= 0.99f) continue;
                    float ringZ = -(EJECTOR_LENGTH + 0.6f + rIdx * 2.3f + rp * 3.8f);
                    float rad = 1.6f + rp * (4.8f - rIdx * 0.7f);
                    int alpha = (int) (215 * (1.0f - rp) * (1.0f - rp));
                    pose.pushPose();
                    try {
                        pose.translate(0f, 0f, ringZ);
                        pose.mulPose(Axis.XP.rotationDegrees(90f));
                        Matrix4f rm = pose.last().pose();
                        strip(vc, rm, sc, rad - 0.34f, rad + 0.34f, 0f, 0f, ICE_WHITE, alpha, CYAN, alpha / 3);
                    } finally {
                        pose.popPose();
                    }
                }
            }
        }
    }

    // =========================================================================
    // 2. PARABOLIC DYSON RAY RECEIVER (46-BLOCK-TALL x 38-BLOCK-WIDE DISH)
    // =========================================================================

    static void renderReceiver(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float time, boolean active) {
        var sp = new Sprites();
        VertexConsumer solid = solidBuffer(buffers);
        float tile = lod == NEAR ? 2.4f : (lod == MEDIUM ? 3.4f : 5.0f);
        int emit = active ? FULL_BRIGHT : WORLD_LIGHT;

        pose.pushPose();
        try {
            // Origin (0, 0, 0) becomes the ground-deck center of the physical ray_receiver base
            pose.translate(0f, 0f, RECEIVER_CENTER_Z);

            renderReceiverDishAndPiers(pose, solid, sp, lod, emit, tile);
            renderReceiverTripodAndFocalHub(pose, solid, sp, lod, emit, tile);

            if (!active) return;
            VertexConsumer glow = buffers.getBuffer(LIGHT);
            renderReceiverActiveBeam(pose, glow, lod, time);
        } finally {
            pose.popPose();
        }
    }

    private static void renderReceiverDishAndPiers(PoseStack pose, VertexConsumer v, Sprites sp,
                                                   CoreDetail lod, int emit, float tile) {
        Circle rimC = lod == NEAR ? C32 : (lod == MEDIUM ? C24 : C12);

        // 1) Concentric structural collector rings: inner hub collar, mid elevation ring, outer armored collector rim
        texRing(v, pose, rimC, 5.25f,  5.95f, 0.72f, 0.62f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
        texRing(v, pose, rimC, 14.50f, 13.15f, 0.78f, 0.68f, sp.rib, TINT_TITAN, WORLD_LIGHT, tile);
        texRing(v, pose, rimC, RECEIVER_DISH_R, RECEIVER_DISH_RIM_Y, 0.78f, 0.68f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
        texRing(v, pose, rimC, RECEIVER_DISH_R + 0.68f, RECEIVER_DISH_RIM_Y + 0.12f, 0.24f, 0.34f,
            sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 2.0f);

        // 2) 12 Sculpted Radial White-Orange-Titanium Parabolic Reflector Petal Arrays (r = 5.4 .. 19.0)
        float halfStep = (float) (Math.PI / RECEIVER_PETAL_COUNT);
        float petalHalfAng = halfStep * 0.88f; // crisp radial expansion seams between the 12 dish petals
        for (int k = 0; k < RECEIVER_PETAL_COUNT; k++) {
            float centerAng = k * (Mth.TWO_PI / RECEIVER_PETAL_COUNT);
            float a0 = centerAng - petalHalfAng;
            float a1 = centerAng + petalHalfAng;
            float ca0 = Mth.cos(a0), sa0 = Mth.sin(a0);
            float ca1 = Mth.cos(a1), sa1 = Mth.sin(a1);
            float cm = Mth.cos(centerAng), sm = Mth.sin(centerAng);

            // Parabolic reflective collector facets across 3 concentric tiers (solar + panelDyson top, ceramic underside)
            for (int ti = 0; ti < RECEIVER_TIER_R.length - 1; ti++) {
                float r0 = RECEIVER_TIER_R[ti], y0 = RECEIVER_TIER_Y[ti];
                float r1 = RECEIVER_TIER_R[ti + 1], y1 = RECEIVER_TIER_Y[ti + 1];
                float dr = r1 - r0, dy = y1 - y0;
                float slen = Mth.sqrt(dr * dr + dy * dy);
                // Inward-upward normal of concave parabolic surface
                float nx = -cm * (dy / slen), ny = dr / slen, nz = -sm * (dy / slen);
                float midW = ((r0 + r1) * 0.5f) * (a1 - a0);

                TextureAtlasSprite topSp = ti == 0 ? sp.panelDyson : sp.solar;
                int topRgb = ti == 0 ? TINT_TITAN : TINT_WHITE;
                emitDishPetalQuad(v, pose.last(),
                    ca0 * r0, y0, sa0 * r0,  ca1 * r0, y0, sa1 * r0,
                    ca1 * r1, y1, sa1 * r1,  ca0 * r1, y1, sa0 * r1,
                    nx, ny, nz, midW, slen, topSp, topRgb, WORLD_LIGHT, 2.2f);

                // Sculpted ceramic-white underside backing armor shell (offset 0.48 blocks outward along -normal)
                float ox = -nx * 0.48f, oy = -ny * 0.48f, oz = -nz * 0.48f;
                emitDishPetalQuad(v, pose.last(),
                    ca1 * r0 + ox, y0 + oy, sa1 * r0 + oz,  ca0 * r0 + ox, y0 + oy, sa0 * r0 + oz,
                    ca0 * r1 + ox, y1 + oy, sa0 * r1 + oz,  ca1 * r1 + ox, y1 + oy, sa1 * r1 + oz,
                    -nx, -ny, -nz, midW, slen, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
            }

            // Sweeping underside radial ceramic-titanium structural rib spine supporting each petal
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(-k * 30f));
                for (int ti = 0; ti < RECEIVER_TIER_R.length - 1; ti++) {
                    texBeam(v, pose,
                        RECEIVER_TIER_R[ti],     RECEIVER_TIER_Y[ti] - 0.62f, 0f,
                        RECEIVER_TIER_R[ti + 1], RECEIVER_TIER_Y[ti + 1] - 0.62f, 0f,
                        0.48f, 0.52f, ti == 1 ? sp.rib : sp.cap, ti == 1 ? TINT_TITAN : TINT_WHITE, WORLD_LIGHT, tile);
                }
                // Outer collector rim sensor pod & safety-orange rib tip cap
                texBox(v, pose, RECEIVER_DISH_R + 0.25f, RECEIVER_DISH_RIM_Y + 0.25f, 0f,
                    0.78f, 0.72f, 0.86f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.8f);
                texBox(v, pose, RECEIVER_DISH_R + 0.45f, RECEIVER_DISH_RIM_Y + 0.88f, 0f,
                    0.56f, 0.26f, 0.62f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.6f);
                if (lod != DISTANT) {
                    texBox(v, pose, RECEIVER_DISH_R - 0.58f, RECEIVER_DISH_RIM_Y + 0.35f, 0f,
                        0.12f, 0.36f, 0.48f, sp.guide, TINT_WHITE, emit, 1.4f);
                }
            } finally {
                pose.popPose();
            }
        }

        // 3) Four Grounded Outer Anchor Piers (r = 14.5, y = -1 .. 13.4) + Safety-Orange Hydraulic Elevation Trusses
        for (int p = 0; p < RECEIVER_PIER_COUNT; p++) {
            pose.pushPose();
            try {
                // 45, 135, 225, 315 deg — keeps the front (+Z) controller plaza completely open
                pose.mulPose(Axis.YP.rotationDegrees(-(p * 90f + 45f)));
                // Broad grounded anchor foot extending to y = -1.0
                texBox(v, pose, 14.5f, 0.25f, 0f, 2.05f, 1.25f, 2.05f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texFrustumY(v, pose, 14.5f, 2.55f, 0f, 1.85f, 1.85f, 1.38f, 1.38f, 1.05f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
                // Main ceramic-titanium elevation pier column
                texBox(v, pose, 14.5f, 8.15f, 0f, 1.18f, 4.55f, 1.25f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
                texBox(v, pose, 14.5f, 12.65f, 0f, 1.38f, 0.55f, 1.42f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texBox(v, pose, 14.5f, 5.25f, 0f, 1.34f, 0.36f, 1.38f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
                if (lod != DISTANT) {
                    texBox(v, pose, 15.72f, 8.25f, 0f, 0.10f, 2.45f, 0.85f, sp.louver, TINT_WHITE, WORLD_LIGHT, 1.6f);
                }
                // Safety-Orange hydraulic elevation trusses supporting both the outer dish rim and mid dish bowl
                for (int s = -1; s <= 1; s += 2) {
                    texStrut(v, pose, 14.5f, 8.8f, s * 0.85f, 18.7f, 18.6f, s * 0.65f, 0.38f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 2.0f);
                    texStrut(v, pose, 14.2f, 4.6f, s * 0.85f, 10.2f,  8.8f, s * 0.65f, 0.36f, sp.rib, TINT_TITAN, WORLD_LIGHT, 2.0f);
                }
            } finally {
                pose.popPose();
            }
        }
    }

    private static void renderReceiverTripodAndFocalHub(PoseStack pose, VertexConsumer v, Sprites sp,
                                                        CoreDetail lod, int emit, float tile) {
        Circle hubC = lod == NEAR ? C24 : C16;

        // 1) Three Colossal Sweeping Tripod Optical Receiver Pylons converging at y = 38.0
        for (int p = 0; p < RECEIVER_PYLON_COUNT; p++) {
            pose.pushPose();
            try {
                // Angles 270 (-Z back), 30, 150 -> 120-deg tripod with front +Z completely unobstructed
                pose.mulPose(Axis.YP.rotationDegrees(-RECEIVER_PYLON_ANGLES[p]));

                // Heavy dish-perimeter pylon root turret seated on the r=14.5 structural ring
                texBox(v, pose, 14.6f, 13.8f, 0f, 1.45f, 1.25f, 1.35f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texBox(v, pose, 14.8f, 15.1f, 0f, 1.25f, 0.42f, 1.22f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);

                for (int i = 0; i < RECEIVER_PYLON_R.length - 1; i++) {
                    float r0 = RECEIVER_PYLON_R[i], y0 = RECEIVER_PYLON_Y[i];
                    float r1 = RECEIVER_PYLON_R[i + 1], y1 = RECEIVER_PYLON_Y[i + 1];
                    float w = 0.84f - i * 0.11f;
                    // Primary sweeping ceramic-white armored pylon girder
                    texBeam(v, pose, r0, y0, 0f, r1, y1, 0f, w, w * 1.08f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
                    if (lod != DISTANT) {
                        // Inner dark-titanium structural chord truss bracing the sweeping arch
                        texStrut(v, pose, r0 - 0.85f, y0 - 0.35f, 0f, r1 - 0.72f, y1 - 0.35f, 0f,
                            0.32f, sp.rib, TINT_TITAN, WORLD_LIGHT, tile);
                    }
                }
                // Safety-orange elbow clamp collars at the outer knee (y=21.6) and upper shoulder (y=30.4)
                texBox(v, pose, 15.8f, 21.6f, 0f, 1.05f, 1.05f, 1.12f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
                texBox(v, pose, 11.8f, 30.4f, 0f, 0.88f, 0.88f, 0.96f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
            } finally {
                pose.popPose();
            }
        }

        // 2) Suspended Armored Graviton Focal Collector Chamber (y = 33.8 .. 40.8, centered at y = 38.0)
        // Downward optical concentrator nozzle aimed cleanly at the physical y=6.5 receiver optics hub
        texFrustumY(v, pose, 0f, 34.8f, 0f, 1.15f, 1.15f, 2.35f, 2.35f, 1.05f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.8f);
        // Lower & upper ceramic-titanium armored collector collars
        texRing(v, pose, hubC, 3.15f, 36.25f, 0.78f, 0.56f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
        texRing(v, pose, hubC, 3.35f, 39.75f, 0.85f, 0.62f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
        // Central Safety-Orange tripod suspension yoke ring at y = 38.0
        texRing(v, pose, hubC, 3.75f, RECEIVER_FOCAL_Y, 0.52f, 0.44f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
        // Panoramic glowing graviton lens drum inside the chamber (y = 36.7 .. 39.3)
        texRing(v, pose, hubC, 2.45f, RECEIVER_FOCAL_Y, 0.36f, 1.25f, sp.glass, TINT_GLASS, emit, 1.8f);

        // 3) Crowning Slender Optical Antenna Spire (y = 40.4 .. 46.0)
        texFrustumY(v, pose, 0f, 41.4f, 0f, 2.25f, 2.25f, 0.82f, 0.82f, 1.05f, sp.cap, TINT_WHITE, WORLD_LIGHT, 1.8f);
        texFrustumY(v, pose, 0f, 44.1f, 0f, 0.62f, 0.62f, 0.18f, 0.18f, 1.75f, sp.rib, TINT_TITAN, WORLD_LIGHT, 1.6f);
        texRing(v, pose, hubC, 2.25f, 42.4f, 0.24f, 0.18f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.6f);
        texRing(v, pose, hubC, 1.45f, 44.2f, 0.18f, 0.16f, sp.cap, TINT_WHITE, WORLD_LIGHT, 1.6f);
        texBox(v, pose, 0f, RECEIVER_TOP_Y - 0.18f, 0f, 0.28f, 0.28f, 0.28f, sp.guide, TINT_WHITE, emit, 1.0f);
    }

    private static void renderReceiverActiveBeam(PoseStack pose, VertexConsumer vc, CoreDetail lod, float time) {
        Circle bc = lod == NEAR ? C24 : (lod == MEDIUM ? C16 : C12);
        float pulse = 0.86f + 0.14f * Mth.sin(time * (Mth.TWO_PI / 48f));
        Matrix4f m = pose.last().pose();

        // 1) Towering Continuous Golden-Cyan Dyson Swarm Energy Reception Beam (y = 180 -> y = 38)
        strip(vc, m, bc, 0.56f, 0.44f, RECEIVER_FOCAL_Y, RECEIVER_BEAM_TOP_Y, SOLAR_WHITE, (int) (240 * pulse), GOLD, 185);
        strip(vc, m, bc, 1.18f, 0.96f, RECEIVER_FOCAL_Y, RECEIVER_BEAM_TOP_Y, GOLD, (int) (145 * pulse), AMBER, 95);
        strip(vc, m, bc, 1.92f, 1.62f, RECEIVER_FOCAL_Y, RECEIVER_BEAM_TOP_Y, CYAN, (int) (78 * pulse), DEEP_BLUE, 28);

        // 6 Pulsing Downward Energy Compression Rings streaming smoothly from y = 175 into the y = 38 focal chamber
        float flow = ((time % 120f) + 120f) % 120f / 120f;
        int ringCount = lod == DISTANT ? 3 : 6;
        for (int i = 0; i < ringCount; i++) {
            float u = (flow + i / (float) ringCount) % 1.0f;
            float ry = RECEIVER_BEAM_TOP_Y - 5.0f - u * (RECEIVER_BEAM_TOP_Y - 5.0f - RECEIVER_FOCAL_Y);
            float rad = 2.65f - u * 0.55f;
            int a = (int) (215 * Mth.sin(u * Mth.PI));
            strip(vc, m, bc, rad - 0.52f, rad + 0.52f, ry, ry, SOLAR_WHITE, a, CYAN, a / 3);
            strip(vc, m, bc, rad, rad, ry - 0.42f, ry + 0.42f, GOLD, a, CYAN, 0);
        }

        // 2) Blazing Graviton Focal Core inside y = 38 chamber
        pose.pushPose();
        try {
            pose.translate(0f, RECEIVER_FOCAL_Y, 0f);
            pose.mulPose(Axis.YP.rotationDegrees((time * 2.2f) % 360f));
            Matrix4f fm = pose.last().pose();
            flatBox(vc, fm, 0f, 0f, 0f, 1.05f, 1.05f, 1.05f, SOLAR_WHITE, (int) (245 * pulse));
            flatBox(vc, fm, 0f, 0f, 0f, 1.65f, 0.45f, 1.65f, GOLD, (int) (185 * pulse));
            if (lod != DISTANT) {
                pose.mulPose(Axis.XP.rotationDegrees(26f));
                strip(vc, pose.last().pose(), bc, 2.75f, 3.35f, 0f, 0f, CYAN, (int) (175 * pulse), ICE_WHITE, 60);
            }
        } finally {
            pose.popPose();
        }

        // 3) 12 Luminous Collector Rays refracting from the parabolic dish petals into the y = 38 focal hub
        if (lod != DISTANT) {
            int rayStep = lod == NEAR ? 1 : 2;
            for (int k = 0; k < RECEIVER_PETAL_COUNT; k += rayStep) {
                float ang = k * (Mth.TWO_PI / RECEIVER_PETAL_COUNT);
                float ca = Mth.cos(ang), sa = Mth.sin(ang);
                float px = ca * 14.5f, pz = sa * 14.5f;
                float py = RECEIVER_TIER_Y[2] + 0.45f;
                float shimmer = 0.65f + 0.35f * Mth.sin(time * (Mth.TWO_PI / 45f) + k * 0.85f);
                // Crossed additive laser rays connecting petal collector face to the focal chamber
                ribbonGrad(vc, m, px, py, pz, ca * 1.4f, RECEIVER_FOCAL_Y - 1.2f, sa * 1.4f,
                    -sa * 0.24f, 0f, ca * 0.24f, GOLD, (int) (125 * shimmer), SOLAR_WHITE, (int) (205 * shimmer));
                ribbonGrad(vc, m, px, py, pz, ca * 1.4f, RECEIVER_FOCAL_Y - 1.2f, sa * 1.4f,
                    0f, 0.22f, 0f, CYAN, (int) (95 * shimmer), ICE_WHITE, (int) (175 * shimmer));
            }
            // Subtle shimmering golden-cyan collector halo hugging the 38-block parabolic dish rim
            strip(vc, m, bc, RECEIVER_DISH_R - 0.8f, RECEIVER_DISH_R + 0.2f,
                RECEIVER_DISH_RIM_Y + 0.35f, RECEIVER_DISH_RIM_Y + 0.35f, GOLD, (int) (115 * pulse), CYAN, 0);
        }

        // 4) Concentrated Vertical Plasma Power Conduit plunging straight down from y = 34.5 into the y = 6.5 receiver hub
        strip(vc, m, bc, 0.42f, 0.52f, 6.4f, 34.6f, SOLAR_WHITE, (int) (238 * pulse), ICE_WHITE, (int) (220 * pulse));
        strip(vc, m, bc, 0.92f, 1.05f, 6.4f, 34.6f, CYAN, (int) (142 * pulse), GOLD, (int) (132 * pulse));
        if (lod != DISTANT) {
            float downPhase = ((time % 40f) + 40f) % 40f / 40f;
            for (int i = 0; i < 3; i++) {
                float u = (downPhase + i / 3.0f) % 1.0f;
                float cy = 34.2f - u * 27.2f;
                int a = (int) (210 * Mth.sin(u * Mth.PI));
                strip(vc, m, bc, 0.85f, 1.65f, cy, cy, ICE_WHITE, a, CYAN, 0);
            }
        }
    }

    /** Emits a world-tiled quadrilateral facet for a sculpted parabolic collector petal. */
    private static void emitDishPetalQuad(VertexConsumer v, PoseStack.Pose pose,
                                          float ax, float ay, float az,
                                          float bx, float by, float bz,
                                          float cx, float cy, float cz,
                                          float dx, float dy, float dz,
                                          float nx, float ny, float nz,
                                          float uLen, float vLen,
                                          TextureAtlasSprite sp, int rgb, int light, float tile) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int nu = Math.max(1, Math.min(8, (int) Math.ceil(uLen / tile)));
        int nv = Math.max(1, Math.min(8, (int) Math.ceil(vLen / tile)));
        float u0 = sp.getU0(), u1 = sp.getU1(), v0 = sp.getV0(), v1 = sp.getV1();

        for (int iu = 0; iu < nu; iu++) {
            float su0 = (float) iu / nu, su1 = (float) (iu + 1) / nu;
            for (int iv = 0; iv < nv; iv++) {
                float sv0 = (float) iv / nv, sv1 = (float) (iv + 1) / nv;

                float p00x = bilerp(ax, bx, dx, cx, su0, sv0);
                float p00y = bilerp(ay, by, dy, cy, su0, sv0);
                float p00z = bilerp(az, bz, dz, cz, su0, sv0);

                float p10x = bilerp(ax, bx, dx, cx, su1, sv0);
                float p10y = bilerp(ay, by, dy, cy, su1, sv0);
                float p10z = bilerp(az, bz, dz, cz, su1, sv0);

                float p11x = bilerp(ax, bx, dx, cx, su1, sv1);
                float p11y = bilerp(ay, by, dy, cy, su1, sv1);
                float p11z = bilerp(az, bz, dz, cz, su1, sv1);

                float p01x = bilerp(ax, bx, dx, cx, su0, sv1);
                float p01y = bilerp(ay, by, dy, cy, su0, sv1);
                float p01z = bilerp(az, bz, dz, cz, su0, sv1);

                emit(v, pose, p00x, p00y, p00z, r, g, b, u0, v1, light, nx, ny, nz);
                emit(v, pose, p10x, p10y, p10z, r, g, b, u1, v1, light, nx, ny, nz);
                emit(v, pose, p11x, p11y, p11z, r, g, b, u1, v0, light, nx, ny, nz);
                emit(v, pose, p01x, p01y, p01z, r, g, b, u0, v0, light, nx, ny, nz);
            }
        }
    }

    private static float bilerp(float p00, float p10, float p01, float p11, float u, float v) {
        float a = p00 + (p10 - p00) * u;
        float b = p01 + (p11 - p01) * u;
        return a + (b - a) * v;
    }

    // =========================================================================
    // 3. VERTICAL LAUNCH SILO (56-BLOCK AEROSPACE CARRIER ROCKET GANTRY TOWER)
    // =========================================================================

    static void renderSilo(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float time, boolean active) {
        var sp = new Sprites();
        VertexConsumer solid = solidBuffer(buffers);
        float tile = lod == NEAR ? 2.2f : (lod == MEDIUM ? 3.2f : 4.8f);
        int emit = active ? FULL_BRIGHT : WORLD_LIGHT;

        float rocketY = active ? siloRocketY(time) : SILO_PAD_Y;
        float swingDeg = siloArmSwingDeg(time, active);

        pose.pushPose();
        try {
            // Origin (0, 0, 0) becomes the ground-deck center of the physical vertical_silo launch shaft
            pose.translate(0f, 0f, SILO_CENTER_Z);

            // 1) Monumental 56-block 4-tower lattice service gantry, flame-trench deflectors & swinging umbilical arms
            renderSiloGantrySolid(pose, solid, sp, lod, emit, swingDeg, tile);

            // 2) High-Detail 30-Block-Tall White-Orange Carrier Rocket inside the launch bay
            renderCarrierRocketSolid(pose, solid, sp, lod, emit, rocketY, tile);

            // 3) Additive launch cycle FX (ignition trench glow, rocket thruster plume, shock diamonds, tower beacons)
            if (!active) return;
            VertexConsumer glow = buffers.getBuffer(LIGHT);
            renderSiloActiveFX(pose, glow, lod, time, rocketY);
        } finally {
            pose.popPose();
        }
    }

    private static void renderSiloGantrySolid(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                              int emit, float swingDeg, float tile) {
        float c = SILO_TOWER_OFFSET; // +-5.2

        // 1) Stepped Flame-Trench Exhaust Deflectors at ground level (y = -1 .. 6.2) on the 3 non-controller sides
        //    (keeps front +Z controller at (0, 0..1, +3) 100% open & accessible!)
        for (int side = 0; side < 3; side++) {
            float rotDeg = side == 0 ? 0f : (side == 1 ? 180f : 90f); // +X, -X, -Z
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(rotDeg));
                // Heavy armored flame-trench blast hood flanking the physical r=3.5 silo base
                texBox(v, pose, 5.85f, 0.25f, 0f, 2.35f, 1.25f, 3.65f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texFrustumY(v, pose, 5.65f, 3.25f, 0f, 2.15f, 3.25f, 1.45f, 2.55f, 1.75f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texBox(v, pose, 5.65f, 5.15f, 0f, 1.55f, 0.34f, 2.68f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
                if (lod != DISTANT) {
                    texBox(v, pose, 7.65f, 2.65f, 0f, 0.22f, 1.55f, 2.25f, sp.louver, TINT_WHITE, WORLD_LIGHT, 1.6f);
                }
            } finally {
                pose.popPose();
            }
        }
        // Grand elevated launch-control portal arch on front +Z face (y = 5.4..7.2, clears controller & walkway below)
        texBox(v, pose, 0f, 6.25f, c, 4.45f, 0.85f, 0.85f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
        texBox(v, pose, 0f, 7.22f, c + 0.15f, 4.25f, 0.28f, 0.68f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);

        // 2) Stepped launch gantry
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                float px = sx * c, pz = sz * c;
                // Wide armored ground anchor shoe extending to y = -1.0
                texBox(v, pose, px, 0.65f, pz, 1.65f, 1.65f, 1.65f, sp.tread, TINT_WHITE, WORLD_LIGHT, 2.0f);
                texFrustumY(v, pose, px, 3.25f, pz, 1.52f, 1.52f, 1.15f, 1.15f, 0.95f, sp.cap, TINT_WHITE, WORLD_LIGHT, 2.0f);
                // Rear service towers carry the swing arms. The forward pair
                // end at the first access deck so the payload stays visible.
                float top = sz > 0 ? SILO_FRONT_Y : SILO_TOP_Y;
                float half = (top - 4.4f) / 2;
                texBox(v, pose, px, 4 + half, pz, 0.88f, half, 0.88f, sp.rib, TINT_TITAN, WORLD_LIGHT, tile);
                texBox(v, pose, px + sx*0.44f, 4 + half, pz, 0.48f, half, 0.72f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
                texBox(v, pose, px, 4 + half, pz + sz*0.44f, 0.72f, half, 0.48f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
                texBox(v, pose, px, top - 0.15f, pz, 0.36f, 0.55f, 0.36f, sp.guide, TINT_WHITE, emit, 1.2f);
                if (sz > 0) {
                    texBeam(v,pose,px,19,pz,px,38,-c,0.84f,0.85f,sp.tread,TINT_WHITE,WORLD_LIGHT,tile);
                    texBeam(v,pose,px+sx*0.8f,19,pz,px+sx*0.8f,38,-c,0.4f,0.66f,sp.cap,TINT_WHITE,WORLD_LIGHT,tile);
                    texBox(v,pose,px,28.5f,0,1.3f,0.85f,1.42f,sp.ceramic,TINT_ORANGE,WORLD_LIGHT,tile);
                    texBox(v,pose,px,29,-2.6f,0.75f,0.62f,2.7f,sp.rib,TINT_WHITE,WORLD_LIGHT,tile);
                    texBox(v,pose,px,38,-c,1.32f,1.26f,1.26f,sp.cap,TINT_WHITE,WORLD_LIGHT,tile);
                    texBox(v,pose,px+sx*1.34f,38,-c,0.1f,0.86f,0.86f,sp.louver,TINT_WHITE,WORLD_LIGHT,tile);
                }
            }
        }

        // Separate service mast on the rear, with a stepped observation room
        // and an exposed riser. Leave the central launch cylinder completely clear.
        texBox(v,pose,-3,22,-8,1.85f,21,1.46f,sp.tread,TINT_WHITE,WORLD_LIGHT,tile);
        texBox(v,pose,-3,23,-9.45f,1.4f,19,0.25f,sp.cap,TINT_IVORY,WORLD_LIGHT,tile);
        texBox(v,pose,-5,25,-8,0.44f,21,0.44f,sp.ceramic,TINT_ORANGE,WORLD_LIGHT,tile);
        for (int level = 0; level < 3; level++) {
            float y = 11 + level*13.5f;
            texBox(v,pose,-3,y,-7.5f,2.8f,0.45f,2.8f,sp.rib,TINT_TITAN,WORLD_LIGHT,tile);
            if (lod != DISTANT) {
                texBox(v,pose,-3,y+1,-9.85f,1.85f,0.58f,0.15f,sp.louver,TINT_WHITE,WORLD_LIGHT,tile);
                texStrut(v,pose,-5,y,-8,-5,y+5,-5,0.32f,sp.cap,TINT_WHITE,WORLD_LIGHT,tile);
            }
        }
        texFrustumY(v,pose,-3,43,-8,2,1.5f,3.5f,2.5f,1.5f,sp.cap,TINT_IVORY,WORLD_LIGHT,tile);
        texBox(v,pose,-3,45.4f,-8,3.35f,0.93f,2.32f,sp.glass,TINT_GLASS,emit,tile);
        texBox(v,pose,-3,46.6f,-8,3.62f,0.38f,2.65f,sp.cap,TINT_IVORY,WORLD_LIGHT,tile);
        texBox(v,pose,-5,51,-9,0.22f,4.3f,0.22f,sp.rib,TINT_WHITE,WORLD_LIGHT,tile);
        texBox(v,pose,-5,55.5f,-9,0.28f,0.35f,0.28f,sp.guide,TINT_WHITE,emit,tile);

        // 3) Dense Horizontal Truss Collars every 9 blocks (y = 11, 20, 29, 38, 47, 55.2) + Diagonal Steel K-Bracing
        for (int face = 0; face < 4; face++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(face * 90f));
                for (int ci = 0; ci < SILO_COLLAR_YS.length; ci++) {
                    float y = SILO_COLLAR_YS[ci];
                    boolean crown = ci == SILO_COLLAR_YS.length - 1;
                    // Open the viewing bay towards +Z. Only the rear and
                    // side frames carry continuous bracing and maintenance rails.
                    if (face != 1 && ci > 1) break;
                    boolean open = face == 3 && ci > 0;
                    texBox(v,pose,c,y,c,1.18f,0.42f,1.18f,sp.ceramic,
                            crown || ci == 0 ? TINT_ORANGE : TINT_IVORY,WORLD_LIGHT,tile);
                    if (open) continue;
                    texBox(v,pose,c,y,0,crown ? 0.92f : 0.62f,crown ? 0.88f : 0.56f,4.35f,
                            sp.tread,TINT_WHITE,WORLD_LIGHT,tile);
                    texBox(v,pose,c+(crown ? 0.78f : 0.52f),y+0.18f,0,0.24f,crown ? 0.46f : 0.28f,4.25f,
                            sp.ceramic,crown ? TINT_ORANGE : TINT_IVORY,WORLD_LIGHT,tile);
                    // Diagonal steel K-bracing truss chords in every 9-block bay (NEAR & MEDIUM)
                    if (lod != DISTANT && (face == 1 || (ci == 0 && face != 3)) && !crown) {
                        float yNext = SILO_COLLAR_YS[ci + 1];
                        float yMid = (y + yNext) * 0.5f;
                        texStrut(v, pose, c, y + 0.5f, -4.25f, c, yMid, 0f, 0.22f, sp.rib, TINT_DARK, WORLD_LIGHT, 2.4f);
                        texStrut(v, pose, c, y + 0.5f,  4.25f, c, yMid, 0f, 0.22f, sp.rib, TINT_DARK, WORLD_LIGHT, 2.4f);
                        texStrut(v, pose, c, yNext - 0.5f, -4.25f, c, yMid, 0f, 0.22f, sp.rib, TINT_DARK, WORLD_LIGHT, 2.4f);
                        texStrut(v, pose, c, yNext - 0.5f,  4.25f, c, yMid, 0f, 0.22f, sp.rib, TINT_DARK, WORLD_LIGHT, 2.4f);
                    }
                }
                // Crowning telemetry glazing on the y = 55.2 launch-control gantry gallery
                if (face == 1) texBox(v, pose, c + 0.85f, 54.65f, 0f, 0.10f, 0.42f, 3.25f, sp.glass, TINT_GLASS, emit, 1.8f);
            } finally {
                pose.popPose();
            }
        }

        // Cantilevered service crane, offset beyond the launch envelope.
        texBox(v,pose,c,54,-2,0.82f,0.74f,6,sp.cap,TINT_WHITE,WORLD_LIGHT,tile);
        texBeam(v,pose,c,47,-c,c,53,3,0.48f,0.48f,sp.rib,TINT_TITAN,WORLD_LIGHT,tile);
        texBox(v,pose,c,54,4,1,0.92f,0.68f,sp.ceramic,TINT_ORANGE,WORLD_LIGHT,tile);
        if (lod != DISTANT) {
            for (int side = -1; side <= 1; side += 2)
                texBox(v,pose,c+side*0.34f,50,4,0.06f,4,0.06f,sp.tread,TINT_WHITE,WORLD_LIGHT,tile);
            texBox(v,pose,c,46,4,0.65f,0.44f,0.48f,sp.ceramic,TINT_ORANGE,WORLD_LIGHT,tile);
        }

        // 4) Three Cantilevered Safety-Orange Umbilical Service Swing Arms at y = 20, 32, 44
        //    Mounted on the rear gantry mast (z = -5.2) and swinging cleanly back during rocket liftoff!
        for (int ai = 0; ai < SILO_ARM_YS.length; ai++) {
            float ay = SILO_ARM_YS[ai];
            int hingeSide = ai % 2 == 0 ? -1 : 1; // alternate left/right rear gantry towers for authentic aerospace balance
            pose.pushPose();
            try {
                pose.translate(hingeSide * 3.8f, ay, -c);
                // Hinge housing box on gantry collar
                texBox(v, pose, 0f, 0f, 0f, 0.72f, 0.85f, 0.78f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.6f);
                // Swing smoothly away from the central launch bay before & during liftoff
                pose.mulPose(Axis.YP.rotationDegrees(hingeSide * swingDeg));
                // Arm extends diagonally from (hingeSide*3.8, -5.2) to the rocket fuselage edge (~1.45 from center)
                float tipX = -hingeSide * 2.85f;
                float tipZ = 3.95f;
                texBeam(v, pose, 0f,  0.34f, 0f, tipX,  0.22f, tipZ, 0.28f, 0.26f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
                texBeam(v, pose, 0f, -0.34f, 0f, tipX, -0.22f, tipZ, 0.28f, 0.26f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
                // White ceramic umbilical docking clamp head clasping the carrier rocket fuselage
                texBox(v, pose, tipX, 0f, tipZ, 0.62f, 0.68f, 0.52f, sp.cap, TINT_WHITE, WORLD_LIGHT, 1.6f);
                texBox(v, pose, tipX, 0f, tipZ + 0.42f, 0.48f, 0.42f, 0.16f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.4f);
            } finally {
                pose.popPose();
            }
        }
    }

    /** High-Detail 30-Block-Tall White-Orange Carrier Rocket (staged ceramic fuselage, 4 delta fins, orange interstage, glazed fairing). */
    private static void renderCarrierRocketSolid(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                                 int emit, float rocketY, float tile) {
        // Compute fin deployment so delta fins fold cleanly inside the 3x3 physical silo bore during subterranean reload
        float finDeploy = Mth.clamp((rocketY - 8.5f) / 2.2f, 0f, 1f);

        pose.pushPose();
        try {
            pose.translate(0f, rocketY, 0f);

            // 1) Engine Bell Thrust Skirt (ry = 0.0 .. 2.8) — skip when deep underground during subterranean reload
            if (rocketY + 2.8f > 1.2f) {
                texFrustumY(v, pose, 0f, 1.65f, 0f, 1.42f, 1.42f, 1.32f, 1.32f, 1.15f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.8f);
                // 4 Clustered Heavy Rocket Engine Nozzles
                for (int sx = -1; sx <= 1; sx += 2) {
                    for (int sz = -1; sz <= 1; sz += 2) {
                        texFrustumY(v, pose, sx * 0.62f, 0.45f, sz * 0.62f, 0.46f, 0.46f, 0.28f, 0.28f, 0.55f,
                            sp.rib, TINT_STEEL, WORLD_LIGHT, 1.4f);
                    }
                }
            }

            // 2) First Stage Main Ceramic Booster Fuselage (ry = 2.8 .. 14.5)
            if (rocketY + 14.5f > 1.2f) {
                float lowY = Math.max(2.8f, 1.0f - rocketY);
                float midY = (lowY + 14.5f) * 0.5f;
                float halfH = (14.5f - lowY) * 0.5f;
                if (halfH > 0.1f) {
                    texBox(v, pose, 0f, midY, 0f, 1.34f, halfH, 1.34f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
                    // Rotated 45-deg octagonal armor sleeve for crisp cylindrical rocket fuselage silhouette
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(45f));
                        texBox(v, pose, 0f, midY, 0f, 1.34f, halfH - 0.04f, 1.34f, sp.cap, TINT_IVORY, WORLD_LIGHT, tile);
                    } finally {
                        pose.popPose();
                    }
                    // Lower Safety-Orange roll-pattern aerospace band (ry = 4.6)
                    if (rocketY + 4.6f > 1.6f) {
                        texBox(v, pose, 0f, 4.6f, 0f, 1.42f, 0.52f, 1.42f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
                    }
                }
            }

            // 3) Four Dark-Titanium Delta Booster Fins (ry = 3.2 .. 10.2) on the 4 diagonal axes
            if (finDeploy > 0.05f) {
                float reach = 1.45f * finDeploy;
                for (int k = 0; k < 4; k++) {
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(k * 90f + 45f));
                        // Stepped aerodynamic swept delta stabilizer fin
                        texBox(v, pose, 1.35f + reach * 0.48f, 4.8f, 0f, reach * 0.52f, 1.65f, 0.24f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.8f);
                        texBeam(v, pose, 1.25f, 9.8f, 0f, 1.35f + reach, 3.8f, 0f, 0.22f, 0.36f, sp.rib, TINT_TITAN, WORLD_LIGHT, 1.8f);
                        texBox(v, pose, 1.35f + reach, 4.2f, 0f, 0.22f, 1.15f, 0.28f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.4f);
                    } finally {
                        pose.popPose();
                    }
                }
            }

            // 4) Iconic Safety-Orange Interstage Ring (ry = 14.5 .. 17.0)
            if (rocketY + 17.0f > 1.2f) {
                texBox(v, pose, 0f, 15.75f, 0f, 1.42f, 1.25f, 1.42f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.8f);
                texBox(v, pose, 0f, 14.65f, 0f, 1.46f, 0.24f, 1.46f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.6f);
                texBox(v, pose, 0f, 16.85f, 0f, 1.46f, 0.24f, 1.46f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.6f);
                if (lod != DISTANT) {
                    texBox(v, pose, 0f, 15.75f, 0f, 1.48f, 0.55f, 0.65f, sp.louver, TINT_WHITE, WORLD_LIGHT, 1.4f);
                    texBox(v, pose, 0f, 15.75f, 0f, 0.65f, 0.55f, 1.48f, sp.louver, TINT_WHITE, WORLD_LIGHT, 1.4f);
                }
            }

            // 5) Second Stage Orbital Transfer Fuselage (ry = 17.0 .. 23.0)
            texBox(v, pose, 0f, 20.0f, 0f, 1.22f, 3.0f, 1.22f, sp.cap, TINT_WHITE, WORLD_LIGHT, tile);
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(45f));
                texBox(v, pose, 0f, 20.0f, 0f, 1.22f, 2.96f, 1.22f, sp.cap, TINT_IVORY, WORLD_LIGHT, tile);
            } finally {
                pose.popPose();
            }
            if (lod != DISTANT) {
                texBox(v, pose, 0f, 20.2f, 0f, 1.28f, 1.15f, 0.58f, sp.panelClean, TINT_WHITE, emit, 1.6f);
                texBox(v, pose, 0f, 20.2f, 0f, 0.58f, 1.15f, 1.28f, sp.panelClean, TINT_WHITE, emit, 1.6f);
            }

            // 6) Glazed Payload Fairing & Aerodynamic Ogive Nosecone (ry = 23.0 .. 30.0)
            texFrustumY(v, pose, 0f, 23.5f, 0f, 1.22f, 1.22f, 1.36f, 1.36f, 0.55f, sp.tread, TINT_WHITE, WORLD_LIGHT, 1.6f);
            texBox(v, pose, 0f, 24.85f, 0f, 1.34f, 0.85f, 1.34f, sp.cap, TINT_WHITE, WORLD_LIGHT, 1.8f);
            // Glowing glazed payload fairing inspection windows showing Dyson carrier payload inside
            texBox(v, pose, 0f, 24.85f, 0f, 1.39f, 0.52f, 0.72f, sp.glass, TINT_GLASS, emit, 1.6f);
            texBox(v, pose, 0f, 24.85f, 0f, 0.72f, 0.52f, 1.39f, sp.glass, TINT_GLASS, emit, 1.6f);
            // Stepped ceramic aerodynamic ogive nosecone + safety-orange noseband + tip telemetry spike to ry = 30.0
            texFrustumY(v, pose, 0f, 26.85f, 0f, 1.34f, 1.34f, 0.72f, 0.72f, 1.15f, sp.cap, TINT_IVORY, WORLD_LIGHT, 1.8f);
            texBox(v, pose, 0f, 28.05f, 0f, 0.76f, 0.24f, 0.76f, sp.ceramic, TINT_ORANGE, WORLD_LIGHT, 1.4f);
            texFrustumY(v, pose, 0f, 29.05f, 0f, 0.68f, 0.68f, 0.16f, 0.16f, 0.82f, sp.cap, TINT_WHITE, WORLD_LIGHT, 1.4f);
            texBox(v, pose, 0f, 29.85f, 0f, 0.10f, 0.25f, 0.10f, sp.rib, TINT_TITAN, WORLD_LIGHT, 1.0f);
        } finally {
            pose.popPose();
        }
    }

    private static void renderSiloActiveFX(PoseStack pose, VertexConsumer vc, CoreDetail lod, float time, float rocketY) {
        float u = siloPhase(time);
        Circle pc = lod == NEAR ? C24 : (lod == MEDIUM ? C16 : C12);
        Matrix4f m = pose.last().pose();
        float flicker = 0.88f + 0.12f * Mth.sin(time * (Mth.TWO_PI / 7.5f));

        // 1) Aviation strobe beacons crowning the two pairs of gantry towers
        float strobe = 0.55f + 0.45f * Mth.sin(time * (Mth.TWO_PI / 30f));
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                flatBox(vc, m, sx * SILO_TOWER_OFFSET, (sz > 0 ? SILO_FRONT_Y : SILO_TOP_Y) + 0.45f, sz * SILO_TOWER_OFFSET,
                    0.34f, 0.34f, 0.34f, (sx * sz > 0) ? ORANGE_BRIGHT : CYAN, (int) (240 * strobe));
            }
        }

        // 2) Phase 1 (0.00..0.28): Staging & Ignition Warm-up billowing from the 3 ground flame-trench exhaust deflectors
        float trenchGlow = 0f;
        if (u < SILO_LIFTOFF_START) {
            trenchGlow = Mth.clamp((u - 0.04f) / (SILO_LIFTOFF_START - 0.04f), 0f, 1f);
        } else if (u < 0.56f) {
            trenchGlow = Mth.clamp(1.0f - (u - SILO_LIFTOFF_START) / 0.28f, 0f, 1f);
        }
        if (trenchGlow > 0.02f) {
            float g = trenchGlow * flicker;
            // Blazing ignition roar inside the physical launch shaft mouth (y = 11.5..12.8)
            strip(vc, m, pc, 0.3f, 2.25f * (0.65f + 0.35f * g), 12.2f, 10.6f, SOLAR_WHITE, (int) (230 * g), ORANGE_BRIGHT, (int) (145 * g));
            // Billowing amber-orange-cyan exhaust plumes roaring out of the 3 ground flame-trench deflectors
            for (int side = 0; side < 3; side++) {
                float rotDeg = side == 0 ? 0f : (side == 1 ? 180f : 90f);
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(rotDeg));
                    Matrix4f tm = pose.last().pose();
                    float len = 3.5f + 4.8f * g;
                    ribbonGrad(vc, tm, 4.2f, 2.2f, 0f, 4.2f + len, 1.4f, 0f, 0f, 1.45f * g, 0f,
                        SOLAR_WHITE, (int) (215 * g), ORANGE, 0);
                    ribbonGrad(vc, tm, 4.2f, 2.2f, 0f, 4.2f + len, 1.4f, 0f, 0f, 0f, 1.75f * g,
                        GOLD, (int) (185 * g), AMBER, 0);
                    flatBox(vc, tm, 7.8f, 2.4f, 0f, 0.65f * g, 1.25f * g, 1.85f * g, ORANGE_BRIGHT, (int) (165 * g));
                } finally {
                    pose.popPose();
                }
            }
        }

        // 3) Phase 2 (0.28..0.82): Incandescent Multi-Layer Thruster Plume & Mach Shock Diamond Rings
        if (u >= SILO_LIFTOFF_START && u < SILO_LIFTOFF_END) {
            float s = (u - SILO_LIFTOFF_START) / (SILO_LIFTOFF_END - SILO_LIFTOFF_START);
            float thrust = Mth.clamp(0.65f + s * 1.15f, 0.65f, 1.45f) * flicker;
            float fade = s > 0.85f ? Mth.clamp((1.0f - s) / 0.15f, 0f, 1f) : 1.0f;
            float coreLen = Math.min(rocketY - 1.0f, 14.0f + 9.0f * thrust);
            float outerLen = Math.min(rocketY - 0.5f, 24.0f + 15.0f * thrust);

            if (coreLen > 0.5f) {
                // Inner incandescent white-gold supersonic core cone
                strip(vc, m, pc, 1.08f, 0.25f, rocketY + 0.1f, rocketY - coreLen,
                    SOLAR_WHITE, (int) (248 * fade), GOLD, (int) (95 * fade));
                // Middle golden-orange rocket exhaust mantle
                strip(vc, m, pc, 1.48f, 2.65f, rocketY + 0.2f, rocketY - outerLen * 0.72f,
                    GOLD, (int) (185 * fade), ORANGE_BRIGHT, (int) (45 * fade));
                // Outer billowing amber-orange thermal exhaust envelope
                strip(vc, m, pc, 1.85f, 3.85f, rocketY + 0.3f, rocketY - outerLen,
                    ORANGE_BRIGHT, (int) (120 * fade), AMBER, 0);

                // 4 Crisp Mach Shock Diamond Rings pulsing down the thruster plume
                if (lod != DISTANT) {
                    for (int d = 0; d < 4; d++) {
                        float dy = 2.4f + d * 3.2f;
                        if (dy >= coreLen) break;
                        float rad = 1.25f - d * 0.18f;
                        int a = (int) ((235 - d * 42) * fade * flicker);
                        strip(vc, m, pc, 0.18f, rad, rocketY - dy, rocketY - dy, SOLAR_WHITE, a, CYAN, a / 3);
                        flatBox(vc, m, 0f, rocketY - dy, 0f, rad * 0.55f, 0.42f, rad * 0.55f, SOLAR_WHITE, a);
                    }
                }
            }
        }

        // 4) Phase 3 (0.82..1.00): Cool cyan subterranean reload shaft guidance curtains
        if (u >= SILO_LIFTOFF_END && lod != DISTANT) {
            float r = (u - SILO_LIFTOFF_END) / (1.0f - SILO_LIFTOFF_END);
            int a = (int) (135 * Mth.sin(r * Mth.PI));
            strip(vc, m, pc, 2.65f, 2.65f, 13.0f, 44.0f, CYAN, a, DEEP_BLUE, 0);
        }
    }
}
