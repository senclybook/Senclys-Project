package plan.sencly;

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
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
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
            operator.sendSystemMessage(Component.literal("请在 5 格内瞄准要重新绑定的矩阵研究站主控。"));
            return 0;
        }
        var key = Research.teamId(representative);
        if (key == null) {
            operator.sendSystemMessage(Component.literal("目标玩家的队伍尚未同步，未修改研究站。"));
            return 0;
        }
        if (!lab.rebindResearchTeam(key)) {
            operator.sendSystemMessage(Component.literal("该研究站已绑定目标队伍，未做变更。"));
            return 0;
        }
        operator.sendSystemMessage(Component.literal("矩阵研究站已绑定至 " + Research.teamName(representative)
            + "。保留库存、电量和制造进度，后续按新队伍科技判断。"));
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
        var parts = List.of("matrix_blue", "matrix_red", "matrix_yellow", "matrix_purple", "matrix_green",
                "energy_substrate", "structure_substrate")
            .stream().map(id -> Sencly.ITEMS.registerItem(id, props -> new Item(props) {
                @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
                    ItemHints.append(lines, id);
                }
            })).toList();
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey().location().toString().equals("minecraft:redstone_blocks")) {
                e.accept(LAB.get());
                parts.forEach(item -> e.accept(item.get()));
            }
        });
    }

    static final class Lab extends Block implements EntityBlock {
        Lab(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(WorkshopVisual.WORKING,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            b.add(WorkshopVisual.WORKING);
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
            if (lab.manufacturing || (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()))
                lab.bindResearchTeam(server);
            if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) {
                lab.toggle();
                server.displayClientMessage(Component.translatable("message.sencly.matrix_lab."
                    + (lab.manufacturing ? "manufacture" : "research")), true);
            } else if (lab.manufacturing) {
                var res = lab.checkAndUpdate((ServerLevel) level);
                if (!res.formed()) {
                    MultiblockBlocks.ProjectorItem.inspect((ServerLevel) level, server, pos, lab);
                } else {
                    server.openMenu(lab);
                }
            } else {
                if (level instanceof ServerLevel sl) {
                    var res = lab.checkAndUpdate(sl);
                    if (!res.formed()) MultiblockBlocks.ProjectorItem.inspect(sl, server, pos, lab);
                }
                Research.interact(server, server.getMainHandItem());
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
