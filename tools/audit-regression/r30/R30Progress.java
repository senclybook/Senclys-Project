package plan.sencly.research;

import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import plan.sencly.personal.PersonalTech;

/** Disposable server only. Two separate teams submit before the first inventory poll. */
@EventBusSubscriber(modid = "sencly")
public final class R30Progress {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    private static int execute(ServerPlayer p, String command) throws Exception {
        return p.serverLevel().getServer().getCommands().getDispatcher().execute(command,p.createCommandSourceStack());
    }
    @SubscribeEvent public static void start(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.r30Progress")) return;
        var server = event.getServer();
        if (!server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString().equals("audit-probe")) return;
        try {
            var world = server.overworld();
            var a = FakePlayerFactory.get(world,new GameProfile(UUID.randomUUID(),"R30Science"));
            var b = FakePlayerFactory.get(world,new GameProfile(UUID.randomUUID(),"R30Personal"));
            var manager = (TeamManagerImpl) FTBTeamsAPI.api().getManager();
            var pos = world.getSharedSpawnPos().east(24).atY(287);
            world.getChunkAt(pos);
            for (var p : List.of(a,b)) {
                p.setPos(pos.getCenter());
                manager.playerLoggedIn(p,p.getUUID(),p.getGameProfile().getName());
                check(Research.teamId(p)!=null && !Research.canSubmit(p), "unexpected initial access");
            }
            check(!Research.teamId(a).equals(Research.teamId(b)), "teams not separate");
            String science = "sencly research unlock energy";
            String personal = "sencly_personal unlock stride_1";
            check(execute(a,science)==0 && execute(b,personal)==0, "empty wallet");
            var blue = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly:power_data")).orElseThrow();
            a.getInventory().items.set(0,new ItemStack(blue,5));
            a.getInventory().offhand.set(0,new ItemStack(blue,4));
            b.getInventory().offhand.set(0,new ItemStack(blue,5));
            check(Research.hasBlueMatrix(a) && Research.hasBlueMatrix(b) && !Research.isTreeUnlocked(a) && !Research.isTreeUnlocked(b),"first blue");
            var spectator = new net.neoforged.neoforge.common.util.FakePlayer(world,new GameProfile(UUID.randomUUID(),"R30Observer")) {
                @Override public boolean isSpectator() {return true;}
            };
            spectator.setPos(pos.getCenter());
            manager.playerLoggedIn(spectator,spectator.getUUID(),spectator.getGameProfile().getName());
            spectator.getInventory().items.set(0,new ItemStack(blue,10));
            check(Research.teamId(spectator)!=null && execute(spectator,science)==0 && execute(spectator,personal)==0
                    && !Research.isTreeUnlocked(spectator) && Research.available(spectator).power()==10, "spectator");
            int x=execute(a,science), y=execute(b,personal);
            boolean stock=Boolean.getBoolean("sencly.r30Stock");
            if (stock) {
                check(x==0 && y==0 && Research.available(a).power()==9 && Research.available(b).power()==5,"expected both refused");
                check(Research.unlockTree(a,false) && Research.unlockTree(b,false),"simulate normal polling");
                x=execute(a,science); y=execute(b,personal);
            }
            check(x==1 && y==1 && Research.isTreeUnlocked(a) && Research.isTreeUnlocked(b),"submission");
            check(Research.isUnlocked(a,"energy") && !Research.isUnlocked(b,"energy"),"wrong team science");
            check(PersonalTech.rank(a,PersonalTech.Track.STRIDE)==0 && PersonalTech.rank(b,PersonalTech.Track.STRIDE)==1,"wrong team personal");
            check(Research.available(a).power()==1 && Research.available(b).power()==1,"wrong charge");
            a.getInventory().items.set(0,new ItemStack(blue,10));
            b.getInventory().items.set(0,new ItemStack(blue,10));
            check(execute(a,science)==0 && execute(b,personal)==0 && Research.available(a).power()==11 && Research.available(b).power()==11,"repeat payment");
            var data=world.getDataStorage().get(new net.minecraft.world.level.saveddata.SavedData.Factory<>(TeamProgress::new,TeamProgress::read),"sencly_team_tech");
            var decoded=TeamProgress.read(data.save(new net.minecraft.nbt.CompoundTag(),world.registryAccess()),world.registryAccess());
            check(decoded.valid && decoded.entry(Research.teamId(a)).treeUnlocked && decoded.entry(Research.teamId(b)).treeUnlocked
                    && !decoded.entry(Research.teamId(spectator)).treeUnlocked,"tree persistence");
            System.out.println(stock?"R30_PROGRESS_STOCK":"R30_PROGRESS_PASS");
        } catch (Throwable t) {t.printStackTrace();System.out.println("R30_PROGRESS_FAIL "+t);}
    }
}
