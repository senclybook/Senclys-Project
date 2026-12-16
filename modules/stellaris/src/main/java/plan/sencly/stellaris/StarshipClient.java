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

    /** Sleek 3D multi-part starfighter mesh rendered from crisp metallic/glass/emissive block primitives. */
    private static final class StarshipRenderer extends EntityRenderer<StarshipEntity> {
        private static final Block HULL = Blocks.QUARTZ_BLOCK;
        private static final Block ARMOR = Blocks.POLISHED_DEEPSLATE;
        private static final Block TRIM = Blocks.CUT_COPPER;
        private static final Block WING = Blocks.IRON_BLOCK;
        private static final Block CANOPY = Blocks.LIGHT_BLUE_STAINED_GLASS;
        private static final Block ENGINE = Blocks.SEA_LANTERN;
        private static final Block PULSE_GLOW = Blocks.DIAMOND_BLOCK;

        StarshipRenderer(EntityRendererProvider.Context ctx) {
            super(ctx);
            this.shadowRadius = 1.2f;
        }

        @Override
        public ResourceLocation getTextureLocation(StarshipEntity entity) {
            return ResourceLocation.parse("minecraft:textures/block/iron_block.png");
        }

        @Override
        public void render(StarshipEntity ship, float yaw, float partialTick, PoseStack pose,
                           MultiBufferSource buf, int packedLight) {
            super.render(ship, yaw, partialTick, pose, buf, packedLight);
            var mc = Minecraft.getInstance();
            // Hide bulky nose hull only if local player is seated in first-person so view stays crystal clear
            boolean localFirstPerson = mc.player != null && mc.player.getVehicle() == ship
                && mc.options.getCameraType().isFirstPerson();

            float smoothYaw = Mth.lerp(partialTick, ship.yRotO, ship.getYRot());
            float smoothPitch = Mth.lerp(partialTick, ship.xRotO, ship.getXRot());
            float roll = ship.getRollDegrees();
            int light = ship.isInStarSpace() ? LightTexture.FULL_BRIGHT : packedLight;

            pose.pushPose();
            pose.translate(0.0, 0.72, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(-smoothYaw));
            pose.mulPose(Axis.XP.rotationDegrees(smoothPitch));
            pose.mulPose(Axis.ZP.rotationDegrees(roll));

            if (localFirstPerson) {
                // Sleek cockpit dashboard + nose wingtips visible in first-person
                part(mc, pose, buf, ARMOR, 0.0f, -0.52f, 1.35f, 1.45f, 0.14f, 0.65f, light);
                part(mc, pose, buf, TRIM, 0.0f, -0.45f, 1.95f, 0.65f, 0.12f, 0.95f, light);
                for (int s : new int[]{-1, 1}) {
                    part(mc, pose, buf, ARMOR, s * 0.76f, -0.15f, 1.05f, 0.08f, 0.72f, 0.08f, light);
                    part(mc, pose, buf, WING, s * 1.45f, -0.35f, 0.95f, 1.1f, 0.10f, 0.85f, light);
                    part(mc, pose, buf, ENGINE, s * 1.95f, -0.32f, 1.10f, 0.16f, 0.12f, 0.35f, LightTexture.FULL_BRIGHT);
                }
            } else {
                // Full external 3D starfighter body
                // Central fuselage + pointed nose
                part(mc, pose, buf, HULL, 0.0f, 0.0f, 0.25f, 1.15f, 0.58f, 2.35f, light);
                part(mc, pose, buf, ARMOR, 0.0f, -0.12f, 1.85f, 0.78f, 0.38f, 1.25f, light);
                part(mc, pose, buf, TRIM, 0.0f, -0.16f, 2.70f, 0.38f, 0.22f, 0.75f, light);
                // Pressurized canopy
                part(mc, pose, buf, CANOPY, 0.0f, 0.36f, 0.45f, 0.86f, 0.42f, 1.35f, LightTexture.FULL_BRIGHT);
                // Dorsal spine + vertical tail fin
                part(mc, pose, buf, ARMOR, 0.0f, 0.32f, -0.85f, 0.54f, 0.36f, 1.05f, light);
                part(mc, pose, buf, TRIM, 0.0f, 0.72f, -1.05f, 0.14f, 0.62f, 0.78f, light);
                // Twin swept delta wings + wingtip plasma stabilizers
                for (int s : new int[]{-1, 1}) {
                    part(mc, pose, buf, WING, s * 1.32f, -0.08f, -0.15f, 1.65f, 0.14f, 1.45f, light);
                    part(mc, pose, buf, ARMOR, s * 2.28f, -0.02f, -0.45f, 0.55f, 0.16f, 1.15f, light);
                    part(mc, pose, buf, TRIM, s * 2.55f, 0.10f, -0.60f, 0.12f, 0.42f, 0.85f, light);
                    // Twin rear thruster nacelles
                    part(mc, pose, buf, ARMOR, s * 0.68f, -0.04f, -1.20f, 0.52f, 0.46f, 1.05f, light);
                    Block flame = ship.isPulseActive() ? PULSE_GLOW : ENGINE;
                    float flare = ship.isPulseActive() ? 0.95f : (ship.getDisplaySpeed() > 2.0f ? 0.45f : 0.16f);
                    part(mc, pose, buf, flame, s * 0.68f, -0.04f, -1.72f - flare * 0.45f,
                        0.32f, 0.32f, flare, LightTexture.FULL_BRIGHT);
                }
            }
            pose.popPose();
        }

        private static void part(Minecraft mc, PoseStack pose, MultiBufferSource buf, Block block,
                                 float x, float y, float z, float sx, float sy, float sz, int light) {
            pose.pushPose();
            pose.translate(x, y, z);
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

            // 1. Deep 360-degree starfield anchored around camera (never clipped)
            var quads = source.getBuffer(RenderType.debugQuads());
            PoseStack.Pose p = pose.last();
            for (int i = 0; i < STAR_DIRS.length; i++) {
                float dx = STAR_DIRS[i][0], dy = STAR_DIRS[i][1], dz = STAR_DIRS[i][2];
                float d = 195.0f;
                float cx = dx * d, cy = dy * d, cz = dz * d;
                float sz = (i % 9 == 0) ? 1.15f : 0.62f;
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

                // Perspective-preserving far projection: keeps angular size exact across 4,000+ blocks!
                double scale = dist > 165.0 ? (165.0 / dist) : 1.0;
                float rx = (float) (dx * scale);
                float ry = (float) (dy * scale);
                float rz = (float) (dz * scale);
                float visR = (float) Math.max(1.8, body.radius() * scale);

                // Direction from planet to Sun for authentic day/night terminator lighting
                double sx = sun.x() - body.x(), sy = sun.y() - body.y(), sz = sun.z() - body.z();
                double sl = Math.max(1.0, Math.sqrt(sx * sx + sy * sy + sz * sz));
                float ldx = (float) (sx / sl), ldy = (float) (sy / sl), ldz = (float) (sz / sl);

                drawShadedSphere(quads, p, rx, ry, rz, visR, body.coreRgb(), body.bandRgb(),
                    body.star(), ldx, ldy, ldz, timeSpin * 0.08f);
            }
            source.endBatch(RenderType.debugQuads());

            // 3. Additive glowing Atmospheric Halos & Solar Corona
            var glow = source.getBuffer(RenderType.lightning());
            for (StarspaceMath.Body body : ordered) {
                double dx = body.x() - camPos.x;
                double dy = body.y() - camPos.y;
                double dz = body.z() - camPos.z;
                double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dist < 1.0) continue;
                double scale = dist > 165.0 ? (165.0 / dist) : 1.0;
                float rx = (float) (dx * scale);
                float ry = (float) (dy * scale);
                float rz = (float) (dz * scale);
                float haloR = (float) Math.max(2.4, body.atmoRadius() * scale * (body.star() ? 1.15 : 0.72));
                int col = body.atmoRgb();
                float r = ((col >> 16) & 255) / 255f, g = ((col >> 8) & 255) / 255f, b = (col & 255) / 255f;
                drawHaloShell(glow, p, rx, ry, rz, haloR, r, g, b, body.star() ? 0.30f : 0.16f);
                if (body.star() && StarshipNet.clientDysonSails > 0) {
                    float visR = (float) Math.max(1.8, body.radius() * scale);
                    drawDysonSwarmRings(glow, p, rx, ry, rz, visR, StarshipNet.clientDysonSails, timeSpin);
                }
            }
            source.endBatch(RenderType.lightning());
        }

        /** Renders live orbiting golden-cyan Dyson Swarm solar sail rings around the central star! */
        private static void drawDysonSwarmRings(VertexConsumer out, PoseStack.Pose pose,
                                                float cx, float cy, float cz, float sunVisR,
                                                int activeSails, float timeSpin) {
            float density = DysonMath.ringVisualDensity(activeSails);
            int nodesPerRing = Math.max(12, Math.min(48, (int) (12 + density * 36)));
            float sailSz = Math.max(0.28f, sunVisR * 0.065f);
            for (int ring = 0; ring < 2; ring++) {
                float orbitR = sunVisR * (ring == 0 ? 1.52f : 1.88f);
                float tilt = ring == 0 ? 0.36f : -0.42f;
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
            int stacks = 10, slices = 16;
            float cr = ((coreRgb >> 16) & 255) / 255f, cg = ((coreRgb >> 8) & 255) / 255f, cb = (coreRgb & 255) / 255f;
            float br = ((bandRgb >> 16) & 255) / 255f, bg = ((bandRgb >> 8) & 255) / 255f, bb = (bandRgb & 255) / 255f;

            for (int i = 0; i < stacks; i++) {
                float lat0 = (float) (-Math.PI / 2.0 + Math.PI * i / stacks);
                float lat1 = (float) (-Math.PI / 2.0 + Math.PI * (i + 1) / stacks);
                float y0 = (float) Math.sin(lat0), r0 = (float) Math.cos(lat0);
                float y1 = (float) Math.sin(lat1), r1 = (float) Math.cos(lat1);
                boolean band = (i == 3 || i == 5 || i == 6);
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

                    float shade = emissive ? 1.0f : Mth.clamp(0.24f + 0.78f * Math.max(0.0f, nx * ldx + ny * ldy + nz * ldz), 0.20f, 1.0f);
                    float rr = polar ? Mth.lerp(0.45f, cr, 0.94f) : (band ? br : cr);
                    float gg = polar ? Mth.lerp(0.45f, cg, 0.96f) : (band ? bg : cg);
                    float bb2 = polar ? Mth.lerp(0.45f, cb, 1.00f) : (band ? bb : cb);

                    // Outward counter-clockwise winding (p00 -> p01 -> p11 -> p10) so front faces are never culled
                    quad(out, pose,
                        cx + x00 * radius, cy + y0 * radius, cz + z00 * radius,
                        cx + x01 * radius, cy + y1 * radius, cz + z01 * radius,
                        cx + x11 * radius, cy + y1 * radius, cz + z11 * radius,
                        cx + x10 * radius, cy + y0 * radius, cz + z10 * radius,
                        rr * shade, gg * shade, bb2 * shade, 1.0f);
                }
            }
        }

        private static void drawHaloShell(VertexConsumer out, PoseStack.Pose pose,
                                          float cx, float cy, float cz, float radius,
                                          float r, float g, float b, float alpha) {
            int stacks = 6, slices = 12;
            for (int i = 0; i < stacks; i++) {
                float lat0 = (float) (-Math.PI / 2.0 + Math.PI * i / stacks);
                float lat1 = (float) (-Math.PI / 2.0 + Math.PI * (i + 1) / stacks);
                float y0 = (float) Math.sin(lat0), r0 = (float) Math.cos(lat0);
                float y1 = (float) Math.sin(lat1), r1 = (float) Math.cos(lat1);
                for (int j = 0; j < slices; j++) {
                    float lon0 = (float) (2.0 * Math.PI * j / slices);
                    float lon1 = (float) (2.0 * Math.PI * (j + 1) / slices);
                    float x00 = (float) Math.cos(lon0) * r0, z00 = (float) Math.sin(lon0) * r0;
                    float x10 = (float) Math.cos(lon1) * r0, z10 = (float) Math.sin(lon1) * r0;
                    float x11 = (float) Math.cos(lon1) * r1, z11 = (float) Math.sin(lon1) * r1;
                    float x01 = (float) Math.cos(lon0) * r1, z01 = (float) Math.sin(lon0) * r1;
                    quad(out, pose,
                        cx + x00 * radius, cy + y0 * radius, cz + z00 * radius,
                        cx + x01 * radius, cy + y1 * radius, cz + z01 * radius,
                        cx + x11 * radius, cy + y1 * radius, cz + z11 * radius,
                        cx + x10 * radius, cy + y0 * radius, cz + z10 * radius,
                        r, g, b, alpha);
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
                    String eva = "【微重力太空行走 EVA】 按 Space 微推上升 · 靠近星舰右键返舱";
                    int ew = font.width(eva) + 16;
                    int ex = (w - ew) / 2;
                    gg.fill(ex, 8, ex + ew, 24, 0x990A1624);
                    gg.fill(ex, 23, ex + ew, 24, 0xCC7FFFD4);
                    gg.drawString(font, eva, ex + 8, 12, 0xFFE6FAFF, false);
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
                    ? "  |  ☀ 戴森云 " + StarshipNet.clientDysonSails + "/" + DysonMath.MAX_SWARM_SAILS : "");
            int topW = font.width(topText) + 18;
            int topX = (w - topW) / 2;
            gg.fill(topX, 8, topX + topW, 24, 0x990A1624);
            gg.fill(topX, 23, topX + topW, 24, 0xCC4EE2EC);
            gg.drawString(font, topText, topX + 9, 12, 0xFFE6FAFF, false);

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
            int lx = 10, ly = h - 76;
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

            if (inSpace) {
                renderSpacePlanetMarkers(gg, font, mc, ship, w, h, lw);
            } else {
                String hint = "W/S 推力 · 鼠标转向 · Space 垂直拉升 · Ctrl 下降 · 过 Y=380 直入 3D 太空";
                int hw = font.width(hint);
                gg.drawString(font, hint, (w - hw) / 2, h - 18, 0xCCCCE8F8, true);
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
                r2 = "G 脉冲引擎 · [B] 翘曲跃迁" + (warpers > 0 ? ("（余 " + warpers + "）") : "（绿矩阵）");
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
