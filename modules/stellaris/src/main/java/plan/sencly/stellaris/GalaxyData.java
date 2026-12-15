package plan.sencly.stellaris;

import java.io.*;
import java.nio.file.Files;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** One immutable layout identity per overworld. No implicit creation on reads. */
public final class GalaxyData extends SavedData {
    private static final String KEY = "sencly_stellaris";
    private final StarterGalaxy.Identity identity;
    private final long flightSeed;

    private GalaxyData(StarterGalaxy.Identity identity, long flightSeed) {
        this.identity = identity;
        this.flightSeed = flightSeed;
    }

    static GalaxyData decode(CompoundTag tag, long seed) {
        byte[] bytes = tag.getByteArray("Identity");
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            var id = StarterGalaxy.Identity.load(in, seed);
            if (in.available() == 0) return new GalaxyData(id, tag.contains("FlightSeed") ? tag.getLong("FlightSeed") : seed);
        } catch (IOException malformed) {
            // Keep an invalid sentinel: the storage loader can map thrown errors to null.
        }
        return new GalaxyData(null, seed);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (identity == null) throw new IllegalStateException("Invalid galaxy identity");
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            identity.write(out);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        tag.putByteArray("Identity", bytes.toByteArray());
        tag.putLong("FlightSeed", flightSeed);
        return tag;
    }

    public static Optional<StarterGalaxy.SystemPlan> preview(MinecraftServer server) {
        return lookup(server, false);
    }

    static Optional<StarterGalaxy.SystemPlan> lookup(MinecraftServer server, boolean init) {
        return data(server, init).map(d -> StarterGalaxy.generate(d.identity));
    }

    static long flightSeed(MinecraftServer server) {
        long seed = server.overworld().getSeed();
        try {
            return data(server, true).map(d -> d.flightSeed).orElse(seed);
        } catch (IllegalStateException unusable) {
            // Never relocate an existing pilot or overwrite an unreadable save.
            return seed;
        }
    }

    private static boolean hasLegacySpace(MinecraftServer server) {
        var path = server.getWorldPath(LevelResource.ROOT)
            .resolve("dimensions").resolve("sencly_stellaris").resolve("star_space");
        // A new dimension can have an empty folder before its first flight. Saved chunks,
        // entities or asteroid data, however, mean an existing layout must never move.
        for (String kind : new String[]{"region", "entities", "poi", "data"}) {
            var dir = path.resolve(kind);
            if (Files.notExists(dir, java.nio.file.LinkOption.NOFOLLOW_LINKS)) continue;
            try (var saved = Files.list(dir)) {
                if (saved.findAny().isPresent()) return true;
            } catch (IOException | java.io.UncheckedIOException inaccessible) {
                return true;
            }
        }
        return false;
    }

    private static Optional<GalaxyData> data(MinecraftServer server, boolean init) {
        if (!server.isSameThread()) throw new IllegalStateException("Server thread required");
        var world = server.overworld();
        var storage = world.getDataStorage();
        long seed = world.getSeed();
        var factory = new Factory<GalaxyData>(
            () -> {
            var id = StarterGalaxy.Identity.fresh(seed);
            long flightSeed = hasLegacySpace(server) ? seed
                : seed ^ id.salt().getMostSignificantBits() ^ Long.rotateLeft(id.salt().getLeastSignificantBits(), 17);
            return new GalaxyData(id, flightSeed);
        },
            (tag, registries) -> decode(tag, seed));
        GalaxyData data = storage.get(factory, KEY);
        if (data == null) {
            // Failed .dat reads can look like absent data. Never overwrite an existing file.
            var file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(KEY + ".dat");
            if (!Files.notExists(file, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                throw new IllegalStateException("Unreadable galaxy file");
            if (!init) return Optional.empty();
            data = factory.constructor().get();
            storage.set(KEY, data);
            data.setDirty();
        }
        if (data.identity == null) throw new IllegalStateException("Invalid galaxy file");
        return Optional.of(data);
    }
}
