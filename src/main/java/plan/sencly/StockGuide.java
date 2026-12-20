package plan.sencly;

import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import plan.sencly.multiblock.MultiblockBlueprint;
import plan.sencly.research.ProcessAccess;
import static plan.sencly.Words.tr;

/** Resolve stock routes once per synchronized recipe set. No global recipe scans on hover. */
@EventBusSubscriber(modid="sencly",value=Dist.CLIENT)
final class StockGuide {
    private StockGuide(){}
    private static final class Routes {
        final LinkedHashSet<Item> madeAt=new LinkedHashSet<>(), usedBy=new LinkedHashSet<>(), installedIn=new LinkedHashSet<>();
        final LinkedHashSet<String> research=new LinkedHashSet<>();
        String dimensions="";
        void produces(Item station,String required) {
            if(station!=Items.AIR)madeAt.add(station);
            if(!required.isBlank())research.add(required);
        }
    }
    private static final Map<Item,Routes> index=new LinkedHashMap<>();
    private static RecipeManager current;
    private static Routes routes(Item item){return index.computeIfAbsent(item,k->new Routes());}
    private static Item resolve(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.contains(":")?id:"sencly:"+id));
    }
    private static void ingredient(Item part,Item use){
        if(part!=use&&part!=Items.AIR&&use!=Items.AIR)routes(part).usedBy.add(use);
    }
    private static void link(ItemStack product,String station,String gate,List<ItemStack> inputs) {
        if(product.isEmpty())return;
        var item=product.getItem();
        routes(item).produces(resolve(station),gate);
        for(var stack:inputs)ingredient(stack.getItem(),item);
    }
    @SubscribeEvent public static void invalidate(RecipesUpdatedEvent event){
        current=null; index.clear();
    }
    @SubscribeEvent public static void reset(ClientPlayerNetworkEvent.LoggingOut event){
        current=null; index.clear();
    }
    private static void refresh(RecipeManager recipes){
        var world=Minecraft.getInstance().level;
        if(world==null)return;
        current=recipes;
        index.clear();
        for(var bp:MultiblockBlueprint.ALL){
            Item controller=resolve(bp.controllerId());
            if(controller==Items.AIR)continue;
            routes(controller).dimensions=bp.dimensions(1);
            for(var slot:bp.slotsForTiers(bp.maxTiers()))if(slot.material()){
                for(var choice:slot.options()){
                    var part=resolve(choice);
                    if(part!=Items.AIR&&part!=controller)routes(part).installedIn.add(controller);
                }
            }
        }
        for(var job:MatrixManufacturer.RECIPES){
            Item out=resolve(job.product());
            if(out==Items.AIR)continue;
            String gate=MatrixManufacturer.requiredTech(job.product());
            routes(out).produces(MatrixContent.LAB.get().asItem(),gate==null?"":gate);
            for(var part:job.inputs().keySet())ingredient(resolve(part),out);
        }
        for(var holder:recipes.getRecipes().stream()
                .filter(h->h.id().getNamespace().startsWith("sencly")).sorted(java.util.Comparator.comparing(h->h.id().toString())).toList()){
            var job=holder.value();
            if(job instanceof ProcessRecipe p) {
                if(p.products().isEmpty()){
                    for(var part:p.inputs())ingredient(part.getItem(),resolve(p.station()));
                }
                for(var out:p.products()) {
                    link(out,p.station(),p.requires(),p.inputs());
                    if(!p.catalyst().isEmpty())ingredient(p.catalyst().getItem(),out.getItem());
                }
            } else if(job instanceof FabricationRecipe f) {
                link(f.result(),f.station(),f.requires(),f.inputs());
            } else if(job instanceof CraftingRecipe craft&&!craft.isSpecial()) {
                var output=craft.getResultItem(world.registryAccess());
                if(output.isEmpty())continue;
                Item item=output.getItem();
                var gate=plan.sencly.research.Research.declaredGate(craft);
                routes(item).produces(craft instanceof AssemblyRecipe?Industry.ASSEMBLER.get().asItem():Items.CRAFTING_TABLE,gate);
                for(var input:craft.getIngredients())for(var variant:input.getItems())ingredient(variant.getItem(),item);
            }
        }
        for(var entry:index.entrySet()){
            var gate=ProcessAccess.minimum(BuiltInRegistries.ITEM.getKey(entry.getKey()).toString());
            if(!gate.isEmpty())entry.getValue().research.add(gate);
        }
    }
    private static void lines(List<Component> out,String key,LinkedHashSet<Item> choices) {
        if(choices.isEmpty())return;
        var line=Component.empty();
        int i=0;
        for(Item item:choices) {
            if(i==2) break;
            if(i++>0)line.append(" · ");
            line.append(item.getDescription());
        }
        if(choices.size()>i)line.append("  +"+(choices.size()-i));
        out.add(tr("stock."+key,line).withStyle(ChatFormatting.DARK_AQUA));
    }
    @SubscribeEvent public static void tooltip(ItemTooltipEvent event) {
        var world=Minecraft.getInstance().level;
        if(world==null||event.getEntity()==null||!Screen.hasShiftDown())return;
        var item=event.getItemStack().getItem();
        if(!BuiltInRegistries.ITEM.getKey(item).getNamespace().startsWith("sencly"))return;
        if(current!=world.getRecipeManager())refresh(world.getRecipeManager());
        var links=index.get(item);
        if(links==null)return;
        var out=event.getToolTip();
        if(!links.dimensions.isEmpty())out.add(tr("stock.size",links.dimensions).withStyle(ChatFormatting.GOLD));
        lines(out,"origin",links.madeAt);
        lines(out,"use",links.usedBy);
        lines(out,"site",links.installedIn);
        if(!links.research.isEmpty()){
            var label=Component.empty();
            for(var id:links.research){
                if(!label.getSiblings().isEmpty())label.append(" · ");
                label.append(Component.translatable("research.sencly."+id));
            }
            out.add(tr("stock.unlock",label).withStyle(ChatFormatting.YELLOW));
        }
    }
}
