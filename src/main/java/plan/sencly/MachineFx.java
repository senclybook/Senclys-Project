package plan.sencly;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3f;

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

    static final DustParticleOptions GOLD=new DustParticleOptions(new Vector3f(1f,.58f,.11f),.55f);
    static final DustParticleOptions ICE=new DustParticleOptions(new Vector3f(.13f,.94f,1f),.59f);

    // No level references in values. Limit simultaneous bursts in stacked factories;
    // discard old columns even if their machines have since been removed.
    private static final Map<ServerLevel,Budget> budgets=new WeakHashMap<>();
    private static final class Budget {
        long tick=-1;
        int total;
        final Map<Long,Integer> bursts=new HashMap<>();
        final Map<Long,Long> audible=new HashMap<>();

        boolean visible(long column,long time) {
            if(time!=tick) {
                bursts.clear();
                total=0;
                if(time/100!=tick/100) audible.values().removeIf(t -> time-t>=20);
                tick=time;
            }
            if(total>=16 || bursts.merge(column,1,Integer::sum)>5)return false;
            total++;
            return true;
        }
    }

    private static Budget nearby(ServerLevel level,BlockPos pos) {
        if(level.players().isEmpty())return null;
        for(var player:level.players()) {
            if(player.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<=32*32)
                return budgets.computeIfAbsent(level,ignored -> new Budget());
        }
        return null;
    }

    /** Exhaust can clear a low conveyor. A roof inventory or a closed panel intercepts it. */
    private static boolean clear(Level level,BlockPos at,boolean high) {
        if(!level.hasChunkAt(at))return false;
        var state=level.getBlockState(at);
        if(state.isAir())return true;
        if(!state.getFluidState().isEmpty() || state.is(FactoryMute.BUTTON.get()))return false;
        var shape=state.getCollisionShape(level,at);
        return shape.isEmpty() || high && shape.max(Direction.Axis.Y)<.65;
    }
    static Direction vent(Level level,BlockPos pos,Direction face,boolean high) {
        if(clear(level,pos.relative(face),high && face.getAxis().isHorizontal()))return face;
        if(face!=Direction.UP && clear(level,pos.above(),false))return Direction.UP;
        Direction side=face.getAxis().isHorizontal()?face.getClockWise():Direction.NORTH;
        for(int i=0;i<4;i++,side=side.getClockWise())
            if(side!=face && clear(level,pos.relative(side),high))return side;
        return null;
    }

    private static void sparks(ServerLevel level,double x,double y,double z,Direction side) {
        level.sendParticles(ParticleTypes.SMALL_FLAME,x,y,z,0,.017*side.getStepX(),.038,.017*side.getStepZ(),1);
        level.sendParticles(GOLD,x,y+.035,z,2,.075,.045,.075,.021);
    }
    // Invoked by the existing, rate-limited ignition/rotor event. Its own smoke and audio stay intact.
    static void thermal(ServerLevel level,BlockPos pos) {
        var budget=nearby(level,pos);
        if(budget==null || !budget.visible(ChunkPos.asLong(pos),level.getGameTime()))return;
        var side=vent(level,pos,Direction.UP,true);
        if(side!=null)sparks(level,pos.getX()+.5+side.getStepX()*.57,
            pos.getY()+(side==Direction.UP?1.06:.82),pos.getZ()+.5+side.getStepZ()*.57,side);
    }

    static void star(ServerLevel level,BlockPos pos) {
        long now=level.getGameTime();
        // Leave every sixth tick to the reactor's built-in flame / rod burst.
        if(now%6==0 || (now+pos.hashCode())%11!=0 || level.players().isEmpty())return;
        var budget=nearby(level,pos);
        if(budget==null || !(level.getBlockEntity(pos) instanceof Substation.StarUnit star) || !star.formed
                || !budget.visible(ChunkPos.asLong(pos),now))return;
        // The working lamp also lights on battery discharge. Only the live core flag proves generation.
        if(!star.getUpdateTag(level.registryAccess()).getBoolean("Active"))return;
        var depth=Direction.valueOf(star.front.name()).getOpposite();
        var centre=pos.relative(depth,4).above(3);
        if(!level.hasChunkAt(centre) || !level.isEmptyBlock(centre))return;
        var side=depth.getClockWise();
        double x=centre.getX()+.5,z=centre.getZ()+.5;
        for(int d=-1;d<=1;d+=2) {
            double dx=.68*d*side.getStepX(),dz=.68*d*side.getStepZ();
            level.sendParticles(d<0?ICE:GOLD,x+dx,centre.getY()+.24,z+dz,0,-.15*dx,.65,-.15*dz,1);
        }
    }

    static void formation(ServerLevel level,BlockPos pos,Direction face) {
        var budget=nearby(level,pos);
        if(budget==null)return;
        long now=level.getGameTime(),column=ChunkPos.asLong(pos);
        if(budget.visible(column,now)) {
            var side=vent(level,pos,face,true);
            if(side!=null) {
                double x=pos.getX()+.5+side.getStepX()*.64,z=pos.getZ()+.5+side.getStepZ()*.64;
                double y=pos.getY()+(side==Direction.UP?1.13:.80);
                level.sendParticles(ParticleTypes.END_ROD,x,y,z,5,.12,.12,.12,.02);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,x,y,z,3,.15,.1,.15,.02);
            }
        }
        if(level.getBlockEntity(pos) instanceof ProcessPlant plant && plant.quiet)return;
        if(now-budget.audible.getOrDefault(column,-20L)>=20 && !FactoryMute.muted(level,pos)) {
            budget.audible.put(column,now);
            FactoryMute.sound(level,pos,SoundEvents.BEACON_POWER_SELECT,.36f,1.6f);
        }
    }

    void pulse(Level world,BlockPos pos,Direction face,boolean finished) {
        if(!(world instanceof ServerLevel level))return;
        Budget budget=nearby(level,pos);
        if(budget==null)return;
        long now=level.getGameTime(),column=ChunkPos.asLong(pos);
        if(budget.visible(column,now)) {
            if(this==MATRIX)face=level.getBlockState(pos).getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(face);
            boolean hot=this==SMELT || this==REFINE;
            var side=vent(level,pos,face,this!=DRILL);
            if(side!=null) {
                double x=pos.getX()+.5+side.getStepX()*.57,z=pos.getZ()+.5+side.getStepZ()*.57;
                double y=pos.getY()+(side==Direction.UP?1.05:this==DRILL?.36:.83);
                if(hot) {
                    sparks(level,x,y,z,side);
                    // Keep embers at the door and use the roof vent for heat where possible.
                    if(side!=Direction.UP && clear(level,pos.above(),false))
                        level.sendParticles(ParticleTypes.SMOKE,pos.getX()+.5,pos.getY()+1.04,
                            pos.getZ()+.56,0,0,.028,0,1);
                    else level.sendParticles(ParticleTypes.SMOKE,x,y+.03,z,0,0,.028,0,1);
                } else level.sendParticles(particle,x,y,z,finished?3:1,.045,.025,.045,.018);
            }
        }
        if(!finished || now-budget.audible.getOrDefault(column,-20L)<20
                || FactoryMute.muted(level,pos)) return;
        budget.audible.put(column,now);
        FactoryMute.sound(level,pos,sound,.12f,pitch);
    }
}
