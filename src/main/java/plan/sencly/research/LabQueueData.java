package plan.sencly.research;

import java.util.*;
import net.minecraft.nbt.*;

/**
 * V4 copies each team's Personal compound on both read and write, while rebuilding
 * the rest of the record. Store a single namespaced extension inside that copy.
 * The live personal ranks never see this tag, and there is no second file to tear.
 */
final class LabQueueData {
    static final String KEY = "sencly:lab_queue";
    private static final int FORMAT = 1;
    private LabQueueData() {}

    static CompoundTag withQueue(TeamProgress.Entry entry) {
        CompoundTag personal = entry.personal.copy();
        var data = new CompoundTag();
        if (!entry.queue.isEmpty()) {
            var list = new ListTag();
            for (var id : entry.queue) list.add(StringTag.valueOf(id));
            data.put("ResearchQueue", list);
        }
        writeVectors(data, "Invested", entry.invested);
        writeVectors(data, "ColorWork", entry.colorWork);
        if (!data.isEmpty()) {
            data.putInt("Format", FORMAT);
            personal.put(KEY, data);
        }
        return personal;
    }

    static boolean read(TeamProgress.Entry entry, CompoundTag record, boolean previewV5) {
        entry.personal = record.getCompound("Personal").copy();
        CompoundTag data;
        if (entry.personal.contains(KEY)) {
            if (previewV5 || !(entry.personal.get(KEY) instanceof CompoundTag extension)
                    || !extension.contains("Format", Tag.TAG_INT) || extension.getInt("Format") != FORMAT) return false;
            data = extension;
            entry.personal.remove(KEY);
        } else if (previewV5) {
            data = record;
        } else {
            return true;
        }
        if (data.contains("ResearchQueue")) {
            if (!(data.get("ResearchQueue") instanceof ListTag queue) || queue.size() > 8) return false;
            for (Tag item : queue) {
                if (!(item instanceof StringTag)) return false;
                String id = item.getAsString();
                if (id.isBlank() || entry.queue.contains(id)) return false;
                entry.queue.add(id);
            }
        }
        return readVectors(data, "Invested", entry.invested, Integer.MAX_VALUE)
            && readVectors(data, "ColorWork", entry.colorWork, Research.WORK_UNIT - 1);
    }

    private static void writeVectors(CompoundTag data, String name, Map<String, int[]> vectors) {
        var tag = new CompoundTag();
        vectors.forEach((id, values) -> {
            if (values.length != 6 || id.isBlank()) throw new IllegalStateException("Invalid lab entry: " + id);
            if (Arrays.stream(values).anyMatch(value -> value != 0)) tag.putIntArray(id, values.clone());
        });
        if (!tag.isEmpty()) data.put(name, tag);
    }

    private static boolean readVectors(CompoundTag data, String name, Map<String, int[]> output, int max) {
        if (!data.contains(name)) return true;
        if (!(data.get(name) instanceof CompoundTag table)) return false;
        for (String id : table.getAllKeys()) {
            if (id.isBlank() || !table.contains(id, Tag.TAG_INT_ARRAY)) return false;
            int[] values = table.getIntArray(id);
            if (values.length != 6) return false;
            for (int value : values) if (value < 0 || value > max) return false;
            output.put(id, values.clone());
        }
        return true;
    }
}
