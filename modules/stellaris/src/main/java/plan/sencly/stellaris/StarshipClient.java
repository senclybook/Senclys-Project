package plan.sencly.stellaris;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import plan.sencly.ControlDeck;
import plan.sencly.OrbitView;
import plan.sencly.SectorAtlas;
import plan.sencly.Sencly;
import plan.sencly.WorldAtlas;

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
        public static void reload(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) resources -> PlanetTextures.clear());
        }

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
        private static java.util.UUID jumpSeat;
        private static int chargingSystem=-1, wake, missingSeat;

        static void transit(boolean continuing, boolean warpSound) {
            view.pilotStatus(continuing);
            if (warpSound) ShipAudio.warp();
        }

        private static void leaveFlight(Minecraft game) {
            ShipAudio.engine(null);
            var previous = view.reset();
            if (previous != null) game.options.setCameraType(previous);
        }

        private static void flightView(Minecraft game) {
            var player = game.player;
            boolean dead = player != null && player.isDeadOrDying();
            var seat = player == null || dead ? null : player.getVehicle();
            var ship = seat instanceof StarshipEntity s ? s : null;
            if (dead || (seat != null && ship == null)) view.pilotStatus(false);
            var current = game.options.getCameraType();
            var next = view.update(ship != null, current, CameraType.THIRD_PERSON_BACK);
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

        // A slow chunk transfer can batch the last few packets of a jump. Start the
        // visual wake on the first usable frame in the destination system. The ship
        // still uses the server's authoritative 16 ticks for movement and fuel.
        private static void updateWake(StarshipEntity ship) {
            missingSeat=0;
            if (ship==null || !ship.isInStarSpace()) {
                jumpSeat=null;
                chargingSystem=-1;
                wake=0;
                return;
            }
            if (!ship.getUUID().equals(jumpSeat)) {
                jumpSeat=ship.getUUID();
                chargingSystem=-1;
                wake=0;
            }
            int system=StarspaceMath.systemOf(ship.getX());
            if (chargingSystem>=0 && chargingSystem!=system) {
                wake=StarspaceMath.WAKE_TICKS;
                chargingSystem=-1;
            } else if (wake>0) wake--;
            else chargingSystem=ship.warpTicks()>0 ? system : -1;
        }

        static int visualWarp(StarshipEntity ship) {
            return wake>0 && ship.getUUID().equals(jumpSeat) ? -wake : ship.warpTicks();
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
            PlanetTextures.clear();
            StellarRenderer.clearRelief();
            StarshipNet.resetClient();
            pulseFovBoost = 0.0f;
            clientLaserTick = 0;
            lastWarpSeat = null;
            updateWake(null);
        }

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            var mc = Minecraft.getInstance();
            flightView(mc);
            boolean open=false;
            while(KEY_CHART.consumeClick())open=true;
            if(open&&mc.player!=null&&mc.player.getVehicle() instanceof StarshipEntity&&mc.screen==null)
                PacketDistributor.sendToServer(new FlightChart.Select(-1));
            boolean warpPressed = pollWarp(mc.player != null && mc.level != null && mc.screen == null
                && mc.player.getVehicle() instanceof StarshipEntity current && current.isInStarSpace() ? current : null);
            if (mc.player == null || mc.level == null) {
                updateWake(null);
                return;
            }
            if (!(mc.player.getVehicle() instanceof StarshipEntity ship)) {
                // A jump can briefly replace the client instance. Forget stale effects on dismount.
                if (jumpSeat!=null && (++missingSeat>20 || mc.level.dimension()!=StarshipEntity.STAR_SPACE_KEY))
                    updateWake(null);
                pulseFovBoost = Mth.lerp(0.18f, pulseFovBoost, 0.0f);
                return;
            }
            var atlas=WorldAtlas.client();
            if (atlas!=null && !ship.isInStarSpace() && ship.getY()>StarspaceMath.ATMO_FADE_START) {
                String dim=mc.level.dimension().location().toString();
                PlanetTextures.prepare(atlas,StarshipNet.clientBodies,atlas.system(dim,0),dim);
            }
            float targetBoost=0;
            updateWake(ship);
            int warp=visualWarp(ship);
            if (warp>0) {
                float progress=warp/(float)StarspaceMath.WARP_TICKS;
                targetBoost=34*progress*progress;
                mc.player.setYRot(Mth.rotLerp(.28f,mc.player.getYRot(),ship.getYRot()));
                mc.player.setXRot(Mth.lerp(.28f,mc.player.getXRot(),ship.getXRot()));
                var survey=FlightChart.instruments;
                if (atlas!=null && survey!=null && atlas.active(survey.course())) {
                    var dest=atlas.slot(survey.course());
                    PlanetTextures.prepare(atlas,StarshipNet.clientBodies,dest.system(),dest.dimension());
                }
            } else if (warp<0) targetBoost=-warp*1.5f;
            else if (ship.isPulseActive()) targetBoost=3+13*Math.clamp(ship.getDisplaySpeed()/280f,0f,1f);
            else if (ship.ignitionTicks()>0) targetBoost=-4*ship.ignitionTicks()/(float)StarspaceMath.PULSE_TICKS;
            pulseFovBoost=Mth.lerp(.22f,pulseFovBoost,targetBoost);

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
            if (ship.isInStarSpace() && warpPressed) {
                PacketDistributor.sendToServer(new StarshipNet.StarshipAction(
                    ship.getId(), StarshipNet.ACTION_WARP_JUMP));
            }
        }

        @SubscribeEvent
        public static void onComputeFov(ViewportEvent.ComputeFov event) {
            if (Math.abs(pulseFovBoost) > 0.05f) {
                event.setFOV(Math.clamp(event.getFOV() + pulseFovBoost, 20.0, 145.0));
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
                if (!inSpace) StellarRenderer.renderRelief(event,mc);
                if (ship.entryHeat()>0) {
                    StellarRenderer.renderPulseStreaks(event, mc, ship, 1.0f, 0.52f, 0.14f);
                } else if (visualWarp(ship)!=0 || ship.isPulseActive() || ship.ignitionTicks()>0) {
                    StellarRenderer.renderPulseStreaks(event, mc, ship, 0.45f, 0.92f, 1.0f);
                } else if (!inSpace && ship.getY() > StarspaceMath.ATMO_FADE_START) {
                    float f = (float) StarspaceMath.atmosphereFactor(ship.getY());
                    if (f > 0.25f) StellarRenderer.renderPulseStreaks(event, mc, ship, 0.72f, 0.88f, 1.0f);
                }
            }
        }

        @SubscribeEvent public static void onRenderHud(RenderGuiEvent.Post event){AerospaceHud.render(event,pulseFovBoost);}
    }

    /** Pure compass & heading wrap math (kept independent of MC statics so offline unit tests can call it safely). */
    static final class Heading {
        private Heading(){}
        static float wrap(float degrees){
            if(!Float.isFinite(degrees))return 0f;
            float r=degrees%360f;
            if(r<0f)r+=360f;
            return r>=360f||r==0f?0f:r;
        }
        static float delta(float targetDeg,float currentDeg){
            if(!Float.isFinite(targetDeg)||!Float.isFinite(currentDeg))return 0f;
            float d=wrap(targetDeg)-wrap(currentDeg);
            if(d>180f)d-=360f;
            else if(d<=-180f)d+=360f;
            return d==0f?0f:d;
        }
        static float fromYaw(float mcYaw){
            return wrap(mcYaw+180f);
        }
        static float bearing(double dx,double dz){
            if(!Double.isFinite(dx)||!Double.isFinite(dz)||(dx==0&&dz==0))return 0f;
            return wrap((float)Math.toDegrees(Math.atan2(dx,-dz)));
        }
        static String cardinalLabel(int deg){
            return switch(Math.floorMod(deg,360)){
                case 0 -> "N";
                case 45 -> "NE";
                case 90 -> "E";
                case 135 -> "SE";
                case 180 -> "S";
                case 225 -> "SW";
                case 270 -> "W";
                case 315 -> "NW";
                default -> null;
            };
        }
    }

    /** Unified White-Orange Aerospace Glass 2D flight instrument HUD overlay. */
    private static final class AerospaceHud {
        private AerospaceHud(){}
        private static final int SLATE_TOP=0xDC0A1524;
        private static final int SLATE_BOT=0xEA060E19;
        private static final int BORDER_STEEL=0xFF2B4660;
        private static final int CYAN=ControlDeck.AERO_CYAN;
        private static final int ORANGE=ControlDeck.AERO_ORANGE;
        private static final int CERAMIC=ControlDeck.AERO_CERAMIC;
        private static final int ICE=ControlDeck.ICE;
        private static final int VIOLET=0xFFA8B8FF;
        private static final int WARN_RED=0xFFFF4A3D;

        private static int withAlpha(int rgb,int a){
            return (Math.clamp(a,0,255)<<24)|(rgb&0x00FFFFFF);
        }
        private static String tr(String k,Object... args){
            return Component.translatable("cockpit.sencly."+k,args).getString();
        }
        private static void drawText(GuiGraphics gui,String s,int x,int y,int w,int color){
            ControlDeck.fit(gui,Component.literal(s),x,y,w,color);
        }
        private static String length(double metres){
            return metres>=1000?String.format(Locale.ROOT,"%.2f km",metres/1000):Math.round(metres)+" m";
        }
        private static String time(int seconds){
            return String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);
        }
        private static boolean focused(StarshipEntity ship){
            return GameEvents.visualWarp(ship)!=0||ship.ignitionTicks()>0||ship.entryHeat()>0;
        }
        private static boolean approaching(StarshipEntity ship,StarspaceMath.Body body){
            return body.distanceTo(ship.getX(),ship.getY(),ship.getZ())<body.distanceTo(ship.xo,ship.yo,ship.zo)-.01;
        }
        private static boolean braking(StarshipEntity ship){
            for(var b:StarshipNet.clientBodies)
                if(b.distanceTo(ship.getX(),ship.getY(),ship.getZ())-b.atmoRadius()<StarspaceMath.APPROACH_RANGE
                    &&approaching(ship,b))return true;
            return false;
        }
        private static int cardY(int w,int h){return h-(w<610?124:96);}
        private static String orbitStatus(){
            return OrbitView.sails()==0&&OrbitView.built()==0?"":"  ·  "+
                Component.translatable("flight.sencly.orbit",OrbitView.sails(),OrbitView.built()).getString();
        }

        private static void glassPanel(GuiGraphics g,int x,int y,int w,int h,int accent,boolean dualStripe){
            if(w<8||h<8)return;
            int r=x+w,b=y+h;
            g.fillGradient(x,y,r,b,SLATE_TOP,SLATE_BOT);
            for(int sy=y+3;sy<b-2;sy+=3)g.fill(x+1,sy,r-1,sy+1,0x07E7F4FF);
            g.renderOutline(x,y,w,h,BORDER_STEEL);
            g.fill(x+2,y+1,r-2,y+2,0x24F4F4EB);
            if(dualStripe){
                int orangeW=Math.clamp(w/4,18,52);
                int cyanEnd=Math.min(r-4,x+4+orangeW+Math.clamp(w/3,24,78));
                g.fill(x+2,y,Math.min(r-2,x+2+orangeW),y+1,ORANGE);
                g.fill(Math.min(r-2,x+4+orangeW),y,cyanEnd,y+1,accent);
            }else{
                g.fill(x+4,y,r-4,y+1,withAlpha(accent,180));
            }
            // Precision White-Orange Aerospace corner L-brackets
            int arm=Math.min(5,Math.min(w,h)/2);
            int cTop=accent,cAlt=accent==ORANGE?CYAN:ORANGE;
            g.fill(x,y,x+arm,y+1,cTop);g.fill(x,y,x+1,y+arm,cTop);g.fill(x,y,x+1,y+1,CERAMIC);
            g.fill(r-arm,y,r,y+1,cAlt);g.fill(r-1,y,r,y+arm,cAlt);g.fill(r-1,y,r,y+1,CERAMIC);
            g.fill(x,b-1,x+arm,b,cAlt);g.fill(x,b-arm,x+1,b,cAlt);g.fill(x,b-1,x+1,b,CERAMIC);
            g.fill(r-arm,b-1,r,b,cTop);g.fill(r-1,b-arm,r,b,cTop);g.fill(r-1,b-1,r,b,CERAMIC);
        }

        private static void glow(GuiGraphics g,int w,int h,int rgb,float opacity){
            int width=Math.min(42,Math.max(12,h/10));
            int full=(int)(opacity*164)<<24|rgb;
            g.fillGradient(0,0,w,width,full,rgb);
            g.fillGradient(0,h-width,w,h,rgb,full);
            for(int x=0;x<width;x++){
                float f=1-x/(float)width;
                int a=(int)(opacity*166*f*f);
                if(a<2)break;
                int color=a<<24|rgb;
                g.fill(x,0,x+1,h,color);
                g.fill(w-x-1,0,w-x,h,color);
            }
        }

        private record Beacon(String text,int x,int y,int color){}
        private static final class Markers {
            private final List<StarspaceMath.Caption> occupied=new ArrayList<>();
            private final List<Beacon> labels=new ArrayList<>();
            void reserve(int x,int y,int radius){
                occupied.add(new StarspaceMath.Caption(x-radius,y-radius,2*radius));
                if(radius>5)occupied.add(new StarspaceMath.Caption(x-radius,y+radius-8,2*radius));
            }
            void label(String text,int x,int y,int color,boolean locked){
                var b=new Beacon(text,x,y,color);
                if(locked)labels.addFirst(b);else labels.add(b);
            }
            void render(GuiGraphics g,Font font,int w,int h,int topBound){
                int bottom=Math.max(topBound+8,cardY(w,h)-14);
                for(var b:labels){
                    int width=font.width(b.text);
                    int x=Mth.clamp(b.x-width/2,10,Math.max(10,w-width-10));
                    int y=StarspaceMath.captionRow(occupied,x,width,b.y,topBound,bottom);
                    if(y<0)continue;
                    g.fill(x-5,y-2,x+width+4,y+10,0xB8081320);
                    g.fill(x-5,y-2,x-3,y+10,b.color);
                    g.fill(x-5,y+9,x+width+4,y+10,withAlpha(b.color,110));
                    g.drawString(font,b.text,x,y,b.color,false);
                }
            }
        }

        private static Optional<StarspaceMath.Body> resolveFocus(Minecraft mc,StarshipEntity ship){
            if(!ship.isInStarSpace()||StarshipNet.clientBodies.isEmpty())return Optional.empty();
            var camera=mc.gameRenderer.getMainCamera();
            Vec3 eye=camera.getPosition();
            Vec3 look=new Vec3(camera.getLookVector());
            int curSys=StarspaceMath.systemOf(eye.x);
            var visible=StarspaceMath.visible(StarshipNet.clientBodies,curSys);
            var locked=StarspaceMath.targetUnderReticle(visible,eye.x,eye.y,eye.z,look.x,look.y,look.z,11.0);
            var survey=FlightChart.instruments;
            var atlas=WorldAtlas.client();
            if(atlas!=null&&survey!=null&&atlas.active(survey.course())
                &&(locked.isEmpty()||atlas.slot(survey.course()).system()!=curSys||ship.warpTicks()>0)){
                return StarspaceMath.findByDimension(StarshipNet.clientBodies,atlas.slot(survey.course()).dimension());
            }
            return locked;
        }

        static void render(RenderGuiEvent.Post event,float pulseFovBoost){
            var mc=Minecraft.getInstance();
            if(mc.player==null||mc.level==null||mc.options.hideGui||mc.screen instanceof ChartScreen)return;
            GuiGraphics gg=event.getGuiGraphics();
            Font font=mc.font;
            int w=gg.guiWidth();
            int h=gg.guiHeight();
            if(!(mc.player.getVehicle() instanceof StarshipEntity ship)){
                if(mc.level.dimension().equals(StarshipEntity.STAR_SPACE_KEY)){
                    String eva="EVA"+orbitStatus();
                    int ew=font.width(eva)+16;
                    int ex=(w-ew)/2;
                    glassPanel(gg,ex,8,ew,16,CYAN,false);
                    gg.fill(ex+3,11,ex+5,21,ORANGE);
                    gg.drawString(font,eva,ex+9,12,ICE,false);
                }
                return;
            }
            boolean inSpace=ship.isInStarSpace();
            int warp=GameEvents.visualWarp(ship);
            float heat=ship.entryHeat();
            boolean reentry=heat>0||ship.getReentryTicks()>0;

            if(heat>0)glow(gg,w,h,0xff5719,heat);
            else if(warp>0)glow(gg,w,h,0x665aff,warp/(float)StarspaceMath.WARP_TICKS*.75f);
            else if(warp<0){
                float fade=-warp/(float)StarspaceMath.WAKE_TICKS;
                gg.fill(0,0,w,h,(int)(210*fade*fade*fade)<<24|0xd5fcff);
                glow(gg,w,h,0x9bffff,fade);
            }else if(ship.isPulseActive())glow(gg,w,h,0x29cadd,.24f);

            int modeAccent=reentry?ORANGE:warp!=0?VIOLET:ship.isPulseActive()?0xFFCCFFF8:CYAN;
            int topY=FlightInstruments.telemetryY(h,mc.level.dimension()==Level.OVERWORLD);
            Optional<StarspaceMath.Body> focus=resolveFocus(mc,ship);

            // 1. Top-Center Aerospace Heading Compass Tape (clears Jade & Overworld rescue beacon!)
            float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
            float heading=Heading.fromYaw(Mth.rotLerp(partial,mc.player.yRotO,mc.player.getYRot()));
            renderCompassTape(gg,font,mc,w,topY,heading,modeAccent,focus);

            // 2. Compact Aerospace Telemetry Header Strip
            String dimId=mc.level.dimension().location().toString();
            String zone=inSpace?tr("space")
                :StarspaceMath.findByDimension(StarshipNet.clientBodies,dimId)
                    .map(b->tr("air",b.label())).orElse(dimId);
            String topText=tr("header",zone,Math.round(ship.getY()),String.format(Locale.ROOT,"%.1f",ship.getDisplaySpeed()))
                +(inSpace?orbitStatus():"");
            int topW=Math.min(w-12,font.width(topText)+20);
            int topX=(w-topW)/2;
            int headerY=topY+16;
            glassPanel(gg,topX,headerY,topW,14,modeAccent,true);
            drawText(gg,topText,topX+10,headerY+3,topW-20,ICE);

            // 3. Left Aerospace Glass Flight Instrument Card
            int maxFuel=ship.clientMaxFuel();
            int fuelPct=Math.min(100,ship.getFuel()*100/Math.max(1,maxFuel));
            boolean lowFuel=fuelPct<15;
            String fuelLine="FUEL · "+tr("fuel",fuelPct);
            String altBadge="ALT "+Math.round(ship.getY());
            int hullPct=Math.min(100,ship.clientIntegrity()*100/Math.max(1,ship.clientMaxIntegrity()));
            var modTags=new ArrayList<String>();
            if(ship.hasWarpStabilizer())modTags.add(tr("mod_warp"));
            if(ship.hasPulseCannon())modTags.add(tr("mod_cannon"));
            if(ship.hasHeavyHold())modTags.add(tr("mod_hold"));
            String cabinLine=tr("cabin")+" · "+tr("hull",hullPct)
                +(modTags.isEmpty()?"":" · "+String.join("/",modTags));
            String statusLine;
            int statusCol;
            boolean brake=inSpace&&ship.isPulseActive()&&braking(ship);
            if(inSpace){
                if(warp>0)statusLine=tr("warp_charge",Math.round(100f*warp/StarspaceMath.WARP_TICKS),FlightChart.key("warp_jump"));
                else if(warp<0)statusLine=tr("warp_exit");
                else if(heat>0)statusLine=tr("entry");
                else if(brake)statusLine=tr("gravity_brake");
                else if(ship.isPulseActive())statusLine=tr(ship.getDisplaySpeed()<ship.pulseLimit()*19.6?"accelerate":"burst");
                else if(ship.ignitionTicks()>0)statusLine=tr("ignition",100*ship.ignitionTicks()/StarspaceMath.PULSE_TICKS);
                else statusLine=tr("orbital",FlightChart.key("pulse_drive"));
                statusCol=heat>0||brake?0xFFFFA454:warp!=0?VIOLET:0xFF89F6FF;
            }else{
                double rise=ship.getY()-ship.yo;
                if(ship.getReentryTicks()>0)statusLine=tr("decel");
                else if(ship.onGround())statusLine=tr("landed");
                else if(rise<-.015)statusLine=tr("descending",Math.round(ship.getY()));
                else if(rise>.015){
                    int pct=Math.clamp((int)Math.round(ship.getY()*100/StarspaceMath.EXIT_ALTITUDE),0,100);
                    statusLine=tr("ascent",pct,Math.round(ship.getY()));
                }else statusLine=tr("level",Math.round(ship.getY()));
                statusCol=ship.getReentryTicks()>0?0xFFFFA844:0xFFB8D4E6;
            }

            int warpers=mc.player.getInventory().countItem(Sencly.WARPER.get());
            String speedStr=String.format(Locale.ROOT,"%.1f m/s",ship.getDisplaySpeed());
            String modeTag=reentry?"大气再入":warp!=0?"曲速通道":ship.isPulseActive()?"脉冲推进":(inSpace&&warpers>0?"曲速就绪":"常规巡航");
            int minLeft=Math.max(font.width(cabinLine)+24,font.width(statusLine)+20);
            int lw=Math.min(inSpace?(w-24)/2:w-20,Math.max(172,minLeft));
            int lx=8,ly=cardY(w,h),lh=72;
            int leftAccent=lowFuel?WARN_RED:modeAccent;
            glassPanel(gg,lx,ly,lw,lh,leftAccent,true);

            int barW=lw-16;
            int altW=font.width(altBadge)+4;
            drawText(gg,fuelLine,lx+8,ly+6,Math.max(40,barW-altW-4),lowFuel?WARN_RED:0xFF9AF4E8);
            drawText(gg,altBadge,lx+lw-8-altW+4,ly+6,altW,0xFFB9DCF0);
            ControlDeck.flowBar(gg,lx+8,ly+16,barW,6,ship.getFuel(),Math.max(1,maxFuel),
                lowFuel?WARN_RED:CYAN,ship.isFastOrReentering()||lowFuel);

            double maxSpeed=!inSpace?StarspaceMath.PLANET_MAX_SPEED
                :ship.isPulseActive()?ship.pulseLimit():StarspaceMath.CRUISE_MAX_SPEED;
            int speedPct=Math.clamp(Math.round(ship.getDisplaySpeed()/(float)(20.0*maxSpeed)*100f),0,100);
            int spdW=font.width(speedStr)+4;
            drawText(gg,modeTag,lx+8,ly+25,Math.max(40,barW-spdW-4),modeAccent);
            drawText(gg,speedStr,lx+lw-8-spdW+4,ly+25,spdW,CERAMIC);
            int throttleCol=reentry||brake?ORANGE:warp!=0?VIOLET:ship.isPulseActive()?0xFFCCFFF8:CYAN;
            long throttleVal=warp>0?warp:warp<0?-warp:speedPct;
            long throttleCap=warp>0?StarspaceMath.WARP_TICKS:warp<0?StarspaceMath.WAKE_TICKS:100;
            ControlDeck.flowBar(gg,lx+8,ly+35,barW,5,throttleVal,throttleCap,throttleCol,ship.getDisplaySpeed()>.4f||warp!=0);

            int ledCol=lowFuel?WARN_RED:reentry?ORANGE:warp!=0?VIOLET:0xFF5AE8D4;
            ControlDeck.statusLed(gg,lx+8,ly+45,ledCol,lowFuel||reentry||warp!=0||ship.isPulseActive());
            drawText(gg,cabinLine,lx+17,ly+44,lw-25,hullPct<35?0xFFFFAA55:0xFF8EF4DC);
            drawText(gg,statusLine,lx+8,ly+57,lw-16,statusCol);

            // 4. Center Aerospace Bracket Reticle
            int cx=w/2,cy=h/2;
            int retCol=withAlpha(modeAccent,ship.isPulseActive()||warp!=0||reentry?228:165);
            gg.fill(cx-13,cy,cx-6,cy+1,retCol);
            gg.fill(cx+7,cy,cx+14,cy+1,retCol);
            gg.fill(cx,cy-13,cx+1,cy-6,retCol);
            gg.fill(cx,cy+7,cx+1,cy+14,retCol);
            int pip=withAlpha(ORANGE,185);
            gg.fill(cx-13,cy-1,cx-12,cy+2,pip);
            gg.fill(cx+13,cy-1,cx+14,cy+2,pip);
            gg.fill(cx-1,cy-13,cx+2,cy-12,pip);
            gg.fill(cx-1,cy+13,cx+2,cy+14,pip);

            // 5. Controls Legend & Pulsing Warning Pills (Re-entry / Low Fuel / Warp Charge)
            int subY=topY+32;
            boolean isFocused=focused(ship);
            if(!isFocused){
                String hint=tr(inSpace?"space_hint":"surface_hint",FlightChart.key("chart"),
                    FlightChart.key("pulse_drive"),FlightChart.key("warp_jump"));
                int hw=Math.min(w-12,font.width(hint)+18);
                int hx=(w-hw)/2;
                gg.fill(hx,subY,hx+hw,subY+13,0xA807111D);
                gg.fill(hx,subY,hx+hw,subY+1,0x552E506C);
                gg.fill(hx,subY+12,hx+hw,subY+13,0x552E506C);
                gg.fill(hx,subY,hx+2,subY+13,withAlpha(CYAN,175));
                gg.fill(hx+hw-2,subY,hx+hw,subY+13,withAlpha(ORANGE,175));
                drawText(gg,hint,hx+9,subY+2,hw-18,0xFFCCE8F8);
            }
            if(reentry){
                String warn="⚠ 大气再入 · "+(inSpace?tr("entry"):tr("decel"));
                renderWarningPill(gg,font,w/2,subY,Math.min(w-16,font.width(warn)+24),warn,ORANGE,true);
            }else if(warp>0){
                String warn="◈ "+tr("warp_charge",Math.round(100f*warp/StarspaceMath.WARP_TICKS),FlightChart.key("warp_jump"));
                renderWarningPill(gg,font,w/2,subY,Math.min(w-16,font.width(warn)+24),warn,VIOLET,true);
            }
            if(lowFuel){
                String warn="⚠ FUEL "+fuelPct+"% · 燃料告急";
                renderWarningPill(gg,font,lx+lw/2,ly-16,lw,warn,WARN_RED,false);
            }

            if(inSpace){
                int topBound=Math.max(82,topY+48);
                renderSpacePlanetMarkers(gg,font,mc,ship,w,h,lw,topBound,pulseFovBoost,warpers);
            }
        }

        private static void renderCompassTape(GuiGraphics gg,Font font,Minecraft mc,int w,int topY,
                                              float heading,int accent,Optional<StarspaceMath.Body> focus){
            int cx=w/2;
            int tapeW=Math.min(w-28,206);
            int tapeX=cx-tapeW/2;
            int tapeH=14;
            glassPanel(gg,tapeX,topY,tapeW,tapeH,accent,false);

            float pxPerDeg=(tapeW-10)/130f;
            gg.enableScissor(tapeX+3,topY+1,tapeX+tapeW-3,topY+tapeH-1);
            try{
                for(int deg=0;deg<360;deg+=15){
                    float rel=Heading.delta(deg,heading);
                    if(Math.abs(rel)>68f)continue;
                    int tx=Math.round(cx+rel*pxPerDeg);
                    boolean cardinal=deg%90==0;
                    boolean inter=deg%45==0;
                    int tickH=cardinal?4:inter?3:2;
                    int tickCol=deg==0?ORANGE:cardinal?CERAMIC:inter?0xFF7CA5C2:0x885C819D;
                    gg.fill(tx,topY+tapeH-1-tickH,tx+1,topY+tapeH-1,tickCol);
                    String lbl=Heading.cardinalLabel(deg);
                    if(lbl!=null){
                        float scale=cardinal?.78f:.64f;
                        int lw=font.width(lbl);
                        int col=deg==0?0xFFFF9B32:cardinal?CERAMIC:0xFF7FA3BD;
                        var pose=gg.pose();
                        pose.pushPose();
                        try{
                            pose.translate(tx-lw*scale*.5f,topY+(cardinal?2.5f:3.5f),0);
                            pose.scale(scale,scale,1f);
                            gg.drawString(font,lbl,0,0,col,false);
                        }finally{pose.popPose();}
                    }
                }
                if(focus.isPresent()){
                    var t=focus.get();
                    Vec3 eye=mc.gameRenderer.getMainCamera().getPosition();
                    float wpBearing=Heading.bearing(t.x()-eye.x,t.z()-eye.z);
                    float wpDelta=Heading.delta(wpBearing,heading);
                    int wpCol=t.gasGiant()?0xFFFFC866:t.hasTitanium()?0xFFD9C2FF:ORANGE;
                    if(Math.abs(wpDelta)<=62f){
                        int wx=Math.round(cx+wpDelta*pxPerDeg);
                        // Crisp glowing target waypoint diamond caret on the heading tape
                        gg.fill(wx,topY+2,wx+1,topY+7,wpCol);
                        gg.fill(wx-1,topY+3,wx+2,topY+6,wpCol);
                        gg.fill(wx-2,topY+4,wx+3,topY+5,CERAMIC);
                        gg.fill(wx,topY+7,wx+1,topY+tapeH-2,withAlpha(wpCol,165));
                    }else{
                        boolean left=wpDelta<0;
                        int edgeX=left?tapeX+5:tapeX+tapeW-10;
                        int pulseA=(int)(155+100*Math.abs(Mth.sin((float)(Util.getMillis()*0.006))));
                        gg.drawString(font,left?"◀":"▶",edgeX,topY+3,withAlpha(wpCol,pulseA),false);
                    }
                }
            }finally{
                gg.disableScissor();
            }
            // Center lubber caret pointing onto active heading
            gg.fill(cx-2,topY,cx+3,topY+1,ORANGE);
            gg.fill(cx-1,topY+1,cx+2,topY+2,ORANGE);
            gg.fill(cx,topY+2,cx+1,topY+3,CERAMIC);
            // Compact numeric heading readout badge flanking right of compass tape
            int badgeW=30;
            int badgeX=tapeX+tapeW+3;
            if(badgeX+badgeW<=w-4){
                glassPanel(gg,badgeX,topY,badgeW,tapeH,accent,false);
                String hdg=String.format(Locale.ROOT,"%03d°",Math.round(heading)%360);
                ControlDeck.center(gg,Component.literal(hdg),badgeX+2,topY+3,badgeW-4,ICE);
            }
        }

        private static void renderWarningPill(GuiGraphics gg,Font font,int centerX,int y,int width,
                                              String text,int accent,boolean centeredPill){
            float pulse=.55f+.45f*Mth.sin((float)(Util.getMillis()*0.009));
            int w=Math.max(48,width);
            int x=centerX-w/2;
            int h=13;
            int bgFill=withAlpha(accent,Math.round(32+40*pulse));
            int border=withAlpha(accent,Math.round(165+90*pulse));
            gg.fill(x,y,x+w,y+h,0xDC11090B);
            gg.fill(x+1,y+1,x+w-1,y+h-1,bgFill);
            gg.renderOutline(x,y,w,h,border);
            gg.fill(x+1,y+2,x+3,y+h-2,accent);
            gg.fill(x+w-3,y+2,x+w-1,y+h-2,accent);
            int ink=centeredPill?CERAMIC:0xFFFFDDD4;
            ControlDeck.center(gg,Component.literal(text),x+5,y+2,w-10,ink);
        }

        private static void renderSpacePlanetMarkers(GuiGraphics gg,Font font,Minecraft mc,
                                                     StarshipEntity ship,int w,int h,int leftCardW,
                                                     int topBound,float pulseFovBoost,int warpers){
            var camera=mc.gameRenderer.getMainCamera();
            Vec3 eye=camera.getPosition();
            Vec3 look=new Vec3(camera.getLookVector());
            Vec3 right=new Vec3(camera.getLeftVector()).reverse();
            Vec3 up=new Vec3(camera.getUpVector());

            double fovRad=Math.toRadians(mc.options.fov().get()+pulseFovBoost);
            double tanHalfY=Math.tan(fovRad*0.5);
            double aspect=(double)w/Math.max(1,h);
            if(StarshipNet.clientBodies.isEmpty()){
                String warning=tr("bad_chart");
                gg.drawString(font,warning,10,h-22,0xFFFF8855,true);
                return;
            }

            int curSys=StarspaceMath.systemOf(eye.x);
            var visible=StarspaceMath.visible(StarshipNet.clientBodies,curSys);
            var locked=StarspaceMath.targetUnderReticle(
                visible,eye.x,eye.y,eye.z,look.x,look.y,look.z,11.0);
            var survey=FlightChart.instruments;
            boolean active=focused(ship);
            var markers=new Markers();
            markers.reserve(w/2,h/2,14);

            for(StarspaceMath.Body b:visible){
                Vec3 rel=new Vec3(b.x()-eye.x,b.y()-eye.y,b.z()-eye.z);
                double z=rel.dot(look);
                double x=rel.dot(right);
                double y=rel.dot(up);
                double dist=Math.max(0,b.distanceTo(ship.getX(),ship.getY(),ship.getZ())-b.atmoRadius());
                boolean isLocked=locked.isPresent()&&locked.get().id().equals(b.id());
                boolean selected=b.landable()&&survey!=null&&survey.course()==SectorAtlas.slot(b.dimensionId());
                if(active&&!isLocked&&!selected&&!(b.star()&&dist<800))continue;
                if(ship.warpTicks()>0)continue;
                int mCol=isLocked?0xFF66FFFF:b.gasGiant()?0xFFFFD088:b.blackHole()?0xFFC888FF
                    :(b.hasTitanium()?0xFFD9C2FF:(b.star()?0xFFFFCC66:0xFF9AD8FF));

                if(z>12.0){
                    double ndcX=x/(z*tanHalfY*aspect);
                    double ndcY=y/(z*tanHalfY);
                    if(Math.abs(ndcX)<=0.96&&Math.abs(ndcY)<=0.92){
                        int sx=(int)((ndcX*0.5+0.5)*w);
                        int sy=(int)((0.5-ndcY*0.5)*h);
                        int box=isLocked?11:6;
                        int arm=isLocked?5:3;
                        gg.fill(sx-box,sy-box,sx-box+arm,sy-box+1,mCol);
                        gg.fill(sx-box,sy-box,sx-box+1,sy-box+arm,mCol);
                        gg.fill(sx+box-arm+1,sy-box,sx+box+1,sy-box+1,mCol);
                        gg.fill(sx+box,sy-box,sx+box+1,sy-box+arm,mCol);
                        gg.fill(sx-box,sy+box,sx-box+arm,sy+box+1,mCol);
                        gg.fill(sx-box,sy+box-arm+1,sx-box+1,sy+box+1,mCol);
                        gg.fill(sx+box-arm+1,sy+box,sx+box+1,sy+box+1,mCol);
                        gg.fill(sx+box,sy+box-arm+1,sx+box+1,sy+box+1,mCol);
                        if(isLocked||selected){
                            gg.fill(sx-box-2,sy,sx-box,sy+1,ORANGE);
                            gg.fill(sx+box+1,sy,sx+box+3,sy+1,ORANGE);
                        }
                        String tag=b.label()+" "+length(dist);
                        markers.reserve(sx,sy,box);
                        if(!isLocked||dist>StarspaceMath.APPROACH_RANGE)
                            markers.label(tag,sx,sy+box+5,mCol,isLocked);
                        continue;
                    }
                }

                if(!b.landable()&&!b.gasGiant()||!selected&&survey!=null&&survey.course()>=0)continue;
                double dirX=z>1.0?(x/(z*tanHalfY*aspect)):x;
                double dirY=z>1.0?(y/(z*tanHalfY)):y;
                if(Math.abs(dirX)<1e-4&&Math.abs(dirY)<1e-4)dirX=1.0;
                double maxAxis=Math.max(Math.abs(dirX)/0.92,Math.abs(dirY)/0.78);
                if(maxAxis<1e-4)maxAxis=1.0;
                double exNdc=dirX/maxAxis;
                double eyNdc=dirY/maxAxis;
                String arrow=Math.abs(exNdc)>=Math.abs(eyNdc)
                    ?(exNdc<0?"◀ ":" ▶")
                    :(eyNdc>0?"▲ ":"▼ ");
                String label=arrow.equals(" ▶")?(b.label()+" "+length(dist)+arrow)
                    :(arrow+b.label()+" "+length(dist));
                markers.label(label,(int)((exNdc*.5+.5)*w),(int)((.5-eyNdc*.5)*h)-4,mCol,isLocked);
            }

            // Physical observation deck beacon
            double deckX=StarspaceMath.DECK_X+curSys*(double)SectorAtlas.SYSTEM_GAP;
            Vec3 deckRel=new Vec3(deckX-eye.x,StarspaceMath.DECK_Y-eye.y,StarspaceMath.DECK_Z-eye.z);
            double dzDeck=deckRel.dot(look);
            if(!active&&dzDeck>18){
                double ndcX=deckRel.dot(right)/(dzDeck*tanHalfY*aspect);
                double ndcY=deckRel.dot(up)/(dzDeck*tanHalfY);
                if(Math.abs(ndcX)<=0.94&&Math.abs(ndcY)<=0.90){
                    int sx=(int)((ndcX*0.5+0.5)*w);
                    int sy=(int)((0.5-ndcY*0.5)*h);
                    int dCol=0xFFFFD478;
                    gg.fill(sx-4,sy,sx+5,sy+1,dCol);
                    gg.fill(sx,sy-4,sx+1,sy+5,dCol);
                    markers.reserve(sx,sy,4);
                    markers.label(tr("station",length(deckRel.length())),sx,sy+9,dCol,false);
                }
            }

            // Derelict Freighter distress beacons
            boolean pulseBeacon=(Util.getMillis()/450L)%2L==0L;
            if(!active)for(double[] dPos:StarspaceMath.derelicts(curSys)){
                Vec3 dRel=new Vec3(dPos[0]-eye.x,dPos[1]-eye.y,dPos[2]-eye.z);
                double dzD=dRel.dot(look);
                if(dzD<=14.0)continue;
                double ndcX=dRel.dot(right)/(dzD*tanHalfY*aspect);
                double ndcY=dRel.dot(up)/(dzD*tanHalfY);
                if(Math.abs(ndcX)>0.94||Math.abs(ndcY)>0.90)continue;
                int sx=(int)((ndcX*0.5+0.5)*w);
                int sy=(int)((0.5-ndcY*0.5)*h);
                int bCol=pulseBeacon?0xFFFFAA33:0xFFCC7722;
                gg.fill(sx-3,sy-3,sx+4,sy-2,bCol);
                gg.fill(sx-3,sy+3,sx+4,sy+4,bCol);
                gg.fill(sx-3,sy-3,sx-2,sy+4,bCol);
                gg.fill(sx+3,sy-3,sx+4,sy+4,bCol);
                markers.reserve(sx,sy,3);
                markers.label(tr("derelict",length(dRel.length())),sx,sy+10,bCol,false);
            }
            markers.render(gg,font,w,h,topBound);

            // Right-side Aerospace Glass Target Telemetry Card
            String r1,r2,r3,r4;
            int c1,c2,c3,c4;
            var atlas=WorldAtlas.client();
            var focus=locked;
            if(atlas!=null&&survey!=null&&atlas.active(survey.course())
                &&(focus.isEmpty()||atlas.slot(survey.course()).system()!=curSys||ship.warpTicks()>0))
                focus=StarspaceMath.findByDimension(StarshipNet.clientBodies,atlas.slot(survey.course()).dimension());
            double progress=-1;
            String r5=null;
            int rightAccent=CYAN;
            if(focus.isPresent()){
                var t=focus.get();
                double dist=t.distanceTo(ship.getX(),ship.getY(),ship.getZ());
                boolean jump=StarspaceMath.systemOf(t.x())!=curSys;
                double gap=Math.max(0,dist-t.atmoRadius());
                int eta=StarspaceMath.arrivalSeconds(gap,t.distanceTo(ship.xo,ship.yo,ship.zo)-dist,ship.getDisplaySpeed());
                if(!jump&&ship.isPulseActive()&&eta>0&&locked.isPresent()){
                    int predicted=StarspaceMath.pulseTicks(visible,t,ship.getX(),ship.getY(),ship.getZ(),
                        ship.getDisplaySpeed()/20,ship.pulseLimit(),StarspaceMath.pulseThrust(ship.gravityDrive()),0);
                    eta=Math.max(1,Math.ceilDiv(predicted,20));
                }
                r1=locked.isPresent()&&!jump?tr("target",t.label()):NavText.text("course",t.label()).getString();
                c1=t.hasTitanium()?0xFFE6D4FF:0xFF88F5FF;
                if(ship.warpTicks()>0){
                    rightAccent=VIOLET;
                    progress=ship.warpTicks()/(double)StarspaceMath.WARP_TICKS;
                    r2=tr("jump_eta",length(gap),String.format(Locale.ROOT,"%.1f",(StarspaceMath.WARP_TICKS-ship.warpTicks())/20.0));
                }else if(jump){
                    rightAccent=VIOLET;
                    Vec3 course=new Vec3(t.x()-eye.x,t.y()-eye.y,t.z()-eye.z).normalize();
                    int bearing=(int)Math.round(Math.toDegrees(Math.atan2(course.dot(right),course.dot(look))));
                    r2=tr("heading",length(gap),bearing<0?"◀":"▶",Math.abs(bearing));
                }else{
                    progress=1-Math.clamp(gap/StarspaceMath.APPROACH_RANGE,0,1);
                    r2=eta<0?NavText.text("holding",length(gap)).getString():tr("distance",length(gap),time(eta));
                }
                c2=0xFFFFFFFF;
                r3=Component.translatable(t.resourceNote()).getString();
                c3=0xFFAAD8E8;
                if(t.landable()){
                    r4=warpers>0?tr("approach",warpers,FlightChart.key("warp_jump")):tr("ordinary");
                    c4=warpers>0?0xFF7BFFB0:0xFFE6D48A;
                    var planet=atlas==null?null:atlas.find(t.dimensionId()).orElse(null);
                    if(planet!=null&&survey!=null){
                        r1+=" · "+NavText.landed(survey,planet).getString()+" · "+NavText.titanium(planet).getString();
                        r3=NavText.rare(planet).getString();
                        r5=NavText.operations(survey,planet,atlas).getString();
                    }
                    if(jump||ship.warpTicks()>0){
                        r4=tr("cross",FlightChart.key("warp_jump"),warpers);
                        c4=0xFFC8ABFF;
                    }else if(locked.isPresent()&&approaching(ship,t)&&gap<StarspaceMath.APPROACH_RANGE){
                        rightAccent=ORANGE;
                        r4=NavText.text("brake",Math.round(20*StarspaceMath.gravityWellCap(gap,ship.pulseLimit()))).getString();
                        c4=0xFFFFBA65;
                    }
                }else if(t.gasGiant()){
                    rightAccent=ORANGE;
                    var giant=atlas==null?null:atlas.gasGiant(curSys).orElse(null);
                    if(giant!=null&&dist<=giant.deployRadius()){
                        r4=tr("collector_ready");
                        c4=0xFF63F7D4;
                    }else if(giant!=null){
                        r4=tr("collector_range",length(dist-giant.deployRadius()));
                        c4=0xFFFFD088;
                    }else{
                        r4=tr("collector");
                        c4=0xFF7BFFB0;
                    }
                    if(survey!=null)r5=NavText.collectors(survey,curSys).getString();
                }else{
                    rightAccent=ORANGE;
                    r4=tr("avoid");
                    c4=0xFFFF8855;
                }
            }else{
                r1=tr("reticle");
                c1=0xFFB8D4E6;
                r2=tr("drive",warpers,FlightChart.key("pulse_drive"),FlightChart.key("warp_jump"));
                c2=0xFF66F0FF;
                r3=tr("beam");
                c3=0xFFA8C8D8;
                r4=tr("arrows");
                c4=0xFF7BA4BC;
            }
            if(active&&focus.isPresent()){
                r5=null;
                if(ship.warpTicks()>0){
                    r4=Sencly.WARPER.get().getDescription().getString()+" × "+warpers;
                    c4=0xFFC8ABFF;
                }
            }
            boolean showWarpPill=warpers>0&&ship.warpTicks()==0;
            int pillW=showWarpPill?ControlDeck.rateBadgeWidth("曲速就绪"):0;
            int widest=Math.max(Math.max(font.width(r1)+(showWarpPill?pillW+6:0),font.width(r2)),
                Math.max(font.width(r3),font.width(r4)));
            if(r5!=null)widest=Math.max(widest,font.width(r5));
            int rw=Math.min(w-leftCardW-24,Math.max(182,widest+18));
            int rx=w-rw-8,ry=cardY(w,h),rh=72;
            glassPanel(gg,rx,ry,rw,rh,rightAccent,true);

            int line=r5==null?13:11;
            int first=ry+(r5==null?7:5);
            int r1MaxW=showWarpPill&&rw>pillW+56?rw-18-pillW-4:rw-16;
            drawText(gg,r1,rx+8,first,r1MaxW,c1);
            if(showWarpPill&&rw>pillW+56){
                ControlDeck.rateBadge(gg,rx+rw-8-pillW,r5==null?first-1:first-2,pillW,"曲速就绪",VIOLET);
            }
            drawText(gg,r2,rx+8,first+line,rw-16,c2);
            drawText(gg,r3,rx+8,first+line*2,rw-16,c3);
            drawText(gg,r4,rx+8,first+line*3,rw-16,c4);
            if(r5!=null)drawText(gg,r5,rx+8,first+line*4,rw-16,0xFFA3E5DD);
            if(progress>=0){
                int barCol=ship.warpTicks()>0?VIOLET:progress>.88?ORANGE:CYAN;
                ControlDeck.flowBar(gg,rx+8,ry+rh-9,rw-16,5,Math.round(progress*1000),1000,barCol,
                    ship.warpTicks()>0||ship.isFastOrReentering());
            }
        }
    }
}
