package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import plan.sencly.multiblock.CoreDetail;
import plan.sencly.multiblock.LandmarkModules;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockBlueprint.Facing;
import plan.sencly.multiblock.MultiblockBlueprint.Role;
import plan.sencly.multiblock.MultiblockHost;
import static plan.sencly.MegastructureDetail.*;
import static plan.sencly.multiblock.CoreDetail.*;
import static plan.sencly.multiblock.LandmarkShapes.*;

/** Only the live, moving parts use a BER. The fitted armour stays in normal chunk meshes. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class LandmarkRenderer<T extends LandmarkController> implements BlockEntityRenderer<T> {
    private static final int TEAL = CYAN, BLUE = DEEP_BLUE, WHITE = SOLAR_WHITE;
    private static final int RANGE = 352;
    private static final float HORIZON = 1.65f, CABLE_TOP = 360f;
    private static final float HALO_Y = ElevatorArchitecture.HALO_Y;
    private static final float GATE_Y = ElevatorArchitecture.GATE_Y;
    static final float CLIMBER_MIN_Y = 6.0f, CLIMBER_MAX_Y = 336.0f, CLIMBER_CYCLE = 1200.0f;
    private final boolean lift;

    private LandmarkRenderer(boolean lift) { this.lift = lift; }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(MultiblockBlocks.ELEVATOR_TYPE.get(), ctx -> new LandmarkRenderer<>(true));
        event.registerBlockEntityRenderer(MultiblockBlocks.RING_TYPE.get(), ctx -> new LandmarkRenderer<>(false));
    }
    @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult event) { LandmarkFinish.bake(event); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) { LandmarkFinish.tick(); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { LandmarkFinish.clear(); }

    private static Circle circle(CoreDetail detail) {
        return detail == NEAR ? C48 : detail == MEDIUM ? C24 : C12;
    }

    private static boolean formed(LandmarkController unit) {
        var state = unit.getBlockState();
        return !unit.isRemoved() && unit.getLevel() != null && state.getOptionalValue(WorkshopVisual.FORMED).orElse(false);
    }

    private static boolean lit(LandmarkController unit) {
        return formed(unit) && unit.getBlockState().getOptionalValue(WorkshopVisual.WORKING).orElse(false);
    }

    private BlockPos centre(T be) {
        Direction front = be.getBlockState().getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.NORTH);
        return be.getBlockPos().relative(front.getOpposite(), lift ? ELEVATOR_DEPTH : RING_DEPTH);
    }

    @Override public AABB getRenderBoundingBox(T be) {
        var at = centre(be);
        return lift ? new AABB(at).inflate(54, 2, 54).expandTowards(0, CABLE_TOP + 24, 0)
                    : new AABB(at.above(RING_Y)).inflate(18, 16, 18);
    }
    @Override public int getViewDistance() { return RANGE; }
    // The crown and the cable may be visible even if the entire controller section is off-screen.
    @Override public boolean shouldRenderOffScreen(T be) { return true; }
    private CoreDetail detail(Vec3 camera, BlockPos at) {
        if (lift) {
            double dx = camera.x - (at.getX() + 0.5);
            double dz = camera.z - (at.getZ() + 0.5);
            double dy = (camera.y - (at.getY() + 72.0)) * 0.35;
            double d = dx * dx + dz * dz + dy * dy;
            if (d < 104 * 104) return NEAR;
            if (d < 210 * 210) return MEDIUM;
            return d < RANGE * RANGE ? DISTANT : HIDDEN;
        }
        double d = camera.distanceToSqr(at.getX()+.5, at.getY()+RING_Y+.5, at.getZ()+.5);
        if (d < 48*48) return NEAR;
        if (d < 112*112) return MEDIUM;
        return d < 192*192 ? DISTANT : HIDDEN;
    }
    @Override public boolean shouldRender(T be, Vec3 camera) {
        if (be.isRemoved() || be.getLevel() == null) return false;
        var lod = detail(camera, centre(be));
        return lod != HIDDEN && ((lift && formed(be)) || lit(be) || (lod != DISTANT && LandmarkFinish.sweep(be, 0) >= 0));
    }

    @Override public void render(T be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.isRemoved() || be.getLevel() == null) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        var at = centre(be);
        var lod = detail(camera.getPosition(), at);
        if (lod == HIDDEN) return;
        var origin = be.getBlockPos();
        float t = be.getLevel().getGameTime() % 7200L + partial;
        boolean active = lit(be);
        boolean showLift = lift && formed(be);
        pose.pushPose();
        try {
            pose.translate(at.getX()-origin.getX()+.5, lift ? 0 : RING_Y+.5, at.getZ()-origin.getZ()+.5);
            float sweep = lod == DISTANT ? -1 : LandmarkFinish.sweep(be, partial);
            if (sweep >= 0) commissioning(pose.last().pose(), buffers.getBuffer(PLASMA), lod, sweep);
            if (!active && !showLift) return;
            if (!lift) singularity(pose, buffers, camera, at, lod, t);
            // Local +Z points into the building. Leave camera-aligned lensing in world space.
            pose.mulPose(Axis.YP.rotationDegrees(180 - be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot()));
            if (showLift) elevator(pose, buffers, lod, active ? t : 0f, active);
            if (active && lod != DISTANT && be.syncedModules() != 0) {
                bridges(be, pose.last().pose(), buffers.getBuffer(LIGHT), lod, t);
            }
        } finally { pose.popPose(); }
    }


    /** A single moving light curtain, independent of power and of the continuous core effects. */
    private void commissioning(Matrix4f m, VertexConsumer v, CoreDetail lod, float p) {
        var c = circle(lod);
        float y = -1 + p * (lift ? 41 : 23);
        float r = lift ? 10.9f - 5.7f * Mth.clamp(Math.min(y-11, 33-y)/6, 0, 1)
                       : 13.2f - 5.6f * Mth.clamp((y-14)/6, 0, 1);
        if (!lift) y -= RING_Y + .5f;
        float strength = Mth.clamp(Math.min(p,1-p)*7,0,1);
        strip(v,m,c,r,r,y-2.3f,y,TEAL,0,TEAL,(int)(88*strength));
        strip(v,m,c,r,r,y,y+.095f,ICE,(int)(210*strength),SNOW,(int)(240*strength));
        strip(v,m,c,r*.42f,r,y,y,TEAL,0,ICE,(int)(77*strength));
        for (int i = 0; i < c.count; i += c.count/8)
            segment(v,m,c,i,r-.19f,r+.19f,y,y,0xff9b32,(int)(238*strength),WHITE,(int)(158*strength));
    }

    private static void elevator(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float t, boolean active) {
        var m = pose.last().pose();

        // Zone 1 (y = 0 .. 37): Ground terminal shaft shuttles & y=35.5 Stage-1 docking ring
        if (lod != DISTANT) {
            float phase = t * (Mth.TWO_PI / 100f), height = 16f * Mth.cos(phase);
            var body = buffers.getBuffer(SOLID);
            elevatorCabinsSolid(m, body, lod, height);
            dockingSolid(pose, body, lod, t);
            if (active) {
                var glow = buffers.getBuffer(LIGHT);
                elevatorCabinsGlow(pose, glow, lod, phase, height, t);
                dockingGlow(pose, glow, lod, t);
            }
        }

        // Zones 1-6 (y = 35 .. 360): Textured, world-lightmapped heavy White-Orange Aerospace superstructure
        // sharing the exact block-atlas textures & sky-light shading of the physical ground terminal!
        ElevatorArchitecture.renderSuperstructure(pose, buffers, lod, t, active);

        // Dual counter-moving industrial orbital climber carriages riding the opposing 360-block tether rails (y = 6 .. 336)
        orbitalClimbersSolid(pose, buffers.getBuffer(SOLID), lod, t);

        if (active) {
            var glow = buffers.getBuffer(LIGHT);
            orbitalClimbersGlow(pose, glow, lod, t);
            cable(glow, m, lod, t);
        }
    }

    /** Motion sample for one of the two counter-moving orbital climber carriages. */
    record ClimberPose(float y, float velocity, float radius, float tiltDeg, float docking) {}

    /** Continuous tapered exterior guide rail radius along y = 4 .. 339 (clears dock, Transfer Station, Citadel & buoys). */
    static float orbitalRailRadius(float y) {
        if (y <= 168.0f) return 11.85f;
        if (y < 212.0f) {
            float f = (y - 168.0f) / 44.0f;
            return 11.85f - 1.50f * (0.5f - 0.5f * Mth.cos(Mth.PI * f));
        }
        float f = Mth.clamp((y - 212.0f) / 126.0f, 0f, 1f);
        return 10.35f - 1.70f * f;
    }

    /**
     * Smooth sinusoidal docking trajectory for opposing orbital climber carriage (index 0 or 1, 180 deg out of phase)
     * spanning y = 6 .. 336 with smooth zero-velocity docking deceleration at ground base, HALO_Y, GATE_Y and upper ring.
     */
    static ClimberPose orbitalClimberPose(float t, int index) {
        float u = Mth.positiveModulo(t / CLIMBER_CYCLE + (index & 1) * 0.5f, 1.0f);
        boolean ascending = u < 0.5f;
        float s = ascending ? u * 2.0f : (1.0f - u) * 2.0f;
        float dir = ascending ? 1.0f : -1.0f;
        float halfPeriod = CLIMBER_CYCLE * 0.5f;
        float y, vel;
        if (s < 0.05f) {
            y = CLIMBER_MIN_Y;
            vel = 0f;
        } else if (s < 0.27f) {
            float span = 0.22f, f = (s - 0.05f) / span;
            float dy = HALO_Y - CLIMBER_MIN_Y;
            y = CLIMBER_MIN_Y + dy * (0.5f - 0.5f * Mth.cos(Mth.PI * f));
            vel = dir * (dy * 0.5f * Mth.PI * Mth.sin(Mth.PI * f)) / (span * halfPeriod);
        } else if (s < 0.33f) {
            y = HALO_Y;
            vel = 0f;
        } else if (s < 0.53f) {
            float span = 0.20f, f = (s - 0.33f) / span;
            float dy = GATE_Y - HALO_Y;
            y = HALO_Y + dy * (0.5f - 0.5f * Mth.cos(Mth.PI * f));
            vel = dir * (dy * 0.5f * Mth.PI * Mth.sin(Mth.PI * f)) / (span * halfPeriod);
        } else if (s < 0.59f) {
            y = GATE_Y;
            vel = 0f;
        } else if (s < 0.94f) {
            float span = 0.35f, f = (s - 0.59f) / span;
            float dy = CLIMBER_MAX_Y - GATE_Y;
            y = GATE_Y + dy * (0.5f - 0.5f * Mth.cos(Mth.PI * f));
            vel = dir * (dy * 0.5f * Mth.PI * Mth.sin(Mth.PI * f)) / (span * halfPeriod);
        } else {
            y = CLIMBER_MAX_Y;
            vel = 0f;
        }
        float r = orbitalRailRadius(y);
        float dr = orbitalRailRadius(y + 1.0f) - orbitalRailRadius(y - 1.0f);
        float tiltDeg = (float) Math.toDegrees(Math.atan2(-dr, 2.0));
        float docking = 1.0f - Mth.clamp(Math.abs(vel) / 0.22f, 0f, 1.0f);
        return new ClimberPose(y, vel, r, tiltDeg, docking);
    }

    /** Opposing continuous guide rails (y = 4 .. 338.5), structural tether anchors, upper crown ring & twin White-Orange carriages. */
    private static void orbitalClimbersSolid(PoseStack pose, VertexConsumer body, CoreDetail lod, float t) {
        // 1) Twin opposing guide rails along azimuth 45 deg and 225 deg + upper orbital terminus ring
        if (lod != DISTANT) {
            float[] knots = {4f, 36f, 84f, 156f, 168f, 179f, 190f, 201f, 212f, 268f, 324f, 338.5f};
            for (int side = 0; side < 2; side++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(45f + side * 180f));
                    var rm = pose.last().pose();
                    for (int i = 0; i < knots.length - 1; i++) {
                        float y0 = knots[i], y1 = knots[i + 1];
                        float r0 = orbitalRailRadius(y0), r1 = orbitalRailRadius(y1);
                        for (int s = -1; s <= 1; s += 2) {
                            float z = s * 0.34f;
                            shadedStrut(body, rm, r0 - 0.14f, y0, z, r1 - 0.14f, y1, z, 0.115f, TITANIUM_DARK, 1f);
                        }
                        if (lod == NEAR) {
                            shadedStrut(body, rm, r0 - 0.26f, y0, 0f, r1 - 0.26f, y1, 0f, 0.065f, SLATE, 1f);
                        }
                    }
                    // Safety-orange guide clamp brackets & structural anchor tie-backs at station datums
                    float[] anchors = {6f, 35.5f, 84f, 156f, 212f, 268f, 324f, 338.5f};
                    float[] innerR  = {9.1f, 10.9f, 13.7f, 19.6f, 5.8f, 4.9f, 4.0f, 2.2f};
                    for (int k = 0; k < anchors.length; k++) {
                        float ay = anchors[k], ar = orbitalRailRadius(ay);
                        shadedBox(body, rm, ar - 0.16f, ay, 0f, 0.20f, 0.26f, 0.52f, TITANIUM);
                        shadedBox(body, rm, ar - 0.26f, ay, 0f, 0.14f, 0.14f, 0.58f, ORANGE);
                        // Anchor bridge tying the rail structurally to the megastructure / station ring
                        shadedStrut(body, rm, innerR[k], ay, 0f, ar - 0.22f, ay, 0f, 0.16f, TITANIUM_DARK, 1f);
                        if (lod == NEAR && k > 0 && k < anchors.length - 1) {
                            shadedStrut(body, rm, innerR[k], ay - 2.4f, 0f, ar - 0.22f, ay - 0.15f, 0f, 0.095f, SLATE, 1f);
                        }
                    }
                } finally { pose.popPose(); }
            }
            // Sleek upper orbital terminus ring crowning the dual rails at y = 338.5
            var topM = pose.last().pose();
            float topR = orbitalRailRadius(338.5f);
            shadedTorus(body, topM, lod == NEAR ? C24 : C12, topR, 338.5f, 0.34f, 0.24f, TITANIUM_DARK, 1f);
            shadedTorus(body, topM, lod == NEAR ? C24 : C12, topR + 0.18f, 338.8f, 0.20f, 0.16f, CERAMIC, 1f);
        }

        // 2) Dual counter-moving White-Orange Aerospace orbital climber carriages
        for (int index = 0; index < 2; index++) {
            var p = orbitalClimberPose(t, index);
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(45f + index * 180f));
                pose.translate(p.radius() + 0.16f, p.y(), 0.0);
                if (Math.abs(p.tiltDeg()) > 0.05f) pose.mulPose(Axis.ZP.rotationDegrees(p.tiltDeg()));
                pose.scale(1.38f, 1.38f, 1.38f);
                var cm = pose.last().pose();

                if (lod == DISTANT) {
                    // Lightweight high-contrast White-Orange silhouette visible cleanly across 300+ blocks
                    shadedBox(body, cm, 0.18f, 0f, 0f, 0.48f, 1.85f, 1.12f, CERAMIC);
                    shadedBox(body, cm, -0.14f, 0f, 0f, 0.26f, 2.05f, 0.62f, TITANIUM_DARK);
                    shadedBox(body, cm, 0.22f, 1.48f, 0f, 0.56f, 0.20f, 1.24f, ORANGE);
                    shadedBox(body, cm, 0.22f, -1.48f, 0f, 0.56f, 0.20f, 1.24f, ORANGE);
                    continue;
                }

                // Dark titanium rail-clamp bogies physically gripping the twin vertical guide rails
                for (int s = -1; s <= 1; s += 2) {
                    shadedBox(body, cm, -0.14f, 0f, s * 0.44f, 0.14f, 2.10f, 0.12f, TITANIUM);
                }
                for (int end = -1; end <= 1; end += 2) {
                    float by = end * 1.78f;
                    shadedBevelBox(body, cm, -0.14f, by, 0f, 0.34f, 0.38f, 0.68f, 0.06f, TITANIUM_DARK, 1f);
                    shadedBox(body, cm, -0.34f, by, 0f, 0.14f, 0.24f, 0.74f, SLATE);
                    shadedBox(body, cm, -0.02f, by, 0f, 0.18f, 0.16f, 0.78f, ORANGE_DEEP);
                }

                // Warm ceramic armored pressurized cabin shell + recessed panoramic dark-graphite observation band
                shadedBevelBox(body, cm, 0.18f, 0f, 0f, 0.44f, 1.46f, 1.12f, 0.09f, CERAMIC, 1f);
                shadedBox(body, cm, 0.22f, 0.08f, 0f, 0.455f, 0.42f, 1.145f, GRAPHITE);
                shadedBox(body, cm, 0.24f, 0.54f, 0f, 0.475f, 0.075f, 1.18f, TITANIUM);
                shadedBox(body, cm, 0.24f, -0.38f, 0f, 0.475f, 0.075f, 1.18f, TITANIUM);

                // Aerodynamic multi-step ceramic nose & tail cones + safety-orange wrap-around docking bumpers
                for (int end = -1; end <= 1; end += 2) {
                    float shY = 1.72f * end;
                    float capY = 2.24f * end;
                    if (end > 0) {
                        shadedFrustumY(body, cm, 0.18f, shY, 0f, 0.46f, 1.14f, 0.36f, 0.88f, 0.26f, CERAMIC_BRIGHT, 1f);
                        shadedFrustumY(body, cm, 0.18f, capY, 0f, 0.35f, 0.86f, 0.22f, 0.54f, 0.26f, CERAMIC, 1f);
                    } else {
                        shadedFrustumY(body, cm, 0.18f, shY, 0f, 0.36f, 0.88f, 0.46f, 1.14f, 0.26f, CERAMIC_SHADE, 1f);
                        shadedFrustumY(body, cm, 0.18f, capY, 0f, 0.22f, 0.54f, 0.35f, 0.86f, 0.26f, TITANIUM, 1f);
                    }
                    // High-visibility aerospace safety-orange docking bumpers & outward bumper guards
                    shadedBevelBox(body, cm, 0.20f, 1.44f * end, 0f, 0.52f, 0.14f, 1.24f, 0.04f, ORANGE, 1f);
                    shadedBox(body, cm, 0.68f, 1.44f * end, 0f, 0.07f, 0.17f, 0.96f, ORANGE_DEEP);
                }

                if (lod == NEAR) {
                    // Window mullions, lateral stabilizer radiator fins & twin lower/upper thruster bell nozzles
                    for (int s = -1; s <= 1; s += 2) {
                        shadedBox(body, cm, 0.69f, 0.08f, s * 0.54f, 0.032f, 0.46f, 0.055f, TITANIUM);
                        // Lateral aerodynamic ceramic-titanium stabilizer winglets
                        shadedBevelBox(body, cm, 0.14f, -0.04f, s * 1.30f, 0.24f, 0.92f, 0.14f, 0.04f, CERAMIC_SHADE, 1f);
                        shadedBox(body, cm, 0.16f, -0.04f, s * 1.45f, 0.18f, 0.78f, 0.04f, ORANGE);
                        // Twin lower main thruster bell nozzles & twin upper retro-braking nozzles
                        float nz = s * 0.44f;
                        shadedCylinder(body, cm, C12, 0.18f, -2.52f, nz, 0.24f, 0.16f, -0.26f, 0.06f, TITANIUM_DARK, 1f, false, true);
                        shadedCylinder(body, cm, C12, 0.18f, -2.48f, nz, 0.20f, 0.20f, 0.01f, 0.07f, ORANGE_DEEP, 1f, false, false);
                        shadedCylinder(body, cm, C12, 0.18f,  2.52f, nz, 0.15f, 0.21f, -0.05f, 0.22f, TITANIUM_DARK, 1f, true, false);
                    }
                    shadedBox(body, cm, 0.69f, 0.08f, 0f, 0.032f, 0.46f, 0.050f, SLATE);
                }
            } finally { pose.popPose(); }
        }
    }

    /** Glowing electromagnetic propulsion rails, carriage windows, docking beacons & dynamic upward/downward thruster flares. */
    private static void orbitalClimbersGlow(PoseStack pose, VertexConsumer glow, CoreDetail lod, float t) {
        float pulse = 0.84f + 0.16f * Mth.sin(t * 0.20f);
        float strobe = 0.55f + 0.45f * Mth.sin(t * 0.34f);

        // 1) Continuous plasma-cyan electromagnetic propulsion strips along both opposing rails
        float[] knots = {5f, 84f, 156f, 168f, 190f, 212f, 275f, 338f};
        for (int side = 0; side < 2; side++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(45f + side * 180f));
                var rm = pose.last().pose();
                for (int i = 0; i < knots.length - 1; i++) {
                    float y0 = knots[i], y1 = knots[i + 1];
                    float r0 = orbitalRailRadius(y0) - 0.02f, r1 = orbitalRailRadius(y1) - 0.02f;
                    int a0 = (int) (132 * fade(y0)), a1 = (int) (132 * fade(y1));
                    ribbon(glow, rm, r0, y0, 0f, r1, y1, 0f, 0f, 0f, 0.085f, CYAN, a0, a1);
                    if (lod == NEAR) {
                        ribbon(glow, rm, r0, y0, 0f, r1, y1, 0f, 0f, 0f, 0.035f, SNOW, (int) (175 * fade(y0)), (int) (175 * fade(y1)));
                    }
                }
            } finally { pose.popPose(); }
        }

        // 2) Per-carriage propulsion coils, panoramic observation glass, status beacons & thruster flares
        for (int index = 0; index < 2; index++) {
            var p = orbitalClimberPose(t, index);
            float topFade = fade(p.y());
            if (topFade <= 0.03f) continue;
            float speedNorm = Mth.clamp(Math.abs(p.velocity()) / 1.35f, 0f, 1f);
            int accent = index == 0 ? CYAN : GOLD;

            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(45f + index * 180f));
                pose.translate(p.radius() + 0.16f, p.y(), 0.0);
                if (Math.abs(p.tiltDeg()) > 0.05f) pose.mulPose(Axis.ZP.rotationDegrees(p.tiltDeg()));
                pose.scale(1.38f, 1.38f, 1.38f);
                var cm = pose.last().pose();

                // Glowing plasma-cyan linear-induction propulsion coils gripping the rail
                int coilAlpha = (int) ((145 + 95 * speedNorm) * topFade);
                flatBox(glow, cm, -0.34f, 0f, 0f, 0.045f, 2.05f, 0.22f, CYAN, coilAlpha);
                flatBox(glow, cm, -0.36f, 0f, 0f, 0.025f, 1.92f, 0.085f, SNOW, (int) (coilAlpha * 0.95f));

                // Luminous cyan panoramic observation deck windows (outer & flank)
                flatBox(glow, cm, 0.682f, 0.08f, 0f, 0.022f, 0.36f, 1.06f, CYAN, (int) (198 * pulse * topFade));
                flatBox(glow, cm, 0.690f, 0.24f, 0f, 0.016f, 0.075f, 1.02f, ICE_WHITE, (int) (182 * pulse * topFade));
                if (lod != DISTANT) {
                    for (int s = -1; s <= 1; s += 2) {
                        flatBox(glow, cm, 0.22f, 0.08f, s * 1.155f, 0.36f, 0.36f, 0.020f, CYAN, (int) (176 * pulse * topFade));
                    }
                }

                // Docking bumper status beacons & docking lock illumination near ground/HALO_Y/GATE_Y/orbit
                int beaconAlpha = (int) ((140 + 110 * Math.max(strobe, p.docking())) * topFade);
                int beaconCol = p.docking() > 0.35f ? SNOW : (index == 0 ? ORANGE_BRIGHT : ICE);
                for (int end = -1; end <= 1; end += 2) {
                    flatBox(glow, cm, 0.76f, 1.44f * end, 0f, 0.032f, 0.068f, 0.74f, beaconCol, beaconAlpha);
                    for (int s = -1; s <= 1; s += 2) {
                        flatBox(glow, cm, 0.42f, 1.44f * end, s * 1.28f, 0.065f, 0.065f, 0.045f,
                            end > 0 ? ICE : ORANGE_BRIGHT, (int) (220 * strobe * topFade));
                    }
                }

                // Dynamic downward main thruster flares (ascent) & upward retro-braking thruster flares (descent)
                var plumeCircle = lod == NEAR ? C12 : C8;
                if (p.velocity() > 0.015f) {
                    float len = (2.1f + 6.8f * speedNorm) * topFade;
                    for (int s = -1; s <= 1; s += 2) {
                        pose.pushPose();
                        try {
                            pose.translate(0.18f, -2.76f, s * 0.44f);
                            var pm = pose.last().pose();
                            strip(glow, pm, plumeCircle, 0.24f, 0.06f, 0f, -len, BLUE, (int) (94 * topFade), BLUE, 0);
                            strip(glow, pm, plumeCircle, 0.17f, 0.04f, 0f, -0.78f * len, accent, (int) (188 * topFade), BLUE, 0);
                            strip(glow, pm, plumeCircle, 0.095f, 0.022f, 0f, -0.48f * len, SNOW, (int) (242 * topFade), ICE, 0);
                        } finally { pose.popPose(); }
                    }
                } else if (p.velocity() < -0.015f) {
                    // Upward retro-braking plasma flares + subtle downward hover-stabilizer glow
                    float retroLen = (1.7f + 5.2f * speedNorm) * topFade;
                    for (int s = -1; s <= 1; s += 2) {
                        pose.pushPose();
                        try {
                            pose.translate(0.18f, 2.74f, s * 0.44f);
                            var pm = pose.last().pose();
                            strip(glow, pm, plumeCircle, 0.20f, 0.05f, 0f, retroLen, ORANGE_BRIGHT, (int) (98 * topFade), ORANGE_DEEP, 0);
                            strip(glow, pm, plumeCircle, 0.135f, 0.032f, 0f, 0.72f * retroLen, GOLD, (int) (192 * topFade), ORANGE_BRIGHT, 0);
                            strip(glow, pm, plumeCircle, 0.075f, 0.018f, 0f, 0.42f * retroLen, SOLAR_WHITE, (int) (238 * topFade), GOLD, 0);
                        } finally { pose.popPose(); }
                        pose.pushPose();
                        try {
                            pose.translate(0.18f, -2.76f, s * 0.44f);
                            var dm = pose.last().pose();
                            strip(glow, dm, plumeCircle, 0.14f, 0.035f, 0f, -1.25f * topFade, CYAN, (int) (125 * topFade), BLUE, 0);
                        } finally { pose.popPose(); }
                    }
                } else {
                    // Docked standby thruster glow + glowing magnetic docking lock beam
                    for (int s = -1; s <= 1; s += 2) {
                        flatBox(glow, cm, 0.18f, -2.72f, s * 0.44f, 0.12f, 0.08f, 0.12f, ICE, (int) (155 * pulse * topFade));
                    }
                    if (lod != DISTANT) {
                        ribbon(glow, cm, -0.35f, 0f, 0f, -1.45f, 0f, 0f, 0f, 0.14f, 0f, CYAN, (int) (165 * pulse * topFade), 0);
                        ribbon(glow, cm, -0.35f, 0f, 0f, -1.45f, 0f, 0f, 0f, 0f, 0.14f, SNOW, (int) (135 * pulse * topFade), 0);
                    }
                }
            } finally { pose.popPose(); }
        }
    }

    /** Twin sculpted White-Orange Aerospace orbital cabins staying strictly inside the 3x3 shaft opening. */
    private static void elevatorCabinsSolid(Matrix4f m, VertexConsumer body, CoreDetail lod, float height) {
        for (int side = -1; side <= 1; side += 2) {
            float x = 0.84f * side, y = 17f + side * height;
            // Central dark-titanium pressurized chassis core
            shadedBox(body, m, x, y, 0f, 0.44f, 0.64f, 0.84f, TITANIUM_DARK);
            // Recessed panoramic window bay backing (front/back + outer flank)
            shadedBox(body, m, x, y + 0.04f, 0f, 0.455f, 0.28f, 0.865f, GRAPHITE);
            // Sculpted dark-titanium upper/lower window sill ledges & corner mullions
            shadedBox(body, m, x, y + 0.35f, 0f, 0.485f, 0.055f, 0.90f, TITANIUM);
            shadedBox(body, m, x, y - 0.27f, 0f, 0.485f, 0.055f, 0.90f, TITANIUM);
            for (int end = -1; end <= 1; end += 2) {
                // Aerodynamic multi-step ceramic nose & tail cones
                float shY = y + 0.78f * end;
                float coneY = y + 1.17f * end;
                float tipY = y + 1.44f * end;
                if (end > 0) {
                    shadedFrustumY(body, m, x, shY, 0f, 0.50f, 0.95f, 0.43f, 0.82f, 0.20f, CERAMIC, 1f);
                    shadedFrustumY(body, m, x, coneY, 0f, 0.42f, 0.80f, 0.22f, 0.42f, 0.20f, CERAMIC_BRIGHT, 1f);
                    shadedFrustumY(body, m, x, tipY, 0f, 0.21f, 0.40f, 0.13f, 0.24f, 0.075f, TITANIUM, 1f);
                } else {
                    shadedFrustumY(body, m, x, shY, 0f, 0.43f, 0.82f, 0.50f, 0.95f, 0.20f, CERAMIC, 1f);
                    shadedFrustumY(body, m, x, coneY, 0f, 0.24f, 0.48f, 0.42f, 0.80f, 0.20f, CERAMIC_SHADE, 1f);
                    shadedFrustumY(body, m, x, tipY, 0f, 0.18f, 0.38f, 0.23f, 0.46f, 0.07f, TITANIUM, 1f);
                }
                // Industrial safety-orange docking bumper rails wrapping upper & lower shoulders
                shadedBox(body, m, x, y + 0.61f * end, 0f, 0.53f, 0.064f, 0.99f, ORANGE);
                shadedBox(body, m, x, y + 0.61f * end, 1.00f * end, 0.46f, 0.078f, 0.036f, ORANGE_DEEP);
                // Recessed vertical titanium window mullions on front & back faces
                shadedBox(body, m, x + 0.36f * end, y + 0.04f, 0.885f, 0.045f, 0.31f, 0.032f, SLATE);
                shadedBox(body, m, x + 0.36f * end, y + 0.04f, -0.885f, 0.045f, 0.31f, 0.032f, SLATE);
            }
            if (lod != NEAR) continue;
            // Center vertical mullions on panoramic windows & ceramic side rib armor
            shadedBox(body, m, x, y + 0.04f, 0.89f, 0.035f, 0.31f, 0.030f, TITANIUM);
            shadedBox(body, m, x, y + 0.04f, -0.89f, 0.035f, 0.31f, 0.030f, TITANIUM);
            shadedBox(body, m, x + 0.475f * side, y + 0.04f, 0.58f, 0.032f, 0.31f, 0.048f, SLATE);
            shadedBox(body, m, x + 0.475f * side, y + 0.04f, -0.58f, 0.032f, 0.31f, 0.048f, SLATE);
            // Articulated lateral magnetic rail-clamp bogies gripping both vertical tracks
            for (int flank = -1; flank <= 1; flank += 2) {
                float bx = x + flank * (flank == side ? 0.50f : 0.47f);
                shadedBox(body, m, bx, y, 0f, 0.042f, 0.68f, 0.14f, TITANIUM);
                for (int end = -1; end <= 1; end += 2) {
                    float by = y + 0.46f * end;
                    shadedBox(body, m, bx, by, 0f, 0.068f, 0.16f, 0.34f, TITANIUM_DARK);
                    shadedBox(body, m, bx - flank * 0.02f, by, 0f, 0.045f, 0.12f, 0.24f, CERAMIC);
                    shadedBox(body, m, bx + flank * 0.042f, by, 0f, 0.032f, 0.085f, 0.28f, ORANGE);
                }
            }
            // Multi-layered twin thruster nozzle cowlings under lower tail cone
            for (int nz = -1; nz <= 1; nz += 2) {
                float tz = nz * 0.25f;
                shadedCylinder(body, m, C12, x, y - 1.46f, tz, 0.175f, 0.12f, -0.15f, 0.04f, TITANIUM_DARK, 1f, false, true);
                shadedCylinder(body, m, C12, x, y - 1.44f, tz, 0.145f, 0.145f, 0.01f, 0.055f, ORANGE_DEEP, 1f, false, false);
                shadedCylinder(body, m, C12, x, y - 1.46f, tz, 0.115f, 0.085f, -0.145f, 0.02f, GRAPHITE, 1f, false, true);
            }
        }
    }

    private static void elevatorCabinsGlow(PoseStack pose, VertexConsumer light, CoreDetail lod,
                                           float phase, float height, float t) {
        var m = pose.last().pose();
        float vel = Math.abs(Mth.sin(phase));
        float pulse = 0.85f + 0.15f * Mth.sin(t * 0.18f);
        for (int side = -1; side <= 1; side += 2) {
            float x = 0.84f * side, y = 17f + side * height;
            int accent = side < 0 ? TEAL : GOLD;
            // Vertical magnetic guide beam along each shaft track
            flatBox(light, m, x, 17f, 0f, 0.032f, 17f, 0.032f, ICE, 105);
            // Glowing cyan panoramic observation glass (front, back, outer flank)
            for (int end = -1; end <= 1; end += 2) {
                flatBox(light, m, x, y + 0.04f, 0.875f * end, 0.42f, 0.24f, 0.018f, TEAL, (int) (198 * pulse));
                flatBox(light, m, x, y + 0.14f, 0.882f * end, 0.39f, 0.055f, 0.014f, ICE_WHITE, (int) (168 * pulse));
                // Navigation trim beacons on upper & lower orange docking bumpers
                flatBox(light, m, x, y + 0.61f * end, 1.02f * end, 0.32f, 0.032f, 0.018f, accent, 215);
            }
            flatBox(light, m, x + 0.468f * side, y + 0.04f, 0f, 0.018f, 0.24f, 0.72f, TEAL, (int) (185 * pulse));
            flatBox(light, m, x + 0.474f * side, y + 0.14f, 0f, 0.012f, 0.05f, 0.68f, SNOW, (int) (145 * pulse));
            if (lod != NEAR) continue;
            // Multi-layered dynamic twin thruster exhaust plumes
            float tail = 0.38f + 2.75f * vel;
            for (int nz = -1; nz <= 1; nz += 2) {
                pose.pushPose();
                try {
                    pose.translate(x, y - 1.56f, nz * 0.25f);
                    var motor = pose.last().pose();
                    strip(light, motor, C12, 0.145f, 0.045f, 0f, -tail, BLUE, 74, BLUE, 0);
                    strip(light, motor, C12, 0.115f, 0.032f, 0f, -0.78f * tail, accent, 156, BLUE, 0);
                    strip(light, motor, C12, 0.068f, 0.018f, 0f, -0.48f * tail, SNOW, 232, accent, 0);
                } finally { pose.popPose(); }
            }
            // Subtle upper attitude braking micro-jets near top turnaround
            float apex = side * Mth.cos(phase);
            if (apex > 0.76f) {
                float brake = (apex - 0.76f) / 0.24f;
                pose.pushPose();
                try {
                    pose.translate(x, y + 1.52f, 0f);
                    var topJet = pose.last().pose();
                    strip(light, topJet, C8, 0.11f, 0.03f, 0f, 0.85f * brake, ICE, (int) (165 * brake), BLUE, 0);
                    strip(light, topJet, C8, 0.055f, 0.015f, 0f, 0.45f * brake, SNOW, (int) (215 * brake), ICE, 0);
                } finally { pose.popPose(); }
            }
        }
    }

    private static float fade(float y) {
        float f = Mth.clamp((CABLE_TOP-y)/64f, 0, 1);
        return f*f*(3-2*f);
    }

    private static void cable(VertexConsumer v, Matrix4f m, CoreDetail lod, float t) {
        // High-luminance orbital energy conduit + cyan containment sheath piercing straight into deep space
        var c = lod == NEAR ? C24 : C12;
        float last = -.75f;
        for (int i = 0; i <= 10; i++) {
            float y = (i == 0) ? GATE_Y : (CABLE_TOP - 72f + (i - 1) * (72f / 9f));
            if (y <= last) continue;
            float a = fade(last), b = fade(y);
            strip(v, m, c, .34f, .34f, last, y, SNOW, (int)(218 * a), SNOW, (int)(218 * b));
            strip(v, m, c, .82f, .82f, last, y, TEAL, (int)(86 * a), TEAL, (int)(86 * b));
            if (lod == NEAR) strip(v, m, c, 1.35f, 1.35f, last, y, BLUE, (int)(26 * a), BLUE, (int)(26 * b));
            last = y;
        }
        if (lod == DISTANT) return;
        int turns = lod == NEAR ? 384 : 192;
        for (int strand = -1; strand <= 1; strand += 2) {
            float px = 0, py = 0, pz = 0;
            int color = strand < 0 ? ICE : TEAL;
            for (int i = 0; i <= turns; i++) {
                float y = CABLE_TOP * i / turns;
                float theta = strand * (y / 22f - t / 105f) * Mth.TWO_PI + strand * 1.2f;
                float r = y < 35f ? 0.36f : (y < GATE_Y ? 1.65f : 2.15f);
                float x = r * Mth.cos(theta), z = r * Mth.sin(theta);
                if (i > 0) {
                    int a = (int)(192 * fade(py)), b = (int)(192 * fade(y));
                    ribbon(v, m, px, py, pz, x, y, z, .11f, 0, 0, color, a, b);
                    ribbon(v, m, px, py, pz, x, y, z, 0, 0, .11f, color, a, b);
                }
                px = x; py = y; pz = z;
            }
        }
        // Upward pulsing electromagnetic transfer rings racing all 360 blocks into orbit
        for (float y = (t % 48f) * 20f / 48f; y < CABLE_TOP; y += 20f) {
            float r = y < 35f ? 0.65f : (y < GATE_Y ? 2.65f : 3.55f);
            int alpha = (int)(195 * fade(y));
            strip(v, m, c, r - .32f, r, y, y, WHITE, alpha, TEAL, alpha);
            strip(v, m, c, r * .58f, r, y - 1.45f, y, BLUE, 0, TEAL, alpha / 2);
        }
    }

    /** High-altitude y=35.5 orbital docking crown solid White-Orange-Titanium ring truss & 4 cantilevered gantries. */
    private static void dockingSolid(PoseStack pose, VertexConsumer body, CoreDetail lod, float t) {
        var c = circle(lod);
        pose.pushPose();
        try {
            pose.translate(0.0, 35.5, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.25f));
            var m = pose.last().pose();
            // Dark-titanium continuous structural underside ring (r=10.88 clears the r_max=10.51 octagonal deck corners)
            if (lod == NEAR) {
                shadedBevelRing(body, m, c, 10.88f, -0.18f, 0.25f, 0.13f, 0.04f, TITANIUM_DARK, 1f);
                shadedTorus(body, m, C24, 10.61f, -0.02f, 0.065f, 0.09f, TITANIUM, 1f);
            } else {
                shadedTorus(body, m, c, 10.88f, -0.16f, 0.24f, 0.13f, TITANIUM_DARK, 1f);
            }
            // 8 beveled ceramic-white segmented outer armor arches symmetrically framed by 8 orange joints
            int step = c.count / 8;
            int archSpan = Math.max(1, step - 2);
            for (int k = 0; k < 8; k++) {
                int start = k * step + 1;
                shadedRingArc(body, m, c, start, archSpan, 10.92f, 0.08f, 0.29f, 0.15f, 0.05f, CERAMIC, 1f, true);
                if (lod == NEAR && archSpan > 2) {
                    shadedRingArc(body, m, c, start + 1, archSpan - 2, 11.12f, 0.21f, 0.11f, 0.055f, 0.02f, CERAMIC_BRIGHT, 1f, true);
                }
                // Expansion-joint titanium saddle + safety-orange lock collar at exact k * 45 deg
                if (k % 2 == 1) {
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-k * 45f));
                        pose.translate(10.90f, 0.02f, 0f);
                        var jm = pose.last().pose();
                        shadedBox(body, jm, 0f, -0.02f, 0f, 0.34f, 0.24f, 0.22f, TITANIUM);
                        shadedBox(body, jm, 0.04f, 0.12f, 0f, 0.32f, 0.09f, 0.16f, ORANGE);
                    } finally { pose.popPose(); }
                }
            }
            // 4 cantilevered White-Orange orbital docking gantry arms extending into open sky (r=11.05..13.60)
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-arm * 90f));
                    var am = pose.last().pose();
                    // Root mounting collar clamping onto the ring truss
                    shadedBevelBox(body, am, 11.12f, 0.04f, 0f, 0.34f, 0.34f, 0.64f, 0.07f, TITANIUM_DARK, 1f);
                    shadedBox(body, am, 11.16f, 0.32f, 0f, 0.26f, 0.10f, 0.58f, ORANGE);
                    // Twin parallel tapered ceramic-white cantilevered gantry booms (flanking z=+-0.44)
                    for (int s = -1; s <= 1; s += 2) {
                        float z = s * 0.44f;
                        shadedTaperX(body, am, 12.32f, 0.22f, z, 1.04f, 0.15f, 0.15f, 0.095f, 0.11f, CERAMIC, 1f);
                        shadedTaperX(body, am, 12.24f, -0.18f, z, 0.96f, 0.11f, 0.12f, 0.075f, 0.09f, TITANIUM, 1f);
                        // Safety-orange landing guide strip along upper outer edge
                        shadedBox(body, am, 12.34f, 0.365f, z + s * 0.04f, 0.98f, 0.042f, 0.068f, ORANGE);
                        // Terminal mooring clamp jaw at gantry tip
                        shadedBevelBox(body, am, 13.48f, 0.14f, z, 0.16f, 0.26f, 0.14f, 0.04f, CERAMIC_SHADE, 1f);
                        shadedBox(body, am, 13.58f, 0.14f, z, 0.06f, 0.19f, 0.11f, ORANGE_DEEP);
                        if (lod == NEAR) {
                            // Underside diagonal cantilever brace sweeping down under the ring
                            shadedStrut(body, am, 10.82f, -0.92f, z * 0.85f, 12.68f, -0.20f, z, 0.075f, TITANIUM_DARK, 1f);
                            // Zigzag truss cross-struts between upper & lower gantry booms
                            shadedStrut(body, am, 11.45f, 0.18f, z, 12.05f, -0.16f, z, 0.048f, SLATE, 1f);
                            shadedStrut(body, am, 12.05f, -0.16f, z, 12.68f, 0.18f, z, 0.048f, SLATE, 1f);
                            shadedStrut(body, am, 12.68f, 0.18f, z, 13.24f, -0.14f, z, 0.044f, SLATE, 1f);
                        }
                    }
                    // Cross-ties joining the twin gantry booms into a rigid aerospace berth frame
                    shadedBox(body, am, 11.88f, 0.04f, 0f, 0.12f, 0.11f, 0.44f, TITANIUM);
                    shadedBox(body, am, 12.82f, 0.04f, 0f, 0.11f, 0.10f, 0.44f, CERAMIC_SHADE);
                } finally { pose.popPose(); }
            }
            // Counter-rotating inner magnetic tensioning ring (r=6.42 clears the r>6.7 recessed deck constraint)
            pose.mulPose(Axis.YP.rotationDegrees(-t * 0.90f));
            var im = pose.last().pose();
            if (lod == NEAR) {
                shadedBevelRing(body, im, c, 6.42f, 0f, 0.115f, 0.105f, 0.032f, TITANIUM, 1f);
            } else {
                shadedTorus(body, im, c, 6.42f, 0f, 0.11f, 0.10f, TITANIUM, 1f);
            }
            for (int k = 0; k < 8; k++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-k * 45f));
                    pose.translate(6.42f, 0f, 0f);
                    var sm = pose.last().pose();
                    shadedBevelBox(body, sm, 0f, 0.04f, 0f, 0.17f, 0.14f, 0.24f, 0.035f, CERAMIC, 1f);
                    shadedBox(body, sm, 0.02f, 0.12f, 0f, 0.185f, 0.048f, 0.14f, ORANGE);
                } finally { pose.popPose(); }
            }
        } finally { pose.popPose(); }
    }

    /** High-altitude y=35.5 orbital docking crown approach beacons, curtains & counter-rotating flux rails. */
    private static void dockingGlow(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        var c = circle(lod);
        pose.pushPose();
        try {
            pose.translate(0.0, 35.5, 0.0);
            pose.mulPose(Axis.YP.rotationDegrees(t * 0.25f));
            var m = pose.last().pose();
            // Outer orbital cyan containment rim & soft halo skirt
            strip(v, m, c, 11.23f, 11.65f, 0.04f, 0.04f, ICE, 82, BLUE, 0);
            strip(v, m, c, 10.52f, 10.52f, -0.14f, 0.18f, TEAL, 118, ICE, 152);
            // Four sweeping tapered holographic approach curtains below the docking ledge
            for (int k = 0; k < 4; k++) {
                for (int i = 0; i < c.count / 12; i++) {
                    int n = k * c.count / 4 + i;
                    segment(v, m, c, n, 10.66f, 10.22f, -0.26f, -4.6f, ICE, 84, BLUE, 0);
                }
            }
            // Sequential animated cyan/amber approach beacons along all 4 cantilevered gantry arms
            float wavePos = 3.0f - ((t * 0.16f) % 4.0f);
            float strobe = 0.65f + 0.35f * Mth.sin(t * 0.35f);
            for (int arm = 0; arm < 4; arm++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(-arm * 90f));
                    var am = pose.last().pose();
                    for (int idx = 0; idx < 4; idx++) {
                        float bx = 11.55f + idx * 0.58f;
                        float dist = Math.abs(idx - wavePos);
                        float wrapDist = Math.min(dist, 4.0f - dist);
                        float hit = Mth.clamp(1.0f - wrapDist * 0.85f, 0f, 1f);
                        int beaconRgb = hit > 0.35f ? (idx == 3 ? SNOW : TEAL) : AMBER;
                        int alpha = (int) (96 + 152 * hit);
                        for (int s = -1; s <= 1; s += 2) {
                            float bz = s * 0.48f;
                            flatBox(v, am, bx, 0.44f, bz, 0.12f, 0.048f, 0.052f, beaconRgb, alpha);
                            if (hit > 0.45f) {
                                flatBox(v, am, bx, 0.48f, bz, 0.08f, 0.075f, 0.04f, SNOW, (int) (210 * hit));
                            }
                        }
                    }
                    // Tip mooring docking beacon & inward alignment laser guide
                    for (int s = -1; s <= 1; s += 2) {
                        flatBox(v, am, 13.66f, 0.14f, s * 0.44f, 0.055f, 0.14f, 0.065f,
                            arm % 2 == 0 ? ICE : ORANGE_BRIGHT, (int) (210 * strobe));
                    }
                    ribbon(v, am, 13.45f, 0.04f, 0f, 11.20f, 0.04f, 0f, 0f, 0f, 0.06f, TEAL, 128, 42);
                } finally { pose.popPose(); }
            }
            // Counter-rotating inner magnetic tensioning ring glow rails & harmonic ticks
            pose.mulPose(Axis.YP.rotationDegrees(-t * 0.90f));
            var im = pose.last().pose();
            strip(v, im, c, 6.22f, 6.22f, -0.08f, 0.08f, GOLD, 175, WHITE, 195);
            strip(v, im, c, 6.61f, 6.61f, -0.06f, 0.06f, TEAL, 138, ICE, 165);
            for (int i = 0; i < c.count; i += 2) {
                segment(v, im, c, i, 5.98f, 6.24f, 0f, 0f, WHITE, 48, GOLD, 192);
            }
        } finally { pose.popPose(); }
    }


    private static void singularity(PoseStack pose, MultiBufferSource buffers, Camera camera, BlockPos at,
                                    CoreDetail lod, float t) {
        var body = buffers.getBuffer(SOLID);
        // A uniform depth-writing horizon. Never add a UV seam or a lit pole.
        int bands = lod == DISTANT ? 8 : 16;
        var sphere = lod == DISTANT ? C12 : C24;
        for (int j = 0; j < bands; j++) {
            float a = Mth.PI*(j/(float)bands-.5f), b = a + Mth.PI/bands;
            strip(body,pose.last().pose(),sphere,HORIZON*Mth.cos(a),HORIZON*Mth.cos(b),
                HORIZON*Mth.sin(a),HORIZON*Mth.sin(b),BLACK,255,BLACK,255);
        }
        if (lod != DISTANT) {
            gimbalsSolid(pose, body, lod, t);
            focusSolid(pose, body, lod);
        }
        var plasma = buffers.getBuffer(PLASMA);
        pose.pushPose();
        try {
            pose.mulPose(Axis.XP.rotationDegrees(16));
            disk(pose,plasma,lod,t);
        } finally { pose.popPose(); }
        // The lensed light wraps around the projected horizon, even over a bright foreground band.
        lens(pose,plasma,camera,at,lod,t);
        var glow = buffers.getBuffer(LIGHT);
        pose.pushPose();
        try {
            pose.mulPose(Axis.XP.rotationDegrees(16));
            jets(glow,pose.last().pose(),lod,t);
        } finally { pose.popPose(); }
        if (lod != DISTANT) {
            gimbalsGlow(pose, glow, lod, t);
            focusGlow(pose, glow, lod, t);
            containmentField(pose, glow, lod, t);
        }
    }

    private static void lens(PoseStack pose, VertexConsumer v, Camera camera, BlockPos at, CoreDetail lod, float t) {
        pose.pushPose();
        try {
            // Correct the screen-facing dial to the actual eye ray. The silhouette otherwise
            // slides outside the halo at the edges of the screen or in a close flyby.
            var p = camera.getPosition();
            var eye = new Vector3f((float)(p.x-at.getX()-.5), (float)(p.y-at.getY()-RING_Y-.5),
                (float)(p.z-at.getZ()-.5));
            float range = eye.length();
            if (range <= HORIZON) return;
            camera.rotation().transformInverse(eye).normalize();
            pose.mulPose(camera.rotation());
            pose.mulPose(new Quaternionf().rotationTo(0,0,1,eye.x,eye.y,eye.z));
            pose.translate(0,0, HORIZON*HORIZON / (range + Math.sqrt(range*range - HORIZON*HORIZON)));
            pose.mulPose(Axis.XP.rotationDegrees(90));
            var m = pose.last().pose();
            Circle c = lod == DISTANT ? C24 : circle(lod);
            int pulse = (int)(115+15*Mth.sin(t*Mth.TWO_PI/60));
            strip(v,m,c,1.66f,1.74f,0,0,WHITE,255,WHITE,254);
            strip(v,m,c,1.74f,1.92f,0,0,WHITE,230,0xffd276,pulse);
            strip(v,m,c,1.92f,2.55f,0,0,GOLD,pulse,GOLD,0);
            if (lod == NEAR) {
                strip(v,m,c,2.03f,2.06f,0,0,WHITE,105,GOLD,57);
                strip(v,m,c,2.16f,3.18f,0,0,GOLD,33,GOLD,0);
                for (int i = 0; i < c.count; i++) {
                    int amp = (int)(93 + 72*c.z[i]*c.z[i] + 30*Mth.cos(.07f*t+i*Mth.TWO_PI*3/c.count));
                    segment(v,m,c,i,1.93f,1.96f,0,0,GOLD,amp,WHITE,amp/3);
                    segment(v,m,c,i,2.12f,2.19f,0,0,GOLD,amp/3,GOLD,0);
                }
            }
        } finally { pose.popPose(); }
    }

    // Split the incandescent inner band at the shear boundary. Angular speeds follow
    // r^(-3/2), rounded to whole revolutions over the animation clock.
    private static final float[] EDGES = {2.1f,2.53f,3.0f,4.3f,5.7f,7.4f};
    private static final float[] SPIN = {4.1f,3.15f,2.05f,1.30f,.85f};
    private static final int[] PLASMA_BAND = {WHITE,0xffdc87,GOLD,0x71e0ff,0x7266ff,0x4430cf};
    private static final int[] OPACITY = {245,220,185,136,85,0};
    private static void disk(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        var c = circle(lod);
        if (lod == DISTANT) {
            strip(v,pose.last().pose(),c,2.15f,4.25f,0,0,WHITE,180,GOLD,112);
            strip(v,pose.last().pose(),c,4.25f,7.4f,0,0,ICE,111,VIOLET,0);
            return;
        }
        for (int k = 0; k < SPIN.length; k++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(t*SPIN[k]+k*71));
                var m = pose.last().pose();
                float r = EDGES[k], s = EDGES[k+1];
                strip(v,m,c,r,s,0,0,PLASMA_BAND[k],OPACITY[k],PLASMA_BAND[k+1],OPACITY[k+1]);
                // Raised hot rims and tapered streaks make the disk readable edge-on.
                float thickness = .06f + k*.021f;
                strip(v,m,c,r,r,-thickness,thickness,PLASMA_BAND[k],52,PLASMA_BAND[k],64);
                if (lod == NEAR) {
                    strip(v,m,c,r,s,thickness*.6f,0,PLASMA_BAND[k],34,PLASMA_BAND[k+1],0);
                    strip(v,m,c,r,s,-thickness*.6f,0,PLASMA_BAND[k],34,PLASMA_BAND[k+1],0);
                }
                int trails = lod == NEAR ? 7 : 2;
                for (int i = 0; i < trails; i++) {
                    int start = (k*7+i*17)%c.count;
                    float offset = (i+.55f)/trails;
                    int span = c.count/(i%2 == 0 ? 2 : 3);
                    int color = i%3 == 0 ? (k <= 2 ? WHITE : ICE)
                        : k < 3 ? 0xffc04e : 0x91aaff;
                    // Taper the two ends of a spiral filament. Sharing the last two vertices
                    // prevents the shearing bands from breaking up into dotted lines.
                    float prev = r+(s-r)*offset, py = 0, width = 0;
                    int alpha = 0;
                    for (int j = 1; j <= span; j++) {
                        int n = (start+j-1)%c.count;
                        float u = j/(float)span, taper = 4*u*(1-u);
                        float a = r+(s-r)*(offset-.14f*u);
                        float h = (i%2 == 0 ? 1 : -1)*thickness*taper*(1+.32f*c.z[n]);
                        float w = (.033f+.018f*k)*taper;
                        int glow = (int)(taper*(76+154*u));
                        vertex(v,m,c.x[n]*prev,py,c.z[n]*prev,color,alpha);
                        vertex(v,m,c.x[n]*(prev+width),py+width*.36f,c.z[n]*(prev+width),color,alpha);
                        vertex(v,m,c.x[n+1]*(a+w),h+w*.36f,c.z[n+1]*(a+w),color,glow);
                        vertex(v,m,c.x[n+1]*a,h,c.z[n+1]*a,color,glow);
                        prev = a; py = h; width = w; alpha = glow;
                    }
                }
            } finally { pose.popPose(); }
        }
    }

    private static void jets(VertexConsumer v, Matrix4f m, CoreDetail lod, float t) {
        var c = lod == NEAR ? C24 : C12;
        for (int pole = -1; pole <= 1; pole += 2) {
            float base = 1.69f*pole, tip = 13*pole;
            strip(v,m,c,.15f,.035f,base,tip,SNOW,189,SNOW,0);
            strip(v,m,c,.26f,.48f,base,tip,ICE,106,BLUE,0);
            if (lod == DISTANT) continue;
            strip(v,m,c,.37f,.85f,base,tip,BLUE,68,VIOLET,0);
            strip(v,m,c,.58f,1.18f,base,tip,VIOLET,36,VIOLET,0);
            strip(v,m,c,.79f,.21f,base,3.55f*pole,VIOLET,82,TEAL,0);
            int count = lod == NEAR ? 17 : 7;
            for (int i = 0; i < count; i++) {
                float f = (i/(float)count + t/50f)%1, angle = (f*2.5f - t/120f)*Mth.TWO_PI*pole;
                float radius = .35f+.71f*f;
                flatBox(v,m,radius*Mth.cos(angle),pole*(1.84f+f*11),radius*Mth.sin(angle),
                    .047f,.115f,.047f,i%3 == 0 ? SNOW : ICE,(int)(219*(1-f*f)));
            }
        }
    }

    private static final float[] RADII = {5.8f,6.8f,7.9f};
    private static final float[] TILTS = {38,-54,76};

    private static void gimbalPose(PoseStack pose, int i, float t) {
        pose.mulPose(Axis.YP.rotationDegrees(i * 60f + t * (i == 1 ? -0.2f : 0.15f)));
        pose.mulPose(Axis.XP.rotationDegrees(TILTS[i]));
        pose.mulPose(Axis.YP.rotationDegrees(t * (i == 1 ? -0.75f : 0.55f)));
    }

    /** 3 nested directional-shaded aerospace gimbals with ceramic outer armor arches & 6 hydraulic clamps per ring. */
    private static void gimbalsSolid(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        var c = circle(lod);
        int sector = c.count / 6;
        int archSpan = Math.max(1, sector - 2);
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            try {
                float r = RADII[i];
                int chassis = i == 1 ? 0x2F2B34 : TITANIUM;
                gimbalPose(pose, i, t);
                var m = pose.last().pose();
                // Dark-titanium structural inner chassis + recessed inner stiffening flange
                if (lod == NEAR) {
                    shadedBevelRing(v, m, c, r, 0f, 0.115f, 0.115f, 0.036f, chassis, 1f);
                    shadedTorus(v, m, C24, r - 0.125f, 0f, 0.028f, 0.068f, TITANIUM_DARK, 1f);
                } else {
                    shadedTorus(v, m, c, r, 0f, 0.108f, 0.108f, chassis, 1f);
                }
                // 6 beveled ceramic-white outer armor arches spanning cleanly between clamps
                for (int k = 0; k < 6; k++) {
                    int start = k * sector + 1;
                    shadedRingArc(v, m, c, start, archSpan, r + 0.055f, 0f, 0.095f, 0.132f, 0.035f, CERAMIC, 1f, true);
                    if (lod == NEAR && archSpan > 2) {
                        shadedRingArc(v, m, c, start + 1, archSpan - 2, r + 0.145f, 0f, 0.030f, 0.070f, 0.015f, CERAMIC_SHADE, 1f, true);
                    }
                    // Multi-part sculpted industrial safety-orange hydraulic clamp module tangent to the ring
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-k * 60f));
                        pose.translate(r, 0f, 0f);
                        var cm = pose.last().pose();
                        // Base dark-titanium saddle hugging the ring
                        shadedBox(v, cm, 0f, 0f, 0f, 0.195f, 0.185f, 0.235f, TITANIUM_DARK);
                        // Twin beveled ceramic-white cheek plates flanking the hydraulic saddle
                        for (int s = -1; s <= 1; s += 2) {
                            shadedBevelBox(v, cm, 0.02f, 0f, s * 0.255f, 0.22f, 0.165f, 0.066f, 0.028f, CERAMIC, 1f);
                        }
                        // Central protruding industrial safety-orange hydraulic clamp collar
                        shadedBevelBox(v, cm, 0.025f, 0f, 0f, 0.245f, 0.088f, 0.165f, 0.024f, ORANGE, 1f);
                        if (lod == NEAR) {
                            // Upper & lower hydraulic lock cylinders & paired outer cooling fins
                            for (int s = -1; s <= 1; s += 2) {
                                shadedBox(v, cm, 0.03f, s * 0.168f, 0f, 0.135f, 0.048f, 0.115f, ORANGE_DEEP);
                                shadedBox(v, cm, 0.268f, s * 0.118f, 0f, 0.042f, 0.018f, 0.148f, SLATE);
                                shadedBox(v, cm, 0.262f, s * 0.068f, 0f, 0.034f, 0.015f, 0.136f, TITANIUM);
                            }
                            // Recessed dark inner bezel framing the inward optical slit
                            shadedBox(v, cm, -0.228f, 0f, 0f, 0.016f, 0.105f, 0.128f, GRAPHITE);
                        }
                    } finally { pose.popPose(); }
                }
            } finally { pose.popPose(); }
        }
    }

    private static void gimbalsGlow(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        var c = circle(lod);
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            try {
                float r = RADII[i];
                int rgb = i == 1 ? GOLD : i == 2 ? TEAL : ICE;
                gimbalPose(pose, i, t);
                var m = pose.last().pose();
                // Continuous inner & outer luminous containment rails cleanly proud of titanium & ceramic rims
                strip(v, m, c, r + 0.160f, r + 0.160f, -0.052f, 0.052f, rgb, 178, rgb, 218);
                strip(v, m, c, r - 0.160f, r - 0.160f, -0.048f, 0.048f, rgb, 148, rgb, 188);
                for (int side = -1; side <= 1; side += 2) {
                    float y = side * 0.142f;
                    strip(v, m, c, r - 0.095f, r + 0.095f, y, y, rgb, 96, rgb, 168);
                    for (int k = 0; k < c.count; k += c.count / 6) {
                        segment(v, m, c, k, r - 0.28f, r + 0.28f, y, y, WHITE, 182, rgb, 108);
                    }
                }
                // Glowing cyan/amber optical status slits mounted cleanly on all 6 clamps
                for (int k = 0; k < 6; k++) {
                    float pulse = 0.78f + 0.22f * Mth.sin(t * 0.14f + k * 1.05f + i * 2.1f);
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-k * 60f));
                        pose.translate(r, 0f, 0f);
                        var cm = pose.last().pose();
                        flatBox(v, cm, 0.280f, 0f, 0f, 0.015f, 0.038f, 0.118f, rgb, (int) (232 * pulse));
                        flatBox(v, cm, -0.248f, 0f, 0f, 0.014f, 0.068f, 0.098f, i == 1 ? WHITE : SNOW, (int) (238 * pulse));
                        if (lod == NEAR) {
                            flatBox(v, cm, -0.260f, 0f, 0f, 0.012f, 0.096f, 0.125f, rgb, (int) (136 * pulse));
                        }
                    } finally { pose.popPose(); }
                }
            } finally { pose.popPose(); }
        }
    }

    /** 4 sculpted White-Orange-Titanium axial emitter pylons seated at r=7.3..8.3 on the cardinal OPTICS axes. */
    private static void focusSolid(PoseStack pose, VertexConsumer v, CoreDetail lod) {
        pose.pushPose();
        try {
            for (int axis = 0; axis < 4; axis++) {
                var m = pose.last().pose();
                // Rear dark-titanium mounting collar seated onto the cardinal OPTICS socket (r=8.06..8.36)
                shadedBevelBox(v, m, 8.21f, 0f, 0f, 0.15f, 0.48f, 0.48f, 0.06f, TITANIUM_DARK, 1f);
                // Multi-step tapered ceramic-white housing shrouds (r=7.56..8.08)
                shadedTaperX(v, m, 7.95f, 0f, 0f, 0.13f, 0.37f, 0.37f, 0.44f, 0.44f, CERAMIC, 1f);
                shadedTaperX(v, m, 7.69f, 0f, 0f, 0.13f, 0.28f, 0.28f, 0.36f, 0.36f, CERAMIC_BRIGHT, 1f);
                // Safety-orange accelerator focusing collar (r=7.40..7.58)
                shadedTaperX(v, m, 7.49f, 0f, 0f, 0.09f, 0.26f, 0.26f, 0.31f, 0.31f, ORANGE, 1f);
                shadedBox(v, m, 7.42f, 0f, 0f, 0.032f, 0.275f, 0.275f, ORANGE_DEEP);
                // Recessed dark-titanium emitter muzzle throat framing the plasma lens
                shadedBox(v, m, 7.38f, 0f, 0f, 0.035f, 0.20f, 0.20f, GRAPHITE);
                if (lod == NEAR) {
                    // 4 protruding ceramic-tipped focusing prongs around muzzle (reaching r=7.26)
                    for (int s = -1; s <= 1; s += 2) {
                        shadedTaperX(v, m, 7.35f, s * 0.24f, 0f, 0.10f, 0.038f, 0.072f, 0.058f, 0.095f, CERAMIC_SHADE, 1f);
                        shadedTaperX(v, m, 7.35f, 0f, s * 0.24f, 0.10f, 0.072f, 0.038f, 0.095f, 0.058f, CERAMIC_SHADE, 1f);
                        // Dark-titanium longitudinal heatsink fin banks on +-Y and +-Z flanks
                        for (int f = -1; f <= 1; f++) {
                            float off = f * 0.12f;
                            shadedBox(v, m, 7.90f, s * 0.43f, off, 0.24f, 0.055f, 0.022f, f == 0 ? SLATE : TITANIUM);
                            shadedBox(v, m, 7.90f, off, s * 0.43f, 0.24f, 0.022f, 0.055f, f == 0 ? SLATE : TITANIUM);
                        }
                    }
                }
                pose.mulPose(Axis.YP.rotationDegrees(90f));
            }
        } finally { pose.popPose(); }
    }

    /** Layered core + sheath axial calibration beams, recessed glowing plasma lenses & inward flux packets. */
    private static void focusGlow(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        pose.pushPose();
        try {
            for (int axis = 0; axis < 4; axis++) {
                var m = pose.last().pose();
                int color = axis % 2 == 0 ? TEAL : GOLD;
                int core = axis % 2 == 0 ? SNOW : WHITE;
                float lensPulse = 0.84f + 0.16f * Mth.sin(t * 0.16f + axis * Mth.HALF_PI);
                // Recessed glowing plasma lens inside the pylon muzzle
                flatBox(v, m, 7.34f, 0f, 0f, 0.032f, 0.175f, 0.175f, color, (int) (218 * lensPulse));
                flatBox(v, m, 7.31f, 0f, 0f, 0.024f, 0.105f, 0.105f, core, (int) (245 * lensPulse));
                // Inner incandescent core beam filament
                ribbon(v, m, 7.34f, 0f, 0f, 1.84f, 0f, 0f, 0f, 0.026f, 0f, core, 232, 162);
                ribbon(v, m, 7.34f, 0f, 0f, 1.84f, 0f, 0f, 0f, 0f, 0.026f, core, 232, 162);
                // Mid luminous plasma beam
                ribbon(v, m, 7.34f, 0f, 0f, 1.86f, 0f, 0f, 0f, 0.056f, 0f, color, 182, 112);
                ribbon(v, m, 7.34f, 0f, 0f, 1.86f, 0f, 0f, 0f, 0f, 0.056f, color, 182, 112);
                if (lod == NEAR) {
                    // Outer translucent magnetic energy sheath + muzzle flare
                    ribbon(v, m, 7.34f, 0f, 0f, 1.92f, 0f, 0f, 0f, 0.115f, 0f, color, 72, 22);
                    ribbon(v, m, 7.34f, 0f, 0f, 1.92f, 0f, 0f, 0f, 0f, 0.115f, color, 72, 22);
                    ribbon(v, m, 7.34f, 0f, 0f, 6.55f, 0f, 0f, 0f, 0.19f, 0f, color, 92, 0);
                    ribbon(v, m, 7.34f, 0f, 0f, 6.55f, 0f, 0f, 0f, 0f, 0.19f, color, 92, 0);
                    // Side telemetry status slits cleanly proud of the sloped ceramic pylon housing
                    for (int s = -1; s <= 1; s += 2) {
                        flatBox(v, m, 7.74f, 0f, s * 0.355f, 0.13f, 0.028f, 0.015f, color, 196);
                    }
                    // 5 pulsing inward flux packets driving into the singularity
                    for (int j = 0; j < 5; j++) {
                        float u = (t / 34f + axis * 0.17f + j * 0.2f) % 1f;
                        float px = 7.30f - 5.42f * u;
                        float fade = 1f - u * 0.85f;
                        flatBox(v, m, px, 0f, 0f, 0.19f, 0.052f, 0.052f, core, (int) (225 * fade));
                        flatBox(v, m, px + 0.06f, 0f, 0f, 0.26f, 0.095f, 0.095f, color, (int) (115 * fade));
                    }
                }
                pose.mulPose(Axis.YP.rotationDegrees(90f));
            }
        } finally { pose.popPose(); }
    }

    /** Crisp translucent cyan multi-arc geodesic containment lattice (r=8.8..9.6) framing the singularity cleanly. */
    private static void containmentField(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        var c = circle(lod);
        float pulse = 0.80f + 0.20f * Mth.sin(t * Mth.TWO_PI / 90f);
        int arcs = lod == NEAR ? 3 : 2;
        for (int arc = 0; arc < arcs; arc++) {
            pose.pushPose();
            try {
                float dir = arc == 1 ? -1f : 1f;
                float r = 8.85f + arc * 0.36f;
                float yaw = arc * 60f + t * (arc == 0 ? 0.16f : arc == 1 ? -0.13f : 0.09f);
                float pitch = arc == 0 ? 56f : arc == 1 ? -56f : 14f;
                float roll = arc == 1 ? 12f : arc == 2 ? -10f : 0f;
                pose.mulPose(Axis.YP.rotationDegrees(yaw));
                pose.mulPose(Axis.XP.rotationDegrees(pitch));
                if (roll != 0f) pose.mulPose(Axis.ZP.rotationDegrees(roll));
                var m = pose.last().pose();
                float opacity = (arc == 2 ? 0.72f : 1.0f) * pulse;
                // Twin razor-crisp translucent cyan geodesic wireframe rails
                strip(v, m, c, r - 0.045f, r - 0.012f, 0f, 0f, ICE, (int) (96 * opacity), TEAL, (int) (54 * opacity));
                strip(v, m, c, r + 0.012f, r + 0.045f, 0f, 0f, TEAL, (int) (54 * opacity), ICE, (int) (96 * opacity));
                strip(v, m, c, r, r, -0.028f, 0.028f, TEAL, (int) (72 * opacity), ICE, (int) (72 * opacity));
                // Geodesic lattice cross-bracing ticks
                int tickStep = Math.max(2, c.count / 12);
                for (int k = 0; k < c.count; k += tickStep) {
                    segment(v, m, c, k, r - 0.17f, r + 0.17f, 0f, 0f, SNOW, (int) (132 * opacity), TEAL, (int) (36 * opacity));
                }
                if (lod != NEAR) continue;
                // Delicate harmonic energy ribbon undulating gently along the geodesic ring
                float phase = t * 0.06f * dir + arc * 1.9f;
                float px = 0f, py = 0f, pz = 0f;
                for (int i = 0; i <= c.count; i++) {
                    int idx = i % c.count;
                    float theta = i * Mth.TWO_PI / c.count;
                    float wave = Mth.sin(theta * 4f + phase);
                    float rr = r + 0.08f * Mth.cos(theta * 4f + phase);
                    float x = c.x[idx] * rr, y = 0.18f * wave, z = c.z[idx] * rr;
                    if (i > 0) {
                        int ha = (int) ((44 + 34 * Math.abs(wave)) * opacity);
                        ribbon(v, m, px, py, pz, x, y, z, 0f, 0.032f, 0f, ICE_WHITE, ha, ha);
                    }
                    px = x; py = y; pz = z;
                }
                // 6 animated orbital phase nodes gliding smoothly along each geodesic track
                for (int n = 0; n < 6; n++) {
                    float theta = n * (Mth.TWO_PI / 6f) + t * 0.014f * dir;
                    float nx = Mth.cos(theta) * r, nz = Mth.sin(theta) * r;
                    int nodeRgb = n % 2 == 0 ? SNOW : ICE;
                    flatBox(v, m, nx, 0f, nz, 0.085f, 0.085f, 0.085f, nodeRgb, (int) (188 * opacity));
                    flatBox(v, m, nx, 0f, nz, 0.145f, 0.032f, 0.145f, TEAL, (int) (108 * opacity));
                }
            } finally { pose.popPose(); }
        }
    }


    private void bridges(T unit, Matrix4f m, VertexConsumer v, CoreDetail lod, float t) {
        var sockets = LandmarkModules.sockets(unit.blueprint());
        for (int i = 0; i < sockets.size(); i++) {
            if ((unit.syncedModules() & (1 << i)) == 0) continue;
            var socket = sockets.get(i);
            int x = socket.foot().x(), z = socket.foot().z() - (lift ? ELEVATOR_DEPTH : RING_DEPTH);
            int color = switch (socket.kind()) {
                case POWER, CALIBRATION -> GOLD;
                case MINE -> 0x26ffbf;
                case GAS -> ICE;
                case LOGISTICS -> SNOW;
            };
            // Start just above the beacon cap. The calibration arcs bend around the C ribs.
            float y = socket.foot().y()+7 - (lift ? 0 : RING_Y+.5f);
            int paths = lift ? 1 : 2;
            for (int strand = 0; strand < paths; strand++) {
                float px = x, py = y, pz = z;
                int rgb = strand == 0 ? color : ICE;
                for (int j = 1; j <= 12; j++) {
                    float f = j/12f, u = 1-f, weight = 2*u*f;
                    float angle = Mth.TWO_PI*(f*2 - t/60f) + strand*Mth.PI;
                    float d = Math.abs(x)+Math.abs(z);
                    float distance = u*u*d + weight*d*.65f + f*f*(lift ? 3.46f : 7.35f);
                    float side = lift ? 0 : weight*(6.65f+.53f*Mth.sin(angle));
                    float bx = (x*distance-z*side)/d, bz = (z*distance+x*side)/d;
                    float by = u*u*y + weight*(lift ? 21.2f : 8.7f + .53f*Mth.cos(angle))
                        + f*f*(lift ? 14.5f : 0);
                    float pulse = .5f+.5f*Mth.cos((f*2-t/30f+i*.17f)*Mth.TWO_PI);
                    float width = .054f+.054f*pulse;
                    ribbon(v,m,px,py,pz,bx,by,bz,-z*width/d,0,x*width/d,rgb,170,204);
                    ribbon(v,m,px,py,pz,bx,by,bz,0,width,0,rgb,136,170);
                    if (lod == NEAR) {
                        ribbon(v,m,px,py,pz,bx,by,bz,-z*.23f/d,0,x*.23f/d,rgb,27,25);
                        float bead = (t/60f + strand*.25f + i*.125f)*12 % 6;
                        float k = bead - ((j-1)%6);
                        if (k >= 0 && k < 1) flatBox(v,m,Mth.lerp(k,px,bx),Mth.lerp(k,py,by),
                            Mth.lerp(k,pz,bz),.135f,.135f,.135f,SNOW,214);
                    }
                    px = bx; py = by; pz = bz;
                }
            }
            flatBox(v,m,x,y,z,.29f,.14f,.29f,color,148);
        }
    }
}

