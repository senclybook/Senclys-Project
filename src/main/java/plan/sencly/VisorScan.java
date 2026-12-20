package plan.sencly;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** An equipped visor surveys loaded factory deposits, not ordinary ore blocks. */
final class VisorScan {
    static final int MAX_HITS = 5;
    private static final TagKey<Item> VISOR_HOSTS = TagKey.create(Registries.ITEM,ResourceLocation.parse("sencly:visor_hosts"));

    /** Both sides check the actual loadout. A sealed helmet can relay a carried visor. */
    static FieldKit.Visor equipped(Player player) {
        var head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.getItem() instanceof FieldKit.Visor worn) return worn;
        if (!head.is(VISOR_HOSTS)) return null;
        FieldKit.Visor best = player.getOffhandItem().getItem() instanceof FieldKit.Visor v ? v : null;
        for (var stack : player.getInventory().items) {
            if (stack.getItem() instanceof FieldKit.Visor visor && (best == null || visor.radius > best.radius))
                best = visor;
        }
        return best;
    }

    private static final Map<ServerPlayer,Long> NEXT = new WeakHashMap<>();
    static volatile Result latest;

    record Request(int sequence) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("sencly","visor_request"));
        static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
            (b,r) -> b.writeInt(r.sequence), b -> new Request(b.readInt()));
        @Override public Type<Request> type() { return TYPE; }
    }

    record Hit(String kind, BlockPos pos, int remaining) {}

    record Result(int sequence, ResourceLocation dimension, BlockPos origin, int radius, List<Hit> hits)
            implements CustomPacketPayload {
        static final Type<Result> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("sencly","visor_result"));
        static final StreamCodec<RegistryFriendlyByteBuf,Result> CODEC = StreamCodec.ofMember(Result::write,Result::read);
        @Override public Type<Result> type() { return TYPE; }
        Result {
            if (hits.size() > MAX_HITS) throw new IllegalArgumentException("Too many visor hits");
            hits = List.copyOf(hits);
        }
        private void write(RegistryFriendlyByteBuf b) {
            b.writeInt(sequence);
            b.writeResourceLocation(dimension);
            b.writeBlockPos(origin);
            b.writeVarInt(radius);
            b.writeByte(hits.size());
            for (var hit : hits) {
                b.writeUtf(hit.kind,16);
                b.writeBlockPos(hit.pos);
                b.writeVarInt(hit.remaining);
            }
        }
        private static Result read(RegistryFriendlyByteBuf b) {
            int sequence = b.readInt();
            var dimension = b.readResourceLocation();
            var origin = b.readBlockPos();
            int radius = b.readVarInt();
            int count = b.readUnsignedByte();
            if (count > MAX_HITS) throw new IllegalArgumentException("Too many visor hits");
            List<Hit> hits = new ArrayList<>(count);
            for (int i=0; i<count; i++) hits.add(new Hit(b.readUtf(16), b.readBlockPos(), b.readVarInt()));
            return new Result(sequence,dimension,origin,radius,hits);
        }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        // Default NeoForge handlers run on the game thread. Never touch chunks on Netty.
        var registrar = event.registrar("2");
        registrar.playToServer(Request.TYPE,Request.CODEC,(request,ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            Result result = scan(player,request.sequence());
            if (result != null) PacketDistributor.sendToPlayer(player,result);
        });
        registrar.playToClient(Result.TYPE,Result.CODEC,(result,ctx) -> latest = result);
    }

    static void request(int sequence) {
        latest = null;
        PacketDistributor.sendToServer(new Request(sequence));
    }

    static Result scan(ServerPlayer player,int sequence) {
        if (!player.isAlive() || player.isSpectator()) return null;
        var visor = equipped(player);
        if (visor == null) return null;
        var level = player.serverLevel();
        long now = level.getGameTime();
        if (now < NEXT.getOrDefault(player,Long.MIN_VALUE)) return null;
        NEXT.put(player,now+20);
        var origin = player.blockPosition();
        int ox = origin.getX(), oz = origin.getZ(), radius = visor.radius;
        var rules = Production.get(level);
        Map<String,Hit> best = new HashMap<>();
        var nearest = Comparator.comparingDouble((Hit h) -> h.pos.distSqr(origin)).thenComparing(Hit::pos);
        // At most 13x13 nonblocking chunk lookups. Include saved, not yet unpacked cells.
        for (int cx=(ox-radius)>>4; cx<=(ox+radius)>>4; cx++) {
            for (int cz=(oz-radius)>>4; cz<=(oz+radius)>>4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx,cz);
                if (chunk == null) continue;
                for (var pos : chunk.getBlockEntitiesPos()) {
                    int x = pos.getX()-ox, z = pos.getZ()-oz;
                    if (x*x+z*z > radius*radius || !level.getWorldBorder().isWithinBounds(pos)) continue;
                    if (!(chunk.getBlockState(pos).getBlock() instanceof Industry.Deposit deposit)) continue;
                    if (!(chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK) instanceof OreCell cell)
                        || cell.isRemoved()) continue;
                    int left = cell.left(rules,now);
                    if (left <= 0) continue;
                    String kind;
                    if (deposit == Industry.IRON.get()) kind = "iron";
                    else if (deposit == Industry.COPPER.get()) kind = "copper";
                    else if (deposit == Industry.COAL.get()) kind = "coal";
                    else if (deposit == Industry.REDSTONE.get()) kind = "redstone";
                    else if (deposit == Industry.TITANIUM.get()) kind = "titanium";
                    else continue;
                    var hit = new Hit(kind,pos.immutable(),left);
                    var previous = best.get(kind);
                    if (previous == null || nearest.compare(hit,previous)<0) best.put(kind,hit);
                }
            }
        }
        plan.sencly.research.Research.record(level,plan.sencly.research.Research.teamId(player),"visor_scan");
        if(!best.isEmpty())plan.sencly.research.Research.record(level,plan.sencly.research.Research.teamId(player),"mineral_scan");
        return new Result(sequence,level.dimension().location(),origin,radius,
            best.values().stream().sorted(nearest).toList());
    }
}
