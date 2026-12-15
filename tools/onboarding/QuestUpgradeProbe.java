package plan.sencly;

import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbquests.quest.*;
import dev.ftb.mods.ftbquests.quest.reward.*;
import dev.ftb.mods.ftbquests.quest.task.*;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import dev.ftb.mods.ftbquests.util.PlayerInventorySummary;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Disposable server only. Seed synthetic progress through FTB's own TeamData API. */
@EventBusSubscriber(modid="sencly")
public final class QuestUpgradeProbe {
    private static final UUID PLAYER = UUID.fromString("1b289266-5d23-4dd8-b035-0fc75fb26afe");
    private static final UUID PARTIAL = UUID.fromString("7f089994-e4cd-4f52-87e8-0f94c271868e");
    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void inventory(TeamData data, ServerPlayer player, ItemTask task, int count) {
        var stack = task.getItemStack();
        require(!stack.isEmpty() && !BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()
                .equals("ftbquests:missing_item"), "unresolved task " + task.getId());
        var inv = player.getInventory();
        inv.clearContent();
        if (count > 0) require(inv.add(stack.copyWithCount(count)), "cannot inject items " + task.getId());
        PlayerInventorySummary.build(player);
        task.submitTask(data, player, ItemStack.EMPTY);
        require(inv.countItem(stack.getItem()) == count, "consumed objective " + task.getId());
        require(data.isCompleted(task) == (count == task.getMaxProgress()), "threshold " + task.getId());
    }

