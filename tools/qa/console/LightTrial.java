package plan.sencly.stellaris;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import plan.sencly.ConsoleTrial;

/** Test-only light meter. Compare the actual rendered wall as well as the mod's source readings. */
public final class LightTrial {
    private LightTrial() {}
    private enum Step { ENTER, DARK, HELD, CLEARED, SHIP, MOVED, DEPARTED, BOARDED, CHART, RESTORE, DONE }
    private static Step step=Step.ENTER;
    private static int ticks,stable;
    private static Room room;
    private static CameraType originalView;
    private static boolean hidden;
    private static CompletableFuture<Void> pending=CompletableFuture.completedFuture(null);
    private static final StringBuilder proof=new StringBuilder();
    private static final Path REPORT=Path.of("light-proof.txt");
    private static double dark,lit,near;
    private static StarshipEntity ship;

    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError("Light trial: "+message);
    }
    private static void record(String line)throws IOException{
        proof.append(line).append('\n');
        Files.writeString(REPORT,proof);
    }
    private static ItemStack stack(String id){
        var key=ResourceLocation.parse(id);
        check(BuiltInRegistries.ITEM.containsKey(key),"unknown item "+id);
        return new ItemStack(BuiltInRegistries.ITEM.get(key));
    }
    // Test-only, driven by LightTrial after the first client world tick. Wick calls
    // DataLights.update() as part of LightTracker, no field writes or API setup needed.
    private static void sources(Minecraft mc)throws Exception{
        check(net.minecraft.network.chat.Component.translatable("wick.options.title").getString().contains("动态光源"),
            "missing Chinese client options");
        Class<?> config=Class.forName("dev.wick.config.WickConfig");
        Object current=Class.forName("dev.wick.client.WickClient").getMethod("config").invoke(null);
        record("Wick "+Class.forName("dev.wick.client.DataLights").getMethod("summary").invoke(null));
        var item=Class.forName("dev.wick.client.ItemLights").getMethod("level",ItemStack.class,boolean.class,config);
        for(String id:new String[]{"minecraft:stone","minecraft:torch","sencly:extractor",
                                    "sencly:extractor_mk2","sencly:extractor_mk3"}){
            int value=(int)item.invoke(null,stack(id),false,current);
            record(id+" = "+value);
            check(value==(id.equals("minecraft:stone")?0:id.equals("minecraft:torch")?14:9),id);
        }
        var ship=new StarshipEntity(StarshipEntity.TYPE.get(),mc.level);
        int value=(int)Class.forName("dev.wick.client.EntityLights")
                .getMethod("level",Entity.class,Entity.class,config).invoke(null,ship,mc.player,current);
        record("sencly_stellaris:starship = "+value);
        check(value==12,"starship");
    }

    private static double dynamicLevel(BlockPos pos)throws Exception{
        int packed=(int)Class.forName("dev.wick.core.Lights")
                .getMethod("packedAt",int.class,int.class,int.class)
                .invoke(null,pos.getX(),pos.getY(),pos.getZ());
        return packed/16.0;
    }
    // Confine the temporary sealed booth to an empty volume within the player's own chunk.
    // All changes, including held stacks and rollback, run on the integrated server thread.
    private record Room(ServerPlayer player,Vec3 start,float yaw,float pitch,ItemStack main,ItemStack off,BlockPos feet){
        static Room open(ServerPlayer p){
            check(p!=null&&p.isCreative()&&!p.isPassenger(),"needs an unmounted creative test player");
            BlockPos at=p.blockPosition();
            BlockPos feet=new BlockPos((at.getX()&~15)+8,p.serverLevel().getMaxBuildHeight()-14,(at.getZ()&~15)+9);
            for(var q:BlockPos.betweenClosed(feet.offset(-4,-1,-9),feet.offset(4,4,3)))
                check(p.level().getBlockState(q).is(Blocks.AIR),"occupied test volume");
            return new Room(p,p.position(),p.getYRot(),p.getXRot(),p.getMainHandItem().copy(),p.getOffhandItem().copy(),feet);
        }
        void shell(boolean build){
            var panel=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("sencly:machine_casing"));
            for(var q:BlockPos.betweenClosed(feet.offset(-4,-1,-9),feet.offset(4,4,3))){
                int x=Math.abs(q.getX()-feet.getX()),y=q.getY()-feet.getY(),z=q.getZ()-feet.getZ();
                if(x!=4&&y!=-1&&y!=4&&z!=-9&&z!=3)continue;
                var block=(z==3&&x==2)?panel:(x>=3||y==4||y==-1)?Blocks.POLISHED_DEEPSLATE:
                        y==2?Blocks.ORANGE_TERRACOTTA:Blocks.SMOOTH_STONE;
                player.serverLevel().setBlock(q,(build?block:Blocks.AIR).defaultBlockState(),18);
            }
        }
        void hands(ItemStack right,ItemStack left){
            player.setItemInHand(InteractionHand.MAIN_HAND,right);
            player.setItemInHand(InteractionHand.OFF_HAND,left);
            player.inventoryMenu.broadcastChanges();
        }
        void enter(){
            shell(true);
            hands(ItemStack.EMPTY,ItemStack.EMPTY);
            player.teleportTo(player.serverLevel(),feet.getX()+.5,feet.getY(),feet.getZ()+.5,0,3);
            player.fallDistance=0;
        }
        void board(){
            var casing=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("sencly:machine_casing"));
            for(int h=1;h<=3;h++)player.serverLevel().setBlock(feet.offset(0,h,3),casing.defaultBlockState(),18);
            var mounted=new StarshipEntity(player.serverLevel(),feet.getX()+.5,feet.getY(),feet.getZ()+.5,0,3000);
            check(player.serverLevel().addFreshEntity(mounted),"test ship creation");
            mounted.interact(player,InteractionHand.MAIN_HAND);
            check(player.getVehicle()==mounted,"boarding the test ship");
        }
        void restore(){
            if(player.getVehicle() instanceof StarshipEntity mounted){
                player.stopRiding();mounted.discard();
            }
            hands(main,off);
            player.teleportTo(player.serverLevel(),start.x,start.y,start.z,yaw,pitch);
            player.fallDistance=0;
            shell(false);
        }
    }

    private static double shot(Minecraft mc,String name,double level)throws IOException{
        Files.createDirectories(Path.of("screenshots"));
        try(var frame=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            frame.writeToFile(Path.of("screenshots","light-"+name+".png"));
            long sum=0,count=0;
            // Only sample the center wall. Exclude the hotbar, hand, crosshair and minimap.
            for(int y=frame.getHeight()*40/100;y<frame.getHeight()*60/100;y+=2)
                for(int x=frame.getWidth()*34/100;x<frame.getWidth()*66/100;x+=2){
                    if(Math.abs(x-frame.getWidth()/2)<16)continue;
                    int rgb=frame.getPixelRGBA(x,y);
                    sum+=(rgb&255)+(rgb>>>8&255)+(rgb>>>16&255);
                    count+=3;
                }
            double mean=(double)sum/count;
            record(name+" dynamic="+level+" wallMeanRGB="+mean);
            return mean;
        }
    }

    public static boolean tick(Minecraft mc)throws Exception{
        if(step==Step.DONE)return true;
        var server=mc.getSingleplayerServer();
        check(server!=null&&!server.isPublished()&&server.isSingleplayer()&&server.getPlayerCount()==1,
              "requires a private integrated server");
        if(step==Step.ENTER){
            check("console".equals(System.getProperty("sencly.qa"))&&
                  Files.readString(Path.of(".sencly-qa")).strip().equals("console")&&
                  server.getWorldPath(LevelResource.ROOT).toRealPath().startsWith(Path.of("saves").toRealPath()),
                  "not an isolated console trial");
            check(mc.player!=null&&mc.level!=null&&mc.screen==null,"world must be visible");
            sources(mc);
            UUID id=mc.player.getUUID();
            originalView=mc.options.getCameraType();hidden=mc.options.hideGui;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            pending=server.submit(()->{
                room=Room.open(server.getPlayerList().getPlayer(id));
                room.enter();
            });
            step=Step.DARK;
            return false;
        }
        try{
            if(++ticks>600)throw new AssertionError("Light trial timeout in "+step+", player="+
                    mc.player.blockPosition()+", main="+mc.player.getMainHandItem()+", stableTicks="+stable+"\n"+proof);
            if(!pending.isDone())return false;
            pending.join();
            if(step==Step.RESTORE){
                if(mc.player.position().distanceToSqr(room.start)>4||
                   !ItemStack.matches(mc.player.getMainHandItem(),room.main)||
                   !ItemStack.matches(mc.player.getOffhandItem(),room.off))return false;
                check(mc.options.getCameraType()==originalView,"camera did not restore");
                record("Restored inventory, camera and test location");
                step=Step.DONE;
                room=null;
                return true;
            }
            if(step==Step.BOARDED){
                if(!(mc.player.getVehicle() instanceof StarshipEntity))return false;
                mc.player.setYRot(0);mc.player.setXRot(3);
                // Allow the boarding notification to fade. Aim at a casing to show the real Jade overlay.
                if(++stable<220)return false;
                check(mc.hitResult instanceof BlockHitResult hit&&mc.level.getBlockState(hit.getBlockPos())
                    .is(BuiltInRegistries.BLOCK.get(ResourceLocation.parse("sencly:machine_casing"))),"HUD test target");
                ConsoleTrial.shot("flight-jade");
                stable=0;PilotKeys.chart();step=Step.CHART;
                return false;
            }
            if(step==Step.CHART){
                if(!(mc.screen instanceof ChartScreen)||++stable<10)return false;
                ConsoleTrial.shot("flight-chart");
                mc.screen.onClose();
                check(mc.screen==null&&mc.player.getVehicle() instanceof StarshipEntity,"closing in-flight chart");
                ConsoleTrial.passStep("Boarded a real ship, targeted casing with Jade, opened the chart by key and returned to the cockpit");
                mc.options.hideGui=hidden;
                mc.options.setCameraType(originalView);
                pending=server.submit(room::restore);
                step=Step.RESTORE;
                return false;
            }
            boolean held=step==Step.HELD;
            if(!mc.player.blockPosition().equals(room.feet)||mc.screen!=null||
               !mc.player.getOffhandItem().isEmpty()||
               !(held?mc.player.getMainHandItem().is(stack("sencly:extractor").getItem()):mc.player.getMainHandItem().isEmpty())||
               mc.level.getBrightness(LightLayer.SKY,room.feet)!=0){stable=0;return false;}
            if(++stable<30)return false;
            var pos=room.feet.above();
            double level=dynamicLevel(pos);
            check(mc.level.getBrightness(LightLayer.BLOCK,pos)==0,"logical block lighting changed");
            stable=0;
            if(step==Step.DARK){
                dark=shot(mc,"dark",level);
                check(level<.1,"empty hand is luminous");
                pending=server.submit(()->room.hands(stack("sencly:extractor"),ItemStack.EMPTY));
                step=Step.HELD;
            }else if(held){
                lit=shot(mc,"held",level);
                check(level>4&&lit>dark+3,"no visible dynamic light");
                pending=server.submit(()->room.hands(ItemStack.EMPTY,ItemStack.EMPTY));
                step=Step.CLEARED;
            }else if(step==Step.CLEARED){
                double cleared=shot(mc,"cleared",level);
                check(level<.1&&cleared<lit-3,"light persisted after unequip");
                // The ship is behind the camera so the same wall remains visible. Use only a
                // disposable client entity, without a launch, pilot, course or persistent ship.
                var feet=room.feet;
                ship=new StarshipEntity(mc.level,feet.getX()+.5,feet.getY(),feet.getZ()+.5-3.8,180,0);
                check(mc.level.getEntity(ship.getId())==null,"occupied entity id");
                mc.level.addEntity(ship);
                step=Step.SHIP;
            }else if(step==Step.SHIP){
                near=level;
                check(near>3&&shot(mc,"ship-near",level)>dark+1,"no dynamic light around the ship");
                ship.setPos(ship.getX(),ship.getY(),ship.getZ()-2.4);
                step=Step.MOVED;
            }else if(step==Step.MOVED){
                shot(mc,"ship-far",level);
                check(level>0&&level<near-1,"ship light did not follow the emitter");
                ship.discard();ship=null;
                step=Step.DEPARTED;
            }else{
                double empty=shot(mc,"departed",level);
                check(level<.1&&Math.abs(empty-dark)<3,"ship left light behind after removal");
                mc.options.hideGui=false;
                pending=server.submit(room::board);
                step=Step.BOARDED;
            }
        }catch(Exception|AssertionError failure){
            if(ship!=null&&mc.level!=null&&mc.level.getEntity(ship.getId())==ship)ship.discard();
            mc.options.hideGui=hidden;
            mc.options.setCameraType(originalView);
            if(room!=null&&step!=Step.RESTORE)server.execute(room::restore);
            throw failure;
        }
        return false;
    }
}
