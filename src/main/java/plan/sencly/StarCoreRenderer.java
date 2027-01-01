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

/**
 * Renders the monumental 72×48 Artificial Star Confinement Matrix, elevated 13.2-block miniature star,
 * Plasma Power Siphon Column, physical chamber Plasma Siphon Receiver, and monumental Interstellar &
 * Planetary Logistics Tower superstructures.
 */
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
        return distanceSq(p.getX() + .5, p.getY() + .5, p.getZ() + .5);
    }

    private static double distanceSq(double x, double y, double z) {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z);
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
            ? new AABB(chamber(star)).inflate(34, 6, 34).expandTowards(0, 76, 0)
            : new AABB(unit.getBlockPos());
    }

    @Override
    public int getViewDistance() {
        return StarArchitecture.STAR_VIEW_DISTANCE;
    }

    @Override
    public boolean shouldRenderOffScreen(Substation.Unit unit) {
        return unit instanceof Substation.StarUnit star && star.formed;
    }

    @Override
    public void render(Substation.Unit unit, float partial, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        if (!(unit instanceof Substation.StarUnit star) || !star.formed || unit.getLevel() == null) return;
        var origin = unit.getBlockPos();
        var center = chamber(star);
        CoreDetail detail = StarArchitecture.starLod(
            distanceSq(center.getX() + 0.5, origin.getY() + StarArchitecture.STAR_CORE_Y * 0.55, center.getZ() + 0.5));
        if (detail == HIDDEN || !unit.getLevel().hasChunkAt(center)) return;
        // Fuel can be present while the reactor is paused or its buffer is full.
        // The casing also lights up when the bus drains stored FE with the reactor stopped.
        boolean active = star.clientActive;
        float t = active ? clock(unit, partial) : 0f;
        float wave = Mth.sin(t * (Mth.TWO_PI / 60f));
        float pulse = active ? 1.0f + .042f * wave : 1.0f;

        pose.pushPose();
        try {
            // Architectural anchor at horizontal center (chamber.x + 0.5, unit.y, chamber.z + 0.5)
            pose.translate(center.getX() - origin.getX() + 0.5, 0.0, center.getZ() - origin.getZ() + 0.5);

            // PASS 1: Monumental 72x48 block-atlas White-Orange Confinement Matrix (rendered whenever formed!)
            StarArchitecture.renderArtificialStarSolid(pose, buffer, detail, t, active);

            // PASS 2: Depth-writing opaque photospheres — elevated colossal star (y=38, r=6.6) & physical chamber siphon receiver (y=3.5)
            pose.pushPose();
            try {
                pose.translate(0.0, StarArchitecture.STAR_CORE_Y, 0.0);
                pose.mulPose(Axis.ZP.rotationDegrees(18f));
                pose.mulPose(Axis.YP.rotationDegrees(t * 0.95f));
                var giantShell = detail == NEAR ? Photosphere.GIANT : detail == MEDIUM ? Photosphere.CLOSE : Photosphere.MID;
                float starR = active ? StarArchitecture.STAR_PHOTOSPHERE_R * pulse : StarArchitecture.STAR_DORMANT_R;
                giantShell.draw(buffer.getBuffer(Photosphere.SURFACE), pose.last(), starR, active);
            } finally { pose.popPose(); }

            if (detail != DISTANT) {
                pose.pushPose();
                try {
                    pose.translate(0.0, STAR_Y + 0.5, 0.0);
                    pose.mulPose(Axis.ZP.rotationDegrees(-14f));
                    pose.mulPose(Axis.YP.rotationDegrees(t * 2.15f));
                    float recvR = active ? 0.58f * (1.0f + 0.065f * wave) : 0.38f;
                    Photosphere.MID.draw(buffer.getBuffer(Photosphere.SURFACE), pose.last(), recvR, active);
                } finally { pose.popPose(); }
            }

            // PASS 3: Additive stellar & plasma FX — giant corona, 6 prominences, 3 collector rings, arch lances & Plasma Siphon Column
            StarArchitecture.renderArtificialStarGlow(pose, buffer, detail, t, active, wave, pulse);

            // Physical 9x9x9 core interior Plasma Siphon Receiver rings + front optical lens echo
            if (detail != DISTANT) {
                VertexConsumer vc = buffer.getBuffer(LIGHT);
                pose.pushPose();
                try {
                    pose.translate(0.0, STAR_Y + 0.5, 0.0);
                    if (active && detail == NEAR) {
                        var lens = origin.above(STAR_Y);
                        if (unit.getLevel().getBlockState(lens).is(IndustrialWorks.FOCUS_ARRAY.get())) {
                            pose.pushPose();
                            pose.translate(lens.getX() - center.getX(), 0, lens.getZ() - center.getZ());
                            faceRing(vc, pose, Direction.valueOf(star.front.name()), t * 2f, .24f + .025f * wave, 255, 175, 62);
                            pose.popPose();
                        }
                    }
                    geodesicContainment(pose, vc, detail, active, wave, t);
                } finally { pose.popPose(); }
            }
        } finally { pose.popPose(); }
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

    /** Monumental superstructures & active dispatch beacons for Interstellar and Planetary Logistics Towers. */
    private static final class DispatchBeacon implements BlockEntityRenderer<LogisticsTower.TowerBE> {
        private static BlockPos horizontalCenter(LogisticsTower.TowerBE tower) {
            var facing = tower.getBlockState().getValue(LogisticsTower.TowerBlock.FACING);
            int depth = tower.isInterstellar() ? PORT_DEPTH : StarArchitecture.PLANETARY_DEPTH;
            return tower.getBlockPos().relative(facing.getOpposite(), depth);
        }

        @Override
        public int getViewDistance() {
            return StarArchitecture.PORT_VIEW_DISTANCE;
        }

        @Override
        public boolean shouldRenderOffScreen(LogisticsTower.TowerBE tower) {
            return tower.getBlockState().getOptionalValue(WorkshopVisual.FORMED).orElse(false);
        }

        @Override
        public AABB getRenderBoundingBox(LogisticsTower.TowerBE tower) {
            if (!tower.getBlockState().getOptionalValue(WorkshopVisual.FORMED).orElse(false)) {
                return new AABB(tower.getBlockPos());
            }
            var center = horizontalCenter(tower);
            return tower.isInterstellar()
                ? new AABB(center).inflate(20, 4, 20).expandTowards(0, 152, 0)
                : new AABB(center).inflate(8, 2, 8).expandTowards(0, 58, 0);
        }

        @Override
        public void render(LogisticsTower.TowerBE tower, float partial, PoseStack pose,
                           MultiBufferSource buffer, int light, int overlay) {
            var world = tower.getLevel();
            var state = tower.getBlockState();
            if (world == null || !state.getValue(WorkshopVisual.FORMED)) return;
            boolean interstellar = tower.isInterstellar();
            var origin = tower.getBlockPos();
            var center = horizontalCenter(tower);
            var guide = center.above(interstellar ? PORT_Y : StarArchitecture.PLANETARY_GUIDE_Y);
            if (!world.hasChunkAt(guide) || !world.getBlockState(guide).is(MultiblockBlocks.KIT.get(Role.GUIDE).get())) return;
            CoreDetail lod = StarArchitecture.portLod(
                distanceSq(center.getX() + 0.5, origin.getY() + (interstellar ? 36.0 : 18.0), center.getZ() + 0.5));
            if (lod == HIDDEN) return;
            boolean working = state.getValue(WorkshopVisual.WORKING);
            float t = working ? clock(tower, partial) : 0f;
            var facing = state.getValue(LogisticsTower.TowerBlock.FACING);

            pose.pushPose();
            try {
                pose.translate(center.getX() - origin.getX() + 0.5, 0.0, center.getZ() - origin.getZ() + 0.5);
                pose.mulPose(Axis.YP.rotationDegrees(180f - facing.toYRot()));
                if (interstellar) {
                    StarArchitecture.renderInterstellarTower(pose, buffer, lod, t, working);
                } else {
                    StarArchitecture.renderPlanetaryTower(pose, buffer, lod, t, working);
                }
            } finally { pose.popPose(); }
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
        static final Photosphere GIANT = new Photosphere(40, 24);
        static final Photosphere CLOSE = new Photosphere(32, 20);
        static final Photosphere MID = new Photosphere(24, 16);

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
        // Small indicator crystals on the reaction cell.
        quad(vc, m, -r, -r, r, r, -r, r, r, r, r, -r, r, r, red, green, blue, alpha);
        quad(vc, m, r, -r, -r, -r, -r, -r, -r, r, -r, r, r, -r, red, green, blue, alpha);
        quad(vc, m, -r, r, -r, -r, r, r, r, r, r, r, r, -r, red, green, blue, alpha);
        quad(vc, m, -r, -r, r, -r, -r, -r, r, -r, -r, r, -r, r, red, green, blue, alpha);
        quad(vc, m, r, -r, r, r, -r, -r, r, r, -r, r, r, r, red, green, blue, alpha);
        quad(vc, m, -r, -r, -r, -r, -r, r, -r, r, r, -r, r, -r, red, green, blue, alpha);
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
