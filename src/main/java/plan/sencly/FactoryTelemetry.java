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
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.research.Research;

/**
 * Lightweight per-team 60-second rolling factory telemetry (items/min, per-dimension grid power, station alerts).
 * Purely observational — never modifies simulation state.
 */
@EventBusSubscriber(modid = "sencly")
public final class FactoryTelemetry {
    private FactoryTelemetry() {}
    public static final int WINDOW_SECONDS = SteadyWindow.SECONDS;
    private static final String ACID = "sencly:sulfuric_solution";
    /** Targets are net items per game minute, except industrial acid (mB/min). */
    public static final Map<String, Integer> TARGETS = Map.of(
        "create:iron_sheet", 60, "sencly:copper_wire", 120,
        ACID, 6000, "sencly:refined_fuel", 30,
        "sencly:power_data", 60, "sencly:material_data", 48, "sencly:fabrication_data", 24);
    private static final int MAX_ITEMS = 512, MAX_DIMS = 12, MAX_ALERTS = 32;
    static final int HISTORY_CAPACITY = 36;

    static volatile Snapshot latest;

    record ItemTrend(int[] produced, int[] consumed) {
        int length() { return produced.length; }
    }

    record PowerTrend(long[] gen, long[] delivered) {
        int length() { return gen.length; }
    }

    private static final class ItemSeries {
        final int[] prod = new int[HISTORY_CAPACITY];
        final int[] cons = new int[HISTORY_CAPACITY];
        int head, count;
        long lastSeenSeq;

        void push(int p, int c, long seq) {
            prod[head] = p;
            cons[head] = c;
            head = (head + 1) % HISTORY_CAPACITY;
            if (count < HISTORY_CAPACITY) count++;
            lastSeenSeq = seq;
        }

        ItemTrend snapshot() {
            int n = count;
            int[] outP = new int[n];
            int[] outC = new int[n];
            int start = (head - n + HISTORY_CAPACITY) % HISTORY_CAPACITY;
            for (int i = 0; i < n; i++) {
                int idx = (start + i) % HISTORY_CAPACITY;
                outP[i] = prod[idx];
                outC[i] = cons[idx];
            }
            return new ItemTrend(outP, outC);
        }
    }

    private static final class PowerSeries {
        final long[] gen = new long[HISTORY_CAPACITY];
        final long[] deliv = new long[HISTORY_CAPACITY];
        int head, count;
        long lastSeenSeq;

        void push(long g, long d, long seq) {
            gen[head] = g;
            deliv[head] = d;
            head = (head + 1) % HISTORY_CAPACITY;
            if (count < HISTORY_CAPACITY) count++;
            lastSeenSeq = seq;
        }

        void clear() {
            head = 0;
            count = 0;
            lastSeenSeq = 0;
        }

        PowerTrend snapshot() {
            int n = count;
            long[] outG = new long[n];
            long[] outD = new long[n];
            int start = (head - n + HISTORY_CAPACITY) % HISTORY_CAPACITY;
            for (int i = 0; i < n; i++) {
                int idx = (start + i) % HISTORY_CAPACITY;
                outG[i] = gen[idx];
                outD[i] = deliv[idx];
            }
            return new PowerTrend(outG, outD);
        }
    }

    private static final Object HISTORY_LOCK = new Object();
    private static String historyTeam = "";
    private static long historySeq = 0;
    private static final Map<String, ItemSeries> ITEM_HISTORY = new HashMap<>();
    private static final PowerSeries GRID_POWER_HISTORY = new PowerSeries();
    private static final Map<String, PowerSeries> DIM_POWER_HISTORY = new HashMap<>();

