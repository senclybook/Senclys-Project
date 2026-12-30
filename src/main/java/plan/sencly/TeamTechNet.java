package plan.sencly;

import static plan.sencly.Words.tr;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.personal.PersonalTech;
import plan.sencly.research.InfiniteTech;
import plan.sencly.research.Research;
import plan.sencly.research.ResearchTree;

/** Display data only travels downstream. Remote UI requests queue/prioritize/cancel research for belt-fed labs. */
@EventBusSubscriber(modid="sencly")
public final class TeamTechNet {
    private TeamTechNet() {}
    private static final Map<ServerPlayer,UUID> sessions=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> lastAction=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> last=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> lastOpen=new WeakHashMap<>();
    static volatile Snapshot latest;

    record OpenRequest() implements CustomPacketPayload {
        static final Type<OpenRequest> TYPE=new Type<>(ResourceLocation.parse("sencly:team_tech_open"));
        static final StreamCodec<RegistryFriendlyByteBuf,OpenRequest> CODEC=StreamCodec.unit(new OpenRequest());
        @Override public Type<OpenRequest> type(){return TYPE;}
    }

    record Request(UUID session,String team,String id) implements CustomPacketPayload {
        static final Type<Request> TYPE=new Type<>(ResourceLocation.parse("sencly:team_tech_request"));
        static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of(
            (b,r)->{b.writeUUID(r.session); b.writeUtf(r.team,36); b.writeUtf(r.id,64);},
            b->new Request(b.readUUID(),b.readUtf(36),b.readUtf(64)));
        @Override public Type<Request> type(){return TYPE;}
    }

    static final int CAT_TECH = 0, CAT_PERSONAL = 1, CAT_INFINITE = 2;

    /**
     * Hand-tuned horizontal left-to-right DAG coordinates {col, lane} for all 40 tech nodes.
     * Every parent sits strictly to the left of every child (parent.col < child.col),
     * grouped across 5 industrial phases with minimal edge crossings.
     */
    static final Map<String, int[]> HORIZONTAL_DAG = Map.ofEntries(
        // Phase I · 电磁与基础工业 (Col 0..2)
        Map.entry("energy",                   new int[]{0, 2}),
        Map.entry("mechanization",            new int[]{1, 1}),
        Map.entry("metallurgy",               new int[]{1, 2}),
        Map.entry("chemistry",                new int[]{1, 3}),
        Map.entry("grid_engineering",         new int[]{2, 0}),
        Map.entry("structure",                new int[]{2, 2}),
        Map.entry("wet_separation",           new int[]{2, 3}),
        // Phase II · 精密机电与航天启程 (Col 3..5)
        Map.entry("precision",                new int[]{3, 1}),
        Map.entry("orbital_survey",           new int[]{3, 2}),
        Map.entry("parallel_lab",             new int[]{3, 3}),
        Map.entry("flight_gear",              new int[]{4, 0}),
        Map.entry("lithography",              new int[]{4, 1}),
        Map.entry("shipbuilding",             new int[]{5, 1}),
        // Phase III · 星舰航行与行星物流 (Col 6..9)
        Map.entry("interstellar_flight",      new int[]{6, 1}),
        Map.entry("titanium_metallurgy",      new int[]{7, 1}),
        Map.entry("orbital_fabrication",      new int[]{8, 1}),
        Map.entry("planetary_logistics",      new int[]{9, 1}),
        // Phase IV · 信息矩阵与重工星港 (Col 10..13)
        Map.entry("expedition",               new int[]{10, 0}),
        Map.entry("information_matrix",       new int[]{10, 1}),
        Map.entry("rapid_haul",               new int[]{10, 2}),
        Map.entry("extraction",               new int[]{10, 3}),
        Map.entry("throughput",               new int[]{11, 0}),
        Map.entry("recovery",                 new int[]{11, 2}),
        Map.entry("industrial_furnace",       new int[]{11, 3}),
        Map.entry("distillation",             new int[]{11, 4}),
        Map.entry("parallel_fabrication",     new int[]{12, 1}),
        Map.entry("continuous_chemistry",     new int[]{12, 4}),
        Map.entry("interstellar_logistics",   new int[]{13, 1}),
        Map.entry("cold_chain",               new int[]{13, 4}),
        // Phase V · 引力、戴森与宇宙终局 (Col 14..20)
        Map.entry("gravity_matrix",           new int[]{14, 2}),
        Map.entry("stellar_materials",        new int[]{15, 2}),
        Map.entry("fusion",                   new int[]{15, 3}),
        Map.entry("dyson_swarm",              new int[]{16, 2}),
        Map.entry("antimatter_engineering",   new int[]{17, 2}),
        Map.entry("annihilation_containment", new int[]{18, 2}),
        Map.entry("universe_matrix",          new int[]{19, 2}),
        Map.entry("automated_sails",          new int[]{20, 0}),
        Map.entry("logistics_autonomy",       new int[]{20, 1}),
        Map.entry("remote_power",             new int[]{20, 2}),
        Map.entry("artificial_star",          new int[]{20, 3})
    );

