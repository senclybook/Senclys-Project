package plan.sencly;

import java.util.ArrayDeque;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;

/** Visual history only. All adjacent belts sample the same delayed level time.
 * Late packets hold the last endpoint instead of rewinding a half-block. */
final class BeltMotion {
    static final int DELAY=2;
    record Frame(long tick, ItemStack cargo, ItemStack head, Direction entry, boolean blocked, boolean waiting) {
        float entryProgress(double time) {
            return waiting ? 1f : progress(time);
        }
        float progress(double time) {
            return (float)Math.clamp((time-tick)/Machine.STEP,0.0,1.0);
        }
    }
    private final ArrayDeque<Frame> frames=new ArrayDeque<>(4);
    void record(long time,ItemStack cargo,ItemStack head,Direction entry,boolean blocked) {
        long tick=time-Math.floorMod(time,Machine.STEP);
        if(!frames.isEmpty()) {
            long last=frames.getLast().tick();
            if(tick<last) return;
            if(tick==last) frames.removeLast();
        }
        // A jam can leave the rear slot occupied for many steps. A fresh
        // sync must not replay its arrival. A newly filled slot still moves.
        Frame previous=frames.peekLast();
        boolean waiting=blocked && !cargo.isEmpty() && previous!=null && entry==previous.entry()
            && ItemStack.isSameItemSameComponents(previous.cargo(),cargo);
        if(frames.size()==4) frames.removeFirst();
        frames.addLast(new Frame(tick,cargo.copy(),head.copy(),entry,blocked,waiting));
    }
    Frame sample(double time) {
        var it=frames.descendingIterator();
        while(it.hasNext()) {
            Frame frame=it.next();
            if(time>=frame.tick()) return frame;
        }
        return null;
    }
}
