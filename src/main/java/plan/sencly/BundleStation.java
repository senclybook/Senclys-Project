package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import java.util.List;

/** One carrier holds exactly two equivalent stackable goods. A partial unloading remains in cargo. */
final class BundleStation extends Machine {
    static final net.neoforged.neoforge.registries.DeferredItem<Carrier> PAIR =
        Sencly.ITEMS.registerItem("freight_pair", Carrier::new);
    static void init() {}
    static final class Carrier extends Item {
        Carrier(Properties p){ super(p.stacksTo(1)); }
        @Override public boolean canFitInsideContainerItems() { return false; }
        @Override public Component getName(ItemStack stack){
            return Component.translatable("item.sencly.freight_pair",contents(stack).getHoverName());
        }
        @Override public InteractionResultHolder<ItemStack> use(Level level,Player p,InteractionHand hand){
            var stack=p.getItemInHand(hand);
            ItemStack unpack=contents(stack);
            if(unpack.isEmpty()) return InteractionResultHolder.fail(stack);
            if(p instanceof ServerPlayer player) {
                stack.shrink(1);
                Sencly.give(player,unpack);
            }
            return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
        }
    }
    static ItemStack contents(ItemStack carrier){
        if(!carrier.is(PAIR.get())) return ItemStack.EMPTY;
        ItemContainerContents source=carrier.get(DataComponents.CONTAINER);
        if(source==null) return ItemStack.EMPTY;
        ItemStack inside=source.copyOne();
        return inside.is(PAIR.get())||inside.getCount()!=2 ? ItemStack.EMPTY : inside;
    }
    private static boolean combinable(ItemStack t){
        return !t.isEmpty() && t.getMaxStackSize()>=2 && !t.has(DataComponents.CONTAINER)
            && !t.has(DataComponents.BUNDLE_CONTENTS);
    }

    BundleStation(BlockPos pos,BlockState s){ super(pos,s); }
    private boolean packs() { return getBlockState().is(Industry.PACKER.get()); }
    @Override boolean accept(ItemStack item){
        if(packs()){
            if(!combinable(item)||cargo.getCount()>=2) return false;
            if(cargo.isEmpty()) cargo=item.copyWithCount(1);
            else if(ItemStack.isSameItemSameComponents(cargo,item)) cargo.grow(1);
            else return false;
        } else {
            if(!cargo.isEmpty()) return false;
            var goods=contents(item);
            if(goods.isEmpty()) return false;
            cargo=goods;
        }
        sync();
        return true;
    }
    private void fill(){
        var from=worldPosition.relative(direction().getOpposite());
        if(!level.hasChunkAt(from)||level.getBlockEntity(from) instanceof Machine) return;
        var source=level.getCapability(Capabilities.ItemHandler.BLOCK,from,direction());
        if(source==null)return;
        for(int i=0;i<source.getSlots();i++){
            var trial=source.extractItem(i,packs()?2:1,true);
            if(packs()?(!combinable(trial)||trial.getCount()!=2):contents(trial).isEmpty())continue;
            var taken=source.extractItem(i,packs()?2:1,false);
            if(taken.isEmpty())return;
            cargo=packs()?taken:contents(taken);
            if(cargo.isEmpty())cargo=taken;
            sync();
            return;
        }
    }
    @Override void process(long tick) {
        if(cargo.isEmpty())fill();
        if(cargo.isEmpty())return;
        if(packs()){
            if(cargo.getCount()!=2||!combinable(cargo))return;
            var parcel=new ItemStack(PAIR.get());
            parcel.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(cargo.copy())));
            if(push(parcel,tick)){milestone("paired");cargo=ItemStack.EMPTY;sync();}
        } else {
            for(int i=0;i<2&&!cargo.isEmpty();i++) {
                if(!push(cargo,tick))break;
                milestone("unpaired");
                cargo.shrink(1);sync();
            }
        }
    }
}
