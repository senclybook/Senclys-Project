package plan.sencly;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import static plan.sencly.PlantWork.Status;

/** The optional flight module owns the ship. Core only knows the dock and its commissioning contract. */
public final class Shipyard {
    static final String VESSEL = "sencly_stellaris:starship";
    private Shipyard() {}

    public interface Vessel {
        void commission(UUID team, Direction bow);
    }

    static BlockPos berth(ProcessPlant yard) {
        // Same local origin as the assembly jig. The controller sits one block above the deck.
        return yard.getBlockPos().relative(Direction.valueOf(yard.front.name()).getOpposite(), 7);
    }

    static boolean moored(ServerLevel world, ProcessPlant yard) {
        // A bystander can block delivery, but only a real hull can light the boarding lamps.
        return !world.getEntities((net.minecraft.world.entity.Entity)null, new AABB(berth(yard)),
                e -> e instanceof Vessel && e.isAlive()).isEmpty();
    }

    static Status clearance(ServerLevel world, ProcessPlant yard) {
        var center = berth(yard);
        boolean alongZ = Direction.valueOf(yard.front.name()).getAxis() == Direction.Axis.Z;
        int dx = alongZ ? 4 : 5, dz = alongZ ? 5 : 4;
        var low = center.offset(-dx, 0, -dz);
        var high = center.offset(dx, 5, dz);
        if (world.isOutsideBuildHeight(high) || !world.getWorldBorder().isWithinBounds(low)
                || !world.getWorldBorder().isWithinBounds(high) || !world.hasChunksAt(low, high)) return Status.SHAFT;
        var space = AABB.encapsulatingFullBlocks(low, high);
        if (!world.getEntities((net.minecraft.world.entity.Entity)null, space, e -> !e.isSpectator() &&
                (e instanceof Vessel || e instanceof LivingEntity || e.canBeCollidedWith())).isEmpty())
            return Status.BERTH;
        // The blueprint checks the lower five layers. Check the departure opening too.
        if (world.containsAnyLiquid(space) || world.getBlockCollisions(null, space).iterator().hasNext())
            return Status.SHAFT;
        return Status.IDLE;
    }

    static boolean launch(ServerLevel world, ProcessPlant yard, ProcessRecipe order) {
        if (yard.team == null || !VESSEL.equals(order.launch()) || clearance(world, yard) != Status.IDLE)
            return false;
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(order.launch()));
        var ship = type.isEmpty() ? null : type.get().create(world);
        if (!(ship instanceof Vessel vessel)) return false;
        var pad = berth(yard);
        ship.setPos(pad.getX() + .5, pad.getY(), pad.getZ() + .5);
        vessel.commission(yard.team, Direction.valueOf(yard.front.name()));
        // EntityJoinLevelEvent may veto this launch. No item or tank is debited until it succeeds.
        return world.addFreshEntity(ship) && !ship.isRemoved();
    }
}
