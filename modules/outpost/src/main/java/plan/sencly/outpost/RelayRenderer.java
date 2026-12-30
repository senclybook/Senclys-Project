package plan.sencly.outpost;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** Faceted beacon, orbital paths, levitating cyan-gold holographic ring & slender upward telemetry signal pulse. */
final class RelayRenderer implements BlockEntityRenderer<Relay.Station> {
    static final float PULSE_CYCLE_TICKS = 60f;
    private static final int GOLD = 0xFFB84D;
    private static final int ICE_WHITE = 0xDCFFFF;
    private static final int CYAN = 0x3CE6F2;
    private static final int EMERALD_CYAN = 0x48F2C2;
    private static final int ALERT_ORANGE = 0xF28524;

    RelayRenderer(BlockEntityRendererProvider.Context context) {}

    /** Normalized [0, 1) upward travel progress for staggered telemetry signal pulse ring {@code pulseIndex}. */
    static float signalPulseProgress(float timeTicks, int pulseIndex) {
        if (!Float.isFinite(timeTicks)) return 0f;
        float p = ((timeTicks / PULSE_CYCLE_TICKS) + (pulseIndex & 1) * 0.5f) % 1.0f;
        if (p < 0f) p += 1.0f;
        return p >= 1.0f ? 0f : p;
    }

