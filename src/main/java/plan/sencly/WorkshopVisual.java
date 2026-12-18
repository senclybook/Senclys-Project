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

    private WorkshopVisual() {}

    static void set(Level world, BlockPos pos, boolean active) {
        if (!(world instanceof ServerLevel server)) return;
        var state = server.getBlockState(pos);
        if (state.hasProperty(WORKING) && state.getValue(WORKING) != active) {
            server.setBlock(pos, state.setValue(WORKING, active), Block.UPDATE_CLIENTS);
        }
    }
}
