/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.HolderLookup$Provider
 *  net.minecraft.core.particles.ParticleOptions
 *  net.minecraft.core.particles.ParticleTypes
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.Items
 *  net.minecraft.world.level.ChunkPos
 *  net.minecraft.world.level.ItemLike
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.neoforged.neoforge.capabilities.Capabilities$ItemHandler
 *  net.neoforged.neoforge.items.IItemHandler
 *  net.neoforged.neoforge.items.ItemHandlerHelper
 */
package plan.sencly;

import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import plan.sencly.Industry;
import plan.sencly.MachineBlock;
import plan.sencly.OreCell;
import plan.sencly.Production;

final class Machine
extends BlockEntity {
    static final int PER_COAL = 8;
    static final int STEP = 5;
    static final int CAPACITY = 64;
    final boolean belt;
    int charge;
    int progress;
    long lastStep = Long.MIN_VALUE;
    Direction entry = Direction.NORTH;
    ItemStack cargo = ItemStack.EMPTY;
    ItemStack head = ItemStack.EMPTY;
    boolean blocked;

    Machine(BlockPos blockPos, BlockState blockState) {
        super(Industry.MACHINE.get(), blockPos, blockState);
        this.belt = blockState.is((Block)Industry.BELT.get());
    }

    Direction direction() {
        return (Direction)this.getBlockState().getValue((Property)MachineBlock.FACING);
    }

    String side() {
        return switch (this.direction()) {
            case Direction.EAST -> "\u4e1c";
            case Direction.WEST -> "\u897f";
            case Direction.NORTH -> "\u5317";
            default -> "\u5357";
        };
    }

    OreCell ore() {
        OreCell oreCell;
        BlockEntity blockEntity = this.level.getBlockEntity(this.worldPosition.below());
        return blockEntity instanceof OreCell ? (oreCell = (OreCell)blockEntity) : null;
    }

    void tick() {
        boolean bl;
        long l = this.level.getGameTime();
        if (l % 5L != 0L || this.lastStep == l) {
            return;
        }
        if (this.belt) {
            this.advance(l);
            return;
        }
        this.lastStep = l;
        Production production = Production.get(this.level);
        this.progress += 5;
        boolean bl2 = false;
        boolean bl3 = bl = !this.cargo.isEmpty();
        if (bl && this.push(this.cargo, l)) {
            this.cargo.shrink(1);
            bl2 = true;
        }
        if (this.progress >= production.period()) {
            this.progress = 0;
            if (this.mine(production, l)) {
                bl2 = true;
            }
        }
        if (!bl && !this.cargo.isEmpty() && this.push(this.cargo, l)) {
            this.cargo.shrink(1);
            bl2 = true;
        }
        if (bl2) {
            this.sync();
        }
    }

    static boolean isFuel(ItemStack itemStack) {
        return itemStack.is(Items.COAL) || itemStack.is(Items.CHARCOAL);
    }

    private void refuel() {
        IItemHandler iItemHandler = (IItemHandler)this.level.getCapability(Capabilities.ItemHandler.BLOCK, this.worldPosition.above(), (Object)Direction.DOWN);
        if (iItemHandler == null) {
            return;
        }
        for (int i = 0; i < iItemHandler.getSlots(); ++i) {
            if (!Machine.isFuel(iItemHandler.getStackInSlot(i)) || !Machine.isFuel(iItemHandler.extractItem(i, 1, false))) continue;
            this.charge = 8;
            return;
        }
    }

    boolean mine(Production production, long l) {
        if (this.cargo.getCount() >= 64) {
            return false;
        }
        OreCell oreCell = this.ore();
        if (oreCell == null || oreCell.left(production, l) == 0) {
            return false;
        }
        Item item = ((Industry.Deposit)oreCell.getBlockState().getBlock()).material;
        if (!this.cargo.isEmpty() && !this.cargo.is(item)) {
            return false;
        }
        if (production.fuel()) {
            if (this.charge == 0) {
                this.refuel();
            }
            if (this.charge == 0) {
                return false;
            }
        }
        if (!oreCell.take(production, l)) {
            return false;
        }
        if (production.fuel()) {
            --this.charge;
        }
        if (this.cargo.isEmpty()) {
            this.cargo = new ItemStack((ItemLike)item);
        } else {
            this.cargo.grow(1);
        }
        if ((l & 1L) == 0L) {
            ((ServerLevel)this.level).sendParticles((ParticleOptions)ParticleTypes.SMOKE, (double)this.worldPosition.getX() + 0.5, (double)this.worldPosition.getY() + 1.05, (double)this.worldPosition.getZ() + 0.5, 1, 0.1, 0.02, 0.1, 0.015);
        }
        return true;
    }

    /*
     * Enabled force condition propagation
     * Lifted jumps to return sites
     */
    private Machine downstream() {
        BlockPos blockPos = this.worldPosition.relative(this.direction());
        if (!this.level.hasChunkAt(blockPos)) return null;
        if (!((ServerLevel)this.level).shouldTickBlocksAt(ChunkPos.asLong((BlockPos)blockPos))) {
            return null;
        }
        BlockEntity blockEntity = this.level.getBlockEntity(blockPos);
        if (!(blockEntity instanceof Machine)) return null;
        Machine machine = (Machine)blockEntity;
        if (!machine.belt) return null;
        Machine machine2 = machine;
        return machine2;
    }

    private void advance(long l) {
        if (this.lastStep == l) {
            return;
        }
        if (this.cargo.isEmpty() && this.head.isEmpty()) {
            this.lastStep = l;
            return;
        }
        ArrayDeque<Machine> arrayDeque = new ArrayDeque<Machine>();
        Machine machine = this;
        while (machine != null && machine.lastStep != l) {
            machine.lastStep = l;
            arrayDeque.push(machine);
            machine = machine.head.isEmpty() ? null : machine.downstream();
        }
        while (!arrayDeque.isEmpty()) {
            Machine machine2 = (Machine)((Object)arrayDeque.pop());
            boolean bl = machine2.blocked;
            boolean bl2 = machine2.blocked = !machine2.head.isEmpty() && !machine2.push(machine2.head, l);
            if (!machine2.blocked) {
                if (machine2.head.isEmpty() && machine2.cargo.isEmpty() && !bl) continue;
                machine2.head = machine2.cargo;
                machine2.cargo = ItemStack.EMPTY;
                machine2.sync();
                continue;
            }
            if (bl) continue;
            machine2.sync();
        }
    }

    boolean push(ItemStack itemStack, long l) {
        Direction direction = this.direction();
        BlockPos blockPos = this.worldPosition.relative(direction);
        if (!this.level.hasChunkAt(blockPos)) {
            return false;
        }
        BlockEntity blockEntity = this.level.getBlockEntity(blockPos);
        if (blockEntity instanceof Machine) {
            Machine machine = (Machine)blockEntity;
            if (!machine.belt || machine.direction() == direction.getOpposite() || !((ServerLevel)this.level).shouldTickBlocksAt(ChunkPos.asLong((BlockPos)blockPos))) {
                return false;
            }
            machine.advance(l);
            if (!machine.cargo.isEmpty()) {
                return false;
            }
            machine.cargo = itemStack.copyWithCount(1);
            machine.entry = direction;
            machine.sync();
            return true;
        }
        Direction direction2 = blockEntity instanceof AbstractFurnaceBlockEntity ? Direction.UP : direction.getOpposite();
        IItemHandler iItemHandler = (IItemHandler)this.level.getCapability(Capabilities.ItemHandler.BLOCK, blockPos, (Object)direction2);
        return iItemHandler != null && ItemHandlerHelper.insertItemStacked((IItemHandler)iItemHandler, (ItemStack)itemStack.copyWithCount(1), (boolean)false).isEmpty();
    }

    void collect(Player player) {
        if (!this.head.isEmpty()) {
            player.getInventory().placeItemBackInInventory(this.head);
            this.head = ItemStack.EMPTY;
            this.blocked = false;
        } else if (!this.cargo.isEmpty()) {
            player.getInventory().placeItemBackInInventory(this.cargo);
            this.cargo = ItemStack.EMPTY;
        } else {
            this.describe(player);
            return;
        }
        this.sync();
    }

    void describe(Player player) {
        String string = "\u51fa\u53e3\u671d" + this.side() + " \u00b7 \u8c03\u5ea6\u5668\u53f3\u952e\u8f6c\u5411";
        if (!this.belt) {
            Production production = Production.get(this.level);
            OreCell oreCell = this.ore();
            string = (oreCell == null ? "\u8bf7\u5728\u77ff\u5757\u6b63\u4e0a\u65b9\u653e\u7f6e" : oreCell.display(production, this.level.getGameTime())) + " \u00b7 \u6682\u5b58 " + this.cargo.getCount() + "/64 \u00b7 " + (String)(production.fuel() ? "\u71c3\u6599 " + this.charge + " \u6b21" : "\u514d\u71c3\u6599") + " \u00b7 \u51fa\u53e3\u671d" + this.side();
        }
        player.displayClientMessage((Component)Component.literal((String)string), true);
    }

    void sync() {
        this.setChanged();
        this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), 2);
    }

    protected void saveAdditional(CompoundTag compoundTag, HolderLookup.Provider provider) {
        super.saveAdditional(compoundTag, provider);
        compoundTag.putInt("charge", this.charge);
        compoundTag.putInt("progress", this.progress);
        compoundTag.putBoolean("blocked", this.blocked);
        if (!this.head.isEmpty()) {
            compoundTag.put("head", this.head.save(provider));
        }
        if (!this.cargo.isEmpty()) {
            compoundTag.put("cargo", this.cargo.save(provider));
            compoundTag.putInt("entry", this.entry.get3DDataValue());
        }
    }

    protected void loadAdditional(CompoundTag compoundTag, HolderLookup.Provider provider) {
        super.loadAdditional(compoundTag, provider);
        this.charge = compoundTag.getInt("charge");
        this.progress = compoundTag.getInt("progress");
        this.blocked = compoundTag.getBoolean("blocked");
        this.cargo = ItemStack.parseOptional((HolderLookup.Provider)provider, (CompoundTag)compoundTag.getCompound("cargo"));
        this.head = ItemStack.parseOptional((HolderLookup.Provider)provider, (CompoundTag)compoundTag.getCompound("head"));
        this.entry = Direction.from3DDataValue((int)compoundTag.getInt("entry"));
    }

    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        return this.saveWithoutMetadata(provider);
    }

    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create((BlockEntity)this);
    }
}

