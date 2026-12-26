package plan.sencly;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Per-dimension overrides. A blown fuse disables only its own circuit and never places fire in a claim. */
final class GridSettings extends SavedData {
    boolean severe,service;
    final Set<Long> fuses=new HashSet<>();
    final Map<Long,Integer> priority=new HashMap<>();
    static GridSettings get(ServerLevel w){
        return w.getDataStorage().computeIfAbsent(new Factory<>(GridSettings::new,GridSettings::load),"sencly_grid");
    }
    static GridSettings load(CompoundTag tag,HolderLookup.Provider p){
        GridSettings s=new GridSettings();
        s.severe=tag.getBoolean("Severe");s.service=tag.getBoolean("Service");
        for(long x:tag.getLongArray("Blown"))s.fuses.add(x);
        for(int n=0;n<4;n++)for(long x:tag.getLongArray("Priority"+n))s.priority.put(x,n);
        return s;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider p){
        tag.putBoolean("Severe",severe);tag.putBoolean("Service",service);tag.putLongArray("Blown",new ArrayList<>(fuses));
        for(int i=0;i<4;i++){
            int n=i;
            tag.putLongArray("Priority"+n,priority.entrySet().stream().filter(x->x.getValue()==n)
                .mapToLong(Map.Entry::getKey).toArray());
        }
        return tag;
    }
    void forget(BlockPos pos){
        boolean dirty=fuses.remove(pos.asLong());
        if(priority.remove(pos.asLong())!=null||dirty)setDirty();
    }
}
