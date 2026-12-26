package plan.sencly.stellaris;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

/** Exit for a player saved on a retired external route, including one without a vessel.
 * Does not mark any chart, flight, touchdown or delivery. */
final class LegacyTransit {
    private LegacyTransit(){}
    static boolean external(ServerPlayer player){
        return Stellaris.EXTERNAL_MOD_ID.equals(player.level().dimension().location().getNamespace());
    }
    private static boolean safe(ServerLevel world,BlockPos pos){
        if(!world.getWorldBorder().isWithinBounds(pos)||world.isOutsideBuildHeight(pos.above())
                ||!world.isEmptyBlock(pos)||!world.isEmptyBlock(pos.above()))return false;
        var floor=pos.below();
        var state=world.getBlockState(floor);
        if(state.is(Blocks.WATER)&&state.getFluidState().is(FluidTags.WATER))return true;
        return state.isFaceSturdy(world,floor,Direction.UP)&&state.getFluidState().isEmpty()
            &&!state.is(BlockTags.FIRE)&&!state.is(Blocks.MAGMA_BLOCK)&&!state.is(Blocks.CACTUS)
            &&!state.is(Blocks.CAMPFIRE)&&!state.is(Blocks.SOUL_CAMPFIRE)&&!state.is(Blocks.POWDER_SNOW);
    }
    static boolean rescue(ServerPlayer player){
        if(!external(player)||player.isPassenger()||player.isVehicle()||!player.isAlive())return false;
        var home=player.server.overworld();
        var origin=home.getSharedSpawnPos();
        BlockPos water=null;
        for(var offset:BlockPos.spiralAround(origin,12,Direction.EAST,Direction.SOUTH)){
            var spot=home.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,offset);
            if(!safe(home,spot))continue;
            if(home.getBlockState(spot.below()).is(Blocks.WATER)){
                if(water==null)water=spot.immutable();
                continue;
            }
            return move(player,home,spot);
        }
        return water!=null&&move(player,home,water);
    }
    private static boolean move(ServerPlayer player,ServerLevel home,BlockPos pos){
        var result=player.changeDimension(new DimensionTransition(home,Vec3.atBottomCenterOf(pos),Vec3.ZERO,
            player.getYRot(),0,DimensionTransition.DO_NOTHING));
        if(!(result instanceof ServerPlayer p)||p.serverLevel()!=home)return false;
        p.fallDistance=0;
        FlightChart.tell(p,"legacy_done");
        return true;
    }
}
