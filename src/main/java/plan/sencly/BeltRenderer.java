package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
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
    // Render only a type sample, never a player's stack or its components.
    private final java.util.Map<net.minecraft.world.item.Item,ItemStack> samples=new java.util.IdentityHashMap<>();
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
        if((m instanceof Sorter || m instanceof Splitter || m instanceof PrioritySplitter) && m.getLevel()!=null) {
            // The models share a 10/16-high lid. Show filter sample if set, else stalled stock.
            boolean sorter=m instanceof Sorter;
            ItemStack icon=sorter ? samples.computeIfAbsent(((Sorter)m).filter,ItemStack::new)
                : (m instanceof PrioritySplitter ps && ps.filter!=net.minecraft.world.item.Items.AIR)
                    ? samples.computeIfAbsent(ps.filter,ItemStack::new)
                    : (m.blocked ? m.head : ItemStack.EMPTY);
            if(icon.isEmpty()) return;
            Direction right=m.direction().getClockWise();
            double offset=sorter ? .235 : 0;
            float scale=sorter ? .28f : .4f;
            pose.pushPose();
            pose.translate(.5+right.getStepX()*offset,.64+scale*.25,.5+right.getStepZ()*offset);
            pose.mulPose(Axis.YP.rotationDegrees(-m.direction().toYRot()));
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.scale(scale,scale,scale);
            items.renderStatic(icon,ItemDisplayContext.FIXED,light,overlay,pose,buffer,m.getLevel(),0);
            pose.popPose();
            return;
        }
        if(!m.belt || m.getLevel()==null) return;
        renderBeltIndicators(m,partial,pose,buffer);
        if(m.motion==null) return;
        double time=m.getLevel().getGameTime()+(double)partial-BeltMotion.DELAY;
        if(world.get()!=m.getLevel()) {
            world=new java.lang.ref.WeakReference<>(m.getLevel());
            clock=time;
        }
        clock=Math.max(clock,time);
        var frame=m.motion.sample(clock);
        if(frame==null) return;
        float t=frame.progress(clock);
        draw(m,frame.cargo(),frame.entry(),(frame.entryProgress(clock)-1)*0.5f,pose,buffer,light,overlay);
        draw(m,frame.head(),m.direction(),frame.blocked()?0.5f:t*0.5f,pose,buffer,light,overlay);
    }

    private static void renderBeltIndicators(Machine m,float partial,PoseStack pose,MultiBufferSource buffer) {
        boolean showExtract=m.extract;
        boolean showJam=m.blocked && !m.head.isEmpty();
        if(!showExtract && !showJam) return;
        VertexConsumer out=buffer.getBuffer(RenderType.debugQuads());
        PoseStack.Pose last=pose.last();
        Direction dir=m.direction();
        Direction right=dir.getClockWise();
        float fx=dir.getStepX(), fz=dir.getStepZ();
        float rx=right.getStepX(), rz=right.getStepZ();
        double animTime=m.getLevel().getGameTime()+(double)partial;

        if(showExtract) {
            float glow=0.5f+0.5f*(float)Math.sin(animTime*0.18);
            int barAlpha=(int)(205+35*glow);
            int barColor=(barAlpha<<24)|0x2CE8DA;
            int chevronColor=((int)(220+35*glow)<<24)|0x8AFEF4;
            // Cyan intake bar along the rear edge (dir.getOpposite()) + forward intake chevron.
            beltRect(out,last,fx,fz,rx,rz,0.325f,-0.47f,-0.36f,-0.39f,0.36f,barColor);
            beltStroke(out,last,fx,fz,rx,rz,0.326f,-0.37f,-0.17f,-0.26f,0.0f,0.026f,chevronColor);
            beltStroke(out,last,fx,fz,rx,rz,0.326f,-0.37f,0.17f,-0.26f,0.0f,0.026f,chevronColor);
        }

        if(showJam) {
            float pulse=0.5f+0.5f*(float)Math.sin(animTime*0.34);
            int alpha=(int)(185+65*pulse);
            int green=(int)(72+94*pulse);
            int blue=(int)(50+16*pulse);
            int jamColor=(alpha<<24)|(255<<16)|(green<<8)|blue;
            // Pulsing coral-amber warning bar & chevron near the front edge (dir).
            beltRect(out,last,fx,fz,rx,rz,0.335f,0.39f,-0.36f,0.47f,0.36f,jamColor);
            beltStroke(out,last,fx,fz,rx,rz,0.336f,0.30f,-0.16f,0.375f,0.0f,0.026f,jamColor);
            beltStroke(out,last,fx,fz,rx,rz,0.336f,0.30f,0.16f,0.375f,0.0f,0.026f,jamColor);
        }
    }

    private static void beltRect(VertexConsumer out,PoseStack.Pose pose,float fx,float fz,float rx,float rz,
                                 float y,float a0,float c0,float a1,float c1,int color) {
        emitQuad(out,pose,
            0.5f+fx*a0+rx*c0,y,0.5f+fz*a0+rz*c0,
            0.5f+fx*a0+rx*c1,y,0.5f+fz*a0+rz*c1,
            0.5f+fx*a1+rx*c1,y,0.5f+fz*a1+rz*c1,
            0.5f+fx*a1+rx*c0,y,0.5f+fz*a1+rz*c0,
            color);
    }

    private static void beltStroke(VertexConsumer out,PoseStack.Pose pose,float fx,float fz,float rx,float rz,
                                   float y,float a0,float c0,float a1,float c1,float halfWidth,int color) {
        float da=a1-a0, dc=c1-c0;
        float len=(float)Math.hypot(da,dc);
        if(len<1e-4f) return;
        float pa=-dc*halfWidth/len, pc=da*halfWidth/len;
        emitQuad(out,pose,
            0.5f+fx*(a0+pa)+rx*(c0+pc),y,0.5f+fz*(a0+pa)+rz*(c0+pc),
            0.5f+fx*(a0-pa)+rx*(c0-pc),y,0.5f+fz*(a0-pa)+rz*(c0-pc),
            0.5f+fx*(a1-pa)+rx*(c1-pc),y,0.5f+fz*(a1-pa)+rz*(c1-pc),
            0.5f+fx*(a1+pa)+rx*(c1+pc),y,0.5f+fz*(a1+pa)+rz*(c1+pc),
            color);
    }

    private static void emitQuad(VertexConsumer out,PoseStack.Pose pose,
                                 float x0,float y0,float z0,float x1,float y1,float z1,
                                 float x2,float y2,float z2,float x3,float y3,float z3,int color) {
        out.addVertex(pose,x0,y0,z0).setColor(color);
        out.addVertex(pose,x1,y1,z1).setColor(color);
        out.addVertex(pose,x2,y2,z2).setColor(color);
        out.addVertex(pose,x3,y3,z3).setColor(color);
        out.addVertex(pose,x3,y3,z3).setColor(color);
        out.addVertex(pose,x2,y2,z2).setColor(color);
        out.addVertex(pose,x1,y1,z1).setColor(color);
        out.addVertex(pose,x0,y0,z0).setColor(color);
    }

    private void draw(Machine m,ItemStack item,Direction dir,float distance,PoseStack pose,
                      MultiBufferSource buffer,int light,int overlay) {
        if(item.isEmpty()) return;
        if(item.is(BundleStation.PAIR.get())){
            var goods=BundleStation.contents(item);
            if(goods.isEmpty())return;
            draw(m,goods,dir,distance,pose,buffer,light,overlay);
            pose.pushPose();
            pose.translate(0,.14,0);
            draw(m,goods,dir,distance,pose,buffer,light,overlay);
            pose.popPose();
            return;
        }
        pose.pushPose();
        pose.translate(0.5+dir.getStepX()*distance,0.355,0.5+dir.getStepZ()*distance);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.scale(0.48f,0.48f,0.48f);
        items.renderStatic(item,ItemDisplayContext.FIXED,light,overlay,pose,buffer,m.getLevel(),0);
        pose.popPose();
    }
}
