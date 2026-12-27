package plan.sencly.stellaris.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import plan.sencly.stellaris.StarshipEntity;

/** NeoForge exposes zoom, but not vertical framing. Lift the chase view after the vanilla zoom sweep.
 * Camera-local up keeps the hull below the reticle during a vertical climb as well as in level flight. */
@Mixin(Camera.class)
abstract class ShipCameraMixin {
    @ModifyVariable(method="move(FFF)V", at=@At("HEAD"), argsOnly=true, ordinal=1)
    private float sencly$frameHull(float original, float back, float up, float side) {
        Camera camera = (Camera)(Object)this;
        if (!camera.isDetached() || back >= -4.7f || up != 0 || side != 0) return original;
        var game = Minecraft.getInstance();
        if (game.player == null || game.player != camera.getEntity()
                || game.options.getCameraType() != CameraType.THIRD_PERSON_BACK
                || !(game.player.getVehicle() instanceof StarshipEntity)) return original;

        float lift = 3.18f * Mth.clamp((-back - 4.7f) / 8.9f, 0, 1);
        var eye = camera.getPosition();
        var aft = eye.add(new Vec3(camera.getLookVector()).scale(back));
        var vertical = new Vec3(camera.getUpVector());
        var top = aft.add(vertical.scale(lift + .22));
        var world = game.player.level();
        var ceiling = world.clip(new ClipContext(aft, top, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, game.player));
        if (ceiling.getType() != HitResult.Type.MISS) {
            lift = Math.max(0, (float)aft.distanceTo(ceiling.getLocation()) - .22f);
        }
        // A beam between ship and camera should never hide the hull behind a wall.
        var line = world.clip(new ClipContext(eye, aft.add(vertical.scale(lift)),
                ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, game.player));
        return line.getType() == HitResult.Type.MISS ? lift : original;
    }
}
