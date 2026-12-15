package plan.sencly.stellaris;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Test-only landing notes; not registered, no world marker, no edits to terrain. */
final class MoonTouchdownProbe {
    private static final ResourceLocation MOON = ResourceLocation.parse("stellaris:moon");
    private static final int SETTLE_TICKS = 5;

    private final StarshipEntity arrival;
    private final ServerPlayer pilot;
    private Vec3 previous;
    private int stable;

    private MoonTouchdownProbe(StarshipEntity arrival, ServerPlayer pilot) {
        this.pilot = pilot;
        this.arrival = arrival;
    }

    static MoonTouchdownProbe afterVerifiedTransfer(StarshipEntity departure, StarshipEntity arrival, ServerPlayer rider) {
        if (departure == arrival || !departure.isRemoved() || !departure.isInStarSpace()
                || !(arrival.level() instanceof ServerLevel l) || !l.dimension().location().equals(MOON)
                || !rider.isPassenger() || rider.getVehicle() != arrival || arrival.getFirstPassenger() != rider
                || arrival.getReentryTicks() <= 0) {
            throw new AssertionError("expected successful space-to-Moon transfer before checking touchdown");
        }
        return new MoonTouchdownProbe(arrival, rider);
    }

    BlockPos landByControls() {
        if (sample().isPresent()) throw new AssertionError("arrival altitude counted as touchdown");
        double entryY = arrival.getY();
        for (int tick = 0; tick < 900; tick++) {
            // Holding the normal vertical descent control. No resetting pitch, Y, or velocity.
            arrival.applyPilotInput((byte)0, (byte)0, (byte)-1, false, pilot.getYRot(), pilot.getXRot());
            arrival.tick();
            var grounded = sample();
            if (grounded.isPresent()) {
                if (entryY - arrival.getY() < 30) throw new AssertionError("did not descend from atmospheric entry");
                return grounded.get();
            }
        }
        throw new AssertionError("wanted a supported, settled Moon hull, got " + arrival.position());
    }

    void ascendByControls() {
        for (int tick = 0; tick < 900; tick++) {
            arrival.applyPilotInput((byte)0, (byte)0, (byte)1, false, pilot.getYRot(), pilot.getXRot());
            arrival.tick();
            if (arrival.isRemoved()) {
                if (!(pilot.getVehicle() instanceof StarshipEntity replacement) || !replacement.isInStarSpace()
                        || sample().isPresent()) throw new AssertionError("Moon touchdown remained valid after ascending");
                return;
            }
        }
        throw new AssertionError("grounded Moon ship never completed control-driven ascent at " + arrival.position());
    }

    Optional<BlockPos> sample() {
        if (arrival.isRemoved() || !(arrival.level() instanceof ServerLevel l)
                || !l.dimension().location().equals(MOON) || pilot.level() != l
                || pilot.getVehicle() != arrival || arrival.getFirstPassenger() != pilot
                || arrival.getReentryTicks() != 0) {
            previous = null;
            stable = 0;
            return Optional.empty();
        }
        Vec3 pos = arrival.position();
        var hull = arrival.getBoundingBox();
        // Check actual block support, not merely a low altitude or zero velocity while hovering.
        boolean safe = l.noCollision(arrival, hull) &&
            l.getBlockCollisions(arrival, hull.move(0,-0.0625,0)).iterator().hasNext();
        stable = safe && previous != null && pos.distanceToSqr(previous) < 1.0e-6 ? stable + 1 : 0;
        previous = pos;
        if (stable < SETTLE_TICKS) return Optional.empty();
        return Optional.of(BlockPos.containing(pos.x, hull.minY + 1.0e-4, pos.z));
    }
}
