package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ModelEvent;

/** One reusable, baked shell per physical bay. Neither idle machines nor a rear
 *  bay waiting for a larger batch animate. No block scans, block replacements or private atlas. */
final class WorkshopShell {
    private WorkshopShell() {}

    private static ModelResourceLocation key(String name){
        return ModelResourceLocation.standalone(ResourceLocation.parse("sencly:block/formed_"+name));
    }
    private record Kit(ModelResourceLocation plates,ModelResourceLocation lights,int pitch){}
    private static final Map<String,Kit> KITS=new HashMap<>();
    private static final ModelResourceLocation HUB=key("mill_hub"), PICKUP=key("assembly_head"), BEAM=key("well_beam");
    static {
        for(var model:ProcessSeries.ALL)if(model.hall()){
            String name=model.id();
            int pitch=name.equals("press_train")||name.equals("well_cluster")?5:4;
            KITS.put(name,new Kit(key(name),key(name+"_lit"),pitch));
        }
    }

    static void register(ModelEvent.RegisterAdditional event){
        for(var kit:KITS.values()){
            event.register(kit.plates());
            event.register(kit.lights());
        }
        event.register(HUB);
        event.register(PICKUP);
        event.register(BEAM);
    }
    static boolean present(String name){return KITS.containsKey(name);}

    static void render(ProcessPlant plant,int bay,boolean driven,float t,float stroke,
                       PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        Kit kit=KITS.get(plant.station);
        pose.pushPose();
        pose.translate(0,0,-bay*kit.pitch());
        // The controller renderer faces +Z. Models use the blueprint's -Z front.
        pose.mulPose(Axis.YP.rotationDegrees(180));
        var out=buffers.getBuffer(RenderType.solid());
        draw(plant,kit.plates(),pose,out,light,overlay);
        if(driven)draw(plant,kit.lights(),pose,out,LightTexture.FULL_BRIGHT,overlay);
        switch(plant.station){
            case "roller_mill" -> {
                for(int s=-1;s<=1;s+=2){
                    pose.pushPose();
                    pose.translate(s*.875,1.71,.19);
                    pose.mulPose(Axis.ZP.rotationDegrees(s*t*2.25f%360));
                    draw(plant,HUB,pose,out,light,overlay);
                    pose.popPose();
                }
            }
            case "sequencing_line" -> {
                pose.translate(2.18f*stroke-1.09f,3.34,.85);
                draw(plant,PICKUP,pose,out,light,overlay);
            }
            case "well_cluster" -> {
                pose.translate(0,5.94,2.06);
                pose.mulPose(Axis.ZP.rotationDegrees((.5f-stroke)*35.5f));
                draw(plant,BEAM,pose,out,light,overlay);
            }
        }
        pose.popPose();
    }

    private static void draw(ProcessPlant plant,ModelResourceLocation id,PoseStack pose,
                             VertexConsumer out,int light,int overlay){
        var mc=Minecraft.getInstance();
        // Resolve through the current manager so a resource reload cannot leave stale sprites.
        var model=mc.getModelManager().getModel(id);
        pose.pushPose();
        pose.translate(-2,2,0);
        pose.scale(4,4,4);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(),out,
            plant.getBlockState(),model,1f,1f,1f,light,overlay);
        pose.popPose();
    }
}
