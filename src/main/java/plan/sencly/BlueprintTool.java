package plan.sencly;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import plan.sencly.research.ProcessAccess;
import plan.sencly.research.Research;

/**
 * Factory Line Blueprint Copy/Paste Tool (sencly:factory_blueprint).
 * - Right-click two corners to capture all sencly factory blocks (with facing, belt extract, filter, priority).
 * - Sneak + Right-click air to rotate 90 deg CW.
 * - Sneak + Right-click a block to paste/build from inventory (respecting claims & tech gates).
 * - Double Right-click air to clear stored blueprint.
 * - Sneak + Right-click air with a blank book for the repeat-order ore line.
 */
final class BlueprintTool extends Item {
    static final DeferredItem<BlueprintTool> ITEM = Sencly.ITEMS.registerItem("factory_blueprint",
        p -> new BlueprintTool(p.stacksTo(1)));

    private static final String TAG_ANCHOR = "Anchor";
    private static final String TAG_ROT = "Rot";
    private static final String TAG_MIRROR = "Mirror";
    private static final String TAG_SX = "SX", TAG_SY = "SY", TAG_SZ = "SZ";
    private static final String TAG_CELLS = "Cells";
    private static final String TAG_CLEAR_TICK = "ClearTick";
    private static final String TAG_ORE_LINE = "OreLine";

    record Flip(boolean offhand) implements CustomPacketPayload {
        static final Type<Flip> TYPE = new Type<>(ResourceLocation.parse("sencly:blueprint_mirror"));
        static final StreamCodec<RegistryFriendlyByteBuf, Flip> CODEC = StreamCodec.of(
            (b, msg) -> b.writeBoolean(msg.offhand),
            b -> new Flip(b.readBoolean()));
        @Override public Type<Flip> type() { return TYPE; }
    }

    private BlueprintTool(Properties p) { super(p); }

    static void register(IEventBus bus) {
        bus.addListener(BlueprintTool::registerPayload);
    }

