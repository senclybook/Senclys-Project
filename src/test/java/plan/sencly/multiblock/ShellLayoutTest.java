package plan.sencly.multiblock;

import java.util.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;

/** Exercise the shipped geometry against the actual designs, including retained roofs and bays. */
public final class ShellLayoutTest {
    private static void check(boolean ok, Object message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void geometry(ShellCatalog data) {
        for (var face : data.faces()) {
            check(face.direction() < 6 && face.sprite() < data.sprites().size(), face);
            check(face.a() < face.c() && face.b() < face.d() && face.light() <= 15, face);
        }
        for (var refs : data.meshes()) {
            check(refs.length != 0, "empty mesh");
            for (int ref : refs) check(ref < data.faces().length, ref);
        }
        for (var entry : data.layouts().entrySet()) {
            var seen = new HashSet<Pos>();
            for (var panel : entry.getValue()) {
                check(seen.add(panel.local()) && panel.normal() <= 4, panel);
                for (int i = 0; i < 4; i++)
                    check(panel.mesh((i & 1) != 0, (i & 2) != 0) < data.meshes().length, panel);
            }
        }
    }

    private static void installation(ShellCatalog data, List<ShellLayout> plans, ShellLayout layout,
                                     int fitting, Set<ShellLayout.Key> verified) {
        var bp = layout.design;
        var blocks = new HashMap<Pos, String>();
        var slots = new HashMap<Pos, Slot>();
        for (var slot : bp.slotsForTiers(layout.tier)) {
            var name = slot.preferredBlockId();
            if (slot.role() == Role.POWER_PORT && slot.lx() == 0 && fitting == 4) name = POWER.getLast();
            if (slot.role() == Role.HEAT_COIL && fitting == 2) name = "sencly:phase_coil";
            blocks.put(slot.local(), name);
            slots.put(slot.local(), slot);
        }
        BlockProbe probe = p -> blocks.getOrDefault(p, "minecraft:air");
        var key = new ShellLayout.Key(bp.path(), layout.tier, bp.anchor(), fitting);
        var match = ShellLayout.select(plans, p -> true, probe, null);
        check(match != null && match.key().equals(key), "expected " + key + ", got " + match);
        check(ShellLayout.select(plans, p -> true, probe, match) == match, "unstable " + key);
        check(ShellLayout.select(plans, p -> false, probe, match) == null, "unloaded " + key);
        var skin = data.layouts().get(key);
        check(skin != null && !skin.isEmpty(), key);
        for (var piece : skin) {
            var slot = slots.get(piece.local());
            check(slot != null && slot.material() && !slot.role().port()
                && piece.block().equals(blocks.get(piece.local())), key + " at " + piece.local() + " " + slot);
        }
        verified.add(key);
        var missing = skin.getFirst().local();
        var original = blocks.remove(missing);
        var broken = ShellLayout.select(plans, p -> true, probe, null);
        check(broken == null || broken.key().tier() < layout.tier, "incomplete " + key);
        blocks.put(missing, original);
        if (layout.tier > bp.anchor()) {
            var before = Set.copyOf(bp.slotsForTiers(layout.tier - 1));
            var added = bp.slotsForTiers(layout.tier).stream().filter(s -> s.material() && !before.contains(s))
                .findFirst().orElseThrow();
            blocks.remove(added.local());
            var lower = ShellLayout.select(plans, p -> true, probe, match);
            check(lower == null || lower.key().tier() < layout.tier, "retained broken extension " + key);
            // Some research stacks relocate their cap. Only a structurally
            // complete lower tier is entitled to a shorter finish.
            if (bp.slotsForTiers(layout.tier).containsAll(before))
                check(lower != null && lower.key().tier() == layout.tier - 1, "downgrade " + key);
        }
    }

    public static void main(String[] args) {
        var data = ShellCatalog.read();
        geometry(data);
        var verified = new HashSet<ShellLayout.Key>();
        for (var bp : ALL) {
            if (data.layouts().keySet().stream().noneMatch(k -> k.site().equals(bp.path()))) continue;
            var plans = ShellLayout.plans(bp);
            for (var plan : plans) {
                if (bp == INDUCTION_FURNACE || bp == BLAST_STACK) {
                    for (int i : List.of(1, 2)) installation(data, plans, plan, i, verified);
                } else if (bp == INTERSTELLAR_TOWER || bp == PLANETARY_TOWER) {
                    for (int i : List.of(3, 4)) installation(data, plans, plan, i, verified);
                } else installation(data, plans, plan, 0, verified);
            }
        }
        check(verified.stream().map(ShellLayout.Key::site).distinct().count() == 19, "original sites");
        check(verified.equals(data.layouts().keySet()), "unused variants");
        System.out.println(verified.size() + " installed finishes, " + data.meshes().length + " meshes");
    }
}
