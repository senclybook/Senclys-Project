package plan.sencly.stellaris;
import java.nio.file.*;
import net.minecraft.nbt.*;
public final class GalaxyLegacyPathCheck {
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    static void save(Path file, CompoundTag data) throws Exception {
        var envelope = new CompoundTag(); envelope.putInt("DataVersion",3955); envelope.put("data",data); NbtIo.writeCompressed(envelope,file);
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory(Path.of(args[0]), "legacy-path-");
        Path dimension = root.resolve("star_space");
        check(!GalaxyData.hasLegacySpace(dimension));
        Path data=Files.createDirectories(dimension.resolve("data"));
        Path generic=data.resolve("raids.dat");
        Path attachments=data.resolve("neoforge_data_attachments.dat");
        CompoundTag emptyRaid = new CompoundTag(); emptyRaid.put("Raids",new ListTag()); emptyRaid.putInt("Tick",4); emptyRaid.putInt("NextAvailableID",1);
        save(generic,emptyRaid);
        save(attachments,new CompoundTag());
        Files.createDirectory(dimension.resolve("region"));
        check(!GalaxyData.hasLegacySpace(dimension));
        CompoundTag customPayload = new CompoundTag(); customPayload.putInt("example:mod-data",1);
        save(attachments,customPayload);
        check(GalaxyData.hasLegacySpace(dimension));
        save(attachments,new CompoundTag());
        CompoundTag oldRaid = emptyRaid.copy(); oldRaid.putInt("NextAvailableID",2);
        save(generic,oldRaid);
        check(GalaxyData.hasLegacySpace(dimension));
        CompoundTag activeRaid = emptyRaid.copy(); ListTag active = new ListTag(); active.add(new CompoundTag()); activeRaid.put("Raids",active);
        save(generic,activeRaid);
        check(GalaxyData.hasLegacySpace(dimension));
        Files.write(generic,new byte[]{1,2,3});
        check(GalaxyData.hasLegacySpace(dimension));
        Files.write(generic,new byte[8193]);
        check(GalaxyData.hasLegacySpace(dimension));
        save(generic,emptyRaid);
        Path custom=Files.createFile(data.resolve("sencly_asteroid_belt.dat"));
        check(GalaxyData.hasLegacySpace(dimension));
        Files.delete(custom);
        for (String area : new String[]{"region","entities","poi"}) {
            Path file=Files.createFile(Files.createDirectories(dimension.resolve(area)).resolve("r.0.0.mca"));
            check(GalaxyData.hasLegacySpace(dimension));
            Files.delete(file);
        }
        Path unknown=Files.createFile(data.resolve("Raids.dat"));
        check(GalaxyData.hasLegacySpace(dimension));
        Files.delete(unknown);
        Files.delete(generic);
        Files.createSymbolicLink(generic, root.resolve("missing"));
        check(GalaxyData.hasLegacySpace(dimension));
        Files.delete(generic);
        Files.createDirectory(generic);
        check(GalaxyData.hasLegacySpace(dimension));
        Path linked = Files.createSymbolicLink(root.resolve("linked"),dimension);
        check(GalaxyData.hasLegacySpace(linked));
        System.out.println("AUDIT_GALAXY_LEGACY_PATH_PASS empty, normal infrastructure, saved chunks, custom data, wrong type, and symlinks");
    }
}
