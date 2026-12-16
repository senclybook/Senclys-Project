package plan.sencly.research;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import rearth.oritech.init.recipes.OritechRecipe;

@EventBusSubscriber(modid = "sencly")
public final class AuditTitanium {
    private static final String S = "sencly_stellaris:";

    private static ItemStack stack(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDefaultInstance();
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    @SubscribeEvent public static void run(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.auditTitanium")) return;
        try {
            var server = event.getServer();
            check(server.getWorldPath(LevelResource.ROOT).normalize().getFileName().toString()
                    .equals("audit-probe"), "disposable audit world required");
            var world = server.overworld();
            var recipes = world.getRecipeManager();
            var raw = stack(S + "raw_titanium");
            var ingot = stack(S + "titanium_ingot");
            var alloy = stack(S + "titanium_alloy");
            for (var type : List.of(RecipeType.SMELTING, RecipeType.BLASTING)) {
                var match = recipes.getRecipeFor(type, new SingleRecipeInput(raw), world).orElseThrow().value();
                check(ItemStack.matches(match.getResultItem(world.registryAccess()), ingot), "direct refining");
            }
            var crush = (OritechRecipe) recipes.byKey(ResourceLocation.parse(S + "oritech_pulverize_raw_titanium"))
                .orElseThrow().value();
            check(crush.getInputs().size() == 1 && crush.getInputs().getFirst().test(raw)
                && ItemStack.matches(crush.getResults().getFirst(), stack(S + "titanium_dust").copyWithCount(2)),
                "ungated raw ore pulverizing");

            var expected = Set.of(S + "titanium_alloy", S + "titanium_alloy_from_steel", S + "titanium_alloy_from_desh");
            Set<String> found = new HashSet<>();
            var granted = UUID.randomUUID();
            var locked = UUID.randomUUID();
            var data = new TeamProgress();
            data.entry(granted).known.addAll(ResearchTree.NODES.keySet());
            world.getDataStorage().set("sencly_team_tech", data);
            for (var entry : recipes.getRecipes()) {
                var recipe = entry.value();
                if (recipe instanceof OritechRecipe oritech) {
                    check(oritech.getResults().stream().noneMatch(s -> s.is(alloy.getItem())),
                        "Oritech alloy bypass " + entry.id());
                    continue;
                }
                var output = recipe.getResultItem(world.registryAccess());
                if (output == null || !output.is(alloy.getItem())) continue;
                found.add(entry.id().toString());
                check(recipe instanceof ResearchShaped, "ungated output " + entry.id());
                var research = (ResearchShaped) recipe;
                check(research.requiredResearch().equals("titanium_metallurgy")
                    && ItemStack.matches(output, alloy.copyWithCount(2)), "research, count " + entry.id());
                var ingredients = research.getIngredients().stream().map(ingredient ->
                    Arrays.stream(ingredient.getItems()).findFirst().orElse(ItemStack.EMPTY)).toList();
                var grid = CraftingInput.of(research.getWidth(), research.getHeight(), ingredients);
                check(!research.matches(grid, world)
                    && !Research.matchesAutomation(world, research, grid, null)
                    && !Research.matchesAutomation(world, research, grid, locked)
                    && Research.matchesAutomation(world, research, grid, granted),
                    "no owner / unbound / locked vs granted team " + entry.id());
            }
            check(found.equals(expected), "alloy recipe paths " + found);
            System.out.println("AUDIT_TITANIUM_PASS smelt blast crush; three gated plate routes; locked and authorized teams; no Oritech plate output");
        } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("AUDIT_TITANIUM_FAIL " + t);
        }
    }
}
