package plan.sencly;

import java.nio.file.Path;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.client.event.InputEvent;
import plan.sencly.arrival.Opening;
import plan.sencly.arrival.OpeningCue;
import static plan.sencly.Fixture.*;

/** Two distinct fresh saves, a reopen and a skip in the same client launch. */
final class Smoke {
    private static final int[] CUTS={730,3270,4530,5500,7630};
    private static final String[] SHOTS={"bay","carrier","impact","escape","surface"};
    private static final String[] SAVES={"ArrivalA","ArrivalA","ArrivalB"};
    private static final long[] SEEDS={832881L,832881L,328L};
    private static volatile String watching;
    private static volatile BlockPos wreck;
    private static volatile boolean pending,recover,claimed,defense;
    private static volatile Throwable error;
    private static int session,title,ticks,shot,settle;
    private static boolean launched,air,skipped;
    private static BlockPos first;
    private static long start,last;
    private Smoke(){}
    static void observe(MinecraftServer s){
        String save=watching;
        if(save==null||s.isDedicatedServer()||error!=null)return;
        try{
            var members=s.getPlayerList().getPlayers();
            if(members.isEmpty())return;
            require(s.getWorldPath(LevelResource.ROOT).toRealPath().equals(Path.of("saves",save).toRealPath()),"wrong integrated world");
            var player=members.getFirst();
            var w=s.overworld();
            if(defense){SentryTrial.server(w,player);return;}
            var route=Route.get(w);
            if(route.wreck==null)return;
            var target=route.wreck;
            if(route.deferred)require(!w.getBlockState(target).is(Blocks.BARREL),"wreck already present during opening");
            pending=route.deferred;
            wreck=target;
            if(recover&&!claimed){
                Batch.recover(player,route);claimed=true;
            }
        }catch(Throwable t){error=t;}
    }
    private static void next(Minecraft mc){
        watching=null;
        mc.level.disconnect();mc.disconnect(new TitleScreen());mc.setScreen(new TitleScreen());
        wreck=null;pending=false;recover=false;claimed=false;
        launched=false;session++;title=ticks=shot=settle=0;start=last=0;air=false;
    }
    static boolean tick(Minecraft mc)throws Exception{
        if(error!=null)throw new AssertionError("integrated server",error);
        if(session==3)return mc.screen instanceof TitleScreen&&mc.getOverlay()==null&&++title>25;
        if(defense){
            SentryTrial.client(mc);
            if(SentryTrial.done()){
                defense=false;
                next(mc);
            }
            return false;
        }
        if(launched&&(mc.screen instanceof BackupConfirmScreen||mc.screen instanceof ConfirmScreen)){
            var buttons=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
            int index=mc.screen instanceof BackupConfirmScreen?1:0;
            if(buttons.size()>index)buttons.get(index).onPress();
            return false;
        }
        if(!launched&&mc.screen instanceof TitleScreen&&mc.getOverlay()==null){
            if(++title<22)return false;
            if(session==0)ClientProbe.shot("title");
            launched=true;
            String save=SAVES[session];watching=save;
            if(session==1){
                mc.createWorldOpenFlows().openWorld(save,()->error=new AssertionError("reopen failed"));
            }else{
                var settings=new LevelSettings(save,GameType.SURVIVAL,false,Difficulty.PEACEFUL,true,
                    new GameRules(),WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(save,settings,new WorldOptions(SEEDS[session],false,false),
                    WorldPresets::createNormalWorldDimensions,mc.screen);
            }
            return false;
        }
        if(mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null)return false;
        require(++ticks<850,"arrival timeout "+session+" "+wreck+" deferred "+pending);
        long ms=Opening.elapsed();
        var target=wreck;
        if(session==1){
            require(ms<0&&!OpeningCue.pending,"replayed opening on existing save");
            if(ticks>=50&&!recover){
                require(first.equals(target)&&!pending,"existing site changed");
                recover=true;
            }
            if(claimed&&ticks>=78){
                pass("Reloaded the first terrain, no repeated film, one kit and one black box");
                next(mc);
            }
            return false;
        }
        if(ms>=0){
            if(start==0)start=Util.getMillis()-ms;
            if(ms>850&&ms<5000&&mc.gameRenderer.getMainCamera().getPosition().y>mc.player.getY()+12)air=true;
            if(shot<CUTS.length&&ms>=CUTS[shot]){
                require(pending&&target!=null&&OpeningCue.target.equals(target)&&!mc.level.getBlockState(target).is(Blocks.BARREL),
                        "premature wreck or stale coordinates "+target);
                ClientProbe.shot((session==0?"intro-":"skip-")+SHOTS[shot++]);
            }
            if(session==2&&ms>2050&&!skipped){
                Opening.key(new InputEvent.Key(87,0,1,0));skipped=true;
                require(!OpeningCue.pending&&Opening.elapsed()<0,"skip ignored");
            }
        }else if(start>0){
            if(last==0)last=Util.getMillis();
            if(pending||target==null||!mc.level.getBlockState(target).is(Blocks.BARREL)||++settle<18)return false;
            require(!OpeningCue.pending&&!mc.options.hideGui&&mc.gameRenderer.getMainCamera().getPosition()
                .distanceTo(mc.player.getEyePosition())<1.0,"HUD or camera not restored");
            require(air&&OpeningCue.target.equals(target),"actual world flyover");
            if(session==0){
                require(shot==CUTS.length&&last-start>=Opening.LENGTH&&last-start<Opening.LENGTH+1800,"cinematic "+(last-start));
                first=target;
                pass("Full cinematic on first save: "+(last-start)+" ms, five frames, actual site "+target);
            }else{
                require(skipped&&last-start<Opening.LENGTH&&!target.equals(first),"second seed or skip");
                pass("New terrain: "+target+" and instant skip at "+(last-start)+" ms");
            }
            ClientProbe.shot("landed-"+session);
            if(session==2)defense=true;else next(mc);
        }
        return false;
    }
}
