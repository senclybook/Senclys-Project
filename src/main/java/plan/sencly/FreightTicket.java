package plan.sencly;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import plan.sencly.LogisticsMath.Vehicle;
import plan.sencly.LogisticsTower.TowerBE;
import plan.sencly.multiblock.MultiblockHost;

/** One durable record owns both the carrier and its load, including during unloaded legs. */
final class FreightTicket{
    enum Leg{OUTBOUND,BACKHAUL,REFUND,HOME}
    enum Delay{NONE,UNLOADED,CHANGED,CAPACITY,POWER,REPAIR,LOST,FLEET}
    long id;
    final UUID order;
    final FreightAddress base;
    final Vehicle vehicle;
    final ItemStack carrier;
    FreightAddress from,to;
    int sourceSlot,targetSlot;
    BlockPos origin,destination,home;
    CargoLot load;
    Leg leg=Leg.OUTBOUND;
    Delay delay=Delay.NONE;
    String lane;
    long start,finish;
    int speedBonus;
    boolean external,orbital;
    CourierEntity visual;

    private FreightTicket(long number,UUID order,Vehicle v,FreightAddress owner,ItemStack carrier){
        id=number;this.order=order;vehicle=v;base=owner;this.carrier=carrier;
    }
    static BlockPos dock(TowerBE tower,int sign){
        boolean large=tower.isInterstellar();
        var p=tower.getBlockPos();
        if(MultiblockHost.version(tower)==1)return p.above(large?9:5);
        var pad=tower.preferredFacing().toWorld(MultiblockHost.toPos(p),sign*(large?11:4),large?14:10,large?7:4);
        return MultiblockHost.toBlockPos(pad);
    }
    static FreightTicket tower(long number,Vehicle v,TowerBE a,int i,TowerBE b,int j,CargoLot lot,
            ItemStack carrier,long now){
        return tower(number,v,a,i,b,j,lot,carrier,now,0);
    }
    static FreightTicket tower(long number,Vehicle v,TowerBE a,int i,TowerBE b,int j,CargoLot lot,
            ItemStack carrier,long now,int speedBonusPct){
        var t=new FreightTicket(number,null,v,a.address(),carrier);
        t.speedBonus=Math.max(0,speedBonusPct);
        t.home=dock(a,-1);
        t.route(Leg.OUTBOUND,a.address(),i,t.home,b.address(),j,dock(b,1),lot,now);
        t.lane=a.bays.rules[i].lane;
        t.external=!a.factoryTeam().equals(b.factoryTeam());
        return t;
    }
    static FreightTicket shuttle(long number,FreightAddress a,FreightAddress b,CargoLot lot,UUID order,long now){
        var t=new FreightTicket(number,order,Vehicle.SHUTTLE,a,ItemStack.EMPTY);
        t.home=a.block().above();
        t.lane="";t.route(Leg.OUTBOUND,a,-1,t.home,b,-1,b.block().above(),lot,now);
        return t;
    }
    void route(Leg next,FreightAddress a,int i,BlockPos origin,FreightAddress b,int j,BlockPos dest,CargoLot cargo,long now){
        dismiss();
        leg=next;from=a;sourceSlot=i;this.origin=origin;to=b;targetSlot=j;destination=dest;
        int baseDur=vehicle.duration(a.distance(b));
        int dur=speedBonus>0?Math.max(20,(int)Math.round(baseDur*100.0/(100.0+speedBonus))):baseDur;
        start=now;finish=now+dur;load=cargo;delay=Delay.NONE;
    }
    void dismiss(){
        if(visual!=null&&!visual.isRemoved())visual.discard();
        visual=null;
    }
    boolean delivering(){return leg==Leg.OUTBOUND||leg==Leg.BACKHAUL;}
    boolean sample(ServerLevel world){
        return delivering()&&!external&&sample(world,vehicle,from,to,load);
    }
    static boolean sample(ServerLevel world,Vehicle vehicle,FreightAddress from,FreightAddress to,CargoLot load){
        if(!vehicle.vessel()||load.liquid()||load.empty()||!from.team().equals(to.team())
                ||world.dimension()!=Level.OVERWORLD||!to.world().equals(Level.OVERWORLD.location().toString()))return false;
        var atlas=WorldAtlas.get(world.getServer());
        return atlas!=null&&atlas.find(from.world()).map(p->SampleOrigin.from(load.item(),p)).orElse(false);
    }
    CompoundTag save(HolderLookup.Provider lookup){
        var t=new CompoundTag();
        t.putLong("ID",id);if(order!=null)t.putUUID("Order",order);
        t.putString("Leg",leg.name());t.putString("Delay",delay.name());t.putString("Vehicle",vehicle.name());
        t.put("Base",base.save());t.put("From",from.save());t.put("To",to.save());
        t.putInt("Withdraw",sourceSlot);t.putInt("Unload",targetSlot);t.putBoolean("External",external);t.putBoolean("OrbitalFE",orbital);
        t.putLong("Pad",home.asLong());t.putLong("Departure",origin.asLong());t.putLong("Arrival",destination.asLong());
        t.putString("Lane",lane);t.putLong("Start",start);t.putLong("Finish",finish);
        if(speedBonus>0)t.putInt("SpeedBonus",speedBonus);
        if(!carrier.isEmpty())t.put("Carrier",carrier.save(lookup));
        if(!load.empty())t.put("Cargo",load.save(lookup));
        return t;
    }
    static FreightTicket read(HolderLookup.Provider lookup,CompoundTag tag){
        try{
            var car=ItemStack.parseOptional(lookup,tag.getCompound("Carrier"));
            var v=Vehicle.valueOf(tag.getString("Vehicle"));
            var row=new FreightTicket(tag.getLong("ID"),tag.hasUUID("Order")?tag.getUUID("Order"):null,v,
                FreightAddress.load(tag.getCompound("Base")),car);
            row.from=FreightAddress.load(tag.getCompound("From"));row.to=FreightAddress.load(tag.getCompound("To"));
            if(row.id<=0||row.base==null||row.from==null||row.to==null)return null;
            row.sourceSlot=tag.getInt("Withdraw");row.targetSlot=tag.getInt("Unload");
            row.external=tag.getBoolean("External");row.orbital=tag.getBoolean("OrbitalFE");row.lane=tag.getString("Lane");
            row.home=BlockPos.of(tag.getLong("Pad"));row.origin=BlockPos.of(tag.getLong("Departure"));
            row.destination=BlockPos.of(tag.getLong("Arrival"));
            row.start=tag.getLong("Start");row.finish=tag.getLong("Finish");
            row.speedBonus=Math.max(0,tag.getInt("SpeedBonus"));
            row.leg=Leg.valueOf(tag.getString("Leg"));row.delay=Delay.valueOf(tag.getString("Delay"));
            row.load=CargoLot.load(lookup,tag.getCompound("Cargo"));
            if(row.finish<row.start||row.load.empty()!=(row.leg==Leg.HOME)
                    ||row.load.amount()>row.load.limit()||row.load.amount()<0)return null;
            if(v==Vehicle.SHUTTLE){
                if(row.order==null||!car.isEmpty()||row.load.liquid())return null;
            }else if(row.order!=null||car.getCount()!=1||
                    !car.is(v.vessel()?LogisticsTower.VESSEL.get():LogisticsTower.DRONE.get())
                    ||row.leg!=Leg.HOME&&(row.sourceSlot<0||row.sourceSlot>=FreightSlots.SLOTS
                    ||row.targetSlot<0||row.targetSlot>=FreightSlots.SLOTS))return null;
            return row;
        }catch(RuntimeException malformed){return null;}
    }
}
