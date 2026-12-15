package plan.sencly;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.multiblock.MultiblockHost;

@EventBusSubscriber(modid="sencly")
public final class MatrixMenuProbe {
    private static void check(boolean ok, String reason) { if (!ok) throw new AssertionError(reason); }

    @SubscribeEvent public static void start(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.matrixMenuProbe")) return;
        boolean fixed = Boolean.getBoolean("sencly.matrixMenuFixed");
        try {
            var server = event.getServer();
            check(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"), "disposable world only");
            var l = server.overworld();
            var spawn = l.getSharedSpawnPos();
            var pos = new BlockPos((spawn.getX() & ~15)+7, 235, (spawn.getZ() & ~15)+7);
            l.getChunkAt(pos);
            for (var s : MultiblockBlueprint.MATRIX_TOWER.slotsForTiers(1)) {
                var p = MultiblockHost.toBlockPos(MultiblockBlueprint.Facing.NORTH.toWorld(MultiblockHost.toPos(pos), s.lx(), s.ly(), s.lz()));
                l.setBlockAndUpdate(p, BuiltInRegistries.BLOCK.get(ResourceLocation.parse(s.preferredBlockId())).defaultBlockState());
            }
            var lab = (MatrixManufacturer) l.getBlockEntity(pos);
            var player = new FakePlayer(l, new GameProfile(UUID.randomUUID(), "LabMenuTester"));
            player.setPos(pos.getX()+.5, pos.getY(), pos.getZ()-1.5);
            var inv = player.getInventory();
            lab.toggle();
            check(lab.manufacturing && lab.checkAndUpdate(l).formed(), "formation");
            var menu = lab.createMenu(1, inv);
            check(menu.stillValid(player), "opening formed");
            inv.setItem(9, new ItemStack(Items.GLASS, 2));
            check(menu.quickMoveStack(player, 9).getCount() == 2 && inv.getItem(9).isEmpty(), "initial transfer");
            inv.setItem(9, new ItemStack(Items.GLASS, 3));
            var missing = pos.east().below();
            var casing = l.getBlockState(missing);
            l.setBlockAndUpdate(missing, Blocks.AIR.defaultBlockState());
            check(!lab.checkAndUpdate(l).formed(), "controller recognized missing casing");
            boolean valid = menu.stillValid(player);
            var moved = menu.quickMoveStack(player, 9);
            check(valid != fixed && moved.getCount() == (fixed ? 0 : 3), "broken transfer result: valid="+valid+" moved="+moved);
            check(inv.getItem(9).getCount() == (fixed ? 3 : 0) && lab.getItem(0).getCount() == (fixed ? 2 : 5), "preserve contents");
            l.setBlockAndUpdate(missing, casing);
            check(lab.checkAndUpdate(l).formed(), "repair");
            var repaired = lab.createMenu(2, inv);
            check(repaired.stillValid(player), "reopen");
            inv.setItem(10, new ItemStack(Items.GLASS));
            check(repaired.quickMoveStack(player, 10).getCount()==1, "post-repair transfer");
            check(inv.countItem(Items.GLASS) + lab.getItem(0).getCount()==6, "total items");
            lab.toggle();
            check(!repaired.stillValid(player), "research mode");
            System.out.println("R32_MENU_PASS fixed="+fixed+" brokenValid="+valid+" brokenMoved="+moved.getCount()+" repairedMoved=1 conserved=6 modeClose=true");
        } catch (Throwable t) {
            System.out.println("R32_MENU_FAIL "+t);
            t.printStackTrace();
        }
    }
}
