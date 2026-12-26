package plan.sencly;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

/** A single sealed reservoir. All faces and hand transfers share the same fluid stack. */
final class LiquidTank {
    private static final String ID = "fluid_tank";
    private static final String MSG = "message.sencly.fluid_tank.";
    static final int CAPACITY = 16_000;
    static final DeferredBlock<TankBlock> TANK = Industry.BLOCKS.registerBlock(ID,
        TankBlock::new, Properties.of().strength(2.5F, 6).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    static final DeferredItem<BlockItem> ITEM = Sencly.ITEMS.registerItem(ID, p -> ItemHints.block(TANK.get(), p, ID));
    static final DeferredBlock<TankBlock> GAS=Industry.BLOCKS.registerBlock("gas_holder",TankBlock::new,
        Properties.of().strength(3,9).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK));
    static final DeferredItem<BlockItem> GAS_ITEM=Sencly.ITEMS.registerItem("gas_holder",p->ItemHints.block(GAS.get(),p,"gas_holder"));
    static final Supplier<BlockEntityType<Reservoir>> TYPE = Industry.TYPES.register(ID,
        () -> BlockEntityType.Builder.of(Reservoir::new, TANK.get(),GAS.get()).build(null));

    static void register(IEventBus bus) {
        bus.addListener(LiquidTank::capabilities);
        NeoForge.EVENT_BUS.addListener(LiquidTank::beforeBreak);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, TYPE.get(), (tank, side) -> tank.handler);
    }

    // A normal loot drop is an empty shell. Stop the break before drops and tool damage.
    private static void beforeBreak(BlockEvent.BreakEvent event) {
        if (event.getState().getBlock() instanceof TankBlock
                && event.getLevel().getBlockEntity(event.getPos()) instanceof Reservoir tank
                && !tank.handler.isEmpty()) {
            event.setCanceled(true);
            event.getPlayer().displayClientMessage(Component.translatable(MSG + "drain_first"), true);
        }
    }

    static final class TankBlock extends Block implements EntityBlock {
        TankBlock(Properties properties) { super(properties); }

        @Override public Reservoir newBlockEntity(BlockPos pos, BlockState state) {
            return new Reservoir(pos, state);
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (stack.isEmpty() || FluidUtil.getFluidHandler(stack.copyWithCount(1)).isEmpty())
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof Reservoir tank) {
                if (FluidUtil.interactWithFluidHandler(player, hand, tank.handler)) tank.report(player);
                else player.displayClientMessage(Component.translatable(MSG + "rejected"), true);
            }
            // Even refusals consume the click: a rejected bucket must not spill beside the tank.
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                Player player, BlockHitResult hit) {
            if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof Reservoir tank) tank.report(player);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

        @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
            if (!(level.getBlockEntity(pos) instanceof Reservoir tank)) return 0;
            int amount = tank.handler.getFluidAmount();
            return amount == 0 ? 0 : 1 + 14 * amount / CAPACITY;
        }
    }

    static final class Reservoir extends BlockEntity {
        private final FluidTank handler = new FluidTank(CAPACITY,stack->
                ProcessFluids.gas(stack)==Reservoir.this.getBlockState().is(GAS.get())) {
            @Override protected void onContentsChanged() {
                // BlockEntity.setChanged also updates nearby comparators.
                Reservoir.this.setChanged();
            }
        };

        Reservoir(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }

        private void report(Player player) {
            FluidStack fluid = handler.getFluid();
            player.displayClientMessage(fluid.isEmpty()
                ? Component.translatable(MSG + "empty", CAPACITY)
                : Component.translatable(MSG + "status", fluid.getHoverName(), fluid.getAmount(), CAPACITY), true);
        }

        void writeJade(CompoundTag out) {
            FluidStack fluid = handler.getFluid();
            out.putInt("Cap", CAPACITY);
            out.putInt("Amount", fluid.getAmount());
            if (!fluid.isEmpty()) out.putString("Fluid", fluid.getFluid().getFluidType().getDescriptionId(fluid));
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            FluidStack fluid = FluidStack.parseOptional(registries, tag.getCompound("Contents"));
            if (fluid.getAmount() > CAPACITY) fluid.setAmount(CAPACITY);
            handler.setFluid(fluid);
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.put("Contents", handler.getFluid().saveOptional(registries));
        }
    }
}
