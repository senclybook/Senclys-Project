package plan.sencly.stellaris;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Test-only, using real bootstrap and persisted GalaxyData. */
@EventBusSubscriber(modid="sencly_stellaris")
public final class AuditR18SeedProbe {
    private static final String MODE=System.getProperty("sencly.auditR18","");
    private static boolean infraOnly, preserveEvidence, noStoredIdentity;
    private static Path world(MinecraftServer s){return s.getWorldPath(LevelResource.ROOT);}
    private static void need(boolean yes,String msg){if(!yes)throw new AssertionError(msg);}
    @SubscribeEvent public static void beforeLevels(ServerAboutToStartEvent e){
        if(MODE.isEmpty())return;
        var root=world(e.getServer());
        var space=root.resolve("dimensions/sencly_stellaris/star_space");
        var data=space.resolve("data");
        noStoredIdentity=Files.notExists(root.resolve("data/sencly_stellaris.dat"),LinkOption.NOFOLLOW_LINKS);
        preserveEvidence=GalaxyData.hasLegacySpace(space);
        infraOnly=Files.isRegularFile(data.resolve("raids.dat"),LinkOption.NOFOLLOW_LINKS)
            && Files.isRegularFile(data.resolve("neoforge_data_attachments.dat"),LinkOption.NOFOLLOW_LINKS)
            && !preserveEvidence;
    }
    @SubscribeEvent public static void verify(ServerStartedEvent e){
        if(MODE.isEmpty())return;
        try{
            var s=e.getServer();
            var p=world(s).resolve("audit-r18-flight-seed.txt");
            long base=s.overworld().getSeed();
            long actual=base;
            switch(MODE){
                case "provision" -> need(noStoredIdentity && !Files.exists(world(s).resolve("data/sencly_stellaris.dat")),
                    "world already had a flight identity before first use");
                case "delayed-light","delayed-full","cold-full" -> {
                    need(noStoredIdentity&&!preserveEvidence,"before-use world had meaningful legacy or persisted flight identity");
                    if(MODE.startsWith("delayed"))need(infraOnly,"provision did not produce the exact ordinary save files");
                    actual=GalaxyData.usableFlightSeed(s).orElseThrow();
                    need(actual!=base&&GalaxyData.usableFlightSeed(s).orElseThrow()==actual,"fresh flight seed not salted/stable");
                    Files.writeString(p,Long.toString(actual),StandardOpenOption.CREATE_NEW);
                }
                case "legacy" -> {
                    need(noStoredIdentity&&preserveEvidence,"unknown legacy witness lost");
                    actual=GalaxyData.usableFlightSeed(s).orElseThrow();
                    need(actual==base,"conservative legacy flight seed changed");
                }
                case "retained" -> {
                    need(!noStoredIdentity,"saved flight identity disappeared");
                    actual=GalaxyData.usableFlightSeed(s).orElseThrow();
                    need(actual!=base&&actual==Long.parseLong(Files.readString(p)),"saved flight identity was reseeded");
                }
                default -> throw new AssertionError("unknown mode "+MODE);
            }
            System.out.println("AUDIT_R18_SEED_PASS mode="+MODE+" world="+base+" flight="+actual+" ordinaryFiles="+infraOnly);
        }catch(Throwable t){t.printStackTrace();System.out.println("AUDIT_R18_SEED_FAIL "+t);}
    }
}
