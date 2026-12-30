package plan.sencly;

import java.util.HashSet;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import plan.sencly.multiblock.MultiblockHost;

/** Server-thread only. No references back to worlds and no saved state. */
@EventBusSubscriber(modid="sencly")
final class UtilityFeedback {
    private static final WeakHashMap<ServerLevel, UtilityFeedback> LEVELS = new WeakHashMap<>();
    private final Gate smoke = new Gate(20), exhaust = new Gate(20), ignition = new Gate(100), piston = new Gate(100), rotor = new Gate(100);
    private final Gate assembly = new Gate(4);
    private final Gate elevator = new Gate(72), elevatorInspect = new Gate(20);
    private final Gate singularity = new Gate(68), starReactor = new Gate(64);
    private final Gate matrixSlot = new Gate(32), belt = new Gate(60);
    private final HashSet<Long> matrixSuppressed = new HashSet<>();
    private long matrixSuppressTick = Long.MIN_VALUE;

    /** These are the existing post-commit cues in MultiblockVisual, Construction and BlueprintPlacement.
     * A successful build can emit both formation and commit in one tick. Play one confirmation. */
    @SubscribeEvent public static void assembly(PlayLevelSoundEvent.AtPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getSource()!=SoundSource.BLOCKS
                || event.getSound()==null || event.getNewVolume()<=0) return;
        var sound=event.getSound().value();
        if (sound == FxSounds.MATRIX_WORK.get()) {
            var fx = LEVELS.get(level);
            if (fx != null && fx.matrixSuppressTick == level.getGameTime()
                    && fx.matrixSuppressed.contains(BlockPos.containing(event.getPosition()).asLong())) {
                event.setCanceled(true);
            }
            return;
        }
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

    /** Sparse ambient cue for dense working conveyor lines (checked once every 60 ticks per player). */
    @SubscribeEvent public static void beltAmbience(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (now % 60 != 0 || level.players().isEmpty() || !level.tickRateManager().runsNormally()) return;
        UtilityFeedback fx = LEVELS.computeIfAbsent(level, key -> new UtilityFeedback());
        for (ServerPlayer player : level.players()) {
            double px = player.getX(), py = player.getY(), pz = player.getZ();
            int minCx = ((int) Math.floor(px - 10.0)) >> 4;
            int maxCx = ((int) Math.floor(px + 10.0)) >> 4;
            int minCz = ((int) Math.floor(pz - 10.0)) >> 4;
            int maxCz = ((int) Math.floor(pz + 10.0)) >> 4;
            int activeCount = 0;
            int maxRate = 4;
            double bestDistSq = Double.MAX_VALUE;
            BlockPos bestPos = null;
            for (int cx = minCx; cx <= maxCx; cx++) {
                for (int cz = minCz; cz <= maxCz; cz++) {
                    var chunk = level.getChunkSource().getChunkNow(cx, cz);
                    if (chunk == null) continue;
                    for (var be : chunk.getBlockEntities().values()) {
                        if (!(be instanceof Machine m) || !m.belt || m.isRemoved()) continue;
                        if (m.blocked || (m.cargo.isEmpty() && m.head.isEmpty()) || m.lastStep < now - 24) continue;
                        BlockPos bp = m.getBlockPos();
                        double dx = bp.getX() + 0.5 - px;
                        double dy = bp.getY() + 0.5 - py;
                        double dz = bp.getZ() + 0.5 - pz;
                        double dSq = dx * dx + dy * dy + dz * dz;
                        if (dSq > 100.0) continue;
                        activeCount++;
                        if (m.rate > maxRate) maxRate = m.rate;
                        if (dSq < bestDistSq) {
                            bestDistSq = dSq;
                            bestPos = bp;
                        }
                    }
                }
            }
            if (activeCount < 3 || bestPos == null || beltAreaMuted(level, bestPos)) continue;
            if (!fx.belt.allow(level, bestPos)) continue;
            float vol = Math.min(0.105f, 0.060f + (activeCount - 3) * 0.006f);
            float pitch = maxRate >= 16 ? 1.06f : maxRate >= 8 ? 1.01f : 0.96f;
            FactoryMute.sound(level, bestPos, FxSounds.BELT_LOOP.get(), vol, pitch);
        }
    }

    private static boolean beltAreaMuted(ServerLevel level, BlockPos pos) {
        if (FactoryMute.muted(level, pos)) return true;
        for (Direction d : Direction.values()) {
            BlockPos adj = pos.relative(d);
            if (!level.hasChunkAt(adj)) continue;
            if (FactoryMute.muted(level, adj)) return true;
            var st = level.getBlockState(adj);
            if (st.is(FactoryMute.BUTTON.get()) && st.getBlock().getStateDefinition().getProperty("muted") instanceof BooleanProperty off
                    && st.getValue(off)) {
                return true;
            }
        }
        return false;
    }

