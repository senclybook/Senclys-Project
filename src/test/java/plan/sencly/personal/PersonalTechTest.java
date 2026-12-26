package plan.sencly.personal;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import plan.sencly.personal.PersonalTech.Track;
import java.util.List;

@EventBusSubscriber(modid = "sencly")
public final class PersonalTechTest {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    @SubscribeEvent
    public static void test(ServerStartedEvent event) {
        if (!Boolean.getBoolean("sencly.test.personal")) return;
        try {
            run();
            LogUtils.getLogger().info("SENCLY_PERSONAL_PASS: nine nodes, NBT, independent players, payment, transient effects");
        } catch (Exception e) {
            throw new AssertionError("personal tech test failed", e);
        }
    }

    private static void run() throws Exception {
        CompoundTag player = new CompoundTag(), other = new CompoundTag();
        CompoundTag foreign = new CompoundTag();
        foreign.putInt("otherMod", 99);
        player.put(Player.PERSISTED_NBT_TAG, foreign);
        check(PersonalTech.nodes().stream().map(PersonalTech.Node::id).distinct().count() == 30, "nodes");
        for (Track track : Track.values()) {
            check(PersonalTech.rank(player, track) == 0, "initial rank");
            AttributeInstance attr = new AttributeInstance(track.attribute.get(), ignored -> {});
            attr.setBaseValue(2);
            for (int i = 1; i <= PersonalTech.TIERS.size(); i++) {
                PersonalTech.Node node = new PersonalTech.Node(track, i);
                var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("sencly", node.tier().matrix())).orElseThrow();
                int cost = node.tier().cost();
                var slots = List.of(new ItemStack(item, 2), new ItemStack(Items.IRON_INGOT), new ItemStack(item, cost - 3));
                check(!PersonalTech.pay(slots, item, cost) && slots.get(0).getCount() == 2
                        && slots.get(2).getCount() == cost - 3, "insufficient, no partial payment");
                slots.get(2).grow(2);
                check(PersonalTech.pay(slots, item, cost) && slots.get(0).isEmpty() && slots.get(1).is(Items.IRON_INGOT)
                        && slots.get(2).getCount() == 1, "split stacks");
                PersonalTech.save(player, node);
                player = TagParser.parseTag(player.toString());
                int rank = PersonalTech.rank(player, track);
                check(rank == i && PersonalTech.rank(other, track) == 0 && other.isEmpty(), "round-trip & isolation");
                check(player.getCompound(Player.PERSISTED_NBT_TAG).getInt("otherMod") == 99, "preserve other data");
                for (int j = 0; j < 5; j++) track.apply(attr, rank);
                double expected = 2 + i * (track.flat ? track.step : 2.0 * track.step / 100.0);
                check(attr.getModifiers().size() == 1 && Math.abs(attr.getValue() - expected) < 1e-6, "non-stacking " + node.id());
                AttributeInstance fresh = new AttributeInstance(track.attribute.get(), ignored -> {});
                fresh.load(attr.save());
                check(fresh.getModifiers().isEmpty(), "modifier must be transient");
                track.apply(fresh, rank);
                check(Math.abs(fresh.getValue() - expected) < 1e-6, "restored value");
            }
        }
        for (Track track : Track.values()) check(PersonalTech.rank(player, track) == PersonalTech.TIERS.size(), "retain other branches");
        other.putString(Player.PERSISTED_NBT_TAG, "invalid");
        check(PersonalTech.rank(other, Track.DIG) < 0, "reject malformed save");
    }
}
