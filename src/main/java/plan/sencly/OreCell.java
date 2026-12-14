/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.HolderLookup$Provider
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 */
package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import plan.sencly.Industry;
import plan.sencly.Production;

final class OreCell
extends BlockEntity {
    static final long RECOVERY = 12000L;
    int mined;
    long lastUse;

    OreCell(BlockPos blockPos, BlockState blockState) {
        super(Industry.CELL.get(), blockPos, blockState);
        this.mined = 32 - (Integer)blockState.getValue((Property)Industry.LEGACY_RESERVE);
    }

    int left(Production production, long l) {
        if (production.infinite()) {
            return Integer.MAX_VALUE;
        }
        if (production.renew() && this.mined >= production.capacity() && l - this.lastUse >= 12000L) {
            return production.capacity();
        }
        return Math.max(0, production.capacity() - this.mined);
    }

    String display(Production production, long l) {
        if (production.infinite()) {
            return "\u65e0\u9650";
        }
        int n = this.left(production, l);
        if (n == 0 && production.renew()) {
            return "\u6062\u590d\u4e2d " + Math.max(0L, (12000L - (l - this.lastUse) + 19L) / 20L) + " \u79d2";
        }
        return n == 0 ? "\u5df2\u67af\u7aed" : Production.number(n) + " / " + production.amount();
    }

    boolean take(Production production, long l) {
        if (production.infinite()) {
            return true;
        }
        int n = this.left(production, l);
        if (n == 0) {
            return false;
        }
        this.mined = production.capacity() - n + 1;
        this.lastUse = l;
        this.setChanged();
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 2);
        }
        return true;
    }

    protected void saveAdditional(CompoundTag compoundTag, HolderLookup.Provider provider) {
        super.saveAdditional(compoundTag, provider);
        compoundTag.putInt("mined", this.mined);
        compoundTag.putLong("last", this.lastUse);
    }

    protected void loadAdditional(CompoundTag compoundTag, HolderLookup.Provider provider) {
        super.loadAdditional(compoundTag, provider);
        if (compoundTag.contains("mined")) {
            this.mined = Math.clamp((long)compoundTag.getInt("mined"), (int)0, (int)999999999);
        }
        this.lastUse = compoundTag.getLong("last");
    }

    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        return this.saveWithoutMetadata(provider);
    }

    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create((BlockEntity)this);
    }
}

