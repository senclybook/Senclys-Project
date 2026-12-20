package plan.sencly;

import java.util.*;
import com.mojang.blaze3d.platform.InputConstants;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.inputs.*;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import plan.sencly.multiblock.*;
import plan.sencly.multiblock.MultiblockBlueprint.*;
import static net.minecraft.network.chat.Component.translatable;
import static plan.sencly.multiblock.AssemblyView.*;

/** One immutable JEI layout per construction stage. Rotation and cuts never alter the bill. */
final class MultiblockJei {
    private MultiblockJei(){}
    static final RecipeType<Entry> TYPE=RecipeType.create("sencly","multiblock_structure",Entry.class);
    static final int WIDTH=292,HEIGHT=204;
    private static final int PALE=0xffcee4ee,CYAN=0xff7cdbf4,GOLD=0xffffc36c;
    private static final int PER_PAGE=7;
    private static final int ROWS=2,COLS=12;
    private static final Map<String,State> VIEWS=new HashMap<>();
    private static final class State {
        final AssemblyView camera=new AssemblyView();
        int page;
        State(){camera.layer=-1;}
    }
    record Entry(MultiblockBlueprint blueprint,int tiers,Map<Role,String> selections,List<Slot> slots,Map<String,Integer> counts,SitePalette palette){
        static Entry build(MultiblockBlueprint bp,int tiers,Map<Role,String> choices){
            List<Slot> slots=new ArrayList<>();
            Map<String,Integer> totals=new LinkedHashMap<>();
            for(Slot slot:bp.slotsForTiers(tiers)){
                String id=choices.getOrDefault(slot.role(),slot.preferredBlockId());
                if(!slot.options().contains(id))id=slot.preferredBlockId();
                slots.add(SitePalette.variant(slot,id));
                if(slot.material())totals.merge(id,1,Integer::sum);
            }
            return new Entry(bp,tiers,Map.copyOf(choices),List.copyOf(slots),Collections.unmodifiableMap(totals),SitePalette.pin(bp,tiers,choices));
        }
        State state(){return VIEWS.computeIfAbsent(blueprint.id()+"/"+tiers,k->new State());}
        ItemStack controllerStack(){return new ItemStack(blockOf(blueprint.controllerId()));}
        Map<String,Integer> layer(int y){
            var counts=new HashMap<String,Integer>();
            for(var slot:slots)if(slot.material()&&slot.ly()==y)counts.merge(slot.preferredBlockId(),1,Integer::sum);
            return counts;
        }
    }
    private static final List<Entry> ENTRIES=MultiblockBlueprint.ALL.stream().flatMap(bp->
        java.util.stream.IntStream.rangeClosed(1,bp.maxTiers()).mapToObj(t->Entry.build(bp,t,Map.of()))).toList();
    static List<Entry> entries(){return ENTRIES;}
    static Block blockOf(String id){return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));}
    static Map<String,Integer> materialCounts(MultiblockBlueprint bp,int tiers,boolean controller){
        return bp.materials(tiers,null,controller);
    }
    static List<ItemStack> bomStacks(MultiblockBlueprint bp,int tiers){
        return stacks(materialCounts(bp,tiers,false));
    }
    static List<ItemStack> stacks(Map<String,Integer> bill){
        var out=new ArrayList<ItemStack>();
        bill.forEach((id,n)->out.add(new ItemStack(blockOf(id),n)));
        return out;
    }
    static void setPreviewLayer(String id,int index){
        for(Entry entry:entries())if(entry.blueprint.id().equals(id)){
            AssemblyView view=entry.state().camera;var ys=entry.blueprint.layers(entry.tiers);
            view.layer=ys.get(Math.clamp(index,0,ys.size()-1));view.mode=index<0?WHOLE:SLICE;
        }
    }
    private static final IIngredientRenderer<ItemStack> MATERIAL=new IIngredientRenderer<>(){
        @Override public void render(GuiGraphics g,ItemStack stack){
            g.renderItem(stack,0,0);
            if(stack.getCount()>1){
                g.pose().pushPose();g.pose().translate(0,0,235);
                g.fill(-1,10,17,17,0xd30d1a29);
                text(g,Component.literal(Integer.toString(stack.getCount())),0,9,16,0xffffffff);g.pose().popPose();
            }
        }
        @Override public List<Component> getTooltip(ItemStack stack,TooltipFlag flag){
            return List.of(stack.getHoverName(),translatable("plan.sencly.total",stack.getCount()));
        }
    };
    static final class Category implements IRecipeCategory<Entry>{
        private final IDrawable icon;
        Category(IGuiHelper gui){icon=gui.createDrawableItemLike(MultiblockBlocks.PROJECTOR.get());}
        @Override public RecipeType<Entry> getRecipeType(){return TYPE;}
        @Override public Component getTitle(){return translatable("jei.sencly.multiblock.title");}
        @Override public IDrawable getIcon(){return icon;}
        @Override public int getWidth(){return WIDTH;}
        @Override public int getHeight(){return HEIGHT;}
        @Override public void setRecipe(IRecipeLayoutBuilder builder,Entry entry,IFocusGroup focus){
            builder.addSlot(RecipeIngredientRole.OUTPUT,8,169).setOutputSlotBackground().addItemStack(entry.controllerStack());
            int i=0;
            for(var item:stacks(entry.counts)){
                if(i>=ROWS*COLS)throw new IllegalStateException("Unpaged bill "+entry.blueprint.id());
                builder.addSlot(RecipeIngredientRole.INPUT,40+(i%COLS)*20,164+(i/COLS)*19)
                    .setSlotName("material_"+i).setStandardSlotBackground().addItemStack(item)
                    .setCustomRenderer(VanillaTypes.ITEM_STACK,MATERIAL);
                i++;
            }
            Set<String> variants=new LinkedHashSet<>();
            for(Slot s:entry.blueprint.slotsForTiers(entry.tiers))if(s.material())variants.addAll(s.options());
            variants.removeAll(entry.counts.keySet());
            if(!variants.isEmpty())builder.addInvisibleIngredients(RecipeIngredientRole.INPUT)
                .addItemStacks(variants.stream().map(id->new ItemStack(blockOf(id))).toList());
        }
        private int inPack(String wanted){
            var player=Minecraft.getInstance().player;
            if(player==null)return 0;
            int stock=0;
            String wrapped="sencly:pallet_"+wanted.substring(wanted.indexOf(':')+1);
            for(var item:player.getInventory().items){
                if(item.isEmpty()||!item.getComponentsPatch().isEmpty())continue;
                String id=BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
                if(wanted.equals(id))stock+=item.getCount();
                else if(wrapped.equals(id))stock+=item.getCount()*9;
            }
            return stock;
        }
        private void display(Entry entry){
            if(MatrixJei.runtime!=null)MatrixJei.runtime.getRecipesGui().showRecipes(this,List.of(entry),List.of());
        }
        private void alternative(Entry entry,String key){
            Map<Role,String> choices=new EnumMap<>(Role.class);choices.putAll(entry.selections);
            for(var slot:entry.blueprint.slotsForTiers(entry.tiers)){
                var options=slot.options();
                if(options.size()<2)continue;
                String current=entry.selections.getOrDefault(slot.role(),slot.preferredBlockId());
                if(!current.equals(key))continue;
                choices.put(slot.role(),options.get((options.indexOf(current)+1)%options.size()));
            }
            if(!choices.equals(entry.selections)){
                entry.state().camera.focus="";
                display(Entry.build(entry.blueprint,entry.tiers,choices));
            }
        }
        private static boolean viewport(double x,double y){return x>=4&&x<149&&y>=19&&y<133;}
        @Override public void createRecipeExtras(IRecipeExtrasBuilder extras,Entry entry,IFocusGroup focus){
            extras.addInputHandler(new IJeiInputHandler(){
                @Override public ScreenRectangle getArea(){return new ScreenRectangle(0,0,WIDTH,HEIGHT);}
                @Override public boolean handleInput(double x,double y,IJeiUserInput input){
                    if(input.getKey().getType()!=InputConstants.Type.MOUSE)return false;
                    int button=input.getKey().getValue();
                    if(button>1||x<0||x>=WIDTH||y>=161)return false;
                    var state=entry.state();var view=state.camera;
                    var layers=entry.blueprint.layers(entry.tiers);
                    if(input.isSimulate())return true;
                    if(y<17&&x>=201&&entry.blueprint.maxTiers()>1){
                        int n=Math.floorMod(entry.tiers-1+(x<241?-1:1),entry.blueprint.maxTiers())+1;
                        display(Entry.build(entry.blueprint,n,entry.selections));
                    }else if(y>=19&&y<32&&x>248)
                        state.page=(state.page+1)%Math.ceilDiv(entry.counts.size(),PER_PAGE);
                    else if(y>=34&&y<132&&x>=153){
                        int slot=state.page*PER_PAGE+(int)((y-34)/14);
                        if(slot<entry.counts.size()){
                            String name=new ArrayList<>(entry.counts.keySet()).get(slot);
                            if(button==1)alternative(entry,name);
                            else view.focus=view.focus.equals(name)?"":name;
                        }
                    }else if(y>=134&&y<=149&&x<149){
                        if(x<46)view.mode=(view.mode+1)%3;
                        else if(x>=116)view.reset();
                        else {
                            view.layer=layers.get(Math.floorMod(layers.indexOf(view.layer)+(x<81?-1:1),layers.size()));
                            if(view.mode==WHOLE)view.mode=SLICE;
                        }
                    }else if(y>=134&&y<=148&&x>=222){
                        view.save(entry.blueprint,entry.tiers,entry.selections);
                    }else if(viewport(x,y)&&button==1)view.reset();
                    return true;
                }
                @Override public boolean handleMouseDragged(double x,double y,InputConstants.Key key,double dx,double dy){
                    if(!viewport(x,y)||key.getValue()!=0)return false;
                    entry.state().camera.rotate(dx,dy);return true;
                }
                @Override public boolean handleMouseScrolled(double x,double y,double dx,double dy){
                    if(!viewport(x,y))return false;entry.state().camera.zoom(dy);return true;
                }
            });
        }
        private static void tab(GuiGraphics g,int x,int y,int w,Component label,int ink){
            g.fill(x,y,x+w,y+13,0xff214055);text(g,label,x+3,y+2,w-6,ink);
        }
        @Override public void draw(Entry entry,IRecipeSlotsView slotsView,GuiGraphics g,double mx,double my){
            var state=entry.state();var view=state.camera;var bp=entry.blueprint;
            int pages=Math.ceilDiv(entry.counts.size(),PER_PAGE);
            state.page=Math.clamp(state.page,0,pages-1);
            g.fill(0,0,WIDTH,HEIGHT,0xff0c1b2a);g.fill(4,19,149,132,0xff142f40);
            text(g,name(bp.controllerId()),5,5,112,PALE);
            text(g,Component.literal(bp.dimensions(entry.tiers)),119,5,74,CYAN);
            tab(g,202,3,86,translatable("plan.sencly.stages",entry.tiers,bp.maxTiers()),GOLD);
            view.draw(g,entry.slots,4,19,145,113,mx,my);
            text(g,translatable("plan.sencly.bill"),154,21,94,CYAN);
            tab(g,250,19,38,Component.literal((state.page+1)+" / "+pages),PALE);
            var layer=entry.layer(view.layer);
            int slot=0;
            for(var line:entry.counts.entrySet()){
                int n=slot++-state.page*PER_PAGE;
                if(n<0||n>=PER_PAGE)continue;
                String id=line.getKey();int y=34+n*14;
                boolean hover=mx>=153&&my>=y&&my<y+14;
                g.fill(153,y,288,y+13,hover||view.focus.equals(id)?0xff2b566a:0xff132a3a);
                text(g,name(id),156,y+2,76,PALE);
                text(g,Component.literal(layer.getOrDefault(id,0)+" / "+line.getValue()),235,y+2,50,GOLD);
            }
            tab(g,4,134,41,translatable("build.sencly.view_"+view.mode),CYAN);
            tab(g,47,134,67,translatable("plan.sencly.slice",view.layer+2),PALE);
            tab(g,116,134,33,translatable("plan.sencly.reset"),PALE);
            String research=MultiblockHost.required(bp,entry.tiers);
            text(g,translatable("research.sencly."+research),153,136,65,CYAN);
            var drawing=saved(bp);
            boolean match=drawing!=null&&drawing.tiers()==entry.tiers&&drawing.layer()==view.layer
                &&drawing.choices().equals(entry.palette);
            tab(g,222,134,66,translatable(match?"plan.sencly.pinned":"plan.sencly.pin"),match?0xff82ebba:GOLD);
            var hit=view.hovered;
            text(g,hit==null?translatable("plan.sencly.controls"):translatable("plan.sencly.hover",
                translatable(hit.role().label),hit.lx(),hit.ly(),hit.lz()),5,151,281,hit==null?PALE:color(hit.role()));
            text(g,translatable("plan.sencly.front"),4,190,31,GOLD);
        }
        @Override public void getTooltip(ITooltipBuilder tooltip,Entry entry,IRecipeSlotsView slots,double x,double y){
            var state=entry.state();var hit=state.camera.hovered;
            if(y>=134&&y<=148&&x>=222){
                tooltip.add(translatable("plan.sencly.pin_help"));
                tooltip.add(translatable("plan.sencly.pin_detail"));
            }else if(y>=134&&y<=148&&x>=153){
                tooltip.add(translatable("research.sencly."+MultiblockHost.required(entry.blueprint,entry.tiers)));
            }else if(viewport(x,y)&&hit!=null){
                tooltip.add(name(hit.preferredBlockId()));
                tooltip.add(translatable(hit.role().label));
                tooltip.add(translatable("tip.sencly."+hit.preferredBlockId().substring(7)));
                if(hit.role().port())tooltip.add(translatable("plan.sencly.connection",hit.lx(),hit.ly(),hit.lz()));
            }else if(x>=153&&y>=34&&y<132){
                int i=state.page*PER_PAGE+(int)((y-34)/14);
                if(i>=entry.counts.size())return;
                String id=new ArrayList<>(entry.counts.keySet()).get(i);
                tooltip.add(name(id));
                int total=entry.counts.get(id),held=inPack(id);
                tooltip.add(translatable("plan.sencly.total",total));
                tooltip.add(translatable("plan.sencly.pocket",held,Math.max(total-held,0)));
                var alternatives=new LinkedHashSet<String>();
                for(var s:entry.blueprint.slotsForTiers(entry.tiers))
                    if(entry.selections.getOrDefault(s.role(),s.preferredBlockId()).equals(id))alternatives.addAll(s.options());
                alternatives.remove(id);
                if(!alternatives.isEmpty()){
                    tooltip.add(translatable("plan.sencly.swap"));
                    for(String choice:alternatives)tooltip.add(name(choice));
                }
            }
        }
    }
}
