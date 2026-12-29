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
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;
import plan.sencly.FxSounds;
import static java.lang.Math.*;

/** First-person orbital drop-pod insertion. No screen, player teleport, key capture or persistent option changes. */
@EventBusSubscriber(modid="sencly_arrival",value=Dist.CLIENT)
public final class Opening {
    public static final long LENGTH=8200;
    private static final float TOUCHDOWN=6.22f;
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
        int current=ms<1900?0:ms<4200?1:ms<6050?2:ms<6900?3:4;
        if(current!=shot) {
            shot=current;
            switch(shot) {
                case 0 -> player.playSound(FxSounds.SHIP_REENTRY.get(),.40f,.94f);
                case 1 -> player.playSound(FxSounds.SHIP_IGNITION.get(),.36f,.98f);
                case 2 -> player.playSound(FxSounds.SHIP_PULSE.get(),.38f,.84f);
                case 3 -> player.playSound(FxSounds.SHIP_STOW.get(),.46f,.95f);
                case 4 -> player.playSound(FxSounds.UI_CLICK.get(),.34f,1.04f);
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

    public static boolean airborne() { return frame && time<TOUCHDOWN; }

    private static double altitude(double t) {
        double left=max(0,1-t);
        return 5+58*pow(left,2.15)+clearance;
    }

    // Sample the approach once so the glide path stays cleanly above ridges and tree crowns.
    private static double flightClearance(Level level,Vec3 origin) {
        if(level==null) return 0;
        var back=Vec3.directionFromRotation(0,bearing).reverse();
        double extra=0;
        for(int i=0;i<=18;i++) {
            var eye=BlockPos.containing(origin.add(back.scale(i)));
            double t=1-i/18.0;
            for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++) {
                var p=eye.offset(x,0,z);
                if(!level.hasChunkAt(p)) continue;
                int top=level.getHeight(Heightmap.Types.WORLD_SURFACE,p.getX(),p.getZ());
                extra=max(extra,top+3-origin.y-(5+58*pow(max(0,1-t),2.15)));
            }
        }
        return extra;
    }

    public static Vec3 position(Vec3 origin) {
        double t=min(1,time/TOUCHDOWN);
        double approach=1-pow(1-t,1.65);
        return origin.add(Vec3.directionFromRotation(0,bearing).scale(-18*(1-approach))).add(0,altitude(t),0);
    }

    static float ramp(float x) {
        x=clamp(x,0,1);
        return x*x*(3-2*x);
    }

    @SubscribeEvent public static void view(ViewportEvent.ComputeCameraAngles e) {
        if(!frame || e.getCamera()!=Minecraft.getInstance().gameRenderer.getMainCamera()) return;
        if(airborne()) {
            float glide=ramp(time/TOUCHDOWN);
            float burn=ramp((time-4.10f)/.45f)*(1-ramp((time-5.85f)/.35f));
            float sway=(float)sin(PI*glide);
            e.setYaw(bearing-12*(1-glide)+(float)sin(time*.85)*.6f);
            e.setPitch(40-23*glide+burn*(float)sin(time*38)*.35f);
            e.setRoll(-2.4f*sway+burn*(float)cos(time*43)*.45f);
        } else {
            float wake=1-ramp((time-6.55f)/1.45f);
            e.setYaw(bearing);
            e.setPitch(e.getPitch()+min(10,89-e.getPitch())*wake);
            e.setRoll(0);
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
            float enter=1-ramp((time-.04f)/.52f);
            float settle=ramp((time-5.95f)/.26f);
            float wake=ramp((time-6.52f)/.92f);
            float veil=max(enter,settle*(1-wake));

            // Subtle warm reentry / retro-burn vignette along top & bottom edges only.
            if(time<TOUCHDOWN) {
                float heat=(1-ramp((time-2.2f)/1.9f))*.45f+ramp((time-4.15f)/.40f)*(1-ramp((time-5.75f)/.45f))*.55f;
                if(heat>.02f) {
                    int edge=Math.max(18,h/9);
                    int glow=((int)(82*heat)<<24)|0xff7b28;
                    g.fillGradient(0,0,w,edge,glow,0x00ff7b28);
                    g.fillGradient(0,h-edge,w,h,0x00ff7b28,glow);
                }
            }
            if(veil>.005f) g.fill(0,0,w,h,((int)(255*veil)<<24)|0x070d16);

            // Restrained widescreen letterbox bars that smoothly retract on awakening.
            int band=(int)(h*.032f*(1-ramp((time-6.85f)/1.25f)));
            if(band>0) {
                g.fill(0,0,w,band,0xff060a12);
                g.fill(0,h-band,w,h,0xff060a12);
            }
            if(time<TOUCHDOWN && veil<.75f) telemetry(g,w,h,1-veil);
            captions(g,w,h);
            g.flush();
        } finally { g.pose().popPose(); }
    }

    private static void telemetry(GuiGraphics g,int w,int h,float alpha) {
        var font=Minecraft.getInstance().font;
        double progress=min(1,time/TOUCHDOWN);
        int alt=(int)round(altitude(progress));
        int pct=(int)round(100*progress);
        boolean retro=time>=4.1f;
        int accent=WorkshopShade.tint(retro?0xFE892D:0x24E4EE,alpha*.92f);
        int ink=WorkshopShade.tint(0xE8F6FA,alpha*.92f);
        int dim=WorkshopShade.tint(0x8CAAB8,alpha*.82f);
        int card=WorkshopShade.tint(0x08131E,alpha*.64f);

        int top=Math.max(18,(int)(h*.055f));
        int left=16;
        g.fill(left,top,left+136,top+34,card);
        g.fill(left,top,left+2,top+34,accent);
        g.drawString(font,Component.translatable("arrival.sencly.pod_tag"),left+7,top+5,ink,false);
        g.drawString(font,"ALT "+alt+" m  ·  "+pct+"%",left+7,top+19,dim,false);

        int rw=126;
        int rx=w-rw-16;
        g.fill(rx,top,rx+rw,top+34,card);
        g.fill(rx+rw-2,top,rx+rw,top+34,accent);
        g.drawString(font,Component.translatable(retro?"arrival.sencly.retro":"arrival.sencly.entry"),rx+8,top+5,accent,false);
        int barW=rw-16;
        g.fill(rx+8,top+21,rx+8+barW,top+26,WorkshopShade.tint(0x162634,alpha*.9f));
        g.fill(rx+8,top+21,rx+8+(int)(barW*progress),top+26,accent);

        // Minimal center horizon reticle diamond.
        int cx=w/2,cy=h/2;
        int ret=WorkshopShade.tint(0x63E4F7,alpha*.55f);
        g.fill(cx-14,cy,cx-6,cy+1,ret);
        g.fill(cx+7,cy,cx+15,cy+1,ret);
        g.fill(cx,cy-10,cx+1,cy-5,ret);
        g.fill(cx,cy+6,cx+1,cy+11,ret);
    }

    private static void captions(GuiGraphics g,int width,int height) {
        var font=Minecraft.getInstance().font;
        int bottom=height-Math.max(14,height/24);
        for(var cue:OpeningCue.CAPTIONS) {
            if(time<cue.from() || time>=cue.to()) continue;
            float alpha=ramp((time-cue.from())/.22f)*ramp((cue.to()-time)/.24f);
            if(alpha<.03f) break;
            int y=bottom-Math.max(24,height/13);
            int tw=font.width(cue.text());
            float scale=Math.min(Math.clamp(height/320f,1f,1.25f),(width-28f)/Math.max(1,tw));
            int half=(int)(tw*scale*.5f);
            g.fill(width/2-half-10,y-4,width/2+half+10,y+(int)(11*scale)+3,WorkshopShade.tint(0x07121D,alpha*.76f));
            g.fill(width/2-half-10,y-4,width/2-half-8,y+(int)(11*scale)+3,WorkshopShade.tint(0xF27D21,alpha*.95f));
            g.pose().pushPose();
            g.pose().translate(width*.5f,y,0);
            g.pose().scale(scale,scale,1);
            g.drawString(font,cue.text(),-tw/2,0,WorkshopShade.tint(0xF4F4EB,alpha),false);
            g.pose().popPose();
            break;
        }
        int half=(font.width(OpeningCue.SKIP)+1)/2;
        g.fill(width/2-half-8,bottom-3,width/2+half+8,bottom+10,0x9907121D);
        g.drawString(font,OpeningCue.SKIP,width/2-half,bottom,0xFFBBD6E4,false);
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
        int accent=claimed?0xFF63E4F7:0xFFF27D21;
        int width=mc.font.width(message)+(claimed?0:17);
        float scale=min(1f,max(g.guiWidth()*.58f,g.guiWidth()-132f)/width);
        int y=Math.clamp(g.guiHeight()/6,46,72);
        g.pose().pushPose();
        try {
            g.pose().translate(g.guiWidth()/2f,y,405);
            g.pose().scale(scale,scale,1);
            int x=-width/2;
            g.fill(x-6,-8,x+width+6,9,0xD208131E);
            g.fill(x-6,-8,x-4,9,accent);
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
            g.drawString(mc.font,message,x,-4,claimed?accent:0xFFF4F4EB,false);
        } finally { g.pose().popPose(); }
    }
}
