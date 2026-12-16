package plan.sencly;

import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbquests.quest.*;
import dev.ftb.mods.ftbquests.quest.task.*;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import dev.ftb.mods.ftbquests.util.FTBQuestsInventoryListener;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid="sencly")
public final class EquipmentProbe {
    private static void check(boolean ok,String detail){ if (!ok) throw new AssertionError(detail); }
    private static void seed(Quest q,TeamData d) {
        q.streamDependencies().forEach(dep -> {
            if (dep instanceof Quest predecessor) {
                seed(predecessor,d);
                predecessor.getTasks().forEach(d::markTaskCompleted);
            }
        });
    }
    private static void tick(ServerPlayer p, int tick) {
        p.tickCount = tick;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p));
    }
    private static void inspect(ServerPlayer p) {
        FTBQuestsInventoryListener.detect(p,ItemStack.EMPTY,0L);
        tick(p,20);
    }
    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        if(!Boolean.getBoolean("sencly.equipProbe"))return;
        try {
            var s = event.getServer();
            check(s.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"scratch only");
            var f=Objects.requireNonNull(ServerQuestFile.INSTANCE);
            var m=TeamManagerImpl.INSTANCE;
            var p=new ServerPlayer(s,s.overworld(),new GameProfile(UUID.randomUUID(),"EquipTester"),ClientInformation.createDefault());
            p.connection=FakePlayerFactory.get(s.overworld(),new GameProfile(UUID.randomUUID(),"PacketSink")).connection;
            check(!dev.architectury.hooks.level.entity.PlayerHooks.isFake(p),"listener would ignore tester");
            var other=FakePlayerFactory.get(s.overworld(),new GameProfile(UUID.randomUUID(),"EquipControl"));
            for(var who:List.of(p,other)) m.playerLoggedIn(who,who.getUUID(),who.getGameProfile().getName());
            TeamData d=f.getOrCreateTeamData(m.getTeamForPlayerID(p.getUUID()).orElseThrow());
            TeamData control=f.getOrCreateTeamData(m.getTeamForPlayerID(other.getUUID()).orElseThrow());
            var slots=List.of(EquipmentSlot.CHEST,EquipmentSlot.HEAD,EquipmentSlot.OFFHAND);
            var ids=List.of(0x5300000000000908L,0x5300000000000504L,0x5300000000000507L);
            var fixed=Boolean.getBoolean("sencly.equipFixed");
            for(int i=0;i<3;i++){
                var task=(ItemTask)f.getTask(ids.get(i));
                var gear=task.getItemStack().copy();
                if(i==0)new FieldKit.Battery(gear).spend(3000);
                if(i==2)new FieldKit.Battery(gear).receiveEnergy(1000,false);
                p.setItemSlot(slots.get(i),gear);
            }
            inspect(p);
            for(long id:ids) check(!d.isCompleted(f.getTask(id)),"early "+id);
            for(long id:ids) seed(f.getTask(id).getQuest(),d);
            for(long id:ids) check(d.canStartTasks(f.getTask(id).getQuest()),"seed failed");
            for(long id:ids)seed(f.getTask(id).getQuest(),control);
            for(var slot:slots)other.setItemSlot(slot,p.getItemBySlot(slot).copy());
            tick(other,20);
            for(long id:ids)check(!control.isCompleted(f.getTask(id)),"fake player "+id);
            p.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SPECTATOR);
            check(p.isSpectator(),"spectator control");
            tick(p,20);
            p.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            check(!p.isSpectator(),"survival control");
            tick(p,19);
            for(long id:ids)check(!d.isCompleted(f.getTask(id)),"spectator or early tick "+id);
            var original=slots.stream().map(p::getItemBySlot).toList();
            for(int i=0;i<3;i++)p.setItemSlot(slots.get(i),original.get((i+1)%3));
            tick(p,20);
            for(long id:ids)check(!d.isCompleted(f.getTask(id)),"wrong slot "+id);
            for(int i=0;i<3;i++)p.setItemSlot(slots.get(i),original.get(i));
            inspect(p);
            tick(p,40);
            for(long id:ids) for(var reward:f.getTask(id).getQuest().getRewards())
                check(!d.isRewardClaimed(p.getUUID(),reward),"auto-claimed");
            for(int i=0;i<3;i++) {
                var t=(ItemTask)f.getTask(ids.get(i));
                var gear=p.getItemBySlot(slots.get(i));
                check(gear.is(t.getItemStack().getItem()) && (i==1||new FieldKit.Battery(gear).getEnergyStored()==1000),"mutated "+i);
                System.out.println("R32_EQUIPMENT_STATE "+slots.get(i)+" complete="+d.isCompleted(t));
                check(d.isCompleted(t)==fixed && !control.isCompleted(t),"equipped "+i);
            }
            for(int i=0;i<3;i++) {
                var slot=slots.get(i);
                var taken=p.getItemBySlot(slot);
                p.setItemSlot(slot,ItemStack.EMPTY);
                p.getInventory().add(taken);
            }
            inspect(p);
            for(long id:ids) check(d.isCompleted(f.getTask(id)),"main inventory failed "+id);
            System.out.println("R32_EQUIPMENT_PASS fixed="+fixed+" backpack=3/3 priorGate=0/3 controlTeam=0/3 fake=0/3 spectator=0/3 wrongSlot=0/3 autoClaims=0");
        } catch(Throwable t) {
            System.err.println("R32_EQUIPMENT_FAIL "+t);
            t.printStackTrace();
        }
    }
}
