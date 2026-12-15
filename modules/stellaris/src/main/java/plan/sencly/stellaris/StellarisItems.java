package plan.sencly.stellaris;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class StellarisItems {
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("sencly_stellaris");

    public static final DeferredItem<Item> STAR_CHART = ITEMS.registerItem("star_chart",
        props -> new ActionItem(props.stacksTo(1), "star_chart", Stellaris::showPlayerChart));
    public static final DeferredItem<Item> ORBITAL_THRUSTER = ITEMS.registerItem("orbital_thruster",
        props -> new ActionItem(props.stacksTo(16), "orbital_thruster", Stellaris::showFlightReadiness));
    public static final DeferredItem<Item> STARSHIP = ITEMS.registerItem("starship", StarshipItem::new);
    public static final DeferredItem<Item> RAW_TITANIUM = part("raw_titanium");
    public static final DeferredItem<Item> TITANIUM_DUST = part("titanium_dust");
    public static final DeferredItem<Item> TITANIUM_INGOT = part("titanium_ingot");
    public static final DeferredItem<Item> TITANIUM_ALLOY = part("titanium_alloy");

    private static DeferredItem<Item> part(String id) {
        return ITEMS.registerItem(id, props -> new HintItem(props, id));
    }

    static void register(IEventBus bus) {
        ITEMS.register(bus);
        bus.addListener(StellarisItems::tab);
    }

    private static void tab(BuildCreativeModeTabContentsEvent event) {
        String key = event.getTabKey().location().toString();
        if (key.equals("minecraft:redstone_blocks")) {
            event.accept(STAR_CHART.get());
            event.accept(ORBITAL_THRUSTER.get());
            event.accept(STARSHIP.get());
        } else if (key.equals("minecraft:ingredients")) {
            event.accept(RAW_TITANIUM.get());
            event.accept(TITANIUM_DUST.get());
            event.accept(TITANIUM_INGOT.get());
            event.accept(TITANIUM_ALLOY.get());
        }
    }

    private static class HintItem extends Item {
        final String id;
        HintItem(Properties props, String id) { super(props); this.id = id; }
        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
            out.add(Component.translatable("tip.sencly_stellaris." + id).withStyle(ChatFormatting.AQUA));
            out.add(Component.translatable("tip.sencly_stellaris." + id + ".2").withStyle(ChatFormatting.GRAY));
        }
    }

    private static final class ActionItem extends HintItem {
        private final java.util.function.Consumer<ServerPlayer> action;
        ActionItem(Properties props, String id, java.util.function.Consumer<ServerPlayer> action) {
            super(props, id);
            this.action = action;
        }
        @Override
        public InteractionResultHolder<ItemStack> use(Level level, net.minecraft.world.entity.player.Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
                action.accept(serverPlayer);
                serverPlayer.getCooldowns().addCooldown(this, 20);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
    }
}
