package plan.sencly;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import plan.sencly.arrival.Opening;
import plan.sencly.stellaris.ChartTrial;
import plan.sencly.stellaris.LightTrial;
import static plan.sencly.Fixture.*;

/** Only injected into a disposable local test instance by tools/console_trial.py. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class ConsoleTrial {
    private ConsoleTrial(){}
    static final String WORLD="ConsoleProof";
    private static final boolean RESEARCH=Files.isRegularFile(Path.of(".research-trial"));
    private static final ArrayList<Long> frames=new ArrayList<>();
    private static final StringBuilder failures=new StringBuilder();
    private static int phase,ticks,hoverFrames,mouseX,mouseY;
    private static long last;
    private static String snapshot;
    private static Field pointerX,pointerY;
    private static double oldX,oldY;

    public static void passStep(String message){pass(message);}
    public static void shot(String name)throws IOException{ClientProbe.shot(name);}
    public static void preview(String name,int x,int y){
        require(snapshot==null&&Minecraft.getInstance().screen!=null,"preview must have one live screen");
        mouseX=x;mouseY=y;snapshot=name;hoverFrames=0;
    }
    // Move only the test client's readout while rendering. No OS cursor or game input is synthesized.
    @SubscribeEvent public static void before(RenderFrameEvent.Pre event)throws ReflectiveOperationException{
        if(snapshot==null)return;
        var mc=Minecraft.getInstance();
        var window=mc.getWindow();
        oldX=mc.mouseHandler.xpos();oldY=mc.mouseHandler.ypos();
        pointerX.setDouble(mc.mouseHandler,(mouseX+.25)*window.getScreenWidth()/window.getGuiScaledWidth());
        pointerY.setDouble(mc.mouseHandler,(mouseY+.25)*window.getScreenHeight()/window.getGuiScaledHeight());
    }
    @SubscribeEvent public static void after(RenderFrameEvent.Post event)throws Exception{
        if(phase>=2&&phase<=4){
            long now=System.nanoTime();
            if(last!=0&&snapshot==null)frames.add((now-last)/1000);
            last=now;
        }
        if(snapshot==null)return;
        var mc=Minecraft.getInstance();
        pointerX.setDouble(mc.mouseHandler,oldX);pointerY.setDouble(mc.mouseHandler,oldY);
        if(++hoverFrames>=6){
            shot(snapshot);
            snapshot=null;last=0;
        }
    }
    private static void finish(Minecraft mc)throws IOException{
        if(!frames.isEmpty()){
            Collections.sort(frames);
            LOG.append("Frame intervals during console checks (us): ").append(frames.size())
                .append(" samples; median ").append(frames.get(frames.size()/2))
                .append(", p95 ").append(frames.get(frames.size()*95/100)).append('\n');
        }
        var file=Path.of(failures.isEmpty()?"CLIENT-PASS":"CLIENT-FAIL");
        Files.writeString(file,LOG.toString()+failures);
        phase=8;mc.stop();
    }
    private static void advance(){phase++;ticks=0;}
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void tick(ClientTickEvent.Post event)throws Exception{
        if(!PHASE.equals("console")||phase>=8)return;
        var mc=Minecraft.getInstance();
        try{
            require(++ticks<(RESEARCH?2400:1700),"timed out in phase "+phase);
            if(phase==0){
                if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null||ticks<24)return;
                require("console".equals(Files.readString(Path.of(".sencly-qa")).strip())&&
                    !Files.exists(Path.of("saves",WORLD)),"expected a fresh isolated client");
                require("zh_cn".equals(mc.getLanguageManager().getSelected()),"Chinese locale");
                var window=mc.getWindow();
                if(window.getWidth()!=1120||window.getHeight()!=684){
                    window.setWidth(1120);window.setHeight(684);mc.resizeDisplay();return;
                }
                pointerX=MouseHandler.class.getDeclaredField("xpos");
                pointerY=MouseHandler.class.getDeclaredField("ypos");
                pointerX.setAccessible(true);pointerY.setAccessible(true);
                advance();
                var settings=new LevelSettings(WORLD,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,
                    new GameRules(),WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(WORLD,settings,new WorldOptions(172835L,false,false),
                    WorldPresets::createNormalWorldDimensions,mc.screen);
                return;
            }
            if(phase==1){
                if(mc.screen instanceof ConfirmScreen){
                    var list=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
                    if(!list.isEmpty())list.getFirst().onPress();return;
                }
                if(mc.level==null||mc.player==null||Opening.elapsed()>=0||MatrixJei.runtime==null||
                    mc.player.tickCount<90||mc.getOverlay()!=null)return;
                require(mc.hasSingleplayerServer()&&!mc.getSingleplayerServer().isPublished(),"private world required");
                mc.setScreen(null);mc.options.hideGui=true;
                pass("Chinese client, private creative world, JEI runtime and local navigation registered");
                advance();return;
            }
            if(phase==7){
                if(mc.screen instanceof TitleScreen&&ticks>=15)finish(mc);
                return;
            }
            if(snapshot!=null)return;
            if(phase==2&&RESEARCH){
                if(ResearchTrial.tick(mc)){
                    mc.level.disconnect();mc.disconnect(new TitleScreen());mc.setScreen(new TitleScreen());
                    phase=7;ticks=0;
                }
            }else if(phase==2&&ChartTrial.tick(mc))advance();
            else if(phase==3&&DeckTrial.tick(mc))advance();
            else if(phase==4&&OrbitTrial.tick(mc))advance();
            else if(phase==5&&JeiProbe.tick(mc))advance();
            else if(phase==6&&LightTrial.tick(mc)){
                pass("Light meter and wall: extractor held and stowed, starship nearby, moving away and removed");
                mc.level.disconnect();mc.disconnect(new TitleScreen());mc.setScreen(new TitleScreen());advance();
            }
        }catch(Throwable e){
            var out=new StringWriter();e.printStackTrace(new PrintWriter(out));
            failures.append("Phase ").append(phase).append('\n').append(out);
            e.printStackTrace();
            if(!RESEARCH&&phase>=2&&phase<=5){
                snapshot=null;mc.setScreen(null);advance();
            }else finish(mc);
        }
    }
}
