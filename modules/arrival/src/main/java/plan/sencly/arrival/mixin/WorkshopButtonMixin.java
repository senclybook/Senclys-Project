package plan.sencly.arrival.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import plan.sencly.arrival.WorkshopTitle;

/** Replace only the visual rendering of known rows; native hover, tooltip and click flow stay intact. */
@Mixin(value=AbstractButton.class,remap=false)
abstract class WorkshopButtonMixin {
    @Inject(method="renderWidget",at=@At("HEAD"),cancellable=true,require=0)
    private void sencly$paintKnownTitleRow(GuiGraphics gui,int mouseX,int mouseY,float partial,CallbackInfo ci) {
        if(WorkshopTitle.paintNativeRow((AbstractWidget)(Object)this,gui)) ci.cancel();
    }
}
