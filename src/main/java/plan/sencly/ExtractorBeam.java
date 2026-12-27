package plan.sencly;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Local cosmetic feedback only. No particle entities or retained target after release. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class ExtractorBeam {
    private static boolean hasHandNdc;
    private static float handNdcX;
    private static float handNdcY;

    // Only the flat pulse sprite needs a handheld grip. Separate 3-D model packs own their poses.
    @SubscribeEvent public static void pulseGrip(ModelEvent.ModifyBakingResult event) {
        var models=event.getModels();
        var id=ModelResourceLocation.inventory(ResourceLocation.parse("sencly:extractor_mk3"));
        var pulse=models.get(id);
        var grip=models.get(ModelResourceLocation.inventory(ResourceLocation.parse("sencly:extractor_mk2")));
        if(!(pulse instanceof SimpleBakedModel) || !(grip instanceof SimpleBakedModel) || pulse.isGui3d()) return;
        models.put(id,new BakedModelWrapper<BakedModel>(pulse) {
            @Override public ItemTransforms getTransforms() { return grip.getTransforms(); }
            @Override public BakedModel applyTransform(ItemDisplayContext ctx,PoseStack pose,boolean left) {
                if(!ctx.firstPerson()) return super.applyTransform(ctx,pose,left);
                getTransforms().getTransform(ctx).apply(left,pose);
                return this;
            }
        });
    }

    private static Vector4f lens(ItemStack stack) {
        // The pulse head uses its own 64px sprite. Its aperture lies farther inside the housing.
        return stack.is(FieldKit.LASER3.get()) ? new Vector4f(50f/64f,51f/64f,.5f,1f)
            : new Vector4f(BeamShape.NOZZLE_X,BeamShape.NOZZLE_Y,BeamShape.NOZZLE_Z,1f);
    }

    /**
     * Captures the exact screen-space NDC position of the held extractor's emitter nozzle every frame,
     * automatically incorporating the live model JSON display transform, 70° hand FOV, view bobbing,
     * hurt tilt, equip progress, and mouse-turn hand sway.
     */
    @SubscribeEvent public static void onRenderHand(RenderHandEvent event) {
        if(event.getHand()!=InteractionHand.MAIN_HAND) return;
        var stack=event.getItemStack();
        if(!(stack.getItem() instanceof FieldKit.Extractor)) {
            hasHandNdc=false;
            return;
        }
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if(player==null || !mc.options.getCameraType().isFirstPerson()) {
            hasHandNdc=false;
            return;
        }
        boolean right=player.getMainArm()==HumanoidArm.RIGHT;
        var ctx=right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        var model=mc.getItemRenderer().getModel(stack,mc.level,player,0);

        PoseStack ps=new PoseStack();
        ps.mulPose(RenderSystem.getModelViewMatrix());
        ps.mulPose(event.getPoseStack().last().pose());
        ps.translate((right ? 1 : -1) * 0.56f, -0.52f + event.getEquipProgress() * -0.6f, -0.72f);
        model.getTransforms().getTransform(ctx).apply(!right, ps);
        ps.translate(-0.5f, -0.5f, -0.5f);

        Vector4f clip=lens(stack);
        ps.last().pose().transform(clip);
        RenderSystem.getProjectionMatrix().transform(clip);
        if(clip.w>1e-4f) {
            handNdcX=clip.x/clip.w;
            handNdcY=clip.y/clip.w;
            hasHandNdc=true;
        }
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc=Minecraft.getInstance();
        var p=mc.player;
        var world=mc.level;
        if(p==null || world==null || mc.screen!=null || mc.getCameraEntity()!=p || !p.isAlive()
                || !p.isUsingItem() || !p.mayBuild() || p.isSpectator() || !mc.options.keyUse.isDown()) return;
        var stack=p.getUseItem();
        if(stack!=p.getMainHandItem() || !(stack.getItem() instanceof FieldKit.Extractor tool)
                || new FieldKit.Battery(stack).getEnergyStored()<tool.cost) return;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if(!(p.pick(tool.range,partial,false) instanceof BlockHitResult hit)
                || hit.getType()!=HitResult.Type.BLOCK || hit.isInside() || !world.hasChunkAt(hit.getBlockPos())) return;
        var state=world.getBlockState(hit.getBlockPos());
        var mode=LaserWork.mode(stack);
        if(mode==LaserWork.Mode.POINT) {
            if(!(state.getBlock() instanceof Industry.Deposit) && !tool.canMineOre(state)) return;
        } else if(!LaserPlot.accepts(tool,mode,state,hit.getDirection())
                && !(mode==LaserWork.Mode.GRADE && LaserPlot.cover(state))) return;
        // Match the survey HUD: keep the beam when the client has no reserve data yet.
        if(state.getBlock() instanceof Industry.Deposit && world.getBlockEntity(hit.getBlockPos()) instanceof OreCell cell
                && cell.left(Production.client,world.getGameTime())==0) return;

        Vec3 eye=p.getEyePosition(partial), impact=hit.getLocation();
        var normal=Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        Vec3 face=impact.add(normal.scale(.006));
        double distance=eye.distanceTo(impact);
        if(distance<.12) return;

        var camera=event.getCamera().getPosition();
        var pose=event.getPoseStack().last();
        Vec3 startRel;
        if(mc.options.getCameraType().isFirstPerson()) {
            float ndcX, ndcY;
            if(hasHandNdc) {
                ndcX=handNdcX;
                ndcY=handNdcY;
            } else {
                boolean right=p.getMainArm()==HumanoidArm.RIGHT;
                var ctx=right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
                var model=mc.getItemRenderer().getModel(stack,world,p,0);
                PoseStack ps=new PoseStack();
                ps.translate((right ? 1 : -1) * 0.56f, -0.52f, -0.72f);
                model.getTransforms().getTransform(ctx).apply(!right, ps);
                ps.translate(-0.5f, -0.5f, -0.5f);
                Vector4f v=lens(stack);
                ps.last().pose().transform(v);
                float aspect=(float)mc.getWindow().getWidth()/Math.max(1,mc.getWindow().getHeight());
                float tanHalf=(float)Math.tan(Math.toRadians(35.0));
                float denom=Math.max(1e-4f,-v.z);
                ndcX=v.x/(denom*aspect*tanHalf);
                ndcY=v.y/(denom*tanHalf);
            }
            float depth=(float)Math.clamp(distance*0.35, 0.08, 0.30);
            Matrix4f worldMv=new Matrix4f(event.getModelViewMatrix()).mul(pose.pose());
            startRel=BeamShape.unprojectNdc(ndcX, ndcY, depth, worldMv, event.getProjectionMatrix());
        } else {
            Vec3 muzzle=BeamShape.start(eye,impact,p.getViewYRot(partial),p.getMainArm()==HumanoidArm.RIGHT);
            if(blocked(p,eye,muzzle) || blocked(p,muzzle,face)) muzzle=eye.lerp(impact,.25);
            startRel=muzzle.subtract(camera);
        }

        var source=mc.renderBuffers().bufferSource();
        var type=RenderType.debugQuads();
        var buffer=source.getBuffer(type);
        BeamShape.emit(startRel,face.subtract(camera),normal,distance,
                p.getTicksUsingItem()+partial,tool.period,tool.width==3,
                (a,b,c,d,color)->quad(buffer,pose,a,b,c,d,color));
        source.endBatch(type);
    }

    private static boolean blocked(net.minecraft.world.entity.player.Player p,Vec3 a,Vec3 b) {
        return p.level().clip(new ClipContext(a,b,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p))
                .getType()!=HitResult.Type.MISS;
    }

    private static void quad(VertexConsumer out,PoseStack.Pose pose,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color) {
        vertex(out,pose,a,color);
        vertex(out,pose,b,color);
        vertex(out,pose,c,color);
        vertex(out,pose,d,color);
    }

    private static void vertex(VertexConsumer out,PoseStack.Pose pose,Vec3 v,int color) {
        out.addVertex(pose,(float)v.x,(float)v.y,(float)v.z).setColor(color);
    }
}
