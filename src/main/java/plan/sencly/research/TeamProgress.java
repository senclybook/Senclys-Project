package plan.sencly.research;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.saveddata.SavedData;
import plan.sencly.personal.PersonalTech;

/** One file keeps both tabs and one-shot migration markers atomic across saves. */
final class TeamProgress extends SavedData {
    static final int SCHEMA = 5;
    final Map<UUID, Entry> teams = new HashMap<>();
    final Map<UUID, UUID> migrated = new HashMap<>();
    UUID legacyOwner;
    boolean valid = true;

    record LabPulse(long tick, int step, int activeColorMask, int storedMask, boolean powered) {
        boolean active() { return activeColorMask != 0; }
    }

    static final class Entry {
        final Set<String> known = new TreeSet<>();
        final Set<String> facts = new TreeSet<>();
        final Map<String, Integer> work = new LinkedHashMap<>();
        final Map<String, Long> advanced = new HashMap<>();
        final Map<String, Integer> infinite = new LinkedHashMap<>();
        final List<String> queue = new ArrayList<>();
        final Map<String, int[]> invested = new LinkedHashMap<>();
        final Map<String, int[]> colorWork = new LinkedHashMap<>();
        final Map<Long, LabPulse> labPulses = new HashMap<>();
        CompoundTag personal = new CompoundTag();
        boolean treeUnlocked;

        // An import can grant queued research directly or via a prerequisite.
        // Keep every other paid job in its current lane order, with its remaining time.
        boolean retireImportedJobs() {
            advanced.keySet().removeIf(known::contains);
            boolean removed = work.keySet().removeIf(known::contains);
            removed |= queue.removeIf(known::contains);
            removed |= invested.keySet().removeIf(known::contains);
            removed |= colorWork.keySet().removeIf(known::contains);
            return removed;
        }
    }
    Entry entry(UUID key) { return teams.computeIfAbsent(key, ignored -> new Entry()); }

    static boolean hasPersonal(CompoundTag personal) {
        for (var track : PersonalTech.Track.values()) {
            if (PersonalTech.rank(personal, track) > 0) return true;
        }
        return false;
    }

    boolean adopt(UUID key, Set<String> old) {
        if (!valid || key == null || old.isEmpty() || legacyOwner != null) return false;
        var e = entry(key);
        e.known.addAll(old);
        ResearchTree.importPrerequisites(e.known);
        e.retireImportedJobs();
        e.treeUnlocked = true;
        legacyOwner = key;
        setDirty();
        return true;
    }

