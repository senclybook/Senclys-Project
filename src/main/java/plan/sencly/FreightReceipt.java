package plan.sencly;

import java.util.UUID;
import dev.architectury.hooks.level.entity.PlayerHooks;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.CustomTask;
import net.minecraft.server.level.ServerPlayer;
import plan.sencly.research.Research;

/** Called only for a formed, owned home ILS with a complete delivery log. Never poll player inventories. */
final class FreightReceipt {
    private FreightReceipt() {}

    static void sign(ServerPlayer player, UUID team) {
        if (team == null || !player.isAlive() || player.isSpectator() || PlayerHooks.isFake(player)
                || !team.equals(Research.teamId(player))) return;
        var file = ServerQuestFile.INSTANCE;
        if (file == null || !(file.getTask(0x5300000000000822L) instanceof CustomTask task)
                || task.getQuest().id != 0x5200000000000822L || task.getMaxProgress() != 1) return;
        var data = file.getNullableTeamData(team);
        if (data == null || data.isLocked() || data.isCompleted(task) || !data.canStartTasks(task.getQuest())) return;
        file.withPlayerContext(player, () -> data.setProgress(task, 1));
        if (data.isCompleted(task)) Sencly.tell(player, "远辰货运 · 母港已签收首批 16 份异星粗钛。航线验收通过。");
    }
}
