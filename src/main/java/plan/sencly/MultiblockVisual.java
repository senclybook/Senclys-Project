package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import plan.sencly.multiblock.MultiblockBlueprint.Facing;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/** Pushes multiblock formed/unformed state to the controller blockstate and clients, with a one-shot formation flash. */
final class MultiblockVisual {
    private MultiblockVisual() {}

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
        server.setBlock(pos,next,Block.UPDATE_CLIENTS);
        if (formed && !state.getValue(WorkshopVisual.FORMED)) {
            server.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                14, 0.45, 0.55, 0.45, 0.025);
            server.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5,
                8, 0.35, 0.35, 0.35, 0.02);
            server.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.45f, 1.6f);
        }
    }
}
