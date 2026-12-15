package plan.sencly;

import java.util.*;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import plan.sencly.ChemicalTower.Reaction;
import plan.sencly.MatrixManufacturer.Batch;
import plan.sencly.multiblock.MultiblockBlocks;

/**
 * Unified JEI plugin for Sencly's Project.
 * Registers:
 *  1. Matrix Research Station production (all 5 matrices in tier order Blue->Red->Yellow->Purple->Green)
 *  2. Chemical Reaction Tower (all 11 core + Stellaris dual-output reactions)
 *  3. Roller Crusher and Auto Smelter (shared in-game metal recipes)
 *  4. GTNH-style Multiblock Structure Preview (interactive 3D + Layer-by-Layer + Total BOM for all 6 multiblocks)
 *  5. Vanilla crafting and smelting links for Assembler Mk.I and Refiner Mk.I
 *  6. JEI Ingredient Information pages for off-world Raw Titanium, Dyson Swarm, Energy Exchanger & Structure Projector
 */
@JeiPlugin
public final class MatrixJei implements IModPlugin {
    static final RecipeType<Batch> MATRIX_TYPE = RecipeType.create("sencly", "matrix_production", Batch.class);
    static final RecipeType<Reaction> CHEM_TYPE = RecipeType.create("sencly", "chemical_reaction", Reaction.class);
    static final RecipeType<MetalRecipe> CRUSH_TYPE = RecipeType.create("sencly", "crushing", MetalRecipe.class);
    static final RecipeType<MetalRecipe> METAL_SMELTING_TYPE = RecipeType.create("sencly", "metal_smelting", MetalRecipe.class);
    static volatile mezz.jei.api.runtime.IJeiRuntime runtime;

    @Override public void onRuntimeAvailable(mezz.jei.api.runtime.IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
    }

    record MetalRecipe(Item input, Item output, int count) {}

    static List<MetalRecipe> metalRecipes(boolean crusher) {
        return Smelter.recipeInputs(crusher).stream()
            .map(input -> new MetalRecipe(input, Smelter.result(new ItemStack(input), crusher), crusher ? 2 : 1))
            .toList();
    }

