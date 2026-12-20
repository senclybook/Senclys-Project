package plan.sencly;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.*;
import static plan.sencly.ShuttleOrder.Status.*;

/** Snapshot of one coal payment and one stackable cargo lot. Preserve authentic field-survey components. */
final class ShuttleLoad {
    final Map<Integer,ItemStack> before=new LinkedHashMap<>();
    final Map<Integer,Integer> amounts=new LinkedHashMap<>();
    final Warehouse.Stock source;
    ShuttleOrder.Status blocked;
    ItemStack load=ItemStack.EMPTY;

    private static boolean plain(ItemStack s){
        if(s.getComponentsPatch().isEmpty())return true;
        var data=s.get(DataComponents.CUSTOM_DATA);
        return data!=null&&s.getComponentsPatch().size()==1&&data.copyTag().size()==1&&!SampleOrigin.code(s).isEmpty();
    }
    ShuttleLoad(Warehouse.Stock dock,ShuttleOrder order){
        source=dock;
        int fuel=-1,quantity=order.loadSize();
        var stock=new ArrayList<ItemStack>();
        for(int i=0;i<source.getContainerSize();i++){
            var s=source.getItem(i);
            if(s.isEmpty()||!plain(s))continue;
            if(s.is(Items.CHARCOAL)||s.is(Items.COAL)&&fuel<0)fuel=i;
            if(!s.is(order.loading()))continue;
            ItemStack group=null;
            for(var old:stock)if(ItemStack.isSameItemSameComponents(old,s)){group=old;break;}
            if(group==null)stock.add(s.copy());else group.grow(s.getCount());
        }
        for(var group:stock){
            int cost=fuel>=0&&ItemStack.isSameItemSameComponents(source.getItem(fuel),group)?1:0;
            if(group.getCount()>=quantity+cost+order.reserve){load=group.copyWithCount(quantity);break;}
        }
        if(load.isEmpty()){blocked=FILL;return;}
        if(fuel<0){blocked=COAL;return;}
        debit(fuel,1);
        for(int i=0;i<source.getContainerSize()&&quantity>0;i++){
            var stack=source.getItem(i);
            if(!ItemStack.isSameItemSameComponents(stack,load))continue;
            int take=Math.min(quantity,stack.getCount()-amounts.getOrDefault(i,0));
            if(take>0){debit(i,take);quantity-=take;}
        }
        if(quantity!=0)blocked=FILL;
    }
    private void debit(int slot,int amount){
        before.computeIfAbsent(slot,i->source.getItem(i).copy());
        amounts.merge(slot,amount,Integer::sum);
    }
    boolean commit(){
        if(blocked!=null||source.isRemoved())return false;
        for(var row:before.entrySet())if(!ItemStack.matches(source.getItem(row.getKey()),row.getValue()))return false;
        for(var row:amounts.entrySet())source.removeItem(row.getKey(),row.getValue());
        source.setChanged();
        return true;
    }
}
