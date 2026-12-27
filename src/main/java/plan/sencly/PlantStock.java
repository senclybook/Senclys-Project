package plan.sencly;

import java.util.*;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.items.IItemHandler;

/** Factory slots form a single transactional input/output boundary for menus and external logistics. */
final class PlantStock implements IItemHandler {
    static final int BUILD=24,CATALYST=24,OUTPUT=25,SIZE=29;
    final ProcessPlant plant;
    NonNullList<ItemStack> stacks=NonNullList.withSize(SIZE,ItemStack.EMPTY);
    PlantStock(ProcessPlant owner){plant=owner;}
    @Override public int getSlots(){return SIZE;}
    @Override public ItemStack getStackInSlot(int i){
        return plant.isRemoved()||i<0||i>=SIZE?ItemStack.EMPTY:stacks.get(i);
    }
    @Override public int getSlotLimit(int i){return i<0||i>=SIZE?0:64;}
    @Override public boolean isItemValid(int i,ItemStack item){
        if(i<0||i>=OUTPUT||item.isEmpty()||plant.isRemoved())return false;
        if(i==CATALYST)return plant.catalyst(item);
        if(i>=plant.workSlots()||!plant.accepts(item)||plant.catalystOnly(item))return false;
        if(ProcessSeries.dock(plant.station)){
            var job=plant.primary();
            if(job==null||i>=job.inputs().size()||!item.is(job.inputs().get(i).getItem()))return false;
        }
        return true;
    }
    @Override public ItemStack insertItem(int i,ItemStack offered,boolean simulate){
        if(!plant.readyForIO()||!isItemValid(i,offered))return offered;
        var existing=stacks.get(i);
        if(!existing.isEmpty()&&!ItemStack.isSameItemSameComponents(existing,offered))return offered;
        if(existing.isEmpty()&&i!=CATALYST){
            for(int other=0;other<plant.workSlots();other++){
                if(other==i)continue;
                var s=stacks.get(other);
                if(!s.isEmpty()&&ItemStack.isSameItemSameComponents(s,offered))return offered;
            }
        }
        int inserted=Math.min(offered.getCount(),offered.getMaxStackSize()-existing.getCount());
        if(inserted<=0)return offered;
        if(!simulate){
            stacks.set(i,offered.copyWithCount(existing.getCount()+inserted));plant.setChanged();
        }
        return offered.copyWithCount(offered.getCount()-inserted);
    }
    @Override public ItemStack extractItem(int i,int amount,boolean simulate){
        if(!plant.readyForIO()||i<OUTPUT||i>=SIZE||amount<=0)return ItemStack.EMPTY;
        var stack=stacks.get(i);
        if(stack.isEmpty())return ItemStack.EMPTY;
        var result=stack.copyWithCount(Math.min(amount,stack.getCount()));
        if(!simulate){stack.shrink(result.getCount());plant.setChanged();}
        return result;
    }
    boolean tool(ProcessRecipe recipe){
        if(recipe.catalyst().isEmpty())return true;
        return stacks.get(CATALYST).is(recipe.catalyst().getItem());
    }
    boolean supplied(ProcessRecipe recipe,int batch){
        boolean repair=WorkshopGear.service(recipe);
        for(var in:recipe.inputs()){
            int left=in.getCount()*batch;
            for(int i=0;i<plant.workSlots()&&left>0;i++)if(matches(stacks.get(i),in,recipe)&&(!repair||in!=recipe.inputs().getFirst()||stacks.get(i).isDamaged()))left-=stacks.get(i).getCount();
            if(left>0)return false;
        }
        return true;
    }
    private boolean matches(ItemStack have,ItemStack request,ProcessRecipe recipe){
        if(have.isEmpty()||!recipe.matchesInput(request,have))return false;
        if(have.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA)&&plant.getLevel() instanceof net.minecraft.server.level.ServerLevel world){
            String target=FreightOrders.requested(world,plant.team,have);
            if(!target.isEmpty()&&plant.jobs().stream().noneMatch(h->h.value()==recipe&&h.id().toString().equals(target)))return false;
        }
        return request.getComponentsPatch().isEmpty()||ItemStack.isSameItemSameComponents(have,request);
    }
    private static boolean store(NonNullList<ItemStack> inventory,ItemStack result,int n){
        int left=result.getCount()*n;
        for(int k=0;k<2&&left>0;k++)for(int i=OUTPUT;i<SIZE&&left>0;i++){
            var inside=inventory.get(i);
            if(k==0?inside.isEmpty()||!ItemStack.isSameItemSameComponents(inside,result):!inside.isEmpty())continue;
            int count=Math.min(left,result.getMaxStackSize()-inside.getCount());
            if(count>0){inventory.set(i,result.copyWithCount(count+inside.getCount()));left-=count;}
        }
        return left==0;
    }
    record Change(NonNullList<ItemStack> after,List<ItemStack> used,int wear){}
    Change quote(ProcessRecipe recipe,int batch,int wear){
        if(batch>1&&WorkshopGear.individual(recipe)||!tool(recipe)||!supplied(recipe,batch))return null;
        var copy=NonNullList.withSize(SIZE,ItemStack.EMPTY);
        for(int i=0;i<SIZE;i++)copy.set(i,stacks.get(i).copy());
        List<ItemStack> used=new ArrayList<>();
        for(var need:recipe.inputs()){
            int left=need.getCount()*batch;
            for(int i=0;i<plant.workSlots()&&left>0;i++){
                var s=copy.get(i);
                if(!matches(s,need,recipe)||need==recipe.inputs().getFirst()&&WorkshopGear.service(recipe)&&!s.isDamaged())continue;
                var take=s.split(left);used.add(take);left-=take.getCount();
            }
            if(left>0)return null;
        }
        int newWear=wear;
        if(recipe.life()>0){
            newWear+=batch;
            int spent=newWear/recipe.life();newWear%=recipe.life();
            if(spent+(newWear>0?1:0)>copy.get(CATALYST).getCount())return null;
            if(spent>0){
                copy.get(CATALYST).shrink(spent);
                if(!store(copy,new ItemStack(ProductionParts.item("spent_catalyst")),spent))return null;
            }
        }
        for(var product:recipe.products()){
            var result=WorkshopGear.upgrade(recipe,product,used);
            result=SampleOrigin.process(plant,recipe,result,used,batch);
            if(!store(copy,result,batch))return null;
        }
        return new Change(copy,List.copyOf(used),newWear);
    }
}
