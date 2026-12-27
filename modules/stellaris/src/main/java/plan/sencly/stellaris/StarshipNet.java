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
import plan.sencly.OrbitView;
import plan.sencly.WorldAtlas;
import plan.sencly.SectorAtlas;
import java.util.*;
import net.minecraft.server.MinecraftServer;

/**
 * Flight control input and the persistent navigation chart.
 */
@EventBusSubscriber(modid = "sencly_stellaris")
public final class StarshipNet {
    private StarshipNet() {}

    public static final byte ACTION_MINING_LASER = 1;
    public static final byte ACTION_WARP_JUMP = 2;

    static volatile long clientSeed = 0L;
    static volatile String clientFirstLabel = "";
    static volatile List<StarspaceMath.Body> clientBodies = List.of();

    static void resetClient() {
        FlightChart.instruments=null;
        clientSeed = 0L;
        WorldAtlas.resetClient();
        clientFirstLabel = "";
        OrbitView.clear();
        clientBodies = List.of();
    }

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

    public record StarshipAction(int entityId, byte action) implements CustomPacketPayload {
        public static final Type<StarshipAction> TYPE = new Type<>(ResourceLocation.parse("sencly_stellaris:starship_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StarshipAction> CODEC = StreamCodec.of(
            (b, a) -> { b.writeVarInt(a.entityId); b.writeByte(a.action); },
            b -> new StarshipAction(b.readVarInt(), b.readByte())
        );

        @Override public Type<StarshipAction> type() { return TYPE; }
    }

    // A relocation can untrack and re-create even the same ship. Address the pilot directly
    // before the tracking change so neither F5 state nor audio depends on a stale entity ID.
    private record Transit(boolean continuing, boolean sound) implements CustomPacketPayload {
        static final Type<Transit> TYPE = new Type<>(ResourceLocation.parse("sencly_stellaris:pilot_transit"));
        static final StreamCodec<RegistryFriendlyByteBuf, Transit> CODEC = StreamCodec.of(
                (b, message) -> { b.writeBoolean(message.continuing()); b.writeBoolean(message.sound()); },
                b -> new Transit(b.readBoolean(), b.readBoolean()));
        @Override public Type<Transit> type() { return TYPE; }
    }

    static void transit(ServerPlayer pilot, boolean sound) {
        PacketDistributor.sendToPlayer(pilot, new Transit(true, sound));
    }

    static void finishTransit(ServerPlayer pilot) {
        if (pilot.connection != null && !pilot.hasDisconnected())
            PacketDistributor.sendToPlayer(pilot, new Transit(false, false));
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
        var reg = event.registrar("6");
        FlightChart.register(reg);
        reg.playToClient(Transit.TYPE, Transit.CODEC, (msg, ctx) ->
                ctx.enqueueWork(() -> StarshipClient.GameEvents.transit(msg.continuing(), msg.sound())));
        reg.playToServer(ControlInput.TYPE, ControlInput.CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (sp.getVehicle() instanceof StarshipEntity ship && ship.getId() == msg.entityId()) {
                ship.applyPilotInput(msg.forward(), msg.strafe(), msg.vertical(), msg.pulse(), msg.yaw(), msg.pitch());
            }
        }));
        reg.playToServer(StarshipAction.TYPE, StarshipAction.CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (sp.getVehicle() instanceof StarshipEntity ship && ship.getId() == msg.entityId()) {
                if (msg.action() == ACTION_MINING_LASER) ship.fireMiningLaser(sp);
                else if (msg.action() == ACTION_WARP_JUMP) ship.hyperdriveWarp(sp);
            }
        }));
        reg.playToClient(SystemSync.TYPE, SystemSync.CODEC, (msg, ctx) -> {
            FlightChart.instruments=null;
            clientSeed = msg.seed();
            clientFirstLabel = msg.firstLabel();
            if(msg.firstLabel().isEmpty())WorldAtlas.resetClient();
            else WorldAtlas.syncClient(msg.seed());
            clientBodies = bodiesFromSync(msg);
        });
    }

    public static void syncPlayer(ServerPlayer player) {
        var seed = GalaxyData.usableFlightSeed(player.server);
        if (seed.isEmpty()) {
            // Empty label is never emitted for a real body.
            PacketDistributor.sendToPlayer(player, new SystemSync(0L, ""));
            return;
        }
        String firstLabel=WorldAtlas.bind(player.server,seed.getAsLong()).slot(1).code();
        PacketDistributor.sendToPlayer(player, new SystemSync(seed.getAsLong(), firstLabel));
        if(player.getVehicle() instanceof StarshipEntity)FlightChart.updateInstruments(player);
    }

    static List<StarspaceMath.Body> bodiesFromSync(SystemSync sync) {
        return sync.firstLabel().isEmpty() ? List.of() : StarspaceMath.layout(sync.seed(), sync.firstLabel());
    }

    private static final Map<MinecraftServer,List<StarspaceMath.Body>> BODIES=new WeakHashMap<>();
    public static List<StarspaceMath.Body> serverBodies(MinecraftServer server) {
        var bodies=BODIES.get(server);
        if(bodies!=null)return bodies;
        var seed=GalaxyData.usableFlightSeed(server);
        if(seed.isEmpty())return List.of();
        var result=StarspaceMath.layout(WorldAtlas.bind(server,seed.getAsLong()));
        BODIES.put(server,result);return result;
    }
}
