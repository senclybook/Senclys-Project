package plan.sencly;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Visitor equipment deck. No player or team is assigned to its public stock. */
public final class FieldStation {
    private static final int[] SLOTS = {3, 4, 5};
    private static final int WEST_EDGE = 43, EAST_EDGE = 69, N = -26, S = 1;
    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private final Map<BlockPos, List<String>> labels = new LinkedHashMap<>();
    private final Map<BlockPos, Item> lockers = new LinkedHashMap<>();
    private final Map<BlockPos, Item> samples = new LinkedHashMap<>();

    private FieldStation() {
        hull();
        counter(-20, SOUTH, 5);
        counter(-4, NORTH, 3);
        locker(47, -20, SOUTH, "visor", "巡矿目镜 Ⅰ", "半径 64 格", "戴在头部", "长按 F 扫描");
        locker(50, -20, SOUTH, "visor_mk2", "巡矿目镜 Ⅱ", "半径 96 格", "按住 F", "滚轮切换矿点");
        locker(53, -20, SOUTH, "extractor", "开采器 Ⅰ", "射程 16 格", "站在橙线", "瞄准矿点按住右键");
        locker(56, -20, SOUTH, "extractor_mk2", "开采器 Ⅱ", "射程 32 格", "背包有红石", "潜行右键充电");
        locker(59, -20, SOUTH, "extractor_mk3", "脉冲开采器", "射程 48 格", "主手持机", "按住右键连采");
        locker(47, -4, NORTH, "wrench", "工程扳手", "右键带面边缘", "调整输送方向", "中央切换抽取");
        locker(50, -4, NORTH, "line_probe", "产线巡检仪", "右键传送带", "沿线查堵点", "试试旁边的闭环");
        locker(53, -4, NORTH, "structure_projector", "结构投影仪", "朝空处右键", "查看投影选项", "对主控检查结构");
        crest();
        ore(-17, Industry.COPPER.get(), "露天铜矿", WAXED_CUT_COPPER);
        ore(-12, Industry.IRON.get(), "露天铁矿", IRON_BLOCK);
        ore(-7, Industry.GOLD.get(), "含金冲积层", YELLOW_CONCRETE);
        conveyor();
    }

    private void put(int x, int y, int z, BlockState state) {
        var pos = new BlockPos(x, y, z);
        if (x < WEST_EDGE || x > EAST_EDGE || z < N || z > S || y < 157 || y > 181
                || blocks.putIfAbsent(pos, state) != null)
            throw new IllegalStateException("Field station bounds or duplicate at " + pos);
    }

    private void put(int x, int y, int z, Block block) {
        put(x, y, z, block.defaultBlockState());
    }

    private static int edge(int x, int z) {
        int dx = Math.min(x - WEST_EDGE, EAST_EDGE - x);
        int dz = Math.min(z - N, S - z);
        return Math.min(Math.min(dx, dz), dx + dz - 4);
    }

    private static Block paving(int x, int z, int rim) {
        int offset = Math.abs(z + 12);
        if (x <= 50 && offset == 4) return ORANGE_CONCRETE;
        if (x == 51 && offset <= 6) return ORANGE_CONCRETE;
        if (offset == 0 || offset == 5) {
            if (x == 50 || x == 64) return SEA_LANTERN;
            if (x > 51 && x < 65)
                return x % 4 == 0 ? LIGHT_BLUE_STAINED_GLASS : POLISHED_ANDESITE;
        }
        // A split chevron points down the centre lane from the bridge.
        if (x >= 45 && x <= 49 && offset <= 2 && (x + offset == 47 || x + offset == 49))
            return GRAY_CONCRETE;
        if (rim == 0) return POLISHED_ANDESITE;
        if (rim == 1) return LIGHT_GRAY_CONCRETE;
        if (x % 5 == 0 || Math.floorMod(z + 10, 5) == 0) return SMOOTH_STONE;
        return SMOOTH_QUARTZ;
    }

