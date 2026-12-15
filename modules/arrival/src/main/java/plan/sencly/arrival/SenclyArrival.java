package plan.sencly.arrival;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import plan.sencly.Route;
import plan.sencly.Sencly;
import plan.sencly.SenclyHooks;

@Mod("sencly_arrival")
public final class SenclyArrival {
    public SenclyArrival(IEventBus bus) {
        bus.addListener(OpeningCue::register);
        SenclyHooks.arrival = new SenclyHooks.Arrival() {
            @Override
            public void onLogin(ServerPlayer p, Route route) {
                if (route.wreck == null) {
                    route.wreck = Wreck.locate(p.server.overworld(), p.blockPosition());
                    route.signalOnly = route.wreck == null;
                    if (route.signalOnly) route.wreck = p.blockPosition().immutable();
                    route.deferred = true;
                    route.setDirty();
                }
                if (route.awaiting.add(p.getUUID())) {
                    route.setDirty();
                    if (route.deferred) route.pendingArrival.add(p.getUUID());
                }
                route.watching.remove(p.getUUID());
                if (!route.deferred) {
                    Sencly.tell(p, "「长明号」最后一次应答来自 " + route.wreck.toShortString()
                        + "。循信标寻找橙白色残骸，右键舱口的补给桶。按 J 查看任务。");
                }
            }

            @Override
            public boolean onBarrelClick(ServerPlayer player, BlockPos pos, Route route) {
                return pos.equals(route.wreck) && Sencly.recover(player, route);
            }

            @Override
            public void tick(ServerLevel level, Route route) {
                Wreck.signal(level, route);
            }

            @Override
            public boolean isCutsceneActive() {
                return Opening.elapsed() >= 0 || OpeningCue.pending;
            }
        };
    }
}
