package plan.sencly;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import plan.sencly.research.*;
import static plan.sencly.Fixture.*;

/** Verifies counts and gates after conditions, data pack reloads and KubeJS. No world mutation. */
final class LiveRecipes {
    private static final Gson GSON=new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static String key(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    private static Map<String,Integer> values(JsonObject json){
        Map<String,Integer> values=new TreeMap<>();
        json.entrySet().forEach(e->values.put(e.getKey(),e.getValue().getAsInt()));
        return values;
    }
    private static void add(Map<String,Integer> into,ItemStack s){
        if(!s.isEmpty())into.merge(key(s),s.getCount(),Integer::sum);
    }
    private static void add(Map<String,Integer> into,FluidStack f){
        if(!f.isEmpty())into.merge(BuiltInRegistries.FLUID.getKey(f.getFluid()).toString(),f.getAmount(),Integer::sum);
    }
    private static String part(JsonObject j){
        return j.has("tag")?"#"+j.get("tag").getAsString():j.get(j.has("item")?"item":"id").getAsString();
    }
    private static void checkOrder(Level world,RecipeHolder<?> h,JsonObject spec){
        var r=h.value();String id=h.id().toString();
        String type=BuiltInRegistries.RECIPE_SERIALIZER.getKey(r.getSerializer()).toString();
        require(type.equals(spec.get("kind").getAsString()),id+" serializer "+type);
        var in=new TreeMap<String,Integer>();var out=new TreeMap<String,Integer>();
        String gate="",station="",tool="",deposit="";
        int ticks=0,rate=0,stages=1,life=0;
        boolean hot=false;
        if(r instanceof ProcessRecipe p){
            p.inputs().forEach(i->add(in,i));p.products().forEach(i->add(out,i));
            require(p.launch().equals(spec.has("launch")?spec.get("launch").getAsString():""),id+" entity delivery");
            p.feeds().forEach(i->add(in,i));p.discharges().forEach(i->add(out,i));
            ticks=p.ticks();rate=p.rate();stages=p.stages();gate=p.requires();station=p.station();
            life=p.life();tool=p.catalyst().isEmpty()?"":key(p.catalyst());deposit=p.deposit();
            if(spec.has("window")){
                var w=spec.getAsJsonObject("window");
                require(p.window().minK()==w.get("min_k").getAsInt()&&p.window().maxK()==w.get("max_k").getAsInt()
                    &&p.window().minBar()==w.get("min_bar").getAsInt()&&p.window().maxBar()==w.get("max_bar").getAsInt(),
                    "temperature/pressure "+id);
            }
            require(ProcessPlant.recipes(world,station).stream().anyMatch(t->t.id().equals(h.id())),"not indexed "+id);
        }else if(r instanceof FabricationRecipe f){
            f.inputs().forEach(i->add(in,i));add(out,f.result());
            ticks=f.ticks();rate=f.rate();gate=f.requires();station=f.station();hot=f.hot();
            require(Fabricator.recipes(world,Fabricator.STATIONS.indexOf(station)).stream()
                .anyMatch(t->t.id().equals(h.id())),"not indexed "+id);
        }else if(type.equals("oritech:foundry")||type.equals("create:pressing")){
            var ops=world.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            var obj=Recipe.CODEC.encodeStart(ops,r).getOrThrow().getAsJsonObject();
            for(var entry:obj.getAsJsonArray("ingredients")){
                var ingredient=entry.getAsJsonObject();
                in.merge(part(ingredient),ingredient.has("count")?ingredient.get("count").getAsInt():1,Integer::sum);
            }
            for(var result:obj.getAsJsonArray("results")){
                var product=result.getAsJsonObject();
                out.merge(part(product),product.has("count")?product.get("count").getAsInt():1,Integer::sum);
            }
            if(type.equals("oritech:foundry"))ticks=obj.get("time").getAsInt();
            if(id.startsWith("sencly:")){
                var pair=type.equals("oritech:foundry")?List.of("casting_pot","vacuum_battery")
                    :List.of("servo_press","press_train");
                for(String target:pair){
                    var order=ProcessPlant.recipes(world,target).stream().filter(entry->entry.id().equals(h.id()))
                        .findFirst().orElseThrow(()->new AssertionError("not imported by "+target+" "+id+" "+obj));
                    var used=new TreeMap<String,Integer>();
                    var made=new TreeMap<String,Integer>();
                    order.value().inputs().forEach(stack->add(used,stack));
                    order.value().products().forEach(stack->add(made,stack));
                    require(order.value().requiresSelection()&&in.equals(used)&&out.equals(made),
                        "mismatched external order "+id+" "+target);
                }
            }
        }else{
            for(var ingredient:r.getIngredients()){
                if(ingredient.isEmpty())continue;
                require(ingredient.getItems().length>0,"empty ingredient "+id);
                var value=Ingredient.CODEC.encodeStart(world.registryAccess().createSerializationContext(JsonOps.INSTANCE),ingredient)
                    .getOrThrow();
                if(value.isJsonArray()&&value.getAsJsonArray().size()==1)value=value.getAsJsonArray().get(0);
                in.merge(part(value.getAsJsonObject()),1,Integer::sum);
            }
            add(out,r.getResultItem(world.registryAccess()));
            if(r instanceof CraftingRecipe c)gate=Research.declaredGate(c);
            if(r instanceof AssemblyRecipe a)ticks=a.ticks();
            if(r instanceof AbstractCookingRecipe c)ticks=c.getCookingTime();
        }
        require(in.equals(values(spec.getAsJsonObject("inputs"))),id+" inputs "+in+" expected "+spec.get("inputs"));
        require(out.equals(values(spec.getAsJsonObject("outputs"))),id+" outputs "+out+" expected "+spec.get("outputs"));
        require(ticks==spec.get("ticks").getAsInt()&&rate==spec.get("rate").getAsInt()&&stages==spec.get("stages").getAsInt(),
            id+" period, demand, tier: "+ticks+" "+rate+" "+stages);
        require(gate.equals(spec.get("gate").getAsString())&&station.equals(spec.get("station").getAsString()),
            id+" gate/station "+gate+"/"+station);
        require(life==spec.get("life").getAsInt()&&tool.equals(spec.get("tool").getAsString())
            &&deposit.equals(spec.get("deposit").getAsString())&&hot==spec.get("hot").getAsBoolean(),"equipment "+id);
    }
    private static boolean owned(String name){return name.startsWith("sencly:")||name.startsWith("sencly_");}
    private static List<String> registry(Set<ResourceLocation> keys){
        return keys.stream().map(Object::toString).filter(LiveRecipes::owned).sorted().toList();
    }
    static JsonObject expected()throws Exception{
        return JsonParser.parseString(Files.readString(Path.of("expected.json"))).getAsJsonObject();
    }
    static void inspect(Level world,dev.ftb.mods.ftbquests.quest.BaseQuestFile book,String output)throws Exception{
        var root=expected();
        var orders=root.getAsJsonObject("orders");var rm=world.getRecipeManager();
        var registered=new TreeMap<String,String>();var errors=new ArrayList<String>();
        for(var entry:orders.entrySet()){
            String key=entry.getKey();
            var opt=rm.byKey(ResourceLocation.parse(key));
            if(opt.isEmpty()){errors.add("missing "+key);continue;}
            try{checkOrder(world,opt.get(),entry.getValue().getAsJsonObject());}
            catch(Exception|AssertionError e){errors.add(key+" "+e);}
        }
        for(var h:rm.getRecipes()){
            String key=h.id().toString();
            var r=h.value();
            var type=BuiltInRegistries.RECIPE_SERIALIZER.getKey(r.getSerializer()).toString();
            if(owned(key))registered.put(key,type);
            if(type.equals("oritech:assembler"))errors.add("orphan external assembler "+key);
            if(!orders.has(key)){
                if(owned(key))errors.add("undeclared recipe "+key);
                try{
                    var result=r.getResultItem(world.registryAccess());
                    if(!result.isEmpty()&&!ProcessAccess.minimum(key(result)).isEmpty())
                        errors.add("unregistered producer "+key+" -> "+key(result));
                }catch(RuntimeException bad){
                    if(owned(key))errors.add("failed to inspect "+key+" "+bad);
                }
            }
        }
        for(int i=0;i<ShuttleSpec.COUNT;i++)if(ShuttleSpec.at(world,i)==null)errors.add("missing shuttle plan "+i);
        Map<String,Object> snapshot=new TreeMap<>();
        snapshot.put("orders",registered);
        snapshot.put("items",registry(BuiltInRegistries.ITEM.keySet()));
        snapshot.put("blocks",registry(BuiltInRegistries.BLOCK.keySet()));
        snapshot.put("fluids",registry(BuiltInRegistries.FLUID.keySet()));
        snapshot.put("entities",registry(BuiltInRegistries.ENTITY_TYPE.keySet()));
        snapshot.put("block_entities",registry(BuiltInRegistries.BLOCK_ENTITY_TYPE.keySet()));
        snapshot.put("declarations",orders.size());
        snapshot.put("errors",errors);
        try{
            snapshot.put("quests",RunningBook.inspect(book,world,root));
        }finally{
            Files.writeString(Path.of(output),GSON.toJson(snapshot));
            errors.stream().limit(15).forEach(System.err::println);
        }
        require(errors.isEmpty(),errors.size()+" live content mismatches (first: "+errors.stream().findFirst().orElse("")+")");
        pass("Loaded "+registered.size()+" owned orders, compared "+orders.size()+" declarations, "
            +ShuttleSpec.COUNT+" shuttle policies, zero unregistered gated outputs");
    }
}
