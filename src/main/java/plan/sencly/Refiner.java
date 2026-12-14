package plan.sencly;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class Refiner extends BlockEntity {
    public static final int PROCESS_TICKS = 100;
    public static final int FUEL_PER_ITEM = 8;
    public static final int MAX_STACK = 64;

    private static final String TAG_INPUT = "Input";
    private static final String TAG_OUTPUT = "Output";
    private static final String TAG_FUEL_CHARGES = "FuelCharges";
    private static final String TAG_PROGRESS = "Progress";

    private ItemStack input = ItemStack.EMPTY;
    private ItemStack output = ItemStack.EMPTY;
    private int fuelCharges = 0;
    private int progress = 0;

    public Refiner(BlockPos pos, BlockState state) {
        super(Industry.REFINER_TYPE.get(), pos, state);
    }

    public static boolean isFuel(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(Items.COAL) || stack.is(Items.CHARCOAL));
    }

    public static ItemStack getResult(ItemStack input) {
        if (input.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (input.is(Items.RAW_COPPER)) {
            return new ItemStack(Items.COPPER_INGOT);
        }
        if (input.is(Items.RAW_IRON)) {
            return new ItemStack(Items.IRON_INGOT);
        }
        return ItemStack.EMPTY;
    }

    public static boolean isInput(ItemStack stack) {
        return !getResult(stack).isEmpty();
    }

    public ItemStack getInput() {
        return this.input;
    }

    public ItemStack getOutput() {
        return this.output;
    }

    public int getFuelCharges() {
        return this.fuelCharges;
    }

    public int getProgress() {
        return this.progress;
    }

    public boolean addFuel() {
        if (this.fuelCharges > Integer.MAX_VALUE - FUEL_PER_ITEM) {
            return false;
        }
        this.fuelCharges += FUEL_PER_ITEM;
        sync();
        return true;
    }

    public int insertInput(ItemStack stack) {
        if (!isInput(stack)) {
            return 0;
        }
        int limit = Math.min(MAX_STACK, stack.getMaxStackSize());
        if (this.input.isEmpty()) {
            int toInsert = Math.min(stack.getCount(), limit);
            this.input = stack.copyWithCount(toInsert);
            sync();
            return toInsert;
        }
        if (!ItemStack.isSameItemSameComponents(this.input, stack)) {
            return 0;
        }
        int space = limit - this.input.getCount();
        if (space <= 0) {
            return 0;
        }
        int toInsert = Math.min(stack.getCount(), space);
        this.input.grow(toInsert);
        sync();
        return toInsert;
    }

    public ItemStack extractOutput() {
        if (this.output.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack extracted = this.output.copy();
        this.output = ItemStack.EMPTY;
        sync();
        return extracted;
    }

    private boolean canProcess() {
        if (this.input.isEmpty()) {
            return false;
        }
        ItemStack result = getResult(this.input);
        if (result.isEmpty()) {
            return false;
        }
        if (this.output.isEmpty()) {
            return true;
        }
        if (!ItemStack.isSameItemSameComponents(this.output, result)) {
            return false;
        }
        int limit = Math.min(MAX_STACK, this.output.getMaxStackSize());
        return this.output.getCount() + result.getCount() <= limit;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, Refiner refiner) {
        if (level.isClientSide) {
            return;
        }
        if (refiner.fuelCharges <= 0 || !refiner.canProcess()) {
            if (refiner.progress != 0) {
                refiner.progress = 0;
                refiner.sync();
            }
            return;
        }
        refiner.progress++;
        if (refiner.progress >= PROCESS_TICKS) {
            ItemStack result = getResult(refiner.input);
            refiner.input.shrink(1);
            if (refiner.input.isEmpty()) {
                refiner.input = ItemStack.EMPTY;
            }
            if (refiner.output.isEmpty()) {
                refiner.output = result;
            } else {
                refiner.output.grow(result.getCount());
            }
            refiner.fuelCharges--;
            refiner.progress = 0;
            refiner.sync();
        } else {
            refiner.setChanged();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!this.input.isEmpty()) {
            tag.put(TAG_INPUT, this.input.save(registries));
        }
        if (!this.output.isEmpty()) {
            tag.put(TAG_OUTPUT, this.output.save(registries));
        }
        tag.putInt(TAG_FUEL_CHARGES, this.fuelCharges);
        tag.putInt(TAG_PROGRESS, this.progress);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.input = tag.contains(TAG_INPUT, Tag.TAG_COMPOUND)
                ? ItemStack.parseOptional(registries, tag.getCompound(TAG_INPUT))
                : ItemStack.EMPTY;
        this.output = tag.contains(TAG_OUTPUT, Tag.TAG_COMPOUND)
                ? ItemStack.parseOptional(registries, tag.getCompound(TAG_OUTPUT))
                : ItemStack.EMPTY;
        this.fuelCharges = Math.max(0, tag.getInt(TAG_FUEL_CHARGES));
        this.progress = Math.max(0, tag.getInt(TAG_PROGRESS));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    public void sync() {
        setChanged();
        if (this.level != null && !this.level.isClientSide) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }
}