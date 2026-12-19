package plan.sencly.personal;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import plan.sencly.research.Research;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@EventBusSubscriber(modid = "sencly")
public final class PersonalTech {
    private static final String KEY = "sencly:personal_v1";
    private static final String ROOT = "sencly_personal";

    public enum Track {
        STRIDE("stride", "助行驱动", () -> Attributes.MOVEMENT_SPEED, 5, "% 基础移速"),
        DIG("dig", "采掘增幅", () -> Attributes.BLOCK_BREAK_SPEED, 15, "% 基础破坏速度"),
        REACH("reach", "延展机械臂", () -> Attributes.BLOCK_INTERACTION_RANGE, 1, " 格方块交互距离");

        public final String id, title, unit;
        final Supplier<Holder<Attribute>> attribute;
        public final int step;
        Track(String id, String title, Supplier<Holder<Attribute>> attribute, int step, String unit) {
            this.id = id;
            this.title = title;
            this.attribute = attribute;
            this.step = step;
            this.unit = unit;
        }
        public String effect(int rank) { return title + " " + rank + " 级：+" + step * rank + unit; }

        void apply(AttributeInstance instance, int rank) {
            if (instance == null) return;
            ResourceLocation key = ResourceLocation.fromNamespaceAndPath("sencly", "personal_" + id);
            if (rank == 0) {
                instance.removeModifier(key);
                return;
            }
            boolean flat = this == REACH;
            instance.addOrUpdateTransientModifier(new AttributeModifier(key,
                    flat ? rank * step : rank * step / 100.0,
                    flat ? AttributeModifier.Operation.ADD_VALUE : AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    public record Tier(String matrix, String label, int cost) {}
    public static final List<Tier> TIERS = List.of(
            new Tier("power_data", "动力样本", 4),
            new Tier("material_data", "材料样本", 8),
            new Tier("fabrication_data", "制造样本", 8));

    public record Node(Track track, int rank) {
        public String id() { return track.id + "_" + rank; }
        public Tier tier() { return TIERS.get(rank - 1); }
    }

    public static List<Node> nodes() {
        List<Node> result = new ArrayList<>();
        for (Track track : Track.values())
            for (int i = 1; i <= TIERS.size(); i++) result.add(new Node(track, i));
        return result;
    }

    // NeoForge copies PlayerPersisted to the replacement player on death.
    // Never insert tags while opening the tree or restoring an unmodified player.
    public static int rank(CompoundTag data, Track track) {
        if (data.contains(Player.PERSISTED_NBT_TAG) && !data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return -1;
        CompoundTag saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (saved.contains(KEY) && !saved.contains(KEY, Tag.TAG_COMPOUND)) return -1;
        CompoundTag tree = saved.getCompound(KEY);
        if (!tree.contains(track.id)) return 0;
        if (!tree.contains(track.id, Tag.TAG_INT)) return -1;
        int value = tree.getInt(track.id);
        return value >= 0 && value <= TIERS.size() ? value : -1;
    }

    public static void save(CompoundTag data, Node node) {
        CompoundTag saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag tree = saved.getCompound(KEY);
        tree.putInt(node.track.id, node.rank);
        saved.put(KEY, tree);
        data.put(Player.PERSISTED_NBT_TAG, saved);
    }

    static boolean pay(List<ItemStack> slots, Item item, int amount) {
        int available = 0;
        for (ItemStack stack : slots) if (stack.is(item)) available += stack.getCount();
        if (available < amount) return false;
        for (ItemStack stack : slots) {
            if (!stack.is(item)) continue;
            int take = Math.min(stack.getCount(), amount);
            stack.shrink(take);
            amount -= take;
            if (amount == 0) break;
        }
        return true;
    }

    private static int show(ServerPlayer player) {
        player.sendSystemMessage(Component.literal("个人科技 · 当前 FTB 队伍共享，换队后使用新队进度。各分支依次消耗动力样本、材料样本、制造样本。点击预填，回车支付。"));
        for (Track track : Track.values()) {
            int level = rank(player, track);
            if (level < 0) {
                player.sendSystemMessage(Component.literal(track.title + "：数据异常，暂停升级。"));
            } else if (level == TIERS.size()) {
                player.sendSystemMessage(Component.literal(track.effect(level) + "（已满级）"));
            } else {
                Node next = new Node(track, level + 1);
                String command = "/" + ROOT + " unlock " + next.id();
                player.sendSystemMessage(Component.literal(track.effect(level) + " → +" + (level + 1) * track.step + track.unit
                        + "  [" + next.tier().label + " ×" + next.tier().cost + "] " + command)
                        .withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))));
            }
        }
        return 1;
    }

    private static int fail(ServerPlayer player, String message) {
        player.sendSystemMessage(Component.literal(message));
        return 0;
    }

    public static int unlock(ServerPlayer player, String id) {
        if (player.isSpectator() || !player.isAlive()) return fail(player, "当前无法升级。");
        if (!Research.prepareSubmission(player)) return fail(player, "请先获得【动力样本】点亮科技树，或站在矩阵研究站 4 格内。");
        Node node = nodes().stream().filter(n -> n.id().equals(id)).findFirst().orElse(null);
        if (node == null) return fail(player, "未知个人科技，使用 /" + ROOT + " 查看。");
        CompoundTag data = Research.personal(player);
        if (data == null) return fail(player, "队伍数据不可用，未扣除矩阵。");
        int level = rank(data, node.track);
        if (level < 0) return fail(player, "个人科技数据异常，未扣除矩阵。");
        if (level >= node.rank) return fail(player, "已经解锁，未重复扣除。");
        if (level + 1 != node.rank) return fail(player, "请先解锁 " + node.track.id + "_" + (node.rank - 1));
        AttributeInstance attribute = player.getAttribute(node.track.attribute.get());
        Tier tier = node.tier();
        Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("sencly", tier.matrix)).orElse(null);
        if (attribute == null || item == null) return fail(player, "缺少属性或矩阵，暂时无法升级。");
        var slots = new ArrayList<>(player.getInventory().items);
        slots.addAll(player.getInventory().offhand);
        if (!pay(slots, item, tier.cost))
            return fail(player, "请在背包或副手放入 " + tier.label + " ×" + tier.cost);
        save(data, node);
        Research.personalChanged(player);
        refreshTeam(player);
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.25f);
        player.sendSystemMessage(Component.literal("已解锁 " + node.track.effect(node.rank)));
        return 1;
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ROOT)
                .executes(ctx -> show(ctx.getSource().getPlayerOrException()))
                .then(Commands.literal("unlock").then(Commands.argument("node", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(nodes().stream().map(Node::id), builder))
                        .executes(ctx -> unlock(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "node"))))));
    }

    public static int rank(ServerPlayer p, Track track) {
        CompoundTag data = Research.personal(p);
        return data == null ? -1 : rank(data, track);
    }

    public static void refreshTeam(ServerPlayer p) {
        var team = Research.teamId(p);
        restore(p);
        if (team != null) for (var member : p.serverLevel().getServer().getPlayerList().getPlayers())
            if (member != p && team.equals(Research.teamId(member))) restore(member);
    }

    public static void restore(ServerPlayer player) {
        var data = Research.personal(player);
        for (Track track : Track.values()) {
            int rank = data == null ? 0 : Math.max(0, rank(data, track));
            track.apply(player.getAttribute(track.attribute.get()), rank);
        }
    }

    private static void restore(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) refreshTeam(p);
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) { restore(event); }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) { restore(event); }
    @SubscribeEvent public static void travel(PlayerEvent.PlayerChangedDimensionEvent event) { restore(event); }
}
