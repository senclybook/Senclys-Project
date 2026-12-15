package plan.sencly;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.placement.HorizontalAlignment;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import plan.sencly.MatrixManufacturer.Batch;

/** JEI discovers this class itself. Nothing in the common mod references it. */
@JeiPlugin
public final class MatrixJei implements IModPlugin {
    private static final RecipeType<Batch> TYPE = RecipeType.create("sencly", "matrix_production", Batch.class);

    @Override public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("sencly", "matrix_plugin");
    }

    @Override public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new Category(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override public void registerRecipes(IRecipeRegistration registration) {
        registration.addRecipes(TYPE, MatrixManufacturer.RECIPES);
    }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalysts(TYPE, MatrixContent.LAB.get());
    }

    private record Category(IDrawable icon) implements IRecipeCategory<Batch> {
        Category(IGuiHelper gui) { this(gui.createDrawableItemLike(MatrixContent.LAB.get())); }
        @Override public RecipeType<Batch> getRecipeType() { return TYPE; }
        @Override public Component getTitle() { return MatrixContent.LAB.get().getName(); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return 140; }
        @Override public int getHeight() { return 54; }

        @Override public void setRecipe(IRecipeLayoutBuilder builder, Batch batch, IFocusGroup focus) {
            int x = 3 + (4 - batch.inputs().size()) * 9;
            for (String key : batch.inputs().keySet().stream().sorted().toList()) {
                builder.addInputSlot(x, 5).setStandardSlotBackground()
                    .addItemStack(new ItemStack(MatrixManufacturer.item(key), batch.inputs().get(key)));
                x += 19;
            }
            builder.addOutputSlot(116, 5).setOutputSlotBackground()
                .addItemStack(new ItemStack(MatrixManufacturer.item(batch.product()), MatrixManufacturer.OUTPUT_COUNT));
        }

        @Override public void createRecipeExtras(IRecipeExtrasBuilder extras, Batch batch, IFocusGroup focus) {
            extras.addRecipeArrow().setPosition(82, 5);
            int rate = MatrixManufacturer.RATE;
            var cost = Component.literal(rate + " FE/t  ·  " + batch.ticks() / 20 + " s  ·  " + rate * batch.ticks() + " FE");
            extras.addText(cost, getWidth(), 12).setPosition(0, 29)
                .setColor(0xFF353535).setTextAlignment(HorizontalAlignment.CENTER);
            if (MatrixManufacturer.requiredTech(batch.product()) != null) {
                var technology = new ItemStack(MatrixManufacturer.item(batch.product())).getHoverName();
                extras.addText(Component.translatable("jei.sencly.matrix.requires", technology), getWidth(), 12)
                    .setPosition(0, 41).setColor(0xFF8E5318).setTextAlignment(HorizontalAlignment.CENTER);
            }
        }
    }
}
