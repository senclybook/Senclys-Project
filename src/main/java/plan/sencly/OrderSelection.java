package plan.sencly;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The machine in the current server menu resolves the recipe and authorizes the change. */
record OrderSelection(int menu,ResourceLocation id) implements CustomPacketPayload {
    static final Type<OrderSelection> TYPE=new Type<>(ResourceLocation.parse("sencly:select_order"));
    static final StreamCodec<RegistryFriendlyByteBuf,OrderSelection> CODEC=StreamCodec.composite(
        ByteBufCodecs.VAR_INT,OrderSelection::menu,
        ResourceLocation.STREAM_CODEC,OrderSelection::id,OrderSelection::new);
    @Override public Type<OrderSelection> type(){return TYPE;}

    static void register(RegisterPayloadHandlersEvent event){
        event.registrar("1").playToServer(TYPE,CODEC,(request,ctx)->{
            if(ctx.player() instanceof ServerPlayer player)ctx.enqueueWork(()->{
                if(!request.apply(player))
                    player.displayClientMessage(Component.translatable("plant.sencly.order_rejected"),true);
            });
        });
    }

    boolean apply(ServerPlayer player){
        var open=player.containerMenu;
        if(open.containerId!=menu||!player.isAlive()||player.isSpectator()||!player.mayBuild())return false;
        if(open instanceof PlantMenu panel&&panel.stock instanceof ProcessPlant plant)
            return panel.stillValid(player)&&plant.work.pin(player,id);
        return open instanceof WorksMenu works&&works.stillValid(player)&&works.pin(player,id);
    }
}
