package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.List;
import net.minecraft.world.Containers;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import plan.sencly.multiblock.MultiblockBlocks;
import plan.sencly.research.Research;

public final class MatrixContent {
    public static boolean isResearchMode(Level level, BlockPos pos) {
        return level.getBlockState(pos).is(LAB.get())
            && (!(level.getBlockEntity(pos) instanceof MatrixManufacturer lab) || !lab.manufacturing);
    }

    static final DeferredBlock<Lab> LAB = Industry.BLOCKS.register("matrix_lab",
        () -> new Lab(BlockBehaviour.Properties.of().strength(2.5F, 6F).sound(SoundType.METAL)
            .requiresCorrectToolForDrops().lightLevel(state -> 7)));

    /** Operator-only recovery for a lab left behind by a dissolved or migrated team. */
    public static int rebindTargetLab(ServerPlayer operator, ServerPlayer representative) {
        if (!operator.hasPermissions(2)) return 0;
        var target = operator.pick(5.0, 0.0f, false);
        if (!(target instanceof BlockHitResult hit) || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
                || !(operator.serverLevel().getBlockEntity(hit.getBlockPos()) instanceof MatrixManufacturer lab)) {
            operator.sendSystemMessage(tr("bind.lab"));
            return 0;
        }
        var key = Research.teamId(representative);
        if (key == null) {
            operator.sendSystemMessage(tr("bind.wait"));
            return 0;
        }
        if (!lab.rebindResearchTeam(key)) {
            operator.sendSystemMessage(tr("bind.same"));
            return 0;
        }
        operator.sendSystemMessage(tr("bind.change",Research.teamName(representative)));
        return 1;
    }

    static void register(IEventBus bus) {
        MatrixManufacturer.register(bus);
        Sencly.ITEMS.registerItem("matrix_lab", props -> new BlockItem(LAB.get(), props) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
                super.appendHoverText(stack, ctx, lines, flag);
                ItemHints.append(lines, "matrix_lab");
            }
        });
        List.of("power_data", "material_data", "fabrication_data", "routing_data", "orbital_data", "deep_space_data",
                "energy_substrate", "structure_substrate")
            .forEach(id -> Sencly.ITEMS.registerItem(id, props -> new Item(props) {
                @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
                    ItemHints.append(lines, id);
                }
            }));
    }

    static final class Lab extends Block implements EntityBlock {
        private static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING=
            net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING,ctx.getHorizontalDirection().getOpposite());
        }
        Lab(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(WorkshopVisual.WORKING,false).setValue(WorkshopVisual.FORMED,false).setValue(FACING,net.minecraft.core.Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            b.add(WorkshopVisual.WORKING);
            b.add(WorkshopVisual.FORMED,FACING);
        }

        @Override public MatrixManufacturer newBlockEntity(BlockPos pos, BlockState state) {
            return new MatrixManufacturer(pos, state);
        }

        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                BlockEntityType<T> type) {
            if (level.isClientSide || type != MatrixManufacturer.TYPE.get()) return null;
            return (world, pos, block, entity) -> ((MatrixManufacturer) entity).tick();
        }

        @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            if (!level.isClientSide) Containers.dropContentsOnDestroy(state, next, level, pos);
            super.onRemove(state, level, pos, next, moving);
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state,
                net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            if (placer instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof MatrixManufacturer lab)
                lab.bindResearchTeam(p);
        }

        private void open(Player player, Level level, BlockPos pos) {
            if (!(player instanceof ServerPlayer server) || server.isSpectator()) return;
            // Pre-upgrade labs had no block entity. Never replace an existing inventory.
            if (level.getBlockEntity(pos) == null) level.setBlockEntity(newBlockEntity(pos, level.getBlockState(pos)));
            if (!(level.getBlockEntity(pos) instanceof MatrixManufacturer lab)) return;
            if(!plan.sencly.multiblock.MultiblockHost.editAllowed(server,pos))return;
            lab.bindResearchTeam(server);
            if(lab.factoryTeam()==null||!lab.factoryTeam().equals(Research.teamId(server))){
                server.displayClientMessage(Component.translatable("lab.sencly.team"),true);
                return;
            }
            if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) {
                lab.toggle();
                server.displayClientMessage(Component.translatable("message.sencly.matrix_lab."
                    + (lab.manufacturing ? "manufacture" : "research")), true);
            } else if (lab.manufacturing) {
                lab.checkAndUpdate(server.serverLevel());
                server.openMenu(lab);
            } else {
                ItemStack held = server.getMainHandItem();
                if (!player.isShiftKeyDown() && Research.matrixIndex(held.getItem()) >= 0) {
                    Component itemName = held.getHoverName().copy();
                    int loaded = lab.insertMatrixHand(held);
                    if (loaded > 0) {
                        server.getInventory().setChanged();
                        server.containerMenu.broadcastChanges();
                        if (!FactoryMute.muted(server.serverLevel(), pos))
                            server.playNotifySound(net.minecraft.sounds.SoundEvents.ITEM_FRAME_ADD_ITEM,
                            net.minecraft.sounds.SoundSource.BLOCKS, 0.7f, 1.25f);
                        server.displayClientMessage(Component.translatable("message.sencly.matrix_lab.loaded",
                            itemName, loaded), true);
                    } else {
                        server.displayClientMessage(Component.translatable("message.sencly.matrix_lab.full"), true);
                    }
                    return;
                }
                Research.interact(server, held);
            }
        }

        @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || stack.isEmpty())
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            open(player, level, pos);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                Player player, BlockHitResult hit) {
            open(player, level, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
