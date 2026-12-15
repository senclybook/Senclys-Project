package plan.sencly;

import net.minecraft.client.Minecraft;
import net.minecraft.client.tutorial.TutorialSteps;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/** Skip only the vanilla movement-to-planks tutorial on upgraded clients.
 * To opt back in, use -Dsencly.keepVanillaTutorial=true and tutorialStep:movement in options.txt.
 */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class VanillaTutorial {
    private VanillaTutorial() {}

    @SubscribeEvent
    public static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        if (Boolean.getBoolean("sencly.keepVanillaTutorial")) return;
        Minecraft client = Minecraft.getInstance();
        if (client.options.tutorialStep != TutorialSteps.NONE) {
            // Vanilla clears its own active step and saves the change.
            client.getTutorial().setStep(TutorialSteps.NONE);
        }
    }
}
