package plan.sencly.multiblock;

import java.io.*;
import java.util.*;
import plan.sencly.multiblock.MultiblockBlueprint.Pos;

/** The deterministic output of tools/art/hulls.py. All geometry is local, facing north. */
record ShellCatalog(List<String> sprites, List<String> parts, Face[] faces, char[][] meshes,
                    Map<ShellLayout.Key, List<Panel>> layouts) {
    // The two spans are ordered X,Y,Z with the constant axis omitted.
    record Face(int flags, int sprite, int light, int plane, int a, int b, int c, int d,
                int u0, int v0, int u1, int v1) {
        int direction() { return flags & 7; }
        boolean cull() { return (flags & 8) != 0; }
        int rotation() { return (flags >> 4) * 90; }
    }

    record Panel(Pos local, String block, int normal, int full, int flush, int active, int activeFlush) {
        boolean animated() { return full != active || flush != activeFlush; }
        boolean extendsOutward() { return full != flush || active != activeFlush; }
        int mesh(boolean working, boolean open) {
            if (working) return open ? active : activeFlush;
            return open ? full : flush;
        }
    }

    private static List<String> names(DataInputStream in) throws IOException {
        var names = new ArrayList<String>();
        for (int n = in.readUnsignedShort(); n > 0; n--) names.add(in.readUTF());
        return List.copyOf(names);
    }

    static ShellCatalog read() {
        var source = ShellCatalog.class.getResourceAsStream("/assets/sencly/industrial/shells.bin");
        if (source == null) throw new IllegalStateException("Missing industrial shell catalog");
        try (var in = new DataInputStream(new BufferedInputStream(source))) {
            if (in.readInt() != 0x53464331) throw new IOException("Unsupported shell catalog");
            var sprites = names(in);
            var parts = names(in);
            var faces = new Face[in.readUnsignedShort()];
            for (int i = 0; i < faces.length; i++) {
                faces[i] = new Face(in.readUnsignedByte(), in.readUnsignedByte(), in.readUnsignedByte(),
                    in.readByte(), in.readByte(), in.readByte(), in.readByte(), in.readByte(),
                    in.readByte(), in.readByte(), in.readByte(), in.readByte());
            }
            var meshes = new char[in.readUnsignedShort()][];
            for (int i = 0; i < meshes.length; i++) {
                var indices = new char[in.readUnsignedShort()];
                for (int j = 0; j < indices.length; j++) indices[j] = in.readChar();
                meshes[i] = indices;
            }
            var layouts = new HashMap<ShellLayout.Key, List<Panel>>();
            for (int n = in.readUnsignedShort(); n > 0; n--) {
                var key = new ShellLayout.Key(in.readUTF(), in.readUnsignedByte(), in.readUnsignedByte(), in.readUnsignedByte());
                var cells = new ArrayList<Panel>();
                for (int m = in.readUnsignedShort(); m > 0; m--) {
                    var at = new Pos(in.readByte(), in.readByte(), in.readByte());
                    cells.add(new Panel(at, parts.get(in.readUnsignedByte()), in.readUnsignedByte(),
                        in.readUnsignedShort(), in.readUnsignedShort(), in.readUnsignedShort(), in.readUnsignedShort()));
                }
                if (layouts.put(key, List.copyOf(cells)) != null) throw new IOException("Duplicate skin " + key);
            }
            if (in.read() != -1) throw new IOException("Trailing shell data");
            return new ShellCatalog(sprites, parts, faces, meshes, Map.copyOf(layouts));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
