package plan.sencly;

import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import plan.sencly.LogisticsTower.TowerBE;
import plan.sencly.research.Research;
import static plan.sencly.FreightTicket.Delay.*;
import static plan.sencly.FreightTicket.Leg.*;

/** Atomic landings on the server thread. A failed landing leaves payload and carrier in the ticket. */
final class FreightLanding {
    private FreightLanding(){}
    static void refund(FreightNetwork db,FreightTicket t,long now){
        if(!t.delivering())return;
        db.unsignExternal(t);
        db.releaseInbound(t);
        t.route(REFUND,t.to,t.targetSlot,t.destination,t.from,t.sourceSlot,t.origin,t.load,now);
        db.setDirty();
    }
    private static boolean waitFor(FreightNetwork db,FreightTicket t,long now,FreightTicket.Delay delay){
        t.delay=delay;
        if(t.delivering()&&delay!=UNLOADED&&now-t.finish>=1200)refund(db,t,now);
        return false;
    }
    private static void home(FreightTicket t,long now){
        t.route(HOME,t.to,-1,t.destination,t.base,-1,t.home,CargoLot.EMPTY,now);
        if(t.from.equals(t.base))t.finish=now;
    }
    private static boolean park(FreightTicket t,TowerBE dest){
        int slot=t.vehicle.vessel()?LogisticsTower.SLOT_VESSELS:LogisticsTower.SLOT_DRONES;
        int cap=t.vehicle.vessel()?LogisticsMath.MAX_VESSELS:LogisticsMath.MAX_DRONES;
        var stock=dest.getItem(slot);
        if(!stock.isEmpty()&&(!ItemStack.isSameItemSameComponents(stock,t.carrier)||stock.getCount()>=cap)){
            t.delay=FLEET;return false;
        }
        dest.setItem(slot,t.carrier.copyWithCount(stock.getCount()+1));dest.setChanged();
        return true;
    }
    private static boolean shuttle(ServerLevel level,FreightNetwork db,FreightTicket t,Warehouse.Stock warehouse,long now){
        if(t.leg==HOME)return true;
        var order=db.orders.find(t.base.team(),t.order);
        if(t.delivering()&&(order==null||!order.expects(t)))return waitFor(db,t,now,CHANGED);
        var inbound=t.delivering()?db.orders.marked(level,t):t.load;
        if(!FreightOrders.store(warehouse,inbound.item(),true))return waitFor(db,t,now,CAPACITY);
        warehouse.setChanged();
        if(t.delivering())db.orders.delivered(level,t);else db.orders.returned(t);
        // A shuttle has no detachable carrier. Its reusable launch rail remains on the origin dock.
        return true;
    }
    static boolean land(MinecraftServer s,FreightNetwork db,FreightMarket market,FreightTicket t,long now){
        if(now<t.finish)return false;
        if(!t.to.active(s))return waitFor(db,t,now,UNLOADED);
        var dest=t.to.resolve(s);
        if(dest==null)return waitFor(db,t,now,LOST);
        var world=t.to.level(s);
        if(t.order!=null&&dest instanceof Warehouse.Stock stock)return shuttle(world,db,t,stock,now);
        if(!(dest instanceof TowerBE tower)||!tower.online())return waitFor(db,t,now,REPAIR);
        if(t.leg==HOME)return park(t,tower);
        var bays=tower.bays;
        int i=t.targetSlot;
        if(!bays.enabled(i))return waitFor(db,t,now,CHANGED);
        if(t.leg==REFUND){
            if(!bays.put(i,t.load)){
                boolean stored=false;
                for(int slot=0;slot<FreightSlots.SLOTS;slot++)if(bays.rules[slot].mode==LogisticsMath.Mode.STORAGE
                        &&bays.put(slot,t.load)){stored=true;break;}
                if(!stored)return waitFor(db,t,now,CAPACITY);
            }
            home(t,now);
            return t.finish<=now&&park(t,tower);
        }
        var rule=bays.rules[i];
        if(rule.mode!=LogisticsMath.Mode.DEMAND||!t.lane.equals(rule.lane)||!bays.valid(i,t.load)
                ||t.external&&!rule.publicLane)return waitFor(db,t,now,CHANGED);
        int cost=t.vehicle.landing();
        if(tower.energy<cost)return waitFor(db,t,now,POWER);
        var inbound=db.orders.marked(world,t);
        if(!bays.put(i,inbound))return waitFor(db,t,now,CAPACITY);
        if(db.releaseInbound(t))bays.signed(i,inbound);
        tower.debit(cost,false);tower.tripsTotal++;rule.served=now;tower.setChanged();
        if(!t.external){
            UUID team=t.to.team();
            Research.record(world,team,"delivery");
            if(t.leg==BACKHAUL)Research.record(world,team,"return_load");
            if(t.vehicle==LogisticsMath.Vehicle.WARP){
                Research.record(world,team,"stellar_delivery");
                if(t.orbital&&t.leg==OUTBOUND&&t.from.world().equals(Level.OVERWORLD.location().toString())
                        &&WorldAtlas.system(world,tower.getBlockPos().getX())>=1)
                    Research.record(world,team,"solar_trade");
            }
            if(t.vehicle==LogisticsMath.Vehicle.DRONE)Research.record(world,team,"drone_handover");
            if(inbound.liquid())Research.record(world,team,inbound.gas()?"gas_delivery":"liquid_delivery");
            if(t.sample(world)){
                // Re-shipping a stamped sample must not revive a consumed proof.
                if(!inbound.same(t.load))db.orders.proof(team,inbound);
                Research.record(world,team,"freight_return");
            }
            if(world.dimension()==Level.OVERWORLD){
                var front=Route.get(world).front;
                if(front!=null&&front.distSqr(tower.getBlockPos())<=48*48)Research.record(world,team,"field_supply");
            }
        }
        if(market.backhaul(t,tower,now))return false;
        home(t,now);
        return t.finish<=now&&park(t,tower);
    }
}
