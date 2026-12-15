package plan.sencly.stellaris;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Test-only. Reads already-loaded terrain; supplementation is exercised in disposable worlds only. */
final class MoonReserveTerrain {
    private static final int R=7, MAX_PATH=24, FLOOR=4;
    private static final List<Direction> H=List.of(Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST);
    private record Site(List<BlockPos> natural, List<BlockPos> supplemental, int visited, int low, int high) {}
    private record Walk(BlockPos p,int steps) {}

    private static boolean usable(ServerLevel w,BlockPos anchor,BlockPos p) {
        return Math.abs(p.getX()-anchor.getX())<=R && Math.abs(p.getZ()-anchor.getZ())<=R
            && Math.abs(p.getY()-anchor.getY())<=R && p.getY()>w.getMinBuildHeight()
            && p.getY()+2<w.getMaxBuildHeight() && w.hasChunkAt(p)
            && w.getWorldBorder().isWithinBounds(p);
    }
    private static boolean safeSupport(ServerLevel w,BlockPos p) {
        var s=w.getBlockState(p);
        return s.getFluidState().isEmpty() && !s.is(Blocks.MAGMA_BLOCK) && !s.is(Blocks.CAMPFIRE)
            && !s.is(Blocks.SOUL_CAMPFIRE) && !s.is(Blocks.POWDER_SNOW)
            && s.isFaceSturdy(w,p,Direction.UP);
    }
    private static boolean stand(ServerLevel w,BlockPos a,BlockPos p,Set<BlockPos> added) {
        return usable(w,a,p) && !added.contains(p) && !added.contains(p.above())
            && w.isEmptyBlock(p) && w.isEmptyBlock(p.above()) && safeSupport(w,p.below());
    }
    private static Map<BlockPos,Integer> reach(ServerLevel w,BlockPos a,Set<BlockPos> added) {
        Map<BlockPos,Integer> reached=new LinkedHashMap<>();
        if(!stand(w,a,a,added)) return reached;
        var q=new ArrayDeque<Walk>();
        q.add(new Walk(a,0));
        reached.put(a,0);
        while(!q.isEmpty()) {
            var next=q.remove();
            if(next.steps>=MAX_PATH) continue;
            var p=next.p;
            for(var d:H) {
                var side=p.relative(d);
                if(!usable(w,a,side)) continue;
                for(int dy=0;dy>=-1;dy--) {
                    if(dy<0 && (added.contains(side.above()) || !w.isEmptyBlock(side.above()))) continue;
                    visit(w,a,side.above(dy),next.steps+1,added,q,reached);
                }
                if(w.isEmptyBlock(p.above(2))&&!added.contains(p.above(2)))
                    visit(w,a,side.above(),next.steps+1,added,q,reached);
            }
        }
        return reached;
    }
    private static void visit(ServerLevel w,BlockPos a,BlockPos p,int steps,Set<BlockPos> added,
                              ArrayDeque<Walk> q,Map<BlockPos,Integer> found) {
        if(!found.containsKey(p) && stand(w,a,p,added)) {
            found.put(p,steps);
            q.add(new Walk(p,steps));
        }
    }
    private static Set<BlockPos> exposed(ServerLevel w,BlockPos a,Set<BlockPos> feet,Block ore,Set<BlockPos> added) {
        var out=new LinkedHashSet<BlockPos>();
        for(var p:feet) {
            // The floor is not credited if the only standing point is on top of the ore.
            for(var d:H) for(var at:List.of(p.relative(d),p.relative(d).above(),p.relative(d).below())) {
                if(!usable(w,a,at) || (!added.contains(at)&&!w.getBlockState(at).is(ore))) continue;
                if(at.getY()==p.getY()-1) {
                    var opening=at.above();
                    if(added.contains(opening)||!w.isEmptyBlock(opening)) continue;
                }
                out.add(at);
            }
        }
        return out;
    }
    private static Site plan(ServerLevel w,BlockPos a,Block ore) {
        var base=reach(w,a,Set.of());
        if(base.isEmpty()) return null;
        var natural=exposed(w,a,base.keySet(),ore,Set.of());
        var accepted=new LinkedHashSet<BlockPos>();
        if(natural.size()<FLOOR) {
            var tried=new LinkedHashSet<BlockPos>();
            outer: for(var p:base.keySet()) for(var d:H) {
                var at=p.relative(d);
                if(!tried.add(at)||tried.size()>64) { if(tried.size()>64) break outer; else continue; }
                if(!stand(w,a,at,accepted)||at.equals(a)) continue;
                accepted.add(at);
                var reach=reach(w,a,accepted);
                var exposed=exposed(w,a,reach.keySet(),ore,accepted);
                if(!exposed.containsAll(natural)||!exposed.containsAll(accepted)) accepted.remove(at);
                if(natural.size()+accepted.size()>=FLOOR) break outer;
            }
            if(natural.size()+accepted.size()<FLOOR) return null;
        }
        var ys=base.keySet().stream().mapToInt(BlockPos::getY).summaryStatistics();
        return new Site(List.copyOf(natural),List.copyOf(accepted),base.size(),ys.getMin(),ys.getMax());
    }
    private static void require(boolean c,String message) { if(!c) throw new AssertionError(message); }

