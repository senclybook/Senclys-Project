package plan.sencly;

import java.util.HashSet;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;

/** Server-thread only. No references back to worlds and no saved state. */
final class UtilityFeedback {
    private static final WeakHashMap<ServerLevel, UtilityFeedback> LEVELS = new WeakHashMap<>();
    private final Gate smoke = new Gate(20), exhaust = new Gate(20), ignition = new Gate(100), piston = new Gate(100), rotor = new Gate(100);

    private static final class Gate {
        final HashSet<Long> sections = new HashSet<>();
        final int period;
        long window;
        Gate(int period) { this.period = period; }
        boolean allow(ServerLevel level, BlockPos pos) {
            long now = level.getGameTime() / period;
            if (window != now) {
                sections.clear();
                window = now;
            }
            return sections.add(SectionPos.asLong(pos));
        }
    }

    static void burn(ServerLevel level, BlockPos pos, boolean start) {
        UtilityFeedback fx = LEVELS.computeIfAbsent(level, key -> new UtilityFeedback());
        if (fx.smoke.allow(level, pos)) {
            level.sendParticles(ParticleTypes.SMOKE, pos.getX()+.5, pos.getY()+1.04, pos.getZ()+.5,
                1, .05, .01, .05, .008);
        }
        if (level.players().isEmpty() || FactoryMute.muted(level,pos)) return;
        // Reserve the section at ignition too; don't play both sounds together.
        if (start) {
            fx.rotor.allow(level,pos);
            if (fx.ignition.allow(level,pos)) FactoryMute.sound(level,pos,FxSounds.GENERATOR.get(),.18f,.96f);
        } else if (fx.rotor.allow(level,pos)) {
            FactoryMute.sound(level,pos,FxSounds.GENERATOR_WORK.get(),.18f,1f);
        }
    }

    static void pump(ServerLevel level, BlockPos pos, Direction facing, boolean start) {
        UtilityFeedback fx = LEVELS.computeIfAbsent(level, key -> new UtilityFeedback());
        if (fx.exhaust.allow(level, pos)) {
            level.sendParticles(ParticleTypes.WHITE_SMOKE, pos.getX()+.5+facing.getStepX()*.36, pos.getY()+1.04,
                pos.getZ()+.5+facing.getStepZ()*.36, 1, .02, .01, .02, .004);
        }
        if (start && !FactoryMute.muted(level, pos) && fx.piston.allow(level, pos)) FactoryMute.sound(level, pos, FxSounds.PUMP.get(), .15f, 1.05f);
    }
}
