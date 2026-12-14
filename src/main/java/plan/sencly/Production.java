/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.RegistryFriendlyByteBuf
 *  net.minecraft.network.codec.StreamCodec
 *  net.minecraft.network.protocol.PacketFlow
 *  net.minecraft.network.protocol.common.custom.CustomPacketPayload
 *  net.minecraft.network.protocol.common.custom.CustomPacketPayload$Type
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.Level
 *  net.neoforged.neoforge.network.PacketDistributor
 *  net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent
 */
package plan.sencly;

import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.Route;
import plan.sencly.Sencly;

record Production(int capacity, int period, boolean infinite, boolean fuel, boolean renew) implements CustomPacketPayload
{
    static final Production STANDARD = new Production(10000, 20, false, false, false);
    static final Production FREE = new Production(10000, 20, true, false, false);
    static final Production HARD = new Production(2500, 20, false, true, false);
    static final int MAX_ORE = 999999999;
    static volatile Production client = STANDARD;
    static final CustomPacketPayload.Type<Production> TYPE = new CustomPacketPayload.Type(ResourceLocation.fromNamespaceAndPath((String)"sencly", (String)"production"));
    static final StreamCodec<RegistryFriendlyByteBuf, Production> CODEC = StreamCodec.ofMember(Production::write, registryFriendlyByteBuf -> new Production(registryFriendlyByteBuf.readInt(), registryFriendlyByteBuf.readInt(), registryFriendlyByteBuf.readBoolean(), registryFriendlyByteBuf.readBoolean(), registryFriendlyByteBuf.readBoolean()));

    private void write(RegistryFriendlyByteBuf registryFriendlyByteBuf) {
        registryFriendlyByteBuf.writeInt(this.capacity);
        registryFriendlyByteBuf.writeInt(this.period);
        registryFriendlyByteBuf.writeBoolean(this.infinite);
        registryFriendlyByteBuf.writeBoolean(this.fuel);
        registryFriendlyByteBuf.writeBoolean(this.renew);
    }

    public CustomPacketPayload.Type<Production> type() {
        return TYPE;
    }

    boolean valid() {
        return this.capacity > 0 && this.capacity <= 999999999 && (this.period == 40 || this.period == 20 || this.period == 10 || this.period == 5);
    }

    String speed() {
        return this.period == 40 ? "0.5" : String.valueOf(20 / this.period);
    }

    String amount() {
        return this.infinite ? "\u65e0\u9650" : Production.number(this.capacity);
    }

    static String number(int n) {
        return String.format(Locale.ROOT, "%,d", n);
    }

    static Production get(Level level) {
        return level.isClientSide ? client : Route.get((ServerLevel)level.getServer().overworld()).production;
    }

    static void register(RegisterPayloadHandlersEvent registerPayloadHandlersEvent) {
        registerPayloadHandlersEvent.registrar("2").playBidirectional(TYPE, CODEC, (production, iPayloadContext) -> {
            if (!production.valid()) {
                return;
            }
            if (iPayloadContext.flow() == PacketFlow.CLIENTBOUND) {
                client = production;
                return;
            }
            Object object = iPayloadContext.player();
            if (!(object instanceof ServerPlayer)) {
                return;
            }
            ServerPlayer serverPlayer = (ServerPlayer)object;
            if (!serverPlayer.server.isSingleplayerOwner(serverPlayer.getGameProfile()) && !serverPlayer.hasPermissions(2)) {
                Sencly.tell(serverPlayer, "\u53ea\u6709\u5b58\u6863\u521b\u5efa\u8005\u6216\u670d\u52a1\u5668\u7ba1\u7406\u5458\u80fd\u66f4\u6539\u91c7\u8fd0\u8bbe\u7f6e\u3002");
                PacketDistributor.sendToPlayer((ServerPlayer)serverPlayer, (CustomPacketPayload)Production.get(serverPlayer.level()), (CustomPacketPayload[])new CustomPacketPayload[0]);
                return;
            }
            object = Route.get(serverPlayer.server.overworld());
            object.production = production;
            object.setDirty();
            PacketDistributor.sendToAllPlayers((CustomPacketPayload)production, (CustomPacketPayload[])new CustomPacketPayload[0]);
            Sencly.tell(serverPlayer, "\u5df2\u4fdd\u5b58 \u00b7 \u6bcf\u683c " + production.amount() + " \u00b7 \u77ff\u673a " + production.speed() + " \u4efd/\u79d2 \u00b7 " + (production.fuel ? "\u6d88\u8017\u7164\u70ad" : "\u514d\u71c3\u6599"));
        });
    }

    void save(CompoundTag compoundTag) {
        compoundTag.putInt("capacity", this.capacity);
        compoundTag.putInt("period", this.period);
        compoundTag.putBoolean("unlimited", this.infinite);
        compoundTag.putBoolean("needsFuel", this.fuel);
        compoundTag.putBoolean("renew", this.renew);
    }

    static Production load(CompoundTag compoundTag) {
        Production production = new Production(compoundTag.getInt("capacity"), compoundTag.getInt("period"), compoundTag.getBoolean("unlimited"), compoundTag.getBoolean("needsFuel"), compoundTag.getBoolean("renew"));
        return production.valid() ? production : STANDARD;
    }
}

