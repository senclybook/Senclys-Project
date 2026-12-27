package plan.sencly.research;

import java.util.UUID;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingMenu;
import net.neoforged.fml.ModList;
import plan.sencly.Route;
import plan.sencly.Sencly;
import plan.sencly.personal.PersonalTech;

/** Never substitute a player UUID while the installed team manager is loading. */
final class TeamScope {
    record Scope(UUID id, String name) {}
    static Scope resolve(ServerPlayer p) {
        if (!p.serverLevel().getServer().isSameThread()) return null;
        return ModList.get().isLoaded("ftbteams") ? Ftb.resolve(p) : new Scope(p.getUUID(), p.getName().getString());
    }
    static void init() {
        if (ModList.get().isLoaded("ftbteams")) Ftb.init();
    }

    static boolean signedFor(Route route, UUID player, UUID target, UUID current) {
        return current != null && current.equals(target) && route.enrolled.contains(player);
    }

    private static void restoreReceipt(ServerPlayer p, UUID target) {
        var server = p.server;
        // Queue even on the server thread. FTB can change teams again before this event returns.
        server.tell(new TickTask(server.getTickCount(), () -> {
            UUID player = p.getUUID();
            if (server.getPlayerList().getPlayer(player) != p) return;
            var world = server.overworld();
            if (signedFor(Route.get(world), player, target, Research.teamId(p))
                    && !Research.hasEvent(world, target, "black_box")) {
                // Only the player's own receipt. No starter items or previous team data.
                Sencly.recovered(p);
            }
        }));
    }

    private static final class Ftb {
        static Scope resolve(ServerPlayer p) {
            var api = dev.ftb.mods.ftbteams.api.FTBTeamsAPI.api();
            if (!api.isManagerLoaded()) return null;
            return api.getManager().getTeamForPlayer(p)
                    .map(t -> new Scope(t.getId(), t.getName().getString())).orElse(null);
        }
        static void init() {
            dev.ftb.mods.ftbteams.api.event.TeamEvent.PLAYER_LOGGED_IN.register(e -> {
                PersonalTech.refreshTeam(e.getPlayer());
                restoreReceipt(e.getPlayer(), e.getTeam().getId());
            });
            dev.ftb.mods.ftbteams.api.event.TeamEvent.PLAYER_CHANGED.register(e -> {
                ServerPlayer p = e.getPlayer();
                if (p == null) return;
                plan.sencly.OrbitNet.invalidate(p);
                // A result computed for the old team must never remain available.
                if (p.containerMenu instanceof CraftingMenu) p.closeContainer();
                p.inventoryMenu.slotsChanged(p.inventoryMenu.getSlot(1).container);
                PersonalTech.restore(p);
                restoreReceipt(p, e.getTeam().getId());
            });
        }
    }
}
