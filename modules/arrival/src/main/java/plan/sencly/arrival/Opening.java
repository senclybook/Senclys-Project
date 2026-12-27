package plan.sencly.arrival;

import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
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
@EventBusSubscriber(modid="sencly_arrival",value=Dist.CLIENT)
public final class Opening {
    public static final long LENGTH=8700;
    private static long start=-1;
    private static int shot=-1;
    private static float yaw,pitch,time,bearing;
    private static double clearance;
    private static boolean frame,oldHud;
    private static net.minecraft.client.multiplayer.ClientLevel world;
    private static int terrainTicks;

    // Start only after the current save has a local player and a real, rendered chunk.
    @SubscribeEvent public static void ready(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(mc.level!=world) {
            clear();
            if(world!=null) OpeningCue.guide=null;
            world=mc.level;
            terrainTicks=0;
        }
        if(world==null || terrainTicks>=4 || world.dimension()!=Level.OVERWORLD ||
            mc.player==null || mc.screen!=null || mc.getOverlay()!=null || !world.hasChunkAt(mc.player.blockPosition())) return;
        if(++terrainTicks==4)
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new OpeningCue.Ready());
    }

    static void stop() {
        if(start<0 && !OpeningCue.pending) return;
        var mc=Minecraft.getInstance();
        if(world!=null && world==mc.level && mc.getConnection()!=null)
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
    public static long elapsed() { return start<0?-1:Util.getMillis()-start; }
    @SubscribeEvent public static void exit(ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
        world=null;
        terrainTicks=0;
        OpeningCue.guide=null;
        OpeningCue.target=BlockPos.ZERO;
    }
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
            bearing=to.horizontalDistanceSqr()<.01?yaw:(float)toDegrees(atan2(-to.x,to.z));
            clearance=flightClearance(mc.level,player.getEyePosition());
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
    // Sample the approach once. Lift the entire path above nearby ridges and tree crowns
    // so it never snaps between different column heights as the camera descends.
    private static double flightClearance(Level level,Vec3 origin) {
        if(level==null) return 0;
        var back=Vec3.directionFromRotation(0,bearing).reverse();
        double extra=0;
        for(int i=0;i<=12;i++) {
            var eye=BlockPos.containing(origin.add(back.scale(i)));
            double t=1-i/12.0;
            for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++) {
                var p=eye.offset(x,0,z);
                if(!level.hasChunkAt(p)) continue;
                int top=level.getHeight(Heightmap.Types.WORLD_SURFACE,p.getX(),p.getZ());
                extra=max(extra,top+3-origin.y-(7+46*(1-t*t)));
            }
        }
        return extra;
    }
    public static Vec3 position(Vec3 origin) {
        double t=min(1,time/6.52);
        double height=7+46*(1-t*t)+clearance;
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
            captions(g,w,h);
            g.flush();
        } finally { g.pose().popPose(); }
    }
    private static void captions(GuiGraphics g,int width,int height) {
        var font=Minecraft.getInstance().font;
        int bottom=height-Math.max(14,height/24);
        for(var cue:OpeningCue.CAPTIONS) {
            if(time<cue.from() || time>=cue.to()) continue;
            float alpha=ramp((time-cue.from())/.16f)*ramp((cue.to()-time)/.18f);
            if(alpha<.03f) break;
            int y=bottom-Math.max(25,height/12);
            int shade=WorkshopShade.tint(0x071119,alpha*.72f);
            g.fillGradient(0,y-24,width,y+12,0x00071119,shade);
            g.fill(0,y+12,width,height,shade);
            float scale=Math.min(Math.clamp(height/280f,1f,1.5f),(width-18f)/font.width(cue.text()));
            g.pose().pushPose();
            g.pose().translate(width*.5f,y,0);
            g.pose().scale(scale,scale,1);
            g.drawString(font,cue.text(),-font.width(cue.text())/2,0,WorkshopShade.tint(0xFFF4DB,alpha),true);
            g.pose().popPose();
            break;
        }
        int half=(font.width(OpeningCue.SKIP)+1)/2;
        g.fill(width/2-half-7,bottom-4,width/2+half+7,bottom+11,0xBD07121F);
        g.drawString(font,OpeningCue.SKIP,width/2-half,bottom,0xFFFFD595,true);
    }

    // The core still posts a generic chat receipt for installations without this module.
    @SubscribeEvent public static void receipt(ClientChatReceivedEvent.System event) {
        if(!event.isOverlay() && event.getMessage().getContents() instanceof TranslatableContents text
                && text.getKey().equals("message.sencly.recovered") && !Minecraft.getInstance().options.hideGui)
            event.setCanceled(true);
    }

    private static Component nextStep(Minecraft mc) {
        for(var key:mc.options.keyMappings) {
            if(key.getName().equals("key.ftbquests.quests")) {
                if(key.isUnbound()) return Component.translatable("arrival.sencly.unbound");
                return Component.translatable("arrival.sencly.received",key.getTranslatedKeyMessage());
            }
        }
        return Component.translatable("arrival.sencly.received","J");
    }

    @SubscribeEvent public static void guide(RenderGuiEvent.Post e) {
        var info=OpeningCue.guide;
        if(frame || OpeningCue.pending || info==null) return;
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if(player==null || !player.isAlive() || player.isSpectator() || mc.options.hideGui || mc.screen!=null
                || mc.getOverlay()!=null || mc.level!=world || world==null || world.dimension()!=Level.OVERWORLD) return;
        var signal=info.beacon();
        boolean claimed=signal.stage()==OpeningCue.Stage.RECEIVED;
        long age=Util.getMillis()-info.received();
        if(age>(claimed?6000:4500)) {
            OpeningCue.guide=null;
            return;
        }
        var g=e.getGuiGraphics();
        Component message;
        float angle=0;
        if(claimed) {
            message=nextStep(mc);
        } else {
            var delta=signal.site().getCenter().subtract(player.position());
            int distance=Math.max(1,(int)round(delta.length()));
            angle=net.minecraft.util.Mth.wrapDegrees((float)toDegrees(atan2(-delta.x,delta.z))
                -mc.gameRenderer.getMainCamera().getYRot());
            String label=switch(signal.stage()) {
                case SIGNAL -> "arrival.sencly.signal";
                case WAITING -> distance<=4?"arrival.sencly.waiting":"arrival.sencly.hatch";
                default -> distance<=4?"arrival.sencly.near":"arrival.sencly.hatch";
            };
            var text=Component.translatable(label,distance);
            if(abs(angle)>135 && delta.horizontalDistanceSqr()>1) text.append(Component.translatable("arrival.sencly.behind"));
            int rise=signal.site().getY()-player.getBlockY();
            if(abs(rise)>=4) text.append(Component.translatable(rise>0?"arrival.sencly.above":"arrival.sencly.below",abs(rise)));
            message=text;
        }
        int accent=claimed?0xFF98E3CA:0xFFFFC269;
        int width=mc.font.width(message)+(claimed?0:17);
        float scale=min(1f,max(g.guiWidth()*.58f,g.guiWidth()-132f)/width);
        int y=Math.clamp(g.guiHeight()/6,46,72);
        g.pose().pushPose();
        try {
            g.pose().translate(g.guiWidth()/2f,y,405);
            g.pose().scale(scale,scale,1);
            int x=-width/2;
            g.fill(x-6,-8,x+width+6,9,0xD20A1623);
            g.fill(x-6,-8,x-5,9,accent);
            if(!claimed) {
                g.pose().pushPose();
                g.pose().translate(x+5,0,0);
                g.pose().mulPose(Axis.ZP.rotationDegrees(angle));
                // The pointer uses the live camera yaw, including rear-view and free look.
                for(int i=0;i<5;i++) g.fill(-i,-5+i,1+i,-4+i,accent);
                g.fill(-1,0,2,4,accent);
                g.pose().popPose();
                x+=17;
            }
            g.drawString(mc.font,message,x,-4,claimed?accent:0xFFFFF2DC,true);
        } finally { g.pose().popPose(); }
    }
}
