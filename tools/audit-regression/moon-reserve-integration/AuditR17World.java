package plan.sencly.stellaris;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Test-only immutable eligibility, separate from a canonical chunk's deposited-once state. */
@EventBusSubscriber(modid="sencly_stellaris")
public final class AuditR17World {
    static final String MODE=System.getProperty("sencly.auditR17","");
    private static final String FILE="sencly-audit-r17-eligibility-v1";
    private static boolean spawn, genuine, armed;
    private static byte[] proof(MinecraftServer s) {
        return ("SENCLY-R17-ONLY:"+s.overworld().getSeed()+":moon:0,0\n").getBytes(StandardCharsets.US_ASCII);
    }
    private static Path root(MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT); }
    static boolean eligible(MinecraftServer s) {
        var bytes=proof(s);
        var path=root(s).resolve(FILE);
        try(var file=FileChannel.open(path,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)){
            if(file.size()!=bytes.length)return false;
            var buffer=ByteBuffer.allocate(bytes.length);
            while(buffer.hasRemaining())if(file.read(buffer)<0)return false;
            return java.util.Arrays.equals(bytes,buffer.array());
        } catch(IOException|SecurityException|UnsupportedOperationException ex){return false;}
    }
    private static boolean arm(MinecraftServer s) {
        if(!Files.notExists(root(s).resolve("level.dat_old"),LinkOption.NOFOLLOW_LINKS))return false;
        try(var file=FileChannel.open(root(s).resolve(FILE),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS)){
            var buffer=ByteBuffer.wrap(proof(s));
            while(buffer.hasRemaining())file.write(buffer);
            file.force(true);
            return true;
        } catch(IOException|SecurityException|UnsupportedOperationException ex){return false;}
    }
    @SubscribeEvent public static void create(LevelEvent.CreateSpawnPosition event) {
        if(MODE.isEmpty()||!(event.getLevel() instanceof ServerLevel w)||!w.dimension().equals(Level.OVERWORLD))return;
        spawn=true;
        genuine=w.getServer().getWorldData() instanceof AuditFreshWorldProvenance p && p.senclyAudit$createdFromNewSettings();
        if(genuine&&MODE.equals("provision"))armed=arm(w.getServer());
    }
    @SubscribeEvent public static void verify(ServerStartedEvent e) {
        if(MODE.isEmpty())return;
        var s=e.getServer();
        boolean ok=switch(MODE){
            case "provision" -> spawn&&genuine&&armed&&eligible(s);
            case "landing", "restart" -> !spawn&&!genuine&&!armed&&eligible(s);
            case "legacy" -> !genuine&&!armed&&!eligible(s);
            default -> false;
        };
        System.out.println("AUDIT_R17_WORLD_"+(ok?"PASS":"FAIL")+" mode="+MODE
            +" seed="+s.overworld().getSeed()+" spawn="+spawn+" newSettings="+genuine+" eligible="+eligible(s));
    }
}
