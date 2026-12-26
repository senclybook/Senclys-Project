package plan.sencly.outpost;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import plan.sencly.Route;
import plan.sencly.SenclyHooks;

@Mod("sencly_outpost")
public final class SenclyOutpost {
    public SenclyOutpost(IEventBus bus) {
        ArcSentry.register(bus);
        DefenseTurrets.register(bus);
        Relay.register(bus);
        Skimmer.register(bus);
        SenclyHooks.outpost = new SenclyHooks.Outpost() {
            @Override
            public void interact(ServerPlayer player, BlockPos pos, boolean shift, Route route) {
                OutpostService.interact(route, player, pos, shift);
            }

            @Override
            public void tick(ServerLevel level, Route route) {
                OutpostService.tick(route, level);
            }

            @Override
            public net.minecraft.network.chat.Component status(Route route) {
                return OutpostService.status(route);
            }

            @Override
            public boolean isHomeSet(Route route) {
                return route.home != null;
            }
        };
        var events = NeoForge.EVENT_BUS;
        events.addListener(this::cleanup);
        events.addListener(this::safeZone);
    }

    private void cleanup(EntityJoinLevelEvent event) {
        // A mission is transient. Never leave old mission mobs behind after reloading a save.
        if (event.loadedFromDisk() && event.getEntity() instanceof Husk h && h.getTags().contains(Raid.TAG))
            event.setCanceled(true);
    }

    private void safeZone(MobSpawnEvent.PositionCheck event) {
        if (event.getSpawnType() != MobSpawnType.NATURAL || !(event.getEntity() instanceof Enemy)
            || !(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        BlockPos home = Route.get(level).home;
        if (home != null && home.distSqr(event.getEntity().blockPosition()) <= 32 * 32)
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
    }
}
