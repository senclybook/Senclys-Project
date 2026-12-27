package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.lang.ref.WeakReference;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Short-lived view of the nearby legs. Never adds entities, particles or chunk tickets. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class FreightArcRenderer {
    private FreightArcRenderer(){}
    private static WeakReference<ClientLevel> owner=new WeakReference<>(null);
    private static List<FreightNet.Flight> flights=List.of();
    private static long received;

    static void receive(FreightNet.FlightVisuals message){
        var level=Minecraft.getInstance().level;
        if(level==null||!level.dimension().location().equals(message.dimension()))return;
        owner=new WeakReference<>(level);
        flights=message.flights();
        received=level.getGameTime();
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES||flights.isEmpty())return;
        var mc=Minecraft.getInstance();
        var level=mc.level;
        // Dimensions without nearby flights send nothing. Retire the last snapshot locally.
        if(level==null||owner.get()!=level||level.getGameTime()<received||level.getGameTime()-received>15){
            flights=List.of();
            return;
        }
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        // Preserve sub-ticks even on long-lived worlds whose clock no longer fits in a float.
        double now=level.getGameTime()+(double)partial;
        var camera=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        var out=mc.renderBuffers().bufferSource();
        boolean glow=false;
        for(var f:flights){
            if(!f.live(now))continue;
            var point=f.point(now);
            double x=point.x(),y=point.y(),z=point.z();
            double distance=camera.distanceToSqr(x,y,z);
            boolean vessel=f.vehicleOrdinal()>=LogisticsMath.Vehicle.VESSEL.ordinal();
            int span=vessel?6:2;
            if(distance>FreightNet.Nearest.RADIUS*FreightNet.Nearest.RADIUS
                    ||!event.getFrustum().isVisible(new AABB(x-span,y-span,z-span,x+span,y+span,z+span)))continue;
            var before=f.point(now-.25);var after=f.point(now+.25);
            double dx=after.x()-before.x(),dy=after.y()-before.y(),dz=after.z()-before.z();
            float yaw=(float)Math.atan2(f.destPos().getX()-f.originPos().getX(),f.destPos().getZ()-f.originPos().getZ());
            float pitch=(float)-Math.atan2(dy,Math.hypot(dx,dz));
            float clock=(level.getGameTime()%1200)+partial+(f.id()&15);
            var pos=BlockPos.containing(x,y,z);
            int light=level.hasChunkAt(pos)?LevelRenderer.getLightColor(level,pos):LightTexture.FULL_BRIGHT;
            pose.pushPose();
            pose.translate(x-camera.x,y-camera.y,z-camera.z);
            pose.mulPose(Axis.YP.rotation(yaw));
            pose.mulPose(Axis.XP.rotation(vessel?pitch:pitch*.18f));
            pose.pushPose();
            CourierRenderer.hull(pose,out,light,distance,vessel,f.vehicleOrdinal()==LogisticsMath.Vehicle.SHUTTLE.ordinal(),clock);
            pose.popPose();
            var beam=out.getBuffer(RenderType.lightning());
            float wave=1+.12f*(float)Math.sin(clock*.48);
            if(vessel&&distance<=6400){
                trail(beam,pose.last(),-.91f,-3.2f,.18f,2.6f*wave);
                trail(beam,pose.last(),.91f,-3.2f,.18f,2.6f*wave);
            }else trail(beam,pose.last(),0,vessel?-1.75f:-.42f,vessel?.25f:.085f,(vessel?2.2f:.95f)*wave);
            glow=true;
            pose.popPose();
        }
        if(glow)out.endBatch(RenderType.lightning());
    }
    private static void trail(VertexConsumer out,PoseStack.Pose pose,float x,float z,float r,float length){
        int core=0xd699faff,tip=0x001e81ff;
        out.addVertex(pose,x-r,0,z).setColor(core);
        out.addVertex(pose,x+r,0,z).setColor(core);
        out.addVertex(pose,x+r*.12f,0,z-length).setColor(tip);
        out.addVertex(pose,x-r*.12f,0,z-length).setColor(tip);
        out.addVertex(pose,x,r,z).setColor(core);
        out.addVertex(pose,x,-r,z).setColor(core);
        out.addVertex(pose,x,-r*.12f,z-length).setColor(tip);
        out.addVertex(pose,x,r*.12f,z-length).setColor(tip);
    }
}
