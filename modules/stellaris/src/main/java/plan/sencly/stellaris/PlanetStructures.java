package plan.sencly.stellaris;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import plan.sencly.PlanetSurface;
import plan.sencly.SectorAtlas;
import plan.sencly.Sencly;
import plan.sencly.Warehouse;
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

    /** Read the actual post-generation surface, including player changes and modded fluids. */
    static int landingFloor(ServerLevel world,int x,int z){
        var column=new BlockPos(x,0,z);
        if(!world.getWorldBorder().isWithinBounds(column)||!world.hasChunkAt(column))return LandingSurvey.UNSAFE;
        int y=world.getHeight(Heightmap.Types.MOTION_BLOCKING,x,z)-1;
        if(y<world.getMinBuildHeight()||y+5>=Math.min(world.getMaxBuildHeight(),StarspaceMath.REENTRY_ALTITUDE))
            return LandingSurvey.UNSAFE;
        var at=new BlockPos(x,y,z);
        var ground=world.getBlockState(at);
        boolean sturdy=ground.isFaceSturdy(world,at,net.minecraft.core.Direction.UP)&&!ground.is(BlockTags.LEAVES);
        boolean wet=!ground.getFluidState().isEmpty(),danger=hazard(ground),clear=true;
        for(int i=1;i<=4;i++){
            var above=at.above(i);
            var state=world.getBlockState(above);
            if(state.isAir())continue;
            wet|=!state.getFluidState().isEmpty();
            danger|=hazard(state);
            clear&=state.getCollisionShape(world,above).isEmpty();
        }
        return LandingSurvey.floor(y,sturdy,wet,danger,clear);
    }
    private static boolean hazard(BlockState s){
        return s.is(BlockTags.FIRE)||s.is(Blocks.MAGMA_BLOCK)||s.is(Blocks.POWDER_SNOW)
            ||s.is(Blocks.CACTUS)||s.is(Blocks.CAMPFIRE)||s.is(Blocks.SOUL_CAMPFIRE)
            ||s.is(Blocks.WITHER_ROSE)||s.is(Blocks.SWEET_BERRY_BUSH)||s.is(Blocks.COBWEB)
            ||BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().contains("acid");
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer sp) || sp.isSpectator()) return;
            recordSalvage(sp, e.getLevel().getBlockEntity(e.getPos()));
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) -> {
            if (e.isCanceled() || !(e.getPlayer() instanceof ServerPlayer sp) || sp.isSpectator()) return;
            recordSalvage(sp, e.getLevel().getBlockEntity(e.getPos()));
        });
    }

    private static void recordSalvage(ServerPlayer sp, net.minecraft.world.level.block.entity.BlockEntity be) {
        if (be == null || !Sencly.isSalvageContainer(be.getBlockState())) return;
        var data = be.getPersistentData();
        if (data.getBoolean(TAG_EXO_SALVAGE)) {
            if (!Research.hasEvent(sp.serverLevel(), Research.teamId(sp), "exoplanet_poi")) {
                sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("flight.sencly.poi_found"), true);
            }
            Research.record(sp.serverLevel(), Research.teamId(sp), "exoplanet_poi");
        }
        if (data.getBoolean(TAG_SPACE_SALVAGE)) {
            if (!Research.hasEvent(sp.serverLevel(), Research.teamId(sp), "space_derelict")) {
                sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("flight.sencly.derelict_found"), true);
            }
            Research.record(sp.serverLevel(), Research.teamId(sp), "space_derelict");
        }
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
            case GLACIER -> buildGlacierSpire(world, planet, ox, groundY, oz, rng);
            case BASALT -> buildBasaltVent(world, planet, ox, groundY, oz, rng);
            case RIFT -> buildRiftWreck(world, planet, ox, groundY, oz, rng);
            case SALT -> buildSaltPillars(world, planet, ox, groundY, oz, rng);
            case MESA -> buildMesaPylon(world, planet, ox, groundY, oz, rng);
            case TUNDRA -> buildTundraPod(world, planet, ox, groundY, oz, rng);
            default -> {}
        }
    }

    private static void place(WorldGenLevel w, int x, int y, int z, BlockState state) {
        BlockPos bp = new BlockPos(x, y, z);
        if (y > 1 && y < 370 && !w.getBlockState(bp).hasBlockEntity()) w.setBlock(bp, state, 2);
    }

    private static void placeSurfaceCrate(WorldGenLevel w, SectorAtlas.Planet planet, int bx, int bz, Random rng) {
        int by = PlanetSurface.height(planet, bx, bz) + 1;
        place(w, bx, by + 1, bz, Blocks.AIR.defaultBlockState());
        place(w, bx, by + 2, bz, Blocks.AIR.defaultBlockState());
        placeSalvageCrate(w, bx, by, bz, planet.system(), rng, TAG_EXO_SALVAGE);
    }

    private static void buildGlacierSpire(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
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
        placeSurfaceCrate(w, planet, ox + 2, oz, rng);
    }

    private static void buildBasaltVent(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
        Block vent = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("sencly:geothermal_vent")).orElse(Blocks.MAGMA_BLOCK);
        for (int dy = 0; dy <= 4; dy++) {
            int r = dy < 2 ? 2 : 1;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx == 0 && dz == 0) {
                        BlockState center = dy < 2 ? Blocks.MAGMA_BLOCK.defaultBlockState()
                            : dy == 2 ? vent.defaultBlockState() : Blocks.AIR.defaultBlockState();
                        place(w, ox, y + dy, oz, center);
                    } else if (Math.abs(dx) + Math.abs(dz) <= r + 1) {
                        Block b = (dy == 4) ? Blocks.GILDED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE_BRICKS;
                        place(w, ox + dx, y + dy, oz + dz, b.defaultBlockState());
                    }
                }
            }
        }
        placeSurfaceCrate(w, planet, ox - 2, oz, rng);
    }

    private static void buildRiftWreck(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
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
        place(w, ox, y + 2, oz + 1, Blocks.AIR.defaultBlockState());
        Block vent = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("sencly:geothermal_vent")).orElse(Blocks.MAGMA_BLOCK);
        int vy = PlanetSurface.height(planet, ox + 3, oz);
        place(w, ox + 3, vy, oz, vent.defaultBlockState());
        place(w, ox + 3, vy + 1, oz, Blocks.AIR.defaultBlockState());
        placeSalvageCrate(w, ox, y + 1, oz + 1, planet.system(), rng, TAG_EXO_SALVAGE);
    }

    private static void buildSaltPillars(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
        int[][] corners = {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}};
        for (int[] c : corners) {
            int h = 4 + rng.nextInt(4);
            for (int dy = 0; dy <= h; dy++) {
                place(w, ox + c[0], y + dy, oz + c[1],
                    (dy == h ? Blocks.SEA_LANTERN : Blocks.QUARTZ_PILLAR).defaultBlockState());
            }
        }
        place(w, ox, y, oz, Blocks.CALCITE.defaultBlockState());
        place(w, ox, y + 2, oz, Blocks.AIR.defaultBlockState());
        placeSalvageCrate(w, ox, y + 1, oz, planet.system(), rng, TAG_EXO_SALVAGE);
    }

    private static void buildMesaPylon(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
        for (int dy = 0; dy <= 7; dy++) {
            place(w, ox, y + dy, oz, (dy == 7 ? Blocks.SHROOMLIGHT : Blocks.POLISHED_DEEPSLATE).defaultBlockState());
            if (dy < 3) {
                for (int[] d : new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) {
                    place(w, ox + d[0], y + dy, oz + d[1], Blocks.WAXED_CUT_COPPER.defaultBlockState());
                }
            }
        }
        placeSurfaceCrate(w, planet, ox + 1, oz + 1, rng);
    }

    private static void buildTundraPod(WorldGenLevel w, SectorAtlas.Planet planet, int ox, int y, int oz, Random rng) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                place(w, ox + dx, y, oz + dz, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
                // Leave the front (dz == 1) open for access to the salvage crate.
                if (Math.abs(dx) + Math.abs(dz) == 1 && dz != 1) {
                    place(w, ox + dx, y + 1, oz + dz, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
                }
            }
        }
        place(w, ox, y + 1, oz + 1, Blocks.AIR.defaultBlockState());
        place(w, ox, y + 2, oz, Blocks.SEA_LANTERN.defaultBlockState());
        placeSalvageCrate(w, ox, y + 1, oz, planet.system(), rng, TAG_EXO_SALVAGE);
    }

    static void placeSalvageCrate(WorldGenLevel w, int x, int y, int z, int system, Random rng, String markerTag) {
        BlockPos bp = new BlockPos(x, y, z);
        if (w.isOutsideBuildHeight(bp) || !w.getWorldBorder().isWithinBounds(bp)) return;
        var before = w.getBlockState(bp);
        // Decoration may cut into its own spire. A live freighter must only occupy empty space.
        if (before.hasBlockEntity() || (w instanceof ServerLevel && !before.isAir())) return;
        if (!w.setBlock(bp, Warehouse.CRATE.get().defaultBlockState(), 2)) return;
        if (w.getBlockEntity(bp) instanceof Warehouse.Stock crate && crate.getBlockState().is(Warehouse.CRATE.get())) {
            crate.getPersistentData().putBoolean(markerTag, true);
            crate.setItem(0, item("sencly:service_kit", 2 + rng.nextInt(3)));
            crate.setItem(1, item("sencly:circuit", 3 + rng.nextInt(5)));
            crate.setItem(2, item("sencly:fuel_pellet", 4 + rng.nextInt(6)));
            crate.setItem(3, item("sencly_stellaris:titanium_ingot", 4 + rng.nextInt(5)));
            if (system >= 1) {
                crate.setItem(4, item("sencly:space_warper", 1 + rng.nextInt(2)));
                crate.setItem(5, item("sencly:star_core", 1));
            }
            if (system >= 2) {
                crate.setItem(6, item("sencly:quantum_core", 1));
                crate.setItem(7, item("sencly:antimatter_fuel_rod", 1));
            }
            crate.setChanged();
        }
    }

    private static ItemStack item(String id, int count) {
        Item i = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElse(Items.IRON_INGOT);
        return new ItemStack(i == Items.AIR ? Items.IRON_INGOT : i, count);
    }
}
