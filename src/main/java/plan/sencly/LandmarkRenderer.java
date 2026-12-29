package plan.sencly;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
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
import net.minecraft.client.renderer.RenderStateShard;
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
import static plan.sencly.multiblock.CoreDetail.*;
import static plan.sencly.multiblock.LandmarkShapes.*;

/** Only the live, moving parts use a BER. The fitted armour stays in normal chunk meshes. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class LandmarkRenderer<T extends LandmarkController> implements BlockEntityRenderer<T> {
    private static final int TEAL = 0x24e4ee, ICE = 0x63e4f7, BLUE = 0x337aff, VIOLET = 0x6852ea;
    private static final int GOLD = 0xffae38, WHITE = 0xfff7da, SNOW = 0xccfff8;
    private static final int STEEL = 0x233040, TITANIUM = 0xf4f4eb, CARBON = 0x111927, BLACK = 0x030207;
    private static final int RANGE = 192;
    private static final float HORIZON = 1.65f, CABLE_TOP = 220;
    private final boolean lift;

    private LandmarkRenderer(boolean lift) { this.lift = lift; }

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(MultiblockBlocks.ELEVATOR_TYPE.get(), ctx -> new LandmarkRenderer<>(true));
        event.registerBlockEntityRenderer(MultiblockBlocks.RING_TYPE.get(), ctx -> new LandmarkRenderer<>(false));
    }
    @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult event) { LandmarkFinish.bake(event); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) { LandmarkFinish.tick(); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { LandmarkFinish.clear(); }

    /** Only solids write depth. Coloured plasma filters the sky before the additive highlights. */
    private static final class Pass extends RenderStateShard {
        private Pass() { super("sencly_landmark", () -> {}, () -> {}); }
        private static final RenderType SOLID = create("sencly_horizon", NO_TRANSPARENCY);
        private static final RenderType PLASMA = create("sencly_disk", TRANSLUCENT_TRANSPARENCY);
        private static final RenderType LIGHT = create("sencly_field", LIGHTNING_TRANSPARENCY);
        private static RenderType create(String name, TransparencyStateShard blend) {
            return RenderType.create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                65536, false, false, RenderType.CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                .setTransparencyState(blend)
                .setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL)
                .setWriteMaskState(blend == NO_TRANSPARENCY ? COLOR_DEPTH_WRITE : COLOR_WRITE).createCompositeState(false));
        }
    }

    private static final class Circle {
        final int count;
        final float[] x, z;
        Circle(int count) {
            this.count = count;
            x = new float[count+1]; z = new float[count+1];
            for (int i = 0; i < count; i++) {
                double angle = 2*Math.PI*i/count;
                x[i] = (float)Math.cos(angle); z[i] = (float)Math.sin(angle);
            }
            x[count] = 1; z[count] = 0;
        }
    }
    private static final Circle FINE = new Circle(48), HALF = new Circle(24), COARSE = new Circle(12);
    private static Circle circle(CoreDetail detail) {
        return detail == NEAR ? FINE : detail == MEDIUM ? HALF : COARSE;
    }

    private static boolean lit(LandmarkController unit) {
        var state = unit.getBlockState();
        return !unit.isRemoved() && unit.getLevel() != null && state.getOptionalValue(WorkshopVisual.FORMED).orElse(false)
            && state.getOptionalValue(WorkshopVisual.WORKING).orElse(false);
    }

    private BlockPos centre(T be) {
        Direction front = be.getBlockState().getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.NORTH);
        return be.getBlockPos().relative(front.getOpposite(), lift ? ELEVATOR_DEPTH : RING_DEPTH);
    }

    @Override public AABB getRenderBoundingBox(T be) {
        var at = centre(be);
        return lift ? new AABB(at).inflate(16, 1, 16).expandTowards(0, CABLE_TOP, 0)
                    : new AABB(at.above(RING_Y)).inflate(18, 16, 18);
    }
    @Override public int getViewDistance() { return RANGE; }
    // The crown and the cable may be visible even if the entire controller section is off-screen.
    @Override public boolean shouldRenderOffScreen(T be) { return true; }
    private CoreDetail detail(Vec3 camera, BlockPos at) {
        double d = camera.distanceToSqr(at.getX()+.5, at.getY()+(lift ? 18.5 : RING_Y+.5), at.getZ()+.5);
        if (d < 48*48) return NEAR;
        if (d < 112*112) return MEDIUM;
        return d < RANGE*RANGE ? DISTANT : HIDDEN;
    }
    @Override public boolean shouldRender(T be, Vec3 camera) {
        if (be.isRemoved() || be.getLevel() == null) return false;
        var lod = detail(camera, centre(be));
        return lod != HIDDEN && (lit(be) || (lod != DISTANT && LandmarkFinish.sweep(be, 0) >= 0));
    }

    @Override public void render(T be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.isRemoved() || be.getLevel() == null) return;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        var at = centre(be);
        var lod = detail(camera.getPosition(), at);
        if (lod == HIDDEN) return;
        var origin = be.getBlockPos();
        float t = be.getLevel().getGameTime() % 7200L + partial;
        pose.pushPose();
        try {
            pose.translate(at.getX()-origin.getX()+.5, lift ? 0 : RING_Y+.5, at.getZ()-origin.getZ()+.5);
            float sweep = lod == DISTANT ? -1 : LandmarkFinish.sweep(be, partial);
            if (sweep >= 0) commissioning(pose.last().pose(), buffers.getBuffer(Pass.PLASMA), lod, sweep);
            if (!lit(be)) return;
            if (!lift) singularity(pose, buffers, camera, at, lod, t);
            // Local +Z points into the building. Leave camera-aligned lensing in world space.
            pose.mulPose(Axis.YP.rotationDegrees(180 - be.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot()));
            if (lift) elevator(pose, buffers, lod, t);
            if (lod != DISTANT && be.syncedModules() != 0) {
                bridges(be, pose.last().pose(), buffers.getBuffer(Pass.LIGHT), lod, t);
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

    private static void elevator(PoseStack pose, MultiBufferSource buffers, CoreDetail lod, float t) {
        if (lod == DISTANT) {
            cable(buffers.getBuffer(Pass.LIGHT), pose.last().pose(), lod, t);
            return;
        }
        var m = pose.last().pose();
        var body = buffers.getBuffer(Pass.SOLID);
        float phase = t * (Mth.TWO_PI/100), height = 16*Mth.cos(phase);
        for (int side = -1; side <= 1; side += 2) {
            float x = .84f*side, y = 17 + side*height;
            box(body,m,x,y,0,.49f,1.42f,.94f,CARBON,255);
            for (int end = -1; end <= 1; end += 2) {
                box(body,m,x,y+.81f*end,0,.56f,.42f,1.02f,TITANIUM,255);
                box(body,m,x,y+1.26f*end,0,.59f,.12f,1.07f,STEEL,255);
                box(body,m,x,y+.96f*end,0,.57f,.075f,1.03f,0xfe892d,255);
                if (lod == NEAR) {
                    box(body,m,x+.49f*end,y,0,.062f,.92f,.78f,STEEL,255);
                    box(body,m,x,y,1.02f*end,.072f,1.17f,.035f,CARBON,255);
                }
            }
        }
        var light = buffers.getBuffer(Pass.LIGHT);
        cable(light,m,lod,t);
        for (int side = -1; side <= 1; side += 2) {
            float x = .84f*side, y = 17 + side*height;
            int color = side < 0 ? TEAL : GOLD;
            box(light,m,x,17,0,.035f,17,.035f,ICE,115);
            for (int end = -1; end <= 1; end += 2) {
                box(light,m,x,y+.06f,end, .50f,.23f,.021f,color,204);
                box(light,m,x,y+1.36f*end,0,.55f,.041f,1.075f,color,158);
            }
            box(light,m,x,y,0,.55f,.18f,.96f,color,130);
            if (lod != NEAR) continue;
            pose.pushPose();
            try {
                pose.translate(x,y-1.42,0);
                float tail = .28f + 2.5f * Math.abs(Mth.sin(phase));
                var motor = pose.last().pose();
                strip(light,motor,COARSE,.4f,.06f,0,-tail,color,97,BLUE,0);
                strip(light,motor,COARSE,.23f,.045f,0,-.64f*tail,SNOW,220,color,0);
            } finally { pose.popPose(); }
        }
        docking(pose,light,lod,t);
    }

    private static float fade(float y) {
        float f = Mth.clamp((CABLE_TOP-y)/50, 0, 1);
        return f*f*(3-2*f);
    }

    private static void cable(VertexConsumer v, Matrix4f m, CoreDetail lod, float t) {
        // A white conductor and cyan sheath remain legible at the far LOD.
        var c = lod == NEAR ? HALF : COARSE;
        float last = -.75f;
        for (int i = 0; i <= 8; i++) {
            float y = CABLE_TOP - 50 + i*6.25f, a = fade(last), b = fade(y);
            strip(v,m,c,.14f,.14f,last,y,SNOW,(int)(185*a),SNOW,(int)(185*b));
            strip(v,m,c,.34f,.34f,last,y,TEAL,(int)(60*a),TEAL,(int)(60*b));
            if (lod == NEAR) strip(v,m,c,.50f,.50f,last,y,BLUE,(int)(18*a),BLUE,(int)(18*b));
            last = y;
        }
        if (lod == DISTANT) return;
        int turns = lod == NEAR ? 288 : 144;
        for (int strand = -1; strand <= 1; strand += 2) {
            float px = 0, py = 0, pz = 0;
            int color = strand < 0 ? ICE : TEAL;
            for (int i = 0; i <= turns; i++) {
                float y = CABLE_TOP*i/turns;
                float theta = strand * (y/18f-t/120f) * Mth.TWO_PI + strand*1.2f;
                float r = .32f + Mth.clamp((y-31)/8,0,1)*.66f;
                float x = r*Mth.cos(theta), z = r*Mth.sin(theta);
                if (i > 0) {
                    int a = (int)(177*fade(py)), b = (int)(177*fade(y));
                    ribbon(v,m,px,py,pz,x,y,z,.072f,0,0,color,a,b);
                    ribbon(v,m,px,py,pz,x,y,z,0,0,.072f,color,a,b);
                }
                px = x; py = y; pz = z;
            }
        }
        for (float y = (t%60)*14/60; y < CABLE_TOP; y += 14) {
            float r = y < 33 ? .50f : 1.35f;
            int alpha = (int)(177 * fade(y));
            strip(v,m,c,r-.19f,r,y,y,WHITE,alpha,TEAL,alpha);
            strip(v,m,c,r*.56f,r,y-.81f,y,BLUE,0,TEAL,alpha/2);
        }
    }

    private static void docking(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        var c = circle(lod);
        pose.pushPose();
        try {
            pose.translate(0,35.5,0);
            pose.mulPose(Axis.YP.rotationDegrees(t*.3f));
            var m = pose.last().pose();
            torus(v,m,c,10.6f,.086f,.105f,TEAL,94);
            strip(v,m,c,10.7f,11.13f,0,0,ICE,74,BLUE,0);
            for (int i = 0; i < c.count; i += c.count/8) {
                segment(v,m,c,i,10.18f,10.64f,0,0,ICE,145,SNOW,222);
                box(v,m,c.x[i]*10.6f,0,c.z[i]*10.6f,.14f,.34f,.14f,WHITE,207);
                if (i % (c.count/4) == 0) {
                    // Cardinal white-orange approach pylons on the orbital docking crown
                    box(v,m,c.x[i]*10.95f,.42f,c.z[i]*10.95f,.24f,.55f,.24f,0xfe892d,195);
                    box(v,m,c.x[i]*10.95f,.98f,c.z[i]*10.95f,.16f,.12f,.16f,SNOW,235);
                }
            }
            // Four short, tapered curtains sweep the outside of the docking ledge.
            for (int k = 0; k < 4; k++) for (int i = 0; i < c.count/12; i++) {
                int n = k*c.count/4 + i;
                segment(v,m,c,n,10.48f,10.14f,0,-4.6f,ICE,79,BLUE,0);
            }
            pose.mulPose(Axis.YP.rotationDegrees(-t*.8f));
            m = pose.last().pose();
            torus(v,m,c,6.6f,.072f,.064f,GOLD,105);
            for (int i = 0; i < c.count; i += 2)
                segment(v,m,c,i,6.2f,6.55f,0,0,WHITE,45,GOLD,189);
        } finally { pose.popPose(); }
    }


    private static void singularity(PoseStack pose, MultiBufferSource buffers, Camera camera, BlockPos at,
                                    CoreDetail lod, float t) {
        var body = buffers.getBuffer(Pass.SOLID);
        // A uniform depth-writing horizon. Never add a UV seam or a lit pole.
        int bands = lod == DISTANT ? 8 : 16;
        var sphere = lod == DISTANT ? COARSE : HALF;
        for (int j = 0; j < bands; j++) {
            float a = Mth.PI*(j/(float)bands-.5f), b = a + Mth.PI/bands;
            strip(body,pose.last().pose(),sphere,HORIZON*Mth.cos(a),HORIZON*Mth.cos(b),
                HORIZON*Mth.sin(a),HORIZON*Mth.sin(b),BLACK,255,BLACK,255);
        }
        if (lod != DISTANT) gimbals(pose,body,lod,t,false);
        var plasma = buffers.getBuffer(Pass.PLASMA);
        pose.pushPose();
        try {
            pose.mulPose(Axis.XP.rotationDegrees(16));
            disk(pose,plasma,lod,t);
        } finally { pose.popPose(); }
        // The lensed light wraps around the projected horizon, even over a bright foreground band.
        lens(pose,plasma,camera,at,lod,t);
        var glow = buffers.getBuffer(Pass.LIGHT);
        pose.pushPose();
        try {
            pose.mulPose(Axis.XP.rotationDegrees(16));
            jets(glow,pose.last().pose(),lod,t);
        } finally { pose.popPose(); }
        if (lod != DISTANT) {
            gimbals(pose,glow,lod,t,true);
            focus(pose,glow,lod,t);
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
            Circle c = lod == DISTANT ? HALF : circle(lod);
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
    private static final int[] PLASMA = {WHITE,0xffdc87,GOLD,0x71e0ff,0x7266ff,0x4430cf};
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
                strip(v,m,c,r,s,0,0,PLASMA[k],OPACITY[k],PLASMA[k+1],OPACITY[k+1]);
                // Raised hot rims and tapered streaks make the disk readable edge-on.
                float thickness = .06f + k*.021f;
                strip(v,m,c,r,r,-thickness,thickness,PLASMA[k],52,PLASMA[k],64);
                if (lod == NEAR) {
                    strip(v,m,c,r,s,thickness*.6f,0,PLASMA[k],34,PLASMA[k+1],0);
                    strip(v,m,c,r,s,-thickness*.6f,0,PLASMA[k],34,PLASMA[k+1],0);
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
        var c = lod == NEAR ? HALF : COARSE;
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
                box(v,m,radius*Mth.cos(angle),pole*(1.84f+f*11),radius*Mth.sin(angle),
                    .047f,.115f,.047f,i%3 == 0 ? SNOW : ICE,(int)(219*(1-f*f)));
            }
        }
    }

    private static final float[] RADII = {5.8f,6.8f,7.9f};
    private static final float[] TILTS = {38,-54,76};
    private static void gimbals(PoseStack pose, VertexConsumer v, CoreDetail lod, float t, boolean emissive) {
        var c = circle(lod);
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            try {
                float r = RADII[i];
                int rgb = i == 1 ? GOLD : i == 2 ? TEAL : ICE;
                pose.mulPose(Axis.YP.rotationDegrees(i*60 + t*(i == 1 ? -.2f : .15f)));
                pose.mulPose(Axis.XP.rotationDegrees(TILTS[i]));
                pose.mulPose(Axis.YP.rotationDegrees(t*(i == 1 ? -.75f : .55f)));
                var m = pose.last().pose();
                if (!emissive) {
                    torus(v,m,c,r,.10f,.104f,i == 1 ? 0x3b302d : STEEL,255);
                    // White-Orange Aerospace stabilizer collars & orange clamp ribs on our original gimbals
                    if (lod == NEAR) {
                        for (int k = 0; k < c.count; k += c.count/6) {
                            float cx = c.x[k]*r, cz = c.z[k]*r;
                            box(v,m,cx,0,cz,.19f,.18f,.19f,TITANIUM,255);
                            box(v,m,cx,0,cz,.22f,.065f,.22f,0xfe892d,255);
                        }
                    }
                    continue;
                }
                strip(v,m,c,r+.11f,r+.11f,-.068f,.068f,rgb,186,rgb,226);
                strip(v,m,c,r-.11f,r-.11f,-.052f,.052f,rgb,144,rgb,182);
                for (int side = -1; side <= 1; side += 2) {
                    float y = side*.112f;
                    strip(v,m,c,r-.092f,r+.092f,y,y,rgb,102,rgb,178);
                    for (int k = 0; k < c.count; k += c.count/6)
                        segment(v,m,c,k,r-.27f,r+.27f,y,y,WHITE,185,rgb,112);
                }
            } finally { pose.popPose(); }
        }
        // Subtle outer translucent cyan gravitational containment wireframe arcs around our singularity chamber
        if (emissive && lod == NEAR) {
            float pulse = .78f + .22f * Mth.sin(t * Mth.TWO_PI / 90f);
            for (int arc = 0; arc < 2; arc++) {
                pose.pushPose();
                try {
                    pose.mulPose(Axis.YP.rotationDegrees(arc * 90f + t * (arc == 0 ? .18f : -.14f)));
                    pose.mulPose(Axis.XP.rotationDegrees(arc == 0 ? 64f : -64f));
                    var m = pose.last().pose();
                    float wr = 8.85f + arc * .45f;
                    strip(v,m,c,wr-.032f,wr+.032f,0,0,ICE,(int)(96*pulse),TEAL,(int)(42*pulse));
                    strip(v,m,c,wr,wr,-.032f,.032f,TEAL,(int)(84*pulse),ICE,(int)(84*pulse));
                    for (int k = 0; k < c.count; k += c.count/8)
                        segment(v,m,c,k,wr-.22f,wr+.22f,0,0,SNOW,(int)(140*pulse),TEAL,(int)(45*pulse));
                } finally { pose.popPose(); }
            }
        }
    }

    private static void focus(PoseStack pose, VertexConsumer v, CoreDetail lod, float t) {
        pose.pushPose();
        try {
            for (int axis = 0; axis < 4; axis++) {
                var m = pose.last().pose();
                int color = axis%2 == 0 ? TEAL : GOLD;
                ribbon(v,m,7.58f,0,0,1.88f,0,0,0,.047f,0,color,181,110);
                ribbon(v,m,7.58f,0,0,1.88f,0,0,0,0,.047f,color,181,110);
                box(v,m,7.49f,0,0,.08f,.28f,.28f,color,166);
                if (lod == NEAR) for (int j = 0; j < 5; j++) {
                    float u = (t/36 + axis*.17f+j*.2f)%1;
                    box(v,m,7.48f-5.53f*u,0,0,.17f,.083f,.083f,WHITE,(int)(195*(1-u)));
                }
                pose.mulPose(Axis.YP.rotationDegrees(90));
            }
        } finally { pose.popPose(); }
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
                        if (k >= 0 && k < 1) box(v,m,Mth.lerp(k,px,bx),Mth.lerp(k,py,by),
                            Mth.lerp(k,pz,bz),.135f,.135f,.135f,SNOW,214);
                    }
                    px = bx; py = by; pz = bz;
                }
            }
            box(v,m,x,y,z,.29f,.14f,.29f,color,148);
        }
    }


    // Each radial strip shares its endpoints with its neighbours. A single pass is
    // visible from both sides, including inside the station and below the equator.
    private static void strip(VertexConsumer v, Matrix4f m, Circle c, float inner, float outer,
                              float y0, float y1, int from, int a, int to, int b) {
        for (int i = 0; i < c.count; i++)
            segment(v,m,c,i,inner,outer,y0,y1,from,a,to,b);
    }
    private static void segment(VertexConsumer v, Matrix4f m, Circle c, int i, float r, float s,
                                float y, float h, int from, int a, int to, int b) {
        vertex(v,m,c.x[i]*r,y,c.z[i]*r,from,a);
        vertex(v,m,c.x[i]*s,h,c.z[i]*s,to,b);
        vertex(v,m,c.x[i+1]*s,h,c.z[i+1]*s,to,b);
        vertex(v,m,c.x[i+1]*r,y,c.z[i+1]*r,from,a);
    }

    /** Rectangular tube with top, bottom and two vertical walls. */
    private static void torus(VertexConsumer v, Matrix4f m, Circle c, float r, float w, float h, int rgb, int a) {
        strip(v,m,c,r-w,r+w,h,h,rgb,a,rgb,a);
        strip(v,m,c,r-w,r+w,-h,-h,rgb,a,rgb,a);
        strip(v,m,c,r+w,r+w,-h,h,rgb,a,rgb,a);
        strip(v,m,c,r-w,r-w,-h,h,rgb,a,rgb,a);
    }

    private static void ribbon(VertexConsumer v, Matrix4f m, float ax,float ay,float az, float bx,float by,float bz,
                               float dx,float dy,float dz,int rgb,int a,int b) {
        vertex(v,m,ax-dx,ay-dy,az-dz,rgb,a);
        vertex(v,m,ax+dx,ay+dy,az+dz,rgb,a);
        vertex(v,m,bx+dx,by+dy,bz+dz,rgb,b);
        vertex(v,m,bx-dx,by-dy,bz-dz,rgb,b);
    }
    private static void vertex(VertexConsumer v, Matrix4f m, float x,float y,float z,int color,int alpha) {
        v.addVertex(m,x,y,z).setColor(alpha << 24 | color);
    }
    private static void box(VertexConsumer v, Matrix4f m, float x, float y, float z,
                            float w, float h, float d, int color, int alpha) {
        float a = x-w, b = x+w, c = y-h, e = y+h, f = z-d, g = z+d;
        ribbon(v,m,x,c,g,x,e,g,w,0,0,color,alpha,alpha);
        ribbon(v,m,x,c,f,x,e,f,w,0,0,color,alpha,alpha);
        ribbon(v,m,a,e,z,b,e,z,0,0,d,color,alpha,alpha);
        ribbon(v,m,a,c,z,b,c,z,0,0,d,color,alpha,alpha);
        ribbon(v,m,b,c,z,b,e,z,0,0,d,color,alpha,alpha);
        ribbon(v,m,a,c,z,a,e,z,0,0,d,color,alpha,alpha);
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
