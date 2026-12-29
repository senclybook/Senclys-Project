package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class JetpackLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath("sencly", "textures/entity/jetpack.png");
    private final ModelPart pack;
    private final ModelPart vectorPack;
    private final ModelPart glow;
    private final ModelPart vectorGlow;

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer player)
                player.addLayer(new JetpackLayer(player));
        }
    }

    private JetpackLayer(PlayerRenderer renderer) {
        super(renderer);
        // Primary White-Orange Aerospace dual-thruster turbine pack (32x32 logical UV mapped onto 128x128 HD atlas).
        var mesh = new MeshDefinition();
        var boxes = CubeListBuilder.create()
            .texOffs(0, 0).addBox(-2, 1, 2.6f, 4, 8, 3)
            .texOffs(16, 5).addBox(-1.5f, 0, 3.1f, 3, 1, 2);
        for (int x : new int[]{-5, 2}) {
            boxes.texOffs(0, 12).addBox(x, 0, 2.6f, 3, 9, 4)
                 .texOffs(16, 0).addBox(x + 0.5f, -1, 3.1f, 2, 1, 3)
                 .texOffs(16, 12).addBox(x + 0.5f, 9, 3.1f, 2, 2, 3);
        }
        mesh.getRoot().addOrReplaceChild("pack", boxes, PartPose.ZERO);
        pack = LayerDefinition.create(mesh, 32, 32).bakeRoot();

        // Flagship Vector Jetpack Mk.II swept stabilizer winglets & upper vector intake cowls.
        var vecMesh = new MeshDefinition();
        var vecBoxes = CubeListBuilder.create()
            .texOffs(16, 18).addBox(-7.5f, 1.5f, 3.8f, 3, 6, 2)
            .texOffs(16, 18).addBox(4.5f, 1.5f, 3.8f, 3, 6, 2)
            .texOffs(0, 26).addBox(-5.2f, -1.5f, 2.9f, 3, 2, 4)
            .texOffs(0, 26).addBox(2.2f, -1.5f, 2.9f, 3, 2, 4);
        vecMesh.getRoot().addOrReplaceChild("vector", vecBoxes, PartPose.ZERO);
        vectorPack = LayerDefinition.create(vecMesh, 32, 32).bakeRoot();

        // Emissive plasma-cyan core gauge & thruster exhaust throat glow (rendered full-bright).
        var glowMesh = new MeshDefinition();
        var glowBoxes = CubeListBuilder.create()
            .texOffs(26, 0).addBox(-1, 2.5f, 4.65f, 2, 2, 1)
            .texOffs(27, 4).addBox(-4.0f, 10.05f, 4.1f, 1, 1, 1)
            .texOffs(27, 4).addBox(3.0f, 10.05f, 4.1f, 1, 1, 1);
        glowMesh.getRoot().addOrReplaceChild("glow", glowBoxes, PartPose.ZERO);
        glow = LayerDefinition.create(glowMesh, 32, 32).bakeRoot();

        // Emissive cyan wingtip navigation strips for Vector Jetpack Mk.II.
        var vecGlowMesh = new MeshDefinition();
        var vecGlowBoxes = CubeListBuilder.create()
            .texOffs(27, 7).addBox(-7.55f, 3.5f, 4.3f, 1, 2, 1)
            .texOffs(27, 7).addBox(6.55f, 3.5f, 4.3f, 1, 2, 1);
        vecGlowMesh.getRoot().addOrReplaceChild("vglow", vecGlowBoxes, PartPose.ZERO);
        vectorGlow = LayerDefinition.create(vecGlowMesh, 32, 32).bakeRoot();
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float swing, float amount, float partial, float age, float yaw, float pitch) {
        ItemStack equipped = Jetpack.equipped(player);
        if (player.isInvisible() || equipped.isEmpty()) return;
        boolean vector = equipped.is(WorkshopGear.VECTOR_JETPACK.get());
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        var buf = buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN));
        pack.render(pose, buf, light, OverlayTexture.NO_OVERLAY);
        if (vector) vectorPack.render(pose, buf, light, OverlayTexture.NO_OVERLAY);
        glow.render(pose, buf, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        if (vector) vectorGlow.render(pose, buf, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
