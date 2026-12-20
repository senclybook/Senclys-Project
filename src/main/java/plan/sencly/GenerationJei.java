package plan.sencly;

import java.util.*;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import static net.minecraft.network.chat.Component.translatable;
import static plan.sencly.multiblock.AssemblyView.text;

/** Display the same runtime fuel limits and beam conversion constants used in the world. */
final class GenerationJei implements IRecipeCategory<GenerationJei.Job>{
    record Job(Block plant,ItemStack feed,int rate,int duration,int voltage){
        boolean optical(){return plant==DysonSwarm.RAY_RECEIVER.get();}
    }
    static final RecipeType<Job> TYPE=RecipeType.create("sencly","generation",Job.class);
    static List<Block> plants(){
        return List.of(Substation.TURBINE.get(),Substation.CYCLE.get(),Substation.STAR.get(),DysonSwarm.RAY_RECEIVER.get());
    }
    static void orders(IRecipeRegistration r){
        var cards=new ArrayList<Job>();
        for(var block:plants())if(block instanceof Substation.Plant plant){
            for(var id:List.of("refined_fuel","fuel_pellet","antimatter_fuel_rod")){
                var stack=new ItemStack(ProductionParts.item(id));
                int ticks=Substation.Unit.burnTime(stack,plant.generation);
                if(ticks>0)cards.add(new Job(plant,stack,plant.generation,ticks,GridPhysics.voltage(plant.band())));
            }
        }
        cards.add(new Job(DysonSwarm.RAY_RECEIVER.get(),new ItemStack(DysonSwarm.GRAVITON_LENS.get()),
                DysonMath.PHOTON_FE,DysonMath.LENS_DURATION_TICKS,0));
        r.addRecipes(TYPE,cards);
    }
    private final IDrawable icon;
    GenerationJei(IGuiHelper gui){icon=gui.createDrawableItemLike(DysonSwarm.RAY_RECEIVER.get());}
    @Override public RecipeType<Job> getRecipeType(){return TYPE;}
    @Override public Component getTitle(){return translatable("generation.sencly.title");}
    @Override public IDrawable getIcon(){return icon;}
    @Override public int getWidth(){return 189;}
    @Override public int getHeight(){return 85;}
    @Override public void setRecipe(IRecipeLayoutBuilder b,Job job,IFocusGroup focus){
        b.addInputSlot(10,23).setStandardSlotBackground().addItemStack(job.feed);
        b.addSlot(RecipeIngredientRole.CATALYST,84,23).setStandardSlotBackground().addItemStack(new ItemStack(job.plant));
        if(job.optical())b.addOutputSlot(162,23).setOutputSlotBackground().addItemStack(new ItemStack(ProductionParts.item("critical_photon")));
    }
    @Override public void draw(Job job,IRecipeSlotsView slots,GuiGraphics g,double mx,double my){
        g.fill(1,1,188,17,0xff112739);
        text(g,job.plant.getName(),6,5,178,0xffbaf4ed);
        for(int x:new int[]{31,108}){
            g.fill(x,30,x+44,32,0xff3d98ac);
            for(int i=0;i<4;i++)g.fill(x+40+i,27+i,x+41+i,35-i,0xff3d98ac);
        }
        if(!job.optical())text(g,Component.literal("FE"),163,27,20,0xff184759);
        text(g,translatable(job.optical()?"generation.sencly.focus":"generation.sencly.power",
                job.rate,job.voltage),4,46,181,0xff24435b);
        text(g,translatable(job.optical()?"generation.sencly.lens":"generation.sencly.time",
                job.duration/20,(long)job.duration*job.rate),4,59,181,0xff24435b);
        text(g,translatable(job.optical()?"generation.sencly.switch":"generation.sencly.pause"),4,72,181,0xff1e655a);
    }
}
