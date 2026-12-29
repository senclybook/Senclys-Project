package plan.sencly;

import java.util.*;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.fluids.FluidStack;
import static net.minecraft.network.chat.Component.translatable;
import static plan.sencly.multiblock.AssemblyView.text;

/** Distinct categories keep station-specific pressure ranges and media searchable. */
final class ProcessJei implements IRecipeCategory<ProcessJei.Card> {
    record Card(ResourceLocation id,ProcessRecipe recipe){}
    static final Map<String,RecipeType<Card>> TYPES=new LinkedHashMap<>();
    static{
        for(String id:ProcessMachines.DEVICES)
            TYPES.put(id,RecipeType.create("sencly",id.equals("chemical_reactor")?"chemical_reaction":"process_"+id,Card.class));
    }
    static boolean showOrders(String station){
        var api=MatrixJei.runtime;
        var level=Minecraft.getInstance().level;
        var type=TYPES.get(station);
        if(api==null||level==null||type==null)return false;
        var category=api.getRecipeManager().getRecipeCategory(type);
        var cards=ProcessPlant.recipes(level,station).stream().map(h->new Card(h.id(),h.value())).toList();
        if(category==null||cards.isEmpty())return false;
        api.getRecipesGui().showRecipes(category,cards,List.of());
        return true;
    }
    static void categories(IRecipeCategoryRegistration registry){
        for(String id:TYPES.keySet())registry.addRecipeCategories(new ProcessJei(id,registry.getJeiHelpers().getGuiHelper()));
    }
    static void orders(IRecipeRegistration registry){
        var level=Minecraft.getInstance().level;if(level==null)return;
        ProcessPlant.invalidateRecipes();
        TYPES.forEach((k,v)->registry.addRecipes(v,ProcessPlant.recipes(level,k).stream().map(h->new Card(h.id(),h.value())).toList()));
    }
    static void machines(IRecipeCatalystRegistration registry){
        TYPES.forEach((id,type)->registry.addRecipeCatalyst(ProcessMachines.BLOCKS.get(id).get(),type));
    }
    private final String name;
    private final IDrawable icon;
    private ProcessJei(String id,IGuiHelper gui){name=id;icon=gui.createDrawableItemLike(ProcessMachines.BLOCKS.get(id).get());}
    @Override public RecipeType<Card> getRecipeType(){return TYPES.get(name);}
    @Override public Component getTitle(){return ProcessMachines.BLOCKS.get(name).get().getName();}
    @Override public int getWidth(){return 254;}
    @Override public int getHeight(){return 153;}
    @Override public IDrawable getIcon(){return icon;}
    private static void fluid(IRecipeLayoutBuilder b,FluidStack f,int x,int y,boolean input){
        b.addSlot(input?RecipeIngredientRole.INPUT:RecipeIngredientRole.OUTPUT,x,y)
            .setStandardSlotBackground().setFluidRenderer(f.getAmount(),false,16,16)
            .addFluidStack(f.getFluid(),f.getAmount(),f.getComponentsPatch());
    }
    @Override public void setRecipe(IRecipeLayoutBuilder b,Card card,IFocusGroup focus){
        var r=card.recipe();
        for(int i=0;i<r.inputs().size();i++){
            var slot=b.addInputSlot(6+(i%8)*19,21+(i/8)*19).setStandardSlotBackground();
            var stack=r.inputs().get(i);
            var choices=r.alternatives().get(stack.getItem());
            if(choices==null)slot.addItemStack(stack);
            else for(var option:choices.getItems())slot.addItemStack(option.copyWithCount(stack.getCount()));
        }
        if(!r.deposit().isEmpty())b.addSlot(RecipeIngredientRole.CATALYST,6,41).setStandardSlotBackground()
            .addItemStack(new ItemStack(BuiltInRegistries.BLOCK.get(ResourceLocation.parse(r.deposit()))))
            .addRichTooltipCallback((view,tip)->tip.add(translatable("plant.sencly.vein")));
        if(!r.catalyst().isEmpty())b.addSlot(RecipeIngredientRole.CATALYST,163,21).setStandardSlotBackground()
            .addItemStack(r.catalyst()).addRichTooltipCallback((view,tip)->tip.add(translatable(
                !r.launch().isEmpty()?"plant.sencly.rig_reuse":r.life()>0?"plant.sencly.life":"plant.sencly.reuse",r.life())));
        for(int i=0;i<r.products().size();i++)b.addOutputSlot(205+(i%2)*23,21+(i/2)*22)
            .setOutputSlotBackground().addItemStack(r.products().get(i));
        for(int i=0;i<r.feeds().size();i++)fluid(b,r.feeds().get(i),8+29*i,82,true);
        for(int i=0;i<r.discharges().size();i++)fluid(b,r.discharges().get(i),140+29*i,82,false);
        if(r.life()>0)b.addOutputSlot(163,49).setStandardSlotBackground().addItemStack(new ItemStack(ProductionParts.item("spent_catalyst")))
            .addRichTooltipCallback((view,tip)->tip.add(translatable("plant.sencly.life",r.life())));
    }
    @Override public void draw(Card card,IRecipeSlotsView view,GuiGraphics g,double mx,double my){
        var r=card.recipe();var w=r.window();
        var model=ProcessSeries.get(name);
        boolean single=model!=null&&!model.hall();
        g.fill(0,0,254,153,0xff0d2030);g.fill(3,3,251,16,0xff173748);
        text(g,WorkcellOrders.title(card.id(),r),6,5,145,0xffebf8ff);
        boolean extra=r.profile()!=null&&r.profile().additional();
        String gate=extra?r.profile().gate():r.requires();
        if(!gate.isEmpty())text(g,translatable("research.sencly."+gate),155,5,93,0xff92dfeb);
        if(!r.launch().isEmpty()){
            text(g,translatable("plant.sencly.delivery"),188,22,62,0xff78f4dd);
            text(g,translatable("plant.sencly.clearance"),162,51,85,0xffa4d5e4);
            text(g,translatable("plant.sencly.board"),162,64,85,0xffffc16c);
        }else text(g,Component.literal("▶"),187,29,13,0xffffc16c);
        if(r.generator())text(g,Component.literal("+"+r.rate()+" FE/t"),193,54,56,0xff5fdcaf);
        if(!r.catalyst().isEmpty())text(g,r.life()>0?Component.literal("×"+r.life()):Component.literal("↺"),162,39,22,0xffffbe78);
        if(!r.deposit().isEmpty())text(g,translatable("plant.sencly.vein"),28,45,124,0xff9dd2dc);
        if(r.inputs().size()<=8&&r.deposit().isEmpty()){
            boolean gas=false,liquid=false;
            for(var feed:r.feeds()){
                if(ProcessFluids.gas(feed))gas=true;
                else liquid=true;
            }
            var hint=r.feeds().isEmpty()?(single?translatable("plant.sencly.single_ready"):
                translatable("plant.sencly.require",r.stages())):
                translatable("plant.sencly."+(gas&&liquid?"feed_both":gas?"feed_gas":"feed_liquid"));
            text(g,hint,6,48,150,0xff9dd2dc);
        }
        if(r.needsProof()){
            if(r.inputs().size()<=8)text(g,r.proofHint(),6,62,166,0xffffbe78);
            else text(g,r.proofHint(),163,63,87,0xffffbe78);
        }else if(r.requiresSelection()&&r.inputs().size()<=8)
            text(g,extra&&!r.requires().isEmpty()&&!gate.equals(r.requires())?
                translatable("plant.sencly.added_recipe",translatable("research.sencly."+r.requires())):
                translatable("plant.sencly.requires_selection"),6,62,150,0xffffbe78);
        g.fill(4,77,249,112,0xff153348);g.fill(124,78,125,112,0xff426477);
        for(int k=0;k<2;k++){
            List<FluidStack> list=k==0?r.feeds():r.discharges();
            for(int i=0;i<list.size();i++)
                text(g,Component.literal(list.get(i).getAmount()+" mB"),5+132*k+29*i,101,27,0xffcfeaf1);
        }
        text(g,Component.literal(w.minK()+"–"+w.maxK()+" K   "+w.minBar()+"–"+w.maxBar()+" bar"),6,117,120,0xfff3c382);
        double secs = r.ticks() / 20.0;
        String rateSuffix = "";
        if (!r.products().isEmpty()) {
            double pm = 1200.0 * r.products().getFirst().getCount() / Math.max(1, r.ticks());
            rateSuffix = " · " + (pm == Math.rint(pm) ? Long.toString((long) pm) : String.format(Locale.ROOT, "%.1f", pm)) + "/分";
        }
        text(g,Component.literal((r.generator()?"+":"")+r.rate()+" FE/t · "+String.format(Locale.ROOT,"%.1f",secs)+"秒"+rateSuffix),128,117,121,0xff6edcc7);
        var total=String.format(Locale.ROOT,"%,d",(long)r.rate()*r.ticks());
        var cost=!r.launch().isEmpty()
            ?translatable("plant.sencly.yard_cost",r.inputs().size(),r.inputs().stream().mapToInt(ItemStack::getCount).sum(),total)
            :single?translatable(r.generator()?"plant.sencly.single_yield":"plant.sencly.single_cost",total)
            :translatable(r.generator()?"plant.sencly.yield":"plant.sencly.cost",r.stages(),total);
        text(g,cost,6,134,235,0xffbcd9e4);
    }
}
