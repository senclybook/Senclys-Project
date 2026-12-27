package plan.sencly.arrival;

import static plan.sencly.Words.tr;

import plan.sencly.Route;
import plan.sencly.Sencly;
import plan.sencly.Warehouse;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

/** One shared landmark, one kit per survivor. No explosion, fire, flight or chunk tickets on the server. */
public final class Wreck {
    private final ServerLevel world;
    private final BlockPos base;
    private static final Block HULL=Blocks.LIGHT_GRAY_CONCRETE, EDGE=Blocks.GRAY_CONCRETE,
        STRIPE=Blocks.ORANGE_CONCRETE, DECK=Blocks.POLISHED_DEEPSLATE, LAMP=Blocks.SHROOMLIGHT;
    static Block create(String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("create",id)).orElse(EDGE);
    }
    private Wreck(ServerLevel world,BlockPos base) {this.world=world;this.base=base;}

    private static boolean open(BlockState state) {
        return state.isAir() || state.is(Blocks.SNOW) || state.is(Blocks.SHORT_GRASS)
            || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN);
    }
    private static boolean ground(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD)
            || state.is(Blocks.GRAVEL) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.ICE)
            || state.is(Blocks.TERRACOTTA) || state.is(Blocks.WATER);
    }
    static BlockPos locate(ServerLevel l,BlockPos origin) {
        BlockPos best=null;
        int low=Integer.MAX_VALUE;
        // Prefer clear, level ground near spawn. Never dig out a slope or remove existing blocks.
        for(int r=32;r<=56;r+=8) for(int i=0;i<32;i++) {
            double a=i*Math.PI/16;
            var p=origin.offset((int)Math.round(Math.sin(a)*r),0,(int)Math.round(Math.cos(a)*r));
            if(!l.hasChunkAt(p) || !l.getWorldBorder().isWithinBounds(p)) continue;
            p=l.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,p);
            if(l.getBlockState(p.below()).is(Blocks.SNOW)) p=p.below();
            if(!open(l.getBlockState(p.above(2)))) continue;
            if(!ground(l.getBlockState(p.below())) || !open(l.getBlockState(p)) ||
                !open(l.getBlockState(p.above())) || p.getY()+10>=l.getMaxBuildHeight()) continue;
            int score=(int)Math.abs(p.getY()-origin.getY())*3+r/4;
            for(int x=-9;x<=9;x+=3) for(int z=-3;z<=9;z+=3) {
                var at=p.offset(x,0,z);
                if(!l.hasChunkAt(at)) { score+=400;continue; }
                int diff=l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,at.getX(),at.getZ())-p.getY();
                score+=Math.abs(diff)*3+Math.max(0,diff)*3;
                if(!open(l.getBlockState(at.above(3)))) score+=15;
                if(l.getBlockState(at.below()).is(Blocks.WATER)) score+=5;
            }
            // Keep the walk-up to the hatch clear, even in a snowy forest.
            for(int f=1;f<=5;f++) for(int x=-2;x<=2;x++) {
                var at=p.offset(x,1,-f);
                if(!l.hasChunkAt(at) || !open(l.getBlockState(at))) score+=14;
            }
            if(score<low) {low=score;best=p;}
        }
        // Exceptional void/custom terrain: recover at a signal only. No terrain is overwritten.
        return best;
    }

    static Component arrivalNotice(ServerLevel level,Route route) {
        boolean missing=route.signalOnly || level.hasChunkAt(route.wreck) && !Sencly.isWreckContainer(level,route);
        return tr(missing?"wreck.signal":"wreck.start",route.wreck.toShortString());
    }

    static void land(ServerLevel level,Route route) {
        if(!route.deferred || route.wreck==null) return;
        boolean present=false;
        for(var player:level.players()) {
            var id=player.getUUID();
            if(!route.awaiting.contains(id)) continue;
            present=true;
            // Wait for all current viewers. A broken connection must not lock salvage forever.
            if(route.pendingArrival.contains(id)) {
                Long end=route.watching.get(id);
                if(end==null ? player.tickCount<1200 : level.getGameTime()<end) return;
            }
        }
        if(!present || !level.hasChunkAt(route.wreck)) return;
        if(!route.signalOnly) {
            var wreck=new Wreck(level,route.wreck);
            if(wreck.place(0,0,0,Warehouse.CRATE.get()) && level.getBlockEntity(route.wreck) instanceof Warehouse.Stock stock) {
                stock.getPersistentData().putBoolean(Sencly.WRECK_SALVAGE,true);
                stock.setChanged();
                wreck.hull();
            } else route.signalOnly=true;
        }
        route.pendingArrival.clear();
        route.watching.clear();
        route.deferred=false;
        route.setDirty();
        for(var player:level.players()) {
            if(!route.awaiting.contains(player.getUUID()) || player.isSpectator() || player.isCreative()) continue;
            Sencly.tell(player,arrivalNotice(level,route));
        }
    }

    private boolean place(int x,int y,int z,Block block) {
        var p=base.offset(x,y,z);
        if(!world.hasChunkAt(p) || !world.getWorldBorder().isWithinBounds(p) ||
            !open(world.getBlockState(p)) || world.getBlockEntity(p)!=null) return false;
        var state=block.defaultBlockState();
        if(state.hasProperty(BlockStateProperties.FACING))
            state=state.setValue(BlockStateProperties.FACING,Direction.NORTH);
        if(state.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
            state=state.setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH);
        return world.setBlock(p,state,Block.UPDATE_CLIENTS);
    }
    private void brace(int x,int z,int top) {
        for(int y=top;y>=-4;y--) {
            var p=base.offset(x,y,z);
            if(!world.hasChunkAt(p) || !open(world.getBlockState(p))) break;
            place(x,y,z,DECK);
        }
    }

    private void hull() {
        var steel=create("industrial_iron_block");
        var machine=create("andesite_casing");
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
        place(0,2,0,Blocks.SEA_LANTERN);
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
            if(route.deferred) return;
        }
        boolean loaded=level.hasChunkAt(target);
        if(loaded) {
            level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,target.getX()+.5,target.getY()+3.3,
                target.getZ()+.5,6,.18,.5,.18,.035);
            level.sendParticles(ParticleTypes.END_ROD,target.getX()+.5,target.getY()+1.3,
                target.getZ()+.5,5,.22,.12,.22,.015);
        }
        for(var player:level.players()) {
            if(!route.awaiting.contains(player.getUUID()) || player.isSpectator()) continue;
            double d=player.position().distanceTo(target.getCenter());
            if(loaded && d<=4 && !Sencly.isWreckContainer(level,route)) {
                Sencly.recover(player,route);
                continue;
            }
            double dx=target.getX()+.5-player.getX(),dz=target.getZ()+.5-player.getZ();
            int angle=Math.floorMod((int)Math.round(Math.atan2(dx,-dz)*4/Math.PI),8);
            var dir=tr("bearing."+angle);
            var msg=d<5 && loaded && Sencly.isWreckContainer(level,route)
                ? tr("wreck.near") : tr("wreck.track",dir,(int)Math.ceil(d),target.toShortString());
            player.displayClientMessage(msg,true);
        }
    }
}
