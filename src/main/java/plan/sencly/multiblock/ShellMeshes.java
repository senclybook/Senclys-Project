package plan.sencly.multiblock;

import java.util.*;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.ExtraFaceData;
import org.apache.commons.lang3.mutable.MutableObject;
import org.joml.Vector3f;

/** One cache per atlas. Only poses actually seen by a chunk compiler are baked. */
final class ShellMeshes {
    private static final Direction[] NORMALS = Direction.values();
    private final ShellCatalog catalog;
    private final TextureAtlasSprite[] sprites;
    private final AtomicReferenceArray<BakedQuad> faces;
    private final AtomicReferenceArray<Mesh> meshes;

    ShellMeshes(ShellCatalog catalog, ModelEvent.ModifyBakingResult event) {
        this.catalog = catalog;
        faces = new AtomicReferenceArray<>(4 * catalog.faces().length);
        meshes = new AtomicReferenceArray<>(4 * catalog.meshes().length);
        sprites = catalog.sprites().stream().map(name -> new Material(TextureAtlas.LOCATION_BLOCKS,
            ResourceLocation.fromNamespaceAndPath("sencly", "block/industrial/" + name)))
            .map(event.getTextureGetter()).toArray(TextureAtlasSprite[]::new);
    }

    static final class Mesh {
        private final List<List<BakedQuad>> bySide = new ArrayList<>(7);
        private Mesh() {
            for (int i = 0; i <= NORMALS.length; i++) bySide.add(new ArrayList<>());
        }
        List<BakedQuad> quads(Direction side) {
            return bySide.get(side == null ? NORMALS.length : side.ordinal());
        }
    }

    Mesh get(int index, int turn) {
        int slot = index * 4 + turn;
        var known = meshes.get(slot);
        if (known != null) return known;
        var mesh = new Mesh();
        var baker = new FaceBakery();
        var rotation = BlockModelRotation.by(0, turn * 90);
        for (int id : catalog.meshes()[index]) {
            int key = id * 4 + turn;
            var face = catalog.faces()[id];
            var quad = faces.get(key);
            if (quad == null) {
                quad = bake(baker, rotation, face);
                if (!faces.compareAndSet(key, null, quad)) quad = faces.get(key);
            }
            mesh.quads(face.cull() ? quad.getDirection() : null).add(quad);
        }
        mesh.bySide.replaceAll(List::copyOf);
        return meshes.compareAndSet(slot, null, mesh) ? mesh : meshes.get(slot);
    }

    private static Vector3f point(Direction.Axis axis, int plane, int a, int b) {
        return switch (axis) {
            case X -> new Vector3f(plane, a, b);
            case Y -> new Vector3f(a, plane, b);
            case Z -> new Vector3f(a, b, plane);
        };
    }

    private BakedQuad bake(FaceBakery baker, BlockModelRotation rotation, ShellCatalog.Face face) {
        Direction side = NORMALS[face.direction()];
        var lower = point(side.getAxis(), face.plane(), face.a(), face.b());
        var upper = point(side.getAxis(), face.plane(), face.c(), face.d());
        float[] uv = face.u0() < 0
            ? new BlockElement(lower, upper, Map.of(), null, true).uvsByFace(side)
            : new float[] {face.u0(), face.v0(), face.u1(), face.v1()};
        boolean shade = face.light() == 0;
        var light = new ExtraFaceData(-1, face.light(), face.light(), shade);
        var material = new BlockElementFace(face.cull() ? side : null, -1, "",
            new BlockFaceUV(uv, face.rotation()), light, new MutableObject<>());
        return baker.bakeQuad(lower, upper, material, sprites[face.sprite()], side, rotation, null, shade);
    }
}
