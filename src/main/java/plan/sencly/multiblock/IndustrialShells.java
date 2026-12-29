package plan.sencly.multiblock;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.*;
import net.neoforged.neoforge.event.level.ChunkEvent;
import plan.sencly.multiblock.MultiblockBlueprint.Pos;

/** Client-only finishing pass. Plates live in the normal chunk mesh, never in a per-frame renderer. */
@EventBusSubscriber(modid = "sencly", value = Dist.CLIENT)
public final class IndustrialShells {
    private static final ShellCatalog CATALOG = ShellCatalog.read();
    private static final ModelProperty<ShellMeshes.Mesh> FINISH = new ModelProperty<>();
    private static final ModelProperty<Boolean> LATCHED = new ModelProperty<>();
    private static final ModelResourceLocation CLIPS = ModelResourceLocation.standalone(
        ResourceLocation.fromNamespaceAndPath("sencly", "block/socket_clips"));
    private static final ChunkRenderTypeSet LAYER = ChunkRenderTypeSet.of(RenderType.cutoutMipped());
    private static final Direction[] OUT = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP};
    private static final Map<String, List<ShellLayout>> PLANS = new HashMap<>();
    private static final Set<String> SOCKETS = new HashSet<>();
    static {
        for (var bp : MultiblockBlueprint.ALL) {
            if (CATALOG.layouts().keySet().stream().anyMatch(k -> k.site().equals(bp.path())))
                PLANS.put(bp.controllerId(), ShellLayout.plans(bp));
        }
        for (var variants : PLANS.values()) for (var plan : variants) {
            for (var port : plan.ports) SOCKETS.addAll(port.options());
        }
    }

    private static final Map<Block, String> NAMES = new ConcurrentHashMap<>();
    private static final Set<Long> discovered = ConcurrentHashMap.newKeySet();
    private static final Map<Long, Site> sites = new HashMap<>();
    private static volatile Long2ObjectOpenHashMap<Finish> view = new Long2ObjectOpenHashMap<>();
    private static ClientLevel world;
    private static int ticks;

    private static final class Site {
        final Set<Long> sections = new HashSet<>(), lights = new HashSet<>();
        ShellLayout.Match match;
        int turn;
        Block unfinished;
        long nextFlash;
        volatile boolean working;
    }

    private sealed interface Finish { Site site(); }
    private record Skin(Site site, Block block, int turn, Direction normal, ShellCatalog.Panel panel) implements Finish {}
    private record Latch(Site site) implements Finish {}

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        event.register(CLIPS);
    }

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var meshes = new ShellMeshes(CATALOG, event);
        var parts = Set.copyOf(CATALOG.parts());
        var clips = event.getModels().get(CLIPS).getQuads(null, null, RandomSource.create(), ModelData.EMPTY, null);
        event.getModels().replaceAll((key, base) -> {
            if (key.variant().equals("inventory")) return base;
            String id = key.id().toString();
            if (SOCKETS.contains(id)) return new Socket(base, clips);
            boolean controller = PLANS.containsKey(id);
            return controller || parts.contains(id) ? new Casing(base, meshes, controller) : base;
        });
    }

    /** Attach to the existing port. Never replace its face, grade, flow arrows or item model. */
    private static final class Socket extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> clips;

        Socket(BakedModel base, List<BakedQuad> clips) {
            super(base);
            this.clips = clips;
        }

        @Override public ModelData getModelData(BlockAndTintGetter level, BlockPos at, BlockState state, ModelData data) {
            var original = super.getModelData(level, at, state, data);
            return view.get(at.asLong()) instanceof Latch ? original.derive().with(LATCHED, true).build() : original;
        }

        @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random,
                                                  ModelData data, RenderType layer) {
            var base = super.getQuads(state, side, random, data, layer);
            if (side != null || !data.has(LATCHED)) return base;
            var joined = new ArrayList<BakedQuad>(base.size() + clips.size());
            joined.addAll(base);
            joined.addAll(clips);
            return joined;
        }
    }

    private static final class Casing extends BakedModelWrapper<BakedModel> {
        private final ShellMeshes meshes;
        private final boolean controller;

        Casing(BakedModel base, ShellMeshes meshes, boolean controller) {
            super(base);
            this.meshes = meshes;
            this.controller = controller;
        }

        @Override public ModelData getModelData(BlockAndTintGetter level, BlockPos at, BlockState state, ModelData data) {
            var original = super.getModelData(level, at, state, data);
            if (controller) {
                discovered.add(at.asLong());
                return original;
            }
            if (!(view.get(at.asLong()) instanceof Skin skin) || !state.is(skin.block)) return original;
            // Retract projecting hardware next to cables, pipes, walls or a neighbouring factory.
            boolean open = !skin.panel.extendsOutward() || level.getBlockState(at.relative(skin.normal)).isAir();
            int index = skin.panel.mesh(skin.site.working, open);
            var mesh = meshes.get(index, skin.turn);
            return original == ModelData.EMPTY ? ModelData.of(FINISH, mesh) : original.derive().with(FINISH, mesh).build();
        }

        @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random,
                                                  ModelData data, RenderType layer) {
            var mesh = data.get(FINISH);
            return mesh == null ? super.getQuads(state, side, random, data, layer) : mesh.quads(side);
        }

        @Override public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
            return data.has(FINISH) ? LAYER : super.getRenderTypes(state, random, data);
        }
    }

    private static String id(BlockState state) {
        return NAMES.computeIfAbsent(state.getBlock(), block -> BuiltInRegistries.BLOCK.getKey(block).toString());
    }

    @SubscribeEvent
    public static void load(ChunkEvent.Load event) {
        if (event.getChunk() instanceof LevelChunk chunk && chunk.getLevel() instanceof ClientLevel) {
            for (var be : chunk.getBlockEntities().values()) {
                if (PLANS.containsKey(id(be.getBlockState()))) discovered.add(be.getBlockPos().asLong());
            }
        }
    }

    static BlockPos offset(BlockPos origin, Pos p, int turn) {
        return switch (turn) {
            case 0 -> origin.offset(p.x(), p.y(), p.z());
            case 1 -> origin.offset(-p.z(), p.y(), p.x());
            case 2 -> origin.offset(-p.x(), p.y(), -p.z());
            default -> origin.offset(p.z(), p.y(), -p.x());
        };
    }

    private static boolean loaded(ClientLevel level, BlockPos at, ShellLayout plan, int turn) {
        var a = offset(at, plan.min, turn);
        var b = offset(at, plan.max, turn);
        return level.hasChunksAt(new BlockPos(Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ())),
            new BlockPos(Math.max(a.getX(), b.getX()), b.getY(), Math.max(a.getZ(), b.getZ())));
    }

    private static boolean flag(BlockState state, String name) {
        var property = state.getBlock().getStateDefinition().getProperty(name);
        return property != null && Boolean.TRUE.equals(state.getValue(property));
    }

    private static void bind(Long2ObjectOpenHashMap<Finish> next, BlockPos at, Site site) {
        var latch = new Latch(site);
        for (var socket : site.match.plan().ports) {
            var pos = offset(at, socket.local(), site.turn);
            site.sections.add(SectionPos.asLong(pos));
            next.put(pos.asLong(), latch);
        }
        for (var panel : CATALOG.layouts().getOrDefault(site.match.key(), List.of())) {
            var pos = offset(at, panel.local(), site.turn);
            long section = SectionPos.asLong(pos);
            site.sections.add(section);
            if (panel.animated()) site.lights.add(section);
            var normal = panel.normal() == 4 ? Direction.UP : OUT[(panel.normal() + site.turn) & 3];
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(panel.block()));
            next.put(pos.asLong(), new Skin(site, block, site.turn, normal, panel));
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        world = null;
        sites.clear();
        discovered.clear();
        ShellSweep.clear();
        view = new Long2ObjectOpenHashMap<>();
        ticks = 0;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        ShellSweep.render(event);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (world != level) {
            world = level;
            sites.clear();
            ShellSweep.clear();
            view = new Long2ObjectOpenHashMap<>();
            if (level == null) discovered.clear();
            ticks = 0;
        }
        if (level == null || ++ticks % 5 != 0) return;
        long now = level.getGameTime();
        ShellSweep.expire(now);
        for (var key : discovered) {
            discovered.remove(key);
            sites.computeIfAbsent(key, pos -> new Site());
        }
        if (sites.isEmpty()) return;
        var dirty = new HashSet<Long>();
        var changed = new HashMap<Site, BlockPos>();
        var it = sites.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var at = BlockPos.of(entry.getKey());
            var site = entry.getValue();
            var state = level.hasChunkAt(at) ? level.getBlockState(at) : null;
            var plans = state == null ? null : PLANS.get(id(state));
            if (plans == null) it.remove();

            boolean formed = plans != null && flag(state, "formed");
            boolean running = formed && flag(state, "working");
            Direction front = formed ? state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.NORTH)
                                     : Direction.NORTH;
            if (plans != null && plans.getFirst().design == MultiblockBlueprint.ARTIFICIAL_STAR
                    && level.getBlockEntity(at) instanceof MultiblockHost star && star.multiblockItems() != null) {
                formed = true;
                front = Direction.valueOf(star.preferredFacing().name());
                // Energy left in the generator's buffer must not light the containment ring.
                running = ((net.minecraft.world.level.block.entity.BlockEntity) star)
                    .getUpdateTag(level.registryAccess()).getBoolean("CoreGenerating");
            }
            int turn = switch (front) { case EAST -> 1; case SOUTH -> 2; case WEST -> 3; default -> 0; };
            var match = formed ? ShellLayout.select(plans, plan -> loaded(level, at, plan, turn),
                p -> id(level.getBlockState(offset(at, p, turn))), turn == site.turn ? site.match : null) : null;
            if (match != site.match) {
                ShellSweep.cancel(at);
                if (match != null && state.getBlock() == site.unfinished && now >= site.nextFlash) {
                    ShellSweep.begin(at, match.plan(), turn, now);
                    site.nextFlash = now + 30;
                }
                dirty.addAll(site.sections);
                site.sections.clear();
                site.lights.clear();
                site.match = match;
                site.turn = turn;
                changed.put(site, at);
            } else if (site.working != running) {
                dirty.addAll(site.lights);
            }
            // A loaded, already complete site never arms the transition.
            if (!formed && plans != null) site.unfinished = state.getBlock();
            if (match != null) site.unfinished = null;
            site.working = running;
        }
        if (!changed.isEmpty()) {
            // Never mutate a snapshot held by a section worker.
            var next = new Long2ObjectOpenHashMap<>(view);
            next.values().removeIf(cell -> changed.containsKey(cell.site()));
            changed.forEach((site, at) -> {
                if (site.match != null) bind(next, at, site);
                dirty.addAll(site.sections);
            });
            view = next;
        }
        for (long s : dirty) mc.levelRenderer.setSectionDirty(SectionPos.x(s), SectionPos.y(s), SectionPos.z(s));
    }
}
