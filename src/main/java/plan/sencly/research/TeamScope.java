package plan.sencly.research;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingMenu;
import net.neoforged.fml.ModList;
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

    private static final class Ftb {
        static Scope resolve(ServerPlayer p) {
            var api = dev.ftb.mods.ftbteams.api.FTBTeamsAPI.api();
            if (!api.isManagerLoaded()) return null;
            return api.getManager().getTeamForPlayer(p)
                    .map(t -> new Scope(t.getId(), t.getName().getString())).orElse(null);
        }
        static void init() {
            dev.ftb.mods.ftbteams.api.event.TeamEvent.PLAYER_LOGGED_IN.register(e -> PersonalTech.refreshTeam(e.getPlayer()));
            dev.ftb.mods.ftbteams.api.event.TeamEvent.PLAYER_CHANGED.register(e -> {
                ServerPlayer p = e.getPlayer();
                if (p == null) return;
                plan.sencly.OrbitNet.invalidate(p);
                // A result computed for the old team must never remain available.
                if (p.containerMenu instanceof CraftingMenu) p.closeContainer();
                p.inventoryMenu.slotsChanged(p.inventoryMenu.getSlot(1).container);
                PersonalTech.restore(p);
            });
        }
    }
}