/**
 * The dockyard palette is fitted only to validated parts. Long rails continue across
 * blocks, with locks at the joints and instruments at the service levels. Each finish
 * is baked once when resources load. The normal chunk mesh draws all shell detail.
 */
final class LandmarkFinish {
    private LandmarkFinish() {}

    private enum Face {
        PORCELAIN, SIDE, HATCH, COLLAR, LATCH, STRIPE, CROWN, UNDER, BEARING,
        SPAR, CHANNEL, HUB, STRUT, LOUVRE, SKIRT, SILL, TRACK, PIPE, PANEL, DECK,
        BEACON, LAMP, TOWER, MOUNT, GLASS, BAND, IN, OUT, GAS, SUPPLY, SOURCE
    }
    private static final ModelProperty<Skin> FITTED = new ModelProperty<>();
    private enum Skin {
        WALL(Role.CLEAN_CASING, Face.SIDE, Face.PORCELAIN),
        PATCH(Role.CLEAN_CASING, Face.HATCH, Face.PORCELAIN),
        JOINT(Role.CLEAN_CASING, Face.LATCH, Face.CROWN),
        WAIST(Role.CLEAN_CASING, Face.COLLAR, Face.PORCELAIN),
        APRON(Role.CLEAN_CASING, Face.STRIPE, Face.PORCELAIN),
        RIM(Role.CLEAN_CASING, Face.COLLAR, Face.CROWN),
        SHOULDER(Role.CLEAN_CASING, Face.TOWER, Face.PORCELAIN),
        RAIL(Role.DYSON_CASING, Face.CHANNEL, Face.BEARING),
        LINK(Role.DYSON_CASING, Face.HUB, Face.BEARING),
        BOOT(Role.DYSON_CASING, Face.SILL, Face.BEARING),
        PLINTH(Role.DYSON_CASING, Face.SKIRT, Face.DECK),
        HOUSING(Role.DYSON_CASING, Face.LOUVRE, Face.DECK),
        SPINE(Role.BEAM, Face.SPAR, Face.BEARING),
        DRIVE(Role.BEAM, Face.TRACK, Face.BEARING),
        COLUMN(Role.BEAM, Face.STRUT, Face.PANEL),
        FOOT(Role.BEAM, Face.SILL, Face.DECK),
        TIE(Role.BEAM, Face.PIPE, Face.BEARING),
        DECK(Role.DECK, Face.SILL, Face.DECK),
        MOUNT(Role.BRACE, Face.MOUNT, Face.BEARING),
        CLAMP(Role.CLAMP, Face.MOUNT, Face.BEARING),
        INPUT(Role.INLET, Face.IN, Face.IN),
        OUTPUT(Role.OUTLET, Face.OUT, Face.OUT),
        GAS(Role.GAS_OUT, Face.GAS, Face.GAS),
        SUPPLY(Role.POWER_PORT, Face.SUPPLY, Face.SUPPLY),
        SOURCE(Role.GENERATOR, Face.SOURCE, Face.SOURCE),
        BUS(Role.BUS, Face.LOUVRE, Face.DECK),
        BEACON(Role.GUIDE, Face.BEACON, Face.LAMP),
        WINDOW(Role.GLASS, Face.GLASS, Face.GLASS),
        BAND(Role.GLASS, Face.BAND, Face.GLASS);

