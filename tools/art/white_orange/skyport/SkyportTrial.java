package plan.sencly;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.lwjgl.glfw.GLFW;
import plan.sencly.arrival.Opening;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.outpost.*;
import plan.sencly.research.Research;

/** Builds a new creative world and verifies a separately packaged copy. Never loaded by the player. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class SkyportTrial {
    private static final String PHASE=System.getProperty("sencly.qa","");
    private static final boolean GUEST=PHASE.equals("skyport_guest");
    private static final boolean ENABLED=Boolean.getBoolean("sencly.skyport") && (PHASE.equals("expansion") || GUEST);
    private static final String WORLD=GUEST?"Sencly-Skyport":"SkyportForge";
    private static final String USER=GUEST?"CloudVisitor":"CloudWelder";
    private static final int CLOCK=3450;
    private static final long SEED=832881L;
    private static final StringBuilder LOG=new StringBuilder();
    private static final Set<ChunkPos> held=new LinkedHashSet<>();
    private static int delay,age,frames,resize,orderTicks;
    private static volatile boolean entered,done,stopped,orderSent;
    private static volatile Throwable error;
    private static volatile int next=-1,positioned=-1;
    private static int stage,ticks,wait,placed,startCount,baseline;
    private static Raid raid;

    private record View(String key,double x,double y,double z,double atX,double atY,double atZ,int fov,int clock){
        float yaw(){return (float)Math.toDegrees(Math.atan2(x-atX,atZ-z));}
        float pitch(){return (float)Math.toDegrees(Math.atan2(y-atY,Math.hypot(atX-x,atZ-z)));}
        void apply(ServerPlayer p){
            var w=p.serverLevel();
            w.setDayTime(clock);
            p.teleportTo(w,x,y-p.getEyeHeight(),z,yaw(),pitch());
            p.fallDistance=0;
        }
    }
    private static final List<View> VIEWS=List.of(
        new View("arrival",-1.5,170.62,-25.5,-1.5,172,2,70,CLOCK),
        new View("cloudport",54,213,-65,6,165,16,53,3800),
        new View("manifest",-3.3,171.45,-24.9,-4.95,170.65,-21.55,48,3050),
        new View("sorting",-12.3,174.9,-10.5,-23.5,169.6,-12.1,52,3100),
        new View("storage",-11.9,171.7,-12.5,-13.9,170.45,-14.2,44,2750),
        new View("smelting",-19.9,172.1,-11.65,-22.9,170.85,-14.5,45,3560),
        new View("outfit",44.8,172.5,-10.3,56,171.2,-12.6,65,4000),
        new View("lockers",55.7,171.45,-15.7,56.2,170.95,-19.5,49,3750),
        new View("walkway",33.7,171.2,-11.5,51,170,-11.5,62,3600),
        new View("bastion",17.5,185,82,-1.5,168.7,59.5,54,2100),
        new View("bunkers",-3.2,171.4,40.1,-5.8,169.5,43.8,55,3850),
        new View("guns",2.8,171.6,65.3,-1.45,169.2,61.5,65,11680),
        new View("keel",-35,129,55,-.5,160.5,3.5,51,4050),
        new View("night",-60,193,53,3,171,12,58,12800)
    );

    private static void need(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
    }
    private static synchronized void pass(String text){
        LOG.append(text).append('\n');
        System.out.println("[Skyport] "+text);
    }

    private static boolean ticksHere(ServerLevel w){
        // One row per server tick. Keep spectator travel from pausing the real lines.
        if(wait<8){
            int z=(wait++)-2;
            for(int x=-3;x<=4;x++){
                if(w.setChunkForced(x,z,true))held.add(new ChunkPos(x,z));
                w.getChunk(x,z);
            }
            return false;
        }
        for(var chunk:held)if(!w.shouldTickBlocksAt(chunk.toLong()))return false;
        return true;
    }

    private static void begin(ServerPlayer p) {
        var w=p.serverLevel();
        var s=w.getServer();
        var r=Route.get(w);
        need(p.isCreative() && w.getSeed()==SEED && !r.deferred && !w.isRaining(),"visitor conditions");
        need(w.getDifficulty()==Difficulty.NORMAL,"ordinary defense difficulty");
        if(GUEST){
            need(p.blockPosition().distSqr(TransferHall.START)<=1 && !r.enrolled.contains(p.getUUID())
                && w.getDayTime()==CLOCK && !w.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)
                && !w.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING),"arrival state "+p.blockPosition());
            need(TransferHall.PICKUP.equals(r.wreck) && Sencly.isWreckContainer(w,r),"public freight desk");
            need(w.getForcedChunks().isEmpty(),"construction chunk tickets shipped to visitor");
            pass("New visitor in creative on the deck, no imported player or forced chunks");
        }else{
            w.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,s);
            w.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,s);
            w.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,s);
            w.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false,s);
            w.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0,s);
            w.setWeatherParameters(999999,0,false,false);
            w.setDayTime(CLOCK);
            p.teleportTo(w,-1.5,210,-25.5,0,48);
            p.getAbilities().flying=true;
            p.onUpdateAbilities();
        }
    }

    private static void assemble(ServerPlayer p){
        var w=p.serverLevel();
        ExpansionScene.build(p);
        int keel=Keel.build(w),walks=Links.build(w),counter=TransferHall.build(w);
        int works=Receiving.build(p),armory=FieldStation.build(p),front=Bastion.build(p),feed=StarFeed.build(p);
        placed=keel+walks+counter+works+armory+front+feed;
        pass("Placed "+placed+" additional blocks: keel "+keel+", bridges "+walks+", desk "+counter
            +", receiving "+works+", equipment "+armory+", defense "+front+", load "+feed);
        w.setDefaultSpawnPos(TransferHall.START,0);
        p.teleportTo(w,-1.5,169,-25.5,0,-4);
        p.getAbilities().flying=false;
        p.onUpdateAbilities();
    }

    private static void inspect(ServerLevel w){
        var shapes=new HashMap<String,Integer>();
        int count=0;
        for(int cx=-3;cx<=4;cx++)for(int cz=-2;cz<=5;cz++){
            for(var e:w.getChunk(cx,cz).getBlockEntities().values()){
                if(!(e instanceof MultiblockHost host)||e.getBlockPos().getY()!=170)continue;
                var state=host.checkAndUpdate(w);
                need(state.formed(),"unformed "+host.blueprint().path()+" at "+e.getBlockPos());
                shapes.merge(host.blueprint().path(),1,Integer::sum);
                count++;
            }
        }
        need(count==12 && shapes.size()==6,"machine family check "+shapes);
        int steps=TransferHall.walk(w);
        need(steps>2500,"walkable deck too small");
        FieldStation.check(w);
        Receiving.check(w);
        Bastion.check(w);
        pass("Walkable deck "+steps+" cells, 12 formed structures, 8 equipment bins, 3 ores, 6 samples and 2 relays");
        pass("Live copper and iron received "+Receiving.count(w)+", all 64 rounds and 64000 FE accounted for");
    }

    private static void use(ServerPlayer p,BlockPos pos) {
        need(p.distanceToSqr(Vec3.atCenterOf(pos))<=36,"out of reach");
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false);
        var event=new PlayerInteractEvent.RightClickBlock(p,InteractionHand.MAIN_HAND,pos,hit);
        NeoForge.EVENT_BUS.post(event);
        need(event.isCanceled(),"unhandled interaction "+pos);
    }

    private static void signIn(ServerPlayer p){
        var w=p.serverLevel();
        var r=Route.get(w);
        int prior=p.getInventory().countItem(Warehouse.ITEM.get());
        use(p,TransferHall.PICKUP);
        need(r.enrolled.contains(p.getUUID()) && !Sencly.recover(p,r)
            && p.getInventory().countItem(Warehouse.ITEM.get())==prior+1
            && Research.hasEvent(w,Research.teamId(p),"black_box"),"missed or repeated starter delivery");
        pass("Claimed one industrial warehouse from the marked field crate");
    }

    private static void order(ServerPlayer p) {
        var w=p.serverLevel();
        p.setGameMode(GameType.CREATIVE);
        p.teleportTo(w,1.55,169,64.64,136,15);
        var depot=(Warehouse.Stock)w.getBlockEntity(Bastion.SUPPLY);
        var terminal=depot.removeItem(0,1);
        var badge=depot.removeItem(1,1);
        need(terminal.is(Sencly.TERMINAL.get()) && badge.is(Sencly.CORE.get()),"missing defense kit");
        p.setItemInHand(InteractionHand.MAIN_HAND,terminal);
        p.setItemInHand(InteractionHand.OFF_HAND,badge);
        baseline=p.getInventory().countItem(Sencly.CORE.get());
        use(p,Bastion.FRONT);
    }

    private static void checkFight(ServerPlayer p){
        var w=p.serverLevel();
        var route=Route.get(w);
        if(raid==null){
            raid=OutpostService.active(route);
            if(raid==null){need(ticks<320,"no console order");return;}
            need(orderSent && raid.surge && p.getOffhandItem().is(Sencly.CORE.get()),"missing keyboard order");
        }
        if(route.activeRaid!=null){need(ticks<2600,"five-wave exercise timed out");return;}
        need(route.wins==1 && raid.wave==5 && raid.shots>=26 && raid.shots<=64
            && p.getInventory().countItem(Sencly.CORE.get())==baseline+3,"visitor defense balance");
        int ammo=0,fe=0;
        for(var d:Direction.Plane.HORIZONTAL){
            var gun=(ArcSentry.Battery)w.getBlockEntity(Bastion.FRONT.relative(d,3));
            ammo+=gun.getStackInSlot(0).getCount();
            fe+=gun.getEnergyStored();
        }
        need(ammo==64-raid.shots && fe==64000-400*raid.shots,"incorrect post-exercise debit");
        pass("Visitor completed five waves with the on-site kit: "+raid.shots+" shots, "+ammo+" remaining, "+fe+" FE");
        release(p);
    }

    private static void release(ServerPlayer p){
        var w=p.serverLevel();
        if(!GUEST)ExpansionScene.release(p);
        for(var chunk:held)w.setChunkForced(chunk.x,chunk.z,false);
        held.clear();
        need(w.getForcedChunks().isEmpty(),"construction left chunk tickets");
        w.setDayTime(CLOCK);
        pass("Released all temporary chunks");
        done=true;
    }

    @SubscribeEvent public static void server(ServerTickEvent.Post event) {
        if(!ENABLED||!entered||error!=null||done||stopped)return;
        try{
            var s=event.getServer();
            if(s.isDedicatedServer()||s.getPlayerCount()!=1)return;
            var p=s.getPlayerList().getPlayers().getFirst();
            var w=s.overworld();
            if(++ticks>4800)throw new AssertionError("Stalled at stage "+stage+" view "+next);
            if(stage==0){
                if(p.tickCount<40 || Research.teamId(p)==null || Route.get(w).deferred)return;
                need(s.getWorldPath(LevelResource.ROOT).toRealPath().equals(Path.of("saves",WORLD).toRealPath())
                        && p.getGameProfile().getName().equals(USER) && w==p.serverLevel(),"wrong world or player");
                begin(p);
                stage=1;ticks=0;return;
            }
            if(stage==1){
                if(!ticksHere(w))return;
                if(!GUEST)assemble(p);
                startCount=Receiving.count(w);
                if(!GUEST)need(startCount==0,"pre-stocked output bin");
                stage=2;ticks=0;return;
            }
            if(stage==2){
                if(ticks<(GUEST?220:720))return;
                inspect(w);
                int delta=Receiving.count(w)-startCount;
                need(delta>0,"no ingots arriving");
                pass("Received "+delta+" more ingots since warmup started");
                StarFeed.check(w);
                if(!GUEST){
                    ExpansionScene.verify(p);
                    pass("Builder verified all upgrades without artificial power or a repeated supply hook");
                    release(p);return;
                }
                p.teleportTo(w,-3.5,169,-24.5,20,0);
                signIn(p);
                p.setGameMode(GameType.SPECTATOR);
                stage=3;ticks=0;next=0;return;
            }
            if(stage==3){
                int view=next;
                if(view==positioned)return;
                if(view==VIEWS.size()){
                    positioned=view;stage=4;ticks=0;
                    w.setDayTime(11440);
                    order(p);
                    return;
                }
                VIEWS.get(view).apply(p);
                positioned=view;
            }else if(stage==4)checkFight(p);
        }catch(Throwable t){error=t;}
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
    private static void enter(Minecraft mc)throws Exception {
        var dir=Path.of("").toRealPath();
        need(dir.equals(mc.gameDirectory.toPath().toRealPath()) && dir.endsWith(PHASE)
                && dir.getParent().getFileName().toString().matches("qa-skyport-[a-z0-9_]{8}")
                && dir.getParent().getParent().endsWith(".build")
                && Files.readString(dir.resolve(".sencly-qa")).equals(PHASE)
                && mc.getUser().getName().equals(USER),"not an isolated rehearsal");
        for(String n:List.of("CLIENT-PASS","CLIENT-FAIL","screenshots"))
            need(!Files.exists(dir.resolve(n),LinkOption.NOFOLLOW_LINKS),"existing "+n);
        var saves=dir.resolve("saves");
        if(Files.exists(saves,LinkOption.NOFOLLOW_LINKS)){
            need(saves.toRealPath().equals(saves),"redirected save root");
            try(var items=Files.list(saves)){
                need(items.toList().equals(GUEST?List.of(saves.resolve(WORLD)):List.of()),"unexpected save");
            }
        }
        if(GUEST){
            var world=saves.resolve(WORLD);
            need(world.toRealPath().equals(world) && Files.isRegularFile(world.resolve("level.dat"),LinkOption.NOFOLLOW_LINKS)
                && !Files.exists(world.resolve("playerdata"),LinkOption.NOFOLLOW_LINKS),"not the public copy");
            entered=true;
            mc.createWorldOpenFlows().openWorld(WORLD,()->error=new AssertionError("Could not open Skyport"));
        }else{
            entered=true;
            var settings=new LevelSettings(WORLD,GameType.CREATIVE,false,Difficulty.NORMAL,true,new GameRules(),WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(WORLD,settings,new WorldOptions(SEED,false,false),
                ctx->ctx.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).createWorldDimensions(),mc.screen);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void client(ClientTickEvent.Post event){
        if(!ENABLED||stopped)return;
        var mc=Minecraft.getInstance();
        try{
            if(error!=null)throw new AssertionError("Skyport",error);
            if(done){finish(mc,null);return;}
            if(GUEST&&(mc.getMainRenderTarget().width!=1920||mc.getMainRenderTarget().height!=1080)){
                need(++resize<60,"could not set a 1920x1080 render target");
                mc.getWindow().setWidth(1920);
                mc.getWindow().setHeight(1080);
                mc.resizeDisplay();
                return;
            }
            resize=0;
            if(!entered){
                if(mc.screen instanceof TitleScreen && mc.getOverlay()==null && ++delay>=25)enter(mc);
                return;
            }
            if(mc.level==null&&(mc.screen instanceof BackupConfirmScreen||mc.screen instanceof ConfirmScreen)){
                var choices=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
                int index=mc.screen instanceof BackupConfirmScreen?1:0;
                if(choices.size()>index)choices.get(index).onPress();
                return;
            }
            if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return;
            if(Opening.elapsed()>=0){
                need(!GUEST,"opening replayed on the public copy");
                Opening.key(new InputEvent.Key(87,0,1,0));return;
            }
            need(++age<3400,"stalled at camera "+next);
            int index=next;
            if(index<0||index!=positioned)return;
            if(index==VIEWS.size()){
                mc.options.hideGui=false;
                if(mc.screen instanceof CommandScreen panel){
                    if(++orderTicks==9)panel.keyPressed(GLFW.GLFW_KEY_LEFT,0,0);
                    if(orderTicks==14)panel.keyPressed(GLFW.GLFW_KEY_RIGHT,0,0);
                    if(orderTicks==20){orderSent=true;panel.keyPressed(GLFW.GLFW_KEY_ENTER,0,0);}
                }
                return;
            }
            if(mc.screen!=null){mc.setScreen(null);return;}
            var view=VIEWS.get(index);
            mc.options.hideGui=true;
            if(mc.options.fov().get()!=view.fov())mc.options.fov().set(view.fov());
            if(mc.player.getEyePosition().distanceToSqr(view.x(),view.y(),view.z())>.09)return;
            mc.player.setYRot(view.yaw());mc.player.setXRot(view.pitch());
            if(++frames<(index==0?105:55))return;
            Files.createDirectories(Path.of("screenshots"));
            try(var screen=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                screen.writeToFile(Path.of("screenshots",view.key()+".png"));
            }
            pass("Photographed "+view.key());
            age=frames=0;
            if(index+1==VIEWS.size())mc.options.hideGui=false;
            next=index+1;
        }catch(Throwable t){finish(mc,t);}
    }
}

