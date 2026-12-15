package plan.sencly.stellaris;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Network channel for NMS-style starship flight controls (C2S) and deterministic 3D star-system layout sync (S2C).
 */
@EventBusSubscriber(modid = "sencly_stellaris")
public final class StarshipNet {
    private StarshipNet() {}

    static volatile long clientSeed = 0L;
    static volatile String clientFirstLabel = "绯砂星";
    static volatile List<StarspaceMath.Body> clientBodies = StarspaceMath.layout(0L, "绯砂星");

    public record ControlInput(
        int entityId,
        byte forward,
        byte strafe,
        byte vertical,
        boolean pulse,
        float yaw,
        float pitch
    ) implements CustomPacketPayload {
        public static final Type<ControlInput> TYPE = new Type<>(ResourceLocation.parse("sencly_stellaris:starship_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlInput> CODEC =
            StreamCodec.ofMember(ControlInput::write, ControlInput::read);

        @Override public Type<ControlInput> type() { return TYPE; }

        private void write(RegistryFriendlyByteBuf b) {
            b.writeVarInt(entityId);
            b.writeByte(forward);
            b.writeByte(strafe);
            b.writeByte(vertical);
            b.writeBoolean(pulse);
            b.writeFloat(yaw);
            b.writeFloat(pitch);
        }

        private static ControlInput read(RegistryFriendlyByteBuf b) {
            return new ControlInput(
                b.readVarInt(), b.readByte(), b.readByte(), b.readByte(),
                b.readBoolean(), b.readFloat(), b.readFloat()
            );
        }
    }

    public record SystemSync(long seed, String firstLabel) implements CustomPacketPayload {
        public static final Type<SystemSync> TYPE = new Type<>(ResourceLocation.parse("sencly_stellaris:star_system_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SystemSync> CODEC =
            StreamCodec.ofMember(SystemSync::write, SystemSync::read);

        @Override public Type<SystemSync> type() { return TYPE; }

        private void write(RegistryFriendlyByteBuf b) {
            b.writeLong(seed);
            b.writeUtf(firstLabel, 48);
        }

        private static SystemSync read(RegistryFriendlyByteBuf b) {
            return new SystemSync(b.readLong(), b.readUtf(48));
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var reg = event.registrar("1");
        reg.playToServer(ControlInput.TYPE, ControlInput.CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (sp.getVehicle() instanceof StarshipEntity ship && ship.getId() == msg.entityId()) {
                ship.applyPilotInput(msg.forward(), msg.strafe(), msg.vertical(), msg.pulse(), msg.yaw(), msg.pitch());
            }
        }));
        reg.playToClient(SystemSync.TYPE, SystemSync.CODEC, (msg, ctx) -> {
            clientSeed = msg.seed();
            clientFirstLabel = msg.firstLabel();
            clientBodies = StarspaceMath.layout(msg.seed(), msg.firstLabel());
        });
    }

    public static void syncPlayer(ServerPlayer player) {
        long seed = player.server.overworld().getSeed();
        String firstLabel = "绯砂星";
        try {
            var plan = GalaxyData.lookup(player.server, false).orElse(null);
            if (plan != null && plan.bodies().size() > 1) {
                firstLabel = plan.bodies().get(1).label();
            }
        } catch (IllegalStateException ignored) {}
        PacketDistributor.sendToPlayer(player, new SystemSync(seed, firstLabel));
    }

    public static List<StarspaceMath.Body> serverBodies(net.minecraft.server.MinecraftServer server) {
        long seed = server.overworld().getSeed();
        String firstLabel = "绯砂星";
        try {
            var plan = GalaxyData.lookup(server, false).orElse(null);
            if (plan != null && plan.bodies().size() > 1) {
                firstLabel = plan.bodies().get(1).label();
            }
        } catch (IllegalStateException ignored) {}
        return StarspaceMath.layout(seed, firstLabel);
    }
}
