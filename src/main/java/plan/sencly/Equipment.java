package plan.sencly;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

final class Equipment {
    static final DeferredItem<Item> LATTICE = Sencly.part("crystal_lattice");
    static final DeferredItem<Item> PROBE = Sencly.ITEMS.registerItem("line_probe", p ->
        new Item(p.stacksTo(1)) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
                ItemHints.append(out, "line_probe");
            }
        });
    static final DeferredBlock<Alarm> ALARM = Industry.BLOCKS.register("jam_alarm", Alarm::new);
    static final DeferredItem<BlockItem> ALARM_ITEM = Sencly.ITEMS.registerItem("jam_alarm", p ->
        new BlockItem(ALARM.get(), p) {
            @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
                ItemHints.append(out, "jam_alarm");
            }
        });

    static void register(IEventBus bus) {
        bus.addListener(Equipment::tab);
        NeoForge.EVENT_BUS.addListener(Equipment::inspect);
    }

    private static void tab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().location().toString().equals("minecraft:redstone_blocks")) {
            event.accept(LATTICE.get());
            event.accept(PROBE.get());
            event.accept(ALARM_ITEM.get());
        }
    }

    private static void inspect(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || !event.getItemStack().is(PROBE.get())
                || !event.getLevel().getBlockState(event.getPos()).is(Industry.BELT.get())) return;
        // Consume the click before the normal empty-hand belt collection action.
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        ServerLevel level = player.serverLevel();
        var scan = BeltSurvey.trace(event.getPos(), pos -> {
            if (!level.hasChunkAt(pos)) return null;
            if (level.getBlockEntity(pos) instanceof Machine belt && belt.belt)
                return new BeltSurvey.Segment<>(pos.relative(belt.direction()), belt.blocked);
            return new BeltSurvey.Segment<>(null, false);
        });
        String end = switch (scan.end()) {
            case TERMINAL -> "到达带末";
            case LOOP -> "发现环路";
            case UNLOADED -> "前方未加载";
            case LIMIT -> "达到巡检上限";
        };
        String jam = scan.lastJam() == null ? "已查段无堵料" : "最下游堵点 " + scan.lastJam().toShortString();
        Sencly.tell(player, "巡检 " + scan.count() + " 段 · " + jam + " · " + end);
    }

    static final class Alarm extends Block {
        Alarm() {
            super(BlockBehaviour.Properties.of().strength(1.5F).sound(SoundType.METAL)
                .lightLevel(s -> s.getValue(BlockStateProperties.LIT) ? 12 : 0));
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(BlockStateProperties.LIT);
        }
        @Override protected boolean isSignalSource(BlockState state) { return true; }
        @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction dir) {
            return state.getValue(BlockStateProperties.LIT) ? 15 : 0;
        }
        @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
            if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, Machine.STEP);
        }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            boolean jam = level.getBlockEntity(pos.below()) instanceof Machine m && m.belt && m.blocked;
            if (jam != state.getValue(BlockStateProperties.LIT)
                && level.setBlock(pos, state.setValue(BlockStateProperties.LIT, jam), Block.UPDATE_ALL)
                && jam) {
                FactoryMute.sound(level, pos, FxSounds.JAM.get(), .35f, 1f);
            }
            level.scheduleTick(pos, this, Machine.STEP);
        }
    }
}
