package plan.sencly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Disposable server only: check the actual post-KubeJS manager, not just JSON text. */
@EventBusSubscriber(modid = "sencly")
public final class StorageRecipeProbe {
    private static ItemStack stack(String id) {
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
        if (stack.isEmpty()) throw new AssertionError("missing item " + id);
        return stack;
    }
    private static CraftingInput grid(String id, int side, String last) {
        var items = new ArrayList<ItemStack>();
        for (int i = 0; i < side * side; i++) items.add(stack(i == side * side - 1 ? last : id));
        return CraftingInput.of(side, side, items);
    }
    private static void expect(ServerLevel level, CraftingInput input, String id, String output, int count) {
        var matches = level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
            .filter(h -> h.value().matches(input, level)).toList();
        var ids = matches.stream().map(h -> h.id().toString()).toList();
        if (id == null && ids.isEmpty()) return;
        if (id == null || !ids.equals(List.of(id))) throw new AssertionError("expected " + id + ", got " + ids);
        var result = matches.getFirst().value().assemble(input, level.registryAccess());
        if (!result.is(stack(output).getItem()) || result.getCount() != count)
            throw new AssertionError(id + " -> " + result);
    }
    private static void pair(ServerLevel level, String item, String block, String pack, String unpack) {
        expect(level, grid(item, 3, item), pack, block, 1);
        expect(level, grid(block, 1, block), unpack, item, 9);
    }
    @SubscribeEvent public static void start(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.test.storageRecipes")) return;
        try {
            var level = event.getServer().overworld();
            pair(level, "oritech:steel_ingot", "oritech:steel_block", "oritech:steel_blockblock", "oritech:steel_blockblockinv");
            pair(level, "oritech:biosteel_ingot", "oritech:biosteel_block", "oritech:biosteel_blockblock", "oritech:biosteel_blockblockinv");
            pair(level, "stellaris:steel_ingot", "stellaris:steel_block", "stellaris:misc/steel_block", "stellaris:misc/steel_ingot");
            pair(level, "oritech:raw_uranium", "oritech:raw_uranium_block", "oritech:raw_uranium_blockblock", "oritech:raw_uranium_blockblockinv");
            pair(level, "stellaris:raw_uranium", "stellaris:raw_uranium_block", "stellaris:misc/raw_uranium_block", "stellaris:misc/raw_uranium_ingot");
            expect(level, grid("oritech:steel_ingot", 3, "stellaris:steel_ingot"), null, null, 0);
            expect(level, grid("oritech:steel_ingot", 3, "oritech:biosteel_ingot"), null, null, 0);
            expect(level, grid("oritech:raw_uranium", 3, "stellaris:raw_uranium"), null, null, 0);
            expect(level, grid("stellaris:steel_ingot", 1, "stellaris:steel_ingot"), "stellaris:misc/steel_nugget", "stellaris:steel_nugget", 9);
            expect(level, grid("oritech:steel_ingot", 1, "oritech:steel_ingot"), "stellaris:misc/steel_nugget", "stellaris:steel_nugget", 9);
            var source = new SingleRecipeInput(stack("stellaris:steel_ingot"));
            var cutting = level.getRecipeManager().getAllRecipesFor(RecipeType.STONECUTTING).stream()
                .filter(h -> h.id().toString().equals("sencly:stellaris_to_oritech_steel")).findFirst().orElseThrow().value();
            var result = cutting.assemble(source, level.registryAccess());
            if (!cutting.matches(source, level) || cutting.matches(new SingleRecipeInput(stack("oritech:steel_ingot")), level)
                || !result.is(stack("oritech:steel_ingot").getItem()) || result.getCount() != 1)
                throw new AssertionError("steel conversion did not preserve its direction and count");
            System.out.println("AUDIT_STORAGE_RECIPES_PASS pairs=5 mixedRejected=3 nuggets=2 stonecutting=1");
        } catch (Throwable e) {
            e.printStackTrace();
            System.out.println("AUDIT_STORAGE_RECIPES_FAIL " + e);
        }
    }
}
