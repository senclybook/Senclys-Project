package plan.sencly;

import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.world.item.crafting.*;

/** Dedicated registry bucket. Never exposed to a crafting grid or vanilla crafter. */
public final class AssemblyRecipe extends ShapedRecipe {
    public static final RecipeType<CraftingRecipe> TYPE = new RecipeType<>() {
        public String toString() { return "sencly:assembly"; }
    };
    private final int duration;
    private final String research;
    private AssemblyRecipe(ShapedRecipe base, int ticks, String research) {
        super(base.getGroup(), base.category(), base.pattern, base.getResultItem(null), false);
        if (getWidth()!=2 || getHeight()!=2 || getIngredients().stream().anyMatch(i -> i.isEmpty())
                || ticks < 1 || ticks > 800) throw new IllegalArgumentException("Invalid assembly recipe");
        if (!research.isEmpty() && !plan.sencly.research.ResearchTree.NODES.containsKey(research))
            throw new IllegalArgumentException("Unknown assembly research "+research);
        this.research=research;
        duration = ticks;
    }
    public String requiredResearch() { return research; }
    public int ticks() { return duration; }
    @Override public RecipeType<?> getType() { return TYPE; }
    @Override public RecipeSerializer<?> getSerializer() { return SERIALIZER; }
    public static final RecipeSerializer<AssemblyRecipe> SERIALIZER = new RecipeSerializer<>() {
        private final MapCodec<AssemblyRecipe> codec = RecordCodecBuilder.mapCodec(instance -> instance.group(
            SHAPED_RECIPE.codec().forGetter((AssemblyRecipe r) -> r),
            Codec.INT.fieldOf("ticks").forGetter(AssemblyRecipe::ticks),
            Codec.STRING.optionalFieldOf("requires","").forGetter(AssemblyRecipe::requiredResearch)
        ).apply(instance, AssemblyRecipe::new));
        private final StreamCodec<RegistryFriendlyByteBuf,AssemblyRecipe> stream = StreamCodec.composite(
            SHAPED_RECIPE.streamCodec(), r -> r, ByteBufCodecs.VAR_INT, AssemblyRecipe::ticks,
            ByteBufCodecs.STRING_UTF8, AssemblyRecipe::requiredResearch, AssemblyRecipe::new);
        @Override public MapCodec<AssemblyRecipe> codec() { return codec; }
        @Override public StreamCodec<RegistryFriendlyByteBuf,AssemblyRecipe> streamCodec() { return stream; }
    };
}
