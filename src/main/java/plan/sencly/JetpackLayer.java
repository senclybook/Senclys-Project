package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class JetpackLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath("sencly", "textures/entity/jetpack.png");
    private final ModelPart pack;

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer player)
                player.addLayer(new JetpackLayer(player));
        }
    }

    private JetpackLayer(PlayerRenderer renderer) {
        super(renderer);
        var mesh = new MeshDefinition();
        var boxes = CubeListBuilder.create().texOffs(0, 0).addBox(-2, 1, 2.6f, 4, 8, 3);
        for (int x : new int[]{-5, 2}) {
            boxes.texOffs(0, 12).addBox(x, 0, 2.6f, 3, 9, 4)
                 .texOffs(16, 12).addBox(x + .5f, 9, 3.1f, 2, 2, 3);
        }
        mesh.getRoot().addOrReplaceChild("pack", boxes, PartPose.ZERO);
        pack = LayerDefinition.create(mesh, 32, 32).bakeRoot();
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float swing, float amount, float partial, float age, float yaw, float pitch) {
        if (player.isInvisible() || Jetpack.equipped(player).isEmpty()) return;
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        pack.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN)), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
