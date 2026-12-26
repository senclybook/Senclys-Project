package plan.sencly;

import static plan.sencly.Words.tr;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

// The rear slot is one stack of raw metal. Finished ingots have a separate buffer.
final class Smelter extends Machine {
    private final boolean crusher;
    private static final class Ore {
        static final Item IRON=Sencly.createItem("crushed_raw_iron");
        static final Item COPPER=Sencly.createItem("crushed_raw_copper");
        static final Item GOLD=Sencly.createItem("crushed_raw_gold");
    }
    Smelter(BlockPos pos,BlockState state) { super(pos,state); crusher=state.is(Industry.CRUSHER.get()); }

    private Item result(ItemStack raw) { return result(raw,crusher); }
    static Item result(ItemStack raw,boolean crush) {
        if(raw.isEmpty()) return Items.AIR;
        if(raw.is(Items.RAW_IRON) || (!crush && raw.is(Ore.IRON))) return crush?Ore.IRON:Items.IRON_INGOT;
        if(raw.is(Items.RAW_COPPER) || (!crush && raw.is(Ore.COPPER))) return crush?Ore.COPPER:Items.COPPER_INGOT;
        if(raw.is(Items.RAW_GOLD) || (!crush && raw.is(Ore.GOLD))) return crush?Ore.GOLD:Items.GOLD_INGOT;
        return Items.AIR;
    }

    static java.util.List<Item> recipeInputs(boolean crush) {
        return crush ? java.util.List.of(Items.RAW_COPPER, Items.RAW_IRON, Items.RAW_GOLD)
            : java.util.List.of(Items.RAW_COPPER, Items.RAW_IRON, Items.RAW_GOLD, Ore.COPPER, Ore.IRON, Ore.GOLD);
    }

    static boolean ingredient(ItemStack stack,boolean crush) { return isFuel(stack)||result(stack,crush)!=Items.AIR; }

    // Hand loading may fill a stack (up to 4 coal = 32 heat). Conveyor transfer remains strictly one coal.
    static final int MAX_HAND_CHARGE=PER_COAL*4;
    int loadStack(ItemStack stack) {
        if(isFuel(stack)) {
            int room=(MAX_HAND_CHARGE-charge)/PER_COAL;
            int take=Math.min(stack.getCount(),room);
            if(take<=0) return 0;
            charge+=take*PER_COAL;
            sync();
            return take;
        }
        if(result(stack)==Items.AIR || (!cargo.isEmpty() &&
                !ItemStack.isSameItemSameComponents(cargo,stack))) return 0;
        int n=Math.min(stack.getCount(),Math.min(CAPACITY,stack.getMaxStackSize())-cargo.getCount());
        if(n<=0) return 0;
        if(cargo.isEmpty()) cargo=stack.copyWithCount(n); else cargo.grow(n);
        sync();
        return n;
    }

    @Override boolean accept(ItemStack stack) {
        if(level instanceof net.minecraft.server.level.ServerLevel world){
            String job=FreightOrders.requested(world,operator,stack);
            if(!job.isEmpty()&&(crusher||!job.equals("smelt")))return false;
        }
        if(isFuel(stack)) {
            if(charge!=0) return false;
            charge=PER_COAL;
        } else {
            if(result(stack)==Items.AIR) return false;
            if(cargo.isEmpty()) cargo=stack.copyWithCount(1);
            else if(ItemStack.isSameItemSameComponents(cargo,stack) && cargo.getCount()<cargo.getMaxStackSize()) cargo.grow(1);
            else return false;
        }
        sync();
        return true;
    }

    private boolean room(Item output) {
        return head.isEmpty() || (head.is(output) && head.getCount()<=CAPACITY-(crusher?2:1));
    }

    @Override void process(long time) {
        boolean changed=false, worked=false;
        boolean hadOutput=!head.isEmpty();
        if(hadOutput && push(head,time)) { head.shrink(1); changed=true; }
        var output=result(cargo);
        if(output!=Items.AIR && room(output)) {
            if(charge==0) {
                refuel();
                if(charge!=0) changed=true;
            }
            if(charge>0) {
                progress+=STEP;
                worked=true;
                setChanged();
                if(progress>=20) {
                    progress=0;
                    charge--;
                    if(level instanceof net.minecraft.server.level.ServerLevel world){
                        if(!crusher)FreightOrders.smelt(world,operator,worldPosition,cargo,new ItemStack(output));
                        else plan.sencly.research.Research.record(world,operator,"crushed");
                        FreightOrders.consumed(world,operator,java.util.List.of(cargo));
                        FactoryTelemetry.consumed(world,operator,cargo.getItem(),1);
                        FactoryTelemetry.produced(world,operator,output,crusher?2:1);
                    }
                    cargo.shrink(1);
                    int yield=crusher?2:1;
                    if(head.isEmpty()) head=new ItemStack(output,yield);
                    else head.grow(yield);
                    if(!hadOutput && push(head,time)) head.shrink(1);
                    changed=true;
                    (crusher?MachineFx.CRUSH:MachineFx.SMELT).pulse(level,worldPosition,direction(),true);
                }
            }
        }
        if(changed) sync();
        if(crusher) WorkshopVisual.set(level,worldPosition,worked);
    }

    Component status() {
        if(head.getCount()>=CAPACITY || (!cargo.isEmpty() && !room(result(cargo)))) return tr("line.blocked");
        if(cargo.isEmpty()) return tr(crusher?"line.raw":"line.crushed");
        if(charge==0) return tr("line.coal");
        return tr(crusher?"line.crush":"line.smelt");
    }

    @Override void describe(Player p) {
        p.displayClientMessage(tr("line.status",status(),cargo.getCount(),head.getCount(),charge,side()),true);
    }
}
