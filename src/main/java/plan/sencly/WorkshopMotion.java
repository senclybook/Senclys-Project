package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint.Role;
import static plan.sencly.WorkshopParts.part;

/** Local axes match WorkshopShapes. The drive paths are reserved by AIR slots in the blueprint. */
final class WorkshopMotion {
    private WorkshopMotion(){}
    private static Block body(){return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("sencly","dyson_casing"));}
    private static Block steel(){return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("sencly","clean_casing"));}
    private static Block guide(){return MultiblockBlocks.KIT.get(Role.SERVICE).get();}
    private static Block ice(){return MultiblockBlocks.KIT.get(Role.GUIDE).get();}
    private static Block hot(){return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("sencly","focus_array"));}
    private static final int LIT=LightTexture.FULL_BRIGHT;

    static void render(ProcessPlant machine,float time,PoseStack pose,MultiBufferSource buf,int light,
                       int overlay,boolean working){
        Block BODY=body(), STEEL=steel(), GUIDE=guide(), ICE=ice(), HOT=hot();
        int count=machine.builtBays;
        for(int bay=0;bay<count;bay++){
            boolean driven=working&&(bay==0||machine.rearDrive);
            float t=driven?time+bay*17:0;
            float stroke=driven?.5f+.5f*Mth.sin(t*.127f):machine.station.equals("press_train")?0:.5f;
            WorkshopShell.render(machine,bay,driven,t,stroke,pose,buf,light,overlay);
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
                case "electrolysis_hall" -> {
                    for(int s=-1;s<=1;s+=2){
                        float rise=s>0?stroke:1-stroke;
                        float y=2.19f+.49f*rise;
                        part(mc,pose,buf,BODY,s*2,2.36f,z-1,.13f,.7f,.15f,light);
                        part(mc,pose,buf,driven?(s>0?ICE:HOT):BODY,s*2,y,z-1,.68f,.13f,.58f,driven?LIT:light);
                        part(mc,pose,buf,STEEL,s*2,y+.10f,z-1,.61f,.09f,.55f,light);
                    }
                }
                case "sequencing_line" -> {
                    part(mc,pose,buf,BODY,0,3.09f,z+1,2.89f,.16f,.28f,light);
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
                        part(mc,pose,buf,driven?HOT:STEEL,s*2,3.24f,z+.24f-1.48f*stroke,.5f,.1f,.38f,driven?LIT:light);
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
            }
        }
    }
}