    private static boolean playerWithin(ServerLevel level, double x, double y, double z, double range) {
        double maxSq = range * range;
        for (var p : level.players()) {
            if (p.distanceToSqr(x, y, z) <= maxSq) return true;
        }
        return false;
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

    /** Deep resonant magnetic tether hum anchored along the active 360-block Space Elevator shaft. */
    static void elevator(ServerLevel level, BlockPos controllerPos, BlockPos shaftCenter) {
        if (level.players().isEmpty() || FactoryMute.muted(level, controllerPos)) return;
        ServerPlayer nearest = null;
        double bestHorizSq = 44.0 * 44.0;
        double cx = shaftCenter.getX() + 0.5, cz = shaftCenter.getZ() + 0.5;
        int minY = shaftCenter.getY() - 18, maxY = shaftCenter.getY() + 196;
        for (ServerPlayer p : level.players()) {
            if (p.getY() < minY || p.getY() > maxY) continue;
            double dx = p.getX() - cx, dz = p.getZ() - cz;
            double hSq = dx * dx + dz * dz;
            if (hSq <= bestHorizSq) {
                bestHorizSq = hSq;
                nearest = p;
            }
        }
        if (nearest == null) return;
        UtilityFeedback fx = LEVELS.computeIfAbsent(level, key -> new UtilityFeedback());
        if (!fx.elevator.allow(level, controllerPos)) return;
        int soundY = Math.clamp((int) Math.round(nearest.getY()), shaftCenter.getY() + 2, shaftCenter.getY() + 172);
        BlockPos soundPos = new BlockPos(shaftCenter.getX(), soundY, shaftCenter.getZ());
        if (FactoryMute.muted(level, soundPos)) return;
        level.playSound(null, soundPos, FxSounds.ELEVATOR_HUM.get(), SoundSource.BLOCKS, 0.24f, 0.98f);
    }

    /** Subtle tactile confirmation when inspecting an active formed Space Elevator controller. */
    static void elevatorInspect(ServerLevel level, BlockPos controllerPos) {
        if (level.players().isEmpty() || FactoryMute.muted(level, controllerPos)) return;
        UtilityFeedback fx = LEVELS.computeIfAbsent(level, key -> new UtilityFeedback());
        if (!fx.elevatorInspect.allow(level, controllerPos)) return;
        FactoryMute.sound(level, controllerPos, FxSounds.UI_CLICK.get(), 0.20f, 1.12f);
    }

    /** Subtle gravitational lens low-frequency pulse from an active Singularity Calibration Ring. */
    static void singularity(ServerLevel level, BlockPos controllerPos, BlockPos ringCenter, boolean catalyzing) {
        if (level.players().isEmpty() || FactoryMute.muted(level, controllerPos) || FactoryMute.muted(level, ringCenter)) return;
        if (!playerWithin(level, ringCenter.getX() + 0.5, ringCenter.getY() + 0.5, ringCenter.getZ() + 0.5, 36.0)) return;
        UtilityFeedback fx = LEVELS.computeIfAbsent(level, key -> new UtilityFeedback());
        if (!fx.singularity.allow(level, controllerPos)) return;
        level.playSound(null, ringCenter, FxSounds.SINGULARITY_PULSE.get(), SoundSource.BLOCKS,
            catalyzing ? 0.25f : 0.20f, catalyzing ? 1.04f : 0.95f);
    }

    /** Controlled fusion magnetic containment thrum from an active 9x9x9 Artificial Star Reactor. */
    static void starReactor(ServerLevel level, BlockPos controllerPos, BlockPos coreCenter) {
        if (level.players().isEmpty() || FactoryMute.muted(level, controllerPos) || FactoryMute.muted(level, coreCenter)) return;
        if (!playerWithin(level, coreCenter.getX() + 0.5, coreCenter.getY() + 0.5, coreCenter.getZ() + 0.5, 34.0)) return;
        UtilityFeedback fx = LEVELS.computeIfAbsent(level, key -> new UtilityFeedback());
        if (!fx.starReactor.allow(level, controllerPos)) return;
        level.playSound(null, coreCenter, FxSounds.STAR_REACTOR_HUM.get(), SoundSource.BLOCKS, 0.23f, 1.0f);
    }

    /** Crisp crystalline lock chime when a Matrix Lab finishes synthesizing or consumes a matrix for research. */
    static void matrixSlot(ServerLevel level, BlockPos pos, boolean research) {
        if (level.players().isEmpty() || FactoryMute.muted(level, pos)) return;
        if (!playerWithin(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 28.0)) return;
        UtilityFeedback fx = LEVELS.computeIfAbsent(level, key -> new UtilityFeedback());
        if (!fx.matrixSlot.allow(level, pos)) return;
        long now = level.getGameTime();
        if (fx.matrixSuppressTick != now) {
            fx.matrixSuppressTick = now;
            fx.matrixSuppressed.clear();
        }
        fx.matrixSuppressed.add(pos.asLong());
        FactoryMute.sound(level, pos, FxSounds.MATRIX_SLOT.get(), 0.18f, research ? 1.08f : 0.98f);
    }
}
