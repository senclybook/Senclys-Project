package plan.sencly;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.research.Research;

/**
 * Lightweight per-team 60-second rolling factory telemetry (items/min, per-dimension grid power, station alerts).
 * Purely observational — never modifies simulation state.
 */
@EventBusSubscriber(modid = "sencly")
public final class FactoryTelemetry {
    private FactoryTelemetry() {}
    static final int WINDOW_SECONDS = 60;
    private static final int MAX_ITEMS = 36, MAX_DIMS = 12, MAX_ALERTS = 32;

    static volatile Snapshot latest;

    private static final class Counter {
        final int[] produced = new int[WINDOW_SECONDS];
        final int[] consumed = new int[WINDOW_SECONDS];
        final long[] stamped = new long[WINDOW_SECONDS];

        void add(long sec, int prod, int cons) {
            int slot = (int) Math.floorMod(sec, WINDOW_SECONDS);
            if (stamped[slot] != sec) {
                stamped[slot] = sec;
                produced[slot] = 0;
                consumed[slot] = 0;
            }
            produced[slot] += prod;
            consumed[slot] += cons;
        }

        int totalProduced(long nowSec) {
            int sum = 0;
            for (int i = 0; i < WINDOW_SECONDS; i++) if (nowSec - stamped[i] < WINDOW_SECONDS) sum += produced[i];
            return sum;
        }

        int totalConsumed(long nowSec) {
            int sum = 0;
            for (int i = 0; i < WINDOW_SECONDS; i++) if (nowSec - stamped[i] < WINDOW_SECONDS) sum += consumed[i];
            return sum;
        }
    }

    private static final class PowerWindow {
        long currentSec = Long.MIN_VALUE;
        long genAccum, delivAccum;
        int lastGenPerTick, lastDelivPerTick;

        void record(long sec, int gen, int deliv) {
            if (sec != currentSec) {
                if (currentSec != Long.MIN_VALUE && sec - currentSec <= 3) {
                    lastGenPerTick = (int) Math.min(Integer.MAX_VALUE, genAccum / 20L);
                    lastDelivPerTick = (int) Math.min(Integer.MAX_VALUE, delivAccum / 20L);
                } else {
                    lastGenPerTick = 0;
                    lastDelivPerTick = 0;
                }
                currentSec = sec;
                genAccum = 0;
                delivAccum = 0;
            }
            genAccum += Math.max(0, gen);
            delivAccum += Math.max(0, deliv);
        }

        int genPerTick(long nowSec) {
            if (nowSec - currentSec > 3) return 0;
            int live = (int) Math.min(Integer.MAX_VALUE, genAccum / 20L);
            return Math.max(lastGenPerTick, live);
        }

        int delivPerTick(long nowSec) {
            if (nowSec - currentSec > 3) return 0;
            int live = (int) Math.min(Integer.MAX_VALUE, delivAccum / 20L);
            return Math.max(lastDelivPerTick, live);
        }
    }

    private record StationEntry(String dim, BlockPos pos, boolean interstellar, String status, int energyPct, long seenSec) {}

    private static final class TeamBoard {
        final Map<String, Counter> items = new HashMap<>();
        final Map<String, PowerWindow> dims = new HashMap<>();
        final Map<String, StationEntry> stations = new HashMap<>();
    }

    private static final Map<UUID, TeamBoard> BOARDS = new ConcurrentHashMap<>();

    public static void produced(ServerLevel level, UUID team, Item item, int amount) {
        if (level == null || team == null || item == null || item == Items.AIR || amount <= 0) return;
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        long sec = level.getServer().overworld().getGameTime() / 20L;
        BOARDS.computeIfAbsent(team, k -> new TeamBoard())
            .items.computeIfAbsent(id, k -> new Counter()).add(sec, amount, 0);
    }

    public static void consumed(ServerLevel level, UUID team, Item item, int amount) {
        if (level == null || team == null || item == null || item == Items.AIR || amount <= 0) return;
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        long sec = level.getServer().overworld().getGameTime() / 20L;
        BOARDS.computeIfAbsent(team, k -> new TeamBoard())
            .items.computeIfAbsent(id, k -> new Counter()).add(sec, 0, amount);
    }

    public static void power(ServerLevel level, UUID team, int generated, int delivered) {
        if (level == null || team == null || (generated <= 0 && delivered <= 0)) return;
        String dim = level.dimension().location().toString();
        long sec = level.getServer().overworld().getGameTime() / 20L;
        BOARDS.computeIfAbsent(team, k -> new TeamBoard())
            .dims.computeIfAbsent(dim, k -> new PowerWindow()).record(sec, generated, delivered);
    }

    public static void station(ServerLevel level, UUID team, BlockPos pos, boolean interstellar, String status, int energyPct) {
        if (level == null || team == null) return;
        String dim = level.dimension().location().toString();
        long sec = level.getServer().overworld().getGameTime() / 20L;
        String key = dim + "@" + pos.asLong();
        BOARDS.computeIfAbsent(team, k -> new TeamBoard())
            .stations.put(key, new StationEntry(dim, pos.immutable(), interstellar, status, Math.clamp(energyPct, 0, 100), sec));
    }

    public static void clearAll() { BOARDS.clear(); }

    public record ItemRow(String itemId, int producedPerMin, int consumedPerMin) {}
    public record PowerRow(String dimension, int genPerTick, int deliveredPerTick) {}
    public record AlertRow(String dimension, BlockPos pos, boolean interstellar, String status, int energyPct) {}

