package plan.sencly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// 装配台 Mk.I：对标工作台。认任意工作台配方（≤3×3、不返还容器），
// 传送带/木桶投料进内部输入端，选定配方后持续制作，成品从朝向前方推出。
// 调度器潜行右键切换预设，副手放样品直选（也支持任意原版配方）。
final class Assembler extends Machine {
    static final int SLOTS=9;
    record Plan(String id,String title) {}
    static final Plan[] PLANS={
        new Plan("copper_wire","铜线"), new Plan("coil","铜线圈"), new Plan("machine_frame","标准机架"),
        new Plan("circuit","基础电路板"), new Plan("motor","电动机"), new Plan("belt_roll","运输带 · 整卷"),
        new Plan("splitter_batch","分流器 · 批量"), new Plan("miner_batch","一代矿机 · 批量"),
        new Plan("miner_mk2","二代矿机"), new Plan("smelter","自动冶炼炉"), new Plan("crusher","辊式破碎机"),
        new Plan("assembler","装配台 Mk.I"), new Plan("belt_batch","运输带 · 铜板"),
        new Plan("belt","运输带 · 铜锭"), new Plan("miner","一代矿机"), new Plan("splitter","分流器"),
        new Plan("vacuum_tube","真空管"), new Plan("micro_crystal","微晶元件"), new Plan("processor","处理器"),
        new Plan("turbine","电磁涡轮"), new Plan("particle_container","粒子容器"), new Plan("space_warper","空间翘曲器")
    };
    final NonNullList<ItemStack> input=NonNullList.withSize(SLOTS,ItemStack.EMPTY);
    String recipeId="";
    String state="请先选择配方";
    ItemStack missing=ItemStack.EMPTY;
    Assembler(BlockPos pos,BlockState block) { super(pos,block); }

    private CraftingRecipe byKey(ResourceLocation key) {
        var entry=level.getRecipeManager().byKey(key);
        return entry.isPresent() && entry.get().value() instanceof CraftingRecipe recipe ? recipe:null;
    }
    private CraftingRecipe live() {
        if(recipeId.isEmpty()) return null;
        var key=ResourceLocation.tryParse(recipeId);
        return key==null?null:byKey(key);
    }
    private static int width(CraftingRecipe recipe) {
        if(recipe instanceof ShapedRecipe shaped) return Math.max(1,shaped.getWidth());
        int n=recipe.getIngredients().size();
        return n<=1?1:3;
    }
    private static int cells(CraftingRecipe recipe) {
        int n=recipe.getIngredients().size();
        int w=width(recipe);
        return n<=1?1:w*((n+w-1)/w);
    }
    // A recipe is runnable when it fits in 3x3, is not special, and returns nothing back to the grid.
    private boolean runnable(CraftingRecipe recipe) {
        if(recipe==null || recipe.isSpecial() || !recipe.canCraftInDimensions(3,3)) return false;
        var ings=recipe.getIngredients();
        if(ings.isEmpty() || ings.size()>9) return false;
        int count=cells(recipe);
        if(count>9) return false;
        var grid=new ArrayList<ItemStack>(count);
        for(int i=0;i<count;i++) {
            if(i>=ings.size() || ings.get(i).isEmpty()) { grid.add(ItemStack.EMPTY); continue; }
            var items=ings.get(i).getItems();
            if(items.length==0) return false;
            grid.add(items[0].copyWithCount(1));
        }
        var probe=CraftingInput.of(width(recipe),count/width(recipe),grid);
        if(probe.isEmpty() || !recipe.matches(probe,level)) return false;
        return recipe.getRemainingItems(probe).stream().allMatch(ItemStack::isEmpty);
    }
    private boolean usable(CraftingRecipe recipe,ItemStack sample) {
        if(recipe==null || recipe.isSpecial() || !recipe.canCraftInDimensions(3,3)) return false;
        if(sample.isEmpty()) return true;
        var out=recipe.getResultItem(level.registryAccess());
        return !out.isEmpty() && out.is(sample.getItem()) && runnable(recipe);
    }
    private List<String> candidates(ItemStack sample) {
        var ids=new ArrayList<String>();
        for(var plan:PLANS) {
            var key=ResourceLocation.fromNamespaceAndPath("sencly",plan.id);
            var recipe=byKey(key);
            if(recipe!=null && usable(recipe,sample) && runnable(recipe)) ids.add(key.toString());
        }
        var rest=level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
            .filter(h->usable(h.value(),sample) && runnable(h.value()))
            .map(h->h.id().toString()).sorted().toList();
        for(var id:rest) if(!ids.contains(id)) ids.add(id);
        return ids;
    }
    private void select(String id) {
        recipeId=id;
        progress=0;
        state="配方已切换";
        missing=ItemStack.EMPTY;
        sync();
    }
    void configure(ItemStack sample) {
        if(sample.isEmpty()) {
            int at=-1;
            for(int i=0;i<PLANS.length;i++) if(recipeId.equals("sencly:"+PLANS[i].id)) at=i;
            for(int i=1;i<=PLANS.length;i++) {
                var key=ResourceLocation.fromNamespaceAndPath("sencly",PLANS[(at+i+PLANS.length)%PLANS.length].id);
                var recipe=byKey(key);
                if(recipe!=null && runnable(recipe)) { select(key.toString()); return; }
            }
            note("没有可用配方 · 请检查脚本",ItemStack.EMPTY);
            return;
        }
        var picks=candidates(sample);
        if(picks.isEmpty()) { note("没有匹配配方 · 换一件样品",ItemStack.EMPTY); return; }
        int at=0;
        for(int i=0;i<picks.size();i++) if(picks.get(i).equals(recipeId)) { at=(i+1)%picks.size(); break; }
        select(picks.get(at));
    }

