package plan.sencly.stellaris;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid = "sencly_stellaris")
public final class AuditFreshWorldLifecycleProbe {
    private static final String MODE = System.getProperty("sencly.auditFreshConstructor", "");
    private static boolean spawnEvent, witnessedCreation, armed;

    @SubscribeEvent
    public static void createSpawn(LevelEvent.CreateSpawnPosition event) {
        if (MODE.isEmpty() || !(event.getLevel() instanceof ServerLevel l) || !l.dimension().equals(Level.OVERWORLD)) return;
        spawnEvent = true;
        witnessedCreation = marked(l.getServer().getWorldData());
        if (witnessedCreation && MODE.equals("fresh")) {
            armed = FirstMoonEligibility.armFromObservedCreation(l.getServer().getWorldPath(LevelResource.ROOT));
        }
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        if (MODE.isEmpty()) return;
        try {
            var world = event.getServer().getWorldPath(LevelResource.ROOT);
            boolean dataMarked = marked(event.getServer().getWorldData());
            switch (MODE) {
                case "fresh" -> {
                    require(dataMarked && spawnEvent && witnessedCreation && armed,
                        "fresh world did not show constructor + spawn event: " + dataMarked + "/" + spawnEvent + "/" + witnessedCreation + "/" + armed);
                    require(FirstMoonEligibility.consume(world), "couldn't persist consumption from fresh record");
                }
                case "spent", "legacy" -> require(!dataMarked && !spawnEvent && !armed, "loaded world was fresh");
                case "legacy_reset" -> require(!dataMarked && spawnEvent && !witnessedCreation && !armed,
                    "old level with init=false did not correctly separate the event from constructor provenance");
                default -> throw new AssertionError("unknown probe mode " + MODE);
            }
            require(!FirstMoonEligibility.isArmed(world) && !FirstMoonEligibility.consume(world), "unexpected usable record");
            System.out.println("AUDIT_FRESH_CONSTRUCTOR_PASS mode=" + MODE + " spawn=" + spawnEvent + " newSettings=" + dataMarked);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.out.println("AUDIT_FRESH_CONSTRUCTOR_FAIL " + failure);
        }
    }

    private static boolean marked(Object data) {
        if (!(data instanceof AuditFreshWorldProvenance p)) throw new IllegalStateException("provenance mixin absent");
        return p.senclyAudit$createdFromNewSettings();
    }

    private static void require(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }
}