    private static void progress(ServerQuestFile file, TeamData data, ServerPlayer player, boolean legacy) {
        var pending = new ArrayList<>(file.getAllTasks());
        if (!legacy) pending.removeIf(t -> Set.of(0x5200000000000006L, 0x5200000000000404L,
                0x5200000000000606L).contains(t.getQuest().getId()));
        if (!legacy) require(file.getAllTasks().stream().filter(t -> t.getQuest().isOptional()).count() == 53,
                "wrong live optional count");
        boolean mainOnly = !legacy;
        int checked = 0;
        while (!pending.isEmpty()) {
            int before = pending.size();
            for (var it = pending.iterator(); it.hasNext();) {
                var t = it.next();
                var q = t.getQuest();
                boolean ready = data.canStartTasks(q);
                require(ready == q.streamDependencies().allMatch(data::isCompleted),
                        "FTB gate differs from declared dependencies " + q.getId());
                if (!ready || (mainOnly && q.isOptional())) continue;
                if (legacy && PARTIAL.equals(player.getUUID()) && q.getId() == 0x5200000000000301L) {
                    data.setProgress(t, 3); // Three of four miners, rewards still unclaimed.
                    return;
                }
                if (!legacy && t instanceof ItemTask item) {
                    int n = Math.toIntExact(t.getMaxProgress());
                    boolean motors = t.getId() == 0x6300000000000005L;
                    if (motors) {
                        require(n == 3, "wrong motor threshold");
                        inventory(data, player, item, 1);
                    }
                    inventory(data, player, item, n - 1);
                    if (motors) require(!data.canStartTasks(file.getQuest(0x5200000000000204L)),
                            "premature generator gate");
                    inventory(data, player, item, n);
                    if (motors) require(data.canStartTasks(file.getQuest(0x5200000000000204L)),
                            "generator gate still locked");
                    checked++;
                } else {
                    // Historical fixture includes optional milestones; non-item triggers are synthetic.
                    data.setProgress(t, t.getMaxProgress());
                }
                require(data.isCompleted(q), "quest incomplete " + q.getId());
                it.remove();
            }
            if (mainOnly && pending.stream().allMatch(t -> t.getQuest().isOptional())) {
                require(pending.size() == 50 && data.isCompleted(file.getQuest(0x5200000000000808L)),
                        "main route requires a side quest");
                require(data.canStartTasks(file.getQuest(0x5200000000000201L))
                        && !data.canStartTasks(file.getQuest(0x5200000000000302L)),
                        "optional order prerequisites bypassed");
                System.out.println("QUEST_SPINE main=25 optional=53; separate order gates enforced");
                mainOnly = false;
            }
            if (before == pending.size()) throw new AssertionError("blocked quest " + pending.getFirst().getQuest().getId());
        }
        if (!legacy) {
            require(data.isCompleted(file.getQuest(0x5200000000000605L)) &&
                    data.isCompleted(file.getQuest(0x5200000000000808L)), "missing peaceful endpoints");
            require(!data.isCompleted(file.getQuest(0x5200000000000404L)), "defense completed");
            System.out.println("QUEST_INVENTORY thresholds=" + checked);
        }
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        String mode = System.getProperty("sencly.questProbe", "");
        if (mode.isEmpty()) return;
        try {
            var server = event.getServer();
            require(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("quest-probe"),
                    "refusing non-probe world");
            require(server.getWorldData().getDifficulty() == Difficulty.PEACEFUL, "not peaceful");
            var player = FakePlayerFactory.get(server.overworld(), new GameProfile(PLAYER, "QuestProbe"));
            var file = Objects.requireNonNull(ServerQuestFile.INSTANCE);
            var teams = TeamManagerImpl.INSTANCE;
            boolean seed = mode.equals("legacy");
            if (seed) teams.playerLoggedIn(player, PLAYER, "QuestProbe");
            var team = teams.getTeamForPlayerID(PLAYER).orElseThrow();
            var data = seed ? file.getOrCreateTeamData(team) :
                    Objects.requireNonNull(file.getNullableTeamData(team.getId()), "saved team not loaded");
            var partial = FakePlayerFactory.get(server.overworld(), new GameProfile(PARTIAL, "QuestMid"));
            if (seed) teams.playerLoggedIn(partial, PARTIAL, "QuestMid");
            var midTeam = teams.getTeamForPlayerID(PARTIAL).orElseThrow();
            var mid = seed ? file.getOrCreateTeamData(midTeam) :
                    Objects.requireNonNull(file.getNullableTeamData(midTeam.getId()), "missing midgame player");
            if (seed) {
                progress(file, mid, partial, true);
                mid.markDirty();
            }
            var miners = file.getTask(0x5300000000000301L);
            var unclaimed = file.getReward(0x5400000000000003L);
            require(mid.getProgress(miners) == 3 && !mid.isCompleted(miners.getQuest()), "partial progress lost");
            require(mid.isCompleted(unclaimed.getQuest()) && !mid.isRewardClaimed(PARTIAL, unclaimed),
                    "unclaimed reward lost or shared across teams");
            if (!seed) {
                require(unclaimed instanceof ItemReward, "old XP not converted to item");
                partial.getInventory().clearContent();
                mid.claimReward(partial, unclaimed, false);
                var press = ((ItemReward) unclaimed).getItem().getItem();
                require(BuiltInRegistries.ITEM.getKey(press).toString().equals("create:mechanical_press")
                        && partial.getInventory().countItem(press) == 1, "unclaimed old XP not paid as a press");
                System.out.println("QUEST_PARTIAL miners=3/4; unclaimed legacy XP paid as press");
            }
            Path ledger = Path.of("legacy-ledger.txt");
            if (seed) {
                progress(file, data, player, true);
                List<String> rows = new ArrayList<>();
                for (var t : file.getAllTasks()) {
                    var q = t.getQuest();
                    rows.add("task " + t.getId() + " " + q.getId() + " " + data.getProgress(t));
                    for (var r : q.getRewards()) {
                        player.getInventory().clearContent();
                        data.claimReward(player, r, false);
                        require(data.isRewardClaimed(PLAYER, r), "failed to claim " + r.getId());
                        rows.add("reward " + r.getId() + " " + q.getId() + " " +
                                data.getRewardClaimTime(PLAYER, r).orElseThrow().getTime());
                    }
                }
                require(rows.size() == 131 && file.getAllTasks().size() == 70, "not the 70+61 legacy baseline");
                Files.write(ledger, rows, StandardOpenOption.CREATE_NEW);
                data.markDirty();
                file.saveNow();
            } else {
                var rows = Files.readAllLines(ledger);
                require(rows.size() == 131, "truncated ledger");
                for (String row : rows) {
                    var p = row.split(" ");
                    long id = Long.parseLong(p[1]), parent = Long.parseLong(p[2]), value = Long.parseLong(p[3]);
                    if (p[0].equals("task")) {
                        var t = file.getTask(id);
                        require(t.getQuest().getId() == parent && data.getProgress(t) == value
                                && data.isCompleted(t) && data.isCompleted(t.getQuest()), row);
                    } else {
                        var r = file.getReward(id);
                        require(r.getQuest().getId() == parent && data.isRewardClaimed(PLAYER, r), row);
                        require(data.getRewardClaimTime(PLAYER, r).orElseThrow().getTime() == value, row);
                        require(!data.claimReward(PLAYER, r, System.currentTimeMillis()), "duplicate " + row);
                    }
                }
                int paid = 0;
                var motor = file.getTask(0x6300000000000005L);
                require(motor.getMaxProgress() == 3 && data.getProgress(motor) == 1
                        && data.getRelativeProgress(motor) == 100 && data.getRelativeProgress(motor.getQuest()) == 100
                        && data.isRewardClaimed(PLAYER, file.getReward(0x6400000000000005L)),
                        "old motor completion or claim changed");
                require(file.getAllTasks().size() == 78 && file.getAllChapters().size() == 8, "candidate not loaded");
                player = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.randomUUID(), "QuestNew"));
                teams.playerLoggedIn(player, player.getUUID(), "QuestNew");
                var fresh = file.getOrCreateTeamData(teams.getTeamForPlayerID(player.getUUID()).orElseThrow());
                progress(file, fresh, player, false);
                System.out.println("QUEST_MOTORS legacy=1/completed/claimed; fresh gate=3, not 1 or 2");
                for (var t : file.getAllTasks()) {
                    for (var r : t.getQuest().getRewards()) if (r instanceof ItemReward item) {
                        var stack = item.getItem();
                        require(!stack.isEmpty() && !BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()
                                .equals("ftbquests:missing_item"), "bad reward " + r.getId());
                        player.getInventory().clearContent();
                        fresh.claimReward(player, r, false);
                        fresh.claimReward(player, r, false);
                        require(player.getInventory().countItem(stack.getItem()) == item.getCount(),
                                "wrong payout " + r.getId());
                        paid++;
                    }
                }
                require(paid == 76, "unexpected item payout count " + paid);
                System.out.println("QUEST_PAYOUTS " + paid + " item rewards delivered exactly once");
            }
            System.out.println("QUEST_PROBE_PASS " + mode + " tasks=" + file.getAllTasks().size());
        } catch (Throwable ex) {
            ex.printStackTrace();
            System.out.println("QUEST_PROBE_FAIL " + mode + " " + ex);
        }
    }
}
