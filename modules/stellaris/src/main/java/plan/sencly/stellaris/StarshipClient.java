package plan.sencly.stellaris;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import plan.sencly.DysonMath;

/**
 * Client-side No Man's Sky spaceflight suite (zero mixins, Embeddium-safe):
 * - Pitch-black deep-space DimensionSpecialEffects for sencly_stellaris:star_space
 * - 3D multi-part StarshipEntity renderer with banking roll, swept wings & glowing thrusters
 * - 3D starfield, blazing central Sun with live orbiting 3D Dyson Swarm Solar Sail Ring, and 5 shaded 3D planets
 * - Pulse Drive 3D warp-tunnel streaks, FOV surge, onboard mining laser & Space Warper hyperdrive jump
 * - First-person sci-fi cockpit HUD with 3D-to-2D projected planet diamond markers & ETA telemetry
 */
public final class StarshipClient {
    private StarshipClient() {}

    static final KeyMapping KEY_PULSE = new KeyMapping(
        "key.sencly_stellaris.pulse_drive",
        InputConstants.Type.KEYSYM,
        InputConstants.KEY_G,
        "key.categories.sencly"
    );

    static final KeyMapping KEY_WARP = new KeyMapping(
        "key.sencly_stellaris.warp_jump",
        InputConstants.Type.KEYSYM,
        InputConstants.KEY_B,
        "key.categories.sencly"
    );

    private static final float[][] STAR_DIRS = buildStarDirs();
    private static final int[] STAR_COLORS = buildStarColors();
    private static final float[] STREAK_OFFSETS = buildStreakOffsets();

    private static float[][] buildStarDirs() {
        Random rng = new Random(0x5E4C7A2B11L);
        float[][] dirs = new float[260][3];
        for (int i = 0; i < dirs.length; i++) {
            double u = rng.nextDouble() * 2.0 - 1.0;
            double phi = rng.nextDouble() * Math.PI * 2.0;
            double s = Math.sqrt(Math.max(0.0, 1.0 - u * u));
            dirs[i][0] = (float) (s * Math.cos(phi));
            dirs[i][1] = (float) u;
            dirs[i][2] = (float) (s * Math.sin(phi));
        }
        return dirs;
    }

    private static int[] buildStarColors() {
        Random rng = new Random(0x91FA3302L);
        int[] pal = {0xFFFFFF, 0xD8ECFF, 0xFFE8C8, 0xA8D8FF, 0xDFC8FF};
        int[] out = new int[260];
        for (int i = 0; i < out.length; i++) out[i] = pal[rng.nextInt(pal.length)];
        return out;
    }

    private static float[] buildStreakOffsets() {
        Random rng = new Random(0x44BEEF11L);
        float[] out = new float[72 * 3];
        for (int i = 0; i < 72; i++) {
            double ang = rng.nextDouble() * Math.PI * 2.0;
            double rad = 3.2 + rng.nextDouble() * 14.0;
            out[i * 3] = (float) (Math.cos(ang) * rad);
            out[i * 3 + 1] = (float) (Math.sin(ang) * rad);
            out[i * 3 + 2] = (float) (rng.nextDouble() * 48.0);
        }
        return out;
    }

    @EventBusSubscriber(modid = "sencly_stellaris", value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent
        public static void registerKeys(RegisterKeyMappingsEvent event) {
            event.register(KEY_PULSE);
            event.register(KEY_WARP);
        }

        @SubscribeEvent
        public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(StarshipEntity.TYPE.get(), StarshipRenderer::new);
        }