        final Role role;
        final Face side, top;
        final ModelData data;
        Skin(Role role, Face side, Face top) {
            this.role = role;
            this.side = side;
            this.top = top;
            data = ModelData.of(FITTED, this);
        }
        Face face(Direction dir) {
            if (dir == Direction.UP) return top;
            if (dir == Direction.DOWN) return role == Role.GLASS ? Face.GLASS : Face.UNDER;
            return side;
        }
    }

    // Coordinates here are local to the hub, so a rotated or mirrored site keeps its
    // four buttresses, bands and end caps at exactly the same architectural datums.
    private static Skin hull(Role role, int x, int y, int z, boolean lift) {
        int a = Math.abs(x), b = Math.abs(z), r = Math.max(a,b), lateral = Math.min(a,b);
        return switch (role) {
            case CLEAN_CASING -> {
                if (y <= 0) yield Skin.APRON;
                if (lift) {
                    if (y >= 33) yield y == 36 ? Skin.JOINT : Skin.RIM;
                    if (r == 3 && (y == 8 || y == 14 || y == 20 || y == 26)) yield Skin.WAIST;
                    if (y == 1 || y == 6 || y == 11 || y == 16 || y == 32) yield Skin.JOINT;
                    yield lateral == 3 && (y == 3 || y == 9 || y == 14) ? Skin.PATCH : Skin.WALL;
                }
                if (y == 4 || y == 16) yield Skin.WAIST;
                if (y == 1 || y == 7 || y == 13 || y == 19) yield Skin.JOINT;
                yield y == RING_Y || y == 3 || y == 17 ? Skin.PATCH : Skin.WALL;
            }
            case DYSON_CASING -> {
                if (y < 0) yield Skin.BOOT;
                if (y == 0) yield Skin.PLINTH;
                if (y >= 33) yield lateral % 4 == 0 ? Skin.HOUSING : Skin.PLINTH;
                if (y == 4 || y == 10 || y == 16 || y == 32) yield Skin.LINK;
                yield Skin.RAIL;
            }
            case BEAM -> {
                if (y <= 1) yield Skin.FOOT;
                if (lift && r == 2) yield y%6 == 2 ? Skin.DRIVE : Skin.SPINE;
                if (y >= 29) yield Skin.TIE;
                yield y == RING_Y ? Skin.DRIVE : Skin.COLUMN;
            }
            case GUIDE -> Skin.BEACON;
            case CLAMP -> Skin.CLAMP;
            case DECK -> Skin.DECK;
            case GLASS -> lift ? Skin.WINDOW : Skin.BAND;
            case INLET -> Skin.INPUT;
            case OUTLET -> Skin.OUTPUT;
            case GAS_OUT -> Skin.GAS;
            case GENERATOR -> Skin.SOURCE;
            case POWER_PORT -> Skin.SUPPLY;
            case BUS -> Skin.BUS;
            default -> null; // Preserve the controller display, lenses and functional columns.
        };
    }

