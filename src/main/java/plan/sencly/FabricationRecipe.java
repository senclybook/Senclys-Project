package plan.sencly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import plan.sencly.research.ResearchTree;

/** A counted, server-synchronised process. Only a formed, powered controller can commit a batch. */
public record FabricationRecipe(String station,String requires,List<ItemStack> inputs,ItemStack result,
                                int ticks,int rate,boolean hot) implements Recipe<RecipeInput> {
    public static final RecipeType<FabricationRecipe> TYPE=new RecipeType<>() {
        @Override public String toString() { return "sencly:fabrication"; }
    };
    public FabricationRecipe {
        if (!List.of("induction_furnace","lithography_array","orbital_line").contains(station)
            || !ResearchTree.NODES.containsKey(requires) || inputs.isEmpty() || inputs.size()>8
            || result.isEmpty() || result.getCount()>result.getMaxStackSize()
            || ticks<1 || ticks>2400 || rate<1 || rate>64000 || hot && !station.equals("induction_furnace"))
            throw new IllegalArgumentException("Invalid fabrication spec: "+station+" / "+requires);
        var seen=new HashSet<net.minecraft.world.item.Item>();
        for (var in:inputs) {
            if (in.isEmpty() || !seen.add(in.getItem()) || in.getCount()>in.getMaxStackSize() || in.is(result.getItem()))
                throw new IllegalArgumentException("Duplicate, recursive or invalid input "+in);
        }
        inputs=inputs.stream().map(ItemStack::copy).toList();
        result=result.copy();
    }
    /** Heavy frames must pass through several actual gantries, even when running a single batch. */
    public int sections(){
        if(!station.equals("orbital_line"))return 1;
        return rate>=32000?4:rate>=16000?3:rate>8000?2:1;
    }
    public static final RecipeSerializer<FabricationRecipe> SERIALIZER=new RecipeSerializer<>() {
        private final MapCodec<FabricationRecipe> codec=RecordCodecBuilder.mapCodec(i->i.group(
            Codec.STRING.fieldOf("station").forGetter(FabricationRecipe::station),
            Codec.STRING.fieldOf("requires").forGetter(FabricationRecipe::requires),
            ItemStack.CODEC.listOf().fieldOf("inputs").forGetter(FabricationRecipe::inputs),
            ItemStack.CODEC.fieldOf("result").forGetter(FabricationRecipe::result),
            Codec.intRange(1,2400).fieldOf("ticks").forGetter(FabricationRecipe::ticks),
            Codec.intRange(1,64000).fieldOf("rate").forGetter(FabricationRecipe::rate),
            Codec.BOOL.optionalFieldOf("hot",false).forGetter(FabricationRecipe::hot)
        ).apply(i,FabricationRecipe::new));
        private final StreamCodec<RegistryFriendlyByteBuf,FabricationRecipe> stream=StreamCodec.of(
            (b,r)->{
                b.writeUtf(r.station,64); b.writeUtf(r.requires,64);
                b.writeByte(r.inputs.size());
                for (var in:r.inputs) ItemStack.STREAM_CODEC.encode(b,in);
                ItemStack.STREAM_CODEC.encode(b,r.result);
                b.writeVarInt(r.ticks); b.writeVarInt(r.rate); b.writeBoolean(r.hot);
            }, b->{
                var machine=b.readUtf(64);
                var gate=b.readUtf(64);
                int n=b.readUnsignedByte();
                if (n<1 || n>8) throw new IllegalArgumentException("Input count "+n);
                var inputs=new java.util.ArrayList<ItemStack>(n);
                for (int i=0;i<n;i++) inputs.add(ItemStack.STREAM_CODEC.decode(b));
                return new FabricationRecipe(machine,gate,inputs,ItemStack.STREAM_CODEC.decode(b),b.readVarInt(),b.readVarInt(),b.readBoolean());
            });
        @Override public MapCodec<FabricationRecipe> codec() { return codec; }
        @Override public StreamCodec<RegistryFriendlyByteBuf,FabricationRecipe> streamCodec() { return stream; }
    };
    @Override public NonNullList<Ingredient> getIngredients() {
        NonNullList<Ingredient> list=NonNullList.create();
        for (var in:inputs) list.add(Ingredient.of(in));
        return list;
    }
    @Override public boolean matches(RecipeInput input,Level level) { return false; }
    @Override public boolean canCraftInDimensions(int w,int h) { return false; }
    @Override public boolean isSpecial() { return true; }
    @Override public ItemStack assemble(RecipeInput in,HolderLookup.Provider lookup) { return result.copy(); }
    @Override public ItemStack getResultItem(HolderLookup.Provider lookup) { return result.copy(); }
    @Override public RecipeSerializer<?> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<?> getType() { return TYPE; }
}
