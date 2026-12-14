package plan.sencly;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;
import static java.lang.Math.*;

/** First-person arrival. No screen, player teleport, key capture or persistent option changes. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class Opening {
    static final long LENGTH=8700;
    private static long start=-1;
    private static int shot=-1;
    private static float yaw,pitch,time,bearing;
    private static boolean frame,oldHud;
    private static net.minecraft.client.multiplayer.ClientLevel world;
    private static int terrainTicks;

    // Start only after the current save has a local player and a real, rendered chunk.
    @SubscribeEvent public static void ready(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(mc.level!=world) {
            clear();
            world=mc.level;
            terrainTicks=0;
        }
        if(world==null || terrainTicks>=4 || world.dimension()!=net.minecraft.world.level.Level.OVERWORLD ||
            mc.player==null || mc.screen!=null || mc.getOverlay()!=null || !world.hasChunkAt(mc.player.blockPosition())) return;
        if(++terrainTicks==4)
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new OpeningCue.Ready());
    }

    static void stop() {
        var mc=Minecraft.getInstance();
        if((start>=0 || OpeningCue.pending) && world!=null && world==mc.level && mc.getConnection()!=null)
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new OpeningCue.Finished());
        clear();
    }
    private static void clear() {
        OpeningCue.pending=false;
        start=-1;
        shot=-1;
        restoreHud();
    }
    private static void restoreHud() {
        if(frame) Minecraft.getInstance().options.hideGui=oldHud;
        frame=false;
    }
    static long elapsed() { return start<0?-1:Util.getMillis()-start; }
    @SubscribeEvent public static void exit(ClientPlayerNetworkEvent.LoggingOut e) { clear(); world=null; terrainTicks=0; OpeningCue.target=net.minecraft.core.BlockPos.ZERO; }
    @SubscribeEvent public static void key(InputEvent.Key e) {
        if(e.getAction()==GLFW.GLFW_PRESS && Minecraft.getInstance().screen==null) stop();
    }
    @SubscribeEvent public static void mouse(InputEvent.MouseButton.Pre e) {
        if(e.getAction()==GLFW.GLFW_PRESS && Minecraft.getInstance().screen==null) stop();
    }
    @SubscribeEvent public static void wheel(InputEvent.MouseScrollingEvent e) {
        if(Minecraft.getInstance().screen==null) stop();
    }

    @SubscribeEvent public static void begin(RenderFrameEvent.Pre event) {
        restoreHud();
        if(!OpeningCue.pending && start<0) return;
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if(mc.screen!=null || mc.getOverlay()!=null || mc.level==null || player==null) {
            if(start>=0) stop();
            return;
        }
        var keys=mc.options;
        if(player.hurtTime>0 || !player.isAlive() || player.isUnderWater() || player.isOnFire()
            || keys.keyUp.isDown() || keys.keyDown.isDown() || keys.keyLeft.isDown() || keys.keyRight.isDown()
            || keys.keyJump.isDown() || keys.keyUse.isDown() || keys.keyAttack.isDown()) {
            stop();
            return;
        }
        if(start<0) {
            start=Util.getMillis();
            OpeningCue.pending=false;
            yaw=player.getYRot(); pitch=player.getXRot();
            var to=OpeningCue.target.getCenter().subtract(player.position());
            bearing=(float)toDegrees(atan2(-to.x,to.z));
        }
        long ms=elapsed();
        if(ms>=LENGTH || (ms>500 && (abs(yaw-player.getYRot())>8 || abs(pitch-player.getXRot())>8))) {
            stop();
            return;
        }
        time=ms/1000f;
        int current=ms<1150?0:ms<4160?1:ms<4780?2:ms<6310?3:4;
        if(current!=shot) {
            shot=current;
            switch(shot) {
                case 0 -> player.playSound(SoundEvents.IRON_DOOR_OPEN,.35f,.65f);
                case 1 -> player.playSound(SoundEvents.FIRECHARGE_USE,.43f,.67f);
                case 2 -> player.playSound(SoundEvents.GENERIC_EXPLODE.value(),.24f,.65f);
                case 3 -> player.playSound(SoundEvents.GENERIC_EXPLODE.value(),.39f,.98f);
                case 4 -> player.playSound(SoundEvents.FIRECHARGE_USE,.21f,.58f);
            }
        }
        oldHud=keys.hideGui;
        keys.hideGui=true; // includes vanilla toasts, restored within this frame
        frame=true;
    }
    @SubscribeEvent public static void gui(RenderGuiEvent.Pre e) {
        if(!frame) return;
        e.setCanceled(true);
        transition(e.getGuiGraphics());
    }
    @SubscribeEvent public static void hand(RenderHandEvent e) { if(frame) e.setCanceled(true); }

    public static boolean airborne() { return frame && time<6.52f; }
    public static Vec3 position(Vec3 origin) {
        double t=min(1,time/6.52);
        double height=7+46*(1-t*t);
        return origin.add(Vec3.directionFromRotation(0,bearing).scale(-12*(1-t))).add(0,height,0);
    }
    static float ramp(float x) {
        x=clamp(x,0,1);
        return x*x*(3-2*x);
    }
    @SubscribeEvent public static void view(ViewportEvent.ComputeCameraAngles e) {
        if(!frame || e.getCamera()!=Minecraft.getInstance().gameRenderer.getMainCamera()) return;
        if(airborne()) {
            float jump=ramp((time-.64f)/1.33f);
            float turn=ramp((time-1.15f)/1.64f);
            float plunge=ramp((time-5.04f)/1.53f);
            float pulse=(float)(sin(32*time)*exp(-3*max(0,time-4.4)))*ramp((time-4.16f)/.22f);
            e.setYaw(bearing-137*(1-turn)-12*(1-plunge)+2*(float)sin(2*time));
            e.setPitch(18+21*jump-46*turn+44*plunge+pulse*2);
            e.setRoll(-13*(float)sin(PI*turn)+5*(float)sin(2.1*time)*jump+3*pulse);
        } else {
            float wake=1-ramp((time-6.9f)/1.75f);
            e.setPitch(e.getPitch()+min(28,89-e.getPitch())*wake);
            e.setRoll(-5*wake);
        }
    }
    @SubscribeEvent public static void cockpit(RenderLevelStageEvent e) {
        if(airborne() && e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL) Cab.render(e,time);
    }
    @SubscribeEvent public static void finish(RenderFrameEvent.Post event) {
        restoreHud();
    }
    private static void transition(GuiGraphics g) {
        g.pose().pushPose();
        try {
            g.pose().translate(0,0,410);
            int w=g.guiWidth(),h=g.guiHeight();
            float impact=ramp((time-6.20f)/.23f);
            float blackout=ramp((time-6.41f)/.11f);
            float wake=ramp((time-6.84f)/1.12f);
            float enter=1-ramp((time-.06f)/.43f);
            float veil=max(enter,blackout*(1-wake));
            if(time>4.17f && time<5.34f) {
                double flare=max(0,1-abs(time-4.33)/.16)+max(0,1-abs(time-4.84)/.21);
                if(flare>0) g.fill(0,0,w,h,((int)(60*flare)<<24)|0xffb261);
            }
            if(time<6.52f && impact>0)
                g.fill(0,0,w,h,((int)(255*impact)<<24)|0xffd39d);
            if(veil>0)
                g.fill(0,0,w,h,((int)(255*veil)<<24)|0x070911);
            int band=(int)(h*(.03f*(1-ramp((time-7.08f)/1.65f))+.48f*blackout*(1-wake)));
            if(band>0) {
                g.fill(0,0,w,band,0xff06070d);
                g.fill(0,h-band,w,h,0xff06070d);
            }
            g.flush();
        } finally { g.pose().popPose(); }
    }
}
