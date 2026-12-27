package plan.sencly.stellaris;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import plan.sencly.TransportHull;

final class StarshipRenderer extends EntityRenderer<StarshipEntity> {
    private final FlightDeck deck=new FlightDeck();

    StarshipRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius=2.6f;
    }

    @Override public ResourceLocation getTextureLocation(StarshipEntity entity) { return TransportHull.TEXTURE; }

    @Override public boolean shouldRender(StarshipEntity ship, Frustum frustum, double x, double y, double z) {
        if (Minecraft.getInstance().player==ship.getFirstPassenger() && ship.isVehicle()) return true;
        return ship.shouldRender(x,y,z) && frustum.isVisible(ship.getBoundingBoxForCulling().inflate(3.1));
    }

    @Override public void render(StarshipEntity ship,float yaw,float partial,PoseStack pose,
                                 MultiBufferSource buf,int light) {
        var mc=Minecraft.getInstance();
        var camera=entityRenderDispatcher.camera;
        var center=ship.getPosition(partial);
        var eye=camera.getPosition();
        boolean pilot=mc.player!=null && mc.player.getVehicle()==ship;
        double distance=eye.distanceToSqr(center.add(0,2.18,0));
        if (pilot && (mc.options.getCameraType().isFirstPerson() || distance<22)) {
            // A cliff behind the pilot can push even a detached vanilla camera into the hull.
            pose.pushPose();
            pose.translate(eye.x-center.x,eye.y-center.y,eye.z-center.z);
            pose.mulPose(camera.rotation());
            deck.render(ship,partial,pose,buf);
            pose.popPose();
            return;
        }
        pose.pushPose();
        pose.translate(0,2.15,0);
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial,ship.yRotO,ship.getYRot())));
        pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(partial,ship.xRotO,ship.getXRot())));
        pose.mulPose(Axis.ZP.rotationDegrees(ship.getRollDegrees()));
        pose.translate(0,-2.15,0);
        float speed=ship.getDisplaySpeed();
        boolean pulse=ship.isPulseActive();
        boolean landing=!ship.isInStarSpace() && speed<1.5f;
        float flare=!ship.isVehicle()?0:pulse?1.17f:.14f+Math.min(.64f,.12f*speed);
        float time=ship.tickCount%1200+partial;
        TransportHull.renderFlight(pose,buf,ship.isInStarSpace()?LightTexture.FULL_BRIGHT:light,
                6,pulse,flare,time,distance,landing);
        pose.popPose();
        super.render(ship,yaw,partial,pose,buf,light);
    }
}
