package plan.sencly.research;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Only for isolated world fixtures. Grant prerequisites without inventing production receipts. */
public final class TeamSeed {
    private TeamSeed(){}
    public static void prepare(ServerLevel world,UUID team,String... nodes) {
        var state=world.getServer().overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(TeamProgress::new,TeamProgress::read),"sencly_team_tech");
        var entry=state.entry(Objects.requireNonNull(team));
        if(nodes.length==0)entry.known.addAll(ResearchTree.NODES.keySet());
        else for(String id:nodes) {
            if(!ResearchTree.NODES.containsKey(id))throw new IllegalArgumentException(id);
            entry.known.add(id);
        }
        ResearchTree.importPrerequisites(entry.known);
        entry.treeUnlocked=true;
        state.setDirty();
    }
}