    static void verify(ServerLevel moon,BlockPos touchdown,long seed) {
        require(moon.dimension().location().equals(ResourceLocation.parse("stellaris:moon")),"reserve QA only on Moon");
        var ore=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("stellaris:moon_desh_ore"));
        require(ore!=Blocks.AIR,"locked Moon Desh is unavailable");
        var site=plan(moon,touchdown,ore);
        if(site==null) {
            System.out.println("AUDIT_MOON_TERRAIN_SAMPLE seed="+seed+" rejected touchdown="+touchdown);
            return;
        }
        require(site.equals(plan(moon,touchdown,ore)),"same terrain generated unstable plan");
        var original=new LinkedHashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
        try {
            for(var p:site.supplemental) {
                require(moon.isEmptyBlock(p)&&safeSupport(moon,p.below()),"reserve would overwrite terrain");
                original.put(p,moon.getBlockState(p));
                require(moon.setBlock(p,ore.defaultBlockState(),Block.UPDATE_CLIENTS),"failed disposable ore placement");
            }
            var confirmed=plan(moon,touchdown,ore);
            require(confirmed!=null && confirmed.natural.size()>=FLOOR && confirmed.supplemental.isEmpty(),
                "placed reserve was not reachable from touchdown");
            System.out.println("AUDIT_MOON_TERRAIN_PASS seed="+seed+" at="+touchdown+" native="+site.natural.size()
                +" supplemental="+site.supplemental.size()+" visited="+site.visited+" relief="+(site.high-site.low));
        } finally {
            for(var e:original.entrySet()) moon.setBlock(e.getKey(),e.getValue(),Block.UPDATE_CLIENTS);
        }
    }
    /** The center of a supported hull can still hang over a drop. Try a bounded player-sized footing outside it. */
    static void verifyLandingNeighbor(ServerLevel moon,StarshipEntity ship,BlockPos touchdown,long seed) {
        var id=ResourceLocation.parse("stellaris:moon_desh_ore");
        var ore=BuiltInRegistries.BLOCK.get(id);
        require(ore!=Blocks.AIR,"locked Moon Desh is unavailable");
        final int radius=6, maxPlans=8;
        int planned=0;
        outer: for(int ring=1;ring<=radius;ring++) {
            for(int dx=-ring;dx<=ring;dx++) for(int dz=-ring;dz<=ring;dz++) {
                if(Math.max(Math.abs(dx),Math.abs(dz))!=ring) continue;
                for(int dy:new int[]{0,-1,1,-2,2,-3,3}) {
                    var at=touchdown.offset(dx,dy,dz);
                    var body=new AABB(at.getX()+.20,at.getY(),at.getZ()+.20,at.getX()+.80,at.getY()+1.80,at.getZ()+.80);
                    if(body.intersects(ship.getBoundingBox().inflate(.10)) || !stand(moon,touchdown,at,Set.of())) continue;
                    if(++planned>maxPlans) break outer;
                    var site=plan(moon,at,ore);
                    if(site==null) continue;
                    verify(moon,at,seed);
                    System.out.println("AUDIT_MOON_LANDING_NEAR_PASS seed="+seed+" offset="+dx+","+dy+","+dz
                        +" supplemental="+site.supplemental.size()+" plans="+planned);
                    return;
                }
            }
        }
        System.out.println("AUDIT_MOON_LANDING_NEAR_SAMPLE seed="+seed+" rejected after plans="+Math.min(planned,maxPlans));
    }
    static void verifyNearDescent(ServerLevel moon,int x,int z,long seed) {
        var chunk=moon.getChunk(x>>4,z>>4); // Fixture loads one native chunk; the planner never does.
        int y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
        verify(moon,new BlockPos(x,y,z),seed);
    }
}
