package plan.sencly.research;

import java.util.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import plan.sencly.personal.PersonalTech;
import static plan.sencly.personal.PersonalTech.Track.DIG;

/** Inject into disposable Core only, level-name=audit-probe, -Dsencly.r28Team=true. */
@EventBusSubscriber(modid="sencly")
public final class R28TeamMigration {
    private static void check(boolean ok,String msg) { if(!ok) throw new AssertionError(msg); }
    @SubscribeEvent public static void start(ServerStartedEvent e) {
        if(!Boolean.getBoolean("sencly.r28Team")) return;
        var server=e.getServer();
        check(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"disposable only");
        try {
            var world=server.overworld();
            var p=FakePlayerFactory.get(world,new GameProfile(UUID.randomUUID(),"LegacyTech"));
            var q=FakePlayerFactory.get(world,new GameProfile(UUID.randomUUID(),"OtherTech"));
            var ftb=(dev.ftb.mods.ftbteams.data.TeamManagerImpl)dev.ftb.mods.ftbteams.api.FTBTeamsAPI.api().getManager();
            var position=world.getSharedSpawnPos().atY(285);
            world.getChunkAt(position);
            p.setPos(position.getCenter()); q.setPos(position.east().getCenter());
            PersonalTech.save(p.getPersistentData(),new PersonalTech.Node(DIG,2));
            for(var player:List.of(p,q)) ftb.playerLoggedIn(player,player.getUUID(),player.getGameProfile().getName());
            PersonalTech.restore(p);
            var source=Research.teamId(p);
            var other=Research.teamId(q);
            check(source!=null && other!=null && !other.equals(source),"solo teams");
            check(PersonalTech.rank(p,DIG)==2 && !Research.hasBlueMatrix(p) && !Research.nearLab(p),"legacy rank only");
            boolean initial=Research.isTreeUnlocked(p), submit=Research.canSubmit(p);
            check(!Research.isTeamUnlocked(world, source,"energy") && !Research.isTreeUnlocked(q),"no technology or foreign progress");
            var ledger=(TeamProgress)world.getDataStorage().get(new net.minecraft.world.level.saveddata.SavedData.Factory<>(TeamProgress::new,TeamProgress::read),"sencly_team_tech");
            var restored=TeamProgress.read(ledger.save(new CompoundTag(),server.registryAccess()),server.registryAccess());
            check(restored.valid && restored.entry(source).treeUnlocked && PersonalTech.rank(restored.entry(source).personal,DIG)==2,"reload legacy");
            var party=ftb.createParty(q,"R28 Team").getRight();
            party.invite(q,List.of(p.getGameProfile()));
            party.join(p);
            check(Research.teamId(p).equals(Research.teamId(q)) && !Research.isTreeUnlocked(p) && PersonalTech.rank(p,DIG)==0, "no import on second team");
            party.leave(p.getUUID());
            check(source.equals(Research.teamId(p)) && PersonalTech.rank(p,DIG)==2 && Research.isTreeUnlocked(p)==initial,"return to solo");
            var empty=new TeamProgress();
            var invalid=new CompoundTag();
            PersonalTech.save(invalid,new PersonalTech.Node(DIG,4));
            check(!empty.migrate(p.getUUID(),source,invalid) && empty.teams.isEmpty() && empty.migrated.isEmpty(),"bad rank rejected");
            check(empty.migrate(p.getUUID(),source,new CompoundTag()) && empty.migrated.isEmpty() && !empty.entry(source).treeUnlocked,"no empty import");
            System.out.println("R28_TEAM_DATA rank=2 open="+initial+" canSubmit="+submit+" afterNBT="+restored.entry(source).treeUnlocked+" party=0 solo=2 technology=false");
            boolean stock=Boolean.getBoolean("sencly.r28Stock");
            check(initial==!stock && submit==initial,"first-session tree mismatch");
            System.out.println("R28_TEAM_PASS");
        } catch(Throwable t) {
            t.printStackTrace();
            System.out.println("AUDIT_TEAM28_FAIL "+t);
        }
    }
}
