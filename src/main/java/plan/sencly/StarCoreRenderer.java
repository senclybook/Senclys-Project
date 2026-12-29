package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;
import plan.sencly.multiblock.CoreDetail;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint.Role;
import plan.sencly.multiblock.MultiblockHost;
import static plan.sencly.MegastructureDetail.*;
import static plan.sencly.multiblock.CoreDetail.*;

/** Renders the glowing 3D miniature star, solar prominences, geodesic containment rings, and White-Orange coil shoes inside a formed Artificial Star reactor. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class StarCoreRenderer implements BlockEntityRenderer<Substation.Unit> {
    StarCoreRenderer(BlockEntityRendererProvider.Context ctx) {}

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Substation.TYPE.get(), StarCoreRenderer::new);
        event.registerBlockEntityRenderer(LogisticsTower.TYPE.get(), ignored -> new DispatchBeacon());
        event.registerBlockEntityRenderer(MultiblockBlocks.ENERGY_HATCH_TYPE.get(), ignored -> new ReactionCell());
    }

    private static BlockPos chamber(Substation.StarUnit star) {
        return MultiblockHost.toBlockPos(star.front.toWorld(MultiblockHost.toPos(star.getBlockPos()), 0, STAR_Y, STAR_DEPTH));
    }

    private static double distanceSq(BlockPos p) {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()
            .distanceToSqr(p.getX()+.5, p.getY()+.5, p.getZ()+.5);
    }

    private static float clock(BlockEntity unit, float partial) {
        // Keep sub-tick precision even on long-lived servers. All animation cycles divide 7200.
        return (unit.getLevel().getGameTime() % 7200L) + partial;
    }

    private static void move(PoseStack pose, BlockPos origin, BlockPos target) {
        pose.translate(target.getX()-origin.getX()+.5, target.getY()-origin.getY()+.5, target.getZ()-origin.getZ()+.5);
    }

    @Override
    public AABB getRenderBoundingBox(Substation.Unit unit) {
        return unit instanceof Substation.StarUnit star && star.formed
            ? new AABB(chamber(star)).inflate(ORBIT_RADIUS + 0.7, 1.6, ORBIT_RADIUS + 0.7)
            : new AABB(unit.getBlockPos());
    }

    @Override
    public int getViewDistance() {
        return STAR_RANGE + 6; // Vanilla's first distance check uses the controller.
    }

    @Override
    public void render(Substation.Unit unit, float partial, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        if (!(unit instanceof Substation.StarUnit star) || !star.formed || unit.getLevel() == null) return;
        var center = chamber(star);
        CoreDetail detail = CoreDetail.star(distanceSq(center));
        if (detail == HIDDEN || !unit.getLevel().hasChunkAt(center)) return;
        // Fuel can be present while the reactor is paused or its buffer is full.
        // The casing also lights up when the bus drains stored FE with the reactor stopped.
        boolean active = star.clientActive;
        float t = active ? clock(unit, partial) : 0f;
        float wave = Mth.sin(t * (Mth.TWO_PI / 60f));
        float pulse = active ? 1.0f + .065f * wave : .62f;
        float outerR = active ? ORBIT_RADIUS : 1.32f;

        pose.pushPose();
        try {
            move(pose, unit.getBlockPos(), center);

            // PASS 1: Depth-writing opaque photosphere + directional-shaded White-Orange emitter shoes.
            pose.pushPose();
            pose.mulPose(Axis.ZP.rotationDegrees(18f));
            pose.mulPose(Axis.YP.rotationDegrees(t * 1.45f));
            var shell = detail == NEAR ? Photosphere.CLOSE : detail == MEDIUM ? Photosphere.MID : Photosphere.FAR;
            shell.draw(buffer.getBuffer(Photosphere.SURFACE), pose.last(), .81f * pulse, active);
            pose.popPose();
            if (detail == DISTANT) return;

            if (active) {
                var body = buffer.getBuffer(SOLID);
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(t * .75f));
                pose.mulPose(Axis.XP.rotationDegrees(ORBIT_TILT));
                emitterShoesSolid(pose, body, detail, outerR);
                pose.popPose();
            }

            // PASS 2: Additive glow — prominences, front lens echo, specular corona, field nozzles & geodesic rings.
            VertexConsumer vc = buffer.getBuffer(LIGHT);
            if (active) {
                // 4 animated curved solar prominence plasma loops erupting off the spinning photosphere
                pose.pushPose();
                pose.mulPose(Axis.ZP.rotationDegrees(18f));
                pose.mulPose(Axis.YP.rotationDegrees(t * 1.45f));
                drawProminences(pose, vc, detail, .77f * pulse, t);
                pose.popPose();
            }

            if (active && detail == NEAR) {
                // The central optical injector is solid. Echo the pulse on its front lens
                // while keeping the 3D core depth-tested behind the real viewing windows.
                var lens = unit.getBlockPos().above(STAR_Y);
                if (unit.getLevel().getBlockState(lens).is(IndustrialWorks.FOCUS_ARRAY.get())) {
                    pose.pushPose();
                    pose.translate(lens.getX() - center.getX(), 0, lens.getZ() - center.getZ());
                    faceRing(vc, pose, Direction.valueOf(star.front.name()), t * 2f, .24f + .025f * wave, 255, 175, 62);
                    pose.popPose();
                }
                pose.pushPose();
                pose.mulPose(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
                pose.mulPose(Axis.ZP.rotationDegrees(t * .45f));
                corona(vc, pose.last().pose(), wave, t);
                pose.popPose();
            }

            // Outer blue-cyan magnetic confinement band + inward-directed emitter nozzles on the 4 shoes
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(t * .75f));
            pose.mulPose(Axis.XP.rotationDegrees(active ? ORBIT_TILT : 26f));
            drawRing(vc, pose.last().pose(), detail, outerR, .056f, 45, 204, 255, active ? 168 : 55);
            if (active) {
                if (detail == NEAR) {
                    drawRing(vc, pose.last().pose(), detail, outerR - .04f, .020f, 184, 249, 255, (int) (132 + 24 * wave));
                }
                emitterShoesGlow(pose, vc, detail, outerR, wave, t);
            }
            pose.popPose();

            // 3 interlocking translucent cyan/gold geodesic containment rings inside the 5x3x5 open chamber
            geodesicContainment(pose, vc, detail, active, wave, t);
        } finally { pose.popPose(); }
    }

    /** 4 sculpted directional-shaded White-Orange magnetic field-emitter shoes mounted on the outer r=5.5 band. */
    private static void emitterShoesSolid(PoseStack pose, VertexConsumer body, CoreDetail detail, float outerR) {
        var c = detail == NEAR ? C48 : C24;
        // Slim structural dark-titanium carrier rail backing the luminous blue magnetic ring
        shadedTorus(body, pose.last().pose(), c, outerR + 0.085f, 0f, 0.038f, 0.042f, TITANIUM, 1f);
        for (int k = 0; k < 4; k++) {
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(-k * 90f));
                pose.translate(outerR, 0f, 0f);
                var m = pose.last().pose();
                // Dark-titanium structural coil cradle hugging the outer band
                shadedBevelBox(body, m, 0.14f, 0f, 0f, 0.20f, 0.20f, 0.36f, 0.04f, TITANIUM_DARK, 1f);
                // Sculpted ceramic-white main outer cowl hood
                shadedBevelBox(body, m, 0.22f, 0f, 0f, 0.18f, 0.23f, 0.32f, 0.055f, CERAMIC, 1f);
                // Curved flanking ceramic armor cheek wings sweeping tangentially along the ring
                for (int s = -1; s <= 1; s += 2) {
                    pose.pushPose();
                    try {
                        pose.translate(0.14f, 0f, s * 0.42f);
                        pose.mulPose(Axis.YP.rotationDegrees(s * 14f));
                        var wm = pose.last().pose();
                        shadedTaperX(body, wm, 0f, 0f, 0f, 0.15f, 0.15f, 0.16f, 0.19f, 0.20f, CERAMIC_SHADE, 1f);
                        shadedBox(body, wm, 0.04f, 0f, s * 0.06f, 0.17f, 0.055f, 0.12f, ORANGE);
                    } finally { pose.popPose(); }
                }
                // Central safety-orange magnetic field-coil collar + upper/lower yoke caps
                shadedBevelBox(body, m, 0.24f, 0f, 0f, 0.21f, 0.088f, 0.22f, 0.025f, ORANGE, 1f);
                if (detail == NEAR) {
                    for (int s = -1; s <= 1; s += 2) {
                        shadedBox(body, m, 0.22f, s * 0.22f, 0f, 0.14f, 0.042f, 0.24f, CERAMIC_BRIGHT);
                        shadedBox(body, m, 0.16f, s * 0.19f, 0f, 0.10f, 0.036f, 0.30f, ORANGE_DEEP);
                    }
                    // Paired upper & lower cooling louver fins framing the central rear optical status bar
                    for (int s = -1; s <= 1; s += 2) {
                        shadedBox(body, m, 0.435f, s * 0.125f, 0f, 0.042f, 0.018f, 0.19f, SLATE);
                        shadedBox(body, m, 0.428f, s * 0.075f, 0f, 0.036f, 0.015f, 0.175f, TITANIUM);
                    }
                }
                // Inward-directed dark-titanium field nozzle barrel (r=5.36 stays cleanly clear of 5.15 casing corners)
                shadedTaperX(body, m, -0.08f, 0f, 0f, 0.085f, 0.115f, 0.15f, 0.16f, 0.21f, TITANIUM, 1f);
                shadedBox(body, m, -0.15f, 0f, 0f, 0.024f, 0.092f, 0.125f, GRAPHITE);
            } finally { pose.popPose(); }
        }
    }

    /** Glowing cyan field nozzles & inward flux lances on the 4 magnetic emitter shoes. */
    private static void emitterShoesGlow(PoseStack pose, VertexConsumer vc, CoreDetail detail,
                                         float outerR, float wave, float t) {
        for (int k = 0; k < 4; k++) {
            float p = 0.80f + 0.20f * Mth.sin(t * 0.15f + k * Mth.HALF_PI);
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(-k * 90f));
                pose.translate(outerR, 0f, 0f);
                var m = pose.last().pose();
                // Recessed glowing cyan nozzle lens directed inward toward the star
                flatBox(vc, m, -0.172f, 0f, 0f, 0.022f, 0.078f, 0.108f, CYAN, (int) (228 * p));
                flatBox(vc, m, -0.184f, 0f, 0f, 0.016f, 0.048f, 0.072f, SNOW, (int) (245 * p));
                // Inward magnetic field lance tapering cleanly toward the reactor's outer field ring
                ribbon(vc, m, -0.18f, 0f, 0f, -0.58f, 0f, 0f, 0f, 0.068f, 0f, CYAN, (int) (145 * p), 0);
                ribbon(vc, m, -0.18f, 0f, 0f, -0.58f, 0f, 0f, 0f, 0f, 0.082f, CYAN, (int) (145 * p), 0);
                ribbon(vc, m, -0.18f, 0f, 0f, -0.44f, 0f, 0f, 0f, 0.028f, 0f, ICE_WHITE, (int) (210 * p), 0);
                if (detail == NEAR) {
                    // Exterior cyan & solar-gold telemetry status bars cleanly proud of the ceramic cowl
                    flatBox(vc, m, 0.464f, 0f, 0f, 0.014f, 0.036f, 0.145f, CYAN, (int) (208 * p));
                    flatBox(vc, m, 0.22f, 0.272f, 0f, 0.085f, 0.014f, 0.14f, GOLD, (int) (186 + 32 * wave));
                    for (int s = -1; s <= 1; s += 2) {
                        flatBox(vc, m, 0.22f, 0f, s * 0.342f, 0.095f, 0.028f, 0.014f, GOLD, (int) (186 + 32 * wave));
                    }
                }
            } finally { pose.popPose(); }
        }
    }

    // 4 solar prominence configurations: {lonDeg, latDeg, rollDeg, spanRad, archH}
    private static final float[][] PROMINENCES = {
        { 15f,  22f,  18f, 1.12f, 0.42f},
        {108f, -18f, -24f, 1.02f, 0.37f},
        {198f,  14f,  30f, 1.18f, 0.44f},
        {286f, -24f, -16f, 0.96f, 0.34f}
    };

    /** 4 animated curved golden-orange solar prominence plasma loops arching gracefully off the photosphere. */
    private static void drawProminences(PoseStack pose, VertexConsumer vc, CoreDetail detail, float baseR, float t) {
        int count = detail == NEAR ? PROMINENCES.length : 2;
        int steps = detail == NEAR ? 18 : 10;
        for (int i = 0; i < count; i++) {
            float[] cfg = PROMINENCES[i];
            float breathe = 0.88f + 0.16f * Mth.sin(t * 0.075f + i * 1.65f);
            float archH = cfg[4] * breathe;
            float wavePhase = t * 0.14f + i * 2.1f;
            pose.pushPose();
            try {
                pose.mulPose(Axis.YP.rotationDegrees(cfg[0]));
                pose.mulPose(Axis.ZP.rotationDegrees(cfg[1]));
                pose.mulPose(Axis.XP.rotationDegrees(cfg[2]));
                var m = pose.last().pose();
                solarProminence(vc, m, baseR, archH, cfg[3], steps, 0.056f, wavePhase,
                    ORANGE_BRIGHT, 162, SOLAR_WHITE, 232);
                if (detail == NEAR) {
                    // Glowing anchor footpoints erupting from the photosphere surface
                    float half = cfg[3] * 0.5f;
                    float fx = baseR * Mth.cos(half), fy = baseR * Mth.sin(half);
                    flatBox(vc, m, fx, fy, 0f, 0.055f, 0.055f, 0.055f, SOLAR_WHITE, 195);
                    flatBox(vc, m, fx, -fy, 0f, 0.055f, 0.055f, 0.055f, SOLAR_WHITE, 195);
                }
            } finally { pose.popPose(); }
        }
    }

    /** 3 interlocking translucent cyan/gold geodesic containment rings with harmonic phase modulation. */
    private static void geodesicContainment(PoseStack pose, VertexConsumer vc, CoreDetail detail,
                                            boolean active, float wave, float t) {
        if (detail != NEAR) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-t * 1.6f));
            pose.mulPose(Axis.ZP.rotationDegrees(30f));
            drawRing(vc, pose.last().pose(), detail, 1.18f, 0.052f, 255, 196, 84, active ? 155 : 42);
            pose.popPose();
            return;
        }
        // Ring 1: Solar gold equatorial-tilted inner geodesic ring (r=1.18)
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(-t * 1.6f));
            pose.mulPose(Axis.ZP.rotationDegrees(30f));
            var m = pose.last().pose();
            geodesicRing(vc, m, C32, 1.18f, 0.048f, GOLD, SOLAR_WHITE, active ? 176 : 45, t * 0.12f, 3, active);
        } finally { pose.popPose(); }

        if (!active) return;

        // Ring 2: Plasma cyan meridian geodesic ring (r=1.38, max |y|=1.12 < 1.50)
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(t * 1.15f + 45f));
            pose.mulPose(Axis.XP.rotationDegrees(-54f));
            var m = pose.last().pose();
            geodesicRing(vc, m, C32, 1.38f, 0.032f, CYAN, ICE_WHITE, (int) (132 + 24 * wave), -t * 0.10f, 4, true);
        } finally { pose.popPose(); }

        // Ring 3: Ice-cyan & solar-gold counter-meridian geodesic lattice (r=1.50, max |y|=1.09 < 1.50)
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotationDegrees(-t * 0.85f + 120f));
            pose.mulPose(Axis.XP.rotationDegrees(42f));
            pose.mulPose(Axis.ZP.rotationDegrees(-22f));
            var m = pose.last().pose();
            geodesicRing(vc, m, C32, 1.50f, 0.024f, ICE, GOLD, (int) (112 + 20 * wave), t * 0.08f, 6, true);
        } finally { pose.popPose(); }
    }

    private static void geodesicRing(VertexConsumer vc, Matrix4f m, Circle c, float radius, float halfH,
                                     int mainRgb, int accentRgb, int baseAlpha, float phase,
                                     int harmonics, boolean nodes) {
        for (int i = 0; i < c.count; i++) {
            float theta = i * Mth.TWO_PI / c.count;
            float mod = 0.52f + 0.48f * Mth.cos(theta * harmonics + phase);
            int a = (int) (baseAlpha * mod);
            segment(vc, m, c, i, radius, radius, -halfH, halfH, mainRgb, a, mainRgb, a);
            segment(vc, m, c, i, radius - halfH * 0.85f, radius + halfH * 0.85f, 0f, 0f,
                accentRgb, (int) (a * 0.65f), mainRgb, (int) (a * 0.35f));
            if (nodes && i % (c.count / 6) == 0) {
                segment(vc, m, c, i, radius - 0.10f, radius + 0.10f, 0f, 0f,
                    accentRgb, (int) Math.min(240, baseAlpha * 1.25f), mainRgb, baseAlpha / 3);
                flatBox(vc, m, c.x[i] * radius, 0f, c.z[i] * radius, 0.036f, 0.036f, 0.036f, accentRgb, 215);
            }
        }
    }

    /** The base inlet sits directly below the controller. Keep the shared process renderer's side pipes. */
    private static final class ReactionCell implements BlockEntityRenderer<MultiblockBlocks.EnergyHatchBE> {
        @Override public int getViewDistance(){return REACTOR_RANGE;}
        @Override public AABB getRenderBoundingBox(MultiblockBlocks.EnergyHatchBE hatch){
            return new AABB(hatch.getBlockPos().above(1+WINDOW_Y)).inflate(WINDOW_DEPTH,0,WINDOW_DEPTH);
        }
        @Override public void render(MultiblockBlocks.EnergyHatchBE hatch,float partial,PoseStack pose,
                                     MultiBufferSource buffer,int light,int overlay){
            var world=hatch.getLevel();
            var origin=hatch.getBlockPos();
            if(world==null || distanceSq(origin)>=REACTOR_RANGE*REACTOR_RANGE || !world.hasChunkAt(origin))return;
            var controller=origin.above();
            var state=world.getBlockState(controller);
            if(!state.is(ChemicalTower.REACTOR.get()) || !state.getValue(WorkshopVisual.FORMED)
                    || !state.getValue(WorkshopVisual.WORKING))return;
            var window=controller.above(WINDOW_Y).relative(state.getValue(ProcessMachines.Controller.FACING).getOpposite(),WINDOW_DEPTH);
            if(!world.hasChunkAt(window) || !world.getBlockState(window).is(MultiblockBlocks.RESEARCH_GLASS.get()))return;
            float t=clock(hatch,partial);
            float wave=Mth.sin(t*(Mth.TWO_PI/48));
            pose.pushPose();
            move(pose,origin,window);
            var vc=buffer.getBuffer(RenderType.lightning());
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(t*3));
            drawCube(vc,pose.last().pose(),.14f+.02f*wave,139,244,255,168);
            pose.popPose();
            faceRing(vc,pose,state.getValue(ProcessMachines.Controller.FACING),-t*3,.26f+.036f*wave,42,224,201);
            pose.popPose();
        }
    }

    /** A dispatch pulse on the central guide, leaving both vessel berths clear. */
    private static final class DispatchBeacon implements BlockEntityRenderer<LogisticsTower.TowerBE> {
        private static BlockPos guide(LogisticsTower.TowerBE tower){
            var facing=tower.getBlockState().getValue(LogisticsTower.TowerBlock.FACING);
            return tower.getBlockPos().above(PORT_Y).relative(facing.getOpposite(),PORT_DEPTH);
        }
        @Override public int getViewDistance(){return PORT_RANGE+24;}
        @Override public AABB getRenderBoundingBox(LogisticsTower.TowerBE tower){
            return tower.isInterstellar()?new AABB(guide(tower)).inflate(1.5,2,1.5):new AABB(tower.getBlockPos());
        }
        @Override public void render(LogisticsTower.TowerBE tower,float partial,PoseStack pose,
                                     MultiBufferSource buffer,int light,int overlay){
            var world=tower.getLevel();
            var state=tower.getBlockState();
            if(world==null || !tower.isInterstellar() || !state.getValue(WorkshopVisual.FORMED)
                    || !state.getValue(WorkshopVisual.WORKING))return;
            var guide=guide(tower);
            if(distanceSq(guide)>=PORT_RANGE*PORT_RANGE || !world.hasChunkAt(guide)
                    || !world.getBlockState(guide).is(MultiblockBlocks.KIT.get(Role.GUIDE).get()))return;
            float t=clock(tower,partial);
            float phase=(t%20)/20;
            pose.pushPose();
            move(pose,tower.getBlockPos(),guide);
            var vc=buffer.getBuffer(RenderType.lightning());
            pose.mulPose(Axis.YP.rotationDegrees(-t*2.5f));
            pose.translate(0,.91f,0);
            drawCube(vc,pose.last().pose(),.18f,255,186,82,190);
            pose.translate(0,phase*.85f,0);
            drawRing(vc,pose.last().pose(),MEDIUM,.5f+phase*1.28f,.07f,94,218,255,(int)(176*Mth.sin(phase*Mth.PI)));
            pose.popPose();
        }
    }

    private static void faceRing(VertexConsumer vc,PoseStack pose,Direction front,float angle,float radius,int r,int g,int b){
        pose.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
        pose.translate(0,0,.505);
        pose.mulPose(Axis.ZP.rotationDegrees(angle));
        var m=pose.last().pose();
        float inner=radius-.036f;
        for(int i=0;i<MEDIUM.segments;i++){
            float x=MEDIUM.x(i),y=MEDIUM.z(i),u=MEDIUM.x(i+1),v=MEDIUM.z(i+1);
            quad(vc,m,x*inner,y*inner,0,x*radius,y*radius,0,u*radius,v*radius,0,u*inner,v*inner,0,
                r,g,b,i%6==0?55:164);
        }
    }

    /** Precomputed UV sphere. The seam duplicates positions with independent texture coordinates. */
    private static final class Photosphere {
        static final RenderType SURFACE = RenderType.entityCutout(ResourceLocation.fromNamespaceAndPath(
            "sencly", "textures/entity/industrial_photosphere.png"));
        static final Photosphere CLOSE = new Photosphere(32, 20);
        static final Photosphere MID = new Photosphere(24, 16);
        static final Photosphere FAR = new Photosphere(12, 8);

        private record Point(float x, float y, float z, float u, float v) {}
        private final Point[] quads;

        Photosphere(int columns, int rows) {
            quads = new Point[columns * rows * 4];
            var points = new Point[rows + 1][columns + 1];
            for (int j = 0; j <= rows; j++) {
                double lat = Math.PI * j / rows;
                float y = (float)Math.cos(lat), r = j == rows ? 0 : (float)Math.sin(lat);
                for (int i = 0; i <= columns; i++) {
                    double a = Math.PI * 2 * (i % columns) / columns;
                    points[j][i] = new Point(r * (float)Math.cos(a), y, r * (float)Math.sin(a),
                        (float)i / columns, (float)j / rows);
                }
            }
            int k = 0;
            for (int j = 0; j < rows; j++) for (int i = 0; i < columns; i++) {
                quads[k++] = points[j][i];
                quads[k++] = points[j][i + 1];
                quads[k++] = points[j + 1][i + 1];
                quads[k++] = points[j + 1][i];
            }
        }

        void draw(VertexConsumer out, PoseStack.Pose pose, float radius, boolean active) {
            int color = active ? 0xffffffff : 0xffbc8765;
            for (var p : quads)
                out.addVertex(pose, radius * p.x, radius * p.y, radius * p.z).setColor(color)
                    .setUv(p.u, p.v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(pose, p.x, p.y, p.z);
        }
    }

    private static void drawCube(VertexConsumer vc, Matrix4f m, float r, int red, int green, int blue, int alpha) {
        // Small indicator crystals on the dispatch beacon and reaction cell.
        quad(vc, m, -r, -r, r, r, -r, r, r, r, r, -r, r, r, red, green, blue, alpha);
        quad(vc, m, r, -r, -r, -r, -r, -r, -r, r, -r, r, r, -r, red, green, blue, alpha);
        quad(vc, m, -r, r, -r, -r, r, r, r, r, r, r, r, -r, red, green, blue, alpha);
        quad(vc, m, -r, -r, r, -r, -r, -r, r, -r, -r, r, -r, r, red, green, blue, alpha);
        quad(vc, m, r, -r, r, r, -r, -r, r, r, -r, r, r, r, red, green, blue, alpha);
        quad(vc, m, -r, -r, -r, -r, -r, r, -r, r, r, -r, r, -r, red, green, blue, alpha);
    }

    private static void corona(VertexConsumer vc, Matrix4f m, float wave, float t) {
        // Layered solar corona: incandescent white-gold rim + billowing orange halo + 8 crisp specular starlight fins.
        for (int i = 0; i < NEAR.segments; i++) {
            int j = i + 1;
            float x0 = NEAR.x(i), y0 = NEAR.z(i), x1 = NEAR.x(j), y1 = NEAR.z(j);
            float rOuter = 1.15f + .10f * wave + (i % 3 == 0 ? .15f - .16f * wave : 0f);
            vc.addVertex(m, .67f * x0, .67f * y0, 0f).setColor(255, 186, 74, 165);
            vc.addVertex(m, rOuter * x0, rOuter * y0, 0f).setColor(255, 92, 18, 0);
            vc.addVertex(m, rOuter * x1, rOuter * y1, 0f).setColor(255, 92, 18, 0);
            vc.addVertex(m, .67f * x1, .67f * y1, 0f).setColor(255, 186, 74, 165);

            float rRim = 0.94f + .05f * wave;
            vc.addVertex(m, .72f * x0, .72f * y0, 0f).setColor(255, 244, 208, 175);
            vc.addVertex(m, rRim * x0, rRim * y0, 0f).setColor(255, 174, 56, 0);
            vc.addVertex(m, rRim * x1, rRim * y1, 0f).setColor(255, 174, 56, 0);
            vc.addVertex(m, .72f * x1, .72f * y1, 0f).setColor(255, 244, 208, 175);
        }
        // 8 crisp specular corona fins staying cleanly inside the 5x3x5 interior chamber (max r <= 1.44)
        for (int k = 0; k < 8; k++) {
            float angle = k * (Mth.TWO_PI / 8f) + t * 0.008f;
            float cx = Mth.cos(angle), cy = Mth.sin(angle);
            float tx = -cy, ty = cx;
            float pulse = 0.5f + 0.5f * Mth.sin(t * 0.11f + k * 1.15f);
            float tip = (k % 2 == 0 ? 1.32f : 1.18f) + 0.11f * pulse;
            float baseW = k % 2 == 0 ? 0.072f : 0.048f;
            float bx = 0.76f * cx, by = 0.76f * cy;
            float px = tip * cx, py = tip * cy;
            int a = (int) ((k % 2 == 0 ? 185 : 138) * (0.75f + 0.25f * pulse));
            vc.addVertex(m, bx - tx * baseW, by - ty * baseW, 0f).setColor(255, 244, 208, a);
            vc.addVertex(m, bx + tx * baseW, by + ty * baseW, 0f).setColor(255, 244, 208, a);
            vc.addVertex(m, px + tx * 0.008f, py + ty * 0.008f, 0f).setColor(255, 174, 56, 0);
            vc.addVertex(m, px - tx * 0.008f, py - ty * 0.008f, 0f).setColor(255, 174, 56, 0);
        }
    }

    // Subdivide the near ring's 24 lit sections without changing its 24-sector pulse pattern.
    private static final float HALF_CHORD = (float)(.5 / Math.cos(Math.PI / NEAR.segments));

    private static void drawRing(VertexConsumer vc, Matrix4f m, CoreDetail detail, float radius, float halfH, int r, int g, int b, int a) {
        for (int i=0;i<detail.segments;i++) {
            float x0=detail.x(i)*radius, z0=detail.z(i)*radius;
            float x1=detail.x(i+1)*radius, z1=detail.z(i+1)*radius;
            int alpha=i%6==0 ? a/3 : a;
            if (detail == NEAR) {
                float x = (x0 + x1) * HALF_CHORD, z = (z0 + z1) * HALF_CHORD;
                strip(vc, m, x0, z0, x, z, halfH, r, g, b, alpha);
                x0 = x;
                z0 = z;
            }
            strip(vc, m, x0, z0, x1, z1, halfH, r, g, b, alpha);
        }
    }

    private static void strip(VertexConsumer vc, Matrix4f m, float x0, float z0, float x1, float z1,
                              float halfH, int r, int g, int b, int alpha) {
        quad(vc, m, x0, -halfH, z0, x1, -halfH, z1, x1, halfH, z1, x0, halfH, z0, r, g, b, alpha);
        quad(vc, m, x1, -halfH, z1, x0, -halfH, z0, x0, halfH, z0, x1, halfH, z1, r, g, b, alpha);
    }

    private static void quad(VertexConsumer vc, Matrix4f m,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4,
                             int r, int g, int b, int a) {
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a);
        vc.addVertex(m, x3, y3, z3).setColor(r, g, b, a);
        vc.addVertex(m, x4, y4, z4).setColor(r, g, b, a);
    }
}
