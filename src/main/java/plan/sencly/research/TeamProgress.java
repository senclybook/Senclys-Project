package plan.sencly.research;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.saveddata.SavedData;
import plan.sencly.personal.PersonalTech;

/** One file keeps both tabs and one-shot migration markers atomic across saves. */
final class TeamProgress extends SavedData {
    final Map<UUID, Entry> teams = new HashMap<>();
    final Map<UUID, UUID> migrated = new HashMap<>();
    UUID legacyOwner;
    boolean valid = true;
    static final class Entry {
        final Set<String> known = new TreeSet<>();
        CompoundTag personal = new CompoundTag();
        boolean treeUnlocked;
    }
    Entry entry(UUID key) { return teams.computeIfAbsent(key, ignored -> new Entry()); }

    static boolean hasPersonal(CompoundTag personal) {
        for (var track : PersonalTech.Track.values()) {
            if (PersonalTech.rank(personal, track) > 0) return true;
        }
        return false;
    }

    boolean adopt(UUID key, Set<String> old) {
        if (old.isEmpty() || legacyOwner != null) return false;
        var e = entry(key);
        e.known.addAll(old);
        e.treeUnlocked = true;
        legacyOwner = key;
        setDirty();
        return true;
    }

    boolean migrate(UUID player, UUID key, CompoundTag old) {
        if (migrated.containsKey(player)) return true;
        boolean changed = false;
        for (var track : PersonalTech.Track.values()) if (PersonalTech.rank(old, track) < 0) return false;
        for (var track : PersonalTech.Track.values()) {
            int rank = PersonalTech.rank(old, track);
            if (rank == 0) continue;
            var dst = entry(key).personal;
            if (PersonalTech.rank(dst, track) < rank) PersonalTech.save(dst, new PersonalTech.Node(track, rank));
            changed = true;
        }
        if (changed) {
            // Restored ranks already unlock the tree on reload; keep the first session identical.
            entry(key).treeUnlocked = true;
            migrated.put(player, key);
            setDirty();
        }
        return true;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        if (!valid) throw new IllegalStateException("Invalid team research file");
        tag.putInt("Version", 1);
        var records = new CompoundTag();
        teams.forEach((id, entry) -> {
            var record = new CompoundTag();
            var ids = new ListTag();
            for (String node : entry.known) ids.add(StringTag.valueOf(node));
            record.put("Known", ids);
            record.put("Personal", entry.personal.copy());
            record.putBoolean("TreeUnlocked", entry.treeUnlocked);
            records.put(id.toString(), record);
        });
        tag.put("Teams", records);
        var imports = new CompoundTag();
        migrated.forEach((id, key) -> imports.putUUID(id.toString(), key));
        tag.put("Imported", imports);
        if (legacyOwner != null) tag.putUUID("LegacyOwner", legacyOwner);
        return tag;
    }

    static TeamProgress read(CompoundTag tag, HolderLookup.Provider lookup) {
        var result = new TeamProgress();
        result.valid = false;
        try {
            if (tag.getInt("Version") != 1 || !tag.contains("Teams",Tag.TAG_COMPOUND)
                    || !tag.contains("Imported",Tag.TAG_COMPOUND)) return result;
            var records = tag.getCompound("Teams");
            for (String id : records.getAllKeys()) {
                UUID key = UUID.fromString(id);
                if (result.teams.containsKey(key)) return result;
                var entry = result.entry(key);
                var record = records.getCompound(id);
                if (!(record.get("Known") instanceof ListTag ids) || !record.contains("Personal",Tag.TAG_COMPOUND)) return result;
                for (Tag node : ids) {
                    if (!(node instanceof StringTag)) return result;
                    entry.known.add(node.getAsString());
                }
                for (var node : ResearchTree.NODES.values())
                    if (entry.known.contains(node.id()) && !entry.known.containsAll(node.parents())) return result;
                entry.personal = record.getCompound("Personal").copy();
                for (var track : PersonalTech.Track.values()) if (PersonalTech.rank(entry.personal, track) < 0) return result;
                entry.treeUnlocked = record.getBoolean("TreeUnlocked") || !entry.known.isEmpty() || hasPersonal(entry.personal);
            }
            var imports = tag.getCompound("Imported");
            for (String id : imports.getAllKeys()) {
                UUID owner = imports.getUUID(id);
                if (!result.teams.containsKey(owner)) return result;
                result.migrated.put(UUID.fromString(id),owner);
            }
            if (tag.contains("LegacyOwner")) {
                result.legacyOwner = tag.getUUID("LegacyOwner");
                if (!result.teams.containsKey(result.legacyOwner)) return result;
            }
            result.valid = true;
        } catch (IllegalArgumentException invalid) { result.valid = false; }
        return result;
    }
}
