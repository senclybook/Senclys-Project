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
    private static final int ROWS=2,COLS=12,TABS_X=152,TABS_END=288;
    private static final String JEI="multiblock.sencly.tier.jei.";
    private static final Map<String,State> VIEWS=new HashMap<>();
    private static final class State {
        final AssemblyView camera=new AssemblyView();
        int page;
        State(){camera.layer=-1;}
    }
    // Keep the bill, tier differences and per-layer quantities out of the frame loop.
    record Bill(List<String> ids,Map<String,Set<String>> substitutes,Map<String,Integer> extra,int total,int added,
                List<Integer> layers,Map<Integer,Map<String,Integer>> slices,String dimensions){
        static Bill build(MultiblockBlueprint bp,int tiers,SitePalette palette,Map<String,Integer> counts,List<Slot> slots){
            var slices=new TreeMap<Integer,Map<String,Integer>>();
            var substitutes=new LinkedHashMap<String,Set<String>>();
            var template=bp.slotsForTiers(tiers);
            for(int i=0;i<slots.size();i++){
                var slot=slots.get(i);
                var row=slices.computeIfAbsent(slot.ly(),y->new HashMap<>());
                if(!slot.material())continue;
                String id=slot.preferredBlockId();
                row.merge(id,1,Integer::sum);
                // A chosen high-power port still allows switching back to its original minimum.
                for(String option:template.get(i).options())if(!id.equals(option))
                    substitutes.computeIfAbsent(id,key->new LinkedHashSet<>()).add(option);
            }
            slices.replaceAll((y,row)->Map.copyOf(row));
            substitutes.replaceAll((id,options)->Collections.unmodifiableSet(options));
            var extra=BuildPlanner.deltaMaterials(bp,tiers,palette);
            return new Bill(List.copyOf(counts.keySet()),Collections.unmodifiableMap(substitutes),Map.copyOf(extra),sum(counts),sum(extra),
                List.copyOf(slices.keySet()),Map.copyOf(slices),bp.dimensions(tiers));
        }
        private static int sum(Map<String,Integer> counts){return counts.values().stream().mapToInt(Integer::intValue).sum();}
    }
    record Entry(MultiblockBlueprint blueprint,int tiers,Map<Role,String> selections,List<Slot> slots,Map<String,Integer> counts,SitePalette palette,Bill bill){
        static Entry build(MultiblockBlueprint bp,int tiers,Map<Role,String> choices){
            List<Slot> slots=new ArrayList<>();
            Map<String,Integer> totals=new LinkedHashMap<>();
            // A higher tier can require a different minimum power port.
            var selected=new EnumMap<Role,String>(Role.class);
            selected.putAll(choices);
            if(!selected.isEmpty())for(var slot:bp.slotsForTiers(tiers)){
                var id=selected.get(slot.role());
                if(id!=null&&!slot.options().contains(id))selected.remove(slot.role());
            }
            for(Slot slot:bp.slotsForTiers(tiers)){
                String id=selected.getOrDefault(slot.role(),slot.preferredBlockId());
                slots.add(SitePalette.variant(slot,id));
                if(slot.material())totals.merge(id,1,Integer::sum);
            }
            var palette=SitePalette.pin(bp,tiers,selected);
            return new Entry(bp,tiers,Map.copyOf(selected),List.copyOf(slots),Collections.unmodifiableMap(totals),
                palette,Bill.build(bp,tiers,palette,totals,slots));
        }
        State state(){return VIEWS.computeIfAbsent(blueprint.id()+"/"+tiers,k->new State());}
        ItemStack controllerStack(){return new ItemStack(blockOf(blueprint.controllerId()));}
        Map<String,Integer> layer(int y){return bill.slices.getOrDefault(y,Map.of());}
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
            AssemblyView view=entry.state().camera;var ys=entry.bill.layers;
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
            entry.bill.substitutes.values().forEach(variants::addAll);
            variants.removeAll(entry.counts.keySet());
            // Optional towers are searchable without adding their materials to the controller bill.
            if(!LandmarkModules.sockets(entry.blueprint).isEmpty())
                builder.addInvisibleIngredients(RecipeIngredientRole.CATALYST).addItemStack(new ItemStack(MultiblockBlocks.LANDMARK_ANCHOR.get()));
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
        private static int tabEdge(int index,int stages){return TABS_X+(TABS_END-TABS_X)*index/stages;}
        private void switchTier(Entry from,int target){
            if(target==from.tiers)return;
            Entry next=from.selections.isEmpty()
                ?entries().stream().filter(e->e.blueprint==from.blueprint&&e.tiers==target).findFirst().orElseThrow()
                :Entry.build(from.blueprint,target,from.selections);
            var camera=from.state().camera;
            var other=next.state().camera;
            other.yaw=camera.yaw;other.pitch=camera.pitch;other.zoom=camera.zoom;other.mode=camera.mode;
            var layers=next.bill.layers;
            int index=Collections.binarySearch(layers,camera.layer);
            other.layer=layers.get(index>=0?index:Math.min(-index-1,layers.size()-1));
            var visible=other.mode==WHOLE?next.counts:next.layer(other.layer);
            other.focus=visible.containsKey(camera.focus)?camera.focus:"";
            other.hovered=null;
            next.state().page=Math.min(from.state().page,(next.counts.size()-1)/PER_PAGE);
            display(next);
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
                    var layers=entry.bill.layers;
                    if(input.isSimulate())return true;
                    if(y>=3&&y<16&&x>=TABS_X&&x<TABS_END&&entry.blueprint.maxTiers()>1){
                        int count=entry.blueprint.maxTiers();
                        for(int tier=1;tier<=count;tier++)if(x<tabEdge(tier,count)){
                            switchTier(entry,tier);
                            break;
                        }
                    }else if(y>=19&&y<32&&x>248)
                        state.page=(state.page+1)%Math.ceilDiv(entry.counts.size(),PER_PAGE);
                    else if(y>=34&&y<132&&x>=153){
                        int slot=state.page*PER_PAGE+(int)((y-34)/14);
                        if(slot<entry.counts.size()){
                            String name=entry.bill.ids.get(slot);
                            if(button==1)alternative(entry,name);
                            else {
                                view.focus=view.focus.equals(name)?"":name;
                                revealFocus(entry,view);
                            }
                        }
                    }else if(y>=134&&y<=149&&x<149){
                        if(x<46){
                            view.mode=(view.mode+1)%3;
                            revealFocus(entry,view);
                        }
                        else if(x>=116)view.reset();
                        else {
                            view.layer=layers.get(Math.floorMod(layers.indexOf(view.layer)+(x<81?-1:1),layers.size()));
                            if(view.mode==WHOLE)view.mode=SLICE;
                            if(!entry.layer(view.layer).containsKey(view.focus))view.focus="";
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
        private static void revealFocus(Entry entry,AssemblyView view){
            if(view.mode==WHOLE||view.focus.isEmpty()||entry.layer(view.layer).containsKey(view.focus))return;
            for(int y:entry.bill.layers)if(entry.layer(y).containsKey(view.focus)){
                view.layer=y;
                return;
            }
            view.focus="";
        }
        private static void tab(GuiGraphics g,int x,int y,int w,Component label,int ink){
            g.fill(x,y,x+w,y+13,0xff214055);text(g,label,x+3,y+2,w-6,ink);
        }
        @Override public void draw(Entry entry,IRecipeSlotsView slotsView,GuiGraphics g,double mx,double my){
            var state=entry.state();var view=state.camera;var bp=entry.blueprint;
            int pages=Math.ceilDiv(entry.counts.size(),PER_PAGE);
            state.page=Math.clamp(state.page,0,pages-1);
            g.fill(0,0,WIDTH,HEIGHT,0xff0c1b2a);g.fill(4,19,149,132,0xff142f40);
            var bill=entry.bill;
            int stages=bp.maxTiers();
            text(g,name(bp.controllerId()),5,5,stages>1?90:113,PALE);
            text(g,Component.literal(bill.dimensions),stages>1?98:122,5,50,CYAN);
            if(stages>1)for(int tier=1;tier<=stages;tier++){
                int left=tabEdge(tier-1,stages),right=tabEdge(tier,stages)-1;
                boolean active=entry.tiers==tier,hot=mx>=left&&mx<right&&my>=3&&my<16;
                g.fill(left,3,right,16,active?0xff385166:hot?0xff2b566a:0xff193345);
                if(active)g.fill(left,15,right,16,GOLD);
                String label="Mk."+switch(tier){case 1->"I";case 2->"II";case 3->"III";case 4->"IV";default->Integer.toString(tier);};
                int pad=Math.max(2,(right-left-Minecraft.getInstance().font.width(label))/2);
                text(g,Component.literal(label),left+pad,5,right-left-2*pad,active?GOLD:PALE);
            }
            var towers=LandmarkModules.sockets(bp);
            if(!towers.isEmpty())tab(g,181,3,107,translatable("megahub.sencly.optional",towers.size()),GOLD);
            view.draw(g,entry.slots,4,19,145,113,mx,my);
            text(g,entry.tiers>1?translatable(JEI+"bill",bill.total,bill.added)
                :translatable("plan.sencly.total",bill.total),154,21,94,CYAN);
            tab(g,250,19,38,Component.literal((state.page+1)+" / "+pages),PALE);
            var layer=entry.layer(view.layer);
            int first=state.page*PER_PAGE;
            for(int n=0;n<PER_PAGE&&first+n<bill.ids.size();n++){
                String id=bill.ids.get(first+n);int y=34+n*14;
                boolean hover=mx>=153&&my>=y&&my<y+14;
                g.fill(153,y,288,y+13,hover||view.focus.equals(id)?0xff2b566a:0xff132a3a);
                boolean slice=view.mode!=WHOLE;
                text(g,name(id),156,y+2,slice?55:75,PALE);
                if(slice)text(g,Component.literal(layer.getOrDefault(id,0)+" /"),213,y+2,21,CYAN);
                text(g,Component.literal(entry.counts.get(id).toString()),235,y+2,24,GOLD);
                int extra=bill.extra.getOrDefault(id,0);
                if(entry.tiers>1&&extra>0)text(g,Component.literal("+"+extra),261,y+2,25,0xff82ebba);
            }
            tab(g,4,134,41,translatable("build.sencly.view_"+view.mode),CYAN);
            tab(g,47,134,67,translatable("plan.sencly.slice",bill.layers.indexOf(view.layer)+1),PALE);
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
            var towers=LandmarkModules.sockets(entry.blueprint);
            if(!towers.isEmpty()&&x>=181&&x<288&&y>=3&&y<16){
                tooltip.add(translatable("megahub.sencly."+entry.blueprint.path()+".use"));
                for(int i=1;i<=3;i++)tooltip.add(translatable("megahub.sencly.tower."+i));
                for(var slot:towers){
                    var foot=slot.foot();
                    tooltip.add(translatable("megahub.sencly.offset",translatable(slot.kind().key()),name(slot.kind().column),
                        foot.x(),foot.y(),foot.z()));
                }
                tooltip.add(translatable("megahub.sencly.rotate"));
            }else if(y>=134&&y<=148&&x>=222){
                tooltip.add(translatable("plan.sencly.pin_help"));
                tooltip.add(translatable("plan.sencly.pin_detail"));
            }else if(y>=134&&y<=148&&x>=153){
                tooltip.add(translatable("research.sencly."+MultiblockHost.required(entry.blueprint,entry.tiers)));
            }else if(viewport(x,y)&&hit!=null){
                tooltip.add(name(hit.preferredBlockId()));
                tooltip.add(translatable(hit.role().label));
                tooltip.add(translatable(hit.role()==Role.CONTROLLER&&!towers.isEmpty()
                    ?"megahub.sencly."+entry.blueprint.path()+".tip"
                    :"tip.sencly."+hit.preferredBlockId().substring(7)));
                if(hit.role().port())tooltip.add(translatable("plan.sencly.connection",hit.lx(),hit.ly(),hit.lz()));
            }else if(x>=153&&x<250&&y>=19&&y<34){
                tooltip.add(translatable("plan.sencly.total",entry.bill.total));
                tooltip.add(translatable(JEI+(entry.tiers>1?"delta":"base"),entry.bill.added));
                tooltip.add(translatable(JEI+"legend"));
            }else if(x>=153&&y>=34&&y<132){
                int i=state.page*PER_PAGE+(int)((y-34)/14);
                if(i>=entry.counts.size())return;
                String id=entry.bill.ids.get(i);
                tooltip.add(name(id));
                int total=entry.counts.get(id),held=inPack(id);
                tooltip.add(translatable("plan.sencly.total",total));
                tooltip.add(translatable(JEI+(entry.tiers>1?"delta":"base"),entry.bill.extra.getOrDefault(id,0)));
                int layer=state.camera.layer;
                tooltip.add(translatable(JEI+"layer",entry.bill.layers.indexOf(layer)+1,entry.layer(layer).getOrDefault(id,0)));
                tooltip.add(translatable("plan.sencly.pocket",held,Math.max(total-held,0)));
                var alternatives=entry.bill.substitutes.getOrDefault(id,Set.of());
                if(!alternatives.isEmpty()){
                    tooltip.add(translatable("plan.sencly.swap"));
                    for(String choice:alternatives)tooltip.add(name(choice));
                }
            }
        }
    }
}
