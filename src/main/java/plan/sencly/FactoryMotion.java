package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import static plan.sencly.TransportHull.part;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class FactoryMotion implements BlockEntityRenderer<ProcessPlant> {
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerBlockEntityRenderer(ProcessMachines.TYPE.get(),ctx->new FactoryMotion());
    }
    @Override public AABB getRenderBoundingBox(ProcessPlant plant){
        var bounds=new AABB(plant.getBlockPos());
        if(plant.station.equals("shipyard")){
            var depth=plant.getBlockState().getValue(ProcessMachines.Controller.FACING).getOpposite();
            return bounds.inflate(7,5,7).expandTowards(depth.getStepX()*8,0,depth.getStepZ()*8);
        }
        return bounds.inflate(.2);
    }
    @Override public int getViewDistance(){return 96;}
    private static final Block STEEL=Blocks.LIGHT_GRAY_CONCRETE,RAIL=Blocks.POLISHED_DEEPSLATE;
    private static final int LIT=LightTexture.FULL_BRIGHT;
    @Override public void render(ProcessPlant plant,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        if(plant.getLevel()==null)return;
        var state=plant.getBlockState();
        boolean yard=plant.station.equals("shipyard");
        boolean running=state.getValue(WorkshopVisual.WORKING);
        if(yard?plant.yardSignal==0:!running)return;
        float time=(float)(plant.getLevel().getGameTime()%72000)+partial;
        pose.pushPose();
        pose.translate(.5,0,.5);
        pose.mulPose(Axis.YP.rotationDegrees(-state.getValue(ProcessMachines.Controller.FACING).toYRot()));
        if(yard){
            pose.translate(0,0,-7);
            dock(plant.yardSignal,time,pose,buffers,light);
        }else rotor(plant,time,pose,buffers,light);
        pose.popPose();
    }
    private static void rotor(ProcessPlant plant,float time,PoseStack pose,MultiBufferSource buf,int light){
        Minecraft mc=Minecraft.getInstance();
        double distance=mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(plant.getBlockPos().getCenter());
        if(distance>32*32)return;
        // The raised hub shares the recessed belt drive on the top of each machine.
        pose.translate(.20,1.008,-.19);
        pose.mulPose(Axis.YP.rotationDegrees((time*8)%360));
        for(int i=0;i<3;i++){
            part(mc,pose,buf,i==0?Blocks.CYAN_CONCRETE:STEEL,.116f,0,0,.16f,.028f,.046f,i==0?LIT:light);
            pose.mulPose(Axis.YP.rotationDegrees(120));
        }
        part(mc,pose,buf,RAIL,0,0,0,.094f,.06f,.094f,light);
    }
    private static void dock(int signal,float time,PoseStack pose,MultiBufferSource buf,int light){
        var mc=Minecraft.getInstance();
        int step=signal&255,stage=step==0?-1:Math.min(6,step/18);
        boolean running=(signal&32768)!=0,complete=step==120;
        float phase=running?Mth.sin(time*.13f):0;
        for(int side:new int[]{-1,1}){
            part(mc,pose,buf,RAIL,.62f*side,.24f,0,.44f,.48f,4.8f,light);
            for(int k=-1;k<=1;k++){
                part(mc,pose,buf,STEEL,side*.63f,.58f,k*2,.28f,.36f,.42f,light);
                part(mc,pose,buf,Blocks.ORANGE_CONCRETE,side*.63f,.78f,k*2,.46f,.08f,.48f,light);
            }
            part(mc,pose,buf,RAIL,side*5.47f,4.35f,0,.24f,.32f,10.74f,light);
        }
        for(int i=0;i<6;i++){
            int side=i%2==0?-1:1;
            float z=5-(i/2)*5;
            boolean missing=!complete&&(signal&(1<<(8+i)))!=0;
            Block lamp=missing?Blocks.RED_CONCRETE:stage==i?Blocks.ORANGE_CONCRETE:
                stage>i?Blocks.SEA_LANTERN:Blocks.CYAN_CONCRETE;
            part(mc,pose,buf,lamp,side*5,1.1f,z,.78f,.15f,.78f,LIT);
            if(stage==i){
                part(mc,pose,buf,lamp,side*5,1.76f+.08f*phase,z,.12f,1.22f,.12f,LIT);
            }
        }
        boolean wet=(signal&16384)==0;
        for(int side:new int[]{-1,1}){
            part(mc,pose,buf,wet||complete?Blocks.CYAN_CONCRETE:Blocks.RED_CONCRETE,
                side*3,.10f,5.35f,.14f,.12f,1.3f,LIT);
        }
        if(stage>=0){
            pose.pushPose();
            pose.translate(0,1.35,0);
            float flare=!complete&&stage==6&&running?.68f+.32f*phase:0;
            TransportHull.render(pose,buf,light,stage,flare>0,flare);
            pose.popPose();
        }
        float z=stage<0||stage>=6?-4.4f:switch(stage){
            case 0 -> 1.3f;
            case 1 -> .2f;
            case 2 -> 2.4f;
            case 3 -> -2.5f;
            case 4 -> -1.1f;
            default -> -.4f;
        }+.38f*phase;
        part(mc,pose,buf,STEEL,0,4.37f,z,10.9f,.24f,.34f,light);
        part(mc,pose,buf,RAIL,0,4.58f,z,10.98f,.12f,.16f,light);
        for(int side:new int[]{-1,1}){
            float x=stage==4?3f:stage==2?.42f:1f;
            x=side*(x+.22f*phase);
            float drop=stage>=0&&stage<6?stage==2?1.32f:2.1f:.62f;
            part(mc,pose,buf,Blocks.ORANGE_CONCRETE,x,4.34f,z,.64f,.42f,.64f,light);
            part(mc,pose,buf,RAIL,x,4.18f-drop*.5f,z,.17f,drop,.17f,light);
            part(mc,pose,buf,running?Blocks.SEA_LANTERN:STEEL,x,4.11f-drop,z,.24f,.21f,.24f,running?LIT:light);
        }
    }
}
