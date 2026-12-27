package plan.sencly;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;

/** Separate translated components keep the second line visible even in narrow inventories. */
final class ItemHints {
    private ItemHints() {}

    static void append(List<Component> out, String id, Object... args) {
        String key = "tip.sencly." + id;
        out.add(Component.translatable(key, args).withStyle(ChatFormatting.AQUA));
        out.add(Component.translatable(key + ".2").withStyle(ChatFormatting.GRAY));
        for(var model:ProcessSeries.ALL){
            if(model.hall()&&model.source().equals(id.equals("smelter")?"refiner":id)){
                out.add(Component.translatable("tip.sencly.expand_to",
                    Component.translatable("block.sencly."+model.id())).withStyle(ChatFormatting.GOLD));
                break;
            }
        }
        switch (id) {
            case "assembler", "splitter", "sorter", "visor_mk2", "extractor", "extractor_mk2" ->
                out.add(Component.translatable(key + ".3").withStyle(ChatFormatting.GRAY));
        }
    }

    static BlockItem block(Block block, Item.Properties props, String id) {
        return new BlockItem(block, props) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> out, TooltipFlag flag) {
                super.appendHoverText(stack, context, out, flag);
                append(out, id);
            }
        };
    }
}