    static void recordClientSnapshot(Snapshot snap) {
        if (snap == null) return;
        synchronized (HISTORY_LOCK) {
            String team = snap.teamName() == null ? "" : snap.teamName();
            if (!team.equals(historyTeam)) {
                ITEM_HISTORY.clear();
                GRID_POWER_HISTORY.clear();
                DIM_POWER_HISTORY.clear();
                historyTeam = team;
                historySeq = 0;
            }
            long seq = ++historySeq;
            for (var r : snap.items()) {
                ITEM_HISTORY.computeIfAbsent(r.itemId(), k -> new ItemSeries())
                    .push(r.producedPerMin(), r.consumedPerMin(), seq);
            }
            if (ITEM_HISTORY.size() > MAX_ITEMS) {
                ITEM_HISTORY.values().removeIf(s -> seq - s.lastSeenSeq > HISTORY_CAPACITY);
            }
            long totalGen = 0, totalDeliv = 0;
            for (var p : snap.power()) {
                totalGen += p.genPerTick();
                totalDeliv += p.deliveredPerTick();
                DIM_POWER_HISTORY.computeIfAbsent(p.dimension(), k -> new PowerSeries())
                    .push(p.genPerTick(), p.deliveredPerTick(), seq);
            }
            GRID_POWER_HISTORY.push(totalGen, totalDeliv, seq);
            if (DIM_POWER_HISTORY.size() > MAX_DIMS * 2) {
                DIM_POWER_HISTORY.values().removeIf(s -> seq - s.lastSeenSeq > HISTORY_CAPACITY);
            }
        }
    }

    static ItemTrend itemHistory(String itemId) {
        if (itemId == null) return new ItemTrend(new int[0], new int[0]);
        synchronized (HISTORY_LOCK) {
            ItemSeries s = ITEM_HISTORY.get(itemId);
            return s == null ? new ItemTrend(new int[0], new int[0]) : s.snapshot();
        }
    }

    static PowerTrend powerHistory() {
        synchronized (HISTORY_LOCK) {
            return GRID_POWER_HISTORY.snapshot();
        }
    }

    static PowerTrend dimPowerHistory(String dimension) {
        if (dimension == null) return new PowerTrend(new long[0], new long[0]);
        synchronized (HISTORY_LOCK) {
            PowerSeries s = DIM_POWER_HISTORY.get(dimension);
            return s == null ? new PowerTrend(new long[0], new long[0]) : s.snapshot();
        }
    }