    private static Skin obelisk(LandmarkModules.Part part) {
        String id = part.id();
        if (Role.GUIDE.material.equals(id)) return Skin.BEACON;
        if (Role.BRACE.material.equals(id)) return Skin.MOUNT;
        if (Role.GLASS.material.equals(id)) return Skin.WINDOW;
        if (Role.BEAM.material.equals(id)) return part.offset().y() == 1 ? Skin.DRIVE : Skin.COLUMN;
        if (Role.DYSON_CASING.material.equals(id)) return part.offset().y() == 0 ? Skin.BOOT : Skin.LINK;
        if (Role.CLEAN_CASING.material.equals(id)) return part.offset().y() == 0 ? Skin.APRON : Skin.SHOULDER;
        return null;
    }

    private static volatile Long2ObjectOpenHashMap<Skin> panels = new Long2ObjectOpenHashMap<>();
    private static final Map<LandmarkController, Finish> live = new HashMap<>();

    static void bake(ModelEvent.ModifyBakingResult event) {
        var kit = new Kit(event);
        var faces = new EnumMap<Face, Map<Direction, List<BakedQuad>>>(Face.class);
        var roles = java.util.EnumSet.noneOf(Role.class);
        for (var skin : Skin.values()) {
            roles.add(skin.role);
            for (var side : Direction.values()) {
                var face = skin.face(side);
                faces.computeIfAbsent(face, key -> new EnumMap<>(Direction.class))
                     .computeIfAbsent(side, d -> kit.bake(face,d));
            }
        }
        // Both blueprints accept a universal item hatch in place of a dedicated bus.
        roles.add(Role.ITEM_PORT);
        for (var role : roles) {
            String id = role == Role.POWER_PORT ? MultiblockBlueprint.POWER.get(3) : role.material;
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
            for (var state : block.getStateDefinition().getPossibleStates()) {
                var model = BlockModelShaper.stateToModelLocation(state);
                event.getModels().computeIfPresent(model, (key, base) -> new Panel(base, role, faces));
            }
        }
    }

