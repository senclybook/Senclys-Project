package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

final class Splitter extends Machine {
    boolean rightNext;
    Item filter=Items.AIR;

    Splitter(BlockPos pos,BlockState state) { super(pos,state); }

    // Store a type only. The player's sample and its components never enter the inventory.
    void configure(ItemStack sample) {
        filter=sample.isEmpty()?Items.AIR:sample.getItem();
        blocked=false;
    }

    @Override boolean accept(ItemStack stack) {
        if(head.isEmpty()) head=stack.copyWithCount(1);
        else if(cargo.isEmpty()) cargo=stack.copyWithCount(1);
        else return false;
        sync();
        return true;
    }

    @Override void process(long time) {
        if(head.isEmpty()) {
            if(cargo.isEmpty()) return;
            head=cargo;
            cargo=ItemStack.EMPTY;
            sync();
        }
        boolean sorted=filter!=Items.AIR;
        boolean right=sorted?head.is(filter):rightNext;
        boolean sent=push(head,time,right?direction().getClockWise():direction());
        if(!sent && !sorted) {
            right=!right;
            sent=push(head,time,right?direction().getClockWise():direction());
        }
        if(sent) {
            rightNext=!right;
            head=cargo;
            cargo=ItemStack.EMPTY;
        }
        if(sent || !blocked) {
            blocked=!sent;
            sync();
        }
    }

    Component mode() {
        return filter==Items.AIR?Component.literal("均分 · 直行与右转轮流出货"):
            Component.literal("右转 ").append(filter.getDescription()).append(" · 其余直行");
    }

    @Override void describe(Player p) {
        p.displayClientMessage(Component.literal("主出口朝"+side()+" · ").append(mode()),true);
    }

    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.saveAdditional(tag,lookup);
        tag.putBoolean("rightNext",rightNext);
        if(filter!=Items.AIR) tag.putString("filter",BuiltInRegistries.ITEM.getKey(filter).toString());
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.loadAdditional(tag,lookup);
        rightNext=tag.getBoolean("rightNext");
        var key=ResourceLocation.tryParse(tag.getString("filter"));
        filter=key==null?Items.AIR:BuiltInRegistries.ITEM.get(key);
    }
}