    boolean wants(ItemStack stack) {
        if(stack.isEmpty()) return false;
        var recipe=live();
        if(recipe==null) return false;
        for(var ing:recipe.getIngredients()) if(!ing.isEmpty() && ing.test(stack)) return true;
        return false;
    }
    // Hand loading may fill whole stacks. Conveyor transfer calls accept() for exactly one item.
    int load(ItemStack stack) {
        if(stack.isEmpty()) return 0;
        int limit=Math.min(CAPACITY,stack.getMaxStackSize()),moved=0;
        for(int i=0;i<SLOTS && moved<stack.getCount();i++) {
            var slot=input.get(i);
            if(!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot,stack) && slot.getCount()<limit) {
                int n=Math.min(limit-slot.getCount(),stack.getCount()-moved);
                slot.grow(n);
                moved+=n;
            }
        }
        for(int i=0;i<SLOTS && moved<stack.getCount();i++) {
            if(input.get(i).isEmpty()) {
                int n=Math.min(limit,stack.getCount()-moved);
                input.set(i,stack.copyWithCount(n));
                moved+=n;
            }
        }
        if(moved>0) sync();
        return moved;
    }
    @Override boolean accept(ItemStack stack) {
        if(!wants(stack)) return false;
        return load(stack.copyWithCount(1))>0;
    }
    int buffered() {
        int n=0;
        for(var slot:input) n+=slot.getCount();
        return n;
    }

    String job() {
        if(recipeId.isEmpty()) return "装配待命";
        for(var plan:PLANS) if(recipeId.equals("sencly:"+plan.id)) return plan.title;
        var recipe=live();
        if(recipe==null) return "装配待命";
        return recipe.getResultItem(level.registryAccess()).getHoverName().getString();
    }
    Component status() {
        if(!cargo.isEmpty()) return Component.literal("成品 ").append(cargo.getHoverName()).append(" ×"+cargo.getCount());
        var msg=Component.literal(state);
        if(!missing.isEmpty()) msg.append(missing.getHoverName());
        return msg;
    }
    private void note(String text,ItemStack item) {
        if(!text.equals(state) || !ItemStack.matches(item,missing)) {
            state=text;
            missing=item;
            sync();
        }
    }
    @Override void describe(Player p) {
        p.displayClientMessage(Component.literal(job()+" · 朝"+side()+" · ").append(status()),true);
    }
    @Override void collect(Player p) {
        if(cargo.isEmpty() && buffered()>0) {
            for(int i=0;i<SLOTS;i++) {
                if(input.get(i).isEmpty()) continue;
                p.getInventory().placeItemBackInInventory(input.get(i));
                input.set(i,ItemStack.EMPTY);
            }
            sync();
            describe(p);
            return;
        }
        super.collect(p);
    }
    @Override void process(long time) {
        if(!cargo.isEmpty()) {
            if(push(cargo,time)) { cargo.shrink(1); sync(); }
            return;
        }
        if(recipeId.isEmpty()) {
            if(buffered()>0) note("请先选择配方 · 调度器潜行右键",ItemStack.EMPTY);
            return;
        }
        if(level.hasNeighborSignal(worldPosition)) {
            note("红石暂停",ItemStack.EMPTY);
            return;
        }
        progress+=STEP;
        if(progress<40) return;
        progress=0;
        CraftingRecipe live=live();
        if(live==null || live.getIngredients().isEmpty()) {
            note("配方不可用 · 请检查脚本",ItemStack.EMPTY);
            return;
        }
        BarrelBlockEntity barrel=level.getBlockEntity(worldPosition.above()) instanceof BarrelBlockEntity b?b:null;
        int barrelSize=barrel==null?0:barrel.getContainerSize();
        int total=SLOTS+barrelSize;
        if(buffered()==0 && (barrel==null || barrel.isEmpty())) {
            note("请放入原料 · 传送带或空手右键",ItemStack.EMPTY);
            return;
        }
        var ings=live.getIngredients();
        int count=cells(live);
        int width=width(live);
        if(count>9 || width>3 || count%width!=0) { note("配方超过 3×3",ItemStack.EMPTY); return; }
        // Reserve every slot first. A shortage, a reload or a blocked output cannot consume half a batch.
        var grid=new ArrayList<ItemStack>(count);
        for(int i=0;i<count;i++) grid.add(ItemStack.EMPTY);
        int[] take=new int[total];
        for(int c=0;c<ings.size();c++) {
            var need=ings.get(c);
            if(need.isEmpty()) continue;
            int slot=0;
            while(slot<total) {
                var stack=slot<SLOTS?input.get(slot):barrel.getItem(slot-SLOTS);
                if(!stack.isEmpty() && stack.getCount()>take[slot] && need.test(stack)) break;
                slot++;
            }
            if(slot==total) {
                var choices=need.getItems();
                note("缺少原料 · ",choices.length>0?choices[0].copyWithCount(1):ItemStack.EMPTY);
                return;
            }
            take[slot]++;
            grid.set(c,(slot<SLOTS?input.get(slot):barrel.getItem(slot-SLOTS)).copyWithCount(1));
        }
        var recipeInput=CraftingInput.of(width,count/width,grid);
        if(recipeInput.isEmpty() || !live.matches(recipeInput,level)
            || live.getRemainingItems(recipeInput).stream().anyMatch(s->!s.isEmpty())) {
            note("配方不适用",ItemStack.EMPTY);
            return;
        }
        var out=live.assemble(recipeInput,level.registryAccess());
        if(out.isEmpty() || out.getCount()>out.getMaxStackSize()) return;
        for(int i=0;i<SLOTS;i++) if(take[i]>0) {
            input.get(i).shrink(take[i]);
            if(input.get(i).isEmpty()) input.set(i,ItemStack.EMPTY);
        }
        if(barrel!=null) {
            for(int i=0;i<barrelSize;i++) if(take[SLOTS+i]>0) barrel.removeItem(i,take[SLOTS+i]);
            barrel.setChanged();
        }
        cargo=out;
        missing=ItemStack.EMPTY;
        state="自动装配 · 每批 2 秒";
        ((ServerLevel)level).sendParticles(ParticleTypes.WAX_OFF,worldPosition.getX()+.5,
            worldPosition.getY()+.9,worldPosition.getZ()+.5,3,.4,.12,.4,.02);
        sync();
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.saveAdditional(tag,lookup);
        if(!recipeId.isEmpty()) tag.putString("recipe",recipeId);
        tag.putString("readout",state);
        if(!missing.isEmpty()) tag.put("missing",missing.save(lookup));
        var list=new ListTag();
        for(var slot:input) if(!slot.isEmpty()) list.add(slot.save(lookup));
        if(!list.isEmpty()) tag.put("input",list);
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.loadAdditional(tag,lookup);
        recipeId=tag.getString("recipe");
        if(recipeId.isEmpty() && tag.contains("plan")) recipeId="sencly:"+tag.getString("plan");
        state=tag.getString("readout");
        missing=ItemStack.parseOptional(lookup,tag.getCompound("missing"));
        for(int i=0;i<SLOTS;i++) input.set(i,ItemStack.EMPTY);
        var list=tag.getList("input",Tag.TAG_COMPOUND);
        for(int i=0;i<list.size() && i<SLOTS;i++) input.set(i,ItemStack.parseOptional(lookup,list.getCompound(i)));
    }
}
