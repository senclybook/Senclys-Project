package plan.sencly;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import static plan.sencly.Sencly.tell;

/** One shared route per overworld. No chunk tickets or background raids. */
final class Route extends SavedData {
    static final Factory<Route> FACTORY = new Factory<>(Route::new,Route::load);
    final Set<UUID> enrolled = new HashSet<>();
    // Old saves already list every player who received the original starter kit.
    final Set<UUID> awaiting = new HashSet<>();
    final Set<UUID> pendingArrival = new HashSet<>();
    // Persist the reservation, never in-flight network state. A disconnect can replay the scene.
    boolean deferred, signalOnly;
    final java.util.Map<UUID,Long> watching = new java.util.HashMap<>();
    BlockPos home, front, wreck;
    int wins;
    Production production=Production.STANDARD;
    Raid active;

    static Route get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY,"sencly_route");
    }
    static Route load(CompoundTag tag, HolderLookup.Provider registry) {
        Route r = new Route();
        r.production=Production.load(tag);
        r.deferred=tag.getBoolean("deferred");
        r.signalOnly=tag.getBoolean("signalOnly");
        if(tag.contains("home")) r.home=BlockPos.of(tag.getLong("home"));
        if(tag.contains("front")) r.front=BlockPos.of(tag.getLong("front"));
        r.wins=tag.getInt("wins");
        if(tag.contains("wreck")) r.wreck=BlockPos.of(tag.getLong("wreck"));
        for(String id:tag.getCompound("arrivals").getAllKeys()) r.pendingArrival.add(UUID.fromString(id));
        for(String id:tag.getCompound("awaiting").getAllKeys()) r.awaiting.add(UUID.fromString(id));
        for(String id:tag.getCompound("players").getAllKeys()) r.enrolled.add(UUID.fromString(id));
        return r;
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registry) {
        production.save(tag);
        tag.putBoolean("deferred",deferred);
        tag.putBoolean("signalOnly",signalOnly);
        if(home!=null) tag.putLong("home",home.asLong());
        if(front!=null) tag.putLong("front",front.asLong());
        tag.putInt("wins",wins);
        CompoundTag players = new CompoundTag();
        for(UUID id:enrolled) players.putBoolean(id.toString(),true);
        tag.put("players",players);
        if(wreck!=null) tag.putLong("wreck",wreck.asLong());
        CompoundTag waiting=new CompoundTag();
        for(UUID id:awaiting) waiting.putBoolean(id.toString(),true);
        tag.put("awaiting",waiting);
        CompoundTag arrivals=new CompoundTag();
        for(UUID id:pendingArrival) arrivals.putBoolean(id.toString(),true);
        tag.put("arrivals",arrivals);
        return tag;
    }

    String status() {
        String a = home==null ? "用调度器右键木桶设立母港" : "母港 "+home.toShortString();
        String b = front==null ? (home==null ? "" : "  /  在水平距离 48～80 格处选前哨") : "  /  前哨 "+front.toShortString();
        return a+b+"  /  胜场 "+wins+(active==null?"":"  /  防守中");
    }

    void interact(ServerPlayer p, BlockPos pos, boolean shift) {
        ServerLevel level=p.serverLevel();
        boolean atHome=pos.equals(home), atFront=pos.equals(front);
        if(active!=null) {
            if(shift && (atFront||atHome)) active.finish(level,this,"防守已中止。",false);
            else tell(p,status());
            return;
        }
        if(shift) {
            if(!atHome&&!atFront) { tell(p,"仅可解除已绑定的站点。"); return; }
            if(atHome) home=null;
            front=null;
            setDirty();
            tell(p, atHome ? "航线已解除，木桶和库存保留。" : "前哨已解除，可换址重建。");
        } else if(home==null) {
            home=pos;
            setDirty();
            tell(p,"母港上线！把铜板放进这个桶，再在 48～80 格外的平地设前哨。");
        } else if(atHome) {
            tell(p,status());
        } else if(front==null) {
            double d=Math.hypot(pos.getX()-home.getX(),pos.getZ()-home.getZ());
            if (d<48||d>80) { tell(p,"水平距离需为 48～80 格，当前约 "+Math.round(d)+" 格。"); return; }
            front=pos;
            setDirty();
            tell(p,"前哨上线！先存好铜板，再用调度器右键前哨开启三波防守。潜行点选可解绑。");
        } else if(atFront) {
            if(level.getDifficulty()==Difficulty.PEACEFUL) { tell(p,"防守需要简单或更高难度。"); return; }
            if(!Raid.canDeploy(level,front)) { tell(p,"前哨附近没有落点。请换到周围 16 格较平坦的地面。"); return; }
            if (!takePlate(level)) { tell(p,"两站均无可用铜板。请给前哨补货，或检查母港是否在加载范围内。"); return; }
            active=new Raid(front);
            tell(p,"防守启动！请留在前哨 40 格内。护盾上限 3，缺货时可直接往前哨木桶补铜板。");
        } else tell(p,status()+"。潜行右键原前哨可解绑。");
    }

    boolean takePlate(ServerLevel level) {
        for(BlockPos pos:new BlockPos[]{front,home}) {
            if(!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)) continue;
            for(int slot=0;slot<barrel.getContainerSize();slot++) {
                if(barrel.getItem(slot).is(Sencly.createItem("copper_sheet"))) {
                    barrel.removeItem(slot,1);
                    barrel.setChanged();
                    level.sendParticles(ParticleTypes.END_ROD,front.getX()+0.5,front.getY()+1.2,front.getZ()+0.5,7,0.35,0.1,0.35,0.02);
                    return true;
                }
            }
        }
        return false;
    }

    private boolean missing(ServerLevel level,BlockPos pos) {
        return pos!=null && level.hasChunkAt(pos) && !level.getBlockState(pos).is(Blocks.BARREL);
    }

    void tick(ServerLevel level) {
        if(home==null) return;
        if(missing(level,home)||missing(level,front)) {
            if(active!=null) active.finish(level,this,"站点被移除，防守中止。",false);
            if(missing(level,home)) home=null;
            front=null;
            setDirty();
            for(ServerPlayer p:level.players()) tell(p,"站点已移除。"+status());
            return;
        }
        if(level.getGameTime()%20==0) {
            for(BlockPos pos:new BlockPos[]{home,front}) {
                if(pos!=null && level.hasChunkAt(pos))
                    level.sendParticles(pos==home?ParticleTypes.WAX_OFF:ParticleTypes.WAX_ON,
                        pos.getX()+0.5,pos.getY()+1.22,pos.getZ()+0.5,4,0.23,0.1,0.23,0.12);
            }
        }
        if(active!=null) active.tick(level,this);
    }
}
