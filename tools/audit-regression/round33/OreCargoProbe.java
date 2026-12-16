package plan.sencly.stellaris;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Only for an empty, disposable star-space test world, with a loaded test crew. */
@EventBusSubscriber(modid = "sencly_stellaris")
public final class OreCargoProbe {
    private static void check(boolean ok, String error) {
        if (!ok) throw new AssertionError(error);
    }

    private static void sample(ServerLevel space, int x, String oreName, String cargoName, int expectedTi) {
        var target = new BlockPos(x, 151, 136);
        space.getChunkAt(target);
        var old = space.getBlockState(target);
        check(old.isAir(), "occupied test cell");
        var ore = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("stellaris:" + oreName)).orElseThrow();
        var cargo = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("stellaris:" + cargoName)).orElseThrow();
        var crew = new FakePlayer(space, new GameProfile(UUID.randomUUID(), "YieldCargo")) {
            @Override public boolean isCreative() { return false; }
        };
        crew.moveTo(x + .5, 150, 128.5, 0, 0);
        var ship = new StarshipEntity(space, x + .5, 150, 128.5, 0, 100);
        try {
            check(space.setBlockAndUpdate(target, ore.defaultBlockState()), "fixture");
            check(ship.fireMiningLaser(crew) && space.isEmptyBlock(target), "ship harvest");
            var pack = crew.getInventory();
            int count = pack.countItem(cargo);
            int ti = pack.countItem(StellarisItems.RAW_TITANIUM.get());
            int total = pack.items.stream().mapToInt(stack -> stack.getCount()).sum();
            check(count == 1 && ti == expectedTi && total == count + ti && ship.getFuel() == 96, "cargo totals");
            System.out.println("R33_CARGO " + cargoName + "=" + count + " titanium=" + ti + " fuel=" + ship.getFuel());
        } finally {
            ship.discard();
            space.setBlockAndUpdate(target, old);
        }
    }

    @SubscribeEvent
    public static void test(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.testOreCargo")) return;
        var server = event.getServer();
        if (!server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe")) return;
        try {
            var space = server.getLevel(StarshipEntity.STAR_SPACE_KEY);
            check(space != null, "star space absent");
            sample(space, 128, "mars_ostrum_ore", "mars_ostrum_ore", 0);
            sample(space, 144, "moon_desh_ore", "raw_desh_ingot", 1);
            sample(space, 160, "mars_tharsite_ore", "raw_tharsite", 2);
            System.out.println("R33_CARGO_PASS");
        } catch (Throwable t) {
            System.out.println("R33_CARGO_FAIL " + t);
            t.printStackTrace();
        }
    }
}
