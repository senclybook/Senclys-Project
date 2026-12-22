package plan.sencly;

import java.util.*;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiKeyMapping;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import plan.sencly.multiblock.*;
import plan.sencly.MultiblockJei.Entry;
import static plan.sencly.Fixture.*;
import static plan.sencly.multiblock.MultiblockBlueprint.*;

/** Read each JEI input slot, then interact with an actual registered recipe layout. */
final class JeiProbe {
    private static int time,page;
    private static IRecipeLayoutDrawable<Entry> tower;
    private static final IJeiUserInput CLICK=new IJeiUserInput(){
        public InputConstants.Key getKey(){return InputConstants.Type.MOUSE.getOrCreate(0);}
        public int getModifiers(){return 0;}
        public boolean isSimulate(){return false;}
        public boolean is(KeyMapping k){return false;}
        public boolean is(IJeiKeyMapping k){return false;}
    };
    private static void check(IRecipeLayoutDrawable<Entry> layout,Map<String,Integer> expected){
        Map<String,Integer> actual=new HashMap<>();
        for(var slot:layout.getRecipeSlotsView().getSlotViews(RecipeIngredientRole.INPUT)){
            var item=slot.getDisplayedItemStack().orElseThrow();
            actual.merge(BuiltInRegistries.ITEM.getKey(item.getItem()).toString(),item.getCount(),Integer::sum);
        }
        require(actual.equals(expected),"JEI slots for "+layout.getRecipe().blueprint().id()+" "+actual+" expected "+expected);
    }
    private static IRecipeLayoutDrawable<Entry> layout(Entry target){
        var api=MatrixJei.runtime;
        var manager=api.getRecipeManager();
        var category=manager.getRecipeCategory(MultiblockJei.TYPE);
        var result=manager.createRecipeLayoutDrawable(category,target,api.getJeiHelpers().getFocusFactory().getEmptyFocusGroup())
            .orElseThrow(()->new AssertionError("invalid layout "+target.blueprint().path()));
        result.setPosition(0,0);return result;
    }
    private static void show(MultiblockBlueprint bp,int tiers,Map<Role,String> choice){
        var api=MatrixJei.runtime;
        api.getRecipesGui().showRecipes(api.getRecipeManager().getRecipeCategory(MultiblockJei.TYPE),
                List.of(Entry.build(bp,tiers,choice)),List.of());
    }
    private static void inspect(Minecraft mc)throws Exception{
        var api=MatrixJei.runtime;
        var manager=api.getRecipeManager();
        var recipes=manager.createRecipeLookup(MultiblockJei.TYPE).get().toList();
        require(recipes.size()==ALL.stream().mapToInt(MultiblockBlueprint::maxTiers).sum(),"JEI stage count "+recipes.size());
        for(var entry:recipes)check(layout(entry),entry.blueprint().materials(entry.tiers(),null,false));
        for(var pair:ProcessJei.TYPES.entrySet()){
            var hits=manager.createRecipeLookup(pair.getValue()).get().toList();
            require(!hits.isEmpty()&&hits.size()==ProcessPlant.recipes(mc.level,pair.getKey()).size(),"JEI missing jobs "+pair.getKey());
            for(var card:hits)require(manager.createRecipeLayoutDrawable(manager.getRecipeCategory(pair.getValue()),card,
                api.getJeiHelpers().getFocusFactory().getEmptyFocusGroup()).isPresent(),"JEI layout "+card.id());
        }
        require(manager.createRecipeLookup(MatrixJei.MATRIX_TYPE).get().count()==6,"matrix tiers");
        require(manager.createRecipeLookup(MatrixJei.COMPAT_TYPE).get().findAny().isPresent(),"compatibility tab empty");
        tower=layout(Entry.build(CHEMICAL_TOWER,3,SiteProbe.option()));
        check(tower,SiteProbe.bill());
        RunningBook.inspect(ClientQuestFile.INSTANCE,mc.level,LiveRecipes.expected());
        pass("JEI "+recipes.size()+" stage-specific bills, process categories, compatibility, six matrices and live client quest graph");
    }
    static boolean tick(Minecraft mc)throws Exception{
        if(MatrixJei.runtime==null||ClientQuestFile.INSTANCE==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(++time<16)return false;
        time=0;
        switch(page++){
            case 0 -> {
                inspect(mc);
                ClientQuestFile.openGui(ClientQuestFile.INSTANCE.getQuest(0x5200000000000001L),false);
            }
            case 1 -> {
                require(mc.screen!=null,"quest screen failed");
                ClientProbe.shot("quest-book");mc.setScreen(null);
                require(DispatchJei.open(ResourceLocation.parse("sencly:liquid_drum"),
                    DispatchProof.read("order_process_polymerization")),"signed process link");
            }
            case 2 -> {
                require(mc.screen!=null,"process recipe screen failed");ClientProbe.shot("reaction-order");
                show(CHEMICAL_TOWER,3,SiteProbe.option());
            }
            case 3 -> {
                ClientProbe.shot("chemical-three");
                require(tower.getInputHandler().handleMouseDragged(66,78,CLICK.getKey(),73,14),"drag ignored");
                require(tower.getInputHandler().handleMouseScrolled(68,79,0,1),"zoom ignored");
                require(tower.getInputHandler().handleInput(99,141,CLICK),"cut ignored");
                require(tower.getInputHandler().handleInput(99,141,CLICK),"second cut ignored");
                check(tower,SiteProbe.bill());
            }
            case 4 -> {
                ClientProbe.shot("chemical-slice");
                require(tower.getInputHandler().handleInput(244,141,CLICK),"pin ignored");
                var pin=AssemblyView.saved(CHEMICAL_TOWER);
                require(pin!=null&&pin.tiers()==3&&pin.mode()==AssemblyView.SLICE&&pin.yaw()!=147&&pin.zoom()>1
                    &&pin.choices().equals(tower.getRecipe().palette()),"drawing lost selection "+pin);
                show(PLANETARY_TOWER,1,Map.of());
            }
            case 5 -> {ClientProbe.shot("planetary-jei");show(INTERSTELLAR_TOWER,1,Map.of());}
            case 6 -> {ClientProbe.shot("interstellar-jei");show(SHIPYARD,1,Map.of());}
            case 7 -> {
                ClientProbe.shot("yard-jei");
                var type=ProcessJei.TYPES.get("shipyard");
                var api=MatrixJei.runtime;
                api.getRecipesGui().showRecipes(api.getRecipeManager().getRecipeCategory(type),
                    api.getRecipeManager().createRecipeLookup(type).get().toList(),List.of());
            }
            case 8 -> {
                ClientProbe.shot("yard-parts");mc.setScreen(null);
                pass("JEI selection preserved after drag, zoom, two cuts and sending three stages to the site console");
                return true;
            }
            default -> throw new AssertionError("invalid JEI sequence");
        }
        return false;
    }
}
