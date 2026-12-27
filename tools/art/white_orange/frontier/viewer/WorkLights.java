package plan.senclydocks;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import plan.sencly.FactoryMotion;

/** The yard is lit at the assembly jig, not inside the solid controller seven blocks away. */
@EventBusSubscriber(modid=FreightFinish.ID,value=Dist.CLIENT)
public final class WorkLights implements BlockEntityRenderer<BlockEntity> {
    // All process plants share this type. Delegate drawing, culling and bounds to their own renderer.
    @SuppressWarnings("unchecked")
    private final BlockEntityRenderer<BlockEntity> motion=(BlockEntityRenderer<BlockEntity>)(BlockEntityRenderer<?>)new FactoryMotion();
    private static final ResourceLocation PLANT=ResourceLocation.parse("sencly:chemical_reactor");
    private static final ResourceLocation YARD=ResourceLocation.parse("sencly:shipyard");

    @SubscribeEvent(priority=EventPriority.LOWEST)
    @SuppressWarnings("unchecked")
    public static void register(EntityRenderersEvent.RegisterRenderers e){
        var type=BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(PLANT).orElse(null);
        if(type!=null)e.registerBlockEntityRenderer((BlockEntityType<BlockEntity>)type,ctx->new WorkLights());
    }

    @Override public int getViewDistance(){return motion.getViewDistance();}
    @Override public AABB getRenderBoundingBox(BlockEntity entity){return motion.getRenderBoundingBox(entity);}
    @Override public boolean shouldRenderOffScreen(BlockEntity entity){return motion.shouldRenderOffScreen(entity);}
    @Override public boolean shouldRender(BlockEntity entity,net.minecraft.world.phys.Vec3 camera){return motion.shouldRender(entity,camera);}

    @Override public void render(BlockEntity entity,float tick,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var level=entity.getLevel();
        var state=entity.getBlockState();
        if(level!=null&&YARD.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()))
                &&state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)){
            var back=state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
            var jig=entity.getBlockPos().relative(back,7).above(3);
            if(level.hasChunkAt(jig)){
                int sample=LevelRenderer.getLightColor(level,jig);
                // Inspection lamps provide a warm low level at night, while retaining skylight and weather.
                light=LightTexture.pack(Math.max(9,LightTexture.block(sample)),LightTexture.sky(sample));
            }
        }
        motion.render(entity,tick,pose,buffers,light,overlay);
    }
}
