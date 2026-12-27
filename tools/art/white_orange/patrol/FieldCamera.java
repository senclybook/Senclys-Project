package plan.sencly;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import plan.sencly.arrival.Opening;
import plan.sencly.outpost.ArcSentry;
import plan.sencly.outpost.Relay;

/** Observe the normal arrival and the existing five-wave QA run. Never writes any game state. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class FieldCamera {
    private static final boolean ENABLED=Boolean.getBoolean("sencly.film") &&
            "opening".equals(System.getProperty("sencly.qa")) && Boolean.getBoolean("sencly.opening");
    private static final BlockPos FRONT=new BlockPos(6,214,6);
    private static final Direction[] SIDES={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    private static final Path FOLDER=Path.of("film");
    private static final ThreadPoolExecutor queue=new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4),work->Thread.ofPlatform().daemon(true).name("Field frame").unstarted(work),
            new ThreadPoolExecutor.CallerRunsPolicy());
    private static final long[] lastFire={Long.MIN_VALUE,Long.MIN_VALUE,Long.MIN_VALUE,Long.MIN_VALUE};
    private static boolean checked,landing,landed;
    private static int lastRole=-1,id,volley,line,resizes;
    private static long next;
    private static volatile Throwable failure;

    private static void log(String line) throws IOException {
        Files.writeString(FOLDER.resolve("events.tsv"),line+"\n",StandardOpenOption.CREATE,
                StandardOpenOption.APPEND);
    }

    private static void guard(Minecraft mc) throws IOException {
        var root=Path.of("").toRealPath();
        if(!root.equals(mc.gameDirectory.toPath().toRealPath()) || !root.endsWith("opening")
                || !root.getParent().getFileName().toString().matches("qa-patrol-[a-z0-9_]{8}")
                || !root.getParent().getParent().endsWith(".build")
                || !Files.readString(root.resolve(".sencly-qa")).equals("opening")
                || Files.exists(root.resolve("saves/ArrivalA"))||Files.exists(root.resolve("saves/ArrivalB")))
            throw new IllegalStateException("Only disposable arrival trials can use this camera");
        Files.createDirectory(FOLDER);
        checked=true;
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void size(ClientTickEvent.Pre event) {
        if(!ENABLED)return;
        try{
            var mc=Minecraft.getInstance();
            if(!checked)guard(mc);
            if(mc.getMainRenderTarget().width!=1280||mc.getMainRenderTarget().height!=720){
                if(++resizes>60)throw new IOException("Expected a 1280x720 game frame");
                mc.getWindow().setWidth(1280);
                mc.getWindow().setHeight(720);
                mc.resizeDisplay();
            }else resizes=0;
            if(failure!=null)throw new IOException("Could not write a game frame",failure);
        }catch(IOException e){throw new IllegalStateException(e);}
    }

    private static int relay(Minecraft mc,long now) throws IOException {
        var level=mc.level;
        if(level==null||mc.player==null||!mc.player.blockPosition().closerThan(FRONT,15.0)
                ||!level.hasChunkAt(FRONT))return -1;
        var state=level.getBlockState(FRONT);
        if(!state.is(Relay.BLOCK.get())||!(state.getBlock().getStateDefinition()
                .getProperty("role") instanceof IntegerProperty role))return -1;
        int value=state.getValue(role);
        if(value!=lastRole){
            lastRole=value;
            log("role\t"+now+"\t"+value+"\t"+level.getGameTime());
        }
        if(value!=3)return value;
        for(int i=0;i<SIDES.length;i++){
            var at=FRONT.relative(SIDES[i],3);
            if(!(level.getBlockEntity(at) instanceof ArcSentry.Battery gun))continue;
            var data=gun.getUpdateTag(level.registryAccess());
            long tick=data.getLong("LastShot");
            if(tick<=0||tick<=lastFire[i])continue;
            lastFire[i]=tick;
            log("shot\t"+now+"\t"+i+"\t"+tick+"\t"+data.getDouble("AimX")
                    +"\t"+data.getDouble("AimY")+"\t"+data.getDouble("AimZ"));
        }
        return value;
    }

    // Keep the filming client pointed at the feed even when window focus changes.
    // This observer is absent from the player pack and never takes over arrival shots.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void lock(net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        if(!ENABLED || !checked || Opening.elapsed()>=0 || lastRole<2)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.screen!=null || !mc.options.hideGui
                || !mc.player.blockPosition().closerThan(FRONT,10.0))return;
        event.setYaw(136);
        event.setPitch(lastRole==2?15:11);
        event.setRoll(0);
    }

    // Arrival restores the previous HUD preference in the normal Post handler.
    // Observe the finished image before that preference is restored.
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void frame(RenderFrameEvent.Post event) {
        if(!ENABLED||!checked||failure!=null)return;
        try{
            var mc=Minecraft.getInstance();
            if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return;
            long now=Util.getMillis(), ms=Opening.elapsed();
            int role=relay(mc,now);
            if(ms>=0&&!landed)landing=true;
            if(ms<0&&landing){landed=true;landing=false;}
            if(!mc.options.hideGui||mc.screen!=null||now<next)return;
            String take;
            if(landing)take="arrival";
            else if(role==2&&line<170&&volley==0){take="line";line++;}
            else if(role==3&&volley<600){take="volley";volley++;}
            else return;
            if(++id>1100)throw new IOException("Frame budget exceeded");
            next=Math.max(now+15,next+50);
            var picture=Screenshot.takeScreenshot(mc.getMainRenderTarget());
            var file=FOLDER.resolve(String.format(java.util.Locale.ROOT,"%05d.png",id));
            log("frame\t"+now+"\t"+take+"\t"+id+"\t"+ms+"\t"+role);
            queue.execute(()->{
                try(picture){picture.writeToFile(file);}
                catch(Throwable problem){failure=problem;}
            });
        }catch(Exception problem){failure=problem;}
    }
}
