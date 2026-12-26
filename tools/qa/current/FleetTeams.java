package plan.sencly;

import java.util.*;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import plan.sencly.research.*;
import static plan.sencly.Fixture.*;

record FleetTeams(UUID[] teams,List<ServerPlayer> players) {
    static FleetTeams form(MinecraftServer s)throws Exception{
        var all=new ArrayList<ServerPlayer>();
        for(String name:Batch.USERS)all.add(s.getPlayerList().getPlayerByName(name));
        for(int i=1;i<=6;i++)all.add(Objects.requireNonNull(s.getPlayerList().getPlayerByName("Survey"+i)));
        var manager=FTBTeamsAPI.api().getManager();
        var a=all.getFirst();var b=all.get(1);
        var home=Research.teamId(a);
        var temp=(PartyTeam)manager.createPartyTeam(a,"Transit","",Color4I.WHITE);
        var key=temp.getId();
        require(Research.teamId(a).equals(key)&&!Research.isUnlocked(a,"interstellar_flight"),"party inherited solo vessel rights");
        TeamSeed.prepare(s.overworld(),key,"parallel_lab");
        temp.invite(a,List.of(b.getGameProfile()));temp.join(b);
        require(Research.isUnlocked(b,"parallel_lab")&&!Research.isUnlocked(b,"interstellar_flight"),"shared tech mismatch");
        temp.leave(b.getUUID());
        require(Research.isUnlocked(b,"interstellar_flight")&&!Research.isUnlocked(b,"parallel_lab"),"member scope after leave");
        temp.leave(a.getUUID());
        require(Research.teamId(a).equals(home)&&Research.isUnlocked(a,"gravity_matrix")
            &&Research.overview(a,key).known().isEmpty(),"captain scope after last exit");
        var ids=new UUID[4];
        for(int i=0;i<4;i++){
            var owner=all.get(i*2);var crew=all.get(i*2+1);
            var t=(PartyTeam)manager.createPartyTeam(owner,"Fleet"+(i+1),"",Color4I.WHITE);
            t.invite(owner,List.of(crew.getGameProfile()));t.join(crew);
            ids[i]=t.getId();
            require(t.getMembers().size()==2&&Research.teamId(crew).equals(t.getId()),"crew membership");
            TeamSeed.prepare(s.overworld(),ids[i]);
        }
        require(Set.of(ids).size()==4,"duplicate fleet");
        pass("Last member left, personal rights restored and four independent parties of two joined");
        return new FleetTeams(ids,List.copyOf(all));
    }
}
