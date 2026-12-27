package plan.sencly;

import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.client.model.data.ModelData;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * Visual fixtures only, in the disposable AnnexAtelier world. No raid, ammo, targets or forced aim.
 * Append after the original photographs. Return to spectator and use these eye coordinates.
 *
 * new Camera("front-battery",-9.6,175.4,33.3, -12.5,170.15,39.25, 44,3150),
 * new Camera("front-sentry",-16.55,171.42,35.18, -14.45,170.56,37.47, 39,2700),
 * new Camera("front-laser",-8.9,171.5,34.6, -10.5,170.54,37.5, 32,4050),
 * new Camera("front-mortar",-13.0,173.5,39.3, -14.5,170.65,41.5, 31,5350),
 * new Camera("front-shield",-9.9,171.3,38.4, -10.5,170.6,41.5, 33,12450),
 * new Camera("front-relays",-3.05,171.72,34.1, -2.5,170.78,39.5, 49,12650)
 */
final class FrontierScene {
    private FrontierScene() {}
    private static final String MOD = "sencly_outpost";
    private static final String SKIN = MOD + ":block/front/";
    private static final int FLOOR = 168;
    private static ServerLevel installed;
    private static int resets;

    private record Stand(String name, int x, int z, int role) {
        Stand(String name, int x, int z) { this(name, x, z, -1); }
        BlockPos at() { return new BlockPos(x, FLOOR + 2, z); }
        ResourceLocation id() { return ResourceLocation.fromNamespaceAndPath(MOD, name); }
        BlockState expected() {
            var block = BuiltInRegistries.BLOCK.getOptional(id()).orElseThrow();
            var state = block.defaultBlockState();
            if (role < 0) return state;
            if (!(block.getStateDefinition().getProperty("role") instanceof IntegerProperty key)
                    || !Set.copyOf(key.getPossibleValues()).equals(Set.of(0,1,2,3)))
                throw new AssertionError("Missing four relay states");
            return state.setValue(key, role);
        }
    }

