package plan.sencly;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import static plan.sencly.Fixture.*;

/** Rendezvous within a single, newly created test run. Signals are write-once. */
final class Batch {
    static final int ACTOR=Integer.getInteger("sencly.actor",-1);
    static final int PORT=Integer.getInteger("sencly.port",0);
    static final int SOAK=Integer.getInteger("sencly.soak",0);
    static final String[] USERS={"Freighter","Navigator"};
    static final boolean CLIENT=ACTOR>=0&&ACTOR<USERS.length;
    static final boolean FLEET=PHASE.equals("fleet");
    private static final Path BOX=Path.of("").toAbsolutePath().normalize().getParent().resolve("signals");
    static void guard()throws IOException{
        require(Files.isDirectory(BOX)&&Files.readString(Path.of(".sencly-qa")).strip().equals(PHASE)
            &&(FLEET||PHASE.equals("opening")),"missing disposable-instance guard");
    }
    static boolean ready(String key){return Files.isRegularFile(BOX.resolve(key));}
    static boolean both(String key){return ready(key+".0")&&ready(key+".1");}
    static void signal(String key){
        try {
            guard();
            Files.writeString(BOX.resolve(key),Long.toString(System.currentTimeMillis()),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
            System.out.println("[QA milestone] "+key);
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    static void report(String key){signal(key+"."+ACTOR);}
    static void recover(net.minecraft.server.level.ServerPlayer player,Route route){
        var w=player.server.overworld();
        var p=route.wreck;
        require(w.getBlockState(p).is(Warehouse.CRATE.get()) && w.getBlockEntity(p) instanceof Warehouse.Stock supply
            && supply.getPersistentData().getBoolean(Sencly.WRECK_SALVAGE),"missing marked rescue crate "+p);
        player.teleportTo(w,p.getX()+.5,p.getY()+.5,p.getZ()-1.8,0,15);
        int prior=player.getInventory().countItem(Warehouse.ITEM.get());
        var hit=new net.minecraft.world.phys.BlockHitResult(p.getCenter(),net.minecraft.core.Direction.NORTH,p,false);
        var event=new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
            player,net.minecraft.world.InteractionHand.MAIN_HAND,p,hit);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
        require(event.isCanceled() && route.enrolled.contains(player.getUUID())
            && !Sencly.recover(player,route),"salvage receipt failed or repeated");
        require(player.getInventory().countItem(Warehouse.ITEM.get())==prior+1,"one starter warehouse per crew member");
        require(player.getInventory().countItem(FieldKit.WRENCH.get())==1
            &&player.getInventory().countItem(FieldKit.LASER.get())==1
            &&(player.getInventory().countItem(FieldKit.VISOR.get())==1
            ||player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(FieldKit.VISOR.get())),"starter equipment");
        require(plan.sencly.research.Research.hasEvent(w,plan.sencly.research.Research.teamId(player),"black_box"),"dispatch absent");
    }
}
