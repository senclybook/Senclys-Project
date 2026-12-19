package plan.sencly;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
        new Plan("motor","电动机"), new Plan("machine_casing","标准工业机械方块"), new Plan("research_glass","科研观察玻璃"),
        new Plan("energy_hatch","多方块能源仓"), new Plan("item_hatch","多方块物料仓"),
        new Plan("power_cable","动力电缆"), new Plan("power_pole","电线杆"),
        new Plan("belt_roll","运输带 · 整卷"), new Plan("splitter_batch","分合器 · 批量"),
        new Plan("miner_batch","一代矿机 · 批量"), new Plan("miner_mk2","二代矿机"),
        new Plan("smelter","自动冶炼炉"), new Plan("refiner","精炼站 Mk.I"),
        new Plan("crusher","辊式破碎机"), new Plan("assembler","装配台 Mk.I"),
        new Plan("belt_batch","运输带 · 铜板"), new Plan("belt","运输带 · 铜锭"),
        new Plan("miner","一代矿机"), new Plan("splitter","分合器"),
        new Plan("turbine","电磁涡轮"), new Plan("particle_container","粒子容器")
    };
    final NonNullList<ItemStack> input=NonNullList.withSize(SLOTS,ItemStack.EMPTY);
    private java.util.UUID researchTeam;
    private int energy;
    final net.neoforged.neoforge.energy.IEnergyStorage power = new net.neoforged.neoforge.energy.IEnergyStorage() {
        public int receiveEnergy(int max, boolean simulate) {
            if (isRemoved() || level == null || !level.isLoaded(worldPosition)
                    || level.getBlockEntity(worldPosition) != Assembler.this) return 0;
            int amount=Math.clamp(max,0,16000-energy);
            if (!simulate && amount>0) { energy+=amount; setChanged(); }
            return amount;
        }
        public int extractEnergy(int max, boolean simulate) { return 0; }
        public int getEnergyStored() { return energy; }
        public int getMaxEnergyStored() { return 16000; }
        public boolean canExtract() { return false; }
        public boolean canReceive() { return true; }
    };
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
        if(probe.isEmpty() || !plan.sencly.research.Research.matchesAutomation(level,recipe,probe,researchTeam)) return false;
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
        level.getRecipeManager().getAllRecipesFor(AssemblyRecipe.TYPE).stream()
            .filter(h->usable(h.value(),sample) && runnable(h.value()))
            .map(h->h.id().toString()).sorted().forEach(ids::add);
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
    boolean rebindResearchTeam(java.util.UUID team) {
        if (team == null || team.equals(researchTeam)) return false;
        researchTeam = team;
        setChanged();
        return true;
    }

    boolean claimFor(net.minecraft.server.level.ServerPlayer player) {
        var key=plan.sencly.research.Research.teamId(player);
        if(key==null || player.isSpectator() || !player.mayBuild() || !level.mayInteract(player,worldPosition)) return false;
        if(researchTeam==null) {
            researchTeam=key;
            setChanged();
        }
        return researchTeam.equals(key);
    }

    void configure(net.minecraft.server.level.ServerPlayer player, ItemStack sample) {
        if(!claimFor(player)) {
            Sencly.tell(player,"只有装配台所属队伍能切换配方。");
            return;
        }
        configure(sample);
        if(recipeId.isEmpty() && !sample.isEmpty()) Sencly.tell(player,"科研配方须由装配台所属队伍先解锁。");
    }

    void configure(ItemStack sample) {
        if(sample.isEmpty()) {
            // First copies have no sample. Keep all machine-only recipes accessible.
            var ids=new ArrayList<String>();
            for(var id:List.of("mix_board","coat_board","etch_circuit","vacuum_tube","micro_crystal","processor")) {
                var recipe=byKey(ResourceLocation.fromNamespaceAndPath("sencly",id));
                if(recipe instanceof AssemblyRecipe && runnable(recipe)) ids.add("sencly:"+id);
            }
            for(var plan:PLANS) {
                var recipe=byKey(ResourceLocation.fromNamespaceAndPath("sencly",plan.id));
                if(recipe!=null && runnable(recipe)) ids.add("sencly:"+plan.id);
            }
            level.getRecipeManager().getAllRecipesFor(AssemblyRecipe.TYPE).stream()
                .filter(h->runnable(h.value())).map(h->h.id().toString()).sorted()
                .filter(id->!ids.contains(id)).forEach(ids::add);
            if(!ids.isEmpty()) { select(ids.get((ids.indexOf(recipeId)+1)%ids.size())); return; }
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
    // A fast belt must not fill every slot before the slower ingredients arrive.
    // Only opening a new stack can reduce available space. Full stacks count as
    // future batches; ordinary repeated ingredients share one refillable stack.
    private boolean roomForMix(ItemStack incoming) {
        int free=0;
        for(var slot:input) {
            if(slot.isEmpty()) free++;
            else if(ItemStack.isSameItemSameComponents(slot,incoming)
                && slot.getCount()<Math.min(CAPACITY,slot.getMaxStackSize())) return true;
        }
        if(free==0) return false;
        var ingredients=live().getIngredients();
        if(free>=ingredients.size()) return true;
        var distinct=new ArrayList<net.minecraft.world.item.crafting.Ingredient>();
        for(var need:ingredients) {
            if(need.isEmpty()) continue;
            if(distinct.contains(need) && java.util.Arrays.stream(need.getItems())
                    .allMatch(s->s.getMaxStackSize()>=ingredients.size())) continue;
            distinct.add(need);
        }
        // Each remaining empty slot is a wildcard for one missing ingredient.
        // Non-stackable inputs may each satisfy only one matching cell.
        int[] capacity=new int[SLOTS];
        boolean[][] matches=new boolean[distinct.size()][SLOTS];
        boolean placed=false;
        for(int i=0;i<SLOTS;i++) {
            var slot=input.get(i);
            if(slot.isEmpty() && !placed) { slot=incoming; placed=true; }
            capacity[i]=slot.isEmpty()?1:Math.min(SLOTS,slot.getMaxStackSize());
            for(int c=0;c<distinct.size();c++)
                matches[c][i]=slot.isEmpty() || distinct.get(c).test(slot);
        }
        return AssemblerMatching.reserve(capacity,matches)!=null;
    }
    @Override boolean accept(ItemStack stack) {
        if(!wants(stack) || !roomForMix(stack)) return false;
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
        if(recipe==null) return "旧配方已停用 · 请重选";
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
        // Keep the translation key intact until the receiving client renders it.
        var recipe=live();
        Component title=recipe instanceof AssemblyRecipe
            ? recipe.getResultItem(level.registryAccess()).getHoverName() : Component.literal(job());
        p.displayClientMessage(title.copy().append(" · 朝"+side()+" · ").append(status()),true);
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
        CraftingRecipe live=live();
        if(live==null || live.getIngredients().isEmpty()) {
            note("配方不可用 · 请检查脚本",ItemStack.EMPTY);
            return;
        }
        if(!plan.sencly.research.Research.canAutomate(level,live,researchTeam)) {
            note(researchTeam==null?"未绑定队伍 · 持调度器潜行右键":"所属队伍尚未解锁此配方",ItemStack.EMPTY);
            return;
        }
        int ticks=live instanceof AssemblyRecipe a ? a.ticks() : 40;
        int cost=live instanceof AssemblyRecipe ? ticks*20 : 0;
        if(energy<cost) { note("等待供电 · 每批 "+cost+" FE", ItemStack.EMPTY); return; }
        progress+=STEP;
        if(progress<ticks) return;
        progress=0;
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
        var stocks=new ItemStack[total];
        int[] counts=new int[total];
        for(int i=0;i<total;i++) {
            stocks[i]=i<SLOTS?input.get(i):barrel.getItem(i-SLOTS);
            counts[i]=stocks[i].getCount();
        }
        var ingredientCells=new ArrayList<Integer>();
        var choicesByCell=new ArrayList<boolean[]>();
        for(int c=0;c<ings.size();c++) {
            var need=ings.get(c);
            if(need.isEmpty()) continue;
            boolean[] eligible=new boolean[total];
            boolean found=false;
            for(int i=0;i<total;i++) {
                eligible[i]=counts[i]>0 && need.test(stocks[i]);
                found|=eligible[i];
            }
            if(!found) {
                var choices=need.getItems();
                note("缺少原料 · ",choices.length>0?choices[0].copyWithCount(1):ItemStack.EMPTY);
                return;
            }
            ingredientCells.add(c);
            choicesByCell.add(eligible);
        }
        int[] selected=AssemblerMatching.reserve(counts, choicesByCell.toArray(boolean[][]::new));
        if(selected==null) {
            note("原料数量不足（同一份不能用于多个配方格）",ItemStack.EMPTY);
            return;
        }
        int[] take=new int[total];
        for(int c=0;c<selected.length;c++) {
            int slot=selected[c];
            take[slot]++;
            grid.set(ingredientCells.get(c),stocks[slot].copyWithCount(1));
        }
        var recipeInput=CraftingInput.of(width,count/width,grid);
        if(recipeInput.isEmpty() || !plan.sencly.research.Research.matchesAutomation(level,live,recipeInput,researchTeam)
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
        energy-=cost;
        cargo=out;
        if(level instanceof net.minecraft.server.level.ServerLevel world){
            plan.sencly.research.Research.produced(world,researchTeam,cargo);
            plan.sencly.research.Research.record(world,researchTeam,"assembled");
            FreightOrders.consumed(world,researchTeam,grid);
        }
        missing=ItemStack.EMPTY;
        state=cost==0?"自动装配 · 每批 2 秒":"四格装配 · 每批 "+cost+" FE";
        MachineFx.ASSEMBLE.pulse(level,worldPosition,direction(),true);
        sync();
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.saveAdditional(tag,lookup);
        tag.putInt("assemblyFE",energy);
        if(researchTeam!=null) tag.putUUID("ResearchTeam",researchTeam);
        if(!recipeId.isEmpty()) tag.putString("recipe",recipeId);
        tag.putString("readout",state);
        if(!missing.isEmpty()) tag.put("missing",missing.save(lookup));
        var list=new ListTag();
        for(var slot:input) if(!slot.isEmpty()) list.add(slot.save(lookup));
        if(!list.isEmpty()) tag.put("input",list);
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.loadAdditional(tag,lookup);
        energy=Math.clamp(tag.getInt("assemblyFE"),0,16000);
        researchTeam=tag.hasUUID("ResearchTeam")?tag.getUUID("ResearchTeam"):null;
        recipeId=tag.getString("recipe");
        if(recipeId.isEmpty() && tag.contains("plan")) recipeId="sencly:"+tag.getString("plan");
        state=tag.getString("readout");
        missing=ItemStack.parseOptional(lookup,tag.getCompound("missing"));
        for(int i=0;i<SLOTS;i++) input.set(i,ItemStack.EMPTY);
        var list=tag.getList("input",Tag.TAG_COMPOUND);
        for(int i=0;i<list.size() && i<SLOTS;i++) input.set(i,ItemStack.parseOptional(lookup,list.getCompound(i)));
    }
}
