package plan.sencly.research;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import plan.sencly.personal.PersonalTech;

/** Exercises the actual team ledger on two consecutive dedicated-server boots. */
public final class MatrixFlowProbe {
    private static final UUID TEAM = UUID.fromString("e861286a-1c98-482e-8d02-678ffbca1273");
    private final NonNullList<ItemStack> inputs = NonNullList.withSize(8, ItemStack.EMPTY);
    private final ServerLevel world;
    private int ticks, commits;

    private MatrixFlowProbe(ServerLevel world) { this.world = world; }

    private boolean tick(boolean tower, boolean powered) {
        return Research.researchLabTick(world, TEAM, BlockPos.ZERO, tower, 1, powered, inputs, inputs.size(),
            () -> ticks++, () -> commits++);
    }

    private boolean fourLayers() {
        return Research.researchLabTick(world, TEAM, BlockPos.ZERO, true, 4, true, inputs, inputs.size(),
            () -> ticks++, () -> commits++);
    }

    private void lateResearch(TeamProgress.Entry entry) {
        check(Research.queueCapacity(entry.known) == 3, "early capacity");
        entry.known.addAll(ResearchTree.NODES.keySet());
        entry.known.remove("artificial_star");
        check(Research.queueCapacity(entry.known) == 8, "late capacity");
        var perk = PersonalTech.nodes().getFirst();
        entry.queue.addAll(List.of("perk:" + perk.id(), "inf:lab_overclock", "artificial_star"));
        inputs.set(0, new ItemStack(Research.matrixItem(0), 16));
        inputs.set(5, new ItemStack(Research.matrixItem(5), 64));
        for (int i = 0; i < 16 * 6; i++) check(fourLayers(), "perk throughput");
        check(PersonalTech.rank(entry.personal, perk.track()) == 1 && inputs.get(5).getCount() == 64,
            "one queued project at a time");
        for (int i = 0; i < 64 * 6; i++) check(fourLayers(), "first overclock stack");
        check(!fourLayers() && entry.infinite.isEmpty(), "no power drain with a missing delivery");
        inputs.set(5, new ItemStack(Research.matrixItem(5), 16));
        for (int i = 0; i < 16 * 6; i++) check(fourLayers(), "second overclock delivery");
        check(entry.infinite.get("lab_overclock") == 1 && entry.facts.contains("infinite_research"),
            "80 cosmic matrices at rank one");

        int[] due = ResearchTree.NODES.get("artificial_star").cost().quantities();
        int[] paid = due.clone();
        for (int c = 0; c < 6; c++) {
            paid[c]--;
            if (c != 5) inputs.set(c, new ItemStack(Research.matrixItem(c)));
        }
        entry.invested.put("artificial_star", paid);
        for (int i = 0; i < 5; i++) check(fourLayers(), "overclocked color channel");
        check(Arrays.equals(paid, new int[]{1600,960,600,392,248,143}) && !fourLayers()
            && !entry.known.contains("artificial_star"), "five channels progress without the sixth");
        inputs.set(5, new ItemStack(Research.matrixItem(5)));
        for (int i = 0; i < 5; i++) check(fourLayers(), "last cosmic matrix");
        check(entry.known.contains("artificial_star") && inputs.stream().allMatch(ItemStack::isEmpty)
            && entry.queue.isEmpty() && entry.colorWork.isEmpty() && entry.invested.isEmpty(), "late settlement");
    }

    private static void check(boolean ok, String text) {
        if (!ok) throw new IllegalStateException("Research economics: " + text);
    }

    public static void check(ServerLevel world, boolean resume) {
        var db = world.getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(TeamProgress::new, TeamProgress::read), "sencly_team_tech");
        check(db.valid, "team data");
        var entry = db.entry(TEAM);
        var run = new MatrixFlowProbe(world);
        var slots = run.inputs;
        if (!resume) {
            check(entry.known.isEmpty() && entry.queue.isEmpty(), "fresh test team");
            entry.facts.add("power_data");
            entry.queue.add("energy");
            check(!run.tick(false, true), "no work without matrices");
            slots.set(0, new ItemStack(Research.matrixItem(0), 16));
            check(!run.tick(false, false) && run.ticks == 0 && slots.get(0).getCount() == 16, "idle debit");
            for (int i = 0; i < 479; i++) check(run.tick(false, true), "bench tick");
            check(!entry.known.contains("energy") && entry.invested.get("energy")[0] == 15
                && entry.colorWork.get("energy")[0] == 2900 && slots.get(0).getCount() == 1, "last partial tick");
            check(run.tick(false, true) && entry.known.contains("energy") && entry.facts.contains("lab_run")
                && run.ticks == 480 && run.commits == 16 && slots.get(0).isEmpty()
                && entry.queue.isEmpty() && entry.invested.isEmpty() && entry.colorWork.isEmpty(), "bench total");

            entry.facts.add("servo_motor");
            entry.queue.add("mechanization");
            slots.set(0, new ItemStack(Research.matrixItem(0), 32));
            slots.set(1, new ItemStack(Research.matrixItem(1), 16));
            for (int i = 0; i < 16; i++) check(run.tick(true, true), "two-color run");
            check(run.ticks == 496 && slots.get(0).getCount() == 31 && slots.get(1).getCount() == 15, "two-color debit");
            entry.queue.clear();
            check(!run.tick(true, true) && run.ticks == 496, "paused");
            entry.queue.add("mechanization");
            db.setDirty();
        }
        check(entry.queue.equals(List.of("mechanization")) && entry.known.contains("energy")
            && Arrays.equals(entry.invested.get("mechanization"), new int[]{1,1,0,0,0,0})
            && Arrays.equals(entry.colorWork.get("mechanization"), new int[]{200,200,0,0,0,0}), "two-color checkpoint");
        if (resume) {
            slots.set(0, new ItemStack(Research.matrixItem(0), 31));
            slots.set(1, new ItemStack(Research.matrixItem(1), 15));
            for (int i = 16; i < 480; i++) check(run.tick(true, true), "resume tick");
            check(entry.known.contains("mechanization") && run.ticks == 464 && entry.queue.isEmpty()
                && slots.stream().allMatch(ItemStack::isEmpty) && !run.tick(true, true), "resume debit");
            entry.queue.add("metallurgy");
            entry.invested.put("metallurgy", new int[]{60,60,0,0,0,0});
            check(!run.tick(true, true) && run.ticks == 464 && entry.known.contains("metallurgy")
                && entry.invested.isEmpty() && entry.colorWork.isEmpty(), "preview overpayment");
            run.lateResearch(entry);
        }
        System.out.println("Research ledger OK: " + (resume ? "resume, preview credit, perk, overclock and six colors" : "bench and two-color checkpoint"));
    }
}
