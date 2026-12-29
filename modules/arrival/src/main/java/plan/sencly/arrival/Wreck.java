package plan.sencly.arrival;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;

import plan.sencly.Route;
import plan.sencly.Sencly;
import plan.sencly.Warehouse;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

/** One shared landmark, one kit per survivor. No explosion, fire, flight or chunk tickets on the server. */
public final class Wreck {
    private final ServerLevel world;
    private final BlockPos base;
    private final Direction front;
    private static Block senclyBlock(String id, Block fallback) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("sencly", id)).orElse(fallback);
    }
    private static Block hullBlock() { return senclyBlock("clean_casing", Blocks.WHITE_CONCRETE); }
    private static Block edgeBlock() { return senclyBlock("dyson_casing", Blocks.POLISHED_DEEPSLATE); }
    private static Block stripeBlock() { return senclyBlock("service_panel", Blocks.ORANGE_CONCRETE); }
    private static Block deckBlock() { return senclyBlock("load_beam", Blocks.POLISHED_DEEPSLATE); }
    private static Block lampBlock() { return senclyBlock("guidance_beacon", Blocks.SEA_LANTERN); }
    static Block create(String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("create",id)).orElse(edgeBlock());
    }
    private Wreck(ServerLevel world,BlockPos base,Direction front) {
        this.world=world;
        this.base=base;
        this.front=front;
    }

    private static boolean open(BlockState state) {
        return state.isAir() || state.is(Blocks.SNOW) || state.is(Blocks.SHORT_GRASS)
            || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN);
    }
    // A deposit is a safe place to stand. Keep it (and custom platforms) out of the build footprint.
    private static boolean foundation(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD)
            || state.is(BlockTags.TERRACOTTA) || state.is(Blocks.GRAVEL) || state.is(Blocks.SNOW_BLOCK)
            || state.is(Blocks.PACKED_ICE) || state.is(Blocks.CLAY) || state.is(Blocks.CALCITE);
    }

    private static boolean safeFloor(ServerLevel level,BlockPos floor) {
        var state=level.getBlockState(floor);
        return state.getFluidState().isEmpty() && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)
                && !state.is(BlockTags.CAMPFIRES) && !state.is(Blocks.MAGMA_BLOCK) && !state.is(Blocks.CACTUS)
                && !state.is(Blocks.POWDER_SNOW) && state.isFaceSturdy(level,floor,Direction.UP);
    }

    /** Feet on dry ground, with two empty blocks. Never request an unloaded column. */
    private static BlockPos surface(ServerLevel level,BlockPos column) {
        if(!level.hasChunkAt(column) || !level.getWorldBorder().isWithinBounds(column)) return null;
        var p=level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column);
        if(level.getBlockState(p.below()).is(Blocks.SNOW)) p=p.below();
        if(!safeFloor(level,p.below()) || p.getY()+2>=level.getMaxBuildHeight() || !open(level.getBlockState(p))
            || !open(level.getBlockState(p.above()))) return null;
        return p;
    }
    private static boolean walkable(BlockPos from,BlockPos to) {
        return to!=null && Math.abs(to.getY()-from.getY())<=1;
    }
    private static boolean stable(ServerLevel level,BlockPos p) {
        if(p==null) return false;
        var state=level.getBlockState(p.below());
        return foundation(state) && !state.hasBlockEntity();
    }
    private static boolean landing(ServerLevel level,BlockPos p) {
        if(p==null || level.getBlockState(p.below()).is(Blocks.ICE)) return false;
        int exits=0;
        for(var side:Direction.Plane.HORIZONTAL)
            if(walkable(p,surface(level,p.relative(side))) && ++exits>=2) return true;
        return false;
    }

    // A tall fern has no collision box. Check the actual sightline independently of foot clearance.
    private static boolean clearView(ServerLevel level,BlockPos feet,Direction facing) {
        for(int distance=0;distance<=4;distance++) {
            var eye=feet.above().relative(facing,distance);
            if(!level.hasChunkAt(eye) || !level.getBlockState(eye).isAir()) return false;
        }
        return true;
    }

    static BlockPos landingSpot(ServerPlayer player,BlockPos origin) {
        var level=player.serverLevel();
        BlockPos nearest=null;
        // Search at most four blocks beyond the first safe surface for an unobstructed view.
        int limit=24;
        for(int radius=0;radius<=limit;radius++) {
            for(int x=-radius;x<=radius;x++) for(int z=-radius;z<=radius;z++) {
                if(Math.max(Math.abs(x),Math.abs(z))!=radius) continue;
                var at=surface(level,origin.offset(x,0,z));
                if(!landing(level,at)) continue;
                var delta=at.getBottomCenter().subtract(player.position());
                if(!level.noCollision(player,player.getBoundingBox().move(delta))) continue;
                if(nearest==null) {
                    nearest=at;
                    limit=Math.min(limit,radius+4);
                }
                if(clearView(level,at,player.getDirection())) return at;
            }
        }
        return nearest;
    }

    /** Choose the initial foothold before the film. Never move returning players. */
    static void shelter(ServerPlayer player) {
        var level=player.serverLevel();
        if(level.dimension()!=Level.OVERWORLD || player.isSpectator() || player.isPassenger()
                || player.getStats().getValue(Stats.CUSTOM,Stats.PLAY_TIME)>0) return;
        var origin=player.blockPosition();
        var at=landingSpot(player,origin);
        if(at!=null) {
            if(!at.equals(origin) || !level.noCollision(player))
                player.teleportTo(at.getX()+.5,at.getY(),at.getZ()+.5);
            return;
        }
        // Ocean-only spawns keep the survivor on the surface for signal-only recovery.
        if(level.hasChunkAt(origin) && !level.getFluidState(origin).isEmpty()) {
            var top=level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,origin);
            if(level.getBlockState(top.below()).is(Blocks.WATER) && open(level.getBlockState(top))
                    && open(level.getBlockState(top.above()))) player.teleportTo(top.getX()+.5,top.getY(),top.getZ()+.5);
        }
    }

    /** Per-search cache only. Re-read every column at touchdown, before placing anything. */
    private static final class Survey {
        final ServerLevel level;
        final HashMap<Long,BlockPos> columns=new HashMap<>();
        Survey(ServerLevel level) { this.level=level; }
        BlockPos feet(BlockPos at) {
            long column=ChunkPos.asLong(at.getX(),at.getZ());
            if(!columns.containsKey(column)) columns.put(column,surface(level,at));
            return columns.get(column);
        }
    }
    private enum Shell {
        FUSELAGE(0), CABIN(12), HATCH(36);
        final int cost;
        Shell(int cost) { this.cost=cost; }
    }
    private record Step(BlockPos feet,int distance) {}
    private static final int MAX_WALK=38;

    /** Flood only walkable surface steps. A nearby cliff or the far bank of a river is not a shortcut. */
    static BlockPos locate(ServerLevel level,BlockPos origin,Direction forward) {
        var survey=new Survey(level);
        var directions=new Direction[]{forward,forward.getClockWise(),forward.getCounterClockWise(),forward.getOpposite()};
        var start=survey.feet(origin);
        if(start==null) return null;
        var queue=new ArrayDeque<Step>();
        var visited=new HashSet<BlockPos>();
        queue.add(new Step(start,0));
        visited.add(start);
        BlockPos best=null;
        int low=Integer.MAX_VALUE;
        while(!queue.isEmpty()) {
            var step=queue.removeFirst();
            var p=step.feet();
            int distance=step.distance();
            if(distance<MAX_WALK) {
                for(var side:directions) {
                    var next=survey.feet(p.relative(side));
                    if(walkable(p,next) && visited.add(next)) queue.addLast(new Step(next,distance+1));
                }
            }
            int dx=p.getX()-origin.getX(),dz=p.getZ()-origin.getZ();
            int radius=Math.abs(dx)+Math.abs(dz);
            if(radius<3 || !open(level.getBlockState(p.above(2)))) continue;
            int score=Math.abs(distance-24)+2*Math.abs(p.getY()-origin.getY())+distance-radius;
            if(radius<14) score+=(14-radius)*6;
            int ahead=dx*forward.getStepX()+dz*forward.getStepZ();
            score+=(radius-ahead)/3;
            if(score>=low) continue;
            var wreck=at(survey,p,origin);
            if(wreck==null) continue;
            score+=wreck.shell(survey).cost;
            if(score<low) {
                best=p;
                low=score;
                if(low==0) break;
            }
        }
        return best;
    }

    /** Aim the hatch at the approaching survivor, with a level walk-up on that side. */
    private static Wreck at(Survey survey,BlockPos p,BlockPos observer) {
        var level=survey.level;
        if(!p.equals(survey.feet(p)) || !stable(level,p) || !open(level.getBlockState(p.above(2)))) return null;
        var facing=Direction.getNearest(observer.getX()-p.getX(),0,observer.getZ()-p.getZ());
        if(!facing.getAxis().isHorizontal()) facing=Direction.NORTH;
        for(var side:new Direction[]{facing,facing.getClockWise(),facing.getCounterClockWise(),facing.getOpposite()}) {
            var step=survey.feet(p.relative(side));
            if(stable(level,step) && step.getY()==p.getY() && walkable(step,survey.feet(p.relative(side,2))))
                return new Wreck(level,p,side);
        }
        return null;
    }
    private BlockPos point(int x,int y,int z) {
        return base.relative(front.getClockWise(),x).relative(front,-z).above(y);
    }
    private boolean fits(Survey survey,int radius,int length,int height) {
        if(base.getY()+height>=world.getMaxBuildHeight()) return false;
        for(int z=0;z<=length;z++) for(int x=-radius;x<=radius;x++) {
            var at=point(x,0,z);
            var ground=survey.feet(at);
            if(!walkable(base,ground) || !stable(world,ground) || world.getHeight(Heightmap.Types.WORLD_SURFACE,at.getX(),at.getZ())
                    >ground.getY()+2) return false;
        }
        return true;
    }
    private Shell shell(Survey survey) {
        if(!fits(survey,2,3,4)) return Shell.HATCH;
        return fits(survey,9,10,10) ? Shell.FUSELAGE : Shell.CABIN;
    }

    static boolean claim(ServerPlayer player,Route route) {
        if(!Sencly.recover(player,route)) return false;
        PacketDistributor.sendToPlayer(player,new OpeningCue.Beacon(route.wreck,OpeningCue.Stage.RECEIVED));
        return true;
    }

    static void guide(ServerPlayer player,Route route) {
        if(player.isSpectator() || player.level().dimension()!=Level.OVERWORLD
                || !route.awaiting.contains(player.getUUID())) return;
        var level=player.serverLevel();
        boolean missing=route.signalOnly || level.hasChunkAt(route.wreck) && !Sencly.isWreckContainer(level,route);
        if(missing && route.wreck.closerToCenterThan(player.position(),4) && claim(player,route)) return;
        var stage=missing?OpeningCue.Stage.SIGNAL:OpeningCue.Stage.HATCH;
        PacketDistributor.sendToPlayer(player,new OpeningCue.Beacon(route.wreck,stage));
    }

    static void land(ServerLevel level,Route route) {
        if(!route.deferred || route.wreck==null) return;
        BlockPos observer=null;
        boolean watching=false;
        for(var player:level.players()) {
            var id=player.getUUID();
            if(!route.awaiting.contains(id)) continue;
            if(observer==null || player.blockPosition().distSqr(route.wreck)<observer.distSqr(route.wreck))
                observer=player.blockPosition();
            // Wait for all current viewers. A broken connection must not lock salvage forever.
            if(route.pendingArrival.contains(id)) {
                Long end=route.watching.get(id);
                if(end==null ? player.tickCount<1200 : level.getGameTime()<end) watching=true;
            }
        }
        if(observer==null) return;
        if(watching || !level.hasChunkAt(route.wreck)) {
            // A survivor who skipped can already navigate, but the hatch is still off camera
            // for everyone until the last viewer has finished.
            for(var player:level.players()) {
                var id=player.getUUID();
                if(!player.isSpectator() && route.awaiting.contains(id) && !route.pendingArrival.contains(id))
                    PacketDistributor.sendToPlayer(player,new OpeningCue.Beacon(route.wreck,OpeningCue.Stage.WAITING));
            }
            return;
        }
        if(!route.signalOnly) {
            // Terrain may have changed while the other survivors were watching.
            var survey=new Survey(level);
            var wreck=at(survey,route.wreck,observer);
            route.signalOnly=wreck==null || !wreck.placeHatch(wreck.shell(survey));
        }
        route.pendingArrival.clear();
        route.watching.clear();
        route.deferred=false;
        route.setDirty();
        for(var player:level.players()) guide(player,route);
    }

    private boolean placeHatch(Shell shell) {
        if(!place(0,0,0,Warehouse.CRATE.get()) || !(world.getBlockEntity(base) instanceof Warehouse.Stock stock))
            return false;
        stock.getPersistentData().putBoolean(Sencly.WRECK_SALVAGE,true);
        stock.setChanged();
        if(shell==Shell.FUSELAGE) hull();
        else if(shell==Shell.CABIN) cabin();
        else {
            place(0,1,0,stripeBlock());
            place(0,2,0,lampBlock());
        }
        return true;
    }
    private void cabin() {
        var HULL=hullBlock(); var EDGE=edgeBlock(); var STRIPE=stripeBlock(); var DECK=deckBlock(); var LAMP=lampBlock();
        // A detached rescue hatch remains readable even where a full fuselage would cut into a hill.
        place(0,2,0,LAMP);
        for(int x=-2;x<=2;x++) {
            for(int z=1;z<=3;z++) {
                place(x,0,z,DECK);
                if(z<3 || x<1) place(x,3,z,z==2?STRIPE:HULL);
                if(Math.abs(x)==2 || z==3) {
                    place(x,1,z,EDGE);
                    place(x,2,z,x==0?LAMP:Blocks.CYAN_STAINED_GLASS);
                }
            }
        }
        for(int x:new int[]{-1,1}) {
            place(x,0,0,DECK);
            place(x,1,0,STRIPE);
            place(x,2,0,EDGE);
            place(x,3,0,HULL);
        }
        place(0,3,0,EDGE);
    }

    private boolean place(int x,int y,int z,Block block) {
        var p=point(x,y,z);
        if(!world.hasChunkAt(p) || !world.getWorldBorder().isWithinBounds(p) ||
            !open(world.getBlockState(p)) || world.getBlockEntity(p)!=null) return false;
        if(world.isOutsideBuildHeight(p) || (y<=0 && world.getBlockState(p.below()).hasBlockEntity())) return false;
        var cell=new AABB(p);
        for(var player:world.players()) if(player.getBoundingBox().intersects(cell)) return false;
        var state=block.defaultBlockState();
        if(state.hasProperty(BlockStateProperties.FACING))
            state=state.setValue(BlockStateProperties.FACING,front);
        if(state.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
            state=state.setValue(BlockStateProperties.HORIZONTAL_FACING,front);
        return world.setBlock(p,state,Block.UPDATE_CLIENTS);
    }
    private void brace(int x,int z,int top) {
        var DECK=deckBlock();
        for(int y=top;y>=-4;y--) {
            var p=point(x,y,z);
            if(!world.hasChunkAt(p) || !open(world.getBlockState(p))) break;
            place(x,y,z,DECK);
        }
    }

    private void hull() {
        var HULL=hullBlock(); var EDGE=edgeBlock(); var STRIPE=stripeBlock(); var DECK=deckBlock(); var LAMP=lampBlock();
        var steel=senclyBlock("dyson_casing",create("industrial_iron_block"));
        var machine=senclyBlock("machine_casing",create("andesite_casing"));
        for(int z=1;z<=10;z++) {
            int span=z>7?3:4;
            for(int x=-span;x<=span;x++) {
                if((z>7 && x<-1) || (z==1 && x>2)) continue;
                place(x,0,z,DECK);
                if(z<8 || x>0) place(x,5-(z/7),z,Math.abs(x)==span?EDGE:(z==4||z==5)?STRIPE:HULL);
            }
            for(int s:new int[]{-1,1}) {
                if((z>6 && s<0) || (z<3 && s>0)) continue;
                int x=s*span;
                for(int y=1;y<=4;y++) {
                    Block material=y==1?EDGE:y==2?STRIPE:y==3 && z%3!=0?Blocks.CYAN_STAINED_GLASS:HULL;
                    place(x,y,z,material);
                }
                if(z%3==0) {
                    brace(x+s,z,3);
                    for(int y=1;y<=3;y++) place(x-s,y,z,EDGE);
                }
            }
        }
        // Split engine cowls. Starboard engine is torn out of alignment.
        for(int s:new int[]{-1,1}) {
            int x=s*7, ahead=s>0?2:0;
            for(int z=0;z<(s>0?5:8);z++) for(int i=-2;i<=2;i++) for(int j=-2;j<=2;j++) {
                int m=i*i+j*j;
                if(m>6) continue;
                if(m>=4) place(x+i,2+j,z+ahead,z==0?DECK:z==2?STRIPE:(j<=0?EDGE:HULL));
                else if(z==1) place(x+i,2+j,z+ahead,m==0?LAMP:steel);
            }
            brace(x,3+ahead,0);
            for(int j=0;j<5;j++) {
                place(s*(9+j),2+j/3,4+ahead+j/2,j%3==0?STRIPE:EDGE);
                place(s*(9+j),2+j/3,5+ahead+j/2,HULL);
            }
            for(int j=0;j<4;j++) place(s*3,j+1,1,j==1?STRIPE:steel);
            for(int j=0;j<3;j++) place(s*(1+j),0,1,machine);
            for(int y=1;y<=2;y++) place(s,y,0,STRIPE);
            place(s,0,0,DECK);
        }
        place(0,2,0,LAMP);
        for(int x=-2;x<=2;x++) place(x,4,1,Math.abs(x)==2?LAMP:EDGE);
        for(int x=-3;x<=3;x++) for(int y=1;y<=3;y++)
            place(x,y,6,y==2 && Math.abs(x)<3?machine:EDGE);
        for(int n=0;n<7;n++) {
            place(-2,6+n/2,3+n,EDGE);
            place(-2,6+n/2,4+n,STRIPE);
        }
        place(-2,10,9,LAMP);
        for(int i=0;i<6;i++) {
            place(-7+i,0,-3-i%2,i%3==0?STRIPE:EDGE);
            place(4+i,0,-2+i%2,i%3==0?HULL:DECK);
        }
    }

    public static void signal(ServerLevel level,Route route) {
        var target=route.wreck;
        if(target==null || route.awaiting.isEmpty()) return;
        if(route.deferred) {
            land(level,route);
            return;
        }
        boolean loaded=level.hasChunkAt(target);
        for(var player:level.players()) {
            guide(player,route);
            if(!loaded || !route.awaiting.contains(player.getUUID()) || player.isSpectator()) continue;
            level.sendParticles(player,ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,false,target.getX()+.5,target.getY()+3.3,
                target.getZ()+.5,4,.18,.5,.18,.035);
            level.sendParticles(player,ParticleTypes.END_ROD,false,target.getX()+.5,target.getY()+1.3,
                target.getZ()+.5,4,.22,.12,.22,.015);
        }
    }
}
