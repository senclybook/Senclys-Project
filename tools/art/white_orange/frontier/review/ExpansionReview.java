package plan.sencly;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import plan.sencly.arrival.Opening;
import plan.sencly.multiblock.MultiblockBlueprint.Role;
import plan.sencly.research.Research;

/** One isolated flat world, one session, no player credentials or installed worlds. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class ExpansionReview {
    private static final String WORLD="AnnexAtelier";
    private static final boolean ENABLED="expansion".equals(System.getProperty("sencly.qa"));
    private record Camera(String name,double x,double y,double z,double xx,double yy,double zz,int fov,int time){
        float yaw(){return (float)Math.toDegrees(Math.atan2(x-xx,zz-z));}
        float pitch(){return (float)Math.toDegrees(Math.atan2(y-yy,Math.hypot(xx-x,zz-z)));}
        void apply(ServerPlayer p){
            var w=p.serverLevel();
            w.setDayTime(time);
            p.teleportTo(w,x,y-p.getEyeHeight(),z,yaw(),pitch());
            p.fallDistance=0;
        }
    }
    // World coordinates denote the eye. Avoid the other test machines in oblique shots.
    private static final List<Camera> SHOTS=List.of(
        new Camera("works",43,201,-54, 0,163,1, 51,2600),
        new Camera("coils",-27,176,-37, -19,171.5,-21, 52,2300),
        new Camera("induction",-6,173.7,-31, -12.6,171.2,-21, 46,4000),
        new Camera("optics",10,176.4,-38, 16.5,171.5,-21.4, 46,3850),
        new Camera("exposure",15,175,-31, 22.5,171.6,-21.5, 47,3950),
        new Camera("columns", -34,181,-24, -18.1,177,-3.1, 55,2700),
        new Camera("reflux",-4,188,-13, -11.6,183.6,-3.4, 53,4000),
        new Camera("legacy-top",-24.4,184.2,-11.7, -18.5,181.7,-3.5, 50,3200),
        new Camera("assembly",31.5,181.5,-18.2, 17,170.5,0, 48,4050),
        new Camera("new-bays",15.1,174.4,11.6, 10.3,172,3.9, 57,5000),
        new Camera("sea-port",36,190,-3, 12,179,22, 46,4450),
        new Camera("cargo-hall",33,175.8,12.4, 24.5,171,20.5, 51,3150),
        new Camera("port-lights",-10,184,2.8, 12.6,179.4,22.4, 56,12820),
        new Camera("stars",-22,177.5,3.7, -20.5,172.5,19.5, 54,11750),
        new Camera("hot-glass",-11.8,174.3,5.7, -13.5,173.2,17.1, 47,12600),
        new Camera("cold-glass",-25.8,174.3,5.7, -27.5,173.2,17.1, 47,12600));
    // Keep the previous album reproducible. The additional field set is built
    // only after the inventory photo and only for the main-line rehearsal.
    private static final int FIELD_START=SHOTS.size()+EquipmentReview.size();
    private static final List<Camera> FIELD=Boolean.getBoolean("sencly.front.art")?List.of(
        new Camera("front-battery",-9.6,175.4,33.3,-12.5,170.15,39.25,44,3150),
        new Camera("front-sentry",-16.55,171.42,35.18,-14.45,170.56,37.47,39,2700),
        new Camera("front-laser",-8.90,171.50,34.60,-10.5,170.54,37.5,32,4050),
        new Camera("front-mortar",-13.0,173.50,39.30,-14.50,170.65,41.50,31,5350),
        new Camera("front-shield",-9.9,171.30,38.40,-10.5,170.6,41.50,33,12450),
        new Camera("front-relays",-3.05,171.72,34.1,-2.5,170.78,39.5,49,12650),
        new Camera("front-energized",-5,175.3,34.8,-10.5,171.2,41.5,50,12900),
        new Camera("front-isolated",-5,175.3,34.8,-10.5,171.2,41.5,50,12900)):List.of();
    private static boolean placed;
    private static volatile int wanted=-1,ready=-1;
    private static volatile boolean finished,stopped;
    private static volatile Throwable problem;
    private static Throwable inspection;
    private static volatile List<ExpansionScene.Sample> samples;
    private static int delay,age,frames,live,resizeAttempts;
    private static boolean launched;
    private static final StringBuilder LOG=new StringBuilder();
    private static void pass(String value){
        LOG.append(value).append('\n');
        System.out.println("[Expansion] "+value);
    }
    private static void require(boolean success,String text){if(!success)throw new AssertionError(text);}
    @SubscribeEvent public static void server(ServerTickEvent.Post ev){
        if(!ENABLED||finished||stopped||problem!=null||wanted<0)return;
        try{
            var server=ev.getServer();
            if(server.isDedicatedServer()||server.getPlayerCount()!=1)return;
            var p=server.getPlayerList().getPlayers().getFirst();
            var w=server.overworld();
            if(live==0){
                if(p.tickCount<40||Research.teamId(p)==null||Route.get(w).deferred)return;
                require(server.getWorldPath(LevelResource.ROOT).toRealPath().equals(Path.of("saves",WORLD).toRealPath()),"Wrong world");
                w.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);
                w.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,server);
                w.setWeatherParameters(200000,0,false,false);
                p.setGameMode(GameType.CREATIVE);
                ExpansionScene.build(p);
                samples=ExpansionScene.samples();
                p.setGameMode(GameType.SPECTATOR);
                p.teleportTo(w,0,208,-18,10,60);
                live++;return;
            }
            ExpansionScene.tick(p);
            if(placed)FrontierScene.keep(w);
            if(++live<270||wanted==ready)return;
            int index=wanted;
            if(index==FIELD_START+FIELD.size()){
                if(placed)pass(FrontierScene.inspectServer(w));
                ExpansionScene.verify(p);ExpansionScene.release(p);
                pass("12 machines, two legacy lifts, hot and cold stars and powered chemistry verified");
                finished=true;return;
            }
            if(index==0)ExpansionScene.verify(p);
            if(index>=FIELD_START){
                if(!placed){
                    p.setGameMode(GameType.SPECTATOR);
                    FrontierScene.install(w);
                    FrontierScene.keep(w);
                    placed=true;
                }
                var camera=FIELD.get(index-FIELD_START);
                FrontierScene.switchAt(w,camera.name());
                camera.apply(p);
            }else if(index>=SHOTS.size())EquipmentReview.stage(p,index-SHOTS.size());
            else SHOTS.get(index).apply(p);
            ready=index;
        }catch(Throwable t){problem=t;}
    }
    private static void inspect(Minecraft mc)throws Exception{
        var desired=new HashMap<String,String>();
        for(String row:Files.readAllLines(Path.of("display.tsv"))){
            int split=row.indexOf('\t');
            require(split>0,"Invalid display row");
            desired.put(row.substring(0,split),row.substring(split+1));
        }
        int total=0,ports=0,newCells=0,hot=0,cold=0;
        var random=RandomSource.create(5281);
        for(var sample:samples){
            var pos=sample.at();
            var slot=sample.slot();
            require(mc.level.hasChunkAt(pos),"Unloaded cell "+pos);
            var state=mc.level.getBlockState(pos);
            String id=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            String key=sample.site()+" "+sample.grade()+" "+slot.lx()+" "+slot.ly()+" "+slot.lz();
            boolean expected=id.equals(desired.get(key));
            var model=mc.getBlockRenderer().getBlockModel(state);
            var data=model.getModelData(mc.level,pos,state,ModelData.EMPTY);
            boolean coated=false;
            int moving=0;
            for(var face:new Direction[]{null,Direction.UP,Direction.DOWN,Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST}){
                for(var quad:model.getQuads(state,face,random,data,null)){
                    var sprite=quad.getSprite().contents();
                    require(!sprite.name().getPath().equals("missingno"),"Missing sprite "+key);
                    if(!sprite.name().getNamespace().equals("sencly_docks"))continue;
                    coated=true;
                    if(sprite.getUniqueFrames().limit(2).count()>1)moving++;
                }
            }
            require(coated==expected,"Skin mismatch "+key+" at "+pos+" "+id+" wanted "+expected);
            if(slot.role().port()||slot.role()==Role.CONTROLLER){
                require(!coated,"Covered socket "+key);
                ports++;
            }
            if(coated){total++;if(sample.annex())newCells++;}
            if(sample.site().equals("artificial_star")){
                if(sample.working())hot+=moving;else cold+=moving;
            }
        }
        require(newCells>200&&hot>0&&cold==0,"Missing annex or false lamp "+newCells+" / "+hot+" / "+cold);
        pass(samples.size()+" checked positions, "+total+" skins, "+newCells+" on expansions, "+ports+" clear access points");
        pass("Moving star faces "+hot+" under load and "+cold+" cold");
    }
    private static void finish(Minecraft mc,Throwable t){
        stopped=true;
        try{
            var body=new StringWriter();
            if(t!=null){t.printStackTrace();t.printStackTrace(new PrintWriter(body));}
            Files.writeString(Path.of(t==null?"CLIENT-PASS":"CLIENT-FAIL"),LOG.toString()+body,StandardOpenOption.CREATE_NEW);
        }catch(Throwable cause){cause.printStackTrace();}
        mc.stop();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void client(ClientTickEvent.Post ev){
        if(!ENABLED||stopped)return;
        var mc=Minecraft.getInstance();
        try{
            if(problem!=null)throw new AssertionError("Expansion scene",problem);
            if(!FIELD.isEmpty()&&(mc.getMainRenderTarget().width!=1920||mc.getMainRenderTarget().height!=1080)){
                require(++resizeAttempts<60,"Could not allocate 1920x1080 photo target");
                mc.getWindow().setWidth(1920);
                mc.getWindow().setHeight(1080);
                mc.resizeDisplay();
                return;
            }
            resizeAttempts=0;
            if(finished){
                EquipmentReview.verify();
                if(inspection!=null)throw new AssertionError("Appearance inspection",inspection);
                pass("Validated 8 tools across 64 item display contexts");
                finish(mc,null);return;
            }
            if(!launched){
                if(!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null||++delay<25)return;
                var home=Path.of("").toRealPath();
                require(home.equals(mc.gameDirectory.toPath().toRealPath())&&home.endsWith("expansion")
                    &&home.getParent().getFileName().toString().matches("qa-annex-[a-z0-9_]{8}")
                    &&home.getParent().getParent().endsWith(".build")
                    &&Files.readString(home.resolve(".sencly-qa")).equals("expansion")
                    &&Files.isRegularFile(home.resolve("display.tsv")),"No isolated QA guard");
                for(String n:List.of("saves","screenshots")){
                    var target=home.resolve(n);
                    if(Files.exists(target,LinkOption.NOFOLLOW_LINKS)){
                        require(target.equals(target.toRealPath())&&Files.isDirectory(target),"Redirected "+n);
                        try(var children=Files.list(target)){require(children.findAny().isEmpty(),"Existing "+n);}
                    }
                }
                launched=true;
                var settings=new LevelSettings(WORLD,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(WORLD,settings,new WorldOptions(8173261L,false,false),
                    ctx->ctx.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(),mc.screen);
                return;
            }
            if(mc.level==null&&(mc.screen instanceof BackupConfirmScreen||mc.screen instanceof ConfirmScreen)){
                var choices=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
                int index=mc.screen instanceof BackupConfirmScreen?1:0;
                if(choices.size()>index)choices.get(index).onPress();
                return;
            }
            if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return;
            if(Opening.elapsed()>=0){Opening.key(new InputEvent.Key(87,0,1,0));return;}
            require(++age<2400,"Timed out at view "+wanted);
            if(wanted<0){wanted=0;return;}
            if(ready!=wanted)return;
            if(wanted>=SHOTS.size()&&wanted<FIELD_START){
                String name=EquipmentReview.focus(mc,wanted-SHOTS.size());
                if(name==null)return;
                try(var screen=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                    screen.writeToFile(Path.of("screenshots",name+".png"));
                }
                pass("Photographed "+name);
                if(++wanted==FIELD_START)EquipmentReview.leave(mc);
                age=0;return;
            }
            if(mc.screen!=null){mc.setScreen(null);return;}
            var view=wanted>=FIELD_START?FIELD.get(wanted-FIELD_START):SHOTS.get(wanted);
            mc.options.hideGui=true;
            if(mc.options.fov().get()!=view.fov())mc.options.fov().set(view.fov());
            if(mc.player.getEyePosition().distanceToSqr(view.x(),view.y(),view.z())>.09)return;
            mc.player.setYRot(view.yaw());mc.player.setXRot(view.pitch());
            if(++frames<(wanted==0||wanted==FIELD_START?140:65))return;
            if(wanted==FIELD_START){
                try{pass(FrontierScene.inspect(mc));}catch(AssertionError ex){inspection=ex;ex.printStackTrace();}
            }
            if(wanted==0){
                try{inspect(mc);}catch(AssertionError ex){inspection=ex;ex.printStackTrace();}
            }
            if(wanted>=FIELD_START)FrontierScene.verifyPower(mc.level,view.name());
            Files.createDirectories(Path.of("screenshots"));
            try(var screen=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                screen.writeToFile(Path.of("screenshots",view.name()+".png"));
            }
            pass("Photographed "+view.name());
            age=frames=0;wanted++;
        }catch(Throwable t){finish(mc,t);}
    }
}
