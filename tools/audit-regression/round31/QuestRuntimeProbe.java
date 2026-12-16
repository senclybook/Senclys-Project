package plan.sencly;

import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbquests.quest.*;
import dev.ftb.mods.ftbquests.quest.reward.*;
import dev.ftb.mods.ftbquests.quest.task.*;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import dev.ftb.mods.ftbquests.util.PlayerInventorySummary;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Real FTB item and checkmark task submissions; fresh disposable world only. */
@EventBusSubscriber(modid="sencly")
public final class QuestRuntimeProbe {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void submit(TeamData data, ServerPlayer player, ItemTask task, int n) {
        var inv = player.getInventory();
        var target = task.getItemStack();
        var key = BuiltInRegistries.ITEM.getKey(target.getItem());
        check(!target.isEmpty() && !key.toString().equals("ftbquests:missing_item"), "missing " + key);
        inv.clearContent();
        if (n > 0) check(inv.add(target.copyWithCount(n)), "cannot insert " + key);
        PlayerInventorySummary.build(player);
        task.submitTask(data, player, ItemStack.EMPTY);
        check(inv.countItem(target.getItem()) == n, "consumed " + key);
        check(data.isCompleted(task) == (n == task.getMaxProgress()), "threshold " + key + " " + n);
    }

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.questRuntime")) return;
        try {
            var server = event.getServer();
            check(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"scratch only");
            var f = Objects.requireNonNull(ServerQuestFile.INSTANCE);
            var teams = TeamManagerImpl.INSTANCE;
            var player = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.randomUUID(),"RouteTester"));
            var other = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.randomUUID(),"ControlTester"));
            for (var p : List.of(player, other)) teams.playerLoggedIn(p, p.getUUID(), p.getGameProfile().getName());
            TeamData d = f.getOrCreateTeamData(teams.getTeamForPlayerID(player.getUUID()).orElseThrow());
            TeamData control = f.getOrCreateTeamData(teams.getTeamForPlayerID(other.getUUID()).orElseThrow());
            var pending = new ArrayList<>(f.getAllTasks());
            int items=0, clicks=0, claims=0, salvage=0;
            check(pending.size() == 96, "wrong baseline");
            while (!pending.isEmpty()) {
                int old = pending.size();
                for (var it = pending.iterator(); it.hasNext();) {
                    var t=it.next();
                    var q=t.getQuest();
                    if (!d.canStartTasks(q)) continue;
                    check(q.streamDependencies().allMatch(d::isCompleted),"dependency mismatch "+q.getId());
                    if (t.getId()==0x5300000000000001L) {
                        // NeoForge FakePlayer has fake advancements. Seed this one row only.
                        d.markTaskCompleted(t);
                        salvage++;
                    } else if (t instanceof ItemTask objective) {
                        int need=Math.toIntExact(t.getMaxProgress());
                        if (t.getId()==0x5300000000000606L)
                            check(q.isOptional() && q.isVisible(d) && need==1 &&
                                    BuiltInRegistries.ITEM.getKey(objective.getItemStack().getItem()).toString().equals("sencly:space_warper"),"warper objective");
                        submit(d,player,objective,need-1);
                        submit(d,player,objective,need);
                        items++;
                    } else if (t instanceof CheckmarkTask) {
                        t.submitTask(d,player,ItemStack.EMPTY);
                        clicks++;
                    } else throw new AssertionError(t.toString());
                    check(d.isCompleted(q) && !control.isCompleted(q),"quest isolation "+q.getId());
                    for (var r:q.getRewards()) {
                        var reward=(ItemReward)r;
                        var inv=player.getInventory();
                        inv.clearContent();
                        var type=reward.getItem().getItem();
                        check(!reward.getItem().isEmpty() && !BuiltInRegistries.ITEM.getKey(type).toString().equals("ftbquests:missing_item"),"reward unknown "+reward.getId());
                        check(!d.isRewardClaimed(player.getUUID(),r),"unexpected auto-claim "+r.getId());
                        d.claimReward(player,r,false);
                        check(d.isRewardClaimed(player.getUUID(),r) && inv.countItem(type)==reward.getCount(),"claim count "+r.getId());
                        d.claimReward(player,r,false);
                        check(inv.countItem(type)==reward.getCount() && !control.isRewardClaimed(other.getUUID(),r),"repeat/isolation "+r.getId());
                        claims++;
                    }
                    it.remove();
                }
                if (old==pending.size()) throw new AssertionError("blocked "+pending.getFirst().getId());
            }
            check(salvage==1 && items==70 && clicks==25 && claims==76,"unexpected totals "+items+"/"+clicks+"/"+claims);
            System.out.println("R31_QUEST_PASS seeded="+salvage+" items="+items+" checkmarks="+clicks+" claims="+claims+" repeat=0 crossTeam=0");
        } catch(Throwable t) {
            System.err.println("R31_QUEST_FAIL "+t);
            t.printStackTrace();
        }
    }
}
