package plan.sencly;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/**
 * Machine-local views, built once per recipe manager on both sides. Keep the source ID:
 * no additional datapack recipes, duplicated balances, or reassignment of saved selections.
 */
final class WorkcellOrders {
    private WorkcellOrders() {}

    static void index(Level level, Map<String,List<RecipeHolder<ProcessRecipe>>> jobs) {
        var manager = level.getRecipeManager();
        WorkshopImports.index(level,jobs);
        for (var model : ProcessSeries.ALL) {
            var orders = jobs.computeIfAbsent(model.id(), unused -> new ArrayList<>());
            switch (model.source()) {
                case "oritech:foundry_block" -> {} // Counted dry recipes were imported above.
                case "refiner" -> smelting(level,model,orders);
                case "assembler" -> {
                    for (var h : manager.getAllRecipesFor(AssemblyRecipe.TYPE)) {
                        if (!(h.value() instanceof AssemblyRecipe job)) continue;
                        var order = assembly(level,model,job);
                        if (order != null) orders.add(new RecipeHolder<>(h.id(), order));
                    }
                }
                case "induction_furnace", "orbital_line", "lithography_array" -> {
                    for (var h : manager.getAllRecipesFor(FabricationRecipe.TYPE)) {
                        var job = h.value();
                        // Heavy repeat orders require the matching prototype from a real multi-gantry line.
                        if (!model.source().equals(job.station()) || job.sections() > model.stages()
                                || model.id().equals("heavy_fixture") != (job.sections() > 1)
                                || job.result().is(ProcessMachines.BLOCKS.get(model.id()).get().asItem())) continue;
                        var tool = job.hot() ? new ItemStack(ProductionParts.item("phase_coil")) : ItemStack.EMPTY;
                        var order = new ProcessRecipe(model.id(), job.requires(), job.inputs(), List.of(job.result()),
                            List.of(),List.of(),tool,0,job.sections(),model.ticks(job.ticks()),model.rate(job.rate()),
                            job.hot() ? new ProcessRecipe.Window(1850,2250,1,4) : ProcessRecipe.Window.AMBIENT,"",true);
                        orders.add(new RecipeHolder<>(h.id(),order));
                    }
                }
                default -> {
                    for (var h : jobs.getOrDefault(model.source(),List.of())) {
                        var r = h.value();
                        if (!model.accepts(h.id().getPath(),r.stages())) continue;
                        if (r.generator() && (model.rate(r.rate())<1 || model.ticks(r.ticks())>24000)) continue;
                        var order = new ProcessRecipe(model.id(),r.requires(),r.inputs(),r.products(),r.feeds(),
                            r.discharges(),r.catalyst(),r.life(),r.stages(),model.ticks(r.ticks()),model.rate(r.rate()),
                            r.window(),r.deposit(),r.requiresSelection() || model.needsProof());
                        orders.add(new RecipeHolder<>(h.id(),order));
                    }
                }
            }
        }
    }

    // Six explicit metal orders keep the short original smelter cycle. For other simple
    // furnace jobs, validate the live ingredient and result; never flatten a custom recipe.
    private static void smelting(Level level, ProcessSeries.Model model, List<RecipeHolder<ProcessRecipe>> orders) {
        for (var h : level.getRecipeManager().getAllRecipesFor(RecipeType.SMELTING)) {
            var job=h.value();
            if (job.getClass()!=SmeltingRecipe.class || job.isSpecial() || job.getIngredients().size()!=1) continue;
            var input = job.getIngredients().getFirst();
            if (!input.isSimple()) continue;
            var output = job.getResultItem(level.registryAccess());
            if (output.isEmpty() || output.getCount()>output.getMaxStackSize()) continue;
            var choices = Arrays.stream(input.getItems())
                .filter(s -> !s.isEmpty() && !s.hasCraftingRemainingItem() && !Smelter.recipeInputs(false).contains(s.getItem()))
                .filter(s -> {
                    var grid = new SingleRecipeInput(s.copyWithCount(1));
                    return job.matches(grid,level) && ItemStack.matches(output,job.assemble(grid,level.registryAccess()));
                })
                .sorted(Comparator.comparing(s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString()))
                .toArray(ItemStack[]::new);
            if (choices.length==0) continue;
            var first=choices[0].copyWithCount(1);
            var order=new ProcessRecipe(model.id(),"",List.of(first),List.of(output),List.of(),List.of(),
                ItemStack.EMPTY,0,1,Math.clamp(job.getCookingTime()/2,20,24000),90,
                new ProcessRecipe.Window(820,1150,1,4),"",true,Map.of(first.getItem(),Ingredient.of(choices)));
            orders.add(new RecipeHolder<>(h.id(),order));
        }
    }

    static Component title(ResourceLocation id, ProcessRecipe job) {
        if (!id.getPath().startsWith("process/") && !job.products().isEmpty())
            return job.products().getFirst().getHoverName();
        return Component.translatable("process.sencly." + id.getPath().replace('/','_'));
    }

    // The hall has counted bins, not a crafting grid. Merge identical positions but preserve tags
    // (including mixed planks). Refuse overlapping distinct bins or container returns.
    private static ProcessRecipe assembly(Level level, ProcessSeries.Model model, AssemblyRecipe job) {
        var counts = new LinkedHashMap<Set<Item>,ItemStack>();
        var options = new HashMap<Item,Ingredient>();
        var taken = new HashSet<Item>();
        var sample = new ArrayList<ItemStack>();
        for (var ingredient : job.getIngredients()) {
            if (!ingredient.isSimple()) return null;
            var stacks = ingredient.getItems();
            if (stacks.length == 0) return null;
            var alternatives = new HashSet<Item>();
            for (var choice : stacks) {
                if (choice.isEmpty() || choice.hasCraftingRemainingItem()) return null;
                alternatives.add(choice.getItem());
            }
            var representative = alternatives.stream().min(Comparator.comparing(
                item -> BuiltInRegistries.ITEM.getKey(item).toString())).orElseThrow();
            sample.add(new ItemStack(representative));
            var bin = counts.get(alternatives);
            if (bin != null) {
                if (bin.getCount() >= bin.getMaxStackSize()) return null;
                bin.grow(1);
            } else {
                if (!Collections.disjoint(taken,alternatives)) return null;
                taken.addAll(alternatives);
                counts.put(alternatives,new ItemStack(representative));
                if (alternatives.size() > 1) options.put(representative,ingredient);
            }
        }
        var grid = CraftingInput.of(2,2,sample);
        if (!job.matches(grid,level) || job.getRemainingItems(grid).stream().anyMatch(stack -> !stack.isEmpty())) return null;
        return new ProcessRecipe(model.id(),job.requiredResearch(),new ArrayList<>(counts.values()),
            List.of(job.getResultItem(level.registryAccess())),List.of(),List.of(),ItemStack.EMPTY,0,1,
            model.ticks(job.ticks()),model.rate(20),ProcessRecipe.Window.AMBIENT,"",true,options);
    }
}
