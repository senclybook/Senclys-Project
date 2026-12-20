package plan.sencly.research;

import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public final class TeamSeed {
    public static void seed(MinecraftServer server,UUID team,UUID pilot){
        var storage=server.overworld().getDataStorage();
        var old=storage.computeIfAbsent(new SavedData.Factory<>(TeamProgress::new,TeamProgress::read),"sencly_team_tech");
        old.entry(team).known.addAll(ResearchTree.NODES.keySet());
        old.entry(team).treeUnlocked=true;
        old.migrated.put(pilot,team);
        old.setDirty();
    }
}
