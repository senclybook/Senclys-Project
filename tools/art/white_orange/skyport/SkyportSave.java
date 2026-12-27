import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/** Prepare the exported skyport's metadata while leaving the generated save untouched. */
public final class SkyportSave {
    private static final String TITLE = "天书工程 · 云港（创造参观）";

    private static CompoundTag read(Path file) throws IOException {
        return NbtIo.readCompressed(file, NbtAccounter.create(16L * 1024 * 1024));
    }

    private static void checkPaths(Path input, Path output) throws IOException {
        var trial = output.getParent();
        if (trial == null || trial.getParent() == null || !trial.getParent().endsWith(".build")
                || !trial.getFileName().toString().matches("qa-skyport-[A-Za-z0-9_-]{8}")
                || !output.getFileName().toString().equals("level.dat")
                || !input.equals(trial.resolve("expansion/saves/SkyportForge/level.dat"))
                || !trial.toRealPath().equals(trial) || !input.toRealPath().equals(input)
                || !Files.isRegularFile(input, LinkOption.NOFOLLOW_LINKS)
                || !Files.notExists(output, LinkOption.NOFOLLOW_LINKS))
            throw new IllegalArgumentException("Expected SkyportForge and a fresh level.dat in the same skyport trial");
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("Expected input and output level.dat paths");
        var input = Path.of(args[0]).toAbsolutePath().normalize();
        var output = Path.of(args[1]).toAbsolutePath().normalize();
        checkPaths(input, output);
        var root = read(input);
        var data = root.getCompound("Data");
        var generation = data.getCompound("WorldGenSettings");
        // Changing a seed after generation would leave seams at the edges of the visited area.
        if (!data.getString("LevelName").equals("SkyportForge")
                || !data.getCompound("Version").getString("Name").equals("1.21.1")
                || !generation.contains("seed", Tag.TAG_LONG) || generation.getLong("seed") != 832881L
                || !data.contains("GameRules", Tag.TAG_COMPOUND))
            throw new IllegalArgumentException("Unexpected skyport world, version, seed or game rules");

        data.remove("Player");
        data.putString("LevelName", TITLE);
        data.putInt("GameType", 1);
        data.putBoolean("hardcore", false);
        data.putBoolean("allowCommands", true);
        data.putByte("Difficulty", (byte) 2);
        data.putBoolean("DifficultyLocked", false);
        data.putInt("SpawnX", -2);
        data.putInt("SpawnY", 169);
        data.putInt("SpawnZ", -26);
        data.putFloat("SpawnAngle", 0F);
        data.putLong("DayTime", 3450L);
        data.putBoolean("raining", false);
        data.putBoolean("thundering", false);
        var rules = data.getCompound("GameRules");
        rules.putString("spawnRadius", "0");
        rules.putString("doMobSpawning", "false");
        rules.putString("doDaylightCycle", "false");
        rules.putString("doWeatherCycle", "false");

        try (var stream = Files.newOutputStream(output, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            NbtIo.writeCompressed(root, stream);
        }
        var saved = read(output);
        if (!root.equals(saved) || saved.getCompound("Data").contains("Player"))
            throw new IllegalStateException("Skyport level.dat did not round-trip");
        System.out.println("Prepared " + TITLE + " at (-2, 169, -26) facing south");
    }
}
