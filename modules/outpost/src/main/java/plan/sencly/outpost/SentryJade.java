package plan.sencly.outpost;

import static plan.sencly.Words.tr;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class SentryJade implements IWailaPlugin {
    @Override public void register(IWailaCommonRegistration registry) {
        registry.registerBlockDataProvider(Status.INSTANCE, ArcSentry.Battery.class);
        registry.registerBlockDataProvider(Status.INSTANCE, DefenseTurrets.LaserBE.class);
        registry.registerBlockDataProvider(Status.INSTANCE, DefenseTurrets.MortarBE.class);
        registry.registerBlockDataProvider(Status.INSTANCE, DefenseTurrets.ShieldBE.class);
    }
    @Override public void registerClient(IWailaClientRegistration registry) {
        registry.registerBlockComponent(Status.INSTANCE, ArcSentry.Mount.class);
        registry.registerBlockComponent(Status.INSTANCE, DefenseTurrets.LaserBlock.class);
        registry.registerBlockComponent(Status.INSTANCE, DefenseTurrets.MortarBlock.class);
        registry.registerBlockComponent(Status.INSTANCE, DefenseTurrets.ShieldBlock.class);
    }

    private enum Status implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.parse("sencly_outpost:arc_sentry"); }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            var be = target.getBlockEntity();
            if (be instanceof ArcSentry.Battery sentry) {
                data.putString("Kind", "arc");
                data.putString("Mode", sentry.stateKey());
                data.putBoolean("Lens", sentry.focused());
                data.putInt("Rounds", sentry.rounds());
                data.putInt("Power", sentry.getEnergyStored());
            } else if (be instanceof DefenseTurrets.LaserBE laser) {
                data.putString("Kind", "laser");
                data.putInt("Power", laser.getEnergyStored());
                data.putBoolean("Muted", laser.getLevel() != null && laser.getLevel().hasNeighborSignal(laser.getBlockPos()));
            } else if (be instanceof DefenseTurrets.MortarBE mortar) {
                data.putString("Kind", "mortar");
                data.putInt("Rounds", mortar.shells());
                data.putInt("Power", mortar.getEnergyStored());
                data.putBoolean("Muted", mortar.getLevel() != null && mortar.getLevel().hasNeighborSignal(mortar.getBlockPos()));
            } else if (be instanceof DefenseTurrets.ShieldBE shield) {
                data.putString("Kind", "shield");
                data.putInt("Power", shield.getEnergyStored());
                data.putBoolean("Muted", shield.getLevel() != null && shield.getLevel().hasNeighborSignal(shield.getBlockPos()));
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var data = target.getServerData();
            String kind = data.getString("Kind");
            if (kind.equals("arc") && data.contains("Mode")) {
                tip.add(ArcSentry.Battery.status(data.getBoolean("Lens"), data.getString("Mode"),
                    data.getInt("Rounds"), data.getInt("Power")).copy().withStyle(ChatFormatting.AQUA));
                tip.add(Component.translatable("tip.sencly_outpost.control").withStyle(ChatFormatting.GRAY));
            } else if (kind.equals("laser")) {
                tip.add(Component.translatable("status.sencly_outpost.laser", data.getInt("Power"), DefenseTurrets.LaserBE.CAPACITY).withStyle(ChatFormatting.AQUA));
                if (data.getBoolean("Muted")) tip.add(tr("sentry.muted").withStyle(ChatFormatting.RED));
                tip.add(Component.translatable("tip.sencly_outpost.laser").withStyle(ChatFormatting.GRAY));
            } else if (kind.equals("mortar")) {
                tip.add(Component.translatable("status.sencly_outpost.mortar", data.getInt("Rounds"), data.getInt("Power"), DefenseTurrets.MortarBE.CAPACITY).withStyle(ChatFormatting.GOLD));
                if (data.getBoolean("Muted")) tip.add(tr("sentry.muted").withStyle(ChatFormatting.RED));
                tip.add(Component.translatable("tip.sencly_outpost.mortar").withStyle(ChatFormatting.GRAY));
            } else if (kind.equals("shield")) {
                tip.add(Component.translatable("status.sencly_outpost.shield", data.getInt("Power"), DefenseTurrets.ShieldBE.CAPACITY).withStyle(ChatFormatting.AQUA));
                if (data.getBoolean("Muted")) tip.add(tr("sentry.muted").withStyle(ChatFormatting.RED));
                tip.add(Component.translatable("tip.sencly_outpost.shield").withStyle(ChatFormatting.GRAY));
            }
        }
    }
}
