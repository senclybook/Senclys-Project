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
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import plan.sencly.multiblock.MultiblockHost;
import plan.sencly.research.ProcessAccess;
import plan.sencly.research.Research;

/**
 * Factory Line Blueprint Copy/Paste Tool (sencly:factory_blueprint).
 * - Right-click two corners to capture all sencly factory blocks (with facing, belt extract, filter, priority).
 * - Sneak + Right-click air to rotate 90 deg CW.
 * - Sneak + Right-click a block to paste/build from inventory (respecting claims & tech gates).
 * - Double Right-click air to clear stored blueprint.
 */
final class BlueprintTool extends Item {
    static final DeferredItem<BlueprintTool> ITEM = Sencly.ITEMS.registerItem("factory_blueprint",
        p -> new BlueprintTool(p.stacksTo(1)));

    private static final String TAG_ANCHOR = "Anchor";
    private static final String TAG_ROT = "Rot";
    private static final String TAG_SX = "SX", TAG_SY = "SY", TAG_SZ = "SZ";
    private static final String TAG_CELLS = "Cells";
    private static final String TAG_CLEAR_TICK = "ClearTick";

    private BlueprintTool(Properties p) { super(p); }

    static void register(IEventBus bus) {}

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
        if (!tag.contains(TAG_CELLS, Tag.TAG_LIST)) return null;
        int sx = tag.getInt(TAG_SX), sy = tag.getInt(TAG_SY), sz = tag.getInt(TAG_SZ);
        if (sx < 1 || sy < 1 || sz < 1) return null;
        ListTag list = tag.getList(TAG_CELLS, Tag.TAG_COMPOUND);
        var cells = new ArrayList<BlueprintData.Cell>(list.size());
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            cells.add(new BlueprintData.Cell(
                c.getInt("x"), c.getInt("y"), c.getInt("z"),
                c.getString("id"), c.getInt("f"), c.getBoolean("ex"),
                c.getString("flt"), c.getInt("po"), c.getInt("pi")));
        }
        try {
            return new BlueprintData(sx, sy, sz, cells);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static int rotation(ItemStack stack) {
        return Math.floorMod(data(stack).getInt(TAG_ROT), 4);
    }

    static BlockPos anchor(ItemStack stack) {
        CompoundTag tag = data(stack);
        return tag.contains(TAG_ANCHOR) ? BlockPos.of(tag.getLong(TAG_ANCHOR)) : null;
    }

    private static void writeBlueprint(ItemStack stack, BlueprintData bp) {
        CompoundTag tag = new CompoundTag();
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
        if (bp == null) {
            if (anchor(stack) != null) {
                save(stack, new CompoundTag());
                sp.displayClientMessage(Component.translatable("blueprint.sencly.cleared"), true);
            } else {
                sp.displayClientMessage(Component.translatable("blueprint.sencly.help"), true);
            }
            return InteractionResultHolder.success(stack);
        }
        CompoundTag tag = data(stack);
        if (sp.isShiftKeyDown()) {
            int next = (tag.getInt(TAG_ROT) + 1) & 3;
            tag.putInt(TAG_ROT, next);
            save(stack, tag);
            sp.displayClientMessage(Component.translatable("blueprint.sencly.rotated", next * 90), true);
            sp.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5f, 1.25f);
        } else {
            long now = level.getGameTime();
            long prev = tag.getLong(TAG_CLEAR_TICK);
            if (prev > 0 && now - prev <= 40) {
                save(stack, new CompoundTag());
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
            if (!sp.isShiftKeyDown()) {
                sp.displayClientMessage(Component.translatable("blueprint.sencly.sneak_paste", bp.cells.size(), rotation(stack) * 90), true);
                return InteractionResult.SUCCESS;
            }
            BlockPos origin = pos.above();
            paste((ServerLevel) level, sp, origin, bp.rotated(rotation(stack)));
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
                BlueprintData.MAX_SPAN_XZ, BlueprintData.MAX_SPAN_Y), true);
            save(stack, new CompoundTag());
            return;
        }
        var cells = new ArrayList<BlueprintData.Cell>();
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState state = level.getBlockState(p);
                    String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                    if (!BlueprintData.allowedBlock(id)) continue;
                    int facing = -1;
                    if (state.hasProperty(MachineBlock.FACING)) facing = state.getValue(MachineBlock.FACING).get2DDataValue();
                    else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                        facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING).get2DDataValue();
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
                    cells.add(new BlueprintData.Cell(x - minX, y - minY, z - minZ, id, facing, extract, filter, po, pi));
                    if (cells.size() > BlueprintData.MAX_BLOCKS) {
                        sp.displayClientMessage(Component.translatable("blueprint.sencly.too_many", BlueprintData.MAX_BLOCKS), true);
                        save(stack, new CompoundTag());
                        return;
                    }
                }
            }
        }
        if (cells.isEmpty()) {
            sp.displayClientMessage(Component.translatable("blueprint.sencly.empty_capture"), true);
            save(stack, new CompoundTag());
            return;
        }
        writeBlueprint(stack, new BlueprintData(sx, sy, sz, cells));
        sp.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.2f);
        sp.displayClientMessage(Component.translatable("blueprint.sencly.captured", cells.size(), sx + "×" + sy + "×" + sz), true);
    }

    private static void paste(ServerLevel level, ServerPlayer sp, BlockPos origin, BlueprintData bp) {
        UUID team = Research.teamId(sp);
        var toPlace = new ArrayList<BlueprintData.Cell>();
        var needed = new LinkedHashMap<String, Integer>();

        for (var c : bp.cells) {
            BlockPos target = origin.offset(c.dx(), c.dy(), c.dz());
            if (!MultiblockHost.editAllowed(sp, target)) {
                sp.displayClientMessage(Component.translatable("blueprint.sencly.claim_blocked", target.toShortString()), true);
                return;
            }
            if (!sp.isCreative() && !ProcessAccess.authorized(sp, c.blockId())) return;
            BlockState existing = level.getBlockState(target);
            if (!existing.canBeReplaced()) {
                String existId = BuiltInRegistries.BLOCK.getKey(existing.getBlock()).toString();
                if (existId.equals(c.blockId())) continue; // Already present
                sp.displayClientMessage(Component.translatable("blueprint.sencly.obstructed", target.toShortString()), true);
                return;
            }
            toPlace.add(c);
            needed.merge(c.blockId(), 1, Integer::sum);
        }

        if (toPlace.isEmpty()) {
            sp.displayClientMessage(Component.translatable("blueprint.sencly.nothing_to_place"), true);
            return;
        }

        if (!sp.isCreative()) {
            for (var e : needed.entrySet()) {
                Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey()));
                int have = countItem(sp, item);
                if (have < e.getValue()) {
                    sp.displayClientMessage(Component.translatable("blueprint.sencly.missing",
                        item.getDescription(), e.getValue() - have), true);
                    return;
                }
            }
            for (var e : needed.entrySet()) {
                Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey()));
                takeItem(sp, item, e.getValue());
            }
        }

        for (var c : toPlace) {
            BlockPos target = origin.offset(c.dx(), c.dy(), c.dz());
            Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(c.blockId()));
            if (block == Blocks.AIR) continue;
            BlockState state = block.defaultBlockState();
            if (c.facing2D() >= 0) {
                Direction dir = Direction.from2DDataValue(c.facing2D());
                if (state.hasProperty(MachineBlock.FACING)) state = state.setValue(MachineBlock.FACING, dir);
                else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                    state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
                }
            }
            level.setBlock(target, state, Block.UPDATE_ALL);
            var be = level.getBlockEntity(target);
            if (be instanceof Machine m) {
                m.bind(sp);
                m.extract = c.extract();
                if (m instanceof Sorter s && !c.filter().isEmpty()) {
                    var rl = ResourceLocation.tryParse(c.filter());
                    if (rl != null) s.filter = BuiltInRegistries.ITEM.get(rl);
                } else if (m instanceof PrioritySplitter ps) {
                    ps.outputPriority = Math.clamp(c.priorityOut(), 0, 4);
                    ps.inputPriority = Math.clamp(c.priorityIn(), 0, 4);
                    if (!c.filter().isEmpty()) {
                        var rl = ResourceLocation.tryParse(c.filter());
                        if (rl != null) ps.filter = BuiltInRegistries.ITEM.get(rl);
                    }
                } else if (m instanceof Assembler a) {
                    a.claimFor(sp);
                    if (!c.filter().isEmpty()) {
                        var rl = ResourceLocation.tryParse(c.filter());
                        if (rl != null) a.choose(rl);
                    }
                }
                m.sync();
            } else if (be instanceof ProcessPlant plant) {
                plant.claim(sp);
            } else if (be instanceof Substation.Unit unit) {
                unit.claim(sp);
            } else if (be instanceof CoalGenerator.Engine eng) {
                eng.bind(sp);
            } else if (be instanceof TieredPower.GeneratorBE gen) {
                gen.bind(sp);
            } else if (be instanceof Warehouse.Stock stock) {
                if (team != null) {
                    stock.getPersistentData().putUUID("BuilderTeam", team);
                    stock.setChanged();
                    if (stock.hub()) FreightOrders.connect(sp, stock, false);
                }
            }
        }
        // Second pass: reconnect cables and pipes now that all blueprint blocks and block entities exist
        for (var c : toPlace) {
            BlockPos target = origin.offset(c.dx(), c.dy(), c.dz());
            BlockState state = level.getBlockState(target);
            Block block = state.getBlock();
            if (block instanceof PowerGrid.Cable || block instanceof LiquidPipes.Pipe) {
                for (Direction d : Direction.values()) {
                    BlockPos neighbor = target.relative(d);
                    state = state.updateShape(d, level.getBlockState(neighbor), level, target, neighbor);
                }
                level.setBlock(target, state, Block.UPDATE_ALL);
                if (block instanceof PowerGrid.Cable) {
                    GridRouter.invalidate(level, target);
                }
            }
        }
        Research.record(level, team, "blueprint_pasted");
        level.playSound(null, origin, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.5f, 1.5f);
        sp.displayClientMessage(Component.translatable("blueprint.sencly.pasted", toPlace.size()), true);
    }

    private static int countItem(ServerPlayer sp, Item item) {
        int total = 0;
        for (ItemStack s : sp.getInventory().items) if (s.is(item)) total += s.getCount();
        for (ItemStack s : sp.getInventory().offhand) if (s.is(item)) total += s.getCount();
        return total;
    }

    private static void takeItem(ServerPlayer sp, Item item, int amount) {
        int left = amount;
        for (ItemStack s : sp.getInventory().items) {
            if (left <= 0) break;
            if (!s.is(item)) continue;
            int n = Math.min(s.getCount(), left);
            s.shrink(n);
            left -= n;
        }
        for (ItemStack s : sp.getInventory().offhand) {
            if (left <= 0) break;
            if (!s.is(item)) continue;
            int n = Math.min(s.getCount(), left);
            s.shrink(n);
            left -= n;
        }
        sp.getInventory().setChanged();
        sp.containerMenu.broadcastChanges();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
        BlueprintData bp = readBlueprint(stack);
        if (bp != null) {
            out.add(Component.translatable("blueprint.sencly.tip_stored",
                bp.cells.size(), bp.sizeX + "×" + bp.sizeY + "×" + bp.sizeZ, rotation(stack) * 90)
                .withStyle(ChatFormatting.AQUA));
            out.add(Component.translatable("blueprint.sencly.tip_paste").withStyle(ChatFormatting.GRAY));
        } else {
            BlockPos a = anchor(stack);
            if (a != null) {
                out.add(Component.translatable("blueprint.sencly.corner_a", a.toShortString()).withStyle(ChatFormatting.GOLD));
            }
            ItemHints.append(out, "factory_blueprint");
        }
    }
}
