package plan.sencly.research;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import plan.sencly.personal.PersonalTech;

/** Exercise adoption and save repair through the production NBT reader, without a server. */
public final class LegacyQueueTest {
    private static final UUID IMPORTER = new UUID(8, 1), OTHER = new UUID(8, 2), PILOT = new UUID(8, 3);
    private static final List<String> ORDER = List.of("wet_separation", "orbital_survey", "grid_engineering", "lithography");
    private static final Set<String> OLD = Set.of("orbital_survey", "precision");

    private static void expect(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private static TeamProgress beforeImport() {
        var ledger = new TeamProgress();
        for (UUID id : List.of(IMPORTER, OTHER)) {
            var row = ledger.entry(id);
            row.treeUnlocked = true;
            row.known.add("parallel_lab");
            ResearchTree.importPrerequisites(row.known);
            row.facts.add("alloy_steel");
            int ticks = 40;
            for (String job : ORDER) {
                row.work.put(job, ++ticks);
                row.advanced.put(job, 500L);
            }
        }
        var gear = new CompoundTag();
        PersonalTech.save(gear, new PersonalTech.Node(PersonalTech.Track.DIG, 2));
        expect(ledger.migrate(PILOT, IMPORTER, gear), "personal import");
        return ledger;
    }

    private static void inspect(TeamProgress state) {
        expect(state.valid && IMPORTER.equals(state.legacyOwner), "owner marker");
        var row = state.teams.get(IMPORTER);
        expect(row.treeUnlocked && row.known.containsAll(OLD) && row.known.contains("grid_engineering"), "prerequisites");
        expect(row.work.equals(Map.of("wet_separation", 41, "lithography", 44)), "remaining paid ticks");
        expect(List.copyOf(row.work.keySet()).equals(List.of("wet_separation", "lithography")), "queue order");
        expect(row.facts.equals(Set.of("alloy_steel")), "unexpected production receipt");
        expect(PersonalTech.rank(row.personal, PersonalTech.Track.DIG) == 2
            && IMPORTER.equals(state.migrated.get(PILOT)), "personal rank or marker changed");
        for (String id : List.of("orbital_survey", "grid_engineering")) {
            var status = ResearchTree.unlock(row.known, row.facts, id, ResearchTree.NODES.get(id).cost(),
                cost -> { throw new AssertionError("second debit for " + id); });
            expect(status == ResearchTree.Result.DONE, "lost unlock for " + id);
        }
        var other = state.teams.get(OTHER);
        expect(List.copyOf(other.work.keySet()).equals(ORDER) && other.work.get("orbital_survey") == 42, "team isolation");
        expect(!state.adopt(OTHER, OLD) && !other.known.contains("precision"), "second adoption");
    }

    private static void invalid(CompoundTag tag) {
        var copy = tag.copy();
        var bad = TeamProgress.read(tag, null);
        expect(!bad.valid && !bad.isDirty() && tag.equals(copy), "damaged ledger silently repaired");
        expect(!bad.adopt(OTHER, OLD), "invalid ledger adopted");
        try {
            bad.save(new CompoundTag(), null);
            throw new AssertionError("writing invalid ledger");
        } catch (IllegalStateException expected) { }
    }

    public static void main(String[] args) {
        var live = beforeImport();
        expect(live.adopt(IMPORTER, OLD), "initial adoption");
        inspect(live);
        var owner = live.teams.get(IMPORTER);
        expect(owner.advanced.equals(Map.of("wet_separation", 500L, "lithography", 500L)), "same-tick guards");
        expect(!owner.retireImportedJobs(), "second repair should do nothing");
        var clean = live.save(new CompoundTag(), null);
        inspect(TeamProgress.read(clean, null));

        // Pre-v3 saves did not record all parents, even without a legacy world owner.
        var sparse = beforeImport();
        sparse.entry(OTHER).known.add("precision");
        var v2 = sparse.save(new CompoundTag(), null);
        v2.putInt("Version", 2);
        var upgraded = TeamProgress.read(v2, null);
        expect(upgraded.valid && upgraded.legacyOwner == null && upgraded.isDirty(), "v2 prerequisite import");
        expect(upgraded.teams.get(OTHER).known.contains("grid_engineering")
            && !upgraded.teams.get(OTHER).work.containsKey("grid_engineering")
            && upgraded.teams.get(OTHER).work.get("orbital_survey") == 42, "v2 selective cleanup");
        expect(List.copyOf(upgraded.teams.get(IMPORTER).work.keySet()).equals(ORDER), "v2 queue leakage");

        var old = beforeImport();
        old.legacyOwner = IMPORTER;
        old.teams.get(IMPORTER).known.addAll(owner.known);
        var conflict = old.save(new CompoundTag(), null);
        for (int version : List.of(2, 3, 4)) {
            var disk = conflict.copy();
            disk.putInt("Version", version);
            var original = disk.copy();
            var repaired = TeamProgress.read(disk, null);
            inspect(repaired);
            expect(repaired.isDirty() && disk.equals(original), "repair must schedule a new save");
            var saved = repaired.save(new CompoundTag(), null);
            var again = TeamProgress.read(saved, null);
            inspect(again);
            expect(saved.equals(clean) && !again.isDirty(), "unstable rewrite of v" + version);
        }
        var infinite = conflict.copy();
        var record = infinite.getCompound("Teams").getCompound(IMPORTER.toString());
        record.getCompound("Infinite").putInt("lab_overclock", 7);
        expect(TeamProgress.read(infinite, null).teams.get(IMPORTER).infinite.get("lab_overclock") == 7, "lost infinite research");

        // Version 5 DSP-style remote queue & partial invested matrix preservation round-trip.
        var v5 = TeamProgress.read(clean, null);
        var imp = v5.entry(IMPORTER);
        imp.queue.add("wet_separation");
        imp.queue.add("perk:stride_1");
        imp.queue.add("inf:mining_yield");
        imp.invested.put("wet_separation", new int[]{50, 30, 0, 0, 0, 0});
        imp.invested.put("flight_gear", new int[]{20, 10, 0, 0, 0, 0}); // partial preserved even when not in queue!
        imp.colorWork.put("wet_separation", new int[]{1200, 800, 0, 0, 0, 0});
        var v5Saved = v5.save(new CompoundTag(), null);
        var v5Read = TeamProgress.read(v5Saved, null);
        expect(v5Read.valid && !v5Read.isDirty(), "v5 round-trip valid");
        var v5Row = v5Read.teams.get(IMPORTER);
        expect(v5Row.queue.equals(List.of("wet_separation", "perk:stride_1", "inf:mining_yield")), "v5 queue order");
        expect(Arrays.equals(v5Row.invested.get("wet_separation"), new int[]{50, 30, 0, 0, 0, 0}), "v5 active invested");
        expect(Arrays.equals(v5Row.invested.get("flight_gear"), new int[]{20, 10, 0, 0, 0, 0}), "v5 paused invested preserved");
        expect(Arrays.equals(v5Row.colorWork.get("wet_separation"), new int[]{1200, 800, 0, 0, 0, 0}), "v5 per-color work");
        // Corrupt v5 invested array must fail validation.
        var badInv = v5Saved.copy();
        badInv.getCompound("Teams").getCompound(IMPORTER.toString()).getCompound("Invested")
            .putIntArray("wet_separation", new int[]{-1, 0, 0, 0, 0, 0});
        invalid(badInv);

        var future = conflict.copy();
        future.putInt("Version", TeamProgress.SCHEMA + 1);
        invalid(future);
        var repeated = conflict.copy();
        var jobs = repeated.getCompound("Teams").getCompound(IMPORTER.toString()).getList("ResearchJobs", Tag.TAG_COMPOUND);
        jobs.add(jobs.getCompound(1).copy());
        invalid(repeated);
        var badTicks = conflict.copy();
        badTicks.getCompound("Teams").getCompound(IMPORTER.toString()).getList("ResearchJobs", Tag.TAG_COMPOUND)
            .getCompound(1).putInt("Ticks", 0);
        invalid(badTicks);
        conflict.putUUID("LegacyOwner", OTHER);
        invalid(conflict);
        conflict.remove("LegacyOwner");
        invalid(conflict);
        System.out.println("SENCLY_LEGACY_QUEUE_PASS");
    }
}
