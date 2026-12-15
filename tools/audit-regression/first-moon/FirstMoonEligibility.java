package plan.sencly.stellaris;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/** Fail-closed lifecycle state for a one-time Moon starter claim. */
final class FirstMoonEligibility {
    private static final String RECORD = "sencly-first-moon-v1";
    private static final byte[] ARMED = {'S','M','O','O','N',1,1};
    private static final byte[] SPENT = {'S','M','O','O','N',1,2};

    private FirstMoonEligibility() {}

    /**
     * Call only from vanilla's initial Overworld spawn event, on the server thread.
     * An existing primary/backup level file or marker never qualifies for re-arming.
     */
    static boolean armNewWorld(Path root) {
        try {
            if (!missing(root.resolve("level.dat")) || !missing(root.resolve("level.dat_old"))) return false;
            try (var file = FileChannel.open(root.resolve(RECORD), StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                writeExact(file, ARMED);
                return true;
            }
        } catch (IOException | SecurityException | UnsupportedOperationException unavailable) {
            return false;
        }
    }

    static boolean isArmed(Path root) {
        try (var file = FileChannel.open(root.resolve(RECORD), StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            return readArmed(file);
        } catch (IOException | SecurityException | UnsupportedOperationException unavailable) {
            return false;
        }
    }

    /** Call on the server thread AFTER validation, BEFORE any placed ore. No retries after a persisted claim. */
    static boolean consume(Path root) {
        try (var file = FileChannel.open(root.resolve(RECORD), StandardOpenOption.READ,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
            if (!readArmed(file)) return false;
            file.position(SPENT.length - 1);
            writeExact(file, new byte[]{SPENT[SPENT.length - 1]});
            return true;
        } catch (IOException | SecurityException | UnsupportedOperationException unavailable) {
            return false;
        }
    }

    private static boolean missing(Path file) {
        return Files.notExists(file, LinkOption.NOFOLLOW_LINKS);
    }

    private static boolean readArmed(FileChannel file) throws IOException {
        if (file.size() != ARMED.length) return false;
        ByteBuffer bytes = ByteBuffer.allocate(ARMED.length);
        while (bytes.hasRemaining()) if (file.read(bytes) < 0) return false;
        return Arrays.equals(bytes.array(), ARMED);
    }

    private static void writeExact(FileChannel file, byte[] bytes) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        while (buf.hasRemaining()) file.write(buf);
        file.force(true);
    }
}
