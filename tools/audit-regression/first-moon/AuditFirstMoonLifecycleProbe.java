package plan.sencly.stellaris;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Test-only probe: put this class into a disposable server copy, never the release jar. */
@EventBusSubscriber(modid = "sencly_stellaris")
public final class AuditFirstMoonLifecycleProbe {
    private static final String MODE = System.getProperty("sencly.auditFirstMoon", "");
    private static boolean eventObserved;
    private static boolean armed;
    private static boolean levelDatAtSpawn;

    @SubscribeEvent
    public static void initialSpawn(LevelEvent.CreateSpawnPosition event) {
        if (MODE.isEmpty() || MODE.equals("untracked") || !(event.getLevel() instanceof ServerLevel l)
                || !l.dimension().equals(Level.OVERWORLD)) return;
        eventObserved = true;
        Path world=l.getServer().getWorldPath(LevelResource.ROOT);
        levelDatAtSpawn=Files.isRegularFile(world.resolve("level.dat"));
        armed = FirstMoonEligibility.armNewWorld(world);
        System.out.println("AUDIT_FIRST_MOON_SPAWN_EVENT levelDatAtSpawn=" + levelDatAtSpawn + " armed=" + armed);
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        if (MODE.isEmpty()) return;
        try {
            Path world = event.getServer().getWorldPath(LevelResource.ROOT);
            // Explicitly isolated marker: this demonstrates the world mutation/normal-save branch
            // without weakening the real new-world gate or touching the live level.dat.
            Path fixtureState = world.resolve("first-moon-qa-only");
            var moon = event.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.parse("stellaris:moon")));
            require(moon != null, "locked Moon dimension unavailable");
            if (MODE.equals("untracked")) {
                require(!FirstMoonEligibility.isArmed(world),"untracked world unexpectedly armed");
                System.out.println("AUDIT_FIRST_MOON_LIFECYCLE_PASS mode=untracked");
                return;
            }
            switch (MODE) {
                case "fresh" -> {
                    require(eventObserved && levelDatAtSpawn && !armed, "dedicated pre-save behavior changed");
                    Files.createDirectory(fixtureState);
                    require(FirstMoonEligibility.armNewWorld(fixtureState), "could not arm isolated fixture state");
                    MoonOreAccessProbe.verify(moon, fixtureState);
                    require(!FirstMoonEligibility.consume(fixtureState),"fixture claim replayed");
                }
                case "spent" -> {
                    require(!eventObserved && !armed, "restarting an existing world fired initial spawn");
                    require(Files.isDirectory(fixtureState) && !FirstMoonEligibility.consume(fixtureState),
                        "fixture consumption did not survive restart");
                    BlockPos mined=BlockPos.of(Long.parseLong(Files.readString(fixtureState.resolve("mined-fixture-pos"))));
                    moon.getChunkAt(mined);
                    require(moon.isEmptyBlock(mined) && !moon.isEmptyBlock(MoonOreAccessProbe.fixtureFeet(moon).below()),
                        "mined block or saved fixture did not survive restart");
                }
                case "legacy" -> require(!eventObserved && !armed && !Files.exists(fixtureState),
                    "existing unarmed world fired initial spawn or gained a fixture");
                default -> throw new AssertionError("unknown first Moon test mode");
            }
            require(!FirstMoonEligibility.isArmed(world) && !FirstMoonEligibility.consume(world),
                "absent or already-spent claim became usable");
            System.out.println("AUDIT_FIRST_MOON_LIFECYCLE_PASS mode=" + MODE);
        } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("AUDIT_FIRST_MOON_LIFECYCLE_FAIL " + t);
        }
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