    record Node(String id, String title, List<String> parents, String detail, String icon,
                int category, int rank, int row, int col,
                int power, int material, int fabrication, int routing, int orbital, int deepSpace,
                int paidPower, int paidMaterial, int paidFabrication, int paidRouting, int paidOrbital, int paidDeepSpace,
                int queueSlot, int progressPermille, boolean done, boolean ready) {
        boolean personal() { return category == CAT_PERSONAL; }
        boolean infinite() { return category == CAT_INFINITE; }
        int[] req() { return new int[]{power, material, fabrication, routing, orbital, deepSpace}; }
        int[] paid() { return new int[]{paidPower, paidMaterial, paidFabrication, paidRouting, paidOrbital, paidDeepSpace}; }
        int[] remaining() {
            int[] r = req(), p = paid(), out = new int[6];
            for (int i = 0; i < 6; i++) out[i] = Math.max(0, r[i] - Math.min(p[i], r[i]));
            return out;
        }
        boolean hasPartialProgress() {
            if (done) return false;
            if (progressPermille > 0) return true;
            int[] p = paid();
            for (int v : p) if (v > 0) return true;
            return false;
        }
        boolean active() { return queueSlot == 0; }
        boolean queued() { return queueSlot >= 0; }
        String queueTargetId() {
            if (category == CAT_PERSONAL) return "perk:" + id;
            return id; // tech uses bare id; infinite already prefixed with "inf:"
        }
        String localTitle() {
            if (personal()) return tr("perk." + title, col + 1).getString();
            if (infinite()) return Component.translatable(title).getString() + " " + rank + " 级";
            return Component.translatable(title).getString();
        }
        String localDetail() {
            if (personal()) return tr("perk." + title + ".effect", detail).getString();
            if (infinite()) return Component.translatable(title + ".detail", detail).getString();
            String text = Component.translatable(title + ".detail").getString();
            if (detail.isEmpty()) return text;
            String wait = detail.startsWith("#") ?
                Component.translatable("proof.sencly.queue", detail.substring(1)).getString() :
                Component.translatable("proof.sencly." + detail).getString();
            return wait + " · " + text;
        }
    }

