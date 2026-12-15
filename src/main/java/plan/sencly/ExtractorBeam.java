package plan.sencly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Local cosmetic feedback only. No particle entities or retained target after release. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class ExtractorBeam {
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
        if(!(state.getBlock() instanceof Industry.Deposit) && !tool.isCorrectToolForDrops(stack,state)) return;
        // Match the survey HUD: keep the beam when the client has no reserve data yet.
        if(state.getBlock() instanceof Industry.Deposit && world.getBlockEntity(hit.getBlockPos()) instanceof OreCell cell
                && cell.left(Production.client,world.getGameTime())==0) return;

        Vec3 eye=p.getEyePosition(partial), impact=hit.getLocation();
        var normal=Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        Vec3 face=impact.add(normal.scale(.006));
        double distance=eye.distanceTo(impact);
        if(distance<.12) return;
        Vec3 muzzle=BeamShape.start(eye,impact,p.getViewYRot(partial),p.getMainArm()==HumanoidArm.RIGHT);
        // At a corner the hand can be behind a wall even though the crosshair is clear.
        if(blocked(p,eye,muzzle) || blocked(p,muzzle,face)) muzzle=eye.lerp(impact,.25);
        var camera=event.getCamera().getPosition();
        var source=mc.renderBuffers().bufferSource();
        var type=RenderType.debugQuads();
        var buffer=source.getBuffer(type);
        var pose=event.getPoseStack().last();
        BeamShape.emit(muzzle.subtract(camera),face.subtract(camera),normal,distance,
                p.getTicksUsingItem()+partial,tool.period,tool.range>16,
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
