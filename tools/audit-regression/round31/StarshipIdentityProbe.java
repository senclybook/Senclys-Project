package plan.sencly.stellaris;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@EventBusSubscriber(modid="sencly_stellaris")
public final class StarshipIdentityProbe {
    private static boolean watching;
    private static StarshipEntity deployed;
    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        if (watching && event.getEntity() instanceof StarshipEntity candidate) {
            check(deployed == null, "multiple ship spawns");
            deployed = candidate;
        }
    }

    private static void check(boolean ok, String error) {
        if (!ok) throw new AssertionError(error);
    }

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.identityProbe")) return;
        boolean fixed = Boolean.getBoolean("sencly.identityFixed");
        var level = event.getServer().overworld();
        var base = new BlockPos(48, 239, 48);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "R31Pilot"));
        player.setPos(48.5, 240, 45.5);
        var name = Component.literal("天舟-31").withStyle(ChatFormatting.AQUA);
        var coords = new CompoundTag();
        var row = new CompoundTag();
        row.putDouble("X", 138.25);
        row.putDouble("Z", -89.75);
        coords.put("minecraft:overworld", row);
        var original = level.getBlockState(base);
        try {
            level.setBlockAndUpdate(base, Blocks.STONE.defaultBlockState());
            for (boolean named : new boolean[]{true, false}) {
                var stack = StarshipItem.createPacked(173, coords);
                if (named) {
                    stack.set(DataComponents.CUSTOM_NAME, name);
                    stack.set(DataComponents.REPAIR_COST, 7);
                }
                player.setShiftKeyDown(false);
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                var hit = new BlockHitResult(Vec3.atBottomCenterOf(base.above()), Direction.UP, base, false);
                var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
                deployed = null;
                watching = true;
                try {
                    check(stack.useOn(context) == InteractionResult.CONSUME && stack.isEmpty(), "useOn failed");
                } finally {
                    watching = false;
                }
                check(deployed != null && !deployed.isRemoved(), "deployment");
                var ship = deployed;
                deployed = null;
                boolean keep = named && fixed;
                check(keep ? name.equals(ship.getCustomName()) : !ship.hasCustomName(), "deployed name");
                var tag = ship.saveWithoutId(new CompoundTag());
                ship.discard();
                var loaded = new StarshipEntity(StarshipEntity.TYPE.get(), level);
                loaded.load(tag);
                check(keep ? name.equals(loaded.getCustomName()) : !loaded.hasCustomName(), "saved name");
                check(loaded.getFuel() == 173 && loaded.encodedReturnCoords().equals(coords), "fuel/coordinates on load");
                player.setShiftKeyDown(true);
                check(loaded.interact(player, InteractionHand.MAIN_HAND) == InteractionResult.CONSUME
                        && loaded.isRemoved(), "failed to pack");
                var packed = player.getMainHandItem();
                check(packed.is(StellarisItems.STARSHIP.get()) && packed.getCount() == 1, "packed count");
                check(keep ? name.equals(packed.get(DataComponents.CUSTOM_NAME)) : !packed.has(DataComponents.CUSTOM_NAME), "packed name");
                check(packed.getOrDefault(DataComponents.REPAIR_COST, 0) == (keep ? 7 : 0), "anvil cost");
                check(StarshipItem.readFuel(packed) == 173 && packed.get(DataComponents.CUSTOM_DATA)
                        .copyTag().getCompound("ReturnCoords").equals(coords), "packed fuel/coordinates");
                player.getInventory().clearContent();
            }
            System.out.println("R31_SHIP_" + (fixed ? "FIXED_PASS name=preserved cost=7" : "STOCK_PASS name=lost cost=0")
                    + " fuel=173 coords=138.25,-89.75 unnamed=ok");
        } catch (Throwable failure) {
            System.out.println("R31_SHIP_FAIL " + failure);
            failure.printStackTrace();
        } finally {
            level.setBlockAndUpdate(base, original);
        }
    }
}
