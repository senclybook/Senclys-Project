package plan.sencly.outpost;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.joml.Matrix4f;

/** A fixed plinth, slewing twin rails, telemetry optics, heat-reactive barrel vents and a short bolt terminating at the server-confirmed hit. */
@EventBusSubscriber(modid="sencly_outpost",value=Dist.CLIENT)
public final class SentryRenderer implements BlockEntityRenderer<ArcSentry.Battery> {
    static final ModelResourceLocation HEAD = new ModelResourceLocation(
        ResourceLocation.parse("sencly_outpost:block/sentry_head"), "standalone");
    static final float HEAT_COOL_TICKS = 50f;

    private static final int CYAN = 0x3CE6F2;
    private static final int ICE_WHITE = 0xE2FFFF;
    private static final int FOCUS_VIOLET = 0xC072FF;
    private static final int ORANGE = 0xF28524;
    private static final int AMBER_HOT = 0xFFBC4A;
    private static final int MUTED_SLATE = 0x6E5A44;

    private final BlockRenderDispatcher blocks;

    private SentryRenderer(BlockEntityRendererProvider.Context ctx) { blocks = ctx.getBlockRenderDispatcher(); }

    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional event) { event.register(HEAD); }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ArcSentry.TYPE.get(), SentryRenderer::new);
        event.registerBlockEntityRenderer(Relay.TYPE.get(), RelayRenderer::new);
        event.registerEntityRenderer(Skimmer.TYPE.get(), SkimmerRenderer::new);
    }

    /** Normalized [0, 1] barrel thermal glow decaying smoothly over HEAT_COOL_TICKS after firing. */
    static float barrelHeat(float shotAgeTicks) {
        if (!Float.isFinite(shotAgeTicks) || shotAgeTicks < 0f || shotAgeTicks >= HEAT_COOL_TICKS) return 0f;
        float u = 1f - shotAgeTicks / HEAT_COOL_TICKS;
        return (float) Math.pow(u, 1.6);
    }

    @Override
    public AABB getRenderBoundingBox(ArcSentry.Battery be) {
        var box = new AABB(be.getBlockPos()).inflate(1.2);
        if (be.getLevel() != null && be.lastShot != Long.MIN_VALUE) {
            long age = be.getLevel().getGameTime() - be.lastShot;
            if (age >= 0 && age <= 5 && be.aim.lengthSqr() > 0.5) {
                box = box.minmax(new AABB(
                    be.getBlockPos().getX() + 0.5, be.getBlockPos().getY() + ArcSentry.PIVOT, be.getBlockPos().getZ() + 0.5,
                    be.getBlockPos().getX() + 0.5 + be.aim.x, be.getBlockPos().getY() + ArcSentry.PIVOT + be.aim.y, be.getBlockPos().getZ() + 0.5 + be.aim.z
                ).inflate(0.5));
            }
        }
        return box;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override public void render(ArcSentry.Battery be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        var dir = be.aim;
        float age = be.lastShot == Long.MIN_VALUE ? 100 : (be.getLevel().getGameTime()-be.lastShot) + partial;
        float kick = age >= 0 && age < 6 ? .09f * (1f-age/6f) : 0;
        boolean muted = be.getLevel().hasNeighborSignal(be.getBlockPos());
        float t = (be.getLevel().getGameTime() % 2400L) + partial;
        float heat = muted ? 0f : barrelHeat(age);
        boolean tracking = !muted && (heat > 0.01f || dir.lengthSqr() > 1.05);

        pose.pushPose();
        pose.translate(.5,ArcSentry.PIVOT,.5);
        pose.mulPose(Axis.YP.rotation((float)Math.atan2(-dir.x,-dir.z)));
        var angle = (float)Math.atan2(dir.y,dir.horizontalDistance());
        pose.mulPose(Axis.XP.rotation(angle));
        if (age >= 0 && age < 4 && dir.length() > .63) {
            float fade=1-age/4;
            bolt(pose,buffers,(float)dir.length(),.055f*fade,be.lensVisible?0xc072ff:0x35baff,(int)(100*fade));
            bolt(pose,buffers,(float)dir.length(),.018f*fade,0xc5ffff,(int)(250*fade));
        }
        pose.translate(-.5,-ArcSentry.PIVOT,kick-.5);
        var model=Minecraft.getInstance().getModelManager().getModel(HEAD);
        blocks.getModelRenderer().renderModel(pose.last(),buffers.getBuffer(RenderType.solid()),
            be.getBlockState(),model,1f,1f,1f,light,overlay);

        // Emissive aerospace optics, heat-reactive barrel vents & twin muzzle glow halos locked to recoiling head
        renderTurretGlow(pose.last().pose(), buffers.getBuffer(RenderType.lightning()),
            be.lensVisible, muted, tracking, heat, age, t);
        pose.popPose();
    }

    private static void renderTurretGlow(Matrix4f m, VertexConsumer v, boolean focused, boolean muted,
                                         boolean tracking, float heat, float age, float t) {
        float pulse = 0.5f + 0.5f * Mth.sin(t * (Mth.TWO_PI / (tracking ? 24f : 56f)));
        int opticRgb = muted ? MUTED_SLATE : (focused ? FOCUS_VIOLET : CYAN);

        // 1. Crisp glowing plasma-cyan targeting optic lens centered at [6.75..9.25, 12.75..14.25, 5.25]/16
        float opticZ = 5.18f / 16f;
        int opticAlpha = muted ? 62 : Math.round(145 + 65 * pulse + 40 * heat);
        quadZ(v, m, 6.85f / 16f, 12.85f / 16f, 9.15f / 16f, 14.15f / 16f, opticZ, argb(opticRgb, opticAlpha));
        // Luminous ceramic-ice horizontal pupil & targeting reticle halo
        if (!muted) {
            quadZ(v, m, 7.25f / 16f, 13.32f / 16f, 8.75f / 16f, 13.68f / 16f, opticZ - 0.004f,
                argb(ICE_WHITE, Math.round(175 + 65 * pulse)));
            if (tracking) {
                float haloPad = (0.35f + 0.16f * pulse) / 16f;
                int haloCol = argb(opticRgb, Math.round(78 + 52 * pulse));
                quadZ(v, m, 6.75f / 16f - haloPad, 14.15f / 16f, 9.25f / 16f + haloPad, 14.25f / 16f + haloPad * 0.6f, opticZ - 0.002f, haloCol);
                quadZ(v, m, 6.75f / 16f - haloPad, 12.75f / 16f - haloPad * 0.6f, 9.25f / 16f + haloPad, 12.85f / 16f, opticZ - 0.002f, haloCol);
            }
        }

        // 2. Heat-reactive safety-orange barrel vent strips along outer sides & top rails of twin barrels
        if (!muted) {
            float thermal = Math.max(heat, tracking ? 0.34f : 0f);
            int ventRgb = thermal > 0.01f
                ? blendRgb(ORANGE, AMBER_HOT, Math.clamp(heat * 0.85f, 0f, 1f))
                : (focused ? FOCUS_VIOLET : CYAN);
            int ventAlpha = thermal > 0.01f
                ? Math.round(96 + 135 * thermal + 20 * pulse)
                : Math.round(48 + 30 * pulse);
            int ventCol = argb(ventRgb, ventAlpha);

            // 3 crisp thermal louver strips on left outer barrel (x=2.45/16) and right outer barrel (x=13.55/16)
            for (int seg = 0; seg < 3; seg++) {
                float z0 = (1.35f + seg * 1.15f) / 16f;
                float z1 = (2.15f + seg * 1.15f) / 16f;
                float y0 = 11.75f / 16f, y1 = 13.15f / 16f;
                quadX(v, m, 2.43f / 16f, y0, z0, y1, z1, ventCol);
                quadX(v, m, 13.57f / 16f, y0, z0, y1, z1, ventCol);
            }
            // Top rail induction strips glowing safety-orange under heat load
            if (thermal > 0.05f) {
                int topCol = argb(blendRgb(ORANGE, ICE_WHITE, heat * 0.45f), Math.round(84 + 140 * thermal));
                quadY(v, m, 3.65f / 16f, 14.34f / 16f, 1.35f / 16f, 4.35f / 16f, 4.85f / 16f, topCol);
                quadY(v, m, 11.65f / 16f, 14.34f / 16f, 1.35f / 16f, 12.35f / 16f, 4.85f / 16f, topCol);
            }
        }

        // 3. Subtle twin muzzle induction ring & expanding arc flash halo when active/firing
        if (!muted) {
            float mZ = -0.008f;
            float my = 12.5f / 16f;
            float[] mXs = { 4.0f / 16f, 12.0f / 16f };
            int coilAlpha = Math.round((tracking ? 105 : 62) + 40 * pulse + 70 * heat);
            int coilCol = argb(focused ? FOCUS_VIOLET : CYAN, coilAlpha);

            for (float mx : mXs) {
                drawMuzzleRing(v, m, mx, my, mZ, 0.048f, 0.068f, coilCol);
            }

            if (age >= 0f && age < 5f) {
                float p = age / 5f;
                float fade = 1f - p;
                float flashR = 0.065f + 0.145f * p;
                int flashCol = argb(focused ? FOCUS_VIOLET : CYAN, Math.round(165 * fade));
                int coreCol = argb(ICE_WHITE, Math.round(235 * fade));
                for (float mx : mXs) {
                    drawMuzzleRing(v, m, mx, my, mZ - 0.005f, flashR * 0.65f, flashR, flashCol);
                    // Compact high-contrast muzzle cross flare
                    float arm = 0.095f * fade + 0.035f;
                    float thin = 0.016f * fade + 0.006f;
                    quadZ(v, m, mx - arm, my - thin, mx + arm, my + thin, mZ - 0.008f, coreCol);
                    quadZ(v, m, mx - thin, my - arm, mx + thin, my + arm, mZ - 0.008f, coreCol);
                }
            }
        }
    }

    private static void drawMuzzleRing(VertexConsumer v, Matrix4f m, float cx, float cy, float z,
                                       float rIn, float rOut, int argb) {
        int segs = 8;
        for (int i = 0; i < segs; i++) {
            float a0 = i * Mth.TWO_PI / segs, a1 = (i + 1) * Mth.TWO_PI / segs;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            v.addVertex(m, cx + c0 * rIn, cy + s0 * rIn, z).setColor(argb);
            v.addVertex(m, cx + c1 * rIn, cy + s1 * rIn, z).setColor(argb);
            v.addVertex(m, cx + c1 * rOut, cy + s1 * rOut, z).setColor(argb);
            v.addVertex(m, cx + c0 * rOut, cy + s0 * rOut, z).setColor(argb);
        }
    }

    private static void quadZ(VertexConsumer v, Matrix4f m, float x0, float y0, float x1, float y1, float z, int argb) {
        v.addVertex(m, x0, y0, z).setColor(argb);
        v.addVertex(m, x1, y0, z).setColor(argb);
        v.addVertex(m, x1, y1, z).setColor(argb);
        v.addVertex(m, x0, y1, z).setColor(argb);
    }

    private static void quadX(VertexConsumer v, Matrix4f m, float x, float y0, float z0, float y1, float z1, int argb) {
        v.addVertex(m, x, y0, z0).setColor(argb);
        v.addVertex(m, x, y0, z1).setColor(argb);
        v.addVertex(m, x, y1, z1).setColor(argb);
        v.addVertex(m, x, y1, z0).setColor(argb);
    }

    private static void quadY(VertexConsumer v, Matrix4f m, float x0, float y, float z0, float x1, float z1, int argb) {
        v.addVertex(m, x0, y, z0).setColor(argb);
        v.addVertex(m, x1, y, z0).setColor(argb);
        v.addVertex(m, x1, y, z1).setColor(argb);
        v.addVertex(m, x0, y, z1).setColor(argb);
    }

    private static int argb(int rgb, int alpha) {
        return (Math.clamp(alpha, 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    private static int blendRgb(int a, int b, float t) {
        t = Math.clamp(t, 0f, 1f);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (ar + (br - ar) * t) << 16)
            | ((int) (ag + (bg - ag) * t) << 8)
            | (int) (ab + (bb - ab) * t);
    }

    private static void bolt(PoseStack pose, MultiBufferSource buffers, float distance, float radius, int rgb, int alpha) {
        var v=buffers.getBuffer(RenderType.lightning());
        int color=(alpha<<24)|rgb;
        for (int i=0;i<4;i++) {
            float a=i*Mth.HALF_PI, b=(i+1)*Mth.HALF_PI;
            float x=Mth.cos(a)*radius, y=Mth.sin(a)*radius, u=Mth.cos(b)*radius, w=Mth.sin(b)*radius;
            v.addVertex(pose.last(),x,y,-.46f).setColor(color);
            v.addVertex(pose.last(),x,y,-distance).setColor(color);
            v.addVertex(pose.last(),u,w,-distance).setColor(color);
            v.addVertex(pose.last(),u,w,-.46f).setColor(color);
        }
    }
}
