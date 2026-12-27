package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import static plan.sencly.TransportHull.part;

/** Local axes match WorkshopShapes. The drive paths are reserved by AIR slots in the blueprint. */
final class WorkshopMotion {
    private WorkshopMotion(){}
    private static final Block BODY=Blocks.POLISHED_DEEPSLATE,STEEL=Blocks.LIGHT_GRAY_CONCRETE,
        GUIDE=Blocks.ORANGE_CONCRETE,ICE=Blocks.SEA_LANTERN,HOT=Blocks.SHROOMLIGHT;
    private static final int LIT=LightTexture.FULL_BRIGHT;

    static void render(ProcessPlant machine,float time,PoseStack pose,MultiBufferSource buf,int light){
        for(int bay=0;bay<=(machine.rearDrive?1:0);bay++){
            // Adjacent groups run out of phase, even on a common drive.
            float t=time+bay*17;
            float stroke=.5f+.5f*Mth.sin(t*.127f);
            float z=-2-bay*4,wide=-3-bay*5;
            var mc=Minecraft.getInstance();
            switch(machine.station){
                case "roller_mill" -> {
                    for(int s=-1;s<=1;s+=2){
                        pose.pushPose();
                        pose.translate(s*.235f,2.64,z-.5f);
                        pose.mulPose(Axis.ZP.rotationDegrees(s*t*9%360));
                        part(mc,pose,buf,BODY,0,0,0,.28f,.28f,1.91f,light);
                        part(mc,pose,buf,STEEL,0,0,0,.436f,.085f,1.82f,light);
                        part(mc,pose,buf,GUIDE,0,0,0,.085f,.436f,1.82f,light);
                        pose.popPose();
                    }
                }
                case "tunnel_kiln" -> {
                    float depth=wide+1.96f-3.92f*stroke;
                    part(mc,pose,buf,BODY,0,1.07f,wide,.86f,.13f,4.93f,light);
                    part(mc,pose,buf,HOT,0,1.26f,depth,.73f,.23f,.86f,LIT);
                    for(int s=-1;s<=1;s+=2)
                        part(mc,pose,buf,GUIDE,s*.45f,1.58f,depth,.062f,.61f,.085f,LIT);
                }
                case "sorting_gallery" -> {
                    for(int s=-1;s<=1;s+=2){
                        pose.pushPose();
                        pose.translate(s*2,2.5,z+.64f);
                        pose.mulPose(Axis.ZP.rotationDegrees(s*t*5%360));
                        part(mc,pose,buf,BODY,0,0,0,.63f,.63f,.225f,light);
                        part(mc,pose,buf,STEEL,0,0,.13f,.86f,.12f,.06f,light);
                        part(mc,pose,buf,GUIDE,0,.20f,.13f,.12f,.39f,.06f,LIT);
                        pose.popPose();
                    }
                }
                case "electrolysis_hall" -> {
                    for(int s=-1;s<=1;s+=2){
                        float rise=s>0?stroke:1-stroke;
                        float y=2.19f+.49f*rise;
                        part(mc,pose,buf,BODY,s*2,2.36f,z-1,.13f,.7f,.15f,light);
                        part(mc,pose,buf,s>0?ICE:HOT,s*2,y,z-1,.68f,.13f,.58f,LIT);
                        part(mc,pose,buf,STEEL,s*2,y+.10f,z-1,.61f,.09f,.55f,light);
                    }
                }
                case "sequencing_line" -> {
                    float x=2.28f*stroke-1.14f;
                    part(mc,pose,buf,BODY,0,3.09f,z+1,2.89f,.16f,.28f,light);
                    part(mc,pose,buf,STEEL,x,3.25f,z+1,.46f,.22f,.51f,light);
                    part(mc,pose,buf,ICE,x,3.22f,z+1.29f,.32f,.063f,.08f,LIT);
                }
                case "press_train" -> {
                    float die=2.75f-.59f*stroke*stroke;
                    for(int s=-1;s<=1;s+=2)
                        part(mc,pose,buf,STEEL,s*.88f,(die+3)*.5f,wide,.31f,3-die,.36f,light);
                    part(mc,pose,buf,BODY,0,die,wide,2.66f,.27f,.91f,light);
                    part(mc,pose,buf,GUIDE,0,die+.02f,wide+.47f,2.35f,.095f,.034f,light);
                }
                case "vacuum_battery" -> {
                    for(int s=-1;s<=1;s+=2){
                        part(mc,pose,buf,BODY,s*2,3.1f,z-.5f,.33f,.19f,1.91f,light);
                        part(mc,pose,buf,HOT,s*2,3.24f,z+.24f-1.48f*stroke,.5f,.1f,.38f,LIT);
                    }
                }
                case "well_cluster" -> {
                    for(int s=-1;s<=1;s+=2){
                        float end=5.33f+(s>0?stroke:1-stroke)*1.21f;
                        part(mc,pose,buf,STEEL,s*2,(end+5)*.5f,wide,.24f,end-5,.29f,light);
                        part(mc,pose,buf,GUIDE,s*1.91f,end,wide,.79f,.32f,.58f,light);
                        part(mc,pose,buf,BODY,s*1.91f,end+.2f,wide,.75f,.13f,.47f,light);
                    }
                }
                case "service_hangar" -> {
                    float y=1.32f+1.19f*stroke;
                    part(mc,pose,buf,STEEL,0,(y+3)*.5f,wide,.14f,3-y,.17f,light);
                    part(mc,pose,buf,BODY,0,y,wide,.8f,.24f,.54f,light);
                    part(mc,pose,buf,ICE,0,y-.153f,wide,.64f,.061f,.39f,LIT);
                }
                case "casting_line" -> {
                    float depth=z+.91f-2.85f*stroke;
                    part(mc,pose,buf,BODY,0,1.16f,depth,.82f,.29f,.95f,light);
                    part(mc,pose,buf,stroke<.62f?HOT:STEEL,0,1.32f,depth,.64f,.068f,.78f,stroke<.62f?LIT:light);
                    if(Math.abs(depth-z)<.31f)part(mc,pose,buf,HOT,0,1.684f,z,.117f,.625f,.117f,LIT);
                }
                case "assembly_hall" -> {
                    // Keep both pallets within the two guide gates at the end of this bay.
                    for(int i=0;i<2;i++){
                        float depth=z+.98f-i*1.9f-1.03f*stroke;
                        part(mc,pose,buf,BODY,0,1.13f,depth,.77f,.23f,.83f,light);
                        part(mc,pose,buf,STEEL,0,1.32f,depth,.63f,.17f,.68f,light);
                        part(mc,pose,buf,ICE,0,1.36f,depth+.35f,.48f,.07f,.048f,LIT);
                    }
                }
            }
        }
    }
}
