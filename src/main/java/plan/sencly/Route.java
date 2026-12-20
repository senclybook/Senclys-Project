package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Persistent overworld state ("sencly_route"). Keeps all legacy NBT keys so
 * existing saves remain 100% compatible across modular splits.
 */
public final class Route extends SavedData {
    static final Factory<Route> FACTORY = new Factory<>(Route::new, Route::load);
    public final Set<UUID> enrolled = new HashSet<>();
    // Old saves already list every player who received the original starter kit.
    public final Set<UUID> awaiting = new HashSet<>();
    public final Set<UUID> pendingArrival = new HashSet<>();
    // Persist the reservation, never in-flight network state. A disconnect can replay the scene.
    public boolean deferred, signalOnly;
    public final Map<UUID, Long> watching = new HashMap<>();
    public BlockPos home, front, wreck;
    public int wins;
    public Production production = Production.STANDARD;
    // Opaque runtime raid instance owned by sencly-outpost; never serialized.
    public Object activeRaid;

    public static Route get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, "sencly_route");
    }

    public static Route load(CompoundTag tag, HolderLookup.Provider registry) {
        Route r = new Route();
        r.production = Production.load(tag);
        r.deferred = tag.getBoolean("deferred");
        r.signalOnly = tag.getBoolean("signalOnly");
        if (tag.contains("home")) r.home = BlockPos.of(tag.getLong("home"));
        if (tag.contains("front")) r.front = BlockPos.of(tag.getLong("front"));
        r.wins = tag.getInt("wins");
        if (tag.contains("wreck")) r.wreck = BlockPos.of(tag.getLong("wreck"));
        for (String id : tag.getCompound("arrivals").getAllKeys()) r.pendingArrival.add(UUID.fromString(id));
        for (String id : tag.getCompound("awaiting").getAllKeys()) r.awaiting.add(UUID.fromString(id));
        for (String id : tag.getCompound("players").getAllKeys()) r.enrolled.add(UUID.fromString(id));
        return r;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registry) {
        production.save(tag);
        tag.putBoolean("deferred", deferred);
        tag.putBoolean("signalOnly", signalOnly);
        if (home != null) tag.putLong("home", home.asLong());
        if (front != null) tag.putLong("front", front.asLong());
        tag.putInt("wins", wins);
        CompoundTag players = new CompoundTag();
        for (UUID id : enrolled) players.putBoolean(id.toString(), true);
        tag.put("players", players);
        if (wreck != null) tag.putLong("wreck", wreck.asLong());
        CompoundTag waiting = new CompoundTag();
        for (UUID id : awaiting) waiting.putBoolean(id.toString(), true);
        tag.put("awaiting", waiting);
        CompoundTag arrivals = new CompoundTag();
        for (UUID id : pendingArrival) arrivals.putBoolean(id.toString(), true);
        tag.put("arrivals", arrivals);
        return tag;
    }

    public net.minecraft.network.chat.Component status() {
        var hook = SenclyHooks.outpost;
        if (hook != null) return hook.status(this);
        return tr("route.help");
    }
}
