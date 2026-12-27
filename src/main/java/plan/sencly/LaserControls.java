package plan.sencly;

import static plan.sencly.Words.tr;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class LaserControls {
    static final KeyMapping CYCLE=new KeyMapping("key.sencly.extractor_mode",GLFW.GLFW_KEY_GRAVE_ACCENT,"key.categories.sencly");
    private static LaserPlot preview;
    private static Component status;
    private static boolean blocked;

    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) { event.register(CYCLE); }

    private static boolean inWorld(Minecraft mc) {
        return mc.player!=null && mc.level!=null && mc.player.isAlive() && !mc.player.isSpectator()
            && mc.getCameraEntity()==mc.player && mc.screen==null && !SenclyHooks.isCutsceneActive();
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        var p=mc.player;
        boolean active=inWorld(mc) && p.getMainHandItem().getItem() instanceof FieldKit.Extractor;
        while(CYCLE.consumeClick()) {
            if(active && !p.isUsingItem()) PacketDistributor.sendToServer(new LaserWork.Cycle(p.getInventory().selected));
        }
        if(!active || !p.isUsingItem() || p.getUseItem()!=p.getMainHandItem()
                || LaserWork.mode(p.getUseItem())==LaserWork.Mode.POINT) {
            preview=null;
            status=null;
            return;
        }
        var stack=p.getUseItem();
        var tool=(FieldKit.Extractor)stack.getItem();
        var mode=LaserWork.mode(stack);
        var current=LaserPlot.survey(p,tool,mode);
        if(status==null || p.getTicksUsingItem()<=1) preview=current;
        Component issue=LaserWork.problem(p,tool,stack,preview);
        if(preview!=null && !preview.equals(current)) issue=tr("laser.changed");
        if(p.isShiftKeyDown()) issue=tr("laser.cancel");
        blocked=issue!=null;
        if(blocked) {
            status=issue;
            return;
        }
        int count=preview.steps().size();
        var work=mode==LaserWork.Mode.GRADE?tr("laser.earthwork",count-preview.fills(),preview.fills())
            :tr("laser.harvest",count);
        var action=tr(p.getTicksUsingItem()<LaserWork.ARM_TICKS?"laser.arming":"laser.ready");
        status=tr("laser.preview",work,count*tool.cost,action);
    }

    private static boolean visible(Minecraft mc) {
        return status!=null && !mc.options.hideGui && inWorld(mc) && mc.player.isUsingItem() && mc.options.keyUse.isDown();
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || preview==null || blocked) return;
        var mc=Minecraft.getInstance();
        if(!visible(mc)) return;
        var pose=event.getPoseStack();
        var cam=event.getCamera().getPosition();
        var source=mc.renderBuffers().bufferSource();
        var lines=source.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x,-cam.y,-cam.z);
        boolean grade=preview.mode()==LaserWork.Mode.GRADE;
        for(var step:preview.steps()) {
            var box=new AABB(step.pos()).inflate(.003);
            if(step.fill()) LevelRenderer.renderLineBox(pose,lines,box,.33f,1f,.54f,.88f);
            else if(grade) LevelRenderer.renderLineBox(pose,lines,box,1f,.69f,.23f,.88f);
            else LevelRenderer.renderLineBox(pose,lines,box,.20f,.88f,1f,.88f);
        }
        pose.popPose();
        source.endBatch(RenderType.lines());
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(!visible(mc)) return;
        var g=event.getGuiGraphics();
        int x=g.guiWidth()/2, h=g.guiHeight();
        int y=Math.max(h/2+20,Math.min(h/2+52,h-92));
        int half=mc.font.width(status)/2+6;
        g.fill(x-half,y-4,x+half,y+12,0xd0101e2c);
        int color=blocked?0xffffb977:0xff92f3ff;
        g.drawCenteredString(mc.font,status,x,y,color);
        if(!blocked) {
            int progress=Math.min(mc.player.getTicksUsingItem(),LaserWork.ARM_TICKS);
            g.fill(x-half,y+11,x-half+2*half*progress/LaserWork.ARM_TICKS,y+12,0xff43e1e0);
        }
    }
}
