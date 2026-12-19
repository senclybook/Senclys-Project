package plan.sencly;

import dev.architectury.hooks.level.entity.PlayerHooks;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** The locked FTB item detector scans main inventory only, not gear worn before a quest opens. */
final class EquipmentQuests {
    static void register() {
        NeoForge.EVENT_BUS.addListener(EquipmentQuests::tick);
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0
                || player.isSpectator() || !player.isAlive() || PlayerHooks.isFake(player)) return;
        var head = player.getItemBySlot(EquipmentSlot.HEAD);
        var chest = player.getItemBySlot(EquipmentSlot.CHEST);
        var offhand = player.getOffhandItem();
        boolean visor = head.is(FieldKit.VISOR2.get());
        boolean jetpack = !Jetpack.equipped(player).isEmpty();
        boolean cell = offhand.is(FieldKit.CELL.get());
        if (!visor && !jetpack && !cell) return;

        var file = ServerQuestFile.INSTANCE;
        if (file == null || !FTBTeamsAPI.api().isManagerLoaded()) return;
        var team = FTBTeamsAPI.api().getManager().getTeamForPlayer(player).orElse(null);
        if (team == null) return;
        var data = file.getNullableTeamData(team.getId());
        if (data == null || data.isLocked()) return;
        if (visor) credit(file, data, player, 0x5300000000000504L, head);
        if (jetpack) credit(file, data, player, 0x5300000000000908L, chest);
        if (cell) credit(file, data, player, 0x5300000000000507L, offhand);
    }

    private static void credit(ServerQuestFile file, TeamData data, ServerPlayer player, long id, ItemStack worn) {
        if (!(file.getTask(id) instanceof ItemTask task) || data.isCompleted(task)
                || task.consumesResources() || task.isOnlyFromCrafting() || task.isTaskScreenOnly()
                || task.getMaxProgress() != 1 || task.getQuest().getTasks().size() != 1
                || !task.getItemStack().is(worn.getItem()) || !task.test(worn)
                || !data.canStartTasks(task.getQuest())) return;
        file.withPlayerContext(player, () -> data.setProgress(task, 1));
    }
}
