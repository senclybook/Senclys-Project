package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Extension seams between sencly-core and optional satellite modules
 * (sencly-arrival, sencly-outpost, etc.). Core never imports satellite classes.
 */
public final class SenclyHooks {
    private SenclyHooks() {}

    public interface Arrival {
        void onLogin(ServerPlayer player, Route route);
        boolean onBarrelClick(ServerPlayer player, BlockPos pos, Route route);
        void tick(ServerLevel level, Route route);
        boolean isCutsceneActive();
    }

    /** Optional route terminals can also be ordinary logistics containers. */
    public interface Station {}

    public interface Outpost {
        void interact(ServerPlayer player, BlockPos pos, boolean shift, Route route);
        void tick(ServerLevel level, Route route);
        net.minecraft.network.chat.Component status(Route route);
        boolean isHomeSet(Route route);
    }

    public static volatile Arrival arrival;
    public static volatile Outpost outpost;

    public static boolean isCutsceneActive() {
        var hook = arrival;
        return hook != null && hook.isCutsceneActive();
    }
}
