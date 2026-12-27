package plan.sencly;

import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import plan.sencly.LogisticsMath.*;
import plan.sencly.LogisticsTower.TowerBE;
import plan.sencly.research.Research;
import static plan.sencly.LogisticsTower.*;

/** A booking locks source units and destination space. It owns no cargo until departure. */
final class FreightMarket{
    private final FreightNetwork db;
    private final LaneIndex index=new LaneIndex();
    private final Map<UUID,WeakReference<TowerBE>> loaded=new HashMap<>();
    private final Set<UUID> offers=new LinkedHashSet<>();
    private final Deque<Booking> queue=new ArrayDeque<>();
    private final Set<UUID> staged=new HashSet<>();
    private record Booking(long due,FreightAddress a,int i,FreightAddress b,int j,CargoLot cargo,Vehicle vehicle){}
    private record Match(TowerBE a,int i,TowerBE b,int j,CargoLot lot,Vehicle vehicle,long priority){}
    FreightMarket(FreightNetwork db){this.db=db;}
    TowerBE get(UUID id){
        var ref=loaded.get(id);var tower=ref==null?null:ref.get();
        return tower!=null&&tower.online()&&id.equals(tower.address().seal())?tower:null;
    }
    List<TowerBE> interstellarTowers(){
        var out=new ArrayList<TowerBE>();
        for(var ref:loaded.values()){
            var t=ref==null?null:ref.get();
            if(t!=null&&t.online()&&t.isInterstellar())out.add(t);
        }
        return out;
    }
    void forget(UUID key,TowerBE actual){
        var ref=loaded.get(key);
        if(ref!=null&&ref.get()!=actual)return;
        loaded.remove(key);offers.remove(key);index.remove(key);
    }
    private static LaneIndex.Port location(TowerBE t){
        var a=t.address();var p=t.getBlockPos();
        int system=WorldAtlas.system((ServerLevel)t.getLevel(),p.getX());
        return new LaneIndex.Port(a.seal(),a.team(),a.world(),system,p.getX(),p.getZ(),t.isInterstellar());
    }
    private static LaneIndex.Commodity commodity(FreightSlots.Rule r,int i,String id){
        return new LaneIndex.Commodity(r.lane,id,i<FreightSlots.GOODS?0:1+i%2,r.publicLane);
    }
    void advertise(TowerBE t){
        var port=location(t);var key=port.seal();
        var old=loaded.get(key);
        if(old!=null&&old.get()!=t&&old.get()!=null&&old.get().online()){
            // Structure copies get a fresh address before they can enter the exchange.
            t.freshAddress();port=location(t);key=port.seal();
        }
        loaded.put(key,new WeakReference<>(t));index.remove(key);
        var bays=t.bays;
        boolean offer=false;
        for(int i=0;i<FreightSlots.SLOTS;i++){
            if(!bays.enabled(i))continue;
            var r=bays.rules[i];
            if(r.mode!=Mode.STORAGE&&r.served<=0)r.served=t.getLevel().getGameTime();
            if(r.mode==Mode.DEMAND){
                var cargo=bays.cargo(i);
                if(cargo.amount()>=Math.min(r.target,i<FreightSlots.GOODS?cargo.limit():FreightSlots.TANK))continue;
                index.demand(port,i,commodity(r,i,r.filter.isEmpty()?cargo.id():r.filter));
            }else if(r.mode==Mode.SUPPLY&&bays.available(i)>=r.minimum)offer=true;
        }
        if(offer)offers.add(key);else offers.remove(key);
    }
    private static boolean unlocked(TowerBE tower,String id){
        return Research.isTeamUnlocked((ServerLevel)tower.getLevel(),tower.factoryTeam(),id);
    }
    private static boolean hasWarp(TowerBE t){
        return t.isInterstellar()&&t.getItem(SLOT_WARP).is(Sencly.WARPER.get())
            &&t.getItem(SLOT_WARP).getCount()>=2&&unlocked(t,"gravity_matrix");
    }
    private static boolean route(TowerBE a,TowerBE b,Vehicle v,boolean back){
        if(a==b||!a.online()||!b.online())return false;
        boolean local=a.getLevel()==b.getLevel();
        if(local){
            if(v!=Vehicle.DRONE||!back&&a.droneCount()==0)return false;
            double d=a.address().distance(b.address());
            if(d>LogisticsMath.LOCAL_RANGE&&(d>LogisticsMath.EXTENDED_RANGE||!unlocked(a,"expedition")))return false;
        }else{
            if(!v.vessel()||!a.isInterstellar()||!b.isInterstellar()||!back&&a.vesselCount()==0)return false;
            int first=location(a).system(),second=location(b).system();
            if(first<0||second<0){
                // Original endpoints can forward old stock to the home system only.
                if(first>0||second>0||v!=Vehicle.VESSEL)return false;
            }else if(first!=second){
                if(v!=Vehicle.WARP||!back&&!hasWarp(a)||!unlocked(b,"gravity_matrix"))return false;
            }else if(v!=Vehicle.VESSEL)return false;
        }
        return a.energy>=(back?v.landing():a.dispatchCost(v,b.address()));
    }
    private Match check(TowerBE a,int i,TowerBE b,int j,long now,boolean back){
        if(!a.bays.enabled(i)||!b.bays.enabled(j))return null;
        var src=a.bays.rules[i];var dst=b.bays.rules[j];
        if(src.mode!=Mode.SUPPLY||dst.mode!=Mode.DEMAND||!src.lane.equals(dst.lane)||
                !LogisticsMath.sharesNetwork(a.factoryTeam(),src.publicLane,b.factoryTeam(),dst.publicLane))return null;
        var cargo=a.bays.cargo(i);
        if(!a.bays.valid(i,cargo)||!b.bays.valid(j,cargo))return null;
        var current=b.bays.cargo(j);
        var v=a.getLevel()==b.getLevel()?Vehicle.DRONE:
            location(a).system()>=0&&location(b).system()>=0&&location(a).system()!=location(b).system()
                ?Vehicle.WARP:Vehicle.VESSEL;
        if(!route(a,b,v,back))return null;
        int pending=db.pending(b.address(),j);
        int basePayload=v.payload(cargo.liquid(),unlocked(a,"logistics_autonomy"));
        int infSpeed=a.getLevel() instanceof net.minecraft.server.level.ServerLevel sl
            ? plan.sencly.research.Research.infiniteLevel(sl,a.factoryTeam(),plan.sencly.research.InfiniteTech.Track.LOGISTICS_SPEED) : 0;
        int payload=plan.sencly.research.InfiniteTech.Track.LOGISTICS_SPEED.scale(basePayload,infSpeed);
        // Samples can acquire a receipt on landing. Check stackability using the destination form.
        var incoming=current.empty()||!v.vessel()?cargo:
            db.orders.quote((ServerLevel)b.getLevel(),v,a.address(),b.address(),cargo);
        int n=LogisticsMath.amount(cargo.amount()-a.bays.outbound[i],src.reserve,current.amount(),dst.target,
            b.bays.room(j,incoming),pending,Math.max(src.minimum,dst.minimum),payload);
        if(n<1)return null;
        long demandScore=LogisticsMath.priority(dst.priority,dst.served,now);
        long supplyScore=LogisticsMath.priority(src.priority,src.served,now);
        return new Match(a,i,b,j,cargo.count(n),v,2*demandScore+supplyScore);
    }
    private Match best(TowerBE a,TowerBE backTo,long now,TowerBE.DispatchBatch batch){
        Match best=null;
        boolean warp=hasWarp(a);
        var location=location(a);
        for(int i=0;i<FreightSlots.SLOTS;i++){
            var r=a.bays.rules[i];
            if(r.mode!=Mode.SUPPLY||!a.bays.enabled(i)||a.bays.available(i)<r.minimum)continue;
            var keys=index.query(location,commodity(r,i,a.bays.cargo(i).id()),warp||backTo!=null);
            for(var bay:keys){
                var b=get(bay.seal());
                if(b==null||b==a||backTo!=null&&b!=backTo)continue;
                var match=check(a,i,b,bay.index(),now,backTo!=null);
                if(match!=null&&(best==null||match.priority>best.priority)
                        &&(batch==null||batch.fits(match.vehicle,b.address())))best=match;
            }
        }
        return best;
    }
    void tick(long now){
        while(!queue.isEmpty()&&queue.peekFirst().due<=now)depart(queue.removeFirst(),now);
        if(offers.isEmpty())return;
        for(var id:offers){
            if(!db.available()||staged.contains(id))continue;
            var port=get(id);
            if(port==null||!LogisticsMath.canDispatchAt(port.dispatch,now)||(port.droneCount()==0&&port.vesselCount()==0))continue;
            var batch=port.new DispatchBatch();
            while(batch.available()){
                var plan=best(port,null,now,batch);
                if(plan==null)break;
                var booking=new Booking(now+10,port.address(),plan.i,plan.b.address(),plan.j,plan.lot,plan.vehicle);
                batch.reserve(booking.vehicle,booking.b);
                queue.addLast(booking);staged.add(id);
                port.bays.outbound[plan.i]+=plan.lot.amount();
                db.reserve(booking.b,booking.j,booking.cargo.amount());
            }
        }
        offers.clear();
    }
    private void depart(Booking book,long now){
        var a=get(book.a.seal());var b=get(book.b.seal());
        staged.remove(book.a.seal());
        db.reserve(book.b,book.j,-book.cargo.amount());
        var ref=loaded.get(book.a.seal());
        TowerBE old=ref==null?null:ref.get();
        if(old!=null)old.bays.outbound[book.i]=Math.max(0,old.bays.outbound[book.i]-book.cargo.amount());
        if(!db.available()||a==null||b==null||!book.a.equals(a.address())||!book.b.equals(b.address())
                ||!a.canDepart(now))return;
        var check=check(a,book.i,b,book.j,now,false);
        if(check==null||check.vehicle!=book.vehicle||!check.lot.same(book.cargo)
            ||check.lot.amount()<book.cargo.amount()||book.cargo.amount()<Math.max(a.bays.rules[book.i].minimum,
                b.bays.rules[book.j].minimum))return;
        int slot=book.vehicle.vessel()?SLOT_VESSELS:SLOT_DRONES;
        var carrier=a.getItem(slot).copyWithCount(1);
        int infSpeed=a.getLevel() instanceof net.minecraft.server.level.ServerLevel sl
            ? plan.sencly.research.Research.infiniteLevel(sl,a.factoryTeam(),plan.sencly.research.InfiniteTech.Track.LOGISTICS_SPEED) : 0;
        int speedPct=plan.sencly.research.InfiniteTech.Track.LOGISTICS_SPEED.bonusPercent(infSpeed);
        var job=FreightTicket.tower(db.nextId(),book.vehicle,a,book.i,b,book.j,book.cargo,carrier,now,speedPct);
        if(!a.bays.take(book.i,book.cargo))return;
        a.removeItem(slot,1);
        if(book.vehicle==Vehicle.WARP)a.removeItem(SLOT_WARP,2);
        job.orbital=a.depart(book.vehicle,book.b,now);
        a.bays.rules[book.i].served=now;b.bays.rules[book.j].served=now;
        a.setChanged();b.setChanged();db.launch(job);
    }
    /** A paid return leg can carry a second, separately signed load once automation is researched. */
    boolean backhaul(FreightTicket t,TowerBE a,long now){
        if(t.leg!=FreightTicket.Leg.OUTBOUND||t.external||!unlocked(a,"logistics_autonomy")
            ||!LogisticsMath.canDispatchAt(a.dispatch,now))return false;
        var b=get(t.base.seal());
        if(b==null||!t.base.equals(b.address()))return false;
        var m=best(a,b,now,null);
        if(m==null||m.vehicle!=t.vehicle||!a.bays.take(m.i,m.lot))return false;
        a.debit(m.vehicle.landing(),false);a.dispatch=now;a.bays.rules[m.i].served=now;b.bays.rules[m.j].served=now;
        a.setChanged();b.setChanged();t.lane=a.bays.rules[m.i].lane;
        int infSpeed=a.getLevel() instanceof net.minecraft.server.level.ServerLevel sl
            ? plan.sencly.research.Research.infiniteLevel(sl,a.factoryTeam(),plan.sencly.research.InfiniteTech.Track.LOGISTICS_SPEED) : 0;
        t.speedBonus=Math.max(t.speedBonus,plan.sencly.research.InfiniteTech.Track.LOGISTICS_SPEED.bonusPercent(infSpeed));
        t.route(FreightTicket.Leg.BACKHAUL,a.address(),m.i,t.destination,b.address(),m.j,t.home,m.lot,now);
        db.bookInbound(t);
        return true;
    }
}