        @SubscribeEvent
        public static void registerDimEffects(RegisterDimensionSpecialEffectsEvent event) {
            event.register(ResourceLocation.parse(StarspaceMath.STAR_SPACE_ID), new StarSpaceEffects());
        }
    }

    /** Pitch-black zero-fog deep space sky effects for sencly_stellaris:star_space. */
    private static final class StarSpaceEffects extends DimensionSpecialEffects {
        StarSpaceEffects() {
            super(Float.NaN, false, SkyType.NONE, false, true);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 color, float sunHeight) {
            return new Vec3(0.008, 0.012, 0.028);
        }

        @Override
        public boolean isFoggyAt(int x, int z) {
            return false;
        }
    }

    /** Larger, smoother sci-fi starfighter mesh: flat-colour hull, swept layered wings, open cockpit and glowing twin engines. */
    private static final class StarshipRenderer extends EntityRenderer<StarshipEntity> {
        private static final Block HULL = Blocks.WHITE_CONCRETE;
        private static final Block ARMOR = Blocks.LIGHT_GRAY_CONCRETE;
        private static final Block DARK = Blocks.BLACK_CONCRETE;
        private static final Block TRIM = Blocks.ORANGE_CONCRETE;
        private static final Block ACCENT = Blocks.CYAN_CONCRETE;
        private static final Block CANOPY = Blocks.LIGHT_BLUE_STAINED_GLASS;
        private static final Block ENGINE = Blocks.SEA_LANTERN;
        private static final Block PULSE_GLOW = Blocks.LIGHT_BLUE_CONCRETE;
        private static final Block NAV_RED = Blocks.RED_CONCRETE;
        private static final Block NAV_GREEN = Blocks.LIME_CONCRETE;
        private static final float SCALE = 1.15f;

        StarshipRenderer(EntityRendererProvider.Context ctx) {
            super(ctx);
            this.shadowRadius = 2.6f;
        }

        @Override
        public ResourceLocation getTextureLocation(StarshipEntity entity) {
            return ResourceLocation.parse("minecraft:textures/block/white_concrete.png");
        }

        @Override
        public void render(StarshipEntity ship, float yaw, float partialTick, PoseStack pose,
                           MultiBufferSource buf, int packedLight) {
            var mc = Minecraft.getInstance();
            boolean localFirstPerson = mc.player != null && mc.player.getVehicle() == ship
                && mc.options.getCameraType().isFirstPerson();
            float smoothYaw = Mth.lerp(partialTick, ship.yRotO, ship.getYRot());
            float smoothPitch = Mth.lerp(partialTick, ship.xRotO, ship.getXRot());
            float roll = ship.getRollDegrees();
            int light = ship.isInStarSpace() ? LightTexture.FULL_BRIGHT : packedLight;

            if (localFirstPerson) {
                // Camera-space cockpit frame: anchored to the pilot's view (not the rolling hull), so it stays a slim
                // lower-screen coaming and can never swing a huge dark plate across the centre of the screen.
                pose.pushPose();
                float shipRad = (float) Math.toRadians(smoothYaw);
                pose.translate(-Mth.sin(shipRad) * 0.32, 2.84, Mth.cos(shipRad) * 0.32);
                pose.mulPose(Axis.YP.rotationDegrees(-mc.player.getYRot()));
                pose.mulPose(Axis.XP.rotationDegrees(mc.player.getXRot()));
                part(mc, pose, buf, DARK, 0.0f, -0.46f, 1.10f, 0.95f, 0.09f, 0.34f, light);
                part(mc, pose, buf, TRIM, 0.0f, -0.44f, 1.28f, 0.46f, 0.06f, 0.13f, ACCENT_LIGHT);
                for (int s : new int[]{-1, 1}) {
                    partRot(mc, pose, buf, DARK, s * 0.55f, -0.30f, 0.82f, 0.07f, 0.15f, 1.05f, light, 0, 0, 0);
                    part(mc, pose, buf, ACCENT, s * 0.54f, -0.21f, 1.02f, 0.05f, 0.04f, 0.28f, ACCENT_LIGHT);
                    partRot(mc, pose, buf, HULL, s * 1.12f, -0.70f, 1.02f, 0.92f, 0.075f, 0.52f, light, s * 14f, 0, 0);
                    part(mc, pose, buf, ACCENT, s * 0.90f, -0.65f, 1.22f, 0.11f, 0.045f, 0.36f, ACCENT_LIGHT);
                    partRot(mc, pose, buf, TRIM, s * 1.55f, -0.71f, 0.92f, 0.30f, 0.06f, 0.28f, light, s * 14f, 0, 0);
                }
                partRot(mc, pose, buf, ARMOR, 0.0f, -1.06f, 2.75f, 0.58f, 0.13f, 0.88f, light, 0, 0, 0);
                partRot(mc, pose, buf, TRIM, 0.0f, -1.08f, 3.28f, 0.30f, 0.09f, 0.42f, light, 0, 0, 0);
                pose.popPose();
                super.render(ship, yaw, partialTick, pose, buf, packedLight);
                return;
            }
            pose.pushPose();
            pose.translate(0.0, 0.55, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(-smoothYaw));
            pose.mulPose(Axis.XP.rotationDegrees(smoothPitch));
            pose.mulPose(Axis.ZP.rotationDegrees(roll));
            pose.scale(SCALE, SCALE, SCALE);
            // Central fuselage: layered white/grey hull with a dark spine and orange nose trim.
            part(mc, pose, buf, HULL, 0.0f, 0.0f, 0.15f, 1.28f, 0.62f, 3.45f, light);
            part(mc, pose, buf, ARMOR, 0.0f, 0.30f, -0.25f, 0.94f, 0.26f, 2.55f, light);
            part(mc, pose, buf, DARK, 0.0f, 0.44f, -0.75f, 0.52f, 0.22f, 1.85f, light);
            part(mc, pose, buf, ACCENT, 0.0f, 0.56f, -0.10f, 0.07f, 0.045f, 1.85f, ACCENT_LIGHT);
            // Tapered nose + orange/cyan tip
            partRot(mc, pose, buf, ARMOR, 0.0f, -0.02f, 2.25f, 0.94f, 0.46f, 1.45f, light, 0, 0, 0);
            partRot(mc, pose, buf, HULL, 0.0f, 0.01f, 3.05f, 0.62f, 0.32f, 0.95f, light, 0, 0, 0);
            partRot(mc, pose, buf, TRIM, 0.0f, 0.0f, 3.62f, 0.30f, 0.20f, 0.46f, light, 0, 0, 0);
            // Open cockpit: dark tub, side rails, orange-trimmed backrest and a swept windshield.
            part(mc, pose, buf, DARK, 0.0f, 0.38f, 0.36f, 0.92f, 0.24f, 1.55f, light);
            part(mc, pose, buf, DARK, 0.0f, 0.66f, -0.05f, 0.78f, 0.52f, 0.16f, light);
            part(mc, pose, buf, TRIM, 0.0f, 0.95f, -0.05f, 0.40f, 0.12f, 0.14f, light);
            for (int s : new int[]{-1, 1}) part(mc, pose, buf, ARMOR, s * 0.51f, 0.49f, 0.55f, 0.09f, 0.24f, 1.35f, light);
            partRot(mc, pose, buf, CANOPY, 0.0f, 0.70f, 1.38f, 0.94f, 0.42f, 0.10f, LightTexture.FULL_BRIGHT, -24f, 0, 0);
            partRot(mc, pose, buf, DARK, 0.0f, 0.50f, 1.24f, 0.98f, 0.12f, 0.22f, light, 0, 0, 0);
            // Swept layered delta wings with cyan leading-edge accents and vertical winglets.
            for (int s : new int[]{-1, 1}) {
                partRot(mc, pose, buf, ARMOR, s * 1.38f, -0.09f, -0.10f, 1.45f, 0.16f, 2.05f, light, s * 14f, 0, 0);
                partRot(mc, pose, buf, HULL, s * 2.52f, -0.05f, -0.62f, 1.50f, 0.15f, 1.50f, light, s * 18f, 0, s * 3f);
                partRot(mc, pose, buf, TRIM, s * 3.42f, 0.00f, -1.12f, 0.86f, 0.14f, 0.92f, light, s * 22f, 0, 0);
                partRot(mc, pose, buf, ACCENT, s * 3.86f, 0.00f, -1.38f, 0.48f, 0.10f, 0.42f, ACCENT_LIGHT, s * 22f, 0, 0);
                partRot(mc, pose, buf, HULL, s * 3.86f, 0.38f, -1.30f, 0.10f, 0.68f, 0.78f, light, s * 22f, 0, s * 10f);
                part(mc, pose, buf, s < 0 ? NAV_RED : NAV_GREEN, s * 3.88f, 0.13f, -1.42f, 0.13f, 0.12f, 0.13f, LightTexture.FULL_BRIGHT);
                // Twin rear engine nacelles + cyan thrust nozzles / afterburner flare
                part(mc, pose, buf, DARK, s * 0.86f, 0.02f, -1.78f, 0.62f, 0.58f, 1.70f, light);
                part(mc, pose, buf, ARMOR, s * 0.86f, 0.02f, -0.98f, 0.70f, 0.48f, 0.30f, light);
                part(mc, pose, buf, ACCENT, s * 0.86f, 0.02f, -0.80f, 0.46f, 0.30f, 0.12f, ACCENT_LIGHT);
                Block flame = ship.isPulseActive() ? PULSE_GLOW : ENGINE;
                float flare = ship.isPulseActive() ? 1.15f : (ship.getDisplaySpeed() > 2.0f ? 0.55f : 0.20f);
                part(mc, pose, buf, ENGINE, s * 0.86f, 0.02f, -2.72f, 0.46f, 0.46f, 0.24f, LightTexture.FULL_BRIGHT);
                part(mc, pose, buf, flame, s * 0.86f, 0.02f, -2.90f - flare * 0.42f,
                    0.34f, 0.34f, flare, LightTexture.FULL_BRIGHT);
                // Canted tail stabilisers
                partRot(mc, pose, buf, ARMOR, s * 1.28f, 0.54f, -1.85f, 0.12f, 0.74f, 0.95f, light, s * 8f, 0, s * 22f);
                partRot(mc, pose, buf, TRIM, s * 1.38f, 0.94f, -1.93f, 0.10f, 0.28f, 0.62f, light, s * 8f, 0, s * 22f);
            }
            // Central vertical tail fin + amber beacon
            partRot(mc, pose, buf, ARMOR, 0.0f, 0.72f, -1.62f, 0.15f, 0.95f, 1.30f, light, 0, 0, 0);
            partRot(mc, pose, buf, TRIM, 0.0f, 1.18f, -1.78f, 0.11f, 0.35f, 0.86f, light, 0, 0, 0);
            part(mc, pose, buf, NAV_RED, 0.0f, 1.43f, -1.55f, 0.12f, 0.12f, 0.12f, LightTexture.FULL_BRIGHT);
            pose.popPose();
            // Name tags are drawn by super.render; call it LAST so the hull can never paint over the player's ship name.
            super.render(ship, yaw, partialTick, pose, buf, packedLight);
        }

        private static final int ACCENT_LIGHT = LightTexture.FULL_BRIGHT;

        private static void part(Minecraft mc, PoseStack pose, MultiBufferSource buf, Block block,
                                 float x, float y, float z, float sx, float sy, float sz, int light) {
            partRot(mc, pose, buf, block, x, y, z, sx, sy, sz, light, 0, 0, 0);
        }

        private static void partRot(Minecraft mc, PoseStack pose, MultiBufferSource buf, Block block,
                                    float x, float y, float z, float sx, float sy, float sz, int light,
                                    float yawDeg, float pitchDeg, float rollDeg) {
            pose.pushPose();
            pose.translate(x, y, z);
            if (yawDeg != 0) pose.mulPose(Axis.YP.rotationDegrees(yawDeg));
            if (pitchDeg != 0) pose.mulPose(Axis.XP.rotationDegrees(pitchDeg));
            if (rollDeg != 0) pose.mulPose(Axis.ZP.rotationDegrees(rollDeg));
            pose.scale(sx, sy, sz);
            pose.translate(-0.5f, -0.5f, -0.5f);
            mc.getBlockRenderer().renderSingleBlock(block.defaultBlockState(), pose, buf, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    @EventBusSubscriber(modid = "sencly_stellaris", value = Dist.CLIENT)
    public static final class GameEvents {
        private static float pulseFovBoost = 0.0f;
        private static int clientLaserTick = 0;

        // A normal key release does not clear KeyMapping's click counter. Never replay
        // old clicks after boarding, closing a screen, or crossing into star space.
        // A client entity belongs to one level. Use identity, not its reusable numeric ID.
        private static Object lastWarpSeat;

        static boolean pollWarp(Object seat) {
            boolean clicked = false;
            while (KEY_WARP.consumeClick()) clicked = true;
            boolean sameSeat = seat != null && seat == lastWarpSeat;
            lastWarpSeat = seat;
            return sameSeat && clicked;
        }

        static int targetCardY(int width, int height) {
            return targetCardY(width, height, 168, 198);
        }

        static int targetCardY(int width, int height, int leftW, int rightW) {
            // Leave eight pixels between the two lower cards, or move the target under the header.
            return width - (rightW + 10) < 10 + leftW + 8 ? 32 : height - 76;
        }

        @SubscribeEvent
        public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            StarshipNet.resetClient();
            pulseFovBoost = 0.0f;
            clientLaserTick = 0;
            lastWarpSeat = null;
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            var mc = Minecraft.getInstance();
            boolean warp = pollWarp(mc.player != null && mc.level != null && mc.screen == null
                && mc.player.getVehicle() instanceof StarshipEntity current && current.isInStarSpace() ? current : null);
            if (mc.player == null || mc.level == null) return;
            if (!(mc.player.getVehicle() instanceof StarshipEntity ship)) {
                pulseFovBoost = Mth.lerp(0.18f, pulseFovBoost, 0.0f);
                return;
            }
            float targetBoost = ship.isPulseActive() ? 16.0f : 0.0f;
            pulseFovBoost = Mth.lerp(0.15f, pulseFovBoost, targetBoost);

            if (mc.screen != null) return;
            byte fwd = (byte) ((mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0));
            byte strafe = (byte) ((mc.options.keyRight.isDown() ? 1 : 0) - (mc.options.keyLeft.isDown() ? 1 : 0));
            byte vert = (byte) ((mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keySprint.isDown() ? 1 : 0));
            boolean pulse = KEY_PULSE.isDown()
                || (ship.isInStarSpace() && mc.options.keyUp.isDown() && mc.options.keyJump.isDown());

            PacketDistributor.sendToServer(new StarshipNet.ControlInput(
                ship.getId(), fwd, strafe, vert, pulse, mc.player.getYRot(), mc.player.getXRot()
            ));

            if (ship.isInStarSpace()) {
                if (mc.options.keyAttack.isDown()) {
                    if (clientLaserTick++ % 4 == 0) {
                        PacketDistributor.sendToServer(new StarshipNet.StarshipAction(
                            ship.getId(), StarshipNet.ACTION_MINING_LASER));
                    }
                } else {
                    clientLaserTick = 0;
                }
                if (warp) {
                    PacketDistributor.sendToServer(new StarshipNet.StarshipAction(
                        ship.getId(), StarshipNet.ACTION_WARP_JUMP));
                }
            }
        }

        @SubscribeEvent
        public static void onComputeFov(ViewportEvent.ComputeFov event) {
            if (pulseFovBoost > 0.05f) {
                event.setFOV(event.getFOV() + pulseFovBoost);
            }
        }

        @SubscribeEvent
        public static void onRenderWorld(RenderLevelStageEvent event) {
            var mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            boolean inSpace = mc.level.dimension().equals(StarshipEntity.STAR_SPACE_KEY);
            StarshipEntity ship = mc.player.getVehicle() instanceof StarshipEntity s ? s : null;

            if (inSpace && event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
                renderStarSystem(event, mc);
            }
            if (ship != null && event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
                if (ship.isPulseActive()) {
                    renderPulseStreaks(event, mc, ship, 0.45f, 0.92f, 1.0f);
                } else if (ship.getReentryTicks() > 0) {
                    renderPulseStreaks(event, mc, ship, 1.0f, 0.52f, 0.14f);
                } else if (!inSpace && ship.getY() > StarspaceMath.ATMO_FADE_START) {
                    float f = (float) StarspaceMath.atmosphereFactor(ship.getY());
                    if (f > 0.25f) renderPulseStreaks(event, mc, ship, 0.72f, 0.88f, 1.0f);
                }
            }
        }

        private static void renderStarSystem(RenderLevelStageEvent event, Minecraft mc) {
            Camera cam = event.getCamera();
            Vec3 camPos = cam.getPosition();
            var source = mc.renderBuffers().bufferSource();
            PoseStack pose = event.getPoseStack();
            // Stage.AFTER_SKY runs before LevelRenderer pushes frustumMatrix onto RenderSystem.getModelViewStack(),
            // so we MUST apply event.getModelViewMatrix() here to rotate the 3D star system into camera view space!
            pose.pushPose();
            pose.mulPose(event.getModelViewMatrix());
            try {
                renderStarSystemInternal(pose, camPos, source);
            } finally {
                pose.popPose();
            }
        }

        private static void renderStarSystemInternal(PoseStack pose, Vec3 camPos, MultiBufferSource.BufferSource source) {
            // 1. Deep 360-degree starfield anchored far behind the Sun & Dyson Sphere (never clips through megastructure)
            var quads = source.getBuffer(RenderType.debugQuads());
            PoseStack.Pose p = pose.last();
            for (int i = 0; i < STAR_DIRS.length; i++) {
                float dx = STAR_DIRS[i][0], dy = STAR_DIRS[i][1], dz = STAR_DIRS[i][2];
                float d = 205.0f;
                float cx = dx * d, cy = dy * d, cz = dz * d;
                float sz = (i % 9 == 0) ? 1.05f : 0.56f;
                // Orthonormal billboard basis
                float ux = -dz, uy = 0.0f, uz = dx;
                float ul = (float) Math.hypot(ux, uz);
                if (ul < 0.01f) { ux = 1; uz = 0; } else { ux /= ul; uz /= ul; }
                float vx = -dy * uz, vy = dx * uz - dz * ux, vz = dy * ux;
                int col = STAR_COLORS[i];
                float r = ((col >> 16) & 255) / 255f, g = ((col >> 8) & 255) / 255f, b = (col & 255) / 255f;
                quad(quads, p,
                    cx - ux * sz - vx * sz, cy - uy * sz - vy * sz, cz - uz * sz - vz * sz,
                    cx + ux * sz - vx * sz, cy + uy * sz - vy * sz, cz + uz * sz - vz * sz,
                    cx + ux * sz + vx * sz, cy + uy * sz + vy * sz, cz + uz * sz + vz * sz,
                    cx - ux * sz + vx * sz, cy - uy * sz + vy * sz, cz - uz * sz + vz * sz,
                    r, g, b, 0.92f);
            }

            // A server with an unreadable orbit chart still has the static starfield, but no invented planets.
            List<StarspaceMath.Body> bodies = StarshipNet.clientBodies;
            if (bodies.isEmpty()) {
                source.endBatch(RenderType.debugQuads());
                return;
            }
            StarspaceMath.Body sun = bodies.get(0);
            float timeSpin = (System.currentTimeMillis() % 360000L) / 1000.0f;
            int dysonNodes = StarshipNet.clientDysonNodes;
            int dysonSails = StarshipNet.clientDysonSails;

            // Sort back-to-front by distance so far planets never overdraw closer ones
            List<StarspaceMath.Body> ordered = bodies.stream()
                .sorted((a, b) -> Double.compare(
                    b.distanceTo(camPos.x, camPos.y, camPos.z),
                    a.distanceTo(camPos.x, camPos.y, camPos.z)))
                .toList();

            for (StarspaceMath.Body body : ordered) {
                double dx = body.x() - camPos.x;
                double dy = body.y() - camPos.y;
                double dz = body.z() - camPos.z;
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dist < 1.0) continue;

                // Perspective-preserving far projection (115m shell keeps the full 3.1x Dyson Sphere safely inside [55m, 175m])
                double scale = dist > 115.0 ? (115.0 / dist) : 1.0;
                float rx = (float) (dx * scale);
                float ry = (float) (dy * scale);
                float rz = (float) (dz * scale);
                float visR = (float) Math.max(1.8, body.radius() * scale);

                // Unit vector from body toward camera for true back-to-front Dyson Sphere painter splitting
                float camDirX = (float) (-dx / dist);
                float camDirY = (float) (-dy / dist);
                float camDirZ = (float) (-dz / dist);

                if (body.star() && dysonNodes > 0) {
                    drawDysonSphereStructure(quads, p, rx, ry, rz, visR, dysonNodes, timeSpin,
                        false, camDirX, camDirY, camDirZ);
                }

                // Direction from planet to Sun for authentic day/night terminator lighting
                double sx = sun.x() - body.x(), sy = sun.y() - body.y(), sz = sun.z() - body.z();
                double sl = Math.max(1.0, Math.sqrt(sx * sx + sy * sy + sz * sz));
                float ldx = (float) (sx / sl), ldy = (float) (sy / sl), ldz = (float) (sz / sl);

                float sphereR = body.star() ? (visR * 0.80f) : visR;
                if (body.star()) {
                    // Fog-free multi-layer luminous solar corona disc positioned cleanly behind the Sun center!
                    drawSolarCoronaDisc(quads, p, rx, ry, rz, sphereR, camDirX, camDirY, camDirZ);
                }

                drawShadedSphere(quads, p, rx, ry, rz, sphereR, body.coreRgb(), body.bandRgb(),
                    body.star(), ldx, ldy, ldz, timeSpin * 0.08f);

                if (body.star() && dysonNodes > 0) {
                    drawDysonSphereStructure(quads, p, rx, ry, rz, visR, dysonNodes, timeSpin,
                        true, camDirX, camDirY, camDirZ);
                }
            }
            source.endBatch(RenderType.debugQuads());

            // 3. Fog-free Luminous Pass (RenderType.debugQuads uses POSITION_COLOR_SHADER -> zero render-distance fog fade!)
            var lum = source.getBuffer(RenderType.debugQuads());
            for (StarspaceMath.Body body : ordered) {
                double dx = body.x() - camPos.x;
                double dy = body.y() - camPos.y;
                double dz = body.z() - camPos.z;
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dist < 1.0) continue;
                double scale = dist > 115.0 ? (115.0 / dist) : 1.0;
                float rx = (float) (dx * scale);
                float ry = (float) (dy * scale);
                float rz = (float) (dz * scale);
                float visR = (float) Math.max(1.8, body.radius() * scale);
                float camDirX = (float) (-dx / dist);
                float camDirY = (float) (-dy / dist);
                float camDirZ = (float) (-dz / dist);

                if (body.star()) {
                    if (dysonNodes > 0) {
                        drawDysonSphereLights(lum, p, rx, ry, rz, visR, dysonNodes, timeSpin,
                            false, camDirX, camDirY, camDirZ);
                    }
                    if (dysonSails > 0) {
                        drawDysonSwarmRings(lum, p, rx, ry, rz, visR * 0.88f, dysonSails, timeSpin);
                    }
                    if (dysonNodes > 0) {
                        drawDysonSphereLights(lum, p, rx, ry, rz, visR, dysonNodes, timeSpin,
                            true, camDirX, camDirY, camDirZ);
                    }
                } else {
                    float haloR = (float) Math.max(2.4, body.atmoRadius() * scale * 0.68);
                    int col = body.atmoRgb();
                    float r = ((col >> 16) & 255) / 255f, g = ((col >> 8) & 255) / 255f, b = (col & 255) / 255f;
                    drawPlanetAuraDisc(lum, p, rx, ry, rz, haloR, r, g, b, 0.14f, camDirX, camDirY, camDirZ);
                }
            }
            source.endBatch(RenderType.debugQuads());
        }

        /** Fog-free smooth concentric radial glow disc behind the Sun so corona shines brightly at any render distance! */
        private static void drawSolarCoronaDisc(VertexConsumer out, PoseStack.Pose pose,
                                                float cx, float cy, float cz, float sunR,
                                                float camDirX, float camDirY, float camDirZ) {
            // Position slightly behind Sun center so it wraps around the Sun limb without occluding front faces
            float bx = cx - camDirX * (sunR * 0.18f);
            float by = cy - camDirY * (sunR * 0.18f);
            float bz = cz - camDirZ * (sunR * 0.18f);
            float ux = -camDirZ, uz = camDirX;
            float ul = (float) Math.hypot(ux, uz);
            if (ul < 0.01f) { ux = 1.0f; uz = 0.0f; } else { ux /= ul; uz /= ul; }
            float vx = -camDirY * uz, vy = camDirX * uz - camDirZ * ux, vz = camDirY * ux;

            float[] radii = {sunR * 1.12f, sunR * 1.32f, sunR * 1.62f, sunR * 2.05f};
            float[][] cols = {
                {1.00f, 0.88f, 0.42f, 0.48f},
                {1.00f, 0.64f, 0.16f, 0.26f},
                {0.96f, 0.40f, 0.06f, 0.13f},
                {0.80f, 0.26f, 0.03f, 0.05f}
            };
            int segs = 32;
            for (int ring = radii.length - 1; ring >= 0; ring--) {
                float rOuter = radii[ring];
                float rInner = ring == 0 ? sunR * 0.85f : radii[ring - 1] * 0.94f;
                float r = cols[ring][0], g = cols[ring][1], b = cols[ring][2], a = cols[ring][3];
                for (int i = 0; i < segs; i++) {
                    float a0 = (float) (2.0 * Math.PI * i / segs);
                    float a1 = (float) (2.0 * Math.PI * (i + 1) / segs);
                    float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                    float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                    float dx0 = ux * c0 + vx * s0, dy0 = vy * s0, dz0 = uz * c0 + vz * s0;
                    float dx1 = ux * c1 + vx * s1, dy1 = vy * s1, dz1 = uz * c1 + vz * s1;
                    quad(out, pose,
                        bx + dx0 * rInner, by + dy0 * rInner, bz + dz0 * rInner,
                        bx + dx0 * rOuter, by + dy0 * rOuter, bz + dz0 * rOuter,
                        bx + dx1 * rOuter, by + dy1 * rOuter, bz + dz1 * rOuter,
                        bx + dx1 * rInner, by + dy1 * rInner, bz + dz1 * rInner,
                        r, g, b, a);
                }
            }
        }

        private static void drawPlanetAuraDisc(VertexConsumer out, PoseStack.Pose pose,
                                               float cx, float cy, float cz, float haloR,
                                               float r, float g, float b, float alpha,
                                               float camDirX, float camDirY, float camDirZ) {
            float bx = cx - camDirX * (haloR * 0.15f);
            float by = cy - camDirY * (haloR * 0.15f);
            float bz = cz - camDirZ * (haloR * 0.15f);
            float ux = -camDirZ, uz = camDirX;
            float ul = (float) Math.hypot(ux, uz);
            if (ul < 0.01f) { ux = 1.0f; uz = 0.0f; } else { ux /= ul; uz /= ul; }
            float vx = -camDirY * uz, vy = camDirX * uz - camDirZ * ux, vz = camDirY * ux;
            int segs = 20;
            float rIn = haloR * 0.65f;
            for (int i = 0; i < segs; i++) {
                float a0 = (float) (2.0 * Math.PI * i / segs);
                float a1 = (float) (2.0 * Math.PI * (i + 1) / segs);
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                float dx0 = ux * c0 + vx * s0, dy0 = vy * s0, dz0 = uz * c0 + vz * s0;
                float dx1 = ux * c1 + vx * s1, dy1 = vy * s1, dz1 = uz * c1 + vz * s1;
                quad(out, pose,
                    bx + dx0 * rIn, by + dy0 * rIn, bz + dz0 * rIn,
                    bx + dx0 * haloR, by + dy0 * haloR, bz + dz0 * haloR,
                    bx + dx1 * haloR, by + dy1 * haloR, bz + dz1 * haloR,
                    bx + dx1 * rIn, by + dy1 * rIn, bz + dz1 * rIn,
                    r, g, b, alpha);
            }
        }

        private static final float DYSON_TILT_Z = -0.24f;
        private static final float DYSON_TILT_X = 0.16f;
        private static final float DYSON_COS_TZ = (float) Math.cos(DYSON_TILT_Z);
        private static final float DYSON_SIN_TZ = (float) Math.sin(DYSON_TILT_Z);
        private static final float DYSON_COS_TX = (float) Math.cos(DYSON_TILT_X);
        private static final float DYSON_SIN_TX = (float) Math.sin(DYSON_TILT_X);

        /** Maps spherical Dyson coordinates (r, lat, lon) into tilted, slowly rotating 3D space around the Sun. */
        private static void dysonPoint(float r, float lat, float lon, float rot, float[] out) {
            float cl = (float) Math.cos(lat);
            float lx = r * cl * (float) Math.cos(lon);
            float ly = r * (float) Math.sin(lat);
            float lz = r * cl * (float) Math.sin(lon);
            float cr = (float) Math.cos(rot), sr = (float) Math.sin(rot);
            float x1 = lx * cr - lz * sr;
            float z1 = lx * sr + lz * cr;
            float x2 = x1 * DYSON_COS_TZ - ly * DYSON_SIN_TZ;
            float y2 = x1 * DYSON_SIN_TZ + ly * DYSON_COS_TZ;
            out[0] = x2;
            out[1] = y2 * DYSON_COS_TX - z1 * DYSON_SIN_TX;
            out[2] = y2 * DYSON_SIN_TX + z1 * DYSON_COS_TX;
        }

        /** Deterministic assembly priority (0..1) so curved solar panels grow in dramatic contiguous clusters. */
        private static float panelBuildOrder(int arch, int row, int col) {
            // Left hero arch (arch=0) lower-mid & upper bays fill early, then right arch (arch=1), then rear arch (arch=2)
            float archBase = arch == 0 ? 0.0f : (arch == 1 ? 0.24f : 0.62f);
            float bandBias = Math.abs(row - 4.5f) * 0.045f;
            int hash = ((arch * 37 + row * 17 + col * 11) ^ (row * 7)) & 7;
            return Mth.clamp(archBase + bandBias + hash * 0.022f + col * 0.03f, 0.0f, 0.99f);
        }

        /**
         * Renders the monumental 3D Dyson Sphere Megastructure (opaque dark-titanium double-rail meridian arches,
         * radial trusses, cantilevered assembly gantries, outer skeleton guide arcs, and curved multi-bay
         * deep-blue photovoltaic solar shell panels) in true back-to-front painter order around the Sun.
         */
        private static void drawDysonSphereStructure(VertexConsumer out, PoseStack.Pose pose,
                                                     float cx, float cy, float cz, float sunVisR,
                                                     int activeNodes, float timeSpin, boolean frontHalf,
                                                     float camDirX, float camDirY, float camDirZ) {
            float frameProg = DysonMath.shellFrameProgress(activeNodes);
            float panelProg = DysonMath.shellPanelProgress(activeNodes);
            if (frameProg <= 0.001f) return;

            float rot = timeSpin * 0.011f;
            float rIn = sunVisR * 2.22f;
            float rMid = sunVisR * 2.48f;
            float rOut = sunVisR * 2.74f;
            float rGuide = sunVisR * 3.16f;
            float girderW = Math.max(0.14f, sunVisR * 0.036f);
            float braceW = Math.max(0.09f, sunVisR * 0.021f);

            // 3 Meridian Arches: Hero Left-Front (-18 deg), Hero Right (166 deg), Rear Completion Arch (86 deg, >60 nodes)
            float[] archCenters = {
                (float) Math.toRadians(-18.0),
                (float) Math.toRadians(166.0),
                (float) Math.toRadians(86.0)
            };
            float lonHalfStep = (float) Math.toRadians(17.5);
            int latBands = 10; // -72 deg .. +72 deg
            float maxLat = (float) Math.toRadians(73.0);

            float[] pA = new float[3], pB = new float[3], pC = new float[3], pD = new float[3];
            float[] qA = new float[3], qB = new float[3];

            int archCount = activeNodes >= 60 ? 3 : 2;
            for (int arch = 0; arch < archCount; arch++) {
                float archScale = arch < 2 ? frameProg : Mth.clamp((activeNodes - 59) / 40.0f, 0.0f, 1.0f);
                if (archScale <= 0.02f) continue;
                int visibleHalf = Math.max(1, (int) Math.ceil((latBands / 2.0f) * archScale));
                int rowStart = Math.max(0, (latBands / 2) - visibleHalf);
                int rowEnd = Math.min(latBands, (latBands / 2) + visibleHalf);

                float[] railLons = {
                    archCenters[arch] - lonHalfStep,
                    archCenters[arch],
                    archCenters[arch] + lonHalfStep
                };

                // 1. Double-rail meridian girders (inner + outer radius) & radial cross-trusses
                for (int rIdx = 0; rIdx < 3; rIdx++) {
                    float lon = railLons[rIdx];
                    float rw = (rIdx == 1) ? girderW * 0.85f : girderW;
                    for (int row = rowStart; row < rowEnd; row++) {
                        float lat0 = -maxLat + (2.0f * maxLat * row) / latBands;
                        float lat1 = -maxLat + (2.0f * maxLat * (row + 1)) / latBands;
                        dysonPoint(rIn, lat0, lon, rot, pA);
                        dysonPoint(rIn, lat1, lon, rot, pB);
                        dysonPoint(rOut, lat0, lon, rot, pC);
                        dysonPoint(rOut, lat1, lon, rot, pD);

                        drawBeamIfHalf(out, pose, cx, cy, cz, pA, pB, rw, 0.20f, 0.25f, 0.30f, frontHalf, camDirX, camDirY, camDirZ);
                        drawBeamIfHalf(out, pose, cx, cy, cz, pC, pD, rw, 0.17f, 0.22f, 0.27f, frontHalf, camDirX, camDirY, camDirZ);
                        // Radial truss connecting inner & outer girder rails
                        drawBeamIfHalf(out, pose, cx, cy, cz, pA, pC, braceW, 0.26f, 0.29f, 0.33f, frontHalf, camDirX, camDirY, camDirZ);
                        if (row == rowEnd - 1) {
                            drawBeamIfHalf(out, pose, cx, cy, cz, pB, pD, braceW, 0.26f, 0.29f, 0.33f, frontHalf, camDirX, camDirY, camDirZ);
                        }
                    }
                }

                // 2. Latitude cross-ring girders connecting the 3 meridian rails + cantilevered assembly gantry arms
                for (int row = rowStart; row <= rowEnd; row++) {
                    float lat = -maxLat + (2.0f * maxLat * row) / latBands;
                    for (int c = 0; c < 2; c++) {
                        dysonPoint(rIn, lat, railLons[c], rot, pA);
                        dysonPoint(rIn, lat, railLons[c + 1], rot, pB);
                        dysonPoint(rOut, lat, railLons[c], rot, pC);
                        dysonPoint(rOut, lat, railLons[c + 1], rot, pD);
                        drawBeamIfHalf(out, pose, cx, cy, cz, pA, pB, braceW, 0.23f, 0.27f, 0.31f, frontHalf, camDirX, camDirY, camDirZ);
                        drawBeamIfHalf(out, pose, cx, cy, cz, pC, pD, braceW, 0.18f, 0.23f, 0.28f, frontHalf, camDirX, camDirY, camDirZ);
                    }
                    // Signature protruding gantry booms along outer arch edges (matches title screen industrial spars!)
                    if (arch < 2 && (row == 2 || row == 4 || row == 6 || row == 8)) {
                        float dir = (arch == 0) ? 1.0f : -1.0f;
                        float edgeLon = (arch == 0) ? railLons[2] : railLons[0];
                        float tipLon = edgeLon + dir * (float) Math.toRadians(row == 4 || row == 6 ? 19.0 : 12.0);
                        dysonPoint(rMid, lat, edgeLon, rot, pA);
                        dysonPoint(rMid, lat, tipLon, rot, pB);
                        drawBeamIfHalf(out, pose, cx, cy, cz, pA, pB, braceW * 1.15f, 0.25f, 0.28f, 0.31f, frontHalf, camDirX, camDirY, camDirZ);
                        // Small cross-spar halfway out on the gantry boom
                        float midLon = (edgeLon + tipLon) * 0.5f;
                        dysonPoint(rIn * 1.04f, lat, midLon, rot, qA);
                        dysonPoint(rOut * 0.96f, lat, midLon, rot, qB);
                        drawBeamIfHalf(out, pose, cx, cy, cz, qA, qB, braceW * 0.8f, 0.24f, 0.27f, 0.30f, frontHalf, camDirX, camDirY, camDirZ);
                    }
                }

                // 3. Curved Deep-Blue Photovoltaic Solar Shell Panel Arrays (nodes 31..120)
                if (panelProg > 0.01f) {
                    for (int row = rowStart; row < rowEnd; row++) {
                        float lat0 = -maxLat + (2.0f * maxLat * row) / latBands;
                        float lat1 = -maxLat + (2.0f * maxLat * (row + 1)) / latBands;
                        for (int col = 0; col < 2; col++) {
                            if (panelBuildOrder(arch, row, col) > panelProg) continue;
                            float lon0 = railLons[col];
                            float lon1 = railLons[col + 1];
                            drawSolarPanelBay(out, pose, cx, cy, cz, rMid, lat0, lat1, lon0, lon1, rot,
                                frontHalf, camDirX, camDirY, camDirZ);
                        }
                    }
                }
            }

            // 4. Equatorial Structural Spine Ring & Delicate Outer Guide Arcs (rGuide = 3.12 * sunVisR)
            int eqSegs = 36;
            int activeEq = Math.max(4, (int) Math.ceil(eqSegs * frameProg));
            for (int i = 0; i < activeEq; i++) {
                float a0 = (float) (2.0 * Math.PI * i / eqSegs);
                float a1 = (float) (2.0 * Math.PI * (i + 1) / eqSegs);
                dysonPoint(rOut, 0.0f, a0, rot, pA);
                dysonPoint(rOut, 0.0f, a1, rot, pB);
                drawBeamIfHalf(out, pose, cx, cy, cz, pA, pB, braceW * 0.85f, 0.19f, 0.24f, 0.29f,
                    frontHalf, camDirX, camDirY, camDirZ);
            }
            // Faint distant outer guide ribs framing the left & upper-right silhouette (just like the title plate!)
            if (frameProg >= 0.45f) {
                float guideRot = rot * 0.65f + 0.35f;
                for (int gArc = 0; gArc < 2; gArc++) {
                    float gLon = gArc == 0 ? (float) Math.toRadians(-46.0) : (float) Math.toRadians(138.0);
                    int gSteps = 12;
                    for (int s = 0; s < gSteps; s++) {
                        float la0 = (float) Math.toRadians(-52.0 + 104.0 * s / gSteps);
                        float la1 = (float) Math.toRadians(-52.0 + 104.0 * (s + 1) / gSteps);
                        dysonPoint(rGuide, la0, gLon, guideRot, pA);
                        dysonPoint(rGuide, la1, gLon, guideRot, pB);
                        drawBeamIfHalf(out, pose, cx, cy, cz, pA, pB, braceW * 0.55f, 0.14f, 0.18f, 0.23f,
                            frontHalf, camDirX, camDirY, camDirZ);
                    }
                }
            }
        }

        /** Draws a 2x2 subdivided curved deep-blue photovoltaic solar panel bay inside a structural truss cell. */
        private static void drawSolarPanelBay(VertexConsumer out, PoseStack.Pose pose,
                                              float cx, float cy, float cz, float rMid,
                                              float lat0, float lat1, float lon0, float lon1, float rot,
                                              boolean frontHalf, float camDirX, float camDirY, float camDirZ) {
            float[] c00 = new float[3], c10 = new float[3], c11 = new float[3], c01 = new float[3];
            float padLat = (lat1 - lat0) * 0.09f;
            float padLon = (lon1 - lon0) * 0.09f;
            float dLat = ((lat1 - lat0) - padLat * 2.0f) * 0.5f;
            float dLon = ((lon1 - lon0) - padLon * 2.0f) * 0.5f;
            float gapLat = dLat * 0.09f;
            float gapLon = dLon * 0.09f;

            for (int sr = 0; sr < 2; sr++) {
                float a0 = lat0 + padLat + sr * dLat + gapLat;
                float a1 = lat0 + padLat + (sr + 1) * dLat - gapLat;
                for (int sc = 0; sc < 2; sc++) {
                    float o0 = lon0 + padLon + sc * dLon + gapLon;
                    float o1 = lon0 + padLon + (sc + 1) * dLon - gapLon;
                    dysonPoint(rMid, a0, o0, rot, c00);
                    dysonPoint(rMid, a0, o1, rot, c10);
                    dysonPoint(rMid, a1, o1, rot, c11);
                    dysonPoint(rMid, a1, o0, rot, c01);

                    float mx = (c00[0] + c10[0] + c11[0] + c01[0]) * 0.25f;
                    float my = (c00[1] + c10[1] + c11[1] + c01[1]) * 0.25f;
                    float mz = (c00[2] + c10[2] + c11[2] + c01[2]) * 0.25f;
                    boolean isFront = (mx * camDirX + my * camDirY + mz * camDirZ) >= 0.0f;
                    if (isFront != frontHalf) continue;

                    float ml = Math.max(0.001f, (float) Math.sqrt(mx * mx + my * my + mz * mz));
                    float nx = mx / ml, ny = my / ml, nz = mz / ml;
                    float viewDot = Math.abs(nx * camDirX + ny * camDirY + nz * camDirZ);
                    float glint = 0.72f + 0.36f * viewDot;
                    // Subtle warm-blue metallic sheen across adjacent sub-tiles (classic photovoltaic array look)
                    float tileVar = ((sr + sc) % 2 == 0) ? 1.05f : 0.93f;
                    float pr = Mth.clamp(0.16f * glint * tileVar, 0.0f, 1.0f);
                    float pg = Mth.clamp(0.32f * glint * tileVar, 0.0f, 1.0f);
                    float pb = Mth.clamp(0.56f * glint * tileVar, 0.0f, 1.0f);

                    // Outer cobalt-blue photovoltaic cell face
                    quad(out, pose,
                        cx + c00[0], cy + c00[1], cz + c00[2],
                        cx + c01[0], cy + c01[1], cz + c01[2],
                        cx + c11[0], cy + c11[1], cz + c11[2],
                        cx + c10[0], cy + c10[1], cz + c10[2],
                        pr, pg, pb, 1.0f);
                    // Inner Sun-facing collector face catches warm golden solar reflection!
                    float ir = Mth.clamp(0.28f * tileVar + 0.24f * glint, 0.0f, 1.0f);
                    float ig = Mth.clamp(0.34f * tileVar + 0.14f * glint, 0.0f, 1.0f);
                    float ib = Mth.clamp(0.46f * tileVar, 0.0f, 1.0f);
                    quad(out, pose,
                        cx + c10[0], cy + c10[1], cz + c10[2],
                        cx + c11[0], cy + c11[1], cz + c11[2],
                        cx + c01[0], cy + c01[1], cz + c01[2],
                        cx + c00[0], cy + c00[1], cz + c00[2],
                        ir, ig, ib, 1.0f);
                }
            }
        }

        /** Draws a 4-sided 3D dark-titanium box girder with warm solar rim-lighting on its Sun-facing underside. */
        private static void drawBeamIfHalf(VertexConsumer out, PoseStack.Pose pose,
                                           float cx, float cy, float cz,
                                           float[] a, float[] b, float halfW,
                                           float br, float bg, float bb,
                                           boolean frontHalf, float camDirX, float camDirY, float camDirZ) {
            float mx = (a[0] + b[0]) * 0.5f;
            float my = (a[1] + b[1]) * 0.5f;
            float mz = (a[2] + b[2]) * 0.5f;
            boolean isFront = (mx * camDirX + my * camDirY + mz * camDirZ) >= 0.0f;
            if (isFront != frontHalf) return;

            float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
            float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dl < 0.001f) return;
            dx /= dl; dy /= dl; dz /= dl;

            float ml = Math.max(0.001f, (float) Math.sqrt(mx * mx + my * my + mz * mz));
            float rx = mx / ml, ry = my / ml, rz = mz / ml;

            // side = normalize(dir x radial)
            float sx = dy * rz - dz * ry;
            float sy = dz * rx - dx * rz;
            float sz = dx * ry - dy * rx;
            float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sl < 0.01f) {
                sx = -dz; sy = 0.0f; sz = dx;
                sl = (float) Math.sqrt(sx * sx + sz * sz);
                if (sl < 0.01f) { sx = 1.0f; sy = 0.0f; sz = 0.0f; sl = 1.0f; }
            }
            sx /= sl; sy /= sl; sz /= sl;
            // up = radial orthogonal to dir
            float ux = sy * dz - sz * dy;
            float uy = sz * dx - sx * dz;
            float uz = sx * dy - sy * dx;

            float sxh = sx * halfW, syh = sy * halfW, szh = sz * halfW;
            float uxh = ux * halfW, uyh = uy * halfW, uzh = uz * halfW;

            // 8 corners of the box girder: A0..A3 at start, B0..B3 at end
            float ax0 = cx + a[0] - sxh - uxh, ay0 = cy + a[1] - syh - uyh, az0 = cz + a[2] - szh - uzh;
            float ax1 = cx + a[0] + sxh - uxh, ay1 = cy + a[1] + syh - uyh, az1 = cz + a[2] + szh - uzh;
            float ax2 = cx + a[0] + sxh + uxh, ay2 = cy + a[1] + syh + uyh, az2 = cz + a[2] + szh + uzh;
            float ax3 = cx + a[0] - sxh + uxh, ay3 = cy + a[1] - syh + uyh, az3 = cz + a[2] - szh + uzh;

            float bx0 = cx + b[0] - sxh - uxh, by0 = cy + b[1] - syh - uyh, bz0 = cz + b[2] - szh - uzh;
            float bx1 = cx + b[0] + sxh - uxh, by1 = cy + b[1] + syh - uyh, bz1 = cz + b[2] + szh - uzh;
            float bx2 = cx + b[0] + sxh + uxh, by2 = cy + b[1] + syh + uyh, bz2 = cz + b[2] + szh + uzh;
            float bx3 = cx + b[0] - sxh + uxh, by3 = cy + b[1] - syh + uyh, bz3 = cz + b[2] - szh + uzh;

            // Inner Sun-facing girder face (-u): warm golden-orange solar reflection!
            float sunR = Mth.lerp(0.62f, br, 0.96f);
            float sunG = Mth.lerp(0.55f, bg, 0.64f);
            float sunB = Mth.lerp(0.42f, bb, 0.24f);
            quad(out, pose, ax0, ay0, az0, bx0, by0, bz0, bx1, by1, bz1, ax1, ay1, az1, sunR, sunG, sunB, 1.0f);
            // Outer deep-space shadow face (+u)
            quad(out, pose, ax3, ay3, az3, ax2, ay2, az2, bx2, by2, bz2, bx3, by3, bz3, br * 0.62f, bg * 0.64f, bb * 0.68f, 1.0f);
            // Side faces (+s and -s) with warm-slate contrast
            quad(out, pose, ax1, ay1, az1, bx1, by1, bz1, bx2, by2, bz2, ax2, ay2, az2, br * 1.15f, bg * 0.98f, bb * 0.82f, 1.0f);
            quad(out, pose, ax0, ay0, az0, ax3, ay3, az3, bx3, by3, bz3, bx0, by0, bz0, br * 0.85f, bg * 0.88f, bb * 0.94f, 1.0f);
        }

        /** Additive warm-amber construction node lights & live orbiting miniature 3D construction craft around the Dyson Sphere! */
        private static void drawDysonSphereLights(VertexConsumer glow, PoseStack.Pose pose,
                                                  float cx, float cy, float cz, float sunVisR,
                                                  int activeNodes, float timeSpin, boolean frontHalf,
                                                  float camDirX, float camDirY, float camDirZ) {
            float frameProg = DysonMath.shellFrameProgress(activeNodes);
            if (frameProg <= 0.001f) return;

            float rot = timeSpin * 0.011f;
            float rMid = sunVisR * 2.50f;
            float rIn = sunVisR * 2.26f;
            float maxLat = (float) Math.toRadians(73.0);
            int latBands = 10;
            int visibleHalf = Math.max(1, (int) Math.ceil((latBands / 2.0f) * frameProg));
            int rowStart = Math.max(0, (latBands / 2) - visibleHalf);
            int rowEnd = Math.min(latBands, (latBands / 2) + visibleHalf);
            float lonHalfStep = (float) Math.toRadians(17.5);
            float[] archCenters = {
                (float) Math.toRadians(-18.0),
                (float) Math.toRadians(166.0),
                (float) Math.toRadians(86.0)
            };
            int archCount = activeNodes >= 60 ? 3 : 2;
            float[] pt = new float[3];
            float lampSz = Math.max(0.24f, sunVisR * 0.056f);

            // Orthonormal billboard axes perpendicular to camera vector
            float ux = -camDirZ, uz = camDirX;
            float ul = (float) Math.hypot(ux, uz);
            if (ul < 0.01f) { ux = 1.0f; uz = 0.0f; } else { ux /= ul; uz /= ul; }
            float vx = -camDirY * uz, vy = camDirX * uz - camDirZ * ux, vz = camDirY * ux;

            // 1. Warm golden-amber construction beacons at truss junctions & gantry tips
            for (int arch = 0; arch < archCount; arch++) {
                float[] lons = {archCenters[arch] - lonHalfStep, archCenters[arch] + lonHalfStep};
                for (int row = rowStart; row <= rowEnd; row += 2) {
                    float lat = -maxLat + (2.0f * maxLat * row) / latBands;
                    for (float lon : lons) {
                        dysonPoint(rIn, lat, lon, rot, pt);
                        boolean isFront = (pt[0] * camDirX + pt[1] * camDirY + pt[2] * camDirZ) >= 0.0f;
                        if (isFront != frontHalf) continue;
                        float pulse = 0.72f + 0.28f * (float) Math.sin(timeSpin * 2.6f + arch * 1.7f + row * 0.9f);
                        drawBillboardGlow(glow, pose, cx + pt[0], cy + pt[1], cz + pt[2],
                            ux, 0.0f, uz, vx, vy, vz, lampSz * 1.6f, 1.00f, 0.64f, 0.18f, 0.36f * pulse);
                        drawBillboardGlow(glow, pose, cx + pt[0], cy + pt[1], cz + pt[2],
                            ux, 0.0f, uz, vx, vy, vz, lampSz * 0.62f, 1.00f, 0.92f, 0.65f, 0.85f * pulse);
                    }
                    // Gantry tip construction welding flare
                    if (arch < 2 && (row == 2 || row == 4 || row == 6 || row == 8)) {
                        float dir = (arch == 0) ? 1.0f : -1.0f;
                        float edgeLon = (arch == 0) ? (archCenters[arch] + lonHalfStep) : (archCenters[arch] - lonHalfStep);
                        float tipLon = edgeLon + dir * (float) Math.toRadians(row == 4 || row == 6 ? 19.0 : 12.0);
                        dysonPoint(rMid, lat, tipLon, rot, pt);
                        boolean isFront = (pt[0] * camDirX + pt[1] * camDirY + pt[2] * camDirZ) >= 0.0f;
                        if (isFront == frontHalf) {
                            drawBillboardGlow(glow, pose, cx + pt[0], cy + pt[1], cz + pt[2],
                                ux, 0.0f, uz, vx, vy, vz, lampSz * 1.45f, 1.00f, 0.72f, 0.25f, 0.55f);
                        }
                    }
                }
            }

            // 2. Orbiting miniature 3D Dyson construction shuttles with glowing cyan/amber thruster trails
            int ships = Math.min(8, 2 + activeNodes / 15);
            for (int i = 0; i < ships; i++) {
                float orbitR = sunVisR * (2.05f + (i % 3) * 0.38f);
                float lat = (float) Math.toRadians(-38.0 + (i * 19.0) % 76.0);
                float dir = (i % 2 == 0) ? 1.0f : -1.0f;
                float lon = (float) (2.0 * Math.PI * i / ships) + timeSpin * dir * (0.14f + (i % 3) * 0.04f);
                boolean freight = (i % 3 == 0);
                float cr = freight ? 1.00f : 0.45f;
                float cg = freight ? 0.78f : 0.94f;
                float cb = freight ? 0.36f : 1.00f;
                for (int trail = 0; trail < 4; trail++) {
                    dysonPoint(orbitR, lat, lon - dir * trail * 0.032f, rot, pt);
                    boolean isFront = (pt[0] * camDirX + pt[1] * camDirY + pt[2] * camDirZ) >= 0.0f;
                    if (isFront != frontHalf) continue;
                    float sz = lampSz * (trail == 0 ? 1.10f : (0.78f - trail * 0.16f));
                    float alpha = trail == 0 ? 0.92f : (0.50f - trail * 0.12f);
                    drawBillboardGlow(glow, pose, cx + pt[0], cy + pt[1], cz + pt[2],
                        ux, 0.0f, uz, vx, vy, vz, sz, cr, cg, cb, alpha);
                }
            }
        }

        private static void drawBillboardGlow(VertexConsumer out, PoseStack.Pose pose,
                                              float x, float y, float z,
                                              float ux, float uy, float uz,
                                              float vx, float vy, float vz,
                                              float sz, float r, float g, float b, float a) {
            quad(out, pose,
                x - ux * sz - vx * sz, y - uy * sz - vy * sz, z - uz * sz - vz * sz,
                x + ux * sz - vx * sz, y + uy * sz - vy * sz, z + uz * sz - vz * sz,
                x + ux * sz + vx * sz, y + uy * sz + vy * sz, z + uz * sz + vz * sz,
                x - ux * sz + vx * sz, y - uy * sz + vy * sz, z - uz * sz + vz * sz,
                r, g, b, a);
        }

        /** Renders live orbiting golden-cyan Dyson Swarm solar sail rings around the central star! */
        private static void drawDysonSwarmRings(VertexConsumer out, PoseStack.Pose pose,
                                                float cx, float cy, float cz, float sunVisR,
                                                int activeSails, float timeSpin) {
            float density = DysonMath.ringVisualDensity(activeSails);
            int nodesPerRing = Math.max(12, Math.min(48, (int) (12 + density * 36)));
            float sailSz = Math.max(0.24f, sunVisR * 0.058f);
            for (int ring = 0; ring < 2; ring++) {
                float orbitR = sunVisR * (ring == 0 ? 1.48f : 1.82f);
                float tilt = ring == 0 ? 0.34f : -0.40f;
                float cosT = (float) Math.cos(tilt), sinT = (float) Math.sin(tilt);
                float dir = ring == 0 ? 0.24f : -0.17f;
                float r = ring == 0 ? 1.00f : 0.42f;
                float g = ring == 0 ? 0.86f : 0.92f;
                float b = ring == 0 ? 0.32f : 1.00f;
                float alpha = 0.25f + 0.55f * density;
                for (int i = 0; i < nodesPerRing; i++) {
                    float a0 = (float) (2.0 * Math.PI * i / nodesPerRing) + timeSpin * dir;
                    float a1 = a0 + (float) (Math.PI * 0.85 / nodesPerRing);
                    float x0 = (float) Math.cos(a0) * orbitR, z0 = (float) Math.sin(a0) * orbitR;
                    float y0 = z0 * sinT; z0 *= cosT;
                    float x1 = (float) Math.cos(a1) * orbitR, z1 = (float) Math.sin(a1) * orbitR;
                    float y1 = z1 * sinT; z1 *= cosT;
                    // Render both front & back facing ribbon segments so rings gleam from every vantage point
                    quad(out, pose,
                        cx + x0, cy + y0 - sailSz, cz + z0,
                        cx + x0, cy + y0 + sailSz, cz + z0,
                        cx + x1, cy + y1 + sailSz, cz + z1,
                        cx + x1, cy + y1 - sailSz, cz + z1,
                        r, g, b, alpha);
                    quad(out, pose,
                        cx + x1, cy + y1 - sailSz, cz + z1,
                        cx + x1, cy + y1 + sailSz, cz + z1,
                        cx + x0, cy + y0 + sailSz, cz + z0,
                        cx + x0, cy + y0 - sailSz, cz + z0,
                        r, g, b, alpha);
                }
            }
        }

        private static void drawShadedSphere(VertexConsumer out, PoseStack.Pose pose,
                                             float cx, float cy, float cz, float radius,
                                             int coreRgb, int bandRgb, boolean emissive,
                                             float ldx, float ldy, float ldz, float spin) {
            int stacks = emissive ? 28 : 12;
            int slices = emissive ? 48 : 18;
            float cr = ((coreRgb >> 16) & 255) / 255f, cg = ((coreRgb >> 8) & 255) / 255f, cb = (coreRgb & 255) / 255f;
            float br = ((bandRgb >> 16) & 255) / 255f, bg = ((bandRgb >> 8) & 255) / 255f, bb = (bandRgb & 255) / 255f;

            for (int i = 0; i < stacks; i++) {
                float lat0 = (float) (-Math.PI / 2.0 + Math.PI * i / stacks);
                float lat1 = (float) (-Math.PI / 2.0 + Math.PI * (i + 1) / stacks);
                float y0 = (float) Math.sin(lat0), r0 = (float) Math.cos(lat0);
                float y1 = (float) Math.sin(lat1), r1 = (float) Math.cos(lat1);
                boolean band = (i == 3 || i == 5 || i == 6 || i == 7);
                boolean polar = (i == 0 || i == stacks - 1);

                for (int j = 0; j < slices; j++) {
                    float lon0 = (float) (2.0 * Math.PI * j / slices) + spin;
                    float lon1 = (float) (2.0 * Math.PI * (j + 1) / slices) + spin;
                    float x00 = (float) Math.cos(lon0) * r0, z00 = (float) Math.sin(lon0) * r0;
                    float x10 = (float) Math.cos(lon1) * r0, z10 = (float) Math.sin(lon1) * r0;
                    float x11 = (float) Math.cos(lon1) * r1, z11 = (float) Math.sin(lon1) * r1;
                    float x01 = (float) Math.cos(lon0) * r1, z01 = (float) Math.sin(lon0) * r1;

                    float nx = (x00 + x10 + x11 + x01) * 0.25f;
                    float ny = (y0 + y1) * 0.5f;
                    float nz = (z00 + z10 + z11 + z01) * 0.25f;

                    float rr, gg, bb2;
                    if (emissive) {
                        // Fine-grained boiling incandescent solar photosphere (white-gold core + fiery amber granulation)
                        float mLat = (lat0 + lat1) * 0.5f;
                        float mLon = (lon0 + lon1) * 0.5f;
                        float cell = 0.54f
                            + 0.20f * (float) Math.sin(mLon * 9.0f + mLat * 7.0f + spin * 2.2f)
                            + 0.14f * (float) Math.cos(mLon * 17.0f - mLat * 11.0f - spin * 1.6f)
                            + 0.10f * (float) Math.sin(mLat * 19.0f + mLon * 6.0f + spin * 2.9f)
                            + 0.06f * (float) Math.cos(mLon * 29.0f + mLat * 23.0f);
                        float hot = Mth.clamp(cell, 0.0f, 1.0f);
                        rr = 1.00f;
                        gg = Mth.lerp(hot, 0.52f, 0.98f);
                        bb2 = Mth.lerp(hot * hot, 0.08f, 0.78f);
                    } else {
                        float shade = Mth.clamp(0.24f + 0.78f * Math.max(0.0f, nx * ldx + ny * ldy + nz * ldz), 0.20f, 1.0f);
                        rr = (polar ? Mth.lerp(0.45f, cr, 0.94f) : (band ? br : cr)) * shade;
                        gg = (polar ? Mth.lerp(0.45f, cg, 0.96f) : (band ? bg : cg)) * shade;
                        bb2 = (polar ? Mth.lerp(0.45f, cb, 1.00f) : (band ? bb : cb)) * shade;
                    }

                    // Outward counter-clockwise winding (p00 -> p01 -> p11 -> p10) so front faces are never culled
                    quad(out, pose,
                        cx + x00 * radius, cy + y0 * radius, cz + z00 * radius,
                        cx + x01 * radius, cy + y1 * radius, cz + z01 * radius,
                        cx + x11 * radius, cy + y1 * radius, cz + z11 * radius,
                        cx + x10 * radius, cy + y0 * radius, cz + z10 * radius,
                        rr, gg, bb2, 1.0f);
                }
            }
        }

        private static void renderPulseStreaks(RenderLevelStageEvent event, Minecraft mc, StarshipEntity ship,
                                               float r, float g, float b) {
            Vec3 look = Vec3.directionFromRotation(ship.getXRot(), ship.getYRot()).normalize();
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
            else right = right.normalize();
            Vec3 up = right.cross(look).normalize();

            float phase = (System.currentTimeMillis() % 1000L) / 1000.0f;
            var source = mc.renderBuffers().bufferSource();
            var lines = source.getBuffer(RenderType.lines());
            PoseStack.Pose pose = event.getPoseStack().last();

            for (int i = 0; i < 72; i++) {
                float ox = STREAK_OFFSETS[i * 3];
                float oy = STREAK_OFFSETS[i * 3 + 1];
                float zBase = ((STREAK_OFFSETS[i * 3 + 2] - phase * 48.0f) % 48.0f + 48.0f) % 48.0f - 8.0f;
                float len = ship.isPulseActive() ? 9.5f : 5.5f;
                Vec3 a = right.scale(ox).add(up.scale(oy)).add(look.scale(zBase));
                Vec3 c = right.scale(ox).add(up.scale(oy)).add(look.scale(zBase + len));
                lines.addVertex(pose, (float) a.x, (float) a.y, (float) a.z)
                    .setColor(r, g, b, 0.85f).setNormal(pose, (float) look.x, (float) look.y, (float) look.z);
                lines.addVertex(pose, (float) c.x, (float) c.y, (float) c.z)
                    .setColor(1.0f, 1.0f, 1.0f, 0.15f).setNormal(pose, (float) look.x, (float) look.y, (float) look.z);
            }
            source.endBatch(RenderType.lines());
        }

        private static void quad(VertexConsumer out, PoseStack.Pose pose,
                                 float x0, float y0, float z0,
                                 float x1, float y1, float z1,
                                 float x2, float y2, float z2,
                                 float x3, float y3, float z3,
                                 float r, float g, float b, float a) {
            out.addVertex(pose, x0, y0, z0).setColor(r, g, b, a);
            out.addVertex(pose, x1, y1, z1).setColor(r, g, b, a);
            out.addVertex(pose, x2, y2, z2).setColor(r, g, b, a);
            out.addVertex(pose, x3, y3, z3).setColor(r, g, b, a);
        }

        /** First-person sci-fi NMS Cockpit HUD with 3D-projected planetary markers & telemetry. */
        @SubscribeEvent
        public static void onRenderHud(RenderGuiEvent.Post event) {
            var mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || mc.options.hideGui) return;
            GuiGraphics gg = event.getGuiGraphics();
            Font font = mc.font;
            int w = gg.guiWidth();
            int h = gg.guiHeight();
            if (!(mc.player.getVehicle() instanceof StarshipEntity ship)) {
                if (mc.level.dimension().equals(StarshipEntity.STAR_SPACE_KEY)) {
                    String dysonStat = (StarshipNet.clientDysonNodes > 0 || StarshipNet.clientDysonSails > 0)
                        ? " · ☀云 " + StarshipNet.clientDysonSails + "/" + DysonMath.MAX_SWARM_SAILS
                            + " · ◎球 " + StarshipNet.clientDysonNodes + "/" + DysonMath.MAX_SHELL_NODES
                            + " (" + DysonMath.shellProgressPercent(StarshipNet.clientDysonNodes) + "%)"
                        : "";
                    String eva = "EVA" + dysonStat;
                    int ew = font.width(eva) + 12;
                    int ex = (w - ew) / 2;
                    gg.fill(ex, 8, ex + ew, 24, 0x990A1624);
                    gg.fill(ex, 23, ex + ew, 24, 0xCC7FFFD4);
                    gg.drawString(font, eva, ex + 6, 12, 0xFFE6FAFF, false);
                }
                return;
            }
            boolean inSpace = ship.isInStarSpace();

            // 1. Atmospheric plasma or Pulse Drive screen-edge glow
            if (ship.getReentryTicks() > 0) {
                int alpha = Math.min(115, ship.getReentryTicks() * 2);
                int col = (alpha << 24) | 0xFF6A1A;
                gg.fill(0, 0, w, 12, col);
                gg.fill(0, h - 12, w, h, col);
                gg.fill(0, 0, 12, h, col);
                gg.fill(w - 12, 0, w, h, col);
            } else if (ship.isPulseActive()) {
                int col = 0x4544E8FF;
                gg.fill(0, 0, w, 6, col);
                gg.fill(0, h - 6, w, h, col);
                gg.fill(0, 0, 6, h, col);
                gg.fill(w - 6, 0, w, h, col);
            }

            // 2. Top telemetry bar
            String dimId = mc.level.dimension().location().toString();
            String zone = inSpace ? "恒星系 3D 实景空域"
                : StarspaceMath.findByDimension(StarshipNet.clientBodies, dimId)
                    .map(b -> b.label() + " · 大气层").orElse(dimId);
            String topText = "【远辰星舰座舱】 " + zone + "  |  Y=" + Math.round(ship.getY())
                + "  |  航速 " + String.format("%.1f m/s", ship.getDisplaySpeed())
                + (inSpace && StarshipNet.clientDysonSails > 0
                    ? "  |  ☀ 云 " + StarshipNet.clientDysonSails + "/" + DysonMath.MAX_SWARM_SAILS : "")
                + (inSpace && StarshipNet.clientDysonNodes > 0
                    ? "  |  ◎ 球 " + StarshipNet.clientDysonNodes + "/" + DysonMath.MAX_SHELL_NODES : "");
            int topW = font.width(topText) + 18;
            int topX = (w - topW) / 2;
            // Keep the telemetry below Jade's top-centre tooltip so the two texts never cover each other.
            gg.fill(topX, 44, topX + topW, 60, 0x990A1624);
            gg.fill(topX, 59, topX + topW, 60, 0xCC4EE2EC);
            gg.drawString(font, topText, topX + 9, 48, 0xFFE6FAFF, false);

            // 3. Left flight gauges (auto-fit width so Chinese/ASCII telemetry never clips at any GUI scale)
            int fuelPct = ship.getFuel() * 100 / StarshipEntity.MAX_FUEL;
            String fuelLine = "燃料舱：" + fuelPct + "%";
            String cabinLine = "座舱维生：✓ 气密加压";
            String statusLine;
            int statusCol;
            if (inSpace) {
                statusLine = ship.isPulseActive() ? "脉冲引擎：▶ 激燃巡航中" : "脉冲引擎：待命（按 G / W+Space）";
                statusCol = ship.isPulseActive() ? 0xFF66F8FF : 0xFFB8D4E6;
            } else {
                int climbPct = (int) Math.round(StarspaceMath.atmosphereFactor(ship.getY()) * 100.0);
                statusLine = ship.getReentryTicks() > 0 ? "状态：再入大气层减速着陆！"
                    : "冲出大气层：" + climbPct + "%（Y=" + Math.round(ship.getY()) + "/380）";
                statusCol = ship.getReentryTicks() > 0 ? 0xFFFFA844 : 0xFFB8D4E6;
            }
            int lw = Math.max(176, Math.max(font.width(fuelLine), Math.max(font.width(cabinLine), font.width(statusLine))) + 16);
            int lx = w - lw - 10, ly = h - 76; // right side keeps it clear of chat/system messages on the left
            gg.fill(lx, ly, lx + lw, ly + 64, 0x9909131F);
            gg.fill(lx, ly, lx + lw, ly + 1, 0xCC4EE2EC);
            gg.drawString(font, fuelLine, lx + 8, ly + 7, fuelPct < 15 ? 0xFFFF6655 : 0xFF9AF4E8, false);
            int barW = lw - 16;
            gg.fill(lx + 8, ly + 19, lx + 8 + barW, ly + 25, 0xFF1A2838);
            gg.fill(lx + 8, ly + 19, lx + 8 + (barW * fuelPct / 100), ly + 25,
                fuelPct < 15 ? 0xFFFF5544 : 0xFF39D9C8);
            gg.drawString(font, cabinLine, lx + 8, ly + 31, 0xFF7FFFD4, false);
            gg.drawString(font, statusLine, lx + 8, ly + 45, statusCol, false);

            // 4. Center reticle + 3D-to-2D projected planet markers inside star_space
            int cx = w / 2, cy = h / 2;
            int retCol = ship.isPulseActive() ? 0xDD66F8FF : 0x9988E6F0;
            gg.fill(cx - 12, cy, cx - 5, cy + 1, retCol);
            gg.fill(cx + 6, cy, cx + 13, cy + 1, retCol);
            gg.fill(cx, cy - 12, cx + 1, cy - 5, retCol);
            gg.fill(cx, cy + 6, cx + 1, cy + 13, retCol);

            // Controls legend in its own bar under the telemetry (the old bottom hint sat behind the hotbar/waypoint HUD).
            String hint = inSpace
                ? "W/S 巡航 · 鼠标转向 · 长按 G 脉冲 · 左键采矿 · B 跃迁"
                : "W/S 推力 · 鼠标转向 · Space 拉升 · Ctrl 下降 · G 脉冲 · 过 Y=380 入轨";
            int hw = font.width(hint) + 16;
            int hx = (w - hw) / 2;
            gg.fill(hx, 63, hx + hw, 77, 0x7709131F);
            gg.drawString(font, hint, hx + 8, 66, 0xFFCCE8F8, false);
            if (inSpace) {
                renderSpacePlanetMarkers(gg, font, mc, ship, w, h, lw);
            }
        }

        private static void renderSpacePlanetMarkers(GuiGraphics gg, Font font, Minecraft mc,
                                                     StarshipEntity ship, int w, int h, int leftCardW) {
            Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
            Vec3 look = Vec3.directionFromRotation(mc.player.getXRot(), mc.player.getYRot()).normalize();
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
            else right = right.normalize();
            Vec3 up = right.cross(look).normalize();

            double fovRad = Math.toRadians(mc.options.fov().get() + pulseFovBoost);
            double tanHalfY = Math.tan(fovRad * 0.5);
            double aspect = (double) w / Math.max(1, h);
            if (StarshipNet.clientBodies.isEmpty()) {
                String warning = "航图不可用 · 如需紧急返航，请输入 /sencly_stellaris return";
                gg.drawString(font, warning, 10, h-22, 0xFFFF8855, true);
                return;
            }

            var locked = StarspaceMath.targetUnderReticle(
                StarshipNet.clientBodies, eye.x, eye.y, eye.z, look.x, look.y, look.z, 11.0);

            for (StarspaceMath.Body b : StarshipNet.clientBodies) {
                Vec3 rel = new Vec3(b.x() - eye.x, b.y() - eye.y, b.z() - eye.z);
                double z = rel.dot(look);
                double x = rel.dot(right);
                double y = rel.dot(up);
                int dist = (int) Math.round(rel.length());
                boolean isLocked = locked.isPresent() && locked.get().id().equals(b.id());
                int mCol = isLocked ? 0xFF66FFFF : (b.hasTitanium() ? 0xFFD9C2FF : (b.star() ? 0xFFFFCC66 : 0xFF9AD8FF));

                if (z > 12.0) {
                    double ndcX = x / (z * tanHalfY * aspect);
                    double ndcY = y / (z * tanHalfY);
                    if (Math.abs(ndcX) <= 0.96 && Math.abs(ndcY) <= 0.92) {
                        int sx = (int) ((ndcX * 0.5 + 0.5) * w);
                        int sy = (int) ((0.5 - ndcY * 0.5) * h);
                        int box = isLocked ? 10 : 6;
                        gg.fill(sx - box, sy - box, sx - box + 4, sy - box + 1, mCol);
                        gg.fill(sx - box, sy - box, sx - box + 1, sy - box + 4, mCol);
                        gg.fill(sx + box - 3, sy - box, sx + box + 1, sy - box + 1, mCol);
                        gg.fill(sx + box, sy - box, sx + box + 1, sy - box + 4, mCol);
                        gg.fill(sx - box, sy + box, sx - box + 4, sy + box + 1, mCol);
                        gg.fill(sx - box, sy + box - 3, sx - box + 1, sy + box + 1, mCol);
                        gg.fill(sx + box - 3, sy + box, sx + box + 1, sy + box + 1, mCol);
                        gg.fill(sx + box, sy + box - 3, sx + box + 1, sy + box + 1, mCol);
                        String tag = b.label() + " " + dist + "m";
                        gg.drawString(font, tag, sx - font.width(tag) / 2, sy + box + 4, mCol, true);
                        continue;
                    }
                }

                // Off-screen or behind-camera directional edge compass indicator for landable planets!
                if (!b.landable()) continue;
                double dirX = z > 1.0 ? (x / (z * tanHalfY * aspect)) : x;
                double dirY = z > 1.0 ? (y / (z * tanHalfY)) : y;
                if (Math.abs(dirX) < 1e-4 && Math.abs(dirY) < 1e-4) dirX = 1.0;
                double maxAxis = Math.max(Math.abs(dirX) / 0.92, Math.abs(dirY) / 0.78);
                if (maxAxis < 1e-4) maxAxis = 1.0;
                double exNdc = dirX / maxAxis;
                double eyNdc = dirY / maxAxis;
                String arrow = Math.abs(exNdc) >= Math.abs(eyNdc)
                    ? (exNdc < 0 ? "◀ " : " ▶")
                    : (eyNdc > 0 ? "▲ " : "▼ ");
                String label = (arrow.equals(" ▶")) ? (b.label() + " " + dist + "m" + arrow)
                    : (arrow + b.label() + " " + dist + "m");
                int lwTag = font.width(label);
                int px = Mth.clamp((int) ((exNdc * 0.5 + 0.5) * w) - lwTag / 2, 10, Math.max(10, w - lwTag - 10));
                int py = Mth.clamp((int) ((0.5 - eyNdc * 0.5) * h) - 4, 30, Math.max(30, h - 88));
                gg.fill(px - 3, py - 2, px + lwTag + 3, py + 10, 0x88081420);
                gg.drawString(font, label, px, py, mCol, false);
            }

            // Project waypoint diamond for the physical Solar Orbital Observation Deck (恒星轨道观测站)
            Vec3 deckRel = new Vec3(StarspaceMath.DECK_X - eye.x, StarspaceMath.DECK_Y - eye.y, StarspaceMath.DECK_Z - eye.z);
            double dzDeck = deckRel.dot(look);
            if (dzDeck > 18.0) {
                double dxDeck = deckRel.dot(right);
                double dyDeck = deckRel.dot(up);
                double ndcX = dxDeck / (dzDeck * tanHalfY * aspect);
                double ndcY = dyDeck / (dzDeck * tanHalfY);
                if (Math.abs(ndcX) <= 0.94 && Math.abs(ndcY) <= 0.90) {
                    int sx = (int) ((ndcX * 0.5 + 0.5) * w);
                    int sy = (int) ((0.5 - ndcY * 0.5) * h);
                    int dCol = 0xFFFFD478;
                    gg.fill(sx - 4, sy, sx + 5, sy + 1, dCol);
                    gg.fill(sx, sy - 4, sx + 1, sy + 5, dCol);
                    String dTag = "✦ 恒星轨道观测站 " + Math.round(deckRel.length()) + "m";
                    gg.drawString(font, dTag, sx - font.width(dTag) / 2, sy + 7, dCol, true);
                }
            }

            // Right-side locked target telemetry card (auto-fit width + live Space Warper count!)
            int warpers = mc.player.getInventory().countItem(plan.sencly.Sencly.WARPER.get());
            String r1, r2, r3, r4;
            int c1, c2, c3, c4;
            if (locked.isPresent()) {
                var t = locked.get();
                double dist = t.distanceTo(ship.getX(), ship.getY(), ship.getZ());
                double spd = Math.max(20.0, ship.isPulseActive() ? ship.getDisplaySpeed() : Math.max(37.0, ship.getDisplaySpeed()));
                int eta = (int) Math.max(1, Math.round(Math.max(0.0, dist - t.atmoRadius()) / spd));
                r1 = "锁定目标：" + t.label();
                c1 = t.hasTitanium() ? 0xFFE6D4FF : 0xFF88F5FF;
                r2 = "距离：" + Math.round(dist) + " m  ·  预计 " + eta + " 秒";
                c2 = 0xFFFFFFFF;
                r3 = t.resourceNote();
                c3 = 0xFFAAD8E8;
                if (t.landable()) {
                    r4 = warpers > 0 ? ("飞入光晕着陆 · [B] 翘曲跃迁（余 " + warpers + "）") : "飞入光晕着陆 · [B] 翘曲（缺翘曲器）";
                    c4 = warpers > 0 ? 0xFF7BFFB0 : 0xFFE6D48A;
                } else {
                    r4 = "警告：恒星高温区禁止驶入";
                    c4 = 0xFFFF8855;
                }
            } else {
                r1 = "扫描中 · 转动准星锁定 3D 星球";
                c1 = 0xFFB8D4E6;
                r2 = "G 脉冲引擎 · [B] 翘曲跃迁" + (warpers > 0 ? ("（余 " + warpers + "）") : "（引力矩阵）");
                c2 = 0xFF66F0FF;
                r3 = "按住 [左键] 发射舰载采矿激光采小行星";
                c3 = 0xFFA8C8D8;
                r4 = "屏幕边缘箭头指示视野外可着陆行星";
                c4 = 0xFF7BA4BC;
            }
            int rw = Math.max(204, Math.max(Math.max(font.width(r1), font.width(r2)), Math.max(font.width(r3), font.width(r4))) + 16);
            int rx = Math.max(10, w - rw - 10), ry = targetCardY(w, h, leftCardW, rw);
            gg.fill(rx, ry, rx + rw, ry + 64, 0x9909131F);
            gg.fill(rx, ry, rx + rw, ry + 1, 0xCC4EE2EC);
            gg.drawString(font, r1, rx + 8, ry + 7, c1, false);
            gg.drawString(font, r2, rx + 8, ry + 21, c2, false);
            gg.drawString(font, r3, rx + 8, ry + 35, c3, false);
            gg.drawString(font, r4, rx + 8, ry + 49, c4, false);
        }
    }
}