    private static final class Panel extends BakedModelWrapper<BakedModel> {
        private final Role role;
        private final Map<Face, Map<Direction,List<BakedQuad>>> faces;
        Panel(BakedModel base, Role role, Map<Face, Map<Direction,List<BakedQuad>>> faces) {
            super(base);
            this.role = role;
            this.faces = faces;
        }
        @Override public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData data) {
            var original = super.getModelData(world, pos, state, data);
            var snapshot = panels;
            if (snapshot.isEmpty()) return original;
            var skin = snapshot.get(pos.asLong());
            if (skin == null) return original;
            if (skin.role != role && !(role == Role.ITEM_PORT && (skin == Skin.INPUT || skin == Skin.OUTPUT)))
                return original;
            return original == ModelData.EMPTY ? skin.data : original.derive().with(FITTED,skin).build();
        }
        @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random,
                                                   ModelData data, RenderType pass) {
            var skin = data.get(FITTED);
            if (skin == null) return super.getQuads(state, side, random, data, pass);
            return side == null ? List.of() : faces.get(skin.face(side)).get(side);
        }
    }

    /** Baked 16-unit ceramic panels with inset lamps, enamel locks and raised return edges. */
    private static final class Kit {
        // DockTiles enamel, titanium and porcelain. White leaves the underlying atlas grain untinted.
        private static final int WHITE = 0xffffff, IVORY = 0xf4f4eb, GREY = 0x9baab3, IRON = 0x546679;
        private static final int STEEL = 0x233040, GRAPHITE = 0x172230, SEAL = 0x111927;
        private static final int ORANGE = 0xfe892d, BURNT = 0xe07122, CYAN = 0x63e4f7, AMBER = 0xff9b32;
        private final FaceBakery bakery = new FaceBakery();
        private final TextureAtlasSprite ceramic, glass, louvre;
        private final List<BakedQuad> parts = new ArrayList<>();
        private Direction side;

        Kit(ModelEvent.ModifyBakingResult event) {
            // The fine mineral grain is already in the block atlas. Tint each material at
            // bake time so seams and paint stay independent of any optional cosmetic mod.
            ceramic = atlas(event, "minecraft:block/quartz_block_bottom");
            glass = atlas(event, "sencly:block/research_glass");
            louvre = atlas(event, "sencly:block/workshop/louver");
        }

        private static TextureAtlasSprite atlas(ModelEvent.ModifyBakingResult event, String id) {
            return event.getTextureGetter().apply(new Material(TextureAtlas.LOCATION_BLOCKS,ResourceLocation.parse(id)));
        }

        List<BakedQuad> bake(Face face, Direction normal) {
            parts.clear();
            side = normal;
            switch (face) {
                case PORCELAIN -> base(IVORY);
                case SIDE -> {
                    base(IVORY);
                    paint(GREY,0,0,1,16);
                    paint(WHITE,1,0,1,16);
                }
                case HATCH -> {
                    base(IVORY);
                    raised(GREY,2,3,12,10, .55f);
                    raised(WHITE,2,4,12,9, .75f);
                    rivets(3,5, .86f);
                    line(STEEL,4,6,8,4, .84f);
                    line(SEAL,4,7,8,3, .9f);
                    for (int x = 5; x < 11; x += 2) line(CYAN,x,7,1,2,1);
                    line(ORANGE,9,11,3,1, .9f);
                }
                case LATCH -> {
                    base(IVORY);
                    paint(IRON,0,12,16,4);
                    raised(0xf27d21,0,11,16,4, .75f);
                    line(AMBER,0,14,16,1, .84f);
                    raised(ORANGE,6,9,4,4, .9f);
                    line(SEAL,7,10,2,1, 1);
                    paint(GREY,3,3,10,2);
                }
                case COLLAR -> {
                    base(GRAPHITE);
                    raised(IVORY,0,4,16,10, .9f);
                    line(WHITE,0,13,16,1, 1);
                    line(GREY,0,4,16,1, 1);
                    raised(ORANGE,0,1,16,3, .55f);
                    line(BURNT,0,1,16,1, .6f);
                }
                case STRIPE -> {
                    base(STEEL);
                    raised(IVORY,0,3,16,12, .75f);
                    line(GREY,0,3,16,2, .8f);
                    line(ORANGE,0,1,16,2, .5f);
                    line(IRON,5,8,6,1, .9f);
                }
                case CROWN -> {
                    base(IVORY);
                    paint(GREY,0,0,16,1);
                    paint(WHITE,0,15,16,1);
                    paint(IRON,2,2,4,1);
                    paint(ORANGE,10,2,4,1);
                }
                case UNDER -> {
                    base(GRAPHITE);
                    paint(STEEL,0,1,16,2);
                }
                case BEARING -> {
                    base(GRAPHITE);
                    paint(IRON,2,2,12,12);
                    line(STEEL,3,3,10,10, .14f);
                }
                case SPAR -> {
                    base(GRAPHITE);
                    raised(IRON,1,0,3,16, .65f);
                    raised(IRON,12,0,3,16, .65f);
                    paint(SEAL,6,0,4,16);
                    line(ORANGE,7,0,2,16, .2f);
                }
                case CHANNEL -> {
                    base(GRAPHITE);
                    raised(STEEL,1,0,3,16, .75f);
                    raised(STEEL,12,0,3,16, .75f);
                    paint(SEAL,5,0,6,16);
                    line(IRON,7,0,2,16, .2f);
                }
                case HUB -> {
                    base(SEAL);
                    raised(ORANGE,0,1,16,14, .95f);
                    line(BURNT,0,1,16,2, 1);
                    raised(GRAPHITE,2,3,12,10, 1.1f);
                    line(CYAN,4,7,8,2, 1.2f);
                }
                case STRUT -> {
                    base(GRAPHITE);
                    raised(IRON,2,0,3,16, .6f);
                    raised(IRON,11,0,3,16, .6f);
                    paint(STEEL,6,0,4,16);
                }
                case LOUVRE -> {
                    base(GRAPHITE);
                    vent(1,2,14,12);
                }
                case SKIRT -> {
                    base(GRAPHITE);
                    raised(IRON,0,1,16,3, .6f);
                    raised(ORANGE,0,11,16,3, .75f);
                    line(BURNT,0,11,16,1, .8f);
                    paint(SEAL,2,5,12,4);
                    line(STEEL,3,5,10,2, .14f);
                }
                case SILL -> {
                    base(SEAL);
                    raised(STEEL,1,2,14,11, .5f);
                    line(GRAPHITE,2,4,12,7, .65f);
                    line(IRON,3,8,10,2, .75f);
                }
                case TRACK -> {
                    base(GRAPHITE);
                    raised(GREY,0,0,3,16, .65f);
                    raised(GREY,13,0,3,16, .65f);
                    paint(SEAL,3,1,10,14);
                    for (int x = 5; x <= 9; x += 2) line(CYAN,x,5,1,6, .2f);
                    raised(ORANGE,0,13,16,3, .8f);
                }
                case PIPE -> {
                    base(GRAPHITE);
                    raised(IRON,0,3,16,3, .6f);
                    raised(STEEL,0,10,16,3, .6f);
                    paint(ORANGE,0,7,16,2);
                }
                case PANEL -> {
                    base(IRON);
                    paint(IVORY,2,2,12,12);
                }
                case DECK -> {
                    base(STEEL);
                    paint(IRON,0,0,16,1);
                    paint(GRAPHITE,0,15,16,1);
                    paint(GRAPHITE,2,4,12,1);
                    paint(GRAPHITE,2,10,12,1);
                }
                case BEACON -> {
                    base(GRAPHITE);
                    raised(ORANGE,0,0,16,3, .6f);
                    raised(IVORY,0,3,3,11, .85f);
                    raised(IVORY,13,3,3,11, .85f);
                    line(CYAN,3,6,10,5, .5f);
                    line(WHITE,3,10,10,1, .58f);
                }
                case LAMP -> {
                    base(GRAPHITE);
                    paint(IRON,1,1,14,14);
                    line(SEAL,2,2,12,12, .17f);
                    line(CYAN,3,3,10,10, .3f);
                }
                case TOWER -> {
                    base(IVORY);
                    paint(GREY,0,0,16,2);
                    raised(ORANGE,0,12,16,3, .7f);
                    paint(SEAL,5,4,6,6);
                    line(CYAN,7,5,2,4, .23f);
                }
                case MOUNT -> {
                    base(GRAPHITE);
                    raised(IVORY,1,1,14,14, .65f);
                    line(IRON,2,1,12,2, .7f);
                    raised(SEAL,4,5,8,6, .85f);
                    rivets(2,3, .77f);
                    line(AMBER,5,7,6,2, .96f);
                }
                case IN, OUT, GAS, SUPPLY, SOURCE -> socket(face);
                case GLASS, BAND -> {
                    tile(glass,WHITE,0,0,16,16,0,2);
                    if (face == Face.BAND) {
                        raised(GRAPHITE,0,0,16,2, .4f);
                        raised(GREY,0,14,16,2, .4f);
                        line(CYAN,0,1,16,1, .46f);
                    }
                }
            }
            return List.copyOf(parts);
        }

        private void rivets(int x, int y, float d) {
            for (int u : new int[]{x,15-x}) for (int v : new int[]{y,15-y})
                line(IRON,u,v,1,1,d);
        }

        // Repeat the socket glyph on the lid for players approaching from the deck.
        // Use both shape and colour so exports cannot be confused with imports.
        private void socket(Face face) {
            boolean input = face == Face.IN || face == Face.SUPPLY;
            int accent = input ? CYAN : AMBER;
            base(GRAPHITE);
            raised(IVORY,1,1,14,14,.45f);
            raised(SEAL,2,2,12,12,.66f);
            rivets(1,1,.56f);
            line(input ? STEEL : ORANGE,3,14,10,1,.56f);
            if (face == Face.SOURCE) {
                line(AMBER,3,7,10,2,.8f);
                line(AMBER,7,3,2,4,.8f);
                line(AMBER,7,9,2,4,.8f);
            } else if (face == Face.SUPPLY) {
                for (int i = 0; i < 4; i++) {
                    line(CYAN,8-i,12-i,4,1,.8f);
                    line(CYAN,7-i,6-i,4,1,.8f);
                }
                line(CYAN,4,7,8,2,.8f);
            } else if (face == Face.GAS) {
                line(AMBER,7,4,2,6,.8f);
                for (int i = 0; i < 3; i++) line(AMBER,7-i,11-i,2+i*2,1,.8f);
                for (int x : new int[]{3,11}) line(CYAN,x,5,2,2,.8f);
            } else {
                for (int row : new int[]{4,8}) for (int i = 0; i < 4; i++) {
                    int y = input ? row+i : 15-row-i;
                    line(accent,7-i,y,2,1,.8f);
                    if (i > 0) line(accent,7+i,y,2,1,.8f);
                }
            }
        }

        private void base(int rgb) { tile(ceramic,rgb,0,0,16,16,0,0); }
        private void paint(int rgb, int x, int y, int w, int h) { line(rgb,x,y,w,h,.065f); }
        private void line(int rgb, int x, int y, int w, int h, float d) {
            tile(ceramic,rgb,x,y,w,h,d,0);
        }
        private void vent(int x, int y, int w, int h) { tile(louvre,WHITE,x,y,w,h,.16f,1); }

        private void tile(TextureAtlasSprite sprite, int rgb, int x, int y, int w, int h, float d, int inset) {
            box(sprite,rgb,x,y,w,h,d,inset,false);
        }

        private void raised(int rgb, int x, int y, int w, int h, float d) {
            box(ceramic,rgb,x,y,w,h,d,0,true);
        }

        // Local y runs from the foot towards the head. Only a deep lip needs side
        // walls. Omit coplanar ends shared by two adjoining lengths of the same trim.
        private void box(TextureAtlasSprite sprite, int rgb, int x, int y, int w, int h,
                         float d, int inset, boolean relief) {
            Vector3f low,high;
            switch (side) {
                case NORTH -> { low = new Vector3f(16-x-w,y,-d); high = new Vector3f(16-x,y+h,0); }
                case SOUTH -> { low = new Vector3f(x,y,16); high = new Vector3f(x+w,y+h,16+d); }
                case WEST -> { low = new Vector3f(-d,y,x); high = new Vector3f(0,y+h,x+w); }
                case EAST -> { low = new Vector3f(16,y,16-x-w); high = new Vector3f(16+d,y+h,16-x); }
                case DOWN -> { low = new Vector3f(x,-d,y); high = new Vector3f(x+w,0,y+h); }
                default -> { low = new Vector3f(x,16,16-y-h); high = new Vector3f(x+w,16+d,16-y); }
            }
            quad(sprite,low,high,side,rgb,inset);
            if (!relief) return;
            for (var edge : Direction.values()) {
                if (edge.getAxis() == side.getAxis()) continue;
                boolean internal = switch (edge) {
                    case EAST -> high.x < 16;
                    case WEST -> low.x > 0;
                    case UP -> high.y < 16;
                    case DOWN -> low.y > 0;
                    case SOUTH -> high.z < 16;
                    case NORTH -> low.z > 0;
                };
                if (internal) quad(sprite,low,high,edge,rgb,0);
            }
        }

        private void quad(TextureAtlasSprite sprite, Vector3f low, Vector3f high, Direction normal, int rgb, int inset) {
            var uv = new BlockFaceUV(new float[]{inset,inset,16-inset,16-inset},0);
            var face = new BlockElementFace(side,-1,"#plate",uv);
            boolean lit = rgb == CYAN || rgb == AMBER;
            var quad = bakery.bakeQuad(low,high,face,sprite,normal,BlockModelRotation.X0_Y0,null,!lit);
            if (rgb != WHITE) QuadTransformers.applyingColor(0xff000000 | rgb).processInPlace(quad);
            if (lit) QuadTransformers.settingEmissivity(12).processInPlace(quad);
            parts.add(quad);
        }
    }

    private record Finish(Facing facing, int mask, long assembled) {}

    static float sweep(LandmarkController unit, float partial) {
        var finish = live.get(unit);
        if (finish == null || finish.assembled < 0) return -1;
        long age = unit.getLevel().getGameTime() - finish.assembled;
        return age >= 0 && age < 32 ? (age + partial)/32f : -1;
    }

    static void clear() {
        live.clear();
        panels = new Long2ObjectOpenHashMap<>();
        LandmarkController.CLIENT_HUBS.clear();
    }

    // A null finish means that this client actually saw the site under construction.
    // Entering the render distance of an existing factory must not replay its startup.
    static void tick() {
        var mc = Minecraft.getInstance();
        var known = LandmarkController.CLIENT_HUBS;
        if (known.isEmpty() && live.isEmpty()) return;
        known.removeIf(unit -> unit.isRemoved() || unit.getLevel() != mc.level);
        Refit batch = null;
        var it = live.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var unit = entry.getKey();
            if (known.contains(unit)) continue;
            if (entry.getValue() != null) {
                if (batch == null) batch = new Refit();
                batch.update(unit, entry.getValue(), null);
            }
            it.remove();
        }
        for (var unit : known) {
            var previous = live.get(unit);
            if (!unit.getBlockState().getOptionalValue(WorkshopVisual.FORMED).orElse(false)) {
                if (previous != null) {
                    if (batch == null) batch = new Refit();
                    batch.update(unit, previous, null);
                }
                if (previous != null || !live.containsKey(unit)) live.put(unit, null);
                continue;
            }
            var front = unit.preferredFacing();
            int mask = unit.syncedModules();
            if (previous != null && previous.facing == front && previous.mask == mask) continue;
            long assembled = previous != null ? previous.assembled
                : live.containsKey(unit) ? unit.getLevel().getGameTime() : -1;
            var next = new Finish(front, mask, assembled);
            if (batch == null) batch = new Refit();
            batch.update(unit, previous, next);
            live.put(unit, next);
        }
        if (batch != null) batch.publish(mc);
    }

    /** One immutable snapshot per changed tick, even when many hubs enter view at once. */
    private static final class Refit {
        private final Long2ObjectOpenHashMap<Skin> copy = panels.clone();
        private final Set<SectionPos> changed = new HashSet<>();

        void update(LandmarkController unit, Finish old, Finish next) {
            boolean body = old == null || next == null || old.facing != next.facing;
            int toggled = body ? -1 : old.mask ^ next.mask;
            if (old != null) apply(unit, old, body, toggled, copy, changed, false);
            if (next != null) apply(unit, next, body, toggled, copy, changed, true);
        }

        void publish(Minecraft mc) {
            panels = copy.isEmpty() ? new Long2ObjectOpenHashMap<>() : copy;
            if (mc.level == null) return;
            for (var at : changed) mc.levelRenderer.setSectionDirty(at.x(), at.y(), at.z());
        }
    }

    private static void apply(LandmarkController unit, Finish finish, boolean body, int toggled,
                              Long2ObjectOpenHashMap<Skin> map, Set<SectionPos> changed, boolean place) {
        var origin = MultiblockHost.toPos(unit.getBlockPos());
        boolean lift = unit instanceof SpaceElevator;
        int centre = lift ? ELEVATOR_DEPTH : RING_DEPTH;
        if (body) for (var slot : unit.blueprint().slotsForTiers(1)) {
            var skin = hull(slot.role(),slot.lx(),slot.ly(),slot.lz()-centre,lift);
            if (skin != null) mark(MultiblockHost.toBlockPos(slot.place(origin, finish.facing)), skin, map, changed, place);
        }
        var sockets = LandmarkModules.sockets(unit.blueprint());
        for (int i = 0; i < sockets.size(); i++) {
            if ((toggled & finish.mask & (1 << i)) == 0) continue;
            var socket = sockets.get(i);
            for (var part : socket.tower()) {
                var skin = obelisk(part);
                if (skin == null) continue;
                var at = socket.position(origin, finish.facing, part);
                mark(MultiblockHost.toBlockPos(at), skin, map, changed, place);
            }
        }
    }

    private static void mark(BlockPos at, Skin skin, Long2ObjectOpenHashMap<Skin> map,
                             Set<SectionPos> changed, boolean place) {
        if (place) map.put(at.asLong(), skin); else map.remove(at.asLong());
        changed.add(SectionPos.of(at));
    }
}
