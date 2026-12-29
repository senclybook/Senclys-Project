package plan.sencly;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** Read the same registered serializers as the live manifest audit. No optional-mod class linkage. */
final class WorkshopImports {
    private WorkshopImports(){}
    private static final ResourceLocation FOUNDRY=ResourceLocation.parse("oritech:foundry");
    private static final ResourceLocation PRESSING=ResourceLocation.parse("create:pressing");
    private static final Set<String> DRY=Set.of("type","time","processingTime","ingredients","results",
        "fluidInput","fluidOutputs","heatRequirement");

    static void index(Level level,Map<String,List<RecipeHolder<ProcessRecipe>>> jobs){
        var ops=level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        for(var h:level.getRecipeManager().getRecipes()){
            if(!h.id().getNamespace().equals("sencly"))continue;
            var type=BuiltInRegistries.RECIPE_SERIALIZER.getKey(h.value().getSerializer());
            boolean casting=FOUNDRY.equals(type);
            if(!casting&&!(PRESSING.equals(type)&&h.id().getPath().equals("star_alloy")))continue;
            var data=Recipe.CODEC.encodeStart(ops,h.value()).result().orElse(null);
            if(!(data instanceof JsonObject spec))continue;
            var job=read(spec,casting);
            if(job!=null)jobs.computeIfAbsent(job.station(),ignored->new ArrayList<>()).add(new RecipeHolder<>(h.id(),job));
        }
    }
    private static ProcessRecipe read(JsonObject spec,boolean casting){
        if(!DRY.containsAll(spec.keySet())||!(spec.get("ingredients") instanceof JsonArray ingredients)
                ||ingredients.size()!=(casting?2:1)||!(spec.get("results") instanceof JsonArray results)
                ||results.size()!=1||!(results.get(0) instanceof JsonObject result)
                ||!result.has("id")||result.has("components")||result.has("chance")&&result.get("chance").getAsDouble()!=1)
            return null;
        if(spec.has("fluidInput")&&(!(spec.get("fluidInput") instanceof JsonObject fluid)
                ||!fluid.has("amount")||fluid.get("amount").getAsLong()!=0))return null;
        if(spec.has("fluidOutputs")&&(!(spec.get("fluidOutputs") instanceof JsonArray fluids)||!fluids.isEmpty()))return null;
        if(spec.has("heatRequirement")&&!spec.get("heatRequirement").getAsString().equals("none"))return null;
        // Merge identical positions only after counting them: saw_wire must debit two copper ingots.
        Map<Item,ItemStack> bins=new LinkedHashMap<>();
        for(var entry:ingredients){
            if(!(entry instanceof JsonObject ingredient)||!ingredient.has("item")
                    ||ingredient.has("type")||ingredient.has("components"))return null;
            var stack=stack(ingredient,"item");
            if(stack.isEmpty()||stack.hasCraftingRemainingItem())return null;
            var existing=bins.putIfAbsent(stack.getItem(),stack);
            if(existing!=null){
                if(existing.getCount()>existing.getMaxStackSize()-stack.getCount())return null;
                existing.grow(stack.getCount());
            }
        }
        var output=stack(result,"id");
        if(output.isEmpty())return null;
        int ticks=casting?spec.get("time").getAsInt()
            :spec.has("processingTime")?Math.max(spec.get("processingTime").getAsInt(),40):40;
        if(ticks<1||ticks>12000)return null;
        var unit=ProcessSeries.get("casting_pot");
        return new ProcessRecipe(casting?unit.id():"servo_press",casting?unit.gate():"",
            List.copyOf(bins.values()),List.of(output),List.of(),List.of(),ItemStack.EMPTY,0,1,
            casting?unit.ticks(ticks):ticks,casting?unit.rate(80):130,
            casting?new ProcessRecipe.Window(1120,1680,1,4):ProcessRecipe.Window.AMBIENT,"",true);
    }
    private static ItemStack stack(JsonObject spec,String key){
        var id=ResourceLocation.tryParse(spec.get(key).getAsString());
        if(id==null)return ItemStack.EMPTY;
        var item=BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if(item==null)return ItemStack.EMPTY;
        int n=spec.has("count")?spec.get("count").getAsInt():1;
        var stack=new ItemStack(item);
        return n<1||n>stack.getMaxStackSize()?ItemStack.EMPTY:stack.copyWithCount(n);
    }
}