    record Snapshot(UUID session, boolean open, String team, String name,
                    int onlineLabs, int activeLabs, int poweredLabs,
                    int[] colorRateTenths, int[] colorProdPerMin, int potentialRatePerMinTenths,
                    int waitingMatrixMask, int activeEtaSeconds, int bottleneckColor, int queueMax,
                    boolean canSubmit, boolean unlocked, List<Node> nodes, String message) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(ResourceLocation.parse("sencly:team_tech_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = StreamCodec.ofMember(Snapshot::write, Snapshot::read);
        @Override public Type<Snapshot> type() { return TYPE; }
        private void write(RegistryFriendlyByteBuf b) {
            b.writeUUID(session); b.writeBoolean(open); b.writeUtf(team, 36); b.writeUtf(name);
            b.writeVarInt(onlineLabs); b.writeVarInt(activeLabs); b.writeVarInt(poweredLabs);
            for (int i = 0; i < 6; i++) b.writeVarInt(i < colorRateTenths.length ? colorRateTenths[i] : 0);
            for (int i = 0; i < 6; i++) b.writeVarInt(i < colorProdPerMin.length ? colorProdPerMin[i] : 0);
            b.writeVarInt(potentialRatePerMinTenths);
            b.writeVarInt(waitingMatrixMask); b.writeVarInt(activeEtaSeconds); b.writeVarInt(bottleneckColor); b.writeVarInt(queueMax);
            b.writeBoolean(canSubmit); b.writeBoolean(unlocked);
            b.writeVarInt(nodes.size());
            for (var n : nodes) {
                b.writeUtf(n.id); b.writeUtf(n.title);
                b.writeByte(n.parents.size());
                for (String parent : n.parents) b.writeUtf(parent);
                b.writeUtf(n.detail); b.writeUtf(n.icon); b.writeByte(n.category); b.writeVarInt(n.rank);
                b.writeByte(n.row); b.writeByte(n.col);
                b.writeVarInt(n.power); b.writeVarInt(n.material); b.writeVarInt(n.fabrication);
                b.writeVarInt(n.routing); b.writeVarInt(n.orbital); b.writeVarInt(n.deepSpace);
                b.writeVarInt(n.paidPower); b.writeVarInt(n.paidMaterial); b.writeVarInt(n.paidFabrication);
                b.writeVarInt(n.paidRouting); b.writeVarInt(n.paidOrbital); b.writeVarInt(n.paidDeepSpace);
                b.writeVarInt(n.queueSlot); b.writeVarInt(n.progressPermille);
                b.writeBoolean(n.done); b.writeBoolean(n.ready);
            }
            b.writeUtf(message);
        }
        private static Snapshot read(RegistryFriendlyByteBuf b) {
            UUID session = b.readUUID(); boolean open = b.readBoolean();
            String team = b.readUtf(36), name = b.readUtf();
            int onlineLabs = b.readVarInt(), activeLabs = b.readVarInt(), poweredLabs = b.readVarInt();
            int[] colorRates = new int[6], colorProd = new int[6];
            for (int i = 0; i < 6; i++) colorRates[i] = b.readVarInt();
            for (int i = 0; i < 6; i++) colorProd[i] = b.readVarInt();
            int potTenths = b.readVarInt();
            int waitMask = b.readVarInt(), etaSec = b.readVarInt(), bottleneck = b.readVarInt(), qMax = b.readVarInt();
            boolean canSubmit = b.readBoolean(), unlocked = b.readBoolean();
            int count = b.readVarInt();
            List<Node> nodes = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String id = b.readUtf(), title = b.readUtf();
                int pCount = b.readUnsignedByte();
                List<String> parents = new ArrayList<>(pCount);
                for (int j = 0; j < pCount; j++) parents.add(b.readUtf());
                nodes.add(new Node(id, title, List.copyOf(parents), b.readUtf(), b.readUtf(),
                    b.readUnsignedByte(), b.readVarInt(), b.readUnsignedByte(), b.readUnsignedByte(),
                    b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readBoolean()));
            }
            return new Snapshot(session, open, team, name, onlineLabs, activeLabs, poweredLabs,
                colorRates, colorProd, potTenths, waitMask, etaSec, bottleneck, qMax,
                canSubmit, unlocked, List.copyOf(nodes), b.readUtf());
        }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("10");
        registrar.playToClient(Snapshot.TYPE, Snapshot.CODEC, (view, ctx) -> latest = view);
        registrar.playToServer(OpenRequest.TYPE, OpenRequest.CODEC, (r, ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
            long now = p.serverLevel().getGameTime();
            if (Objects.equals(lastOpen.get(p), now)) return;
            lastOpen.put(p, now);
            if (!Research.isTreeUnlocked(p) && Research.hasPowerSample(p)) Research.unlockTree(p, true);
            if (Research.isTreeUnlocked(p) || Research.nearLab(p)) open(p);
            else Sencly.tell(p, tr("tech.awaken", Component.keybind("key.sencly.tech_tree")));
        });
        registrar.playToServer(Request.TYPE, Request.CODEC, (r, ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer p) || !r.session.equals(sessions.get(p))) return;
            long now = p.serverLevel().getGameTime();
            var limiter = r.id.isEmpty() ? last : lastAction;
            if (Objects.equals(limiter.get(p), now)) return;
            limiter.put(p, now);
            String msg = "";
            UUID team = Research.teamId(p);
            if (!r.id.isEmpty()) {
                if (team == null || !team.toString().equals(r.team)) msg = "text.sencly.tech.changed";
                else if (!Research.canSubmit(p)) msg = "text.sencly.tech.needed";
                else if (r.id.startsWith("cancel:")) msg = Research.cancelTarget(p, r.id.substring(7));
                else if (r.id.startsWith("prio:")) msg = Research.queueTarget(p, r.id.substring(5), true);
                else if (r.id.startsWith("queue:")) msg = Research.queueTarget(p, r.id.substring(6), false);
                else msg = Research.queueTarget(p, r.id, false);
            }
            send(p, r.session, false, msg);
        });
    }

    public static void open(ServerPlayer p) {
        UUID token = UUID.randomUUID();
        sessions.put(p, token);
        last.remove(p);
        lastAction.remove(p);
        send(p, token, true, "");
    }

    static int[] layout(String id, int fallbackIndex) {
        int[] coord = HORIZONTAL_DAG.get(id);
        if (coord != null) return new int[]{coord[1], coord[0]}; // {row=lane, col=column}
        return new int[]{fallbackIndex % 5, 21 + fallbackIndex / 5};
    }

    private static String iconForPersonal(PersonalTech.Track track) {
        return switch (track) {
            case STRIDE -> "sencly:jetpack";
            case DIG -> "sencly:extractor_mk3";
            case REACH -> "sencly:wrench";
            case ARMOR -> "sencly:eva_chest";
            case SAFE_FALL -> "sencly:eva_boots";
        };
    }

    private static void send(ServerPlayer p, UUID token, boolean open, String msg) {
        UUID team = Research.teamId(p);
        if (!Research.isTreeUnlocked(p) && Research.hasPowerSample(p)) Research.unlockTree(p, true);
        boolean unlocked = Research.isTreeUnlocked(p);
        boolean canSubmit = p.isAlive() && !p.isSpectator() && (unlocked || Research.nearLab(p));
        var nodes = new ArrayList<Node>();
        var overview = Research.overview(p, team);
        int idx = 0;
        for (var n : ResearchTree.NODES.values()) {
            String title = n.titleKey();
            String detail = overview.evidence(n);
            int[] pos = layout(n.id(), idx++);
            int[] req = n.cost().quantities();
            int[] paid = overview.paidFor(n.id());
            boolean done = team != null && overview.known().contains(n.id());
            boolean ready = team != null && !done && detail.isEmpty() && overview.known().containsAll(n.parents());
            int qSlot = done ? -1 : overview.queueIndex(n.id());
            int permille = done ? 1000 : overview.progressPermille(n.id(), req);
            nodes.add(new Node(n.id(), title, n.parents(), detail, n.icon(), CAT_TECH, 0, pos[0], pos[1],
                req[0], req[1], req[2], req[3], req[4], req[5],
                paid[0], paid[1], paid[2], paid[3], paid[4], paid[5],
                qSlot, permille, done, ready));
        }
        var personal = team == null ? null : Research.personal(p);
        for (var n : PersonalTech.nodes()) {
            var t = n.track();
            int current = personal == null ? -1 : PersonalTech.rank(personal, t);
            int cost = n.tier().cost();
            String mat = n.tier().matrix();
            int[] req = new int[]{
                mat.equals("power_data") ? cost : 0,
                mat.equals("material_data") ? cost : 0,
                mat.equals("fabrication_data") ? cost : 0,
                mat.equals("routing_data") ? cost : 0,
                mat.equals("orbital_data") ? cost : 0,
                mat.equals("deep_space_data") ? cost : 0
            };
            String targetKey = "perk:" + n.id();
            int[] paid = overview.paidFor(targetKey);
            boolean done = current >= n.rank();
            boolean ready = !done && current + 1 == n.rank();
            int qSlot = done ? -1 : overview.queueIndex(targetKey);
            int permille = done ? 1000 : overview.progressPermille(targetKey, req);
            List<String> parents = n.rank() == 1 ? List.of() : List.of(t.id + "_" + (n.rank() - 1));
            nodes.add(new Node(n.id(), t.id, parents,
                Integer.toString(t.step * n.rank()), iconForPersonal(t), CAT_PERSONAL, n.rank(), t.ordinal(), n.rank() - 1,
                req[0], req[1], req[2], req[3], req[4], req[5],
                paid[0], paid[1], paid[2], paid[3], paid[4], paid[5],
                qSlot, permille, done, ready));
        }
        var infLevels = Research.infiniteLevels(p, team);
        boolean infReady = team != null && overview.known().contains(InfiniteTech.GATE);
        int infIdx = 0;
        for (var track : InfiniteTech.all()) {
            int lvl = infLevels.getOrDefault(track.id, 0);
            int nextCost = track.nextDeepSpaceCost(lvl);
            int[] req = new int[]{0, 0, 0, 0, 0, nextCost};
            String targetKey = "inf:" + track.id;
            int[] paid = overview.paidFor(targetKey);
            boolean capped = lvl >= InfiniteTech.MAX_LEVEL;
            boolean ready = infReady && !capped;
            int qSlot = overview.queueIndex(targetKey);
            int permille = overview.progressPermille(targetKey, req);
            String bonusText = "+" + track.bonusPercent(lvl) + "%"
                + (capped ? "" : " → +" + track.bonusPercent(lvl + 1) + "%");
            nodes.add(new Node(targetKey, track.titleKey(), List.of(InfiniteTech.GATE), bonusText, track.icon,
                CAT_INFINITE, lvl, infIdx / 2, infIdx % 2,
                req[0], req[1], req[2], req[3], req[4], req[5],
                paid[0], paid[1], paid[2], paid[3], paid[4], paid[5],
                qSlot, capped ? 1000 : permille, capped, ready));
            infIdx++;
        }
        var tel = overview.telemetry();
        PacketDistributor.sendToPlayer(p, new Snapshot(
            token, open, team == null ? "" : team.toString(),
            team == null ? "" : Research.teamName(p),
            tel.onlineLabs(), tel.activeLabs(), tel.poweredLabs(),
            tel.colorRateTenths().clone(), tel.colorProdPerMin().clone(), tel.potentialRatePerMinTenths(),
            tel.waitingMatrixMask(), tel.activeEtaSeconds(), tel.bottleneckColor(),
            Research.queueCapacity(overview.known()),
            canSubmit, unlocked, List.copyOf(nodes), msg));
    }
}
