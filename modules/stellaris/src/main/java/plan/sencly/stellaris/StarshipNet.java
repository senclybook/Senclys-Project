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
import plan.sencly.DysonSwarm;
import plan.sencly.WorldAtlas;
import plan.sencly.SectorAtlas;
import java.util.*;
import net.minecraft.server.MinecraftServer;

/**
 * Network channel for NMS-style starship flight/laser/warp controls (C2S) and 3D star-system + Dyson Ring sync (S2C).
 */
@EventBusSubscriber(modid = "sencly_stellaris")
public final class StarshipNet {
    private StarshipNet() {}

    public static final byte ACTION_MINING_LASER = 1;
    public static final byte ACTION_WARP_JUMP = 2;

    static volatile long clientSeed = 0L;
    static volatile String clientFirstLabel = "";
    static volatile int clientDysonSails = 0;
    static volatile int clientDysonNodes = 0;
    static volatile List<StarspaceMath.Body> clientBodies = List.of();

    static void resetClient() {
        clientSeed = 0L;
        WorldAtlas.resetClient();
        clientFirstLabel = "";
        clientDysonSails = 0;
        clientDysonNodes = 0;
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

    public record SystemSync(long seed, String firstLabel, int dysonSails, int dysonNodes) implements CustomPacketPayload {
        public static final Type<SystemSync> TYPE = new Type<>(ResourceLocation.parse("sencly_stellaris:star_system_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SystemSync> CODEC =
            StreamCodec.ofMember(SystemSync::write, SystemSync::read);

        public SystemSync(long seed, String firstLabel, int dysonSails) {
            this(seed, firstLabel, dysonSails, 0);
        }

        @Override public Type<SystemSync> type() { return TYPE; }

        private void write(RegistryFriendlyByteBuf b) {
            b.writeLong(seed);
            b.writeUtf(firstLabel, 48);
            b.writeVarInt(dysonSails);
            b.writeVarInt(dysonNodes);
        }

        private static SystemSync read(RegistryFriendlyByteBuf b) {
            return new SystemSync(b.readLong(), b.readUtf(48), b.readVarInt(), b.readVarInt());
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var reg = event.registrar("4");
        FlightChart.register(reg);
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
            clientSeed = msg.seed();
            clientFirstLabel = msg.firstLabel();
            clientDysonSails = Math.max(0, msg.dysonSails());
            clientDysonNodes = Math.max(0, msg.dysonNodes());
            if(msg.firstLabel().isEmpty())WorldAtlas.resetClient();
            else WorldAtlas.syncClient(msg.seed());
            clientBodies = bodiesFromSync(msg);
        });
    }

    public static void syncPlayer(ServerPlayer player) {
        var seed = GalaxyData.usableFlightSeed(player.server);
        if (seed.isEmpty()) {
            // Empty label is never emitted for a real body.
            PacketDistributor.sendToPlayer(player, new SystemSync(0L, "", 0, 0));
            return;
        }
        String firstLabel=WorldAtlas.bind(player.server,seed.getAsLong()).slot(1).code();
        int sails = DysonSwarm.getActiveSails(player.server);
        int nodes = DysonSwarm.getActiveNodes(player.server);
        PacketDistributor.sendToPlayer(player, new SystemSync(seed.getAsLong(), firstLabel, sails, nodes));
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