    private static void registerPayload(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Flip.TYPE, Flip.CODEC, (msg, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) cycleMirror(sp, msg.offhand());
        });
    }

    static void cycleMirror(ServerPlayer sp, boolean offhand) {
        if (!sp.isAlive() || sp.isSpectator() || sp.containerMenu != sp.inventoryMenu) return;
        InteractionHand hand = offhand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack stack = sp.getItemInHand(hand);
        if (!stack.is(ITEM.get())) return;
        BlueprintData bp = readBlueprint(stack);
        if (bp == null) return;
        CompoundTag tag = data(stack);
        tag.remove(TAG_CLEAR_TICK);
        int next = (mirrorMode(stack) + 1) % 3;
        if (next == BlueprintData.MIRROR_NONE) tag.remove(TAG_MIRROR);
        else tag.putInt(TAG_MIRROR, next);
        save(stack, tag);
        sp.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.55f, next == 0 ? 1.05f : 1.32f);
        String msg = switch (next) {
            case BlueprintData.MIRROR_X -> "蓝图镜像：左右镜像 (X)";
            case BlueprintData.MIRROR_Z -> "蓝图镜像：前后镜像 (Z)";
            default -> "蓝图镜像：无（已恢复原始布局）";
        };
        sp.displayClientMessage(Component.literal(msg).withColor(next == 0 ? 0x3CE6F2 : 0xF28524), true);
    }

    static CompoundTag data(ItemStack stack) {
        var cd = stack.get(DataComponents.CUSTOM_DATA);
        return cd == null ? new CompoundTag() : cd.copyTag();
    }

    private static void save(ItemStack stack, CompoundTag tag) {
        if (tag.isEmpty()) stack.remove(DataComponents.CUSTOM_DATA);
        else stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    static BlueprintData readBlueprint(ItemStack stack) {
        CompoundTag tag = data(stack);
        if (!tag.contains(TAG_CELLS, Tag.TAG_LIST) || !tag.contains(TAG_SX, Tag.TAG_INT)
                || !tag.contains(TAG_SY, Tag.TAG_INT) || !tag.contains(TAG_SZ, Tag.TAG_INT)
                || tag.contains(TAG_ROT) && !tag.contains(TAG_ROT, Tag.TAG_INT)
                || tag.getInt(TAG_ROT) < 0 || tag.getInt(TAG_ROT) > 3
                || tag.contains(TAG_MIRROR) && (!tag.contains(TAG_MIRROR, Tag.TAG_INT)
                    || tag.getInt(TAG_MIRROR) < 0 || tag.getInt(TAG_MIRROR) > 2)) return null;
        int sx = tag.getInt(TAG_SX), sy = tag.getInt(TAG_SY), sz = tag.getInt(TAG_SZ);
        if (sx < 1 || sy < 1 || sz < 1) return null;
        ListTag list = tag.getList(TAG_CELLS, Tag.TAG_COMPOUND);
        if (list.isEmpty() || list.size() > BlueprintData.MAX_BLOCKS) return null;
        var cells = new ArrayList<BlueprintData.Cell>(list.size());
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            if (!c.contains("x", Tag.TAG_INT) || !c.contains("y", Tag.TAG_INT) || !c.contains("z", Tag.TAG_INT)
                    || !c.contains("f", Tag.TAG_INT) || !c.contains("id", Tag.TAG_STRING)
                    || c.contains("ex") && !c.contains("ex", Tag.TAG_BYTE)
                    || c.contains("flt") && !c.contains("flt", Tag.TAG_STRING)
                    || c.contains("po") && !c.contains("po", Tag.TAG_INT)
                    || c.contains("pi") && !c.contains("pi", Tag.TAG_INT)) return null;
            var cell = new BlueprintData.Cell(
                c.getInt("x"), c.getInt("y"), c.getInt("z"),
                c.getString("id"), c.getInt("f"), c.getBoolean("ex"),
                c.getString("flt"), c.getInt("po"), c.getInt("pi"));
            if (placedState(cell) == null) return null;
            cells.add(cell);
        }
        try {
            return BlueprintData.stored(sx, sy, sz, cells, tag.getBoolean(TAG_ORE_LINE));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static int rotation(ItemStack stack) {
        return Math.floorMod(data(stack).getInt(TAG_ROT), 4);
    }

    static int mirrorMode(ItemStack stack) {
        int m = data(stack).getInt(TAG_MIRROR);
        return (m == BlueprintData.MIRROR_X || m == BlueprintData.MIRROR_Z) ? m : BlueprintData.MIRROR_NONE;
    }

    static String mirrorLabel(int mode) {
        return switch (mode) {
            case BlueprintData.MIRROR_X -> "镜像X";
            case BlueprintData.MIRROR_Z -> "镜像Z";
            default -> "无";
        };
    }

    static BlockPos anchor(ItemStack stack) {
        CompoundTag tag = data(stack);
        return tag.contains(TAG_ANCHOR) ? BlockPos.of(tag.getLong(TAG_ANCHOR)) : null;
    }

    private static CompoundTag withoutDrawing(ItemStack stack) {
        var tag = data(stack);
        for (String key : List.of(TAG_ANCHOR, TAG_CELLS, TAG_SX, TAG_SY, TAG_SZ, TAG_ROT, TAG_MIRROR, TAG_ORE_LINE, TAG_CLEAR_TICK))
            tag.remove(key);
        return tag;
    }

    private static void writeBlueprint(ItemStack stack, BlueprintData bp) {
        CompoundTag tag = withoutDrawing(stack);
        if (bp.oreAnchor) tag.putBoolean(TAG_ORE_LINE, true);
        tag.putInt(TAG_SX, bp.sizeX);
        tag.putInt(TAG_SY, bp.sizeY);
        tag.putInt(TAG_SZ, bp.sizeZ);
        tag.putInt(TAG_ROT, 0);
        ListTag list = new ListTag();
        for (var c : bp.cells) {
            CompoundTag ct = new CompoundTag();
            ct.putInt("x", c.dx());
            ct.putInt("y", c.dy());
            ct.putInt("z", c.dz());
            ct.putString("id", c.blockId());
            ct.putInt("f", c.facing2D());
            if (c.extract()) ct.putBoolean("ex", true);
            if (!c.filter().isEmpty()) ct.putString("flt", c.filter());
            if (c.priorityOut() != 0) ct.putInt("po", c.priorityOut());
            if (c.priorityIn() != 0) ct.putInt("pi", c.priorityIn());
            list.add(ct);
        }
        tag.put(TAG_CELLS, list);
        save(stack, tag);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        BlueprintData bp = readBlueprint(stack);
        CompoundTag tag = data(stack);
        if (bp == null && !tag.contains(TAG_CELLS)) {
            if (sp.isShiftKeyDown() && anchor(stack) == null) {
                if (!ProcessAccess.authorized(sp, "sencly:factory_blueprint")) return InteractionResultHolder.success(stack);
                if (Research.hasEvent(sp.serverLevel(), Research.teamId(sp), "standing_order")) {
                    writeBlueprint(stack, BlueprintData.ORE_LINE);
                    sp.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, .8f, 1.2f);
                    sp.displayClientMessage(Component.translatable("blueprint.sencly.starter_loaded"), true);
                } else sp.displayClientMessage(Component.translatable("blueprint.sencly.starter_locked"), true);
            } else if (anchor(stack) != null && !sp.isShiftKeyDown()) {
                save(stack, withoutDrawing(stack));
                sp.displayClientMessage(Component.translatable("blueprint.sencly.cleared"), true);
            } else {
                sp.displayClientMessage(Component.translatable("blueprint.sencly.help"), true);
            }
            return InteractionResultHolder.success(stack);
        }
        if (sp.isShiftKeyDown()) {
            if (bp == null) {
                sp.displayClientMessage(Component.translatable("blueprint.sencly.invalid"), true);
                return InteractionResultHolder.success(stack);
            }
            tag.remove(TAG_CLEAR_TICK);
            int next = (tag.getInt(TAG_ROT) + 1) & 3;
            tag.putInt(TAG_ROT, next);
            save(stack, tag);
            sp.displayClientMessage(Component.translatable("blueprint.sencly.rotated", next * 90), true);
            sp.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5f, 1.25f);
        } else {
            long now = level.getGameTime();
            long prev = tag.getLong(TAG_CLEAR_TICK);
            if (tag.contains(TAG_CLEAR_TICK) && now >= prev && now - prev <= 40) {
                save(stack, withoutDrawing(stack));
                sp.displayClientMessage(Component.translatable("blueprint.sencly.cleared"), true);
            } else {
                tag.putLong(TAG_CLEAR_TICK, now);
                save(stack, tag);
                sp.displayClientMessage(Component.translatable("blueprint.sencly.confirm_clear"), true);
            }
        }
        return InteractionResultHolder.success(stack);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext ctx) {
        return useOn(ctx);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (level.isClientSide || !(ctx.getPlayer() instanceof ServerPlayer sp)) return InteractionResult.sidedSuccess(level.isClientSide);
        ItemStack stack = ctx.getItemInHand();
        BlockPos pos = ctx.getClickedPos();
        BlueprintData bp = readBlueprint(stack);

        if (bp != null) {
            int rot = rotation(stack);
            int mir = mirrorMode(stack);
            if (!sp.isShiftKeyDown()) {
                if (mir == BlueprintData.MIRROR_NONE) {
                    sp.displayClientMessage(Component.translatable("blueprint.sencly.sneak_paste", bp.cells.size(), rot * 90), true);
                } else {
                    sp.displayClientMessage(Component.literal(
                        "蓝图含 " + bp.cells.size() + " 个方块（" + (rot * 90) + "° · " + mirrorLabel(mir) + "）· 潜行右键地面施工 · 按 M 切换镜像")
                        .withColor(0xFFCA58), true);
                }
                return InteractionResult.SUCCESS;
            }
            BlueprintPlacement.paste(sp, ctx.getHand(), pos, bp.transformed(rot, mir));
            return InteractionResult.SUCCESS;
        }

        if (data(stack).contains(TAG_CELLS)) {
            sp.displayClientMessage(Component.translatable("blueprint.sencly.invalid"), true);
            return InteractionResult.SUCCESS;
        }
        BlockPos first = anchor(stack);
        if (first == null) {
            CompoundTag tag = new CompoundTag();
            tag.putLong(TAG_ANCHOR, pos.asLong());
            save(stack, tag);
            sp.displayClientMessage(Component.translatable("blueprint.sencly.corner_a", pos.toShortString()), true);
            return InteractionResult.SUCCESS;
        }
        capture((ServerLevel) level, sp, stack, first, pos);
        return InteractionResult.SUCCESS;
    }

    private static void capture(ServerLevel level, ServerPlayer sp, ItemStack stack, BlockPos a, BlockPos b) {
        int minX = Math.min(a.getX(), b.getX()), maxX = Math.max(a.getX(), b.getX());
        int minY = Math.min(a.getY(), b.getY()), maxY = Math.max(a.getY(), b.getY());
        int minZ = Math.min(a.getZ(), b.getZ()), maxZ = Math.max(a.getZ(), b.getZ());
        int sx = maxX - minX + 1, sy = maxY - minY + 1, sz = maxZ - minZ + 1;
        if (sx > BlueprintData.MAX_SPAN_XZ || sz > BlueprintData.MAX_SPAN_XZ || sy > BlueprintData.MAX_SPAN_Y) {
            sp.displayClientMessage(Component.translatable("blueprint.sencly.too_large",
                BlueprintData.MAX_SPAN_XZ, BlueprintData.MAX_SPAN_Y, BlueprintData.MAX_SPAN_XZ), true);
            save(stack, withoutDrawing(stack));
            return;
        }
        var cells = new ArrayList<BlueprintData.Cell>();
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!level.isInWorldBounds(p) || !level.hasChunkAt(p)) {
                        sp.displayClientMessage(Component.translatable("blueprint.sencly.obstructed", p.toShortString()), true);
                        return;
                    }
                    BlockState state = level.getBlockState(p);
                    String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                    if (!BlueprintData.allowedBlock(id)) continue;
                    int facing = -1;
                    if (state.hasProperty(MachineBlock.FACING)) facing = state.getValue(MachineBlock.FACING).get2DDataValue();
                    else if (state.hasProperty(BlockStateProperties.FACING)) {
                        Direction side = state.getValue(BlockStateProperties.FACING);
                        facing = side == Direction.UP ? BlueprintData.UP
                            : side == Direction.DOWN ? BlueprintData.DOWN : side.get2DDataValue();
                    }
                    boolean extract = false;
                    String filter = "";
                    int po = 0, pi = 0;
                    if (level.getBlockEntity(p) instanceof Machine m) {
                        extract = m.extract;
                        if (m instanceof Sorter s && s.filter != Items.AIR) {
                            filter = BuiltInRegistries.ITEM.getKey(s.filter).toString();
                        } else if (m instanceof PrioritySplitter ps) {
                            po = ps.outputPriority;
                            pi = ps.inputPriority;
                            if (ps.filter != Items.AIR) filter = BuiltInRegistries.ITEM.getKey(ps.filter).toString();
                        } else if (m instanceof Assembler asm && !asm.recipeId.isEmpty()) {
                            filter = asm.recipeId;
                        }
                    }
                    var cell = new BlueprintData.Cell(x - minX, y - minY, z - minZ, id, facing, extract, filter, po, pi);
                    if (placedState(cell) == null) continue;
                    cells.add(cell);
                    if (cells.size() > BlueprintData.MAX_BLOCKS) {
                        sp.displayClientMessage(Component.translatable("blueprint.sencly.too_many", BlueprintData.MAX_BLOCKS), true);
                        save(stack, withoutDrawing(stack));
                        return;
                    }
                }
            }
        }
        if (cells.isEmpty()) {
            sp.displayClientMessage(Component.translatable("blueprint.sencly.empty_capture"), true);
            save(stack, withoutDrawing(stack));
            return;
        }
        writeBlueprint(stack, new BlueprintData(sx, sy, sz, cells));
        sp.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.2f);
        sp.displayClientMessage(Component.translatable("blueprint.sencly.captured", cells.size(), sx + "×" + sy + "×" + sz), true);
    }

    static BlockPos origin(BlockPos clicked, BlueprintData plan) {
        if (!plan.oreAnchor) return clicked.above();
        var miner = plan.cells.getFirst();
        return clicked.above().offset(-miner.dx(), -miner.dy(), -miner.dz());
    }

    static int available(Player player, Item item) {
        return BlueprintPlacement.available(player, item);
    }

    static boolean usableSeam(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof OreCell ore)) return false;
        return (ore.getBlockState().is(Industry.IRON.get()) || ore.getBlockState().is(Industry.COPPER.get()))
            && ore.left(Production.get(level), level.getGameTime()) > 0;
    }

    // Ignore transient activity and connections. Never reconfigure an installed device.
    static boolean matches(BlockState old, BlockState next) {
        if (!old.is(next.getBlock())) return false;
        if (next.hasProperty(MachineBlock.FACING))
            return old.getValue(MachineBlock.FACING) == next.getValue(MachineBlock.FACING);
        return !next.hasProperty(BlockStateProperties.FACING)
            || old.getValue(BlockStateProperties.FACING) == next.getValue(BlockStateProperties.FACING);
    }

    // Decode once using the same rules for preview, inventory costs and placement.
    static BlockState placedState(BlueprintData.Cell cell) {
        if (!BlueprintData.allowedBlock(cell.blockId())) return null;
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(cell.blockId()));
        if (!(block.asItem() instanceof BlockItem item) || item.getBlock() != block) return null;
        if (cell.extract() && !(block instanceof MachineBlock machine && machine.belt)) return null;
        if ((cell.priorityIn() != 0 || cell.priorityOut() != 0) && block != Industry.PRIORITY_SPLITTER.get()) return null;
        if (!cell.filter().isEmpty()) {
            var id = ResourceLocation.tryParse(cell.filter());
            if (id == null) return null;
            if (block != Industry.ASSEMBLER.get() && ((block != Industry.SORTER.get() && block != Industry.PRIORITY_SPLITTER.get())
                    || BuiltInRegistries.ITEM.get(id) == Items.AIR)) return null;
        }
        var state = block.defaultBlockState();
        int face = cell.facing2D();
        if (state.hasProperty(MachineBlock.FACING)) {
            if (face < 0 || face > 3) return null;
            return state.setValue(MachineBlock.FACING, Direction.from2DDataValue(face));
        }
        if (face == -1) return state; // Legacy panels had no saved mounting direction.
        if (!state.hasProperty(BlockStateProperties.FACING) || face < 0 || face > BlueprintData.DOWN) return null;
        Direction side = switch (face) {
            case BlueprintData.UP -> Direction.UP;
            case BlueprintData.DOWN -> Direction.DOWN;
            default -> Direction.from2DDataValue(face);
        };
        return state.setValue(BlockStateProperties.FACING, side);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
        BlueprintData bp = readBlueprint(stack);
        if (bp != null) {
            int mir = mirrorMode(stack);
            out.add(Component.translatable("blueprint.sencly.tip_stored",
                bp.cells.size(), bp.sizeX + "×" + bp.sizeY + "×" + bp.sizeZ, rotation(stack) * 90)
                .withStyle(ChatFormatting.AQUA));
            out.add(Component.literal("镜像状态：" + mirrorLabel(mir) + "（按 M 或 潜行+左键空气 切换）")
                .withStyle(mir == BlueprintData.MIRROR_NONE ? ChatFormatting.GRAY : ChatFormatting.GOLD));
            out.add(Component.translatable("blueprint.sencly.tip_paste").withStyle(ChatFormatting.GRAY));
            if (bp.oreAnchor) out.add(Component.translatable("blueprint.sencly.starter_loaded").withStyle(ChatFormatting.GOLD));
        } else if (data(stack).contains(TAG_CELLS)) {
            out.add(Component.translatable("blueprint.sencly.invalid").withStyle(ChatFormatting.RED));
        } else {
            BlockPos a = anchor(stack);
            if (a != null) {
                out.add(Component.translatable("blueprint.sencly.corner_a", a.toShortString()).withStyle(ChatFormatting.GOLD));
            }
            ItemHints.append(out, "factory_blueprint");
            if (a == null) out.add(Component.translatable("blueprint.sencly.starter_hint").withStyle(ChatFormatting.AQUA));
        }
    }
}
