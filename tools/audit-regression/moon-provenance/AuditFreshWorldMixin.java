package plan.sencly.stellaris.auditmixin;

import plan.sencly.stellaris.AuditFreshWorldProvenance;

import com.mojang.serialization.Lifecycle;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.PrimaryLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PrimaryLevelData.class)
abstract class AuditFreshWorldMixin implements AuditFreshWorldProvenance {
    @Unique private boolean senclyAudit$constructedFromNewSettings;

    @Inject(method="<init>(Lnet/minecraft/world/level/LevelSettings;Lnet/minecraft/world/level/levelgen/WorldOptions;Lnet/minecraft/world/level/storage/PrimaryLevelData$SpecialWorldProperty;Lcom/mojang/serialization/Lifecycle;)V",
        at=@At("RETURN"), require=1, remap=false)
    private void senclyAudit$markNewSettings(LevelSettings settings, WorldOptions options,
            PrimaryLevelData.SpecialWorldProperty property, Lifecycle lifecycle, CallbackInfo info) {
        senclyAudit$constructedFromNewSettings = true;
    }

    @Override public boolean senclyAudit$createdFromNewSettings() {
        return senclyAudit$constructedFromNewSettings;
    }
}
