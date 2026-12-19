package plan.sencly.research;

import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** Normal shaped JSON plus requires. Server checks both player grids and vanilla crafters. */
final class ResearchShaped extends ShapedRecipe {
    private final String requires;
    private ResearchShaped(ShapedRecipe base, String requires) {
        // 1.21.1 ShapedRecipe stores its result directly and ignores the lookup.
        super(base.getGroup(), base.category(), base.pattern, base.getResultItem(null), base.showNotification());
        if (!ResearchTree.NODES.containsKey(requires)) throw new IllegalArgumentException("Unknown research: " + requires);
        this.requires = requires;
    }

    @Override public boolean matches(CraftingInput input, Level level) {
        // Client recipe viewers may preview recipes. Only the server provides output slots.
        if(!super.matches(input,level)) return false;
        if(level.isClientSide) return true;
        String gate=ProcessAccess.minimum(net.minecraft.core.registries.BuiltInRegistries.ITEM
            .getKey(getResultItem(level.registryAccess()).getItem()).toString());
        return Research.matchesOwner(level,input,requires)
            && (gate.isEmpty() || gate.equals(requires) || Research.matchesOwner(level,input,gate));
    }
    String requiredResearch() { return requires; }

    boolean matchesAuthorizedInput(CraftingInput input, Level level) { return super.matches(input, level); }

    @Override public RecipeSerializer<?> getSerializer() { return SERIALIZER; }

    static final RecipeSerializer<ResearchShaped> SERIALIZER = new RecipeSerializer<>() {
        private final MapCodec<ResearchShaped> codec = RecordCodecBuilder.mapCodec(instance -> instance.group(
            SHAPED_RECIPE.codec().forGetter((ResearchShaped r) -> r),
            Codec.STRING.fieldOf("requires").forGetter((ResearchShaped r) -> r.requires)
        ).apply(instance, ResearchShaped::new));
        private final StreamCodec<RegistryFriendlyByteBuf,ResearchShaped> stream = StreamCodec.composite(
            SHAPED_RECIPE.streamCodec(), r -> r, ByteBufCodecs.STRING_UTF8, r -> r.requires, ResearchShaped::new);
        @Override public MapCodec<ResearchShaped> codec() { return codec; }
        @Override public StreamCodec<RegistryFriendlyByteBuf,ResearchShaped> streamCodec() { return stream; }
    };
}
