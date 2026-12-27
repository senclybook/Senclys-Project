package plan.sencly;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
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
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Local cosmetic feedback only. No particle entities or retained target after release. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class ExtractorBeam {
    private static boolean hasHandNdc;
    private static float handNdcX;
    private static float handNdcY;
    private static ItemDisplayContext localArm;
    private static int activeWidth;
    private static Vector4f actorLens;

    // Only accept the local player's active arm. A second player can hold the same tool nearby.
    @SubscribeEvent public static void beginPlayer(RenderPlayerEvent.Pre event) {
        localArm=null;
        var mc=Minecraft.getInstance();
        var player=event.getEntity();
        if(player!=mc.player || mc.options.getCameraType().isFirstPerson() || !player.isUsingItem()
                || player.getUsedItemHand()!=InteractionHand.MAIN_HAND
                || !(player.getUseItem().getItem() instanceof FieldKit.Extractor tool)) return;
        activeWidth=tool.width;
        localArm=player.getMainArm()==HumanoidArm.RIGHT ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
            : ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
    }

    @SubscribeEvent public static void endPlayer(RenderPlayerEvent.Post event) { localArm=null; }

    static void captureArm(ItemDisplayContext view,PoseStack pose) {
        if(view!=localArm) return;
        localArm=null;
        // ItemRenderer centres the mesh after applyTransform. Do not mutate the shared pose.
        actorLens=BeamShape.aperture(activeWidth).sub(.5f,.5f,.5f,0).mul(pose.last().pose());
    }

    private static Vector4f lens(ItemStack stack,boolean physical) {
        if(physical && stack.getItem() instanceof FieldKit.Extractor tool) return BeamShape.aperture(tool.width);
        // Custom flat resource packs may still provide a sprite instead of a physical head.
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
        var held=model.applyTransform(ctx,ps,!right);
        ps.translate(-0.5f, -0.5f, -0.5f);

        Vector4f clip=lens(stack,held.isGui3d());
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
        var captured=actorLens;
        actorLens=null;
        localArm=null;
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
                var held=model.applyTransform(ctx,ps,!right);
                ps.translate(-0.5f, -0.5f, -0.5f);
                Vector4f v=lens(stack,held.isGui3d());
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
            if(captured!=null) {
                new Matrix4f(pose.pose()).invert().transform(captured);
                var tip=camera.add(captured.x,captured.y,captured.z);
                if(tip.distanceToSqr(eye)<9) muzzle=tip;
            }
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
