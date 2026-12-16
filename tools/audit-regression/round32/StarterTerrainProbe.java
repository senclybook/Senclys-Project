package plan.sencly.stellaris;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Disposable seeded world only; samples natural Desh, never creates deposits. */
@EventBusSubscriber(modid = "sencly_stellaris")
public final class StarterTerrainProbe {
    private static BlockPos target;
    private static ServerLevel moon;
    private static int raw, titanium, events;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void drops(BlockDropsEvent e) {
        if (target == null || e.getLevel() != moon || !target.equals(e.getPos())) return;
        events++;
        for (var entry : e.getDrops()) {
            var stack = entry.getItem();
            if (stack.is(StellarisItems.RAW_TITANIUM.get())) titanium += stack.getCount();
            else if (BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("stellaris:raw_desh_ingot")) raw += stack.getCount();
        }
    }
    private static void check(boolean b, String message) { if (!b) throw new AssertionError(message); }

    @SubscribeEvent
    public static void run(ServerStartedEvent e) {
        if (!Boolean.getBoolean("sencly.starterTerrain")) return;
        try {
            var server = e.getServer();
            check(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"), "scratch world only");
            moon = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("stellaris:moon")));
            check(moon != null, "missing moon");
            var ore = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("stellaris:moon_desh_ore")).orElseThrow();
            var p = new BlockPos.MutableBlockPos();
            int count = 0, sections = 0;
            for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) {
                var chunk = moon.getChunk(cx, cz);
                for (int i = 0; i < chunk.getSections().length; i++) {
                    var section = chunk.getSection(i);
                    if (section.hasOnlyAir() || !section.maybeHas(s -> s.is(ore))) continue;
                    sections++;
                    for (int x=0; x<16; x++) for (int z=0; z<16; z++) for (int y=0; y<16; y++) {
                        if (!section.getBlockState(x, y, z).is(ore)) continue;
                        count++;
                        p.set(cx*16+x, moon.getMinBuildHeight()+i*16+y, cz*16+z);
                        if (target==null || p.getY() > target.getY()) target=p.immutable();
                    }
                }
            }
            System.out.println("R32_TERRAIN_SAMPLE seed="+moon.getSeed()+" chunks=9 desh="+count+" sections="+sections+" top="+target);
            check(count>0 && target != null, "no natural ore in sample; inconclusive");
            var player = new FakePlayer(moon, new GameProfile(UUID.randomUUID(), "TerrainTest"));
            player.setPos(target.getX()+.5,target.getY()+1,target.getZ()+.5);
            var pick = new ItemStack(Items.IRON_PICKAXE);
            player.setItemInHand(InteractionHand.MAIN_HAND, pick);
            check(pick.isCorrectToolForDrops(moon.getBlockState(target)), "wrong tool");
            check(player.gameMode.destroyBlock(target) && !moon.getBlockState(target).is(ore), "harvest failed");
            check(events == 1 && raw>0 && titanium==1, "drop events="+events+" raw="+raw+" titanium="+titanium);
            System.out.println("R32_TERRAIN_PASS naturalDesh="+count+" harvested=1 rawDesh="+raw+" rawTitanium="+titanium);
        } catch (Throwable t) {
            System.out.println("R32_TERRAIN_FAIL "+t); t.printStackTrace();
        } finally { target=null; moon=null; }
    }
}
