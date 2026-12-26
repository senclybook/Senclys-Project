package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

// Uses ordinary smelting recipes at twice the furnace speed, with a separate output buffer.
final class Refiner extends Machine {
    Refiner(BlockPos pos,BlockState state) { super(pos,state); }

    private Optional<RecipeHolder<SmeltingRecipe>> recipe(ItemStack stack) {
        if(stack.isEmpty()) return Optional.empty();
        return level.getRecipeManager().getRecipeFor(RecipeType.SMELTING,new SingleRecipeInput(stack),level);
    }

    private ItemStack product(ItemStack stack) {
        return recipe(stack).map(h->h.value().assemble(new SingleRecipeInput(stack.copyWithCount(1)),
            level.registryAccess()).copy()).orElse(ItemStack.EMPTY);
    }

    private int time(ItemStack stack) {
        return recipe(stack).map(h->Math.max(20,h.value().getCookingTime()/2)).orElse(100);
    }

    static boolean smeltable(Level level,ItemStack stack) {
        return !stack.isEmpty() && level.getRecipeManager()
            .getRecipeFor(RecipeType.SMELTING,new SingleRecipeInput(stack),level).isPresent();
    }

    static boolean ingredient(Level level,ItemStack stack) { return isFuel(stack)||smeltable(level,stack); }

    // Hand loading may fill a stack (up to 4 coal = 32 heat). Conveyor transfer remains strictly one coal.
    int loadStack(ItemStack stack) {
        if(isFuel(stack)) {
            int room=(Smelter.MAX_HAND_CHARGE-charge)/PER_COAL;
            int take=Math.min(stack.getCount(),room);
            if(take<=0) return 0;
            charge+=take*PER_COAL;
            sync();
            return take;
        }
        if(!smeltable(level,stack) || (!cargo.isEmpty() &&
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
            if(!job.isEmpty()&&(!job.equals("smelt")))return false;
        }
        if(isFuel(stack)) {
            if(charge!=0) return false;
            charge=PER_COAL;
        } else {
            if(!smeltable(level,stack)) return false;
            if(cargo.isEmpty()) cargo=stack.copyWithCount(1);
            else if(ItemStack.isSameItemSameComponents(cargo,stack) && cargo.getCount()<cargo.getMaxStackSize()) cargo.grow(1);
            else return false;
        }
        sync();
        return true;
    }

    static boolean canStoreOutput(ItemStack head, ItemStack output) {
        if (output.isEmpty()) return false;
        int capacity=Math.min(CAPACITY,output.getMaxStackSize());
        return output.getCount()<=capacity && (head.isEmpty()
            || ItemStack.isSameItemSameComponents(head,output) && head.getCount()<=capacity-output.getCount());
    }

    private boolean room(ItemStack output) { return canStoreOutput(head,output); }

    @Override void process(long time) {
        boolean changed=false;
        boolean hadOutput=!head.isEmpty();
        if(hadOutput && push(head,time)) { head.shrink(1); changed=true; }
        var output=product(cargo);
        if(!output.isEmpty() && room(output)) {
            if(charge==0) {
                refuel();
                if(charge!=0) changed=true;
            }
            if(charge>0) {
                progress+=STEP;
                setChanged();
                if(progress>=time(cargo)) {
                    progress=0;
                    charge--;
                    if(level instanceof net.minecraft.server.level.ServerLevel world){
                        FreightOrders.smelt(world,operator,worldPosition,cargo,output);
                        FreightOrders.consumed(world,operator,java.util.List.of(cargo));
                        FactoryTelemetry.consumed(world,operator,cargo.getItem(),1);
                        FactoryTelemetry.produced(world,operator,output.getItem(),output.getCount());
                        plan.sencly.research.Research.record(world,operator,"refined");
                    }
                    cargo.shrink(1);
                    if(head.isEmpty()) head=output.copy();
                    else head.grow(output.getCount());
                    if(!hadOutput && !head.isEmpty() && push(head,time)) head.shrink(1);
                    changed=true;
                    MachineFx.REFINE.pulse(level,worldPosition,direction(),true);
                }
            }
        }
        if(changed) sync();
    }

    Component status() {
        var output=product(cargo);
        if(head.getCount()>=CAPACITY || (!output.isEmpty() && !room(output))) return tr("line.blocked");
        if(cargo.isEmpty() || output.isEmpty()) return tr("line.feed");
        if(charge==0) return tr("line.coal");
        return tr("line.refine",time(cargo)/20.0);
    }

    @Override void describe(Player p) {
        p.displayClientMessage(tr("line.status",status(),cargo.getCount(),head.getCount(),charge,side()),true);
    }
}