    private void hull() {
        for (int x = WEST_EDGE; x <= EAST_EDGE; x++) for (int z = N; z <= S; z++) {
            int rim = edge(x, z);
            if (rim < 0) continue;
            boolean approach = x == WEST_EDGE && z >= -16 && z <= -8;
            boolean stud = (x + z) % 5 == 0;
            var tile = paving(x, z, rim);
            put(x, 168, z, tile);
            put(x, 167, z, rim == 0 ? GRAY_CONCRETE : tile == LIGHT_BLUE_STAINED_GLASS
                    ? SEA_LANTERN : POLISHED_DEEPSLATE);
            if (rim == 0 && !approach)
                put(x, 169, z, stud ? ORANGE_CONCRETE : LIGHT_BLUE_STAINED_GLASS);
            if (rim >= 1)
                put(x, 166, z, rim == 1 ? (stud ? SEA_LANTERN : WHITE_CONCRETE) : GRAY_CONCRETE);
            if (rim >= 2 && (rim == 2 || x == 49 || x == 63 || z == -20 || z == -5))
                put(x, 165, z, rim == 2 ? ORANGE_CONCRETE : POLISHED_ANDESITE);
        }
        for (int x : new int[]{49, 63}) for (int z : new int[]{-20, -5}) {
            // Four inset lift pods with armoured skirts, a recessed luminous core
            // and a narrow outlet ring visible when approaching from below.
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                int d = dx * dx + dz * dz;
                if (d > 10) continue;
                put(x + dx, 164, z + dz, GRAY_CONCRETE);
                put(x + dx, 163, z + dz, d > 5 ? WHITE_CONCRETE : POLISHED_DEEPSLATE);
                if (d > 8) continue;
                put(x + dx, 162, z + dz, d > 4 ? ORANGE_CONCRETE : IRON_BLOCK);
                if (d > 5) continue;
                put(x + dx, 161, z + dz, POLISHED_DEEPSLATE);
                put(x + dx, 160, z + dz, d > 2 ? LIGHT_BLUE_STAINED_GLASS : SEA_LANTERN);
                put(x + dx, 159, z + dz, d > 2 ? POLISHED_ANDESITE : SEA_LANTERN);
                if (d > 2) put(x + dx, 158, z + dz, GRAY_CONCRETE);
            }
        }
    }

    private void counter(int z, Direction face, int count) {
        int step = face.getStepZ();
        int end = 46 + count * 3;
        for (int x = 45; x <= end; x++) {
            boolean post = x == 45 || x == end;
            for (int y = 169; y <= 173; y++) {
                put(x, y, z - step, post ? GRAY_CONCRETE :
                        y == 172 ? LIGHT_BLUE_STAINED_GLASS : y == 173 ? ORANGE_CONCRETE : WHITE_CONCRETE);
                if (post) put(x, y, z, y == 172 ? SEA_LANTERN : POLISHED_ANDESITE);
            }
            if (!post) {
                boolean bay = (x - 47) % 3 == 0;
                put(x, 169, z, bay ? ORANGE_CONCRETE : SMOOTH_QUARTZ);
                if (bay) put(x, 169, z + step, SMOOTH_STONE_SLAB);
            }
            put(x, 174, z - step, POLISHED_ANDESITE);
            put(x, 174, z, (x - 47) % 3 == 0 ? SEA_LANTERN : WHITE_CONCRETE);
            put(x, 174, z + step, post ? ORANGE_CONCRETE : SMOOTH_QUARTZ_SLAB);
        }
    }

    private void label(int x, int y, int z, Direction face, String... lines) {
        var pos = new BlockPos(x, y, z);
        if (lines.length > 4 || !blocks.containsKey(pos.relative(face.getOpposite())))
            throw new IllegalStateException("Invalid sign backing at " + pos);
        put(x, y, z, WARPED_WALL_SIGN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, face));
        labels.put(pos, List.of(lines));
    }

    private void locker(int x, int z, Direction face, String id, String... text) {
        // A construction crate would intercept the projector's link action.
        put(x, 170, z, Warehouse.BLOCK.get());
        lockers.put(new BlockPos(x, 170, z),
                BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("sencly:" + id)).orElseThrow());
        label(x, 171, z, face, text);
    }

    private void crest() {
        // Backlit wing badge over the scanner counter, read from the central aisle.
        String[] rows = {"   I   I   ", "   IIIII   ", " WWWOOOWWW ", "WWWOWLWOWWW", "   OLLLO   ", "    OOO    "};
        for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) {
            char cell = rows[y].charAt(x);
            if (cell == ' ') continue;
            put(48 + x, 175 + y, -21, switch (cell) {
                case 'L' -> SEA_LANTERN;
                case 'W' -> WHITE_CONCRETE;
                case 'O' -> ORANGE_CONCRETE;
                default -> POLISHED_ANDESITE;
            });
        }
    }

    private void ore(int z, Block deposit, String title, Block trim) {
        for (int i = -2; i <= 2; i++) {
            put(66, 169, z + i, POLISHED_DEEPSLATE);
            put(66, 170, z + i, Math.abs(i) == 2 ? trim : GRAY_CONCRETE);
            if (Math.abs(i) < 2) {
                put(65, 169, z + i, i == 0 ? trim : COBBLED_DEEPSLATE);
                put(65, 170, z + i, i == 0 ? deposit : TUFF);
                put(66, 171, z + i, i == 0 ? SEA_LANTERN : WHITE_CONCRETE);
            }
        }
        put(66, 172, z, GRAY_CONCRETE);
        label(65, 172, z, WEST, "", title, "瞄准下方矿心");
    }

    private void conveyor() {
        // A short, closed, unpowered loop. No neighbour can extract the equipment.
        for (int x = 56; x <= 62; x++) for (int z = -5; z <= -2; z++) {
            Direction dir = z == -5 && x < 62 ? EAST : x == 62 && z < -2 ? SOUTH
                    : z == -2 && x > 56 ? WEST : x == 56 && z > -5 ? NORTH : null;
            if (dir == null) continue;
            put(x, 169, z, (x == 56 || x == 62) ? ORANGE_CONCRETE : POLISHED_ANDESITE);
            put(x, 170, z, Industry.BELT.get().defaultBlockState().setValue(MachineBlock.FACING, dir));
            if ((z == -5 || z == -2) && x % 2 == 1)
                samples.put(new BlockPos(x, 170, z), x == 57 ? Items.COPPER_INGOT :
                        x == 59 ? Items.IRON_INGOT : Items.GOLD_INGOT);
        }
    }

    private void furnish(ServerLevel world) {
        labels.forEach((pos, lines) -> {
            var sign = (SignBlockEntity) world.getBlockEntity(pos);
            var text = new SignText().setColor(DyeColor.WHITE).setHasGlowingText(true);
            for (int i = 0; i < lines.size(); i++) text = text.setMessage(i, Component.literal(lines.get(i)));
            sign.setText(text, true);
            sign.setWaxed(true);
            sign.setChanged();
        });
        lockers.forEach((pos, item) -> {
            var stock = (Warehouse.Stock) world.getBlockEntity(pos);
            for (int slot : SLOTS) stock.setItem(slot, new ItemStack(item));
            stock.setChanged();
        });
        samples.forEach((pos, item) -> {
            var belt = (Machine) world.getBlockEntity(pos);
            belt.cargo = new ItemStack(item);
            belt.entry = belt.direction();
            belt.sync();
        });
    }

    public static int build(ServerPlayer p) {
        var world = p.serverLevel();
        var deck = new FieldStation();
        for (var pos : BlockPos.betweenClosed(WEST_EDGE, 157, N, EAST_EDGE, 181, S))
            if (!world.getBlockState(pos).isAir())
                throw new IllegalStateException("Occupied field station site at " + pos);
        deck.blocks.forEach((pos, state) -> {
            if (!world.setBlock(pos, state, Block.UPDATE_CLIENTS))
                throw new IllegalStateException("Field station placement failed at " + pos);
        });
        deck.furnish(world);
        return deck.blocks.size();
    }

    public static void check(ServerLevel w) {
        var deck = new FieldStation();
        Map<Item, Integer> cargo = new LinkedHashMap<>();
        deck.blocks.forEach((pos, state) -> {
            if (!w.getBlockState(pos).equals(state))
                throw new IllegalStateException("Field station mismatch at " + pos + " expected " + state);
            if (state.getBlock() instanceof Industry.Deposit &&
                    (!(w.getBlockEntity(pos) instanceof OreCell ore) || ore.left(Production.get(w), w.getGameTime()) <= 0))
                throw new IllegalStateException("Empty sample at " + pos);
            if (state.is(Industry.BELT.get())) {
                var belt = (Machine) w.getBlockEntity(pos);
                for (var stack : List.of(belt.cargo, belt.head))
                    if (!stack.isEmpty()) cargo.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        });
        if (!cargo.equals(Map.of(Items.COPPER_INGOT, 2, Items.IRON_INGOT, 2, Items.GOLD_INGOT, 2)))
            throw new IllegalStateException("Unexpected conveyor samples " + cargo);
        deck.labels.forEach((pos, lines) -> {
            var sign = (SignBlockEntity) w.getBlockEntity(pos);
            for (int i = 0; i < lines.size(); i++)
                if (!sign.getFrontText().getMessage(i, false).getString().equals(lines.get(i)))
                    throw new IllegalStateException("Missing instructions at " + pos);
        });
        deck.lockers.forEach((pos, item) -> {
            var stock = (Warehouse.Stock) w.getBlockEntity(pos);
            if (stock.owner() != null || !w.getBlockState(pos.relative(
                    pos.getZ() == -20 ? SOUTH : NORTH)).isAir())
                throw new IllegalStateException("Inaccessible public stock at " + pos);
            for (int slot : SLOTS) {
                var tool = stock.inventory().extractItem(slot, 1, true);
                if (!tool.is(item) || tool.getCount() != 1)
                    throw new IllegalStateException("Missing " + item + " at " + pos);
                if (item instanceof FieldKit.Extractor) {
                    var battery = new FieldKit.Battery(tool);
                    if (battery.getEnergyStored() != battery.getMaxEnergyStored())
                        throw new IllegalStateException("Uncharged extractor at " + pos);
                }
            }
        });
    }
}
