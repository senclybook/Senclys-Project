package plan.sencly;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredItem;

final class Jetpack extends Item implements Equipable {
    static final int CAPACITY = 4000;
    static final int COST = 100;
    static final DeferredItem<Jetpack> ITEM = Sencly.ITEMS.registerItem("jetpack", Jetpack::new);

    private Jetpack(Properties props) { super(props.durability(1601)); }

    static void register(IEventBus bus) {
        bus.addListener(Jetpack::capabilities);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerItem(Capabilities.EnergyStorage.ITEM,
            (stack, ctx) -> new FieldKit.Battery(stack), ITEM.get());
    }

    static ItemStack equipped(Player player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        return chest.is(ITEM.get()) || chest.is(WorkshopGear.CHEST.get()) || chest.is(WorkshopGear.VECTOR_JETPACK.get()) ? chest : ItemStack.EMPTY;
    }

    @Override public EquipmentSlot getEquipmentSlot() { return EquipmentSlot.CHEST; }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return swapWithEquipmentSlot(this, level, player, hand);
    }

    @Override public boolean isBarVisible(ItemStack stack) { return true; }

    @Override public int getBarWidth(ItemStack stack) {
        return Math.round(13f * new FieldKit.Battery(stack).getEnergyStored() / CAPACITY);
    }

    @Override public int getBarColor(ItemStack stack) {
        return new FieldKit.Battery(stack).getEnergyStored() < COST ? 0xff7733 : 0x24f6dd;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
        int energy = new FieldKit.Battery(stack).getEnergyStored();
        int ticks = energy / COST;
        String seconds = String.format(Locale.ROOT, "%.2f", ticks / 20.0);
        out.add(Component.literal(energy + " / " + CAPACITY + " FE · " + seconds + " s")
            .withStyle(ticks == 0 ? ChatFormatting.GOLD : ChatFormatting.AQUA));
        WorkshopGear.condition(stack,out);
        ItemHints.append(out, "jetpack");
    }
}
