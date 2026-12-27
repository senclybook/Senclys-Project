package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** Work lamps are purely visual. Update clients on transitions, not on every work tick. */
final class WorkshopVisual {
    static final BooleanProperty WORKING = BooleanProperty.create("working");
    static final BooleanProperty FORMED = BooleanProperty.create("formed");

    static final net.minecraft.world.level.block.state.properties.IntegerProperty SIGNAL =
        net.minecraft.world.level.block.state.properties.IntegerProperty.create("signal",0,2);
    private WorkshopVisual() {}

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
        if (state.hasProperty(WORKING) && state.getValue(WORKING) != active && MultiblockVisual.allowLamp(server,pos)) {
            server.setBlock(pos, state.setValue(WORKING, active), Block.UPDATE_CLIENTS);
        }
    }
}
