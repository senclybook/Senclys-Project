package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import static plan.sencly.TransportHull.part;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class CourierRenderer extends EntityRenderer<CourierEntity>{
    private static final ResourceLocation METAL=ResourceLocation.parse("minecraft:textures/block/iron_block.png");
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(CourierEntity.TYPE.get(),CourierRenderer::new);
    }
    private CourierRenderer(EntityRendererProvider.Context c){super(c);shadowRadius=.55f;}
    @Override public ResourceLocation getTextureLocation(CourierEntity entity){return METAL;}
    @Override public void render(CourierEntity courier,float yaw,float partial,PoseStack pose,MultiBufferSource out,int light){
        var mc=Minecraft.getInstance();
        var actual=courier.point(partial);
        var delta=actual.subtract(courier.getPosition(partial));
        var camera=entityRenderDispatcher.camera;
        var difference=actual.subtract(camera.getPosition());
        double distance=difference.lengthSqr();
        pose.pushPose();
        pose.translate(delta.x,delta.y,delta.z);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-courier.heading()));
        var stage=(courier.level().getGameTime()%1200+partial);
        int full=LightTexture.FULL_BRIGHT;
        if(distance>6400){
            float scale=courier.vessel()?2f:.6f;
            part(mc,pose,out,Blocks.LIGHT_GRAY_CONCRETE,0,0,0,scale,scale*.55f,scale*1.6f,light);
            part(mc,pose,out,Blocks.SEA_LANTERN,0,0,-scale*.85f,scale*.4f,scale*.25f,scale*.2f,full);
        }else if(courier.vessel()){
            pose.scale(.92f,.92f,.92f);
            TransportHull.render(pose,out,light,6,true,.82f+.09f*(float)Math.sin(stage*.48f));
            for(int sign:new int[]{-1,1}){
                part(mc,pose,out,Blocks.ORANGE_CONCRETE,sign*1.2f,-.54f,0,.54f,.68f,2.85f,light);
                for(int z=-1;z<=1;z++)part(mc,pose,out,Blocks.GRAY_CONCRETE,sign*1.2f,-.54f,z,.61f,.72f,.10f,light);
            }
        }else{
            if(courier.shuttle())pose.scale(.76f,.76f,.76f);
            pose.translate(0,Math.sin(stage*.16f)*.035,0);
            part(mc,pose,out,Blocks.WHITE_CONCRETE,0,.1f,0,1f,.34f,.91f,light);
            part(mc,pose,out,Blocks.GRAY_CONCRETE,0,.27f,0,.55f,.16f,.64f,light);
            part(mc,pose,out,Blocks.SEA_LANTERN,0,.1f,.46f,.54f,.12f,.05f,full);
            part(mc,pose,out,courier.shuttle()?Blocks.COPPER_BLOCK:Blocks.ORANGE_CONCRETE,0,-.26f,0,.68f,.42f,.69f,light);
            for(int x:new int[]{-1,1}){
                part(mc,pose,out,Blocks.BLACK_CONCRETE,x*.30f,-.27f,0,.08f,.49f,.73f,light);
                for(int z:new int[]{-1,1}){
                    float u=x*.64f,v=z*.46f;
                    part(mc,pose,out,Blocks.GRAY_CONCRETE,x*.53f,.125f,v*.82f,.29f,.10f,.16f,light);
                    part(mc,pose,out,Blocks.CYAN_CONCRETE,u,.15f,v,.24f,.18f,.25f,light);
                    part(mc,pose,out,Blocks.SEA_LANTERN,u,.044f,v,.16f,.045f,.18f,full);
                    if(distance<2304)TransportHull.partRot(mc,pose,out,Blocks.BLACK_CONCRETE,
                        u,.25f,v,.72f,.026f,.07f,light,stage*40*x*z,0,0);
                }
            }
        }
        pose.popPose();
        if(distance<38*38&&mc.player!=null&&!mc.options.hideGui
                &&mc.player.getViewVector(partial).dot(difference.normalize())>.991)
            renderNameTag(courier,courier.detail(),pose,out,full,partial);
        pose.popPose();
    }
}
