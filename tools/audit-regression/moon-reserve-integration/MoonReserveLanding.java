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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.AABB;

/** Test-only. Reads already-loaded terrain; supplementation is exercised in disposable worlds only. */
final class MoonReserveLanding {
    private static final int R=7, MAX_PATH=24, FLOOR=4;
    private static final List<Direction> H=List.of(Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST);
    record Plan(BlockPos anchor,List<BlockPos> oreCells,BlockPos marker,int nativeCount) {
        Plan {
            anchor=anchor.immutable();
            oreCells=oreCells.stream().map(BlockPos::immutable).toList();
            marker=marker.immutable();
        }
    }
    private record Walk(BlockPos p,int steps) {}

    private static boolean usable(ServerLevel w,BlockPos anchor,BlockPos p) {
        return (p.getX()>>4)==0 && (p.getZ()>>4)==0 && Math.abs(p.getX()-anchor.getX())<=R && Math.abs(p.getZ()-anchor.getZ())<=R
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
    private static boolean intersectsHull(AABB hull,BlockPos p) {
        return hull!=null && hull.intersects(new AABB(p));
    }
    private static Set<BlockPos> hullCells(BlockPos a,AABB hull) {
        var out=new LinkedHashSet<BlockPos>();
        if(hull==null) return out;
        for(int x=-R;x<=R;x++) for(int y=-R;y<=R+2;y++) for(int z=-R;z<=R;z++) {
            var p=a.offset(x,y,z);
            if(intersectsHull(hull,p)) out.add(p);
        }
        return out;
    }
    private static boolean visibleSide(Set<BlockPos> standable,BlockPos marker) {
        for(var d:H) if(standable.contains(marker.relative(d))) return true;
        return false;
    }

    private static Plan at(ServerLevel w,BlockPos a,Block ore,AABB hull) {
        var reserved=hullCells(a,hull);
        var base=reach(w,a,reserved);
        if(base.isEmpty()) return null;
        var natural=exposed(w,a,base.keySet(),ore,Set.of());
        natural.removeIf(p->intersectsHull(hull,p));
        var accepted=new LinkedHashSet<BlockPos>();
        var tried=new LinkedHashSet<BlockPos>();
        outer: for(var p:base.keySet()) for(var d:H) {
            if(natural.size()+accepted.size()>=FLOOR) break outer;
            var at=p.relative(d);
            if(!tried.add(at)) continue;
            if(tried.size()>48) break outer;
            if(!stand(w,a,at,reserved)||at.equals(a)) continue;
            reserved.add(at);
            accepted.add(at);
            var reachable=exposed(w,a,reach(w,a,reserved).keySet(),ore,accepted);
            if(!reachable.containsAll(natural)||!reachable.containsAll(accepted)) {
                accepted.remove(at);
                reserved.remove(at);
            }
        }
        if(natural.size()+accepted.size()<FLOOR) return null;
        tried.clear();
        for(var p:reach(w,a,reserved).keySet()) for(var d:H) {
            var marker=p.relative(d);
            if(!tried.add(marker)) continue;
            if(tried.size()>32) return null;
            if(marker.equals(a)||!stand(w,a,marker,reserved)||intersectsHull(hull,marker)) continue;
            reserved.add(marker);
            var walk=reach(w,a,reserved).keySet();
            var visible=exposed(w,a,walk,ore,accepted);
            if(visible.containsAll(natural)&&visible.containsAll(accepted)&&visibleSide(walk,marker))
                return new Plan(a,List.copyOf(accepted),marker,natural.size());
            reserved.remove(marker);
        }
        return null;
    }

    static Plan plan(ServerLevel moon,BlockPos touchdown,AABB hull) {
        if(!moon.dimension().location().equals(ResourceLocation.parse("stellaris:moon"))
            || !moon.hasChunkAt(BlockPos.ZERO)) return null;
        var ore=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("stellaris:moon_desh_ore"));
        if(ore==Blocks.AIR) return null;
        // Stable offsets, bounded trial work; use only natural surface in the canonical chunk.
        var chunk=moon.getChunkSource().getChunkNow(0,0);
        if(chunk==null) return null;
        int tests=0;
        for(int r=0;r<=10;r++) for(int x=-r;x<=r;x++) for(int z=-r;z<=r;z++) {
            if(Math.abs(x)+Math.abs(z)!=r) continue;
            int wx=touchdown.getX()+x,wz=touchdown.getZ()+z;
            if((wx>>4)!=0||(wz>>4)!=0) continue;
            int wy=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,wx,wz)+1;
            if(Math.abs(wy-touchdown.getY())>6) continue;
            var a=new BlockPos(wx,wy,wz);
            if(intersectsHull(hull,a)||intersectsHull(hull,a.above())) continue;
            if(++tests>24) return null;
            var candidate=at(moon,a,ore,hull);
            if(candidate!=null) return candidate;
        }
        return null;
    }

    static boolean reachableAfterPlacement(ServerLevel moon,Plan plan,AABB hull) {
        if(plan==null) return false;
        var ore=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("stellaris:moon_desh_ore"));
        if(ore==Blocks.AIR || !usable(moon,plan.anchor,plan.marker) || !moon.getBlockState(plan.marker).is(Blocks.SOUL_LANTERN)
            || !plan.oreCells.stream().allMatch(p->usable(moon,plan.anchor,p)&&moon.getBlockState(p).is(ore))) return false;
        var reached=reach(moon,plan.anchor,hullCells(plan.anchor,hull)).keySet();
        var visible=exposed(moon,plan.anchor,reached,ore,Set.of());
        visible.removeIf(p->intersectsHull(hull,p));
        return visible.size()>=FLOOR && visible.containsAll(plan.oreCells) && visibleSide(reached,plan.marker);
    }
}
