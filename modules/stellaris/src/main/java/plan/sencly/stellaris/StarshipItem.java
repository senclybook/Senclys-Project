package plan.sencly.stellaris;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import plan.sencly.Sencly;

/** Deployable NMS-style personal starship item (preserves stored fuel when packed/deployed). */
public final class StarshipItem extends Item {
    public StarshipItem(Properties props) {
        super(props.stacksTo(1));
    }

    public static ItemStack createWithFuel(int fuel) {
        return createPacked(fuel, new CompoundTag());
    }

    static ItemStack createPacked(int fuel, CompoundTag returnCoords) {
        ItemStack stack = new ItemStack(StellarisItems.STARSHIP.get());
        CompoundTag tag = new CompoundTag();
        tag.putInt("Fuel", Math.clamp(fuel, 0, StarshipEntity.MAX_FUEL));
        if (!returnCoords.isEmpty()) tag.put("ReturnCoords", returnCoords.copy());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    public static int readFuel(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return StarshipEntity.DEFAULT_START_FUEL;
        CompoundTag tag = cd.copyTag();
        return tag.contains("Fuel") ? Math.clamp(tag.getInt("Fuel"), 0, StarshipEntity.MAX_FUEL)
            : StarshipEntity.DEFAULT_START_FUEL;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.PASS;
        BlockPos placePos = ctx.getClickedPos().relative(ctx.getClickedFace());
        if (ctx.getPlayer() instanceof ServerPlayer sp
                && (!sp.mayBuild() || !serverLevel.mayInteract(sp, placePos))) {
            Sencly.tell(sp, "此区域受保护，无法部署星际飞船。");
            return InteractionResult.FAIL;
        }
        int fuel = readFuel(ctx.getItemInHand());
        float yaw = ctx.getPlayer() != null ? ctx.getPlayer().getYRot() : 0.0f;
        StarshipEntity ship = new StarshipEntity(
            serverLevel, placePos.getX() + 0.5, placePos.getY() + 0.05, placePos.getZ() + 0.5, yaw, fuel);
        ship.restoreAnvilData(ctx.getItemInHand());
        CustomData packed = ctx.getItemInHand().get(DataComponents.CUSTOM_DATA);
        if (packed != null) ship.restoreReturnCoords(packed.copyTag().getCompound("ReturnCoords"));
        if (!canDeploy(serverLevel, ship)) {
            if (ctx.getPlayer() instanceof ServerPlayer sp) {
                Sencly.tell(sp, "舰体周围空间不足，换到开阔处再部署。");
            }
            return InteractionResult.FAIL;
        }
        if (!serverLevel.addFreshEntity(ship)) return InteractionResult.FAIL;
        serverLevel.playSound(null, placePos, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.65f, 1.35f);
        if (ctx.getPlayer() instanceof ServerPlayer sp) {
            if (!sp.isCreative()) ctx.getItemInHand().shrink(1);
            Sencly.tell(sp, "星际飞船已部署（燃料 " + (fuel * 100 / StarshipEntity.MAX_FUEL)
                + "%）：右键登舱；持燃油或有电的工业蓄电池右键补给。潜行可确认超量加油；空手潜行右键收纳。");
        }
        return InteractionResult.CONSUME;
    }

    static boolean canDeploy(ServerLevel level, StarshipEntity ship) {
        var hull = ship.getBoundingBox();
        // As at warp arrival, the whole hull must fit, not just the clicked block.
        if (hull.minY < level.getMinBuildHeight()) return false;
        var border = level.getWorldBorder();
        if (hull.minX < border.getMinX() || hull.maxX > border.getMaxX()
                || hull.minZ < border.getMinZ() || hull.maxZ > border.getMaxZ()) return false;
        BlockPos min = BlockPos.containing(hull.minX, hull.minY, hull.minZ);
        BlockPos max = BlockPos.containing(hull.maxX, hull.maxY, hull.maxZ);
        if (!level.hasChunksAt(min, max)) return false;
        return !level.getBlockCollisions(ship, hull).iterator().hasNext()
            && level.getEntitiesOfClass(StarshipEntity.class, hull).isEmpty();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
        int fuel = readFuel(stack);
        out.add(Component.translatable("tip.sencly_stellaris.starship").withStyle(ChatFormatting.AQUA));
        out.add(Component.translatable("tip.sencly_stellaris.starship.2").withStyle(ChatFormatting.GRAY));
        out.add(Component.literal("燃料储量：" + (fuel * 100 / StarshipEntity.MAX_FUEL) + "%（"
            + fuel + "/" + StarshipEntity.MAX_FUEL + "）").withStyle(ChatFormatting.GOLD));
    }
}
