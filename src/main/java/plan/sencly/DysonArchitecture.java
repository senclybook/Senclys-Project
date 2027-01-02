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
 * Shared orbital installation dimensions and motion, plus the launch silo gantry.
 * ReceiverFrame and RailEjectorFrame draw the other two structures in this same local frame.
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
    private static final float[] RECEIVER_TIER_R = { RECEIVER_DISH_INNER_R, 8.42f, 11.52f, 14.5f, 16.94f, RECEIVER_DISH_R };
    private static final float[] RECEIVER_TIER_Y = new float[RECEIVER_TIER_R.length];
    static {
        for (int i=0;i<RECEIVER_TIER_R.length;i++) RECEIVER_TIER_Y[i]=receiverDishY(RECEIVER_TIER_R[i]);
    }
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

    static int receiverRings() { return RECEIVER_TIER_R.length; }
    static float receiverHeight(int i) { return RECEIVER_TIER_Y[i]; }
    static float receiverRadius(int i) { return RECEIVER_TIER_R[i]; }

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

    /** Seven open induction yokes. The copper windings recede into the rail towards the exit. */
    static float stageWidth(int i) {
        return switch (i) {
            case 0 -> 5.16f;
            case 1 -> 4.88f;
            case 2 -> 4.37f;
            case 3 -> 4.21f;
            case 4 -> 3.98f;
            case 5 -> 3.86f;
            case 6 -> 3.65f;
            default -> throw new IllegalArgumentException("stage " + i);
        };
    }

    static final float EJECTOR_CLEARANCE = 1.28f;

    /** Recoil starts with the launch pulse, then the fork returns home before the next charge. */
    static float feederStroke(float time) {
        float u = (time % EJECTOR_CYCLE) / EJECTOR_CYCLE;
        if (u<=.56f || u>=.96f) return 0;
        float f = u<.62f ? (u-.56f)/.06f : (.96f-u)/.34f;
        return .82f*f*f*(3-2*f);
    }

    // =========================================================================
    // 3. VERTICAL LAUNCH SILO (56-BLOCK AEROSPACE CARRIER ROCKET GANTRY TOWER)
    // =========================================================================

    static void renderSilo(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float time, boolean active) {
        var sp = sprites();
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
