package plan.sencly;

import static plan.sencly.Fixture.*;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import plan.sencly.research.TeamSeed;

@EventBusSubscriber(modid="sencly")
public final class ServerProbe {
    private static int wait, ticks;
    private static boolean active;
    private static EarlyLine line;
    private static DrawingProbe drawing;
    private static FreightProbe freight;
    private static FinaleProbe finale;
    private static boolean lineDone;
    private static BoundaryProbe remote;
    private static OrderProbe orders;
    private static GeneratorProbe generation;
    private static FluidLine pipes;

    @SubscribeEvent
    public static void start(ServerStartedEvent event){
        if(!PHASE.equals("runtime")&&!PHASE.equals("resume"))return;
        var server=event.getServer();
        try {
            guard(server);
            var world=server.overworld();
            plan.sencly.research.MatrixFlowProbe.check(world, PHASE.equals("resume"));
            if(PHASE.equals("runtime")){
                LiveRecipes.inspect(world,ServerQuestFile.INSTANCE,"runtime.json");
                TeamSeed.prepare(world,TEAM);
            }
            world.setChunkForced(0,0,true);
            var berth=new ChunkPos(ShipyardProbe.SITE);
            world.setChunkForced(berth.x,berth.z,true);
            world.getChunkAt(ShipyardProbe.SITE);
            world.getChunkAt(BASE);
            active=true;
        }catch(Throwable e){finish(server,e);}
    }

    @SubscribeEvent
    public static void after(ServerTickEvent.Post event){
        if(!active)return;
        ServerLevel world=event.getServer().overworld();
        try{
            if(freight==null){
                require(++wait<240,"forced chunk did not start ticking");
                if(!world.shouldTickBlocksAt(ChunkPos.asLong(BASE)))return;
                if(PHASE.equals("runtime")){
                    line=new EarlyLine(world);
                    LaserProbe.inspect(world);
                    GridProbe.inspect(world);
                    WarehouseFeed.inspect(world);
                    finale=new FinaleProbe(world,OrbitProbe.inspect(world));
                    ChemistryProbe.inspect(world);
                    WorkshopProbe.inspect(world);
                    drawing=new DrawingProbe(world);
                    ShipyardProbe.assemble(world,ShipyardProbe.SITE,TEAM);
                }
                freight=new FreightProbe(world,PHASE.equals("resume"));
                if(line==null){generation=new GeneratorProbe(world);pipes=new FluidLine(world);}
                return;
            }
            ticks++;
            if(generation!=null){generation.tick();if(generation.running())pipes.tick();}
            if(line!=null){
                if(finale!=null&&finale.complete(ticks))finale=null;
                if(!lineDone)lineDone=line.tick(ticks);
                if(!freight.step(ticks,lineDone))return;
                require(finale==null,"finale did not settle before restart");
                drawing.verify();
            }else{
                if(remote==null){
                    if(!freight.resume(ticks))return;
                    remote=new BoundaryProbe(freight);
                }
                if(orders==null){
                    if(!remote.tick())return;
                    orders=new OrderProbe(world);
                }
                if(!orders.tick())return;
                require(generation.done()&&pipes.done(),"shortened generator or fluid run");
                ShipyardProbe.resumed(world,TEAM);
            }
            var berth=new ChunkPos(ShipyardProbe.SITE);
            world.setChunkForced(berth.x,berth.z,false);
            world.setChunkForced(0,0,false);
            active=false;
            finish(event.getServer(),null);
        }catch(Throwable e){active=false;finish(event.getServer(),e);}
    }
}
