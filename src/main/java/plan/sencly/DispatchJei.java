package plan.sencly;

import java.util.List;
import mezz.jei.api.recipe.RecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Loaded only by the client when JEI is installed. */
final class DispatchJei {
    private DispatchJei(){}
    static boolean open(ResourceLocation focus,DispatchProof proof){
        var level=Minecraft.getInstance().level;
        if(MatrixJei.runtime==null||level==null)return false;
        var pages=DispatchGuide.pages(level,focus,proof);
        var page=Screen.hasControlDown()?pages.getLast():pages.getFirst();
        if(page.blueprint()!=null&&(Screen.hasShiftDown()||page.recipes().isEmpty()
                &&page.workshop().isEmpty()&&!proof.clauses().stream().flatMap(List::stream).anyMatch(focus.getPath()::equals))){
            var matches=MultiblockJei.entries().stream().filter(e->e.blueprint()==page.blueprint()).toList();
            return show(MultiblockJei.TYPE,matches);
        }
        String station=page.workshop();
        if(station.isEmpty())return false;
        if(ProcessJei.TYPES.containsKey(station)){
            var recipes=page.recipes().isEmpty()?ProcessPlant.recipes(level,station):page.recipes();
            return show(ProcessJei.TYPES.get(station),recipes.stream().map(r->new ProcessJei.Card(r.id(),r.value())).toList());
        }
        int i=Fabricator.STATIONS.indexOf(station);
        return i>=0&&show(MatrixJei.worksType(i),Fabricator.recipes(level,i).stream().map(r->r.value()).toList());
    }
    private static <T> boolean show(RecipeType<T> type,List<T> recipes){
        var api=MatrixJei.runtime;
        if(api==null||recipes.isEmpty())return false;
        var category=api.getRecipeManager().getRecipeCategory(type);
        if(category==null)return false;
        api.getRecipesGui().showRecipes(category,recipes,List.of());
        return true;
    }
    static void hints(dev.ftb.mods.ftblibrary.util.TooltipList lines,ResourceLocation focus,DispatchProof proof){
        if(MatrixJei.runtime==null)return;
        var pages=DispatchGuide.pages(Minecraft.getInstance().level,focus,proof);
        var page=Screen.hasControlDown()?pages.getLast():pages.getFirst();
        for(var h:page.recipes())lines.add(Component.translatable("process.sencly."+h.id().getPath().replace('/','_'))
            .withStyle(net.minecraft.ChatFormatting.AQUA));
        if(pages.size()>1)lines.add(Component.translatable("task.sencly.other").withStyle(net.minecraft.ChatFormatting.YELLOW));
        if(page.blueprint()!=null)lines.add(Component.translatable("task.sencly.drawing").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
