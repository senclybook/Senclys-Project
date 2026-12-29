package plan.sencly.multiblock;

import java.util.*;
import java.util.function.Predicate;
import plan.sencly.multiblock.MultiblockBlueprint.*;

/** A read-only paint plan. Only the server decides whether the controller is formed. */
final class ShellLayout {
    record Key(String site, int tier, int anchor, int fitting) {}
    record Match(ShellLayout plan, Key key) {}

    final MultiblockBlueprint design;
    final int tier;
    final Pos min, max;
    final List<Slot> ports;
    private final List<Slot> additions;
    private final Slot coil;
    private final List<Slot> sockets;

    private ShellLayout(MultiblockBlueprint design, int tier, Set<Slot> base) {
        this.design = design;
        this.tier = tier;
        var slots = design.slotsForTiers(tier);
        var x = slots.stream().mapToInt(Slot::lx).summaryStatistics();
        var y = slots.stream().mapToInt(Slot::ly).summaryStatistics();
        var z = slots.stream().mapToInt(Slot::lz).summaryStatistics();
        min = new Pos(x.getMin(), y.getMin(), z.getMin());
        max = new Pos(x.getMax(), y.getMax(), z.getMax());
        // The base may contain thousands of cells. A working tower can gain
        // or lose wings without changing its formed flag. Inspect just the delta.
        ports = slots.stream().filter(s -> s.role().port()).toList();
        additions = slots.reversed().stream().filter(s -> !base.contains(s)).toList();
        coil = slots.stream().filter(s -> s.role() == Role.HEAT_COIL).findFirst().orElse(null);
        sockets = design == MultiblockBlueprint.PLANETARY_TOWER || design == MultiblockBlueprint.INTERSTELLAR_TOWER
            ? slots.stream().filter(s -> s.role() == Role.POWER_PORT && s.lx() == 0).toList() : List.of();
    }

    static List<ShellLayout> plans(MultiblockBlueprint bp) {
        var plans = new ArrayList<ShellLayout>();
        var base = Set.copyOf(bp.slotsForTiers(1));
        for (int tier = bp.maxTiers(); tier > 0; tier--) {
            for (int anchor = 1; anchor <= tier; anchor++) {
                var design = bp.anchored(anchor);
                if (design.anchor() == anchor) plans.add(new ShellLayout(design, tier, base));
            }
        }
        return List.copyOf(plans);
    }

    private int fitting(BlockProbe blocks) {
        if (coil != null) return blocks.blockAt(coil.local()).equals("sencly:phase_coil") ? 2 : 1;
        if (sockets.isEmpty()) return 0;
        for (Slot socket : sockets) {
            if (!blocks.blockAt(socket.local()).equals("sencly:transit_power_inlet")) return 3;
        }
        return 4;
    }

    /** Positions sent to blocks are relative to the controller, before rotation. */
    static Match select(List<ShellLayout> plans, Predicate<ShellLayout> loaded,
                        BlockProbe blocks, Match current) {
        outer: for (var candidate : plans) {
            if (!loaded.test(candidate)) continue;
            var bp = candidate.design;
            for (Slot s : candidate.additions) {
                if (!bp.accepts(s, blocks.blockAt(s.local()))) continue outer;
            }
            int fitting = candidate.fitting(blocks);
            if (current != null && current.plan == candidate && current.key.fitting == fitting) return current;
            // A fresh binding must match the entire footprint. In particular, a
            // compact first-generation structure must never borrow a larger skin.
            if (!bp.possible(new Pos(0, 0, 0), Facing.NORTH, candidate.tier, blocks)) continue;
            return new Match(candidate, new Key(bp.path(), candidate.tier, bp.anchor(), fitting));
        }
        return null;
    }
}
