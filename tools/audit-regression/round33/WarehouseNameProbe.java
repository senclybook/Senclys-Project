package plan.sencly;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid="sencly")
public final class WarehouseNameProbe {
    private static BlockPos pos;
    private static ItemStack drop;
    private static int events;
    private static int cargo;
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void onSpawn(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
        if (pos!=null && e.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity entity
                && entity.blockPosition().equals(pos) && entity.getItem().is(Items.REDSTONE))
            cargo += entity.getItem().getCount();
    }
    private static void expect(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void observe(BlockDropsEvent event) {
        if (pos == null || !event.getPos().equals(pos) || !event.getState().is(Warehouse.BLOCK.get())) return;
        events++;
        for (var e : event.getDrops()) if (e.getItem().is(Warehouse.ITEM.get())) {
            expect(drop == null, "unexpected additional warehouse");
            drop = e.getItem().copy();
        }
    }
    private static Warehouse.Stock place(FakePlayer player, ItemStack item) {
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        expect(item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
            && item.isEmpty(), "placement");
        return (Warehouse.Stock) player.level().getBlockEntity(pos);
    }
    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.warehouseName")) return;
        boolean fixed = Boolean.getBoolean("sencly.warehouseNameFixed");
        var server = event.getServer();
        var w = server.overworld();
        try {
            expect(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"), "scratch only");
            pos = w.getSharedSpawnPos().atY(262);
            var player = new FakePlayer(w, new GameProfile(UUID.randomUUID(), "WarehouseTester"));
            player.setPos(pos.getX()+.5, pos.getY(), pos.getZ()+2.5);
            w.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            var name = Component.literal("蓝晶库").withStyle(ChatFormatting.AQUA);
            for (boolean named : new boolean[]{true, false}) {
                var item = new ItemStack(Warehouse.ITEM.get());
                if (named) item.set(DataComponents.CUSTOM_NAME, name);
                var container = place(player, item);
                expect(container.getContainerSize()==54, "slot count");
                expect(named ? name.equals(container.getCustomName()) : !container.hasCustomName(), "initial name");
                container.setItem(53, new ItemStack(Items.REDSTONE, 3));
                drop = null;
                events = 0;
                cargo = 0;
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
                expect(player.gameMode.destroyBlock(pos), "normal break");
                expect(events==1 && drop!=null && drop.getCount()==1, "warehouse loot");
                expect(cargo == 3, "expected exactly three loose cargo items: "+cargo);
                boolean keep = named && fixed;
                expect(keep ? name.equals(drop.get(DataComponents.CUSTOM_NAME)) : !drop.has(DataComponents.CUSTOM_NAME), "harvest name");
                expect(!drop.has(DataComponents.CONTAINER) && !drop.has(DataComponents.BLOCK_ENTITY_DATA), "unexpected cargo");
                var restored = place(player, drop.copy());
                expect(keep ? name.equals(restored.getCustomName()) : !restored.hasCustomName(), "restored name");
                expect(restored.isEmpty(), "unexpected stored items");
                w.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
            System.out.println("R33_WAREHOUSE_PASS fixed="+fixed+" placed=true namedAfterHarvest="+fixed+" namedAfterReplace="+fixed+" plain=ok looseCargo=3 cargoCopied=false");
        } catch(Throwable t) {
            System.err.println("R33_WAREHOUSE_FAIL "+t);
            t.printStackTrace();
        } finally {
            pos = null;
        }
    }
}
