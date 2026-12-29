package plan.sencly;

import java.util.*;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import plan.sencly.research.ResearchTree;

/** Data-pack production order. Pressure and temperature are game controls in whole bar and kelvin. */
public record ProcessRecipe(String station,String requires,List<ItemStack> inputs,List<ItemStack> products,
        List<FluidStack> feeds,List<FluidStack> discharges,ItemStack catalyst,int life,int stages,
        int ticks,int rate,Window window,String deposit,boolean requiresSelection,String launch,
        Map<Item,Ingredient> alternatives,ProcessSeries.Model profile) implements Recipe<RecipeInput> {
    // Runtime projections keep their original commissioning rule, even when they share a controller.
    ProcessRecipe on(ProcessSeries.Model tool){
        return new ProcessRecipe(tool.machine(),requires,inputs,products,feeds,discharges,catalyst,life,stages,
            ticks,rate,window,deposit,requiresSelection||tool.additional(),launch,alternatives,tool);
    }
    boolean dock(){return profile!=null?profile.source().equals("shipyard"):ProcessSeries.dock(station);}
    boolean equipment(){return profile!=null?profile.source().equals("equipment_bench"):station.equals("equipment_bench");}
    boolean needsProof(){
        return profile!=null&&profile.needsProof();
    }
    Component gateHint(ProcessPlant.Gate lock){
        if(lock==ProcessPlant.Gate.PROOF&&needsProof())return proofHint();
        String tech=switch(lock){
            case MACHINE -> plan.sencly.research.ProcessAccess.minimum(station);
            case RESEARCH -> requires;
            case SOURCE -> profile==null?"":plan.sencly.research.ProcessAccess.minimum(profile.source());
            case OPERATION -> profile==null?"":profile.gate();
            default -> "";
        };
        if(tech.isEmpty())return Component.translatable("plant.sencly.state.locked");
        return Component.translatable("message.sencly.gate",Component.translatable("research.sencly."+tech));
    }
    Component proofHint(){
        if(profile.requiresLine())return Component.translatable("plant.sencly.commission",
            profile.stages(),Component.translatable("block.sencly."+profile.source()));
        return Component.translatable("plant.sencly.proof_"+profile.source());
    }
    public ProcessRecipe(String station,String requires,List<ItemStack> inputs,List<ItemStack> products,
            List<FluidStack> feeds,List<FluidStack> discharges,ItemStack catalyst,int life,int stages,
            int ticks,int rate,Window window,String deposit,boolean requiresSelection,Map<Item,Ingredient> alternatives) {
        this(station,requires,inputs,products,feeds,discharges,catalyst,life,stages,ticks,rate,window,
            deposit,requiresSelection,"",alternatives,null);
    }
    public ProcessRecipe(String station,String requires,List<ItemStack> inputs,List<ItemStack> products,
            List<FluidStack> feeds,List<FluidStack> discharges,ItemStack catalyst,int life,int stages,
            int ticks,int rate,Window window,String deposit,boolean requiresSelection,String launch) {
        this(station,requires,inputs,products,feeds,discharges,catalyst,life,stages,ticks,rate,window,
            deposit,requiresSelection,launch,Map.of(),null);
    }
    // Only derived assembly and smelting orders carry tag choices. Networked process recipes use exact stacks.
    public ProcessRecipe(String station,String requires,List<ItemStack> inputs,List<ItemStack> products,
            List<FluidStack> feeds,List<FluidStack> discharges,ItemStack catalyst,int life,int stages,
            int ticks,int rate,Window window,String deposit,boolean requiresSelection) {
        this(station,requires,inputs,products,feeds,discharges,catalyst,life,stages,ticks,rate,window,
            deposit,requiresSelection,"",Map.of(),null);
    }
    public boolean matchesInput(ItemStack need,ItemStack offered) {
        var options=alternatives.get(need.getItem());
        return options!=null?options.test(offered):offered.is(need.getItem());
    }
    public record Window(int minK,int maxK,int minBar,int maxBar) {
        static final Window AMBIENT=new Window(273,350,1,4);
        static final Codec<Window> CODEC=RecordCodecBuilder.create(i->i.group(
            Codec.intRange(1,20000).fieldOf("min_k").forGetter(Window::minK),
            Codec.intRange(1,20000).fieldOf("max_k").forGetter(Window::maxK),
            Codec.intRange(1,500).fieldOf("min_bar").forGetter(Window::minBar),
            Codec.intRange(1,500).fieldOf("max_bar").forGetter(Window::maxBar)).apply(i,Window::new));
        public Window{
            if(minK>maxK||minBar>maxBar)throw new IllegalArgumentException("Inverted operating range");
        }
        public boolean heat(int k){return k>=minK&&k<=maxK;}
        public boolean pressure(int bar){return bar>=minBar&&bar<=maxBar;}
        public int aimK(){return Math.clamp(298,minK,maxK);}
        public int aimBar(){return minBar;}
    }
    public static final RecipeType<ProcessRecipe> TYPE=new RecipeType<>(){
        @Override public String toString(){return "sencly:process";}
    };
    public static final RecipeSerializer<ProcessRecipe> SERIALIZER=new RecipeSerializer<>(){
        private final MapCodec<ProcessRecipe> codec=RecordCodecBuilder.mapCodec(i->i.group(
            Codec.STRING.fieldOf("station").forGetter(ProcessRecipe::station),
            Codec.STRING.optionalFieldOf("requires","").forGetter(ProcessRecipe::requires),
            ItemStack.CODEC.listOf().optionalFieldOf("inputs",List.of()).forGetter(ProcessRecipe::inputs),
            ItemStack.CODEC.listOf().optionalFieldOf("products",List.of()).forGetter(ProcessRecipe::products),
            FluidStack.CODEC.listOf().optionalFieldOf("feeds",List.of()).forGetter(ProcessRecipe::feeds),
            FluidStack.CODEC.listOf().optionalFieldOf("discharges",List.of()).forGetter(ProcessRecipe::discharges),
            ItemStack.CODEC.optionalFieldOf("catalyst",ItemStack.EMPTY).forGetter(ProcessRecipe::catalyst),
            Codec.intRange(0,10000).optionalFieldOf("life",0).forGetter(ProcessRecipe::life),
            Codec.intRange(1,4).optionalFieldOf("stages",1).forGetter(ProcessRecipe::stages),
            Codec.intRange(1,24000).fieldOf("ticks").forGetter(ProcessRecipe::ticks),
            Codec.intRange(1,64000).fieldOf("rate").forGetter(ProcessRecipe::rate),
            Window.CODEC.optionalFieldOf("window",Window.AMBIENT).forGetter(ProcessRecipe::window),
            Codec.STRING.optionalFieldOf("deposit","").forGetter(ProcessRecipe::deposit),
            Codec.BOOL.optionalFieldOf("requires_selection",false).forGetter(ProcessRecipe::requiresSelection),
            Codec.STRING.optionalFieldOf("launch","").forGetter(ProcessRecipe::launch)
        ).apply(i,ProcessRecipe::new));
        private final StreamCodec<RegistryFriendlyByteBuf,ProcessRecipe> stream=ByteBufCodecs.fromCodecWithRegistries(codec.codec());
        @Override public MapCodec<ProcessRecipe> codec(){return codec;}
        @Override public StreamCodec<RegistryFriendlyByteBuf,ProcessRecipe> streamCodec(){return stream;}
    };
    public ProcessRecipe{
        if(!requires.isEmpty()&&!ResearchTree.NODES.containsKey(requires)
                ||!ProcessMachines.DEVICES.contains(station)||feeds.size()>4||discharges.size()>4
                ||inputs.size()>((ProcessSeries.dock(station)||station.equals("orbital_bench"))?24:8)||products.size()>4
                ||inputs.isEmpty()&&feeds.isEmpty()&&deposit.isEmpty()
                ||products.isEmpty()&&discharges.isEmpty()&&launch.isEmpty()&&!ProcessSeries.generator(station)
                ||!launch.isEmpty()&&(!station.equals("shipyard")||!launch.equals(Shipyard.VESSEL)
                    ||!products.isEmpty()||!discharges.isEmpty()||!deposit.isEmpty()||life!=0
                    ||!requires.equals("interstellar_flight")||inputs.size()!=24||catalyst.isEmpty())
                ||life>0&&catalyst.isEmpty()||!catalyst.isEmpty()&&catalyst.getCount()!=1)
            throw new IllegalArgumentException("Invalid process "+station+" / "+requires);
        HashSet<Item> used=new HashSet<>();
        for(ItemStack item:inputs)if(item.isEmpty()||item.getCount()>item.getMaxStackSize()
                ||!used.add(item.getItem())||item.is(catalyst.getItem()))throw new IllegalArgumentException("Invalid allocation for "+item);
        for(ItemStack item:products)if(item.isEmpty()||item.getCount()>item.getMaxStackSize())
            throw new IllegalArgumentException("Invalid product "+item);
        for(var fluids:List.of(feeds,discharges)){
            var distinct=new HashSet<net.minecraft.world.level.material.Fluid>();
            for(var f:fluids)if(f.isEmpty()||f.getAmount()>16000||!distinct.add(f.getFluid()))
                throw new IllegalArgumentException("Invalid fluid "+f);
        }
        inputs=inputs.stream().map(ItemStack::copy).toList();products=products.stream().map(ItemStack::copy).toList();
        feeds=feeds.stream().map(FluidStack::copy).toList();discharges=discharges.stream().map(FluidStack::copy).toList();
        catalyst=catalyst.copy();alternatives=Map.copyOf(alternatives);
    }
    public boolean accepts(ItemStack stack){
        if(stack.isEmpty())return false;
        if(!catalyst.isEmpty()&&stack.is(catalyst.getItem()))return true;
        for(var in:inputs)if(matchesInput(in,stack))return true;
        return false;
    }
    public boolean accepts(FluidStack stack){
        for(var f:feeds)if(FluidStack.isSameFluidSameComponents(f,stack))return true;
        return false;
    }
    public boolean generator(){return ProcessSeries.generator(station);}
    @Override public NonNullList<Ingredient> getIngredients(){
        var list=NonNullList.<Ingredient>create();
        for(var stack:inputs)list.add(alternatives.getOrDefault(stack.getItem(),Ingredient.of(stack)));
        if(!catalyst.isEmpty())list.add(Ingredient.of(catalyst));
        return list;
    }
    @Override public boolean isIncomplete(){return false;}
    @Override public boolean matches(RecipeInput i,Level l){return false;}
    @Override public boolean canCraftInDimensions(int w,int h){return false;}
    @Override public boolean isSpecial(){return true;}
    @Override public ItemStack assemble(RecipeInput i,HolderLookup.Provider ctx){return getResultItem(ctx);}
    @Override public ItemStack getResultItem(HolderLookup.Provider ctx){
        return !products.isEmpty()?products.getFirst().copy():discharges.isEmpty()?ItemStack.EMPTY:
            ProcessFluids.container(discharges.getFirst().copyWithAmount(Math.min(4000,discharges.getFirst().getAmount())));
    }
    @Override public RecipeSerializer<?> getSerializer(){return SERIALIZER;}
    @Override public RecipeType<?> getType(){return TYPE;}
}
