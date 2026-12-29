package plan.sencly;

import static plan.sencly.Words.tr;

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
import mezz.jei.api.registration.IIngredientAliasRegistration;
import mezz.jei.api.registration.IModInfoRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import plan.sencly.research.StudyOrders.Batch;
import plan.sencly.multiblock.MultiblockBlocks;

/**
 * Unified JEI plugin for Sencly's Project.
 * Registers:
 *  1. Matrix Research Station production (all 5 matrices in tier order Blue->Red->Yellow->Purple->Green)
 *  2. Chemical Reaction Tower (all 11 core + Stellaris dual-output reactions)
 *  3. Roller Crusher and Auto Smelter (shared in-game metal recipes)
 *  4. modular Multiblock Structure Preview (interactive 3D + Layer-by-Layer + Total BOM for all 7 multiblocks)
 *  5. Dedicated assembly jobs and the vanilla smelting link for Refiner Mk.I
 *  6. JEI Ingredient Information pages for off-world Raw Titanium, Dyson Swarm, Energy Exchanger & Structure Projector
 */
@JeiPlugin
public final class MatrixJei implements IModPlugin {
    static final RecipeType<Batch> MATRIX_TYPE = RecipeType.create("sencly", "matrix_production", Batch.class);
    static final RecipeType<MetalRecipe> CRUSH_TYPE = RecipeType.create("sencly", "crushing", MetalRecipe.class);
    static final RecipeType<MetalRecipe> METAL_SMELTING_TYPE = RecipeType.create("sencly", "metal_smelting", MetalRecipe.class);
    static final RecipeType<AssemblyJob> ASSEMBLY_TYPE = RecipeType.create("sencly", "assembly", AssemblyJob.class);
    static final RecipeType<AssemblyJob> COMPAT_TYPE = RecipeType.create("sencly", "assembly_oritech", AssemblyJob.class);
    static volatile mezz.jei.api.runtime.IJeiRuntime runtime;

    @Override public void onRuntimeAvailable(mezz.jei.api.runtime.IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
        // Keep the legacy block searchable for old saves; only retire its processing tab.
        var manager = jeiRuntime.getRecipeManager();
        manager.getRecipeType(ResourceLocation.parse("oritech:assembler")).ifPresent(manager::hideRecipeCategory);
    }

    @Override public void onRuntimeUnavailable() {
        runtime = null;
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

    @Override public void registerModInfo(IModInfoRegistration registration) {
        registration.addModAliases("sencly", alias("name"),alias("title"));
        if (BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("sencly_stellaris:star_chart"))) {
            registration.addModAliases("sencly_stellaris",alias("name"),alias("title"));
        }
        registration.addModAliases("create",alias("create"));
    }