    @Override
    public AABB getRenderBoundingBox(Relay.Station relay) {
        return new AABB(relay.getBlockPos()).expandTowards(0, 4.2, 0).inflate(0.8);
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override public void render(Relay.Station relay,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        var level=relay.getLevel();
        if (level==null) return;
        int role=relay.getBlockState().getValue(Relay.ROLE);
        if (role==0 || !level.isEmptyBlock(relay.getBlockPos().above())) return;
        float ticks = (level.getGameTime() % 2400L) + partial;
        float t = ticks * (Mth.TWO_PI / 120f);
        int rgb = role == 1 ? EMERALD_CYAN : role == 2 ? CYAN : ALERT_ORANGE;
        int ringAccent = role == 3 ? 0xFFDF72 : GOLD;
        var vertices=buffers.getBuffer(RenderType.lightning());

        pose.pushPose();
        pose.translate(.5,1.36+.023*Mth.sin(2*t),.5);

        // Slender upward telemetry signal beam & ascending holographic pulse rings (world-upright)
        telemetrySpire(vertices, pose, rgb, ringAccent, ticks, role == 3);

        // Levitating counter-rotating cyan-gold holographic beacon ring hovering cleanly above the crystal
        beaconCrown(vertices, pose, rgb, ringAccent, t, role == 3);

        pose.mulPose(Axis.YP.rotation(t));
        for (int i=0;i<8;i++) {
            float a=i*Mth.PI/4,b=(i+1)*Mth.PI/4;
            float x=.092f*Mth.cos(a),z=.092f*Mth.sin(a);
            float u=.092f*Mth.cos(b),w=.092f*Mth.sin(b);
            // A narrow fan connects the recessed projection lens to the signal crystal.
            int color=(0x1c<<24)|rgb;
            vertex(vertices,pose,.063f*Mth.cos(a),-.39f,.063f*Mth.sin(a),color);
            vertex(vertices,pose,.063f*Mth.cos(b),-.39f,.063f*Mth.sin(b),color);
            vertex(vertices,pose,u,-.09f,w,0x04000000|rgb);
            vertex(vertices,pose,x,-.09f,z,0x04000000|rgb);
        }
        for (int i=0;i<4;i++) {
            float a=i*Mth.HALF_PI,b=(i+1)*Mth.HALF_PI;
            int color=((i%2==0?188:112)<<24)|rgb;
            vertex(vertices,pose,0,.225f,0,0xffeeffff);
            vertex(vertices,pose,.155f*Mth.cos(a),0,.155f*Mth.sin(a),color);
            vertex(vertices,pose,0,-.225f,0,0x99000000|rgb);
            vertex(vertices,pose,.155f*Mth.cos(b),0,.155f*Mth.sin(b),color);
        }
        pose.mulPose(Axis.ZP.rotation(.32f));
        orbit(vertices,pose,.393f,.018f,rgb,role==3?4*t:t);
        pose.mulPose(Axis.XP.rotation(.9f));
        orbit(vertices,pose,.298f,.012f,role==3?0xffe392:0xafffff,-2*t);
        pose.popPose();
    }

    private static void beaconCrown(VertexConsumer v, PoseStack p, int primaryRgb, int goldRgb, float t, boolean raid) {
        float crownY = 0.34f + 0.014f * Mth.sin(t * 2.5f);
        float spinCyan = raid ? 2.4f * t : 1.15f * t;
        float spinGold = raid ? -3.0f * t : -1.55f * t;

        // Primary segmented plasma-cyan holographic ring
        int segs = 32;
        float rIn = 0.305f, rOut = 0.335f;
        for (int i = 0; i < segs; i++) {
            if ((i & 7) == 0) continue; // 4 clean aerospace break notches
            float a = spinCyan + i * Mth.TWO_PI / segs;
            float b = spinCyan + (i + 1) * Mth.TWO_PI / segs;
            int alpha = ((i & 7) == 1 || (i & 7) == 7) ? 185 : 118;
            int col = (alpha << 24) | primaryRgb;
            vertex(v, p, rIn * Mth.cos(a), crownY, rIn * Mth.sin(a), col);
            vertex(v, p, rIn * Mth.cos(b), crownY, rIn * Mth.sin(b), col);
            vertex(v, p, rOut * Mth.cos(b), crownY, rOut * Mth.sin(b), col);
            vertex(v, p, rOut * Mth.cos(a), crownY, rOut * Mth.sin(a), col);
        }

        // Inner ceramic-ice precision hairline halo
        float hIn = 0.258f, hOut = 0.270f;
        int iceCol = (92 << 24) | ICE_WHITE;
        for (int i = 0; i < 24; i++) {
            float a = i * Mth.TWO_PI / 24f, b = (i + 1) * Mth.TWO_PI / 24f;
            vertex(v, p, hIn * Mth.cos(a), crownY, hIn * Mth.sin(a), iceCol);
            vertex(v, p, hIn * Mth.cos(b), crownY, hIn * Mth.sin(b), iceCol);
            vertex(v, p, hOut * Mth.cos(b), crownY, hOut * Mth.sin(b), iceCol);
            vertex(v, p, hOut * Mth.cos(a), crownY, hOut * Mth.sin(a), iceCol);
        }

        // Counter-rotating warm gold / safety-amber outer telemetry arc brackets (4 quadrants)
        float gIn = 0.358f, gOut = 0.388f;
        for (int q = 0; q < 4; q++) {
            float base = spinGold + q * Mth.HALF_PI;
            for (int s = 0; s < 3; s++) {
                float a = base + s * 0.14f;
                float b = base + (s + 1) * 0.14f;
                int col = ((s == 1 ? 210 : 132) << 24) | goldRgb;
                vertex(v, p, gIn * Mth.cos(a), crownY + 0.008f, gIn * Mth.sin(a), col);
                vertex(v, p, gIn * Mth.cos(b), crownY + 0.008f, gIn * Mth.sin(b), col);
                vertex(v, p, gOut * Mth.cos(b), crownY + 0.008f, gOut * Mth.sin(b), col);
                vertex(v, p, gOut * Mth.cos(a), crownY + 0.008f, gOut * Mth.sin(a), col);
            }
        }
    }

    private static void telemetrySpire(VertexConsumer v, PoseStack p, int primaryRgb, int goldRgb, float ticks, boolean raid) {
        float yStart = 0.22f;
        float yTop = raid ? 2.95f : 2.15f;
        float coreBot = 0.017f, coreTop = 0.005f;
        float veilBot = 0.048f, veilTop = 0.014f;

        // Tapered slender 4-fin upward telemetry beam (fades cleanly to zero at apex)
        int cCoreBot = (135 << 24) | ICE_WHITE;
        int cCoreTop = ICE_WHITE; // alpha 0
        int cVeilBot = ((raid ? 82 : 56) << 24) | primaryRgb;
        int cVeilTop = primaryRgb; // alpha 0

        for (int i = 0; i < 4; i++) {
            float a = i * Mth.HALF_PI, b = (i + 1) * Mth.HALF_PI;
            float ca = Mth.cos(a), sa = Mth.sin(a), cb = Mth.cos(b), sb = Mth.sin(b);
            vertex(v, p, ca * coreBot, yStart, sa * coreBot, cCoreBot);
            vertex(v, p, cb * coreBot, yStart, sb * coreBot, cCoreBot);
            vertex(v, p, cb * coreTop, yTop, sb * coreTop, cCoreTop);
            vertex(v, p, ca * coreTop, yTop, sa * coreTop, cCoreTop);

            vertex(v, p, ca * veilBot, yStart, sa * veilBot, cVeilBot);
            vertex(v, p, cb * veilBot, yStart, sb * veilBot, cVeilBot);
            vertex(v, p, cb * veilTop, yTop, sb * veilTop, cVeilTop);
            vertex(v, p, ca * veilTop, yTop, sa * veilTop, cVeilTop);
        }

        // Two staggered ascending holographic telemetry signal pulse rings
        float pulseTime = raid ? ticks * 1.8f : ticks;
        for (int idx = 0; idx < 2; idx++) {
            float prog = signalPulseProgress(pulseTime, idx);
            float env = Mth.sin(prog * Mth.PI);
            if (env < 0.04f) continue;
            float py = yStart + 0.08f + prog * (yTop - yStart - 0.12f);
            float rOuter = 0.13f + 0.21f * prog;
            float rInner = rOuter - 0.024f;
            int col = (Math.round((raid ? 195 : 155) * env) << 24) | (idx == 0 ? primaryRgb : goldRgb);
            for (int s = 0; s < 16; s++) {
                float a = s * Mth.TWO_PI / 16f, b = (s + 1) * Mth.TWO_PI / 16f;
                vertex(v, p, rInner * Mth.cos(a), py, rInner * Mth.sin(a), col);
                vertex(v, p, rInner * Mth.cos(b), py, rInner * Mth.sin(b), col);
                vertex(v, p, rOuter * Mth.cos(b), py, rOuter * Mth.sin(b), col);
                vertex(v, p, rOuter * Mth.cos(a), py, rOuter * Mth.sin(a), col);
            }
        }
    }

    private static void vertex(VertexConsumer v,PoseStack p,float x,float y,float z,int argb) {
        v.addVertex(p.last(),x,y,z).setColor(argb);
    }

    private static void orbit(VertexConsumer v,PoseStack p,float r,float width,int rgb,float t) {
        for (int i=0;i<48;i++) {
            if (i%16<2) continue;
            float a=t+i*Mth.TWO_PI/48, b=t+(i+1)*Mth.TWO_PI/48;
            int color=((i%16)*12+48)<<24|rgb;
            float inner=r-(i%16==15?width*2.5f:width);
            vertex(v,p,r*Mth.cos(a),0,r*Mth.sin(a),color);
            vertex(v,p,r*Mth.cos(b),0,r*Mth.sin(b),color);
            vertex(v,p,inner*Mth.cos(b),0,inner*Mth.sin(b),color);
            vertex(v,p,inner*Mth.cos(a),0,inner*Mth.sin(a),color);
        }
    }
}
