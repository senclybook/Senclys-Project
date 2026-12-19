package plan.sencly;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.*;

/** One short-haul manifest travels as a single batch. No inventory change by itself advances a milestone. */
final class ShuttleOrder {
    enum Material{
        IRON(Items.RAW_IRON,Items.IRON_INGOT),COPPER(Items.RAW_COPPER,Items.COPPER_INGOT);
        final Item raw,product;
        Material(Item input,Item output){raw=input;product=output;}
        static Material get(int index){return index==1?COPPER:IRON;}
    }
    enum Status{
        LINK,DISTANCE,IDLE,MINING,SMELTING,FILL,COAL,UNLOADED,NOSPACE,LOADED,LOCAL_PROCESS,SIGNED,PAUSED
    }
    final UUID id,team;
    UUID origin,target;
    Material material=Material.IRON;
    int quantity=16,reserve,mined,made,accepted;
    long ticket;
    boolean paused,remote,arrived;
    Status status=Status.LINK;
    ShuttleOrder(UUID id,UUID team){this.id=id;this.team=team;}
    Item loading(){return remote?material.raw:material.product;}
    boolean mutable(){return ticket==0&&!arrived;}
    boolean complete(){return arrived&&accepted>=quantity&&made>=quantity;}
    boolean ready(){return mutable()&&!paused&&mined>=quantity&&(remote||made>=quantity);}
    void configure(Material mat,int count,int keep,boolean atDestination,UUID src,UUID dest){
        if(!mutable())return;
        if(material!=mat||!Objects.equals(origin,src))mined=made=0;
        if(remote!=atDestination)made=0;
        origin=src;target=dest;remote=atDestination;material=mat;
        quantity=Math.clamp(count,1,64);reserve=Math.clamp(keep,0,4096);
        mined=Math.min(mined,quantity);made=Math.min(made,quantity);
    }
    boolean sign(long flight){
        if(flight==0||ticket!=flight||arrived)return false;
        arrived=true;accepted=quantity;status=remote?Status.LOCAL_PROCESS:Status.SIGNED;
        return true;
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putUUID("Key",id);t.putUUID("Team",team);
        if(origin!=null)t.putUUID("Origin",origin);
        if(target!=null)t.putUUID("Target",target);
        t.putInt("Material",material.ordinal());t.putInt("Quantity",quantity);
        t.putInt("Reserve",reserve);t.putInt("Mined",mined);t.putInt("Made",made);
        t.putInt("Accepted",accepted);t.putLong("Ticket",ticket);t.putBoolean("Arrived",arrived);
        t.putBoolean("Remote",remote);t.putBoolean("Paused",paused);
        t.putInt("Status",status.ordinal());return t;
    }
    static ShuttleOrder load(CompoundTag tag){
        if(!tag.hasUUID("Key")||!tag.hasUUID("Team"))return null;
        var o=new ShuttleOrder(tag.getUUID("Key"),tag.getUUID("Team"));
        o.configure(Material.get(tag.getInt("Material")),tag.getInt("Quantity"),tag.getInt("Reserve"),
            tag.getBoolean("Remote"),tag.hasUUID("Origin")?tag.getUUID("Origin"):null,
            tag.hasUUID("Target")?tag.getUUID("Target"):null);
        o.mined=Math.clamp(tag.getInt("Mined"),0,o.quantity);
        o.made=Math.clamp(tag.getInt("Made"),0,o.quantity);
        o.accepted=Math.clamp(tag.getInt("Accepted"),0,o.quantity);
        o.ticket=Math.max(0,tag.getLong("Ticket"));o.arrived=tag.getBoolean("Arrived");
        o.paused=tag.getBoolean("Paused");
        o.status=Status.values()[Math.clamp(tag.getInt("Status"),0,Status.values().length-1)];
        return o;
    }
}
