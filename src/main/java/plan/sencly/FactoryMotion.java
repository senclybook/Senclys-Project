package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Arrays;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Matrix4f;
import plan.sencly.multiblock.CoreDetail;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.multiblock.MultiblockBlueprint.Role;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import static plan.sencly.MegastructureDetail.*;
import static plan.sencly.WorkshopParts.part;
import static plan.sencly.multiblock.CoreDetail.*;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class FactoryMotion implements BlockEntityRenderer<ProcessPlant> {
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerBlockEntityRenderer(ProcessMachines.TYPE.get(),ctx->new FactoryMotion());
        e.registerBlockEntityRenderer(IndustrialWorks.TYPE.get(),ctx->new Fabrication());
        e.registerBlockEntityRenderer(MatrixManufacturer.TYPE.get(),ctx->new MatrixLights());
    }

    @SubscribeEvent public static void models(net.neoforged.neoforge.client.event.ModelEvent.RegisterAdditional e){
        WorkshopShell.register(e);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){
        views.clear();
        plumes=0;
        plumeTick=Long.MIN_VALUE;
        Arrays.fill(plumeCount,0);
    }

    // One client cache per live controller. Values never retain a world or block entity.
    // FactoryShapes starts the risers on floor 3. The controller is on floor 1,
    // so row zero is two blocks above it, just above the sight glass.
    private static final int FIRST_RACK=2, ROWS=20;
    private static final WeakHashMap<BlockEntity,View> views=new WeakHashMap<>();
    private static final class View {
        long emitted=Long.MIN_VALUE, surveyed=Long.MIN_VALUE;
        Direction front;
        org.joml.Quaternionf orientation;
        AABB bounds;
        int negative,positive,sky;
        boolean clearTop;
    }
    private static View view(BlockEntity device) {
        var v=views.computeIfAbsent(device,ignored->new View());
        var state=device.getBlockState();
        var face=state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
            ?state.getValue(BlockStateProperties.HORIZONTAL_FACING):Direction.NORTH;
        if(face!=v.front) {
            v.front=face;
            v.orientation=Axis.YP.rotationDegrees(-face.toYRot());
            v.surveyed=Long.MIN_VALUE;
            v.negative=v.positive=0;
            var box=new AABB(device.getBlockPos());
            var depth=face.getOpposite();
            if(device instanceof ProcessPlant p) {
                box=switch(p.station) {
                    case "shipyard" -> box.inflate(7,5,7).expandTowards(depth.getStepX()*8,0,depth.getStepZ()*8);
                    case "mining_field" -> box.inflate(8,5,8);
                    case "chemical_reactor" -> box.inflate(3,1,3).expandTowards(0,FIRST_RACK+ROWS,0);
                    case "blast_stack" -> box.inflate(1).expandTowards(depth.getStepX()*3,10,depth.getStepZ()*3);
                    case "fusion_station" -> box.inflate(6,2,6).expandTowards(depth.getStepX()*10,8,depth.getStepZ()*10);
                    default -> p.productionHall()
                        ?box.inflate(3.5,1,3.5).expandTowards(depth.getStepX()*9,8,depth.getStepZ()*9):box.inflate(.2);
                };
            } else if(device instanceof Fabricator m && m.station==2)
                box=box.inflate(2).expandTowards(16*depth.getStepX(),3,16*depth.getStepZ());
            else if(device instanceof MatrixManufacturer)
                box=box.inflate(4,1,4).expandTowards(4*depth.getStepX(),56,4*depth.getStepZ());
            v.bounds=box;
        }
        return v;
    }

    private enum Trail { HEAT, MIST, LIGHT }
    private static final int[] plumeCount=new int[64];
    private static long plumeTick=Long.MIN_VALUE;
    private static int plumes;

    /** At most one decision per visible machine per game tick, never per display frame. */
    private static void trail(BlockEntity device,View v,Trail style) {
        var level=device.getLevel();
        if(level==null || device.isRemoved())return;
        long now=level.getGameTime();
        if(v.emitted==now)return;
        v.emitted=now;
        var mc=Minecraft.getInstance();
        var quality=mc.options.particles().get();
        if(mc.isPaused() || quality==ParticleStatus.MINIMAL)return;
        boolean low=quality==ParticleStatus.DECREASED;
        var origin=device.getBlockPos();
        int seed=origin.hashCode();
        if(Math.floorMod(now+seed,low?18:9)!=0)return;
        if(plumeTick!=now) {
            plumeTick=now;
            plumes=0;
            Arrays.fill(plumeCount,0);
        }
        int bucket=(((origin.getX()>>4)*31)^(origin.getZ()>>4))&63;
        if(plumes>=(low?4:10) || plumeCount[bucket]>=(low?1:3))return;
        var eye=mc.gameRenderer.getMainCamera().getPosition();
        if(eye.distanceToSqr(origin.getX()+.5,origin.getY()+.5,origin.getZ()+.5)>32*32)return;
        var at=origin;
        var face=style==Trail.HEAT?Direction.UP:v.front;
        if(device instanceof ProcessPlant p && (p.station.equals("blast_stack")
                ||p.station.equals("vacuum_battery"))) {
            int depth=p.station.equals("vacuum_battery")?2:3;
            int height=p.station.equals("blast_stack")?9:4;
            var flue=origin.relative(v.front.getOpposite(),depth).above(height);
            if(level.hasChunkAt(flue) && level.getBlockState(flue).is(MultiblockBlocks.KIT.get(Role.DUCT).get())) {
                at=flue;
            }
        }
        var side=MachineFx.vent(level,at,face,true);
        if(side==null)return;
        plumeCount[bucket]++;
        plumes++;
        double lateral=((now/9+seed)&1)==0?.17:-.17;
        double x=at.getX()+.5+side.getStepX()*.59+side.getStepZ()*lateral;
        double y=at.getY()+(side==Direction.UP?1.08:.80);
        double z=at.getZ()+.5+side.getStepZ()*.59-side.getStepX()*lateral;
        double dx=side.getStepX()*.013,dz=side.getStepZ()*.013;
        boolean detail=!low && eye.distanceToSqr(x,y,z)<19*19;
        switch(style) {
            case HEAT -> {
                if(lateral<0)level.addParticle(MachineFx.GOLD,x,y,z,dx,.48,dz);
                else level.addParticle(ParticleTypes.SMALL_FLAME,x,y,z,dx,.038,dz);
                if(detail)level.addParticle(ParticleTypes.SMOKE,x,y+.10,z,dx,.024,dz);
            }
            case MIST -> {
                // BUBBLE_POP is visible in dry air, unlike the underwater bubble emitter.
                level.addParticle(MachineFx.ICE,x,y,z,dx,.52,dz);
                if(detail)level.addParticle(lateral<0?ParticleTypes.BUBBLE_POP:ParticleTypes.WHITE_SMOKE,
                    x,y+.065,z,dx,.018,dz);
            }
            case LIGHT -> {
                level.addParticle(lateral<0?MachineFx.GOLD:MachineFx.ICE,x,y,z,dx,.68,dz);
                if(detail && lateral>0)level.addParticle(ParticleTypes.END_ROD,x,y+.06,z,dx,.033,dz);
            }
        }
    }

    /** Keep the original assembly-line renderer and its quantised workpiece animation. */
    private static final class Fabrication implements BlockEntityRenderer<Fabricator> {
        private final LineMotion line=new LineMotion();
        @Override public int getViewDistance(){return line.getViewDistance();}
        @Override public AABB getRenderBoundingBox(Fabricator m){return view(m).bounds;}
        @Override public void render(Fabricator m,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
            if(m.station==2) {
                line.render(m,partial,pose,buffers,light,overlay);
                return;
            }
            var state=m.getBlockState();
            if(state.getValue(WorkshopVisual.FORMED) && state.getValue(WorkshopVisual.WORKING))
                trail(m,view(m),m.station==0?Trail.HEAT:Trail.LIGHT);
        }
    }
    // Active Matrix color table: Electromagnetic, Energy, Structure, Information, Gravity, Universe
    private static final int[] MATRIX_PRIMARY = {0x3CE6F2, 0xFF6B4A, 0xFFCA58, 0xB87AFF, 0x52F2B0, 0xE6F8FF};
    private static final int[] MATRIX_CORE    = {0xDCFFFF, 0xFFE2D4, 0xFFF6D6, 0xF0DEFF, 0xDCFFF0, 0xFFFFFF};
    private static final int[] MATRIX_ACCENT  = {0x22A8F2, 0xFF9B32, 0xF28524, 0x8258FF, 0x20CC94, 0x7CE8FF};

    private static int mixRgb(int a, int b, float f) {
        float t = Mth.clamp(f, 0f, 1f);
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = (int) (ar + (br - ar) * t);
        int g = (int) (ag + (bg - ag) * t);
        int bl = (int) (ab + (bb - ab) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** Resolves primary (0), core (1), or orbital scanner accent (2) color for a Matrix Lab's active matrix mask. */
    static int matrixColor(int mask, float time, int layer) {
        int bits = mask & 0x3F;
        if (bits == 0) {
            float pulse = 0.5f + 0.5f * Mth.sin(time * 0.06f);
            if (layer == 1) return SNOW;
            if (layer == 2) return mixRgb(0xFFCA58, ORANGE_BRIGHT, pulse * 0.45f);
            return mixRgb(0x3CE6F2, 0x7CF4FF, pulse * 0.55f);
        }
        int count = Integer.bitCount(bits);
        int idx0 = 0, idx1 = 0;
        float blend = 0f;
        if (count == 1) {
            idx0 = idx1 = Integer.numberOfTrailingZeros(bits);
        } else {
            float cycle = (time / 90f) % count;
            int slot0 = (int) cycle;
            int slot1 = (slot0 + 1) % count;
            float frac = cycle - slot0;
            blend = frac > 0.72f ? (frac - 0.72f) / 0.28f : 0f;
            int seen = 0;
            for (int i = 0; i < 6; i++) {
                if ((bits & (1 << i)) == 0) continue;
                if (seen == slot0) idx0 = i;
                if (seen == slot1) idx1 = i;
                seen++;
            }
        }
        if (layer == 2 && count > 1) {
            return resolveMatrixLayer(idx1, time, 0);
        }
        int c0 = resolveMatrixLayer(idx0, time, layer);
        if (idx0 == idx1 || blend <= 1e-4f) return c0;
        return mixRgb(c0, resolveMatrixLayer(idx1, time, layer), blend);
    }

    private static int resolveMatrixLayer(int idx, float time, int layer) {
        if (idx == 5) {
            // Universe Matrix: luminous prismatic shifting glow anchored on crystalline #E6F8FF.
            float phase = (time * 0.032f) % 5f;
            int a = (int) phase;
            int b = (a + 1) % 5;
            int spectral = mixRgb(MATRIX_PRIMARY[a], MATRIX_PRIMARY[b], phase - a);
            if (layer == 1) return mixRgb(spectral, 0xFFFFFF, 0.82f);
            if (layer == 2) return mixRgb(spectral, 0xE6F8FF, 0.35f);
            return mixRgb(spectral, 0xE6F8FF, 0.62f);
        }
        return layer == 1 ? MATRIX_CORE[idx] : (layer == 2 ? MATRIX_ACCENT[idx] : MATRIX_PRIMARY[idx]);
    }

    private static final class MatrixLights implements BlockEntityRenderer<MatrixManufacturer> {
        private static final int RANGE = 128;

        @Override public int getViewDistance(){return RANGE;}
        @Override public AABB getRenderBoundingBox(MatrixManufacturer m){return view(m).bounds;}
        @Override public boolean shouldRenderOffScreen(MatrixManufacturer m){
            return !m.isRemoved() && m.getBlockState().getValue(WorkshopVisual.WORKING);
        }

        @Override public void render(MatrixManufacturer m,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
            var level = m.getLevel();
            if (level == null || m.isRemoved()) return;
            var state = m.getBlockState();
            if (!state.getValue(WorkshopVisual.WORKING)) return;
            var v = view(m);
            // The initial power-data recipe can run on the controller alone.
            trail(m, v, Trail.LIGHT);

            boolean formed = state.getValue(WorkshopVisual.FORMED);
            int tiers = formed ? Math.max(1, m.clientTiers()) : 0;
            var origin = m.getBlockPos();
            var hub = formed ? origin.relative(v.front.getOpposite(), 2) : origin;
            var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double dx = eye.x - (hub.getX() + 0.5);
            double dz = eye.z - (hub.getZ() + 0.5);
            double dy = (eye.y - (hub.getY() + (formed ? tiers * 2.0 + 12.0 : 10.0))) * 0.45;
            double dSq = dx * dx + dz * dz + dy * dy;
            CoreDetail lod = dSq < 42 * 42 ? NEAR : (dSq < 88 * 88 ? MEDIUM : (dSq < RANGE * RANGE ? DISTANT : HIDDEN));
            if (lod == HIDDEN) return;

            float time = (level.getGameTime() % 72000L) + partial;
            int mask = m.clientMatrixMask();
            boolean research = m.clientResearchMode();
            int primary = matrixColor(mask, time, 0);
            int core = matrixColor(mask, time, 1);
            int accent = matrixColor(mask, time, 2);

            float baseY = formed ? (tiers * 2.0f + 3.02f) : 1.03f;
            float bob = (formed ? 0.14f : 0.075f) * Mth.sin(time * 0.085f + (origin.hashCode() & 63) * 0.17f);
            float crystalY = baseY + (formed ? 1.15f : 0.68f) + bob;
            float crystalR = formed ? 0.44f : 0.24f;
            float haloR = formed ? 0.92f : 0.48f;
            float beamHeight = formed ? (34.0f + tiers * 2.0f) : 29.0f;

            pose.pushPose();
            try {
                pose.translate(0.5, 0.0, 0.5);
                pose.mulPose(v.orientation);
                if (formed) pose.translate(0.0, 0.0, -2.0);

                // Pass 1: Translucent outer holographic matrix crystal shell (readable even in bright daylight)
                if (lod != DISTANT) {
                    VertexConsumer plasma = buffers.getBuffer(PLASMA);
                    pose.pushPose();
                    try {
                        pose.translate(0.0, crystalY, 0.0);
                        pose.mulPose(Axis.YP.rotationDegrees(time * 2.35f));
                        pose.mulPose(Axis.XP.rotationDegrees(35.26f + 15f * Mth.sin(time * 0.042f)));
                        pose.mulPose(Axis.ZP.rotationDegrees(time * 1.10f));
                        flatBox(plasma, pose.last().pose(), 0f, 0f, 0f, crystalR, crystalR, crystalR, primary, 112);
                    } finally { pose.popPose(); }
                }

                // Pass 2: Additive emissive holographic crystal, orbital scanner halos, glass-tier energy bands & skyward beam
                VertexConsumer glow = buffers.getBuffer(LIGHT);
                if (formed && lod != DISTANT) {
                    renderGlassChamberGlow(pose.last().pose(), glow, tiers, primary, core, accent, time);
                }
                renderEmitterCradle(pose.last().pose(), glow, lod, baseY, crystalY, haloR, primary, core, accent, time);
                renderHolographicCrystal(pose, glow, lod, crystalY, crystalR, haloR, primary, core, accent, time);
                renderTelemetryBeam(pose, glow, lod, baseY, beamHeight, formed, research, primary, core, accent, time);
            } finally { pose.popPose(); }
        }

        /** Glowing matrix-tinted scan ribbons & corner resonance bars visible cleanly through each glass tier. */
        private static void renderGlassChamberGlow(Matrix4f m, VertexConsumer v, int tiers,
                                                   int primary, int core, int accent, float time) {
            for (int n = 0; n < tiers; n++) {
                float yBase = 1.0f + n * 2.0f;
                float scan = 0.22f + 0.56f * (0.5f + 0.5f * Mth.sin(time * 0.11f + n * 1.25f));
                float pulse = 0.78f + 0.22f * Mth.sin(time * 0.16f - n * 0.9f);
                int aBar = (int) (178 * pulse);
                int aCore = (int) (215 * pulse);
                // Front 3-wide glass observation bay (z = +2.525 facing outward toward controller front)
                flatBox(v, m, 0f, yBase + scan, 2.525f, 1.26f, 0.055f, 0.014f, core, aCore);
                flatBox(v, m, 0f, yBase + 0.50f, 2.520f, 1.32f, 0.22f, 0.010f, primary, (int) (82 * pulse));
                // Twin side & rear glass observation bays flanking the structural beams/bus
                for (int s = -1; s <= 1; s += 2) {
                    flatBox(v, m, s * 2.525f, yBase + scan, 1.0f, 0.014f, 0.052f, 0.38f, primary, aBar);
                    flatBox(v, m, s * 2.525f, yBase + scan, -1.0f, 0.014f, 0.052f, 0.38f, accent, aBar);
                    flatBox(v, m, s * 1.0f, yBase + scan, -2.525f, 0.38f, 0.052f, 0.014f, primary, aBar);
                }
            }
        }

        /** Optical focus collar and upward holographic cradle anchored cleanly on the lab / tower crown. */
        private static void renderEmitterCradle(Matrix4f m, VertexConsumer v, CoreDetail lod,
                                                float baseY, float crystalY, float haloR,
                                                int primary, int core, int accent, float time) {
            var c = lod == NEAR ? C24 : C12;
            float pulse = 0.84f + 0.16f * Mth.sin(time * 0.14f);
            float rBase = haloR * 0.52f;
            strip(v, m, c, rBase * 0.55f, rBase, baseY, baseY, core, (int) (205 * pulse), primary, (int) (135 * pulse));
            if (lod == DISTANT) return;
            strip(v, m, c, rBase * 0.72f, haloR * 0.86f, baseY, crystalY - 0.18f, primary, (int) (68 * pulse), accent, 0);
        }

        /** Levitating dual-axis rotating holographic matrix cube/crystal surrounded by counter-rotating orbital scanner halos. */
        private static void renderHolographicCrystal(PoseStack pose, VertexConsumer v, CoreDetail lod,
                                                     float crystalY, float r, float haloR,
                                                     int primary, int core, int accent, float time) {
            float pulse = 0.86f + 0.14f * Mth.sin(time * 0.15f);
            pose.pushPose();
            try {
                pose.translate(0.0, crystalY, 0.0);

                // 1) Outer dual-axis rotating holographic wireframe cube (12 crisp glowing matrix prism edges)
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(time * 2.35f));
                    pose.mulPose(Axis.XP.rotationDegrees(35.26f + 15f * Mth.sin(time * 0.042f)));
                    pose.mulPose(Axis.ZP.rotationDegrees(time * 1.10f));
                    var cm = pose.last().pose();
                    if (lod == DISTANT) {
                        flatBox(v, cm, 0f, 0f, 0f, r * 0.85f, r * 0.85f, r * 0.85f, primary, 185);
                        flatBox(v, cm, 0f, 0f, 0f, r * 0.45f, r * 0.45f, r * 0.45f, core, 235);
                    } else {
                        float e = r * 0.085f;
                        int edgeAlpha = (int) (225 * pulse);
                        for (int a = -1; a <= 1; a += 2) {
                            for (int b = -1; b <= 1; b += 2) {
                                flatBox(v, cm, 0f, a * r, b * r, r + e, e, e, core, edgeAlpha);
                                flatBox(v, cm, a * r, 0f, b * r, e, r + e, e, primary, edgeAlpha);
                                flatBox(v, cm, a * r, b * r, 0f, e, e, r + e, core, edgeAlpha);
                            }
                        }
                    }
                } finally { pose.popPose(); }

                // 2) Counter-rotating incandescent inner crystal core (catches selective HDR Bloom cleanly!)
                if (lod != DISTANT) {
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-time * 3.40f));
                        pose.mulPose(Axis.XP.rotationDegrees(45f));
                        pose.mulPose(Axis.ZP.rotationDegrees(45f - time * 1.6f));
                        var im = pose.last().pose();
                        float cr = r * 0.50f;
                        flatBox(v, im, 0f, 0f, 0f, cr, cr, cr, primary, (int) (185 * pulse));
                        flatBox(v, im, 0f, 0f, 0f, cr * 0.62f, cr * 0.62f, cr * 0.62f, core, (int) (245 * pulse));
                    } finally { pose.popPose(); }
                }

                // 3) Subtle counter-rotating orbital scanner halo (and outer reticle ring at NEAR LOD)
                if (lod != DISTANT) {
                    var c = lod == NEAR ? C32 : C16;
                    pose.pushPose();
                    try {
                        pose.mulPose(Axis.YP.rotationDegrees(-time * 2.15f));
                        pose.mulPose(Axis.XP.rotationDegrees(24f));
                        var hm = pose.last().pose();
                        strip(v, hm, c, haloR - 0.045f, haloR + 0.045f, 0f, 0f, accent, (int) (175 * pulse), primary, (int) (120 * pulse));
                        strip(v, hm, c, haloR, haloR, -0.025f, 0.025f, core, (int) (185 * pulse), primary, (int) (145 * pulse));
                        for (int k = 0; k < 4; k++) {
                            int idx = k * (c.count / 4);
                            segment(v, hm, c, idx, haloR - 0.12f, haloR + 0.12f, 0f, 0f, core, 235, accent, 110);
                        }
                    } finally { pose.popPose(); }

                    if (lod == NEAR) {
                        pose.pushPose();
                        try {
                            pose.mulPose(Axis.YP.rotationDegrees(time * 1.40f + 45f));
                            pose.mulPose(Axis.XP.rotationDegrees(-31f));
                            var om = pose.last().pose();
                            float r2 = haloR * 1.24f;
                            for (int k = 0; k < 2; k++) {
                                int start = k * (c.count / 2);
                                int span = c.count / 4;
                                for (int s = 0; s < span; s++) {
                                    float f = (s + 0.5f) / span;
                                    int a = (int) (155 * Mth.sin(f * Mth.PI) * pulse);
                                    segment(v, om, c, (start + s) % c.count, r2 - 0.025f, r2 + 0.025f, 0f, 0f, core, a, primary, a / 2);
                                }
                            }
                            flatBox(v, om, r2, 0f, 0f, 0.045f, 0.045f, 0.045f, core, 225);
                            flatBox(v, om, -r2, 0f, 0f, 0.045f, 0.045f, 0.045f, core, 225);
                        } finally { pose.popPose(); }
                    }
                }
            } finally { pose.popPose(); }
        }

        private static float beamFade(float y, float height) {
            float top = Mth.clamp((height - y) / (height * 0.28f), 0f, 1f);
            return top * top * (3f - 2f * top);
        }

        /** Slender skyward holographic telemetry beam with soft top taper, rising data pulse rings & telemetry motes. */
        private static void renderTelemetryBeam(PoseStack pose, VertexConsumer v, CoreDetail lod,
                                                float baseY, float height, boolean formed, boolean research,
                                                int primary, int core, int accent, float time) {
            var c = lod == NEAR ? C12 : C8;
            float rCore0 = formed ? 0.082f : 0.050f;
            float rMid0  = formed ? 0.210f : 0.124f;
            float rOut0  = formed ? 0.380f : 0.225f;

            // Twist the slender beam prism gently for crisp specular shimmer from all angles
            pose.pushPose();
            try {
                pose.translate(0.0, baseY, 0.0);
                pose.mulPose(Axis.YP.rotationDegrees(time * 0.85f));
                var m = pose.last().pose();
                int segs = lod == DISTANT ? 3 : 6;
                for (int i = 0; i < segs; i++) {
                    float f0 = i / (float) segs;
                    float f1 = (i + 1) / (float) segs;
                    float y0 = height * f0, y1 = height * f1;
                    float a0 = beamFade(y0, height), a1 = beamFade(y1, height);
                    float taper0 = 1f - 0.58f * f0 * f0;
                    float taper1 = 1f - 0.58f * f1 * f1;
                    strip(v, m, c, rCore0 * taper0, rCore0 * taper1, y0, y1, core, (int) (124 * a0), core, (int) (124 * a1));
                    strip(v, m, c, rMid0 * taper0, rMid0 * taper1, y0, y1, primary, (int) (142 * a0), primary, (int) (142 * a1));
                    if (lod != DISTANT) {
                        strip(v, m, c, rOut0 * taper0, rOut0 * taper1, y0, y1, accent, (int) (46 * a0), accent, (int) (46 * a1));
                    }
                }
            } finally { pose.popPose(); }

            if (lod == DISTANT) return;

            // Rising holographic data pulse rings climbing steadily along the skyward telemetry beam
            pose.pushPose();
            try {
                pose.translate(0.0, baseY, 0.0);
                var rm = pose.last().pose();
                int rings = research ? 7 : 5;
                float period = research ? 90f : 120f;
                for (int i = 0; i < rings; i++) {
                    float u = ((time / period) + i / (float) rings) % 1f;
                    float ry = u * height;
                    float fadeIn = Mth.clamp(u / 0.08f, 0f, 1f);
                    float alphaScale = fadeIn * beamFade(ry, height);
                    if (alphaScale <= 0.02f) continue;
                    float ringR = rMid0 * (1.28f + 0.72f * u) * (1f - 0.35f * u * u);
                    int aCore = (int) (224 * alphaScale);
                    int aEdge = (int) (152 * alphaScale);
                    strip(v, rm, c, ringR * 0.68f, ringR, ry, ry, core, aCore, primary, aEdge);
                    strip(v, rm, c, ringR * 0.56f, ringR, ry - 1.15f, ry, accent, 0, primary, (int) (78 * alphaScale));
                }

                // Delicate rising helical data motes at NEAR LOD
                if (lod == NEAR) {
                    int motes = research ? 10 : 6;
                    for (int i = 0; i < motes; i++) {
                        float u = ((time / 72f) + i / (float) motes) % 1f;
                        float my = 0.6f + u * (height - 1.2f);
                        float alphaScale = Mth.clamp(u / 0.08f, 0f, 1f) * beamFade(my, height);
                        if (alphaScale <= 0.04f) continue;
                        float angle = (u * 3.5f + i * 0.7f) * Mth.TWO_PI;
                        float mr = rMid0 * (1.15f - 0.40f * u * u);
                        float mx = mr * Mth.cos(angle), mz = mr * Mth.sin(angle);
                        flatBox(v, rm, mx, my, mz, 0.036f, 0.16f, 0.036f, i % 2 == 0 ? core : accent, (int) (205 * alphaScale));
                    }
                }
            } finally { pose.popPose(); }
        }
    }
    @Override public AABB getRenderBoundingBox(ProcessPlant plant){return view(plant).bounds;}
    @Override public int getViewDistance(){return 96;}
    private static Block steel(){return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("sencly","clean_casing"));}
    private static Block rail(){return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("sencly","dyson_casing"));}
    private static Block orange(){return MultiblockBlocks.KIT.get(Role.SERVICE).get();}
    private static Block cyan(){return MultiblockBlocks.KIT.get(Role.GUIDE).get();}
    private static Block lamp(){return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("sencly","focus_array"));}
    private static final int LIT=LightTexture.FULL_BRIGHT;
    @Override public void render(ProcessPlant plant,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var level=plant.getLevel();
        if(level==null || plant.isRemoved())return;
        var state=plant.getBlockState();
        boolean yard=plant.station.equals("shipyard");
        if(plant.design!=null && !state.getValue(WorkshopVisual.FORMED))return;
        boolean working=state.getValue(WorkshopVisual.WORKING);
        boolean dressed=plant.builtBays>0&&WorkshopShell.present(plant.station);
        if(yard?plant.yardSignal==0:!working&&!dressed)return;
        var v=view(plant);
        if(working)switch(ProcessSeries.source(plant.station)) {
            case "blast_stack","vacuum_furnace","induction_furnace","refiner","oritech:foundry_block","casting_pot" -> trail(plant,v,Trail.HEAT);
            case "chemical_reactor","fractionator","electrolyzer","reaction_plant","wash_plant" -> trail(plant,v,Trail.MIST);
            case "fusion_station","sequencer","orbital_line","lithography_array","processing_array","assembler" -> trail(plant,v,Trail.LIGHT);
        }
        long now=level.getGameTime();
        float time=(float)(now%72000)+partial;
        boolean hall=plant.productionHall();
        boolean mine=plant.station.equals("mining_field"),tower=plant.station.equals("chemical_reactor"),
            fusion=plant.station.equals("fusion_station");
        if(!yard && !mine && !fusion) {
            var p=plant.getBlockPos();
            var eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double distance=eye.distanceToSqr(p.getX()+.5,p.getY()+.5,p.getZ()+.5);
            if(distance>(dressed?64*64:tower?48*48:32*32))return;
            if(dressed){
                // The recessed controller can be in shadow while the shell stands in daylight.
                // Sample the roof once a second, retain the local block light and let the
                // world lightmap handle night, rain and dimensions without a sky.
                if(v.surveyed==Long.MIN_VALUE||now<v.surveyed||now-v.surveyed>=20){
                    int roof=switch(plant.station){
                        case "well_cluster" -> 9;
                        case "press_train" -> 6;
                        case "vacuum_battery" -> 5;
                        default -> 4;
                    };
                    var top=p.relative(v.front.getOpposite(),3).above(roof);
                    v.sky=level.hasChunkAt(top)?level.getBrightness(net.minecraft.world.level.LightLayer.SKY,top):0;
                    v.surveyed=now;
                }
                light=LightTexture.pack(LightTexture.block(light),Math.max(v.sky,LightTexture.sky(light)));
            }
            if(!hall&&(v.surveyed==Long.MIN_VALUE || now<v.surveyed || now>=v.surveyed+(tower?30:10))) {
                boolean first=v.surveyed==Long.MIN_VALUE;
                v.surveyed=now-(first?Math.floorMod(p.hashCode(),tower?30:10):0);
                if(tower)survey(plant,v);
                else v.clearTop=level.isEmptyBlock(p.above());
            }
            if(!hall&&(tower?(v.negative|v.positive)==0:!v.clearTop))return;
        }
        pose.pushPose();
        pose.translate(.5,0,.5);
        pose.mulPose(v.orientation);
        if(yard){
            pose.translate(0,0,-7);
            // The travelling bridge is seven blocks behind the recessed
            // controller. Sample the open assembly bay at the suspended jig.
            var jig=plant.getBlockPos().relative(v.front.getOpposite(),7).above(3);
            if(level.hasChunkAt(jig)){
                int air=LevelRenderer.getLightColor(level,jig);
                light=LightTexture.pack(Math.max(9,LightTexture.block(air)),LightTexture.sky(air));
            }
            dock(plant.yardSignal,time,pose,buffers,light);
        }else if(mine)excavators(time,pose,buffers,light);
        else if(fusion){
            var hub=plant.getBlockPos().relative(v.front.getOpposite(),5);
            var eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double dSq=eye.distanceToSqr(hub.getX()+.5,hub.getY()+3.5,hub.getZ()+.5);
            CoreDetail lod=dSq<36*36?NEAR:dSq<68*68?MEDIUM:dSq<96*96?DISTANT:HIDDEN;
            if(lod!=HIDDEN){
                var roof=hub.above(6);
                if(level.hasChunkAt(roof)){
                    int air=LevelRenderer.getLightColor(level,roof);
                    light=LightTexture.pack(Math.max(10,LightTexture.block(air)),LightTexture.sky(air));
                }
                fusionTorus(time,pose,buffers,light,lod);
            }
        }
        else if(tower)reflux(v,time,pose,buffers,light);
        else if(hall)WorkshopMotion.render(plant,time,pose,buffers,light,overlay,working);
        else rotor(time,pose,buffers,light);
        pose.popPose();
    }
    /** Ring Fusion Station: multi-layered glowing plasma torus (y=3.0, r=2.15) + 8 White-Orange crown clamps (y=5.15, r=2.35..3.85). */
    private static void fusionTorus(float time,PoseStack pose,MultiBufferSource buf,int light,CoreDetail lod){
        float pulse=.84f+.16f*Mth.sin(time*.11f);
        float env=.64f+.36f*Math.max(LightTexture.sky(light),Math.max(LightTexture.block(light),10))/15f;
        pose.pushPose();
        try{
            pose.translate(0f,0f,-5.0f);
            // PASS 1: 8 sculpted directional-shaded White-Orange toroidal magnetic stabilizer clamps on the upper crown
            if(lod!=DISTANT){
                var body=buf.getBuffer(SOLID);
                var baseM=pose.last().pose();
                // Continuous dark-titanium deck collector rail anchoring all 8 clamps at y=5.07
                shadedTorus(body,baseM,lod==NEAR?C32:C16,3.66f,5.07f,.14f,.065f,TITANIUM_DARK,env);
                for(int k=0;k<8;k++){
                    pose.pushPose();
                    try{
                        pose.mulPose(Axis.YP.rotationDegrees(-k*45f));
                        var cm=pose.last().pose();
                        // Outer deck anchor foot seated on the y=5.00 torus roof (r=3.55..3.88)
                        shadedBevelBox(body,cm,3.70f,5.18f,0f,.17f,.17f,.28f,.04f,TITANIUM_DARK,env);
                        shadedBox(body,cm,3.84f,5.12f,0f,.06f,.10f,.22f,SLATE,env);
                        // Inner ceramic-titanium lip resting cleanly over the y=6.00 upper crown rim (r=2.35..2.65)
                        shadedBevelBox(body,cm,2.48f,6.08f,0f,.14f,.075f,.24f,.025f,TITANIUM,env);
                        // Upper ceramic-white arched crest hood (r=2.55..3.22, y=5.94..6.16)
                        shadedTaperX(body,cm,2.90f,6.04f,0f,.34f,.12f,.27f,.14f,.30f,CERAMIC_BRIGHT,env);
                        // Sloped outer ceramic-white fairing hood sweeping smoothly down to the outer foot
                        pose.pushPose();
                        try{
                            pose.translate(3.43f,5.64f,0f);
                            pose.mulPose(Axis.ZP.rotationDegrees(-44f));
                            var hm=pose.last().pose();
                            shadedBevelBox(body,hm,0f,0f,0f,.38f,.13f,.28f,.035f,CERAMIC,env);
                            // Recessed dark-graphite diagnostic window bezel on the sloped outer face
                            shadedBox(body,hm,.02f,.125f,0f,.18f,.022f,.15f,GRAPHITE,env);
                        }finally{pose.popPose();}
                        // Safety-orange conduit manifold clamping across the arch knee & side hydraulic rails
                        shadedBevelBox(body,cm,3.18f,5.96f,0f,.14f,.13f,.34f,.028f,ORANGE,env);
                        for(int s=-1;s<=1;s+=2){
                            float z=s*.285f;
                            shadedBox(body,cm,3.18f,5.88f,z,.12f,.055f,.055f,ORANGE_DEEP,env);
                            // Dark-titanium flanking structural ribs
                            shadedBox(body,cm,3.62f,5.32f,z,.14f,.18f,.045f,TITANIUM,env);
                            if(lod==NEAR){
                                // Arched internal dark-titanium structural support ribs framing the plasma throat
                                shadedStrut(body,cm,2.56f,5.94f,s*.18f,3.16f,5.84f,s*.18f,.046f,TITANIUM_DARK,env);
                                shadedStrut(body,cm,3.16f,5.84f,s*.18f,3.64f,5.24f,s*.18f,.052f,TITANIUM,env);
                                // Safety-orange exterior hydraulic conduit pipe sweeping along the outer cheek
                                shadedStrut(body,cm,2.74f,6.04f,s*.31f,3.26f,5.92f,s*.31f,.032f,ORANGE,env);
                                shadedStrut(body,cm,3.26f,5.92f,s*.31f,3.68f,5.34f,s*.31f,.032f,ORANGE_DEEP,env);
                            }
                        }
                    }finally{pose.popPose();}
                }
            }

            // PASS 2: Multi-layered glowing toroidal plasma ring, helical swirling flux ribbons & wave-cycling diagnostics
            var vc=buf.getBuffer(LIGHT);
            Circle pc=lod==NEAR?C32:lod==MEDIUM?C24:C12;
            int sides=lod==NEAR?6:4;

            // Core toroidal plasma inside the open cavity (y=3.0, r=2.15)
            pose.pushPose();
            try{
                pose.mulPose(Axis.YP.rotationDegrees((time*1.8f)%360f));
                var pm=pose.last().pose();
                // Incandescent ice-white inner core filament
                plasmaTube(vc,pm,pc,2.15f,.088f,3.0f,sides,SNOW,(int)(235*pulse));
                // Luminous cyan plasma mantle
                plasmaTube(vc,pm,pc,2.15f,.178f,3.0f,sides,CYAN,(int)(146*pulse));
                if(lod!=DISTANT){
                    // Outer deep-blue magnetic plasma sheath
                    plasmaTube(vc,pm,pc,2.15f,.278f,3.0f,sides,DEEP_BLUE,(int)(72*pulse));
                    // 2 helical swirling plasma flux ribbons spiraling smoothly around the torus
                    int steps=lod==NEAR?96:48;
                    float hPhase=time*.095f;
                    helicalRibbon(vc,pm,2.15f,.305f,6,steps,hPhase,3.0f,.048f,ICE_WHITE,(int)(210*pulse));
                    if(lod==NEAR){
                        helicalRibbon(vc,pm,2.15f,.305f,6,steps,hPhase+Mth.PI,3.0f,.042f,CYAN,(int)(185*pulse));
                    }
                }
            }finally{pose.popPose();}

            // Upper magnetic flux ring threading cleanly through the 8 stabilizer clamp arches (y=5.48, r=3.16)
            pose.pushPose();
            try{
                pose.mulPose(Axis.YP.rotationDegrees(-(time*1.25f)%360f));
                var um=pose.last().pose();
                plasmaTube(vc,um,pc,3.16f,.046f,5.48f,4,ICE_WHITE,(int)(186*pulse));
                plasmaTube(vc,um,pc,3.16f,.102f,5.48f,4,CYAN,(int)(102*pulse));
                if(lod!=DISTANT){
                    strip(vc,um,pc,3.82f,3.92f,5.36f,5.36f,GOLD,(int)(118*pulse),AMBER,0);
                }
            }finally{pose.popPose();}

            // Glowing cyan/amber diagnostic phase strips on all 8 clamps cycling smoothly in wave order
            if(lod!=DISTANT){
                float waveIdx=(time*.14f)%8.0f;
                for(int k=0;k<8;k++){
                    float dist=Math.abs(k-waveIdx);
                    float wrap=Math.min(dist,8.0f-dist);
                    float hit=Mth.clamp(1.0f-wrap*.48f,0f,1f);
                    int stripRgb=hit>.38f?(hit>.78f?SNOW:CYAN):AMBER;
                    int alpha=(int)(108+142*hit);
                    pose.pushPose();
                    try{
                        pose.mulPose(Axis.YP.rotationDegrees(-k*45f));
                        var dm=pose.last().pose();
                        // Top crest diagnostic indicator bar cleanly proud of ceramic crest
                        flatBox(vc,dm,2.86f,6.198f,0f,.14f,.020f,.12f,stripRgb,alpha);
                        // Inward plasma throat emitter slit projecting onto the threading magnetic ring
                        flatBox(vc,dm,3.16f,5.78f,0f,.06f,.032f,.16f,hit>.38f?ICE_WHITE:GOLD,(int)(130+105*hit));
                        // Sloped exterior diagnostic phase strip recessed cleanly on the ceramic hood
                        pose.pushPose();
                        try{
                            pose.translate(3.43f,5.64f,0f);
                            pose.mulPose(Axis.ZP.rotationDegrees(-44f));
                            var hm=pose.last().pose();
                            flatBox(vc,hm,.02f,.160f,0f,.15f,.015f,.115f,stripRgb,alpha);
                            if(hit>.55f&&lod==NEAR){
                                flatBox(vc,hm,.02f,.172f,0f,.18f,.012f,.145f,CYAN,(int)(135*hit));
                            }
                        }finally{pose.popPose();}
                    }finally{pose.popPose();}
                }
            }
        }finally{pose.popPose();}
    }
    private static void excavators(float time,PoseStack pose,MultiBufferSource buf,int light){
        Minecraft mc=Minecraft.getInstance();
        Block RAIL=rail(), STEEL=steel(), ORANGE=orange(), CYAN=cyan();
        for(int i=-1;i<=1;i++){
            float y=1.89f+Mth.sin(time*.103f+i*2)*.52f;
            for(int side=-1;side<=1;side+=2){
                float z=-4+side*.56f;
                part(mc,pose,buf,RAIL,i*2,1.8f,z,.14f,2.28f,.12f,light);
                part(mc,pose,buf,ORANGE,i*2,y,z,.62f,.39f,.17f,light);
                part(mc,pose,buf,STEEL,i*2,y+.25f,z,.48f,.11f,.18f,light);
                part(mc,pose,buf,CYAN,i*2,y,z+side*.1f,.22f,.075f,.04f,LIT);
            }
            pose.pushPose();
            pose.translate(i*2,.45f,-3.42f);
            pose.mulPose(Axis.ZP.rotationDegrees(time*7));
            part(mc,pose,buf,RAIL,0,0,0,.77f,.16f,.22f,light);
            part(mc,pose,buf,STEEL,0,0,0,.12f,.7f,.16f,light);
            pose.popPose();
        }
    }
    // Tiers are server-only. Probe just the two known risers on the installed side of the
    // controller, with no chunk requests. Keep one bit per exposed row, including old caps.
    private static void survey(ProcessPlant plant,View v) {
        var level=plant.getLevel();
        var origin=plant.getBlockPos();
        var pipe=MultiblockBlocks.KIT.get(Role.PIPE_RACK).get();
        var cursor=new BlockPos.MutableBlockPos();
        for(int side=-1;side<=1;side+=2) {
            // Rotation by -yaw maps positive model X to counterclockwise in world coordinates.
            var out=side>0?v.front.getCounterClockWise():v.front.getClockWise();
            int x=origin.getX()-2*v.front.getStepX()+2*out.getStepX();
            int z=origin.getZ()-2*v.front.getStepZ()+2*out.getStepZ();
            int mask=0;
            for(int row=0;row<ROWS;row++) {
                int y=origin.getY()+FIRST_RACK+row;
                cursor.set(x,y,z);
                if(!level.hasChunkAt(cursor) || !level.getBlockState(cursor).is(pipe))break;
                cursor.move(out);
                if(level.hasChunkAt(cursor) && level.isEmptyBlock(cursor))mask|=1<<row;
            }
            if(side<0)v.negative=mask;else v.positive=mask;
        }
    }

    private static void reflux(View v,float time,PoseStack pose,MultiBufferSource buf,int light){
        var mc=Minecraft.getInstance();
        Block RAIL=rail(), CYAN=cyan(), ORANGE=orange();
        float sweep=(time%36f)/36f*3;
        for(int side=-1;side<=1;side+=2) {
            int exposed=side<0?v.negative:v.positive;
            for(int i=0;i<ROWS;) {
                if((exposed&(1<<i))==0){i++;continue;}
                int start=i;
                do {i++;} while(i<ROWS && (exposed&(1<<i))!=0);
                float low=FIRST_RACK+start,high=FIRST_RACK+i;
                // A continuous rail carries several discrete opposing pulses through the actual run.
                part(mc,pose,buf,RAIL,side*2.55f,(low+high)*.5f,-2,.104f,high-low,.29f,light);
                float phase=side==1?sweep:3f-sweep;
                for(float y=low+phase;y<high;y+=3f) {
                    float half=Math.min(.17f,Math.min(y-low,high-y));
                    if(half<.015f)continue;
                    part(mc,pose,buf,side==1?CYAN:ORANGE,
                        side*2.64f,y,-2,.08f,half*2,.185f,LIT);
                }
            }
        }
    }
    private static void rotor(float time,PoseStack pose,MultiBufferSource buf,int light){
        Minecraft mc=Minecraft.getInstance();
        Block RAIL=rail(), STEEL=steel(), CYAN=cyan();
        // The raised hub shares the recessed belt drive on the top of each machine.
        pose.translate(.20,1.008,-.19);
        pose.mulPose(Axis.YP.rotationDegrees((time*8)%360));
        for(int i=0;i<3;i++){
            part(mc,pose,buf,i==0?CYAN:STEEL,.116f,0,0,.16f,.028f,.046f,i==0?LIT:light);
            pose.mulPose(Axis.YP.rotationDegrees(120));
        }
        part(mc,pose,buf,RAIL,0,0,0,.094f,.06f,.094f,light);
    }
    private static void dock(int signal,float time,PoseStack pose,MultiBufferSource buf,int light){
        var mc=Minecraft.getInstance();
        Block RAIL=rail(), STEEL=steel(), ORANGE=orange(), CYAN=cyan(), LAMP=lamp();
        int step=signal&255,stage=step==0?-1:Math.min(6,step/18);
        boolean running=(signal&32768)!=0,complete=step==120;
        float phase=running?Mth.sin(time*.13f):0;
        for(int side=-1;side<=1;side+=2){
            part(mc,pose,buf,RAIL,.62f*side,.24f,0,.44f,.48f,4.8f,light);
            for(int k=-1;k<=1;k++){
                part(mc,pose,buf,STEEL,side*.63f,.58f,k*2,.28f,.36f,.42f,light);
                part(mc,pose,buf,ORANGE,side*.63f,.78f,k*2,.46f,.08f,.48f,light);
            }
            part(mc,pose,buf,RAIL,side*5.47f,4.35f,0,.24f,.32f,10.74f,light);
        }
        for(int i=0;i<6;i++){
            int side=i%2==0?-1:1;
            float z=5-(i/2)*5;
            boolean missing=!complete&&(signal&(1<<(8+i)))!=0;
            Block beacon=missing?Blocks.RED_CONCRETE:stage==i?ORANGE:
                stage>i?LAMP:CYAN;
            part(mc,pose,buf,beacon,side*5,1.1f,z,.78f,.15f,.78f,LIT);
            if(stage==i){
                part(mc,pose,buf,beacon,side*5,1.76f+.08f*phase,z,.12f,1.22f,.12f,LIT);
            }
        }
        boolean wet=(signal&16384)==0;
        for(int side=-1;side<=1;side+=2){
            part(mc,pose,buf,wet||complete?CYAN:Blocks.RED_CONCRETE,
                side*3,.10f,5.35f,.14f,.12f,1.3f,LIT);
        }
        if(stage>=0&&!complete){
            pose.pushPose();
            float flare=stage==6&&running?.68f+.32f*phase:0;
            TransportHull.render(pose,buf,light,stage,flare>0,flare);
            pose.popPose();
        }
        if(stage<0||complete)return; // Retract the gantry before the vessel departs.
        float z=stage>=6?-5.91f:switch(stage){
            case 0 -> 1.3f;
            case 1 -> .2f;
            case 2 -> 2.4f;
            case 3 -> -2.5f;
            case 4 -> -1.1f;
            default -> -.4f;
        }+.38f*phase;
        part(mc,pose,buf,STEEL,0,4.37f,z,10.9f,.24f,.34f,light);
        part(mc,pose,buf,RAIL,0,4.58f,z,10.98f,.12f,.16f,light);
        for(int side=-1;side<=1;side+=2){
            float x=stage==4?3f:stage==2?.42f:1f;
            x=side*(x+.22f*phase);
            float drop=stage>=0&&stage<6?.42f:.62f;
            part(mc,pose,buf,ORANGE,x,4.34f,z,.64f,.42f,.64f,light);
            part(mc,pose,buf,RAIL,x,4.18f-drop*.5f,z,.17f,drop,.17f,light);
            part(mc,pose,buf,running?LAMP:STEEL,x,4.11f-drop,z,.24f,.21f,.24f,running?LIT:light);
        }
    }
}
