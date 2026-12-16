package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Disposable flat-world server only; compile into the test copy, not the release. */
@EventBusSubscriber(modid="sencly")
public final class AssemblyProbe {
    static void check(boolean ok,String name){ if(!ok) throw new AssertionError(name); }
    @SubscribeEvent public static void start(ServerStartedEvent event) {
        if(!Boolean.getBoolean("sencly.test.assembly")) return;
        try {
            var world=event.getServer().overworld();
            var manager=world.getRecipeManager();
            var ids=new HashSet<String>();
            for(var r:manager.getRecipes()) {
                check(!BuiltInRegistries.RECIPE_TYPE.getKey(r.value().getType()).toString().equals("oritech:assembler"),"legacy job "+r.id());
                var result=r.value().getResultItem(world.registryAccess());
                check(result==null || !result.is(BuiltInRegistries.ITEM.get(ResourceLocation.parse("oritech:assembler_block"))),"legacy machine "+r.id());
            }
            check(manager.getAllRecipesFor(RecipeType.CRAFTING).stream().noneMatch(h->h.value() instanceof AssemblyRecipe),"hand bypass");
            var pos=new BlockPos(22,100,22);
            world.setBlockAndUpdate(pos,Industry.ASSEMBLER.get().defaultBlockState());
            var a=(Assembler)world.getBlockEntity(pos);
            var power=world.getCapability(Capabilities.EnergyStorage.BLOCK,pos,null);
            for(int i=0;i<100;i++) {
                a.configure(ItemStack.EMPTY);
                if(i==0) check(a.recipeId.equals("sencly:mix_board"),"first job");
                if(!ids.add(a.recipeId)) break;
            }
            int count=0;
            for(var h:manager.getAllRecipesFor(AssemblyRecipe.TYPE)) {
                check(ids.contains(h.id().toString()),"inaccessible "+h.id());
                var recipe=(AssemblyRecipe)h.value();
                a.recipeId=h.id().toString();
                for(var ing:recipe.getIngredients()) check(a.accept(ing.getItems()[0].copyWithCount(1)),"belt "+h.id());
                int amount=recipe.ticks()*20;
                check(power.receiveEnergy(amount-1,false)==amount-1,"FE");
                for(int i=0;i<200;i+=5) a.process(i);
                check(a.buffered()==4 && a.cargo.isEmpty() && power.getEnergyStored()==amount-1,"low FE");
                power.receiveEnergy(1,false);
                for(int i=0;i<recipe.ticks();i+=5) a.process(200+i);
                check(ItemStack.matches(a.cargo,recipe.getResultItem(world.registryAccess())) && a.buffered()==0 && power.getEnergyStored()==0,"craft "+h.id());
                a.cargo=ItemStack.EMPTY;
                count++;
            }
            check(count==34,"count "+count);
            world.removeBlock(pos,false);
            check(power.receiveEnergy(1,false)==0,"retired power");
            System.out.println("AUDIT_ASSEMBLY_PASS jobs="+count);
        } catch(Throwable t){ t.printStackTrace(); System.out.println("AUDIT_ASSEMBLY_FAIL "+t); }
    }
}
