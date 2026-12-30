package plan.sencly.research;

import java.nio.file.Path;
import java.util.*;
import net.minecraft.nbt.*;

/** Run in three JVMs. In the middle JVM the only core on the classpath is the released v4 binary. */
public final class QueueRollback {
    private static final UUID TEAM = new UUID(456, 1), OTHER = new UUID(456, 2);

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("Lost team data on research rollback");
    }

    public static void main(String[] args) throws Exception {
        var source = Path.of(TeamProgress.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        require(source.toRealPath().equals(Path.of(args[1]).toRealPath()));
        var file = Path.of(args[2]);
        boolean middle = args[0].equals("old");
        TeamProgress ledger;
        if (args[0].equals("seed")) {
            ledger = new TeamProgress();
            var row = ledger.entry(TEAM);
            row.known.add("energy");
            row.facts.add("power_data");
            row.treeUnlocked = true;
            row.queue.addAll(List.of("mechanization", "metallurgy"));
            row.invested.put("mechanization", new int[]{6, 5, 0, 0, 0, 0});
            row.invested.put("chemistry", new int[]{4, 3, 0, 0, 0, 0});
            row.colorWork.put("mechanization", new int[]{100, 2200, 0, 0, 0, 0});
            row.infinite.put("lab_overclock", 7);
            ledger.entry(OTHER).facts.add("survey");
        } else {
            var tag = NbtIo.readCompressed(file, NbtAccounter.create(1048576));
            require(tag.getInt("Version") == 4);
            ledger = TeamProgress.read(tag, null);
            require(ledger.valid);
            var row = ledger.entry(TEAM);
            require(row.known.contains("energy") && row.facts.contains("power_data") && row.treeUnlocked);
            require(row.infinite.get("lab_overclock") == 7 && ledger.entry(OTHER).facts.equals(Set.of("survey")));
            if (middle) {
                row.facts.add("servo_motor");
                row.infinite.put("mining_yield", 2);
            } else {
                require(row.facts.contains("servo_motor") && row.infinite.get("mining_yield") == 2);
                require(row.queue.equals(List.of("mechanization", "metallurgy")));
                require(Arrays.equals(row.invested.get("mechanization"), new int[]{6, 5, 0, 0, 0, 0}));
                require(Arrays.equals(row.invested.get("chemistry"), new int[]{4, 3, 0, 0, 0, 0}));
                require(Arrays.equals(row.colorWork.get("mechanization"), new int[]{100, 2200, 0, 0, 0, 0}));
                require(ledger.entry(OTHER).queue.isEmpty() && ledger.entry(OTHER).invested.isEmpty());
                return;
            }
        }
        NbtIo.writeCompressed(ledger.save(new CompoundTag(), null), file);
    }
}
