package plan.sencly.stellaris;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

/** Test-only collision replay. No packet traffic, block edits, or position setters. */
final class MoonWalkProbe {
    private static final double EPS = 1e-6;

    static void roundTrip(ServerPlayer player, List<BlockPos> route) {
        if (!(player.level() instanceof ServerLevel moon) || !moon.dimension().location().toString().equals("stellaris:moon")
                || player.isPassenger() || route.isEmpty() || route.size() > 25)
            throw new AssertionError("invalid Moon walking fixture");
        var origin=player.position();
        checkHere(player,moon,Vec3.atBottomCenterOf(route.getFirst()));
        for (int i=1;i<route.size();i++) step(player,moon,route.get(i-1),route.get(i));
        for (int i=route.size()-1;i>0;i--) step(player,moon,route.get(i),route.get(i-1));
        if (origin.distanceToSqr(player.position()) > EPS*EPS)
            throw new AssertionError("return walk did not reach exact R18 exit");
        System.out.println("AUDIT_R19_REAL_WALK_PASS seed="+moon.getSeed()+" from="+route.getFirst()
            +" to="+route.getLast()+" edges="+(route.size()-1)+" round trip; server collision");
    }

    private static void step(ServerPlayer p, ServerLevel w, BlockPos from, BlockPos to) {
        int dx=to.getX()-from.getX(), dy=to.getY()-from.getY(), dz=to.getZ()-from.getZ();
        if (Math.abs(dx)+Math.abs(dz)!=1 || Math.abs(dy)>1 || !w.hasChunkAt(from) || !w.hasChunkAt(to))
            throw new AssertionError("nonlocal or unloaded route edge "+from+" -> "+to);
        if (dy > 0) jump(p,w,dx,dz,to);
        else {
            for (int i=0;i<8;i++) {
                double descent=Math.min(.20,Math.max(0,p.getY()-to.getY()));
                move(p,w,new Vec3(dx/8.0,-descent,dz/8.0));
            }
            for (int i=0;i<6 && p.getY()>to.getY()+EPS;i++) move(p,w,new Vec3(0,-.20,0));
        }
        try { checkHere(p,w,Vec3.atBottomCenterOf(to)); }
        catch (AssertionError e) { throw new AssertionError("unwalkable route edge "+from+" -> "+to+": "+p.position(),e); }
    }

    private static void jump(ServerPlayer p,ServerLevel w,int dx,int dz,BlockPos to) {
        // Normal unapplied Minecraft jump envelope: .42 start, .08 gravity, .98 drag.
        double vy=.42, forward=0;
        for (int i=0;i<14;i++) {
            double advance=p.getY()+Math.max(0,vy)>=to.getY()-EPS ? Math.min(.20,1-forward) : 0;
            move(p,w,new Vec3(dx*advance,vy,dz*advance));
            forward+=advance;
            if (forward>=1-EPS && Math.abs(p.getY()-to.getY())<EPS) return;
            vy=(vy-.08)*.98;
        }
    }

    private static void move(ServerPlayer p,ServerLevel w,Vec3 input) {
        var proposed=p.getBoundingBox().expandTowards(input);
        if (!w.hasChunksAt(BlockPos.containing(proposed.minX,proposed.minY,proposed.minZ),
                BlockPos.containing(proposed.maxX,proposed.maxY,proposed.maxZ)) || !w.getWorldBorder().isWithinBounds(proposed))
            throw new AssertionError("movement would touch unloaded terrain or cross the border");
        var before=p.position();
        p.move(MoverType.PLAYER,input);
        var actual=p.position().subtract(before);
        if (Math.abs(actual.x-input.x)>EPS || Math.abs(actual.z-input.z)>EPS)
            throw new AssertionError("player movement clipped: "+before+" requested "+input+" got "+actual);
    }

    private static void checkHere(ServerPlayer p,ServerLevel w,Vec3 point) {
        var hull=p.getBoundingBox();
        if (p.position().distanceToSqr(point)>EPS*EPS || !w.noCollision(p,hull)
                || !w.getBlockCollisions(p,hull.move(0,-.0625,0)).iterator().hasNext())
            throw new AssertionError("player did not reach clear supported feet "+point+" (actual "+p.position()+")");
    }
}
