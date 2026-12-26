package plan.sencly;

import java.util.*;

/** Demand-side indexes. A local flight only searches the nine adjacent range districts. */
final class LaneIndex {
    private static final UUID PUBLIC=new UUID(0L,0L);
    record Port(UUID seal,UUID team,String dimension,int system,int x,int z,boolean orbital){}
    record Bay(UUID seal,int index){}
    record Commodity(String route,String id,int kind,boolean shared){}
    private record Key(UUID owner,String region,int x,int z,String route,String cargo,int kind){}
    private record Posting(Key key,Bay bay){}
    private final Map<Key,Set<Bay>> lanes=new HashMap<>();
    private final Map<UUID,List<Posting>> entries=new HashMap<>();
    private static int tile(int p){return Math.floorDiv(p,LogisticsMath.EXTENDED_RANGE);}
    private static Key key(UUID team,String area,int x,int z,Commodity item,String id){
        return new Key(team,area,x,z,item.route,id,item.kind);
    }
    private void post(Key key,Bay bay){
        if(lanes.computeIfAbsent(key,k->new LinkedHashSet<>()).add(bay))
            entries.computeIfAbsent(bay.seal,k->new ArrayList<>()).add(new Posting(key,bay));
    }
    void remove(UUID seal){
        var postings=entries.remove(seal);if(postings==null)return;
        for(var row:postings){
            var set=lanes.get(row.key);set.remove(row.bay);
            if(set.isEmpty())lanes.remove(row.key);
        }
    }
    void demand(Port port,int slot,Commodity item){
        var bay=new Bay(port.seal,slot);
        add(port,bay,item,port.team);
        if(item.shared)add(port,bay,item,PUBLIC);
    }
    private void add(Port p,Bay bay,Commodity item,UUID team){
        post(key(team,p.dimension,tile(p.x),tile(p.z),item,item.id),bay);
        if(p.orbital)post(key(team,"system",p.system,0,item,item.id),bay);
    }
    Set<Bay> query(Port source,Commodity item,boolean canWarp){
        Set<Bay> matches=new LinkedHashSet<>();
        gather(source,item,canWarp,source.team,matches);
        if(item.shared)gather(source,item,canWarp,PUBLIC,matches);
        return matches;
    }
    private void gather(Port p,Commodity item,boolean warp,UUID team,Set<Bay> out){
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)
            addMatches(team,p.dimension,tile(p.x)+dx,tile(p.z)+dz,item,out);
        if(p.orbital){
            addMatches(team,"system",p.system,0,item,out);
            if(warp&&p.system>=0)for(int i=0;i<SectorAtlas.SYSTEMS;i++)
                if(i!=p.system)addMatches(team,"system",i,0,item,out);
        }
    }
    private void addMatches(UUID team,String region,int x,int z,Commodity item,Set<Bay> out){
        var direct=lanes.get(key(team,region,x,z,item,item.id));
        if(direct!=null)out.addAll(direct);
        var any=lanes.get(key(team,region,x,z,item,""));
        if(any!=null)out.addAll(any);
    }
    int size(){return entries.size();}
}
