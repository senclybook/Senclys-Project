package plan.sencly.research;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import plan.sencly.personal.PersonalTech;
import static plan.sencly.personal.PersonalTech.Track.DIG;
import static plan.sencly.research.ResearchTree.*;

@EventBusSubscriber(modid = "sencly")
public final class TeamProgressTest {
    private static void check(boolean b) {
        if (!b) throw new AssertionError("team tech migration/isolation");
    }
    @SubscribeEvent public static void start(ServerStartedEvent e) {
        if (Boolean.getBoolean("sencly.test.research")) exercise(e.getServer().registryAccess());
    }
    public static void main(String[] args) {
        exercise(null); // All progress fields use primitive NBT, no registry lookups.
    }
    private static void exercise(HolderLookup.Provider registry) {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), player = UUID.randomUUID();
        var old = new CompoundTag();
        PersonalTech.save(old, new PersonalTech.Node(DIG, 2));
        var copy = old.copy();
        var ledger = new TeamProgress();
        check(ledger.migrate(player, a, old) && old.equals(copy));
        check(ledger.adopt(a, Set.of("metallurgy","chemistry","mechanization")));
        var wallet = NODES.get("structure").cost();
        var paid = new ArrayList<Cost>();
        check(unlock(ledger.entry(a).known,Set.of("alloy_steel","plastic_sheet"),"structure",wallet,paid::add) == Result.PAID);
        check(unlock(ledger.entry(a).known,Set.of("alloy_steel","plastic_sheet"),"structure",wallet,paid::add) == Result.DONE);
        check(unlock(ledger.entry(b).known,Set.of(),"structure",wallet,paid::add) == Result.LOCKED);
        check(paid.equals(List.of(wallet)));
        var tag = ledger.save(new CompoundTag(), registry);
        var reloaded = TeamProgress.read(tag, registry);
        check(reloaded.valid && !reloaded.adopt(b, Set.of("energy")) && reloaded.migrate(player,b,old));
        check(reloaded.entry(a).known.equals(Set.of("energy","metallurgy","chemistry","mechanization","structure")) && reloaded.entry(b).known.isEmpty());
        check(PersonalTech.rank(reloaded.entry(a).personal,DIG)==2 && PersonalTech.rank(reloaded.entry(b).personal,DIG)==0);
        tag.getCompound("Teams").getCompound(a.toString()).remove("Known");
        check(!TeamProgress.read(tag, registry).valid);
        System.out.println("SENCLY_TEAM_PROGRESS_PASS");
    }
}
