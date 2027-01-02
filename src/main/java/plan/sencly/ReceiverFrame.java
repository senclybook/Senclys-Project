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

/** Segmented parabolic mirror, its tripod and the working optical path. */
final class ReceiverFrame {
    private ReceiverFrame() {}

    private static final float[] RECEIVER_PYLON_ANGLES = { 270, 30, 150 };

    static void render(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float time, boolean active) {
        var sp = sprites();
        VertexConsumer solid = solidBuffer(buffers);
        float tile = lod == NEAR ? 2.4f : (lod == MEDIUM ? 3.4f : 5.0f);
        int emit = active ? FULL_BRIGHT : WORLD_LIGHT;

        pose.pushPose();
        try {
            // Origin (0, 0, 0) becomes the ground-deck center of the physical ray_receiver base
            pose.translate(0f, 0f, RECEIVER_CENTER_Z);

            renderReceiverDishAndPiers(pose, solid, sp, lod, emit, tile);
            renderReceiverTripodAndFocalHub(pose, solid, sp, lod, emit, tile, active ? time : 0);

            if (!active) return;
            VertexConsumer glow = buffers.getBuffer(LIGHT);
            renderReceiverActiveBeam(pose, glow, lod, time);
        } finally {
            pose.popPose();
        }
    }

    /** Rows of mirrors meet exactly along their radial seams, including the underside of the bowl. */
    private static void renderReceiverDishAndPiers(PoseStack pose, VertexConsumer v, Sprites sp,
                                                    CoreDetail lod, int emit, float tile) {
        int light = WORLD_LIGHT;
        Circle c = lod == DISTANT ? C24 : C48;
        texRing(v,pose,c,5.17f,5.71f,.78f,.69f,sp.tread,TINT_WHITE,light,tile);
        texSector(v,pose,c,0,c.count,2.04f,5.84f,5.39f,6.4f,.76f,sp.prism,sp.tread,sp.panel,light);
        texRing(v,pose,c,2.1f,6.38f,.36f,.56f,sp.guide,TINT_WHITE,emit,tile);

        for (int i=1;i<receiverRings();i++) {
            texSector(v,pose,c,0,c.count,receiverRadius(i-1),receiverHeight(i-1),
                    receiverRadius(i),receiverHeight(i),.88f,sp.prism,sp.cap,sp.tread,light);
        }
        texRing(v,pose,c,14.37f,12.19f,.83f,.68f,sp.cryo,TINT_WHITE,light,tile);
        texRing(v,pose,c,18.96f,18.91f,.71f,.6f,sp.tread,TINT_WHITE,light,tile);

        int span = c.count / RECEIVER_PETAL_COUNT;
        for (int i=0;i<RECEIVER_PETAL_COUNT;i++) {
            int a=i*span,b=a+span;
            // Alternating cropped lips turn the continuous parabola into twelve readable leaves.
            boolean shoulder = i%2==0;
            texSector(v,pose,c,a,b,18.85f,19.55f,20.14f,shoulder?20.92f:20.16f,1.35f,
                    sp.cap,sp.tread,shoulder?sp.enamel:sp.panel,light);
            if (lod!=DISTANT) {
                texSector(v,pose,c,a+1,b-1,19.84f,shoulder?20.64f:20.06f,shoulder?21.58f:20.61f,shoulder?22.32f:20.54f,
                        1.02f,sp.shield,sp.cap,sp.cap,light);
            }
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(-30*i));
                if (lod!=DISTANT) {
                    for (int j=1;j<receiverRings();j++) {
                        float r0=receiverRadius(j-1), r1=receiverRadius(j);
                        float y0=receiverHeight(j-1), y1=receiverHeight(j);
                        texBeam(v,pose,r0,y0-.02f,0,r1,y1-.02f,0,.15f,.13f,sp.tread,TINT_WHITE,light,tile);
                        // An extruded rib under every join. All joints overlap the structural races.
                        texRaked(v,pose,0, r0+.55f,y0-1.14f,.48f,.38f, r1+.55f,y1-1.14f,.48f,.38f,
                                j==4?sp.enamel:sp.panel,TINT_WHITE,light,tile);
                    }
                    texBox(v,pose,19.68f,19.5f,0,.71f,.78f,.48f,sp.fin,TINT_WHITE,light,tile);
                }
                if (lod==NEAR) {
                    texBox(v,pose,19.69f,20.32f,0,.47f,.12f,.24f,sp.guide,TINT_WHITE,emit,.94f);
                }
            } finally { pose.popPose(); }
        }

        for (int i=0;i<RECEIVER_PIER_COUNT;i++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(45+90*i));
                texBox(v,pose,15.14f,-.17f,0,2.95f,.83f,2.42f,sp.tread,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 15.14f,.6f,2.68f,2.19f, 12.88f,8.83f,1.34f,1.38f,
                        sp.cap,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 12.88f,8.83f,1.34f,1.38f, 14.44f,12.63f,1.08f,1.55f,
                        sp.shield,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 16.62f,.64f,1.1f,2.29f, 14.21f,7.47f,.63f,1.68f,
                        sp.enamel,TINT_WHITE,light,tile);
                texBeam(v,pose,15.34f,6.06f,0,19.68f,19.07f,0,.54f,.54f,sp.tread,TINT_WHITE,light,tile);
                if (lod!=DISTANT) {
                    texBeam(v,pose,15.32f,5.75f,0,17.54f,12.6f,0,.75f,.78f,sp.panel,TINT_WHITE,light,tile);
                    texBeam(v,pose,17.52f,12.52f,0,19.62f,18.81f,0,.36f,.63f,sp.rib,TINT_TITAN,light,tile);
                    for (int s=-1;s<=1;s+=2) {
                        texBox(v,pose,14.16f,5.51f,1.72f*s,.95f,.95f,.27f,sp.pivot,TINT_WHITE,light,1.9f);
                        texBeam(v,pose,14.22f,5.53f,s*1.6f, 9.06f,7.39f,s*1.34f,.38f,.38f,sp.fin,TINT_WHITE,light,tile);
                    }
                }
            } finally { pose.popPose(); }
        }
    }

    /** Tripod legs pivot outboard of the mirrors, then sweep inwards to the optical head. */
    private static void renderReceiverTripodAndFocalHub(PoseStack pose, VertexConsumer v, Sprites sp,
                                                        CoreDetail lod, int emit, float tile, float time) {
        int light=WORLD_LIGHT;
        for (int p=0;p<RECEIVER_PYLON_COUNT;p++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(-RECEIVER_PYLON_ANGLES[p]));
                texRaked(v,pose,0, 14.92f,11.53f,1.16f,1.36f, 19.77f,18.96f,1.52f,2.09f, sp.panel,TINT_WHITE,light,tile);
                texBox(v,pose,19.56f,20.28f,0,1.77f,1.79f,2.12f,sp.tread,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 20.91f,18.14f,.65f,2.14f, 21.05f,21.94f,.68f,1.85f, sp.cap,TINT_WHITE,light,tile);
                texBox(v,pose,21.68f,20.01f,0,.24f,1.08f,1.28f,sp.cryo,TINT_WHITE,light,2.56f);
                // The cantilever has a ceramic box spar, an underslung tendon and a swept orange fairing.
                texRaked(v,pose,0, 19.62f,20.95f,1.76f,1.77f, 18.28f,26.36f,1.46f,1.25f, sp.shield,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 18.28f,26.36f,1.46f,1.25f, 12.19f,34.82f,1.48f,.98f, sp.cap,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 12.19f,34.82f,1.48f,.98f, 5.46f,38.96f,1.94f,1.12f, sp.panel,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 20.27f,21.25f,.76f,1.91f, 17.16f,29.1f,.64f,1.2f, sp.enamel,TINT_WHITE,light,tile);
                texBeam(v,pose,18.14f,21.14f,0,10.11f,32.84f,0,.32f,.3f,sp.tread,TINT_WHITE,light,tile);
                texBeam(v,pose,10.11f,32.84f,0,4.12f,36.82f,0,.36f,.33f,sp.tread,TINT_WHITE,light,tile);
                if (lod!=DISTANT) {
                    texBeam(v,pose,10.11f,32.84f,0,12.14f,34.7f,0,.4f,.52f,sp.enamel,TINT_WHITE,light,tile);
                    texBox(v,pose,10.11f,32.84f,0,.58f,.58f,.58f,sp.pivot,TINT_WHITE,light,1.16f);
                    for (int s=-1;s<=1;s+=2) {
                        texBox(v,pose,19.56f,20.28f,s*2.09f,1.38f,1.38f,.19f,sp.pivot,TINT_WHITE,light,2.76f);
                        texBeam(v,pose,17.84f,24.65f,s*.86f,11.53f,34,s*.78f,.24f,.22f,sp.fin,TINT_WHITE,light,tile);
                    }
                }
                // A compact fork supports the outer optical bench clear of the incoming beam.
                texRaked(v,pose,0, 5.25f,37.85f,1.46f,1.73f, 4.62f,40.55f,1.18f,1.16f, sp.panel,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 4.62f,40.55f,1.18f,1.16f, 5.82f,43.36f,.67f,.86f, sp.enamel,TINT_WHITE,light,tile);
                if (lod!=DISTANT) {
                    texRaked(v,pose,0, 4.21f,40.16f,.52f,1.34f, 5.03f,42.94f,.43f,1.16f,
                            sp.cryo,TINT_WHITE,light,tile);
                }
            } finally { pose.popPose(); }
        }
        Circle c=lod==NEAR ? C24 : C12;
        texSector(v,pose,c,0,c.count,1.72f,35.36f,5.16f,37.65f,1.1f,sp.tread,sp.cryo,sp.cap,light);
        texRing(v,pose,c,4.69f,38.21f,.94f,.71f,sp.cap,TINT_WHITE,light,tile);
        texRing(v,pose,c,3.63f,39.33f,.76f,.63f,sp.cryo,TINT_WHITE,light,tile);
        texRing(v,pose,c,3.4f,40.27f,.49f,.32f,sp.enamel,TINT_WHITE,light,tile);
        texRing(v,pose,c,1.84f,34.68f,.34f,.54f,sp.guide,TINT_WHITE,emit,tile);
        texRing(v,pose,c,5.58f,43.29f,.91f,.47f,sp.tread,TINT_WHITE,light,tile);
        texSector(v,pose,c,0,c.count,2.53f,42.64f,4.98f,43.83f,.62f,sp.prism,sp.fin,sp.cap,light);
        texRing(v,pose,c,2.51f,42.88f,.25f,.58f,sp.guide,TINT_WHITE,emit,tile);
        int third=c.count/3;
        for (int j=0;j<c.count;j+=third) {
            texSector(v,pose,c,j+1,j+third-1,4.6f,44.44f,6.84f,43.93f,1.06f,sp.panel,sp.fin,sp.cap,light);
            texSector(v,pose,c,j+1,j+third-1,4.08f,RECEIVER_TOP_Y,4.86f,44.31f,1.06f,
                    sp.cap,sp.prism,sp.tread,light);
        }
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(-time*1.5f));
            for (int i=0;i<c.count;i+=c.count/6) {
                texSector(v,pose,c,i,i+c.count/6-1,1.56f,38.42f,3.85f,39.68f,.61f,sp.prism,sp.tread,sp.panel,light);
            }
        } finally { pose.popPose(); }
    }

    private static void renderReceiverActiveBeam(PoseStack pose, VertexConsumer vc, CoreDetail lod, float time) {
        Circle bc = lod == NEAR ? C24 : (lod == MEDIUM ? C16 : C12);
        float pulse = 0.86f + 0.14f * Mth.sin(time * (Mth.TWO_PI / 48f));
        Matrix4f m = pose.last().pose();

        // 1) Towering Continuous Golden-Cyan Dyson Swarm Energy Reception Beam (y = 180 -> y = 38)
        strip(vc, m, bc, 0.56f, 0.44f, RECEIVER_FOCAL_Y, RECEIVER_BEAM_TOP_Y, SOLAR_WHITE, (int) (145 * pulse), GOLD, 94);
        strip(vc, m, bc, 1.18f, 0.96f, RECEIVER_FOCAL_Y, RECEIVER_BEAM_TOP_Y, GOLD, (int) (65 * pulse), AMBER, 40);
        strip(vc, m, bc, 1.92f, 1.62f, RECEIVER_FOCAL_Y, RECEIVER_BEAM_TOP_Y, CYAN, (int) (41 * pulse), DEEP_BLUE, 19);

        // 6 Pulsing Downward Energy Compression Rings streaming smoothly from y = 175 into the y = 38 focal chamber
        float flow = ((time % 120f) + 120f) % 120f / 120f;
        int ringCount = lod == DISTANT ? 3 : 6;
        for (int i = 0; i < ringCount; i++) {
            float u = (flow + i / (float) ringCount) % 1.0f;
            float ry = RECEIVER_BEAM_TOP_Y - 5.0f - u * (RECEIVER_BEAM_TOP_Y - 5.0f - RECEIVER_FOCAL_Y);
            float rad = 2.65f - u * 0.55f;
            int a = (int) (123 * Mth.sin(u * Mth.PI));
            strip(vc, m, bc, rad - 0.52f, rad + 0.52f, ry, ry, SOLAR_WHITE, a, CYAN, a / 3);
            strip(vc, m, bc, rad, rad, ry - 0.42f, ry + 0.42f, GOLD, a, CYAN, 0);
        }

        // Lens caustic stays in the bore rather than crossing the steel casing.
        strip(vc,m,bc,.83f,1.52f,34.4f,RECEIVER_FOCAL_Y,GOLD,(int)(72*pulse),CYAN,(int)(98*pulse));
        strip(vc,m,bc,1.32f,1.84f,RECEIVER_FOCAL_Y,39.2f,ICE_WHITE,(int)(104*pulse),CYAN,0);

        // 3) 12 Luminous Collector Rays refracting from the parabolic dish petals into the y = 38 focal hub
        if (lod != DISTANT) {
            int rayStep = lod == NEAR ? 1 : 2;
            for (int k = 0; k < RECEIVER_PETAL_COUNT; k += rayStep) {
                float ang = (k+.5f) * (Mth.TWO_PI / RECEIVER_PETAL_COUNT);
                float ca = Mth.cos(ang), sa = Mth.sin(ang);
                float px = ca * 14.5f, pz = sa * 14.5f;
                float py = receiverHeight(3) + 0.08f;
                float shimmer = 0.65f + 0.35f * Mth.sin(time * (Mth.TWO_PI / 45f) + k * 0.85f);
                // Crossed additive laser rays connecting petal collector face to the focal chamber
                ribbonGrad(vc, m, px, py, pz, ca * 1.4f, RECEIVER_FOCAL_Y - 1.2f, sa * 1.4f,
                    -sa * 0.14f, 0f, ca * 0.14f, GOLD, (int) (93 * shimmer), SOLAR_WHITE, (int) (125 * shimmer));
                ribbonGrad(vc, m, px, py, pz, ca * 1.4f, RECEIVER_FOCAL_Y - 1.2f, sa * 1.4f,
                    0f, 0.12f, 0f, CYAN, (int) (66 * shimmer), ICE_WHITE, (int) (84 * shimmer));
            }
            // Subtle shimmering golden-cyan collector halo hugging the 38-block parabolic dish rim
            strip(vc, m, bc, RECEIVER_DISH_R - 0.8f, RECEIVER_DISH_R + 0.2f,
                RECEIVER_DISH_RIM_Y + 0.35f, RECEIVER_DISH_RIM_Y + 0.35f, GOLD, (int) (115 * pulse), CYAN, 0);
        }

        // 4) Concentrated Vertical Plasma Power Conduit plunging straight down from y = 34.5 into the y = 6.5 receiver hub
        strip(vc, m, bc, 0.42f, 0.52f, 6.4f, 34.6f, SOLAR_WHITE, (int) (130 * pulse), ICE_WHITE, (int) (118 * pulse));
        strip(vc, m, bc, 0.92f, 1.05f, 6.4f, 34.6f, CYAN, (int) (68 * pulse), GOLD, (int) (54 * pulse));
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
}
