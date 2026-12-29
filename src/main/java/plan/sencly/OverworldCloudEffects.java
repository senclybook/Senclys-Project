package plan.sencly;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Pure client-side, zero-Mixin Overworld cloud replacement compatible with vanilla, Embeddium, and Sky Aesthetics:
 * 1. Registers Overworld {@link DimensionSpecialEffects} with {@code cloudLevel = Float.NaN} (paired with our
 *    {@code stellaris/sky_aesthetics/earth.json} {@code "cloud": false} override) so blocky Lego clouds stay off.
 * 2. Renders a gently arched, dual-layer parallax high-altitude altocumulus & cirrus canopy in {@code AFTER_SKY}
 *    using {@code RENDERTYPE_TRANSLUCENT_SHADER} (zero {@code alpha < 0.1} hard cutoff, smooth horizon feathering)
 *    with per-vertex sun-direction forward scattering:
 *    - Sculpted sunlit alabaster clouds by day
 *    - Molten amber-gold & coral-rose solar rim-lit clouds fading into twilight mauve at dawn/sunset
 *    - Gossamer-thin moonlit silver-indigo wisps at night so the cosmic nebula & ringed giant shine cleanly through
 *    - Thickens smoothly into atmospheric storm decks during rain
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class OverworldCloudEffects extends DimensionSpecialEffects {
    private static final ResourceLocation CIRRUS_TEX =
        ResourceLocation.fromNamespaceAndPath("sencly", "textures/sky/cirrus_clouds.png");

    private static final int RINGS = 10;
    private static final int SECTORS = 48;
    private static final float[] RING_FRAC = { 0.00f, 0.10f, 0.21f, 0.33f, 0.46f, 0.59f, 0.72f, 0.84f, 0.93f, 1.00f };
    private static final float[] RING_ALPHA = { 1.00f, 1.00f, 0.99f, 0.96f, 0.88f, 0.74f, 0.54f, 0.30f, 0.11f, 0.00f };
    private static final float[] COS = new float[SECTORS + 1];
    private static final float[] SIN = new float[SECTORS + 1];
    static {
        for (int i = 0; i <= SECTORS; i++) {
            double a = Math.TAU * i / SECTORS;
            COS[i] = (float) Math.cos(a);
            SIN[i] = (float) Math.sin(a);
        }
    }

    private static final class CloudPass extends RenderStateShard {
        private CloudPass() { super("sencly_cirrus_clouds", () -> {}, () -> {}); }
        static final RenderType TYPE = RenderType.create(
            "sencly_cirrus_clouds",
            DefaultVertexFormat.BLOCK,
            VertexFormat.Mode.QUADS,
            65536,
            false,
            false,
            RenderType.CompositeState.builder()
                .setShaderState(RENDERTYPE_TRANSLUCENT_SHADER)
                .setTextureState(new TextureStateShard(CIRRUS_TEX, true, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setLightmapState(LIGHTMAP)
                .setDepthTestState(NO_DEPTH_TEST)
                .setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL)
                .createCompositeState(false));
    }

    private OverworldCloudEffects() {
        super(Float.NaN, true, SkyType.NORMAL, false, false);
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 color, float sunHeight) {
        return color.multiply(sunHeight * 0.94F + 0.06F, sunHeight * 0.94F + 0.06F, sunHeight * 0.91F + 0.09F);
    }

    @Override
    public boolean isFoggyAt(int x, int z) {
        return false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void register(RegisterDimensionSpecialEffectsEvent event) {
        event.register(BuiltinDimensionTypes.OVERWORLD_EFFECTS, new OverworldCloudEffects());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void renderAfterSky(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || level.dimension() != Level.OVERWORLD) return;
        if (event.getCamera().getFluidInCamera() != FogType.NONE) return;

        CloudStatus mode = mc.options.getCloudsType();
        if (mode == CloudStatus.OFF) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float rain = Mth.clamp(level.getRainLevel(partial), 0.0f, 1.0f);
        float thunder = Mth.clamp(level.getThunderLevel(partial), 0.0f, 1.0f);
        double sunAngle = level.getSunAngle(partial);
        float sunX = (float) -Math.sin(sunAngle);
        float sunY = (float) Math.cos(sunAngle);
        float day = smoothstep(-0.10f, 0.24f, sunY);
        float night = 1.0f - day;
        // Sunset/sunrise warm band peaks right near the horizon
        float dusk = (float) Math.exp(-Math.pow((sunY - 0.01) / 0.16, 2.0)) * (1.0f - rain * 0.72f);
        float storm = Math.min(1.0f, rain * 0.78f + thunder * 0.35f);

        // Two-pole atmospheric color model (anti-solar sky-lit side vs sunward forward-scattered side):
        // Day: crisp alabaster-white + soft cool sky tint on anti-solar side
        // Dusk: luminous amber-gold toward sun, warm rose-peach mid-sky, twilight mauve-violet opposite sun
        // Night: delicate moonlit silver-indigo veil
        float coolR = Mth.lerp(day, 0.50f, 0.93f);
        float coolG = Mth.lerp(day, 0.58f, 0.96f);
        float coolB = Mth.lerp(day, 0.84f, 1.00f);

        float warmR = Mth.lerp(day, 0.62f, 1.00f);
        float warmG = Mth.lerp(day, 0.70f, 0.99f);
        float warmB = Mth.lerp(day, 0.94f, 0.98f);

        // Twilight gradient across the dome (mauve-rose away from sun -> blazing coral-gold toward sun)
        coolR = Mth.lerp(dusk * 0.80f, coolR, 0.74f);
        coolG = Mth.lerp(dusk * 0.80f, coolG, 0.56f);
        coolB = Mth.lerp(dusk * 0.80f, coolB, 0.76f);

        warmR = Mth.lerp(dusk * 0.92f, warmR, 1.00f);
        warmG = Mth.lerp(dusk * 0.92f, warmG, 0.70f);
        warmB = Mth.lerp(dusk * 0.92f, warmB, 0.44f);

        // Storm darkening
        float stormLum = Mth.lerp(day, 0.22f, 0.56f);
        coolR = Mth.lerp(storm, coolR, stormLum * 0.90f);
        coolG = Mth.lerp(storm, coolG, stormLum * 0.95f);
        coolB = Mth.lerp(storm, coolB, stormLum * 1.08f);
        warmR = Mth.lerp(storm, warmR, stormLum * 0.98f);
        warmG = Mth.lerp(storm, warmG, stormLum * 1.00f);
        warmB = Mth.lerp(storm, warmB, stormLum * 1.06f);

        // Sculpted vivid clouds by day & sunset; ultra-clean gossamer wisps at night so the cosmos shines cleanly
        float baseAlpha = Mth.lerp(day, 0.14f, 0.92f);
        baseAlpha = Math.max(baseAlpha, dusk * 0.88f);
        baseAlpha = Mth.lerp(rain, baseAlpha, Mth.lerp(day, 0.54f, 0.94f));

        Vec3 cam = event.getCamera().getPosition();
        double time = (level.getGameTime() % 240000L) + partial;
        var buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = event.getPoseStack();

        float oldFogStart = RenderSystem.getShaderFogStart();
        float oldFogEnd = RenderSystem.getShaderFogEnd();
        pose.pushPose();
        try {
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
            RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
            pose.mulPose(event.getModelViewMatrix());
            PoseStack.Pose mat = pose.last();
            VertexConsumer out = buffers.getBuffer(CloudPass.TYPE);

            // Lower sculpted altocumulus/cirrus deck
            drawCanopy(out, mat, cam.x, cam.z, 26.0f, 24.5f, 104.0f,
                138.0, time * 0.048, time * 0.020,
                sunX, sunY, dusk, coolR, coolG, coolB, warmR, warmG, warmB, baseAlpha);

            // Higher stratospheric cirrus veil in FANCY mode for genuine 3D parallax depth
            if (mode == CloudStatus.FANCY) {
                float uCoolR = Mth.lerp(0.22f, coolR, 0.90f);
                float uCoolG = Mth.lerp(0.22f, coolG, 0.93f);
                float uCoolB = Mth.lerp(0.22f, coolB, 1.00f);
                float uWarmR = Mth.lerp(0.20f, warmR, 1.00f);
                float uWarmG = Mth.lerp(0.20f, warmG, 0.88f);
                float uWarmB = Mth.lerp(0.20f, warmB, 0.78f);
                drawCanopy(out, mat, cam.x, cam.z, 36.0f, 32.5f, 108.0f,
                    210.0, -time * 0.026 + 74.0, time * 0.028 + 132.0,
                    sunX, sunY, dusk * 0.85f, uCoolR, uCoolG, uCoolB, uWarmR, uWarmG, uWarmB,
                    baseAlpha * (0.44f + 0.08f * night));
            }
            buffers.endBatch(CloudPass.TYPE);
        } finally {
            RenderSystem.setShaderFogStart(oldFogStart);
            RenderSystem.setShaderFogEnd(oldFogEnd);
            pose.popPose();
        }
    }

    private static void drawCanopy(VertexConsumer out, PoseStack.Pose mat,
                                   double camX, double camZ,
                                   float apexY, float domeDrop, float radius,
                                   double tileScale, double driftX, double driftZ,
                                   float sunX, float sunY, float dusk,
                                   float coolR, float coolG, float coolB,
                                   float warmR, float warmG, float warmB,
                                   float layerAlpha) {
        if (layerAlpha <= 0.01f) return;

        // 0.10x stratosphere parallax so clouds glide majestically overhead
        double baseU = (camX * 0.10 + driftX) / tileScale;
        double baseV = (camZ * 0.10 + driftZ) / tileScale;
        baseU -= Math.floor(baseU);
        baseV -= Math.floor(baseV);

        for (int ri = 0; ri < RINGS - 1; ri++) {
            float f0 = RING_FRAC[ri], f1 = RING_FRAC[ri + 1];
            float r0 = f0 * radius, r1 = f1 * radius;
            float y0 = apexY - f0 * f0 * domeDrop;
            float y1 = apexY - f1 * f1 * domeDrop;
            int a0 = Mth.clamp((int) (layerAlpha * RING_ALPHA[ri] * 255f), 0, 255);
            int a1 = Mth.clamp((int) (layerAlpha * RING_ALPHA[ri + 1] * 255f), 0, 255);
            if (a0 == 0 && a1 == 0) continue;

            for (int si = 0; si < SECTORS; si++) {
                float c0 = COS[si], s0 = SIN[si];
                float c1 = COS[si + 1], s1 = SIN[si + 1];

                float x00 = c0 * r0, z00 = s0 * r0;
                float x10 = c1 * r0, z10 = s1 * r0;
                float x11 = c1 * r1, z11 = s1 * r1;
                float x01 = c0 * r1, z01 = s0 * r1;

                float u00 = (float) (baseU + x00 / tileScale), v00 = (float) (baseV + z00 / tileScale);
                float u10 = (float) (baseU + x10 / tileScale), v10 = (float) (baseV + z10 / tileScale);
                float u11 = (float) (baseU + x11 / tileScale), v11 = (float) (baseV + z11 / tileScale);
                float u01 = (float) (baseU + x01 / tileScale), v01 = (float) (baseV + z01 / tileScale);

                emitLit(out, mat, x00, y0, z00, u00, v00, a0, sunX, sunY, dusk, coolR, coolG, coolB, warmR, warmG, warmB);
                emitLit(out, mat, x10, y0, z10, u10, v10, a0, sunX, sunY, dusk, coolR, coolG, coolB, warmR, warmG, warmB);
                emitLit(out, mat, x11, y1, z11, u11, v11, a1, sunX, sunY, dusk, coolR, coolG, coolB, warmR, warmG, warmB);
                emitLit(out, mat, x01, y1, z01, u01, v01, a1, sunX, sunY, dusk, coolR, coolG, coolB, warmR, warmG, warmB);
            }
        }
    }

    private static void emitLit(VertexConsumer out, PoseStack.Pose mat,
                                float x, float y, float z, float u, float v, int a,
                                float sunX, float sunY, float dusk,
                                float coolR, float coolG, float coolB,
                                float warmR, float warmG, float warmB) {
        float invLen = 1.0f / (float) Math.sqrt(x * x + y * y + z * z + 1e-4f);
        float sunAlign = Mth.clamp((x * sunX + y * sunY) * invLen, -1.0f, 1.0f);
        float hemi = 0.5f + 0.5f * sunAlign;
        float forward = Math.max(0.0f, sunAlign);
        float mie = forward * forward * forward;

        // Smooth solar gradient + bright golden forward-scatter halo near sunrise/sunset
        float warmMix = Mth.clamp(hemi * 0.72f + mie * 0.48f, 0.0f, 1.0f);
        float rf = Mth.lerp(warmMix, coolR, warmR) + mie * dusk * 0.14f;
        float gf = Mth.lerp(warmMix, coolG, warmG) + mie * dusk * 0.10f;
        float bf = Mth.lerp(warmMix, coolB, warmB) + mie * dusk * 0.04f;

        int r = Mth.clamp((int) (rf * 255f), 0, 255);
        int g = Mth.clamp((int) (gf * 255f), 0, 255);
        int b = Mth.clamp((int) (bf * 255f), 0, 255);

        out.addVertex(mat, x, y, z)
            .setColor(r, g, b, a)
            .setUv(u, v)
            .setLight(LightTexture.FULL_BRIGHT)
            .setNormal(mat, 0.0f, 1.0f, 0.0f);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }
}
