package plan.sencly.outpost;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class SentryJade implements IWailaPlugin {
    @Override public void register(IWailaCommonRegistration registry) {
        registry.registerBlockDataProvider(Status.INSTANCE,ArcSentry.Battery.class);
    }
    @Override public void registerClient(IWailaClientRegistration registry) {
        registry.registerBlockComponent(Status.INSTANCE,ArcSentry.Mount.class);
    }

    private enum Status implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() { return ResourceLocation.parse("sencly_outpost:arc_sentry"); }
        @Override public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor target) {
            if(target.getBlockEntity() instanceof ArcSentry.Battery be){
                data.putString("Mode",be.stateKey());data.putBoolean("Lens",be.focused());
                data.putInt("Rounds",be.rounds());data.putInt("Power",be.getEnergyStored());
            }
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor target, IPluginConfig config) {
            var data=target.getServerData();
            if(data.contains("Mode"))tip.add(ArcSentry.Battery.status(data.getBoolean("Lens"),data.getString("Mode"),
                data.getInt("Rounds"),data.getInt("Power")).copy().withStyle(ChatFormatting.AQUA));
            tip.add(Component.translatable("tip.sencly_outpost.control").withStyle(ChatFormatting.GRAY));
        }
    }
}
