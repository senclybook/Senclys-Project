package plan.sencly;

import static plan.sencly.Words.tr;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@EventBusSubscriber(modid="sencly", value=Dist.CLIENT)
public final class PowerWireHud {
    private static final int MAX_LINKS=128;
    private static final double RANGE=24;

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        PowerLinks.latest=null;
    }

    private static Vec3 anchor(ClientLevel level, BlockPos p) {
        return Vec3.atBottomCenterOf(p).add(0,level.getBlockState(p).is(PowerLinks.POLE.get())?.85:1.02,0);
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc=Minecraft.getInstance();
        var level=mc.level;
        var player=mc.player;
        var snapshot=PowerLinks.latest;
        if(level==null || player==null || snapshot==null || !level.dimension().location().equals(snapshot.dimension())) return;
        BlockPos first=snapshot.selected().orElse(null);
        boolean preview=first!=null && mc.screen==null && !mc.options.hideGui && player.isAlive()
                && !player.isSpectator() && player.isHolding(PowerLinks.SPOOL.get()) && level.hasChunkAt(first);
        if(!preview && snapshot.wires().isEmpty()) return;
        var camera=event.getCamera().getPosition();
        var source=mc.renderBuffers().bufferSource();
        var lines=RenderType.lines();
        var buffer=source.getBuffer(lines);
        var pose=event.getPoseStack().last();
        int count=0;
        for(var wire:snapshot.wires()) {
            if(++count>MAX_LINKS) break;
            var a=wire.a();
            var b=wire.b();
            if(!level.hasChunkAt(a) || !level.hasChunkAt(b)) continue;
            cable(buffer,pose,anchor(level,a).subtract(camera),anchor(level,b).subtract(camera),0);
        }
        if(preview) {
            Vec3 to=player.getEyePosition().add(player.getLookAngle().scale(1.5)).add(0,-.24,0);
            boolean tooFar=first.getCenter().distanceToSqr(to)>RANGE*RANGE;
            if(mc.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK) {
                var target=hit.getBlockPos();
                to=anchor(level,target);
                tooFar=first.distSqr(target)>RANGE*RANGE || first.equals(target);
            }
            // Highlight selected origin terminal with a subtle cyan diamond beacon so it stays easy to spot.
            Vec3 origin=anchor(level,first).subtract(camera);
            diamond(buffer,pose,origin,0.22f,0x58e8ff);
            // Amber indicates tentative routing, not acceptance. Only the server binds machines.
            cable(buffer,pose,origin,to.subtract(camera),tooFar?0xff5442:0xffbc54);
        }
        source.endBatch(lines);
    }

    /** Compact HUD badge below the crosshair showing live span distance & copper wire cost while wiring. */
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        var level=mc.level;
        var player=mc.player;
        var snapshot=PowerLinks.latest;
        if(level==null || player==null || snapshot==null || mc.screen!=null || mc.options.hideGui
                || !player.isAlive() || player.isSpectator() || !player.isHolding(PowerLinks.SPOOL.get())
                || !level.dimension().location().equals(snapshot.dimension())) return;
        BlockPos first=snapshot.selected().orElse(null);
        if(first==null || !level.hasChunkAt(first)) return;

        double dist;
        boolean same=false;
        if(mc.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK) {
            BlockPos target=hit.getBlockPos();
            same=first.equals(target);
            dist=Math.sqrt(first.distSqr(target));
        } else {
            Vec3 to=player.getEyePosition().add(player.getLookAngle().scale(1.5)).add(0,-.24,0);
            dist=first.getCenter().distanceTo(to);
        }
        boolean tooFar=dist>RANGE;
        int cost=Math.max(1,(int)Math.ceil(dist/8.0));
        boolean creative=player.getAbilities().instabuild;
        int owned=creative ? Integer.MAX_VALUE : player.getInventory().countItem(Sencly.WIRE.get());

        String meters=String.format(java.util.Locale.ROOT,"%.1f",dist);
        String text;
        int accent;
        if(same) {
            text=tr("wire.start").getString();
            accent=0xffbc54;
        } else if(tooFar) {
            text=tr("wire.far",meters).getString();
            accent=0xff6655;
        } else if(!creative && owned<cost) {
            text=tr("wire.short",meters,cost,owned).getString();
            accent=0xff7744;
        } else {
            text=tr("wire.pay",meters,cost,creative?tr("wire.creative"):tr("wire.count",owned)).getString();
            accent=0x66f0c8;
        }

        GuiGraphics g=event.getGuiGraphics();
        Font font=mc.font;
        int w=mc.getWindow().getGuiScaledWidth();
        int h=mc.getWindow().getGuiScaledHeight();
        int tw=font.width(text);
        int x=(w-tw)/2-7;
        int y=h/2+18;
        int bw=tw+14;
        g.fill(x,y,x+bw,y+15,0xc80d141b);
        g.fill(x,y,x+bw,y+1,0xff000000|accent);
        g.fill(x,y+14,x+bw,y+15,0x88334455);
        g.drawString(font,text,x+7,y+4,0xff000000|accent,false);
    }

    private static void diamond(VertexConsumer out, PoseStack.Pose pose, Vec3 c, float r, int color) {
        int red=(color>>16)&255, gr=(color>>8)&255, blue=color&255;
        float cx=(float)c.x, cy=(float)c.y, cz=(float)c.z;
        seg(out,pose,cx,cy+r,cz,cx+r,cy,cz,red,gr,blue);
        seg(out,pose,cx,cy+r,cz,cx-r,cy,cz,red,gr,blue);
        seg(out,pose,cx,cy+r,cz,cx,cy,cz+r,red,gr,blue);
        seg(out,pose,cx,cy+r,cz,cx,cy,cz-r,red,gr,blue);
        seg(out,pose,cx,cy-r,cz,cx+r,cy,cz,red,gr,blue);
        seg(out,pose,cx,cy-r,cz,cx-r,cy,cz,red,gr,blue);
        seg(out,pose,cx,cy-r,cz,cx,cy,cz+r,red,gr,blue);
        seg(out,pose,cx,cy-r,cz,cx,cy,cz-r,red,gr,blue);
    }

    private static void seg(VertexConsumer out, PoseStack.Pose pose, float x0, float y0, float z0,
            float x1, float y1, float z1, int r, int g, int b) {
        float dx=x1-x0, dy=y1-y0, dz=z1-z0;
        float d=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
        if(d<.00001f) return;
        out.addVertex(pose,x0,y0,z0).setColor(r,g,b,255).setNormal(pose,dx/d,dy/d,dz/d);
        out.addVertex(pose,x1,y1,z1).setColor(r,g,b,255).setNormal(pose,dx/d,dy/d,dz/d);
    }

    private static void cable(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, int preview) {
        var delta=b.subtract(a);
        double length=delta.length();
        if(length<.001) return;
        int n=preview==0 ? Math.clamp((int)Math.ceil(length),4,24) : 2*Math.clamp((int)Math.ceil(length*1.6),2,48);
        double sag=Math.min(.62,delta.horizontalDistance()*.033);
        float x=(float)a.x,y=(float)a.y,z=(float)a.z;
        for(int i=1;i<=n;i++) {
            double t=(double)i/n;
            float xx=(float)(a.x+t*delta.x),yy=(float)(a.y+t*delta.y-4*sag*t*(1-t)),zz=(float)(a.z+t*delta.z);
            if(preview==0 || (i&1)!=0) {
                float dx=xx-x,dy=yy-y,dz=zz-z;
                float d=(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
                if(d>.00001f) {
                    int color=preview==0 ? 0x212731 : preview;
                    int r=color>>16,g=(color>>8)&255,blue=color&255;
                    out.addVertex(pose,x,y,z).setColor(r,g,blue,255).setNormal(pose,dx/d,dy/d,dz/d);
                    out.addVertex(pose,xx,yy,zz).setColor(r,g,blue,255).setNormal(pose,dx/d,dy/d,dz/d);
                }
            }
            x=xx; y=yy; z=zz;
        }
    }
}
