package plan.sencly;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import plan.sencly.DysonLedger.*;

/** Stable on-disk identity. Invalid and future schemas are never silently replaced. */
final class OrbitData extends SavedData{
    static final String KEY="sencly_dyson_swarm";
    static final int VERSION=2;
    final DysonLedger ledger=new DysonLedger();
    final OrbitDispatch dispatch=new OrbitDispatch();
    private CompoundTag unknown;
    private boolean conversion;

    static OrbitData get(MinecraftServer s){
        if(!s.isSameThread())throw new IllegalStateException("Orbit ledger needs server thread");
        var storage=s.overworld().getDataStorage();
        var data=storage.get(new Factory<>(OrbitData::new,OrbitData::read),KEY);
        if(data==null){
            data=new OrbitData();
            var file=s.getWorldPath(LevelResource.ROOT).resolve("data").resolve(KEY+".dat");
            if(!java.nio.file.Files.notExists(file)){
                data.unknown=new CompoundTag();
                return data;
            }
            storage.set(KEY,data);
        }
        if(data.conversion)data.convert(s);
        return data;
    }
    boolean writable(){return unknown==null;}
    private void convert(MinecraftServer s){
        if(!writable())return;
        var atlas=WorldAtlas.get(s);
        if(atlas==null)return;
        var star=atlas.stars().getFirst();
        var rows=ledger.deferred.entrySet().iterator();
        while(rows.hasNext()){
            var row=rows.next();
            if(ledger.restore(row.getKey(),star,row.getValue(),s.overworld().getGameTime()))rows.remove();
        }
        conversion=false;setDirty();
    }
    Ring project(UUID owner,SectorAtlas.Star sun,int layer,boolean create){
        if(!writable()||owner==null||sun==null||layer<0||layer>=sun.orbits()||ledger.deferred.containsKey(owner))return null;
        var existing=ledger.get(owner,sun.index(),layer);
        if(existing!=null)return existing;
        if(!create)return null;
        var ring=ledger.open(owner,sun,layer);
        if(ring!=null)setDirty();
        return ring;
    }
    static SectorAtlas.Star star(ServerLevel level,int x){
        var atlas=WorldAtlas.get(level.getServer());
        int index=WorldAtlas.system(level,x);
        return atlas==null||index<0?null:atlas.stars().get(index);
    }
    void update(long time){
        if(!writable())return;
        for(var r:ledger.projects.values())if(r.nextExpiry()<=time&&r.expire(time)>0)setDirty();
        dispatch.settle(this,time);
    }
    static CompoundTag layout(Ring r,boolean full){
        var t=new CompoundTag();
        t.putInt("Ring",r.number);t.putInt("Radius",r.radius);t.putInt("Inclination",r.tilt);
        t.putInt("Longitude",r.longitude);t.putInt("Slots",r.slots);t.putInt("Sails",r.sails);
        t.putInt("Capacity",r.capacity());t.putInt("Light",r.luminosity);
        t.putBoolean("Online",r.enabled);t.putLong("Revision",r.revision);
        int[] grid=new int[r.nodes.size()*6];int k=0;
        for(var n:r.nodes.values()){
            grid[k++]=n.socket;grid[k++]=n.anchor;grid[k++]=n.cost;grid[k++]=n.paid;
            grid[k++]=n.health(r.operating);grid[k++]=n.refund();
        }
        t.putIntArray("Grid",grid);
        if(full){
            t.putLong("Run",r.operating);t.putInt("Target",r.quota);t.putInt("Issued",r.issued);
            t.putInt("Work",r.selected);t.putInt("Support",r.support);t.putBoolean("Extend",r.extend);
            t.putBoolean("Auto",r.replenish);t.putLong("Launched",r.launched);t.putLong("Rockets",r.rockets);
            t.putLong("Lifetime",r.life());t.putLong("Expiry",r.nextExpiry());
            t.putInt("Power",r.power());t.putInt("Built",r.built());
        }
        return t;
    }
    private static CompoundTag project(Key key,Ring r){
        var t=layout(r,true);
        t.putUUID("Team",key.team());t.putInt("System",key.system());
        long[] service=new long[r.nodes.size()];int i=0;
        for(var n:r.nodes.values())service[i++]=n.recovered?~n.serviced:n.serviced;
        t.putLongArray("Service",service);
        long[] lots=new long[2*r.batches.size()];i=0;
        for(var row:r.batches.entrySet()){lots[i++]=row.getKey();lots[i++]=row.getValue();}
        t.putLongArray("Launches",lots);
        return t;
    }
    private static void require(boolean valid){if(!valid)throw new IllegalArgumentException("Invalid orbital project");}
    private void readProject(CompoundTag t){
        var key=new Key(t.getUUID("Team"),t.getInt("System"),t.getInt("Ring"));
        int light=t.getInt("Light");
        require(key.system()>=0&&key.system()<SectorAtlas.SYSTEMS&&key.ring()>=0&&key.ring()<5
            &&!ledger.projects.containsKey(key)&&light>=1000&&light<=2500);
        var r=new Ring(key.ring(),light);
        require(r.draw(t.getInt("Radius"),t.getInt("Inclination"),t.getInt("Longitude")));
        r.operating=Math.max(0,t.getLong("Run"));r.enabled=t.getBoolean("Online");
        r.launched=Math.max(0,t.getLong("Launched"));r.rockets=Math.max(0,t.getLong("Rockets"));
        r.selected=t.getInt("Work");r.support=t.getInt("Support");r.extend=t.getBoolean("Extend");
        r.revision=Math.max(1,t.getLong("Revision"));r.replenish=t.getBoolean("Auto");
        int[] grid=t.getIntArray("Grid");long[] service=t.getLongArray("Service");
        require(grid.length==6*service.length&&r.slots==t.getInt("Slots")&&service.length<=r.slots);
        for(int i=0;i<service.length;i++){
            int k=i*6,pos=grid[k],anchor=grid[k+1],cost=grid[k+2],paid=grid[k+3];
            require(pos>=0&&pos<r.slots&&anchor>=-1&&anchor<r.slots&&anchor!=pos&&cost>0&&cost<=128
                &&paid>0&&paid<=cost&&!r.nodes.containsKey(pos));
            long age=service[i]<0?~service[i]:service[i];
            require(age<=r.operating);
            r.nodes.put(pos,new Node(pos,anchor,cost,paid,age,service[i]<0));
        }
        for(var n:r.nodes.values())if(n.anchor>=0)require(r.nodes.containsKey(n.anchor)&&r.nodes.get(n.anchor).built());
        r.quota=Math.clamp(t.getInt("Target"),0,r.capacity());
        r.issued=Math.clamp(t.getInt("Issued"),0,12000);
        long[] batches=t.getLongArray("Launches");
        require(batches.length%2==0&&batches.length<=24000);
        for(int i=0;i<batches.length;i+=2){
            long born=batches[i],count=batches[i+1];
            require(count>0&&count<=12000&&born>=0&&born<Long.MAX_VALUE-r.life()&&!r.batches.containsKey(born));
            r.batches.put(born,(int)count);r.sails+=(int)count;
        }
        require(r.sails==t.getInt("Sails")&&r.sails<=12000);
        ledger.projects.put(key,r);
    }
    private static Legacy legacy(CompoundTag t){
        return new Legacy(Math.max(0,t.getInt("ActiveSails")),Math.max(0,t.getInt("TotalLaunched")),
                Math.max(0,t.getInt("ActiveNodes")),Math.max(0,t.getInt("TotalRockets")));
    }
    private static CompoundTag legacy(Legacy old){
        var t=new CompoundTag();
        t.putInt("ActiveSails",old.sails());t.putInt("TotalLaunched",old.launches());
        t.putInt("ActiveNodes",old.nodes());t.putInt("TotalRockets",old.rockets());return t;
    }
    static OrbitData read(CompoundTag tag,HolderLookup.Provider lookup){
        var data=new OrbitData();
        try{
            if(tag.contains("Schema")){
                require(tag.getInt("Schema")==VERSION&&tag.contains("Projects",Tag.TAG_LIST));
                for(var row:tag.getList("Projects",Tag.TAG_COMPOUND))data.readProject((CompoundTag)row);
                if(tag.hasUUID("Adopted"))data.ledger.adopter=tag.getUUID("Adopted");
            }else data.conversion=true;
            data.ledger.unowned=legacy(tag);
            for(var row:tag.getList("Teams",Tag.TAG_COMPOUND)){
                var old=(CompoundTag)row;
                var value=legacy(old);
                if(!value.empty()){
                    require(data.ledger.deferred.putIfAbsent(old.getUUID("Id"),value)==null);
                    data.conversion=true;
                }
            }
        }catch(RuntimeException failure){
            data=new OrbitData();data.unknown=tag.copy();
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider lookup){
        if(!writable())return unknown.copy();
        tag.putInt("Schema",VERSION);
        tag.merge(legacy(ledger.unowned));
        if(ledger.adopter!=null)tag.putUUID("Adopted",ledger.adopter);
        var pending=new ListTag();
        ledger.deferred.forEach((owner,old)->{var t=legacy(old);t.putUUID("Id",owner);pending.add(t);});
        tag.put("Teams",pending);
        var rings=new ListTag();ledger.projects.forEach((key,r)->rings.add(project(key,r)));
        tag.put("Projects",rings);return tag;
    }
}
