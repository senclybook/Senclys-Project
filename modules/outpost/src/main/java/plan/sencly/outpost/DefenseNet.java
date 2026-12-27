package plan.sencly.outpost;

import static plan.sencly.Words.tr;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import plan.sencly.Route;
import plan.sencly.Sencly;

/** The client may choose a plan once. Coordinates, inventory, tactical state and all costs are server-owned. */
@EventBusSubscriber(modid="sencly_outpost")
public final class DefenseNet {
    static final int CLOSE=0, OPEN=1, UPDATE=2, LIVE=3, WON=4, STOPPED=5;
    static final int SITE=0, HOSTILE=1, HEAVY=2, READY=3, OFFLINE=4, NO_AMMO=5, NO_POWER=6;
    static final int AMMO_NONE=255;
    static final int PEACEFUL=1, KEY=2, SUPPLY=4, LANDING=8, SHORTAGE=16, OFFWORLD=32;
    static final int CORE_FIRST=64, ARC_FIRST=128;
    static boolean isDefense(int kind) { return kind >= READY && kind <= NO_POWER; }
    static final int MAX_BLIPS=96;
    static volatile Frame incoming;
    // A quote belongs to the actual inventories shown, even if a replacement is the same block type.
    record Session(long id, BlockPos front, BlockPos home, long until, ResourceKey<Level> dimension,
                   Container frontStore, Container homeStore) {
        Session(ServerLevel level,Route route) {
            this(level.random.nextLong(),route.front,route.home,level.getGameTime()+2400,level.dimension(),
                OutpostService.storage(level,route.front),OutpostService.storage(level,route.home));
        }
    }
    private static final Map<ServerPlayer,Session> sessions = new WeakHashMap<>();
    private DefenseNet() {}

    record Dot(int x,int z,int kind,int ammo,int power) {}
    record Frame(int mode,long id,BlockPos front,int flags,int wave,int waves,int seconds,int hull,int shield,
                 int frontStock,int homeStock,int towers,int ready,int budget,int fired,int spent,int misses,
                 List<Dot> dots,String report) implements CustomPacketPayload {
        static final Type<Frame> TYPE = new Type<>(ResourceLocation.parse("sencly_outpost:frame"));
        static final StreamCodec<RegistryFriendlyByteBuf,Frame> CODEC = StreamCodec.ofMember(Frame::write,Frame::read);
        @Override public Type<Frame> type() { return TYPE; }
        void write(RegistryFriendlyByteBuf b) {
            b.writeByte(mode); b.writeLong(id); b.writeBlockPos(front); b.writeByte(flags);
            b.writeByte(wave); b.writeByte(waves); b.writeByte(seconds); b.writeByte(hull); b.writeByte(shield);
            b.writeVarInt(frontStock); b.writeVarInt(homeStock); b.writeVarInt(towers); b.writeVarInt(ready);
            b.writeVarInt(budget); b.writeVarInt(fired); b.writeVarInt(spent); b.writeVarInt(misses); b.writeByte(dots.size());
            for (Dot d : dots) {
                b.writeByte(d.x); b.writeByte(d.z); b.writeByte(d.kind); b.writeByte(d.ammo); b.writeVarInt(d.power);
            }
            b.writeUtf(report,96);
        }
        static Frame read(RegistryFriendlyByteBuf b) {
            int mode=b.readUnsignedByte(); long id=b.readLong(); BlockPos front=b.readBlockPos(); int flags=b.readUnsignedByte();
            int wave=b.readUnsignedByte(), waves=b.readUnsignedByte(), seconds=b.readUnsignedByte();
            int hull=b.readUnsignedByte(), shield=b.readUnsignedByte();
            int frontStock=b.readVarInt(), homeStock=b.readVarInt(), towers=b.readVarInt(), ready=b.readVarInt();
            int budget=b.readVarInt(), fired=b.readVarInt(), spent=b.readVarInt(), misses=b.readVarInt(), count=b.readUnsignedByte();
            if (count>MAX_BLIPS) throw new IllegalArgumentException("Invalid radar contact count");
            var dots = new ArrayList<Dot>(count);
            for (int i=0;i<count;i++) dots.add(new Dot(b.readByte(),b.readByte(),b.readUnsignedByte(),b.readUnsignedByte(),b.readVarInt()));
            return new Frame(mode,id,front,flags,wave,waves,seconds,hull,shield,frontStock,homeStock,towers,ready,budget,
                fired,spent,misses,List.copyOf(dots),b.readUtf(96));
        }
        String reason(boolean surge) {
            if ((flags & PEACEFUL)!=0) return tr("raid.peace").getString();
            if ((flags & LANDING)==0) return tr("raid.no_ground").getString();
            if ((flags & SUPPLY)==0) return tr("raid.no_plate").getString();
            if (surge && (flags & KEY)==0) return tr("raid.need_core").getString();
            return "";
        }
        int contacts() {
            int n=0;
            for (Dot dot:dots) if (dot.kind == HOSTILE || dot.kind == HEAVY) n++;
            return n;
        }
    }

