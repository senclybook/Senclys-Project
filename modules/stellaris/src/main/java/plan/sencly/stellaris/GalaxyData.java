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

    private GalaxyData(StarterGalaxy.Identity identity) {
        this.identity = identity;
    }

    static GalaxyData decode(CompoundTag tag, long seed) {
        byte[] bytes = tag.getByteArray("Identity");
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            var id = StarterGalaxy.Identity.load(in, seed);
            if (in.available() == 0) return new GalaxyData(id);
        } catch (IOException malformed) {
            // Keep an invalid sentinel: the storage loader can map thrown errors to null.
        }
        return new GalaxyData(null);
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
        return tag;
    }

    public static Optional<StarterGalaxy.SystemPlan> preview(MinecraftServer server) {
        return lookup(server, false);
    }

    static Optional<StarterGalaxy.SystemPlan> lookup(MinecraftServer server, boolean init) {
        if (!server.isSameThread()) throw new IllegalStateException("Server thread required");
        var world = server.overworld();
        var storage = world.getDataStorage();
        long seed = world.getSeed();
        var factory = new Factory<GalaxyData>(
            () -> new GalaxyData(StarterGalaxy.Identity.fresh(seed)),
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
        return Optional.of(StarterGalaxy.generate(data.identity));
    }
}
