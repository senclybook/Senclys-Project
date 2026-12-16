package plan.sencly.stellaris;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid="sencly_stellaris")
public final class OreYieldProbe {
    private static BlockPos target;
    private static int returned, bonus, primary, events;

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void drops(BlockDropsEvent event) {
        if (target == null || !target.equals(event.getPos())) return;
        events++;
        for (var drop : event.getDrops()) {
            var stack = drop.getItem();
            if (stack.is(event.getState().getBlock().asItem())) returned += stack.getCount();
            else if (stack.is(StellarisItems.RAW_TITANIUM.get())) bonus += stack.getCount();
            else if (!stack.isEmpty()) primary += stack.getCount();
        }
    }

    private static void sample(FakePlayer player, BlockPos p, Block ore, ItemStack tool,
                               int expectReturned, int expectBonus) {
        var l = player.serverLevel();
        var initial = l.getBlockState(p);
        if (!initial.isAir()) throw new AssertionError("occupied test cell");
        player.setPos(p.getX()+.5, p.getY()+1, p.getZ()+.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        returned = bonus = primary = events = 0;
        target = p;
        try {
            if (!l.setBlockAndUpdate(p, ore.defaultBlockState()) || !player.gameMode.destroyBlock(p))
                throw new AssertionError("harvest");
            System.out.println("R33_YIELD " + BuiltInRegistries.BLOCK.getKey(ore)
                    + " returned=" + returned + " primary=" + primary + " bonus=" + bonus);
            if (events != 1 || returned != expectReturned || bonus != expectBonus
                    || (primary > 0) != (expectReturned == 0)) throw new AssertionError("yield");
        } finally {
            target = null;
            l.setBlockAndUpdate(p, initial);
        }
    }

    @SubscribeEvent public static void test(ServerStartedEvent e) {
        if (!Boolean.getBoolean("sencly.testOreYield")) return;
        var s = e.getServer();
        if (!s.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe")) return;
        var l = s.overworld();
        var p = l.getSharedSpawnPos().atY(252);
        boolean fixed = Boolean.getBoolean("sencly.fixedOreYield");
        try {
            var registry = BuiltInRegistries.BLOCK;
            var intact = registry.getOptional(ResourceLocation.parse("stellaris:mars_ostrum_ore")).orElseThrow();
            var desh = registry.getOptional(ResourceLocation.parse("stellaris:moon_desh_ore")).orElseThrow();
            var tharsite = registry.getOptional(ResourceLocation.parse("stellaris:mars_tharsite_ore")).orElseThrow();
            var player = new FakePlayer(l, new GameProfile(UUID.randomUUID(), "OreYield"));
            sample(player, p, intact, new ItemStack(Items.IRON_PICKAXE), 1, fixed ? 0 : 2);
            sample(player, p.east(3), desh, new ItemStack(Items.NETHERITE_PICKAXE), 0, 1);
            sample(player, p.west(3), tharsite, new ItemStack(Items.NETHERITE_PICKAXE), 0, 2);
            var silk = new ItemStack(Items.NETHERITE_PICKAXE);
            silk.enchant(l.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
            sample(player, p.south(3), desh, silk, 1, 0);
            if (fixed) {
                var rule = Stellaris.class.getDeclaredMethod("companionTitanium", Block.class, Iterable.class, Function.class);
                Function<ItemStack, ItemStack> identity = Function.identity();
                var raw = new ItemStack(registry.get(ResourceLocation.parse("stellaris:moon_desh_ore")));
                var material = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("stellaris:raw_desh_ingot")));
                if (!rule.invoke(null, desh, List.of(ItemStack.EMPTY), identity).equals(0)
                        || !rule.invoke(null, desh, List.of(material, raw), identity).equals(0)
                        || !rule.invoke(null, desh, List.of(material), identity).equals(1))
                    throw new AssertionError("shared item-stack rule");
            }
            System.out.println("R33_YIELD_PASS fixed=" + fixed);
        } catch(Throwable t) { System.out.println("R33_YIELD_FAIL "+t); t.printStackTrace(); }
    }
}
