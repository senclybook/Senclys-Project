package plan.sencly.stellaris;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import plan.sencly.*;

final class SpaceSites {
    private SpaceSites(){}
    // One ephemeris per loaded star_space. Its saved placement flags remain per world.
    private static final Map<ServerLevel,List<StarspaceMath.AsteroidCluster>> BELTS = new WeakHashMap<>();
    static void nearby(ServerLevel space,StarshipEntity ship,List<StarspaceMath.Body> bodies){
        int index=WorldAtlas.system(space,ship.getX());
        var atlas=WorldAtlas.get(space.getServer());
        if(index<0||atlas==null)return;
        int dx=index*SectorAtlas.SYSTEM_GAP;
        if(ship.distanceToSqr(StarspaceMath.DECK_X+dx,StarspaceMath.DECK_Y,StarspaceMath.DECK_Z)<=180*180){
            ensureObservationDeck(space,index);
        }
        var data=AsteroidBeltData.get(space);
        // 2 deterministic Deep-Space Derelict Freighters per star system for salvage exploration
        var wrecks = StarspaceMath.derelicts(index);
        for(int w=0;w<wrecks.size();w++){
            int wid=4000+index*4+w;
            if(data.isPlaced(wid))continue;
            double wx=wrecks.get(w)[0], wy=wrecks.get(w)[1], wz=wrecks.get(w)[2];
            if(ship.distanceToSqr(wx,wy,wz)>150*150)continue;
            if(bodies.stream().anyMatch(b->b.distanceTo(wx,wy,wz)<b.atmoRadius()+95))continue;
            placeDerelictFreighter(space,(int)Math.round(wx),(int)Math.round(wy),(int)Math.round(wz),index,atlas.seed()^wid);
            data.markPlaced(wid);
        }
        var belt=BELTS.computeIfAbsent(space,key->StarspaceMath.asteroidClusters(atlas.seed(),bodies));
        for(var cluster:belt){
            if(StarspaceMath.systemOf(cluster.x())!=index || data.isPlaced(cluster.index()))continue;
            if(ship.distanceToSqr(cluster.x(),cluster.y(),cluster.z())>144*144)continue;
            placeAsteroidCluster(space,cluster,atlas.seed());
            data.markPlaced(cluster.index());
        }
    }
    // Keep v4 station flags and structures intact. New coordinates need their own placement IDs.
    private static final int OBSERVATION_DECK_BASE = 5000, LEGACY_DECK_BASE = 2000;

