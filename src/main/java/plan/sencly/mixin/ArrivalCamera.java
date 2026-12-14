package plan.sencly.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import plan.sencly.Opening;

/** Offset the rendered eye only. The server, base entity, collision and player look angles are unchanged. */
@Mixin(Camera.class)
abstract class ArrivalCamera {
    @Shadow protected abstract void setPosition(Vec3 location);
    @Inject(method="setup",at=@At("TAIL"))
    private void sencly$descent(BlockGetter level,Entity entity,boolean thirdPerson,boolean mirrored,float tick,CallbackInfo ci) {
        Camera camera=(Camera)(Object)this;
        if(Opening.airborne() && camera==Minecraft.getInstance().gameRenderer.getMainCamera())
            setPosition(Opening.position(camera.getPosition()));
    }
}
