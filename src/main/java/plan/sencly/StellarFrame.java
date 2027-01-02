package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import plan.sencly.multiblock.CoreDetail;

import static plan.sencly.AtlasArchitecture.*;
import static plan.sencly.MegastructureDetail.Circle;
import static plan.sencly.StarArchitecture.*;

/** Fixed structure of the artificial star. All four load paths flank the controller aisles. */
final class StellarFrame {
    private StellarFrame() {}

    // The arch has an actual knuckle at the equator. Both halves land on the same station.
    private static final float[] KNEES = { 7.5f,14,20,26,32,38,43,48,52,56,60 };

    static void render(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod, int emit, Circle ring) {
        int light = WORLD_LIGHT;
        float tile = lod == CoreDetail.NEAR ? 3.4f : 6.5f;
        // Flux throat seated on the existing nine-block reactor, open all the way down.
        texRing(v,pose,ring,2.55f,8.7f,.74f,.92f,sp.cryo,TINT_WHITE,light,tile);
        texRing(v,pose,ring,2.45f,9.84f,.73f,.38f,sp.cap,TINT_WHITE,light,tile);
        texRing(v,pose,ring,2.15f,10.12f,.23f,.38f,sp.guide,TINT_WHITE,emit,tile);

        // Interrupted ceramic mantles. The titanium races run continuously under the gaps.
        texRing(v,pose,ring,STAR_LOWER_RING_R,14,.92f,.66f,sp.tread,TINT_WHITE,light,tile);
        texRing(v,pose,ring,STAR_UPPER_RING_R,60,1.16f,.82f,sp.cryo,TINT_WHITE,light,tile);
        int quarter = ring.count / 4;
        for (int i=0; i<4; i++) {
            int start=i*quarter+1, end=(i+1)*quarter-1;
            texSector(v,pose,ring,start,end,14.1f,15.65f,16.88f,14.42f,1.12f,sp.panel,sp.tread,sp.cap,light);
            texSector(v,pose,ring,start,end,10.86f,59.78f,14.06f,61.68f,1.36f,sp.cap,sp.panel,sp.cap,light);
        }
        if (lod != CoreDetail.DISTANT) {
            texRing(v,pose,ring,14.52f,14.05f,.13f,.17f,sp.guide,TINT_WHITE,emit,tile);
            texRing(v,pose,ring,13.7f,59.71f,.16f,.22f,sp.enamel,TINT_WHITE,light,tile);
        }

        for (int i=0;i<4;i++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(45+90*i));
                foot(pose,v,sp,lod,light,tile);
                spine(pose,v,sp,lod,light,tile);
                vanes(pose,v,sp,lod,light,emit,tile);
                // The four branches split into a tall outer tine and an inner nozzle stay.
                texRaked(v,pose,0, 13,58.6f,2.42f,2.35f, 14.66f,64.2f,1.58f,1.64f, sp.cap,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 14.66f,64.2f,1.58f,1.64f, 17.82f,71.4f,.6f,.54f, sp.cap,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 14.66f,62.4f,.94f,1.9f, 16.24f,66.4f,.58f,1.42f, sp.enamel,TINT_WHITE,light,tile);
                texRaked(v,pose,0, 12.8f,59.5f,1.92f,1.52f, 4.22f,65.8f,1.26f,1.02f, sp.cap,TINT_WHITE,light,tile);
                if (lod != CoreDetail.DISTANT) {
                    texRaked(v,pose,0, 15.64f,65.8f,.42f,1.45f, 17.65f,70.92f,.18f,.72f,
                            sp.fin,TINT_WHITE,light,tile);
                    texBeam(v,pose,12.7f,59,0, 3.85f,64.35f,0,.56f,.44f,sp.fin,TINT_WHITE,light,tile);
                    texBox(v,pose,17.83f,71.47f,0,.5f,.34f,.48f,sp.guide,TINT_WHITE,emit,1);
                }
            } finally { pose.popPose(); }
        }
        texRing(v,pose,ring,3.36f,65.3f,1.38f,.84f,sp.tread,TINT_WHITE,light,tile);
        texRing(v,pose,ring,3.25f,66.3f,1.12f,.48f,sp.cap,TINT_WHITE,light,tile);
        texFrustumY(v,pose,0,62.3f,0,1.44f,1.44f,2.84f,2.84f,2.8f,sp.cryo,TINT_WHITE,light,tile);
        texFrustumY(v,pose,0,68.12f,0,2.54f,2.54f,.77f,.77f,3.1f,sp.cap,TINT_WHITE,light,tile);
        texBox(v,pose,0,71.54f,0,.49f,.46f,.49f,sp.guide,TINT_WHITE,emit,1);
    }

    private static void foot(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod, int light, float tile) {
        texBox(v,pose,10.12f,-.23f,0,4.12f,.77f,3.24f,sp.tread,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 10,.46f,3.8f,3.04f, 11.84f,7.78f,1.86f,1.92f, sp.cap,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 12.15f,.5f,1.2f,3.21f, 12.9f,5.6f,.72f,2.42f, sp.enamel,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 13.64f,.44f,.42f,1.67f, 13.52f,6.58f,.36f,1.34f, sp.cryo,TINT_WHITE,light,tile);
        texBeam(v,pose,2.66f,9.38f,0,10.64f,6.24f,0,.76f,.67f,sp.panel,TINT_WHITE,light,tile);
        if (lod == CoreDetail.DISTANT) return;
        for (int s=-1;s<=1;s+=2) {
            texRaked(v,pose,2.54f*s, 10,1.12f,1.44f,.56f, 10.77f,5.08f,1.2f,.28f, sp.fin,TINT_WHITE,light,tile);
            texBeam(v,pose,13.12f,3.25f,1.82f*s, 15.84f,13.82f,1.82f*s,.34f,.31f,sp.rib,TINT_TITAN,light,tile);
        }
    }

    private static void spine(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod, int light, float tile) {
        for (int i=1;i<KNEES.length;i++) {
            float a=KNEES[i-1], b=KNEES[i], x=archRadius(a), y=archRadius(b);
            texRaked(v,pose,0, x+.34f,a,1.36f,1.7f, y+.34f,b,1.36f,1.7f, sp.cap,TINT_WHITE,light,tile);
            if (lod == CoreDetail.DISTANT) continue;
            texRaked(v,pose,0, x-.88f,a,.26f,1.2f, y-.88f,b,.26f,1.2f, sp.tread,TINT_WHITE,light,tile);
            for (int s=-1;s<=1;s+=2) {
                texRaked(v,pose,s*1.72f, x+.94f,a,.34f,.12f, y+.94f,b,.34f,.12f,
                        i<=2||i>=9 ? sp.enamel : sp.fin,TINT_WHITE,light,tile);
            }
        }
        if (lod == CoreDetail.NEAR) {
            for (int side=-1;side<=1;side+=2) {
                texRaked(v,pose,side*2.11f, 15.82f,13.87f,.65f,.61f, 18.45f,19.31f,.72f,.64f,
                        sp.enamel,TINT_WHITE,light,tile);
                texRaked(v,pose,side*1.82f, 18.45f,19.31f,.72f,.91f, 20.8f,24.37f,.37f,.24f,
                        sp.enamel,TINT_WHITE,light,tile);
            }
        }
        texRaked(v,pose,0, 14.4f,10.9f,1.7f,2.4f, 18.82f,19.5f,2.04f,2.66f, sp.panel,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 18.82f,19.5f,2.04f,2.66f, 21.18f,25.7f,.86f,1.8f, sp.cap,TINT_WHITE,light,tile);
    }

    /** A double-ended radiator, clamped to a single trunnion. The fins leave slots of sky between them. */
    private static void vanes(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod, int light, int emit, float tile) {
        pose.pushPose();
        try {
            pose.translate(0,STAR_CORE_Y,0);
            texBox(v,pose,24.78f,0,0,3.54f,2.78f,3.1f,sp.tread,TINT_WHITE,light,tile);
            texBox(v,pose,21.38f,0,0,.36f,1.5f,1.48f,sp.cryo,TINT_WHITE,light,tile);
            texBox(v,pose,STAR_ARCH_EMITTER_R+.3f,0,0,.14f,.83f,.87f,sp.guide,TINT_WHITE,emit,1.68f);
            texBox(v,pose,28.54f,0,0,.93f,1.74f,2.15f,sp.enamel,TINT_WHITE,light,tile);
            texBox(v,pose,29.43f,0,0,.33f,.94f,1.54f,sp.cryo,TINT_WHITE,light,tile);
            texBox(v,pose,29.82f,0,0,.22f,.61f,.61f,sp.guide,TINT_WHITE,emit,1.22f);
            for (int s=-1;s<=1;s+=2) {
                float tipY = s>0 ? STAR_RADIATOR_MAX_Y : STAR_RADIATOR_MIN_Y;
                float length = Math.abs(tipY-STAR_CORE_Y), tipX = radiatorTipRadius(tipY)-.54f;
                pose.pushPose();
                try {
                    if (s<0) pose.mulPose(Axis.XP.rotationDegrees(180));
                    // Outer blade, recessed fin pack, and a much shorter pair flanking the pivot.
                    texRaked(v,pose,0, 26,1.4f,2.4f,2.82f, 27.35f,7.4f,1.65f,2.1f, sp.cap,TINT_WHITE,light,tile);
                    texRaked(v,pose,0, 27.35f,7.4f,1.65f,2.1f, tipX,length,.54f,1.12f, sp.cap,TINT_WHITE,light,tile);
                    texRaked(v,pose,0, 28.55f,1.12f,.6f,1.7f, 28.86f,7.4f,.46f,1.25f, sp.cryo,TINT_WHITE,light,tile);
                    texRaked(v,pose,0, 28.86f,7.4f,.46f,1.25f, tipX+.45f,length-.55f,.28f,.72f,
                            sp.enamel,TINT_WHITE,light,tile);
                    texRaked(v,pose,0, 27.75f,7.25f,.32f,2.18f, tipX+.22f,length-.23f,.19f,1.24f,
                            sp.enamel,TINT_WHITE,light,tile);
                    if (lod != CoreDetail.DISTANT) {
                        for (int side=-1;side<=1;side+=2) {
                            texRaked(v,pose,side*2.62f, 24.06f,.88f,1.9f,1.28f, 23.84f,length*.66f,.61f,.42f,
                                    sp.panel,TINT_WHITE,light,tile);
                            texRaked(v,pose,side*2.74f, 25.26f,1.33f,.86f,1.26f, 24.33f,length*.54f,.37f,.52f,
                                    sp.enamel,TINT_WHITE,light,tile);
                            if (lod == CoreDetail.NEAR) {
                                for (int fin=0;fin<4;fin++) {
                                    float h=3.1f+fin*1.52f;
                                    texBeam(v,pose,22.4f,h-.6f,side*1.48f,27.2f,h+.42f,side*1.48f,
                                            .44f,.26f,sp.fin,TINT_TITAN,light,tile);
                                }
                            }
                        }
                    }
                } finally { pose.popPose(); }
                // Recessed bearing and two curved cheek plates. Keep the warm stripe continuous over each wing.
                texBox(v,pose,24.76f,0,s*3.43f,1.94f,2.01f,.42f,sp.fin,TINT_WHITE,light,3.88f);
                texBox(v,pose,24.74f,0,s*3.78f,1.58f,1.58f,.24f,sp.pivot,TINT_WHITE,light,3.16f);
                texRaked(v,pose,s*3.45f, 24.45f,-3.16f,1.83f,.75f, 24.85f,-1.54f,2.24f,.73f,
                        sp.cap,TINT_WHITE,light,tile);
                texRaked(v,pose,s*3.45f, 24.85f,1.54f,2.24f,.73f, 24.45f,3.16f,1.83f,.75f,
                        sp.cap,TINT_WHITE,light,tile);
                if (lod!=CoreDetail.DISTANT) {
                    texBox(v,pose,26.68f,0,s*3.41f,.42f,1.61f,.64f,sp.enamel,TINT_WHITE,light,tile);
                    texBox(v,pose,22.91f,0,s*3.1f,.37f,1.58f,.59f,sp.cryo,TINT_WHITE,light,tile);
                }
            }
        } finally { pose.popPose(); }
    }
}
