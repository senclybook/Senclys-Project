package plan.sencly;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Opens the multiblock JEI category for representative blueprints and screenshots them for visual regression checks. */
@EventBusSubscriber(modid = "sencly")
public final class JeiProbe {
    static boolean launched, sawOpening, ready, done;
    static int menuWait, readyFrames, phase, wait, doneDelay, pendingCapture = -1;
    static final String[] NAMES = {"jei_matrix.png", "jei_chemical.png", "jei_pls.png", "jei_ils.png", "jei_ejector.png"};

    @SubscribeEvent public static void client(ClientTickEvent.Post e) {
        if (!Boolean.getBoolean("sencly.jeiprobe")) return;
        Minecraft mc = Minecraft.getInstance();
        if (done) {
            if (++doneDelay >= 40) mc.stop();
            return;
        }
        if (!launched && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
            if (++menuWait < 16) return;
            launched = true;
            var settings = new LevelSettings("JeiProbe", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("JeiProbe", settings, new WorldOptions(9001L, false, false),
                WorldPresets::createNormalWorldDimensions, mc.screen);
            return;
        }
        if (mc.level == null || mc.player == null || mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)) {
            // still loading / opening; handled below only when a world exists
        }
        if (mc.level != null && mc.player != null && mc.getOverlay() == null) {
            if (plan.sencly.arrival.Opening.elapsed() >= 0) {
                sawOpening = true;
                plan.sencly.arrival.OpeningCue.pending = true;
                plan.sencly.arrival.Opening.key(new net.neoforged.neoforge.client.event.InputEvent.Key(87, 0, 1, 0));
            } else if (sawOpening && !plan.sencly.arrival.OpeningCue.pending) {
                if (++readyFrames >= 25) ready = true;
            }
        }
        if (!ready || MatrixJei.runtime == null) return;
        if (pendingCapture >= 0) {
            if (--wait < 0) {
                net.minecraft.client.Screenshot.grab(mc.gameDirectory, NAMES[pendingCapture], mc.getMainRenderTarget(), c -> {});
                pendingCapture = -1;
                wait = 20;
                phase++;
            }
            return;
        }
        if (++wait < 18) return;
        wait = 0;
        if (phase >= NAMES.length) { done = true; return; }
        try {
            var gi = MatrixJei.runtime.getJeiHelpers().getGuiHelper();
            var cat = new MultiblockJei.Category(gi);
            var entry = MultiblockJei.entries().get(phase);
            MatrixJei.runtime.getRecipesGui().showRecipes(cat, List.of(entry), List.of());
            pendingCapture = phase;
            wait = 10;
        } catch (Throwable t) { t.printStackTrace(); done = true; }
    }
}
