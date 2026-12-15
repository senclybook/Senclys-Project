package plan.sencly.arrival.mixin;

import plan.sencly.arrival.WorkshopTitle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The vanilla splash has no protected render hook; leave every non-workshop invocation untouched. */
@Mixin(value=TitleScreen.class,remap=false)
abstract class WorkshopSplashMixin {
    @Redirect(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/components/SplashRenderer;render(Lnet/minecraft/client/gui/GuiGraphics;ILnet/minecraft/client/gui/Font;I)V"),require=0)
    private void sencly$useNativeSplashElsewhere(SplashRenderer splash,GuiGraphics gui,int width,Font font,int alpha) {
        if(!WorkshopTitle.suppressVanillaSplash((TitleScreen)(Object)this)) splash.render(gui,width,font,alpha);
    }
}