    @Override public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("sencly", "matrix_plugin");
    }

    @Override public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(
            new MatrixCategory(gui),
            new ChemicalCategory(gui),
            new MetalCategory(gui, true),
            new MetalCategory(gui, false),
            new MultiblockJei.Category(gui)
        );
    }

    @Override public void registerRecipes(IRecipeRegistration registration) {
        // 1. Matrix production sorted cleanly in progression order (Blue -> Red -> Yellow -> Purple -> Green)
        List<String> matrixOrder = List.of(
            "sencly:matrix_blue", "sencly:matrix_red", "sencly:matrix_yellow",
            "sencly:matrix_purple", "sencly:matrix_green");
        List<Batch> orderedMatrices = new ArrayList<>(MatrixManufacturer.RECIPES);
        orderedMatrices.sort(Comparator.comparingInt(b -> {
            int idx = matrixOrder.indexOf(b.product());
            return idx < 0 ? 99 : idx;
        }));
        registration.addRecipes(MATRIX_TYPE, orderedMatrices);

        // 2. Chemical Reaction Tower (all core + Stellaris reactions in natural progression order!)
        List<String> chemOrder = List.of(
            "coal_coking", "sulfur_extraction", "sulfuric_acid", "refined_fuel",
            "plastic_sheet", "silicon_wafer", "chem_circuit", "chem_micro_crystal",
            "rocket_fuel_synthesis", "titanium_acid_leach", "desh_titanium_leach");
        List<Reaction> orderedChem = new ArrayList<>(ChemicalTower.REACTIONS);
        orderedChem.sort(Comparator.comparingInt(r -> {
            int idx = chemOrder.indexOf(r.id());
            return idx < 0 ? 99 : idx;
        }));
        registration.addRecipes(CHEM_TYPE, orderedChem);

        registerMetalRecipes(registration);

        // 4. GTNH Multiblock Structure Blueprints (all 6 multiblocks)
        registration.addRecipes(MultiblockJei.TYPE, MultiblockJei.entries());

        // 5. Key JEI Information pages so players never wonder how off-world / multiblock mechanics work!
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly_stellaris:raw_titanium")).ifPresent(ti ->
            registration.addIngredientInfo(new ItemStack(ti), VanillaTypes.ITEM_STACK,
                Component.literal("【异星粗钛获取途径】\n"
                    + "1. 月球（绯砂星）：开采月球戴斯矿石伴生 1× 异星粗钛（时运有效，勿用精准采集）。\n"
                    + "2. 火星：火星铊石矿石伴生 2× 异星粗钛。火星紫金矿石完整掉落，不伴生粗钛。\n"
                    + "3. 3D 恒星系空域：驾驶星际飞船用左键采矿激光直接开采富钛小行星。\n"
                    + "【提纯工艺】直烧 1× 钛锭 · 磨粉 2× 钛粉 · 化工反应塔酸浸 3× 钛粉 + 回收硫粉！")));
        registration.addIngredientInfo(new ItemStack(MultiblockBlocks.PROJECTOR.get()), VanillaTypes.ITEM_STACK,
            Component.literal("【全息结构投影仪（GTNH 风格）】\n"
                + "· 右键任意多方块主控：投射 20 秒 3D 蓝图虚影并诊断缺失方块。\n"
                + "· 潜行右键主控：自动消耗背包对应材料一键搭建完整结构。\n"
                + "· 在 JEI 中对本物品按 U 或对任意多方块主控按 R，即可查看 3D 成品、逐层切片与总材料清单！"));
        registration.addIngredientInfo(
            List.of(new ItemStack(TieredPower.EXCHANGER_BLOCK.get()), new ItemStack(TieredPower.ENERGY_CELL.get())),
            VanillaTypes.ITEM_STACK,
            Component.literal("【跨星运电系统（能量枢纽 + 工业蓄电池）】\n"
                + "· 空手潜行右键能量枢纽可切换「充电模式」与「放电模式」（双向 400 FE/t）。\n"
                + "· 单枚工业蓄电池可储电 200,000 FE；母星充满后运至隔壁星放电，即可驱动异星钛产线，并支持 ILS 星际物流塔全自动跨星调运。"));
        registration.addIngredientInfo(
            List.of(new ItemStack(DysonSwarm.RAIL_EJECTOR.get()), new ItemStack(DysonSwarm.RAY_RECEIVER.get()),
                new ItemStack(DysonSwarm.SOLAR_SAIL.get()), new ItemStack(DysonSwarm.GRAVITON_LENS.get())),
            VanillaTypes.ITEM_STACK,
            Component.literal("【中期戴森云工程】\n"
                + "· 3×3×5 电磁轨道弹射器（顶部露天）：消耗 12,000 FE 与太阳帆射入恒星轨道，在 3D 星海可见旋转戴森云光环。\n"
                + "· 3×3×5 射线接收站（顶部露天）：接收在轨太阳帆能量，单台 176~6,400 FE/t；装入引力透镜增幅 1.5 倍（最高 9,600 FE/t）。"));
    }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalysts(MATRIX_TYPE, MatrixContent.LAB.get());
        registration.addRecipeCatalysts(CHEM_TYPE, ChemicalTower.REACTOR.get(), ChemicalTower.CHEM_CASING.get());
        registerMetalCatalysts(registration);

        // Multiblock Structure Preview catalysts: Projector + all 6 controllers!
        registration.addRecipeCatalysts(MultiblockJei.TYPE,
            MultiblockBlocks.PROJECTOR.get(),
            MatrixContent.LAB.get(),
            ChemicalTower.REACTOR.get(),
            LogisticsTower.PLANETARY.get(),
            LogisticsTower.INTERSTELLAR.get(),
            DysonSwarm.RAIL_EJECTOR.get(),
            DysonSwarm.RAY_RECEIVER.get());

        // Native crafting & smelting machine catalysts
        registration.addRecipeCatalysts(RecipeTypes.CRAFTING, Industry.ASSEMBLER.get());
    }

    static void registerMetalRecipes(IRecipeRegistration registration) {
        registration.addRecipes(CRUSH_TYPE, metalRecipes(true));
        registration.addRecipes(METAL_SMELTING_TYPE, metalRecipes(false));
    }

    static void registerMetalCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalysts(CRUSH_TYPE, Industry.CRUSHER.get());
        registration.addRecipeCatalysts(METAL_SMELTING_TYPE, Industry.SMELTER.get());
        registration.addRecipeCatalysts(RecipeTypes.SMELTING, Industry.REFINER.get());
    }

    private record MatrixCategory(IDrawable icon) implements IRecipeCategory<Batch> {
        MatrixCategory(IGuiHelper gui) { this(gui.createDrawableItemLike(MatrixContent.LAB.get())); }
        @Override public RecipeType<Batch> getRecipeType() { return MATRIX_TYPE; }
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

    private record ChemicalCategory(IDrawable icon) implements IRecipeCategory<Reaction> {
        ChemicalCategory(IGuiHelper gui) { this(gui.createDrawableItemLike(ChemicalTower.REACTOR.get())); }
        @Override public RecipeType<Reaction> getRecipeType() { return CHEM_TYPE; }
        @Override public Component getTitle() { return Component.translatable("jei.sencly.chemical.title"); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return 158; }
        @Override public int getHeight() { return 58; }

        @Override public void setRecipe(IRecipeLayoutBuilder builder, Reaction r, IFocusGroup focus) {
            List<String> keys = r.inputs().keySet().stream().sorted().toList();
            int startX = 4 + Math.max(0, 3 - keys.size()) * 9;
            int x = startX;
            for (String key : keys) {
                Item item = ChemicalTower.item(key);
                if (item != Items.AIR) {
                    builder.addInputSlot(x, 6).setStandardSlotBackground()
                        .addItemStack(new ItemStack(item, r.inputs().get(key)));
                }
                x += 20;
            }
            Item primary = ChemicalTower.item(r.primary());
            if (primary != Items.AIR && r.primaryCount() > 0) {
                builder.addOutputSlot(102, 6).setOutputSlotBackground()
                    .addItemStack(new ItemStack(primary, r.primaryCount()));
            }
            Item byp = ChemicalTower.item(r.byproduct());
            if (byp != Items.AIR && r.byproductCount() > 0) {
                builder.addOutputSlot(128, 6).setStandardSlotBackground()
                    .addItemStack(new ItemStack(byp, r.byproductCount()));
            }
        }

        @Override public void createRecipeExtras(IRecipeExtrasBuilder extras, Reaction r, IFocusGroup focus) {
            extras.addRecipeArrow().setPosition(70, 7);
            int rate = ChemicalTower.RATE;
            var cost = Component.literal(rate + " FE/t  ·  " + (r.ticks() / 20.0) + " s  ·  " + (rate * r.ticks()) + " FE");
            extras.addText(cost, getWidth(), 12).setPosition(0, 31)
                .setColor(0xFF353535).setTextAlignment(HorizontalAlignment.CENTER);
            String note = (!r.byproduct().isEmpty() && r.byproductCount() > 0)
                ? "3×3×3 化工塔 · 右侧副产 · 叠层提速"
                : "3×3×3 化工塔 · 可叠 4 层提速 2.5×";
            extras.addText(Component.literal(note), getWidth(), 12).setPosition(0, 44)
                .setColor(0xFF0F766E).setTextAlignment(HorizontalAlignment.CENTER);
        }
    }

    private record MetalCategory(IDrawable icon, boolean crusher) implements IRecipeCategory<MetalRecipe> {
        MetalCategory(IGuiHelper gui, boolean crusher) {
            this(gui.createDrawableItemLike(crusher ? Industry.CRUSHER.get() : Industry.SMELTER.get()), crusher);
        }
        @Override public RecipeType<MetalRecipe> getRecipeType() { return crusher ? CRUSH_TYPE : METAL_SMELTING_TYPE; }
        @Override public Component getTitle() { return (crusher ? Industry.CRUSHER.get() : Industry.SMELTER.get()).getName(); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return 126; }
        @Override public int getHeight() { return 46; }

        @Override public void setRecipe(IRecipeLayoutBuilder builder, MetalRecipe r, IFocusGroup focus) {
            builder.addInputSlot(14, 6).setStandardSlotBackground().addItemStack(new ItemStack(r.input(), 1));
            builder.addOutputSlot(90, 6).setOutputSlotBackground().addItemStack(new ItemStack(r.output(), r.count()));
        }

        @Override public void createRecipeExtras(IRecipeExtrasBuilder extras, MetalRecipe r, IFocusGroup focus) {
            extras.addRecipeArrow().setPosition(50, 7);
            extras.addText(Component.literal(crusher ? "1 s · 1 煤/木炭可破 8 份粗矿" : "1 s · 1 煤/木炭可炼 8 份矿料"), getWidth(), 12).setPosition(0, 30)
                .setColor(0xFF353535).setTextAlignment(HorizontalAlignment.CENTER);
        }
    }
}
