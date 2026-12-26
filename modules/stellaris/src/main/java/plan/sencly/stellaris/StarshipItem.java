package plan.sencly.stellaris;

import static plan.sencly.Words.tr;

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
import net.minecraft.world.phys.Vec3;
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
        return createPacked(fuel, returnCoords, StarshipEntity.MAX_FUEL);
    }

    static ItemStack createPacked(int fuel, CompoundTag returnCoords, int maxFuel) {
        ItemStack stack = new ItemStack(StellarisItems.STARSHIP.get());
        CompoundTag tag = new CompoundTag();
        tag.putInt("Fuel", Math.clamp(fuel, 0, Math.max(StarshipEntity.MAX_FUEL, maxFuel)));
        if (!returnCoords.isEmpty()) tag.put("ReturnCoords", returnCoords.copy());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    public static int readMaxFuel(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return StarshipEntity.MAX_FUEL;
        return cd.copyTag().getBoolean("WarpMod") ? StarshipEntity.MAX_FUEL * 2 : StarshipEntity.MAX_FUEL;
    }

    public static int readFuel(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return StarshipEntity.DEFAULT_START_FUEL;
        CompoundTag tag = cd.copyTag();
        int cap = tag.getBoolean("WarpMod") ? StarshipEntity.MAX_FUEL * 2 : StarshipEntity.MAX_FUEL;
        return tag.contains("Fuel") ? Math.clamp(tag.getInt("Fuel"), 0, cap)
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
            Sencly.tell(sp,tr("ship.protected"));
            return InteractionResult.FAIL;
        }
        if(!(ctx.getPlayer() instanceof ServerPlayer operator))return InteractionResult.FAIL;
        if(!operator.isCreative()&&!Stellaris.canDepart(operator)&&serverLevel.dimension()==Level.OVERWORLD){
            FlightChart.tell(operator,"need_flight");return InteractionResult.FAIL;
        }
        int fuel = readFuel(ctx.getItemInHand());
        float yaw = ctx.getPlayer() != null ? ctx.getPlayer().getYRot() : 0.0f;
        StarshipEntity ship = new StarshipEntity(
            serverLevel, placePos.getX() + 0.5, placePos.getY() + 0.05, placePos.getZ() + 0.5, yaw, 0);
        ship.restoreAnvilData(ctx.getItemInHand());
        CustomData packed = ctx.getItemInHand().get(DataComponents.CUSTOM_DATA);
        if(packed!=null){
            var data=packed.copyTag();ship.restoreReturnCoords(data.getCompound("ReturnCoords"));ship.hold.load(data);
        }
        ship.setFuel(fuel);
        if(!ship.hold.claim(operator)){FlightChart.tell(operator,"other");return InteractionResult.FAIL;}
        // Never deploy inside the player (clicking the block under your feet used to spawn the hull around you and
        // push you on top of it). If the clicked spot overlaps a player, slide the ship forward along the look/facing
        // direction until the whole enlarged hull has clearance.
        var look = ctx.getPlayer() != null ? ctx.getPlayer().getLookAngle() : new Vec3(0, 0, 1);
        var flat = new Vec3(look.x, 0, look.z);
        if (flat.lengthSqr() < 0.09) {
            double rad = Math.toRadians(yaw);
            flat = new Vec3(-Math.sin(rad), 0, Math.cos(rad));
        } else {
            flat = flat.normalize();
        }
        boolean placed = false;
        for (double offset : new double[]{0.0, 3.2, 4.4, 5.6, 6.8, 8.0}) {
            ship.setPos(placePos.getX() + 0.5 + flat.x * offset, placePos.getY() + 0.05,
                placePos.getZ() + 0.5 + flat.z * offset);
            ship.setYRot(yaw);
            if (!canDeploy(serverLevel, ship)) continue;
            boolean overlapsPlayer = false;
            for (ServerPlayer other : serverLevel.players()) {
                if (other.getBoundingBox().inflate(0.25).intersects(ship.getBoundingBox())) {
                    overlapsPlayer = true;
                    break;
                }
            }
            if (!overlapsPlayer) { placed = true; break; }
        }
        if (!placed) {
            if (ctx.getPlayer() instanceof ServerPlayer sp) {
                Sencly.tell(sp,tr("ship.clear"));
            }
            return InteractionResult.FAIL;
        }
        if (!serverLevel.addFreshEntity(ship)) return InteractionResult.FAIL;
        serverLevel.playSound(null, ship.blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.65f, 1.35f);
        if (ctx.getPlayer() instanceof ServerPlayer sp) {
            if (!sp.isCreative()) ctx.getItemInHand().shrink(1);
            Sencly.tell(sp,tr("ship.ready",ship.getFuel()*100/ship.maxFuel(),FlightChart.key("chart"),FlightChart.key("pulse_drive")));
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
        int maxFuel = readMaxFuel(stack);
        out.add(Component.translatable("tip.sencly_stellaris.starship").withStyle(ChatFormatting.AQUA));
        out.add(Component.translatable("tip.sencly_stellaris.starship.2",FlightChart.key("chart")).withStyle(ChatFormatting.GRAY));
        out.add(tr("ship.fuel",fuel*100/maxFuel,fuel,maxFuel).withStyle(ChatFormatting.GOLD));
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd != null) {
            CompoundTag tag = cd.copyTag();
            var mods = new java.util.ArrayList<String>();
            if (tag.getBoolean("WarpMod")) mods.add(Component.translatable("item.sencly_stellaris.warp_stabilizer").getString());
            if (tag.getBoolean("CannonMod")) mods.add(Component.translatable("item.sencly_stellaris.pulse_cannon_module").getString());
            if (tag.getInt("Capacity") >= 128) mods.add(Component.translatable("item.sencly_stellaris.heavy_hold_module").getString());
            if (!mods.isEmpty()) out.add(Component.literal("★ " + String.join(" · ", mods)).withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }
}
