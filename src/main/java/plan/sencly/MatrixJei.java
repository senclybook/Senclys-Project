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
import mezz.jei.api.registration.IIngredientAliasRegistration;
import mezz.jei.api.registration.IModInfoRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import plan.sencly.ChemicalTower.Reaction;
import plan.sencly.MatrixManufacturer.Batch;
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
    static final RecipeType<Reaction> CHEM_TYPE = RecipeType.create("sencly", "chemical_reaction", Reaction.class);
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
        registration.addModAliases("sencly", "天书", "天书工程");
        if (BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("sencly_stellaris:starship"))) {
            registration.addModAliases("sencly_stellaris", "天书", "天书工程");
        }
        registration.addModAliases("create", "机械动力");
    }

    // Plain searches narrow the catalog by job. No ingredient, recipe or upstream name is replaced.
    @Override public void registerIngredientAliases(IIngredientAliasRegistration registration) {
        route(registration,"天书冶金","induction_furnace","induction_coil","phase_coil","alloy_steel","silicon_boule","stellar_alloy");
        route(registration,"天书精密","lithography_array","clean_filter","clean_casing","focus_array","photoresist","logic_die","flight_computer","quantum_core");
        route(registration,"天书轨道","orbital_line","line_arm","line_rail","titanium_frame","stellar_frame","warp_drive");
        route(registration, "天书采矿", "terminal", "visor", "visor_mk2", "extractor", "extractor_mk2",
            "miner", "miner_mk2", "crusher", "smelter", "refiner",
            "iron_deposit", "copper_deposit", "redstone_deposit", "coal_deposit", "titanium_deposit");
        route(registration, "天书前哨", "terminal", "star_core", "sencly_outpost:relay", "sencly_outpost:arc_sentry",
            "sencly_outpost:coil_round", "power_cable", "belt", "splitter");
        route(registration, "天书物流", "belt", "timing_belt", "maglev_belt", "pair_loader", "pair_unloader", "splitter", "sorter", "warehouse", "line_probe", "jam_alarm",
            "fluid_tank", "fluid_pipe", "fluid_pump", "planetary_tower", "interstellar_tower",
            "logistics_drone", "logistics_vessel", "logistics_casing");
        route(registration, "天书供电", "coal_generator", "wind_turbine", "solar_panel", "thermal_generator",
            "power_cable", "power_pole", "wire_spool", "accumulator", "power_cell", "charging_dock",
            "transformer", "gas_turbine", "combined_cycle", "plant_cable", "grid_cable", "transit_cable", "superconducting_link",
            "plant_cell", "grid_cell", "transit_cell", "energy_exchanger", "energy_cell", "energy_hatch", "plant_power_inlet", "grid_power_inlet", "transit_power_inlet", "ray_receiver");
        route(registration, "天书装配", "assembler", "machine_frame", "copper_wire", "coil", "motor",
            "circuit", "circuit_board", "coated_board", "micro_crystal", "processor", "turbine", "vacuum_tube");
        route(registration, "天书矩阵", "matrix_lab", "power_data", "material_data", "fabrication_data",
            "routing_data", "orbital_data", "deep_space_data", "energy_substrate", "structure_substrate");
        route(registration, "天书化工", "chemical_reactor", "chem_casing", "graphite", "sulfur_dust",
            "sulfuric_acid", "refined_fuel", "plastic_sheet", "silicon_wafer", "graphene", "carbon_nanotube",
            "organic_crystal", "titanium_crystal", "casimir_crystal", "strange_matter", "antimatter",
            "critical_photon", "annihilation_sphere", "antimatter_fuel_rod", "deep_space_data", "artificial_star_core");
        route(registration, "工业零部件", ProductionParts.ALL);
        route(registration, "天书建塔", "structure_projector", "machine_casing", "research_glass",
            "energy_hatch", "plant_power_inlet", "grid_power_inlet", "transit_power_inlet", "item_hatch", "chem_casing", "logistics_casing", "dyson_casing",
            "matrix_lab", "chemical_reactor", "planetary_tower", "interstellar_tower",
            "rail_ejector", "vertical_silo", "ray_receiver");
        route(registration, "天书航天", "sencly_stellaris:star_chart", "sencly_stellaris:orbital_thruster",
            "sencly_stellaris:starship", "titanium_deposit", "sencly_stellaris:raw_titanium", "sencly_stellaris:titanium_dust",
            "sencly_stellaris:titanium_ingot", "sencly_stellaris:titanium_alloy", "refined_fuel",
            "space_warper", "solar_sail", "graviton_lens", "carrier_rocket", "rail_ejector",
            "vertical_silo", "ray_receiver");
    }

    private static void route(IIngredientAliasRegistration registration, String alias, String... ids) {
        for (String id : ids) {
            ResourceLocation key = ResourceLocation.parse(id.contains(":") ? id : "sencly:" + id);
            BuiltInRegistries.ITEM.getOptional(key).ifPresent(item -> registration.addAlias(new ItemStack(item), alias));
        }
    }

    @Override public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(
            new AssemblyCategory(gui, ASSEMBLY_TYPE),
            new AssemblyCategory(gui, COMPAT_TYPE),
            new MatrixCategory(gui),
            new ChemicalCategory(gui),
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
        // 1. Matrix production sorted cleanly in progression order (Blue -> Red -> Yellow -> Purple -> Green)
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

        // 2. Chemical Reaction Tower (all core + Stellaris reactions in natural progression order!)
        List<String> chemOrder = List.of(
            "coal_coking", "sulfur_extraction", "sulfuric_acid", "refined_fuel",
            "plastic_sheet", "silicon_wafer", "chem_circuit", "chem_micro_crystal",
            "graphene_exfoliation", "carbon_nanotube", "organic_crystal", "titanium_crystal",
            "casimir_crystal", "strange_matter", "antimatter", "critical_photon", "annihilation_sphere",
            "antimatter_fuel_rod", "rocket_fuel_synthesis", "titanium_acid_leach", "desh_titanium_leach");
        List<Reaction> orderedChem = new ArrayList<>(ChemicalTower.REACTIONS);
        orderedChem.removeIf(r -> ChemicalTower.item(r.primary()) == Items.AIR
            || (r.byproductCount() > 0 && ChemicalTower.item(r.byproduct()) == Items.AIR)
            || r.inputs().keySet().stream().anyMatch(k -> ChemicalTower.item(k) == Items.AIR));
        orderedChem.sort(Comparator.comparingInt(r -> {
            int idx = chemOrder.indexOf(r.id());
            return idx < 0 ? 99 : idx;
        }));
        registration.addRecipes(CHEM_TYPE, orderedChem);

        registerMetalRecipes(registration);
        registerAssembly(registration);

        // 4. Multiblock structure blueprints
        registration.addRecipes(MultiblockJei.TYPE, MultiblockJei.entries());

        registration.addIngredientInfo(new ItemStack(Sencly.TERMINAL.get()), VanillaTypes.ITEM_STACK,
            Component.literal("在搜索框输入 @天书，只看本包的设备和材料。换成 @机械动力 或 @oritech 就能单独查对应模组。\n"
                + "找一条产线？直接搜下面的词，不加 @：\n"
                + "天书采矿　天书供电　天书装配\n天书物流　天书化工　天书矩阵\n天书建塔　天书航天\n"
                + "鼠标指向物品，按 R 查做法，按 U 查用途。清空搜索框可看全部。"));
        registration.addIngredientInfo(new ItemStack(Industry.ASSEMBLER.get()), VanillaTypes.ITEM_STACK,
            Component.literal("第一块电路板还没做出来？主手拿星港调度器，副手留空，潜行右键装配台，切到需要的预设。\n"
                + "有成品后，副手拿一件样品再操作，就能直接选。\n"
                + "四格装配先通电。按 U 查配方，天书和 Oritech 零件分两页，都用这台机器。普通工作台配方也能选，但不接返还空桶等容器的活。"
                + "有科技要求的配方，先让本队解锁。"));
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("oritech:assembler_block")).ifPresent(old ->
            registration.addIngredientInfo(new ItemStack(old), VanillaTypes.ITEM_STACK,
                Component.literal("这台装配器已停用。先取走机内物料，旧机器可以留着。"
                    + "搜「天书装配」，在装配台 Mk.I 上按 R 查做法。")));
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly_stellaris:raw_titanium")).ifPresent(ti ->
            registration.addIngredientInfo(new ItemStack(ti), VanillaTypes.ITEM_STACK,
                Component.literal("【异星粗钛获取途径】\n"
                    + "1. 月球和火星的新地形有紫色露天钛矿。戴航天头盔、背包带目镜，长按 F 扫描。用激光取样或在矿格正上方放矿机。\n"
                    + "2. 戴斯矿伴生 1 份，火星铊石矿伴生 2 份。要挖出原矿，勿用精准采集。火星紫金矿不伴生。\n"
                    + "3. 3D 恒星系空域：驾驶星际飞船用左键采矿激光直接开采富钛小行星。\n"
                    + "【提纯工艺】直烧 1× 钛锭 · 磨粉 2× 钛粉 · 化工反应塔酸浸 3× 钛粉 + 回收硫粉。")));
        registration.addIngredientInfo(new ItemStack(MultiblockBlocks.PROJECTOR.get()), VanillaTypes.ITEM_STACK,
            Component.literal("【看蓝图和搭建】\n"
                + "· 右键任意多方块主控：投射 20 秒 3D 蓝图虚影，并在右上角实时显示剩余待补方块清单。\n"
                + "· 潜行右键主控：自动消耗背包材料一键搭建；对已成型的矩阵塔/化工塔潜行右键还可自动逐层加高（最高 4 层，速度 2.5 倍）。\n· 天书 式灵活外壳：能源/物料仓可放在任意机壳或观察窗位，观察窗可用科研玻璃或同族机壳，成型后主控模型自动切换为发光面板并闪一下。\n"
                + "· 在 JEI 中对本物品按 U 或对任意多方块主控按 R，即可查看 3D 成品、逐层切片与总材料清单。"));
        registration.addIngredientInfo(
            List.of(new ItemStack(TieredPower.EXCHANGER_BLOCK.get()), new ItemStack(TieredPower.ENERGY_CELL.get())),
            VanillaTypes.ITEM_STACK,
            Component.literal("【跨星运电系统（能量枢纽 + 工业蓄电池）】\n"
                + "· 空手潜行右键能量枢纽可切换「充电模式」与「放电模式」（双向 400 FE/t）。\n"
                + "· 单枚工业蓄电池可储电 200,000 FE；母星充满后运至隔壁星放电，即可驱动异星钛产线，并支持 ILS 星际物流塔全自动跨星调运。"));
        registration.addIngredientInfo(
            List.of(new ItemStack(TieredPower.THERMAL_BLOCK.get()), new ItemStack(ChemicalTower.REFINED_FUEL.get()),
                new ItemStack(ChemicalTower.GRAPHITE.get())),
            VanillaTypes.ITEM_STACK,
            Component.literal("【高阶热能发电机燃料热值（180 FE/t）】\n"
                + "· 煤炭/木炭：14,400 FE（80 刻） · 干海带块：18,000 FE（100 刻）\n"
                + "· 高纯石墨：36,000 FE（200 刻） · 烈焰棒：54,000 FE（300 刻）\n"
                + "· 精炼合成燃油：90,000 FE（500 刻） · 煤炭块：144,000 FE（800 刻）\n"
                + "支持传送带与漏斗自动供料，接红石可暂停燃烧。"));
        registration.addIngredientInfo(
            List.of(new ItemStack(LogisticsTower.PLANETARY.get()), new ItemStack(LogisticsTower.INTERSTELLAR.get()),
                new ItemStack(LogisticsTower.DRONE.get()), new ItemStack(LogisticsTower.VESSEL.get())),
            VanillaTypes.ITEM_STACK,
            Component.literal("【钛后多方块物流网络（PLS / ILS）】\n"
                + "· PLS（无底座小尖塔：直接 3×3 塔身 + 3×3 发射甲板 + 1×1 天线尖塔，高 5 层）：装入无人机（上限 16）在同星球 #1~#16 频道自动调货。\n"
                + "· ILS（7×7×8）：船放第 8 格，每艘每趟运 16 件。一端供 12,000 FE，调度器右键需求塔切换攒够 16 件再发。\n"
                + "· 操作：空手潜行右键切仓储/供应/需求 · 扳手切频道 · 第 9 格放样品锁货 · 底座任意块可换能源/物料仓。"));
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly_stellaris:starship")).ifPresent(ship ->
            registration.addIngredientInfo(List.of(new ItemStack(ship), new ItemStack(Sencly.WARPER.get())),
                VanillaTypes.ITEM_STACK,
                Component.literal("【飞船操作】\n"
                    + "· 解锁「星际航行」后，右键登舱抬头爬升过 Y=380 即可冲出大气层进入 3D 恒星系空域。\n"
                    + "· 驾驶：W/S 推力 · 鼠标转向 · G 脉冲引擎 · 左键舰载激光采小行星 · 轨道样本解锁后按 [B] 消耗空间翘曲器瞬间跃迁。\n"
                    + "· 补给：手持精炼燃油、燃油桶、煤块或工业蓄电池右键飞船加油；空手潜行右键可收纳回背包。")));
        registration.addIngredientInfo(
            List.of(new ItemStack(DysonSwarm.RAIL_EJECTOR.get()), new ItemStack(DysonSwarm.VERTICAL_SILO.get()),
                new ItemStack(DysonSwarm.RAY_RECEIVER.get()), new ItemStack(DysonSwarm.SOLAR_SAIL.get()),
                new ItemStack(DysonSwarm.CARRIER_ROCKET.get()), new ItemStack(DysonSwarm.GRAVITON_LENS.get())),
            VanillaTypes.ITEM_STACK,
            Component.literal("【戴森云与戴森球巨构工程】\n"
                + "· 5×7×5 电磁轨道弹射器（双轨加速通道，顶部露天）：耗 12,000 FE 发射太阳帆（上限 400），构建旋转戴森云双环。\n"
                + "· 5×5×9 垂直发射井（高架发射管，顶部露天）：耗 48,000 FE 发射小型运载火箭（上限 120 节点），为戴森球增添节点。\n"
                + "· 7×7×5 射线接收站（三层聚光镜阵，顶部露天）：底座能源仓直出电网，单台最高 25,600 FE/t（装引力透镜 38,400 FE/t）。"));
    }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (int i=0;i<3;i++) registration.addRecipeCatalyst(worksIcon(i),worksType(i));
        registration.addRecipeCatalysts(MATRIX_TYPE, MatrixContent.LAB.get());
        registration.addRecipeCatalysts(CHEM_TYPE, ChemicalTower.REACTOR.get());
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
            return Component.literal(type == ASSEMBLY_TYPE ? "装配台 Mk.I · 天书" : "装配台 Mk.I · Oritech");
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
            if (!job.gate().isBlank()) extras.addText(Component.literal(plan.sencly.research.ResearchTree.NODES.get(job.gate()).label()),getWidth(),11)
                .setPosition(0,58).setColor(0xFF315579).setTextAlignment(HorizontalAlignment.CENTER);
            extras.addText(Component.literal("每批 " + (job.ticks() * 20) + " FE · " + (job.ticks() / 20.0) + " s"), getWidth(), 12)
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
            var cost = Component.literal(rate + " FE/t  ·  " + batch.ticks() / 20 + " s  ·  " + rate * batch.ticks() + " FE");
            extras.addText(cost, getWidth(), 12).setPosition(0, 29)
                .setColor(0xFF353535).setTextAlignment(HorizontalAlignment.CENTER);
            if (MatrixManufacturer.requiredTech(batch.product()) != null) {
                var technology = new ItemStack(MatrixManufacturer.item(batch.product())).getHoverName();
                extras.addText(Component.translatable("jei.sencly.matrix.requires", technology), getWidth(), 12)
                    .setPosition(0, 41).setColor(0xFF8E5318).setTextAlignment(HorizontalAlignment.CENTER);
            } else {
                extras.addText(Component.literal("4×4底+3×3室+2×2柱+四角矩阵塔 · 叠4层提速2.5×"), getWidth(), 12)
                    .setPosition(0, 41).setColor(0xFF0F766E).setTextAlignment(HorizontalAlignment.CENTER);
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
                ? "5×5底+3×3塔 化工塔 · 右侧副产 · 叠层提速"
                : "5×5 缺角底座 + 3×3 细高分馏塔（高 3~6，叠 4 层提速 2.5×）";
            if (!ChemicalTower.gate(r).isEmpty()) note="科研 · "+plan.sencly.research.ResearchTree.NODES.get(ChemicalTower.gate(r)).label();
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
        @Override public int getHeight(){return 83;}
        @Override public void setRecipe(IRecipeLayoutBuilder b,FabricationRecipe r,IFocusGroup focus) {
            for(int i=0;i<r.inputs().size();i++) b.addInputSlot(10+20*(i%3),4+20*(i/3))
                .setStandardSlotBackground().addItemStack(r.inputs().get(i));
            b.addOutputSlot(120,14).setOutputSlotBackground().addItemStack(r.result());
        }
        @Override public void createRecipeExtras(IRecipeExtrasBuilder b,FabricationRecipe r,IFocusGroup focus) {
            b.addRecipeArrow().setPosition(78,14);
            String gate=plan.sencly.research.ResearchTree.NODES.get(r.requires()).label();
            String[] lines={r.rate()+" FE/t   "+r.ticks()/20.0+" s   "+r.rate()*r.ticks()+" FE","科研 · "+gate,
                r.hot()?"全炉更换相位线圈":station==1?"通电净化十秒后曝光":"第二能源仓可并行两批"};
            for(int i=0;i<lines.length;i++) b.addText(Component.literal(lines[i]),getWidth(),12)
                .setPosition(0,45+12*i).setTextAlignment(HorizontalAlignment.CENTER).setColor(i==0?0xFF0F766E:0xFF374861);
        }
    }
}