    static void clearClientHistory() {
        synchronized (HISTORY_LOCK) {
            ITEM_HISTORY.clear();
            GRID_POWER_HISTORY.clear();
            DIM_POWER_HISTORY.clear();
            historyTeam = "";
            historySeq = 0;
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
        final Map<String, SteadyWindow> items = new HashMap<>();
        final Map<String, PowerWindow> dims = new HashMap<>();
        final Map<String, StationEntry> stations = new HashMap<>();
    }

    private static final Map<UUID, TeamBoard> BOARDS = new ConcurrentHashMap<>();

    public static void produced(ServerLevel level, UUID team, Item item, int amount) {
        if (level == null || team == null || item == null || item == Items.AIR || amount <= 0) return;
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        long sec = level.getServer().overworld().getGameTime() / 20L;
        BOARDS.computeIfAbsent(team, k -> new TeamBoard())
            .items.computeIfAbsent(id, k -> new SteadyWindow()).add(sec, amount, 0);
    }

    public static void consumed(ServerLevel level, UUID team, Item item, int amount) {
        if (level == null || team == null || item == null || item == Items.AIR || amount <= 0) return;
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        long sec = level.getServer().overworld().getGameTime() / 20L;
        BOARDS.computeIfAbsent(team, k -> new TeamBoard())
            .items.computeIfAbsent(id, k -> new SteadyWindow()).add(sec, 0, amount);
    }

    /** Called only after the plant commits its tanks. Transfers between vessels never count. */
    static void processFluids(ServerLevel level, UUID team, ProcessRecipe recipe, int batches) {
        if (team == null || batches <= 0) return;
        int output = 0, input = 0;
        for (var f : recipe.discharges()) {
            if (ACID.equals(BuiltInRegistries.FLUID.getKey(f.getFluid()).toString())) output += f.getAmount() * batches;
        }
        for (var f : recipe.feeds()) {
            if (ACID.equals(BuiltInRegistries.FLUID.getKey(f.getFluid()).toString())) input += f.getAmount() * batches;
        }
        if (output == 0 && input == 0) return;
        BOARDS.computeIfAbsent(team, k -> new TeamBoard()).items.computeIfAbsent(ACID, k -> new SteadyWindow())
            .add(level.getServer().overworld().getGameTime() / 20L, output, input);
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

    /** Read live 60-second factory production rate (items/min) for an item ID on a team. */
    public static int producedPerMin(ServerLevel level, UUID team, String itemId) {
        if (level == null || team == null || itemId == null) return 0;
        var board = BOARDS.get(team);
        var counter = board == null ? null : board.items.get(itemId);
        if (counter == null) return 0;
        long nowSec = level.getServer().overworld().getGameTime() / 20L;
        return counter.totalProduced(nowSec);
    }

    public static void clearAll() { BOARDS.clear(); latest = null; clearClientHistory(); }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { clearAll(); }

    /**
     * Server-thread query. Returns zero until the first ten seconds are verified.
     * Counts only completed seconds. Does not create a team, update state or grant progress.
     */
    public static int steadySeconds(ServerLevel level, UUID team, String material, int targetPerMinute) {
        if (targetPerMinute <= 0) throw new IllegalArgumentException("Expected positive net rate");
        if (level == null || team == null || material == null) return 0;
        var board = BOARDS.get(team);
        var counter = board == null ? null : board.items.get(material);
        return counter == null ? 0 : counter.steadySeconds(
            level.getServer().overworld().getGameTime() / 20L, targetPerMinute);
    }

    public static boolean sustained(ServerLevel level, UUID team, String material, int targetPerMinute) {
        return steadySeconds(level, team, material, targetPerMinute) == WINDOW_SECONDS;
    }

    public static boolean sustained(ServerLevel level, UUID team, String material) {
        Integer target = material == null ? null : TARGETS.get(material);
        return target != null && sustained(level, team, material, target);
    }

    /** Read-only, per-save proof. This survives the rolling window and closing the dashboard. */
    public static int steadyProvenRate(UUID team, String itemId) {
        if (team == null || itemId == null || !TARGETS.containsKey(itemId)) return 0;
        return FreightNetwork.provenRate(team, itemId);
    }

    static Set<UUID> monitoredTeams() { return Collections.unmodifiableSet(BOARDS.keySet()); }

    static int sustainableRate(UUID team, String itemId, long second, int previous) {
        var board = BOARDS.get(team);
        var counter = board == null ? null : board.items.get(itemId);
        return FreightSlots.SteadySupply.prove(counter, second, TARGETS.getOrDefault(itemId, 0), previous);
    }

    public record ItemRow(String itemId, int producedPerMin, int consumedPerMin, int steadySeconds) {
        int target() { return TARGETS.getOrDefault(itemId, 0); }
        int net() { return producedPerMin - consumedPerMin; }
    }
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
                b.writeByte(r.steadySeconds);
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
            for (int i = 0; i < nItems; i++) items.add(new ItemRow(b.readUtf(128), b.readVarInt(), b.readVarInt(), b.readUnsignedByte()));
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
        var reg = event.registrar("2");
        reg.playToClient(Snapshot.TYPE, Snapshot.CODEC, (snap, ctx) -> {
            recordClientSnapshot(snap);
            latest = snap;
        });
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
        PacketDistributor.sendToPlayer(p, snapshot(team, name, open, nowSec));
    }

    static Snapshot snapshot(UUID team, String name, boolean open, long nowSec) {
        var board = team == null ? null : BOARDS.get(team);
        var items = new ArrayList<ItemRow>();
        var power = new ArrayList<PowerRow>();
        var alerts = new ArrayList<AlertRow>();
        // Keep the core targets searchable even before commissioning or in a very busy factory.
        for (var target : TARGETS.entrySet()) {
            var counter = board == null ? null : board.items.get(target.getKey());
            items.add(counter == null ? new ItemRow(target.getKey(), 0, 0, 0)
                : new ItemRow(target.getKey(), counter.totalProduced(nowSec), counter.totalConsumed(nowSec),
                    counter.steadySeconds(nowSec, target.getValue())));
        }
        if (board != null) {
            for (var e : board.items.entrySet()) {
                if (TARGETS.containsKey(e.getKey())) continue;
                int prod = e.getValue().totalProduced(nowSec);
                int cons = e.getValue().totalConsumed(nowSec);
                if (prod > 0 || cons > 0) items.add(new ItemRow(e.getKey(), prod, cons, 0));
            }
            items.subList(TARGETS.size(), items.size()).sort(
                Comparator.comparingLong((ItemRow r) -> (long) r.producedPerMin + r.consumedPerMin).reversed());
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
        return new Snapshot(open, name, List.copyOf(items), List.copyOf(power), List.copyOf(alerts));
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
