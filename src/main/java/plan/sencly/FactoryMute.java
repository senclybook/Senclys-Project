package plan.sencly;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.*;

/** One removable, non-redstone acoustic switch per machine. */
public final class FactoryMute extends SavedData {
    private static final String ID = "mute_button";
    private static final DirectionProperty FACE = BlockStateProperties.FACING;
    private static final BooleanProperty MUTED = BooleanProperty.create("muted");
    static final DeferredBlock<Panel> BUTTON = Industry.BLOCKS.registerBlock(ID, Panel::new,
        BlockBehaviour.Properties.of().noCollission().noOcclusion().strength(.3f)
            .sound(SoundType.METAL).pushReaction(PushReaction.DESTROY));
    static final DeferredItem<BlockItem> ITEM = Sencly.ITEMS.registerItem(ID, p -> ItemHints.block(BUTTON.get(), p, ID));

    public static void register(IEventBus bus) {
        bus.addListener(FactoryMute::creative);
    }
    private static void creative(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey().location().toString().equals("minecraft:redstone_blocks")) e.accept(ITEM.get());
    }

    private static boolean supported(BlockState s) {
        return (s.getBlock() instanceof MachineBlock m && !m.belt) || s.is(Equipment.ALARM.get())
            || s.is(Warehouse.BLOCK.get()) || s.is(LiquidTank.TANK.get()) || s.is(LiquidPipes.PUMP.get())
            || s.is(CoalGenerator.BLOCK.get()) || s.is(PowerGrid.ACCUMULATOR.get()) || s.is(MatrixContent.LAB.get())
            || s.is(ChemicalTower.REACTOR.get()) || s.is(TieredPower.THERMAL_BLOCK.get()) || s.is(DysonSwarm.RAIL_EJECTOR.get());
    }

    private record Mount(String machine, Direction face) {}
    private final Map<BlockPos, Mount> silent = new HashMap<>();
    private static final Factory<FactoryMute> FACTORY = new Factory<>(FactoryMute::new, FactoryMute::load);
    private static FactoryMute data(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(FACTORY, "sencly_machine_mutes");
    }
    private static String id(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); }
    private static FactoryMute load(CompoundTag n, HolderLookup.Provider registry) {
        FactoryMute result = new FactoryMute();
        for (Tag t : n.getList("Panels", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag)t;
            Direction d = Direction.byName(row.getString("Face"));
            if (d != null) result.silent.put(BlockPos.of(row.getLong("Pos")), new Mount(row.getString("Machine"), d));
        }
        return result;
    }
    @Override public CompoundTag save(CompoundTag n, HolderLookup.Provider registry) {
        ListTag rows = new ListTag();
        silent.forEach((pos, mount) -> {
            CompoundTag row = new CompoundTag();
            row.putLong("Pos", pos.asLong());
            row.putString("Face", mount.face.getName());
            row.putString("Machine", mount.machine);
            rows.add(row);
        });
        n.put("Panels", rows);
        return n;
    }
    private void clear(BlockPos pos, Direction face) {
        Mount mount = silent.get(pos);
        if (mount != null && mount.face == face) { silent.remove(pos); setDirty(); }
    }
    public static boolean muted(Level level, BlockPos machine) {
        if (!(level instanceof ServerLevel l)) return false;
        FactoryMute state = data(l);
        Mount mount = state.silent.get(machine);
        if (mount == null || !l.hasChunkAt(machine)) return false;
        BlockPos panel = machine.relative(mount.face);
        if (mount.machine.equals(id(l.getBlockState(machine)))) {
            if (!l.hasChunkAt(panel)) return true;
            BlockState s = l.getBlockState(panel);
            if (s.is(BUTTON.get()) && s.getValue(FACE) == mount.face && s.getValue(MUTED)) return true;
        }
        state.clear(machine, mount.face);
        return false;
    }
    public static void sound(ServerLevel level, BlockPos machine, SoundEvent sound, float volume, float pitch) {
        if (!muted(level, machine)) level.playSound(null, machine, sound, SoundSource.BLOCKS, volume, pitch);
    }

    static final class Panel extends Block {
        Panel(Properties props) {
            super(props);
            registerDefaultState(defaultBlockState().setValue(FACE, Direction.NORTH).setValue(MUTED, false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACE, MUTED);
        }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos pos, CollisionContext c) {
            return switch (s.getValue(FACE)) {
                case NORTH -> box(3,4,13,13,12,16);
                case SOUTH -> box(3,4,0,13,12,3);
                case EAST -> box(0,4,3,3,12,13);
                case WEST -> box(13,4,3,16,12,13);
                case UP -> box(3,0,4,13,3,12);
                case DOWN -> box(3,13,4,13,16,12);
            };
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            Direction face = ctx.getClickedFace();
            Level l = ctx.getLevel();
            BlockPos machine = ctx.getClickedPos().relative(face.getOpposite());
            if (!supported(l.getBlockState(machine))) return null;
            for (Direction d : Direction.values()) {
                BlockState s = l.getBlockState(machine.relative(d));
                if (s.is(this) && s.getValue(FACE) == d) return null;
            }
            return defaultBlockState().setValue(FACE, face);
        }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos pos) {
            return supported(l.getBlockState(pos.relative(s.getValue(FACE).getOpposite())));
        }
        @Override protected BlockState updateShape(BlockState s, Direction side, BlockState next,
                LevelAccessor l, BlockPos pos, BlockPos neighbor) {
            if (side == s.getValue(FACE).getOpposite()) {
                if (!supported(next)) return Blocks.AIR.defaultBlockState();
                if (s.getValue(MUTED) && l instanceof ServerLevel server) {
                    Mount mount = data(server).silent.get(neighbor);
                    if (mount != null && !mount.machine.equals(id(next))) return Blocks.AIR.defaultBlockState();
                }
            }
            return s;
        }
        @Override protected void onRemove(BlockState s, Level l, BlockPos pos, BlockState next, boolean moving) {
            if (!next.is(this) && l instanceof ServerLevel server) {
                Direction d = s.getValue(FACE);
                data(server).clear(pos.relative(d.getOpposite()), d);
            }
            super.onRemove(s, l, pos, next, moving);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos,
                Player player, BlockHitResult hit) {
            if (l instanceof ServerLevel server) {
                if (!player.mayBuild() || !server.mayInteract(player, pos) || !canSurvive(s,l,pos)) return InteractionResult.FAIL;
                Direction d = s.getValue(FACE);
                BlockPos machine = pos.relative(d.getOpposite());
                if (!server.mayInteract(player, machine)) return InteractionResult.FAIL;
                boolean off = !s.getValue(MUTED);
                if (!server.setBlock(pos, s.setValue(MUTED, off), Block.UPDATE_CLIENTS)) return InteractionResult.FAIL;
                FactoryMute state = data(server);
                if (off) {
                    state.silent.put(machine.immutable(), new Mount(id(l.getBlockState(machine)), d));
                    state.setDirty();
                } else state.clear(machine, d);
                player.displayClientMessage(Component.translatable(off ? "message.sencly.muted" : "message.sencly.audible",
                    l.getBlockState(machine).getBlock().getName()), true);
            }
            return InteractionResult.sidedSuccess(l.isClientSide);
        }
    }
}
