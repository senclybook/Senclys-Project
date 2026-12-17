package plan.sencly.stellaris;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** One candidate chunk per sector. Only world generation can create a seam, never a player tick. */
final class TitaniumOutcrop extends Feature<NoneFeatureConfiguration> {
    private static final DeferredRegister<Feature<?>> FEATURES =
        DeferredRegister.create(Registries.FEATURE, "sencly_stellaris");
    private static final ResourceLocation DEPOSIT = ResourceLocation.parse("sencly:titanium_deposit");
    private static final int[][] VEIN = {{0,0}, {1,0}, {-1,0}, {1,1}, {-2,-1}, {-1,-1}};

    static void register(IEventBus bus) {
        FEATURES.register("titanium_outcrop", TitaniumOutcrop::new);
        FEATURES.register(bus);
    }

    private TitaniumOutcrop() { super(NoneFeatureConfiguration.CODEC); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        var world = ctx.level();
        String dimension = world.getLevel().dimension().location().toString();
        boolean mars = dimension.equals("stellaris:mars");
        if (!mars && !dimension.equals("stellaris:moon")) return false;

        int cx = ctx.origin().getX() >> 4, cz = ctx.origin().getZ() >> 4;
        int width = mars ? 2 : 3;
        var region = RandomSource.create(world.getSeed() ^ Mth.getSeed(
            Math.floorDiv(cx, width), width, Math.floorDiv(cz, width)));
        if (Math.floorMod(cx, width) != region.nextInt(width) ||
            Math.floorMod(cz, width) != region.nextInt(width)) return false;

        Block ore = BuiltInRegistries.BLOCK.getOptional(DEPOSIT).orElse(null);
        if (ore == null) return false;
        String host = mars ? "stellaris:mars_" : "stellaris:moon_";
        var sand = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(host + "sand")).orElse(null);
        var stone = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(host + "stone")).orElse(null);
        var random = ctx.random();
        for (int attempt = 0; attempt < 6; attempt++) {
            int x = (cx << 4) + 3 + random.nextInt(10);
            int z = (cz << 4) + 3 + random.nextInt(10);
            int y = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
            if (y <= world.getMinBuildHeight() || y + 1 >= world.getMaxBuildHeight()) continue;
            int sign = random.nextBoolean() ? 1 : -1;
            boolean swap = random.nextBoolean();
            int length = (mars ? 4 : 2) + random.nextInt(3);
            int placed = 0;
            for (int i = 0; i < length; i++) {
                int[] point = VEIN[i];
                int px = x + sign * point[swap ? 1 : 0], pz = z + point[swap ? 0 : 1];
                int h = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, px, pz) - 1;
                if (Math.abs(h - y) > 1 || h <= world.getMinBuildHeight() || h + 1 >= world.getMaxBuildHeight()) continue;
                var pos = new BlockPos(px, h, pz);
                var state = world.getBlockState(pos);
                if ((state.getBlock() != sand && state.getBlock() != stone)
                        || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                        || !world.isEmptyBlock(pos.above())) continue;
                if (world.setBlock(pos, ore.defaultBlockState(), Block.UPDATE_CLIENTS)) placed++;
            }
            if (placed > 0) return true;
        }
        return false;
    }
}
