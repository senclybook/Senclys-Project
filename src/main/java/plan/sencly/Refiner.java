package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

// 前期小熔炉：只认粗铜与粗铁，5 秒 1 锭，一次可投满一组，燃料与自动冶炼炉同为 1 煤 8 锭。
// 配方只要熔炉和铜锭，不用铁；冶炼炉负责 1 秒 1 锭和带子直连，两者分工不重叠。
final class Refiner extends Machine {
    Refiner(BlockPos pos,BlockState state) { super(pos,state); }

    static Item result(ItemStack raw) {
        if(raw.isEmpty()) return Items.AIR;
        if(raw.is(Items.RAW_COPPER)) return Items.COPPER_INGOT;
        if(raw.is(Items.RAW_IRON)) return Items.IRON_INGOT;
        return Items.AIR;
    }

    static boolean ingredient(ItemStack stack) { return isFuel(stack)||result(stack)!=Items.AIR; }

    // Hand loading may fill a stack. Conveyor transfer remains exactly one item.
    int loadStack(ItemStack stack) {
        if(isFuel(stack)) return accept(stack)?1:0;
        if(result(stack)==Items.AIR || (!cargo.isEmpty() &&
                !ItemStack.isSameItemSameComponents(cargo,stack))) return 0;
        int n=Math.min(stack.getCount(),Math.min(CAPACITY,stack.getMaxStackSize())-cargo.getCount());
        if(n<=0) return 0;
        if(cargo.isEmpty()) cargo=stack.copyWithCount(n); else cargo.grow(n);
        sync();
        return n;
    }

    @Override boolean accept(ItemStack stack) {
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
        return head.isEmpty() || (head.is(output) && head.getCount()<=CAPACITY-1);
    }

    // 100 游戏刻 = 5 秒 1 锭，是自动冶炼炉的五分之一速度。
    @Override void process(long time) {
        boolean changed=false;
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
                setChanged();
                if(progress>=100) {
                    progress=0;
                    charge--;
                    cargo.shrink(1);
                    if(head.isEmpty()) head=new ItemStack(output,1);
                    else head.grow(1);
                    if(!hadOutput && push(head,time)) head.shrink(1);
                    changed=true;
                    ((ServerLevel)level).sendParticles(ParticleTypes.FLAME,worldPosition.getX()+0.5,
                        worldPosition.getY()+1.03,worldPosition.getZ()+0.5,2,0.11,0.04,0.11,0.01);
                }
            }
        }
        if(changed) sync();
    }

    String status() {
        if(head.getCount()>=CAPACITY || (!cargo.isEmpty() && !room(result(cargo)))) return "清空出料口";
        if(cargo.isEmpty()) return "等待粗铜或粗铁";
        if(charge==0) return "缺煤 · 机顶木桶可续煤";
        return "精炼中 · 5 秒 1 锭";
    }

    @Override void describe(Player p) {
        p.displayClientMessage(Component.literal(status()+" · 原料 "+cargo.getCount()+" · 成品 "+head.getCount()
            +" · 余热 "+charge+" 次 · 朝"+side()),true);
    }
}
