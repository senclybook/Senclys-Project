package plan.sencly.multiblock;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Only incomplete sites are indexed. Edits never scan the world's controller list. */
@EventBusSubscriber(modid="sencly")
public final class SiteChanges {
    private SiteChanges() {}
    private static final Map<ServerLevel,SiteChanges> WORLDS = new WeakHashMap<>();
    private static final Map<MultiblockBlueprint,SiteEnvelope> SHAPES = new IdentityHashMap<>();
    // The active host cache owns a watch. Neither the chunk index nor the watch retains a level or BE.
    private final Map<Long,Set<Watch>> chunks = new HashMap<>();
    private final Set<Watch> pending = new LinkedHashSet<>();

    static final class Watch {
        final SiteCadence.Retry retry = new SiteCadence.Retry();
        final BlockPos origin;
        final SiteEnvelope bounds;

        Watch(BlockPos pos, SiteEnvelope bounds) {
            origin = pos.immutable();
            this.bounds = bounds;
        }
    }

    static Watch observe(ServerLevel level, BlockPos pos, MultiblockBlueprint bp) {
        var index = WORLDS.computeIfAbsent(level, ignored -> new SiteChanges());
        var watch = new Watch(pos, SHAPES.computeIfAbsent(bp, SiteEnvelope::of));
        int r = watch.bounds.radius();
        for (int x = (pos.getX()-r)>>4; x <= (pos.getX()+r)>>4; x++)
            for (int z = (pos.getZ()-r)>>4; z <= (pos.getZ()+r)>>4; z++)
                index.chunks.computeIfAbsent(ChunkPos.asLong(x,z),
                    ignored -> Collections.newSetFromMap(new WeakHashMap<>())).add(watch);
        return watch;
    }

    private void invalidate(Watch watch) {
        watch.retry.reset();
        pending.add(watch);
    }

    private static void changed(BlockEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
        var index = WORLDS.get(level);
        if (index == null) return;
        var at = event.getPos();
        var bucket = index.chunks.get(ChunkPos.asLong(at.getX()>>4,at.getZ()>>4));
        if (bucket == null) return;
        for (var watch : bucket) {
            var p = watch.origin;
            if (watch.bounds.contains(at.getX()-p.getX(),at.getY()-p.getY(),at.getZ()-p.getZ()))
                index.invalidate(watch);
        }
    }

    @SubscribeEvent public static void placed(BlockEvent.EntityPlaceEvent e) { changed(e); }
    @SubscribeEvent public static void broken(BlockEvent.BreakEvent e) { changed(e); }
    @SubscribeEvent public static void notified(BlockEvent.NeighborNotifyEvent e) { changed(e); }

    @SubscribeEvent public static void loaded(ChunkEvent.Load e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
        var index = WORLDS.get(level);
        if (index == null) return;
        var bucket = index.chunks.get(e.getChunk().getPos().toLong());
        if (bucket != null) bucket.forEach(index::invalidate);
    }

    @SubscribeEvent public static void clicked(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
        var index = WORLDS.get(level);
        if (index == null || !level.hasChunkAt(e.getPos())) return;
        if (level.getBlockEntity(e.getPos()) instanceof MultiblockHost host) {
            var watch = MultiblockHost.watch(host);
            if (watch != null) index.invalidate(watch);
        }
    }

    // Break/place events may fire before the final block is present. Recheck once after the edit,
    // unless an intervening controller tick, player action or construction commit already did it.
    @SubscribeEvent public static void afterTick(LevelTickEvent.Post e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        var index = WORLDS.get(level);
        if (index == null) return;
        if (level.getGameTime()%1200 == 0) index.chunks.values().removeIf(Set::isEmpty);
        if (index.pending.isEmpty()) return;
        var batch = List.copyOf(index.pending);
        index.pending.clear();
        for (var watch : batch) {
            if (!watch.retry.requested() || !level.hasChunkAt(watch.origin)) continue;
            if (level.getBlockEntity(watch.origin) instanceof MultiblockHost host && MultiblockHost.watch(host)==watch)
                host.checkAndUpdate(level);
        }
    }
}
