package plan.sencly;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.atomic.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import plan.sencly.arrival.Opening;
import plan.sencly.multiblock.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import plan.sencly.research.TeamSeed;
import static plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.Fixture.*;

@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
public final class ArtTrial {
    static final String SAVE="MaterialBench";
    static final int X=168,Y=-60,Z=136;
    record Shot(String file,int tier,int turn,boolean pair,double az,double h,double d,double target){}
    static final List<Shot> queue=List.of(
        new Shot("01-pair",4,0,true,14,8.0,18.4,5.5),
        new Shot("02-pair-front",4,0,true,0,6.5,17.3,5.55),
        new Shot("03-one",1,0,false,30,5.3,11.6,2.7),
        new Shot("04-two",2,1,false,28,6.2,14.2,3.8),
        new Shot("05-three",3,2,false,25,8.0,16.6,4.7),
        new Shot("06-four",4,0,false,27,8.6,19.2,5.6),
        new Shot("07-working",4,0,false,27,8.6,19.2,5.6),
        new Shot("08-window",4,0,false,19,4.2,9.4,3.8),
        new Shot("09-idle",4,0,false,27,8.6,19.2,5.6),
        new Shot("10-broken",4,0,false,27,8.6,19.2,5.6),
        new Shot("11-repaired",4,0,false,27,8.6,19.2,5.6),
        new Shot("12-west",4,3,false,31,11.3,18.9,5.7),
        new Shot("13-gallery",4,0,true,5,7.3,21.8,5.25),
        new Shot("14-night",4,0,true,7,6.8,18.4,5.5)
    );
    static final Direction[] NESW={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    static BlockPos xyz(BlockPos origin,int dx,int dy,int dz,int turn){
        for(int i=0;i<turn;i++){int tmp=dx;dx=-dz;dz=tmp;}
        return origin.offset(dx,dy,dz);
    }
    static void point(ServerLevel w,int x,int y,int z,Block b){
        w.setBlock(new BlockPos(X+x,Y+y,Z+z),b.defaultBlockState(),18);
    }
    static void meadow(ServerLevel w) {
        var s=w.getServer();var rules=w.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false,s);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,s);
        rules.getRule(GameRules.RULE_RANDOMTICKING).set(0,s);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,s);
        w.setDayTime(5200);w.setWeatherParameters(100000,0,false,false);
        TeamSeed.prepare(w,TEAM);
        var rng=new Random(723900L);
        for(int a=0;a<790;a++){
            int x=rng.nextInt(108)-54,z=rng.nextInt(72)-21;
            if(Math.abs(x)<25&&Math.abs(z)<10)continue;
            point(w,x,0,z,switch(rng.nextInt(16)){
                case 1->Blocks.POPPY;case 2->Blocks.DANDELION;case 3->Blocks.OXEYE_DAISY;default->Blocks.SHORT_GRASS;
            });
        }
        for(int a=0;a<86;a++){
            int x=rng.nextInt(102)-51,z=rng.nextInt(40)+15;
            if(z<20&&Math.abs(x)<12)continue;
            boolean birch=rng.nextInt(5)==0;
            int h=4+rng.nextInt(4);
            for(int j=-2;j<=1;j++){
                int r=j<0?2:1;
                for(int u=-r;u<=r;u++)for(int v=-r;v<=r;v++){
                    if(Math.abs(u)==r&&Math.abs(v)==r&&(j==1||rng.nextBoolean()))continue;
                    point(w,x+u,h+j,z+v,birch?Blocks.BIRCH_LEAVES:Blocks.OAK_LEAVES);
                }
            }
            for(int j=0;j<h;j++)point(w,x,j,z,birch?Blocks.BIRCH_LOG:Blocks.OAK_LOG);
        }
        for(int x=-54;x<=54;x++)for(int z=-9;z<=-7;z++){
            Block p=z==-8?(rng.nextInt(9)==0?Blocks.ANDESITE:Blocks.STONE_BRICKS):Blocks.POLISHED_ANDESITE;
            point(w,x,-1,z,p);
        }
    }
    static void clear(ServerLevel w){
        for(int x=-35;x<=24;x++)for(int z=-9;z<=9;z++){
            for(int j=23;j>=0;j--){
                var p=new BlockPos(X+x,Y+j,Z+z);
                if(!w.getBlockState(p).isAir())w.setBlock(p,Blocks.AIR.defaultBlockState(),50);
            }
            if(z>=-6)point(w,x,-1,z,Blocks.GRASS_BLOCK);
        }
    }
    static BlockPos origin(int dx,int turn){
        return new BlockPos(X+dx,Y+1,Z).relative(NESW[turn],2);
    }
    static final List<String> faults=new ArrayList<>();
    static volatile int produced=0;
    static void expect(boolean good,String message){
        if(!good){faults.add(message);pass("FAIL "+message);}else pass("OK "+message);
    }
    static MatrixManufacturer build(ServerLevel w,int dx,int tier,int turn){
        BlockPos at=origin(dx,turn);
        for(int i=-3;i<=3;i++)for(int k=-3;k<=3;k++){
            if(Math.abs(i)+Math.abs(k)>5)continue;
            point(w,dx+i,-1,k,Math.max(Math.abs(i),Math.abs(k))==3?Blocks.POLISHED_ANDESITE:Blocks.SMOOTH_STONE);
        }
        for(int k=-6;k<=-3;k++)for(int i=-1;i<=1;i++)point(w,dx+i,-1,k,i==0?Blocks.SMOOTH_STONE:Blocks.POLISHED_ANDESITE);
        for(var slot:MATRIX_TOWER.slotsForTiers(tier)){
            if(!slot.solid())continue;
            var p=xyz(at,slot.lx(),slot.ly(),slot.lz(),turn);
            place(w,p,slot.preferredBlockId());
        }
        var lab=(MatrixManufacturer)entity(w,at);
        lab.rebindResearchTeam(TEAM);
        MultiblockHost.stamp(lab,MultiblockBlueprint.VERSION);
        var result=lab.checkAndUpdate(w);
        expect(result.formed()&&result.tiers()==tier&&result.facing().name().equals(NESW[turn].name()),
               "Tier "+tier+" at "+dx+" "+result.facing()+" "+result.mismatches().stream().limit(3).toList());
        return lab;
    }
    static void yard(ServerLevel w,int width){
        point(w,width,0,-2,Blocks.CRAFTING_TABLE);
        point(w,width,0,-1,Warehouse.BLOCK.get());
        point(w,width,1,-1,Blocks.LANTERN);
        point(w,-width,0,-3,Warehouse.BLOCK.get());
        for(int t:new int[]{-1,1}){
            int x=t*(width-1);
            point(w,x,0,4,Blocks.STONE_BRICK_WALL);
            point(w,x,1,4,Blocks.SPRUCE_FENCE);
            point(w,x,2,4,Blocks.LANTERN);
            point(w,x,0,-5,t>0?Blocks.POPPY:Blocks.DANDELION);
            point(w,x,0,-4,Blocks.SHORT_GRASS);
        }
    }
    static void power(MatrixManufacturer lab){
        if(!lab.manufacturing)lab.toggle();
        lab.setItem(0,stack("minecraft:glass",22));
        lab.setItem(1,stack("minecraft:redstone",11));
        lab.setItem(2,stack("coil",11));
        for(int i=0;i<50;i++)lab.receiveEnergy(32000,false);
        lab.setChanged();
    }
    static void prepare(ServerLevel w,Shot a){
        if(wanted==1||wanted==7)return;
        if(wanted>=6&&wanted<=10){
            var lab=(MatrixManufacturer)entity(w,origin(0,0));
            if(wanted==6)power(lab);
            if(wanted==8){
                produced=lab.getItem(8).getCount();
                expect(produced>0,"Working output "+produced);
                if(lab.manufacturing)lab.toggle();
            }
            if(wanted>=9){
                var pos=origin(0,0).offset(0,2,0);
                if(wanted==9)w.setBlock(pos,Blocks.AIR.defaultBlockState(),18);
                else place(w,pos,"sencly:load_beam");
                expect(lab.checkAndUpdate(w).formed()==(wanted==10),"Beam repair "+a.file);
            }
            return;
        }
        clear(w);
        if(wanted==12){
            for(int i=1;i<=4;i++)build(w,15-6*i,i,0);
            yard(w,13);
        }else if(a.pair){
            if(wanted==13)w.setDayTime(13900);
            var lo=build(w,4,1,0);
            var hi=build(w,-4,4,0);
            if(wanted==13){power(lo);power(hi);}
            yard(w,8);
        }else{
            build(w,0,a.tier,a.turn);
            yard(w,4);
        }
    }
    static void fly(ServerPlayer p,double x,double h,double z,float yaw,float pitch){
        p.getAbilities().mayfly=true;
        p.getAbilities().flying=true;
        p.onUpdateAbilities();
        p.teleportTo(p.serverLevel(),X+.5+x,Y+h-p.getEyeHeight(),Z+.5+z,yaw,pitch);
        p.fallDistance=0;
    }
    static boolean launch,done;
    static volatile int wanted=-1,ready=-1;
    static volatile Throwable error;
    static int setup;
    @SubscribeEvent public static void server(ServerTickEvent.Post ev) {
        if(done||error!=null||wanted<0)return;
        var s=ev.getServer();
        if(s.isDedicatedServer()||s.getPlayerList().getPlayers().isEmpty())return;
        try {
            var p=s.getPlayerList().getPlayers().getFirst();
            var w=s.overworld();
            if(setup==0){
                require(s.getWorldPath(LevelResource.ROOT).toRealPath().equals(Path.of("saves",SAVE).toRealPath()),"Not isolated");
                p.setGameMode(GameType.CREATIVE);
                fly(p,4,11,-15,14,16);
                setup=1;
                return;
            }
            if(setup<43){setup++;return;}
            if(setup==43){
                if(!w.hasChunksAt(new BlockPos(X-24,Y,Z-18),new BlockPos(X+24,Y+18,Z+15)))return;
                meadow(w);setup++;
            }
            if(wanted==ready)return;
            var a=queue.get(wanted);
            prepare(w,a);
            double az=a.az+90*a.turn,r=Math.toRadians(az);
            fly(p,a.d*Math.sin(r),a.h,-a.d*Math.cos(r),(float)az,(float)Math.toDegrees(Math.atan2(a.h-a.target,a.d)));
            ready=wanted;
        }catch(Throwable t){error=t;}
    }
    static List<net.minecraft.client.renderer.block.model.BakedQuad> faces(Minecraft mc,BlockPos pos){
        var state=mc.level.getBlockState(pos);var model=mc.getBlockRenderer().getBlockModel(state);
        var data=model.getModelData(mc.level,pos,state,net.neoforged.neoforge.client.model.data.ModelData.EMPTY);
        var output=new ArrayList<net.minecraft.client.renderer.block.model.BakedQuad>();
        for(Direction d:new Direction[]{null,Direction.NORTH,Direction.UP,Direction.DOWN,Direction.EAST,Direction.WEST,Direction.SOUTH})
            output.addAll(model.getQuads(state,d,net.minecraft.util.RandomSource.create(14L),data,null));
        return output;
    }
    static void verify(Minecraft mc,Shot a){
        int dx=a.pair?(wanted==12?-9:-4):0;
        var pos=origin(dx,a.turn);
        var skin=faces(mc,xyz(pos,0,1,0,a.turn)).stream().map(q->q.getSprite().contents().name().toString()).collect(java.util.stream.Collectors.toSet());
        if(wanted==9){
            expect(skin.stream().noneMatch(n->n.contains("sencly_docks:")),"Reverted "+a.file+" "+skin);
            return;
        }
        boolean running=wanted==6||wanted==7||wanted==13;
        expect(skin.contains("sencly_docks:block/"+(running?"scan":"crystal")),a.file+" crystal "+skin);
        for(int i=1;i<=a.tier;i++){
            int n=i;
            expect(faces(mc,xyz(pos,0,2*i,0,a.turn)).stream().anyMatch(q->q.getSprite().contents().name().toString().equals("sencly_docks:block/rating"+n)),"Deck "+n+" "+a.file);
        }
        for(var s:MATRIX_TOWER.slotsForTiers(a.tier))if(s.role().port()||s.role()==Role.CONTROLLER){
            var port=xyz(pos,s.lx(),s.ly(),s.lz(),a.turn);
            require(faces(mc,port).stream().noneMatch(q->q.getSprite().contents().name().getNamespace().equals("sencly_docks")),"Covered port at "+port);
        }
    }
    static void end(Throwable t){
        if(done)return;done=true;
        try{
            if(t!=null){
                t.printStackTrace();var sw=new StringWriter();t.printStackTrace(new PrintWriter(sw));
                Files.writeString(Path.of("CLIENT-FAIL"),LOG+sw.toString());
            }else{Files.writeString(Path.of("CLIENT-PASS"),LOG.toString());}
        }catch(Exception e){e.printStackTrace();}
        Minecraft.getInstance().stop();
    }
    static int clock,step,ticks,frames,skip;
    @SubscribeEvent public static void draw(RenderFrameEvent.Post event){frames++;}
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void tick(ClientTickEvent.Post ev){
        if(done)return;
        try{
            var mc=Minecraft.getInstance();
            if(error!=null){end(error);return;}
            if(!launch&&mc.screen instanceof TitleScreen&&mc.getOverlay()==null&&++clock>=16){
                require("materials".equals(PHASE)&&Files.readString(Path.of(".sencly-qa")).trim().equals(PHASE),"Not isolated");
                require(!Files.exists(Path.of("saves",SAVE)),"Refuse existing save");
                launch=true;
                Files.createDirectories(Path.of("screenshots"));
                mc.options.gamma().set(.69d);
                var settings=new LevelSettings(SAVE,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(SAVE,settings,new WorldOptions(8173261L,false,false),
                    ctx->ctx.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(),mc.screen);
                return;
            }
            if(launch&&(mc.screen instanceof BackupConfirmScreen||mc.screen instanceof ConfirmScreen)){
                var buttons=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
                int k=mc.screen instanceof BackupConfirmScreen?1:0;
                if(buttons.size()>k)buttons.get(k).onPress();
                return;
            }
            if(!launch||mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null)return;
            if(Opening.elapsed()>=0){Opening.key(new InputEvent.Key(87,0,1,0));return;}
            if(++skip<65)return;
            mc.options.hideGui=true;
            if(wanted<0){wanted=0;return;}
            if(ready!=wanted)return;
            var a=queue.get(wanted);
            if(step==0){
                if(++ticks<8)return;
                mc.options.fov().set(46);
                step=1;ticks=0;frames=0;
                return;
            }
            if(++ticks<(wanted==0?43:29)||frames<17)return;
            verify(mc,a);
            try(var frame=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                frame.writeToFile(Path.of("screenshots",a.file+".png"));
                pass("Captured "+a.file+" "+frame.getWidth()+"x"+frame.getHeight());
            }
            step=0;ticks=0;
            if(wanted==queue.size()-1){end(faults.isEmpty()?null:new AssertionError(faults.toString()));return;}
            wanted++;
        }catch(Throwable t){end(t);}
    }
}
