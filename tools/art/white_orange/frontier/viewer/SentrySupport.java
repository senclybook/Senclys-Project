package plan.senclydocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/** Render two rails between the existing belt bed and a real alarm during chunk compilation. */
@EventBusSubscriber(modid = FreightFinish.ID, value = Dist.CLIENT)
public final class SentrySupport {
    private static final ModelProperty<Boolean> MOUNTED = new ModelProperty<>();
    private static final Map<String, String> TRACKS = Map.of(
        "belt", "rubber", "timing_belt", "clocked", "maglev_belt", "levitation");
    private static final ModelResourceLocation ALONG_X = frame("along_x");
    private static final ModelResourceLocation ALONG_Z = frame("along_z");

    private static ModelResourceLocation frame(String name) {
        return ModelResourceLocation.standalone(
            ResourceLocation.fromNamespaceAndPath(FreightFinish.ID, "block/sentry/" + name));
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        event.register(ALONG_X);
        event.register(ALONG_Z);
    }

    private static boolean fieldkit(BakedModel model, BlockState state, String tread) {
        // Inspect the actual unculled top at bake time, once per facing after each pack reload.
        var sprite = ResourceLocation.fromNamespaceAndPath("sencly", "block/fieldkit/" + tread);
        for (var q : model.getQuads(state, null, RandomSource.create(0L), ModelData.EMPTY, null)) {
            if (q.getDirection() == Direction.UP && sprite.equals(q.getSprite().contents().name())) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getModels();
        var alarm = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("sencly:jam_alarm")).orElse(null);
        if (alarm == null) return;
        for (var entry : TRACKS.entrySet()) {
            var id = ResourceLocation.fromNamespaceAndPath("sencly", entry.getKey());
            var belt = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
            if (belt == null) continue;
            // State keys exclude the inventory model, which must never carry support hardware.
            for (var state : belt.getStateDefinition().getPossibleStates()) {
                if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) continue;
                var key = BlockModelShaper.stateToModelLocation(id, state);
                var original = models.get(key);
                if (original == null || original instanceof Track || !fieldkit(original, state, entry.getValue())) continue;
                var axis = state.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis();
                var bracket = models.get(axis == Direction.Axis.X ? ALONG_X : ALONG_Z);
                if (bracket != null) models.put(key, new Track(original, belt, alarm, bracket));
            }
        }
    }

    private static final class Track extends BakedModelWrapper<BakedModel> {
        private final Block belt, alarm;
        private final BakedModel bracket;

        Track(BakedModel original, Block belt, Block alarm, BakedModel bracket) {
            super(original);
            this.belt = belt;
            this.alarm = alarm;
            this.bracket = bracket;
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            var base = super.getModelData(level, pos, state, data);
            boolean mounted = state.is(belt) && level.getBlockState(pos.above()).is(alarm);
            if (!mounted && !base.has(MOUNTED)) return base;
            return base.derive().with(MOUNTED, mounted).build();
        }

        private boolean attached(BlockState state, ModelData data) {
            return state != null && state.is(belt) && Boolean.TRUE.equals(data.get(MOUNTED));
        }

        @Override
        public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
            var normal = super.getRenderTypes(state, rand, data);
            if (!attached(state, data) || normal.contains(RenderType.cutoutMipped())) return normal;
            return ChunkRenderTypeSet.union(normal, bracket.getRenderTypes(state, rand, ModelData.EMPTY));
        }

        @Override
        public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand,
                                        ModelData data, RenderType layer) {
            var original = super.getQuads(state, side, rand, data, layer);
            if (!attached(state, data) || (layer != null && layer != RenderType.cutoutMipped())) return original;
            var extra = bracket.getQuads(state, side, rand, ModelData.EMPTY, layer);
            if (extra.isEmpty()) return original;
            if (original.isEmpty()) return extra;
            var combined = new ArrayList<BakedQuad>(original.size() + extra.size());
            combined.addAll(original);
            combined.addAll(extra);
            return combined;
        }
    }
}