    boolean migrate(UUID player, UUID key, CompoundTag old) {
        if (!valid || key == null || player == null) return false;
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
        tag.putInt("Version", SCHEMA);
        var records = new CompoundTag();
        teams.forEach((id, entry) -> {
            var record = new CompoundTag();
            var ids = new ListTag();
            for (String node : entry.known) ids.add(StringTag.valueOf(node));
            record.put("Known", ids);
            var facts = new ListTag();
            entry.facts.forEach(k -> facts.add(StringTag.valueOf(k)));
            record.put("FactoryEvents", facts);
            var jobs = new ListTag();
            entry.work.forEach((name,time) -> {
                var job = new CompoundTag();
                job.putString("Key",name);
                job.putInt("Ticks",time);
                jobs.add(job);
            });
            record.put("ResearchJobs",jobs);
            var inf = new CompoundTag();
            entry.infinite.forEach((track, lvl) -> { if (lvl > 0) inf.putInt(track, lvl); });
            record.put("Infinite", inf);
            var queueTag = new ListTag();
            for (String target : entry.queue) queueTag.add(StringTag.valueOf(target));
            record.put("ResearchQueue", queueTag);
            var invTag = new CompoundTag();
            entry.invested.forEach((target, arr) -> {
                if (arr != null && arr.length == 6) {
                    boolean any = false;
                    for (int v : arr) if (v > 0) { any = true; break; }
                    if (any) invTag.putIntArray(target, arr.clone());
                }
            });
            record.put("Invested", invTag);
            var unitTag = new CompoundTag();
            entry.colorWork.forEach((target, arr) -> {
                if (arr != null && arr.length == 6) {
                    boolean any = false;
                    for (int v : arr) if (v > 0) { any = true; break; }
                    if (any) unitTag.putIntArray(target, arr.clone());
                }
            });
            record.put("ColorWork", unitTag);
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
            int schema=tag.getInt("Version");
            if (schema<1 || schema>SCHEMA || !tag.contains("Teams",Tag.TAG_COMPOUND)
                    || !tag.contains("Imported",Tag.TAG_COMPOUND)) return result;
            if (tag.contains("LegacyOwner")) {
                if (!tag.hasUUID("LegacyOwner")) return result;
                result.legacyOwner = tag.getUUID("LegacyOwner");
            }
            boolean repaired = false;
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
                if (schema>=2) {
                    if(!(record.get("FactoryEvents") instanceof ListTag facts)
                            ||!(record.get("ResearchJobs") instanceof ListTag jobs))return result;
                    for(var fact:facts){
                        if(!(fact instanceof StringTag))return result;
                        entry.facts.add(fact.getAsString());
                    }
                    for(var tagJob:jobs) {
                        if(!(tagJob instanceof CompoundTag job))return result;
                        String name = job.getString("Key");
                        int ticks = job.getInt("Ticks");
                        if (name.isBlank() || ticks < 1 || ticks > 72000 || entry.work.putIfAbsent(name,ticks)!=null)
                            return result;
                        // Only the recorded importer could have acquired a paid node outside the lab.
                        if (entry.known.contains(name) && !key.equals(result.legacyOwner)) return result;
                    }
                }
                if (schema>=4 && record.contains("Infinite", Tag.TAG_COMPOUND)) {
                    var inf = record.getCompound("Infinite");
                    for (String track : inf.getAllKeys()) {
                        if (!inf.contains(track, Tag.TAG_INT)) return result;
                        int lvl = inf.getInt(track);
                        if (lvl < 0 || lvl > InfiniteTech.MAX_LEVEL) return result;
                        if (lvl > 0 && InfiniteTech.byId(track) != null) entry.infinite.put(track, lvl);
                    }
                }
                if (schema>=5) {
                    if (record.contains("ResearchQueue")) {
                        if (!(record.get("ResearchQueue") instanceof ListTag qList)) return result;
                        Set<String> seen = new HashSet<>();
                        for (Tag item : qList) {
                            if (!(item instanceof StringTag)) return result;
                            String target = item.getAsString();
                            if (target.isBlank() || !seen.add(target) || entry.queue.size() >= 8) return result;
                            entry.queue.add(target);
                        }
                    }
                    if (record.contains("Invested")) {
                        if (!record.contains("Invested", Tag.TAG_COMPOUND)) return result;
                        var inv = record.getCompound("Invested");
                        for (String target : inv.getAllKeys()) {
                            if (!inv.contains(target, Tag.TAG_INT_ARRAY)) return result;
                            int[] arr = inv.getIntArray(target);
                            if (arr.length != 6) return result;
                            for (int v : arr) if (v < 0) return result;
                            entry.invested.put(target, arr.clone());
                        }
                    }
                    if (record.contains("ColorWork")) {
                        if (!record.contains("ColorWork", Tag.TAG_COMPOUND)) return result;
                        var cw = record.getCompound("ColorWork");
                        for (String target : cw.getAllKeys()) {
                            if (!cw.contains(target, Tag.TAG_INT_ARRAY)) return result;
                            int[] arr = cw.getIntArray(target);
                            if (arr.length != 6) return result;
                            for (int v : arr) if (v < 0 || v > 1_000_000) return result;
                            entry.colorWork.put(target, arr.clone());
                        }
                    }
                }
                if (schema<3) ResearchTree.importPrerequisites(entry.known);
                if (schema<3 || key.equals(result.legacyOwner))
                    repaired |= entry.retireImportedJobs();
                for (var node : ResearchTree.NODES.values())
                    if (entry.known.contains(node.id()) && !entry.known.containsAll(node.parents())) return result;
                if(entry.known.contains("parallel_fabrication")&&!entry.known.contains("throughput")
                        &&!entry.known.contains("recovery"))return result;
                entry.personal = record.getCompound("Personal").copy();
                for (var track : PersonalTech.Track.values()) if (PersonalTech.rank(entry.personal, track) < 0) return result;
                entry.treeUnlocked = record.getBoolean("TreeUnlocked") || !entry.known.isEmpty() || hasPersonal(entry.personal);
            }
            var imports = tag.getCompound("Imported");
            for (String id : imports.getAllKeys()) {
                if(!imports.hasUUID(id))return result;
                UUID owner = imports.getUUID(id);
                if (!result.teams.containsKey(owner)) return result;
                result.migrated.put(UUID.fromString(id),owner);
            }
            if (result.legacyOwner != null && !result.teams.containsKey(result.legacyOwner)) return result;
            result.valid = true;
            if(schema<SCHEMA || repaired)result.setDirty();
        } catch (IllegalArgumentException invalid) { result.valid = false; }
        return result;
    }
}
