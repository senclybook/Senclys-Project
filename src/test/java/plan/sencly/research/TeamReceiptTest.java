package plan.sencly.research;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import plan.sencly.Route;

/** The personal receipt survives a team switch, even on a pre-arrival save. */
public final class TeamReceiptTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        UUID signed = UUID.randomUUID(), waiting = UUID.randomUUID(), stranger = UUID.randomUUID();
        UUID former = UUID.randomUUID(), next = UUID.randomUUID();
        var old = new CompoundTag();
        var players = new CompoundTag();
        players.putBoolean(signed.toString(), true);
        old.put("players", players);
        var route = Route.load(old, null);
        check(TeamScope.signedFor(route, signed, next, next), "legacy signature missing");
        route.awaiting.add(waiting);
        route.pendingArrival.add(waiting);
        var saved = route.save(new CompoundTag(), null);
        route = Route.load(saved, null);
        check(!TeamScope.signedFor(route, waiting, next, next), "pending arrival counted as pickup");
        check(!TeamScope.signedFor(route, stranger, next, next), "another member's signature");
        check(!TeamScope.signedFor(route, signed, former, next), "obsolete party callback");
        check(!TeamScope.signedFor(route, signed, next, null), "team manager unavailable");
        check(!TeamScope.signedFor(route, signed, null, null), "unresolved callback");
        check(TeamScope.signedFor(route, signed, next, next), "current party callback");
        check(TeamScope.signedFor(route, signed, signed, signed), "return to solo");
        check(saved.equals(route.save(new CompoundTag(), null)), "receipt check changed pickup state");
        System.out.println("SENCLY_TEAM_RECEIPT_PASS");
    }
}
