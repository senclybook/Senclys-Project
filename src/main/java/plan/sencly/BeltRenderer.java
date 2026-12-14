package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class BeltRenderer implements BlockEntityRenderer<Machine> {
    final ItemRenderer items;
    private java.lang.ref.WeakReference<net.minecraft.world.level.Level> world=new java.lang.ref.WeakReference<>(null);
    private double clock;
    BeltRenderer(BlockEntityRendererProvider.Context ctx) { items=ctx.getItemRenderer(); }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Industry.MACHINE.get(),BeltRenderer::new);
    }

    @Override public void render(Machine m,float partial,PoseStack pose,MultiBufferSource buffer,int light,int overlay) {
        if(m instanceof Dock && !m.cargo.isEmpty() && m.getLevel()!=null) {
            pose.pushPose();
            pose.translate(.5-m.direction().getStepX()*.07,.79,.5-m.direction().getStepZ()*.07);
            pose.mulPose(Axis.YP.rotationDegrees(-m.direction().toYRot()));
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.scale(.46f,.46f,.46f);
            items.renderStatic(m.cargo,ItemDisplayContext.FIXED,light,overlay,pose,buffer,m.getLevel(),0);
            pose.popPose();
            return;
        }
        if(!m.belt || m.getLevel()==null || m.motion==null) return;
        double time=m.getLevel().getGameTime()+(double)partial-BeltMotion.DELAY;
        if(world.get()!=m.getLevel()) {
            world=new java.lang.ref.WeakReference<>(m.getLevel());
            clock=time;
        }
        clock=Math.max(clock,time);
        var frame=m.motion.sample(clock);
        if(frame==null) return;
        float t=frame.progress(clock);
        draw(m,frame.cargo(),frame.entry(),(t-1)*0.5f,pose,buffer,light,overlay);
        draw(m,frame.head(),m.direction(),frame.blocked()?0.5f:t*0.5f,pose,buffer,light,overlay);
    }
    private void draw(Machine m,ItemStack item,Direction dir,float distance,PoseStack pose,
                      MultiBufferSource buffer,int light,int overlay) {
        if(item.isEmpty()) return;
        pose.pushPose();
        pose.translate(0.5+dir.getStepX()*distance,0.355,0.5+dir.getStepZ()*distance);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.scale(0.48f,0.48f,0.48f);
        items.renderStatic(item,ItemDisplayContext.FIXED,light,overlay,pose,buffer,m.getLevel(),0);
        pose.popPose();
    }
}
