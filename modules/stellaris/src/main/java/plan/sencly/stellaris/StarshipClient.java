package plan.sencly.stellaris;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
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

/** Flight inputs, camera effects and hooks. */
public final class StarshipClient {
    private StarshipClient() {}

    static final KeyMapping KEY_CHART=new KeyMapping("key.sencly_stellaris.chart",InputConstants.Type.KEYSYM,
        InputConstants.KEY_H,"key.categories.sencly");
    static final KeyMapping KEY_PULSE = new KeyMapping(
        "key.sencly_stellaris.pulse_drive",
        InputConstants.Type.KEYSYM,
        InputConstants.KEY_Z,
        "key.categories.sencly"
    );

    static final KeyMapping KEY_WARP = new KeyMapping(
        "key.sencly_stellaris.warp_jump",
        InputConstants.Type.KEYSYM,
        InputConstants.KEY_B,
        "key.categories.sencly"
    );

    @EventBusSubscriber(modid = "sencly_stellaris", value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent
        public static void registerKeys(RegisterKeyMappingsEvent event) {
            event.register(KEY_PULSE);
            event.register(KEY_WARP);
            event.register(KEY_CHART);
        }

        @SubscribeEvent
        public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(StarshipEntity.TYPE.get(), StarshipRenderer::new);
        }

        @SubscribeEvent
        public static void registerDimEffects(RegisterDimensionSpecialEffectsEvent event) {
            event.register(ResourceLocation.parse(StarspaceMath.STAR_SPACE_ID), new StarSpaceEffects());
            event.register(ResourceLocation.parse("sencly_stellaris:planet"),new PlanetSky());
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

    @EventBusSubscriber(modid = "sencly_stellaris", value = Dist.CLIENT)
    public static final class GameEvents {
        private static float pulseFovBoost = 0.0f;
        private static int clientLaserTick = 0;
        private static final FlightView<CameraType> view = new FlightView<>();

        static void transit(boolean continuing, boolean warpSound) {
            var player = Minecraft.getInstance().player;
            if (continuing) view.transit(player == null ? null : player.getVehicle());
            else view.finishTransit();
            if (warpSound) ShipAudio.warp();
        }

        private static void leaveFlight(Minecraft game) {
            ShipAudio.engine(null);
            var previous = view.reset();
            if (previous != null) game.options.setCameraType(previous);
        }

        private static void flightView(Minecraft game) {
            var player = game.player;
            var seat = player == null ? null : player.getVehicle();
            var ship = seat instanceof StarshipEntity s ? s : null;
            if (seat != null && ship == null || player != null && player.isDeadOrDying()) view.finishTransit();
            var current = game.options.getCameraType();
            var next = view.update(ship, current, CameraType.THIRD_PERSON_BACK);
            if (current != next) game.options.setCameraType(next);
            ShipAudio.engine(ship);
        }

        @SubscribeEvent
        public static void follow(CalculateDetachedCameraDistanceEvent event) {
            var eye = event.getCamera().getEntity();
            if (eye != null && eye == Minecraft.getInstance().player && eye.getVehicle() instanceof StarshipEntity) {
                // NeoForge applies the normal wall collision test after this event.
                float frame = event.isCameraFlipped() ? 10.6f : 14.6f + pulseFovBoost * .078f;
                event.setDistance(Math.max(frame, event.getDistance()));
            }
        }

        @SubscribeEvent
        public static void handsOnControls(RenderHandEvent event) {
            var player=Minecraft.getInstance().player;
            if(player!=null&&player.getVehicle() instanceof StarshipEntity)event.setCanceled(true);
        }

        @SubscribeEvent
        public static void enclosedPilot(RenderPlayerEvent.Pre event) {
            if (event.getEntity().getVehicle() instanceof StarshipEntity) event.setCanceled(true);
        }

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
            leaveFlight(Minecraft.getInstance());
            StarshipNet.resetClient();
            pulseFovBoost = 0.0f;
            clientLaserTick = 0;
            lastWarpSeat = null;
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            var mc = Minecraft.getInstance();
            flightView(mc);
            boolean open=false;
            while(KEY_CHART.consumeClick())open=true;
            if(open&&mc.player!=null&&mc.player.getVehicle() instanceof StarshipEntity&&mc.screen==null)
                PacketDistributor.sendToServer(new FlightChart.Select(-1));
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

            if (ship.isInStarSpace() || ship.hasPulseCannon()) {
                int cadence = ship.hasPulseCannon() ? 2 : 4;
                if (mc.options.keyAttack.isDown()) {
                    if (clientLaserTick++ % cadence == 0) {
                        PacketDistributor.sendToServer(new StarshipNet.StarshipAction(
                            ship.getId(), StarshipNet.ACTION_MINING_LASER));
                    }
                } else {
                    clientLaserTick = 0;
                }
            } else {
                clientLaserTick = 0;
            }
            if (ship.isInStarSpace() && warp) {
                PacketDistributor.sendToServer(new StarshipNet.StarshipAction(
                    ship.getId(), StarshipNet.ACTION_WARP_JUMP));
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

            if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY){
                if(inSpace)StellarRenderer.renderStarSystem(event,mc);
                else StellarRenderer.surface(event,mc);
            }
            if (ship != null && event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
                if (ship.isPulseActive()) {
                    StellarRenderer.renderPulseStreaks(event, mc, ship, 0.45f, 0.92f, 1.0f);
                } else if (ship.getReentryTicks() > 0) {
                    StellarRenderer.renderPulseStreaks(event, mc, ship, 1.0f, 0.52f, 0.14f);
                } else if (!inSpace && ship.getY() > StarspaceMath.ATMO_FADE_START) {
                    float f = (float) StarspaceMath.atmosphereFactor(ship.getY());
                    if (f > 0.25f) StellarRenderer.renderPulseStreaks(event, mc, ship, 0.72f, 0.88f, 1.0f);
                }
            }
        }

        @SubscribeEvent public static void onRenderHud(RenderGuiEvent.Post event){FlightInstruments.render(event,pulseFovBoost);}
    }
}
