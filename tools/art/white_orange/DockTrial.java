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
public final class DockTrial {
    static final String SAVE="MaterialBench";
    static final int X=168,Y=-60,Z=136;
    record Shot(String file,int grade,int angle,int turn){}
    static final List<Shot> queue=List.of(
        new Shot("01-unformed",0,0,0), new Shot("02-grid",3,0,0),new Shot("03-grid-front",3,1,0),
        new Shot("04-grid-walk",3,2,0),new Shot("05-mixed",3,0,0),
        new Shot("06-transit",4,0,0),new Shot("07-transit-front",4,1,0),new Shot("08-transit-walk",4,2,0),
        new Shot("09-port-pair",4,3,0),new Shot("10-low-pair",4,4,0),
        new Shot("11-broken",0,0,0),new Shot("12-restored",4,0,0),new Shot("13-return",3,0,0),
        new Shot("14-east",3,0,1),new Shot("15-south",4,0,2),new Shot("16-west",4,0,3),
        new Shot("17-harbor-stock",0,5,0),new Shot("18-harbor-grid",3,5,0),new Shot("19-harbor-transit",4,5,0),
        new Shot("20-harbor-ground",4,6,0),new Shot("21-docks",4,7,0),new Shot("22-family",4,8,0),
        new Shot("23-clear",4,0,0),new Shot("24-neighbor",4,0,0),new Shot("25-open",4,0,0),
        new Shot("26-dispatch",4,3,0),new Shot("27-arrival",4,3,0),new Shot("28-night",4,3,0),
        new Shot("29-east-berth",4,5,1),new Shot("30-moonlight",4,5,1)
    );
    static final Direction[] NESW={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    static BlockPos at(int offset,boolean large,int turn){
        return new BlockPos(X+offset,Y+1,Z).relative(NESW[turn],large?7:4);
    }
    static BlockPos xyz(BlockPos origin,int dx,int dy,int dz,int turn){
        for(int i=0;i<turn;i++){int tmp=dx;dx=-dz;dz=tmp;}
        return origin.offset(dx,dy,dz);
    }
    static int[] gap={7,9,14};
    static int range(int i){return i==1?2:4;}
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
    static void pad(ServerLevel w,int i,int g) {
        int r=range(i),q=g*gap[i];
        for(int x=-r-1;x<=r+1;x++)for(int z=-r-1;z<=r+1;z++){
            if(Math.abs(x)+Math.abs(z)>2*r)continue;
            boolean rim=Math.max(Math.abs(x),Math.abs(z))==r+1 || Math.abs(x)+Math.abs(z)==2*r;
            point(w,x+q,-1,z,rim?Blocks.POLISHED_ANDESITE:Blocks.SMOOTH_STONE);
        }
        for(int z=-6;z<=-r-1;z++)for(int x=-1;x<=1;x++)point(w,q+x,-1,z,x==0?Blocks.SMOOTH_STONE:Blocks.POLISHED_ANDESITE);
        point(w,q+r+2,0,-3,Blocks.CRAFTING_TABLE);
        point(w,q+r+2,0,-2,Warehouse.BLOCK.get());
        point(w,q+r+2,1,-2,Blocks.LANTERN);
        point(w,q-r-2,0,-4,Warehouse.BLOCK.get());
        for(int c:new int[]{-1,1}){
            int x=q+c*(r+1);
            point(w,x,0,4,Blocks.STONE_BRICK_WALL);
            point(w,x,1,4,Blocks.SPRUCE_FENCE);
            point(w,x,2,4,Blocks.LANTERN);
            point(w,x,0,-5,c>0?Blocks.POPPY:Blocks.DANDELION);
            point(w,x,0,-4,Blocks.SHORT_GRASS);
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
    static void check(ServerLevel w,BlockPos pos,int turn,boolean ok){
        var host=(MultiblockHost)entity(w,pos);var res=host.checkAndUpdate(w);
        require(res.formed()==ok&&(!ok||res.facing().name().equals(NESW[turn].name())),"Check failed at "+pos+" "+res.facing()+" "+res.mismatches().stream().limit(3).toList());
    }
    static Slot loose(boolean large){
        return (large?INTERSTELLAR_TOWER:PLANETARY_TOWER).slotsForTiers(1).stream().filter(t->t.lx()==0&&t.ly()==(large?7:5)&&t.lz()==(large?4:1)).findFirst().orElseThrow();
    }
    static void build(ServerLevel w,int offset,boolean large,int t,int grade){
        var bp=large?INTERSTELLAR_TOWER:PLANETARY_TOWER;
        var pos=at(offset,large,t);
        if(!large){
            if(offset%7==0&&Math.abs(offset)<18)pad(w,0,offset/7);
        }else{
            for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)
                if(Math.abs(x)+Math.abs(z)<=13)point(w,x,-1,z,Math.max(Math.abs(x),Math.abs(z))==8?Blocks.POLISHED_ANDESITE:Blocks.SMOOTH_STONE);
        }
        for(var cell:bp.slotsForTiers(1)){
            if(!cell.solid()||grade==0&&cell.equals(loose(large)))continue;
            var p=xyz(pos,cell.lx(),cell.ly(),cell.lz(),t);
            require(w.getBlockState(p).isAir(),"Collision "+p);
            place(w,p,cell.role()==Role.POWER_PORT&&grade==4?POWER.get(3):cell.preferredBlockId());
        }
        var data=saved(w,pos);data.putUUID("Team",TEAM);restore(w,pos,data);
        var host=(MultiblockHost)entity(w,pos);MultiblockHost.stamp(host,MultiblockBlueprint.VERSION);
        require(TEAM.equals(host.factoryTeam()),"ownership");
        check(w,pos,t,grade!=0);
    }
    static void repair(ServerLevel w,boolean large,boolean remove){
        var base=at(0,large,0);var c=loose(large);
        var cell=base.offset(c.lx(),c.ly(),c.lz());
        if(remove)w.setBlock(cell,Blocks.AIR.defaultBlockState(),18);
        else place(w,cell,c.preferredBlockId());
        check(w,base,0,!remove);
    }
    static void fitting(ServerLevel w,boolean large,boolean rear,int grade){
        var base=at(0,large,0);var c=base.offset(0,-1,rear?(large?14:8):0);
        place(w,c,POWER.get(grade-1));
        check(w,base,0,true);
    }
    static void fly(ServerPlayer p,double x,double h,double z,float yaw,float pitch){
        p.getAbilities().mayfly=true;
        p.getAbilities().flying=true;
        p.onUpdateAbilities();
        p.teleportTo(p.serverLevel(),X+.5+x,Y+h-p.getEyeHeight(),Z+.5+z,yaw,pitch);
        p.fallDistance=0;
    }
    static void camera(ServerPlayer p,Shot a){
        double az=27,h=11.8,d=21.8,target=5.85,offset=0;
        switch(a.angle){
            case 1->{az=4;h=5.5;d=21.8;target=6.25;}
            case 2->{az=13;h=1.62;d=12.9;target=3.5;}
            case 3->{az=-7;h=10.4;d=23.0;target=5.91;offset=7;}
            case 4->{az=0;h=4.8;d=22.6;target=6.18;offset=7;}
            case 5->{az=23;h=20.7;d=40.6;target=10.4;}
            case 6->{az=10;h=3.2;d=38.6;target=11.8;}
            case 7->{az=23;h=27;d=35.5;target=12.2;}
            case 8->{az=-13;h=21.5;d=49;target=9.5;offset=-7;}
            case 9->{az=17;h=7.5;d=14.6;target=4.30;}
        }
        az+=a.turn*90;
        double r=Math.toRadians(az);
        fly(p,offset+d*Math.sin(r),h,-d*Math.cos(r),(float)az,(float)Math.toDegrees(Math.atan2(h-target,d)));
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
            if(ready==25||ready==26){
                var target=(LogisticsTower.TowerBE)entity(w,at(14,false,0));
                delivered=target.getItem(0).getCount();
            }
            if(wanted==ready)return;
            var a=queue.get(wanted);
            switch(wanted){
                case 0->{clear(w);build(w,0,false,0,0);}
                case 1->repair(w,false,false);
                case 4->fitting(w,false,false,4);
                case 5->fitting(w,false,true,4);
                case 8->build(w,14,false,0,3);
                case 10->repair(w,false,true);
                case 11->repair(w,false,false);
                case 12->{fitting(w,false,true,3);fitting(w,false,false,3);}
                case 13,14,15->{clear(w);build(w,0,false,a.turn,a.grade);}
                case 16->{clear(w);build(w,0,true,0,0);}
                case 17->repair(w,true,false);
                case 18->{fitting(w,true,false,4);fitting(w,true,true,4);}
                case 21->build(w,-27,false,0,3);
                case 22->{clear(w);build(w,0,false,0,4);}
                case 23->point(w,1,6,-3,Blocks.COPPER_BLOCK);
                case 24->point(w,1,6,-3,Blocks.AIR);
                case 25->{
                    build(w,14,false,0,3);
                    var one=(LogisticsTower.TowerBE)entity(w,at(0,false,0));
                    var two=(LogisticsTower.TowerBE)entity(w,at(14,false,0));
                    one.energy=one.maxEnergy();two.energy=two.maxEnergy();
                    one.setItem(LogisticsTower.SLOT_DRONES,stack("logistics_drone",1));
                    one.setItem(0,stack("minecraft:raw_iron",28));
                    one.bays.rules[0].set(0,LogisticsMath.Mode.SUPPLY.ordinal(),3,64,12,16,"ore","minecraft:raw_iron",false);
                    two.bays.rules[0].set(0,LogisticsMath.Mode.DEMAND.ordinal(),5,16,0,16,"ore","minecraft:raw_iron",false);
                    one.setChanged();two.setChanged();
                    var net=FreightNetwork.get(s);net.advertise(two);net.advertise(one);
                }
                case 27->w.setDayTime(14100);
                case 28->{w.setDayTime(6200);clear(w);build(w,0,true,1,4);}
                case 29->w.setDayTime(14700);
            }
            if(a.grade>=0)check(w,at(0,a.angle>=5,a.turn),a.turn,a.grade>0);
            camera(p,a);
            ready=wanted;
        }catch(Throwable t){error=t;}
    }
    static void bind(Minecraft mc,Shot a){
        mc.options.fov().set(switch(a.angle){case 3,4->45;case 5,6->42;case 7->46;case 8->44;default->46;});
        mc.options.hideGui=true;
    }
    static volatile int delivered;
    static boolean sawRunning;
    static boolean sawIdle;
    static List<net.minecraft.client.renderer.block.model.BakedQuad> faces(Minecraft mc,BlockPos pos){
        var state=mc.level.getBlockState(pos);var model=mc.getBlockRenderer().getBlockModel(state);
        var data=model.getModelData(mc.level,pos,state,net.neoforged.neoforge.client.model.data.ModelData.EMPTY);
        var output=new ArrayList<net.minecraft.client.renderer.block.model.BakedQuad>();
        for(Direction d:new Direction[]{null,Direction.NORTH,Direction.UP,Direction.DOWN,Direction.EAST,Direction.WEST,Direction.SOUTH})
            output.addAll(model.getQuads(state,d,net.minecraft.util.RandomSource.create(14L),data,null));
        return output;
    }
    static void verify(Minecraft mc,Shot a){
        if(a.grade<0)return;
        boolean large=a.angle>=5;
        var pos=xyz(at(0,large,a.turn),-1,0,0,a.turn);
        var state=mc.level.getBlockState(pos);
        var model=mc.getBlockRenderer().getBlockModel(state);
        var data=model.getModelData(mc.level,pos,state,net.neoforged.neoforge.client.model.data.ModelData.EMPTY);
        var q=model.getQuads(state,NESW[a.turn],net.minecraft.util.RandomSource.create(14L),data,null);
        var sprites=q.stream().map(o->o.getSprite().contents().name().toString()).distinct().toList();
        var hasSkin=sprites.stream().anyMatch(z->z.contains("sencly_docks:"));
        require(hasSkin==(a.grade>0),"Appearance "+a.file+" "+state+" "+sprites);
        if(a.grade>0)require(sprites.contains("sencly_docks:block/rating"+a.grade),"Wrong rating! "+a.file+" "+state+" "+sprites);
        pass("Correct grade "+a.grade+" facing "+NESW[a.turn]+" "+a.file);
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
            if(wanted==25||wanted==26){
                var rig=faces(mc,at(0,false,0).offset(0,5,1));
                if(rig.stream().anyMatch(q->q.getSprite().contents().name().toString().equals("sencly_docks:block/rotor")))sawRunning=true;
                if(sawRunning&&rig.stream().anyMatch(q->q.getSprite().contents().name().toString().equals("sencly_docks:block/iris")))sawIdle=true;
            }
            if(step==0){
                if(++ticks<8)return;
                bind(mc,a);step=1;ticks=0;frames=0;
                return;
            }
            if(++ticks<(wanted==25?12:a.grade==0||a.angle>=5?42:27)||frames<17)return;
            if(wanted>=22&&wanted<=24){
                float low=99;
                for(var q:faces(mc,at(0,false,0).offset(1,5,2))){
                    int[] v=q.getVertices();for(int j=2;j<v.length;j+=v.length/4)low=Math.min(low,Float.intBitsToFloat(v[j]));
                }
                require((low<0)==(wanted!=23),"Adaptive trim depth "+low);
                pass("Adaptive trim min Z "+low);
            }
            if(wanted==25||wanted==26){
                if(wanted==25&&!sawRunning&&ticks<230)return;
                if(wanted==26&&(!sawIdle||delivered<16)&&ticks<260)return;
                require(sawRunning,"stator did not start");
                if(wanted==26)require(sawIdle&&delivered==16,"flight completion "+delivered);
                pass("Dispatched goods with animation "+sawRunning+" idle "+sawIdle+" receiver "+delivered);
            }
            verify(mc,a);
            try(var frame=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                frame.writeToFile(Path.of("screenshots",a.file+".png"));
                pass("Captured "+a.file+" "+frame.getWidth()+"x"+frame.getHeight());
            }
            step=0;ticks=0;
            if(wanted==queue.size()-1){end(null);return;}
            wanted++;
        }catch(Throwable t){end(t);}
    }
}
