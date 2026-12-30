package plan.sencly.personal;

import static plan.sencly.Words.tr;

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
        STRIDE("stride", () -> Attributes.MOVEMENT_SPEED, 5, false),
        DIG("dig", () -> Attributes.BLOCK_BREAK_SPEED, 15, false),
        REACH("reach", () -> Attributes.BLOCK_INTERACTION_RANGE, 1, true),
        ARMOR("armor", () -> Attributes.MAX_HEALTH, 2, true),
        SAFE_FALL("safe_fall", () -> Attributes.SAFE_FALL_DISTANCE, 2, true);

        public final String id;
        final Supplier<Holder<Attribute>> attribute;
        public final int step;
        public final boolean flat;
        Track(String id,Supplier<Holder<Attribute>> attribute,int step,boolean flat) {
            this.id = id;
            this.attribute = attribute;
            this.step = step;
            this.flat = flat;
        }
        public Component effect(int rank) { return tr("perk."+id+".effect",step*rank); }
        public Component title(int rank) { return tr("perk."+id,rank); }

        void apply(AttributeInstance instance, int rank) {
            if (instance == null) return;
            ResourceLocation key = ResourceLocation.fromNamespaceAndPath("sencly", "personal_" + id);
            if (rank == 0) {
                instance.removeModifier(key);
                return;
            }
            instance.addOrUpdateTransientModifier(new AttributeModifier(key,
                    flat ? rank * step : rank * step / 100.0,
                    flat ? AttributeModifier.Operation.ADD_VALUE : AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    public record Tier(String matrix, int cost) {}
    public static final List<Tier> TIERS = List.of(
            new Tier("power_data", 16),
            new Tier("material_data", 24),
            new Tier("fabrication_data", 32),
            new Tier("routing_data", 36),
            new Tier("orbital_data", 40),
            new Tier("deep_space_data", 48));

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
        player.sendSystemMessage(tr("perk.help"));
        for (Track track : Track.values()) {
            int level = rank(player, track);
            if (level < 0) {
                player.sendSystemMessage(tr("perk.invalid"));
            } else if (level == TIERS.size()) {
                player.sendSystemMessage(tr("perk.max",track.title(level),track.effect(level)));
            } else {
                Node next = new Node(track, level + 1);
                String command = "/" + ROOT + " unlock " + next.id();
                player.sendSystemMessage(tr("perk.next",track.title(level+1),track.effect(level),track.effect(level+1),
                        Component.translatable("item.sencly."+next.tier().matrix),Research.personalDue(player, next),command)
                        .withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))));
            }
        }
        return 1;
    }

    private static int fail(ServerPlayer player,Component message) {
        player.sendSystemMessage(message);
        return 0;
    }

    public static int unlock(ServerPlayer player, String id) {
        if (player.isSpectator() || !player.isAlive()) return fail(player,tr("perk.denied"));
        if (!Research.prepareSubmission(player)) return fail(player,tr("tech.required"));
        Node node = nodes().stream().filter(n -> n.id().equals(id)).findFirst().orElse(null);
        if (node == null) return fail(player,tr("perk.unknown",ROOT));
        CompoundTag data = Research.personal(player);
        if (data == null) return fail(player,tr("tech.unavailable"));
        int level = rank(data, node.track);
        if (level < 0) return fail(player,tr("perk.invalid"));
        if (level >= node.rank) return fail(player,tr("tech.repeat"));
        if (level + 1 != node.rank) return fail(player,tr("tech.prereq",node.track.title(node.rank-1)));
        AttributeInstance attribute = player.getAttribute(node.track.attribute.get());
        Tier tier = node.tier();
        Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("sencly", tier.matrix)).orElse(null);
        if (attribute == null || item == null) return fail(player,tr("perk.missing"));
        var slots = new ArrayList<>(player.getInventory().items);
        slots.addAll(player.getInventory().offhand);
        int due = Research.personalDue(player, node);
        if (!pay(slots, item, due))
            return fail(player,tr("perk.short",item.getDescription(),due));
        save(data, node);
        Research.personalChanged(player, node.id());
        refreshTeam(player);
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.25f);
        player.sendSystemMessage(tr("perk.done",node.track.title(node.rank),node.track.effect(node.rank)));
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
