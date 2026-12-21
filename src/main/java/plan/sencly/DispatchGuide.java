package plan.sencly;

import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import plan.sencly.multiblock.MultiblockBlueprint;

/** Resolve a receipt against the actual orders in this world. The display icon may only be a vessel. */
final class DispatchGuide {
    private DispatchGuide(){}
    static String operation(ResourceLocation id){return "order_"+id.getPath().replace('/','_');}
    record Target(MultiblockBlueprint blueprint,String workshop,List<RecipeHolder<ProcessRecipe>> recipes){}
    static List<Target> pages(Level level,ResourceLocation link,DispatchProof proof){
        var groups=new LinkedHashMap<String,List<RecipeHolder<ProcessRecipe>>>();
        var keys=proof.clauses().stream().flatMap(List::stream).toList();
        if(level!=null&&keys.stream().anyMatch(k->k.startsWith("order_process_"))){
            var byKey=new HashMap<String,RecipeHolder<ProcessRecipe>>();
            for(var job:level.getRecipeManager().getAllRecipesFor(ProcessRecipe.TYPE)){
                if(!job.id().getNamespace().startsWith("sencly"))continue;
                byKey.put(operation(job.id()),job);
            }
            for(String key:keys){
                var job=byKey.get(key);
                if(job!=null)groups.computeIfAbsent(job.value().station(),n->new ArrayList<>()).add(job);
            }
        }
        if(!groups.isEmpty()){
            var targets=new ArrayList<Target>();
            groups.forEach((id,recipes)->targets.add(new Target(MultiblockBlueprint.byId("sencly:"+id),id,List.copyOf(recipes))));
            return List.copyOf(targets);
        }
        var device=MultiblockBlueprint.byId(link.toString());
        String station=keys.contains("operate_"+link.getPath())?link.getPath():"";
        return List.of(new Target(device,station,List.of()));
    }
}
