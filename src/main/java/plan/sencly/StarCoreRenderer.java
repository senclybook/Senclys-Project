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
import static plan.sencly.multiblock.CoreDetail.*;

/** Renders the glowing 3D miniature star and dual magnetic containment rings inside a formed Artificial Star reactor. */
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
            ? new AABB(chamber(star)).inflate(ORBIT_RADIUS,1.1,ORBIT_RADIUS)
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
        float t = active ? clock(unit, partial) : 0;
        float wave = Mth.sin(t * (Mth.TWO_PI / 60));
        float pulse = active ? 1.0f + .065f * wave : .62f;

        pose.pushPose();
        move(pose,unit.getBlockPos(),center);

        // The completed housing has open viewing ports on all four sides.
        // Rotate the plasma, keeping the silhouette round from every port.
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(18));
        pose.mulPose(Axis.YP.rotationDegrees(t * 1.45f));
        var shell = detail == NEAR ? Photosphere.CLOSE : detail == MEDIUM ? Photosphere.MID : Photosphere.FAR;
        shell.draw(buffer.getBuffer(Photosphere.SURFACE), pose.last(), .81f * pulse, active);
        pose.popPose();
        if (detail == DISTANT) {
            pose.popPose();
            return;
        }
        VertexConsumer vc = buffer.getBuffer(RenderType.lightning());
        if (active && detail == NEAR) {
            // The central optical injector is solid. Echo the pulse on its front lens
            // while keeping the 3D core depth-tested behind the real viewing windows.
            var lens=unit.getBlockPos().above(STAR_Y);
            if(unit.getLevel().getBlockState(lens).is(IndustrialWorks.FOCUS_ARRAY.get())){
                pose.pushPose();
                pose.translate(lens.getX()-center.getX(),0,lens.getZ()-center.getZ());
                faceRing(vc,pose,Direction.valueOf(star.front.name()),t*2,.24f+.025f*wave,255,175,62);
                pose.popPose();
            }
            pose.pushPose();
            pose.mulPose(Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
            pose.mulPose(Axis.ZP.rotationDegrees(t*.45f));
            corona(vc,pose.last().pose(),wave);
            pose.popPose();
        }

        // At eye level the solid field coils hide the central chamber. Keep the blue
        // confinement band just clear of their corners, and the amber ring inside.
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(t * .75f));
        pose.mulPose(Axis.XP.rotationDegrees(active?ORBIT_TILT:26f));
        float outerR = active ? ORBIT_RADIUS : 1.32f;
        drawRing(vc, pose.last().pose(), detail, outerR, .052f, 45, 204, 255, active ? 158 : 55);
        // 4 White-Orange Aerospace field-stabilizer emitter nodes riding on the outer confinement band
        if (detail == NEAR && active) {
            var m = pose.last().pose();
            for (int k = 0; k < 4; k++) {
                float a = k * Mth.HALF_PI;
                float nx = Mth.cos(a) * outerR, nz = Mth.sin(a) * outerR;
                pose.pushPose();
                pose.translate(nx, 0, nz);
                drawCube(vc, pose.last().pose(), .085f, 255, 148, 42, 210);
                drawCube(vc, pose.last().pose(), .048f, 225, 252, 255, 240);
                pose.popPose();
            }
        }
        pose.popPose();

        if (detail == NEAR) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-t * 1.6f));
            pose.mulPose(Axis.ZP.rotationDegrees(32f));
            drawRing(vc, pose.last().pose(), detail, 1.18f, 0.065f, 255, 200, 95, active ? 178 : 45);
            pose.popPose();

            if (active) {
                // Counter-tilted translucent cyan meridian magnetic containment arc inside the 9x9x9 chamber
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(t * 1.15f + 45f));
                pose.mulPose(Axis.XP.rotationDegrees(-58f));
                drawRing(vc, pose.last().pose(), detail, 1.44f, 0.032f, 118, 242, 255, (int)(112 + 26 * wave));
                pose.popPose();
            }
        }

        pose.popPose();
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

    private static void corona(VertexConsumer vc, Matrix4f m, float wave) {
        // The longer fins pulse in counterphase with the main rim.
        for (int i=0;i<NEAR.segments;i++) {
            int j=i+1;
            float r=1.16f + .11f*wave + (i%3==0 ? .16f-.18f*wave : 0);
            vc.addVertex(m,.67f*NEAR.x(i),.67f*NEAR.z(i),0).setColor(255,186,74,167);
            vc.addVertex(m,r*NEAR.x(i),r*NEAR.z(i),0).setColor(255,92,18,0);
            vc.addVertex(m,r*NEAR.x(j),r*NEAR.z(j),0).setColor(255,92,18,0);
            vc.addVertex(m,.67f*NEAR.x(j),.67f*NEAR.z(j),0).setColor(255,186,74,167);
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