    // Plain searches narrow the catalog by job. No ingredient, recipe or upstream name is replaced.
    @Override public void registerIngredientAliases(IIngredientAliasRegistration registration) {
        for(var device:ProcessSeries.ALL)route(registration,"family_"+device.id(),device.id());
        route(registration,"smelting","induction_furnace","induction_coil","phase_coil","alloy_steel","silicon_boule","stellar_alloy");
        route(registration,"precision","lithography_array","clean_filter","clean_casing","focus_array","photoresist","logic_die","flight_computer","quantum_core");
        route(registration,"orbit","orbital_line","line_arm","line_rail","titanium_frame","stellar_frame","warp_drive");
        route(registration, "mining", "terminal", "visor", "visor_mk2", "extractor", "extractor_mk2",
            "miner", "miner_mk2","miner_mk3","extractor_mk3","crusher","smelter","refiner","wash_plant","mining_field",
            "iron_deposit","copper_deposit","redstone_deposit","coal_deposit","titanium_deposit","oil_deposit",
            "banded_deposit","auriferous_deposit","sulfide_deposit","prism_deposit","ironsand_deposit");
        route(registration, "defense", "terminal", "star_core", "sencly_outpost:relay", "sencly_outpost:arc_sentry",
            "sencly_outpost:coil_round", "power_cable", "belt", "splitter");
        route(registration, "cargo", "belt", "timing_belt", "maglev_belt", "pair_loader", "pair_unloader", "splitter", "sorter", "warehouse", "line_probe", "jam_alarm",
            "fluid_tank","fluid_pipe","fluid_pump","gas_pipe","gas_holder","gas_pump","handoff","planetary_tower","interstellar_tower",
            "logistics_drone", "logistics_vessel", "logistics_casing");
        route(registration, "power", "coal_generator", "wind_turbine", "solar_panel", "thermal_generator",
            "power_cable", "power_pole", "wire_spool", "accumulator", "power_cell", "charging_dock",
            "transformer", "gas_turbine", "combined_cycle", "plant_cable", "grid_cable", "transit_cable", "superconducting_link",
            "plant_cell", "grid_cell", "transit_cell", "energy_exchanger", "energy_cell", "energy_hatch", "plant_power_inlet", "grid_power_inlet", "transit_power_inlet", "ray_receiver");
        route(registration, "craft", "assembler", "machine_frame", "copper_wire", "coil", "motor",
            "circuit","circuit_board","coated_board","micro_crystal","processor","vacuum_tube","orbital_line","line_arm","servo_press","shipyard");
        route(registration, "sample", "matrix_lab", "power_data", "material_data", "fabrication_data",
            "routing_data", "orbital_data", "deep_space_data", "energy_substrate", "structure_substrate");
        route(registration, "chemical", "chemical_reactor", "chem_casing", "graphite", "sulfur_dust",
            "sulfuric_acid", "refined_fuel", "plastic_sheet", "silicon_wafer", "graphene", "carbon_nanotube",
            "organic_crystal", "titanium_crystal", "casimir_crystal", "strange_matter", "antimatter",
            "critical_photon", "annihilation_sphere", "antimatter_fuel_rod", "deep_space_data", "artificial_star_core");
        route(registration, "part", ProductionParts.ALL);
        route(registration, "build", "structure_projector", "machine_casing", "research_glass",
            "energy_hatch", "plant_power_inlet", "grid_power_inlet", "transit_power_inlet", "item_hatch", "chem_casing", "logistics_casing", "dyson_casing",
            "matrix_lab", "chemical_reactor", "planetary_tower", "interstellar_tower",
            "rail_ejector","vertical_silo","ray_receiver","shipyard","construction_crate","liquid_inlet","gas_inlet","liquid_outlet","gas_outlet","input_bus","output_bus");
        route(registration, "space", "sencly_stellaris:star_chart", "sencly_stellaris:orbital_thruster",
            "shipyard", "titanium_deposit", "sencly_stellaris:raw_titanium", "sencly_stellaris:titanium_dust",
            "sencly_stellaris:titanium_ingot", "sencly_stellaris:titanium_alloy", "refined_fuel",
            "space_warper", "solar_sail", "graviton_lens", "carrier_rocket", "rail_ejector",
            "vertical_silo", "ray_receiver");
    }

    private static String alias(String name){return tr("alias."+name).getString();}
    private static void route(IIngredientAliasRegistration registration, String name, String... ids) {
        String alias=alias(name);
        for (String id : ids) {
            ResourceLocation key = ResourceLocation.parse(id.contains(":") ? id : "sencly:" + id);
            BuiltInRegistries.ITEM.getOptional(key).ifPresent(item -> registration.addAlias(new ItemStack(item), alias));
        }
    }

    @Override public void registerCategories(IRecipeCategoryRegistration registration) {
        ProcessJei.categories(registration);
        IGuiHelper gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(
            new AssemblyCategory(gui, ASSEMBLY_TYPE),
            new AssemblyCategory(gui, COMPAT_TYPE),
            new MatrixCategory(gui),new GenerationJei(gui),
            new MetalCategory(gui, true),
            new MetalCategory(gui, false),
            new WorksCategory(gui,0), new WorksCategory(gui,1), new WorksCategory(gui,2),
            new MultiblockJei.Category(gui)
        );
    }

