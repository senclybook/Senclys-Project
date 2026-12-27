package plan.sencly;

import static plan.sencly.Words.tr;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** One charging cradle. The shared cargo slot preserves the complete stack, including its battery. */
final class Dock extends Machine implements IEnergyStorage {
    static final int LIMIT=80000, FUEL=4000, RATE=500;
    Dock(BlockPos pos,BlockState state) { super(pos,state); }

    private static int stepRate(FieldKit.Battery item) {
        return Math.max(RATE, item.getMaxEnergyStored() / 24);
    }

    static boolean supports(ItemStack s) {
        return s.getItem() instanceof FieldKit.Extractor || s.getItem() instanceof Jetpack || s.is(WorkshopGear.CHEST.get()) || s.is(WorkshopGear.VECTOR_JETPACK.get()) || s.is(FieldKit.CELL.get());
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
            int stepRate=stepRate(item);
            int received=item.receiveEnergy(Math.min(charge,stepRate),false);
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
    Component status() {
        if(level!=null && level.hasNeighborSignal(worldPosition)) return tr("dock.pause");
        if(!supports(cargo)) return tr("dock.input");
        var item=new FieldKit.Battery(cargo);
        if(item.getEnergyStored()==item.getMaxEnergyStored()) return tr("dock.ready");
        return charge==0?tr("dock.supply"):tr("dock.active",Production.number(stepRate(item)*20/STEP));
    }
    Component energy() {
        if(!supports(cargo)) return tr("dock.buffer",charge,LIMIT);
        var item=new FieldKit.Battery(cargo);
        return tr("dock.charge",item.getEnergyStored(),item.getMaxEnergyStored(),charge);
    }
    @Override void describe(Player p) {
        p.displayClientMessage(status().copy().append(" · ").append(energy()),true);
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
