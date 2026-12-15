package plan.sencly.stellaris;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Read-only, single-chunk native surface BFS, in the disposable dedicated server only. */
final class MoonWalkProbe {
    private static final List<Direction> H = List.of(Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST);
    private static final int MAX_STEPS = 32;
    record Step(BlockPos feet,int steps) {}
    record Sample(boolean start, int walkable, int exposed, int shortest) {}

    private static boolean room(ServerLevel w, LevelChunk chunk, BlockPos p) {
        return (p.getX()>>4)==chunk.getPos().x && (p.getZ()>>4)==chunk.getPos().z
            && p.getY() > w.getMinBuildHeight() && p.getY()+2 < w.getMaxBuildHeight()
            && w.getWorldBorder().isWithinBounds(p) && w.getWorldBorder().isWithinBounds(p.above())
            && chunk.getBlockState(p).isAir() && chunk.getBlockState(p.above()).isAir()
            && chunk.getBlockState(p.below()).isFaceSturdy(w,p.below(),Direction.UP);
    }

    static Sample sample(ServerLevel w, LevelChunk chunk, Block ore) {
        int lx = chunk.getPos().getMiddleBlockX(), lz = chunk.getPos().getMiddleBlockZ();
        var start = new BlockPos(lx,chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,lx&15,lz&15)+1,lz);
        if(!room(w,chunk,start)) return new Sample(false,0,0,-1);
        var queue = new ArrayDeque<Step>();
        var seen = new HashSet<BlockPos>();
        Set<BlockPos> oreFaces = new HashSet<>();
        queue.add(new Step(start,0));
        seen.add(start);
        int shortest=-1;
        while(!queue.isEmpty()) {
            var node=queue.remove();
            var p=node.feet;
            for(var dir:H) {
                var side=p.relative(dir);
                if ((side.getX()>>4)!=chunk.getPos().x || (side.getZ()>>4)!=chunk.getPos().z) continue;
                // Same-level open-air face visible either at feet or head height.
                for(var orePos:List.of(side,side.above())) {
                    if(chunk.getBlockState(orePos).is(ore) && oreFaces.add(orePos) && shortest<0) shortest=node.steps;
                }
                if (node.steps>=MAX_STEPS) continue;
                for(int dy=0;dy>=-1;dy--) {
                    var target=side.above(dy);
                    // A step down needs passage into the next column at current head height.
                    if (dy<0 && !chunk.getBlockState(side.above()).isAir()) continue;
                    if(room(w,chunk,target)&&seen.add(target)) queue.add(new Step(target,node.steps+1));
                }
                var up=side.above();
                if(chunk.getBlockState(p.above(2)).isAir()&&room(w,chunk,up)&&seen.add(up))
                    queue.add(new Step(up,node.steps+1));
            }
        }
        return new Sample(true,seen.size(),oreFaces.size(),shortest);
    }

    static void verify(ServerLevel moon, Block ore, int[][] footprint, long seed) {
        int safeStarts=0,exposedChunks=0,reachable=0,seen=0;
        var summary=new StringBuilder();
        for (int[] coords : footprint) {
            var s=sample(moon,moon.getChunk(coords[0],coords[1]),ore);
            if (s.start) safeStarts++;
            if (s.exposed>0) exposedChunks++;
            reachable+=s.exposed;
            seen+=s.walkable;
            if (!summary.isEmpty()) summary.append('|');
            summary.append(coords[0]).append(',').append(coords[1]).append(':')
                .append(s.start?s.shortest:"blocked").append('/').append(s.exposed);
        }
        System.out.println("AUDIT_MOON_WALK_SAMPLE seed="+seed+" center-footing="+safeStarts+"/"+footprint.length
            +" chunks-with-visible-ore="+exposedChunks+"/"+footprint.length+" distinct-ore="+reachable
            +" walkable-positions="+seen+" shortest-steps/ores="+summary);
    }
}
