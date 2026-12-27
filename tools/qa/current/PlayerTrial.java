package plan.sencly;

import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import plan.sencly.research.Research;
import static plan.sencly.Fixture.*;

@EventBusSubscriber(modid="sencly")
public final class PlayerTrial {
    private static final ShipProbe[] ships=new ShipProbe[2];
    private static final Showcase deck=new Showcase();
    private static int phase,ticks;
    private static FleetLoad fleet;
    private static boolean stopped;
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){
        var s=event.getServer();
        if(stopped||!Batch.FLEET||!s.isDedicatedServer())return;
        try{advance(s);}catch(Throwable e){stopped=true;finish(s,e);}
    }
    private static void next(){phase++;ticks=0;}
    // Read a small header through each actual loader. Tests must still be able to
    // read the backing jars after the flight, without preloading any shutdown classes.
    private static void checkModuleReaders() throws java.io.IOException {
        for(Class<?> type:List.of(MinecraftServer.class,io.netty.channel.Channel.class,PlayerTrial.class)){
            String entry=type.getName().replace('.','/')+".class";
            try(var in=type.getModule().getResourceAsStream(entry)){
                if(in==null || in.read()!=0xca || in.read()!=0xfe || in.read()!=0xba || in.read()!=0xbe)
                    throw new java.io.IOException("Missing class header");
            }catch(java.io.IOException e){
                throw new java.io.IOException("Cannot read "+entry+" in "+type.getModule(),e);
            }
        }
    }
    private static void advance(MinecraftServer s)throws Exception{
        if(phase==0){
            guard(s);Batch.guard();checkModuleReaders();Batch.signal("join");next();return;
        }
        if(phase==11){
            require(++ticks<1200,"timeout waiting for final client data or disconnects");
            if(!Batch.both("done")||s.getPlayerList().getPlayerCount()!=0)return;
            Batch.signal("empty-server");
            next();return;
        }
        if(phase==12){
            // Keep processing network/leave events before the normal save and shutdown.
            require(s.getPlayerList().getPlayerCount()==0,"connection reappeared during shutdown");
            if(++ticks<40)return;
            pass("All eight connections left before final server save");
            stopped=true;finish(s,null);return;
        }
        require(phase==10||++ticks<24000,"stage timed out "+phase);
        var w=s.overworld();
        var players=s.getPlayerList();
        var a=players.getPlayerByName(Batch.USERS[0]);
        var b=players.getPlayerByName(Batch.USERS[1]);
        if(phase==1&&(a==null||b==null||!Batch.both("joined")))return;
        require(a!=null&&b!=null&&a.isAlive()&&b.isAlive(),"lost a pilot at stage "+phase);
        switch(phase){
            case 1 -> {
                var route=Route.get(w);
                if(route.wreck==null||route.deferred||!route.pendingArrival.isEmpty())return;
                require(Research.teamId(a)!=null&&Research.teamId(b)!=null&&!Research.teamId(a).equals(Research.teamId(b)),"solo teams");
                Batch.recover(a,route);Batch.recover(b,route);next();
            }
            case 2 -> {
                if(ticks<40)return;
                var file=ServerQuestFile.INSTANCE;
                for(var p:List.of(a,b)){
                    var team=file.getTeamData(p).orElseThrow();
                    require(team.isCompleted(Objects.requireNonNull(file.getQuest(0x5200000000000001L))),"missing manifest completion "+p);
                }
                pass("Two independent salvage claims, FTB Quests reflected both receipts");
                Batch.signal("jei");next();
            }
            case 3 -> {
                if(!Batch.both("jei"))return;
                deck.prepare(a,0);deck.prepare(b,1);next();
            }
            case 4 -> {
                if(!Batch.both("built"))return;
                deck.check(a,0);deck.check(b,1);
                pass("Locked lab, incomplete supplies, changed inventory, vetoed final block and exact three-stage build on both teams");
                next();
            }
            case 5 -> {
                if(!Batch.both("research"))return;
                deck.display(a,b);Batch.signal("showcase");next();
            }
            case 6 -> {
                if(!Batch.both("showcase"))return;
                ships[0]=deck.launch(a,0);ships[1]=deck.launch(b,1);
                Batch.signal("ramp");next();
            }
            case 7 -> {
                boolean ready=ships[0].step(a);
                if(!ships[1].step(b)||!ready)return;
                Batch.signal("observers");next();
            }
            case 8 -> {
                if(!Batch.both("peers"))return;
                require(players.getPlayerCount()==8,"expected eight connections");
                fleet=new FleetLoad(s,FleetTeams.form(s));
                next();
            }
            case 9 -> {
                if(!fleet.prepare())return;
                // Discard world-generation buffers before starting the timer. The measured
                // interval is left entirely to the collector chosen for this run.
                if(Boolean.getBoolean("sencly.qa.lean"))System.gc();
                Batch.signal("soak");next();
            }
            case 10 -> {
                require(players.getPlayerCount()==8,"lost connection during stress run");
                if(s.getTickCount()%1200==0)checkModuleReaders();
                if(!fleet.tick())return;
                checkModuleReaders();
                Batch.signal("complete");next();
            }
            default -> throw new AssertionError("unknown stage "+phase);
        }
    }
}