    private static BlockState senclyState(String id, Block fallback) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("sencly", id))
            .orElse(fallback).defaultBlockState();
    }

    /**
     * Lazily materializes the physical Solar Orbital Observation Deck once per save
     * at (DECK_X, DECK_Y, DECK_Z) overlooking the central Sun & live 3D Dyson Sphere megastructure.
     */
    static void ensureObservationDeck(ServerLevel space,int index) {
        if (!space.dimension().equals(StarshipEntity.STAR_SPACE_KEY)) return;
        var beltData = AsteroidBeltData.get(space);
        if (beltData.isPlaced(OBSERVATION_DECK_BASE+index)) return;

        int bx = (int) Math.round(StarspaceMath.DECK_X)+index*SectorAtlas.SYSTEM_GAP;
        int by = (int) Math.round(StarspaceMath.DECK_Y);
        int bz = (int) Math.round(StarspaceMath.DECK_Z);

        BlockState deckTile = senclyState("clean_casing", Blocks.WHITE_CONCRETE);
        BlockState deckArmor = senclyState("machine_casing", Blocks.POLISHED_DEEPSLATE);
        BlockState deckBrick = senclyState("load_beam", Blocks.DEEPSLATE_BRICKS);
        BlockState deckSlab = Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState();
        BlockState rail = Blocks.IRON_BARS.defaultBlockState();
        BlockState glass = Blocks.LIGHT_BLUE_STAINED_GLASS_PANE.defaultBlockState();
        BlockState warmLight = senclyState("service_panel", Blocks.ORANGE_CONCRETE);
        BlockState cyanLight = senclyState("guidance_beacon", Blocks.SEA_LANTERN);
        BlockState dysonCasing = senclyState("dyson_casing", Blocks.POLISHED_BLACKSTONE_BRICKS);
        BlockState machineCasing = senclyState("clean_casing", Blocks.WHITE_CONCRETE);

        // 1. Starship Landing Pad (13x11 at dz = -14..-4, top at y = by - 1)
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -14; dz <= -4; dz++) {
                boolean rim = Math.abs(dx) == 6 || dz == -14 || dz == -4;
                boolean corner = Math.abs(dx) == 5 && (dz == -13 || dz == -5);
                boolean padH = (Math.abs(dx) == 2 && dz >= -11 && dz <= -7) || (dz == -9 && Math.abs(dx) <= 2);
                BlockState s = corner ? cyanLight : (rim ? dysonCasing : (padH ? machineCasing : deckArmor));
                setDeckBlock(space, bx + dx, by - 1, bz + dz, s);
                if (Math.abs(dx) <= 4 && dz >= -12 && dz <= -6) {
                    setDeckBlock(space, bx + dx, by - 2, bz + dz, deckBrick);
                }
                if (Math.abs(dx) <= 2 && dz >= -10 && dz <= -8) {
                    setDeckBlock(space, bx + dx, by - 3, bz + dz, dysonCasing);
                }
            }
        }

        // 2. Central Solar Observation Catwalk extending south (+Z) toward the Sun & Dyson Sphere
        for (int dz = -3; dz <= 12; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                boolean edge = Math.abs(dx) == 2;
                boolean strip = edge && Math.floorMod(dz, 3) == 0;
                BlockState floor = strip ? warmLight : (edge ? dysonCasing : deckTile);
                setDeckBlock(space, bx + dx, by - 1, bz + dz, floor);
            }
            if (Math.floorMod(dz, 3) == 0) {
                for (int dx = -2; dx <= 2; dx++) {
                    setDeckBlock(space, bx + dx, by - 2, bz + dz, deckArmor);
                }
            }
            // Low safety curbs along walkway edges (keep front & right link open)
            if (dz >= -2 && dz <= 11) {
                setDeckBlock(space, bx + 2, by, bz + dz, (dz % 4 == 0) ? deckSlab : rail);
                if (dz < 1 || dz > 9) {
                    setDeckBlock(space, bx - 2, by, bz + dz, (dz % 4 == 0) ? deckSlab : rail);
                }
            }
        }
        // Front observation prow parapet facing the Sun
        for (int dx = -2; dx <= 2; dx++) {
            setDeckBlock(space, bx + dx, by - 1, bz + 13, (Math.abs(dx) == 1) ? cyanLight : dysonCasing);
            setDeckBlock(space, bx + dx, by, bz + 13, (Math.abs(dx) == 2) ? deckSlab : glass);
        }

        // 3. Stepped Right-Hand Command Wing & Industrial Overhead Gantry Arches (lower-right foreground framing!)
        for (int dz = 0; dz <= 19; dz++) {
            for (int dx = -8; dx <= -3; dx++) {
                boolean outer = dx == -8 || dz == 0 || dz == 19;
                boolean lamp = (dx == -3 || dx == -7) && Math.floorMod(dz, 4) == 2;
                BlockState floor = lamp ? warmLight : (outer ? dysonCasing : deckArmor);
                setDeckBlock(space, bx + dx, by - 1, bz + dz, floor);
                if (dx <= -4 && dz >= 2 && dz <= 17) {
                    setDeckBlock(space, bx + dx, by - 2, bz + dz, deckBrick);
                }
            }
            // Stepped raised engineering ledge on far right (-8..-6)
            if (dz >= 3 && dz <= 18) {
                for (int dx = -8; dx <= -6; dx++) {
                    BlockState top = (dx == -6 && dz % 4 == 2) ? warmLight : (dx == -8 ? dysonCasing : deckTile);
                    setDeckBlock(space, bx + dx, by, bz + dz, top);
                }
            }
        }
        // Two sleek dark-steel overhead gantry arches across the right-hand pier (dz = 8 and dz = 15)
        for (int archZ : new int[]{8, 15}) {
            for (int dy = 0; dy <= 3; dy++) {
                setDeckBlock(space, bx - 3, by + dy, bz + archZ, (dy == 0) ? deckArmor : dysonCasing);
                setDeckBlock(space, bx - 8, by + dy, bz + archZ, (dy == 0) ? deckArmor : dysonCasing);
            }
            for (int dx = -8; dx <= -3; dx++) {
                setDeckBlock(space, bx + dx, by + 3, bz + archZ, (dx == -5 || dx == -6) ? machineCasing : dysonCasing);
                setDeckBlock(space, bx + dx, by + 4, bz + archZ, deckSlab);
            }
        }
        // Longitudinal crane rail connecting the two gantry arches
        for (int dz = 9; dz <= 14; dz++) {
            setDeckBlock(space, bx - 8, by + 3, bz + dz, deckArmor);
            setDeckBlock(space, bx - 3, by + 3, bz + dz, deckSlab);
        }

        beltData.markPlaced(OBSERVATION_DECK_BASE+index);
    }

    private static void placeDerelictFreighter(ServerLevel space, int bx, int by, int bz, int system, long seed) {
        Random rng = new Random(seed);
        BlockState hull = senclyState("clean_casing", Blocks.WHITE_CONCRETE);
        BlockState rib = senclyState("dyson_casing", Blocks.POLISHED_BLACKSTONE_BRICKS);
        BlockState trim = senclyState("service_panel", Blocks.ORANGE_CONCRETE);
        BlockState glass = Blocks.CYAN_STAINED_GLASS.defaultBlockState();
        BlockState beacon = senclyState("guidance_beacon", Blocks.SEA_LANTERN);
        // 13x5x7 broken white-orange freighter hull floating in star_space
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                boolean rim = Math.abs(dx) == 6 || Math.abs(dz) == 3;
                if (rng.nextInt(12) == 0 && Math.abs(dx) > 2) continue; // battle damage hull breach
                setDeckBlock(space, bx + dx, by, bz + dz, rim ? rib : hull);
                if (rim && (dx % 3 == 0 || Math.abs(dx) == 6)) {
                    setDeckBlock(space, bx + dx, by + 1, bz + dz, Math.abs(dx) == 3 ? trim : rib);
                    setDeckBlock(space, bx + dx, by + 2, bz + dz, rib);
                }
                if (Math.abs(dx) <= 4 && Math.abs(dz) <= 2 && rng.nextInt(5) != 0) {
                    setDeckBlock(space, bx + dx, by + 3, bz + dz, Math.abs(dx) <= 1 ? glass : hull);
                }
            }
        }
        // Distress beacons at fore and aft
        setDeckBlock(space, bx - 6, by + 3, bz, beacon);
        setDeckBlock(space, bx + 6, by + 3, bz, beacon);
        setDeckBlock(space, bx, by + 4, bz, beacon);
        // Salvage vault crate inside the freighter hold
        PlanetStructures.placeSalvageCrate(space, bx, by + 1, bz, Math.max(1, system), rng, PlanetStructures.TAG_SPACE_SALVAGE);
    }

    private static void setDeckBlock(ServerLevel space, int x, int y, int z, BlockState state) {
        BlockPos bp = new BlockPos(x, y, z);
        if (!space.isInWorldBounds(bp) || !space.getWorldBorder().isWithinBounds(bp)) return;
        if (space.isEmptyBlock(bp)) {
            space.setBlock(bp, state, 2);
        }
    }

    private static void placeAsteroidCluster(ServerLevel space, StarspaceMath.AsteroidCluster cluster, long seed) {
        Random rng = new Random(seed ^ (cluster.index() * 0x9E3779B97F4A7C15L));
        Block titaniumHost = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("sencly:meteoric_ore"))
            .orElse(Blocks.RAW_IRON_BLOCK);
        int rocks = 3 + rng.nextInt(3);
        for (int i = 0; i < rocks; i++) {
            int cx = (int) Math.round(cluster.x() + (rng.nextDouble() - 0.5) * 28.0);
            int cy = (int) Math.round(cluster.y() + (rng.nextDouble() - 0.5) * 14.0);
            int cz = (int) Math.round(cluster.z() + (rng.nextDouble() - 0.5) * 28.0);
            int r = Math.max(2, cluster.radius() - (i == 0 ? 0 : 1 + rng.nextInt(2)));
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -r; dy <= r; dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        double dist = Math.sqrt(dx * dx + dy * dy * 1.3 + dz * dz);
                        double jitter = (rng.nextDouble() - 0.5) * 0.9;
                        if (dist + jitter > r) continue;
                        BlockPos bp = new BlockPos(cx + dx, cy + dy, cz + dz);
                        if (!space.isInWorldBounds(bp) || !space.getWorldBorder().isWithinBounds(bp)) continue;
                        Block chosen;
                        double roll = rng.nextDouble();
                        if (dist < r * 0.55 && cluster.titaniumRich() && roll < 0.28) {
                            chosen = titaniumHost;
                        } else if (roll < 0.14) {
                            chosen = Blocks.BLUE_ICE;
                        } else if (roll < 0.24) {
                            chosen = Blocks.DEEPSLATE_IRON_ORE;
                        } else if (roll < 0.28) {
                            chosen = Blocks.AMETHYST_BLOCK;
                        } else {
                            chosen = (roll < 0.65) ? Blocks.COBBLED_DEEPSLATE : Blocks.BASALT;
                        }
                        if (space.isEmptyBlock(bp)
                                && space.getEntitiesOfClass(Entity.class, new net.minecraft.world.phys.AABB(bp).inflate(2.5),
                                    e -> e instanceof StarshipEntity || e instanceof Player).isEmpty()) {
                            space.setBlock(bp, chosen.defaultBlockState(), 2);
                        }
                    }
                }
            }
        }
    }

    /** Tracks which deterministic asteroid clusters, decks & derelicts have already been materialized in star_space. */
    static final class AsteroidBeltData extends SavedData {
        private static final String KEY = "sencly_star_space_asteroids";
        private final Set<Integer> placed = new HashSet<>();

        AsteroidBeltData() {}

        static AsteroidBeltData get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(
                new Factory<>(AsteroidBeltData::new, AsteroidBeltData::load), KEY);
        }

        boolean isPlaced(int index) {
            return placed.contains(index);
        }

        void markPlaced(int index) {
            if (placed.add(index)) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            int[] arr = placed.stream().mapToInt(Integer::intValue).toArray();
            tag.putIntArray("PlacedIds", arr);
            return tag;
        }

        private static AsteroidBeltData load(CompoundTag tag, HolderLookup.Provider registries) {
            AsteroidBeltData d = new AsteroidBeltData();
            if (tag.contains("PlacedIds")) {
                for (int id : tag.getIntArray("PlacedIds")) d.placed.add(id);
            }
            if (tag.contains("PlacedBits")) {
                long bits = tag.getLong("PlacedBits");
                for (int i = 0; i < 63; i++) {
                    if ((bits & (1L << i)) != 0L) {
                        if (i == 62) d.placed.add(LEGACY_DECK_BASE);
                        else if (i == 61) d.placed.add(LEGACY_DECK_BASE + 1);
                        else d.placed.add(i);
                    }
                }
            }
            return d;
        }
    }
}
