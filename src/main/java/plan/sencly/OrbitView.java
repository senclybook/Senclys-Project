package plan.sencly;

import java.util.*;
import net.minecraft.nbt.*;

/** Client snapshots contain only geometry for the observer's team and current star. */
public final class OrbitView{
    private OrbitView(){}
    public record Vertex(int socket,int anchor,int cost,int paid,int health,int refund){
        public boolean complete(){return cost==paid;}
    }
    public record Track(int id,int radius,int tilt,int longitude,int count,int sails,int capacity,boolean online,
                         Map<Integer,Vertex> vertices){
        public static Track read(CompoundTag tag){
            int[] grid=tag.getIntArray("Grid");
            Map<Integer,Vertex> nodes=new LinkedHashMap<>();
            for(int i=0;i+5<grid.length;i+=6)nodes.put(grid[i],
                new Vertex(grid[i],grid[i+1],grid[i+2],grid[i+3],grid[i+4],grid[i+5]));
            return new Track(tag.getInt("Ring"),tag.getInt("Radius"),tag.getInt("Inclination"),
                tag.getInt("Longitude"),tag.getInt("Slots"),tag.getInt("Sails"),tag.getInt("Capacity"),
                tag.getBoolean("Online"),Collections.unmodifiableMap(nodes));
        }
        public int built(){int n=0;for(var v:vertices.values())if(v.complete())n++;return n;}
        public double angle(int index,double ticks){return index*Math.PI*2/count+ticks*.0004*120/radius;}
        public DysonMath.Point point(double angle){
            return DysonMath.point(angle,Math.toRadians(tilt),Math.toRadians(longitude));
        }
    }
    private static volatile int local=-1;
    private static volatile List<Track> tracks=List.of();
    private static volatile SkyEpoch.State skyState=SkyEpoch.State.EMPTY;
    public static int system(){return local;}
    public static List<Track> rings(int system){return system==local?tracks:List.of();}
    public static int sails(){int n=0;for(var t:tracks)n+=t.sails;return n;}
    public static int built(){int n=0;for(var t:tracks)n+=t.built();return n;}
    public static SkyEpoch.State sky(){return skyState;}
    public static void clear(){tracks=List.of();local=-1;skyState=SkyEpoch.State.EMPTY;}
    static void delta(CompoundTag data){
        int system=data.contains("System",Tag.TAG_INT)?data.getInt("System"):local;
        var copy=new TreeMap<Integer,Track>();
        boolean reset=system!=local||data.getBoolean("Reset");
        if(!reset)for(var r:tracks)copy.put(r.id,r);
        for(var row:data.getList("Changed",Tag.TAG_COMPOUND)){
            var track=Track.read((CompoundTag)row);
            if(track.sails==0&&track.vertices.isEmpty())copy.remove(track.id);
            else copy.put(track.id,track);
        }
        tracks=List.copyOf(copy.values());local=system;
        if(data.contains("SkyStage")){
            skyState=new SkyEpoch.State(
                data.getInt("SkyStage"),
                data.getInt("SkySat"),
                data.getInt("SkyArc"),
                data.getInt("SkyFlights"),
                data.getInt("SkyLanes"),
                data.getInt("SkySails"),
                data.getInt("SkyNodes"),
                data.getInt("SkySlots"),
                data.getInt("SkyCollectors"),
                data.getBoolean("SkyStar"));
        }else if(reset)skyState=SkyEpoch.State.EMPTY;
    }
}
