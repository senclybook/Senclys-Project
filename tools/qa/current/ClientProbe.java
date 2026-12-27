package plan.sencly;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import plan.sencly.arrival.Opening;
import plan.sencly.multiblock.ProjectorProbe;
import static plan.sencly.Fixture.*;

/** A single render session covers landing, JEI, construction, first flights and the soak. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class ClientProbe {
    private static final BeltSight sight=new BeltSight();
    private static boolean started,opening,joined,checked,stopped,connected,profiling,released;
    private static int phase,ticks,frames,step,resizeTicks;
    private static long last;
    private static final StringBuilder frameTimes=new StringBuilder("unix_ms,frame_us\n");
    private static final ArrayList<Observer> observers=new ArrayList<>();
    private static void finish(Throwable cause){
        if(stopped)return;
        stopped=true;profiling=false;
        try{
            if(last!=0)Files.writeString(Path.of("frames.csv"),frameTimes);
            for(var peer:observers)peer.close();
            if(cause==null){
                Files.writeString(Path.of("CLIENT-PASS"),LOG,StandardOpenOption.CREATE_NEW);
            }else{
                cause.printStackTrace();
                var text=new StringWriter();cause.printStackTrace(new PrintWriter(text));
                Files.writeString(Path.of("CLIENT-FAIL"),LOG.toString()+text,StandardOpenOption.CREATE_NEW);
            }
        }catch(Throwable problem){problem.printStackTrace();}
        Minecraft.getInstance().stop();
    }
    @SubscribeEvent public static void integrated(ServerTickEvent.Post event){
        if(Batch.CLIENT)Smoke.observe(event.getServer());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void before(RenderFrameEvent.Pre event){
        if(!Batch.CLIENT||stopped)return;
        if(Opening.elapsed()>=0&&!Minecraft.getInstance().options.hideGui)finish(new AssertionError("visible HUD during arrival"));
    }
    @SubscribeEvent public static void after(RenderFrameEvent.Post event){
        if(!profiling)return;
        try{sight.observe(Minecraft.getInstance(),event);}catch(Throwable error){finish(error);return;}
        long now=System.nanoTime();
        if(last!=0)frameTimes.append(System.currentTimeMillis()).append(',').append((now-last)/1000).append('\n');
        last=now;frames++;
    }
    static void shot(String name)throws IOException{
        Files.createDirectories(Path.of("screenshots"));
        try(var frame=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){
            frame.writeToFile(Path.of("screenshots",name+".png"));
        }
    }
    private static boolean readyForScreens(Minecraft mc) {
        if(!Batch.FLEET)return true;
        var window=mc.getWindow();
        int width=Integer.getInteger("sencly.window.width",0);
        int height=Integer.getInteger("sencly.window.height",0);
        if(width<=0||height<=0)return true;
        if(window.getWidth()==width&&window.getHeight()==height
                &&mc.getMainRenderTarget().width==width&&mc.getMainRenderTarget().height==height
                &&window.getGuiScaledHeight()>=240){
            resizeTicks=0;
            return true;
        }
        // A minimized splash can hand Windows a zero-size drawable. Reallocate
        // Minecraft's actual offscreen render target, without restoring or
        // activating the OS window or stealing focus from the player.
        require(++resizeTicks<60,"test display did not reach "+width+"x"+height);
        window.setWidth(width);
        window.setHeight(height);
        mc.resizeDisplay();
        return false;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void tick(ClientTickEvent.Post event){
        if(!Batch.CLIENT||stopped)return;
        var mc=Minecraft.getInstance();
        try{
            if(!started){
                Batch.guard();started=true;opening=Boolean.getBoolean("sencly.opening");
                require(Batch.USERS[Batch.ACTOR].equals(mc.getUser().getName()),"unexpected player");
            }
            if(!readyForScreens(mc))return;
            if(opening){
                if(!Smoke.tick(mc))return;
                opening=false;
                if(!Batch.FLEET){finish(null);return;}
            }
            if(!joined){
                if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null||++ticks<20)return;
                if(!checked){
                    require("zh_cn".equals(mc.getLanguageManager().getSelected()),"language");
                    var window=mc.getWindow();
                    pass("Chinese client "+window.getWidth()+"x"+window.getHeight()+" UI x"+window.getGuiScale());
                    // Release temporary loader data before bringing up another local JVM.
                    if(Boolean.getBoolean("sencly.qa.lean"))System.gc();
                    Batch.report("title");checked=true;
                }
                if(!Batch.ready("join"))return;
                joined=true;
                var server=new ServerData("IsolatedQA","127.0.0.1:"+Batch.PORT,ServerData.Type.LAN);
                ConnectScreen.startConnecting(mc.screen,mc,new ServerAddress("127.0.0.1",Batch.PORT),server,false,null);
                return;
            }
            if(mc.screen instanceof DisconnectedScreen||mc.screen instanceof net.neoforged.neoforge.client.gui.ModMismatchDisconnectedScreen){
                if(phase==8){finish(null);return;}
                throw new AssertionError("disconnected "+mc.screen.getClass().getSimpleName()+" (see console.log for channel details)");
            }
            if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return;
            if(!connected){connected=true;Batch.report("joined");}
            play(mc);
        }catch(Throwable problem){finish(problem);}
    }
    private static void play(Minecraft mc)throws Exception{
        switch(phase){
            case 0 -> {
                if(Batch.ready("jei")&&JeiProbe.tick(mc)){Batch.report("jei");phase++;}
            }
            case 1 -> {
                if(ProjectorProbe.done()){
                    if(++step>=20){
                        shot("site-bill-after");mc.setScreen(null);phase++;step=0;
                    }
                }else{
                    String key=ProjectorProbe.act(mc);
                    if(!key.isEmpty())shot("site-"+key);
                }
            }
            case 2 -> {
                if(++step>=20){shot("formed");Batch.report("built");phase++;step=0;}
            }
            case 3 -> {
                if(mc.screen instanceof TeamTechScreen&&++step>=22){
                    shot("research");mc.setScreen(null);Batch.report("research");phase++;step=0;
                }
            }
            case 4 -> {
                if(Batch.ready("showcase")&&++step>=60){
                    shot(Batch.ACTOR==0?"harbor":"yard");
                    Batch.report("showcase");phase++;step=0;
                }
            }
            case 5 -> {
                if(Batch.ready("observers")){
                    if(Boolean.getBoolean("sencly.qa.lean"))System.gc();
                    phase++;step=0;return;
                }
                FlightTrial.tick(mc);
            }
            case 6 -> {
                if(Batch.ACTOR==0){
                    if(observers.size()<6&&++step%30==0)observers.add(new Observer(mc,Batch.PORT,observers.size()));
                    for(var peer:observers)peer.tick();
                    if(observers.size()<6||observers.stream().anyMatch(p->!p.loaded()))return;
                }
                Batch.report("peers");phase++;step=0;
            }
            case 7 -> {
                for(var peer:observers)peer.tick();
                if(!released&&last==0&&Boolean.getBoolean("sencly.qa.lean")&&Batch.ready("districts-ready")){
                    released=true;
                    if(!Batch.ready("soak"))System.gc();
                    Batch.report("settled");
                }
                if(!profiling&&last==0&&Batch.ready("soak")){profiling=true;shot("load-empty");}
                if(profiling&&step==0&&Batch.ready("loaded-field")){shot("load-flow");step=1;}
                if(profiling&&Batch.ready("drain"))profiling=false;
                if(Batch.ready("complete")){
                    sight.verify();
                    profiling=false;
                    require(frames>0,"no rendered frames");
                    pass("Rendered "+frames+" stress frames, "+observers.size()+" auxiliary connections");
                    Batch.report("done");phase++;step=0;
                }
            }
            case 8 -> {
                if(++step<8)return;
                // Use the normal leave-world path, then let the server observe zero connections.
                for(var peer:observers)peer.close();
                observers.clear();
                mc.level.disconnect();
                mc.disconnect(new TitleScreen());
                finish(null);
            }
            default -> throw new AssertionError("phase "+phase);
        }
    }
}
