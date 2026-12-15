package plan.sencly;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/** Server-side pulses only on confirmed work, never on a recipe timer alone. */
enum MachineFx {
    DRILL(ParticleTypes.SMOKE, SoundEvents.DEEPSLATE_HIT, .82f),
    CRUSH(ParticleTypes.CRIT, FxSounds.CRUSHER_WORK.get(), 1f),
    MATRIX(ParticleTypes.ELECTRIC_SPARK, FxSounds.MATRIX_WORK.get(), 1f),
    SMELT(ParticleTypes.SMALL_FLAME, SoundEvents.FURNACE_FIRE_CRACKLE, 1.12f),
    REFINE(ParticleTypes.WHITE_SMOKE, SoundEvents.LAVA_EXTINGUISH, 1.65f),
    ASSEMBLE(ParticleTypes.WAX_OFF, FxSounds.ASSEMBLE.get(), 1.55f),
    CHARGE(ParticleTypes.ELECTRIC_SPARK, SoundEvents.AMETHYST_BLOCK_CHIME, 1.35f);

    private final SimpleParticleType particle;
    private final SoundEvent sound;
    private final float pitch;

    MachineFx(SimpleParticleType particle, SoundEvent sound, float pitch) {
        this.particle=particle;
        this.sound=sound;
        this.pitch=pitch;
    }

    // No level references in values. Limit simultaneous bursts in stacked factories;
    // discard old columns even if their machines have since been removed.
    private static final Map<ServerLevel,Budget> budgets=new WeakHashMap<>();
    private static final class Budget {
        long tick=-1;
        final Map<Long,Integer> bursts=new HashMap<>();
        final Map<Long,Long> audible=new HashMap<>();

        boolean visible(long column,long time) {
            if(time!=tick) {
                bursts.clear();
                if(time/100!=tick/100) audible.values().removeIf(t -> time-t>=20);
                tick=time;
            }
            return bursts.merge(column,1,Integer::sum)<=8;
        }
    }

    void pulse(Level world,BlockPos pos,Direction face,boolean finished) {
        if(!(world instanceof ServerLevel level) || level.players().isEmpty()) return;
        long now=level.getGameTime();
        long column=ChunkPos.asLong(pos);
        Budget budget=budgets.computeIfAbsent(level,ignored -> new Budget());
        if(budget.visible(column,now)) {
            // Vent at the output lip: inputs such as the barrel often cover the top.
            double x=pos.getX()+.5+face.getStepX()*.54;
            double z=pos.getZ()+.5+face.getStepZ()*.54;
            double y=pos.getY()+(this==DRILL?.36:.83);
            level.sendParticles(particle,x,y,z,finished?3:1,.045,.025,.045,.018);
        }
        if(!finished || now-budget.audible.getOrDefault(column,-20L)<20
                || FactoryMute.muted(level,pos)) return;
        budget.audible.put(column,now);
        FactoryMute.sound(level,pos,sound,.12f,pitch);
    }
}
