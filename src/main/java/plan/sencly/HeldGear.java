package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;

/** Bake the hand meshes once per resource reload. Slots, JEI and conveyor items keep the icon. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class HeldGear {
    static final List<String> ITEMS=List.of(
        "extractor","extractor_mk2","extractor_mk3","visor","visor_mk2","wrench","line_probe",
        "structure_projector","terminal","factory_blueprint","power_cell","energy_cell",
        "wire_spool","freight_pair","liquid_drum","gas_cylinder",
        "jetpack","vector_jetpack","eva_helmet","eva_chest","eva_legs","eva_boots");

    private HeldGear() {}

    private static ModelResourceLocation meshId(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("sencly","item/gear/physical/"+name));
    }

    @SubscribeEvent public static void register(ModelEvent.RegisterAdditional event) {
        for(String name:ITEMS) event.register(meshId(name));
    }

    @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult event) {
        var models=event.getModels();
        for(String name:ITEMS) {
            var id=ModelResourceLocation.inventory(ResourceLocation.fromNamespaceAndPath("sencly",name));
            var icon=models.get(id);
            var body=models.get(meshId(name));
            // Preserve separate-transforms resource packs, custom renderers and existing 3-D models.
            if(!(icon instanceof SimpleBakedModel) || icon.isGui3d() || body==null
                    || !body.getTransforms().hasTransform(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND)) continue;
            models.put(id,new Instrument(icon,body));
        }
    }

    private static final class Instrument extends BakedModelWrapper<BakedModel> {
        private final BakedModel body;
        Instrument(BakedModel icon,BakedModel body) {
            super(icon);
            this.body=body;
        }
        @Override public BakedModel applyTransform(ItemDisplayContext view,PoseStack pose,boolean left) {
            return switch(view) {
                case FIRST_PERSON_RIGHT_HAND,FIRST_PERSON_LEFT_HAND -> body.applyTransform(view,pose,left);
                case THIRD_PERSON_RIGHT_HAND,THIRD_PERSON_LEFT_HAND -> {
                    var model=body.applyTransform(view,pose,left);
                    ExtractorBeam.captureArm(view,pose);
                    yield model;
                }
                case HEAD -> body.getTransforms().hasTransform(view) ? body.applyTransform(view,pose,left)
                    : originalModel.applyTransform(view,pose,left);
                default -> originalModel.applyTransform(view,pose,left);
            };
        }
    }
}
