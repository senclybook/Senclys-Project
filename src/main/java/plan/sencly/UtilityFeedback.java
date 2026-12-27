package plan.sencly;

import java.util.HashSet;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import plan.sencly.multiblock.MultiblockHost;

/** Server-thread only. No references back to worlds and no saved state. */
@EventBusSubscriber(modid="sencly")
final class UtilityFeedback {
    private static final WeakHashMap<ServerLevel, UtilityFeedback> LEVELS = new WeakHashMap<>();
    private final Gate smoke = new Gate(20), exhaust = new Gate(20), ignition = new Gate(100), piston = new Gate(100), rotor = new Gate(100);
    private final Gate assembly = new Gate(4);

    /** These are the existing post-commit cues in MultiblockVisual, Construction and BlueprintPlacement.
     * A successful build can emit both formation and commit in one tick. Play one confirmation. */
    @SubscribeEvent public static void assembly(PlayLevelSoundEvent.AtPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getSource()!=SoundSource.BLOCKS
                || event.getSound()==null || event.getNewVolume()<=0) return;
        var sound=event.getSound().value();
        float volume=event.getOriginalVolume(),pitch=event.getOriginalPitch();
        boolean formed=sound==SoundEvents.BEACON_POWER_SELECT && (volume==.45f || volume==.36f) && pitch==1.6f;
        boolean built=sound==SoundEvents.BEACON_ACTIVATE && volume==.45f && pitch==1.4f;
        boolean pasted=sound==SoundEvents.BEACON_ACTIVATE && volume==.5f && pitch==1.5f;
        if(!formed&&!built&&!pasted)return;
        var pos=BlockPos.containing(event.getPosition());
        if(!level.hasChunkAt(pos))return;
        if(pasted){
            // A selection's lower corner may be air. Check the operator in that case.
            if(!BlueprintData.allowedBlock(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString())
                    &&level.players().stream().noneMatch(p->p.blockPosition().closerThan(pos,40)
                        &&(p.getMainHandItem().is(BlueprintTool.ITEM.get())||p.getOffhandItem().is(BlueprintTool.ITEM.get()))))return;
        }else if(!(level.getBlockEntity(pos) instanceof MultiblockHost))return;
        if(FactoryMute.muted(level,pos)||!LEVELS.computeIfAbsent(level,k->new UtilityFeedback()).assembly.allow(level,pos)){
            event.setCanceled(true);
            return;
        }
        if(pasted){
            event.setNewVolume(Math.min(event.getNewVolume(),.115f));
            event.setNewPitch(1.25f);
            FactoryMute.sound(level,pos,SoundEvents.NOTE_BLOCK_HAT.value(),.12f,1.65f);
        }else{
            event.setSound(FxSounds.MULTIBLOCK_FORM);
            event.setNewVolume(Math.min(event.getNewVolume(),.32f));
            event.setNewPitch(1f);
        }
    }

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
