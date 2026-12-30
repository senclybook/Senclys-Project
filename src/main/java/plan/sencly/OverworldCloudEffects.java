package plan.sencly;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.reflect.Method;
import java.util.function.Consumer;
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
 * Pure client-side, zero-Mixin Overworld cloud system compatible with Vanilla, Sodium, and Iris:
 * 1. Registers Overworld {@link DimensionSpecialEffects} with {@code cloudLevel = Float.NaN} so blocky vanilla clouds stay off.
 * 2. Automatically yields when an Iris shaderpack is active (so {@code Sencly-Aero-Shaders}'s GLSL raymarched 3D
 *    volumetric clouds render without double-cloud overlap).
 * 3. In shader-off mode, renders a genuine multi-slice 3D parallax Perlin-Worley cumulus stack (6 altitude slices in
 *    FANCY, 3 in FAST) with sunlit alabaster crowns, skylight-blue shadowed undersides, solar Mie silver-lining rims,
 *    and a separate stratospheric ice-crystal cirrus canopy.
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class OverworldCloudEffects extends DimensionSpecialEffects {
    private static final ResourceLocation CUMULUS_TEX =
        ResourceLocation.fromNamespaceAndPath("sencly", "textures/sky/cumulus_volume.png");
    private static final ResourceLocation CIRRUS_TEX =
        ResourceLocation.fromNamespaceAndPath("sencly", "textures/sky/cirrus_clouds.png");

    private static final int RINGS = 11;
    private static final int SECTORS = 48;
    private static final float[] RING_FRAC = { 0.00f, 0.09f, 0.19f, 0.30f, 0.42f, 0.54f, 0.66f, 0.77f, 0.87f, 0.95f, 1.00f };
    private static final float[] RING_ALPHA = { 1.00f, 1.00f, 0.99f, 0.97f, 0.91f, 0.80f, 0.64f, 0.42f, 0.20f, 0.06f, 0.00f };
    private static final float[] COS = new float[SECTORS + 1];
    private static final float[] SIN = new float[SECTORS + 1];
    static {
        for (int i = 0; i <= SECTORS; i++) {
            double a = Math.TAU * i / SECTORS;
            COS[i] = (float) Math.cos(a);
            SIN[i] = (float) Math.sin(a);
        }
    }

    private static volatile boolean irisChecked;
    private static Object irisInstance;
    private static Method irisInUse;

    private static boolean isIrisShaderActive() {
        if (!irisChecked) {
            irisChecked = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisInstance = api.getMethod("getInstance").invoke(null);
                irisInUse = api.getMethod("isShaderPackInUse");
            } catch (Throwable ignored) {
                irisInstance = null;
                irisInUse = null;
            }
        }
        if (irisInstance == null || irisInUse == null) return false;
        try {
            return Boolean.TRUE.equals(irisInUse.invoke(irisInstance));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final class CloudPass extends RenderStateShard {
        private CloudPass() { super("sencly_volumetric_clouds", () -> {}, () -> {}); }
        static final RenderType CUMULUS = build("sencly_cumulus_volume", CUMULUS_TEX);
        static final RenderType CIRRUS = build("sencly_cirrus_clouds", CIRRUS_TEX);

        private static RenderType build(String name, ResourceLocation tex) {
            return RenderType.create(
                name,
                DefaultVertexFormat.BLOCK,
                VertexFormat.Mode.QUADS,
                65536,
                false,
                false,
                RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_TRANSLUCENT_SHADER)
                    .setTextureState(new TextureStateShard(tex, true, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setLightmapState(LIGHTMAP)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));
        }
    }

    // Flush immediately inside AFTER_SKY while RenderSystem's ModelViewMatrix is still Identity,
    // bypassing Iris's FullyBufferedMultiBufferSource whose endBatch(RenderType) is a no-op.
    private static void drawNow(RenderType type, Consumer<VertexConsumer> emit) {
        var buf = Tesselator.getInstance().begin(type.mode(), type.format());
        emit.accept(buf);
        var mesh = buf.build();
        if (mesh != null) type.draw(mesh);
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
        if (isIrisShaderActive()) return;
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
        float dusk = (float) Math.exp(-Math.pow((sunY - 0.02) / 0.15, 2.0)) * (1.0f - rain * 0.75f);
        float storm = Math.min(1.0f, rain * 0.78f + thunder * 0.35f);

        // Two-pole volumetric lighting palette:
        // - Sunlit top/crown: crisp snow-ivory by day, blazing golden-peach at sunset, pale moon-silver at night
        // - Shadowed cloud underside: airy cerulean skylight blue by day, warm rose-plum at sunset, deep slate at night
        float topR = Mth.lerp(day, 0.56f, 1.00f);
        float topG = Mth.lerp(day, 0.66f, 0.995f);
        float topB = Mth.lerp(day, 0.88f, 0.985f);

        float botR = Mth.lerp(day, 0.34f, 0.71f);
        float botG = Mth.lerp(day, 0.42f, 0.80f);
        float botB = Mth.lerp(day, 0.64f, 0.95f);

        // Sunset & sunrise vivid under-illumination (golden solar rim, rose-mauve anti-solar shadow)
        topR = Mth.lerp(dusk * 0.92f, topR, 1.00f);
        topG = Mth.lerp(dusk * 0.92f, topG, 0.76f);
        topB = Mth.lerp(dusk * 0.92f, topB, 0.50f);

        botR = Mth.lerp(dusk * 0.84f, botR, 0.62f);
        botG = Mth.lerp(dusk * 0.84f, botG, 0.44f);
        botB = Mth.lerp(dusk * 0.84f, botB, 0.60f);

        // Storm darkening
        float stormTop = Mth.lerp(day, 0.24f, 0.62f);
        float stormBot = Mth.lerp(day, 0.14f, 0.38f);
        topR = Mth.lerp(storm, topR, stormTop * 0.92f);
        topG = Mth.lerp(storm, topG, stormTop * 0.96f);
        topB = Mth.lerp(storm, topB, stormTop * 1.05f);
        botR = Mth.lerp(storm, botR, stormBot * 0.88f);
        botG = Mth.lerp(storm, botG, stormBot * 0.94f);
        botB = Mth.lerp(storm, botB, stormBot * 1.08f);

        // Crisp cumulus by day & sunset; ultra-clean wisps at night so ringed giant & nebula stay crystal-clear
        float deckAlpha = Mth.lerp(day, 0.10f, 0.92f);
        deckAlpha = Math.max(deckAlpha, dusk * 0.86f);
        deckAlpha = Mth.lerp(rain, deckAlpha, Mth.lerp(day, 0.46f, 0.94f));

        Vec3 cam = event.getCamera().getPosition();
        double time = (level.getGameTime() % 240000L) + partial;
        PoseStack pose = event.getPoseStack();

        float oldFogStart = RenderSystem.getShaderFogStart();
        float oldFogEnd = RenderSystem.getShaderFogEnd();
        pose.pushPose();
        try {
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
            RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
            pose.mulPose(event.getModelViewMatrix());
            PoseStack.Pose mat = pose.last();

            // 1) Farthest: high stratospheric ice-crystal cirrus ribbons (drawn behind cumulus deck)
            if (mode == CloudStatus.FANCY) {
                float cR = Mth.lerp(0.25f, topR, 0.96f);
                float cG = Mth.lerp(0.25f, topG, 0.98f);
                float cB = Mth.lerp(0.25f, topB, 1.00f);
                float cCoolR = Mth.lerp(0.45f, botR, cR);
                float cCoolG = Mth.lerp(0.45f, botG, cG);
                float cCoolB = Mth.lerp(0.45f, botB, cB);
                float cirrusAlpha = Math.min(0.75f, deckAlpha * (0.48f + 0.14f * night));
                drawNow(CloudPass.CIRRUS, cirrusOut -> drawCanopy(cirrusOut, mat, cam.x, cam.z, 44.0f, 38.0f, 118.0f,
                    225.0, -time * 0.022 + 54.0, time * 0.024 + 118.0,
                    sunX, sunY, dusk * 0.88f, cCoolR, cCoolG, cCoolB, cR, cG, cB, cirrusAlpha));
            }

            // 2) Multi-slice 3D volumetric cumulus stack (far-to-near: top sunlit crown -> shadowed base belly)
            int slices = mode == CloudStatus.FANCY ? 6 : 3;
            double driftX = time * 0.044;
            double driftZ = time * 0.018;
            float baseApex = 20.5f;
            float thickness = 8.4f;
            float finalBotR = botR, finalBotG = botG, finalBotB = botB;
            float finalTopR = topR, finalTopG = topG, finalTopB = topB;
            float finalDeckAlpha = deckAlpha;
            drawNow(CloudPass.CUMULUS, cumOut -> {
                for (int i = slices - 1; i >= 0; i--) {
                    float h = slices == 1 ? 0.5f : (float) i / (float) (slices - 1);
                    // Vertical dome altitude creates genuine 3D parallax silhouettes when looking across the sky
                    float apexY = baseApex + h * thickness;
                    float domeDrop = apexY - 1.4f;
                    // Subtle sunward volumetric lean + tapering crown scale gives billowing 3D cauliflower turrets
                    double sliceTile = 152.0 - h * 5.5;
                    double sunShiftX = sunX * h * 1.45;
                    double sunShiftZ = 0.25 * h;

                    // Vertical light attenuation: shadowed cool base (h=0) -> blazing sunlit alabaster crown (h=1)
                    float vLit = smoothstep(0.0f, 1.0f, h);
                    float sliceCoolR = Mth.lerp(vLit * 0.78f, finalBotR, finalTopR);
                    float sliceCoolG = Mth.lerp(vLit * 0.78f, finalBotG, finalTopG);
                    float sliceCoolB = Mth.lerp(vLit * 0.78f, finalBotB, finalTopB);

                    float sliceWarmR = Mth.lerp(0.32f + vLit * 0.68f, finalBotR, finalTopR);
                    float sliceWarmG = Mth.lerp(0.32f + vLit * 0.68f, finalBotG, finalTopG);
                    float sliceWarmB = Mth.lerp(0.32f + vLit * 0.68f, finalBotB, finalTopB);

                    // Per-slice density weight: full core in lower-mid body, feathery translucent crown turrets
                    float densityProfile = 0.44f + 0.16f * (float) Math.sin(h * Math.PI);
                    if (slices == 3) densityProfile *= 1.42f;
                    float sliceAlpha = Mth.clamp(finalDeckAlpha * densityProfile, 0.0f, 0.88f);

                    drawCanopy(cumOut, mat, cam.x, cam.z, apexY, domeDrop, 112.0f,
                        sliceTile, driftX + sunShiftX, driftZ + sunShiftZ,
                        sunX, sunY, dusk * (0.65f + 0.35f * vLit),
                        sliceCoolR, sliceCoolG, sliceCoolB, sliceWarmR, sliceWarmG, sliceWarmB, sliceAlpha);
                }
            });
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

        double baseU = (camX * 0.095 + driftX) / tileScale;
        double baseV = (camZ * 0.095 + driftZ) / tileScale;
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
        float mie = forward * forward * forward * forward;

        float warmMix = Mth.clamp(hemi * 0.68f + mie * 0.56f, 0.0f, 1.0f);
        float rf = Mth.lerp(warmMix, coolR, warmR) + mie * (0.08f + dusk * 0.18f);
        float gf = Mth.lerp(warmMix, coolG, warmG) + mie * (0.08f + dusk * 0.11f);
        float bf = Mth.lerp(warmMix, coolB, warmB) + mie * (0.07f + dusk * 0.03f);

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
