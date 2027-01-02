package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import plan.sencly.multiblock.CoreDetail;

import static plan.sencly.AtlasArchitecture.*;
import static plan.sencly.MegastructureDetail.*;
import static plan.sencly.StarArchitecture.*;

/** Regional dispatch tower. The real drone pads sit at x = ±4, z = 0 in this frame. */
final class PlanetaryRelay {
    private PlanetaryRelay() {}

    // Keep the two vertical flight corridors clear. The radar sweeps inside the centreline
    // limit and the two fixed telemetry arrays overhang the fore and aft sides only.
    static final float CAB_HALF_WIDTH = 2.42f;
    static final float ARRAY_INNER = PLANETARY_RING_R - .83f;
    static final float ARRAY_OUTER = PLANETARY_RING_R + .91f;
    static final float SCANNER_HALF_SPAN = 2.21f;
    static final float SCANNER_HALF_DEPTH = .64f;
    static final int ARC_FACETS = 24, ARC_START = 3, ARC_END = 9;

    static float sweep(float time) {
        return time * .85f;
    }

    static void render(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float time, boolean working) {
        var sp = sprites();
        var v = solidBuffer(buffers);
        int emit = working ? FULL_BRIGHT : WORLD_LIGHT;
        float tile = lod==CoreDetail.NEAR ? 2.38f : 4.6f;
        float t = working ? time : 0;

        // Face the long axis of the cabin towards the front controller. Its transverse
        // half-width is bounded by the inner edge of the two three-block-wide pad slots.
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(90));
            bridge(pose,v,sp,lod,emit,tile);
        } finally { pose.popPose(); }
        texFrustumY(v,pose,0,19.4f,0,1.36f,1.36f,.88f,.88f,1.54f,sp.cryo,TINT_WHITE,WORLD_LIGHT,tile);
        for (int side=0;side<2;side++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(180*side));
                array(pose,v,sp,lod,emit,tile);
            } finally { pose.popPose(); }
        }
        radar(pose,v,sp,lod,t,emit,tile);
        if (working) signal(pose,buffers.getBuffer(LIGHT),lod,t);
    }

    private static void bridge(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod, int emit, float tile) {
        int light=WORLD_LIGHT;
        // Twin load paths from the built-in guide up to a cantilevered, glazed control room.
        texFrustumY(v,pose,0,11.72f,0,1.55f,1.56f,1.43f,1.37f,1.17f,sp.tread,TINT_WHITE,light,tile);
        for (int s=-1;s<=1;s+=2) {
            texRaked(v,pose,s*1.74f, 0,10.04f,1.18f,.46f, .2f,13.87f,2.28f,.58f,
                    sp.panel,TINT_WHITE,light,tile);
            texRaked(v,pose,s*1.96f, .92f,10.75f,.36f,.37f, 1.91f,13.74f,.42f,.41f,
                    sp.enamel,TINT_WHITE,light,tile);
            texRaked(v,pose,s*1.96f, -.51f,10.73f,.54f,.34f, -.31f,13.24f,.73f,.43f,
                    sp.cryo,TINT_WHITE,light,tile);
        }
        texRaked(v,pose,0, .04f,12.28f,1.84f,1.85f, .27f,14.27f,4.12f,CAB_HALF_WIDTH,
                sp.cap,TINT_WHITE,light,tile);
        texBox(v,pose,.32f,14.35f,0,4.1f,.26f,CAB_HALF_WIDTH,sp.tread,TINT_WHITE,light,tile);
        texRaked(v,pose,0, .32f,14.5f,3.88f,2.22f, .6f,16.45f,4.22f,2.39f,
                sp.glazing,TINT_WHITE,emit,tile);
        texRaked(v,pose,0, .63f,16.4f,4.46f,CAB_HALF_WIDTH, .46f,17.18f,4.17f,2.29f,
                sp.cap,TINT_WHITE,light,tile);
        texRaked(v,pose,0, .1f,17.15f,3.78f,2.06f, 0,18.08f,2.46f,1.71f,
                sp.panel,TINT_WHITE,light,tile);
        texRaked(v,pose,0, 4.08f,13.91f,.25f,1.9f, 4.46f,14.62f,.29f,2.14f,sp.enamel,TINT_WHITE,light,tile);
        texBox(v,pose,5.02f,16.58f,0,.18f,.2f,1.8f,sp.fin,TINT_WHITE,light,tile);
        if (lod==CoreDetail.DISTANT) return;
        for (int s=-1;s<=1;s+=2) {
            // Window mullions and a cantilevered awning, with no decoration in the pad airspace.
            for (int i=-1;i<=2;i++) {
                float x=1.78f*i;
                texRaked(v,pose,2.26f*s, x-.5f,14.41f,.105f,.13f, x+.19f,16.5f,.12f,.16f,
                        sp.tread,TINT_WHITE,light,tile);
            }
            texRaked(v,pose,s*1.81f, 4.17f,14.5f,.16f,.13f, 4.85f,16.41f,.2f,.14f,
                    sp.cap,TINT_WHITE,light,tile);
            texRaked(v,pose,s*1.74f, -3.49f,14.53f,.62f,.62f, -3.12f,16.63f,.43f,.66f,
                    sp.enamel,TINT_WHITE,light,tile);
            texBox(v,pose,-2.92f,15.78f,2.3f*s,.54f,.59f,.12f,sp.fin,TINT_WHITE,light,1.2f);
            texBox(v,pose,1.74f,14.21f,2.38f*s,1.31f,.09f,.05f,sp.guide,TINT_WHITE,emit,tile);
        }
    }

    private static void array(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod, int emit, float tile) {
        int light=WORLD_LIGHT;
        float y=PLANETARY_RING_Y;
        // The two curved phased arrays share a radius with the old relay. Neither spans a side pad.
        texSector(v,pose,C24,ARC_START,ARC_END,ARRAY_INNER,y+.34f,ARRAY_OUTER,y+.87f,1.4f,sp.panel,sp.tread,sp.cryo,light);
        texSector(v,pose,C24,ARC_START,ARC_END,ARRAY_INNER-.08f,y+.72f,ARRAY_OUTER+.18f,y+1.17f,.45f,sp.cap,sp.tread,sp.cap,light);
        texSector(v,pose,C24,ARC_START,ARC_END,ARRAY_INNER,y-.87f,ARRAY_OUTER+.07f,y-.44f,.32f,sp.tread,sp.fin,sp.enamel,light);
        for (int s=-1;s<=1;s+=2) {
            texBeam(v,pose,s*1.22f,17.2f,2.7f,s*2.72f,20.25f,3.58f,.49f,.56f,sp.panel,TINT_WHITE,light,tile);
            texBeam(v,pose,s*.72f,18.42f,1.08f,s*1.94f,20.41f,3.7f,.34f,.38f,sp.fin,TINT_WHITE,light,tile);
            if (lod==CoreDetail.DISTANT) continue;
            texBox(v,pose,s*2.78f,20.49f,3.72f,.62f,.7f,.64f,sp.enamel,TINT_WHITE,light,1.4f);
            texBox(v,pose,s*2.76f,20.51f,4.37f,.48f,.48f,.11f,sp.pivot,TINT_WHITE,light,.96f);
        }
        if (lod!=CoreDetail.DISTANT) {
            texSector(v,pose,C24,ARC_START+1,ARC_END-1,ARRAY_OUTER-.18f,y+.37f,ARRAY_OUTER+.1f,y+.38f,
                    .42f,sp.fin,sp.fin,sp.guide,emit);
        }
    }

    private static void radar(PoseStack pose, VertexConsumer v, Sprites sp, CoreDetail lod, float time, int emit, float tile) {
        int light = WORLD_LIGHT;
        texRing(v,pose,C16,1.14f,20.93f,.48f,.69f,sp.tread,TINT_WHITE,light,tile);
        texRing(v,pose,C16,1.19f,21.74f,.58f,.23f,sp.enamel,TINT_WHITE,light,tile);
        texFrustumY(v,pose,0,24.8f,0,1.08f,1.08f,.57f,.57f,3.53f,sp.fin,TINT_WHITE,light,tile);
        texFrustumY(v,pose,0,27.6f,0,.9f,.9f,.44f,.44f,1.92f,sp.cap,TINT_WHITE,light,tile);
        texBox(v,pose,0,PLANETARY_TOP_Y-.24f,0,.34f,.24f,.34f,sp.guide,TINT_WHITE,emit,.7f);
        for (int s=-1;s<=1;s+=2) {
            // Paired static signal horns above the rotating antenna.
            texRaked(v,pose,0, s*.68f,25.25f,.56f,.61f, s*1.55f,28.96f,.23f,.43f,
                    sp.panel,TINT_WHITE,light,tile);
            texRaked(v,pose,0, s*1.34f,27.81f,.34f,.51f, s*1.54f,28.48f,.3f,.51f,
                    sp.enamel,TINT_WHITE,light,tile);
        }
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(sweep(time)));
            texBox(v,pose,0,23.65f,0,SCANNER_HALF_SPAN,1.29f,SCANNER_HALF_DEPTH,sp.cryo,TINT_WHITE,light,tile);
            for (int s=-1;s<=1;s+=2) {
                texBox(v,pose,0,23.65f+s*1.22f,0,SCANNER_HALF_SPAN,.21f,SCANNER_HALF_DEPTH,
                        sp.cap,TINT_WHITE,light,tile);
                if (lod!=CoreDetail.DISTANT) {
                    texBox(v,pose,s*2.11f,23.65f,0,.12f,1.12f,.65f,sp.enamel,TINT_WHITE,light,tile);
                    texBox(v,pose,0,23.65f,s*.66f,1.96f,.12f,.06f,sp.guide,TINT_WHITE,emit,1);
                }
            }
        } finally { pose.popPose(); }
    }

    private static void signal(PoseStack pose, VertexConsumer v, CoreDetail lod, float time) {
        var m=pose.last().pose();
        var c=lod==CoreDetail.NEAR ? C24 : C12;
        float wave=.69f+.31f*Mth.sin(time*(Mth.TWO_PI/36));
        flatBox(v,m,0,PLANETARY_TOP_Y,0,.31f,.2f,.31f,ICE_WHITE,(int)(190*wave));
        strip(v,m,c,.2f,.08f,PLANETARY_BEAM_START_Y,PLANETARY_BEAM_TOP_Y,ICE_WHITE,146,CYAN,0);
        strip(v,m,c,.49f,1.1f,PLANETARY_BEAM_START_Y,PLANETARY_BEAM_TOP_Y,CYAN,70,DEEP_BLUE,0);
        int rings=lod==CoreDetail.DISTANT ? 2 : 4;
        for (int i=0;i<rings;i++) {
            float u=Mth.positiveModulo(time/48f+(float)i/rings,1f);
            float y=Mth.lerp(u,PLANETARY_BEAM_START_Y,PLANETARY_BEAM_TOP_Y),r=.66f+u*2.45f;
            int alpha=(int)(113*Mth.sin(u*Mth.PI));
            strip(v,m,c,r-.1f,r+.1f,y-.13f,y+.13f,CYAN,alpha,ICE_WHITE,alpha);
        }
        if (lod==CoreDetail.DISTANT) return;
        // Phase lamps follow the rotating aerial across each of the two real, fixed arrays.
        for (int i=ARC_START+1;i<ARC_END-1;i++) {
            float angle=(i+.5f)*(Mth.TWO_PI/ARC_FACETS);
            float phase=Mth.cos(angle+sweep(time)*Mth.DEG_TO_RAD);
            int alpha=42+(int)(136*phase*phase);
            for (int s=-1;s<=1;s+=2) {
                float r=(ARRAY_OUTER+.065f)*s;
                flatBox(v,m,r*Mth.cos(angle),PLANETARY_RING_Y+.16f,r*Mth.sin(angle),.11f,.15f,.11f,CYAN,alpha);
            }
        }
    }
}
