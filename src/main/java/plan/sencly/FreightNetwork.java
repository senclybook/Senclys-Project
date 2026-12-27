package plan.sencly;

import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import plan.sencly.LogisticsTower.TowerBE;

/** The overworld keeps the sole copy of every flight in all dimensions. No chunk tickets are issued. */
final class FreightNetwork extends SavedData{
    private static final String KEY="sencly_freight";
    private static final int SCHEMA=1,MAX=8192;
    private static final Map<MinecraftServer,WeakReference<FreightNetwork>> INSTANCES=
        Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<Long,FreightTicket> flights=new LinkedHashMap<>();
    private final Map<UUID,LinkedHashSet<Long>> byTeam=new HashMap<>();
    private final Map<FreightAddress,Integer> active=new HashMap<>(),vessels=new HashMap<>();
    int away(FreightAddress port,boolean vessel){
        int ships=vessels.getOrDefault(port,0);
        return vessel?ships:activeAt(port)-ships;
    }
    int activeFlights(UUID team){
        if(team==null)return 0;
        var set=byTeam.get(team);
        return set==null?0:set.size();
    }
    private final Map<Booking,Integer> spaces=new HashMap<>();
    // Reservations also include staged bookings. Only departed goods count towards supply.
    private record Arrival(FreightAddress dest,int slot,String lane,String item){}
    private final SupplyBalance.Incoming<Arrival> incoming=new SupplyBalance.Incoming<>();
    // The station display also covers tanks, public lanes and unfiltered demand. These
    // must never be mistaken for a private order's signed receipts.
    private final SupplyBalance.Incoming<Booking> airborne=new SupplyBalance.Incoming<>();
    private final FreightSlots.SteadySupply.Proofs proofs=new FreightSlots.SteadySupply.Proofs();
    private final List<CompoundTag> quarantine=new ArrayList<>();
    private final PriorityQueue<Alarm> due=new PriorityQueue<>();
    private final Map<Long,Alarm> alarms=new HashMap<>();
    private final FreightMarket market=new FreightMarket(this);
    final FreightOrders orders=new FreightOrders(this);
    private long last;
    private CompoundTag unknown;
    private record Booking(FreightAddress dest,int slot){}
    private record Alarm(long when,long id) implements Comparable<Alarm>{
        @Override public int compareTo(Alarm other){
            return when!=other.when?Long.compare(when,other.when):Long.compare(id,other.id);
        }
    }