    @Override public void registerRecipes(IRecipeRegistration registration) {
        var level=Minecraft.getInstance().level;
        if(level!=null) for(int i=0;i<3;i++)
            registration.addRecipes(worksType(i),Fabricator.recipes(level,i).stream().map(h->h.value()).toList());
        // Samples are ordered by research tier, including optional flight research.
        List<String> matrixOrder = List.of(
            "sencly:power_data", "sencly:material_data", "sencly:fabrication_data",
            "sencly:routing_data", "sencly:orbital_data", "sencly:deep_space_data");
        List<Batch> orderedMatrices = new ArrayList<>(MatrixManufacturer.RECIPES);
        // Optional modules can be absent. Never show a machine card with missing inputs.
        orderedMatrices.removeIf(b -> MatrixManufacturer.item(b.product()) == Items.AIR
            || b.inputs().keySet().stream().anyMatch(k -> MatrixManufacturer.item(k) == Items.AIR));
        orderedMatrices.sort(Comparator.comparingInt(b -> {
            int idx = matrixOrder.indexOf(b.product());
            return idx < 0 ? 99 : idx;
        }));
        registration.addRecipes(MATRIX_TYPE, orderedMatrices);

        ProcessJei.orders(registration);
        GenerationJei.orders(registration);
        registerMetalRecipes(registration);
        registerAssembly(registration);

        // 4. Multiblock structure blueprints
        registration.addRecipes(MultiblockJei.TYPE, MultiblockJei.entries());

        registration.addIngredientInfo(new ItemStack(Sencly.TERMINAL.get()), VanillaTypes.ITEM_STACK,
            tr("jei.find",alias("name"),alias("mining"),alias("cargo"),alias("build")));
        registration.addIngredientInfo(new ItemStack(Industry.ASSEMBLER.get()), VanillaTypes.ITEM_STACK,
            tr("jei.assembly"));
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("oritech:assembler_block")).ifPresent(old ->
            registration.addIngredientInfo(new ItemStack(old), VanillaTypes.ITEM_STACK,
                tr("jei.retired")));
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly_stellaris:raw_titanium")).ifPresent(ti ->
            registration.addIngredientInfo(new ItemStack(ti), VanillaTypes.ITEM_STACK,
                tr("jei.titanium")));
        registration.addIngredientInfo(new ItemStack(MultiblockBlocks.PROJECTOR.get()), VanillaTypes.ITEM_STACK,
            tr("jei.projector"));
        registration.addIngredientInfo(
            List.of(new ItemStack(TieredPower.EXCHANGER_BLOCK.get()), new ItemStack(TieredPower.ENERGY_CELL.get())),
            VanillaTypes.ITEM_STACK,
            tr("jei.exchange",TieredPower.EXCHANGER_RATE,Production.number(TieredPower.CELL_CAP)));
        registration.addIngredientInfo(
            List.of(new ItemStack(TieredPower.THERMAL_BLOCK.get()), new ItemStack(ChemicalTower.REFINED_FUEL.get()),
                new ItemStack(ChemicalTower.GRAPHITE.get())),
            VanillaTypes.ITEM_STACK,
            tr("jei.thermal",TieredPower.THERMAL_RATE,
                Production.number(TieredPower.thermalBurnTicks(new ItemStack(Items.COAL))*TieredPower.THERMAL_RATE),
                Production.number(TieredPower.thermalBurnTicks(new ItemStack(ChemicalTower.GRAPHITE.get()))*TieredPower.THERMAL_RATE),
                Production.number(TieredPower.thermalBurnTicks(new ItemStack(ChemicalTower.REFINED_FUEL.get()))*TieredPower.THERMAL_RATE)));
        registration.addIngredientInfo(
            List.of(new ItemStack(LogisticsTower.PLANETARY.get()), new ItemStack(LogisticsTower.INTERSTELLAR.get()),
                new ItemStack(LogisticsTower.DRONE.get()), new ItemStack(LogisticsTower.VESSEL.get())),
            VanillaTypes.ITEM_STACK,
            tr("jei.freight"));
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly_stellaris:star_chart")).ifPresent(chart ->
            registration.addIngredientInfo(List.of(new ItemStack(chart), new ItemStack(ProcessMachines.BLOCKS.get("shipyard").get()), new ItemStack(Sencly.WARPER.get())),
                VanillaTypes.ITEM_STACK,
                tr("jei.flight",net.minecraft.network.chat.Component.keybind("key.sencly_stellaris.chart"))));
        registration.addIngredientInfo(
            List.of(new ItemStack(DysonSwarm.RAIL_EJECTOR.get()), new ItemStack(DysonSwarm.VERTICAL_SILO.get()),
                new ItemStack(DysonSwarm.RAY_RECEIVER.get()), new ItemStack(DysonSwarm.SOLAR_SAIL.get()),
                new ItemStack(DysonSwarm.CARRIER_ROCKET.get()), new ItemStack(DysonSwarm.GRAVITON_LENS.get())),
            VanillaTypes.ITEM_STACK,
            tr("jei.orbit"));
    }

    @Override public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        OrderTransfer.register(registration);
    }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (int i=0;i<3;i++) registration.addRecipeCatalyst(worksIcon(i),worksType(i));
        registration.addRecipeCatalysts(MATRIX_TYPE, MatrixContent.LAB.get());
        ProcessJei.machines(registration);
        GenerationJei.plants().forEach(b->registration.addRecipeCatalyst(b,GenerationJei.TYPE));
        registerMetalCatalysts(registration);

        registration.addRecipeCatalysts(MultiblockJei.TYPE,MultiblockBlocks.PROJECTOR.get());
        for(var bp:plan.sencly.multiblock.MultiblockBlueprint.ALL)
            registration.addRecipeCatalyst(MultiblockJei.blockOf(bp.controllerId()),MultiblockJei.TYPE);

        // The Mk.I accepts only a subset of workbench recipes, not the entire CRAFTING tab.
        registration.addRecipeCatalysts(ASSEMBLY_TYPE, Industry.ASSEMBLER.get());
        registration.addRecipeCatalysts(COMPAT_TYPE, Industry.ASSEMBLER.get());
    }

    record AssemblyJob(ResourceLocation id, List<Ingredient> inputs, ItemStack output, int ticks, String gate) {}

    private static void registerAssembly(IRecipeRegistration registration) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        // Read the synchronized recipe book, including pack changes and ingredient alternatives.
        var jobs = new ArrayList<AssemblyJob>();
        for (var holder : level.getRecipeManager().getAllRecipesFor(AssemblyRecipe.TYPE)) {
            if (!(holder.value() instanceof AssemblyRecipe recipe)) continue;
            var inputs = recipe.getIngredients();
            var output = recipe.getResultItem(level.registryAccess());
            if (inputs.size() != 4 || output.isEmpty() || inputs.stream().anyMatch(i -> i.getItems().length == 0)) continue;
            jobs.add(new AssemblyJob(holder.id(), List.copyOf(inputs), output.copy(), recipe.ticks(), recipe.requiredResearch()));
        }
        var order = List.of("mix_board", "coat_board", "etch_circuit", "vacuum_tube", "micro_crystal", "processor");
        jobs.sort(Comparator.comparingInt((AssemblyJob job) -> {
            int index = order.indexOf(job.id().getPath());
            return index < 0 ? order.size() : index;
        }).thenComparing(AssemblyJob::id));
        var pages = jobs.stream().collect(java.util.stream.Collectors.partitioningBy(job ->
            job.id().getPath().startsWith("station/")));
        registration.addRecipes(ASSEMBLY_TYPE, pages.get(false));
        registration.addRecipes(COMPAT_TYPE, pages.get(true));
    }

    private record AssemblyCategory(IDrawable icon, RecipeType<AssemblyJob> type) implements IRecipeCategory<AssemblyJob> {
        AssemblyCategory(IGuiHelper gui, RecipeType<AssemblyJob> type) {
            this(gui.createDrawableItemLike(Industry.ASSEMBLER.get()), type);
        }
        @Override public RecipeType<AssemblyJob> getRecipeType() { return type; }
        @Override public Component getTitle() {
            return tr(type==ASSEMBLY_TYPE?"jei.station":"jei.station_other");
        }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return 144; }
        @Override public int getHeight() { return 71; }
        @Override public ResourceLocation getRegistryName(AssemblyJob job) { return job.id(); }

        @Override public void setRecipe(IRecipeLayoutBuilder builder, AssemblyJob job, IFocusGroup focus) {
            for (int i = 0; i < 4; i++) {
                builder.addInputSlot(16 + 19 * (i % 2), 3 + 19 * (i / 2))
                    .setStandardSlotBackground().addIngredients(job.inputs().get(i));
            }
            builder.addOutputSlot(107, 13).setOutputSlotBackground().addItemStack(job.output());
        }

        @Override public void createRecipeExtras(IRecipeExtrasBuilder extras, AssemblyJob job, IFocusGroup focus) {
            extras.addRecipeArrow().setPosition(65, 13);
            if (!job.gate().isBlank()) extras.addText(Component.translatable(plan.sencly.research.ResearchTree.NODES.get(job.gate()).titleKey()),getWidth(),11)
                .setPosition(0,58).setColor(0xFF315579).setTextAlignment(HorizontalAlignment.CENTER);
            int effTicks = ((job.ticks() + Machine.STEP - 1) / Machine.STEP) * Machine.STEP;
            double secs = effTicks / 20.0;
            double perMin = 1200.0 * job.output().getCount() / Math.max(1, effTicks);
            String rateStr = perMin == Math.rint(perMin) ? Long.toString((long) perMin) : String.format(Locale.ROOT, "%.1f", perMin);
            extras.addText(tr("jei.batch_rate", job.ticks() * 20, String.format(Locale.ROOT, "%.1f", secs), rateStr), getWidth(), 12)
                .setPosition(0, 45).setColor(0xFF0F766E).setTextAlignment(HorizontalAlignment.CENTER);
        }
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
            double secs = batch.ticks() / 20.0;
            double perMin = 1200.0 * MatrixManufacturer.OUTPUT_COUNT / Math.max(1, batch.ticks());
            String rateStr = perMin == Math.rint(perMin) ? Long.toString((long) perMin) : String.format(Locale.ROOT, "%.1f", perMin);
            var cost = Component.literal(rate + " FE/t · " + String.format(Locale.ROOT, "%.1f", secs) + " 秒 · " + rateStr + "/分");
            extras.addText(cost, getWidth(), 12).setPosition(0, 29)
                .setColor(0xFF353535).setTextAlignment(HorizontalAlignment.CENTER);
            if (batch.needsTower()) {
                var technology=Component.translatable("research.sencly."+batch.gate());
                extras.addText(Component.translatable("jei.sencly.matrix.requires", technology), getWidth(), 12)
                    .setPosition(0, 41).setColor(0xFF8E5318).setTextAlignment(HorizontalAlignment.CENTER);
            } else {
                double benchPerMin = perMin * 0.5;
                String benchRate = benchPerMin == Math.rint(benchPerMin) ? Long.toString((long) benchPerMin) : String.format(Locale.ROOT, "%.1f", benchPerMin);
                extras.addText(tr("jei.bench_rate", String.format(Locale.ROOT, "%.1f", batch.ticks() / 10.0), benchRate), getWidth(), 12)
                    .setPosition(0, 41).setColor(0xFF0F766E).setTextAlignment(HorizontalAlignment.CENTER);
            }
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
            extras.addText(tr("jei.solid",Machine.PER_COAL),getWidth(),12).setPosition(0,30)
                .setColor(0xFF353535).setTextAlignment(HorizontalAlignment.CENTER);
        }
    }
    static RecipeType<FabricationRecipe> worksType(int i) {
        return RecipeType.create("sencly",Fabricator.STATIONS.get(i),FabricationRecipe.class);
    }
    private static ItemStack worksIcon(int i) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("sencly:"+Fabricator.STATIONS.get(i))));
    }
    private record WorksCategory(IDrawable icon,int station) implements IRecipeCategory<FabricationRecipe> {
        WorksCategory(IGuiHelper gui,int i) { this(gui.createDrawableItemStack(worksIcon(i)),i); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public RecipeType<FabricationRecipe> getRecipeType(){return worksType(station);}
        @Override public Component getTitle(){return worksIcon(station).getHoverName();}
        @Override public int getWidth(){return 156;}
        @Override public int getHeight(){return 95;}
        @Override public void setRecipe(IRecipeLayoutBuilder b,FabricationRecipe r,IFocusGroup focus) {
            for(int i=0;i<r.inputs().size();i++) b.addInputSlot(5+19*(i%4),4+20*(i/4))
                .setStandardSlotBackground().addItemStack(r.inputs().get(i));
            b.addOutputSlot(120,14).setOutputSlotBackground().addItemStack(r.result());
        }
        @Override public void createRecipeExtras(IRecipeExtrasBuilder b,FabricationRecipe r,IFocusGroup focus) {
            b.addRecipeArrow().setPosition(86,14);
            double secs = r.ticks() / 20.0;
            double perMin = 1200.0 * r.result().getCount() / Math.max(1, r.ticks());
            String rateStr = perMin == Math.rint(perMin) ? Long.toString((long) perMin) : String.format(Locale.ROOT, "%.1f", perMin);
            Component[] lines={Component.literal(r.rate()+" FE/t · "+String.format(Locale.ROOT,"%.1f",secs)+" 秒 · "+rateStr+"/分"),
                Component.translatable("research.sencly."+r.requires()),
                Component.translatable("works.sencly."+(r.hot()?"jei_phase":station==1?"jei_clean":station==2?"jei_line":"jei_heat"),r.sections()),
                Component.translatable("works.sencly.inlet",GridPhysics.inletMark(r.rate()))};
            for(int i=0;i<lines.length;i++) b.addText(lines[i],getWidth(),12)
                .setPosition(0,45+12*i).setTextAlignment(HorizontalAlignment.CENTER).setColor(i==0?0xFF0F766E:0xFF374861);
        }
    }
}
