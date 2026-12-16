package plan.sencly.research;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import rearth.oritech.init.recipes.OritechRecipe;
import java.util.*;
@EventBusSubscriber(modid="sencly")
public class AuditTitanium {
 static final String S="sencly_stellaris:";
 static ItemStack stack(String id){return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDefaultInstance();}
 static void check(boolean v,String msg){if(!v)throw new AssertionError(msg);}
 @SubscribeEvent public static void run(ServerStartedEvent e){
 if(!Boolean.getBoolean("sencly.auditTitanium")) return;
 try{
 check(e.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).normalize().getFileName().toString().equals("audit-probe"),"disposable audit world required");
 var w=e.getServer().overworld(); var rm=w.getRecipeManager();
 var raw=stack(S+"raw_titanium");var ingot=stack(S+"titanium_ingot");var alloy=stack(S+"titanium_alloy");
 for(var type:List.of(RecipeType.SMELTING,RecipeType.BLASTING)){
 var rec=rm.getRecipeFor(type,new SingleRecipeInput(raw),w).orElseThrow().value();
 check(ItemStack.matches(rec.getResultItem(w.registryAccess()),ingot),"smelt");
 }
 String[] keys={S+"oritech_pulverize_raw_titanium",S+"oritech_foundry_titanium_alloy","sencly:stellaris_foundry_desh_titanium_alloy"};
 for(int i=0;i<3;i++){
 var r=(OritechRecipe)rm.byKey(ResourceLocation.parse(keys[i])).orElseThrow().value();
 var inputs=r.getInputs();
 check(inputs.size()==(i==0?1:2)&&inputs.get(0).test(i==0?raw:ingot),"base");
 if(i>0) check(inputs.get(1).test(stack(i==1?"oritech:steel_ingot":"stellaris:desh_ingot")),keys[i]);
 check(ItemStack.matches(r.getResults().get(0),(i==0?stack(S+"titanium_dust"):alloy).copyWithCount(2)),keys[i]);
 }
 var g=(ResearchShaped)rm.byKey(ResourceLocation.parse(S+"titanium_alloy")).orElseThrow().value();
 check(g.requiredResearch().equals("titanium_metallurgy")&&!Research.canAutomate(w,g,UUID.randomUUID())&&ItemStack.matches(g.getResultItem(w.registryAccess()),alloy.copyWithCount(2)),"gate");
 System.out.println("AUDIT_TITANIUM_PASS smelt blast crush steel desh gate");
 }catch(Throwable t){t.printStackTrace();System.out.println("AUDIT_TITANIUM_FAIL "+t);}
 }
}
