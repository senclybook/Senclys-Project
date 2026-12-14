package plan.sencly;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Whitelist only the pack's consumable, return-free crafting recipes. Always resolve the live recipe. */
final class Assembler extends Machine {
    record Plan(String id,String title) {}
    static final Plan[] PLANS={
        new Plan("copper_wire","铜线"), new Plan("coil","铜线圈"), new Plan("machine_frame","标准机架"),
        new Plan("circuit","基础电路板"), new Plan("motor","电动机"), new Plan("belt_roll","运输带 · 整卷"),
        new Plan("splitter_batch","分流器 · 批量"), new Plan("miner_batch","一代矿机 · 批量"),
        new Plan("miner_mk2","二代矿机"), new Plan("smelter","自动冶炼炉"), new Plan("crusher","辊式破碎机"),
        new Plan("assembler","自动装配台"), new Plan("belt_batch","运输带 · 铜板"),
        new Plan("belt","运输带 · 铜锭"), new Plan("miner","一代矿机"), new Plan("splitter","分流器"),
        new Plan("vacuum_tube","真空管"), new Plan("micro_crystal","微晶元件"), new Plan("processor","处理器"),
        new Plan("turbine","电磁涡轮"), new Plan("particle_container","粒子容器"), new Plan("space_warper","空间翘曲器")
    };
    int plan=-1;
    String state="请先选择配方";
    ItemStack missing=ItemStack.EMPTY;
    Assembler(BlockPos pos,BlockState block) { super(pos,block); }

    private CraftingRecipe recipe(int n) {
        var entry=level.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("sencly",PLANS[n].id));
        return entry.isPresent() && entry.get().value() instanceof CraftingRecipe recipe ? recipe:null;
    }

    void configure(ItemStack sample) {
        for(int i=1;i<=PLANS.length;i++) {
            int n=(plan+i)%PLANS.length;
            CraftingRecipe next=recipe(n);
            if(next==null || (!sample.isEmpty() && !next.getResultItem(level.registryAccess()).is(sample.getItem()))) continue;
            plan=n;
            progress=0;
            state="配方已切换";
            missing=ItemStack.EMPTY;
            sync();
            return;
        }
        note("没有匹配配方 · 清空副手再试",ItemStack.EMPTY);
    }

    String job() { return plan<0?"装配待命":PLANS[plan].title; }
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
    @Override void process(long time) {
        if(!cargo.isEmpty()) {
            if(push(cargo,time)) { cargo.shrink(1); sync(); }
            return;
        }
        if(plan<0) return;
        if(level.hasNeighborSignal(worldPosition)) {
            note("红石暂停",ItemStack.EMPTY);
            return;
        }
        progress+=STEP;
        if(progress<40) return;
        progress=0;
        if(!(level.getBlockEntity(worldPosition.above()) instanceof BarrelBlockEntity source)) {
            note("请在机顶放置原料木桶",ItemStack.EMPTY);
            return;
        }
        CraftingRecipe live=recipe(plan);
        if(live==null || live.getIngredients().isEmpty()) {
            note("配方不可用 · 请检查脚本",ItemStack.EMPTY);
            return;
        }
        // Reserve every slot first. A shortage, a reload or a blocked output cannot consume half a batch.
        var grid=new ArrayList<ItemStack>();
        int[] take=new int[source.getContainerSize()];
        for(var need:live.getIngredients()) {
            if(need.isEmpty()) { grid.add(ItemStack.EMPTY); continue; }
            int slot=0;
            while(slot<take.length && (source.getItem(slot).getCount()<=take[slot] || !need.test(source.getItem(slot)))) slot++;
            if(slot==take.length) {
                var choices=need.getItems();
                note("缺少原料 · ",choices.length>0?choices[0].copyWithCount(1):ItemStack.EMPTY);
                return;
            }
            take[slot]++;
            grid.add(source.getItem(slot).copyWithCount(1));
        }
        int width=grid.size()==1?1:3;
        if(grid.size()>9 || grid.size()%width!=0) { note("配方尺寸不符",ItemStack.EMPTY); return; }
        var input=CraftingInput.of(width,grid.size()/width,grid);
        if(input.isEmpty() || !live.matches(input,level) || live.getRemainingItems(input).stream().anyMatch(s->!s.isEmpty())) {
            note("配方不适用",ItemStack.EMPTY);
            return;
        }
        var out=live.assemble(input,level.registryAccess());
        if(out.isEmpty() || out.getCount()>out.getMaxStackSize()) return;
        for(int i=0;i<take.length;i++) if(take[i]>0) source.removeItem(i,take[i]);
        source.setChanged();
        cargo=out;
        missing=ItemStack.EMPTY;
        state="自动装配 · 每批 2 秒";
        ((ServerLevel)level).sendParticles(ParticleTypes.WAX_OFF,worldPosition.getX()+.5,
            worldPosition.getY()+.9,worldPosition.getZ()+.5,3,.4,.12,.4,.02);
        sync();
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.saveAdditional(tag,lookup);
        if(plan>=0) tag.putString("plan",PLANS[plan].id);
        tag.putString("readout",state);
        if(!missing.isEmpty()) tag.put("missing",missing.save(lookup));
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.loadAdditional(tag,lookup);
        plan=-1;
        for(int i=0;i<PLANS.length;i++) if(PLANS[i].id.equals(tag.getString("plan"))) plan=i;
        state=tag.getString("readout");
        missing=ItemStack.parseOptional(lookup,tag.getCompound("missing"));
    }
}