    public record Request(boolean open) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(ResourceLocation.parse("sencly:telemetry_req"));
        static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
            (b, r) -> b.writeBoolean(r.open), b -> new Request(b.readBoolean()));
        @Override public Type<Request> type() { return TYPE; }
    }

    public record Snapshot(boolean open, String teamName, List<ItemRow> items, List<PowerRow> power, List<AlertRow> alerts)
            implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(ResourceLocation.parse("sencly:telemetry_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = StreamCodec.ofMember(Snapshot::write, Snapshot::read);
        @Override public Type<Snapshot> type() { return TYPE; }

        private void write(RegistryFriendlyByteBuf b) {
            b.writeBoolean(open);
            b.writeUtf(teamName, 64);
            b.writeVarInt(items.size());
            for (var r : items) {
                b.writeUtf(r.itemId, 128);
                b.writeVarInt(r.producedPerMin);
                b.writeVarInt(r.consumedPerMin);
            }
            b.writeVarInt(power.size());
            for (var p : power) {
                b.writeUtf(p.dimension, 128);
                b.writeVarInt(p.genPerTick);
                b.writeVarInt(p.deliveredPerTick);
            }
            b.writeVarInt(alerts.size());
            for (var a : alerts) {
                b.writeUtf(a.dimension, 128);
                b.writeBlockPos(a.pos);
                b.writeBoolean(a.interstellar);
                b.writeUtf(a.status, 32);
                b.writeByte(a.energyPct);
            }
        }

        private static Snapshot read(RegistryFriendlyByteBuf b) {
            boolean open = b.readBoolean();
            String teamName = b.readUtf(64);
            int nItems = Math.min(b.readVarInt(), MAX_ITEMS);
            var items = new ArrayList<ItemRow>(nItems);
            for (int i = 0; i < nItems; i++) items.add(new ItemRow(b.readUtf(128), b.readVarInt(), b.readVarInt()));
            int nPower = Math.min(b.readVarInt(), MAX_DIMS);
            var power = new ArrayList<PowerRow>(nPower);
            for (int i = 0; i < nPower; i++) power.add(new PowerRow(b.readUtf(128), b.readVarInt(), b.readVarInt()));
            int nAlerts = Math.min(b.readVarInt(), MAX_ALERTS);
            var alerts = new ArrayList<AlertRow>(nAlerts);
            for (int i = 0; i < nAlerts; i++) {
                alerts.add(new AlertRow(b.readUtf(128), b.readBlockPos(), b.readBoolean(), b.readUtf(32), b.readUnsignedByte()));
            }
            return new Snapshot(open, teamName, List.copyOf(items), List.copyOf(power), List.copyOf(alerts));
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var reg = event.registrar("1");
        reg.playToClient(Snapshot.TYPE, Snapshot.CODEC, (snap, ctx) -> latest = snap);
        reg.playToServer(Request.TYPE, Request.CODEC, (req, ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer sp) || !sp.isAlive() || sp.isSpectator()) return;
            send(sp, req.open);
        });
    }

    public static void send(ServerPlayer p, boolean open) {
        UUID team = Research.teamId(p);
        String name = team == null ? "" : Research.teamName(p);
        if (team != null && open) Research.record(p.serverLevel(), team, "telemetry_opened");
        long nowSec = p.serverLevel().getServer().overworld().getGameTime() / 20L;
        var board = team == null ? null : BOARDS.get(team);
        var items = new ArrayList<ItemRow>();
        var power = new ArrayList<PowerRow>();
        var alerts = new ArrayList<AlertRow>();
        if (board != null) {
            for (var e : board.items.entrySet()) {
                int prod = e.getValue().totalProduced(nowSec);
                int cons = e.getValue().totalConsumed(nowSec);
                if (prod > 0 || cons > 0) items.add(new ItemRow(e.getKey(), prod, cons));
            }
            items.sort(Comparator.comparingInt((ItemRow r) -> r.producedPerMin + r.consumedPerMin).reversed());
            if (items.size() > MAX_ITEMS) items = new ArrayList<>(items.subList(0, MAX_ITEMS));

            for (var e : board.dims.entrySet()) {
                int gen = e.getValue().genPerTick(nowSec);
                int deliv = e.getValue().delivPerTick(nowSec);
                if (gen > 0 || deliv > 0) power.add(new PowerRow(e.getKey(), gen, deliv));
            }
            power.sort(Comparator.comparingInt(PowerRow::genPerTick).reversed());
            if (power.size() > MAX_DIMS) power = new ArrayList<>(power.subList(0, MAX_DIMS));

            board.stations.values().removeIf(s -> nowSec - s.seenSec > 8);
            for (var s : board.stations.values()) {
                alerts.add(new AlertRow(s.dim, s.pos, s.interstellar, s.status, s.energyPct));
            }
            alerts.sort(Comparator.comparingInt((AlertRow a) -> alertSeverity(a.status)).reversed()
                .thenComparing(AlertRow::dimension));
            if (alerts.size() > MAX_ALERTS) alerts = new ArrayList<>(alerts.subList(0, MAX_ALERTS));
        }
        PacketDistributor.sendToPlayer(p, new Snapshot(open, name, items, power, alerts));
    }

    private static int alertSeverity(String status) {
        return switch (status) {
            case "low_power" -> 3;
            case "full" -> 2;
            case "stalled" -> 1;
            default -> 0;
        };
    }
}
