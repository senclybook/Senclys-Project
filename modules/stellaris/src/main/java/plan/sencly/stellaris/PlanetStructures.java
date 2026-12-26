package plan.sencly.stellaris;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import plan.sencly.PlanetSurface;
import plan.sencly.SectorAtlas;
import plan.sencly.research.Research;

/**
 * Deterministic, strictly chunk-local exoplanet surface landmarks (POIs) across all 6 alien landscapes:
 * - GLACIER: Amethyst & blue-ice crystal spires
 * - BASALT: Obsidian geothermal vents & mineral fumaroles
 * - RIFT: Crashed colonial beacon ribs with salvageable supply crate
 * - SALT: Calcite & quartz crystal pillar ring
 * - MESA: Ancient deepslate survey pylon with salvage crate
 * - TUNDRA: Weathered orbital supply drop pod with salvage crate
 */
final class PlanetStructures {
    static final String TAG_EXO_SALVAGE = "SenclyExoSalvage";
    static final String TAG_SPACE_SALVAGE = "SenclySpaceSalvage";
    private PlanetStructures() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer sp) || sp.isSpectator()) return;
            var be = e.getLevel().getBlockEntity(e.getPos());
            if (!(be instanceof BarrelBlockEntity barrel)) return;
            var data = barrel.getPersistentData();
            if (data.getBoolean(TAG_EXO_SALVAGE)) {
                Research.record(sp.serverLevel(), Research.teamId(sp), "exoplanet_poi");
            }
            if (data.getBoolean(TAG_SPACE_SALVAGE)) {
                Research.record(sp.serverLevel(), Research.teamId(sp), "space_derelict");
            }
        });
    }

    static void decorate(WorldGenLevel world, ChunkAccess chunk, SectorAtlas.Planet planet) {
        if (planet == null || planet.home()) return;
        int cx = chunk.getPos().x, cz = chunk.getPos().z;
        // Grid-spaced deterministic placement: roughly 1 landmark per 6x6 chunk sector
        if (Math.floorMod(cx, 6) != 3 || Math.floorMod(cz, 6) != 3) return;
        long h = SectorAtlas.mix(planet.terrain() ^ (cx * 0x9E3779B97F4A7C15L) ^ (cz * 0xBF58476D1CE4E5B9L));
        if ((h & 3L) == 0L) return; // 75% of grid cells carry a POI

        int ox = chunk.getPos().getMinBlockX() + 8;
        int oz = chunk.getPos().getMinBlockZ() + 8;
        // Never touch landing pad clearance
        if (Math.abs(ox - PlanetSurface.LANDING_X) <= 14 && Math.abs(oz - PlanetSurface.LANDING_Z) <= 14) return;
        int groundY = PlanetSurface.height(planet, ox, oz);
        if (PlanetSurface.hasWater(planet) && groundY <= PlanetSurface.SEA + 1) return;
        if (PlanetSurface.vein(planet, ox, oz) != null) return;

        Random rng = new Random(h);
        switch (planet.landscape()) {
            case GLACIER -> buildGlacierSpire(world, ox, groundY, oz, rng);
            case BASALT -> buildBasaltVent(world, ox, groundY, oz, rng);
            case RIFT -> buildRiftWreck(world, ox, groundY, oz, planet.system(), rng);
            case SALT -> buildSaltPillars(world, ox, groundY, oz, rng);
            case MESA -> buildMesaPylon(world, ox, groundY, oz, planet.system(), rng);
            case TUNDRA -> buildTundraPod(world, ox, groundY, oz, planet.system(), rng);
            default -> {}
        }
    }

    private static void place(WorldGenLevel w, int x, int y, int z, BlockState state) {
        BlockPos bp = new BlockPos(x, y, z);
        if (y > 1 && y < 370) w.setBlock(bp, state, 2);
    }

    private static void buildGlacierSpire(WorldGenLevel w, int ox, int y, int oz, Random rng) {
        int height = 7 + rng.nextInt(4);
        for (int dy = 0; dy <= height; dy++) {
            int r = dy < 3 ? 2 : dy < height - 2 ? 1 : 0;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) > r + 1) continue;
                    Block b = (dx == 0 && dz == 0 && dy == height / 2) ? Blocks.SEA_LANTERN
                        : (dy % 2 == 0 ? Blocks.BLUE_ICE : Blocks.AMETHYST_BLOCK);
                    place(w, ox + dx, y + dy, oz + dz, b.defaultBlockState());
                }
            }
        }
        placeSalvageCrate(w, ox + 2, y + 1, oz, 0, rng, TAG_EXO_SALVAGE);
    }

    private static void buildBasaltVent(WorldGenLevel w, int ox, int y, int oz, Random rng) {
        for (int dy = 0; dy <= 4; dy++) {
            int r = dy < 2 ? 2 : 1;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx == 0 && dz == 0) {
                        place(w, ox, y + dy, oz, (dy < 3 ? Blocks.MAGMA_BLOCK : Blocks.AIR).defaultBlockState());
                    } else if (Math.abs(dx) + Math.abs(dz) <= r + 1) {
                        Block b = (dy == 4) ? Blocks.GILDED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE_BRICKS;
                        place(w, ox + dx, y + dy, oz + dz, b.defaultBlockState());
                    }
                }
            }
        }
        placeSalvageCrate(w, ox - 2, y + 1, oz, 1, rng, TAG_EXO_SALVAGE);
    }

    private static void buildRiftWreck(WorldGenLevel w, int ox, int y, int oz, int sys, Random rng) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                place(w, ox + dx, y, oz + dz, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            }
        }
        for (int dx : new int[]{-2, 2}) {
            for (int dy = 1; dy <= 3; dy++) {
                place(w, ox + dx, y + dy, oz - 1, Blocks.DEEPSLATE_TILE_WALL.defaultBlockState());
                place(w, ox + dx, y + dy, oz + 1, Blocks.DEEPSLATE_TILE_WALL.defaultBlockState());
            }
        }
        place(w, ox, y + 1, oz - 1, Blocks.SHROOMLIGHT.defaultBlockState());
        place(w, ox, y + 2, oz, Blocks.IRON_BARS.defaultBlockState());
        placeSalvageCrate(w, ox, y + 1, oz + 1, sys, rng, TAG_EXO_SALVAGE);
    }

    private static void buildSaltPillars(WorldGenLevel w, int ox, int y, int oz, Random rng) {
        int[][] corners = {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}};
        for (int[] c : corners) {
            int h = 4 + rng.nextInt(4);
            for (int dy = 0; dy <= h; dy++) {
                place(w, ox + c[0], y + dy, oz + c[1],
                    (dy == h ? Blocks.SEA_LANTERN : Blocks.QUARTZ_PILLAR).defaultBlockState());
            }
        }
        place(w, ox, y, oz, Blocks.CALCITE.defaultBlockState());
        placeSalvageCrate(w, ox, y + 1, oz, 0, rng, TAG_EXO_SALVAGE);
    }

    private static void buildMesaPylon(WorldGenLevel w, int ox, int y, int oz, int sys, Random rng) {
        for (int dy = 0; dy <= 7; dy++) {
            place(w, ox, y + dy, oz, (dy == 7 ? Blocks.SHROOMLIGHT : Blocks.POLISHED_DEEPSLATE).defaultBlockState());
            if (dy < 3) {
                for (int[] d : new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                    place(w, ox + d[0], y + dy, oz + d[1], Blocks.WAXED_CUT_COPPER.defaultBlockState());
                }
            }
        }
        placeSalvageCrate(w, ox + 1, y + 1, oz + 1, sys, rng, TAG_EXO_SALVAGE);
    }

    private static void buildTundraPod(WorldGenLevel w, int ox, int y, int oz, int sys, Random rng) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                place(w, ox + dx, y, oz + dz, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
                if (Math.abs(dx) + Math.abs(dz) == 1) {
                    place(w, ox + dx, y + 1, oz + dz, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
                }
            }
        }
        place(w, ox, y + 2, oz, Blocks.SEA_LANTERN.defaultBlockState());
        placeSalvageCrate(w, ox, y + 1, oz, sys, rng, TAG_EXO_SALVAGE);
    }

    static void placeSalvageCrate(WorldGenLevel w, int x, int y, int z, int system, Random rng, String markerTag) {
        BlockPos bp = new BlockPos(x, y, z);
        w.setBlock(bp, Blocks.BARREL.defaultBlockState(), 2);
        if (w.getBlockEntity(bp) instanceof BarrelBlockEntity barrel) {
            barrel.getPersistentData().putBoolean(markerTag, true);
            barrel.setItem(0, item("sencly:service_kit", 2 + rng.nextInt(3)));
            barrel.setItem(1, item("sencly:circuit", 3 + rng.nextInt(5)));
            barrel.setItem(2, item("sencly:fuel_pellet", 4 + rng.nextInt(6)));
            barrel.setItem(3, item("sencly_stellaris:titanium_ingot", 4 + rng.nextInt(5)));
            if (system >= 1) {
                barrel.setItem(4, item("sencly:space_warper", 1 + rng.nextInt(2)));
                barrel.setItem(5, item("sencly:star_core", 1));
            }
            if (system >= 2) {
                barrel.setItem(6, item("sencly:quantum_core", 1));
                barrel.setItem(7, item("sencly:antimatter_fuel_rod", 1));
            }
            barrel.setChanged();
        }
    }

    private static ItemStack item(String id, int count) {
        Item i = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElse(Items.IRON_INGOT);
        return new ItemStack(i == Items.AIR ? Items.IRON_INGOT : i, count);
    }
}