    record Order(long id,int plan) implements CustomPacketPayload {
        static final Type<Order> TYPE = new Type<>(ResourceLocation.parse("sencly_outpost:order"));
        static final StreamCodec<RegistryFriendlyByteBuf,Order> CODEC = StreamCodec.of(
            (b,o)->{ b.writeLong(o.id); b.writeByte(o.plan); },b->new Order(b.readLong(),b.readUnsignedByte()));
        @Override public Type<Order> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        var registrar=event.registrar("2");
        registrar.playToClient(Frame.TYPE,Frame.CODEC,(f,ctx)->incoming=f);
        registrar.playToServer(Order.TYPE,Order.CODEC,(order,ctx)->{
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            var session=sessions.get(p);
            if (session==null || order.id!=session.id) return;
            sessions.remove(p);
            if (order.plan!=3 && order.plan!=5) return;
            var r=Route.get(p.serverLevel());
            if (!valid(p,r,session)) return;
            OutpostService.start(p,r,order.plan==5);
        });
    }

    static boolean valid(ServerPlayer p,Route r,Session session) {
        var level=p.serverLevel();
        return level.dimension().equals(session.dimension) && r==Route.get(level)
            && r.front!=null && r.home!=null && r.front.equals(session.front) && r.home.equals(session.home) && r.activeRaid==null
            && p.isAlive() && !p.isSpectator() && p.mayBuild() && OutpostService.supported(level)
            && level.getGameTime()<session.until && p.distanceToSqr(Vec3.atCenterOf(r.front))<=36
            && p.getMainHandItem().is(Sencly.TERMINAL.get()) && level.mayInteract(p,r.front)
            && session.frontStore!=null && session.frontStore==OutpostService.storage(level,r.front)
            && (session.homeStore==null ? !level.hasChunkAt(r.home)
                : session.homeStore==OutpostService.storage(level,r.home));
    }

    static void open(ServerPlayer p,Route r) {
        var level=p.serverLevel();
        var s = new Session(level,r);
        if (!valid(p,r,s)) {Sencly.tell(p,tr("raid.approach"));return;}
        sessions.put(p,s);
        sendSetup(p,r,s,OPEN);
    }

    private static void sendSetup(ServerPlayer p,Route r,Session session,int mode) {
        var level=p.serverLevel();
        var sites = new ArrayList<Dot>();
        if (mode!=CLOSE) for (int i=0;i<16;i++) {
            var pos=Raid.locate(level,r.front,i);
            if (pos!=null) sites.add(new Dot(pos.getX()-r.front.getX(),pos.getZ()-r.front.getZ(),SITE,i,0));
        }
        int flags=(p.getOffhandItem().is(Sencly.CORE.get()) ? KEY : 0)
            | (level.getDifficulty()==Difficulty.PEACEFUL ? PEACEFUL : 0) | (sites.isEmpty() ? 0 : LANDING);
        var relay=OutpostService.storage(level,r.front);
        String note=relay instanceof Relay.Station be ? be.log() : "";
        PacketDistributor.sendToPlayer(p,picture(level,r,session.id,mode,flags,sites,null,note));
    }

