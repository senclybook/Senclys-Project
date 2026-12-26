package plan.sencly;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;

/** Only manifested goods have a transport cost. Player movement and inventory capacity are untouched. */
public final class CargoVolume {
    private CargoVolume(){}
    public static final int UNRATED=1<<23;
    public static int units(ItemStack stack){return measure(stack,0,new int[]{512});}
    public static int perItem(ItemStack stack){return stack.isEmpty()?0:units(stack.copyWithCount(1));}
    private static int measure(ItemStack stack,int depth,int[] budget){
        if(stack.isEmpty())return 0;
        if(depth>=6||--budget[0]<0||stack.has(DataComponents.CONTAINER_LOOT)
                ||stack.has(DataComponents.BLOCK_ENTITY_DATA))return UNRATED;
        var key=BuiltInRegistries.ITEM.getKey(stack.getItem());
        if(key.toString().equals("sencly_stellaris:starship"))return UNRATED;
        long held=0;
        var contents=stack.get(DataComponents.CONTAINER);
        var bundle=stack.get(DataComponents.BUNDLE_CONTENTS);
        if(contents!=null||bundle!=null){
            for(var nested:contents!=null?contents.nonEmptyItems():bundle.items()){
                held+=measure(nested,depth+1,budget);
                if(held>=UNRATED)return UNRATED;
            }
        }else{
            var storage=stack.getCapability(Capabilities.ItemHandler.ITEM);
            if(storage!=null){
                if(storage.getSlots()>budget[0])return UNRATED;
                for(int i=0;i<storage.getSlots();i++){
                    held+=measure(storage.getStackInSlot(i),depth+1,budget);
                    if(held>=UNRATED)return UNRATED;
                }
            }
        }
        // A pallet is a real shipment of nine structural blocks.
        if(key.getNamespace().equals("sencly")&&key.getPath().startsWith("pallet_"))held=Math.max(9,held);
        return (int)Math.min(UNRATED,Math.max(1,held)*stack.getCount());
    }
    /** Transfer only between two synchronous server-owned inventories. Never stage goods on the ground. */
    public static int move(Container from,int slot,Container to,int limit){
        if(from==to||slot<0||slot>=from.getContainerSize()||limit<=0)return 0;
        ItemStack source=from.getItem(slot);
        if(source.isEmpty())return 0;
        int n=Math.min(limit,source.getCount()),left=n;
        int end=to instanceof Inventory?36:to.getContainerSize();
        for(int pass=0;pass<2&&left>0;pass++)for(int i=0;i<end&&left>0;i++){
            var dest=to.getItem(i);
            if(pass==0?dest.isEmpty()||!ItemStack.isSameItemSameComponents(dest,source):!dest.isEmpty())continue;
            if(!to.canPlaceItem(i,source))continue;
            int room=Math.min(source.getMaxStackSize(),to.getMaxStackSize(source))-dest.getCount();
            int give=Math.min(room,left);
            if(give<=0)continue;
            int count=dest.getCount()+give;
            var next=source.copyWithCount(count);
            source.shrink(give);left-=give;
            to.setItem(i,next);
        }
        if(n!=left){
            if(source.isEmpty())from.setItem(slot,ItemStack.EMPTY);
            from.setChanged();to.setChanged();
        }
        return n-left;
    }
}
