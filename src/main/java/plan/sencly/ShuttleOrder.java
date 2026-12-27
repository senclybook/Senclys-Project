package plan.sencly;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;

/** Each dispatch has a unique ticket. The order can remain as a standing instruction after signature. */
final class ShuttleOrder {
    enum Status{
        LINK,DISTANCE,IDLE,MINING,SMELTING,FILL,COAL,UNLOADED,NOSPACE,LOADED,LOCAL_PROCESS,SIGNED,PAUSED,
        RECIPE_CHANGED,RESEARCH,RENEW
    }
    final UUID id,team;
    UUID origin,target;
    FreightAddress deliveredAt;
    ShuttleSpec spec=ShuttleSpec.IRON;
    // Quantities use recipe batches. Mined and made track physical ore units. Accepted tracks physical freight.
    int quantity=16,reserve,mined,made,accepted;
    long ticket,completed,units,lastTicket,renewAt;
    boolean paused,remote,arrived,repeat;
    Status status=Status.LINK;
    ShuttleOrder(UUID id,UUID team){this.id=id;this.team=team;}
    int rawGoal(){return spec.input()*quantity;}
    int loadSize(){return (remote?spec.input():spec.output())*quantity;}
    Item loading(){return remote?spec.raw():spec.product();}
    boolean mutable(){return ticket==0&&!arrived;}
    boolean complete(){return arrived&&accepted>=loadSize()&&made>=rawGoal();}
    /** The origin owns extraction evidence, the route owns totals. Never rewind the ticket watermark. */
    void endpoints(UUID src,UUID dest){
        boolean moved=!Objects.equals(origin,src);
        if(moved)mined=made=0;
        if(moved||!Objects.equals(target,dest))completed=units=0;
        origin=src;target=dest;
    }
    void configure(ShuttleSpec next,int count,int keep,boolean atDestination,UUID src,UUID dest,boolean loop){
        if(!mutable())return;
        endpoints(src,dest);
        if(!spec.equals(next))mined=made=0;
        if(!spec.equals(next)||repeat!=loop||remote!=atDestination)completed=units=0;
        if(remote!=atDestination)made=0;
        remote=atDestination;spec=next;repeat=loop;
        quantity=Math.clamp(count,1,next.maximum(remote));reserve=Math.clamp(keep,0,4096);
        mined=Math.min(mined,rawGoal());made=Math.min(made,mined);
    }
    boolean expects(FreightTicket flight){
        if(flight==null||arrived||ticket<=lastTicket||ticket!=flight.id||!id.equals(flight.order))return false;
        if(flight.external||flight.vehicle!=LogisticsMath.Vehicle.SHUTTLE||flight.leg!=FreightTicket.Leg.OUTBOUND)return false;
        return flight.base.equals(flight.from)&&team.equals(flight.from.team())&&team.equals(flight.to.team())
            &&flight.from.seal().equals(origin)&&flight.to.seal().equals(target)&&!origin.equals(target)
            &&flight.load.item().is(loading())&&flight.load.amount()==loadSize();
    }
    boolean sign(FreightTicket flight){
        if(!expects(flight))return false;
        arrived=true;accepted=loadSize();deliveredAt=flight.to;
        status=remote?Status.LOCAL_PROCESS:Status.SIGNED;
        return true;
    }
    boolean finish(long now){
        if(!complete()||ticket<=lastTicket)return false;
        lastTicket=ticket;
        completed=completed==Long.MAX_VALUE?completed:completed+1;
        units=units>Long.MAX_VALUE-accepted?Long.MAX_VALUE:units+accepted;
        status=Status.SIGNED;renewAt=now+60;
        return true;
    }
    void renew(){
        if(!complete()||ticket!=lastTicket)return;
        arrived=false;accepted=mined=made=0;ticket=0;deliveredAt=null;renewAt=0;
        status=Status.MINING;
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putUUID("Key",id);t.putUUID("Team",team);
        if(origin!=null)t.putUUID("Origin",origin);
        if(target!=null)t.putUUID("Target",target);
        spec.write(t);
        t.putInt("Quantity",quantity);
        t.putInt("Reserve",reserve);t.putInt("Mined",mined);t.putInt("Made",made);
        t.putInt("Accepted",accepted);t.putLong("Ticket",ticket);t.putBoolean("Arrived",arrived);
        t.putBoolean("Remote",remote);t.putBoolean("Paused",paused);t.putBoolean("Loop",repeat);
        t.putLong("Completed",completed);t.putLong("Units",units);t.putLong("LastTicket",lastTicket);
        t.putLong("Renew",renewAt);
        if(deliveredAt!=null)t.put("Receipt",deliveredAt.save());
        t.putInt("Status",status.ordinal());return t;
    }
    static ShuttleOrder load(CompoundTag tag){
        if(!tag.hasUUID("Key")||!tag.hasUUID("Team"))return null;
        var o=new ShuttleOrder(tag.getUUID("Key"),tag.getUUID("Team"));
        var plan=ShuttleSpec.read(tag);
        if(plan==null)return null;
        o.configure(plan,tag.getInt("Quantity"),tag.getInt("Reserve"),tag.getBoolean("Remote"),
            tag.hasUUID("Origin")?tag.getUUID("Origin"):null,tag.hasUUID("Target")?tag.getUUID("Target"):null,tag.getBoolean("Loop"));
        o.mined=Math.clamp(tag.getInt("Mined"),0,o.rawGoal());
        o.made=Math.clamp(tag.getInt("Made"),0,o.rawGoal());
        o.accepted=Math.clamp(tag.getInt("Accepted"),0,o.loadSize());
        o.ticket=Math.max(0,tag.getLong("Ticket"));o.arrived=tag.getBoolean("Arrived");
        o.paused=tag.getBoolean("Paused");
        o.completed=Math.max(0,tag.getLong("Completed"));o.units=Math.max(0,tag.getLong("Units"));
        o.lastTicket=Math.max(0,tag.getLong("LastTicket"));o.renewAt=Math.max(0,tag.getLong("Renew"));
        if(tag.contains("Receipt"))o.deliveredAt=FreightAddress.load(tag.getCompound("Receipt"));
        // A completed single-run contract from an earlier save must not pay out a second time.
        if(o.complete()&&!tag.contains("LastTicket")){o.lastTicket=o.ticket;o.completed=1;o.units=o.accepted;}
        o.status=Status.values()[Math.clamp(tag.getInt("Status"),0,Status.values().length-1)];
        return o;
    }
}
