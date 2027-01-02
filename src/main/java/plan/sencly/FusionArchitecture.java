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
 * Monumental White-Orange Aerospace Tokamak Fusion Station superstructure (42 blocks tall × 43 blocks wide).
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

    // Local radial profile of each D magnet. The equatorial clearance includes the luminous jacket.
    private static final float[] COIL_R = { 4.3f, 8.6f, 14.2f, 17.6f, FUSION_OUTER_R, 17.2f, 13.4f, 8.4f, 4.2f };
    private static final float[] COIL_Y = { 5.4f, 5, 6.2f, 10.4f, FUSION_TORUS_Y, 21.2f, 26.8f, FUSION_COIL_TOP_Y, 27.5f };
    static final float PLASMA_BORE = 1.62f;
    static final float PORT_FLOOR = 11.35f, PORT_CEILING = 22.2f;
    static final float PROBE_X = 19.94f;
    private static final float KNEE_R=17.52f, KNEE_Y=21.32f, KNEE_HALF=1.94f;
    private static final float CREST_R=13.6f, CREST_Y=27.46f, CREST_HALF=1.92f;

    static float shoulderFace(float y) {
        float u=(y-KNEE_Y)/(CREST_Y-KNEE_Y);
        return (1-u)*(KNEE_R+KNEE_HALF) + u*(CREST_R+CREST_HALF);
    }

    static void render(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float time, boolean active) {
        var sp = sprites();
        VertexConsumer v = solidBuffer(buffers);
        float tile = lod == NEAR ? 3.55f : 6f;
        int emit = active ? FULL_BRIGHT : WORLD_LIGHT;
        pose.pushPose();
        try {
            pose.translate(0,0,-5);
            solenoid(pose,v,sp,lod,emit,tile,time);
            vacuumVessel(pose,v,sp,lod,emit,tile);
            for (int i=0;i<FUSION_COIL_COUNT;i++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-i*45));
                    magnet(pose,v,sp,lod,emit,tile);
                    if ((i&1)!=0) cryostat(pose,v,sp,lod,tile);
                } finally { pose.popPose(); }
            }
            if (active) renderPlasmaAndDiagnostics(pose,buffers.getBuffer(LIGHT),lod,time);
        } finally { pose.popPose(); }
    }

    /** Broad ventilated cap, with a recessed rotor driven only by a working station. */
    private static void solenoid(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                  int emit, float tile, float time) {
        int light = WORLD_LIGHT;
        Circle c = lod==NEAR ? C32 : C16;
        texBox(v,pose,0,21.3f,0,3.06f,15.37f,3.06f,sp.fin,TINT_WHITE,light,tile);
        texRing(v,pose,c,3.31f,16,.76f,9.8f,sp.winding,TINT_WHITE,light,tile);
        texSector(v,pose,c,0,c.count,2.8f,30.2f,7.58f,28.36f,1.7f,sp.panel,sp.tread,sp.cryo,light);
        texRing(v,pose,c,3.68f,33.08f,.86f,3.3f,sp.cryo,TINT_WHITE,light,tile);
        for (int i=0;i<4;i++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(90*i));
                texBox(v,pose,3.88f,16.4f,0,.52f,8.94f,1.12f,sp.panel,TINT_WHITE,light,tile);
                texBox(v,pose,4.39f,16.4f,0,.14f,8.74f,.24f,sp.guide,TINT_WHITE,emit,tile);
                texRaked(v,pose,0, 6.5f,27.5f,1.65f,2.22f, 5.21f,32,.94f,1.56f, sp.cap,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 5.21f,32,.94f,1.56f, 6.8f,37.36f,1.52f,2.1f, sp.shield,TINT_WHITE,light,tile);
                if (lod!=DISTANT) {
                    texRaked(v,pose,0, 5,31.65f,.42f,1.74f, 6.43f,36.8f,.56f,2.34f, sp.enamel,TINT_WHITE,light,tile);
                    texBox(v,pose,5.22f,32,0,1.13f,.86f,.86f,sp.pivot,TINT_WHITE,light,1.72f);
                }
            } finally { pose.popPose(); }
        }
        texSector(v,pose,c,0,c.count,2.8f,36.22f,8.8f,37.96f,1.14f,sp.cap,sp.panel,sp.tread,light);
        texRing(v,pose,c,7.74f,38.64f,1.16f,.87f,sp.cryo,TINT_WHITE,light,tile);
        texRing(v,pose,c,8.76f,37.92f,.31f,.24f,sp.cap,TINT_WHITE,light,tile);
        texRing(v,pose,c,8.81f,39.37f,.23f,.17f,sp.enamel,TINT_WHITE,light,tile);
        texRing(v,pose,c,6.58f,39.36f,1.11f,.38f,sp.tread,TINT_WHITE,light,tile);
        for (int i=0;i<c.count;i+=c.count/8) {
            texSector(v,pose,c,i,i+c.count/8-1,5.75f,40.31f,8.63f,39.78f,1.38f,sp.panel,sp.tread,sp.enamel,light);
        }
        texFrustumY(v,pose,0,38.76f,0,2.31f,2.31f,1.12f,1.12f,FUSION_CROWN_Y-38.76f,sp.cap,TINT_WHITE,light,tile);
        if (lod == DISTANT) return;
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(time*3));
            for (int i=0;i<8;i++) {
                pose.mulPose(Axis.YP.rotationDegrees(45));
                texBeam(v,pose,1.14f,40.22f,0,4.85f,40.22f,1.4f,.51f,.22f,sp.fin,TINT_WHITE,light,tile);
            }
            texRing(v,pose,c,5.14f,40.22f,.38f,.35f,sp.tread,TINT_WHITE,light,tile);
        } finally { pose.popPose(); }
    }

    /** Eight ceramic cassettes seat between the magnets, leaving an open viewing slot over the plasma. */
    private static void vacuumVessel(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod, int emit, float tile) {
        int light=WORLD_LIGHT;
        Circle c=lod==DISTANT ? C24 : C48;
        int stride=c.count/FUSION_COIL_COUNT;
        texSector(v,pose,c,0,c.count,5.26f,6.74f,14.18f,7.28f,2.08f,sp.tread,sp.panel,sp.tread,light);
        texRing(v,pose,c,15.68f,10.14f,1.75f,1.1f,sp.tread,TINT_WHITE,light,tile);
        texRing(v,pose,c,13.72f,23.22f,1.2f,.91f,sp.cryo,TINT_WHITE,light,tile);
        // Larger near facets use separate outer lips, inner lining and a recessed service flange.
        texSector(v,pose,c,0,c.count,14,7.32f,18,PORT_FLOOR,2.14f,sp.panel,sp.cap,sp.cap,light);
        texSector(v,pose,c,0,c.count,12.64f,26.92f,15.16f,PORT_CEILING+2.2f,2.2f,sp.cap,sp.tread,sp.panel,light);
        texSector(v,pose,c,0,c.count,6.38f,28.4f,12.64f,26.92f,2.2f,sp.panel,sp.fin,sp.tread,light);
        for (int i=0;i<c.count;i+=stride) {
            int a=i+1,b=i+stride-1;
            if (lod!=DISTANT) {
                texSector(v,pose,c,a,b,12.28f,27.4f,15.38f,24.6f,.81f,sp.panel,sp.tread,sp.fin,light);
                texSector(v,pose,c,a,b,15.04f,24.82f,16.06f,24.07f,1.46f,sp.cap,sp.tread,sp.cryo,light);
                texSector(v,pose,c,a,b,17.66f,11.51f,18.75f,11.68f,1.32f,sp.cap,sp.tread,sp.fin,light);
                if (lod==NEAR) {
                    texSector(v,pose,c,a+1,b-1,17.7f,10.82f,18.88f,10.89f,.37f,sp.enamel,sp.enamel,sp.enamel,light);
                    texSector(v,pose,c,a+1,b-1,14.91f,22.91f,16.17f,22.83f,.27f,sp.guide,sp.guide,sp.guide,emit);
                }
            }
        }
    }

    private static void magnet(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod, int emit, float tile) {
        int light=WORLD_LIGHT;
        for (int i=1;i<COIL_R.length;i++) {
            int j=i-1;
            texBeam(v,pose,COIL_R[j],COIL_Y[j],0, COIL_R[i],COIL_Y[i],0,
                    2.11f,1.37f,sp.tread,TINT_WHITE,light,tile);
            if (lod!=DISTANT) {
                texBeam(v,pose,COIL_R[j],COIL_Y[j],0, COIL_R[i],COIL_Y[i],0,
                        2.18f,.65f,sp.winding,TINT_WHITE,light,tile);
            }
        }
        texRaked(v,pose,0, 14.32f,5,1.85f,2.64f, 17.92f,10.4f,1.76f,2.6f, sp.panel,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 17.92f,10.4f,1.76f,2.6f, 18.69f,14.27f,1.02f,1.64f, sp.cap,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 18.69f,16.73f,1.02f,1.64f, KNEE_R,KNEE_Y,KNEE_HALF,2.72f, sp.cap,TINT_WHITE,light,tile);
        texRaked(v,pose,0, KNEE_R,KNEE_Y,KNEE_HALF,2.72f, CREST_R,CREST_Y,CREST_HALF,2.32f, sp.panel,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 12.04f,26.36f,3.5f,2.4f, 8.34f,29.6f,2.44f,1.78f, sp.panel,TINT_WHITE,light,tile);
        texBox(v,pose,18.27f,FUSION_TORUS_Y,0,1.48f,1.96f,1.81f,sp.fin,TINT_WHITE,light,tile);
        texBox(v,pose,PROBE_X-.25f,FUSION_TORUS_Y,0,.29f,1.37f,.82f,sp.guide,TINT_WHITE,emit,1.64f);
        if (lod == DISTANT) return;
        for (int s=-1;s<=1;s+=2) {
            texBox(v,pose,18.24f,FUSION_TORUS_Y,s*2.19f,1.04f,1.04f,.22f,sp.pivot,TINT_WHITE,light,2.08f);
            texRaked(v,pose,s*2.48f, 17.96f,20.88f,.85f,.33f, 14.1f,26.78f,.62f,.28f, sp.enamel,TINT_WHITE,light,tile);
        }
        texBox(v,pose,12.44f,27.46f,0,1.64f,.64f,1.31f,sp.cryo,TINT_WHITE,light,tile);
        texRaked(v,pose,0, shoulderFace(22.08f),22.08f,.23f,1.12f, shoulderFace(26.44f),26.44f,.23f,.84f,
                sp.fin,TINT_WHITE,light,tile);
        texRaked(v,pose,0, shoulderFace(22.36f)+.22f,22.36f,.08f,.37f, shoulderFace(26.22f)+.22f,26.22f,.08f,.31f,
                sp.guide,TINT_WHITE,emit,tile);
    }

    private static void cryostat(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod, float tile) {
        int light=WORLD_LIGHT;
        texBox(v,pose,17.45f,-.18f,0,3.94f,.82f,3.87f,sp.tread,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 17.45f,.62f,3.42f,3.67f, 15.45f,7.02f,2.56f,2.94f, sp.cap,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 20.58f,.54f,.58f,2.22f, 17.96f,7.44f,.64f,1.76f, sp.cryo,TINT_WHITE,light,tile);
        // Independent compressor packs give the four grounded magnets a deeper silhouette.
        texRaked(v,pose,0, 20.04f,1.56f,1.08f,2.31f, 20.53f,8.33f,1.2f,2.18f, sp.panel,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 20.53f,8.33f,1.2f,2.18f, 18.68f,11.24f,1.38f,1.63f, sp.cap,TINT_WHITE,light,tile);
        texBox(v,pose,21.41f,5.23f,0,.46f,2.51f,1.68f,sp.cryo,TINT_WHITE,light,tile);
        for (int s=-1;s<=1;s+=2) {
            texRaked(v,pose,s*2.86f, 19.54f,.56f,.94f,.87f, 17.39f,6.08f,.86f,.62f, sp.enamel,TINT_WHITE,light,tile);
            texRaked(v,pose,s*3.05f, 17.39f,5.82f,1.12f,.81f, 17.97f,11.18f,1.34f,.84f, sp.fin,TINT_WHITE,light,tile);
            if (lod!=DISTANT) {
                texBeam(v,pose,20.38f,7.86f,s*1.32f,18.16f,11.45f,s*2.91f,.38f,.38f,sp.enamel,TINT_WHITE,light,tile);
                texRaked(v,pose,s*2.91f, 17.88f,10.7f,.61f,.66f, 17.5f,21.44f,.5f,.51f, sp.cryo,TINT_WHITE,light,tile);
                texBox(v,pose,FUSION_PYLON_R,21.44f,s*2.87f,.88f,.56f,.81f,sp.cap,TINT_WHITE,light,tile);
            }
        }
    }

    private static void renderPlasmaAndDiagnostics(PoseStack pose, VertexConsumer vc, CoreDetail lod, float time) {
        float pulse = 0.86f + 0.14f * Mth.sin(time * (Mth.TWO_PI / 60f));
        Circle pc = lod == NEAR ? C48 : (lod == MEDIUM ? C24 : C12);
        int sides = lod == NEAR ? 8 : (lod == MEDIUM ? 6 : 4);

        // 1) Elevated 26-Block-Diameter Superheated Double-Layer Helical Plasma Torus (y = 15.5, r = 11.5)
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees((time * 1.0f) % 360f));
            Matrix4f pm = pose.last().pose();
            // Incandescent ice-white core filament (rTube = 0.34)
            plasmaTube(vc, pm, pc, FUSION_TORUS_R, 0.34f, FUSION_TORUS_Y, sides, 0x40E5EC, (int) (104 * pulse));
            // Luminous cyan plasma mantle (rTube = 0.86)
            plasmaTube(vc, pm, pc, FUSION_TORUS_R, 0.86f, FUSION_TORUS_Y, sides, 0x0088CA, (int) (53 * pulse));
            if (lod != DISTANT) {
                // Outer deep-blue magnetic plasma sheath (rTube = 1.48 => 26-block outer diameter!)
                plasmaTube(vc, pm, pc, FUSION_TORUS_R, 1.48f, FUSION_TORUS_Y, sides, DEEP_BLUE, (int) (34 * pulse));
                // 2 Counter-spiraling helical plasma ribbons threading smoothly through all 8 giant D-coil arches
                int steps = lod == NEAR ? 128 : 64;
                float hPhase = time * (Mth.TWO_PI / 90f);
                helicalRibbon(vc, pm, FUSION_TORUS_R, PLASMA_BORE,  8, steps,  hPhase,          FUSION_TORUS_Y, 0.15f, ICE_WHITE, (int) (121 * pulse));
                helicalRibbon(vc, pm, FUSION_TORUS_R, PLASMA_BORE, -8, steps, -hPhase + Mth.PI, FUSION_TORUS_Y, 0.15f, CYAN,      (int) (109 * pulse));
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
            plasmaTube(vc, cm, hc, 4.95f, 0.16f, 40.80f, 4, ICE_WHITE, (int) (109 * pulse));
            plasmaTube(vc, cm, hc, 4.95f, 0.38f, 40.80f, 4, CYAN, (int) (54 * pulse));
            strip(vc, cm, hc, 3.6f, 5.2f, 41.25f, 41.95f, CYAN, (int) (43 * pulse), DEEP_BLUE, 0);
        } finally {
            pose.popPose();
        }

        if (lod != DISTANT) {
            // The service lips frame the viewing port even when seen from the outside at night.
            var world = pose.last().pose();
            strip(vc,world,pc,15.26f,15.26f,PORT_CEILING-.2f,PORT_CEILING+.63f, CYAN,(int)(52*pulse),DEEP_BLUE,0);
            strip(vc,world,pc,17.62f,17.62f,PORT_FLOOR+.04f,PORT_FLOOR+.28f, CYAN,(int)(68*pulse),DEEP_BLUE,0);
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
                int stripRgb = hit > .7f ? ICE : CYAN;
                int alpha = (int) (41 + 114 * hit);

                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-k * 45f));
                    Matrix4f dm = pose.last().pose();
                    // Outer equatorial diagnostic status bar cleanly proud of the r=18.2 yoke
                    flatBox(vc, dm, PROBE_X + .058f, FUSION_TORUS_Y, 0f, 0.044f, 0.85f, 0.48f, stripRgb, alpha);
                    ribbon(vc,dm,shoulderFace(22.4f)+.33f,22.4f,0,shoulderFace(26.14f)+.33f,26.14f,0,0,0,.26f,stripRgb,alpha,alpha/2);
                    // Inward magnetic field emitter slit projecting glow onto the elevated plasma torus
                    flatBox(vc, dm, 16.76f, FUSION_TORUS_Y, 0f, 0.08f, 1.05f, 0.34f, hit > 0.38f ? ICE_WHITE : CYAN, (int) (64 + 85 * hit));
                    // Upper D-coil crest diagnostic beacon bar at (r=12.44, y=28.14)
                    flatBox(vc, dm, 12.44f, 28.14f, 0f, 0.78f, 0.12f, 0.54f, stripRgb, alpha);
                } finally {
                    pose.popPose();
                }
            }

            // Rising energy pulses along the 4 central solenoid spine channels (y = 8 .. 25)
            float liftPhase = (time % 45f) / 45f;
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(arm * 90f));
                    Matrix4f sm = pose.last().pose();
                    for (int p = 0; p < 3; p++) {
                        float u = (liftPhase + p / 3.0f) % 1.0f;
                        float py = 8.82f + u * 15.46f;
                        int a = (int) (220 * Mth.sin(u * Mth.PI));
                        flatBox(vc, sm, 4.54f, py, 0f, 0.04f, 0.88f, 0.18f, ICE_WHITE, a);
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
                    for (int s=-1;s<=1;s+=2) flatBox(vc, pm, FUSION_PYLON_R, FUSION_PYLON_TOP_Y + 0.05f, s*2.97f, 0.32f, 0.12f, 0.32f,
                        p % 2 == 0 ? CYAN : ORANGE_BRIGHT, (int) (235 * strobe));
                } finally {
                    pose.popPose();
                }
            }
        }
    }
}
