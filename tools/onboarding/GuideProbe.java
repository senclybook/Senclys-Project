package plan.sencly;

import java.util.ArrayList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Compile only in the test server jar. Run with -Dsencly.guideProbe=fresh. */
@EventBusSubscriber(modid = "sencly")
public final class GuideProbe {
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    // Resolve inputs by item, not expected recipe ID. This catches conflicting recipes.
    private static void craft(ServerLevel level, String output, int count, String layout, String... keys) {
        var cells = new ArrayList<ItemStack>();
        var rows = layout.split("/");
        for (var row : rows) for (char c : row.toCharArray()) {
            if (c == '.') cells.add(ItemStack.EMPTY);
            else cells.add(new ItemStack(BuiltInRegistries.ITEM.getOptional(
                    ResourceLocation.parse(keys[c - 'a'])).orElseThrow()));
        }
        var input = CraftingInput.of(rows[0].length(), rows.length, cells);
        var match = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> new AssertionError("no recipe: " + output));
        var result = match.value().assemble(input, level.registryAccess());
        check(result.getCount() == count && result.is(BuiltInRegistries.ITEM.getOptional(
                ResourceLocation.parse(output)).orElseThrow()), output + " got " + result);
        if (java.util.Arrays.asList(keys).contains("water_bucket")) {
            var bucket = net.minecraft.world.item.Items.BUCKET;
            var remainder = match.value().getRemainingItems(input);
            check(remainder.stream().mapToInt(stack -> stack.is(bucket) ? stack.getCount() : 0).sum() == 1,
                output + " must return one empty bucket");
        }
    }

    @SubscribeEvent public static void start(ServerStartedEvent event) {
        if (!"fresh".equals(System.getProperty("sencly.guideProbe"))) return;
        try {
            var book = Sencly.guide().get(DataComponents.WRITTEN_BOOK_CONTENT);
            var pages = book.pages();
            check(pages.size() >= 37 && pages.size() <= 100, "reference pages missing or overflow");
            check(pages.get(15).raw().getString().contains("可选速查"), "reference separator");
            check(pages.stream().noneMatch(page -> page.raw().getString().contains("让水流做工")),
                    "obsolete waterwheel path");
            String[] index = {"铸造器怎么摆", "装配台怎么摆", "发电后怎么做电机", "第一块基础电路板", "研究要备多少矩阵", "用目镜选矿"};
            for (int i = 0; i < index.length; i++)
                check(pages.get(16+i).raw().getString().contains(index[i]), "reference index " + (i+17));
            for (int i = 0; i < pages.size(); i++) {
                String page = pages.get(i).raw().getString().replaceAll("§.", "");
                if (i < 15) check(page.startsWith(String.format(java.util.Locale.ROOT, "%02d", i + 1)), "step order " + i);
                check(!page.contains("感应矩阵") && !page.contains("热能矩阵") && !page.contains("晶构矩阵"),
                        "legacy matrix label " + (i + 1));
                int lines = 0;
                for (var line : page.split("\n", -1)) {
                    // Conservative layout estimate; not a replacement for testing a client font.
                    int width = line.chars().map(c -> c < 128 ? 7 : 10).sum();
                    lines += Math.max(1, (width + 113) / 114);
                }
                check(lines <= 14, "page overflow " + (i + 1) + ": " + lines);
            }
            String tower = pages.get(12).raw().getString();
            check(tower.contains("28 个工业机械方块") && tower.contains("4 块科研观察玻璃") && tower.contains("2×2 小顶")
                    && tower.contains("全息结构投影仪") && tower.contains("潜行右键主控"), "missing matrix tower setup");
            check(pages.get(13).raw().getString().contains("切到制造"), "missing manufacturing step");
            check(pages.get(14).raw().getString().contains("第二章") && pages.get(14).raw().getString().contains("解锁新内容"),
                    "wrong circuit chapter or research tab");
            String electrumGuide = pages.get(10).raw().getString();
            check(electrumGuide.contains("铜块居中，四边放红石"),
                "surface electrum guide reverses copper block and redstone");
            var l = event.getServer().overworld();
            String wood = "oak_planks", cu = "copper_ingot", fe = "iron_ingot", red = "redstone",
                    wire = "sencly:copper_wire", coil = "sencly:coil", motor = "sencly:motor",
                    shaft = "create:shaft", frame = "sencly:machine_frame", electrum = "oritech:electrum_ingot";
            craft(l, "crafting_table", 1, "aa/aa", wood);
            craft(l, "stick", 4, "a/a", wood);
            craft(l, "torch", 4, "a/b", "coal", "stick");
            craft(l, "oak_slab", 6, "aaa", wood);
            craft(l, "barrel", 1, "aba/a.a/aba", wood, "oak_slab");
            craft(l, wire, 4, "a", "create:copper_sheet");
            craft(l, coil, 1, ".a./aba/.a.", wire, shaft);
            craft(l, motor, 1, ".a./bcb/.a.", "create:iron_sheet", coil, shaft);
            craft(l, "oritech:basic_generator_block", 1, "aaa/bcb/ded", cu, motor, "furnace", fe, red);
            craft(l, electrum, 1, "aa/bb", "gold_ingot", red);
            craft(l, electrum, 1, ".a./aba/.a.", red, "copper_block");
            craft(l, "paper", 6, "abc/d..", wood, "spruce_planks", "acacia_planks", "water_bucket");
            craft(l, "clay_ball", 8, "aab/bc.", "dirt", "sand", "water_bucket");
            craft(l, "oritech:steel_ingot", 1, "aa/bb", fe, "coal");
            craft(l, "furnace", 1, "aaa/a.a/aaa", "cobblestone");
            craft(l, "oritech:foundry_block", 1, "aaa/aba/cdc", cu, "cauldron", electrum, motor);
            craft(l, "oritech:machine_core_1", 1, "aaa/aba/aaa", wood, "crafting_table");
            craft(l, "sencly:assembler", 1, "aba/cdc/efe", cu, electrum, motor,
                    "oritech:steel_ingot", frame, "blast_furnace");
            craft(l, "sencly:matrix_lab", 1, "aaa/bcb/.d.", "glass", cu, red, frame);
            craft(l, "sencly:machine_casing", 6, "aba/bcb/aba", fe, cu, frame);
            craft(l, "sencly:research_glass", 4, "aaa/aba/aaa", "glass", wire);
            craft(l, "sencly:structure_projector", 1, ".ab/.ca/d..", "glass", red, wire, fe);
            for (String color : java.util.List.of("blue","red","yellow"))
                check(l.getRecipeManager().byKey(ResourceLocation.parse("sencly:matrix_"+color)).isEmpty(),
                    "old non-station matrix recipe " + color);
            System.out.println("GUIDE_PROBE_PASS fresh pages=" + pages.size() + " recipes=22 directMatrixRecipes=0");
        } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("GUIDE_PROBE_FAIL " + t);
        }
    }
}
