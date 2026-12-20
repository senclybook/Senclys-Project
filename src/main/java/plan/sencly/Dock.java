package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** One charging cradle. The shared cargo slot preserves the complete stack, including its battery. */
final class Dock extends Machine implements IEnergyStorage {
    static final int LIMIT=8000, FUEL=4000, RATE=500;
    Dock(BlockPos pos,BlockState state) { super(pos,state); }

    static boolean supports(ItemStack s) {
        return s.getItem() instanceof FieldKit.Extractor || s.getItem() instanceof Jetpack || s.is(WorkshopGear.CHEST.get()) || s.is(FieldKit.CELL.get());
    }
    @Override boolean accept(ItemStack stack) {
        if(isFuel(stack)) {
            if(charge>LIMIT-FUEL) return false;
            charge+=FUEL;
        } else {
            if(!supports(stack) || !cargo.isEmpty()) return false;
            cargo=stack.copyWithCount(1);
        }
        sync();
        return true;
    }

    @Override void process(long time) {
        if(!supports(cargo) || level.hasNeighborSignal(worldPosition)) return;
        var item=new FieldKit.Battery(cargo);
        boolean changed=false;
        if(item.getEnergyStored()<item.getMaxEnergyStored()) {
            // Never burn from the top container while idle or while buffered FE is available.
            if(charge==0) {
                if(!takeFuel()) return;
                charge=FUEL;
            }
            int received=item.receiveEnergy(Math.min(charge,RATE),false);
            charge-=received;
            if(received>0)milestone("charged");
            if(received>0) MachineFx.CHARGE.pulse(level,worldPosition,direction(),
                item.getEnergyStored()==item.getMaxEnergyStored());
            changed=true;
        }
        if(item.getEnergyStored()==item.getMaxEnergyStored() && push(cargo,time)) {
            cargo=ItemStack.EMPTY;
            changed=true;
        }
        if(changed) sync();
    }
    String status() {
        if(level!=null && level.hasNeighborSignal(worldPosition)) return "红石暂停";
        if(!supports(cargo)) return "等待电池、开采器或轻型喷气背包";
        var item=new FieldKit.Battery(cargo);
        if(item.getEnergyStored()==item.getMaxEnergyStored()) return "充电完成 · 空手取回或接带出货";
        return charge==0?"等待供电 · 投煤或连接 FE":"正在充电 · 2,000 FE/秒";
    }
    String energy() {
        if(!supports(cargo)) return "储能 "+charge+" / "+LIMIT+" FE";
        var item=new FieldKit.Battery(cargo);
        return "设备 "+item.getEnergyStored()+" / "+item.getMaxEnergyStored()+" FE · 余电 "+charge+" FE";
    }
    @Override void describe(Player p) {
        p.displayClientMessage(Component.literal("§b"+status()+" §f"+energy()),true);
    }

    @Override public int receiveEnergy(int offered,boolean simulate) {
        int accepted=Math.clamp(offered,0,LIMIT-charge);
        if(!simulate && accepted>0 && level!=null && !level.isClientSide) {
            charge+=accepted;
            sync();
        }
        return accepted;
    }
    @Override public int extractEnergy(int amount,boolean simulate) { return 0; }
    @Override public boolean canExtract() { return false; }
    @Override public boolean canReceive() { return true; }
    @Override public int getEnergyStored() { return charge; }
    @Override public int getMaxEnergyStored() { return LIMIT; }
}
