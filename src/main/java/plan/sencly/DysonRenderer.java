package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import plan.sencly.multiblock.CoreDetail;
import static plan.sencly.multiblock.CoreDetail.*;

/**
 * Pure client-side, zero-Mixin BlockEntityRenderer for all three monumental Dyson Swarm installations:
 * Rail Ejector (rail_ejector), Ray Receiver (ray_receiver), and Vertical Launch Silo (vertical_silo).
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class DysonRenderer<T extends OrbitalUnit> implements BlockEntityRenderer<T> {
    private static final int VIEW_RANGE = 240;

    private final OrbitalUnit.Kind kind;

    private DysonRenderer(OrbitalUnit.Kind kind) {
        this.kind = kind;
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DysonSwarm.EJECTOR_TYPE.get(), ctx -> new DysonRenderer<>(OrbitalUnit.Kind.EJECTOR));
        event.registerBlockEntityRenderer(DysonSwarm.RECEIVER_TYPE.get(), ctx -> new DysonRenderer<>(OrbitalUnit.Kind.RECEIVER));
        event.registerBlockEntityRenderer(DysonSwarm.SILO_TYPE.get(), ctx -> new DysonRenderer<>(OrbitalUnit.Kind.SILO));
    }

    private static Direction facing(OrbitalUnit unit) {
        return unit.getBlockState().getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.NORTH);
    }

    private static boolean formed(OrbitalUnit unit) {
        return !unit.isRemoved() && unit.getLevel() != null
            && unit.getBlockState().getOptionalValue(WorkshopVisual.FORMED).orElse(false);
    }

    private BlockPos anchor(OrbitalUnit unit, Direction front) {
        int depth = switch (kind) {
            case EJECTOR -> 18;
            case RECEIVER -> 4;
            case SILO -> 3;
        };
        return unit.getBlockPos().relative(front.getOpposite(), depth);
    }

    private CoreDetail detail(Vec3 camera, BlockPos at) {
        double yBias = switch (kind) {
            case EJECTOR -> 14.0;
            case RECEIVER -> 22.0;
            case SILO -> 26.0;
        };
        double dx = camera.x - (at.getX() + 0.5);
        double dz = camera.z - (at.getZ() + 0.5);
        double dy = (camera.y - (at.getY() + yBias)) * 0.4;
        double dSq = dx * dx + dz * dz + dy * dy;
        if (dSq < 84.0 * 84.0) return NEAR;
        if (dSq < 160.0 * 160.0) return MEDIUM;
        return dSq < (double) VIEW_RANGE * VIEW_RANGE ? DISTANT : HIDDEN;
    }

    @Override
    public AABB getRenderBoundingBox(T unit) {
        Direction depth = facing(unit).getOpposite();
        BlockPos pos = unit.getBlockPos();
        return switch (kind) {
            case EJECTOR -> new AABB(pos).inflate(10, 4, 10)
                .expandTowards(depth.getStepX() * 135, 105, depth.getStepZ() * 135);
            case RECEIVER -> new AABB(pos.relative(depth, 4)).inflate(22, 4, 22)
                .expandTowards(0, 186, 0);
            case SILO -> new AABB(pos.relative(depth, 3)).inflate(12, 4, 12)
                .expandTowards(0, 245, 0);
        };
    }

    @Override
    public int getViewDistance() {
        return VIEW_RANGE;
    }

    @Override
    public boolean shouldRenderOffScreen(T unit) {
        return formed(unit);
    }

    @Override
    public boolean shouldRender(T unit, Vec3 camera) {
        if (!formed(unit)) return false;
        return detail(camera, anchor(unit, facing(unit))) != HIDDEN;
    }

    @Override
    public void render(T unit, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!formed(unit)) return;
        var level = unit.getLevel();
        if (level == null) return;
        Direction front = facing(unit);
        CoreDetail lod = detail(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), anchor(unit, front));
        if (lod == HIDDEN) return;

        boolean active = unit.getBlockState().getOptionalValue(WorkshopVisual.WORKING).orElse(false);
        float time = 0f;
        if (active) {
            // Subtle deterministic stagger across adjacent launchers/silos while staying exact mod 7200
            int stagger = Math.floorMod(unit.getBlockPos().hashCode(), 6) * 30;
            time = ((level.getGameTime() + stagger) % 7200L) + partial;
        }

        pose.pushPose();
        try {
            pose.translate(0.5, 0.0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
            switch (kind) {
                case EJECTOR -> DysonArchitecture.renderEjector(pose, buffers, lod, time, active);
                case RECEIVER -> DysonArchitecture.renderReceiver(pose, buffers, lod, time, active);
                case SILO -> DysonArchitecture.renderSilo(pose, buffers, lod, time, active);
            }
        } finally {
            pose.popPose();
        }
    }
}
