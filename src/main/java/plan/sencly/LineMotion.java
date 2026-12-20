package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

import static plan.sencly.TransportHull.part;

/** Workpieces travel down the actual assembly lane. The paired arms pivot about the installed mounts. */
final class LineMotion implements BlockEntityRenderer<Fabricator> {
    private static final Block HOUSING=Blocks.LIGHT_GRAY_CONCRETE, JOINT=Blocks.POLISHED_DEEPSLATE,
        TOOL=Blocks.ORANGE_CONCRETE, STRIP=Blocks.CYAN_CONCRETE;
    private static final int LIT=LightTexture.FULL_BRIGHT;
    @Override public AABB getRenderBoundingBox(Fabricator m){
        var cell=new AABB(m.getBlockPos());
        if(m.station!=2)return cell;
        var axis=m.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        return cell.inflate(2).expandTowards(16*axis.getStepX(),3,16*axis.getStepZ());
    }
    @Override public int getViewDistance(){return 64;}

    @Override public void render(Fabricator m,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        if(m.station!=2||m.lineDisplay==0||m.getLevel()==null)return;
        var block=m.getBlockState();
        if(!block.getValue(WorkshopVisual.FORMED))return;
        int segments=m.lineDisplay>>8&7,units=m.lineDisplay>>12&7;
        if(segments<1||segments>4||units>4)return;
        Minecraft mc=Minecraft.getInstance();
        boolean near=mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(m.getBlockPos().getCenter())<30*30;
        var front=block.getValue(BlockStateProperties.HORIZONTAL_FACING);
        float time=(float)(m.getLevel().getGameTime()%72000)+partial;
        float progress=Math.clamp(m.workPosition(partial)/120f,0,1);
        float length=2+segments*3;
        boolean running=block.getValue(WorkshopVisual.WORKING);
        pose.pushPose();
        pose.translate(.5,0,.5);
        pose.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
        for(int i=0;i<units;i++){
            float center=1+(progress+i)*length/units;
            part(mc,pose,buffers,JOINT,0,1.11f,-center,.84f,.15f,.88f,light);
            part(mc,pose,buffers,HOUSING,0,1.29f,-center,.64f,.24f,.65f,light);
            if(near){
                part(mc,pose,buffers,STRIP,0,1.43f,-center,.43f,.08f,.42f,light);
                part(mc,pose,buffers,TOOL,0,1.48f,-center,.14f,.045f,.46f,light);
            }
        }
        if(near)for(int stage=0;stage<=segments;stage++){
            float z=-2-3*stage;
            float stroke=running?Mth.sin(time*.15f+stage)*.5f+.5f:0;
            for(int side:new int[]{-1,1}){
                float baseX=.57f*side,elbowX=(.25f+.17f*stroke)*side;
                float x=(.35f-.17f*stroke)*side,y=1.97f-.34f*stroke;
                link(pose,buffers,HOUSING,baseX,2.6f,elbowX,2.28f,z,.15f,light);
                link(pose,buffers,TOOL,elbowX,2.28f,x,y,z,.105f,light);
                part(mc,pose,buffers,JOINT,elbowX,2.28f,z,.19f,.19f,.21f,light);
                part(mc,pose,buffers,JOINT,x,y,z,.13f,.16f,.13f,light);
                if(running&&stroke>.7f)
                    part(mc,pose,buffers,Blocks.SEA_LANTERN,x,y-.105f,z,.058f,.07f,.058f,LIT);
            }
        }
        pose.popPose();
    }
    private static void link(PoseStack pose,MultiBufferSource buf,Block metal,float ax,float ay,
                             float bx,float by,float z,float thickness,int light){
        float len=Mth.sqrt((bx-ax)*(bx-ax)+(by-ay)*(by-ay));
        pose.pushPose();
        pose.translate((ax+bx)*.5,(ay+by)*.5,z);
        pose.mulPose(Axis.ZP.rotation((float)Math.atan2(by-ay,bx-ax)));
        part(Minecraft.getInstance(),pose,buf,metal,0,0,0,len,thickness,thickness,light);
        pose.popPose();
    }
}
