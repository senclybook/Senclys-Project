package plan.sencly;

import static plan.sencly.Words.tr;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** No ticker. Extraction belongs to the deposit, so changing the machine cannot refill it. */
final class OreCell extends BlockEntity {
    static final long RECOVERY=12000L;
    int mined;
    long lastUse;
    OreCell(BlockPos pos, BlockState state) {
        super(Industry.CELL.get(),pos,state);
        mined=32-state.getValue(Industry.LEGACY_RESERVE);
    }
    int left(Production p,long now) {
        if(p.infinite()) return Integer.MAX_VALUE;
        if(p.renew() && mined>=p.capacity() && now-lastUse>=RECOVERY) return p.capacity();
        return Math.max(0,p.capacity()-mined);
    }
    net.minecraft.network.chat.Component display(Production p,long now) {
        if(p.infinite()) return tr("ore.unlimited");
        int units=left(p,now);
        if(units==0 && p.renew()) return tr("ore.cooldown",Math.max(0,(RECOVERY-(now-lastUse)+19)/20));
        return units==0?tr("ore.empty"):tr("ore.left",Production.number(units),p.amount());
    }
    boolean take(Production p,long now){return take(p,now,1);}
    boolean take(Production p,long now,int amount) {
        if(amount<1)return false;
        if(p.infinite()) return true;
        int before=left(p,now);
        if(before<amount) return false;
        mined=p.capacity()-before+amount;
        lastUse=now;
        setChanged();
        if(level!=null) level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        return true;
    }
    @Override protected void saveAdditional(CompoundTag n,HolderLookup.Provider lookup) {
        super.saveAdditional(n,lookup);
        n.putInt("mined",mined); n.putLong("last",lastUse);
    }
    @Override protected void loadAdditional(CompoundTag n,HolderLookup.Provider lookup) {
        super.loadAdditional(n,lookup);
        if(n.contains("mined")) mined=Math.clamp(n.getInt("mined"),0,Production.MAX_ORE);
        lastUse=n.getLong("last");
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {return saveWithoutMetadata(lookup);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
}
