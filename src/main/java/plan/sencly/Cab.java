package plan.sencly;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import static java.lang.Math.*;

/** Local, view-space geometry. All panels use the active resource pack's block models. */
final class Cab {
    private static final Block FRAME=Blocks.POLISHED_DEEPSLATE, ALLOY=Blocks.IRON_BLOCK,
        PAINT=Blocks.ORANGE_CONCRETE, RIB=Blocks.NETHERITE_BLOCK, TILE=Blocks.CUT_COPPER,
        LIGHT=Blocks.SEA_LANTERN, HEAT=Blocks.SHROOMLIGHT;
    private final PoseStack pose=new PoseStack();
    private final Minecraft mc=Minecraft.getInstance();
    private final MultiBufferSource.BufferSource buffer=mc.renderBuffers().bufferSource();
    static void render(RenderLevelStageEvent stage,float t) {
        var cab=new Cab();
        var projection=stage.getProjectionMatrix();
        var stack=RenderSystem.getModelViewStack();
        stack.pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        try {
            cab.pose.scale(2/(1.72f*projection.m00()),2/projection.m11(),1);
            if(t<1.72f || (t>=1.87f && t<6.34f)) RenderSystem.clear(256,Minecraft.ON_OSX);
            cab.build(t);
            cab.buffer.endBatch();
        } finally {
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }
    private void panel(Block block,float x,float y,float z,float w,float h,float depth) {
        BlockState state=block.defaultBlockState();
        if(state.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
            state=state.setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.SOUTH);
        if(state.hasProperty(BlockStateProperties.FACING))
            state=state.setValue(BlockStateProperties.FACING,Direction.SOUTH);
        if(state.hasProperty(BlockStateProperties.LIT))
            state=state.setValue(BlockStateProperties.LIT,true);
        pose.pushPose();
        pose.translate(x,y,z);
        pose.scale(w,h,depth);
        pose.translate(-.5,-.5,-.5);
        int light=block==LIGHT||block==HEAT||block==Blocks.MAGMA_BLOCK?LightTexture.FULL_BRIGHT:LightTexture.pack(9,12);
        mc.getBlockRenderer().renderSingleBlock(state,pose,buffer,light,OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
    private static final Block SHELL=Blocks.WHITE_CONCRETE, TRIM=Blocks.LIGHT_GRAY_CONCRETE,
        ENGINE=Wreck.create("industrial_iron_block"), CASING=Wreck.create("andesite_casing"),
        RAIL=Wreck.create("railway_casing"), COPPER=Wreck.create("copper_casing"),
        GLASS=Blocks.CYAN_CONCRETE;
    private void build(float t) {
        if(t<1.72f) bay(t);
        if(t>1.87f && t<6.34f) flight(t);
    }
    private void bay(float t) {
        float drop=Opening.ramp((t-.74f)/.94f);
        pose.translate(0,drop*4-.47*sin(drop*PI),.3+t*2.6f+drop*4.2f);
        // Paired freight racks recede behind the jumper. Amber guide lights follow the open ramp.
        for(int i=0;i<5;i++) {
            float z=-1-i*1.54f;
            panel(ENGINE,0,-1.65f,z,2.8f,.22f,1.52f);
            for(int s:new int[]{-1,1}) {
                panel(RAIL,s*1.9f,-1.58f,z,1.04f,.19f,1.52f);
                panel(PAINT,s*1.49f,-1.44f,z,.2f,.11f,1.27f);
                panel(LIGHT,s*1.72f,-1.43f,z,.095f,.105f,.72f);
                panel(FRAME,s*2.54f,.48f,z,.36f,4.38f,1.55f);
                panel(i%2==0?COPPER:CASING,s*2.07f,-.81f,z,.87f,1.12f,1.27f);
                panel(Blocks.BARREL,s*2.11f,.29f,z,.95f,.99f,1.23f);
                panel(RIB,s*2.1f,.03f,z+.63f,1f,3.12f,.16f);
                panel(PAINT,s*2.1f,.25f,z+.72f,1.04f,.55f,.064f);
                panel(HEAT,s*2.1f,1.14f,z+.72f,.44f,.16f,.08f);
                panel(ENGINE,s*1.99f,1.6f,z,1.3f,.34f,1.49f);
            }
            panel(ENGINE,0,2.42f,z,4.9f,.33f,1.52f);
            panel(LIGHT,0,2.235f,z,1.31f,.042f,.26f);
        }
    }
    private void flight(float t) {
        float reveal=Opening.ramp((t-1.87f)/1.06f);
        float drift=t-3f;
        float burst=max(0,t-4.15f);
        pose.translate(-2.4+drift*5.8,24*(1-reveal)-1.17+drift*.64-2.1*burst*burst+33*Opening.ramp((t-5.3f)/1.07f),
            -41-5.6*drift);
        pose.mulPose(Axis.YP.rotationDegrees(31+drift*6));
        pose.mulPose(Axis.ZP.rotationDegrees(-5+4*(float)sin(t*1.6)-10*burst));
        pose.mulPose(Axis.XP.rotationDegrees(13+4*drift));
        // Individual hull groups separate ballistically. The opening never spawns real entities.
        for(int section=0;section<5;section++) {
            pose.pushPose();
            int x=section*8-16;
            float f=max(0,t-4.2f-abs(section-1)*.17f);
            pose.translate(x+(section-2)*f*3,(section%2==0?3:-4)*f-5*f*f,(section-2)*f*3);
            pose.mulPose(Axis.ZP.rotationDegrees(f*(section%2==0?25:-49)));
            pose.mulPose(Axis.XP.rotationDegrees(f*(section-2)*27));
            panel(FRAME,0,0,0,8.04f,5.25f,6.25f);
            panel(SHELL,0,2.82f,0,7.88f,.88f,5.96f);
            panel(ENGINE,0,-2.6f,0,7.71f,.91f,5.1f);
            panel(RIB,-3.67f,0,0,.54f,6.04f,6.42f);
            for(int s:new int[]{-1,1}) {
                panel(TRIM,0,1.2f,s*3.06f,7.33f,1.82f,.72f);
                panel(PAINT,0,.02f,s*3.19f,7.45f,.69f,.68f);
                panel(RAIL,0,-1.11f,s*3.1f,7.68f,1.26f,.66f);
                for(int i=0;i<4;i++) {
                    panel(GLASS,-2.59f+i*1.7f,1.28f,s*3.45f,1.43f,.75f,.14f);
                    panel(LIGHT,-2.52f+i*1.7f,1.37f,s*3.54f,1.12f,.19f,.075f);
                }
                if(section==1 || section==2 || section==3) {
                    panel(ENGINE,0,-2.8f,s*4.2f,7.48f,1.12f,3.55f);
                    for(int i=0;i<2;i++) {
                        float dx=i*3.67f-1.57f;
                        panel(section==2?CASING:COPPER,dx,-1.19f,s*4.69f,3.47f,2.91f,2.8f);
                        panel(RIB,dx,-1.1f,s*4.69f,.42f,3.23f,3.02f);
                        panel(PAINT,dx,-1.13f,s*6.23f,.5f,.76f,.11f);
                    }
                }
                if(section==0) {
                    // Upper tail, swept stabilizers and twin outboard engines.
                    panel(TRIM,-.6f,3.75f,s*2.28f,5.4f,3.6f,.65f);
                    panel(SHELL,-1.55f,6.05f,s*2.28f,3.6f,1.25f,.68f);
                    panel(PAINT,-1.97f,7.1f,s*2.28f,2.98f,.87f,.72f);
                    panel(LIGHT,-3.22f,7.52f,s*2.28f,.37f,.34f,.72f);
                    for(int q=0;q<4;q++) {
                        panel(q==2?PAINT:TRIM,1-q*.83f,1.78f+q*.38f,s*(4+q*2),6-.7f*q,.85f,2.07f);
                    }
                    engine(-.8f,2.64f,s*7.02f,t);
                    engine(.2f,-1.21f,s*3.23f,t);
                }
                if(section==3) {
                    for(int q=0;q<5;q++)
                        panel(q==3?PAINT:TRIM,-q*1.08f,-.26f-q*.25f,s*(4+q*1.96f),4.85f-q*.52f,.54f,2);
                    panel(ENGINE,-4.4f,-1.19f,s*12.08f,4.2f,1.03f,1.18f);
                    panel(LIGHT,-5.8f,-1.17f,s*12.08f,.31f,1.08f,1.24f);
                }
            }
            if(section==2) {
                panel(RAIL,0,4,0,4.64f,2.02f,3.32f);
                panel(PAINT,0,5,0,5.37f,.47f,3.91f);
                panel(ENGINE,0,6.04f,0,.38f,2.75f,.4f);
                panel(HEAT,0,7.51f,0,.52f,.44f,.5f);
            }
            if(section==4) {
                panel(TRIM,3.79f,-.52f,0,4.45f,3.57f,5.7f);
                panel(PAINT,5.81f,-.43f,0,1.63f,2.47f,4.6f);
                panel(SHELL,6.94f,-.55f,0,1.26f,1.61f,3.74f);
                panel(RIB,-.3f,3.7f,0,6.6f,2.45f,5.91f);
                panel(GLASS,.18f,4.12f,0,6.42f,1.28f,6.13f);
                panel(SHELL,-.29f,4.97f,0,6.89f,.49f,6.39f);
                for(int j=0;j<4;j++) panel(ENGINE,-2.71f+j*1.86f,4.09f,0,.24f,1.53f,6.22f);
            }
            pose.popPose();
        }
        buffer.endBatch();
        detonation(-10,0,5,burst,0);
        detonation(5,0,4,burst-.42f,1);
        detonation(-2,2,6,burst-.77f,2);
    }
    private void engine(float x,float y,float z,float t) {
        pose.pushPose();
        pose.translate(x,y,z);
        panel(ENGINE,0,0,0,9,3.81f,3.63f);
        panel(SHELL,1.63f,0,0,4.05f,4.08f,3.8f);
        for(int s:new int[]{-1,1}) {
            panel(RIB,1.46f,.04f,s*1.93f,3.24f,1.72f,.16f);
            for(int i=0;i<5;i++) panel(i==0?LIGHT:ENGINE,.28f+i*.57f,0,s*2.035f,.24f,1.14f,.09f);
        }
        panel(PAINT,-1.43f,0,0,1.33f,4.26f,3.88f);
        panel(RIB,-4.29f,0,0,1.75f,4.1f,3.93f);
        for(int i=0;i<3;i++) {
            float a=2.98f-i*.8f;
            panel(i==0?Blocks.CYAN_CONCRETE:i==1?Blocks.LIGHT_BLUE_CONCRETE:LIGHT,-5.34f-i*.99f,0,0,1.1f,a,a);
        }
        panel(LIGHT,-7.26f,0,0,2.11f+(float)sin(40*t)*.7f,.59f,.59f);
        pose.popPose();
    }
    private static final ResourceLocation[] CLOUD=new ResourceLocation[16];
    static {
        for(int i=0;i<CLOUD.length;i++)
            CLOUD[i]=ResourceLocation.withDefaultNamespace("textures/particle/explosion_"+i+".png");
    }
    // Vanilla explosion sprites, oriented to the lens, at the positions of separating ship modules.
    private void plume(float x,float y,float z,float r,int frame,int color) {
        var p=pose.last().pose().transformPosition(x,y,z,new org.joml.Vector3f());
        var v=buffer.getBuffer(RenderType.entityTranslucentEmissive(CLOUD[frame]));
        for(int j=0;j<4;j++) {
            float u=j==0||j==1?0:1, t=j==1||j==2?1:0;
            v.addVertex(p.x+(2*u-1)*r,p.y+(1-2*t)*r,p.z).setColor(color).setUv(u,t)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0,0,1);
        }
    }
    private void detonation(float x,float y,float z,float f,int seed) {
        if(f<=0 || f>1.96f) return;
        for(int i=0;i<38;i++) {
            float age=f-(i%8)*.059f;
            if(age<0 || age>1.44f) continue;
            float d=age*(i%7+5), angle=i*2.4f+seed;
            float size=(1.44f+(i%5)*.36f)*Opening.ramp(age*10)*(1+age*.62f);
            int color=age<.165f?0xfffff8d8:age<.3f?0xffffc452:age<.45f?0xffff722d:age<.65f?
                0xff9a5136:i%2==0?0xe0444045:0xe0252632;
            plume(x+d*(float)cos(angle),y+d*(float)sin(angle)+f*f,z+4+(float)sin(i*15)*d*.4f,
                size,min(15,(int)(age*11)),color);
        }
        for(int k=0;k<38;k++) {
            float d=(8+k%11)*f,sz=.085f+(k%4)*.089f;
            panel(k%3==0?HEAT:k%3==1?TRIM:FRAME,x+d*(float)cos(k*4),y+d*(float)sin(k*4)-9*f*f,z,
                sz,sz*1.7f,sz);
        }
    }
}
