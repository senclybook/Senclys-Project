package plan.sencly;

import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** A server shares one immutable map. Missing or unreadable navigation data never creates a replacement. */
public final class WorldAtlas {
    private WorldAtlas(){}
    private static final Map<MinecraftServer,SectorAtlas> ACTIVE=Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile SectorAtlas client;
    public static SectorAtlas bind(MinecraftServer server,long seed){
        synchronized(ACTIVE){
            var atlas=ACTIVE.computeIfAbsent(server,s->new SectorAtlas(seed));
            if(atlas.seed()!=seed)throw new IllegalStateException("Cannot switch chart while server is active");
            return atlas;
        }
    }
    public static SectorAtlas get(MinecraftServer server){return ACTIVE.get(server);}
    public static SectorAtlas client(){return client;}
    public static void resetClient(){client=null;}
    public static void syncClient(long seed){if(client==null||client.seed()!=seed)client=new SectorAtlas(seed);}
    public static Optional<SectorAtlas.Planet> planet(ServerLevel level){
        var atlas=get(level.getServer());
        return atlas==null?Optional.empty():atlas.find(level.dimension().location().toString());
    }
    public static int system(ServerLevel level,double x){
        var atlas=get(level.getServer());
        if(atlas==null)return level.dimension()==net.minecraft.world.level.Level.OVERWORLD?0:-1;
        return atlas.system(level.dimension().location().toString(),x);
    }
}