    static FreightNetwork get(MinecraftServer s){
        if(!s.isSameThread())throw new IllegalStateException("Freight access outside the server thread");
        var ref=INSTANCES.get(s);var data=ref==null?null:ref.get();
        if(data!=null)return data;
        var storage=s.overworld().getDataStorage();
        var factory=new Factory<FreightNetwork>(FreightNetwork::new,FreightNetwork::read);
        data=storage.get(factory,KEY);
        if(data==null){
            var file=s.getWorldPath(LevelResource.ROOT).resolve("data").resolve(KEY+".dat");
            data=new FreightNetwork();
            if(!java.nio.file.Files.notExists(file)){
                // A failed read must never replace the original file with an empty ledger.
                data.unknown=new CompoundTag();
            }else storage.set(KEY,data);
        }
        INSTANCES.put(s,new WeakReference<>(data));
        return data;
    }
    boolean writable(){return unknown==null;}
    static int provenRate(UUID team,String item){
        var server=ServerLifecycleHooks.getCurrentServer();
        if(server==null||!server.isSameThread())return 0;
        var ref=INSTANCES.get(server);
        var db=ref==null?null:ref.get();
        return db==null?0:db.proofs.rate(team,item);
    }
    private void certify(long second){
        for(var team:FactoryTelemetry.monitoredTeams())for(var target:FactoryTelemetry.TARGETS.entrySet()){
            String item=target.getKey();
            int old=proofs.rate(team,item);
            int rate=FactoryTelemetry.sustainableRate(team,item,second,old);
            if(rate>old&&proofs.record(team,item,rate,target.getValue()))setDirty();
        }
    }
    boolean available(){return writable()&&flights.size()<MAX&&last<Long.MAX_VALUE;}
    static void disconnect(MinecraftServer server,FreightAddress key,TowerBE port){
        var ref=INSTANCES.get(server);var db=ref==null?null:ref.get();
        if(db!=null)db.market.forget(key.seal(),port);
    }
    static void forget(MinecraftServer server,UUID dock){
        var ref=INSTANCES.get(server);var db=ref==null?null:ref.get();
        if(db!=null&&db.writable())db.orders.forget(dock);
    }
    static void post(MinecraftServer server){
        var db=get(server);
        if(!db.writable())return;
        long now=server.overworld().getGameTime();
        db.tick(server,now);
    }
    void advertise(TowerBE t){if(writable())market.advertise(t);}
    int pending(FreightAddress dest,int slot){return spaces.getOrDefault(new Booking(dest,slot),0);}
    int inTransit(FreightAddress dest,int slot){return airborne.count(new Booking(dest,slot));}
    void announce(FreightTicket t){
        if(flights.get(t.id)!=t||!t.delivering()||t.order!=null||t.external||t.load.liquid()
                ||!t.base.team().equals(t.from.team())||!t.from.team().equals(t.to.team()))return;
        incoming.add(t.id,new Arrival(t.to,t.targetSlot,t.lane,t.load.id()),t.load.amount());
    }
    boolean unlist(FreightTicket t){
        return flights.get(t.id)==t&&incoming.remove(t.id);
    }
    int approaching(FreightAddress dest,int slot,FreightSlots.Rule policy){
        if(!policy.singleDemand()||slot<0||slot>=FreightSlots.GOODS)return 0;
        return incoming.count(new Arrival(dest,slot,policy.lane,policy.filter));
    }
    void bookInbound(FreightTicket t){
        reserve(t.to,t.targetSlot,t.load.amount());
        if(t.targetSlot>=0)airborne.add(t.id,new Booking(t.to,t.targetSlot),t.load.amount());
        announce(t);
    }
    boolean releaseInbound(FreightTicket t){
        reserve(t.to,t.targetSlot,-t.load.amount());
        airborne.remove(t.id);
        if(t.targetSlot>=0)market.vacancy(t.to,t.targetSlot);
        return unlist(t);
    }
    void reserve(FreightAddress dest,int slot,int amount){
        if(slot<0||amount==0)return;
        var k=new Booking(dest,slot);
        int n=spaces.getOrDefault(k,0)+amount;
        if(n<=0)spaces.remove(k);else spaces.put(k,n);
    }
    int activeAt(FreightAddress origin){return active.getOrDefault(origin,0);}
    int count(){return flights.size();}
    int unreadable(){return quarantine.size();}
    long nextId(){return last+1;}
    Collection<Long> list(UUID team){return byTeam.containsKey(team)?byTeam.get(team):List.of();}
    FreightTicket ticket(long key){return flights.get(key);}
    void unsignExternal(FreightTicket t){
        if(!t.external||t.to.team().equals(t.base.team()))return;
        var target=byTeam.get(t.to.team());
        if(target!=null){target.remove(t.id);if(target.isEmpty())byTeam.remove(t.to.team());}
    }
    void schedule(FreightTicket t,long when){
        var a=new Alarm(when,t.id);
        alarms.put(t.id,a);due.add(a);
    }
    private void add(FreightTicket t){
        last=Math.max(last,t.id);flights.put(t.id,t);
        active.merge(t.base,1,Integer::sum);
        if(t.vehicle.vessel())vessels.merge(t.base,1,Integer::sum);
        byTeam.computeIfAbsent(t.base.team(),k->new LinkedHashSet<>()).add(t.id);
        if(t.external&&t.delivering())byTeam.computeIfAbsent(t.to.team(),k->new LinkedHashSet<>()).add(t.id);
        if(t.delivering())bookInbound(t);
        schedule(t,t.finish);
    }
    void launch(FreightTicket t){
        if(t.id!=nextId()||!available())throw new IllegalStateException("Freight sequence collision");
        add(t);setDirty();
    }
    private void remove(FreightTicket t){
        t.dismiss();flights.remove(t.id);alarms.remove(t.id);
        active.computeIfPresent(t.base,(key,n)->n<=1?null:n-1);
        if(t.vehicle.vessel())vessels.computeIfPresent(t.base,(key,n)->n<=1?null:n-1);
        for(UUID team:List.of(t.base.team(),t.from.team(),t.to.team())){
            var list=byTeam.get(team);
            if(list!=null){list.remove(t.id);if(list.isEmpty())byTeam.remove(team);}
        }
        setDirty();
    }
    private void tick(MinecraftServer s,long now){
        while(!due.isEmpty()&&due.peek().when<=now){
            var a=due.remove();
            if(alarms.get(a.id)!=a)continue;
            alarms.remove(a.id);
            var t=flights.get(a.id);if(t==null)continue;
            var leg=t.leg;var delay=t.delay;
            if(FreightLanding.land(s,this,market,t,now)){remove(t);continue;}
            if(t.leg!=leg||t.delay!=delay)setDirty();
            schedule(t,Math.max(now+20,t.finish));
        }
        market.tick(now);
        if(now%20==0){
            certify(now/20);
            orders.tick(s);
            OrbitalCollector.tick(s,market.interstellarTowers(),now);
        }
        if(now%10==0&&!flights.isEmpty()&&s.getPlayerCount()>0)FreightNet.visuals(s,flights.values(),now);
    }
    boolean recall(MinecraftServer s,UUID team,long id){
        var t=ticket(id);
        if(!writable()||t==null||!team.equals(t.base.team())||!t.delivering())return false;
        long now=s.overworld().getGameTime();
        FreightLanding.refund(this,t,now);
        schedule(t,t.finish);return true;
    }
    boolean reroute(MinecraftServer server,UUID team,long id,FreightAddress next,int index){
        var t=ticket(id);
        if(!writable()||t==null||t.delay==FreightTicket.Delay.NONE||t.external&&t.delivering()||!team.equals(t.to.team())
                ||!team.equals(next.team())||!t.to.world().equals(next.world())
                ||t.to.distance(next)>LogisticsMath.SHORT_RANGE||next.equals(t.from)&&t.delivering())return false;
        var be=next.resolve(server);
        net.minecraft.core.BlockPos pad;
        if(t.order!=null){
            if(!(be instanceof Warehouse.Stock stock)||!stock.hub())return false;
            var o=orders.find(team,t.order);
            if(t.delivering()&&(o==null||!o.expects(t)))return false;
            if(o!=null&&o.ticket==t.id&&!o.arrived){
                if(t.delivering())o.endpoints(o.origin,next.seal());
                else o.endpoints(next.seal(),o.target);
            }
            index=-1;pad=next.block().above();
        }else{
            if(!(be instanceof TowerBE tower)||!tower.online()||t.vehicle.vessel()&&!tower.isInterstellar())return false;
            if(!t.load.empty()&&!tower.bays.valid(index,t.load))return false;
            if(t.delivering()){
                var rule=tower.bays.rules[index];
                if(rule.mode!=LogisticsMath.Mode.DEMAND||!rule.lane.equals(t.lane))return false;
            }
            pad=FreightTicket.dock(tower,1);
        }
        if(t.delivering())releaseInbound(t);
        t.dismiss();t.to=next;t.targetSlot=index;t.destination=pad;t.delay=FreightTicket.Delay.NONE;
        if(t.delivering())bookInbound(t);
        t.start=server.overworld().getGameTime();t.finish=t.start+80;
        schedule(t,t.finish);setDirty();return true;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider reg){
        if(unknown!=null)return unknown.copy();
        tag.putInt("Schema",SCHEMA);tag.putLong("Sequence",last);
        ListTag trips=new ListTag();
        for(var flight:flights.values())trips.add(flight.save(reg));
        tag.put("Flights",trips);
        var rates=new ListTag();
        for(var proof:proofs.snapshot()){
            var entry=new CompoundTag();
            entry.putUUID("Team",proof.team());entry.putString("Item",proof.item());entry.putInt("Rate",proof.rate());
            rates.add(entry);
        }
        if(!rates.isEmpty())tag.put("SteadyProofs",rates);
        var failed=new ListTag();
        for(var original:quarantine)failed.add(original.copy());
        tag.put("Quarantine",failed);
        orders.save(tag);return tag;
    }
    static FreightNetwork read(CompoundTag tag,HolderLookup.Provider reg){
        var db=new FreightNetwork();
        if(tag.getInt("Schema")!=SCHEMA||!tag.contains("Flights",Tag.TAG_LIST)){
            db.unknown=tag.copy();return db;
        }
        db.last=Math.max(0,tag.getLong("Sequence"));db.orders.load(tag);
        for(var raw:tag.getList("SteadyProofs",Tag.TAG_COMPOUND)){
            var entry=(CompoundTag)raw;
            if(!entry.hasUUID("Team"))continue;
            String item=entry.getString("Item");
            db.proofs.record(entry.getUUID("Team"),item,entry.getInt("Rate"),FactoryTelemetry.TARGETS.getOrDefault(item,0));
        }
        for(var raw:tag.getList("Flights",Tag.TAG_COMPOUND)){
            var row=(CompoundTag)raw;var ticket=FreightTicket.read(reg,row);
            if(ticket==null||db.flights.containsKey(ticket.id)){
                db.quarantine.add(row.copy());continue;
            }
            db.add(ticket);
        }
        for(var raw:tag.getList("Quarantine",Tag.TAG_COMPOUND))db.quarantine.add((CompoundTag)raw.copy());
        return db;
    }
}
