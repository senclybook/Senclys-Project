package plan.sencly.stellaris;

import java.io.*;
import java.nio.file.Files;
import java.util.Optional;
import java.util.OptionalLong;
import net.minecraft.nbt.Tag;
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
        if(tag.contains("AtlasVersion")) {
            if (!tag.contains("AtlasVersion", Tag.TAG_INT)) return new GalaxyData(null, seed);
            int ver = tag.getInt("AtlasVersion");
            if (ver != 2 && ver != plan.sencly.SectorAtlas.VERSION) return new GalaxyData(null, seed);
        }
        byte[] bytes = tag.getByteArray("Identity");
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            var id = StarterGalaxy.Identity.load(in, seed);
            // Only a genuinely absent field is a supported pre-flight-seed save.
            if (in.available() == 0 && (!tag.contains("FlightSeed") || tag.contains("FlightSeed", Tag.TAG_LONG))) {
                return new GalaxyData(id, tag.contains("FlightSeed") ? tag.getLong("FlightSeed") : seed);
            }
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
        tag.putInt("AtlasVersion",plan.sencly.SectorAtlas.VERSION);
        return tag;
    }

    public static Optional<StarterGalaxy.SystemPlan> preview(MinecraftServer server) {
        return lookup(server, false);
    }

    static Optional<StarterGalaxy.SystemPlan> lookup(MinecraftServer server, boolean init) {
        return data(server, init).map(d -> StarterGalaxy.generate(d.identity));
    }

    static OptionalLong usableFlightSeed(MinecraftServer server) {
        try {
            var record = data(server, true);
            return record.isPresent() ? OptionalLong.of(record.get().flightSeed) : OptionalLong.empty();
        } catch (IllegalStateException unusable) {
            // Unknown identity must never be converted into a plausible but different map.
            return OptionalLong.empty();
        }
    }

    private static boolean hasLegacySpace(MinecraftServer server) {
        var path = server.getWorldPath(LevelResource.ROOT)
            .resolve("dimensions").resolve("sencly_stellaris").resolve("star_space");
        return hasLegacySpace(path);
    }

    static boolean hasLegacySpace(java.nio.file.Path path) {
        // Otherwise-unused dedicated levels can write vanilla raid and NeoForge attachment
        // bookkeeping on a normal stop. Only those exact regular files are not history.
        var noFollow = java.nio.file.LinkOption.NOFOLLOW_LINKS;
        if (Files.notExists(path, noFollow)) return false;
        if (!Files.isDirectory(path, noFollow)) return true;
        for (String kind : new String[]{"region", "entities", "poi", "data"}) {
            var dir = path.resolve(kind);
            if (Files.notExists(dir, noFollow)) continue;
            if (!Files.isDirectory(dir, noFollow)) return true;
            try (var saved = Files.list(dir)) {
                for (var it = saved.iterator(); it.hasNext();) {
                    var entry = it.next();
                    String name = entry.getFileName().toString();
                    if (!kind.equals("data") || !(name.equals("raids.dat") || name.equals("neoforge_data_attachments.dat"))
                            || !isEmptyInfrastructure(entry, name, noFollow)) return true;
                }
            } catch (IOException | UncheckedIOException | SecurityException inaccessible) {
                return true;
            }
        }
        return false;
    }

    private static boolean isEmptyInfrastructure(java.nio.file.Path file, String name,
            java.nio.file.LinkOption noFollow) {
        if (!Files.isRegularFile(file, noFollow)) return false;
        try (var in = Files.newInputStream(file, noFollow)) {
            byte[] bytes = in.readNBytes(8193);
            if (bytes.length > 8192) return false;
            var top = net.minecraft.nbt.NbtIo.readCompressed(
                new ByteArrayInputStream(bytes), net.minecraft.nbt.NbtAccounter.create(8192));
            var tag = net.minecraft.nbt.Tag.TAG_INT;
            if (top.size() != 2 || !top.contains("DataVersion", tag)
                    || top.getInt("DataVersion") != 3955
                    || !top.contains("data", net.minecraft.nbt.Tag.TAG_COMPOUND)) return false;
            var payload = top.getCompound("data");
            if (name.equals("neoforge_data_attachments.dat")) return payload.isEmpty();
            return payload.size() == 3 && payload.get("Raids") instanceof net.minecraft.nbt.ListTag raids
                && raids.isEmpty() && payload.contains("NextAvailableID", tag) && payload.getInt("NextAvailableID") == 1
                && payload.contains("Tick", tag) && payload.getInt("Tick") >= 0;
        } catch (IOException | RuntimeException malformed) {
            return false;
        }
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
