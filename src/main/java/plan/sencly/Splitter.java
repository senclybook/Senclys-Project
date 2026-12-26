package plan.sencly;

import static plan.sencly.Words.tr;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

final class Splitter extends Machine {
    // Clockwise offsets from the painted front. The two cursors are independent.
    private int inputNext,outputNext;

    Splitter(BlockPos pos,BlockState state) { super(pos,state); }

    private Direction port(int index) {
        Direction front=direction();
        return switch(index&3) {
            case 0 -> front;
            case 1 -> front.getClockWise();
            case 2 -> front.getOpposite();
            default -> front.getCounterClockWise();
        };
    }

    boolean receive(Machine source,Direction from,ItemStack item) {
        if(!head.isEmpty() && !cargo.isEmpty()) return false;
        // Adjacent junctions have no belt arrows. Only connect a painted
        // outlet to an unpainted inlet, never two bidirectional ports.
        if((source instanceof Splitter || source instanceof PrioritySplitter) && (from==port(0) || from==port(1))) return false;
        if(!source.belt) return accept(item);
        // Other belts push in fixed tick order. Yield to an earlier ready
        // input, not to an empty belt or a belt in a non-ticking chunk.
        for(int i=0;i<4;i++) {
            int index=(inputNext+i)&3;
            Direction side=port(index);
            if(side==from) {
                inputNext=(index+1)&3;
                return accept(item);
            }
            BlockPos pos=worldPosition.relative(side);
            if(level.hasChunkAt(pos) && ((ServerLevel)level).shouldTickBlocksAt(ChunkPos.asLong(pos))
                && level.getBlockEntity(pos) instanceof Machine m && m.belt
                && m.direction()==side.getOpposite() && TransportClock.due(level.getGameTime(),m.rate) && m.authorized() && !m.head.isEmpty()) return false;
        }
        return false;
    }

    @Override boolean accept(ItemStack stack) {
        if(stack.isEmpty()) return false;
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
        for(int i=0;i<4;i++) {
            int index=(outputNext+i)&3;
            Direction out=port(index);
            // Machine.push rejects any belt pointing back into us. Preserve the
            // old front/right rule for direct inventories and production blocks.
            if(index>=2) {
                BlockPos pos=worldPosition.relative(out);
                if(!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof Machine m && m.belt)) continue;
            }
            if(!push(head,time,out)) continue;
            milestone("diverted");
            outputNext=(index+1)&3;
            head=cargo;
            cargo=ItemStack.EMPTY;
            blocked=false;
            sync();
            return;
        }
        if(!blocked) {
            blocked=true;
            sync();
        }
    }

    Component mode() {
        return tr("splitter.out",side());
    }

    @Override void describe(Player p) {
        p.displayClientMessage(mode(),true);
    }

    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.saveAdditional(tag,lookup);
        tag.putInt("inputNext",inputNext);
        tag.putInt("outputNext",outputNext);
    }

    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider lookup) {
        super.loadAdditional(tag,lookup);
        inputNext=tag.getInt("inputNext")&3;
        // Legacy samples never represented inventory. Ignore them, keeping both FIFO slots.
        outputNext=tag.contains("outputNext") ? tag.getInt("outputNext")&3 : (tag.getBoolean("rightNext")?1:0);
    }
}
