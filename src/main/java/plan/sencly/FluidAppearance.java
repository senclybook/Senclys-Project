package plan.sencly;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.*;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class FluidAppearance {
    private FluidAppearance(){}
    @SubscribeEvent public static void setup(RegisterClientExtensionsEvent event){
        for(var medium:ProcessFluids.MEDIA)event.registerFluidType(new IClientFluidTypeExtensions(){
            @Override public int getTintColor(){return medium.color;}
            @Override public ResourceLocation getStillTexture(){return ResourceLocation.withDefaultNamespace("block/water_still");}
            @Override public ResourceLocation getFlowingTexture(){return ResourceLocation.withDefaultNamespace("block/water_flow");}
        },medium.type.get());
    }
}