    private static void close(ServerPlayer p, Session s) {
        if (p.hasDisconnected()) return;
        PacketDistributor.sendToPlayer(p,new Frame(CLOSE,s.id,s.front,0,0,0,0,0,0,0,0,0,0,0,0,0,0,List.of(),""));
    }

    static void invalidate(ServerLevel level) {
        sessions.entrySet().removeIf(entry->{
            if (!entry.getValue().dimension.equals(level.dimension())) return false;
            close(entry.getKey(),entry.getValue());
            return true;
        });
    }

    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            var old=sessions.remove(p);
            if (old!=null) close(p,old);
        }
    }

    static void tick(ServerLevel level,Route r) {
        if (sessions.isEmpty() || level.getGameTime()%20!=0) return;
        sessions.entrySet().removeIf(entry->{
            var p=entry.getKey();
            var s=entry.getValue();
            if (p.hasDisconnected()) return true;
            if (p.serverLevel()!=level) return false;
            if (!valid(p,r,s)) { close(p,s); return true; }
            sendSetup(p,r,s,UPDATE);
            return false;
        });
    }

    static void live(ServerLevel level,Route route,Raid raid,List<ServerPlayer> players) {
        var dots=new ArrayList<Dot>();
        if (raid.delay>0) {
            int i=0;
            for (var site:raid.predicted()) dots.add(new Dot(site.getX()-raid.front.getX(),site.getZ()-raid.front.getZ(),
                SITE,RaidForecast.model(raid.surge,raid.offworld,raid.wave+1,i++),0));
        } else {
            for (var h:raid.mobs) {
                int model=h.model();
                boolean heavy=model==Skimmer.GUARD||model==Skimmer.BREAKER||model==Skimmer.LEADER||model==Skimmer.OVERLORD;
                dots.add(dot(raid.front,h.blockPosition(),heavy ? HEAVY : HOSTILE));
            }
        }
        var frame=picture(level,route,0,LIVE,raid.shortage ? SHORTAGE : 0,dots,raid,"");
        for (var p:players) PacketDistributor.sendToPlayer(p,frame);
    }

    static void finish(ServerLevel level,Route route,Raid raid,String log,boolean won) {
        var frame=picture(level,route,0,won?WON:STOPPED,0,new ArrayList<>(),raid,log);
        for (var p:raid.nearby(level)) PacketDistributor.sendToPlayer(p,frame);
    }

    private static Dot dot(BlockPos center,BlockPos at,int kind) {
        return new Dot(Math.clamp(at.getX()-center.getX(),-32,32),Math.clamp(at.getZ()-center.getZ(),-32,32),kind,0,0);
    }

    private static int turretKind(ServerLevel level, BlockPos pos, boolean hasAmmo, int energy, int cost, boolean ready) {
        if (ready) return READY;
        if (level.hasNeighborSignal(pos)) return OFFLINE;
        if (!hasAmmo) return NO_AMMO;
        if (energy < cost) return NO_POWER;
        return OFFLINE;
    }

    private static Frame picture(ServerLevel level,Route r,long id,int mode,int flags,List<Dot> dots,Raid raid,String report) {
        boolean standalone = r.front != null && r.front.equals(r.home);
        int frontStock=OutpostService.plates(level,r.front);
        int homeStock=standalone ? -2 : (level.hasChunkAt(r.home) ? OutpostService.plates(level,r.home) : -1);
        if (OutpostService.offworld(level)) flags|=OFFWORLD;
        if (frontStock>0 || homeStock>0 || raid==null && OutpostService.hasShieldPower(level,r.front)) flags|=SUPPLY;
        var towers = raid==null ? Raid.scan(level,r.front) : raid.sentries;
        int ready=0, budget=0, count=0;
        for (var tower:towers) {
            if (tower.isRemoved()) continue;
            int n=tower.available();
            if (n>0) ready++;
            budget+=n;
            count++;
            if (dots.size()<MAX_BLIPS) {
                var pos=tower.getBlockPos();
                int kind=turretKind(level, pos, tower.rounds() > 0, tower.getEnergyStored(), ArcSentry.COST, n > 0);
                dots.add(new Dot(Math.clamp(pos.getX()-r.front.getX(),-32,32),Math.clamp(pos.getZ()-r.front.getZ(),-32,32),
                    kind, tower.rounds(), tower.getEnergyStored()));
            }
        }
        for (var laser : raid==null ? OutpostService.scanLasers(level, r.front) : raid.lasers) {
            if (laser.isRemoved()) continue;
            boolean ok = laser.ready();
            if (ok) ready++;
            budget += laser.getEnergyStored() / DefenseTurrets.LaserBE.COST;
            count++;
            if (dots.size()<MAX_BLIPS) {
                var pos=laser.getBlockPos();
                int kind=turretKind(level, pos, true, laser.getEnergyStored(), DefenseTurrets.LaserBE.COST, ok);
                dots.add(new Dot(Math.clamp(pos.getX()-r.front.getX(),-32,32),Math.clamp(pos.getZ()-r.front.getZ(),-32,32),
                    kind, AMMO_NONE, laser.getEnergyStored()));
            }
        }
        for (var mortar : raid==null ? OutpostService.scanMortars(level, r.front) : raid.mortars) {
            if (mortar.isRemoved()) continue;
            boolean ok = mortar.ready();
            if (ok) ready++;
            budget += Math.min(mortar.shells(), mortar.getEnergyStored() / DefenseTurrets.MortarBE.COST);
            count++;
            if (dots.size()<MAX_BLIPS) {
                var pos=mortar.getBlockPos();
                int kind=turretKind(level, pos, mortar.shells() > 0, mortar.getEnergyStored(), DefenseTurrets.MortarBE.COST, ok);
                dots.add(new Dot(Math.clamp(pos.getX()-r.front.getX(),-32,32),Math.clamp(pos.getZ()-r.front.getZ(),-32,32),
                    kind, mortar.shells(), mortar.getEnergyStored()));
            }
        }
        for (var gen : raid==null ? OutpostService.scanShields(level, r.front) : raid.shields) {
            if (gen.isRemoved()) continue;
            boolean ok = gen.getEnergyStored() >= DefenseTurrets.ShieldBE.CHARGE_COST && !level.hasNeighborSignal(gen.getBlockPos());
            if (dots.size()<MAX_BLIPS) {
                var pos=gen.getBlockPos();
                int kind=turretKind(level, pos, true, gen.getEnergyStored(), DefenseTurrets.ShieldBE.CHARGE_COST, ok);
                dots.add(new Dot(Math.clamp(pos.getX()-r.front.getX(),-32,32),Math.clamp(pos.getZ()-r.front.getZ(),-32,32),
                    kind, AMMO_NONE, gen.getEnergyStored()));
            }
        }
        int wave=0,waves=0,seconds=0,hull=3,shield=1,shots=0,misses=0;
        if (raid!=null) {
            wave=raid.wave+(raid.delay>0?1:0); waves=raid.waves().length;
            seconds=RaidForecast.seconds(raid.delay>0?raid.delay:raid.lifetime);
            if (raid.pressure==DefensePolicy.CORE) flags|=CORE_FIRST;
            if (raid.pressure==DefensePolicy.CLOSE) flags|=ARC_FIRST;
            hull=Math.max(0,raid.hull); shield=raid.shield;
            shots=raid.shots; misses=raid.breaches;
        }
        return new Frame(mode,id,r.front,flags,wave,waves,seconds,hull,shield,frontStock,homeStock,
            count,ready,budget,shots,raid==null?0:raid.spent,misses,List.copyOf(dots),report);
    }
}