    private static final List<Stand> STANDS = List.of(
        new Stand("arc_sentry",-15,37), new Stand("laser_turret",-11,37),
        new Stand("mortar_silo",-15,41), new Stand("shield_generator",-11,41),
        // Facing south, the four fixtures read from left to right.
        new Stand("relay",0,39,0), new Stand("relay",-2,39,1),
        new Stand("relay",-4,39,2), new Stand("relay",-6,39,3));

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError("Frontier: " + why);
    }

    private static void put(ServerLevel w, int x, int y, int z, Block b) {
        var pos = new BlockPos(x,y,z);
        require(w.isEmptyBlock(pos) && w.setBlock(pos,b.defaultBlockState(),18),"occupied " + pos);
    }

    private static Block surface(int x, int z) {
        if (x == -17 || x == 2 || z == 44)
            return z == 39 || (z == 44 && x % 5 == 0) ? SEA_LANTERN : POLISHED_DEEPSLATE;
        if (x == -8 || z == 35 || (x < -8 && z == 39)) return GRAY_CONCRETE;
        if (x == -9 || x == -7) return z % 4 == 0 ? ORANGE_CONCRETE : SMOOTH_STONE;
        if (x < -9 && (z == 36 || z == 40)) {
            int mark = Math.floorMod(x+15,4);
            return mark == 0 ? ORANGE_CONCRETE : mark == 2 ? POLISHED_ANDESITE : WHITE_CONCRETE;
        }
        if (x >= -6 && (z == 37 || z == 41)) return x % 2 == 0 ? SMOOTH_STONE : POLISHED_ANDESITE;
        return Math.floorMod(x+z,5) == 0 ? SMOOTH_STONE : LIGHT_GRAY_CONCRETE;
    }

    static void install(ServerLevel w) {
        require(installed == null && "expansion".equals(System.getProperty("sencly.qa"))
                && w.getServer().isSameThread() && !w.getServer().isDedicatedServer()
                && w == w.getServer().overworld() && w.getServer().getPlayerCount() == 1
                && w.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                    .equals(Path.of("saves","AnnexAtelier").toAbsolutePath().normalize()), "wrong test world");
        require(w.getBlockState(new BlockPos(-8,FLOOR,34)).is(POLISHED_DEEPSLATE),"missing adjoining deck");
        // Use only the chunks already held by the expansion scene. Leave its south rim intact.
        for (int x=-17; x<=2; x++) for (int z=35; z<=44; z++) {
            require(w.hasChunkAt(new BlockPos(x,FLOOR,z)),"unloaded deck");
            put(w,x,FLOOR,z,surface(x,z));
            if (x == -17 || x == 2 || z == 44) put(w,x,FLOOR-1,z,POLISHED_ANDESITE);
        }
        // Four low gun platforms, with two crossing service lanes and a sheltered back wall.
        for (var s : STANDS) {
            put(w,s.x,169,s.z,POLISHED_DEEPSLATE);
            if (s.role < 0) {
                for (int dx : new int[]{-1,1}) put(w,s.x+dx,169,s.z,POLISHED_ANDESITE_SLAB);
                put(w,s.x,169,s.z+1,SMOOTH_STONE_SLAB);
            }
            require(w.isEmptyBlock(s.at()) && w.setBlock(s.at(),s.expected(),18),"placement " + s);
        }
        for (int x=-16; x<=-10; x++) {
            put(w,x,169,43,x == -13 ? ORANGE_CONCRETE : POLISHED_DEEPSLATE);
            put(w,x,170,43,x == -13 ? OCHRE_FROGLIGHT : SMOOTH_STONE_SLAB);
        }
        for (int z : new int[]{36,40,43}) {
            put(w,-17,169,z,ORANGE_CONCRETE);
            put(w,-17,170,z,POLISHED_BLACKSTONE_SLAB);
        }
        // A dark recess behind the beacons makes their native projected crystals readable.
        for (int x=-7; x<=1; x++) {
            boolean end = x == -7 || x == 1;
            put(w,x,169,43,POLISHED_DEEPSLATE);
            put(w,x,170,43,end ? ORANGE_CONCRETE : GRAY_CONCRETE);
            put(w,x,171,43,end ? WHITE_CONCRETE : GRAY_CONCRETE);
            put(w,x,172,43,SMOOTH_STONE_SLAB);
            put(w,x,172,42,end ? ORANGE_CONCRETE : SMOOTH_QUARTZ_SLAB);
            if (end) {
                put(w,x,169,42,POLISHED_DEEPSLATE);
                put(w,x,170,42,WHITE_CONCRETE);
                put(w,x,171,42,SEA_LANTERN);
            } else if (x % 2 != 0) put(w,x,169,39,SMOOTH_STONE_SLAB);
        }
        installed = w;
        resets = 0;
    }

    /** Call at ServerTickEvent.Post. A relay's onLoad schedules a route refresh for the next tick. */
    static void keep(ServerLevel w) {
        if (installed == null) return;
        require(w == installed && w.getServer().isSameThread(),"fixture thread");
        for (var s : STANDS) if (s.role >= 0) {
            var actual = w.getBlockState(s.at());
            var expected = s.expected();
            require(actual.is(expected.getBlock()),"missing relay " + s);
            if (actual != expected) {
                require(w.setBlock(s.at(),expected,Block.UPDATE_CLIENTS),"role " + s.role);
                resets++;
            }
        }
    }

    private static BlockState verify(Level level, Stand s) {
        require(level.hasChunkAt(s.at()),"unloaded " + s);
        var state = level.getBlockState(s.at());
        require(state == s.expected(),"wrong state " + s + " saw " + state);
        var be = level.getBlockEntity(s.at());
        require(be != null && !be.isRemoved() && be.getBlockState() == state
                && s.id().equals(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType())),"missing device " + s);
        require(level.isEmptyBlock(s.at().above()),"obstructed " + s);
        return state;
    }

    private static final BlockPos SHIELD = new BlockPos(-11,170,41);

    static void switchAt(ServerLevel w,String shot) {
        require(w == installed && w.getServer().isSameThread(),"outside the front test");
        if (shot.equals("front-energized")) {
            var port = w.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,
                    SHIELD, Direction.DOWN);
            require(port != null && port.getEnergyStored()==0 && port.receiveEnergy(200000,false)==200000,
                    "shield refused supply");
            verifyPower(w,shot);
        } else if (shot.equals("front-isolated")) {
            require(w.getBlockState(SHIELD.below()).is(POLISHED_DEEPSLATE) &&
                    w.setBlock(SHIELD.below(), REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL),
                    "missing switch plinth");
            verifyPower(w,shot);
        }
    }

    static void verifyPower(Level level,String shot) {
        if (!Set.of("front-shield","front-energized","front-isolated").contains(shot)) return;
        require(level.getBlockEntity(SHIELD) instanceof net.neoforged.neoforge.energy.IEnergyStorage port
                && port.getEnergyStored()==(shot.equals("front-shield")?0:200000)
                && level.hasNeighborSignal(SHIELD)==shot.equals("front-isolated"), "energy sync "+shot);
    }

    static String inspectServer(ServerLevel w) {
        require(w == installed && w.getServer().isSameThread(),"missing test site");
        for (var s : STANDS) verify(w,s);
        verifyPower(w,"front-isolated");
        return "Frontier display: 200000 FE and redstone stop, 4 defense blocks and relay roles 0..3, " + resets
            + " display role corrections. No raid or combat simulation.";
    }

    // Compare baked geometry without texture, colour, model identity, winding or quad order.
    private record Face(Direction normal, int a, int b, int c, int d) {}
    private static int coordinate(int value, String label) {
        float n = Float.intBitsToFloat(value);
        require(n >= -.0001f && n <= 1.0001f,"out of bounds " + label);
        return Math.round(n*32);
    }
    private static Set<Face> mesh(Minecraft mc, BakedModel model, BlockState state, ModelData data, String label) {
        require(model != null && model != mc.getModelManager().getMissingModel(),"missing model " + label);
        require(model.getParticleIcon().contents().name().toString().startsWith(SKIN),"particle " + label);
        var shape = new HashSet<Face>();
        var random = RandomSource.create(17421);
        for (var face : new Direction[]{null,Direction.UP,Direction.DOWN,Direction.NORTH,
                                         Direction.EAST,Direction.SOUTH,Direction.WEST}) {
            random.setSeed(17421);
            for (var quad : model.getQuads(state,face,random,data,null)) {
                var texture = quad.getSprite().contents().name();
                require(texture.toString().startsWith(SKIN),"unexpected texture " + texture + " on " + label);
                int[] raw = quad.getVertices(), points = new int[4];
                int stride = raw.length/4;
                for (int i=0; i<4; i++) {
                    int off = i*stride;
                    int x = coordinate(raw[off],label), y = coordinate(raw[off+1],label), z = coordinate(raw[off+2],label);
                    if (label.equals("arc_sentry")) require(y<=18,"turret head baked into plinth");
                    if (label.equals("sentry_head")) require(y>=18,"head crosses the 9/16 mounting plane");
                    points[i] = (x<<12) | (y<<6) | z;
                }
                Arrays.sort(points);
                shape.add(new Face(quad.getDirection(),points[0],points[1],points[2],points[3]));
            }
        }
        require(!shape.isEmpty(),"empty mesh " + label);
        return shape;
    }

    static String inspect(Minecraft mc) {
        require(mc.level != null && "expansion".equals(System.getProperty("sencly.qa")),"wrong client session");
        var relayShapes = new HashSet<Set<Face>>();
        int worldFaces=0, itemFaces=0, headFaces=0;
        for (var s : STANDS) {
            var state = verify(mc.level,s);
            var be = mc.level.getBlockEntity(s.at());
            if (s.role>=0 || s.name.equals("arc_sentry") || s.name.equals("shield_generator"))
                require(mc.getBlockEntityRenderDispatcher().getRenderer(be)!=null,"missing renderer " + s);
            var model = mc.getBlockRenderer().getBlockModel(state);
            var data = model.getModelData(mc.level,s.at(),state,ModelData.EMPTY);
            var expected = mesh(mc,model,state,data,s.name);
            worldFaces += expected.size();
            if (s.role>=0) {
                require(relayShapes.add(expected),"relay has duplicate geometry " + s.role);
                if (s.role>0) continue;
            }
            if (s.name.equals("arc_sentry")) {
                var key = new ModelResourceLocation(ResourceLocation.parse(MOD+":block/sentry_head"),"standalone");
                var head = mc.getModelManager().getModel(key);
                var top = mesh(mc,head,state,ModelData.EMPTY,"sentry_head");
                headFaces = top.size();
                expected.addAll(top);
            }
            var stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(s.id()).orElseThrow());
            var held = mc.getItemRenderer().getModel(stack,mc.level,mc.player,0);
            var shape = mesh(mc,held,null,ModelData.EMPTY,"item/" + s.name);
            require(shape.equals(expected),"item differs from placed model " + s.name);
            itemFaces += shape.size();
        }
        require(relayShapes.size()==4 && headFaces>0,"incomplete frontier display");
        return "Frontier meshes: " + worldFaces + " faces across 8 blocks, " + headFaces
            + " separate sentry-head faces, " + itemFaces + " across 5 items. Four distinct relay meshes.";
    }
}
