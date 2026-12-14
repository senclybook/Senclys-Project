/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.math.Axis
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.blockentity.BlockEntityRenderer
 *  net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider$Context
 *  net.minecraft.client.renderer.entity.ItemRenderer
 *  net.minecraft.core.Direction
 *  net.minecraft.world.item.ItemDisplayContext
 *  net.minecraft.world.item.ItemStack
 *  net.neoforged.api.distmarker.Dist
 *  net.neoforged.bus.api.SubscribeEvent
 *  net.neoforged.fml.common.EventBusSubscriber
 *  net.neoforged.neoforge.client.event.EntityRenderersEvent$RegisterRenderers
 */
package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import plan.sencly.Industry;
import plan.sencly.Machine;

@EventBusSubscriber(modid="sencly", value={Dist.CLIENT})
public final class BeltRenderer
implements BlockEntityRenderer<Machine> {
    final ItemRenderer items;

    BeltRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.getItemRenderer();
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers registerRenderers) {
        registerRenderers.registerBlockEntityRenderer(Industry.MACHINE.get(), BeltRenderer::new);
    }

    public void render(Machine machine, float f, PoseStack poseStack, MultiBufferSource multiBufferSource, int n, int n2) {
        if (!machine.belt || machine.getLevel() == null) {
            return;
        }
        float f2 = machine.blocked ? 0.5f : ((float)(machine.getLevel().getGameTime() % 5L) + f) / 5.0f;
        this.draw(machine, machine.cargo, machine.entry, (f2 - 1.0f) * 0.5f, poseStack, multiBufferSource, n, n2);
        this.draw(machine, machine.head, machine.direction(), f2 * 0.5f, poseStack, multiBufferSource, n, n2);
    }

    private void draw(Machine machine, ItemStack itemStack, Direction direction, float f, PoseStack poseStack, MultiBufferSource multiBufferSource, int n, int n2) {
        if (itemStack.isEmpty()) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0.5 + (double)((float)direction.getStepX() * f), 0.355, 0.5 + (double)((float)direction.getStepZ() * f));
        poseStack.mulPose(Axis.XP.rotationDegrees(-90.0f));
        poseStack.scale(0.48f, 0.48f, 0.48f);
        this.items.renderStatic(itemStack, ItemDisplayContext.FIXED, n, n2, poseStack, multiBufferSource, machine.getLevel(), 0);
        poseStack.popPose();
    }
}

