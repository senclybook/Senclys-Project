package plan.sencly.arrival.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.neoforged.neoforge.client.gui.widget.ExtendedButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import plan.sencly.arrival.WorkshopTitle;

/** NeoForge Mods uses an ExtendedButton, which has its own visual path. */
@Mixin(value=ExtendedButton.class,remap=false)
abstract class WorkshopExtendedButtonMixin {
    @Inject(method="renderWidget",at=@At("HEAD"),cancellable=true,require=0)
    private void sencly$paintKnownTitleRow(GuiGraphics gui,int mouseX,int mouseY,float partial,CallbackInfo ci) {
        if(WorkshopTitle.paintNativeRow((AbstractWidget)(Object)this,gui)) ci.cancel();
    }
}
