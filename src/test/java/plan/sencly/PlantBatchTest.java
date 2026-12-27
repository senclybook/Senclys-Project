package plan.sencly;

import net.minecraft.nbt.CompoundTag;

/** Check real batch state and save compatibility without a running server. */
public final class PlantBatchTest {
    private static final String ID="sencly:process/warper";

    private static CompoundTag batch(String order,int progress,long carry){
        var tag=new CompoundTag();
        tag.putString("Order",order);
        tag.putString("Running",ID);
        tag.putInt("Batch",4);
        tag.putInt("Work",progress);
        tag.putInt("Unit",15200);
        tag.putLong("Carry",carry);
        tag.putInt("Temp",600);
        tag.putInt("Bar",30);
        return tag;
    }

    private static void check(boolean ok){
        if(!ok)throw new AssertionError();
    }

    public static void main(String[] args){
        for(String order:new String[]{"",ID}){
            var work=new PlantWork(null);
            var warmup=batch(order,0,0);
            work.loadBatch(warmup);
            check(!work.held&&!work.paid()&&work.discardUnpaidBatch());
            check(work.batch==1&&work.running.isEmpty()&&work.selected.equals(order));
            check(work.kelvin==600&&work.bar==30);
            warmup.putBoolean("Serial",true);
            work.loadBatch(warmup);
            check(!work.parallel&&work.batch==1&&work.running.isEmpty());

            // One FE can be smaller than one thousandth of a work tick.
            for(int progress:new int[]{0,1,190000}){
                long carry=progress==0?1000:0;
                var paid=batch(order,progress,carry);
                paid.putBoolean("Serial",true);
                work.loadBatch(paid);
                check(work.paid()&&!work.discardUnpaidBatch()&&!work.cancelHeldBatch());
                work.held=true;
                var saved=new CompoundTag();
                work.save(saved);
                check(saved.getLong("Carry")==carry&&saved.getInt("Unit")==15200);
                var restored=new PlantWork(null);
                restored.loadBatch(saved);
                check(restored.held&&restored.paid()&&restored.progress==progress);
                check(!restored.parallel&&restored.batch==4&&restored.running.equals(ID));
                restored.burn=1;
                check(!restored.cancelHeldBatch());
                restored.burn=0;
                check(restored.cancelHeldBatch()&&!restored.cancelHeldBatch());
                check(restored.held&&!restored.paid()&&restored.batch==1&&restored.running.isEmpty());
                check(restored.selected.equals(order)&&restored.kelvin==600&&restored.bar==30);
            }
        }
    }
}
