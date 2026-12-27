package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** Work lamps are purely visual. Update clients on transitions, not on every work tick. */
@EventBusSubscriber(modid="sencly")
public final class WorkshopVisual {
    static final BooleanProperty WORKING = BooleanProperty.create("working");
    static final BooleanProperty FORMED = BooleanProperty.create("formed");

    static final net.minecraft.world.level.block.state.properties.IntegerProperty SIGNAL =
        net.minecraft.world.level.block.state.properties.IntegerProperty.create("signal",0,2);
    private WorkshopVisual() {}

    // This machine has no client work flag. Its server ignition / rotor cue fires inside produce().
    // Listen only on that path so redstone-paused, muted and full generators never invent a cycle.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void firing(PlayLevelSoundEvent.AtPosition event) {
        if(!(event.getLevel() instanceof ServerLevel level) || event.getSource()!=SoundSource.BLOCKS
                || event.getSound()==null || !level.getServer().isSameThread())return;
        var sound=event.getSound().value();
        if(sound!=FxSounds.GENERATOR.get() && sound!=FxSounds.GENERATOR_WORK.get())return;
        var pos=BlockPos.containing(event.getPosition());
        if(!level.hasChunkAt(pos) || level.hasNeighborSignal(pos))return;
        var device=level.getBlockEntity(pos);
        if((device instanceof TieredPower.ThermalBE thermal && thermal.remaining>0
                || device instanceof CoalGenerator.Engine) && !FactoryMute.muted(level,pos))
            MachineFx.thermal(level,pos);
    }

    // Signal 1 indicates a missing input or blocked output, 2 is a configuration or power fault.
    static void indicate(ServerLevel level,BlockPos pos,boolean active,int signal){
        var before=level.getBlockState(pos);
        if(!before.hasProperty(WORKING)||!before.hasProperty(SIGNAL))return;
        var after=before.setValue(WORKING,active).setValue(SIGNAL,active?0:signal);
        if(before!=after && MultiblockVisual.allowLamp(level,pos))level.setBlock(pos,after,Block.UPDATE_CLIENTS);
    }

    static void set(Level world, BlockPos pos, boolean active) {
        if (!(world instanceof ServerLevel server)) return;
        var state = server.getBlockState(pos);
        if (active && state.is(Substation.STAR.get())) MachineFx.star(server,pos);
        if (state.hasProperty(WORKING) && state.getValue(WORKING) != active && MultiblockVisual.allowLamp(server,pos)) {
            server.setBlock(pos, state.setValue(WORKING, active), Block.UPDATE_CLIENTS);
        }
    }
}
