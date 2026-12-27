package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import plan.sencly.multiblock.MultiblockBlueprint.Facing;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.multiblock.SiteCadence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/** Pushes multiblock formed/unformed state to the controller blockstate and clients, with a one-shot formation flash. */
final class MultiblockVisual {
    private MultiblockVisual() {}
    // A replacement controller at the same position starts with fresh clocks.
    private static final java.util.Map<MultiblockHost,SiteCadence.Lamp> SHELLS = new java.util.WeakHashMap<>();
    private static final java.util.Map<MultiblockHost,SiteCadence.Lamp> LAMPS = new java.util.WeakHashMap<>();

    /** Called only for a proposed state change. Single-block machines keep their original timing. */
    static boolean allowLamp(ServerLevel server, BlockPos pos) {
        return !(server.getBlockEntity(pos) instanceof MultiblockHost host)
            || LAMPS.computeIfAbsent(host, ignored -> new SiteCadence.Lamp()).allow(server.getGameTime());
    }

    static Facing front(BlockState state) {
        return Facing.valueOf(state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.NORTH).name());
    }

    static void setFormed(Level world, BlockPos pos, boolean formed, Facing facing) {
        if (!(world instanceof ServerLevel server)) return;
        var state = server.getBlockState(pos);
        if (!state.hasProperty(WorkshopVisual.FORMED)) return;
        var next=state.setValue(WorkshopVisual.FORMED,formed);
        if(formed && next.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
            next=next.setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.valueOf(facing.name()));
        if(next==state)return;
        boolean changed=state.getValue(WorkshopVisual.FORMED)!=formed;
        if(changed && !formed && next.hasProperty(WorkshopVisual.WORKING))
            next=next.setValue(WorkshopVisual.WORKING,false);
        // A repair may be the last validation for 100 ticks. Never discard structural truth.
        if(!server.setBlock(pos,next,Block.UPDATE_CLIENTS) || !changed)return;
        if(server.getBlockEntity(pos) instanceof MultiblockHost host) {
            LAMPS.remove(host);
            if(formed && !SHELLS.computeIfAbsent(host,ignored -> new SiteCadence.Lamp()).allow(server.getGameTime()))return;
        }
        if(formed)MachineFx.formation(server,pos,Direction.valueOf(facing.name()));
    }
}
