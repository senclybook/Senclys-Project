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
import static plan.sencly.DysonArchitecture.*;

/** Twin rails, feed mechanism, bearings and the working launch pulse. */
final class RailEjectorFrame {
    private RailEjectorFrame() {}

    static void render(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float time, boolean active) {
        var sp = sprites();
        VertexConsumer solid = solidBuffer(buffers);
        float tile = lod == NEAR ? 3.2f : 5.6f;
        int emit = active ? FULL_BRIGHT : WORLD_LIGHT;

        // 1) Heavy Breech Anchor Cradle & Flanking Recoil Housings straddling the physical x=-2..2, z=0..-10 base
        renderEjectorBreechAndSupports(pose, solid, sp, lod, emit, tile);

        // 2) 46.8-Block-Long 36-Degree Elevated Twin-Rail Accelerator Barrel + 7 open induction yokes
        pose.pushPose();
        try {
            pose.translate(0f, EJECTOR_BREECH_Y, EJECTOR_BREECH_Z);
            // Right-handed +X rotation maps local (0, 0, -s) -> (0, +s*sin(36), -s*cos(36))
            pose.mulPose(Axis.XP.rotationDegrees(EJECTOR_ELEV_DEG));

            renderEjectorBarrelSolid(pose, solid, sp, lod, emit, tile);
            firingProfile(pose,solid,sp,lod,emit,tile,active?time:0);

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
                texBox(v,pose,sx*4.43f,3.16f,-5.85f,.28f,1.54f,1.54f,sp.pivot,TINT_WHITE,WORLD_LIGHT,3.08f);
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
        int light = WORLD_LIGHT;
        texBox(v,pose,0,topY,zPos,3.47f,.84f,1.2f,sp.tread,TINT_WHITE,light,tile);
        texBox(v,pose,0,topY-.82f,zPos,3.16f,.24f,.98f,sp.enamel,TINT_WHITE,light,tile);
        for (int s=-1;s<=1;s+=2) {
            float x=s*footX;
            texBox(v,pose,x,-.12f,zPos,1.85f,.88f,2.54f,sp.tread,TINT_WHITE,light,tile);
            texRaked(v,pose,zPos, x,.62f,1.67f,2.36f, x*.94f,2.94f,1.45f,1.84f, sp.panel,TINT_WHITE,light,tile);
            texRaked(v,pose,zPos, x*.94f,2.94f,1.45f,1.84f, s*2.76f,topY,1.09f,1.16f, sp.cap,TINT_WHITE,light,tile);
            texRaked(v,pose,zPos, x*.94f,2.35f,1.62f,2.09f, x*.88f,4.21f,1.36f,1.85f, sp.enamel,TINT_WHITE,light,tile);
            // Telescopic recoil ram with a separate actuator shoe, cylinder and polished rod.
            float ramX=x*.72f, endX=s*2.71f;
            texBox(v,pose,ramX,-.09f,recoilFootZ,1.2f,.91f,1.6f,sp.tread,TINT_WHITE,light,tile);
            texBeam(v,pose,ramX,.6f,recoilFootZ, endX,topY-.32f,zPos,.48f,.48f,sp.cap,TINT_TITAN,light,tile);
            texBeam(v,pose,ramX,.59f,recoilFootZ, Mth.lerp(.58f,ramX,endX),Mth.lerp(.58f,.6f,topY-.32f),
                    Mth.lerp(.58f,recoilFootZ,zPos),.74f,.74f,sp.fin,TINT_WHITE,light,tile);
            if (lod==DISTANT) continue;
            float outer=s*(footX*.94f+1.12f);
            texRaked(v,pose,zPos, outer,3.04f,.5f,1.03f, s*3.86f,topY-.65f,.36f,.78f,
                    sp.fin,TINT_WHITE,light,tile);
            texRaked(v,pose,zPos, outer+s*.18f,3.7f,.39f,.31f, s*4.1f,topY-1,.34f,.22f,
                    sp.enamel,TINT_WHITE,light,tile);
            texBeam(v,pose,x*.93f,2.86f,zPos-1.65f, s*2.76f,topY,zPos-1.11f,.37f,.31f,sp.cryo,TINT_WHITE,light,tile);
            texBox(v,pose,s*3.55f,topY-.39f,zPos,.59f,1.17f,1.17f,sp.pivot,TINT_WHITE,light,2.34f);
            texBeam(v,pose,x*.84f,3.47f,zPos, -s*2.6f,topY-.6f,zPos,.26f,.26f,sp.rib,TINT_WHITE,light,tile);
        }
    }

    private static void renderEjectorBarrelSolid(PoseStack pose, VertexConsumer v, Sprites sp,
                                                 CoreDetail lod, int emit, float tile) {
        float half=EJECTOR_LENGTH*.5f;
        int light=WORLD_LIGHT;
        texBox(v,pose,0,-1.51f,-half+2.18f,2.46f,.51f,half-2.28f,sp.tread,TINT_WHITE,light,tile);
        texBox(v,pose,0,-.82f,-half+2.32f,1.16f,.24f,half-2.62f,sp.fin,TINT_WHITE,light,tile);
        for (int s=-1;s<=1;s+=2) {
            // The rails and busbars remain visible between the service covers.
            texBox(v,pose,s*2.22f,0,-half,.87f,1.34f,half,sp.tread,TINT_WHITE,light,tile);
            texBox(v,pose,s*1.58f,.6f,-half,.23f,1.02f,half-.34f,sp.rib,TINT_TITAN,light,tile);
            texBox(v,pose,s*(EJECTOR_CLEARANCE+.1f),.48f,-half,.1f,.36f,half-.53f,sp.guide,TINT_WHITE,emit,1.76f);
            texBox(v,pose,s*2.17f,1.36f,-half,.49f,.24f,half-.42f,sp.cap,TINT_WHITE,light,tile);
            texBox(v,pose,s*2.76f,-1.42f,-half+1.68f,.64f,.38f,half-2,sp.panel,TINT_WHITE,light,tile);

            // Rotate into the longitudinal frame. Local Y is distance travelled, Z is height above the bore.
            pose.pushPose();
            try {
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                texRaked(v,pose,.03f, s*3.26f,.4f,1.54f,2.3f, s*3.36f,14.88f,.73f,1.6f, sp.cap,TINT_WHITE,light,tile);
                texRaked(v,pose,1.86f, s*3.51f,1.36f,1.45f,.84f, s*3.28f,13.94f,.6f,.42f, sp.shield,TINT_WHITE,light,tile);
                texRaked(v,pose,2.42f, s*3.65f,2.4f,.67f,.46f, s*3.47f,10.68f,.34f,.18f, sp.enamel,TINT_WHITE,light,tile);
                // The final two guides separate into insulated prongs with a dark gap between them.
                texRaked(v,pose,0, s*3.06f,37.35f,.79f,1.58f, s*2.84f,46.77f,.54f,1.26f, sp.panel,TINT_WHITE,light,tile);
                texRaked(v,pose,.36f, s*2.82f,44.54f,.79f,1.54f, s*2.48f,48.68f,.57f,.8f, sp.tread,TINT_WHITE,light,tile);
                texRaked(v,pose,.46f, s*3.38f,44.6f,.46f,1.46f, s*2.99f,48.26f,.27f,.72f, sp.enamel,TINT_WHITE,light,tile);
                texRaked(v,pose,1.73f, s*3.18f,35.8f,.68f,.52f, s*2.6f,46.74f,.48f,.28f, sp.cap,TINT_WHITE,light,tile);
            } finally { pose.popPose(); }
        }
        for (int i=0;i<EJECTOR_COLLAR_COUNT;i++) {
            float z=-(i+1)*EJECTOR_COLLAR_SPACING, width=stageWidth(i);
            boolean drive=i<2, saddle=i==2 || i==4;
            float h=drive?2.12f:saddle?1.77f:1.45f;
            float len=drive?2.47f:saddle?1.96f:1.45f;
            texBox(v,pose,0,-1.93f,z,width-.42f,.34f,len-.12f,sp.tread,TINT_WHITE,light,tile);
            for (int s=-1;s<=1;s+=2) {
                float inner=drive?3.44f:2.67f;
                texBox(v,pose,s*(inner+width)*.5f,0,z,(width-inner)*.5f,h,len,
                        drive?sp.fin:sp.cryo,TINT_WHITE,light,tile);
                texBox(v,pose,s*(width-.66f),h-.02f,z,.82f,.38f,len+.14f,
                        saddle?sp.enamel:sp.cap,TINT_WHITE,light,tile);
                texBox(v,pose,s*(width-.68f),-h+.04f,z,.81f,.29f,len+.1f,
                        drive?sp.enamel:sp.cap,TINT_WHITE,light,tile);
                texBox(v,pose,s*(width+.06f),0,z,.14f,.94f,.44f,sp.fin,TINT_TITAN,light,1);
                if (emit==FULL_BRIGHT) texBox(v,pose,s*(width+.2f),0,z,.044f,.72f,.16f,sp.guide,TINT_WHITE,emit,1);
                if (lod!=DISTANT) {
                    for (int j=-1;j<=1;j+=2) {
                        texBox(v,pose,s*(width-.04f),0,z+j*(len-.18f),.19f,h-.21f,.21f,
                                drive||saddle?sp.panel:sp.enamel,TINT_WHITE,light,tile);
                    }
                    if (drive) texBox(v,pose,s*(width-.94f),2.15f,z,.69f,.59f,1.5f,sp.cryo,TINT_WHITE,light,tile);
                }
            }
        }
    }

    /**
     * Loading end, reaction spine and exit forks, looking broadside at the barrel.
     * In this frame +X follows the launch path, Z measures offset from its centre line.
     */
    private static void firingProfile(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod,
                                      int emit, float tile, float time) {
        int light=WORLD_LIGHT;
        float slide = feederStroke(time);
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(90));
            for (int s=-1;s<=1;s+=2) {
                // Armoured feed magazine and vented recoil slide. The tray moves only while firing.
                float z=s*3.39f;
                texRaked(v,pose,z, 6.46f,1.72f,7.36f,1.37f, 3.41f,4.97f,3.94f,1.25f,
                        sp.panel,TINT_WHITE,light,tile);
                texRaked(v,pose,z, 5.88f,2.6f,6.13f,1.46f, 3.75f,4.4f,3.72f,1.33f,
                        sp.tread,TINT_WHITE,light,tile);
                texRaked(v,pose,z, 4.76f-slide,4.33f,3.64f,1.16f, 2.72f-slide,5.72f,2.24f,.98f,
                        sp.cap,TINT_WHITE,light,tile);
                texRaked(v,pose,z, 2.86f-slide,5.62f,2.62f,1, 2.22f-slide,6.12f,2.06f,.87f,
                        sp.enamel,TINT_WHITE,light,tile);
                texRaked(v,pose,s*4.65f, 2.87f,1.26f,2.77f,.41f, 2.35f,4.35f,1.82f,.31f,
                        sp.cap,TINT_WHITE,light,tile);
                texBox(v,pose,2.62f,2.86f,s*5.02f,1.28f,1.28f,.28f,sp.pivot,TINT_WHITE,light,2.56f);
                if (lod!=DISTANT) {
                    texBox(v,pose,7.49f,3.44f,s*4.69f,2.21f,.38f,.15f,sp.cryo,TINT_WHITE,light,tile);
                    for (int j=0;j<3;j++) {
                        float x=4.39f+j*1.26f;
                        texRaked(v,pose,z, x,4.53f,.4f,1.31f, x-1.21f,5.76f-j*.24f,.32f,1.14f,
                                sp.fin,TINT_WHITE,light,tile);
                    }
                }
                // Dark triangular under-truss and bright, stepped service cheeks.
                texRaked(v,pose,s*2.36f, 20.08f,-3.78f,5.74f,.62f, 21.15f,-1.92f,13.5f,.78f,
                        sp.fin,TINT_WHITE,light,tile);
                texRaked(v,pose,s*2.96f, 20.08f,-3.83f,5.86f,.25f, 22.58f,-2.38f,10.35f,.27f,
                        sp.panel,TINT_WHITE,light,tile);
                texRaked(v,pose,s*3.2f, 19.57f,-3.61f,5.36f,.13f, 21.77f,-2.86f,8.5f,.15f,
                        sp.enamel,TINT_WHITE,light,tile);
                // Twin collimator blades. Their leading edges sit above and below the open launch channel.
                texRaked(v,pose,s*2.91f, 40.52f,1.38f,6.8f,.95f, 43.65f,3.22f,4.21f,.78f,
                        sp.cap,TINT_WHITE,light,tile);
                texRaked(v,pose,s*2.91f, 43.18f,3.17f,3.93f,.64f, 45.26f,3.98f,2.24f,.51f,
                        sp.enamel,TINT_WHITE,light,tile);
                texRaked(v,pose,s*2.82f, 42.77f,-3.17f,3.28f,.43f, 40.45f,-.99f,6.48f,.93f,
                        sp.tread,TINT_WHITE,light,tile);
                texRaked(v,pose,s*3.14f, 42.92f,-3.09f,3.19f,.48f, 41.09f,-1.71f,5.15f,.61f,
                        sp.cap,TINT_WHITE,light,tile);
                if (lod!=DISTANT) {
                    texRaked(v,pose,s*3.62f, 41.56f,1.87f,4.36f,.33f, 43.14f,2.72f,3.37f,.27f,
                            sp.cryo,TINT_WHITE,light,tile);
                    texRaked(v,pose,s*3.85f, 41.61f,2.12f,3.93f,.12f, 42.14f,2.37f,3.59f,.12f,
                            sp.guide,TINT_WHITE,emit,tile);
                    texRaked(v,pose,s*3.56f, 43.97f,-2.37f,1.66f,.23f, 42.97f,-1.25f,2.28f,.23f,
                            sp.enamel,TINT_WHITE,light,tile);
                }
            }
        } finally { pose.popPose(); }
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
            int col = hit > .71f ? ICE_WHITE : CYAN;
            int a = (int) (25 + 140 * hit);
            float width = stageWidth(i);
            for (int sx = -1; sx <= 1; sx += 2) {
                flatBox(vc,m,sx*(width+.26f),0,cz,.038f,.7f,.15f,col,a);
                flatBox(vc,m,sx*(EJECTOR_CLEARANCE-.06f),.48f,cz,.065f,.21f,1.4f,CYAN,(int)(a*hit));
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
}
